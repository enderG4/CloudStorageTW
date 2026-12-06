# CloudVault

Cloud file storage platform built as a Spring Boot microservices system for the Web Technologies (TW) course. Users register, upload files in folders, download them, keep multiple versions, share links with view/edit permissions, and recover deleted items from the trash.

The project is designed around the phase 2 rules: one database per service, no foreign keys between services, a single API Gateway, Eureka service discovery, Docker Compose orchestration, and unit tests above 60% coverage.

## 1. Architecture

![CloudVault architecture](docs/architecture.png)

The diagram is generated from [`docs/architecture.dot`](docs/architecture.dot); the SVG and PNG versions are in the same directory. The four domain clusters show the service and its own database side by side.

Request flow:

1. The browser (or Postman) calls only the API Gateway on port `8080`.
2. The gateway validates the JWT, adds `X-User-Id` and the other identity headers, and forwards the request to a service instance resolved through Eureka.
3. `metadata-service` owns the folder/file namespace. For content it calls the internal `file-service` API; the content service is not routed by the gateway and has no host port.
4. Each service writes only to its own PostgreSQL database. References between services are UUIDs, never foreign keys.

### Services

| Service | Internal port | Host port | Responsibility | Data |
| --- | --- | --- | --- | --- |
| `discovery-service` | 8761 | 8761 (dashboard) | Eureka registry | - |
| `api-gateway` | 8080 | 8080 | JWT validation, routing with `lb://`, logging, CORS, error responses | - |
| `auth-service` | 8081 | - | registration, login, BCrypt hashes, JWT issuing, user profiles | PostgreSQL `auth_db` |
| `metadata-service` | 8082 | - | folders, file metadata, versions, trash, access checks | PostgreSQL `metadata_db` |
| `file-service` | 8083 | - | file bytes, SHA-256 checksum, local volume or S3-compatible storage | PostgreSQL `file_db` + Docker volume |
| `sharing-service` | 8084 | - | signed share links, permissions, expiry, revocation | PostgreSQL `sharing_db` |
| `frontend` | 80 | 4200 | Angular SPA served by nginx | - |
| `webdav` (optional) | 8085 | 8085 | WebDAV bridge for Explorer / davfs2 | - |

The PostgreSQL databases are deliberately not exposed on the host. Only the gateway, the Eureka dashboard, the frontend, and the optional WebDAV bridge are reachable from outside the Compose network.

## 2. Technologies

| Layer | Technology |
| --- | --- |
| Language | Java 21 |
| Backend | Spring Boot 4.0.10, Spring Cloud 2025.1.5 |
| Service discovery | Netflix Eureka |
| Gateway | Spring Cloud Gateway (WebFlux, `lb://` routes) |
| Inter-service HTTP | `RestClient` / `HttpClient` (internal token, no shared database) |
| Security | Spring Security Crypto (BCrypt), JJWT (HS256) |
| Database | PostgreSQL 16, Flyway migrations, Spring Data JPA |
| File storage | Docker volume by default; MinIO/S3-compatible adapter available through `STORAGE_TYPE=minio` |
| Frontend | Angular 22 (standalone components, signals), nginx |
| Containers | Docker, Docker Compose |
| Tests | JUnit 5, Mockito, AssertJ, JaCoCo |
| API tests | Postman collection + environment, runnable with Newman |

## 3. Quick start

Requirements: Docker with Compose v2, Java 21 and Maven 3.9+ only if you want to run the services outside Docker.

```bash
cp .env.example .env          # optional, change the development secrets
docker compose up --build
```

The first build takes a few minutes. When the healthchecks are green:

| URL | What |
| --- | --- |
| http://localhost:4200 | Angular application |
| http://localhost:8080 | API Gateway (the only backend entry point) |
| http://localhost:8761 | Eureka dashboard |

The default credentials in `.env.example` are for local development only.

File bytes are stored in the `file-storage` Docker volume by default. The `file-service` also has a MinIO/S3 adapter; it is enabled with `STORAGE_TYPE=minio` and the `MINIO_*` variables, so an existing S3-compatible endpoint can be plugged in.

### Optional MinIO storage

