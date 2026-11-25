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

import jakarta.servlet.RequestDispatcher;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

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
class RoleLoginTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    private static final String PASSWORD = "PracticePassword123!";

    @BeforeEach
    void prepareDatabase() {
        jdbc.update("delete from suggestions");
        jdbc.update("delete from ticket_notes");
        jdbc.update("delete from tickets");
        jdbc.update("delete from categories");
        jdbc.update("delete from users");
        String hash = encoder.encode(PASSWORD);
        addAccount(1, "user", "USER", true, hash);
        addAccount(2, "agent", "AGENT", true, hash);
        addAccount(3, "admin", "ADMIN", true, hash);
        addAccount(4, "disabled", "AGENT", false, hash);
    }

    private void addAccount(long id, String name, String role, boolean active, String hash) {
        jdbc.update("insert into users(user_id,full_name,email,password_hash,role,active) values(?,?,?,?,?,?)",
                id, name, name + "@example.test", hash, role, active);
    }

    private MockHttpSession signIn(String area, String email) throws Exception {
        MvcResult result = mvc.perform(post("/login").with(csrf())
                .param("username", email).param("password", PASSWORD).param("loginArea", area))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/"))
                .andExpect(authenticated()).andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private void savePage(String name, String html) throws Exception {
        Path output = Path.of(System.getProperty("qa.output", "target/rendered-pages"));
        Files.createDirectories(output);
        Files.writeString(output.resolve(name), html);
    }

    @Test
    void separateLoginPagesHaveCorrectLabelsAndCsrfProtection() throws Exception {
        String chooser = mvc.perform(get("/login")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(chooser).contains("/login/user", "/login/agent", "/login/admin");
        savePage("login-choice.html", chooser);
        String[][] cases = {{"user", "User sign in"}, {"agent", "Support agent sign in"}, {"admin", "Administrator sign in"}};
        for (String[] item : cases) {
            String html = mvc.perform(get("/login/" + item[0])).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            assertThat(html).contains(item[1], "action=\"/login\"", "name=\"_csrf\"", "name=\"loginArea\" value=\"" + item[0] + "\"");
            if (!item[0].equals("user")) {
                assertThat(html).doesNotContain("/register");
            }
            savePage("login-" + item[0] + ".html", html);
        }
        mvc.perform(post("/login").param("username", "agent@example.test").param("password", PASSWORD))
                .andExpect(status().isForbidden()).andExpect(unauthenticated());
    }

    @Test
    void realDatabaseLoginGoesToEachAccountsHomeAndShowsOnlyItsLinks() throws Exception {
        String[][] cases = {{"user", "/user/home"}, {"agent", "/agent/tickets"}, {"admin", "/admin/home"}};
        for (String[] item : cases) {
            MockHttpSession session = signIn(item[0], item[0] + "@example.test");
            for (String home : new String[]{"/", "/index.html"}) {
                mvc.perform(get(home).session(session))
                        .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl(item[1]));
            }
            String html = mvc.perform(get(item[1]).session(session)).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            if (item[0].equals("user")) {
                assertThat(html).contains("/user/tickets", "View my tickets").doesNotContain("/agent/", "Agent queue", "/admin/");
            } else if (item[0].equals("agent")) {
                assertThat(html).contains("Ticket queue").doesNotContain("/user/", "View my tickets", "/admin/");
            } else {
                assertThat(html).contains("Administrator home").doesNotContain("/user/", "/agent/");
            }
            savePage(item[0] + "-home.html", html);
            mvc.perform(get("/login/agent").session(session)).andExpect(redirectedUrl("/"));
        }
    }

    @Test
    void choosingAnAgentLoginPageDoesNotGiveAUserAgentAccess() throws Exception {
        MockHttpSession session = signIn("agent", "user@example.test");
        mvc.perform(get("/").session(session)).andExpect(redirectedUrl("/user/home"));
        mvc.perform(get("/agent/tickets").session(session)).andExpect(status().isForbidden());
        mvc.perform(get("/admin/home").session(session)).andExpect(status().isForbidden());
    }

    @Test
    void wrongPasswordAndDisabledAccountsReturnToTheCorrectSignInPage() throws Exception {
        for (String area : new String[]{"user", "agent", "admin"}) {
            mvc.perform(post("/login").with(csrf()).param("username", area + "@example.test")
                    .param("password", "wrong-password").param("loginArea", area))
                    .andExpect(redirectedUrl("/login/" + area + "?error")).andExpect(unauthenticated());
            String error = mvc.perform(get("/login/" + area).param("error", ""))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat(error).contains("Check your email and password.");
        }
        mvc.perform(post("/login").with(csrf()).param("username", "disabled@example.test")
                .param("password", PASSWORD).param("loginArea", "agent"))
                .andExpect(redirectedUrl("/login/agent?error")).andExpect(unauthenticated());
        mvc.perform(post("/login").with(csrf()).param("username", "user@example.test")
                .param("password", "wrong").param("loginArea", "https://example.test"))
                .andExpect(redirectedUrl("/login/user?error")).andExpect(unauthenticated());
    }

    @Test
    void anonymousRequestsGoToTheMatchingLoginAndRolesRemainSeparate() throws Exception {
        mvc.perform(get("/")).andExpect(redirectedUrl("/login"));
        mvc.perform(get("/agent/tickets")).andExpect(redirectedUrl("/login/agent"));
        mvc.perform(get("/user/tickets")).andExpect(redirectedUrl("/login/user"));
        mvc.perform(get("/admin/home")).andExpect(redirectedUrl("/login/admin"));
        for (String url : new String[]{"/user/home", "/user/tickets", "/user/tickets/new"}) {
            mvc.perform(get(url).with(user("agent@example.test").roles("AGENT")))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(get("/admin/home").with(user("user@example.test").roles("USER")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/error").accept(MediaType.TEXT_HTML)
                .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 403)
                .with(user("agent@example.test").roles("AGENT")))
                .andExpect(status().isForbidden())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString())
                        .contains("Return to my home page").doesNotContain("Whitelabel Error Page"));
    }

    @Test
    void logoutEndsTheSessionAndReturnsToTheSignInChoices() throws Exception {
        MockHttpSession session = signIn("agent", "agent@example.test");
        String html = mvc.perform(get("/logout").session(session)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(html).contains("Log out of SSIMP?", "name=\"_csrf\"");
        mvc.perform(post("/logout").session(session).with(csrf()))
                .andExpect(redirectedUrl("/login?logout")).andExpect(unauthenticated());
        assertThat(session.isInvalid()).isTrue();
        mvc.perform(get("/agent/tickets")).andExpect(redirectedUrl("/login/agent"));
        String signedOut = mvc.perform(get("/login").param("logout", ""))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(signedOut).contains("You have been signed out.");
    }
}
