#!/bin/sh
set -eu
if [ "$(id -u)" -eq 0 ]; then
  echo "tls-init must not run as UID 0." >&2
  exit 1
fi
umask 022

RUNTIME_DIR="infrastructure/runtime"
TLS_DIR="${RUNTIME_DIR}/tls"
DB_PASS_DIR="${RUNTIME_DIR}/db-passwords"
MOUNTS_DIR="${RUNTIME_DIR}/mounts"

TLS_SERVICES="frontend gateway-service auth-service player-service monster-service encounter-service simulator-service postgres player-postgres monster-postgres encounter-postgres"

# 1. Generate local CA, truststore, and per-service certificates if not already present (idempotent)
if [ ! -f "${TLS_DIR}/tls-password.txt" ]; then
  password="${TLS_PASSWORD:-$(openssl rand -base64 24 | tr -d '\r\n')}"
  if [ "${#password}" -lt 12 ]; then
    echo "TLS_PASSWORD must be at least 12 characters." >&2
    exit 1
  fi

  mkdir -p "${TLS_DIR}"
  printf '%s' "${password}" > "${TLS_DIR}/tls-password.txt"

  ca_key="${TLS_DIR}/ca.key"
  ca_crt="${TLS_DIR}/ca.crt"
  truststore="${TLS_DIR}/truststore.p12"

  openssl genrsa -out "${ca_key}" 4096
  openssl req -x509 -new -sha256 -days 825 \
    -key "${ca_key}" \
    -out "${ca_crt}" \
    -subj "/CN=Monster Tamers Local Development CA"

  rm -f "${truststore}"
  keytool -importcert -noprompt \
    -alias monster-tamers-local-ca \
    -file "${ca_crt}" \
    -keystore "${truststore}" \
    -storetype PKCS12 \
    -storepass "${password}"

  for svc in ${TLS_SERVICES}; do
    svc_dir="${TLS_DIR}/${svc}"
    mkdir -p "${svc_dir}"

    cat > "${svc_dir}/server.ext" <<EOF
authorityKeyIdentifier=keyid,issuer
basicConstraints=CA:FALSE
keyUsage=digitalSignature,keyEncipherment
extendedKeyUsage=serverAuth,clientAuth
subjectAltName=DNS:${svc},DNS:localhost,IP:127.0.0.1
EOF

    openssl genrsa -out "${svc_dir}/server.key" 3072
    openssl req -new \
      -key "${svc_dir}/server.key" \
      -out "${svc_dir}/server.csr" \
      -subj "/CN=${svc}"
    openssl x509 -req -sha256 -days 397 \
      -in "${svc_dir}/server.csr" \
      -CA "${ca_crt}" \
      -CAkey "${ca_key}" \
      -CAcreateserial \
      -out "${svc_dir}/server.crt" \
      -extfile "${svc_dir}/server.ext"
    openssl pkcs12 -export \
      -name "${svc}" \
      -inkey "${svc_dir}/server.key" \
      -in "${svc_dir}/server.crt" \
      -certfile "${ca_crt}" \
      -out "${svc_dir}/server.p12" \
      -passout "pass:${password}"

    rm -f "${svc_dir}/server.csr" "${svc_dir}/server.ext"
  done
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

# 5. Ensure non-root container users can traverse and read staged files.
#    chmod is best-effort: some Windows bind mounts refuse it for directories
#    (mode bits are not enforceable there). Readability is verified below,
#    and the script still fails if anything is not readable by others.
find "${MOUNTS_DIR}" -type d ! -perm 755 -exec chmod 755 {} + 2>/dev/null \
  || echo "note: chmod not permitted on some directories; verifying readability instead" >&2
find "${MOUNTS_DIR}" -type f ! -perm 644 -exec chmod 644 {} + 2>/dev/null \
  || echo "note: chmod not permitted on some files; verifying readability instead" >&2

bad="$(find "${MOUNTS_DIR}" \( -type d ! -perm -005 \) -o \( -type f ! -perm -004 \) | head -n 5)"
if [ -n "${bad}" ]; then
  echo "Staged files not readable by non-root containers:" >&2
  echo "${bad}" >&2
  exit 1
fi