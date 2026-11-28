#!/usr/bin/env bash
# On-demand local launcher for TinyTeam on SimplyFit.
# Examples:
#   ./scripts/tinyteam.sh status
#   ./scripts/tinyteam.sh dispatch --launch
#   ./scripts/tinyteam.sh run triager
#   ./scripts/tinyteam.sh run triager --issue 11
#   ./scripts/tinyteam.sh run all

set -euo pipefail

PLUGIN_CLI="${HOME}/.gemini/config/plugins/tinyteam/scripts/tinyteam_cli.py"
if [[ ! -f "$PLUGIN_CLI" ]]; then
  echo "TinyTeam plugin CLI not found at $PLUGIN_CLI" >&2
  echo "Install with: git clone https://github.com/ravisvi/tinyteam.git ~/.gemini/config/plugins/tinyteam" >&2
  exit 1
fi

exec python3 "$PLUGIN_CLI" "$@" --repo-root "$(cd "$(dirname "$0")/.." && pwd)"
