#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
SUFFIX="$(date +%s)"
EMAIL="smoke.${SUFFIX}@student.ro"
USERNAME="smoke${SUFFIX}"
PASSWORD="parola123"

for tool in curl jq; do
    if ! command -v "$tool" >/dev/null 2>&1; then
        echo "Missing required tool: $tool" >&2
        exit 1
    fi
done

if ! curl -fsS "$BASE_URL/actuator/health" | jq -e '.status == "UP"' >/dev/null; then
    echo "Gateway is not UP at $BASE_URL" >&2
    exit 1
fi

WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT
printf 'hello from the CloudVault smoke test\n' > "$WORK_DIR/input.txt"

step() {
    printf '\n== %s ==\n' "$1"
}

step "Register and login"
curl -fsS -X POST "$BASE_URL/api/auth/register" \
    -H 'Content-Type: application/json' \
    -d "{\"email\":\"$EMAIL\",\"username\":\"$USERNAME\",\"displayName\":\"Smoke Test\",\"password\":\"$PASSWORD\"}" \
    | jq -e '.id != null' >/dev/null

TOKEN="$(curl -fsS -X POST "$BASE_URL/api/auth/login" \
    -H 'Content-Type: application/json' \
    -d "{\"email\":\"$EMAIL\",\"password\":\"$PASSWORD\"}" | jq -r '.accessToken')"
AUTH_HEADER="Authorization: Bearer $TOKEN"
echo "token acquired (${#TOKEN} chars)"

step "Reject a request without a token"
STATUS="$(curl -s -o /dev/null -w '%{http_code}' "$BASE_URL/api/folders")"
test "$STATUS" = "401"
echo "401 as expected"

step "Create a folder"
FOLDER_ID="$(curl -fsS -X POST "$BASE_URL/api/folders" \
    -H "$AUTH_HEADER" -H 'Content-Type: application/json' \
    -d '{"name":"Smoke Docs","parentId":null}' | jq -r '.id')"
test -n "$FOLDER_ID"
echo "folder $FOLDER_ID"

step "Upload a file"
FILE_ID="$(curl -fsS -X POST "$BASE_URL/api/files" \
    -H "$AUTH_HEADER" \
    -F "file=@$WORK_DIR/input.txt;type=text/plain" \
    -F "folderId=$FOLDER_ID" \
    -F "name=smoke.txt" | jq -r '.id')"
test -n "$FILE_ID"
echo "file $FILE_ID"

step "List the folder and download the file"
curl -fsS "$BASE_URL/api/folders?parentId=$FOLDER_ID" -H "$AUTH_HEADER" \
    | jq -e --arg id "$FILE_ID" '.files[] | select(.id == $id)' >/dev/null
curl -fsS "$BASE_URL/api/files/$FILE_ID/download" -H "$AUTH_HEADER" -o "$WORK_DIR/output.txt"
cmp "$WORK_DIR/input.txt" "$WORK_DIR/output.txt"
echo "content matches"

step "Create a second version"
printf 'hello from the CloudVault smoke test, v2\n' > "$WORK_DIR/input2.txt"
curl -fsS -X POST "$BASE_URL/api/files/$FILE_ID/versions" \
    -H "$AUTH_HEADER" \
    -F "file=@$WORK_DIR/input2.txt;type=text/plain" \
    | jq -e '.currentVersion == 2' >/dev/null
curl -fsS "$BASE_URL/api/files/$FILE_ID/versions" -H "$AUTH_HEADER" \
    | jq -e 'length >= 2' >/dev/null
echo "version 2 is current"

step "Create and resolve a view share"
SHARE_JSON="$(curl -fsS -X POST "$BASE_URL/api/shares" \
    -H "$AUTH_HEADER" -H 'Content-Type: application/json' \
    -d "{\"resourceId\":\"$FILE_ID\",\"resourceType\":\"FILE\",\"permission\":\"VIEW\",\"expiresInHours\":1}")"
SHARE_ID="$(echo "$SHARE_JSON" | jq -r '.id')"
SHARE_TOKEN="$(echo "$SHARE_JSON" | jq -r '.token')"
curl -fsS "$BASE_URL/api/shares/resolve/$SHARE_TOKEN" -H "$AUTH_HEADER" \
    | jq -e '.permission == "VIEW"' >/dev/null
echo "share resolves"

step "Trash, restore and purge"
curl -fsS -o /dev/null -X DELETE "$BASE_URL/api/files/$FILE_ID" -H "$AUTH_HEADER"
curl -fsS "$BASE_URL/api/trash" -H "$AUTH_HEADER" \
    | jq -e --arg id "$FILE_ID" '.files[] | select(.id == $id)' >/dev/null
curl -fsS -X POST "$BASE_URL/api/files/$FILE_ID/restore" -H "$AUTH_HEADER" \
    | jq -e '.id != null' >/dev/null
curl -fsS -o /dev/null -X DELETE "$BASE_URL/api/files/$FILE_ID" -H "$AUTH_HEADER"
curl -fsS -o /dev/null -X DELETE "$BASE_URL/api/files/$FILE_ID/purge" -H "$AUTH_HEADER"
curl -fsS -o /dev/null -X DELETE "$BASE_URL/api/shares/$SHARE_ID" -H "$AUTH_HEADER"
curl -fsS -o /dev/null -X DELETE "$BASE_URL/api/folders/$FOLDER_ID" -H "$AUTH_HEADER"
curl -fsS -o /dev/null -X DELETE "$BASE_URL/api/folders/$FOLDER_ID/purge" -H "$AUTH_HEADER"

printf '\nSmoke test passed for %s\n' "$EMAIL"
