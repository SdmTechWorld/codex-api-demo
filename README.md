# Ticket Manager API

Java 21 and Spring Boot 4.1.4. The initial application serves a health endpoint.
Ticket functionality and PostgreSQL are planned in the [task list](docs/TASKS.md).

See the [feature specifications](docs/specs/README.md) for proposed API contracts and acceptance criteria.

## Run locally

Install JDK 21. The Maven Wrapper downloads Maven and dependencies on first use.

```sh
./mvnw verify
java -jar target/ticket-manager-0.0.1-SNAPSHOT.jar
```

On Windows use `mvnw.cmd`. In another terminal run
`curl -fsS http://localhost:8080/actuator/health` and check that the response contains `"status":"UP"`.
Stop the server with Ctrl+C. No database or secrets are needed yet.

## Cloud workspace

If the home directory is read-only and Maven requires the cloud proxy, use
`./scripts/cloud-mvn verify` in place of `./mvnw verify`. It stores Maven
downloads under /workspace/.m2 and uses the host and port from HTTPS_PROXY.

See [AGENTS.md](AGENTS.md) for development conventions.
