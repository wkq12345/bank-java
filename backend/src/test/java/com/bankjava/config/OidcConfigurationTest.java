package com.bankjava.config;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidators;

import static org.assertj.core.api.Assertions.assertThat;

class OidcConfigurationTest {
    @Test
    void bearerRequiresApiAudienceAccessTokenTypeAndExpiry() {
        Instant expiry = Instant.now().plusSeconds(120);
        assertThat(OidcConfiguration.validateAccessToken(token("Bearer", "bank-java-api", expiry),
                "bank-java-api").hasErrors()).isFalse();
        assertThat(OidcConfiguration.validateAccessToken(token("ID", "bank-java-api", expiry),
                "bank-java-api").hasErrors()).isTrue();
        assertThat(OidcConfiguration.validateAccessToken(token("Bearer", "unrelated", expiry),
                "bank-java-api").hasErrors()).isTrue();
        assertThat(OidcConfiguration.validateAccessToken(token("Bearer", "bank-java-api", null),
                "bank-java-api").hasErrors()).isTrue();
    }

    @Test
    void standardValidatorRejectsWrongIssuerAndExpiredToken() {
        var validators = JwtValidators.createDefaultWithIssuer("https://identity.example/realms/bank-java");
        assertThat(validators.validate(token("Bearer", "bank-java-api", Instant.now().plusSeconds(120)))
                .hasErrors()).isTrue();
        var correctIssuer = JwtValidators.createDefaultWithIssuer("https://keycloak.example/realms/bank-java");
        assertThat(correctIssuer.validate(token("Bearer", "bank-java-api", Instant.now().minusSeconds(120)))
                .hasErrors()).isTrue();
    }

    private static Jwt token(String kind, String audience, Instant expiresAt) {
        var builder = Jwt.withTokenValue("fixture").header("alg", "RS256")
                .subject("synthetic").issuer("https://keycloak.example/realms/bank-java")
                .claim("typ", kind).audience(List.of(audience));
        if (expiresAt != null) {
            builder.expiresAt(expiresAt);
        }
        return builder.build();
    }
}
