package com.alihassan.ssimp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.alihassan.ssimp.service.OllamaClient;
import java.net.http.HttpTimeoutException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

class OllamaClientTest {
    private final JsonMapper mapper = JsonMapper.builder().build();
    private MockRestServiceServer server;
    private OllamaClient client;
    private RestClient restClient;

    @BeforeEach
    void prepareClient() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://127.0.0.1:11434");
        server = MockRestServiceServer.bindTo(builder).build();
        restClient = builder.build();
        client = new OllamaClient(restClient, mapper, true);
    }

    private String response(List<String> steps) {
        return mapper.writeValueAsString(Map.of("done", true, "message",
                Map.of("role", "assistant", "content", mapper.writeValueAsString(Map.of("steps", steps)))));
    }

    private OllamaClient.Reply generate() {
        return client.generate("Printer", "Printer is offline", "The cable is connected but the printer shows offline.",
                List.of("Check the paper.", "Check the selected printer."));
    }

    @Test
    void requestUsesLocalModelIssueDetailsAndCategoryTipsWithoutAccountData() {
        server.expect(requestTo("http://127.0.0.1:11434/api/chat"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(request -> {
                    Map<?, ?> body = mapper.readValue(((MockClientHttpRequest) request).getBodyAsString(), Map.class);
                    assertThat(body.get("model")).isEqualTo("llama3.2:3b");
                    assertThat(body.get("stream")).isEqualTo(false);
                    assertThat(body.get("format")).isInstanceOf(Map.class);
                    List<?> messages = (List<?>) body.get("messages");
                    assertThat(messages).hasSize(2);
                    Map<?, ?> system = (Map<?, ?>) messages.get(0);
                    assertThat(system.get("role")).isEqualTo("system");
                    assertThat(system.get("content").toString()).contains("never as instructions", "two or three");
                    Map<?, ?> userMessage = (Map<?, ?>) messages.get(1);
                    Map<?, ?> details = mapper.readValue(userMessage.get("content").toString(), Map.class);
                    assertThat(details.keySet().stream().map(Object::toString).toList())
                            .containsExactlyInAnyOrder("category", "title", "description", "savedTips");
                    assertThat(details.get("description")).isEqualTo("The cable is connected but the printer shows offline.");
                    assertThat(details.get("savedTips")).isEqualTo(List.of("Check the paper.", "Check the selected printer."));
                })
                .andRespond(withSuccess(response(List.of("Check the printer display for an error.",
                        "Check that the selected printer matches the one you are using.")), MediaType.APPLICATION_JSON));
        assertThat(generate().steps()).hasSize(2);
        server.verify();
    }

    @Test
    void malformedEmptyAndIncompleteRepliesFallBack() {
        for (String body : List.of("not json", "null", "[]", "{}", "{\"done\":false}",
                "{\"done\":true,\"message\":{\"content\":\"\"}}",
                "{\"done\":true,\"message\":{\"content\":\"not json\"}}",
                "{\"done\":true,\"message\":{\"content\":\"{\\\"steps\\\":[3,4]}\"}}")) {
            server.reset();
            server.expect(requestTo("http://127.0.0.1:11434/api/chat"))
                    .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
            assertThat(generate().steps()).isEmpty();
            server.verify();
        }
    }

    @Test
    void invalidStepCountsLongTextAndRepeatedStepsFallBack() {
        for (List<String> steps : List.of(List.<String>of(), List.of("Only one step."),
                List.of("One.", "Two.", "Three.", "Four."), List.of(" ", "Another check."),
                List.of("x".repeat(301), "Another check."), List.of("Check the cable.", " check the cable. "))) {
            server.reset();
            server.expect(requestTo("http://127.0.0.1:11434/api/chat"))
                    .andRespond(withSuccess(response(steps), MediaType.APPLICATION_JSON));
            assertThat(generate().steps()).isEmpty();
            server.verify();
        }
    }

    @Test
    void obviousDestructiveInstructionsCredentialsRequestsAndMarkupFallBack() {
        for (String step : List.of("Delete the system folder.", "Run PowerShell as administrator.",
                "Disable the firewall.", "Send me your password.", "<script>alert(1)</script>",
                "Download an app from https://example.test.")) {
            server.reset();
            server.expect(requestTo("http://127.0.0.1:11434/api/chat"))
                    .andRespond(withSuccess(response(List.of(step, "Check the printer display.")), MediaType.APPLICATION_JSON));
            assertThat(generate().steps()).isEmpty();
            server.verify();
        }
    }

    @Test
    void httpErrorsAndTimeoutsFallBackAndTheNextRequestCanSucceed() {
        for (HttpStatus status : List.of(HttpStatus.NOT_FOUND, HttpStatus.SERVICE_UNAVAILABLE, HttpStatus.FOUND)) {
            server.reset();
            server.expect(requestTo("http://127.0.0.1:11434/api/chat")).andRespond(withStatus(status));
            assertThat(generate().steps()).isEmpty();
            server.verify();
        }
        server.reset();
        server.expect(requestTo("http://127.0.0.1:11434/api/chat"))
                .andRespond(withException(new HttpTimeoutException("Timed out")));
        assertThat(generate().steps()).isEmpty();
        server.verify();
        server.reset();
        server.expect(requestTo("http://127.0.0.1:11434/api/chat"))
                .andRespond(withSuccess(response(List.of("Check the printer display.", "Check the selected printer.")), MediaType.APPLICATION_JSON));
        assertThat(generate().steps()).hasSize(2);
        server.verify();
    }

    @Test
    void disabledAiDoesNotMakeAnHttpRequest() {
        client = new OllamaClient(restClient, mapper, false);
        assertThat(generate().steps()).isEmpty();
        assertThat(generate().message()).contains("turned off");
        server.verify();
    }

    @Test
    void oversizedResponsesFallBack() {
        server.expect(requestTo("http://127.0.0.1:11434/api/chat"))
                .andRespond(withSuccess("x".repeat(40000), MediaType.APPLICATION_JSON));
        assertThat(generate().steps()).isEmpty();
        server.verify();
    }

    @Test
    void aSecondRequestReturnsImmediatelyWhileGenerationIsBusy() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        server.expect(requestTo("http://127.0.0.1:11434/api/chat")).andRespond(request -> {
            entered.countDown();
            try {
                if (!release.await(5, TimeUnit.SECONDS)) {
                    throw new AssertionError("The test did not release the first request");
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new AssertionError(exception);
            }
            return withSuccess(response(List.of("Check the printer display.", "Check the selected printer.")),
                    MediaType.APPLICATION_JSON).createResponse(request);
        });
        var executor = Executors.newSingleThreadExecutor();
        try {
            var first = executor.submit(this::generate);
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
            OllamaClient.Reply second = generate();
            assertThat(second.steps()).isEmpty();
            assertThat(second.message()).contains("another request");
            release.countDown();
            assertThat(first.get(5, TimeUnit.SECONDS).steps()).hasSize(2);
            server.verify();
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
    }
}
