#!/bin/sh
# Install or update the GNOME Shell extension for the current user.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
uuid=resolution-tracker@klmguy.github.io
target="${XDG_DATA_HOME:-$HOME/.local/share}/gnome-shell/extensions/$uuid"
mkdir -p "$target/schemas"
cd "$here"
cp metadata.json extension.js prefs.js model.js stylesheet.css "$target/"
cp schemas/*.gschema.xml "$target/schemas/"
glib-compile-schemas --strict "$target/schemas"
echo "Installed. Log out and back in, then run:"
echo "  gnome-extensions enable $uuid"
