FROM mcr.microsoft.com/powershell:7.4.7-alpine-3.20@sha256:6827da316115b10df9ce9435b89abbf1f062909db0e1a8a24472b05dee704fd6
RUN apk add --no-cache openssl openjdk21-jre-headless git
WORKDIR /repo
CMD ["sh", "infrastructure/tls/init-runtime.sh"]