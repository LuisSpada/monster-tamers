FROM mcr.microsoft.com/powershell:lts-7.4-alpine-3.20
RUN apk add --no-cache openssl openjdk21-jre-headless git
WORKDIR /repo
CMD ["sh", "infrastructure/tls/init-runtime.sh"]