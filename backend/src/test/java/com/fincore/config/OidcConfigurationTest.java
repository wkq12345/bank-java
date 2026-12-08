package com.fincore.config;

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
        assertThat(OidcConfiguration.validateAccessToken(token("Bearer", "fincore-api", expiry),
                "fincore-api").hasErrors()).isFalse();
        assertThat(OidcConfiguration.validateAccessToken(token("ID", "fincore-api", expiry),
                "fincore-api").hasErrors()).isTrue();
        assertThat(OidcConfiguration.validateAccessToken(token("Bearer", "unrelated", expiry),
                "fincore-api").hasErrors()).isTrue();
        assertThat(OidcConfiguration.validateAccessToken(token("Bearer", "fincore-api", null),
                "fincore-api").hasErrors()).isTrue();
    }

    @Test
    void standardValidatorRejectsWrongIssuerAndExpiredToken() {
        var validators = JwtValidators.createDefaultWithIssuer("https://identity.example/realms/fincore");
        assertThat(validators.validate(token("Bearer", "fincore-api", Instant.now().plusSeconds(120)))
                .hasErrors()).isTrue();
        var correctIssuer = JwtValidators.createDefaultWithIssuer("https://keycloak.example/realms/fincore");
        assertThat(correctIssuer.validate(token("Bearer", "fincore-api", Instant.now().minusSeconds(120)))
                .hasErrors()).isTrue();
    }

    private static Jwt token(String kind, String audience, Instant expiresAt) {
        var builder = Jwt.withTokenValue("fixture").header("alg", "RS256")
                .subject("synthetic").issuer("https://keycloak.example/realms/fincore")
                .claim("typ", kind).audience(List.of(audience));
        if (expiresAt != null) {
            builder.expiresAt(expiresAt);
        }
        return builder.build();
    }
}
