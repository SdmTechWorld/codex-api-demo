package com.sdmtechworld.ticketmanager.dashboard;

import java.util.EnumMap;
import java.util.List;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.sdmtechworld.ticketmanager.security.AccessPolicy;
import com.sdmtechworld.ticketmanager.ticket.Priority;
import com.sdmtechworld.ticketmanager.ticket.TicketStatus;
import com.sdmtechworld.ticketmanager.user.UserRepository;

@Service
@Profile("!default")
class DashboardService {
    private static final List<TicketStatus> ACTIVE = List.of(TicketStatus.OPEN, TicketStatus.IN_PROGRESS);

    private final UserRepository users;
    private final DashboardRepository dashboard;

    DashboardService(UserRepository users, DashboardRepository dashboard) {
        this.users = users;
        this.dashboard = dashboard;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DashboardStats stats(UUID actorId) {
        var actor = users.findById(actorId).orElse(null);
        if (!AccessPolicy.allows(actor, AccessPolicy.Action.VIEW_DASHBOARD, null)) {
            throw new AccessDeniedException("Staff access required.");
        }

        var byStatus = zeroCounts(TicketStatus.class);
        var byPriority = zeroCounts(Priority.class);
        long total = 0;
        for (var group : dashboard.ticketCounts()) {
            long count = group.getQuantity();
            byStatus.merge(group.getStatus(), count, Long::sum);
            byPriority.merge(group.getPriority(), count, Long::sum);
            total += count;
        }
        long unassigned = dashboard.countByAssignedToIsNullAndStatusIn(ACTIVE);
        return new DashboardStats(total, byStatus, byPriority, unassigned, dashboard.workloads(ACTIVE));
    }

    private static <E extends Enum<E>> EnumMap<E, Long> zeroCounts(Class<E> type) {
        var counts = new EnumMap<E, Long>(type);
        for (var key : type.getEnumConstants()) {
            counts.put(key, 0L);
        }
        return counts;
    }
}
