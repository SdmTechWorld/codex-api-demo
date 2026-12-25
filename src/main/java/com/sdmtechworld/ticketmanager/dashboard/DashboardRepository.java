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

    long countByAssignedToIsNullAndStatusIn(List<TicketStatus> statuses);

    @Query("""
            select new com.sdmtechworld.ticketmanager.dashboard.AgentWorkload(u.id, count(t.id))
            from User u left join Ticket t on t.assignedTo = u and t.status in :statuses
            where u.role = AGENT
            group by u.id order by u.id asc
            """)
    List<AgentWorkload> workloads(List<TicketStatus> statuses);
}
