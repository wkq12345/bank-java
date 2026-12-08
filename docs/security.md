# Security design

## Identity and authorization

Keycloak is the approved preferred OIDC provider, subject to M3 compatibility and resource verification. bank-java will map issuer and subject to local identity and customer records. Keep email and display names out of authorization decisions. Registration grants customer access only. Staff provisioning uses a restricted operator workflow with audit evidence, and hosted staff access requires MFA.

Use OAuth2 Authorization Code with PKCE and server-side token storage. The browser uses an opaque, Secure, HttpOnly, SameSite session cookie with CSRF protection on mutations. Rotate session identifiers at sign-in, expire idle and absolute sessions, and invalidate them at logout. Spring Security protects any bearer-token API using signed JWTs, verifying issuer, audience, accepted algorithms, expiry and not-before before mapping approved roles. Reject ID tokens at bearer endpoints. Browser requests use the authenticated session path and same-origin deployment. Validate provider discovery and signing key rotation. See [OAuth 2.0 security guidance](https://www.rfc-editor.org/rfc/rfc9700) and [Spring Security JWT validation](https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html).

| Role | Permissions |
|---|---|
| Customer | Own accounts, transactions, transfers, payments, statements and inbox |
| Support reader, support operator | Scoped customer/account/transaction review. Operator can change permitted status with reason. |
| Risk reviewer | Read eligible cases and record dispositions |
| Payments operator | Review and reverse eligible payments with a reason |
| Reconciliation reader, reconciliation operator | Inspect runs and findings. Operator can start runs. |
| Auditor | Read scoped audit and authorized reconciliation records |
| Operations | Redacted health and metrics |

Enforce permissions in the backend and ownership in database queries and command services under the relevant locks. Recheck current local access status for financial and privileged commands. Account freeze is a posting rule and applies even if JWTs and sessions are valid. Propose short token lifetimes with server-side session revocation on access changes and explicit testing of the revocation window.

The app binds to loopback by default. Public GET routes expose health and API documentation. A single security chain requires authentication for M2 banking routes, denies other requests, keeps CSRF protection enabled and excludes the generated default user. Tests supply synthetic principals through MockMvc. No login fixture or bypass ships in the app. Separate Flyway and runtime SQL logins keep the application away from migration authority and direct financial table writes.

At M3, the browser starts a redirect to Keycloak and the backend exchanges the authorization code and PKCE verifier over a server-to-server connection. The backend maintains the session and the browser presents its opaque cookie with the required CSRF token for mutations. An authorized API client instead presents a signed access token in the Authorization header, validated for its own audience on each request. The bearer path uses no browser session for authentication.

## Data and failure controls

- Minimize stored identity data. Fixtures use synthetic values. Store secrets in ignored local configuration or a cloud secrets service, and use TLS and credential rotation. Separate migration, application and reporting roles. Production-style demo metrics and actuator endpoints are private except for a minimal health response.
- Limit login and registration abuse at the IdP, and limit API usage by principal and operation with explicit window and retry semantics. Start with local limiter state for one replica. Consider Redis for shared rate-limit or session state once replica count warrants it. A limiter outage must never bypass ownership or financial checks. Decide route-specific fail behavior before multi-instance deployment.
- Record actor, timestamp, action, target, result, correlation and approved reason for privileged actions. Successful financial audit facts commit with posting. Use separately committed security audit records for denials where needed so a rollback does not erase them. Redact tokens, credentials and excessive personal data. Document access and retention before hosting.
- Exercise expired/wrong-audience tokens, wrong roles, cross-customer IDs, CSRF, payload tampering, login abuse, mass assignment, spreadsheet formula injection in statements and redaction in logs and errors. Protect migration and replay privileges separately from ordinary application access.
