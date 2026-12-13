FROM node:24.24.0-alpine@sha256:0b019592717d952c939500c73f855a8441f7b6d0b9ad4b4cdcaf086c7de477c4 AS build
WORKDIR /app
COPY package*.json ./
RUN npm ci
COPY . .
ARG VITE_API_MODE=http
ARG VITE_GATEWAY_BASE_URL=https://localhost:8080
ARG VITE_API_BASE_URL=https://localhost:8080/api
RUN npm run build
# Pinned Alpine 3.25.0 runtime with unprivileged Nginx (0C/0H, no apk upgrade needed)
FROM alpine:3.25.0@sha256:69447917796609cfd4bc55d0e4989e311549510ca3c5ee4eb768e25dce5f78bc
RUN apk add --no-cache nginx wget \
    && mkdir -p /etc/nginx/conf.d /usr/share/nginx/html \
    && printf '%s\n' \
      'worker_processes auto;' \
      'pid /tmp/nginx.pid;' \
      'error_log /dev/stderr warn;' \
      'events { worker_connections 1024; }' \
      'http {' \
      '    include /etc/nginx/mime.types;' \
      '    default_type application/octet-stream;' \
      '    access_log /dev/stdout;' \
      '    sendfile on;' \
      '    client_body_temp_path /tmp/client_temp;' \
      '    proxy_temp_path /tmp/proxy_temp;' \
      '    fastcgi_temp_path /tmp/fastcgi_temp;' \
      '    uwsgi_temp_path /tmp/uwsgi_temp;' \
      '    scgi_temp_path /tmp/scgi_temp;' \
      '    include /etc/nginx/conf.d/*.conf;' \
      '}' > /etc/nginx/nginx.conf
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
USER nginx
EXPOSE 8080
CMD ["nginx", "-g", "daemon off;"]