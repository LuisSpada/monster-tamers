# Local TLS & Runtime Secrets

This directory contains the Dockerized bootstrap tool (`Dockerfile` +
`init-runtime.sh`, invoked automatically as the `tls-init` Compose service on
pinned `alpine:3.25.0`). The image defaults to UID 1000 (`USER init`); Compose
may override this with `LOCAL_UID`/`LOCAL_GID` to match host bind-mount ownership.
The initializer refuses to proceed when its effective UID is 0. An optional
host-side PowerShell fallback (`generate-local-certificates.ps1`) generates
local TLS certificates and per-installation runtime secrets for Monster Tamers.

All generated material is written under:

```text
infrastructure/runtime/
```

That directory is ignored by Git and must **never** be committed.

---

## Generate Local Certificates & Secrets

### Automatic (Default): During `docker compose up`

No host OpenSSL, `keytool`, or PowerShell installation is required. Running
`docker compose up --build -d --wait` from the repository root automatically
runs `tls-init` first (`depends_on: service_completed_successfully`). You can
also invoke it standalone at any time:

```bash
docker compose run --rm tls-init
```

- On the first run, `tls-init` generates a local development CA, per-service and
  per-database certificates/keystores, a shared `truststore.p12`, a random TLS
  password, and all runtime secret files (`jwt-secret.txt`,
  `email-encryption-key.txt`, and `db-passwords/*.txt`).
- On every run, it idempotently keeps existing files and stages per-service
  least-privilege read-only mount directories under
  `infrastructure/runtime/mounts/<service>/{tls,secrets}` (never copying
  `ca.key`).
- To set a custom local TLS password instead of a random one, pass
  `TLS_PASSWORD=<password>` (at least 12 printable ASCII characters, no spaces).

### Permissions and Host Access

The initializer makes TLS and secret files readable by the different non-root
service UIDs; files it stages use mode `0644`, and staged directories use
`0755`, where the host filesystem supports those modes. This includes staged
private-key material; `ca.key` is never staged or chmodded to `0644`. Do not
change staged files to `0600` or `0640` without also arranging compatible
ownership/group access: services may otherwise fail to read their mounts.
Compose mounts these directories read-only and scopes them per service, but
that does not restrict host users. On POSIX hosts, any local user able to
traverse `infrastructure/runtime/` can read files set to `0644`, including
secrets and the directly mounted frontend private key, as well as staged
private-key material. On Windows Docker Desktop, POSIX mode bits do not
reliably enforce host access; Windows ACLs control it. This local-development
setup does not guarantee owner-only host permissions across platforms. Protect
the runtime directory using host account permissions/ACLs, and use a platform
secret manager for production.

### Alternative: Manual Host Script (PowerShell)

If you want to generate **only** the TLS directory directly on the host, you
need PowerShell 7 (or Windows PowerShell), OpenSSL, and Java `keytool`:

```powershell
.\infrastructure\tls\generate-local-certificates.ps1
# Or overwrite existing certificates:
.\infrastructure\tls\generate-local-certificates.ps1 -Force
```

*(On Windows, OpenSSL is also bundled with Git for Windows under
`C:\Program Files\Git\usr\bin`.)* Note that the host script only creates
`infrastructure/runtime/tls/`; `tls-init` additionally creates `jwt-secret.txt`,
`email-encryption-key.txt`, and `db-passwords/`.

---

## Generated Identities & Files

One CA-signed certificate is generated for every application and database
container:

- **Application services:** `frontend`, `gateway-service`, `auth-service`,
  `player-service`, `monster-service`, `encounter-service`, `simulator-service`
- **PostgreSQL instances:** `postgres`, `player-postgres`, `monster-postgres`,
  `encounter-postgres`

Each certificate includes:

- `extendedKeyUsage = serverAuth, clientAuth` (enabling both HTTPS server
  authentication and Mutual TLS client authentication between internal services)
- Subject Alternative Names for the container's Docker Compose DNS name,
  `localhost`, and `127.0.0.1`

This supports internal mTLS, JDBC `sslmode=verify-full` verification, and
mTLS-validating container health checks (`curl --cert-type P12`).

```text
infrastructure/runtime/
├── jwt-secret.txt
├── email-encryption-key.txt
├── db-passwords/
│   ├── auth.txt
│   ├── player.txt
│   ├── monster.txt
│   └── encounter.txt
├── mounts/
│   ├── <service>/{tls,secrets}/
│   └── locust/tls/ca.crt
└── tls/
    ├── ca.crt
    ├── ca.key
    ├── truststore.p12
    ├── tls-password.txt
    ├── frontend/
    │   ├── server.crt
    │   ├── server.key
    │   └── server.p12
    ├── gateway-service/
    ├── auth-service/
    ├── player-service/
    ├── monster-service/
    ├── encounter-service/
    ├── simulator-service/
    ├── postgres/
    ├── player-postgres/
    ├── monster-postgres/
    └── encounter-postgres/
```

---

## Inspect a Certificate

```bash
openssl x509 \
  -in infrastructure/runtime/tls/gateway-service/server.crt \
  -noout -subject -issuer -dates -ext subjectAltName
```

