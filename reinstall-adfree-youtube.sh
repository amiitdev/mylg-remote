#!/usr/bin/env bash
# Reinstall the ad-free YouTube IPK on the LG webOS TV after Developer Mode
# has expired / been re-enabled. Handles the whole SSH-key dance automatically.
#
# USAGE
#   ./reinstall-adfree-youtube.sh                # prompts for the 6-char passphrase
#   ./reinstall-adfree-youtube.sh 76B1A2         # passphrase as argument
#   TV_IP=192.168.29.114 ./reinstall-adfree-youtube.sh
#   SKIP_KEY=1 ./reinstall-adfree-youtube.sh     # key already valid, skip key fetch
#
# BEFORE RUNNING, ON THE TV:
#   1. Open Developer Mode -> sign in -> Dev Mode Status ON (TV reboots).
#   2. Open Developer Mode again -> Key Server ON.
#   3. Note the 6-character passphrase shown on screen.
#   4. Leave the Developer Mode app on that screen until this script finishes.
#      (Key Server switches itself off after a reboot.)

set -euo pipefail

DEVICE="${DEVICE:-LGTV}"
TV_IP="${TV_IP:-192.168.29.114}"
TV_PORT="${TV_PORT:-9922}"
APP_ID="youtube.leanback.v4"
# webOS 22+ build for 2022 and newer TVs (webOS 22-25). For older sets use
# youtube.leanback.v4_0.8.5_all.ipk instead:  IPK=/path/to/other.ipk $0
IPK="${IPK:-/home/amit/Desktop/LGRemote/adfree-youtube/youtube.leanback.v4_0.8.5_all_webOS22+.ipk}"

SSH_DIR="$HOME/.ssh"
RAW_KEY="$SSH_DIR/${DEVICE}_webos"          # where ares-novacom --getkey writes
USE_KEY="$SSH_DIR/${DEVICE}_webos_openssh"  # key format the CLI can actually parse
BACKUP_DIR="$SSH_DIR/webos-key-backups"

log()  { printf '\n==> %s\n' "$*"; }
fail() { printf '\nERROR: %s\n' "$*" >&2; exit 1; }

for cmd in ares-install ares-novacom ares-setup-device openssl ssh-keygen; do
    command -v "$cmd" >/dev/null 2>&1 || fail "Missing required command: $cmd"
done
[[ -f "$IPK" ]] || fail "IPK not found: $IPK"

# ---------------------------------------------------------------- passphrase
PASSPHRASE="${1:-}"
if [[ -z "$PASSPHRASE" && "${SKIP_KEY:-0}" != "1" ]]; then
    printf 'Passphrase shown on TV (input hidden): '
    read -rs PASSPHRASE
    printf '\n'
fi
if [[ "${SKIP_KEY:-0}" != "1" && ! "$PASSPHRASE" =~ ^[[:alnum:]]{4,10}$ ]]; then
    fail "Passphrase must be 4-10 letters/digits (got '${PASSPHRASE}')."
fi

# ------------------------------------------------------------ device config
log "Configuring device '$DEVICE' at $TV_IP:$TV_PORT"
mkdir -p "$SSH_DIR" "$BACKUP_DIR"
ares-setup-device -m "$DEVICE" -i "host=$TV_IP"   >/dev/null
ares-setup-device -m "$DEVICE" -i "port=$TV_PORT" >/dev/null
ares-setup-device -m "$DEVICE" -i "username=prisoner" >/dev/null
ares-setup-device -m "$DEVICE" -i "privatekey=$(basename "$USE_KEY")" >/dev/null

# ------------------------------------------------------------------ SSH key
if [[ "${SKIP_KEY:-0}" == "1" ]]; then
    log "SKIP_KEY=1 -> reusing existing key"
else
    log "Fetching SSH key from TV (enter '$PASSPHRASE' when ares asks)"
    if [[ -f "$RAW_KEY" ]]; then
        cp "$RAW_KEY" "$BACKUP_DIR/${DEVICE}_webos.$(date +%Y%m%d-%H%M%S)"
    fi

    printf '%s\n' "$PASSPHRASE" | ares-novacom -d "$DEVICE" --getkey \
        || fail "Could not fetch key. Is Dev Mode ON and Key Server enabled on the TV?"

    [[ -f "$RAW_KEY" ]] || fail "ares-novacom did not create $RAW_KEY"

    tmpdir="$(mktemp -d /tmp/opencode/webos-key.XXXXXX)"
    trap 'rm -rf "$tmpdir"' EXIT

    if grep -q 'ENCRYPTED' "$RAW_KEY"; then
        openssl rsa -in "$RAW_KEY" -passin pass:"$PASSPHRASE" \
            -out "$tmpdir/dec.pem" 2>/dev/null \
            || fail "Could not decrypt key with '$PASSPHRASE'. Wrong passphrase?"
    else
        cp "$RAW_KEY" "$tmpdir/dec.pem"
    fi

    # The CLI's ssh2 library rejects plain PEM; it needs OPENSSH format.
    cp "$tmpdir/dec.pem" "$tmpdir/openssh"
    ssh-keygen -p -N '' -f "$tmpdir/openssh" -q >/dev/null 2>&1 \
        || fail "Could not convert key to OpenSSH format."
    head -1 "$tmpdir/openssh" | grep -q 'OPENSSH PRIVATE KEY' \
        || fail "Key conversion produced an unexpected format."
    install -m 600 "$tmpdir/openssh" "$USE_KEY"
    log "SSH key ready: $USE_KEY"
fi

# ------------------------------------------------------------ verify link
log "Verifying connection to the TV"
ares-install -l -d "$DEVICE" >/dev/null 2>&1 \
    || fail "Cannot reach the TV. Check IP, Wi-Fi, and that Dev Mode is ON."

# --------------------------------------------------- remove old YouTube app
# This removes whichever app owns the ID: the leftover ad-free build OR the
# official YouTube app (the modded build requires the official one to be gone).
log "Removing any existing app with ID '$APP_ID'"
ares-install -r "$APP_ID" -d "$DEVICE" >/dev/null 2>&1 \
    || echo "   (nothing to remove, or removal failed - continuing)"

# --------------------------------------------------------------- install IPK
log "Installing $IPK"
ares-install "$IPK" -d "$DEVICE"

if [[ "${LAUNCH:-1}" == "1" ]]; then
    log "Launching $APP_ID"
    ares-launch -d "$DEVICE" "$APP_ID" >/dev/null 2>&1 \
        || echo "   (launch failed - you can open YouTube from the TV menu)"
fi

cat <<EOF

Done. Ad-free YouTube is installed.

Reminder: open Developer Mode on the TV and press EXTEND now to reset the
1000-hour timer. Otherwise this app will be removed again when it expires.

Re-run later with:  $0 <new-passphrase>
(or just: SKIP_KEY=1 $0  if the key is still valid)
EOF
