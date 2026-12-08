package com.bankjava;

import com.bankjava.account.AccountService;
import com.bankjava.account.AccountService.Account;
import com.bankjava.config.BankProblem;
import com.bankjava.customer.CustomerService;
import com.bankjava.notification.NotificationInbox;
import com.bankjava.notification.TransactionPostedEvent;
import com.bankjava.reconciliation.ReconciliationService;
import com.bankjava.transaction.IdempotentPosting;
import com.bankjava.transaction.TransactionHistory;
import com.bankjava.transaction.TransactionService;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CoreBankingTest extends DisposablePostgresTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired AccountService accounts;
    @Autowired CustomerService customers;
    @Autowired TransactionService transactions;
    @Autowired IdempotentPosting idempotent;
    @Autowired NotificationInbox notifications;
    @Autowired ReconciliationService reconciliation;
    @Autowired JdbcTemplate runtime;
    @Autowired PlatformTransactionManager transactionManager;

    @Test
    void postsThreeMoneyOperationsAndPaginatesOwnerHistory() throws Exception {
        UUID alice = UUID.randomUUID();
        registerFixture(alice);
        mvc.perform(put("/api/v1/customers/me").with(user(alice.toString())).with(csrf())
                        .contentType("application/json").content("{\"displayName\":\"Alice Demo\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("Alice Demo"));
        mvc.perform(get("/api/v1/customers/me").with(user(alice.toString())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(alice.toString()));
        String opened = mvc.perform(post("/api/v1/accounts").with(user(alice.toString())).with(csrf()))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.balance").value("0.00"))
                .andReturn().getResponse().getContentAsString();
        UUID source = UUID.fromString(json.readTree(opened).get("id").asString());
        Account destination = fixture();
        UUID deposit = UUID.randomUUID();
        UUID withdrawal = UUID.randomUUID();
        UUID transfer = UUID.randomUUID();

        mvc.perform(posting("/api/v1/accounts/{id}/deposits", source).with(user(alice.toString())).with(csrf())
                        .contentType("application/json").content(movement(deposit, "\"100.00\"", "MYR")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(deposit.toString()));
        mvc.perform(posting("/api/v1/accounts/{id}/withdrawals", source).with(user(alice.toString())).with(csrf())
                        .contentType("application/json").content(movement(withdrawal, "\"15.00\"", "MYR")))
                .andExpect(status().isCreated());
        mvc.perform(posting("/api/v1/transfers").with(user(alice.toString())).with(csrf())
                        .contentType("application/json").content(transfer(transfer, source, destination.transferReference())))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.amount").value("25.00"));
        mvc.perform(get("/api/v1/accounts").with(user(alice.toString())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].balance").value("60.00"));
        assertThat(balance(destination)).isEqualByComparingTo("25.00");
        String first = mvc.perform(get("/api/v1/transactions").with(user(alice.toString()))
                        .param("account", source.toString()).param("limit", "2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(transfer.toString()))
                .andReturn().getResponse().getContentAsString();
        String cursor = json.readTree(first).get("nextCursor").asString();
        mvc.perform(get("/api/v1/transactions").with(user(alice.toString()))
                        .param("account", source.toString()).param("cursor", cursor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(deposit.toString()));
        mvc.perform(get("/api/v1/transactions").with(user(alice.toString()))
                        .param("account", source.toString()).param("cursor", cursor).param("type", "DEPOSIT"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_CURSOR"));
        mvc.perform(get("/api/v1/transactions").with(user(alice.toString())).param("type", "DEPOSIT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(get("/api/v1/transactions/{id}", transfer).with(user(destination.customerId().toString())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(transfer.toString()));
        assertClearingEntry(deposit, "DEBIT", "100.00");
        assertClearingEntry(withdrawal, "CREDIT", "15.00");
        assertThat(reconciliation.reconcile().balanced()).isTrue();
    }

    @Test
    void rejectsInvalidMoneyAndUnauthorizedOperationsWithoutPosting() throws Exception {
        Account source = fixture();
        Account stranger = fixture();
        UUID reference = UUID.randomUUID();
        String endpoint = "/api/v1/accounts/" + source.id() + "/deposits";
        mvc.perform(posting(endpoint).with(user(stranger.customerId().toString())).with(csrf())
                        .contentType("application/json").content(movement(reference, "\"1.00\"", "MYR")))
                .andExpect(status().isNotFound());
        mvc.perform(posting(endpoint).with(user(source.customerId().toString()))
                        .contentType("application/json").content(movement(reference, "\"1.00\"", "MYR")))
                .andExpect(status().isForbidden());
        for (String invalid : List.of("1.00", "\"1.001\"", "\"0.00\"", "\"100000000000000000.00\"")) {
            mvc.perform(posting(endpoint).with(user(source.customerId().toString())).with(csrf())
                            .contentType("application/json").content(movement(reference, invalid, "MYR")))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_MONEY"));
        }
        mvc.perform(posting(endpoint).with(user(source.customerId().toString())).with(csrf())
                        .contentType("application/json").content(movement(reference, "\"1.00\"", "USD")))
                .andExpect(status().isBadRequest());
        mvc.perform(posting("/api/v1/transfers").with(user(source.customerId().toString())).with(csrf())
                        .contentType("application/json")
                        .content(transfer(reference, source.id(), source.transferReference())))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SELF_TRANSFER"));
        mvc.perform(posting("/api/v1/accounts/{id}/withdrawals", source.id()).with(user(source.customerId().toString()))
                        .with(csrf()).contentType("application/json").content(movement(reference, "\"1.00\"", "MYR")))
                .andExpect(status().is(422)).andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"));
        assertThat(balance(source)).isEqualByComparingTo("0.00");
        assertThat(countPosting(reference)).isZero();
    }

    @Test
    void commitsOutboxWithoutBrokerAndDeduplicatesInboxDelivery() {
        Account account = fixture();
        UUID reference = deposit(account, "1.25");
        String payload = runtime.queryForObject("""
                SELECT payload::text FROM outbox_event WHERE aggregate_id = ? AND published_at IS NULL
                """, String.class, reference);
        var event = json.readValue(payload, TransactionPostedEvent.class);
        assertThat(event.correlationId()).isEqualTo(reference);
        assertThat(notifications.list(account.customerId())).isEmpty();

        notifications.accept(event);
        notifications.accept(event);
        assertThat(balance(account)).isEqualByComparingTo("1.25");
        assertThat(notifications.list(account.customerId())).hasSize(1);
        UUID notification = notifications.list(account.customerId()).getFirst().id();
        notifications.markRead(account.customerId(), notification);
        var readAt = notifications.list(account.customerId()).getFirst().readAt();
        notifications.markRead(account.customerId(), notification);
        assertThat(readAt).isNotNull();
        assertThat(notifications.list(account.customerId()).getFirst().readAt()).isEqualTo(readAt);
    }

    @Test
    void replaysIdenticalConcurrentRequestsAndRejectsKeyReuseWithDifferentContent() throws Exception {
        Account account = fixture();
        UUID reference = UUID.randomUUID();
        String key = UUID.randomUUID().toString();
        Callable<String> first = () -> idempotent.post(account.customerId(), TransactionHistory.Operation.DEPOSIT,
                key, account.id(), null, reference, "12.0", "MYR").id().toString();
        Callable<String> second = () -> idempotent.post(account.customerId(), TransactionHistory.Operation.DEPOSIT,
                key, account.id(), null, reference, "12.00", "MYR").id().toString();
        assertThat(race(first, second)).containsExactly(reference.toString(), reference.toString());
        assertThat(balance(account)).isEqualByComparingTo("12.00");
        assertThat(countPosting(reference)).isOne();
        mvc.perform(post("/api/v1/accounts/{id}/deposits", account.id()).with(user(account.customerId().toString()))
                        .with(csrf()).header("Idempotency-Key", key).contentType("application/json")
                        .content(movement(reference, "\"15.00\"", "MYR")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"));
        mvc.perform(post("/api/v1/accounts/{id}/deposits", account.id()).with(user(account.customerId().toString()))
                        .with(csrf()).header("Idempotency-Key", key).contentType("application/json")
                        .content(movement(reference, "\"12.00\"", "MYR")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(reference.toString()));
    }

    @Test
    void rollsBackFailedReservationAndRejectsStaleAccountVersion() {
        Account account = fixture();
        UUID reference = UUID.randomUUID();
        String key = UUID.randomUUID().toString();
        assertThatThrownBy(() -> idempotent.post(account.customerId(), TransactionHistory.Operation.WITHDRAWAL,
                key, account.id(), null, reference, "5.00", "MYR"))
                .isInstanceOf(BankProblem.class).hasMessageContaining("insufficient");
        deposit(account, "7.00");
        var recovered = idempotent.post(account.customerId(), TransactionHistory.Operation.WITHDRAWAL,
                key, account.id(), null, reference, "5.00", "MYR");
        assertThat(recovered.id()).isEqualTo(reference);
        assertThat(balance(account)).isEqualByComparingTo("2.00");
        assertThatThrownBy(() -> accounts.rename(account.customerId(), account.id(), account.version(), "Stale label"))
                .isInstanceOf(BankProblem.class).hasMessageContaining("Reload");
        Account current = accounts.requireOwned(account.customerId(), account.id());
        assertThat(accounts.rename(account.customerId(), account.id(), current.version(), "Savings").label())
                .isEqualTo("Savings");
    }

    @Test
    void requiresExpectedRolesAndActiveIdentityAndAuditsOwnerFreeze() throws Exception {
        Account source = fixture();
        Account other = fixture();
        String owner = source.customerId().toString();
        String operator = other.customerId().toString();
        mvc.perform(get("/api/v1/admin/health").with(user(owner))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/health").with(user(operator).roles("OPERATIONS")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/accounts").with(user(operator).roles("OPERATIONS")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/session").with(user(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.csrfToken").isNotEmpty());
        mvc.perform(post("/api/v1/accounts/{id}/freeze", source.id()).with(user(operator)).with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/accounts/{id}/freeze", source.id()).with(user(owner)).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("FROZEN"));
        assertThat(ownerJdbc().queryForObject("""
                SELECT count(*) FROM audit_event WHERE actor_id = ? AND target_id = ? AND action = 'ACCOUNT_FROZEN'
                """, Integer.class, source.customerId(), source.id())).isOne();
        assertThatThrownBy(() -> deposit(source, "1.00")).isInstanceOf(BankProblem.class)
                .hasMessageContaining("unavailable for posting");
        ownerJdbc().update("UPDATE identity_link SET active = false WHERE id = ?", source.customerId());
        mvc.perform(get("/api/v1/accounts").with(user(owner))).andExpect(status().isForbidden());
    }

    @Test
    void parallelWithdrawalsAndDuplicateReferencesCannotPostTwice() throws Exception {
        Account account = fixture();
        deposit(account, "10.00");
        Callable<String> withdrawal = () -> outcome(() -> transactions.withdraw(
                account.customerId(), account.id(), UUID.randomUUID(), "7.00", "MYR"));
        assertThat(race(withdrawal, withdrawal)).containsExactlyInAnyOrder("POSTED", "INSUFFICIENT_FUNDS");
        assertThat(balance(account)).isEqualByComparingTo("3.00");
        Account other = fixture();
        UUID reference = UUID.randomUUID();
        List<String> duplicate = race(() -> outcome(() -> transactions.deposit(
                        account.customerId(), account.id(), reference, "10.00", "MYR")),
                () -> outcome(() -> transactions.deposit(other.customerId(), other.id(), reference, "10.00", "MYR")));
        assertThat(duplicate).containsExactlyInAnyOrder("POSTED", "DUPLICATE_REFERENCE");
        assertThat(balance(account).add(balance(other))).isEqualByComparingTo("13.00");
        assertThat(countPosting(reference)).isOne();
        assertThat(reconciliation.reconcile().balanced()).isTrue();
    }

    @Test
    void oppositeTransfersUseTheSameLockOrder() throws Exception {
        Account left = fixture();
        Account right = fixture();
        deposit(left, "20.00");
        deposit(right, "20.00");
        assertThat(race(() -> outcome(() -> transactions.transfer(left.customerId(), left.id(),
                        right.transferReference(), UUID.randomUUID(), "7.00", "MYR")),
                () -> outcome(() -> transactions.transfer(right.customerId(), right.id(),
                        left.transferReference(), UUID.randomUUID(), "5.00", "MYR"))))
                .containsExactly("POSTED", "POSTED");
        assertThat(balance(left)).isEqualByComparingTo("18.00");
        assertThat(balance(right)).isEqualByComparingTo("22.00");
    }

    @Test
    void databaseRejectsMutationsAndRollsBackAnOverflowAfterDebiting() {
        Account source = fixture();
        Account full = fixture();
        UUID deposit = deposit(source, "2.00");
        deposit(full, "99999999999999999.99");
        assertThatThrownBy(() -> runtime.update("UPDATE ledger_entry SET amount = 3 WHERE journal_id = ?", deposit))
                .isInstanceOf(DataAccessException.class).rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> runtime.update("DELETE FROM ledger_journal WHERE id = ?", deposit))
                .isInstanceOf(DataAccessException.class).rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> runtime.update("UPDATE bank_account SET balance = 3 WHERE id = ?", source.id()))
                .isInstanceOf(DataAccessException.class).rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> ownerJdbc().update("DELETE FROM ledger_entry WHERE journal_id = ?", deposit))
                .isInstanceOf(DataAccessException.class).rootCause().hasMessageContaining("immutable");

        UUID failed = UUID.randomUUID();
        assertThatThrownBy(() -> runtime.queryForObject("""
                SELECT public.post_bank_transaction(?, 'TRANSFER', ?, ?, 1.00)
                """, UUID.class, failed, source.id(), full.id()))
                .isInstanceOf(DataAccessException.class).rootCause().hasMessageContaining("numeric field overflow");
        assertThat(balance(source)).isEqualByComparingTo("2.00");
        assertThat(balance(full)).isEqualByComparingTo("99999999999999999.99");
        assertThat(countPosting(failed)).isZero();
        assertThat(runtime.queryForObject("SELECT count(*) FROM ledger_journal WHERE id = ?", Integer.class, failed))
                .isZero();
        assertThat(reconciliation.reconcile().balanced()).isTrue();
    }

    @Test
    void reconciliationDetectsDriftAndReadsOneSnapshotAcrossAConcurrentCommit() {
        Account account = fixture();
        deposit(account, "3.00");
        JdbcTemplate owner = ownerJdbc();
        try {
            owner.update("UPDATE bank_account SET balance = 4 WHERE id = ?", account.id());
            TransactionTemplate snapshot = new TransactionTemplate(transactionManager);
            snapshot.setReadOnly(true);
            snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
            try (var writer = Executors.newSingleThreadExecutor()) {
                snapshot.executeWithoutResult(ignored -> {
                    assertThat(reconciliation.reconcile().differences()).anySatisfy(difference -> {
                        assertThat(difference.accountId()).isEqualTo(account.id());
                        assertThat(difference.projectedBalance()).isEqualByComparingTo("4.00");
                        assertThat(difference.ledgerBalance()).isEqualByComparingTo("3.00");
                    });
                    await(() -> writer.submit(() -> owner.update(
                            "UPDATE bank_account SET balance = 3 WHERE id = ?", account.id())).get(10, TimeUnit.SECONDS));
                    assertThat(reconciliation.reconcile().differences())
                            .anyMatch(difference -> difference.accountId().equals(account.id()));
                });
            }
            assertThat(reconciliation.reconcile().balanced()).isTrue();
        } finally {
            owner.update("UPDATE bank_account SET balance = 3 WHERE id = ?", account.id());
        }
    }

    private Account fixture() {
        UUID owner = UUID.randomUUID();
        registerFixture(owner);
        customers.save(owner, "Simulated customer");
        return accounts.open(owner);
    }

    private static void registerFixture(UUID id) {
        ownerJdbc().update("INSERT INTO identity_link (id, issuer, subject) VALUES (?, 'test', ?)", id, id.toString());
    }

    private static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor
            user(String name) {
        return org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(name)
                .roles("CUSTOMER");
    }

    private UUID deposit(Account account, String amount) {
        UUID id = UUID.randomUUID();
        transactions.deposit(account.customerId(), account.id(), id, amount, "MYR");
        return id;
    }

    private BigDecimal balance(Account account) {
        return accounts.requireOwned(account.customerId(), account.id()).balance();
    }

    private int countPosting(UUID operation) {
        return runtime.queryForObject("SELECT count(*) FROM bank_transaction WHERE id = ?", Integer.class, operation);
    }

    private void assertClearingEntry(UUID journal, String side, String amount) {
        BigDecimal entry = runtime.queryForObject("""
                SELECT e.amount FROM ledger_entry e JOIN ledger_account a ON a.id = e.ledger_account_id
                WHERE a.code = 'SIMULATOR_CLEARING' AND e.journal_id = ? AND e.side = ?
                """, BigDecimal.class, journal, side);
        assertThat(entry).isEqualByComparingTo(amount);
    }

    private static String outcome(Runnable operation) {
        try {
            operation.run();
            return "POSTED";
        } catch (BankProblem rejected) {
            return rejected.code();
        }
    }

    private static List<String> race(Callable<String> first, Callable<String> second) throws Exception {
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var left = pool.submit(() -> {
                barrier.await(5, TimeUnit.SECONDS);
                return first.call();
            });
            var right = pool.submit(() -> {
                barrier.await(5, TimeUnit.SECONDS);
                return second.call();
            });
            return List.of(left.get(10, TimeUnit.SECONDS), right.get(10, TimeUnit.SECONDS));
        }
    }

    private static void await(Callable<?> work) {
        try {
            work.call();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        } catch (Exception failure) {
            throw new AssertionError(failure);
        }
    }

    private static String movement(UUID id, String amount, String currency) {
        return """
                {"operationReference":"%s","amount":%s,"currency":"%s"}
                """.formatted(id, amount, currency);
    }

    private static MockHttpServletRequestBuilder posting(String path, Object... pathVariables) {
        return post(path, pathVariables).header("Idempotency-Key", UUID.randomUUID().toString());
    }

    private static String transfer(UUID id, UUID source, UUID destination) {
        return """
                {"operationReference":"%s","sourceAccountId":"%s","destinationReference":"%s",
                 "amount":"25.00","currency":"MYR"}
                """.formatted(id, source, destination);
    }
}
