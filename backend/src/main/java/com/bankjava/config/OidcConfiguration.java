package com.bankjava.config;

import com.bankjava.audit.AuditLog;
import com.bankjava.identity.IdentityService;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.web.logout.OidcClientInitiatedLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrations;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.logout.LogoutSuccessHandler;

@Configuration
@ConditionalOnProperty(name = "bank-java.oidc.enabled", havingValue = "true")
class OidcConfiguration {
    @Bean
    Flow oidcFlow(@Value("${bank-java.oidc.issuer}") String issuer,
            @Value("${bank-java.oidc.client-secret}") String secret,
            @Value("${bank-java.oidc.browser-origin}") String browserOrigin,
            IdentityService identities, AuditLog audit) {
        ClientRegistration client = ClientRegistrations.fromIssuerLocation(issuer)
                .registrationId("keycloak").clientId("bank-java-browser").clientSecret(secret)
                .scope("openid").redirectUri(browserOrigin + "/login/oauth2/code/keycloak").build();
        var clients = new InMemoryClientRegistrationRepository(client);
        var resolver = new DefaultOAuth2AuthorizationRequestResolver(clients, "/oauth2/authorization");
        resolver.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());
        OAuth2UserService<OidcUserRequest, OidcUser> userService = request -> {
            var token = request.getIdToken();
            UUID id = identities.identify(issuer, token.getSubject());
            var claims = new java.util.HashMap<>(token.getClaims());
            claims.put("bank_java_identity", id.toString());
            // ID token claims are already verified by Spring before this mapping.
            var userInfo = new org.springframework.security.oauth2.core.oidc.OidcUserInfo(claims);
            return new DefaultOidcUser(identities.authorities(token.getClaims()), token, userInfo, "bank_java_identity");
        };
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(client.getProviderDetails().getJwkSetUri()).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(issuer),
                jwt -> validateAccessToken(jwt, "bank-java-api")));
        Converter<Jwt, AbstractAuthenticationToken> jwtConverter = jwt ->
                new JwtAuthenticationToken(jwt, identities.authorities(jwt.getClaims()),
                        identities.identify(issuer, jwt.getSubject()).toString());
        AuthenticationSuccessHandler success = (request, response, authentication) -> {
            audit.record(UUID.fromString(authentication.getName()), "LOGIN", null);
            response.sendRedirect(browserOrigin + "/");
        };
        var providerLogout = new OidcClientInitiatedLogoutSuccessHandler(clients);
        providerLogout.setPostLogoutRedirectUri(browserOrigin + "/");
        LogoutSuccessHandler logout = (request, response, authentication) -> {
            if (authentication != null) {
                audit.record(UUID.fromString(authentication.getName()), "LOGOUT", null);
            }
            providerLogout.onLogoutSuccess(request, response, authentication);
        };
        return new Flow(clients, resolver, userService, decoder, jwtConverter, success, logout);
    }

    static OAuth2TokenValidatorResult validateAccessToken(Jwt token, String audience) {
        List<String> audiences = token.getAudience();
        if ("Bearer".equals(token.getClaimAsString("typ")) && token.getExpiresAt() != null
                && token.getSubject() != null && !token.getSubject().isBlank()
                && audiences != null && audiences.contains(audience)) {
            return OAuth2TokenValidatorResult.success();
        }
        return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token",
                "Expected an access token issued for the bank-java API.", null));
    }

    record Flow(ClientRegistrationRepository clients, DefaultOAuth2AuthorizationRequestResolver resolver,
            OAuth2UserService<OidcUserRequest, OidcUser> userService, JwtDecoder decoder,
            Converter<Jwt, AbstractAuthenticationToken> jwtConverter,
            AuthenticationSuccessHandler loginSuccess, LogoutSuccessHandler logoutSuccess) {
    }
}
