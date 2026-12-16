#!/data/data/com.termux/files/usr/bin/bash
export PATH="$HOME/.local/bin:$HOME/bin:/data/data/com.termux/files/usr/bin:$PATH"
pkill -f "neon_runner.py" 2>/dev/null || true
pkill -f "agy -p" 2>/dev/null || true
vscreen done >/dev/null 2>&1 || true
vscreen release >/dev/null 2>&1 || true
termux-wake-unlock >/dev/null 2>&1 || true
