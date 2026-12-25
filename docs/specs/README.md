# Ticket Manager feature specifications

These are proposed MVP requirements. The [task list](../TASKS.md) tracks implementation progress. Each feature inherits the shared contract below.

| Feature | Task IDs |
|---|---|
| [01 · Project foundation](01-project-foundation.md) | P1-01, P1-02, P1-03, P1-04, P1-05 |
| [02 · PostgreSQL persistence](02-database.md) | P2-01, P2-02, P2-03, P2-04, P2-05 |
| [03 · Authentication](03-authentication.md) | P3-02, P3-03, P3-04 |
| [04 · Users and permissions](04-user-management.md) | P3-01, P3-05 |
| [05 · Ticket management](05-ticket-management.md) | P4-01, P4-02, P4-03, P4-04, P4-05 |
| [06 · Assignment, status and priority](06-ticket-workflow.md) | P5-01, P5-02, P5-03 |
| [07 · Ticket conversations](07-comments.md) | P5-04, P5-05 |
| [08 · Search, filtering and pagination](08-search-filtering.md) | P6-01, P6-02, P6-03 |
| [09 · Staff dashboard](09-dashboard.md) | P6-04, P6-05 |
| [10 · Build, delivery and end-to-end verification](10-deployment.md) | P8-01, P8-02, P8-03, P8-04, P8-05 |

## Shared API contract

Tasks P7-01, P7-02, P7-03, P7-04

Prefix business paths with `/api/v1`. Use JSON, camelCase fields, UUID identifiers, UTC ISO 8601 timestamps and uppercase enum values. Require a bearer token except for registration and login. Apply staff-only route checks before looking up resources. On owner-scoped routes, treat inaccessible records as missing.

Trim human-readable text and measure limits in Unicode code points. Preserve passwords exactly. Reject malformed JSON, invalid UUIDs, unsupported enum values, unknown fields and nulls unless explicitly permitted. Failed writes must leave stored data unchanged.

Return RFC 9457 Problem Details as `application/problem+json`. Use 400 for invalid input, 401 for absent or invalid credentials, 403 for insufficient permissions, 404 for missing or hidden resources and 409 for state conflicts. Unexpected failures return 500 with a generic detail. Include field errors for validation failures. Never echo secrets, stack traces or SQL.

```json
{
  "type":"about:blank",
  "title":"Bad Request",
  "status":400,
  "detail":"One or more fields are invalid.",
  "instance":"/api/v1/tickets",
  "errors":[{"field":"title","message":"Title is required."}]
}
```

## Documentation acceptance criteria

- Publish /v3/api-docs and /swagger-ui/index.html in local development only. Document bearer authentication, public exceptions, permissions, request and response schemas, page bounds and error examples.
- Compare the generated OpenAPI paths, methods and status codes against integration tests. Exercise registration, login, ticket creation and filtered listing through Swagger UI.
- Verify malformed requests and security failures use the same error format. Check production configuration disables documentation routes.

## Request validation checklist

Apply these checks after route authorization. Send one JSON object with unique
keys. Reject trailing values and scalar coercion into text fields. Use the
full 8-4-4-4-12 hexadecimal UUID format in paths, assignment requests and
assignee filters. The literal `unassigned` is also valid in the filter.

| Request | Rules | Regression tests |
|---|---|---|
| Registration and login | Validate required credentials, preserve password whitespace and reject extra fields such as role | RegistrationTest, LoginTest |
| User list and role change | Bound page and size, validate target UUID and require one exact role | UserManagementTest |
| Ticket creation and edits | Require trimmed title and description, reject protected fields, default priority only when omitted on creation | TicketDtoTest, TicketApiTest |
| Assignment, status and priority | Require the indicated field alone. Only assignedTo may be null. Validate enum names and UUIDs | TicketApiTest |
| Ticket reads and deletion | Validate path IDs, single filter values, sort options and pagination bounds | TicketApiTest |
| Comment creation and listing | Validate parent UUID, trimmed content and pagination. Reject supplied author and timestamp | CommentApiTest |
| Dashboard | Reject query parameters | DashboardApiTest |

`RequestValidationTest` exercises malformed bodies, duplicate keys, trailing
values, abbreviated identifiers and failed writes over HTTP.
