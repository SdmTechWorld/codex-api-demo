# Ticket Manager API

Java 21 and Spring Boot 4.1.4. The initial application serves a health endpoint.
Ticket functionality and Spring database integration are planned in the [task list](docs/TASKS.md).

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

## Local PostgreSQL

With Docker Compose v2 installed, set POSTGRES_DB, POSTGRES_USER and POSTGRES_PASSWORD
in your shell or an ignored .env file. Use a unique local password. Run
`docker compose up -d --wait db` to start PostgreSQL on 127.0.0.1:5432.
Run `docker compose down` to stop it and retain the data. Initialization
settings apply only when the data volume is empty.

With port 5432 free, run `./scripts/test-db` using a POSIX shell and OpenSSL.
It creates a temporary Compose project, verifies persistence across container
recreation and removes its own volume on exit.
