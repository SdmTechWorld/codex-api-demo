# Ticket Manager API walkthrough

Start the [local application](../README.md#spring-database-profiles). Run the Bash
blocks in order in one terminal with curl, jq and OpenSSL installed. Each run
creates a customer and a ticket in your local database. Use disposable data.

## Register and sign in

Only registration and login are public under `/api/v1`. Registration returns
201. Login returns 200. Keep the access token private and repeat login if it expires.

```bash
api=http://localhost:8080/api/v1
credentials=$(jq -nc --arg email "demo-$(openssl rand -hex 6)@example.org" \
  --arg password "$(openssl rand -hex 20)" '{email:$email,password:$password}')
jq '. + {name:"Demo Customer"}' <<<"$credentials" |
  curl -fsS -H 'Content-Type: application/json' -d @- "$api/auth/register"
token=$(curl -fsS -H 'Content-Type: application/json' -d @- "$api/auth/login" \
  <<<"$credentials" | jq -er '.accessToken')
auth="Authorization: Bearer $token"
```

## Create and read a ticket

```bash
ticket=$(curl -fsS -H "$auth" -H 'Content-Type: application/json' \
  -d '{"title":"Dashboard unavailable","description":"Dashboard returns HTTP 500.","priority":"HIGH"}' \
  "$api/tickets")
id=$(jq -er '.id' <<<"$ticket")
curl -fsS -H "$auth" "$api/tickets/$id" | jq .
```

Creation returns 201 and a `Location` header pointing to `/api/v1/tickets/{id}`.
The GET returns 200 with the [ticket fields](specs/05-ticket-management.md).
The server sets the creator from the token, opens the ticket and leaves it
unassigned. Omit priority to use `MEDIUM`.

## Filter and page through tickets

```bash
query='q=dashboard&status=OPEN&priority=HIGH&assignedTo=unassigned&sort=updatedAt,desc&size=10'
first=$(curl -fsS -H "$auth" "$api/tickets?$query&page=0")
second=$(curl -fsS -H "$auth" "$api/tickets?$query&page=1")
jq . <<<"$first"
jq . <<<"$second"
```

The first page contains the ticket above. With just that one match, the second
request still returns 200 and preserves the totals.

```json
{"items":[],"page":1,"size":10,"totalElements":1,"totalPages":1}
```

Run these assertions to check the ID and page boundaries. Each prints
`true` on success and exits with a nonzero status on failure.

```bash
jq -e --arg id "$id" '.page == 0 and [.items[].id] == [$id]' <<<"$first"
jq -e '.page == 1 and .size == 10 and .items == [] and
       .totalElements == 1 and .totalPages == 1' <<<"$second"
```

Customers see their own tickets. Agents and administrators see all tickets.
All supplied filters must match. Totals count visible matches before pagination.

| Ticket parameter | Accepted values |
|---|---|
| `q` | Case-insensitive substring of title or description, 1–100 characters after trimming. Percent and underscore are literal. Use `curl -G --data-urlencode 'q=50% off'` for special characters. |
| `status` | `OPEN`, `IN_PROGRESS`, `RESOLVED`, `CLOSED` |
| `priority` | `LOW`, `MEDIUM`, `HIGH`, `CRITICAL` |
| `assignedTo` | An agent UUID or `unassigned`. Omit to include both assigned and unassigned tickets. |
| `sort` | One of `createdAt`, `updatedAt`, `title` followed by a comma and `asc` or `desc`. Default is `createdAt,desc`. Ties use ascending ticket UUID. |

`GET /api/v1/tickets`, `GET /api/v1/tickets/{id}/comments` and the admin-only
`GET /api/v1/users` accept integer `page` (starts at 0, default 0) and `size`
(1–100, default 20). Only tickets accept the table parameters. Keep the same
filters and size while incrementing page. Stop when `page + 1 >= totalPages`.
No matches gives zero totals. Unknown, repeated or malformed parameters return 400.

## Diagnose errors

Use curl without `-f` to see the RFC 9457 `application/problem+json` response.
A blank title returns 400. Leaving off the token returns 401.

```bash
curl -sS -H "$auth" -H 'Content-Type: application/json' \
  -d '{"title":"","description":"Dashboard returns HTTP 500."}' "$api/tickets" | jq .
curl -sS "$api/tickets" | jq .
```

```json
{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "detail": "One or more fields are invalid.",
  "instance": "/api/v1/tickets",
  "errors": [{"field":"title","message":"must not be blank"}]
}
```

```json
{
  "type": "about:blank",
  "title": "Unauthorized",
  "status": 401,
  "detail": "A valid bearer token is required.",
  "instance": "/api/v1/tickets"
}
```

| HTTP status | What to check |
|---|---|
| 400 | Correct the JSON, identifier or query parameters. Field validation includes `errors`. |
| 401 | Check credentials or sign in again and send the bearer token. |
| 403 | Check permissions. For example, customers cannot assign tickets. |
| 404 | Check the ID and ownership. Another customer's ticket is hidden. |
| 409 | Check for a registered email or a conflicting [workflow transition](specs/06-ticket-workflow.md). |
| 500 | Report the request path and time to the operator. Keep credentials out of reports. |
