package com.bankjava.foundation.application;

public class FoundationUnavailableException extends RuntimeException {
    public FoundationUnavailableException() {
        super("Simulation settings are missing");
    }
}
