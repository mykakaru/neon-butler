#!/data/data/com.termux/files/usr/bin/bash
export HOME="/data/data/com.termux/files/home"
export PREFIX="/data/data/com.termux/files/usr"
export TERMUX_VERSION="${TERMUX_VERSION:-0.118.1}"
export PATH="$HOME/.local/bin:$HOME/bin:$PREFIX/bin:$PATH"
cd "$HOME/neon-agent" || exit 1
exec python ./neon_runner.py --stop
