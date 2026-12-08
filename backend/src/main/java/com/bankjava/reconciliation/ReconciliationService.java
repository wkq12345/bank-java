package com.bankjava.reconciliation;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReconciliationService {
    private final JdbcClient jdbc;

    public ReconciliationService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ, readOnly = true)
    public Report reconcile() {
        return report(UUID.randomUUID());
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ, readOnly = true)
    public Report reconcile(UUID runId) {
        return report(runId);
    }

    private Report report(UUID runId) {
        Instant startedAt = Instant.now();
        List<BalanceCheck> balances = jdbc.sql("""
                SELECT a.id AS account_id, a.balance AS projected_balance,
                  coalesce(sum(CASE WHEN e.side = 'CREDIT' THEN e.amount ELSE -e.amount END), 0) AS ledger_balance
                FROM bank_account a LEFT JOIN ledger_entry e ON e.ledger_account_id = a.ledger_account_id
                GROUP BY a.id, a.balance ORDER BY a.id
                """).query(BalanceCheck.class).list();
        List<UUID> invalidJournals = jdbc.sql("""
                SELECT j.id FROM ledger_journal j JOIN bank_transaction t ON t.id = j.id
                LEFT JOIN ledger_entry e ON e.journal_id = j.id
                LEFT JOIN bank_account debit ON debit.id = t.debit_account_id
                LEFT JOIN bank_account credit ON credit.id = t.credit_account_id
                LEFT JOIN merchant_payment payment ON payment.id = t.payment_id
                LEFT JOIN merchant ON merchant.id = payment.merchant_id
                LEFT JOIN ledger_account clearing ON clearing.code = 'SIMULATOR_CLEARING'
                GROUP BY j.id, t.amount, debit.ledger_account_id, credit.ledger_account_id, merchant.ledger_account_id, clearing.id
                HAVING count(e.side) <> 2
                    OR count(*) FILTER (WHERE e.side = 'DEBIT' AND e.amount = t.amount
                        AND e.ledger_account_id = coalesce(debit.ledger_account_id, merchant.ledger_account_id, clearing.id)) <> 1
                    OR count(*) FILTER (WHERE e.side = 'CREDIT' AND e.amount = t.amount
                        AND e.ledger_account_id = coalesce(credit.ledger_account_id, merchant.ledger_account_id, clearing.id)) <> 1
                ORDER BY j.id
                """).query(UUID.class).list();
        List<BalanceCheck> differences = balances.stream()
                .filter(balance -> balance.projectedBalance().compareTo(balance.ledgerBalance()) != 0)
                .toList();
        return new Report(runId, startedAt, balances.size(), differences, List.copyOf(invalidJournals));
    }

    public record BalanceCheck(UUID accountId, BigDecimal projectedBalance, BigDecimal ledgerBalance) {
    }

    public record Report(UUID id, Instant startedAt, int accountsChecked, List<BalanceCheck> differences,
            List<UUID> invalidJournals) {
        public boolean balanced() {
            return differences.isEmpty() && invalidJournals.isEmpty();
        }
    }
}
