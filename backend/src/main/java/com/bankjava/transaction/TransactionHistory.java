package com.bankjava.transaction;

import com.bankjava.account.AccountService;
import com.bankjava.config.BankProblem;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class TransactionHistory {
    private static final String VISIBLE = """
            SELECT t.id, t.operation, t.amount, t.posted_at FROM bank_transaction t
            WHERE EXISTS (SELECT 1 FROM bank_account a WHERE a.customer_id = :owner
              AND a.id IN (t.debit_account_id, t.credit_account_id)
              AND (CAST(:account AS uuid) IS NULL OR a.id = :account))
            """;

    private final JdbcClient jdbc;
    private final AccountService accounts;

    public TransactionHistory(JdbcClient jdbc, AccountService accounts) {
        this.jdbc = jdbc;
        this.accounts = accounts;
    }

    public boolean exists(UUID id) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM bank_transaction WHERE id = ?)")
                .param(id).query(Boolean.class).single();
    }

    public Posted requireVisible(UUID owner, UUID id) {
        return jdbc.sql(VISIBLE + " AND t.id = :id")
                .param("owner", owner).param("account", null).param("id", id)
                .query(Posted.class).optional().orElseThrow(BankProblem::notFound);
    }

    public Page list(UUID owner, UUID account, Operation operation, OffsetDateTime from, OffsetDateTime to,
            int limit, String cursor) {
        if (limit < 1 || limit > 100 || (from != null && to != null && !from.isBefore(to))) {
            throw new BankProblem(HttpStatus.BAD_REQUEST, "INVALID_FILTER", "Use a page size of 1 to 100 and a valid date range.");
        }
        if (account != null) {
            accounts.requireOwned(owner, account);
        }
        String scope = owner + "|" + account + "|" + operation + "|" + from + "|" + to;
        Position position = cursor == null ? new Position(null, null) : decode(cursor, scope);
        List<Posted> rows = jdbc.sql(VISIBLE + """
                 AND (CAST(:operation AS text) IS NULL OR t.operation = :operation)
                 AND (CAST(:fromTime AS timestamptz) IS NULL OR t.posted_at >= :fromTime)
                 AND (CAST(:toTime AS timestamptz) IS NULL OR t.posted_at < :toTime)
                 AND (CAST(:positionTime AS timestamptz) IS NULL OR (t.posted_at, t.id) < (:positionTime, :positionId))
                ORDER BY t.posted_at DESC, t.id DESC
                LIMIT :size
                """)
                .param("owner", owner).param("account", account)
                .param("operation", operation == null ? null : operation.name())
                .param("fromTime", from).param("toTime", to)
                .param("positionTime", position.time()).param("positionId", position.id())
                .param("size", limit + 1).query(Posted.class).list();
        if (rows.size() <= limit) {
            return new Page(rows, null);
        }
        Posted last = rows.get(limit - 1);
        String token = scope + "~" + last.postedAt() + "~" + last.id();
        String next = Base64.getUrlEncoder().withoutPadding().encodeToString(token.getBytes(StandardCharsets.UTF_8));
        return new Page(rows.subList(0, limit), next);
    }

    private static Position decode(String cursor, String scope) {
        try {
            if (cursor.length() <= 512) {
                String decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
                String[] fields = decoded.split("~", -1);
                if (fields.length == 3 && fields[0].equals(scope)) {
                    return new Position(OffsetDateTime.parse(fields[1]), UUID.fromString(fields[2]));
                }
            }
        } catch (IllegalArgumentException | DateTimeException invalid) {
            throw invalidCursor();
        }
        throw invalidCursor();
    }

    private static BankProblem invalidCursor() {
        return new BankProblem(HttpStatus.BAD_REQUEST, "INVALID_CURSOR", "Use the cursor returned for these filters.");
    }

    public enum Operation { DEPOSIT, WITHDRAWAL, TRANSFER, PAYMENT, REVERSAL }

    public record Posted(UUID id, Operation operation, BigDecimal amount, OffsetDateTime postedAt) {
    }

    public record Page(List<Posted> items, String nextCursor) {
        public Page {
            items = List.copyOf(items);
        }
    }

    private record Position(OffsetDateTime time, UUID id) {
    }
}
