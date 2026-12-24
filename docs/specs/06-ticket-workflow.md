# 06 · Assignment, status and priority

Tasks P5-01, P5-02, P5-03

Only staff may PATCH the following paths. Each request requires exactly the indicated field. Return 200 with the [ticket](05-ticket-management.md). Change only that field and updatedAt. Apply validation and writes atomically.

| Path | Example body | Rules |
|---|---|---|
| /tickets/{id}/assign | `{"assignedTo":null}` | A UUID assigns or replaces an AGENT. Explicit null clears assignment. Unknown user gives 404 and ineligible role gives 409 |
| /tickets/{id}/status | `{"status":"IN_PROGRESS"}` | Follow the table below. Unknown enum gives 400 and forbidden transition gives 409 |
| /tickets/{id}/priority | `{"priority":"HIGH"}` | LOW, MEDIUM, HIGH or CRITICAL |

| Current status | Allowed next status |
|---|---|
| OPEN | IN_PROGRESS |
| IN_PROGRESS | RESOLVED |
| RESOLVED | CLOSED or OPEN |
| CLOSED | OPEN |

Assignment and priority are independent of status. Reopening keeps the assignee. Repeating the current value succeeds without changing updatedAt.

## Acceptance criteria

1. Assign agent A, replace with B, clear and verify each response and subsequent GET.
2. Traverse the entire lifecycle and both reopening paths. Reject OPEN directly to CLOSED with 409.
3. Customers receive 403 on each staff route. Invalid updates leave every field unchanged.
4. Concurrent assignment and role changes cannot leave a ticket assigned to a non-agent.
