# Ticket Manager contributor guide

These instructions apply throughout the repository.

## Delivery workflow

**Task → Implement → Create tests → Commit → Pull request → Review and correct → Merge**

Use one branch and one pull request per task. Keep review fixes on that branch.

1. **Task.** Read the [README](README.md), [design](docs/DESIGN.md), [task list](docs/TASKS.md) and relevant [feature specs](docs/specs/README.md). Identify the requested ID, dependencies and acceptance criteria. For unnumbered work, use a descriptive scope. Resolve conflicting requirements or unclear permissions before implementing affected behavior. Check `git status` and verify prerequisite PRs are merged. Run `git fetch origin main` and immediately branch from the fetched commit, for example `git switch -c p3-01-access-rules FETCH_HEAD`. Preserve unrelated work.
2. **Implement.** Limit the change to the selected task. Follow the conventions below. Update affected contracts, commands and design decisions in the same PR.
3. **Create tests.** Add or extend automated tests for the behavior and its failure cases. Run the focused tests and the verification suite below. For documentation, check links, examples and consistency with the specs. Fix failures and rerun. Mark only the verified task in the checklist. A check on a feature branch records implementation pending merge.
4. **Commit.** Stage only intended paths. Inspect `git diff --cached` and run `git diff --cached --check`. Exclude secrets and generated files. Use the task ID and a concise description in the commit subject.
5. **Pull request.** Push the branch and open a PR against `main`. Include the task ID or scope, behavior changed, acceptance criteria covered, test commands and results, skips, limitations and any migration or configuration steps. Share the PR link.
6. **Review and correct.** Read the full PR diff against its base. Check requirements, security, data integrity, regressions and test coverage. Inspect available CI results and reviewer feedback. Fix issues, add regression tests where applicable, rerun checks and push corrections to the same PR. Review the updated diff and report outstanding issues. Self-review does not count as independent approval.
7. **Merge.** The maintainer merges by default. If the user authorizes the agent to merge, verify the reviewed head, resolve outstanding findings and satisfy required checks and approvals first. Never bypass branch protection. While awaiting merge, report the PR as open. After merge, confirm GitHub reports `MERGED`, run `git fetch origin main` and verify the merged changes in `FETCH_HEAD` before starting the next dependent task.

## Implementation

- Use Java 21, Spring Boot and the Maven Wrapper. Organize code under com.sdmtechworld.ticketmanager by feature (auth, user, ticket, comment, dashboard).
- Keep HTTP mapping and validated DTOs in controllers, business rules and transaction boundaries in services, and persistence in repositories. Use constructor injection.
- Use /api/v1 for business endpoints. Keep persistence entities and password hashes out of responses.
- Derive identity from the authenticated principal. Enforce role and resource ownership on every operation, including list queries and comments. Never accept a role from public registration.
- Store credentials outside Git. Never log passwords, tokens or secret values.
- Use versioned Flyway migrations for PostgreSQL. Add a migration for schema changes and preserve applied migrations.

## Verification

- Run ./mvnw verify from the repository root, or ./scripts/cloud-mvn verify in the managed cloud workspace.
- Mirror production packages under src/test/java. Test business rules with JUnit and cover HTTP behavior, invalid input and denied access. Use PostgreSQL Testcontainers for persistence tests.
- Report checks run and any failures or skipped checks. Preserve unrelated user changes.
