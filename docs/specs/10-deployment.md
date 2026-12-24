# 10 · Build, delivery and end-to-end verification

Tasks P8-01, P8-02, P8-03, P8-04, P8-05

## Pull request checks

Run GitHub Actions on pull requests with JDK 21 and Docker. Execute `./mvnw -B verify` against disposable PostgreSQL Testcontainers. Fail on compilation errors, missing required suites or failing tests. Upload Surefire and Failsafe reports even on failure. Use isolated test credentials.

## Packaging and startup

Package the verified jar in a Java 21 runtime image running as a non-root user. Exclude credentials and local configuration from image layers. Compose starts db before api and waits for database health. Supply database and JWT configuration at runtime. Expose the API on port 8080 and keep production database access private.

## Acceptance criteria

1. On a clean installation, run `docker compose up --build -d --wait`. Confirm GET /actuator/health/readiness returns 200 and UP after migrations.
2. Bootstrap an admin, register two customers and an agent candidate, then promote the candidate. Create a ticket as customer A. Verify customer B cannot retrieve it or post comments.
3. Assign the agent, start work, exchange comments, resolve, close and reopen. Check dashboard totals and assignment.
4. Run `docker compose down` then `docker compose up -d --wait`. Sign in again and verify the same ticket and comments remain. Stop with `docker compose down` preserving the volume.
5. Document how to inspect service status and sanitized logs for failed health checks, migration errors or missing settings.
