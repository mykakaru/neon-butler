#!/data/data/com.termux/files/usr/bin/bash
set -e
WORKDIR="$HOME/neon-agent"
SHARED="/sdcard/Download/NeonReports/config/AGENTS.md"
mkdir -p "$WORKDIR" "/sdcard/Download/NeonReports/config"
if [ "$1" = "push" ] && [ -f "$SHARED" ]; then
    cp -f "$SHARED" "$WORKDIR/AGENTS.md"
    cp -f "$SHARED" "$WORKDIR/GEMINI.md"
else
    [ -f "$WORKDIR/AGENTS.md" ] && cp -f "$WORKDIR/AGENTS.md" "$SHARED"
fi
