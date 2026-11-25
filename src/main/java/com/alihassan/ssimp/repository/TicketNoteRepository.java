package com.alihassan.ssimp.repository;

import com.alihassan.ssimp.model.TicketNote;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TicketNoteRepository extends JpaRepository<TicketNote, Long> {

    List<TicketNote> findByTicket_TicketIdOrderByCreatedAtAscNoteIdAsc(Long ticketId);

    List<TicketNote> findByTicket_TicketIdAndVisibleToUserTrueOrderByCreatedAtAscNoteIdAsc(
            Long ticketId);
}
