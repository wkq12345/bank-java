package com.bankjava.config;

import org.springframework.http.HttpStatus;

public class BankProblem extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    public BankProblem(HttpStatus status, String code, String detail) {
        super(detail);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public static BankProblem notFound() {
        return new BankProblem(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "The requested resource is unavailable.");
    }
}