MinIO can still be hosted. Upstream stopped publishing community Docker images and the `dl.min.io` binaries, but the official release binaries remain on GitHub. The repository contains a small image build that downloads the last community release and runs it in Alpine:

```bash
docker compose -f docker-compose.yml -f docker-compose.minio.yml up --build
```

- MinIO API: internal `http://minio:9000`
- MinIO console: `http://localhost:9001` (credentials from `.env`)
- `file-service` switches to `STORAGE_TYPE=minio`; the `cloudvault` bucket is created automatically
- object data is kept in the `minio-data` volume

The default command (`docker compose up --build`) keeps using the `file-storage` volume. The optional override builds from the official `minio.linux-amd64` / `minio.linux-arm64` release binary, not from a third-party image.

Create an account in the browser, then:

1. Create a folder.
2. Upload a file.
3. Download it, open **Versions**, upload a new version and restore an older one.
4. Share the file or folder with **VIEW** or **EDIT**.
5. Delete an item and restore or purge it from **Coș**.

To stop the environment:

```bash
docker compose down          # keeps the database and file volumes
docker compose down -v       # removes the volumes as well
```

### Optional WebDAV bridge

The bridge is behind a Compose profile, so it is not started by the default command:

```bash
docker compose --profile mount up --build
# or, after the stack is already running:
docker compose --profile mount up -d webdav
```

