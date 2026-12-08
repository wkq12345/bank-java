# Risk

M6 evaluates versioned deterministic rules for simulated behavior, such as a configurable high-amount threshold. Persist a single case per transaction, rule code and rule version, with review reason and disposition history. Case creation is asynchronous and has no automatic posting effect. Test threshold boundaries, duplicate delivery and reviewer permissions.

The first implemented rule flags a posted operation of at least MYR 1,000, except a reversal. Risk reviewers can mark it reviewed, dismiss it or escalate it. Duplicate event delivery does not create another case.
