#!/bin/sh
# Install or update the sync server as a systemd user service.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
lib="$HOME/.local/lib/resolution-tracker"
units="${XDG_CONFIG_HOME:-$HOME/.config}/systemd/user"
mkdir -p "$lib" "$units"
cp "$here/server.py" "$lib/server.py"
cat > "$units/resolution-tracker.service" <<UNIT
[Unit]
Description=Resolution tracker sync server

[Service]
ExecStart=/usr/bin/env python3 %h/.local/lib/resolution-tracker/server.py
Restart=on-failure
RestartSec=5

[Install]
WantedBy=default.target
UNIT
systemctl --user daemon-reload
systemctl --user enable resolution-tracker.service
systemctl --user restart resolution-tracker.service
echo "Server is running on port 8787."
echo "Token: $(python3 "$lib/server.py" --show-token)"
echo "Addresses of this machine: $(hostname -I 2>/dev/null || true)"
echo "To keep it running while you are logged out: loginctl enable-linger"
