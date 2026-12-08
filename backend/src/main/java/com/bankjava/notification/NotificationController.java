package com.bankjava.notification;

import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class NotificationController {
    private final NotificationInbox inbox;
    private final Outbox outbox;

    NotificationController(NotificationInbox inbox, Outbox outbox) {
        this.inbox = inbox;
        this.outbox = outbox;
    }

    @GetMapping("/notifications")
    List<NotificationInbox.Notification> inbox(Principal principal, @RequestParam(required = false) UUID before) {
        return inbox.list(UUID.fromString(principal.getName()), before);
    }

    @PutMapping("/notifications/{id}/read")
    ResponseEntity<Void> markRead(Principal principal, @PathVariable UUID id) {
        inbox.markRead(UUID.fromString(principal.getName()), id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/admin/events")
    Outbox.Pending pending() {
        return outbox.pending();
    }
}
