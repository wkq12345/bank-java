package com.fincore;

import com.fincore.config.BankProblem;
import org.junit.jupiter.api.Test;

import static com.fincore.payment.PaymentStatus.PENDING;
import static com.fincore.payment.PaymentStatus.POSTED;
import static com.fincore.payment.PaymentStatus.REJECTED;
import static com.fincore.payment.PaymentStatus.REVERSED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentStatusTest {
    @Test
    void onlyAllowsDeclaredTransitions() {
        assertThat(PENDING.transitionTo(POSTED).transitionTo(REVERSED)).isEqualTo(REVERSED);
        assertThat(PENDING.transitionTo(REJECTED)).isEqualTo(REJECTED);
        assertThatThrownBy(() -> PENDING.transitionTo(REVERSED)).isInstanceOf(BankProblem.class);
        assertThatThrownBy(() -> REVERSED.transitionTo(POSTED)).isInstanceOf(BankProblem.class);
        assertThatThrownBy(() -> REJECTED.transitionTo(POSTED)).isInstanceOf(BankProblem.class);
    }
}
