# 07 · Ticket conversations

Tasks P5-04, P5-05

Ticket owners and staff share a single conversation. All comments are visible to everyone who can read the parent ticket, including after closure. Internal notes and comment editing are outside the MVP.

- POST /tickets/{id}/comments accepts only `{"content":"The issue still occurs after signing in again."}`. Require 1–2000 Unicode code points after trimming. Store plain text and preserve internal line breaks.
- Return 201 with id, ticketId, authorId, content and createdAt. Derive authorId from authentication and ticketId from the path. Adding a comment leaves ticket fields unchanged.
- GET /tickets/{id}/comments returns 200 and a [page](08-search-filtering.md) ordered by createdAt ascending then id ascending.
- Check parent visibility before reading or adding comments. Return 404 for missing or inaccessible parents.

## Acceptance criteria

1. A new ticket has an empty conversation. An owner and agent can each post and read both messages in order, even with equal timestamps.
2. Blank content, 2001 characters or a supplied authorId returns 400 and creates no row.
3. A different customer cannot read counts or post. Deleting the ticket makes both routes return 404 for staff.
