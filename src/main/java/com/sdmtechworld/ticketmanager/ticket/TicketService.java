package com.sdmtechworld.ticketmanager.ticket;

import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sdmtechworld.ticketmanager.user.UserRepository;

@Service
@Profile("!default")
class TicketService {
    private final TicketRepository tickets;
    private final UserRepository users;

    TicketService(TicketRepository tickets, UserRepository users) {
        this.tickets = tickets;
        this.users = users;
    }

    @Transactional
    public TicketResponse create(UUID creatorId, CreateTicketRequest request) {
        var creator = users.getReferenceById(creatorId);
        var ticket = new Ticket(request.title(), request.description(), creator, request.priority());
        return TicketResponse.from(tickets.saveAndFlush(ticket));
    }
}
