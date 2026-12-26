# Ticket Manager API

Java 21 and Spring Boot 4.1.4. The initial application serves a health endpoint.
Track ticket features and database migrations in the [task list](docs/TASKS.md).
See the [React integration backlog](docs/REACT-BACKLOG.md) for planned API changes and related frontend tasks.

Start with the [original design and future improvements](docs/DESIGN.md) and the [contributor workflow](AGENTS.md).
See the [feature specifications](docs/specs/README.md) for proposed API contracts and acceptance criteria.

## Run locally

Install JDK 21 and start Docker. Verification uses Testcontainers to launch
an isolated PostgreSQL 17.12 instance with a test-only Flyway migration.
No Compose database or local credentials are required for the tests.
The Maven Wrapper downloads Maven and dependencies on first use.

```sh
./mvnw verify
java -jar target/ticket-manager-0.0.1-SNAPSHOT.jar
```

On Windows use `mvnw.cmd`. In another terminal run
`curl -fsS http://localhost:8080/actuator/health` and check that the response contains `"status":"UP"`.
Stop the server with Ctrl+C. The default profile serves health checks without a database.

## Pull request checks

[GitHub Actions](.github/workflows/verify.yml) runs `./mvnw -B verify` on
Ubuntu with Temurin 21 and Docker. PostgreSQL Testcontainers and generated
test signing keys keep the tests independent of deployment credentials.

After Maven succeeds, `python3 scripts/check_reports.py` checks the required
suite names against Surefire and Failsafe XML. Update `REQUIRED` when adding
a mandatory suite or renaming one. A missing, empty, skipped or failing
required suite fails verification. Run `python3 -B -m unittest discover -s scripts`
to test the checker.

Download `maven-test-reports` from the Actions run summary to inspect any
reports produced, including on failed runs. If compilation fails before tests
start, use the build log instead.

## Cloud workspace

If the home directory is read-only and Maven requires the cloud proxy, use
`./scripts/cloud-mvn verify` in place of `./mvnw verify`. It stores Maven
downloads under /workspace/.m2 and uses the host and port from HTTPS_PROXY.

See [AGENTS.md](AGENTS.md) for development conventions.

## Run the API and PostgreSQL in Compose

Copy [.env.example](.env.example) to an ignored `.env` if needed. Set a
unique database password and a stable `JWT_SIGNING_KEY` generated with
`openssl rand -base64 32`. Keep the key private. Compose passes it only
to the API at runtime.

With JDK 21, Docker Compose v2 and port 8080 available, run from the repository root:

```sh
./mvnw -B clean verify
docker compose up --build -d --wait
curl -fsS http://localhost:8080/actuator/health/readiness
```

The image copies the verified JAR from `target/`. Repeat verification and
rebuild after source changes. The Java 21 runtime runs as UID 10001.
Compose waits for PostgreSQL to accept TCP connections before starting
the API with the `compose` profile. Readiness returns HTTP 200 and
`{"status":"UP"}` after migrations and database checks. Only the API
publishes a host port. Use `docker compose down` to retain the database volume.

To check the image separately after verification, stop any service using
port 8080 and run `./scripts/test-api-image` with curl and OpenSSL installed.
It creates a temporary Compose project with generated credentials, checks
the JVM, runtime user, database isolation and API readiness, then removes
its own containers, image and volume.

### Smoke-test a fresh deployment

After Maven verification, free port 8080 and run `./scripts/test-compose`
from a Linux or macOS terminal with Python 3 and `pexpect` installed
(`python3 -m pip install pexpect` in a virtual environment). The test uses
a separate Compose project, generated credentials and a fresh database.
It does not load your project `.env`.

The test checks readiness, provisions an administrator, promotes an agent,
and verifies that a second customer cannot read or comment on the owner's
ticket. It checks assignment, comments, resolution, closure, reopening and
dashboard counts. After recreating both containers, it signs in again and
compares the complete ticket and ordered comments. It verifies the volume
survives shutdown before removing its disposable project, including test data.

### Stop and resume your stack

```sh
docker compose down
docker compose up -d --wait
docker compose ps
curl -fsS http://localhost:8080/actuator/health/readiness
```

Use the same Compose project name, database settings and signing key.
`down` retains the named PostgreSQL volume. **Avoid `down -v` on a stack
whose data you need.** After restart, sign in again and read the previous
ticket with `GET /api/v1/tickets/{id}` and its conversation with
`GET /api/v1/tickets/{id}/comments` using the same bearer token. Run
`docker compose down` when finished.

### Diagnose startup failures

