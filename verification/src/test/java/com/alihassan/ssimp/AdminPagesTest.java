package com.alihassan.ssimp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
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
class AdminPagesTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    private static final String PASSWORD = "PracticePassword123!";

    @BeforeEach
    void prepareDatabase() {
        jdbc.update("delete from ticket_notes");
        jdbc.update("delete from suggestions");
        jdbc.update("delete from tickets");
        jdbc.update("delete from categories");
        jdbc.update("delete from users");
        String hash = encoder.encode(PASSWORD);
        addAccount(1, "Sample User", "user", "USER", true, hash);
        addAccount(2, "Support Agent", "agent", "AGENT", true, hash);
        addAccount(3, "Administrator", "admin", "ADMIN", true, hash);
        addAccount(4, "Second Administrator", "secondadmin", "ADMIN", true, hash);
        jdbc.update("insert into categories(category_id, name) values(1, 'Printer'), (2, 'Internet')");
        jdbc.update("insert into suggestions(suggestion_id,category_id,step_number,instruction) values(1,1,1,'Check the printer has paper.')");
        jdbc.update("alter table categories alter column category_id restart with 10");
        jdbc.update("alter table suggestions alter column suggestion_id restart with 10");
        jdbc.update("insert into tickets(ticket_id,user_id,category_id,title,description,priority,status,created_at,updated_at,version) "
                + "values(1,1,1,'Printer problem','There is paper but nothing prints.','NORMAL','NEW',current_timestamp,current_timestamp,0)");
    }

    private void addAccount(long id, String name, String email, String role, boolean active, String hash) {
        jdbc.update("insert into users(user_id,full_name,email,password_hash,role,active) values(?,?,?,?,?,?)",
                id, name, email + "@example.test", hash, role, active);
    }

    private MockHttpServletRequestBuilder adminPost(String path) {
        return post(path).with(user("admin@example.test").roles("ADMIN")).with(csrf());
    }

    private String adminPage(String path) throws Exception {
        return mvc.perform(get(path).with(user("admin@example.test").roles("ADMIN")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private boolean active(long id) {
        return jdbc.queryForObject("select active from users where user_id=?", Boolean.class, id);
    }

    private MockHttpServletRequestBuilder suggestionPost(String path, String category, String step, String instruction) {
        return adminPost(path).param("categoryId", category).param("stepNumber", step).param("instruction", instruction);
    }

    @Test
    void administratorPagesRenderWithCorrectFormsAndNoUserOrAgentNavigation() throws Exception {
        String[] paths = {"/admin/home", "/admin/accounts", "/admin/categories", "/admin/categories/new",
                "/admin/categories/1/edit", "/admin/suggestions", "/admin/suggestions/new", "/admin/suggestions/1/edit"};
        for (String path : paths) {
            String html = adminPage(path);
            assertThat(html).contains("/admin/accounts", "/admin/categories", "/admin/suggestions")
                    .doesNotContain("href=\"/user/", "href=\"/agent/", "password_hash", "$2a$", "$2b$");
            Path output = Path.of(System.getProperty("qa.output", "target/rendered-pages"));
            Files.createDirectories(output);
            Files.writeString(output.resolve(path.substring(1).replace('/', '-') + ".html"), html);
        }
        assertThat(adminPage("/admin/categories/new")).contains("action=\"/admin/categories\"", "name=\"_csrf\"");
        assertThat(adminPage("/admin/categories/1/edit")).contains("action=\"/admin/categories/1\"", "value=\"Printer\"");
        assertThat(adminPage("/admin/suggestions/1/edit")).contains("action=\"/admin/suggestions/1\"", "Check the printer has paper.");
        assertThat(adminPage("/admin/accounts")).contains("Sample User", "Support Agent", "Protected");
    }

    @Test
    void adminRoutesRejectOtherRolesAndMissingCsrfTokens() throws Exception {
        for (String path : new String[]{"/admin/home", "/admin/accounts", "/admin/categories", "/admin/categories/new",
                "/admin/categories/1/edit", "/admin/suggestions", "/admin/suggestions/new", "/admin/suggestions/1/edit"}) {
            mvc.perform(get(path)).andExpect(redirectedUrl("/login/admin"));
            for (String role : new String[]{"USER", "AGENT"}) {
                mvc.perform(get(path).with(user(role.toLowerCase() + "@example.test").roles(role)))
                        .andExpect(status().isForbidden());
            }
        }
        for (String path : new String[]{"/admin/accounts/1/status", "/admin/categories", "/admin/categories/1",
                "/admin/suggestions", "/admin/suggestions/1"}) {
            mvc.perform(post(path).with(user("admin@example.test").roles("ADMIN")))
                    .andExpect(status().isForbidden());
            mvc.perform(post(path).with(user("user@example.test").roles("USER")).with(csrf()))
                    .andExpect(status().isForbidden());
            mvc.perform(post(path).with(user("agent@example.test").roles("AGENT")).with(csrf()))
                    .andExpect(status().isForbidden());
        }
        assertThat(active(1)).isTrue();
    }

    @Test
    void deactivatedUserCannotUseAnExistingSessionOrSignInUntilReactivated() throws Exception {
        MvcResult result = mvc.perform(post("/login").with(csrf()).param("username", "user@example.test")
                .param("password", PASSWORD).param("loginArea", "user"))
                .andExpect(authenticated()).andReturn();
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        mvc.perform(adminPost("/admin/accounts/1/status").param("active", "false").param("role", "ADMIN"))
                .andExpect(redirectedUrl("/admin/accounts"));
        assertThat(active(1)).isFalse();
        assertThat(jdbc.queryForObject("select role from users where user_id=1", String.class)).isEqualTo("USER");
        for (String path : new String[]{"/user/home", "/user/tickets", "/user/tickets/new", "/user/tickets/1"}) {
            mvc.perform(get(path).session(session)).andExpect(status().isForbidden());
        }
        mvc.perform(post("/user/tickets").session(session).with(csrf()).param("title", "Another ticket")
                .param("description", "Another issue").param("categoryId", "1").param("priority", "NORMAL"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/login").with(csrf()).param("username", "user@example.test")
                .param("password", PASSWORD).param("loginArea", "user"))
                .andExpect(redirectedUrl("/login/user?error")).andExpect(unauthenticated());
        assertThat(jdbc.queryForObject("select count(*) from tickets", Integer.class)).isEqualTo(1);
        mvc.perform(adminPost("/admin/accounts/1/status").param("active", "true"))
                .andExpect(redirectedUrl("/admin/accounts"));
        mvc.perform(post("/login").with(csrf()).param("username", "user@example.test")
                .param("password", PASSWORD).param("loginArea", "user"))
                .andExpect(redirectedUrl("/")).andExpect(authenticated());
    }

    @Test
    void inactiveAgentCannotChangeTicketsAndAssignmentsAreKept() throws Exception {
        jdbc.update("update tickets set assigned_agent_id=2,status='IN_PROGRESS' where ticket_id=1");
        mvc.perform(adminPost("/admin/accounts/2/status").param("active", "false"))
                .andExpect(redirectedUrl("/admin/accounts"));
        mvc.perform(get("/agent/tickets").with(user("agent@example.test").roles("AGENT")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/agent/tickets/1/update").with(user("agent@example.test").roles("AGENT")).with(csrf())
                .param("version", "0").param("status", "RESOLVED").param("priority", "NORMAL")
                .param("solution", "Should not be saved").param("note", "Private note").param("visibility", "INTERNAL"))
                .andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("select assigned_agent_id from tickets where ticket_id=1", Long.class)).isEqualTo(2L);
        assertThat(jdbc.queryForObject("select status from tickets where ticket_id=1", String.class)).isEqualTo("IN_PROGRESS");
        assertThat(jdbc.queryForObject("select count(*) from ticket_notes", Integer.class)).isZero();
        mvc.perform(adminPost("/admin/accounts/2/status").param("active", "true"))
                .andExpect(redirectedUrl("/admin/accounts"));
        mvc.perform(get("/agent/tickets/1").with(user("agent@example.test").roles("AGENT")))
                .andExpect(status().isOk());
    }

    @Test
    void administratorAccountsAreProtectedAndInactiveAdminSessionsAreRejected() throws Exception {
        for (int id : new int[]{3, 4}) {
            mvc.perform(adminPost("/admin/accounts/" + id + "/status").param("active", "false"))
                    .andExpect(redirectedUrl("/admin/accounts"))
                    .andExpect(result -> assertThat(result.getFlashMap().get("error").toString()).contains("cannot be deactivated"));
            assertThat(active(id)).isTrue();
        }
        mvc.perform(adminPost("/admin/accounts/1/status").param("active", "invalid"))
                .andExpect(redirectedUrl("/admin/accounts"));
        assertThat(active(1)).isTrue();
        jdbc.update("update users set active=false where user_id=3");
        mvc.perform(get("/admin/home").with(user("admin@example.test").roles("ADMIN")))
                .andExpect(status().isForbidden());
        mvc.perform(adminPost("/admin/categories").param("name", "Blocked"))
                .andExpect(status().isForbidden());
    }

    @Test
    void categoryCanBeAddedAndRenamedWithoutReplacingSavedTickets() throws Exception {
        mvc.perform(adminPost("/admin/categories").param("name", "  Account Access  "))
                .andExpect(redirectedUrl("/admin/categories"));
        assertThat(adminPage("/admin/categories")).contains("Account Access");
        mvc.perform(adminPost("/admin/categories/1").param("name", "Printing"))
                .andExpect(redirectedUrl("/admin/categories"));
        String html = mvc.perform(get("/user/tickets/new").with(user("user@example.test").roles("USER")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html).contains("Printing", "Account Access");
        assertThat(jdbc.queryForObject("select category_id from tickets where ticket_id=1", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select count(*) from suggestions", Integer.class)).isEqualTo(1);
    }

    @Test
    void invalidAndDuplicateCategoryNamesDoNotChangeRecords() throws Exception {
        for (String name : new String[]{" ", "x".repeat(101), " printer "}) {
            mvc.perform(adminPost("/admin/categories").param("name", name)).andExpect(status().isOk())
                    .andExpect(result -> assertThat(result.getModelAndView().getModel()).containsKey("error"));
        }
        mvc.perform(adminPost("/admin/categories/2").param("name", "Printer"))
                .andExpect(status().isOk())
                .andExpect(result -> assertThat(result.getModelAndView().getModel().get("name")).isEqualTo("Printer"));
        assertThat(jdbc.queryForObject("select name from categories where category_id=2", String.class)).isEqualTo("Internet");
        assertThat(jdbc.queryForObject("select count(*) from categories", Integer.class)).isEqualTo(2);
        mvc.perform(adminPost("/admin/categories/1").param("name", "Printer"))
                .andExpect(redirectedUrl("/admin/categories"));
    }

    @Test
    void savedStepsCanBeEditedAndAppearInOrderOnTheTicketForm() throws Exception {
        mvc.perform(suggestionPost("/admin/suggestions", "1", "2", "Check the selected printer."))
                .andExpect(redirectedUrl("/admin/suggestions"));
        mvc.perform(suggestionPost("/admin/suggestions/1", "1", "1", "Check the printer is switched on."))
                .andExpect(redirectedUrl("/admin/suggestions"));
        String html = mvc.perform(get("/user/tickets/new").with(user("user@example.test").roles("USER")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html).contains("Check the printer is switched on.", "Check the selected printer.");
        assertThat(html.indexOf("Check the printer is switched on.")).isLessThan(html.indexOf("Check the selected printer."));
        assertThat(jdbc.queryForObject("select count(*) from suggestions", Integer.class)).isEqualTo(2);
    }

    @Test
    void invalidStepsKeepEnteredTextAndDoNotWriteToTheDatabase() throws Exception {
        String[][] cases = {{"", "2", "Useful step"}, {"999", "2", "Useful step"}, {"1", "0", "Useful step"},
                {"1", "1.5", "Useful step"}, {"1", "2147483648", "Useful step"}, {"1", "2", " "},
                {"1", "2", "x".repeat(501)}, {"1", "1", "A duplicate step number"}};
        for (String[] values : cases) {
            mvc.perform(suggestionPost("/admin/suggestions", values[0], values[1], values[2]))
                    .andExpect(status().isOk())
                    .andExpect(result -> {
                        assertThat(result.getModelAndView().getModel()).containsKey("error");
                        assertThat(result.getModelAndView().getModel().get("instruction")).isEqualTo(values[2]);
                    });
        }
        assertThat(jdbc.queryForObject("select count(*) from suggestions", Integer.class)).isEqualTo(1);
    }

    @Test
    void aStepCanMoveToAnotherCategoryButCannotUseAnOccupiedNumber() throws Exception {
        jdbc.update("insert into suggestions(suggestion_id,category_id,step_number,instruction) values(2,2,1,'Check the cable.')");
        mvc.perform(suggestionPost("/admin/suggestions/1", "2", "1", "Check the connection."))
                .andExpect(status().isOk())
                .andExpect(result -> assertThat(result.getModelAndView().getModel()).containsKey("error"));
        assertThat(jdbc.queryForObject("select category_id from suggestions where suggestion_id=1", Long.class)).isEqualTo(1L);
        mvc.perform(suggestionPost("/admin/suggestions/1", "2", "2", "Check the connection."))
                .andExpect(redirectedUrl("/admin/suggestions"));
        assertThat(jdbc.queryForObject("select category_id from suggestions where suggestion_id=1", Long.class)).isEqualTo(2L);
    }

    @Test
    void emptyListsAndMissingRecordsAreHandled() throws Exception {
        jdbc.update("delete from suggestions");
        jdbc.update("delete from tickets");
        jdbc.update("delete from categories");
        assertThat(adminPage("/admin/categories")).contains("No categories yet");
        assertThat(adminPage("/admin/suggestions")).contains("No troubleshooting steps yet");
        assertThat(adminPage("/admin/suggestions/new")).contains("Add a category first").doesNotContain("Save step");
        for (String path : new String[]{"/admin/categories/999/edit", "/admin/suggestions/999/edit"}) {
            mvc.perform(get(path).with(user("admin@example.test").roles("ADMIN"))).andExpect(status().isNotFound());
        }
        mvc.perform(adminPost("/admin/accounts/999/status").param("active", "false"))
                .andExpect(status().isNotFound());
        mvc.perform(adminPost("/admin/categories/999").param("name", "Missing"))
                .andExpect(status().isNotFound());
    }

    @Test
    void categoryNamesAndInstructionsAreEscapedWhenShown() throws Exception {
        mvc.perform(adminPost("/admin/categories/2").param("name", "<script>alert(1)</script>"))
                .andExpect(redirectedUrl("/admin/categories"));
        mvc.perform(suggestionPost("/admin/suggestions/1", "1", "1", "<img src=x onerror=alert(1)>"))
                .andExpect(redirectedUrl("/admin/suggestions"));
        assertThat(adminPage("/admin/categories")).contains("&lt;script&gt;").doesNotContain("<script>alert(1)</script>");
        assertThat(adminPage("/admin/suggestions")).contains("&lt;img").doesNotContain("<img src=x");
        String html = mvc.perform(get("/user/tickets/new").with(user("user@example.test").roles("USER")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html).contains("&lt;img", "&lt;script&gt;").doesNotContain("<img src=x", "<script>alert(1)</script>");
    }
}
