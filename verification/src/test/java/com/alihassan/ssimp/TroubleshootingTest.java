package com.alihassan.ssimp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.alihassan.ssimp.service.OllamaClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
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
class TroubleshootingTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean OllamaClient ollamaClient;

    @BeforeEach
    void prepareDatabase() {
        jdbc.update("delete from ticket_notes");
        jdbc.update("delete from suggestions");
        jdbc.update("delete from tickets");
        jdbc.update("delete from categories");
        jdbc.update("delete from users");
        for (String[] account : new String[][]{{"1", "user", "USER"}, {"2", "agent", "AGENT"}, {"3", "admin", "ADMIN"}}) {
            jdbc.update("insert into users(user_id,full_name,email,password_hash,role,active) values(?,?,?,?,?,true)",
                    Long.valueOf(account[0]), account[1], account[1] + "@example.test", "private-password-hash", account[2]);
        }
        jdbc.update("insert into categories(category_id,name) values(1,'Printer'),(2,'Internet')");
        jdbc.update("insert into suggestions(suggestion_id,category_id,step_number,instruction) values(1,1,2,'Check the selected printer.'),(2,1,1,'Check the paper.')");
        when(ollamaClient.generate(anyString(), anyString(), anyString(), anyList()))
                .thenReturn(new OllamaClient.Reply(List.of(), "AI could not respond right now."));
    }

    private MockHttpServletRequestBuilder request(String categoryId, String title, String description) {
        return post("/user/tickets/suggestions").with(user("user@example.test").roles("USER")).with(csrf())
                .param("categoryId", categoryId).param("title", title).param("description", description);
    }

    @Test
    void userCanRequestIssueSpecificSuggestionsWithoutCreatingATicket() throws Exception {
        when(ollamaClient.generate(anyString(), anyString(), anyString(), anyList()))
                .thenReturn(new OllamaClient.Reply(List.of("Check the printer display.", "Check the selected printer."), "Suggestions are ready."));
        mvc.perform(request("1", "Printer offline", "The printer has paper but appears offline."))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.source").value("AI"))
                .andExpect(jsonPath("$.steps[0]").value("Check the printer display."));
        verify(ollamaClient).generate("Printer", "Printer offline", "The printer has paper but appears offline.",
                List.of("Check the paper.", "Check the selected printer."));
        assertThat(jdbc.queryForObject("select count(*) from tickets", Integer.class)).isZero();
    }

    @Test
    void failedAiReturnsOnlyTheSelectedCategoryTipsInOrder() throws Exception {
        mvc.perform(request("1", "Printer offline", "The printer appears offline."))
                .andExpect(status().isOk()).andExpect(jsonPath("$.source").value("SAVED"))
                .andExpect(jsonPath("$.steps[0]").value("Check the paper."))
                .andExpect(jsonPath("$.steps[1]").value("Check the selected printer."));
        mvc.perform(request("2", "Internet offline", "Websites will not open."))
                .andExpect(status().isOk()).andExpect(jsonPath("$.source").value("NONE"))
                .andExpect(jsonPath("$.steps").isEmpty());
    }

    @Test
    void missingAndInvalidFieldsDoNotCallOllama() throws Exception {
        for (String[] item : new String[][]{{"1", " ", "Description"}, {"1", "x".repeat(151), "Description"},
                {"1", "Title", " "}, {"1", "Title", "x".repeat(5001)}, {"", "Title", "Description"},
                {"not-an-id", "Title", "Description"}, {"999", "Title", "Description"}}) {
            mvc.perform(request(item[0], item[1], item[2])).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.source").value("ERROR"));
        }
        verifyNoInteractions(ollamaClient);
    }

    @Test
    void onlyActiveUsersWithCsrfCanRequestSuggestions() throws Exception {
        mvc.perform(post("/user/tickets/suggestions").with(csrf())).andExpect(redirectedUrl("/login/user"));
        mvc.perform(post("/user/tickets/suggestions").with(user("user@example.test").roles("USER")))
                .andExpect(status().isForbidden());
        for (String role : new String[]{"AGENT", "ADMIN"}) {
            mvc.perform(post("/user/tickets/suggestions").with(user(role.toLowerCase() + "@example.test").roles(role)).with(csrf()))
                    .andExpect(status().isForbidden());
        }
        jdbc.update("update users set active=false where user_id=1");
        mvc.perform(request("1", "Title", "Description")).andExpect(status().isForbidden());
        verifyNoInteractions(ollamaClient);
    }

    @Test
    void ticketSubmissionStillWorksAfterAiFails() throws Exception {
        mvc.perform(request("1", "Printer offline", "The printer appears offline."))
                .andExpect(status().isOk()).andExpect(jsonPath("$.source").value("SAVED"));
        mvc.perform(post("/user/tickets").with(user("user@example.test").roles("USER")).with(csrf())
                .param("categoryId", "1").param("title", "Printer offline").param("description", "The printer appears offline.")
                .param("priority", "NORMAL"))
                .andExpect(redirectedUrl("/user/tickets/new"));
        assertThat(jdbc.queryForObject("select count(*) from tickets where user_id=1", Integer.class)).isEqualTo(1);
    }

    @Test
    void ticketFormRendersAiControlsSavedStepsAndCsrfWithoutCallingAi() throws Exception {
        String html = mvc.perform(get("/user/tickets/new").with(user("user@example.test").roles("USER")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html).contains("Get AI suggestions", "Show saved steps", "name=\"_csrf\"",
                "data-url=\"/user/tickets/suggestions\"", "/js/ticket-suggestions.js", "Check the paper.");
        assertThat(html).doesNotContain("private-password-hash");
        Path output = Path.of(System.getProperty("qa.output", "target/rendered-pages"));
        Files.createDirectories(output);
        Files.writeString(output.resolve("ticket-form-ai.html"), html);
        verifyNoInteractions(ollamaClient);
    }
}
