package com.alihassan.ssimp.controller;

import com.alihassan.ssimp.model.Ticket;
import com.alihassan.ssimp.model.User;
import com.alihassan.ssimp.repository.TicketNoteRepository;
import com.alihassan.ssimp.repository.TicketRepository;
import com.alihassan.ssimp.service.AgentTicketService;
import java.security.Principal;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class AgentTicketController {

    private final TicketRepository ticketRepository;
    private final TicketNoteRepository noteRepository;
    private final AgentTicketService agentTicketService;

    public AgentTicketController(TicketRepository ticketRepository,
            TicketNoteRepository noteRepository, AgentTicketService agentTicketService) {
        this.ticketRepository = ticketRepository;
        this.noteRepository = noteRepository;
        this.agentTicketService = agentTicketService;
    }

    @GetMapping("/agent/tickets")
    public String showTicketQueue(Principal principal, Model model) {
        agentTicketService.requireAgent(principal.getName());
        model.addAttribute("tickets",
                ticketRepository.findAllByOrderByCreatedAtDescTicketIdDesc());
        return "agent-tickets";
    }

    @GetMapping("/agent/tickets/{ticketId}")
    public String showTicketDetails(@PathVariable("ticketId") Long ticketId,
            Principal principal, Model model) {
        return prepareDetails(ticketId, principal, model);
    }

    @PostMapping("/agent/tickets/{ticketId}/take")
    public String takeTicket(@PathVariable("ticketId") Long ticketId,
            Principal principal, RedirectAttributes redirectAttributes) {
        try {
            agentTicketService.takeTicket(ticketId, principal.getName());
            redirectAttributes.addFlashAttribute("success", "The ticket is assigned to you and is now in progress.");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
        } catch (OptimisticLockingFailureException exception) {
            redirectAttributes.addFlashAttribute("error", "Another agent changed this ticket. Check its assignment below.");
        }
        return "redirect:/agent/tickets/" + ticketId;
    }

    @PostMapping("/agent/tickets/{ticketId}/update")
    public String updateTicket(@PathVariable("ticketId") Long ticketId,
            @RequestParam(name = "version", required = false) Long version,
            @RequestParam(name = "status", defaultValue = "") String status,
            @RequestParam(name = "priority", defaultValue = "") String priority,
            @RequestParam(name = "solution", defaultValue = "") String solution,
            @RequestParam(name = "note", defaultValue = "") String note,
            @RequestParam(name = "visibility", defaultValue = "INTERNAL") String visibility,
            Principal principal, Model model, RedirectAttributes redirectAttributes) {
        try {
            agentTicketService.updateTicket(ticketId, principal.getName(), version,
                    status, priority, solution, note, visibility);
            redirectAttributes.addFlashAttribute("success", "Your ticket update was saved.");
            return "redirect:/agent/tickets/" + ticketId;
        } catch (IllegalArgumentException exception) {
            model.addAttribute("error", exception.getMessage());
        } catch (OptimisticLockingFailureException exception) {
            model.addAttribute("error", "This ticket changed while you were saving. Copy any text you want to keep, then reload the ticket.");
        }
        // Keep the entered text when validation fails.
        model.addAttribute("editVersion", version);
        model.addAttribute("editStatus", status);
        model.addAttribute("editPriority", priority);
        model.addAttribute("editSolution", solution);
        model.addAttribute("editNote", note);
        model.addAttribute("editVisibility", visibility);
        return prepareDetails(ticketId, principal, model);
    }

    private String prepareDetails(Long ticketId, Principal principal, Model model) {
        User agent = agentTicketService.requireAgent(principal.getName());
        Ticket ticket = agentTicketService.findTicket(ticketId);
        model.addAttribute("ticket", ticket);
        model.addAttribute("notes", noteRepository.findByTicket_TicketIdOrderByCreatedAtAscNoteIdAsc(ticketId));
        model.addAttribute("canTake", ticket.getAssignedAgent() == null
                && (ticket.getStatus() == Ticket.Status.NEW || ticket.getStatus() == Ticket.Status.IN_PROGRESS));
        model.addAttribute("canEdit", agentTicketService.isAssignedTo(ticket, agent)
                && ticket.getStatus() != Ticket.Status.CLOSED);
        model.addAttribute("statuses", agentTicketService.availableStatuses(ticket));
        model.addAttribute("priorities", Ticket.Priority.values());
        if (!model.containsAttribute("editStatus")) {
            model.addAttribute("editVersion", ticket.getVersion());
            model.addAttribute("editStatus", ticket.getStatus().name());
            model.addAttribute("editPriority", ticket.getPriority().name());
            model.addAttribute("editSolution", ticket.getSolution());
            model.addAttribute("editNote", "");
            model.addAttribute("editVisibility", "INTERNAL");
        }
        return "agent-ticket-details";
    }
}
