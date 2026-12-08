package com.bankjava.admin;

import com.bankjava.account.AccountService;
import com.bankjava.reconciliation.ReconciliationBatch;
import com.bankjava.reconciliation.ReconciliationService;
import com.bankjava.risk.RiskReview;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
class AdministrationController {
    private final BackOffice office;
    private final RiskReview risk;
    private final ReconciliationBatch.Runs runs;

    AdministrationController(BackOffice office, RiskReview risk, ReconciliationBatch.Runs runs) {
        this.office = office;
        this.risk = risk;
        this.runs = runs;
    }

    @GetMapping("/customers")
    List<Map<String, Object>> customers() { return office.customers(); }

    @GetMapping("/accounts")
    List<Map<String, Object>> accounts() { return office.accounts(); }

    @GetMapping("/transactions")
    List<Map<String, Object>> transactions() { return office.transactions(); }

    @GetMapping("/payments")
    List<Map<String, Object>> payments() { return office.payments(); }

    @GetMapping("/audit-events")
    List<Map<String, Object>> auditEvents() { return office.auditEvents(); }

    @GetMapping("/risk-cases")
    List<RiskReview.Case> riskCases() { return risk.list(); }

    @PatchMapping("/risk-cases/{id}")
    ResponseEntity<Void> review(Principal principal, @PathVariable UUID id, @Valid @RequestBody Review request) {
        risk.review(actor(principal), id, request.status(), request.reason());
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/customers/{id}/status")
    ResponseEntity<Void> customerStatus(Principal principal, @PathVariable UUID id,
            @Valid @RequestBody CustomerStatus request) {
        office.customerStatus(actor(principal), id, request.active(), request.reason());
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/accounts/{id}/status")
    ResponseEntity<Void> accountStatus(Principal principal, @PathVariable UUID id, @Valid @RequestBody AccountStatus request) {
        office.accountStatus(actor(principal), id, request.status(), request.reason());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/reconciliation-runs")
    ResponseEntity<RunReference> startRun(Principal principal) {
        UUID id = runs.start(actor(principal));
        return ResponseEntity.accepted().location(URI.create("/api/v1/admin/reconciliation-runs/" + id))
                .body(new RunReference(id));
    }

    @GetMapping("/reconciliation-runs")
    List<ReconciliationBatch.Summary> runs() { return runs.list(); }

    @GetMapping("/reconciliation-runs/{id}")
    ReconciliationService.Report run(@PathVariable UUID id) { return runs.report(id); }

    private static UUID actor(Principal principal) { return UUID.fromString(principal.getName()); }

    record Review(@NotNull RiskReview.Status status, @NotBlank @Size(max = 240) String reason) {
    }

    record CustomerStatus(@NotNull Boolean active, @NotBlank @Size(max = 240) String reason) {
    }

    record AccountStatus(@NotNull AccountService.Status status, @NotBlank @Size(max = 240) String reason) {
    }

    record RunReference(UUID id) {
    }
}
