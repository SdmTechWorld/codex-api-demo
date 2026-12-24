package com.sdmtechworld.ticketmanager.user;

import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sdmtechworld.ticketmanager.ticket.TicketRepository;

@Service
@Profile("!default")
class UserManagementService {
    private final UserRepository users;
    private final TicketRepository tickets;

    UserManagementService(UserRepository users, TicketRepository tickets) {
        this.users = users;
        this.tickets = tickets;
    }

    @Transactional(readOnly = true)
    public Page<UserResponse> list(int page, int size) {
        return users.findAll(PageRequest.of(page, size, Sort.by("id"))).map(UserResponse::from);
    }

    @Transactional
    public UserResponse changeRole(UUID actorId, UUID targetId, Role role) {
        // Acquire administrator locks in a consistent order before locking the target.
        // A waiting caller may have lost admin access in the meantime.
        var admins = users.lockAdminIds();
        if (!admins.contains(actorId)) {
            throw new AccessDeniedException("Administrator required");
        }
        var target = users.findByIdForUpdate(targetId).orElseThrow(UserNotFound::new);
        if (target.getRole() == role) {
            return UserResponse.from(target);
        }
        if (target.getRole() == Role.ADMIN && admins.size() == 1) {
            throw new RoleConflict("At least one administrator must remain.");
        }
        if (target.getRole() == Role.AGENT && tickets.existsByAssignedToId(targetId)) {
            throw new RoleConflict("Reassign or unassign this agent's tickets first.");
        }
        target.changeRole(role);
        return UserResponse.from(target);
    }

    static class UserNotFound extends RuntimeException {}

    static class RoleConflict extends RuntimeException {
        RoleConflict(String message) {
            super(message);
        }
    }
}
