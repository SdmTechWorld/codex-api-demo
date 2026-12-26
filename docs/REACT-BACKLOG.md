# Backend work for Ticket Manager Web

These are proposals for later delivery. The [current API](API.md) remains unchanged.
[Track completion](TASKS.md#react-integration-backlog) in this repository.
P-prefixed references below identify [frontend tasks](https://github.com/SdmTechWorld/ticket-manager-web/blob/main/docs/TASKS.md).
See also the [client limitations](https://github.com/SdmTechWorld/ticket-manager-web/blob/main/docs/API.md#limites-actuelles).

Start with BE-01 through BE-03 for readable identities. Plan BE-04 separately
with the web deployment. The remaining items can wait for product decisions.
Before implementing each item, agree on its contract, extend the relevant
[specification](specs/README.md) and cover success and denial with HTTP tests.
Update OpenAPI and examples before regenerating client types in P3-02.
Keep existing UUID fields and enforce permissions on the server.

## BE-01

**Assignable agents · High · P7-01, P9-03, P10-04**

Today agents can use their own UUID or enter a known agent ID. Keep the
administrative user directory restricted to ADMIN. Propose a paginated
GET /api/v1/agents for AGENT and ADMIN returning only id and name.
Include agents with zero active assignments. Do not return email addresses.

- Test unauthenticated 401, CUSTOMER 403 and both staff roles 200.
- Verify staff see only current agents, including across page boundaries.
  After demotion the candidate disappears and assignment must recheck eligibility.

## BE-02

**Comment author names · High · P8-01, P8-03**

The client currently shows “You” or an author UUID. Add authorName alongside
authorId to comment creation and listing responses. Use the same display
name policy as BE-03. Decide whether renames update historical labels.

- Verify an owner and an agent see the same author on POST and subsequent GET.
- Keep hidden conversations at 404. Check that a page of comments does not
  issue a separate user query for every row or expose account contact fields.

## BE-03

**Ticket creator and assignee names · High · P6-01, P6-03, P7-01**

Propose createdByName and assignedToName alongside createdBy and assignedTo
on ticket responses. Until then display IDs and an explicit unassigned label.
Resolve names only for visible tickets, including for customer readers.

- Test list, detail and mutation responses. Both assignment fields are null
  on creation and after unassignment. Reassignment updates both together.
- Verify another customer's search totals and detail responses leak no identity.
  Check query counts remain bounded as page size increases.

## BE-04

**Session renewal · High · P3-03, P4-03, P4-05**

Today the 15-minute access token lives in memory and reload requires login.
Propose POST /api/v1/auth/refresh and /api/v1/auth/logout with a rotating
refresh credential in a Secure, HttpOnly cookie. Keep access tokens in memory.
Agree on session lifetime, cookie scope, SameSite, HTTPS for local testing
and CSRF protections before enabling cookie-based requests.

- Test reload, concurrent renewal, rotation, replay, expiry, logout and
  rejection of cross-origin requests. Verify logout prevents further renewal.
- Verify the refreshed profile respects demotions. Never log credentials or
  return the refresh credential in JSON. Document outstanding access-token lifetime.

## BE-05

**Status history · Medium · P6-03, P7-02**

The current ticket shows only the latest status. Propose a paginated timeline
of previous status, new status, actor ID and UTC timestamp. Decide retention
on permanent deletion and how to identify tickets created before tracking.

- Write events in the ticket transaction. Assert one event per actual transition,
  including both reopening paths, and none for retries, rejection or rollback.
- Verify stable ordering and the same visibility rules as ticket detail.

## BE-06

**Notifications · Medium · future inbox and P8-02**

Start by deciding recipients, opt-out rules and delivery channel for assignment,
comment and status changes. Define stable event IDs before BE-08. Use committed
changes only. The current client relies on explicit reads.

- Test duplicate delivery, failed delivery and retry without duplicate messages.
- Recheck access before delivery, including after demotion or ticket deletion.
  Ensure notifications never disclose private content to unrelated users.

## BE-07

**Attachments · Medium · future additions to P6-03 and P8-02**

Today tickets and comments contain plain text. Decide file limits, allowed
formats, private storage, scanning and cleanup before specifying upload,
download and deletion. Authorize each operation against its parent ticket.

- Test size and content checks, unsafe filenames and blocked downloads until
  scanning succeeds. Verify hidden tickets and direct file links disclose nothing.
- Verify failed uploads and permanent deletion leave no orphaned files.

## BE-08

**Live updates · Low · P7-05, P10-05**

Keep query invalidation and manual refresh as the fallback. Reuse the event
IDs from BE-06. Compare SSE and WebSocket for authenticated subscriptions,
proxy support and reconnect behavior. Avoid credentials in URLs.

- Verify reconnect after missed or duplicate events converges to the REST state.
- Recheck authorization on role changes and expiry. Test that a second customer
  receives no events or identifiers for another customer's tickets.
