# Testing CloudVault

This guide is the practical checklist for a local demo and for the phase 2 evaluation. The automated smoke test covers the main flow through the gateway; the manual checks below cover the architectural requirements.

## 1. Start the stack

```bash
cd CloudStorageTW
cp .env.example .env
docker compose up --build
```

Wait until the healthchecks pass. The first requests can return `503` for 20-30 seconds while Eureka and the gateway refresh their registries.

```bash
docker compose ps
curl -s http://localhost:8080/actuator/health
```

Expected URLs:

- Angular: `http://localhost:4200`
- Gateway: `http://localhost:8080`
- Eureka: `http://localhost:8761`

### Optional MinIO storage

To test the S3 adapter instead of the default Docker volume:

```bash
docker compose -f docker-compose.yml -f docker-compose.minio.yml up --build
```

The MinIO console is at `http://localhost:9001`. The API stays internal (`http://minio:9000`), and `file-service` creates the bucket. Upload a file from the UI and download it back; the object is stored under the `minio-data` volume. The MinIO health endpoint is:

```bash
docker compose exec minio wget -qO- http://127.0.0.1:9000/minio/health/ready
```

### WebDAV mount on Linux

The recommended way to open the bridge in Dolphin is rclone:

```bash
sudo pacman -S rclone
./scripts/mount-cloudvault.sh
```

It asks for the CloudVault email/password, verifies that a real file can be written, and mounts the share read-write at `~/CloudVault`. Unmount with `./scripts/mount-cloudvault.sh --unmount`.

## 2. Quick automated smoke test

The script registers a random user, creates a folder, uploads a file, downloads it, creates a version, creates a share, uses the trash, and purges the test data. It needs `curl` and `jq`.

```bash
./scripts/smoke-test.sh
```

It prints each step and ends with `Smoke test passed for ...`.

## 3. Full API flow with Postman / Newman

Import both files from [`postman/`](../postman) into Postman, select **CloudVault Local**, and run the collection from top to bottom. The requests set the token and ids automatically.

Command line:

```bash
cd postman
npx newman run CloudVault.postman_collection.json \
  -e CloudVault.postman_environment.json
```

Expected result: **45 requests, 61 assertions, 0 failures**. The collection covers:

- register, login, `me`, and `401` without a token;
- folder create/list/rename/path;
- multipart upload, metadata, download, new version, version list, restore;
- trash, restore, purge;
- file share VIEW/EDIT, access with a second user, `403` on delete with VIEW, revocation and `404`;
- folder share and subfolder creation with EDIT;
- final cleanup and an empty root check.

## 4. Phase 2 architecture checks

### 4.1 Only the gateway is exposed

```bash
docker compose ps
```

The host ports should be only:

- `8080` API Gateway
- `8761` Eureka dashboard
- `4200` frontend
- `8085` optional WebDAV

The four domain services and the four PostgreSQL containers must not have host port mappings. A direct request should fail:

```bash
curl -v --max-time 2 http://localhost:8081/actuator/health
curl -v --max-time 2 http://localhost:8083/internal/contents
```

Both should fail with a connection error because those services have no host port. They are reachable only through the gateway (for example `/api/auth/me`):

```bash
curl -s http://localhost:8080/actuator/health
```

### 4.2 Eureka registration and load balancing

```bash
curl -s -H 'Accept: application/json' http://localhost:8761/eureka/apps \
  | jq -r '.applications.application[].name'
```

Expected names: `AUTH-SERVICE`, `METADATA-SERVICE`, `FILE-SERVICE`, `SHARING-SERVICE`, `API-GATEWAY`. The gateway routes are in [`api-gateway/src/main/resources/application.yml`](../api-gateway/src/main/resources/application.yml) and use `lb://`.

To demonstrate scaling:

```bash
docker compose up -d --scale auth-service=2
curl -s -H 'Accept: application/json' http://localhost:8761/eureka/apps/AUTH-SERVICE \
  | jq '.application.instance | length'
```

The count should become 2. Login still works through the gateway while both instances are registered.

### 4.3 Database per service

Each service has its own container and database:

| Service | Container | Database |
| --- | --- | --- |
| auth | `auth-db` | `auth_db` |
| metadata | `metadata-db` | `metadata_db` |
| file | `file-db` | `file_db` |
| sharing | `sharing-db` | `sharing_db` |

Inspect the schemas:

