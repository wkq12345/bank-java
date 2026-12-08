# Ledger

M2 owns the chart of accounts, journals and debit/credit entries. Use an exact money policy, restrict writes to balanced posting and make posted rows immutable. The ledger provides snapshot reads to reconciliation. Reversals are new journals linked to the original transaction. Test equal debit and credit sums, rejection of incomplete and mixed-currency journals, and inability to edit or delete posted rows with application credentials. See [database design](../database.md).

V2's posting function writes a pair of equal entries. The simulator clearing ledger receives the system side of deposits and withdrawals. The runtime role can execute the function and read posted tables. Mutation triggers protect the posted rows and an initially deferred foreign key requires one journal for each transaction at commit.
