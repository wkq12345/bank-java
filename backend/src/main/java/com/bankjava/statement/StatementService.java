package com.bankjava.statement;

import com.bankjava.account.AccountService;
import com.bankjava.config.BankProblem;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class StatementService {
    private final JdbcClient jdbc;
    private final AccountService accounts;

    StatementService(JdbcClient jdbc, AccountService accounts) {
        this.jdbc = jdbc;
        this.accounts = accounts;
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ, readOnly = true)
    public String csv(UUID owner, UUID account, LocalDate from, LocalDate to) {
        long days = ChronoUnit.DAYS.between(from, to);
        if (days < 1 || days > 92) {
            throw new BankProblem(HttpStatus.BAD_REQUEST, "STATEMENT_DATE_RANGE", "Choose a range of 1 to 92 days.");
        }
        accounts.requireOwned(owner, account);
        OffsetDateTime start = from.atStartOfDay().atOffset(ZoneOffset.UTC);
        OffsetDateTime end = to.atStartOfDay().atOffset(ZoneOffset.UTC);
        BigDecimal running = jdbc.sql("""
                SELECT coalesce(sum(CASE WHEN e.side = 'CREDIT' THEN e.amount ELSE -e.amount END), 0)
                FROM ledger_entry e JOIN bank_transaction t ON t.id = e.journal_id
                JOIN bank_account a ON a.ledger_account_id = e.ledger_account_id
                WHERE a.id = ? AND t.posted_at < ?
                """).params(account, start).query(BigDecimal.class).single().setScale(2);
        var entries = jdbc.sql("""
                SELECT t.id, t.operation, t.posted_at,
                    CASE WHEN e.side = 'CREDIT' THEN e.amount ELSE -e.amount END AS amount
                FROM ledger_entry e JOIN bank_transaction t ON t.id = e.journal_id
                JOIN bank_account a ON a.ledger_account_id = e.ledger_account_id
                WHERE a.id = ? AND t.posted_at >= ? AND t.posted_at < ?
                ORDER BY t.posted_at, t.id LIMIT 5001
                """).params(account, start, end).query(Line.class).list();
        if (entries.size() > 5000) {
            throw new BankProblem(HttpStatus.UNPROCESSABLE_CONTENT, "STATEMENT_TOO_LARGE", "Choose a shorter date range.");
        }
        StringBuilder csv = new StringBuilder("date_utc,reference,type,amount_myr,balance_myr\r\n");
        csv.append(from).append(",,OPENING,,").append(running.toPlainString()).append("\r\n");
        for (Line line : entries) {
            running = running.add(line.amount());
            csv.append(line.postedAt().toInstant()).append(',').append(line.id()).append(',').append(line.operation())
                    .append(',').append(line.amount().toPlainString()).append(',').append(running.toPlainString()).append("\r\n");
        }
        return csv.append(to).append(",,CLOSING,,").append(running.toPlainString()).append("\r\n").toString();
    }

    record Line(UUID id, String operation, OffsetDateTime postedAt, BigDecimal amount) {
    }
}
