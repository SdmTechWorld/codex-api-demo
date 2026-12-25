# 09 · Staff dashboard

Tasks P6-04, P6-05

GET /dashboard/stats returns 200 for AGENT and ADMIN, 403 for CUSTOMER and 401 for missing or invalid credentials. Use one consistent database snapshot across all counts. Reject query parameters with 400.

- total, byStatus and byPriority include every existing ticket, including closed tickets. Include zero counts for every enum value.
- Active means OPEN or IN_PROGRESS. unassignedActive counts active tickets without an assignee.
- workloads lists each current agent by ascending agentId, including agents with zero active assignments. Exclude personal contact details.

## Example and acceptance criteria

Given one unassigned HIGH OPEN ticket, one MEDIUM IN_PROGRESS ticket assigned to the only agent and one LOW CLOSED ticket, expect this response.

```json
{
  "total":3,
  "byStatus":{"OPEN":1,"IN_PROGRESS":1,"RESOLVED":0,"CLOSED":1},
  "byPriority":{"LOW":1,"MEDIUM":1,"HIGH":1,"CRITICAL":0},
  "unassignedActive":1,
  "workloads":[{"agentId":"52279a41-acf6-46dd-ab13-a3ad45ce5021","active":1}]
}
```

1. Each grouping sums to total. Agent active counts plus unassignedActive equal OPEN plus IN_PROGRESS.
2. Resolving the assigned ticket reduces its agent's count to zero without changing total.
3. With no tickets, all counts are zero. With no agents, workloads is empty.
