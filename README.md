# DDD4J

This DDD4J framework helps you build faster with CQRS and Event Sourcing, improving business code development efficiency.

## Getting Started

**Not recommended for use during development. The first official release is expected on December 31, 2025.**

## Deployment Guide

### Requirements

- JDK 21 (BellSoft Liberica JDK; the
  [Spring Quickstart Guide](https://spring.io/quickstart) recommends Liberica
  JDK 17 or 21 — the hardened Docker image used below is the Liberica runtime)
- Maven 3.9+
- Node.js and pnpm (to build the frontend)
- MySQL 8.x and Redis (backend dependencies)

### Build

Backend (from the repository root):

```bash
mvn -DskipTests package -pl ddd4j-launcher -am
# Artifact: ddd4j-launcher/target/ddd4j-launcher-exec.jar
```

Frontend:

```bash
cd ddd4j-ui
pnpm install
pnpm build:ele          # Output: apps/web-ele/dist
```

### Local Development

The `dev` profile ships with a development-only login-encryption key (see
`application-dev.yml`), so no additional configuration is required:

```bash
java -jar ddd4j-launcher/target/ddd4j-launcher-exec.jar --spring.profiles.active=dev
```

Frontend in dev mode: `cd ddd4j-ui && pnpm dev` (Vite proxies `/api` to `http://localhost:8080`).

> The built-in key is for local development only. Never reuse it in production.

### Production Deployment

#### 1. Generate the login-encryption key (one time)

Run on a trusted admin machine, not on the server. The application expects an
RSA-2048 private key in PKCS#8 DER format, encoded as a single-line Base64
string (whitespace is ignored by the loader, but keep it on one line).

##### Linux

```bash
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out private.pem
openssl pkcs8 -topk8 -nocrypt -in private.pem -outform DER -out private.der
base64 -w0 private.der; echo
```

##### macOS

```bash
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out private.pem
openssl pkcs8 -topk8 -nocrypt -in private.pem -outform DER -out private.der
base64 -i private.der | tr -d '\n'; echo
```

##### Windows (WSL)

WSL runs a full Linux distribution, so the Linux commands apply unchanged
(if `openssl` is missing: `sudo apt install -y openssl`):

```bash
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out private.pem
openssl pkcs8 -topk8 -nocrypt -in private.pem -outform DER -out private.der
base64 -w0 private.der; echo
```

##### Windows (PowerShell 7+)

Requires PowerShell 7+ (Windows PowerShell 5.1 lacks the required API):

```powershell
$rsa = [System.Security.Cryptography.RSA]::Create(2048)
[Convert]::ToBase64String($rsa.ExportPkcs8PrivateKey())
```

Save the printed line as the private key backup (a PEM file can be regenerated
from it if needed).

The printed value (`MIIE...`, ~1600 characters) is the private key material:

- Use it as the `private-key` value of the secrets file created in step 2.
- Set `kid` in the same file to a label of your choice: non-empty, at most
  64 characters, e.g. `prod-20261129`. When rotating the key, the kid must be
  changed together with the key.
- Keep `private.pem` as an offline backup. Never commit it or bake it into an
  image. Restrict permissions (`chmod 600` on Linux/macOS,
  `icacls private.pem /inheritance:r /grant:r "%USERNAME%:(R,W)"` on Windows).

#### 2. Supply the secrets

Create the secrets file on the host (never commit it):

```yaml
# /data/ddd4j/secrets.yml (chmod 600, never commit)
ddd4j:
  login-crypto:
    kid: prod-20261129
    private-key: <single-line value from step 1>
```

The file is mounted read-only into the container and referenced with
`--spring.config.additional-location=file:/app/secrets.yml` (see the
docker-compose.yml in step 4).

The container runs as a non-root user, so the mounted file must be readable by
that user: either keep the file owned by the container user, or set
`user: "<uid>:<gid>"` in the compose service to match the file owner (see
step 4).

External configuration has higher precedence than `application.yml` /
`application-prod.yml` inside the jar: matching properties are overridden (the
packaged files themselves are not modified). If the key is missing or invalid,
the application fails to start (fail-fast) instead of running without login
encryption.

#### 3. Dockerfile (repository root)

```dockerfile
FROM bellsoft/hardened-liberica-runtime-container:jdk-crac-cds-nonroot
WORKDIR /app
COPY ddd4j-launcher/target/ddd4j-launcher-exec.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
```

The BellSoft hardened image runs as a non-root user by default. Make sure the
tag resolves to JDK 21 or newer (this project targets Java 21).

`.dockerignore`:

```
**/target
.git
docs
```

#### 4. docker-compose.yml

```yaml
services:
  ddd4j:
    build: .                                # or image: ddd4j-launcher:latest
    container_name: ddd4j
    restart: unless-stopped
    ports:
      - "8080:8080"
    # uncomment and set to the owner of /data/ddd4j/secrets.yml if the default
    # non-root user of the image cannot read the mounted file
    # user: "1000:1000"
    volumes:
      - /data/ddd4j/secrets.yml:/app/secrets.yml:ro
    command: ["--spring.config.additional-location=file:/app/secrets.yml"]
    environment:
      SPRING_PROFILES_ACTIVE: prod
```

The database and Redis endpoints are taken from `application-prod.yml` as-is.
Keep in mind that `127.0.0.1` inside a container refers to the container
itself: if MySQL/Redis run on the Docker host, either run this service with
`network_mode: host` (Linux) or add
`extra_hosts: ["host.docker.internal:host-gateway"]` and point the configured
addresses at `host.docker.internal`. Override `SPRING_R2DBC_URL` /
`SPRING_DATA_REDIS_HOST` only if the deployment topology requires it.

#### 5. Start and verify

```bash
docker compose up -d
docker compose logs -f ddd4j                  # wait for "Started Ddd4jLauncherApplication"
curl -s http://<host>:8080/auth/login-key     # returns kid and publicKey
```

If the returned `kid` matches the configured value and `publicKey` is not
empty, the key was loaded correctly. Common startup failures: missing or
malformed key, database/Redis addresses not overridden.

#### Frontend

- The build output `apps/web-ele/dist` is served by nginx or any static file server.
- Configure nginx to reverse-proxy `/api` to the backend (e.g. `http://ddd4j:8080`).
  `.env.production` already sets `VITE_GLOB_API_URL=/api`.
- No key configuration is needed on the frontend: the login page fetches the
  public key and kid from `/api/auth/login-key` at runtime.

#### Key rotation

1. Generate a new key pair following step 1.
2. Update `kid` and the private key in the secret file together (they must
   always be rotated as a pair).
3. Restart the backend. The change takes effect after users refresh the login
   page (open pages cache the old public key and will fail to log in until
   refreshed).

#### Security Rules

- The login-encryption private key, database passwords and the JWT secret must
  never be committed to the repository or baked into images.
- Secret files must be readable only by the deployment account and the
  container runtime user (`chmod 600`, see step 2).
- Never reuse the built-in development key in production.
- For production, override `jwt.secret` (env `JWT_SECRET`) and the database
  credentials; the values currently in `application-prod.yml` are samples only.

## License

DDD4J is Open Source software released under the [Apache 2.0 license](https://www.apache.org/licenses/LICENSE-2.0.html).