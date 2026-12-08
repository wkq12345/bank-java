package com.bankjava.transaction;

import com.bankjava.config.BankProblem;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;

public final class Money {
    public static final BigDecimal MAX = new BigDecimal("99999999999999999.99");
    private static final Pattern DECIMAL = Pattern.compile("[0-9]{1,17}(?:\\.[0-9]{1,2})?");

    private Money() {
    }

    public static BigDecimal parse(String amount, String currency) {
        if (!"MYR".equals(currency) || amount == null || !DECIMAL.matcher(amount).matches()) {
            throw invalidAmount();
        }
        BigDecimal value = new BigDecimal(amount).setScale(2, RoundingMode.UNNECESSARY);
        if (value.signum() <= 0 || value.compareTo(MAX) > 0) {
            throw invalidAmount();
        }
        return value;
    }

    private static BankProblem invalidAmount() {
        return new BankProblem(HttpStatus.BAD_REQUEST, "INVALID_MONEY",
                "Enter a positive MYR amount with at most two decimal places.");
    }
}
