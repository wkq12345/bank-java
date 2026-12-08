package com.bankjava.identity;

import java.util.List;
import java.util.Map;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class SessionController {
    @GetMapping("/session")
    Session session(Authentication authentication, CsrfToken csrf) {
        return new Session(authentication.getName(),
                authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList(),
                csrf.getParameterName(), csrf.getToken());
    }

    @GetMapping("/admin/health")
    Map<String, String> administrationHealth() {
        return Map.of("status", "UP");
    }

    record Session(String id, List<String> roles, String csrfParameter, String csrfToken) {
    }
}
