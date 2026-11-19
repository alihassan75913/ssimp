package com.alihassan.ssimp.controller;

import com.alihassan.ssimp.model.Ticket;
import com.alihassan.ssimp.model.User;
import com.alihassan.ssimp.repository.TicketRepository;
import com.alihassan.ssimp.repository.UserRepository;
import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;

@Controller
public class AgentTicketController {

    private final TicketRepository ticketRepository;
    private final UserRepository userRepository;

    public AgentTicketController(
            TicketRepository ticketRepository,
            UserRepository userRepository) {
        this.ticketRepository = ticketRepository;
        this.userRepository = userRepository;
    }

    @GetMapping("/agent/tickets")
    public String showTicketQueue(Principal principal, Model model) {
        checkAgentAccount(principal);

        model.addAttribute("tickets",
                ticketRepository.findAllByOrderByCreatedAtDescTicketIdDesc());

        return "agent-tickets";
    }

    @GetMapping("/agent/tickets/{ticketId}")
    public String showTicketDetails(
            @PathVariable("ticketId") Long ticketId,
            Principal principal,
            Model model) {
        checkAgentAccount(principal);

        Ticket ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.NOT_FOUND));

        model.addAttribute("ticket", ticket);
        return "agent-ticket-details";
    }

    private void checkAgentAccount(Principal principal) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }

        
        userRepository.findByEmail(principal.getName())
                .filter(User::isActive)
                .filter(account -> account.getRole() == User.Role.AGENT)
                .orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.FORBIDDEN));
    }
}
