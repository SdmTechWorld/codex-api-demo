# Ticket Manager API design and roadmap

This document records the initial design and the decisions behind it. The [task list](TASKS.md) tracks delivery. The [feature specifications](specs/README.md) define the detailed contracts and acceptance criteria. The [contributor guide](../AGENTS.md) describes how work reaches main.

## What the MVP should do

A customer reports a problem, follows progress and exchanges comments with support. An agent finds the ticket in a queue, takes ownership of the work and resolves it. Administrators manage accounts, permissions and ticket deletion. Staff use a dashboard to see volume, unassigned work and active workloads.

For example, a customer reports a dashboard failure with HIGH priority. The API records the authenticated creator and opens an unassigned ticket. An agent assigns it, starts work, asks for details in a comment and resolves the issue. Staff can close the ticket or reopen it if the issue returns.

## Architecture and technology choices

Use a modular monolith with one Spring Boot application and one PostgreSQL database. This keeps deployment simple and lets a service commit related writes atomically. Organize packages by feature under `com.sdmtechworld.ticketmanager` so each feature keeps its controller, service, repository and DTOs together.

| Layer | Design choice and purpose |
|---|---|
| Build and runtime | Java 21 LTS, Spring Boot and the Maven Wrapper provide a consistent build across local development and CI. |
| HTTP | Spring MVC controllers validate request DTOs with Jakarta Bean Validation. Response DTOs control which fields leave the service. Central exception handling returns Problem Details. |
| Security | Spring Security verifies signed JWTs. BCrypt protects passwords. Services check current roles and ticket ownership on each operation. |
| Business logic | Services own transaction boundaries, workflow transitions and access checks. Use constructor injection. |
| Storage | Spring Data JPA repositories query PostgreSQL. Flyway versions schema changes and Hibernate validates mappings at startup. |
| Operations | Docker Compose runs local services. Actuator distinguishes process liveness from database readiness. Keep secrets outside Git. |
| Quality | JUnit Jupiter and Mockito cover business rules. PostgreSQL Testcontainers exercise migrations, constraints and transactions. GitHub Actions should run verification for pull requests. |
| API discovery | OpenAPI describes operations, schemas and errors. Swagger UI supports local exploration. |

## Roles and visibility

| Action | Customer | Agent | Admin |
|---|---|---|---|
| Create a ticket and view own profile | Yes | Yes | Yes |
| Read tickets and participate in conversations | Own tickets | All | All |
| Edit title and description | Own open tickets | All | All |
| Assign, change status or priority, view dashboard | No | Yes | Yes |
| Delete tickets, list users or change roles | No | No | Yes |

Ownership follows the original creator, even after reassignment. Apply visibility before filtering, counting and pagination. Public registration creates customers. Provision the first administrator offline. See [authentication](specs/03-authentication.md) and [user management](specs/04-user-management.md).

## Data model

```mermaid
erDiagram
    USERS ||--o{ TICKETS : creates
    USERS o|--o{ TICKETS : handles
    USERS ||--o{ COMMENTS : writes
    TICKETS ||--o{ COMMENTS : contains
```

Each row has a UUID primary key and a creation timestamp with time zone.

- **Users** store a name, unique normalized email, password hash and role.
- **Tickets** store a title, description, status, priority, required creator, optional assignee and last modification time.
- **Comments** store plain text, a required author and a ticket reference. Order by creation time and then UUID to break ties.

Referenced users are protected from deletion. Deleting a ticket permanently deletes its comments. Revisit retention before introducing audit or compliance requirements. See the [database specification](specs/02-database.md) and [Flyway migrations](../src/main/resources/db/migration).

## Ticket lifecycle

```mermaid
flowchart LR
    OPEN --> IN_PROGRESS --> RESOLVED --> CLOSED
    RESOLVED -->|Reopen| OPEN
    CLOSED -->|Reopen| OPEN
```

Priorities are LOW, MEDIUM, HIGH and CRITICAL. New tickets default to MEDIUM. Assignment and priority changes are independent of status. Reopening retains the assignee. Comments remain available after closure. Dashboard workloads count OPEN and IN_PROGRESS tickets.

## Planned API

Business routes share the `/api/v1` prefix. Use bearer authentication except for registration and login.

| Feature | Operations |
|---|---|
| [Authentication](specs/03-authentication.md) | POST `/auth/register`, POST `/auth/login`, GET `/auth/me` |
| [Administration](specs/04-user-management.md) | GET `/users`, PATCH `/users/{id}/role` |
| [Tickets](specs/05-ticket-management.md) | POST and GET `/tickets`, GET, PUT and DELETE `/tickets/{id}` |
| [Workflow](specs/06-ticket-workflow.md) | PATCH `/tickets/{id}/assign`, `/tickets/{id}/status` or `/tickets/{id}/priority` |
| [Comments](specs/07-comments.md) | GET and POST `/tickets/{id}/comments` |
| [Search](specs/08-search-filtering.md) | GET `/tickets?q=dashboard&priority=HIGH&assignedTo=unassigned&page=0&size=10` |
| [Reporting](specs/09-dashboard.md) | GET `/dashboard/stats` |

Example request for `POST /api/v1/tickets`

```json
{
  "title": "Unable to access dashboard",
  "description": "Dashboard returns a 500 error after login.",
  "priority": "HIGH"
}
```

Expect HTTP 201 with a Location header pointing to the ticket. The [response example](specs/05-ticket-management.md) includes the generated ID, authenticated creator, OPEN status, null assignee and timestamps.

## Original delivery plan

The initial estimate was 11 development days for one developer. These estimates describe the original plan and may change with scope and review time.

| Phase | Deliverable | Estimated days |
|---|---|---:|
| 1 | [Foundation](specs/01-project-foundation.md), build, Compose and health endpoint | 1 |
| 2 | Database migrations, entities and repositories | 1 |
| 3 | Registration, login, JWT and role permissions | 2 |
| 4 | Ticket creation, retrieval, edits and deletion | 2 |
| 5 | Comments, assignment and workflow transitions | 1 |
| 6 | Search, filters, sorting, pagination and reporting | 1 |
| 7 | Validation, error handling, OpenAPI and Swagger UI | 1 |
| 8 | [End-to-end verification, CI and container delivery](specs/10-deployment.md) | 2 |

The first milestone is a reproducible build that starts, connects to PostgreSQL, applies migrations, reports healthy and passes integration tests. The detailed task breakdown places migrations in phase 2 and Swagger UI in phase 7. See the [README](../README.md) for current startup commands.

## Possible improvements after the MVP

These ideas are candidates for separate specifications. Each has a decision to settle before implementation.
The [React integration backlog](REACT-BACKLOG.md) records priorities, open decisions and acceptance criteria for the web client.

| Improvement | Design question |
|---|---|
| File attachments | Which file types, size limits, scanning and download permissions are required? |
| Email notifications | Which events should notify each participant, and how can recipients opt out? |
| Categories and tags | Who maintains the vocabulary and how should filters combine tags? |
| SLA tracking and escalation | Which business hours and priority rules determine deadlines? |
| Ticket activity history | Which events must be retained, who may view them and what happens after deletion? |
| Real-time notifications | How should clients reconnect and recover missed events without disclosing other tickets? |
| React frontend | Which customer and staff workflows should the first screens support? |
