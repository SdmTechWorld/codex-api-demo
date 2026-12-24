# 04 · Users and permissions

Tasks P3-01, P3-05

A user response contains only id, name, email, role and createdAt. Staff means AGENT or ADMIN. Ownership means the authenticated user created the ticket.

| Operation | CUSTOMER | AGENT | ADMIN |
|---|---|---|---|
| Create ticket, read own profile | Yes | Yes | Yes |
| Read tickets and comments, add comments | Own | All | All |
| Edit title and description | Own OPEN | All | All |
| Assign, change status or priority | No | Yes | Yes |
| View dashboard | No | Yes | Yes |
| Delete tickets, list users, change roles | No | No | Yes |

## Administration

Provision the first administrator through an explicit offline command with credentials supplied securely at runtime. Hash the password as for registration. Run atomically and refuse if an admin already exists or the email is taken. Never expose bootstrap over HTTP.

- GET /users returns 200 with a [page](08-search-filtering.md) of users ordered by id ascending.
- PATCH /users/{id}/role accepts only `{"role":"AGENT"}` or another listed role. Return 200 with the updated user or 404 for an unknown ID.
- Return 409 if the change removes the last admin or moves an assigned agent out of AGENT. Require reassignment or unassignment first. Serialize competing changes to preserve these rules.

## Acceptance criteria

1. Repeating bootstrap cannot create another admin. Customers and agents receive 403 on both admin routes.
2. A promoted customer can access staff routes on the next request. Demotion removes access even with an existing token.
3. Concurrent demotions leave at least one admin. A blocked role change preserves all assignments.
