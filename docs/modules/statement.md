# Statement

The statement module generates owner-scoped CSV downloads from the ledger. It uses a UTC date window and reads opening and in-period totals within one PostgreSQL snapshot. The export contains timestamps, IDs, operation codes and numeric values. Date ranges and row counts are bounded.
