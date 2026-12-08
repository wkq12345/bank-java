package com.bankjava.foundation.api;

import com.bankjava.foundation.application.FoundationStatusService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class HealthController {
    private final FoundationStatusService status;

    HealthController(FoundationStatusService status) {
        this.status = status;
    }

    @GetMapping("/api/v1/health")
    @Operation(summary = "Read the bank-java simulation service status")
    @ApiResponse(responseCode = "200", description = "Simulation settings are available")
    @ApiResponse(responseCode = "503", description = "The service is temporarily unavailable",
            content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(implementation = ProblemDetail.class)))
    HealthResponse health() {
        return new HealthResponse(HealthResponse.Status.UP, status.currency(), true);
    }
}
