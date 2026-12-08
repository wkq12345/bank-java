package com.bankjava.audit;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public class AuditLog {
    private final JdbcClient jdbc;

    public AuditLog(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void record(UUID actor, String action, UUID target) {
        record(actor, action, target, null);
    }

    public void record(UUID actor, String action, UUID target, String reason) {
        jdbc.sql("INSERT INTO audit_event (actor_id, action, target_id, reason) VALUES (?, ?, ?, ?)")
                .param(actor).param(action).param(target).param(reason).update();
    }
}
