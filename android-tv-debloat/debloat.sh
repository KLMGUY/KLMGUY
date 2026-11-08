#!/usr/bin/env bash
# Android TV box debloater (no root). Usage:
#   ./debloat.sh <box-ip>            remove apps listed in bloat-list.txt
#   ./debloat.sh <box-ip> restore    put back everything this script removed
set -euo pipefail
cd "$(dirname "$0")"

IP="${1:-}"; MODE="${2:-debloat}"
[ -z "$IP" ] && { echo "Usage: $0 <box-ip> [restore]"; exit 1; }
command -v adb >/dev/null || { echo "adb not found. Install Android Platform Tools first."; exit 1; }

adb connect "$IP:5555" >/dev/null
echo "Connecting to $IP ... accept the 'Allow USB debugging' prompt on the TV if shown."
adb -s "$IP:5555" wait-for-device
A="adb -s $IP:5555 shell"

if [ "$MODE" = "restore" ]; then
  [ -f removed.txt ] || { echo "Nothing to restore (removed.txt missing)."; exit 0; }
  while read -r p; do
    [ -z "$p" ] && continue
    echo "Restoring $p"; $A cmd package install-existing "$p" || true
  done < removed.txt
  echo "Done. Reboot the box: adb -s $IP:5555 reboot"; exit 0
fi

# Backup the full package list first
$A pm list packages | sed 's/^package://' | tr -d '\r' | sort > "packages-backup-$(date +%Y%m%d-%H%M%S).txt"
installed=$($A pm list packages | sed 's/^package://' | tr -d '\r')

targets=()
while read -r line; do
  p="${line%%#*}"; p="$(echo "$p" | xargs)"
  [ -z "$p" ] && continue
  grep -qx "$p" <<< "$installed" && targets+=("$p")
done < bloat-list.txt

[ ${#targets[@]} -eq 0 ] && { echo "No listed bloat found on this box."; exit 0; }
echo; echo "Found ${#targets[@]} removable packages:"; printf '  %s\n' "${targets[@]}"
read -rp $'\nRemove these? [y/N] ' ok
[[ "$ok" =~ ^[Yy]$ ]] || { echo "Cancelled."; exit 0; }

for p in "${targets[@]}"; do
  out=$($A pm uninstall -k --user 0 "$p" 2>&1 | tr -d '\r')
  if [[ "$out" == Success* ]]; then echo "Removed  $p"; echo "$p" >> removed.txt
  else echo "Skipped  $p ($out)"; fi
done
echo; echo "Done. Reboot the box: adb -s $IP:5555 reboot"
echo "Undo anytime with: $0 $IP restore"
