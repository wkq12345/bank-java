package com.bankjava.ledger;

import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class LedgerPosting {
    private final JdbcClient jdbc;

    public LedgerPosting(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void post(UUID reference, String operation, UUID debit, UUID credit, BigDecimal amount) {
        jdbc.sql("SELECT public.post_bank_transaction(?, ?, ?, ?, ?)")
                .param(reference).param(operation).param(debit).param(credit).param(amount)
                .query(UUID.class).single();
    }

    public void postPayment(UUID reference, UUID paymentId, boolean reversal) {
        jdbc.sql("SELECT public.post_merchant_transaction(?, ?, ?)")
                .params(reference, paymentId, reversal).query(UUID.class).single();
    }
}
