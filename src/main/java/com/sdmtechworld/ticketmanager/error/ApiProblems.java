package com.sdmtechworld.ticketmanager.error;

import java.net.URI;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;

public final class ApiProblems {
    private ApiProblems() {}

    public static ProblemDetail problem(HttpStatusCode status, String detail) {
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create("about:blank"));
        var known = HttpStatus.resolve(status.value());
        problem.setTitle(known == null ? "Request failed" : known.getReasonPhrase());
        return problem;
    }
}
