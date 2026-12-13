FROM node:24.24.0-alpine@sha256:0b019592717d952c939500c73f855a8441f7b6d0b9ad4b4cdcaf086c7de477c4 AS build
WORKDIR /app
COPY package*.json ./
RUN npm ci
COPY . .
ARG VITE_API_MODE=http
ARG VITE_GATEWAY_BASE_URL=https://localhost:8080
ARG VITE_API_BASE_URL=https://localhost:8080/api
RUN npm run build
# using fixed image sha for determinism
FROM nginxinc/nginx-unprivileged:alpine-slim@sha256:a8cb0f33d51fa107c96fd2bd3a71aaf564ec131e9d2bdf8700944f0ed8b170d7
# Patch lagging Alpine 3.24.2 base packages (openssl, busybox, musl, zlib) until upstream rebuilds
USER root
RUN apk upgrade --no-cache \
    && apk add --no-cache wget
USER 101
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 8080