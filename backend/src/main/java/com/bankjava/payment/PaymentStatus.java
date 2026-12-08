package com.bankjava.payment;

import com.bankjava.config.BankProblem;
import org.springframework.http.HttpStatus;

public enum PaymentStatus {
    PENDING, POSTED, REJECTED, REVERSED;

    public PaymentStatus transitionTo(PaymentStatus next) {
        boolean valid = switch (this) {
            case PENDING -> next == POSTED || next == REJECTED;
            case POSTED -> next == REVERSED;
            case REJECTED, REVERSED -> false;
        };
        if (!valid) {
            throw new BankProblem(HttpStatus.CONFLICT, "INVALID_PAYMENT_TRANSITION",
                    "This payment cannot move to the requested state.");
        }
        return next;
    }
}