It is available on `http://localhost:8085`. Authentication uses the normal CloudVault email and password. See [section 10](#10-optional-windows-explorer--linux-file-manager) for Windows and Linux mounting instructions.

### Scaling a service

The backend services do not set `container_name`, so they can be scaled:

```bash
docker compose up -d --scale auth-service=2
```

Eureka registers both instances and the gateway's `lb://auth-service` route distributes requests between them. `docker compose ps` shows the replicas.

## 4. API

All requests go through `http://localhost:8080`. The only endpoints that do not require a JWT are `POST /api/auth/register`, `POST /api/auth/login`, and the actuator health endpoints.

| Method | Path | Description |
| --- | --- | --- |
| POST | `/api/auth/register` | create an account |
| POST | `/api/auth/login` | obtain a JWT |
| GET | `/api/auth/me` | current profile |
| GET | `/api/users/{id}` | public profile |
| GET | `/api/folders` | list root or `?parentId=` |
| POST | `/api/folders` | create folder |
| GET | `/api/folders/{id}` | folder details |
| PATCH | `/api/folders/{id}` | rename folder |
| PATCH | `/api/folders/{id}/move` | move folder |
| DELETE | `/api/folders/{id}` | move folder to trash |
| POST | `/api/folders/{id}/restore` | restore folder |
| DELETE | `/api/folders/{id}/purge` | permanent delete |
| GET | `/api/folders/{id}/path` | breadcrumb |
| POST | `/api/files` | multipart upload (`file`, optional `folderId`, optional `name`) |
| GET | `/api/files/{id}` | file metadata |
| PATCH | `/api/files/{id}` | rename file |
| PATCH | `/api/files/{id}/move` | move file |
| DELETE | `/api/files/{id}` | move file to trash |
| POST | `/api/files/{id}/restore` | restore file |
| DELETE | `/api/files/{id}/purge` | permanent delete |
| GET | `/api/files/{id}/download` | download current or `?version=` |
| GET | `/api/files/{id}/versions` | version history |
| POST | `/api/files/{id}/versions` | upload a new version (multipart `file`) |
| POST | `/api/files/{id}/versions/{number}/restore` | restore an old version |
| GET | `/api/trash` | deleted folders and files |
| POST | `/api/shares` | create share link (`resourceId`, `resourceType`, `permission`, `expiresInHours`) |
| GET | `/api/shares` | own share links |
| DELETE | `/api/shares/{id}` | revoke share link |
| GET | `/api/shares/resolve/{token}` | resolve a share link |

Requests that access a resource through a share link also send the `X-Share-Token` header. The gateway injects `X-User-Id`, `X-User-Email`, `X-User-Role`, and `X-User-Name`; incoming values for these headers are removed first.

Example:

```bash
BASE=http://localhost:8080

curl -s -X POST $BASE/api/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"email":"ana@student.ro","username":"ana","displayName":"Ana Pop","password":"parola123"}'

TOKEN=$(curl -s -X POST $BASE/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"ana@student.ro","password":"parola123"}' | jq -r .accessToken)

FOLDER=$(curl -s -X POST $BASE/api/folders \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"name":"Docs"}' | jq -r .id)

curl -s -X POST $BASE/api/files \
  -H "Authorization: Bearer $TOKEN" \
  -F "file=@README.md" \
  -F "folderId=$FOLDER" \
  -F "name=README.md"
```

## 5. Database per service

| Service | Container | Database | Main tables |
| --- | --- | --- | --- |
| auth | `auth-db` | `auth_db` | `users` |
| metadata | `metadata-db` | `metadata_db` | `folders`, `file_entries`, `file_versions` |
| file | `file-db` | `file_db` | `stored_objects` |
| sharing | `sharing-db` | `sharing_db` | `share_links` |

Rules respected by the schema:

- No foreign keys or joins between different databases.
- `owner_id`, `content_id`, `resource_id`, and `file_id` references across services are plain UUID values.
- Foreign keys exist only inside one database (`folders.parent_id`, `file_entries.folder_id`, `file_versions.file_id`) and are used with `ON DELETE CASCADE`.
- Flyway owns the schema (`ddl-auto=none`). The local H2 profile runs the same migrations, which keeps the DDL exercised outside PostgreSQL.

Inspect a database from inside the Compose network:

```bash
docker compose exec auth-db psql -U cloudvault -d auth_db -c '\dt'
docker compose exec metadata-db psql -U cloudvault -d metadata_db -c '\dt'
```

For a DBeaver/pgAdmin inspection, use the optional override:

```bash
docker compose -f docker-compose.yml -f docker-compose.dev.yml up
```

That exposes `5432` (auth), `5433` (metadata), `5434` (file), and `5435` (sharing). Do not use this override in production.

## 6. Security model

- **JWT at the perimeter.** `auth-service` signs HS256 access tokens with `JWT_SECRET` (default lifetime: one hour). The gateway validates the signature and expiry and rejects missing or invalid tokens with `401`.
- **No direct backend access.** `auth-service`, `metadata-service`, `file-service`, `sharing-service`, and all four databases have no host port mapping. They are reachable only on the private Compose network.
- **Identity propagation.** The gateway removes any client-supplied `X-User-*` headers and sets them from the validated token. Services trust those headers because they are not reachable from outside.
- **Internal service call.** `metadata-service` calls `file-service` with `X-Internal-Token`; the content service rejects requests without it. Content is never downloaded directly by the browser.
- **Share links.** `sharing-service` signs a separate share token (`typ=share`) containing the resource id, resource type, permission, owner, and expiry. `metadata-service` verifies the signature locally and checks the resource ancestry for folder shares. All share pages still require a normal login.
- **Passwords.** BCrypt hashes, minimum length enforced by validation, generic "email or password" error to avoid user enumeration.
- **File names.** Names are sanitized (path separators and control characters removed), and object keys are generated UUIDs, not user input.
- **Revocation.** Deleting a share link stops `GET /api/shares/resolve/{token}`. Because the resource token is stateless, a previously copied token remains accepted by `metadata-service` until it expires; use short expirations for sensitive links.

## 7. Tests and coverage

For a step-by-step manual and automated validation script, see [`docs/testing.md`](docs/testing.md).

Quick check (needs `curl` and `jq`): `./scripts/smoke-test.sh`.

Run the whole suite from the repository root:

```bash
mvn test
mvn verify          # also writes the JaCoCo reports
```

`mvn test` result: **BUILD SUCCESS**, 100 tests, 0 failures, 0 errors.

Coverage is measured with JaCoCo. Reports are written to `*/target/site/jacoco/index.html`.

| Module | Overall line coverage | Service/logic package line coverage | Tests |
| --- | --- | --- | --- |
| `auth-service` | 71.6% | 100.0% | 13 |
| `file-service` | 74.3% | 77.0% | 18 |
| `metadata-service` | 67.6% | 88.3% | 50 |
| `sharing-service` | 76.8% | 93.7% | 8 |
| `api-gateway` | 82.0% | 97.6% | 11 |

The service tests isolate the repositories with Mockito, so they do not need PostgreSQL or Docker. The file storage tests cover both the filesystem adapter and the MinIO adapter (with a mocked MinIO client). The gateway tests cover JWT parsing, header forwarding/spoofing protection, and the logging filter.

## 8. Postman and Newman

The collection is in [`postman/`](postman):

- `CloudVault.postman_collection.json`
- `CloudVault.postman_environment.json`
- `sample.txt`, `version2.txt` (multipart fixtures)

Import both JSON files in Postman, select **CloudVault Local**, and run the collection from top to bottom. The test scripts fill the token and id variables, so the requests do not need manual editing. The collection uses random users, so it can be run repeatedly against a persistent database.

Run it from the command line:

```bash
cd postman
npx newman run CloudVault.postman_collection.json \
  -e CloudVault.postman_environment.json
```

Current result: **45 requests, 61 assertions, 0 failures**, including:

- register, login, `me`, and a `401` without a token;
- folder creation, listing, rename, and breadcrumb;
- multipart upload, metadata, download, new version, version list, version restore;
- trash, restore, and permanent delete;
- share creation, resolution, view-only enforcement (`403` on delete), edit share, and revocation (`404` afterwards);
- folder sharing and creation of a subfolder through an `EDIT` share;
- cleanup and a final empty root check.

## 9. Local development without Docker

The `local` profile uses in-memory H2 (PostgreSQL mode) and the filesystem object storage, so no PostgreSQL or MinIO is needed. The same Flyway migrations run on H2.

Build all jars first:

```bash
mvn -DskipTests package
```

Start the registry, then the services (separate terminals):

```bash
java -jar discovery-service/target/discovery-service-0.0.1-SNAPSHOT.jar

java -jar auth-service/target/auth-service-0.0.1-SNAPSHOT.jar --spring.profiles.active=local
java -jar file-service/target/file-service-0.0.1-SNAPSHOT.jar --spring.profiles.active=local
java -jar metadata-service/target/metadata-service-0.0.1-SNAPSHOT.jar --spring.profiles.active=local
java -jar sharing-service/target/sharing-service-0.0.1-SNAPSHOT.jar --spring.profiles.active=local

java -jar api-gateway/target/api-gateway-0.0.1-SNAPSHOT.jar
```

The gateway resolves `lb://` routes through Eureka, so `discovery-service` must be running. The first requests after startup can return `503` for a few seconds until the gateway refreshes its load-balancer cache.

For the Angular dev server:

```bash
cd frontend
npm install
npm start
```

`frontend/proxy.conf.json` forwards `/api` to `http://localhost:8080`. The in-memory databases are reset when a service stops. Uploaded local files are stored under `file-service/data/uploads` (or `./data/uploads` depending on the working directory) and are ignored by Git.

## 10. Optional Windows Explorer / Linux file manager

### Samba (native SMB in Dolphin and Windows Explorer)

If the WebDAV clients are causing trouble, use the Samba helper. It mounts the
CloudVault API through rclone and exports it as a native SMB share:

```bash
sudo pacman -S rclone samba
cd /home/enica/Desktop/tw/CloudStorageTW
./scripts/setup-samba.sh
```

The script asks for the CloudVault account and an SMB password, then prints the
exact URLs:

```text
Linux / Dolphin : smb://enica@192.168.x.x/cloudvault
Windows Explorer: \\192.168.x.x\cloudvault
```

The SMB username/password are separate from the CloudVault email/password.
Windows should use `net use * /delete` before retrying if it cached old
credentials. The underlying rclone mount is at `~/CloudVault`.

The optional `webdav` service is a namespace-aware WebDAV bridge. It does not mount the raw storage volume: it translates WebDAV operations into the same REST API used by the Angular client, so folders, names, permissions, versions, and trash stay consistent.

Supported operations: `PROPFIND`, `GET`, `PUT` (new file or new version), `MKCOL`, `MOVE`, `COPY`, `DELETE` (to trash), `LOCK`, and `UNLOCK`.

Start it as shown in [section 3](#optional-webdav-bridge) and use the normal CloudVault account:

- **Windows Explorer** — map `http://localhost:8085/` as a network location, or:
  ```bat
  net use Z: \\localhost@8085\DavWWWRoot /user:ana@student.ro parola123
  ```
  Windows' WebDAV client disables Basic authentication over plain HTTP by default. For a local demo, set the DWORD `BasicAuthLevel` to `2` under
  `HKLM\SYSTEM\CurrentControlSet\Services\WebClient\Parameters`, then restart the `WebClient` service. For files larger than 50 MB, increase `FileSizeLimitInBytes` in the same key. For anything beyond a local demo, put the bridge behind HTTPS.
- **Linux / Dolphin (KDE) — one command, recommended** — `rclone` mounts the WebDAV bridge as a normal read-write folder and does not have davfs2's read-only heuristic:
  ```bash
  sudo pacman -S rclone
  ./scripts/mount-cloudvault.sh
  ```
  The script asks for the CloudVault email/password, tests the WebDAV login and a real write, mounts at `~/CloudVault`, then checks that the mount is writable. Open `~/CloudVault` in Dolphin and add it to Places. Unmount with:
  ```bash
  ./scripts/mount-cloudvault.sh --unmount
  ```
  The password is stored only as an obscured value in rclone's config.

- **Linux / Dolphin with davfs2 (alternative)** — if you prefer a kernel/FUSE mount managed by davfs2:
  ```bash
  # Arch / CachyOS; use the equivalent package on other distributions
  sudo pacman -S davfs2
  sudo mkdir -p /mnt/cloudvault
  sudo mount -t davfs http://localhost:8085/ /mnt/cloudvault -o uid=$(id -u),gid=$(id -g)
  ```
  Enter the CloudVault email and password when prompted, then open `/mnt/cloudvault` in Dolphin and use **Add to Places**. To avoid typing the password, add this line to `/etc/davfs2/secrets` and run `sudo chmod 600 /etc/davfs2/secrets`:
  ```text
  http://localhost:8085/ ana@student.ro parola123
  ```
  If a file operation hangs, set `use_locks 0` in `/etc/davfs2/davfs2.conf`. Dolphin also has a native KIO WebDAV worker; try `webdav://localhost:8085/` with `Ctrl+L` first. On KDE 26 the worker is not always installed, in which case Dolphin reports that it cannot create a KIO worker for `webdav` and the `davfs2` mount above is the fallback.

  If the mount appears as read-only (`mount | grep cloudvault` shows `ro`) or Dolphin reports an error such as `Unknown error code 177` for a `.part` file, remount explicitly and disable locks:
  ```bash
  sudo umount ~/Desktop/cloudvault
  sudo mount -t davfs -o rw,uid=$(id -u),gid=$(id -g) http://localhost:8085/ ~/Desktop/cloudvault
  ```
  Set `use_locks 0` in `/etc/davfs2/davfs2.conf` if the share is still read-only. The WebDAV bridge advertises `PUT` and `MKCOL` in its `OPTIONS` response, which is what `davfs2` uses to decide whether it can mount read-write.

  An alternative without root is:
  ```bash
  sudo pacman -S rclone
  rclone config create cloudvault webdav \
    url http://localhost:8085/ vendor other \
    user ana@student.ro pass "$(rclone obscure 'parola123')"
  mkdir -p ~/CloudVault
  rclone mount cloudvault: ~/CloudVault --vfs-cache-mode writes
  ```
  Then open `~/CloudVault` in Dolphin. All credentials are CloudVault credentials, not Linux credentials.
- **SMB/Samba** is not included. A Samba sidecar would need its own metadata synchronization layer; WebDAV is the cross-platform equivalent that keeps the service namespace authoritative.

The bridge is intentionally a separate profile and is not part of the default phase 2 evaluation path.

## 11. Phase 2 checklist

| Requirement | Implementation |
| --- | --- |
| at least 2 domain microservices | `auth-service`, `metadata-service`, `file-service`, `sharing-service` |
| own PostgreSQL per service | four containers and four databases; no host ports |
| no foreign keys or cross-database queries | only logical UUID references; schema reviewed per service |
| optimized Dockerfile per service | multi-stage build, JRE Alpine runtime, non-root user |
| one-command startup | `docker compose up --build` starts services, databases, gateway, frontend |
| wait for database initialisation | `pg_isready` healthchecks + `depends_on: condition: service_healthy` |
| API Gateway on 8080 | routes in `api-gateway/src/main/resources/application.yml` |
| static routes using Docker names | declarative routes use `auth-service`, `metadata-service`, `sharing-service` |
| dynamic discovery and load balancing | Eureka registration + `lb://` routes |
| live Postman GET/POST demo through 8080 | 45-request collection, no internal ports |
| JUnit + Mockito tests above 60% | 100 tests; every module is above 60% line coverage, service packages 77-100% |
| `mvn test` BUILD SUCCESS | verified from the repository root |

## 12. Design notes

**Why is `file-service` not routed by the gateway?** The content service is an internal dependency of `metadata-service`. Keeping it off the gateway means there is exactly one public backend path, and every download is authorized against the metadata entry and the share token. The internal token prevents accidental direct calls.

**Why does the client not upload directly to object storage?** A presigned URL would be faster, but it would bypass the metadata transaction and make orphan files and permission checks harder. Uploads are a single multipart request through the gateway and metadata service; the content is stored before the metadata row is committed, and the content is removed if the database write fails.

**What happens if a service is down?** Eureka removes instances after the lease expires (30 seconds in this project), and the gateway stops routing to them. The first seconds after a restart can produce `503` because the load-balancer cache is refreshed every 5 seconds.

**Why one gateway validation instead of validating in every service?** The backend services have no host ports and are reachable only inside the Compose network. Validating once at the perimeter avoids duplicating the JWT secret in four places, while the internal token protects the content service. If the backend were exposed, each service would also validate the token.

**Secrets.** `.env` is ignored by Git. `.env.example` documents the development defaults. Change `JWT_SECRET`, `INTERNAL_TOKEN`, and the database passwords before exposing the stack.

## 13. Troubleshooting

| Symptom | Check |
| --- | --- |
| `docker compose up` fails immediately | Docker daemon is running; ports 8080, 8761, 4200, 8085 are free |
| `503` through the gateway right after startup | wait 20-30 seconds; `curl http://localhost:8761/eureka/apps` should list the services |
| `401` on every request | the JWT expired or was not stored; log in again |
| upload returns `413` | the file exceeds 200 MB; adjust nginx `client_max_body_size` and the two multipart limits |
| uploaded files disappear after `down -v` | the `file-storage` volume was deleted together with the databases; use `down` without `-v` to keep data |
| no data after a restart | named volumes keep data; `docker compose down -v` deletes them |
| Windows WebDAV returns `401` | use the email as the user name and set `BasicAuthLevel=2` as described above |
| tests fail on Java | Java 21 and Maven 3.9+ are required |

## 14. Project structure

```text
.
├── api-gateway/             # :8080, JWT filter, lb:// routes, logging
├── auth-service/            # :8081, users and JWT
├── metadata-service/        # :8082, folder/file namespace, versions, trash
├── file-service/            # :8083, volume/S3 storage, internal API
├── sharing-service/         # :8084, signed share links
├── discovery-service/       # :8761, Eureka
├── frontend/                # Angular 22 + nginx
├── integrations/webdav/     # optional Python WebDAV bridge
├── integrations/minio/      # optional self-built MinIO image
├── postman/                 # collection + environment + fixtures
├── scripts/                 # smoke test and WebDAV mount helper
├── docker-compose.yml
├── docker-compose.minio.yml # optional MinIO/S3 override
├── docker-compose.dev.yml   # exposes databases for inspection
├── .env.example
└── pom.xml                  # Maven aggregator
```

## 15. Known limitations

- Share tokens are signed and stateless; revocation affects the resolve endpoint immediately, but an already copied token remains valid until its expiry.
- Access tokens last one hour and there is no refresh-token flow; the Angular client redirects to login when the token expires.
- The WebDAV bridge loads file content into memory and is meant for desktop use on a local network, not for very large files.
- There is no malware scanning, quota accounting, or email verification in this scope.
- A single PostgreSQL password is used for the four local containers; production deployments should use separate credentials per service.
- The default file backend is a Docker volume. The optional MinIO override builds the last official community binary (2025-09-07) because the public MinIO images were withdrawn; the same adapter can also target an external S3-compatible endpoint.
