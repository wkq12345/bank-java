package com.bankjava.transaction;

import com.bankjava.config.BankProblem;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IdempotentPosting {
    private static final Pattern KEY_FORMAT = Pattern.compile("[a-zA-Z0-9._~-]{1,128}");
    private final JdbcClient jdbc;
    private final TransactionService transactions;
    private final TransactionHistory history;

    public IdempotentPosting(JdbcClient jdbc, TransactionService transactions, TransactionHistory history) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.history = history;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TransactionHistory.Posted post(UUID owner, TransactionHistory.Operation operation, String key,
            UUID account, UUID destination, UUID reference, String amount, String currency) {
        validateKey(key);
        String decimal = Money.parse(amount, currency).toPlainString();
        String fingerprint = fingerprint(account + "|" + destination + "|" + reference + "|" + decimal + "|" + currency);
        try {
            jdbc.sql("SET LOCAL lock_timeout = '2s'").update();
            int reserved = jdbc.sql("""
                    INSERT INTO idempotency_record (owner_id, operation, client_key, fingerprint)
                    VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING
                    """).params(owner, operation.name(), key, fingerprint).update();
            if (reserved == 0) {
                Prior prior = jdbc.sql("""
                        SELECT fingerprint, result_id FROM idempotency_record
                        WHERE owner_id = ? AND operation = ? AND client_key = ?
                        """).params(owner, operation.name(), key).query(Prior.class).single();
                if (!prior.fingerprint().equals(fingerprint)) {
                    throw new BankProblem(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT",
                            "This key belongs to a different request.");
                }
                return history.requireVisible(owner, prior.resultId());
            }
            var result = switch (operation) {
                case DEPOSIT -> transactions.deposit(owner, account, reference, decimal, currency);
                case WITHDRAWAL -> transactions.withdraw(owner, account, reference, decimal, currency);
                case TRANSFER -> transactions.transfer(owner, account, destination, reference, decimal, currency);
                case PAYMENT, REVERSAL -> throw new IllegalArgumentException("Use the payment workflow");
            };
            jdbc.sql("""
                    UPDATE idempotency_record SET result_id = ?
                    WHERE owner_id = ? AND operation = ? AND client_key = ?
                    """).params(result.id(), owner, operation.name(), key).update();
            return result;
        } catch (PessimisticLockingFailureException busy) {
            throw new BankProblem(HttpStatus.CONFLICT, "POSTING_BUSY", "Retry using the same idempotency key.");
        }
    }

    private static String fingerprint(String input) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("SHA-256 is unavailable", unavailable);
        }
    }

    public static void validateKey(String key) {
        if (key == null || !KEY_FORMAT.matcher(key).matches()) {
            throw new BankProblem(HttpStatus.BAD_REQUEST, "INVALID_IDEMPOTENCY_KEY",
                    "Use a 1 to 128 character idempotency key.");
        }
    }

    private record Prior(String fingerprint, UUID resultId) {
    }
}
