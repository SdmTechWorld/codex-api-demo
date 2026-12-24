# 02 · PostgreSQL persistence

Tasks P2-01, P2-02, P2-03, P2-04, P2-05

Use Spring Data JPA, the PostgreSQL driver and Flyway with PostgreSQL support. Run versioned SQL from src/main/resources/db/migration before Hibernate schema validation. Never edit applied migrations.

## Schema

Each table has a UUID primary key `id` and a required timestamptz `created_at`. All fields are required unless marked nullable.

| Table | Additional columns | Constraints |
|---|---|---|
| users | name, email, password_hash, role | Unique trimmed lowercase email. Role in CUSTOMER, AGENT, ADMIN |
| tickets | title, description, status, priority, created_by, assigned_to (nullable), updated_at (timestamptz) | Both user IDs reference users. Restrict user deletion. Check [workflow enums](06-ticket-workflow.md) |
| comments | ticket_id, author_id, content | Reference tickets with ON DELETE CASCADE and users with restricted deletion |

Use text for strings and UUIDs for references. Enforce nonblank text and the field limits in the corresponding feature contracts. Index tickets by creator and creation time, assignee and status, and status and priority. Index comments by ticket_id, created_at and id.

## Acceptance criteria

1. Run migrations twice against a PostgreSQL Testcontainer matching Compose. The second run applies zero migrations and retains fixture data.
2. Verify duplicate normalized emails, unknown roles, invalid priorities and orphan comments fail. An unassigned ticket succeeds.
3. Deleting one ticket removes only its comments. A failed multi-write transaction leaves all original rows intact.
