FROM alpine:3.25.0@sha256:69447917796609cfd4bc55d0e4989e311549510ca3c5ee4eb768e25dce5f78bc
RUN apk add --no-cache openssl openjdk21-jre-headless \
    && addgroup -g 1000 -S init \
    && adduser -u 1000 -S -G init init
WORKDIR /repo
USER init
CMD ["sh", "infrastructure/tls/init-runtime.sh"]