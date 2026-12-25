package com.sdmtechworld.ticketmanager.dashboard;

import java.util.Map;

import com.sdmtechworld.ticketmanager.ticket.Priority;
import com.sdmtechworld.ticketmanager.ticket.TicketStatus;

public record DashboardStats(long total, Map<TicketStatus, Long> byStatus, Map<Priority, Long> byPriority) {}
