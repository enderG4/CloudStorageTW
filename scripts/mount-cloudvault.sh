#!/usr/bin/env bash
set -euo pipefail

MOUNT_POINT="${MOUNT_POINT:-$HOME/CloudVault}"
REMOTE="${REMOTE:-cloudvault}"
WEBDAV_URL="${CLOUDVAULT_WEBDAV_URL:-http://localhost:8085/}"
CONFIG="${RCLONE_CONFIG:-$HOME/.rclone.conf}"
ACTION="${1:-mount}"

if ! command -v rclone >/dev/null 2>&1; then
    echo "rclone is not installed." >&2
    echo "Arch/CachyOS: sudo pacman -S rclone" >&2
    echo "Other distros: install the rclone package." >&2
    exit 1
fi

RCLONE=(rclone --config "$CONFIG")

if [ "$ACTION" = "--unmount" ]; then
    "${RCLONE[@]}" unmount "$MOUNT_POINT" 2>/dev/null \
        || fusermount3 -u "$MOUNT_POINT" 2>/dev/null \
        || true
    echo "Unmounted $MOUNT_POINT"
    exit 0
fi

if [ "$ACTION" = "--help" ] || [ "$ACTION" = "-h" ]; then
    cat <<EOF
Usage: $0 [--no-mount | --unmount]

Prompts for the CloudVault email and password, stores an obscured rclone
password, mounts the WebDAV bridge at $MOUNT_POINT and checks that the
mount is writable.

Environment overrides:
  CLOUDVAULT_EMAIL, CLOUDVAULT_PASSWORD
  CLOUDVAULT_WEBDAV_URL (default: $WEBDAV_URL)
  MOUNT_POINT (default: $MOUNT_POINT)
  RCLONE_CONFIG (default: $CONFIG)
EOF
    exit 0
fi

EMAIL="${CLOUDVAULT_EMAIL:-}"
PASSWORD="${CLOUDVAULT_PASSWORD:-}"

if [ -z "$EMAIL" ]; then
    read -r -p "CloudVault email: " EMAIL
fi
if [ -z "$PASSWORD" ]; then
    read -r -s -p "CloudVault password: " PASSWORD
    echo
fi

if [ -z "$EMAIL" ] || [ -z "$PASSWORD" ]; then
    echo "Email and password are required." >&2
    exit 1
fi

mkdir -p "$(dirname "$CONFIG")"
"${RCLONE[@]}" config create "$REMOTE" webdav \
    url "$WEBDAV_URL" \
    vendor other \
    user "$EMAIL" \
    pass "$("${RCLONE[@]}" obscure "$PASSWORD")" \
    --non-interactive >/dev/null

if ! "${RCLONE[@]}" lsf "$REMOTE:" >/dev/null 2>&1; then
    echo "Authentication or WebDAV listing failed for $WEBDAV_URL" >&2
    echo "Check the email/password and that the webdav service is running." >&2
    exit 1
fi

TEST_DIR="$(mktemp -d)"
trap 'rm -rf "$TEST_DIR"' EXIT
printf 'cloudvault connection test\n' > "$TEST_DIR/test.txt"

if ! "${RCLONE[@]}" copyto "$TEST_DIR/test.txt" "$REMOTE:.cloudvault-connection-test" >/dev/null; then
    echo "The WebDAV share is mounted, but writing failed." >&2
    exit 1
fi
"${RCLONE[@]}" deletefile "$REMOTE:.cloudvault-connection-test" >/dev/null 2>&1 || true

if [ "$ACTION" = "--no-mount" ]; then
    echo "Connection and write test passed for $WEBDAV_URL"
    exit 0
fi

mkdir -p "$MOUNT_POINT"
if mountpoint -q "$MOUNT_POINT"; then
    "${RCLONE[@]}" unmount "$MOUNT_POINT" 2>/dev/null || true
    sleep 1
fi

LOG_DIR="$HOME/.cache/rclone"
mkdir -p "$LOG_DIR"

"${RCLONE[@]}" mount "$REMOTE:" "$MOUNT_POINT" \
    --vfs-cache-mode writes \
    --dir-cache-time 5s \
    --umask 022 \
    --log-file "$LOG_DIR/cloudvault.log" \
    --daemon

for _ in $(seq 1 30); do
    if mountpoint -q "$MOUNT_POINT"; then
        break
    fi
    sleep 1
done

if ! mountpoint -q "$MOUNT_POINT"; then
    echo "The rclone mount did not become ready." >&2
    echo "See $LOG_DIR/cloudvault.log" >&2
    exit 1
fi

if ! touch "$MOUNT_POINT/.cloudvault-write-test"; then
    echo "Mounted, but the write test failed. See $LOG_DIR/cloudvault.log" >&2
    exit 1
fi
rm -f "$MOUNT_POINT/.cloudvault-write-test"

echo
echo "Mounted read-write at: $MOUNT_POINT"
echo "Open it in Dolphin and use 'Add to Places'."
echo "Unmount with: $0 --unmount"
