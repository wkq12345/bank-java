# bank-java development instructions

- Work and verify one milestone at a time. M7 through M9 may proceed without intermediate manual review. AWS provisioning and hosting costs still require separate approval.
- Keep this project isolated from TechOps. Use simulated funds, customers, merchants and data. Keep external banking and payment rails out of scope.
- Keep module internals private. Use constructor injection and shared module entry points for cross-module work. Add a pattern when a concrete variation or integration boundary calls for it.
- Keep financial posting atomic. Preserve posted journals and entries, enforce balance and ownership rules, and reverse using compensating entries.
- Keep business policies and workflow orchestration in Java. Use PostgreSQL for financial invariants, transaction boundaries, locking, immutability and persistence constraints.
- Deny unauthorized routes from the start. Do not package development authentication bypasses or test controllers.
- Use forward-only Flyway migrations. Never truncate or drop a table without permission. Run integration, recovery and load tests against disposable environments.
- Use the Java version declared in the backend POM, Maven Wrapper, Node LTS and the npm lockfile. Verify stable dependency compatibility before installation. Keep secrets out of repositories, logs and fixtures.
- Update the relevant Markdown module guide and API, schema or decision record when behavior changes.
- Map requirements to risk-based tests. Report changed files, pass/fail/skip counts, unrun checks, limitations and unresolved issues at each review.
- Document the Java and Spring concepts that a milestone demonstrates. Apply them only where they serve the implementation.
- Do not provision AWS infrastructure or incur hosting costs without explicit approval.
