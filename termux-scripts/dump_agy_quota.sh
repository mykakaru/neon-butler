#!/data/data/com.termux/files/usr/bin/bash
export HOME="/data/data/com.termux/files/home"
export PREFIX="/data/data/com.termux/files/usr"
export TMPDIR="/data/data/com.termux/files/usr/tmp"
export TERMUX_VERSION="${TERMUX_VERSION:-0.118.1}"
export PATH="$HOME/.local/bin:$HOME/bin:$PREFIX/bin:$PATH"
mkdir -p /sdcard/Download/NeonReports
TMP="/sdcard/Download/NeonReports/.agy_quota.tmp.json"
OUT="/sdcard/Download/NeonReports/.agy_quota.json"
ERR="/sdcard/Download/NeonReports/.agy_quota.err"
if agy usage --json > "$TMP" 2>"$ERR" && [ -s "$TMP" ]; then
    mv -f "$TMP" "$OUT"
    rm -f "$ERR"
else
    rm -f "$TMP"
fi
