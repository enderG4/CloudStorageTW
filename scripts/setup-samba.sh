#!/usr/bin/env bash
set -euo pipefail

REPO_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MOUNT_POINT="${MOUNT_POINT:-$HOME/CloudVault}"
REMOTE="${REMOTE:-cloudvault}"
WEBDAV_URL="${CLOUDVAULT_WEBDAV_URL:-http://localhost:8085/}"
CONFIG="${RCLONE_CONFIG:-$HOME/.rclone.conf}"
SHARE_NAME="${SHARE_NAME:-cloudvault}"
SMB_USER="${SMB_USER:-$USER}"
CHECK_ONLY="${1:-}"

for tool in rclone curl mountpoint; do
    if ! command -v "$tool" >/dev/null 2>&1; then
        echo "Missing required tool: $tool" >&2
        exit 1
    fi
done

if ! curl -fsS "${WEBDAV_URL%/}/healthz" >/dev/null 2>&1; then
    echo "WebDAV bridge is not reachable at $WEBDAV_URL" >&2
    echo "Start it first:" >&2
    echo "  cd $REPO_DIR && sudo docker compose --profile mount up -d --build webdav" >&2
    exit 1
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

RCLONE=(rclone --config "$CONFIG")
mkdir -p "$(dirname "$CONFIG")"

"${RCLONE[@]}" config create "$REMOTE" webdav \
    url "$WEBDAV_URL" \
    vendor other \
    user "$EMAIL" \
    pass "$("${RCLONE[@]}" obscure "$PASSWORD")" \
    --non-interactive >/dev/null

if ! "${RCLONE[@]}" lsf "$REMOTE:" >/dev/null 2>&1; then
    echo "WebDAV login failed for $EMAIL" >&2
    exit 1
fi

TEST_DIR="$(mktemp -d)"
trap 'rm -rf "$TEST_DIR"' EXIT
printf 'samba connection test\n' > "$TEST_DIR/test.txt"
"${RCLONE[@]}" copyto "$TEST_DIR/test.txt" "$REMOTE:.cloudvault-samba-test" >/dev/null
"${RCLONE[@]}" cat "$REMOTE:.cloudvault-samba-test" | cmp -s - "$TEST_DIR/test.txt"
"${RCLONE[@]}" deletefile "$REMOTE:.cloudvault-samba-test" >/dev/null 2>&1 || true

if [ "$CHECK_ONLY" = "--check" ]; then
    echo "CloudVault WebDAV login and write test passed."
    exit 0
fi

for tool in smbd smbpasswd testparm; do
    if ! command -v "$tool" >/dev/null 2>&1; then
        echo "Missing Samba server tool: $tool" >&2
        echo "Arch/CachyOS: sudo pacman -S samba" >&2
        exit 1
    fi
done

if mountpoint -q "$MOUNT_POINT"; then
    "${RCLONE[@]}" unmount "$MOUNT_POINT" 2>/dev/null || true
    sleep 1
fi

mkdir -p "$MOUNT_POINT"

if ! grep -qE '^\s*user_allow_other\s*$' /etc/fuse.conf 2>/dev/null; then
    echo "user_allow_other" | sudo tee -a /etc/fuse.conf >/dev/null
fi

LOG_DIR="$HOME/.cache/rclone"
mkdir -p "$LOG_DIR"

"${RCLONE[@]}" mount "$REMOTE:" "$MOUNT_POINT" \
    --vfs-cache-mode writes \
    --dir-cache-time 5s \
    --allow-other \
    --umask 002 \
    --log-file "$LOG_DIR/cloudvault-samba.log" \
    --daemon

for _ in $(seq 1 30); do
    mountpoint -q "$MOUNT_POINT" && break
    sleep 1
done
if ! mountpoint -q "$MOUNT_POINT"; then
    echo "rclone mount failed. See $LOG_DIR/cloudvault-samba.log" >&2
    exit 1
fi

touch "$MOUNT_POINT/.cloudvault-samba-write-test"
rm -f "$MOUNT_POINT/.cloudvault-samba-write-test"

SMB_PASSWORD="${SAMBA_PASSWORD:-}"
if [ -z "$SMB_PASSWORD" ]; then
    read -r -s -p "Samba password for $SMB_USER: " SMB_PASSWORD
    echo
    read -r -s -p "Repeat Samba password: " SMB_PASSWORD_2
    echo
    if [ "$SMB_PASSWORD" != "$SMB_PASSWORD_2" ]; then
        echo "Samba passwords do not match." >&2
        exit 1
    fi
fi

sudo mkdir -p /etc/samba
sudo tee /etc/samba/cloudvault.conf >/dev/null <<EOF
[$SHARE_NAME]
    path = $MOUNT_POINT
    browseable = yes
    read only = no
    writable = yes
    guest ok = no
    valid users = $SMB_USER
    force user = $SMB_USER
    create mask = 0664
    directory mask = 0775
    kernel oplocks = no
EOF

if ! grep -qF "include = /etc/samba/cloudvault.conf" /etc/samba/smb.conf 2>/dev/null; then
    echo "include = /etc/samba/cloudvault.conf" | sudo tee -a /etc/samba/smb.conf >/dev/null
fi

sudo testparm -s /etc/samba/smb.conf >/dev/null

printf '%s\n%s\n' "$SMB_PASSWORD" "$SMB_PASSWORD" | sudo smbpasswd -a -s "$SMB_USER" >/dev/null

if systemctl list-unit-files 2>/dev/null | grep -q '^smb\.service'; then
    SMB_SERVICE="smb"
else
    SMB_SERVICE="smbd"
fi
sudo systemctl enable "$SMB_SERVICE" >/dev/null 2>&1 || true
sudo systemctl restart "$SMB_SERVICE"

IP="$(ip -4 route get 1.1.1.1 2>/dev/null | awk '{for (i = 1; i <= NF; i++) if ($i == "src") { print $(i + 1); exit }}')"
if [ -z "$IP" ]; then
    IP="$(hostname -I 2>/dev/null | awk '{print $1}')"
fi

cat <<EOF

Samba share is ready.

  Linux / Dolphin : smb://$SMB_USER@${IP:-localhost}/$SHARE_NAME
  Windows Explorer: \\\\${IP:-localhost}\\$SHARE_NAME

  SMB user: $SMB_USER
  SMB password: the one you just set

If Windows asks for credentials, use $SMB_USER and the Samba password,
not the CloudVault email/password. Clear old credentials with:
  net use * /delete

Local folder is mounted at: $MOUNT_POINT
To stop the share: rclone unmount "$MOUNT_POINT"
EOF