---

## Trusting the Local CA in Browsers and OS Stores

Install **only** the public CA certificate (`infrastructure/runtime/tls/ca.crt`).
**Never** install, share, or commit the CA private key
(`infrastructure/runtime/tls/ca.key`).

### Windows (PowerShell — Chrome, Edge, PowerShell)

```powershell
Import-Certificate `
  -FilePath infrastructure\runtime\tls\ca.crt `
  -CertStoreLocation Cert:\CurrentUser\Root
```

Confirm installation:

```powershell
Get-ChildItem Cert:\CurrentUser\Root |
  Where-Object { $_.Subject -eq "CN=Monster Tamers Local Development CA" } |
  Select-Object Subject, Thumbprint, NotAfter
```

### macOS (Keychain — Chrome, Safari, Edge, `curl`)

```bash
security add-trusted-cert -d -r trustRoot \
  -k ~/Library/Keychains/login.keychain-db \
  infrastructure/runtime/tls/ca.crt
```

Confirm installation:

```bash
security find-certificate -c "Monster Tamers Local Development CA" -p \
  ~/Library/Keychains/login.keychain-db | \
  openssl x509 -noout -subject -fingerprint -enddate
```

### Linux (System Store + Chromium/Chrome NSS)

System trust store (for CLI tools such as `curl`):

```bash
sudo cp infrastructure/runtime/tls/ca.crt /usr/local/share/ca-certificates/monster-tamers-ca.crt
sudo update-ca-certificates
openssl x509 -in /etc/ssl/certs/monster-tamers-ca.pem -noout -subject -fingerprint -enddate
```

Chromium-based browsers (Chrome, Chromium, Edge) read `~/.pki/nssdb` instead of
the system store. Import via `chrome://settings/certificates` → **Authorities →
Import...** (check *"Trust this certificate for identifying websites"*), or via
`certutil` (`libnss3-tools`):

```bash
sudo apt-get install -y libnss3-tools
certutil -d sql:$HOME/.pki/nssdb -A -t "CT,C,C" \
  -n "Monster Tamers Local Development CA" \
  -i infrastructure/runtime/tls/ca.crt
certutil -d sql:$HOME/.pki/nssdb -L | grep "Monster Tamers"
```

### Firefox (Windows, macOS, Linux)

Firefox maintains its own NSS certificate store (`cert9.db`) on all platforms:

1. Open `about:preferences#privacy` → **Certificates → View Certificates →
   Authorities → Import...**
2. Select `infrastructure/runtime/tls/ca.crt` and check **"Trust this CA to
   identify websites"**.
3. Fully quit (`Cmd+Q` / `Ctrl+Q`) and reopen Firefox.

---

## Regenerating the CA (Removing the Old Entry)

If `infrastructure/runtime/tls/` is deleted and regenerated, a brand-new CA is
created. Delete the obsolete CA entry **before** importing the new `ca.crt` to
avoid certificate errors such as `SEC_ERROR_BAD_SIGNATURE`:

- **Windows (PowerShell):**
  ```powershell
  Get-ChildItem Cert:\CurrentUser\Root |
    Where-Object { $_.Subject -eq "CN=Monster Tamers Local Development CA" } |
    Remove-Item
  Import-Certificate -FilePath infrastructure\runtime\tls\ca.crt -CertStoreLocation Cert:\CurrentUser\Root
  ```
- **macOS:**
  ```bash
  security delete-certificate -c "Monster Tamers Local Development CA" ~/Library/Keychains/login.keychain-db
  security add-trusted-cert -d -r trustRoot -k ~/Library/Keychains/login.keychain-db infrastructure/runtime/tls/ca.crt
  ```
- **Linux (System + Chromium NSS):**
  ```bash
  sudo rm -f /usr/local/share/ca-certificates/monster-tamers-ca.crt
  sudo update-ca-certificates --fresh
  sudo cp infrastructure/runtime/tls/ca.crt /usr/local/share/ca-certificates/monster-tamers-ca.crt
  sudo update-ca-certificates

  certutil -d sql:$HOME/.pki/nssdb -D -n "Monster Tamers Local Development CA"
  certutil -d sql:$HOME/.pki/nssdb -A -t "CT,C,C" \
    -n "Monster Tamers Local Development CA" \
    -i infrastructure/runtime/tls/ca.crt
  ```
- **Firefox (all OSes):**
  Delete the old `Monster Tamers Local Development CA` entry under
  `about:preferences#privacy` → **View Certificates → Authorities** (and any
  saved `localhost:3000`/`localhost:8080` entries under **Servers**), import the
  new `ca.crt`, and fully quit/reopen Firefox.

---

## Security Notes

- Locally generated certificates and secrets are strictly for local development
  and evaluation.
- Production deployments must obtain certificates and credentials from the
  deployment platform or a dedicated secret manager (e.g., Kubernetes Secrets +
  cert-manager, Vault, AWS/Azure Key Vault). Never deploy `ca.key` or local
  PKCS#12 stores.
