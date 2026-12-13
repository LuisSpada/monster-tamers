FROM maven:3.9.11-eclipse-temurin-21-alpine@sha256:922927df2c662cdd47ddb116443d6bec4696cfae3de1a0ddac8fcc7b87ce61ae AS build

WORKDIR /workspace

COPY .mvn/ .mvn/
COPY mvnw pom.xml ./

COPY shared-contracts/pom.xml shared-contracts/pom.xml
COPY shared-web/pom.xml shared-web/pom.xml
COPY shared-outbox/pom.xml shared-outbox/pom.xml
COPY auth-service/pom.xml auth-service/pom.xml
COPY gateway-service/pom.xml gateway-service/pom.xml
COPY player-service/pom.xml player-service/pom.xml
COPY monster-service/pom.xml monster-service/pom.xml
COPY encounter-service/pom.xml encounter-service/pom.xml
COPY simulator-service/pom.xml simulator-service/pom.xml

RUN sed -i 's/\r$//' mvnw \
    && chmod +x mvnw

COPY shared-contracts/src shared-contracts/src
COPY shared-web/src shared-web/src
COPY shared-outbox/src shared-outbox/src
COPY auth-service/src auth-service/src

RUN --mount=type=cache,target=/root/.m2 ./mvnw \
    -pl auth-service \
    -am \
    package \
    -DskipTests

RUN find auth-service/target \
    -maxdepth 1 \
    -type f \
    -name '*.jar' \
    ! -name '*.original' \
    -exec cp {} /workspace/service.jar \;


# added deterministic image handle to pin dependencies
FROM eclipse-temurin:21-jre-alpine@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70

WORKDIR /app

# Patch lagging Alpine 3.24.4 base packages (busybox, openssl, sqlite-libs) until upstream Temurin rebuilds
RUN apk upgrade --no-cache \
    && apk add --no-cache curl \
    && addgroup -S app \
    && adduser -S -G app app

COPY --from=build /workspace/service.jar /app/service.jar

USER app

ENV SERVER_PORT=8081
ENV SERVER_SSL_ENABLED=true
ENV SERVER_SSL_KEY_STORE=/run/tls/server.p12
ENV SERVER_SSL_KEY_STORE_TYPE=PKCS12
ENV SERVER_SSL_KEY_ALIAS=auth-service

HEALTHCHECK \
    --interval=30s \
    --timeout=5s \
    --start-period=30s \
    --retries=3 \
    CMD curl -fsS \
        --cacert /run/tls/ca.crt \
        --cert-type P12 \
        --cert "/run/tls/server.p12:$(cat /run/secrets/tls_password)" \
        "https://127.0.0.1:${SERVER_PORT}/actuator/health" \
        > /dev/null || exit 1

ENTRYPOINT ["sh", "-c", "if [ ! -f /run/secrets/jwt_secret ]; then echo 'Missing JWT secret' >&2; exit 1; fi; export JWT_SECRET=\"$(cat /run/secrets/jwt_secret)\"; if [ ! -f /run/secrets/auth_db_password ]; then echo 'Missing auth DB password secret' >&2; exit 1; fi; export AUTH_DATABASE_PASSWORD=\"$(cat /run/secrets/auth_db_password)\"; if [ ! -f /run/secrets/email_encryption_key ]; then echo 'Missing email encryption key secret' >&2; exit 1; fi; export EMAIL_ENCRYPTION_KEY=\"$(cat /run/secrets/email_encryption_key)\"; if [ ! -f /run/secrets/tls_password ]; then echo 'Missing TLS password secret' >&2; exit 1; fi; TLS_PASSWORD=\"$(cat /run/secrets/tls_password)\"; export SERVER_SSL_KEY_STORE_PASSWORD=\"$TLS_PASSWORD\"; export SERVER_SSL_TRUST_STORE_PASSWORD=\"$TLS_PASSWORD\"; export TLS_TRUST_STORE_PASSWORD=\"$TLS_PASSWORD\"; export JAVA_TOOL_OPTIONS=\"${JAVA_TOOL_OPTIONS:-} -Djavax.net.ssl.keyStore=$SERVER_SSL_KEY_STORE -Djavax.net.ssl.keyStoreType=$SERVER_SSL_KEY_STORE_TYPE -Djavax.net.ssl.keyStorePassword=$TLS_PASSWORD -Djavax.net.ssl.trustStore=$TLS_TRUST_STORE -Djavax.net.ssl.trustStoreType=$TLS_TRUST_STORE_TYPE -Djavax.net.ssl.trustStorePassword=$TLS_PASSWORD\"; exec java -Dserver.port=\"$SERVER_PORT\" -jar /app/service.jar"]