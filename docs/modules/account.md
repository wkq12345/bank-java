# Account

M2 owns customer accounts, public transfer references and projected balances. Open accounts at zero and provision the associated ledger account in the same transaction. Expose ownership and posting eligibility through module interfaces. Serialize lifecycle updates and postings under the affected account lock. Customer self-freeze begins at M3 and full administration at M6. Test closure prerequisites, frozen-account behavior and owner isolation.

M2 exposes open, list and read. `AccountService` scopes reads by owner, and `open_bank_account` creates both rows at zero through the restricted database role. The transfer reference is independent from the account ID. A frozen or closed account cannot send or receive money through a posting.

M3 adds owner self-freeze. M4 adds a versioned label update. The compare-and-update rejects stale versions, while posting continues to acquire stable pessimistic account locks.
