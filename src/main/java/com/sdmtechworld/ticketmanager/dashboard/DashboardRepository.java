package com.sdmtechworld.ticketmanager.dashboard;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import com.sdmtechworld.ticketmanager.ticket.Priority;
import com.sdmtechworld.ticketmanager.ticket.Ticket;
import com.sdmtechworld.ticketmanager.ticket.TicketStatus;

interface DashboardRepository extends Repository<Ticket, UUID> {
    interface TicketCount {
        TicketStatus getStatus();
        Priority getPriority();
        long getQuantity();
    }

    @Query("""
            select t.status as status, t.priority as priority, count(t) as quantity
            from Ticket t group by t.status, t.priority
            """)
    List<TicketCount> ticketCounts();
}
