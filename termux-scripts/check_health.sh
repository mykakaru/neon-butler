#!/data/data/com.termux/files/usr/bin/bash
export HOME="/data/data/com.termux/files/home"
export PREFIX="/data/data/com.termux/files/usr"
export TERMUX_VERSION="${TERMUX_VERSION:-0.118.1}"
export PATH="$HOME/.local/bin:$HOME/bin:$PREFIX/bin:$PATH"
cd "$HOME/neon-agent" || exit 1
OK=false
timeout 8 agy login --status >/dev/null 2>&1 && OK=true
GPT=false
python -c 'import json,pathlib;t=json.loads((pathlib.Path.home()/".codex/auth.json").read_text())["tokens"];assert t.get("access_token") and t.get("account_id")' 2>/dev/null && GPT=true
VS=false
timeout 6 vscreen --check >/dev/null 2>&1 && VS=true
dir=/sdcard/Download/NeonReports
printf '{"agyOk":%s,"gptOk":%s,"vscreenOk":%s,"checkedAt":%s000}\n' "$OK" "$GPT" "$VS" "$(date +%s)" | tee "$dir/.health.$$" && mv "$dir/.health.$$" "$dir/.health.json"
