# Local TLS

This directory contains the script used to generate local TLS certificates for
the Monster Tamers backend.

Generated keys, certificates, keystores, truststores and passwords are written
to:

```text
infrastructure/runtime/tls/
```

That directory is ignored by Git and must never be committed.

## Requirements

The certificate-generation script requires:

- PowerShell 7 or Windows PowerShell
- OpenSSL
- Java `keytool`
- Git

Check the tools:

```powershell
openssl version
keytool -help
git --version
```

## Generate local certificates

From the repository root:

```powershell
.\infrastructure\tls\generate-local-certificates.ps1
```

The script asks for a local password. Use at least 12 characters.

To replace previously generated material:

```powershell
.\infrastructure\tls\generate-local-certificates.ps1 -Force
```

## Generated identities

The script generates one certificate for each service and database container:

- `frontend`
- `gateway-service`
- `auth-service`
- `player-service`
- `monster-service`
- `encounter-service`
- `simulator-service`
- `postgres`
- `player-postgres`
- `monster-postgres`
- `encounter-postgres`

Each certificate contains:

- `extendedKeyUsage = serverAuth, clientAuth` (enabling both HTTPS server
  authentication and Mutual TLS client authentication between internal services)
- Subject Alternative Names for the service's Docker Compose DNS name,
  `localhost`, and `127.0.0.1`

This permits mTLS Docker-network connections, JDBC `sslmode=verify-full`
verification, and mTLS-validating container health checks (`curl --cert-type P12`).

## Generated files

```text
infrastructure/runtime/
├── jwt-secret.txt
├── email-encryption-key.txt
├── db-passwords/
│   ├── auth.txt
│   ├── player.txt
│   ├── monster.txt
│   └── encounter.txt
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

## Verify Git exclusion

```powershell
git check-ignore -v infrastructure/runtime/tls/ca.key
git check-ignore -v infrastructure/runtime/tls/truststore.p12
git check-ignore -v infrastructure/runtime/tls/tls-password.txt
```

All three commands must show an ignore rule.

Check that no generated material is staged:

```powershell
git status --short
git diff --cached --name-only |
  Select-String "runtime/tls|\.p12$|\.key$|tls-password"
```

The second command must produce no output.

## Inspect a certificate

```powershell
openssl x509 `
  -in infrastructure\runtime\tls\gateway-service\server.crt `
  -noout `
  -subject `
  -issuer `
  -dates `
  -ext subjectAltName
```

## Trusting the local CA in browsers (`https://localhost:3000`)

- **macOS (Chrome, Safari, Edge):** Import `infrastructure/runtime/tls/ca.crt`
  into **Keychain Access** (`open infrastructure/runtime/tls/ca.crt` or
  `security add-trusted-cert -d -r trustRoot -k ~/Library/Keychains/login.keychain-db infrastructure/runtime/tls/ca.crt`)
  and set **Trust → Always Trust**, then restart your browser.
- **Windows (Chrome, Edge):** Import `infrastructure\runtime\tls\ca.crt` into
  the current user's **Trusted Root Certification Authorities** store via
  PowerShell:
  ```powershell
  Import-Certificate -FilePath infrastructure\runtime\tls\ca.crt -CertStoreLocation Cert:\CurrentUser\Root
  ```
  (Or double-click `ca.crt` → **Install Certificate** → **Current User** →
  **Trusted Root Certification Authorities**), then restart your browser.
- **Linux (Chrome, Chromium, Edge):** System CA updates (`update-ca-certificates`)
  apply to CLI tools, while Chromium-based browsers read the per-user NSS store
  (`~/.pki/nssdb`). Import `infrastructure/runtime/tls/ca.crt` via
  `chrome://settings/certificates` → **Authorities → Import...** (check
  **"Trust this certificate for identifying websites"**), or with `certutil`
  (`libnss3-tools`):
  ```bash
  certutil -d sql:$HOME/.pki/nssdb -A -t "CT,C,C" -n "Monster Tamers Local Development CA" -i infrastructure/runtime/tls/ca.crt
  ```
  Then restart your browser.
- **Firefox (Windows, macOS, Linux):** Firefox maintains its own NSS certificate
  store (`cert9.db`) on all platforms. Open `about:preferences#privacy` →
  **Certificates → View Certificates → Authorities → Import...**, select
  `infrastructure/runtime/tls/ca.crt`, check **"Trust this CA to identify
  websites"**, and fully quit (`Cmd + Q` / `Ctrl + Q`) and reopen Firefox.

### If `ca.crt` must be regenerated, the obsolete CA must be deleted before reimporting.
- **Windows:** 
  ```powershell
  Get-ChildItem Cert:\CurrentUser\Root | Where-Object { $_.Subject -eq "CN=Monster Tamers Local Development CA" } | Remove-Item
  ```
  (or certmgr.msc → Trusted Root Certification Authorities → Certificates).
- **Linux (Chromium NSS):** 
  ```bash
  certutil -d sql:$HOME/.pki/nssdb -D -n "Monster Tamers Local Development CA"
  ``` 
  (or delete it in chrome://settings/certificates → Authorities).

- **Firefox (all OSes):** 
  Delete the old entry under `about:preferences#privacy` → View Certificates → Authorities (and any `localhost:3000/8080` entries under Servers) before restarting.

## Security

These certificates are for local development only.

Deployment environments must provide certificates and passwords through their
own secret-management system. Do not deploy the generated local CA private key.