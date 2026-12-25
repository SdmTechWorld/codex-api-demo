package com.sdmtechworld.ticketmanager.dashboard;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.sdmtechworld.ticketmanager.user.UserResponse;

@RestController
@Profile("!default")
class DashboardController {
    private final DashboardService service;

    DashboardController(DashboardService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/dashboard/stats")
    DashboardStats stats(@AuthenticationPrincipal UserResponse actor,
                         @RequestParam MultiValueMap<String, String> params) {
        if (!params.isEmpty()) {
            throw new UnsupportedFilters();
        }
        return service.stats(actor.id());
    }

    private static class UnsupportedFilters extends RuntimeException {}

    @ExceptionHandler
    ProblemDetail invalidQuery(UnsupportedFilters error) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Dashboard statistics accept no filters.");
    }
}
