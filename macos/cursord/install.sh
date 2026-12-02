#!/bin/sh
# Builds and installs cursord as a launchd agent for the current user.
# Run on the Mac that hosts Sunshine:  sh install.sh
set -e
cd "$(dirname "$0")"

echo "Building cursord"
swiftc -O cursord.swift -o /tmp/cursord-build

echo "Installing to /usr/local/bin (may ask for your password)"
sudo mkdir -p /usr/local/bin
sudo cp /tmp/cursord-build /usr/local/bin/cursord
sudo chmod 755 /usr/local/bin/cursord

PLIST_DEST="$HOME/Library/LaunchAgents/com.starwire.cursord.plist"
mkdir -p "$HOME/Library/LaunchAgents"
cp com.starwire.cursord.plist "$PLIST_DEST"

launchctl bootout "gui/$(id -u)/com.starwire.cursord" 2>/dev/null || true
launchctl bootstrap "gui/$(id -u)" "$PLIST_DEST"
echo "cursord installed and running. It idles until a streaming client registers."
