# Ticket Manager contributor guide

These instructions apply throughout the repository.

## Working on a task

- Read README.md and docs/TASKS.md. Use the task IDs when discussing scope.
- Start with the [feature index](docs/specs/README.md). Read the relevant spec when present. Flag conflicts and unresolved permissions before implementing affected behavior.
- Keep changes focused on the requested task. Check off tasks only after verifying their acceptance criteria. Update documentation when commands or API contracts change.

## Implementation

- Use Java 21, Spring Boot and the Maven Wrapper. Organize code under com.sdmtechworld.ticketmanager by feature (auth, user, ticket, comment, dashboard).
- Keep HTTP mapping and validated DTOs in controllers, business rules and transaction boundaries in services, and persistence in repositories. Use constructor injection.
- Use /api/v1 for business endpoints. Keep persistence entities and password hashes out of responses.
- Derive identity from the authenticated principal. Enforce role and resource ownership on every operation, including list queries and comments. Never accept a role from public registration.
- Store credentials outside Git. Never log passwords, tokens or secret values.
- Use versioned Flyway migrations for PostgreSQL. Add a migration for schema changes and preserve applied migrations.

## Verification

- Run ./mvnw verify from the repository root, or ./scripts/cloud-mvn verify in the managed cloud workspace.
- Mirror production packages under src/test/java. Test business rules with JUnit and cover HTTP behavior, invalid input and denied access. Use PostgreSQL Testcontainers once persistence is added.
- Report checks run and any failures or skipped checks. Preserve unrelated user changes.
