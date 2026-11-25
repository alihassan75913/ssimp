package com.alihassan.ssimp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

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
class AgentQueueTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void prepareDatabase() {
        jdbc.update("delete from suggestions");
        jdbc.update("delete from ticket_notes");
        jdbc.update("delete from tickets");
        jdbc.update("delete from categories");
        jdbc.update("delete from users");
        addUser(1, "Ali Hassan", "owner@example.test", "USER", true);
        addUser(2, "Sam Patel", "second@example.test", "USER", true);
        addUser(3, "Agent Test", "agent@example.test", "AGENT", true);
        addUser(4, "Admin Test", "admin@example.test", "ADMIN", true);
        jdbc.update("insert into categories(category_id, name) values(1, 'Printer')");
    }

    private void addUser(long id, String name, String email, String role, boolean active) {
        jdbc.update("insert into users(user_id, full_name, email, password_hash, role, active) values(?, ?, ?, ?, ?, ?)",
                id, name, email, "not-used-in-mock-authentication", role, active);
    }

    private void addTickets() {
        jdbc.update("insert into tickets(ticket_id,user_id,category_id,title,description,priority,status,created_at,updated_at,version) values(1,1,1,?,?, 'HIGH','NEW','2026-11-01 10:00:00','2026-11-01 10:00:00',0)",
                "Printer will not print", "The printer has paper but will not print.\nI checked the cable.");
        jdbc.update("insert into tickets(ticket_id,user_id,category_id,title,description,priority,status,created_at,updated_at,version) values(2,2,1,?,?, 'NORMAL','IN_PROGRESS','2026-11-02 10:00:00','2026-11-03 09:00:00',0)",
                "Printer shows as offline", "The printer shows as offline on my laptop.");
    }

    private String agentPage(String url) throws Exception {
        return mvc.perform(get(url).with(user("agent@example.test").roles("AGENT")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private void savePage(String name, String html) throws Exception {
        Path output = Path.of(System.getProperty("qa.output", "target/rendered-pages"));
        Files.createDirectories(output);
        Files.writeString(output.resolve(name), html);
    }

    @Test
    void agentSeesTicketsFromBothUsersInNewestFirstOrder() throws Exception {
        addTickets();
        String html = agentPage("/agent/tickets");
        assertThat(html).contains("Ali Hassan", "Sam Patel", "/agent/tickets/1", "/agent/tickets/2");
        assertThat(html.indexOf("/agent/tickets/2")).isLessThan(html.indexOf("/agent/tickets/1"));
        assertThat(html).doesNotContain("No tickets yet");
        savePage("queue.html", html);
        savePage("details.html", agentPage("/agent/tickets/1"));
        assertThat(agentPage("/agent/tickets/2")).contains("Printer shows as offline", "Sam Patel");
        mvc.perform(get("/agent/tickets/999").with(user("agent@example.test").roles("AGENT")))
                .andExpect(status().isNotFound());
    }

    @Test
    void emptyQueueHasHelpfulMessageAndNoTable() throws Exception {
        String html = agentPage("/agent/tickets");
        assertThat(html).contains("No tickets yet").doesNotContain("<table>");
        savePage("empty.html", html);
    }

    @Test
    void userAndAdministratorCannotOpenEitherAgentRoute() throws Exception {
        addTickets();
        for (String url : new String[]{"/agent/tickets", "/agent/tickets/1"}) {
            mvc.perform(get(url).with(user("owner@example.test").roles("USER")))
                    .andExpect(status().isForbidden());
            mvc.perform(get(url).with(user("admin@example.test").roles("ADMIN")))
                    .andExpect(status().isForbidden());
            mvc.perform(get(url)).andExpect(status().is3xxRedirection());
        }
    }

    @Test
    void staleAgentSessionIsRejectedAfterAccountChanges() throws Exception {
        addTickets();
        jdbc.update("update users set active=false where user_id=3");
        mvc.perform(get("/agent/tickets").with(user("agent@example.test").roles("AGENT")))
                .andExpect(status().isForbidden());
        jdbc.update("update users set active=true, role='USER' where user_id=3");
        mvc.perform(get("/agent/tickets/1").with(user("agent@example.test").roles("AGENT")))
                .andExpect(status().isForbidden());
    }

    @Test
    void userPagesStillOnlyShowTheSignedInUsersTickets() throws Exception {
        addTickets();
        String html = mvc.perform(get("/user/tickets").with(user("owner@example.test").roles("USER")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html).contains("Printer will not print").doesNotContain("Printer shows as offline");
        mvc.perform(get("/user/tickets/1").with(user("owner@example.test").roles("USER")))
                .andExpect(status().isOk());
        mvc.perform(get("/user/tickets/2").with(user("owner@example.test").roles("USER")))
                .andExpect(status().isNotFound());
    }

    @Test
    void ticketTextIsEscapedInAgentViews() throws Exception {
        addTickets();
        jdbc.update("update tickets set title=?, description=? where ticket_id=1",
                "<script>alert(1)</script>", "<img src=x onerror=alert(1)>");
        assertThat(agentPage("/agent/tickets")).contains("&lt;script&gt;").doesNotContain("<script>alert(1)</script>");
        assertThat(agentPage("/agent/tickets/1")).contains("&lt;img").doesNotContain("<img src=x");
    }
}