```bash
docker compose exec auth-db psql -U cloudvault -d auth_db -c '\dt'
docker compose exec metadata-db psql -U cloudvault -d metadata_db -c '\dt'
docker compose exec metadata-db psql -U cloudvault -d metadata_db -c '\d file_entries'
docker compose exec file-db psql -U cloudvault -d file_db -c '\dt'
docker compose exec sharing-db psql -U cloudvault -d sharing_db -c '\dt'
```

The metadata schema has local foreign keys (`folders.parent_id`, `file_entries.folder_id`, `file_versions.file_id`), but no foreign key to `auth_db` or any other service database. Cross-service references are UUIDs.

### 4.4 Test results and coverage

```bash
mvn test
mvn verify
```

`mvn test` must end with `BUILD SUCCESS`. `mvn verify` also writes the JaCoCo reports:

```text
auth-service/target/site/jacoco/index.html
file-service/target/site/jacoco/index.html
metadata-service/target/site/jacoco/index.html
sharing-service/target/site/jacoco/index.html
api-gateway/target/site/jacoco/index.html
```

Current result: 100 tests, all modules above 60% line coverage; service/logic packages are between 77% and 100%.

## 5. Demo flow in the browser

1. Open `http://localhost:4200` and create an account.
2. Create a folder, open it, and upload a file.
3. Download the file and check the content.
4. Open **Versiuni**, upload a new version, download the old one, restore it.
5. Open **Partajează** on the file, choose VIEW, create the link and copy it.
6. Open the link in an incognito window. It requires a login; register a second account and open the link again.
7. As the second user, download the shared file.
8. As the first user, delete the file, open **Coș**, restore it, then delete and purge it.
9. Revoke the share from **Partajări** and verify the link no longer resolves.

## 6. Negative security checks

### No token

```bash
curl -s -o /dev/null -w '%{http_code}\n' http://localhost:8080/api/folders
# 401
```

### Spoofed identity header

The gateway strips `X-User-*` headers coming from clients and re-creates them from the JWT. Log in as user B, then call `/api/auth/me` with a fake `X-User-Id` for user A:

```bash
curl -s http://localhost:8080/api/auth/me \
  -H "Authorization: Bearer $TOKEN_B" \
  -H "X-User-Id: $USER_A_ID"
```

The response must contain user B's id, not the spoofed id.

### VIEW share cannot modify

With a VIEW share token, a delete must return `403`:

```bash
curl -s -o /dev/null -w '%{http_code}\n' \
  -X DELETE http://localhost:8080/api/files/$FILE_ID \
  -H "Authorization: Bearer $TOKEN_B" \
  -H "X-Share-Token: $VIEW_TOKEN"
# 403
```

### Internal file service

There is no gateway route for `file-service` and no host port. A request to `http://localhost:8083/internal/contents` must be refused. If you exec into another container, the internal API still requires `X-Internal-Token`:

```bash
docker compose exec metadata-service wget -qO- http://file-service:8083/internal/contents
# 401 without the internal token
```

## 7. Optional WebDAV

Start the profile:

```bash
docker compose --profile mount up -d webdav
curl -s http://localhost:8085/healthz
```

A quick check with an existing account:

```bash
curl -u 'ana@student.ro:parola123' -X PROPFIND -H 'Depth: 1' http://localhost:8085/
```

`207 Multi-Status` means the bridge authenticated and listed the drive. `PUT`, `GET`, `MOVE`, `COPY`, `DELETE` and `LOCK` use the normal WebDAV methods. The full Windows/Linux mounting instructions are in the [README](../README.md#10-optional-windows-explorer--linux-file-manager).

## 8. Reset

```bash
docker compose down          # keep volumes
docker compose down -v       # delete databases and file content
```

## 9. Troubleshooting

| Symptom | Action |
| --- | --- |
| `503` right after startup | wait 20-30 seconds; check `http://localhost:8761/eureka/apps` |
| `401` everywhere | token expired (default 1 hour); log in again |
| upload `413` | file above 200 MB; check nginx `client_max_body_size` and multipart limits |
| port already in use | stop the local process or change the host port in `docker-compose.yml` |
| Windows WebDAV `401` | use the email as the user name and set `BasicAuthLevel=2` (see README) |
| `docker compose up` fails on image pull | check the image names/tags; the default stack uses public PostgreSQL, Temurin, Maven, Node, nginx and Python images only |
