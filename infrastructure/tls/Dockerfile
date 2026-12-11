FROM mcr.microsoft.com/powershell:lts-7.4-alpine-3.20
RUN apk add --no-cache openssl openjdk21-jre-headless git
WORKDIR /repo
CMD (test -f infrastructure/runtime/tls/tls-password.txt || pwsh infrastructure/tls/generate-local-certificates.ps1 -Password "${TLS_PASSWORD:-$(openssl rand -base64 24 | tr -d '\n')}") \
    && find infrastructure/runtime/tls -mindepth 2 -maxdepth 2 -type f \( -name "server.p12" -o -name "server.crt" \) -exec chmod 644 {} \; \
    && chmod 644 infrastructure/runtime/tls/ca.crt infrastructure/runtime/tls/truststore.p12 infrastructure/runtime/tls/tls-password.txt infrastructure/runtime/tls/frontend/server.key \
    && (test -f infrastructure/runtime/jwt-secret.txt || openssl rand -base64 48 | tr -d "\n" > infrastructure/runtime/jwt-secret.txt) \
    && mkdir -p infrastructure/runtime/db-passwords \
        && for db in auth player monster encounter; do \
         f="infrastructure/runtime/db-passwords/${db}.txt"; \
         test -f "$f" || (openssl rand -base64 32 | tr -d "\n" > "$f" && chmod 644 "$f"); \
       done \
    && (test -f infrastructure/runtime/email-encryption-key.txt || (openssl rand -base64 32 | tr -d "\n" > infrastructure/runtime/email-encryption-key.txt && chmod 644 infrastructure/runtime/email-encryption-key.txt))