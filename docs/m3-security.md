# M3 Security

bank-java uses Keycloak 26.8.2 for local OIDC. Spring Security maintains a browser session after authorization-code login with S256 PKCE. The SPA presents an opaque HttpOnly, SameSite=Lax cookie and obtains a CSRF token from `GET /api/v1/session`. Logout is a CSRF-protected form POST that invalidates the local session and redirects through the provider's end-session flow.

The API selects a separate stateless security chain when an Authorization header is present. Spring verifies the JWT signature and issuer, checks timestamps, and requires a Keycloak bearer type, an expiration time, a subject and the `bank-java-api` audience. An ID token cannot authenticate the bearer API. The browser stores no access token in JavaScript storage.

The `IdentityService` maps issuer and subject to a stable UUID. Controllers obtain that UUID from the authenticated principal. Roles come from an allowlist of signed Keycloak claims. Local status is checked on protected requests, customer role is required on banking routes, and operations role is required on the administration health endpoint. Account ownership is checked in application logic and scoped SQL. Customer self-freeze uses the same database row lock as posting. Financial and freeze audit records commit with their business writes.

## Run locally

See [Local development](local-development.md) for the current Compose, Maven and React commands. Keycloak owns the login page, and the browser returns through the Vite proxy.

## Java design

The browser and API use distinct Spring Security filter chains, selected before a controller executes. A browser login combines an OIDC principal with an internal UUID. A bearer request maps a validated JWT to a Spring authentication token with the same UUID. An authorization manager then checks role and local status. A session has a 30-minute idle timeout and an eight-hour limit at protected requests. Access tokens have a five-minute lifetime in the local realm, and disabled local identities are denied even before their token or session expires.

The local realm is intended for the portfolio project. Staff role assignment, mandatory hosted staff MFA, cross-instance session persistence and production deployment policies are outside this local M3 setup.

## Verification

- Maven Wrapper `verify` passed 14 tests on PostgreSQL 17.12. Coverage included role and owner restrictions, disabled identity, CSRF, self-freeze audit, issuer and expiration checks, wrong audience and rejection of the ID token type.
- The assembled Spring and React applications passed a local Edge smoke test against Keycloak 26.8.2. It registered a synthetic customer, completed PKCE login, read the session, wrote a profile with CSRF, denied customer access to the operations route, granted access to a Keycloak API token, rejected the ID token and completed logout.
- Vitest passed both tests and the Vite production build passed. Keycloak ran under the documented heap cap using its isolated development database.
