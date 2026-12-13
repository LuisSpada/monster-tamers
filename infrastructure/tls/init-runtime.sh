#!/bin/sh
set -eu

RUNTIME_DIR="infrastructure/runtime"
TLS_DIR="${RUNTIME_DIR}/tls"
DB_PASS_DIR="${RUNTIME_DIR}/db-passwords"
MOUNTS_DIR="${RUNTIME_DIR}/mounts"

# 1. Generate TLS certificates if not already present (idempotent)
if [ ! -f "${TLS_DIR}/tls-password.txt" ]; then
  password="${TLS_PASSWORD:-$(openssl rand -base64 24 | tr -d '\r\n')}"
  pwsh infrastructure/tls/generate-local-certificates.ps1 -Password "${password}"
fi

# 2. Ensure container-readable permissions on source TLS files
find "${TLS_DIR}" -type d -exec chmod 755 {} \;
find "${TLS_DIR}" -mindepth 2 -maxdepth 2 -type f \( -name "server.p12" -o -name "server.crt" \) -exec chmod 644 {} \;
chmod 644 \
  "${TLS_DIR}/ca.crt" \
  "${TLS_DIR}/truststore.p12" \
  "${TLS_DIR}/tls-password.txt" \
  "${TLS_DIR}/frontend/server.key"

# 3. Generate application & database secrets if not already present
if [ ! -f "${RUNTIME_DIR}/jwt-secret.txt" ]; then
  openssl rand -base64 48 | tr -d '\r\n' > "${RUNTIME_DIR}/jwt-secret.txt"
fi
chmod 644 "${RUNTIME_DIR}/jwt-secret.txt"

if [ ! -f "${RUNTIME_DIR}/email-encryption-key.txt" ]; then
  openssl rand -base64 32 | tr -d '\r\n' > "${RUNTIME_DIR}/email-encryption-key.txt"
fi
chmod 644 "${RUNTIME_DIR}/email-encryption-key.txt"

mkdir -p "${DB_PASS_DIR}"
for db in auth player monster encounter; do
  f="${DB_PASS_DIR}/${db}.txt"
  if [ ! -f "${f}" ]; then
    openssl rand -base64 32 | tr -d '\r\n' > "${f}"
  fi
  chmod 644 "${f}"
done

# 4. Stage per-service least-privilege read-only mount directories
#    (never copy ca.key; overwrite in place to preserve existing bind-mount inodes)
stage_java_service() {
  svc="$1"
  mkdir -p "${MOUNTS_DIR}/${svc}/tls" "${MOUNTS_DIR}/${svc}/secrets"
  cp "${TLS_DIR}/${svc}/server.p12" "${MOUNTS_DIR}/${svc}/tls/server.p12"
  cp "${TLS_DIR}/truststore.p12"    "${MOUNTS_DIR}/${svc}/tls/truststore.p12"
  cp "${TLS_DIR}/ca.crt"            "${MOUNTS_DIR}/${svc}/tls/ca.crt"
  cp "${TLS_DIR}/tls-password.txt"  "${MOUNTS_DIR}/${svc}/secrets/tls_password"
}

stage_postgres_service() {
  svc="$1"
  db_file="$2"
  secret_name="$3"
  mkdir -p "${MOUNTS_DIR}/${svc}/tls" "${MOUNTS_DIR}/${svc}/secrets"
  cp "${TLS_DIR}/${svc}/server.crt" "${MOUNTS_DIR}/${svc}/tls/server.crt"
  cp "${TLS_DIR}/${svc}/server.key" "${MOUNTS_DIR}/${svc}/tls/server.key"
  cp "${DB_PASS_DIR}/${db_file}"    "${MOUNTS_DIR}/${svc}/secrets/${secret_name}"
}

# Java microservices
stage_java_service "gateway-service"

stage_java_service "auth-service"
cp "${RUNTIME_DIR}/jwt-secret.txt"           "${MOUNTS_DIR}/auth-service/secrets/jwt_secret"
cp "${DB_PASS_DIR}/auth.txt"                 "${MOUNTS_DIR}/auth-service/secrets/auth_db_password"
cp "${RUNTIME_DIR}/email-encryption-key.txt" "${MOUNTS_DIR}/auth-service/secrets/email_encryption_key"

stage_java_service "player-service"
cp "${RUNTIME_DIR}/jwt-secret.txt"           "${MOUNTS_DIR}/player-service/secrets/jwt_secret"
cp "${DB_PASS_DIR}/player.txt"               "${MOUNTS_DIR}/player-service/secrets/player_db_password"

stage_java_service "monster-service"
cp "${RUNTIME_DIR}/jwt-secret.txt"           "${MOUNTS_DIR}/monster-service/secrets/jwt_secret"
cp "${DB_PASS_DIR}/monster.txt"              "${MOUNTS_DIR}/monster-service/secrets/monster_db_password"

stage_java_service "encounter-service"
cp "${RUNTIME_DIR}/jwt-secret.txt"           "${MOUNTS_DIR}/encounter-service/secrets/jwt_secret"
cp "${DB_PASS_DIR}/encounter.txt"            "${MOUNTS_DIR}/encounter-service/secrets/encounter_db_password"

stage_java_service "simulator-service"
cp "${RUNTIME_DIR}/jwt-secret.txt"           "${MOUNTS_DIR}/simulator-service/secrets/jwt_secret"

# PostgreSQL databases
stage_postgres_service "postgres"           "auth.txt"      "auth_db_password"
stage_postgres_service "player-postgres"    "player.txt"    "player_db_password"
stage_postgres_service "monster-postgres"   "monster.txt"   "monster_db_password"
stage_postgres_service "encounter-postgres" "encounter.txt" "encounter_db_password"

# Locust (CA certificate only)
mkdir -p "${MOUNTS_DIR}/locust/tls"
cp "${TLS_DIR}/ca.crt" "${MOUNTS_DIR}/locust/tls/ca.crt"

# 5. Ensure non-root container users can traverse and read staged files
find "${MOUNTS_DIR}" -type d -exec chmod 755 {} \;
find "${MOUNTS_DIR}" -type f -exec chmod 644 {} \;