# Ticket Manager implementation tasks

Work in phase order unless dependencies are already met. Each task includes its own tests where code changes. Phase 8 covers cross-feature verification. See the [feature specifications](specs/README.md) for contracts by task ID. Checked items reflect verified work.

## 1. Project foundation

- [x] P1-01 Bootstrap Java 21, Spring Boot MVC, Actuator and Maven Wrapper.
- [x] P1-02 Verify the packaged application and test GET /actuator/health over HTTP.
- [x] P1-03 Document local startup and verify the cloud Maven helper.
- [x] P1-04 Add a pinned PostgreSQL Compose service with a persistent volume and readiness check.
- [x] P1-05 Document environment variables in .env.example and configure Spring profiles for database access.

**Done when** a new checkout builds, PostgreSQL becomes healthy and the application reports UP.

## 2. Persistence

- [x] P2-01 Add Spring Data JPA, the PostgreSQL driver, Flyway and PostgreSQL Testcontainers.
- [x] P2-02 Migrate users with UUID keys, unique normalized emails, password hashes, roles and timestamps.
- [x] P2-03 Migrate tickets with creator, nullable assignee, status, priority, timestamps and query indexes.
- [x] P2-04 Migrate comments with ticket and author references and an index for chronological retrieval.
- [x] P2-05 Map entities and repositories. Validate schema at startup and test constraints and relationships.

**Done when** migrations run on an empty database, a restart preserves data and repository tests pass.

## 3. Authentication and users

- [x] P3-01 Define CUSTOMER, AGENT and ADMIN access rules and a secure initial admin provisioning process.
- [x] P3-02 Implement customer registration with BCrypt, email validation and duplicate handling.
- [x] P3-03 Implement login, expiring signed JWTs and validation of signature, issuer and expiry.
- [x] P3-04 Configure route protection and GET /auth/me. Test missing, invalid and expired tokens.
- [x] P3-05 Implement admin-only user listing and role management. Test privilege escalation attempts.

**Done when** registration, login and profile lookup work and authorization tests distinguish 401 from 403.

## 4. Ticket CRUD

- [x] P4-01 Define request and response DTOs, validation limits and the four priority values.
- [x] P4-02 Create OPEN tickets with the authenticated creator and return 201 with a Location header.
- [x] P4-03 Implement list and detail queries scoped to customer ownership or staff access.
- [x] P4-04 Specify edit permissions and implement detail updates without changing protected fields.
- [x] P4-05 Specify deletion and comment retention rules. Implement admin-only deletion.

**Done when** CRUD tests cover each role and a second customer cannot access another customer's tickets.

## 5. Ticket workflow and comments

- [x] P5-01 Implement staff assignment and reassignment with agent eligibility checks.
- [x] P5-02 Enforce OPEN → IN_PROGRESS → RESOLVED → CLOSED and reopening from RESOLVED or CLOSED to OPEN.
- [x] P5-03 Implement staff priority updates and reject unknown values.
- [x] P5-04 Add comments with server-derived author and timestamp after checking ticket access.
- [x] P5-05 List comments in stable chronological order with the same access checks.

**Done when** valid changes persist and denied or invalid changes leave tickets and comments unchanged.

## 6. Search and reporting

- [x] P6-01 Add title and description search within the caller's visible tickets.
- [x] P6-02 Combine status, priority and assignee filters, including unassigned tickets.
- [x] P6-03 Add bounded pagination, allowed sort fields and a deterministic tie-breaker.
- [x] P6-04 Specify dashboard permissions and count tickets by status and priority.
- [x] P6-05 Report unassigned totals and per-agent workloads. Test empty and mixed datasets.

**Done when** filters, page totals and dashboard counts match authorized fixture data.

## 7. Validation and API documentation

- [x] P7-01 Audit DTO validation across endpoints and check malformed JSON and invalid identifiers.
- [x] P7-02 Standardize errors with ProblemDetail and centralized exception handling. Exclude sensitive details.
- [x] P7-03 Add OpenAPI and Swagger UI with bearer authentication and documented access rules.
- [x] P7-04 Document examples, error responses, filters and pagination under /api/v1.

**Done when** the generated contract matches HTTP tests and Swagger UI can exercise the documented workflow.

## 8. Delivery and end-to-end tests

- [x] P8-01 Exercise registration through ticket creation, assignment, comments, resolution and reopening against PostgreSQL.
- [x] P8-02 Verify cross-role denial, ownership isolation and migration behavior in integration tests.
- [x] P8-03 Run Maven verification on GitHub pull requests with Java 21 and Docker. Preserve test reports.
- [x] P8-04 Package a non-root application image and wire it into Compose with database readiness checks.
- [x] P8-05 Smoke-test a fresh Compose startup, restart with retained data and document shutdown and troubleshooting.

**Done when** CI passes and a fresh deployment completes the ticket workflow using documented commands.

## React integration backlog

Deferred work outside phases 1–8. See the [acceptance criteria and frontend dependencies](REACT-BACKLOG.md).
Check each item only after its implementation and tests have been verified.

- [ ] [BE-01](REACT-BACKLOG.md#be-01) High · List assignable agents for staff.
- [ ] [BE-02](REACT-BACKLOG.md#be-02) High · Include author names in comment responses.
- [ ] [BE-03](REACT-BACKLOG.md#be-03) High · Include creator and assignee names in ticket responses.
- [ ] [BE-04](REACT-BACKLOG.md#be-04) High · Add secure refresh-cookie rotation and logout.
- [ ] [BE-05](REACT-BACKLOG.md#be-05) Medium · Record and expose ticket status history.
- [ ] [BE-06](REACT-BACKLOG.md#be-06) Medium · Deliver notifications to authorized recipients.
- [ ] [BE-07](REACT-BACKLOG.md#be-07) Medium · Support private attachments.
- [ ] [BE-08](REACT-BACKLOG.md#be-08) Low · Deliver live updates through SSE or WebSocket.
