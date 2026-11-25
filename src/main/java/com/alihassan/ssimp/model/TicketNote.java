package com.alihassan.ssimp.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

@Entity
@Table(name = "ticket_notes")
public class TicketNote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "note_id")
    private Long noteId;

    @ManyToOne(optional = false)
    @JoinColumn(name = "ticket_id", nullable = false)
    private Ticket ticket;

    @ManyToOne(optional = false)
    @JoinColumn(name = "author_id", nullable = false)
    private User author;

    @Column(name = "note_text", nullable = false, columnDefinition = "TEXT")
    private String noteText;

    @Column(name = "visible_to_user", nullable = false)
    private boolean visibleToUser;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public TicketNote() {
    }

    public TicketNote(Ticket ticket, User author, String noteText,
            boolean visibleToUser, LocalDateTime createdAt) {
        this.ticket = ticket;
        this.author = author;
        this.noteText = noteText;
        this.visibleToUser = visibleToUser;
        this.createdAt = createdAt;
    }

    public Long getNoteId() { return noteId; }
    public Ticket getTicket() { return ticket; }
    public User getAuthor() { return author; }
    public String getNoteText() { return noteText; }
    public boolean isVisibleToUser() { return visibleToUser; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
