package com.bankjava.config;

import com.bankjava.identity.IdentityService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

import static org.springframework.http.HttpStatus.FORBIDDEN;

@Configuration
class WebSecurityConfiguration {
    private final IdentityService identities;
    private final int managementPort;
    private final int applicationPort;

    WebSecurityConfiguration(IdentityService identities, @Value("${management.server.port}") int managementPort,
            @Value("${server.port}") int applicationPort) {
        this.identities = identities;
        this.managementPort = managementPort;
        this.applicationPort = applicationPort;
    }

    @Bean
    @Order(1)
    SecurityFilterChain bearerSecurity(HttpSecurity http, ObjectProvider<OidcConfiguration.Flow> oidc) throws Exception {
        OidcConfiguration.Flow flow = oidc.getIfAvailable();
        http.securityMatcher(request -> request.getRequestURI().startsWith(request.getContextPath() + "/api/v1/")
                        && request.getHeader(HttpHeaders.AUTHORIZATION) != null)
                .csrf(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(errors -> errors.authenticationEntryPoint(new BearerTokenAuthenticationEntryPoint()));
        if (flow != null) {
            http.oauth2ResourceServer(resource -> resource.jwt(jwt -> jwt.decoder(flow.decoder())
                    .jwtAuthenticationConverter(flow.jwtConverter())));
        }
        return http.authorizeHttpRequests(requests -> {
            bankingRoutes(requests);
            requests.anyRequest().denyAll();
        }).build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain webSecurity(HttpSecurity http, ObjectProvider<OidcConfiguration.Flow> oidc) throws Exception {
        OidcConfiguration.Flow flow = oidc.getIfAvailable();
        if (flow == null) {
            http.logout(AbstractHttpConfigurer::disable);
        } else {
            http.oauth2Login(login -> login.clientRegistrationRepository(flow.clients())
                            .authorizationEndpoint(endpoint -> endpoint.authorizationRequestResolver(flow.resolver()))
                            .userInfoEndpoint(info -> info.oidcUserService(flow.userService()))
                            .successHandler(flow.loginSuccess()))
                    .logout(logout -> logout.logoutSuccessHandler(flow.logoutSuccess()));
        }
        return http
                .requestCache(AbstractHttpConfigurer::disable)
                .exceptionHandling(exceptions -> exceptions.authenticationEntryPoint(new HttpStatusEntryPoint(FORBIDDEN)))
                .authorizeHttpRequests(requests -> {
                    requests.requestMatchers(request -> managementPort != applicationPort
                                    && request.getLocalPort() == managementPort
                                    && "127.0.0.1".equals(request.getRemoteAddr())
                                    && "GET".equals(request.getMethod())
                                    && (request.getContextPath() + "/actuator/prometheus").equals(request.getRequestURI()))
                            .permitAll();
                    requests.requestMatchers(HttpMethod.GET, "/api/v1/health", "/actuator/health",
                                "/v3/api-docs", "/v3/api-docs.yaml", "/v3/api-docs/swagger-config",
                                "/swagger-ui.html", "/swagger-ui/**").permitAll();
                    if (flow != null) {
                        requests.requestMatchers(HttpMethod.GET, "/oauth2/authorization/keycloak",
                                "/login/oauth2/code/keycloak").permitAll();
                    }
                    requests.requestMatchers(HttpMethod.GET, "/api/v1/session").access(active());
                    bankingRoutes(requests);
                    requests.anyRequest().denyAll();
                })
                .build();
    }

    private void bankingRoutes(AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry requests) {
        requests.requestMatchers(HttpMethod.GET, "/api/v1/admin/health", "/api/v1/admin/events").access(active("ROLE_OPERATIONS"))
                .requestMatchers(HttpMethod.GET, "/api/v1/admin/customers", "/api/v1/admin/accounts",
                        "/api/v1/admin/transactions").access(active("ROLE_SUPPORT_READER", "ROLE_SUPPORT_OPERATOR"))
                .requestMatchers(HttpMethod.PATCH, "/api/v1/admin/customers/{id}/status",
                        "/api/v1/admin/accounts/{id}/status").access(active("ROLE_SUPPORT_OPERATOR"))
                .requestMatchers(HttpMethod.GET, "/api/v1/admin/payments").access(active("ROLE_PAYMENTS_OPERATOR"))
                .requestMatchers(HttpMethod.POST, "/api/v1/admin/payments/{id}/reversals").access(active("ROLE_PAYMENTS_OPERATOR"))
                .requestMatchers(HttpMethod.GET, "/api/v1/admin/risk-cases").access(active("ROLE_RISK_REVIEWER"))
                .requestMatchers(HttpMethod.PATCH, "/api/v1/admin/risk-cases/{id}").access(active("ROLE_RISK_REVIEWER"))
                .requestMatchers(HttpMethod.GET, "/api/v1/admin/audit-events").access(active("ROLE_AUDITOR"))
                .requestMatchers(HttpMethod.GET, "/api/v1/admin/reconciliation-runs",
                        "/api/v1/admin/reconciliation-runs/{id}")
                .access(active("ROLE_RECONCILIATION_READER", "ROLE_RECONCILIATION_OPERATOR", "ROLE_AUDITOR"))
                .requestMatchers(HttpMethod.POST, "/api/v1/admin/reconciliation-runs")
                .access(active("ROLE_RECONCILIATION_OPERATOR"))
                .requestMatchers(HttpMethod.GET, "/api/v1/customers/me", "/api/v1/accounts",
                        "/api/v1/accounts/{accountId}", "/api/v1/transactions", "/api/v1/transactions/{id}",
                        "/api/v1/notifications", "/api/v1/merchants", "/api/v1/payments/{id}", "/api/v1/accounts/{id}/statements")
                .access(active("ROLE_CUSTOMER"))
                .requestMatchers(HttpMethod.PUT, "/api/v1/customers/me", "/api/v1/notifications/{id}/read")
                .access(active("ROLE_CUSTOMER"))
                .requestMatchers(HttpMethod.PATCH, "/api/v1/accounts/{accountId}").access(active("ROLE_CUSTOMER"))
                .requestMatchers(HttpMethod.POST, "/api/v1/accounts", "/api/v1/accounts/{accountId}/deposits",
                        "/api/v1/accounts/{accountId}/withdrawals", "/api/v1/accounts/{accountId}/freeze",
                                "/api/v1/transfers", "/api/v1/payments").access(active("ROLE_CUSTOMER"));
    }

    private AuthorizationManager<RequestAuthorizationContext> active(String... authorities) {
        var required = java.util.Set.of(authorities);
        return (authentication, context) -> {
            Authentication principal = authentication.get();
            var session = context.getRequest().getSession(false);
            if (session != null && principal instanceof org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken
                    && System.currentTimeMillis() - session.getCreationTime() >= java.time.Duration.ofHours(8).toMillis()) {
                session.invalidate();
                return new AuthorizationDecision(false);
            }
            boolean role = required.isEmpty() || principal.getAuthorities().stream()
                    .anyMatch(granted -> required.contains(granted.getAuthority()));
            return new AuthorizationDecision(principal.isAuthenticated() && role && identities.active(principal.getName()));
        };
    }
}
