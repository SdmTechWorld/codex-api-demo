# 08 · Search, filtering and pagination

Tasks P6-01, P6-02, P6-03

GET /tickets applies [visibility](04-user-management.md) before filtering, counting and pagination. Combine supplied filters with AND.

| Parameter | Meaning |
|---|---|
| q | Literal case-insensitive substring of title OR description. Trim to 1–100 characters. Treat % and _ literally |
| status | One workflow status |
| priority | One priority |
| assignedTo | Agent UUID or the literal unassigned |
| sort | One field and direction separated by a comma. Allow createdAt, updatedAt or title with asc or desc. Default createdAt,desc |

Always break ties by id ascending. Bind search values as parameters and allow only listed sort fields.

## Shared page contract

Tickets, comments and users accept integer page (zero-based, default 0) and size (1–100, default 20). Only tickets support the filters and sort above. Reject unknown, repeated or malformed parameters with 400. Return 200 with matching records in items and totalElements calculated before slicing. totalPages rounds up.

```json
{"items":[],"page":0,"size":20,"totalElements":0,"totalPages":0}
```

## Acceptance criteria

1. GET /tickets?q=dashboard&priority=HIGH&assignedTo=unassigned&page=0&size=10 matches only visible high-priority unassigned tickets containing dashboard in either field.
2. Equal timestamps yield stable pages with no overlap for unchanged data. Beyond the last page, items is empty and totals remain accurate.
3. Reject negative page, size 101 and unsupported sort fields. Hidden matches never increase totals.
