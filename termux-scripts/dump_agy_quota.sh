#!/data/data/com.termux/files/usr/bin/bash
export HOME="/data/data/com.termux/files/home"
export PREFIX="/data/data/com.termux/files/usr"
export TMPDIR="/data/data/com.termux/files/usr/tmp"
export TERMUX_VERSION="${TERMUX_VERSION:-0.118.1}"
export PATH="$HOME/.local/bin:$HOME/bin:$PREFIX/bin:$PATH"
mkdir -p /sdcard/Download/NeonReports
cd "$HOME/neon-agent" || exit 1
umask 077
exec 9>.quota.lock
flock -n 9 || exit 0
tmp=$(mktemp .quota.XXXXXXXX) || exit 1
trap 'rm -f "$tmp"' EXIT
timeout -k 1 12 agy usage --json > "$tmp" 2>/dev/null || exit 1
python - "$tmp" <<'PY'
import json, pathlib, sys, time, os
data=json.loads(pathlib.Path(sys.argv[1]).read_text())["command"]["data"]
out=pathlib.Path('/sdcard/Download/NeonReports/.agy_quota.json')
tmp=out.with_suffix(f'.{os.getpid()}.tmp')
tmp.write_text(json.dumps(dict(collectedAt=int(time.time()*1000),command=dict(data=dict(groups=data['groups'])))))
tmp.replace(out)
PY
