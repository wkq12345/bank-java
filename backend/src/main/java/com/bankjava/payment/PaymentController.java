package com.bankjava.payment;

import com.bankjava.config.BankProblem;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class PaymentController {
    private final PaymentService payments;

    PaymentController(PaymentService payments) {
        this.payments = payments;
    }

    @GetMapping("/merchants")
    List<PaymentService.Merchant> merchants() {
        return payments.merchants();
    }

    @PostMapping("/payments")
    ResponseEntity<PaymentView> create(Principal principal, @RequestHeader("Idempotency-Key") String key,
            @Valid @RequestBody PaymentRequest request) {
        if (!(request.amount() instanceof String amount)) {
            throw new BankProblem(HttpStatus.BAD_REQUEST, "INVALID_MONEY", "Send the amount as a decimal string.");
        }
        var payment = payments.pay(UUID.fromString(principal.getName()), request.operationReference(),
                request.sourceAccountId(), request.merchantId(), key, amount, request.currency());
        if (payment.status() == PaymentStatus.REJECTED) {
            return ResponseEntity.unprocessableContent().body(view(payment, PaymentStatus.REJECTED, null));
        }
        return ResponseEntity.created(URI.create("/api/v1/payments/" + payment.id()))
                .body(view(payment, PaymentStatus.POSTED, null));
    }

    @GetMapping("/payments/{id}")
    PaymentView read(Principal principal, @PathVariable UUID id) {
        var payment = payments.find(UUID.fromString(principal.getName()), id);
        return view(payment, payment.status(), payment.reversalId());
    }

    @PostMapping("/admin/payments/{id}/reversals")
    PaymentView reverse(Principal principal, @PathVariable UUID id, @RequestHeader("Idempotency-Key") String key,
            @Valid @RequestBody ReversalRequest request) {
        var payment = payments.reverse(UUID.fromString(principal.getName()), id, request.operationReference(), key,
                request.reason());
        return view(payment, payment.status(), payment.reversalId());
    }

    private static PaymentView view(PaymentService.Payment payment, PaymentStatus status, UUID reversal) {
        return new PaymentView(payment.id(), payment.merchantId(), payment.accountId(), payment.amount().toPlainString(),
                "MYR", status, payment.rejectionCode(), reversal);
    }

    record PaymentRequest(@NotNull UUID operationReference, @NotNull UUID sourceAccountId, @NotNull UUID merchantId,
            @NotNull Object amount, @NotBlank String currency) {
    }

    record ReversalRequest(@NotNull UUID operationReference, @NotBlank @Size(max = 240) String reason) {
    }

    record PaymentView(UUID id, UUID merchantId, UUID sourceAccountId, String amount, String currency,
            PaymentStatus status, String rejectionCode, UUID reversalId) {
    }
}
