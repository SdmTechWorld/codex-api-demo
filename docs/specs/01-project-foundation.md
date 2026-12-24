# 01 · Project foundation

Tasks P1-01, P1-02, P1-03, P1-04, P1-05

Developers should be able to verify a clean checkout without installing Maven globally.

- Use JDK 21, the checked-in Maven Wrapper, Spring Boot MVC and Actuator. Keep business packages under `com.sdmtechworld.ticketmanager`.
- Run `./mvnw verify` or the [cloud equivalent](../../README.md). Run the packaged jar on port 8080. The current scaffold needs no database.
- Introduce a Compose service named `db` using PostgreSQL 17 with a pinned patch version, a named data volume and a `pg_isready` health check. Bind local port 5432 to loopback only.
- Document POSTGRES_DB, POSTGRES_USER and POSTGRES_PASSWORD in .env.example. Keep real values in ignored local configuration. Pass credentials to Spring via environment variables. Use localhost for local development and db inside Compose.
- Once persistence lands, include database connectivity in readiness. Keep liveness independent of the database. Expose health status without internal details.

## Acceptance criteria

1. A clean build runs an HTTP test on a random port. The jar returns 200 and status UP at GET /actuator/health.
2. Starting the database twice preserves existing rows. Missing required configuration produces an actionable error without printing secrets.
3. After persistence is enabled, losing the database makes readiness return 503 while liveness remains UP.
