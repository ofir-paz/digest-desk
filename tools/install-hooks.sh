#!/usr/bin/env bash
# Run once after cloning: makes git run the safety check before every commit and push.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
git config core.hooksPath .githooks
chmod +x .githooks/* tools/check-repo-safety.sh
echo "Hooks installed. Commits and pushes now run tools/check-repo-safety.sh."
