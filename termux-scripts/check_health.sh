#!/data/data/com.termux/files/usr/bin/bash
export HOME="/data/data/com.termux/files/home"
export PREFIX="/data/data/com.termux/files/usr"
export TERMUX_VERSION="${TERMUX_VERSION:-0.118.1}"
export PATH="$HOME/.local/bin:$HOME/bin:$PREFIX/bin:$PATH"
OK="false"
agy login --status >/dev/null 2>&1 && OK="true"
mkdir -p /sdcard/Download/NeonReports
printf '{"agyOk":%s,"vscreenOk":true,"checkedAt":%s000}
' "$OK" "$(date +%s)" > /sdcard/Download/NeonReports/.health.json
