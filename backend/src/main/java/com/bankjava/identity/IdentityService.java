package com.bankjava.identity;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IdentityService {
    private static final Set<String> KNOWN_ROLES = Set.of("customer", "operations", "auditor",
            "support-reader", "support-operator", "payments-operator", "risk-reviewer",
            "reconciliation-reader", "reconciliation-operator");
    private final JdbcClient jdbc;

    public IdentityService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public UUID identify(String issuer, String subject) {
        var existing = lookup(issuer, subject);
        if (existing.isPresent()) {
            return existing.get();
        }
        jdbc.sql("INSERT INTO identity_link (issuer, subject) VALUES (?, ?) ON CONFLICT DO NOTHING")
                .params(issuer, subject).update();
        return lookup(issuer, subject).orElseThrow();
    }

    private java.util.Optional<UUID> lookup(String issuer, String subject) {
        return jdbc.sql("SELECT id FROM identity_link WHERE issuer = ? AND subject = ?")
                .params(issuer, subject).query(UUID.class).optional();
    }

    public boolean active(String name) {
        try {
            return jdbc.sql("SELECT active FROM identity_link WHERE id = ?")
                    .param(UUID.fromString(name)).query(Boolean.class).optional().orElse(false);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    public List<GrantedAuthority> authorities(Map<String, Object> claims) {
        if (!(claims.get("bank_java_roles") instanceof List<?> roles)) {
            return List.of();
        }
        return roles.stream()
                .filter(String.class::isInstance)
                .map(String.class::cast)
                .filter(KNOWN_ROLES::contains)
                .distinct()
                .<GrantedAuthority>map(role -> new SimpleGrantedAuthority(
                        "ROLE_" + role.toUpperCase(java.util.Locale.ROOT).replace('-', '_')))
                .toList();
    }
}
