# 05 · Ticket management

Tasks P4-01, P4-02, P4-03, P4-04, P4-05

POST /tickets lets any authenticated user report a problem. Require title (1–150 characters) and description (1–5000). Trim both fields before counting Unicode code points. Preserve internal line breaks.
Omitting priority defaults to MEDIUM. When supplied, priority must be the exact string LOW, MEDIUM, HIGH or CRITICAL. Explicit nulls and numeric values are invalid. PUT accepts only title and description.

```json
{"title":"Dashboard unavailable","description":"The dashboard returns HTTP 500.","priority":"HIGH"}
```

Return 201 with Location /api/v1/tickets/{id} and a ticket like this one.

```json
{
  "id":"550e8400-e29b-41d4-a716-446655440000",
  "title":"Dashboard unavailable",
  "description":"The dashboard returns HTTP 500.",
  "priority":"HIGH",
  "status":"OPEN",
  "createdBy":"54b884a0-89c5-42e4-a415-87b91cc955c0",
  "assignedTo":null,
  "createdAt":"2026-01-15T10:30:00Z",
  "updatedAt":"2026-01-15T10:30:00Z"
}
```

- GET /tickets returns a [page](08-search-filtering.md) of visible tickets. GET /tickets/{id} returns 200 and one visible ticket.
- PUT /tickets/{id} requires both title and description. Staff may edit any ticket. Owners with CUSTOMER role may edit only while OPEN, otherwise return 403. Return 200 with the updated ticket.
- DELETE /tickets/{id} is admin-only. Return 204 with no body after permanent deletion of the ticket and all its comments in one transaction. This applies in every ticket state. Keep user accounts and unrelated conversations. Customers and agents receive 403 even for their own or missing tickets.

## Acceptance criteria

1. Following Location retrieves the new ticket. Its creator matches the principal and timestamps initially match.
2. A second customer sees no matching list entry and receives 404 on detail and PUT. Attempts to set createdBy or status at creation return 400.
3. PUT preserves workflow fields. Changes to the trimmed title or description advance updatedAt. Repeating identical values returns 200 without changing updatedAt. Reject extra fields with 400 for every role. After deletion, reads and repeated admin deletion return 404.