Run `docker compose config -q` to check required database settings without
printing the resolved configuration. Check `docker compose ps -a` for
exited or unhealthy services. The following log summary prints only fixed
diagnostic labels, excluding raw messages and credentials.

```sh
docker compose logs --no-color --tail=200 db api 2>&1 | awk '
  /ready to accept connections/ {print "PostgreSQL ready"}
  /authentication failed/ {print "Database authentication failed"}
  /JWT_SIGNING_KEY/ {print "Check signing key"}
  /FlywayValidateException|Migration .* failed|checksum mismatch/ {print "Check migrations"}
  /Connection refused|Unable to obtain connection/ {print "Check database connectivity"}
  /Started TicketManagerApplication/ {print "API started"}
'
```

- **Database unhealthy** — run `docker compose exec db sh -c 'pg_isready -h 127.0.0.1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'`.
  Check the original volume credentials. Changing `.env` does not reset
  an initialized database password.
- **API unhealthy** — compare `/actuator/health/liveness` with
  `/actuator/health/readiness`. If only readiness fails, check database
  connectivity. If the API exited, verify the Base64 signing key decodes
  to at least 32 bytes and the database settings match. Recreate the
  services with `docker compose up -d --wait` after configuration changes.
- **Migration failure** — inspect the Flyway error privately, confirm the
  image and database versions, and restore the original applied migration
  files. Back up the database before a corrective migration. Reverify the
  JAR and rebuild the image. Never share raw logs or resolved Compose settings.

## Local PostgreSQL

Copy [.env.example](.env.example) to an ignored `.env` file if you don't already
have one. Set a unique local password and review the database and user names.
Docker Compose v2 reads this file automatically. Run
`docker compose -f compose.yaml -f compose.local.yaml up -d --wait db`
to publish PostgreSQL on 127.0.0.1:5432 for a host JVM or IDE. This
database-only command does not require a signing key.
Run `docker compose down` to stop it and retain the data. Initialization
settings apply only when the data volume is empty.

With port 5432 free, run `./scripts/test-db` using a POSIX shell and OpenSSL.
It creates a temporary Compose project, verifies persistence across container
recreation and removes its own volume on exit.

## Spring database profiles

The default profile still runs without credentials. To use a database profile,
set POSTGRES_DB, POSTGRES_USER and POSTGRES_PASSWORD in the Java process
environment, for example in your IDE run configuration. Match the values in
`.env`. Spring does not automatically load Compose's `.env` file.

| SPRING_PROFILES_ACTIVE | Run Java from | PostgreSQL host and port |
|---|---|---|
| local | Host machine or IDE | localhost:5432 |
| compose | Container on the Compose network | db:5432 |

Select only one database profile. The web API also requires JWT_SIGNING_KEY
in the Java process environment. Use a separate secret per environment with
at least 32 random bytes encoded as standard Base64. For a temporary local
key in a POSIX shell, run `export JWT_SIGNING_KEY="$(openssl rand -base64 32)"`.
Keep a stable key in a secret manager for shared deployments. Replacing the
key invalidates outstanding tokens. The offline administrator command and
default health profile require no signing key.

With those variables exported, run
`java -jar target/ticket-manager-0.0.1-SNAPSHOT.jar --spring.profiles.active=local`
on the host after starting PostgreSQL. The local and compose profiles connect
to PostgreSQL at startup. Flyway manages migrations in
`src/main/resources/db/migration` and Hibernate validates the schema.
V1 creates the users table. Callers must trim and lowercase email addresses
before writing them. PostgreSQL rejects noncanonical and duplicate values.
V2 creates tickets with optional assignees and indexes for listing and reporting.
PostgreSQL sets both timestamps on insert and advances updated_at on row changes.
V3 indexes comments by ticket, creation time and UUID. Deleting a ticket
removes its comments. Users referenced as authors cannot be deleted.

Check `/actuator/health/readiness` for database availability. If PostgreSQL
goes offline, readiness returns HTTP 503 while `/actuator/health/liveness`
continues to report process health.

## Explore the local API

Follow the [curl walkthrough](docs/API.md) to create a ticket, filter results,
page through matches and diagnose errors.

