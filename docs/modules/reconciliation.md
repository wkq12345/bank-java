# Reconciliation

M2's Java service compares projections, ledger balances and journal entry details in a read-only PostgreSQL repeatable-read transaction. The returned report includes a run ID, a timestamp and discrepancy details. M6 adds persisted runs, scheduling and operator views. The report leaves financial records unchanged.

M6's Spring Batch tasklet calls the same reconciliation service inside a repeatable-read transaction and persists the report and audit event together. Authorized operators can run it on demand. An optional UTC cron expression starts scheduled runs.
