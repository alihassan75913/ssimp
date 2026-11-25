package com.alihassan.ssimp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:ssimp_workflow_verification;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.hikari.jdbc-url=jdbc:h2:mem:ssimp_workflow_verification;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.sql.init.mode=never",
    "spring.jpa.open-in-view=false"
})
@AutoConfigureMockMvc
class AgentWorkflowTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void prepareDatabase() {
        jdbc.update("delete from ticket_notes");
        jdbc.update("delete from suggestions");
        jdbc.update("delete from tickets");
        jdbc.update("delete from categories");
        jdbc.update("delete from users");
        addAccount(1, "Owner", "owner", "USER");
        addAccount(2, "Other User", "other", "USER");
        addAccount(3, "Alex Agent", "agent", "AGENT");
        addAccount(4, "Morgan Agent", "secondagent", "AGENT");
        addAccount(5, "Admin", "admin", "ADMIN");
        jdbc.update("insert into categories(category_id, name) values(1, 'Printer')");
        jdbc.update("insert into tickets(ticket_id,user_id,category_id,title,description,priority,status,created_at,updated_at,version) "
                + "values(1,1,1,'Printer will not print','The printer has paper but the document is stuck.',"
                + "'NORMAL','NEW','2026-11-01 10:00:00','2026-11-01 10:00:00',0)");
    }

    private void addAccount(long id, String name, String email, String role) {
        jdbc.update("insert into users(user_id,full_name,email,password_hash,role,active) values(?,?,?,?,?,true)",
                id, name, email + "@example.test", "unused-in-mock-authentication", role);
    }

    private long version() { return jdbc.queryForObject("select version from tickets where ticket_id=1", Long.class); }
    private String currentStatus() { return jdbc.queryForObject("select status from tickets where ticket_id=1", String.class); }
    private int noteCount() { return jdbc.queryForObject("select count(*) from ticket_notes", Integer.class); }

    private void take() throws Exception {
        mvc.perform(post("/agent/tickets/1/take").with(user("agent@example.test").roles("AGENT")).with(csrf()))
                .andExpect(redirectedUrl("/agent/tickets/1"));
        assertThat(jdbc.queryForObject("select assigned_agent_id from tickets where ticket_id=1", Long.class)).isEqualTo(3L);
    }

    private MockHttpServletRequestBuilder update(long revision, String state, String solution, String note, String visibility) {
        return post("/agent/tickets/1/update").with(user("agent@example.test").roles("AGENT")).with(csrf())
                .param("version", Long.toString(revision)).param("status", state).param("priority", "HIGH")
                .param("solution", solution).param("note", note).param("visibility", visibility);
    }

    private String page(String url, String email, String role) throws Exception {
        return mvc.perform(get(url).with(user(email + "@example.test").roles(role)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private void savePage(String name, String html) throws Exception {
        Path output = Path.of(System.getProperty("qa.output", "target/rendered-pages"));
        Files.createDirectories(output);
        Files.writeString(output.resolve(name), html);
    }

    @Test
    void takingATicketAssignsTheSignedInAgentAndStartsWork() throws Exception {
        String before = page("/agent/tickets/1", "agent", "AGENT");
        assertThat(before).contains("Take ticket", "name=\"_csrf\"").doesNotContain("Save update");
        take();
        assertThat(currentStatus()).isEqualTo("IN_PROGRESS");
        assertThat(version()).isEqualTo(1L);
        String after = page("/agent/tickets/1", "agent", "AGENT");
        assertThat(after).contains("Alex Agent", "Save update", "name=\"_csrf\"").doesNotContain("Take ticket</button>");
        assertThat(page("/agent/tickets", "agent", "AGENT")).contains("Assigned agent", "Alex Agent");
        assertThat(page("/user/tickets/1", "owner", "USER")).contains("Alex Agent", "IN PROGRESS");
        savePage("workflow-edit.html", after);
    }

    @Test
    void newUserTicketsStillSaveAndCanBeTakenByAnAgent() throws Exception {
        jdbc.execute("alter table tickets alter column ticket_id restart with 10");
        mvc.perform(post("/user/tickets").with(user("owner@example.test").roles("USER")).with(csrf())
                .param("title", "New printer request").param("description", "The paper tray is full but printing stops.")
                .param("categoryId", "1").param("priority", "NORMAL")
                .param("assignedAgentId", "4").param("status", "CLOSED"))
                .andExpect(redirectedUrl("/user/tickets/new"));
        long id = jdbc.queryForObject("select ticket_id from tickets where title='New printer request'", Long.class);
        assertThat(jdbc.queryForObject("select status from tickets where ticket_id=?", String.class, id)).isEqualTo("NEW");
        assertThat(jdbc.queryForObject("select version from tickets where ticket_id=?", Long.class, id)).isZero();
        assertThat(jdbc.queryForObject("select assigned_agent_id from tickets where ticket_id=?", Long.class, id)).isNull();
        mvc.perform(post("/agent/tickets/" + id + "/take").with(user("agent@example.test").roles("AGENT")).with(csrf()))
                .andExpect(redirectedUrl("/agent/tickets/" + id));
        assertThat(page("/user/tickets/" + id, "owner", "USER")).contains("New printer request", "Alex Agent", "IN PROGRESS");
    }

    @Test
    void fullWorkflowKeepsInternalNotesPrivateAndShowsTheFinalSolution() throws Exception {
        take();
        mvc.perform(update(version(), "IN_PROGRESS", "Draft fix for agents", "Internal cable check", "INTERNAL")
                .param("authorId", "2")).andExpect(redirectedUrl("/agent/tickets/1"));
        assertThat(jdbc.queryForObject("select author_id from ticket_notes", Long.class)).isEqualTo(3L);
        assertThat(page("/user/tickets/1", "owner", "USER"))
                .doesNotContain("Internal cable check", "Draft fix for agents");
        mvc.perform(update(version(), "IN_PROGRESS", "Draft fix for agents", "We are checking the print queue.", "USER"))
                .andExpect(redirectedUrl("/agent/tickets/1"));
        assertThat(page("/user/tickets/1", "owner", "USER")).contains("We are checking the print queue.")
                .doesNotContain("Internal cable check", "Draft fix for agents");
        mvc.perform(update(version(), "RESOLVED", "Selected the correct printer and printed a test page.", "The test page printed successfully.", "USER"))
                .andExpect(redirectedUrl("/agent/tickets/1"));
        String userPage = page("/user/tickets/1", "owner", "USER");
        assertThat(userPage).contains("RESOLVED", "Selected the correct printer", "The test page printed successfully.")
                .doesNotContain("Internal cable check", "Save update");
        assertThat(page("/agent/tickets/1", "secondagent", "AGENT")).contains("Internal cable check").doesNotContain("Save update");
        savePage("workflow-resolved.html", page("/agent/tickets/1", "agent", "AGENT"));
        savePage("workflow-user.html", userPage);
        mvc.perform(update(version(), "CLOSED", "Selected the correct printer and printed a test page.", "", "INTERNAL"))
                .andExpect(redirectedUrl("/agent/tickets/1"));
        assertThat(currentStatus()).isEqualTo("CLOSED");
        assertThat(noteCount()).isEqualTo(3);
        assertThat(page("/agent/tickets/1", "agent", "AGENT")).contains("This ticket is closed.").doesNotContain("Save update");
        assertThat(page("/user/tickets/1", "owner", "USER")).contains("CLOSED", "Selected the correct printer");
    }

    @Test
    void solutionIsRequiredToResolveAndInputIsKeptAfterValidationFails() throws Exception {
        take();
        long before = version();
        String html = mvc.perform(update(before, "RESOLVED", "   ", "Keep this entered note", "USER"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html).contains("Enter a solution before", "Keep this entered note", "value=\"USER\" selected=\"selected\"");
        assertThat(version()).isEqualTo(before);
        assertThat(currentStatus()).isEqualTo("IN_PROGRESS");
        assertThat(noteCount()).isZero();
        savePage("workflow-error.html", html);
    }

    @Test
    void serverRejectsSkippingResolutionAndChangesToClosedTickets() throws Exception {
        take();
        mvc.perform(update(version(), "CLOSED", "Fix entered", "", "INTERNAL"))
                .andExpect(status().isOk());
        assertThat(currentStatus()).isEqualTo("IN_PROGRESS");
        mvc.perform(update(version(), "RESOLVED", "Fix entered", "", "INTERNAL"))
                .andExpect(status().is3xxRedirection());
        mvc.perform(update(version(), "CLOSED", "", "Must not save", "USER"))
                .andExpect(status().isOk());
        assertThat(currentStatus()).isEqualTo("RESOLVED");
        assertThat(noteCount()).isZero();
        mvc.perform(update(version(), "CLOSED", "Fix entered", "", "INTERNAL"))
                .andExpect(status().is3xxRedirection());
        long closedVersion = version();
        mvc.perform(update(closedVersion, "IN_PROGRESS", "Changed fix", "Late note", "USER"))
                .andExpect(status().isOk());
        assertThat(currentStatus()).isEqualTo("CLOSED");
        assertThat(version()).isEqualTo(closedVersion);
        assertThat(noteCount()).isZero();
    }

    @Test
    void secondAgentCannotTakeOrChangeAnAssignedTicket() throws Exception {
        take();
        mvc.perform(post("/agent/tickets/1/take").with(user("secondagent@example.test").roles("AGENT")).with(csrf()))
                .andExpect(status().is3xxRedirection());
        mvc.perform(update(version(), "RESOLVED", "Changed", "", "INTERNAL")
                .with(user("secondagent@example.test").roles("AGENT")))
                .andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("select assigned_agent_id from tickets where ticket_id=1", Long.class)).isEqualTo(3L);
        assertThat(version()).isEqualTo(1L);
    }

    @Test
    void unassignedTicketsMustBeTakenBeforeUpdatingAndMissingTicketsReturn404() throws Exception {
        mvc.perform(update(version(), "IN_PROGRESS", "", "Note", "USER")).andExpect(status().isForbidden());
        mvc.perform(post("/agent/tickets/999/take").with(user("agent@example.test").roles("AGENT")).with(csrf()))
                .andExpect(status().isNotFound());
        assertThat(version()).isZero();
        assertThat(noteCount()).isZero();
    }

    @Test
    void wrongRolesAndMissingCsrfCannotMutateTickets() throws Exception {
        for (String endpoint : new String[]{"take", "update"}) {
            for (String[] account : new String[][]{{"owner", "USER"}, {"admin", "ADMIN"}}) {
                mvc.perform(post("/agent/tickets/1/" + endpoint).with(csrf())
                        .with(user(account[0] + "@example.test").roles(account[1])))
                        .andExpect(status().isForbidden());
            }
            mvc.perform(post("/agent/tickets/1/" + endpoint).with(user("agent@example.test").roles("AGENT")))
                    .andExpect(status().isForbidden());
        }
        assertThat(version()).isZero();
        assertThat(noteCount()).isZero();
    }

    @Test
    void accountDeactivationOrRoleChangeBlocksASignedInAgentFromSaving() throws Exception {
        take();
        jdbc.update("update users set active=false where user_id=3");
        mvc.perform(update(version(), "RESOLVED", "Fix", "", "INTERNAL")).andExpect(status().isForbidden());
        jdbc.update("update users set active=true,role='USER' where user_id=3");
        mvc.perform(update(version(), "RESOLVED", "Fix", "", "INTERNAL")).andExpect(status().isForbidden());
        assertThat(version()).isEqualTo(1L);
    }

    @Test
    void oldFormsCannotOverwriteANewerUpdateOrDuplicateANote() throws Exception {
        take();
        long oldVersion = version();
        mvc.perform(update(oldVersion, "IN_PROGRESS", "Current draft", "Saved once", "INTERNAL"))
                .andExpect(status().is3xxRedirection());
        String html = mvc.perform(update(oldVersion, "RESOLVED", "Old draft", "Stale note", "USER"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html).contains("changed after you opened", "Old draft", "Stale note", "Reload this ticket");
        assertThat(jdbc.queryForObject("select solution from tickets where ticket_id=1", String.class)).isEqualTo("Current draft");
        assertThat(noteCount()).isEqualTo(1);
        assertThat(currentStatus()).isEqualTo("IN_PROGRESS");
        mvc.perform(update(oldVersion, "IN_PROGRESS", "Current draft", "Saved once", "INTERNAL"))
                .andExpect(status().isOk());
        assertThat(noteCount()).isEqualTo(1);
    }

    @Test
    void validationRejectsOverlongTextAndUnknownChoicesWithoutSaving() throws Exception {
        take();
        long before = version();
        MockHttpServletRequestBuilder[] invalid = {
            update(before, "IN_PROGRESS", "x".repeat(5001), "", "INTERNAL"),
            update(before, "IN_PROGRESS", "", "x".repeat(2001), "USER"),
            update(before, "BROKEN", "", "", "INTERNAL"),
            update(before, "IN_PROGRESS", "", "Private", "EVERYONE"),
            update(before, "IN_PROGRESS", "", "", "INTERNAL").param("priority", "INVALID")
        };
        for (MockHttpServletRequestBuilder request : invalid) {
            mvc.perform(request).andExpect(status().isOk());
            assertThat(version()).isEqualTo(before);
            assertThat(noteCount()).isZero();
        }
    }

    @Test
    void anotherUserCannotReadTheTicketOrItsNotes() throws Exception {
        take();
        mvc.perform(update(version(), "RESOLVED", "Private solution for owner", "Note for owner", "USER"))
                .andExpect(status().is3xxRedirection());
        mvc.perform(get("/user/tickets/1").with(user("other@example.test").roles("USER")))
                .andExpect(status().isNotFound());
        assertThat(page("/user/tickets", "other", "USER")).doesNotContain("Printer will not print");
    }

    @Test
    void notesAndSolutionsAreEscapedWhenRendered() throws Exception {
        take();
        mvc.perform(update(version(), "RESOLVED", "<script>alert('solution')</script>",
                "<img src=x onerror=alert('note')>", "USER"))
                .andExpect(status().is3xxRedirection());
        for (String html : new String[]{page("/agent/tickets/1", "agent", "AGENT"), page("/user/tickets/1", "owner", "USER")}) {
            assertThat(html).contains("&lt;script&gt;", "&lt;img").doesNotContain("<script>alert", "<img src=x");
        }
    }

    @Test
    void simultaneousClaimsLeaveExactlyOneAssignedAgent() throws Exception {
        var executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            var first = executor.submit(() -> {
                start.await();
                return mvc.perform(post("/agent/tickets/1/take").with(csrf())
                        .with(user("agent@example.test").roles("AGENT"))).andReturn();
            });
            var second = executor.submit(() -> {
                start.await();
                return mvc.perform(post("/agent/tickets/1/take").with(csrf())
                        .with(user("secondagent@example.test").roles("AGENT"))).andReturn();
            });
            start.countDown();
            var responses = java.util.List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS));
            assertThat(responses.stream().filter(r -> r.getFlashMap().containsKey("success")).count()).isEqualTo(1);
            assertThat(responses.stream().filter(r -> r.getFlashMap().containsKey("error")).count()).isEqualTo(1);
            assertThat(jdbc.queryForObject("select assigned_agent_id from tickets where ticket_id=1", Long.class)).isIn(3L, 4L);
            assertThat(version()).isEqualTo(1L);
            assertThat(currentStatus()).isEqualTo("IN_PROGRESS");
        } finally {
            executor.shutdownNow();
        }
    }
}
