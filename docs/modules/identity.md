# Identity

M3 implements browser sessions with Keycloak OIDC and PKCE, and a stateless bearer chain for approved JWT clients. The local issuer/subject mapping produces a stable UUID and local access status is checked on protected requests. Keycloak owns passwords. See [security](../security.md) and the [M3 setup guide](../m3-security.md).

The bank-java realm uses Keycloak's light theme for sign-in and registration. The realm import applies this on first setup. On an existing realm, set **Dark mode** to off under **Realm settings → Themes**. The bank-java app stores its own appearance preference separately.
