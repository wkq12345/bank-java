package com.fincore.foundation.api;

public record HealthResponse(Status status, String currency, boolean simulated) {
    public enum Status {
        UP
    }
}
