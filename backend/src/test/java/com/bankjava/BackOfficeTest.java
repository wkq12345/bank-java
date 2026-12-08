package com.bankjava;

import com.bankjava.account.AccountService;
import com.bankjava.customer.CustomerService;
import com.bankjava.notification.TransactionPostedEvent;
import com.bankjava.payment.PaymentService;
import com.bankjava.payment.PaymentStatus;
import com.bankjava.reconciliation.ReconciliationBatch;
import com.bankjava.risk.RiskReview;
import com.bankjava.transaction.TransactionService;
import java.time.LocalDate;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class BackOfficeTest extends DisposablePostgresTest {
    @Autowired private AccountService accounts;
    @Autowired private CustomerService customers;
    @Autowired private PaymentService payments;
    @Autowired private TransactionService postings;
    @Autowired private ReconciliationBatch.Runs reconciliation;
    @Autowired private RiskReview risk;
    @Autowired private MockMvc mvc;

    @Test
    void merchantPostingAndReversalBalanceAndAppearOnStatement() throws Exception {
        UUID owner = identity();
        var account = accounts.open(owner);
        postings.deposit(owner, account.id(), UUID.randomUUID(), "25.00", "MYR");
        UUID merchant = payments.merchants().getFirst().id();
        UUID paymentId = UUID.randomUUID();
        String paymentKey = paymentId.toString();
        var payment = payments.pay(owner, paymentId, account.id(), merchant, paymentKey, "7.50", "MYR");
        assertThat(payment.status()).isEqualTo(PaymentStatus.POSTED);
        assertThat(payments.pay(owner, paymentId, account.id(), merchant, paymentKey, "7.5", "MYR").id())
                .isEqualTo(paymentId);
        assertThat(accounts.requireOwned(owner, account.id()).balance()).isEqualByComparingTo("17.50");

        UUID reversal = UUID.randomUUID();
        var reversed = payments.reverse(owner, paymentId, reversal, reversal.toString(), "Simulated correction");
        assertThat(reversed.status()).isEqualTo(PaymentStatus.REVERSED);
        assertThat(reversed.reversalId()).isEqualTo(reversal);
        assertThat(payments.reverse(owner, paymentId, reversal, reversal.toString(), "Simulated correction").reversalId())
                .isEqualTo(reversal);
        assertThat(accounts.requireOwned(owner, account.id()).balance()).isEqualByComparingTo("25.00");
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        mvc.perform(get("/api/v1/accounts/{id}/statements", account.id())
                        .with(user(owner.toString()).roles("CUSTOMER"))
                        .param("from", today.minusDays(1).toString()).param("to", today.plusDays(1).toString()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(",PAYMENT,-7.50,17.50")))
                .andExpect(content().string(containsString(",REVERSAL,7.50,25.00")));
        mvc.perform(get("/api/v1/admin/payments").with(user(owner.toString()).roles("CUSTOMER")))
                .andExpect(status().isForbidden());
        UUID runId = reconciliation.start(owner);
        assertThat(reconciliation.report(runId).balanced()).isTrue();
    }

    @Test
    void flagsOneCaseForRepeatedEventsAndRecordsAnAuthorizedReview() throws Exception {
        UUID owner = identity();
        UUID reviewer = identity();
        var account = accounts.open(owner);
        UUID reference = UUID.randomUUID();
        postings.deposit(owner, account.id(), reference, "1000.00", "MYR");
        var event = new TransactionPostedEvent(UUID.randomUUID(), 1, TransactionPostedEvent.TYPE,
                reference, reference, Instant.now(), List.of(owner));
        risk.evaluate(event);
        risk.evaluate(event);
        var cases = risk.list().stream().filter(item -> item.transactionId().equals(reference)).toList();
        assertThat(cases).hasSize(1);
        UUID caseId = cases.getFirst().id();
        String body = "{\"status\":\"REVIEWED\",\"reason\":\"Synthetic review\"}";
        mvc.perform(patch("/api/v1/admin/risk-cases/{id}", caseId).with(user(owner.toString()).roles("CUSTOMER"))
                        .with(csrf()).contentType("application/json").content(body))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/v1/admin/risk-cases/{id}", caseId).with(user(reviewer.toString()).roles("RISK_REVIEWER"))
                        .with(csrf()).contentType("application/json").content(body))
                .andExpect(status().isNoContent());
        assertThat(ownerJdbc().queryForObject("""
                SELECT reason FROM audit_event WHERE actor_id = ? AND target_id = ? AND action = 'RISK_REVIEWED'
                """, String.class, reviewer, caseId)).isEqualTo("Synthetic review");
    }

    private UUID identity() {
        UUID id = UUID.randomUUID();
        ownerJdbc().update("INSERT INTO identity_link (id, issuer, subject) VALUES (?, 'test', ?)", id, id.toString());
        customers.save(id, "Simulated merchant customer");
        return id;
    }
}
