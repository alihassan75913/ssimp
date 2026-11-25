package com.alihassan.ssimp.service;

import com.alihassan.ssimp.model.Ticket;
import com.alihassan.ssimp.model.TicketNote;
import com.alihassan.ssimp.model.User;
import com.alihassan.ssimp.repository.TicketNoteRepository;
import com.alihassan.ssimp.repository.TicketRepository;
import com.alihassan.ssimp.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AgentTicketService {

    private final TicketRepository ticketRepository;
    private final TicketNoteRepository noteRepository;
    private final UserRepository userRepository;

    public AgentTicketService(TicketRepository ticketRepository,
            TicketNoteRepository noteRepository, UserRepository userRepository) {
        this.ticketRepository = ticketRepository;
        this.noteRepository = noteRepository;
        this.userRepository = userRepository;
    }

    public User requireAgent(String email) {
        return userRepository.findByEmail(email)
                .filter(User::isActive)
                .filter(account -> account.getRole() == User.Role.AGENT)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
    }

    public Ticket findTicket(Long ticketId) {
        return ticketRepository.findById(ticketId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    public boolean isAssignedTo(Ticket ticket, User agent) {
        return ticket.getAssignedAgent() != null
                && ticket.getAssignedAgent().getUserId().equals(agent.getUserId());
    }

    public List<Ticket.Status> availableStatuses(Ticket ticket) {
        return switch (ticket.getStatus()) {
            case NEW -> List.of(Ticket.Status.NEW, Ticket.Status.IN_PROGRESS);
            case IN_PROGRESS -> List.of(Ticket.Status.IN_PROGRESS, Ticket.Status.RESOLVED);
            case RESOLVED -> List.of(Ticket.Status.RESOLVED, Ticket.Status.CLOSED);
            case CLOSED -> List.of(Ticket.Status.CLOSED);
        };
    }

    @Transactional
    public void takeTicket(Long ticketId, String email) {
        User agent = requireAgent(email);
        Ticket ticket = findTicket(ticketId);
        if (ticket.getAssignedAgent() != null) {
            throw new IllegalArgumentException("This ticket has already been assigned. Refresh the page to see who is handling it.");
        }
        if (ticket.getStatus() == Ticket.Status.RESOLVED || ticket.getStatus() == Ticket.Status.CLOSED) {
            throw new IllegalArgumentException("You can only take a new ticket or a ticket that is in progress.");
        }

        // The signed-in account supplies the agent ID, not a form field.
        ticket.setAssignedAgent(agent);
        ticket.setStatus(Ticket.Status.IN_PROGRESS);
        ticket.setUpdatedAt(LocalDateTime.now());
        // @Version prevents two agents from taking the same ticket at once.
        ticketRepository.saveAndFlush(ticket);
    }

    @Transactional
    public void updateTicket(Long ticketId, String email, Long version,
            String status, String priority, String solution, String note,
            String visibility) {
        User agent = requireAgent(email);
        Ticket ticket = findTicket(ticketId);
        if (!isAssignedTo(ticket, agent)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (!Objects.equals(ticket.getVersion(), version)) {
            throw new IllegalArgumentException("This ticket changed after you opened the page. Copy any text you want to keep, then reload the ticket before saving.");
        }
        if (ticket.getStatus() == Ticket.Status.CLOSED) {
            throw new IllegalArgumentException("This ticket is closed and cannot be changed.");
        }

        Ticket.Status selectedStatus;
        Ticket.Priority selectedPriority;
        try {
            selectedStatus = Ticket.Status.valueOf(status);
            selectedPriority = Ticket.Priority.valueOf(priority);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Choose a status and priority from the lists.");
        }
        if (!availableStatuses(ticket).contains(selectedStatus)) {
            throw new IllegalArgumentException("Move the ticket from In Progress to Resolved before closing it.");
        }
        solution = solution.strip();
        note = note.strip();
        if (solution.length() > 5000) {
            throw new IllegalArgumentException("Keep the solution within 5,000 characters.");
        }
        if ((selectedStatus == Ticket.Status.RESOLVED || selectedStatus == Ticket.Status.CLOSED)
                && solution.isBlank()) {
            throw new IllegalArgumentException("Enter a solution before marking the ticket as resolved or closed.");
        }
        if (note.length() > 2000) {
            throw new IllegalArgumentException("Keep the note within 2,000 characters.");
        }
        if (!"INTERNAL".equals(visibility) && !"USER".equals(visibility)) {
            throw new IllegalArgumentException("Choose who can see the note.");
        }

        LocalDateTime now = LocalDateTime.now();
        ticket.setStatus(selectedStatus);
        ticket.setPriority(selectedPriority);
        ticket.setSolution(solution.isBlank() ? null : solution);
        ticket.setUpdatedAt(now);
        ticketRepository.saveAndFlush(ticket);
        if (!note.isBlank()) {
            noteRepository.save(new TicketNote(ticket, agent, note,
                    "USER".equals(visibility), now));
        }
        // The ticket and optional note are saved together in this transaction.
    }
}
