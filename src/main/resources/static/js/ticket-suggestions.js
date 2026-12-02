(() => {
    const form = document.getElementById("ticket-form");
    const category = document.getElementById("categoryId");
    const title = document.getElementById("title");
    const description = document.getElementById("description");
    const box = document.getElementById("suggestions-box");
    const list = document.getElementById("suggestion-list");
    const source = document.getElementById("suggestion-source");
    const empty = document.querySelector(".suggestions-empty");
    const adviceNote = document.getElementById("ai-advice-note");
    const button = document.getElementById("get-ai-suggestions");
    const savedButton = document.getElementById("show-saved-steps");
    const status = document.getElementById("ai-status");
    const timing = document.getElementById("ai-timing");
    const saved = Array.from(document.querySelectorAll("#saved-suggestion-data li"))
        .map(item => ({categoryId: item.dataset.categoryId, text: item.textContent}));
    let generation = 0;
    let pending = null;
    let showingAi = false;

    function renderSteps(steps, isAi) {
        list.replaceChildren();
        steps.forEach(step => {
            const item = document.createElement("li");
            item.textContent = step;
            list.appendChild(item);
        });
        showingAi = isAi;
        box.hidden = steps.length === 0;
        source.textContent = isAi ? "AI suggestions" : "Saved category steps";
        adviceNote.hidden = !isAi;
        savedButton.hidden = !isAi;
        empty.textContent = category.value
            ? "There are no saved steps for this category yet. You can still submit your ticket."
            : "Choose a category to see the saved steps.";
    }

    function showSaved() {
        renderSteps(saved.filter(item => item.categoryId === category.value)
            .map(item => item.text), false);
    }

    function cancelPending() {
        generation += 1;
        if (pending) {
            pending.controller.abort();
            clearTimeout(pending.timer);
            pending = null;
        }
        button.disabled = false;
        button.textContent = "Get AI suggestions";
    }

    function detailsChanged() {
        const hadSuggestions = showingAi || pending !== null;
        cancelPending();
        showSaved();
        timing.hidden = true;
        status.textContent = hadSuggestions
            ? "The issue details changed. Request new AI suggestions when you are ready."
            : "";
    }

    button.addEventListener("click", async () => {
        for (const field of [title, category, description]) {
            if (!field.reportValidity()) {
                return;
            }
        }
        const csrf = form.querySelector('input[name="_csrf"]');
        if (!csrf) {
            status.textContent = "Refresh the page before requesting suggestions.";
            return;
        }
        cancelPending();
        const requestId = generation;
        const controller = new AbortController();
        const timer = setTimeout(() => controller.abort(), 130000);
        pending = {controller, timer};
        const started = performance.now();
        const body = new URLSearchParams();
        body.set("categoryId", category.value);
        body.set("title", title.value);
        body.set("description", description.value);
        body.set(csrf.name, csrf.value);
        button.disabled = true;
        button.textContent = "Getting suggestions...";
        status.textContent = "Creating suggestions. You can still submit your ticket while you wait.";
        timing.hidden = true;
        let failureMessage = "AI suggestions could not be loaded. You can use the saved steps or submit your ticket.";
        try {
            const response = await fetch(button.dataset.url, {
                method: "POST",
                headers: {"Accept": "application/json"},
                credentials: "same-origin",
                body,
                signal: controller.signal
            });
            if (requestId !== generation) {
                return;
            }
            if (response.redirected || response.status === 401 || response.status === 403) {
                failureMessage = "Your session may have ended or your account may be inactive. Sign in again to request suggestions.";
                throw new Error("Account access changed");
            }
            if (!(response.headers.get("content-type") || "").includes("application/json")) {
                throw new Error("Unexpected response");
            }
            const result = await response.json();
            if (requestId !== generation) {
                return;
            }
            if (!response.ok) {
                if (response.status === 400 && typeof result.message === "string") {
                    failureMessage = result.message;
                }
                throw new Error("Request failed");
            }
            if (!["AI", "SAVED", "NONE"].includes(result.source)
                    || !Array.isArray(result.steps)
                    || !result.steps.every(step => typeof step === "string")
                    || typeof result.message !== "string") {
                throw new Error("Invalid suggestions");
            }
            renderSteps(result.steps, result.source === "AI");
            status.textContent = result.message;
            timing.textContent = "Returned in " + ((performance.now() - started) / 1000).toFixed(1) + " seconds.";
            timing.hidden = false;
        } catch (error) {
            if (requestId === generation) {
                showSaved();
                status.textContent = error.name === "AbortError"
                    ? "AI took too long to respond. You can use the saved steps or submit your ticket."
                    : failureMessage;
            }
        } finally {
            clearTimeout(timer);
            if (requestId === generation) {
                pending = null;
                button.disabled = false;
                button.textContent = "Get AI suggestions";
            }
        }
    });

    title.addEventListener("input", detailsChanged);
    description.addEventListener("input", detailsChanged);
    category.addEventListener("change", detailsChanged);
    savedButton.addEventListener("click", () => {
        cancelPending();
        showSaved();
        timing.hidden = true;
        status.textContent = "Showing the saved steps for this category.";
    });
    form.addEventListener("submit", cancelPending);
    showSaved();
})();