Start the application with the `local` profile as described above. Open
[Swagger UI](http://localhost:8080/swagger-ui/index.html) or download the
[OpenAPI contract](http://localhost:8080/v3/api-docs). The documentation
routes are public in local development only. Other profiles disable them.

1. Use **Try it out** on `POST /api/v1/auth/register` with a new local account.
   Use a password of at least 12 characters and at most 72 UTF-8 bytes.
2. Execute `POST /api/v1/auth/login` with the same email and password.
3. Copy only the returned `accessToken` into **Authorize**. Swagger UI adds
   the bearer prefix. Sign in again when the token expires.
4. Create a ticket with `POST /api/v1/tickets`. Try the list endpoint with
   `status=OPEN` and `assignedTo=unassigned`. The operation summaries describe
   which roles can access each route.

Swagger UI executes real requests against the local database. Use test data.

## Provision the first administrator

For a running Compose stack, use an interactive terminal and the internal
database hostname. This override applies only to the bootstrap process.

```sh
docker compose exec api sh -c '
  export SPRING_DATASOURCE_URL="jdbc:postgresql://db:5432/$POSTGRES_DB"
  exec java -jar /app/ticket-manager.jar bootstrap-admin
'
```

For a host JVM, start [local PostgreSQL](#local-postgresql) and export
the three database variables described above.
Check that they point to the intended database. From a trusted interactive
terminal on the database host, run the packaged application once.

```sh
java -jar target/ticket-manager-0.0.1-SNAPSHOT.jar bootstrap-admin
```

The command uses the local profile and exits without starting an HTTP server.
Enter a name, email and password at the prompts. The password prompt hides
input. Use at least 12 characters and at most 72 UTF-8 bytes. Keep the
password out of command arguments, environment files and shell history.

The command trims the name, normalizes the email and stores a salted BCrypt
hash. It refuses to overwrite any existing account or create a second initial
administrator. Concurrent attempts are serialized inside PostgreSQL. A
nonzero exit indicates failure. Normal application startup never provisions
accounts. See the [role matrix](docs/specs/04-user-management.md) for access
rules and resource ownership requirements.

## Request validation

Send one JSON object per write request. Duplicate keys, trailing JSON values,
unknown fields and invalid field types return 400. Only the assignment
endpoint accepts an explicit null, to clear `assignedTo`.

Use full UUIDs with hexadecimal groups of 8-4-4-4-12 digits. Uppercase and
lowercase hex digits are accepted. Malformed identifiers return 400. A
well-formed identifier can still refer to a missing or hidden resource (404).

See the [validation checklist](docs/specs/README.md#request-validation-checklist)
for endpoint-specific rules and regression coverage.

## API errors

API errors use RFC 9457 Problem Details with `Content-Type: application/problem+json`.
The response includes `type`, `title`, `status`, `detail` and the request path
in `instance`. Field validation adds an `errors` array with `field` and
`message` entries. See the [error example](docs/specs/README.md#shared-api-contract).

Clients should use the HTTP status to distinguish invalid input (400),
authentication failures (401), insufficient permissions (403), missing or
hidden resources (404) and conflicts (409). Unexpected server errors return
500 with a generic message. Responses omit rejected values, query strings,
SQL and stack traces.

## Customer registration

With PostgreSQL running, start the API using the local or compose profile.
Send JSON to `POST /api/v1/auth/register` with exactly three string fields.

| Field | Rules |
|---|---|
| name | 1–100 characters after trimming |
| email | Valid address of at most 254 characters, trimmed and lowercased |
| password | At least 12 characters, at most 72 UTF-8 bytes, nonblank. Spaces are preserved. |

A successful request returns HTTP 201 with id, name, email, role and createdAt.
The role is always CUSTOMER. Invalid input, including a supplied role, returns
400. A duplicate normalized email returns 409 even for simultaneous requests.
Registration does not issue a token. See the [authentication contract](docs/specs/03-authentication.md).

## Login

Send `POST /api/v1/auth/login` with a JSON object containing only email and
password strings. The API normalizes email and preserves password whitespace.
Use HTTPS outside local development. A successful response has HTTP 200 and
`Cache-Control: no-store`.

```json
{"accessToken":"<signed JWT>","tokenType":"Bearer","expiresIn":900}
```

The HS256 token uses the account UUID as subject, issuer `urn:ticket-manager:auth`
and audience `ticket-manager-api`. Sign in again after 15 minutes. Unknown
accounts and incorrect passwords receive the same HTTP 401 problem response.
Malformed requests receive 400. Keep tokens out of logs.

## Authenticated requests

Send the access token from login in the `Authorization: Bearer <accessToken>`
header on each request. The API uses no login session. Registration and login
accept public POST requests, and Actuator health checks remain public.

`GET /api/v1/auth/me` returns HTTP 200 with the current account's id, name,
email, role and createdAt. The API reads the user and role from PostgreSQL on
each authenticated request, so changes take effect with the same token.

A missing, invalid or expired token, or a deleted account, returns 401 with a
Bearer challenge. An authenticated caller without the required role receives
403. Both use `application/problem+json`. See the [permissions matrix](docs/specs/04-user-management.md).

## Administrator user management

Both endpoints require an administrator bearer token. Customers and agents
receive HTTP 403. Each response exposes only the public user fields.

- `GET /api/v1/users?page=0&size=20` lists users by ascending UUID. The
  zero-based page defaults to 0 and size defaults to 20 (range 1–100).
  The response includes items, page, size, totalElements and totalPages.
- `PATCH /api/v1/users/{id}/role` accepts a JSON object such as
  `{"role":"AGENT"}` and returns the updated profile. Valid roles are
  CUSTOMER, AGENT and ADMIN. Changes take effect on the next request.

An invalid request returns 400 and an unknown user ID returns 404.
A change that would remove the last administrator or move an assigned
agent to a different role returns 409. Reassign or unassign all tickets
before changing that agent's role.

## Create a ticket

Any authenticated user can send `POST /api/v1/tickets` with a bearer token
and a JSON body.

```json
{
  "title": "Dashboard unavailable",
  "description": "The dashboard returns HTTP 500.",
  "priority": "HIGH"
}
```

Title and description are required and limited to 150 and 5,000 Unicode
code points respectively after trimming. Omit priority for MEDIUM or provide
LOW, MEDIUM, HIGH or CRITICAL. The API rejects client-supplied ownership,
assignment and status fields.

A successful request returns HTTP 201 and `Location: /api/v1/tickets/{id}`.
The [response](docs/specs/05-ticket-management.md) identifies the caller as
creator. The ticket starts OPEN and unassigned, with matching timestamps.
Invalid input returns 400 and missing or invalid credentials return 401.

## Read tickets

Use a bearer token for both endpoints. Customers see tickets they created,
even after assignment. Agents and administrators see all tickets.

- `GET /api/v1/tickets?page=0&size=20` lists visible tickets newest first,
  breaking ties by ascending UUID. The response includes `items`, `page`,
  `size`, `totalElements` and `totalPages`. Totals count only visible tickets.
  Page numbering starts at 0 and size defaults to 20 (range 1–100).
  Use `q` to search the title or description, for example
  `GET /api/v1/tickets?q=dashboard&page=0&size=10`. Search matches a literal
  substring regardless of case. Encode a percent sign as `%25`. Both percent
  signs and underscores match literally. Supply 1–100 Unicode code points
  after trimming. Counts include only visible matches. Invalid, unknown or
  repeated parameters return 400.
- `GET /api/v1/tickets/{id}` follows the creation response's `Location`.
  A malformed UUID returns 400. Missing and hidden tickets both return 404.

### Sort and page tickets

`GET /api/v1/tickets?status=OPEN&sort=updatedAt,desc&page=0&size=10`
returns the first ten visible open tickets ordered by most recent update.

Use one `sort` parameter with `createdAt`, `updatedAt` or `title`, a comma,
and `asc` or `desc`. The default is `createdAt,desc`. Equal values always
use ascending ticket UUIDs, even for descending sorts. Unsupported fields,
directions and repeated parameters return 400.

Pages start at 0 and size defaults to 20 (1–100). A page beyond the last
returns 200 with empty `items` and the totals for all visible matches.
Offsets above 2,147,483,647 return 400.

### Filter tickets

`GET /api/v1/tickets?q=dashboard&status=OPEN&priority=HIGH&assignedTo=unassigned`
returns visible, open, high-priority tickets with no assignee and “dashboard”
in the title or description. Each supplied condition must match.

| Parameter | Accepted values |
|---|---|
| `status` | `OPEN`, `IN_PROGRESS`, `RESOLVED`, `CLOSED` |
| `priority` | `LOW`, `MEDIUM`, `HIGH`, `CRITICAL` |
| `assignedTo` | An agent UUID or `unassigned` |

Omit a filter to include all values. Use each parameter at most once.
Invalid values return 400. A valid UUID with no visible matches returns an
empty page. Filters apply before pagination and counting.

## Edit a ticket

Send `PUT /api/v1/tickets/{id}` with a bearer token and both text fields.
The same trimming and length limits apply as for creation.

```json
{"title":"Login timeout","description":"The login page times out after 30 seconds."}
```

Customers can edit their own OPEN tickets. Other states return 403 for the
owner. Hidden and missing tickets return 404. Agents and administrators can
edit any ticket in any state. Extra fields, including priority and status,
return 400 for every role.

A successful edit returns 200 with the saved ticket. Changing either field
advances `updatedAt`. Repeating the same edit leaves the timestamp unchanged.

## Delete a ticket

An administrator can send `DELETE /api/v1/tickets/{id}` with a bearer token
for a ticket in any state. This permanently removes the ticket and all its
comments in one transaction. Other tickets, their comments and user accounts
remain intact. There is no restore endpoint.

Success returns 204 with an empty body. A later GET or admin DELETE returns
404. An invalid UUID returns 400 for administrators. Missing or invalid
credentials return 401. Customers and agents receive 403 regardless of
whether the ticket exists or who created it.

## Assign a ticket

Agents and administrators can send `PATCH /api/v1/tickets/{id}/assign`
with a bearer token in any ticket state. Supply exactly one field.

```json
{"assignedTo":"550e8400-e29b-41d4-a716-446655440000"}
```

Use an agent's UUID to assign or replace the current agent. Send
`{"assignedTo":null}` to clear the assignment. Success returns 200 and
the saved ticket. Only `assignedTo` and `updatedAt` can change. Repeating
the same assignment preserves the timestamp.

Missing fields, extra fields and malformed IDs return 400. Missing or invalid
credentials return 401 and customers receive 403. An unknown ticket or user
returns 404. A customer or administrator as the target returns 409.

## Change ticket status

Agents and administrators can send `PATCH /api/v1/tickets/{id}/status`
with a bearer token and exactly one field.

```json
{"status":"IN_PROGRESS"}
```

Follow `OPEN → IN_PROGRESS → RESOLVED → CLOSED`. To reopen a RESOLVED or
CLOSED ticket, send `{"status":"OPEN"}`. The assignee and priority stay
unchanged. Success returns 200 with the saved ticket. Repeating the current
status preserves `updatedAt`.

An unknown status or malformed request returns 400. A known status that
would violate the workflow returns 409. Missing or invalid credentials
return 401, customers receive 403 and a missing ticket returns 404 for staff.

## Change ticket priority

Agents and administrators can send `PATCH /api/v1/tickets/{id}/priority`
with a bearer token in any ticket state. Send exactly one field.

```json
{"priority":"HIGH"}
```

Use `LOW`, `MEDIUM`, `HIGH` or `CRITICAL` with the exact capitalization shown.
Success returns 200 with the saved ticket. Only the priority and `updatedAt`
change. Repeating the current priority preserves the timestamp.

Missing, null or unknown priorities and extra fields return 400. Missing or
invalid credentials return 401. Customers receive 403 even on their own
tickets. Staff receive 404 for a missing ticket.

## Add a ticket comment

Ticket creators, agents and administrators can send
`POST /api/v1/tickets/{id}/comments` with a bearer token, even after closure.

```json
{"content":"The issue still occurs after signing in again."}
```

Supply only `content`. The API trims surrounding whitespace and accepts
1–2,000 Unicode code points of plain text, preserving internal line breaks.
Success returns 201 with `id`, `ticketId`, `authorId`, `content` and `createdAt`.
The ticket ID comes from the URL, the author from the authenticated account
and the timestamp from PostgreSQL. Posting leaves the ticket unchanged.

Invalid content, extra fields and malformed IDs return 400. Missing or
invalid credentials return 401. Missing and hidden tickets both return 404.

## List ticket comments

Send `GET /api/v1/tickets/{id}/comments?page=0&size=20` with a bearer token.
Ticket creators, agents and administrators can read the conversation even
after closure. Comments appear oldest first, with ascending UUIDs breaking ties.

The response contains `items`, `page`, `size`, `totalElements` and `totalPages`.
Totals cover only this ticket. An empty conversation or a page beyond the
last returns 200 with an empty `items` array.

Pages start at 0. Size defaults to 20 and accepts 1–100. Invalid, repeated
or unknown parameters return 400. Missing or invalid credentials return
401. Missing and hidden tickets return 404 without revealing comment counts.

## Dashboard statistics

Agents and administrators can send `GET /api/v1/dashboard/stats` with a bearer
token. The dashboard counts every existing ticket, including resolved and
closed tickets. Each breakdown sums to `total` and includes zero counts.

Only OPEN and IN_PROGRESS tickets count as active. `unassignedActive` counts
active tickets without an assignee. `workloads` lists every current agent in
ascending UUID order, including agents with zero active tickets. The list is
empty when there are no agents. All counts use the same database snapshot.

```json
{
  "total": 3,
  "byStatus": {"OPEN": 1, "IN_PROGRESS": 1, "RESOLVED": 0, "CLOSED": 1},
  "byPriority": {"LOW": 1, "MEDIUM": 1, "HIGH": 1, "CRITICAL": 0},
  "unassignedActive": 1,
  "workloads": [{"agentId": "52279a41-acf6-46dd-ab13-a3ad45ce5021", "active": 1}]
}
```

The endpoint accepts no query parameters (400). Missing or invalid credentials
return 401. Customers receive 403.
