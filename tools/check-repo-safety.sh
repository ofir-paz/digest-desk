#!/usr/bin/env bash
# Blocks secrets and personal data before they reach git. Run automatically by the pre-commit and
# pre-push hooks (see tools/install-hooks.sh). This repository is meant to become public, so the rule
# is simple: nothing personal and nothing secret, ever.
#
# Usage:
#   tools/check-repo-safety.sh [--staged]    files staged for the next commit (default)
#   tools/check-repo-safety.sh --tracked     every file git currently tracks
#   tools/check-repo-safety.sh --history     every file and every added line in all history
#   tools/check-repo-safety.sh --public-review
#                                            softer details to look at before making the repo public
#
# To allow one deliberate exception on a line, put "safety:ignore" on that line.
# Extra literal strings to block (for example a password) go in .safety-denylist, one per line.
# That file is git-ignored on purpose, so the strings never reach the repo.

set -euo pipefail
cd "$(git rev-parse --show-toplevel)"

mode="${1:---staged}"
failures=0
block() { echo "BLOCKED: $*" >&2; failures=$((failures + 1)); }

# ---- Path rules ------------------------------------------------------------------------------
# Paths that must never be committed (extended regex, matched against the repo-relative path).
PATH_DENY=(
  '(^|/)signing/.+'
  '\.(p12|pfx|jks|keystore|pass|pem|key|der)$'
  '(^|/)local\.properties$'
  '(^|/)secrets?\.(properties|json|ya?ml|env)$'
  '(^|/)\.env(\..*)?$'
  '^seed-data-repo/(editions|user|status|feedback)/'
  '^reference/desk-export/'
  '^reference/web-desk/screenshots/'
  '(^|/)(edition|issue-[0-9]+|spotlight-[0-9]+)\.(html|json)$'
  '\.(apk|aab)$'
  '(^|/)\.safety-denylist$'
)
# Exceptions to the rules above: the signing README, and fixtures that are clearly synthetic.
path_allowed() {
  case "$1" in
    signing/README.md) return 0 ;;
    */synthetic/*) return 0 ;;
  esac
  return 1
}

check_path() {
  local p="$1" re
  path_allowed "$p" && return 0
  for re in "${PATH_DENY[@]}"; do
    if [[ "$p" =~ $re ]]; then
      block "$p  (path matches a never-commit rule: $re)"
      return 0
    fi
  done
}

# ---- Content rules ---------------------------------------------------------------------------
CONTENT_DENY=(
  'gh[pousr]_[A-Za-z0-9]{36,}'
  'github_pat_[A-Za-z0-9_]{22,}'
  'sk-ant-[A-Za-z0-9_-]{20,}'
  'AKIA[0-9A-Z]{16}'
  'AIza[0-9A-Za-z_-]{35}'
  'xox[baprs]-[A-Za-z0-9-]{10,}'
  '-----BEGIN ([A-Z]+ )?PRIVATE KEY-----'
  '(api[_-]?key|secret|token|passw(or)?d)[\"'"'"' ]*[:=][\"'"'"' ]*[A-Za-z0-9/+_=-]{20,}'
  '[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)*\.[A-Za-z]{2,}'
)
# Email addresses that are fine to have around (the last is the OpenDyslexic author's public address in its font license).
EMAIL_OK='(noreply@anthropic\.com|noreply@github\.com|@users\.noreply\.github\.com|@example\.(com|org|net)|git@github\.com|support@abbiecod\.es)'

# Reads text on stdin, prints offending lines (without the matched secret) to stderr, returns 1 if any.
scan_stream() {
  local label="$1" hits=0 re line
  local text
  text="$(cat)"
  [ -z "$text" ] && return 0
  for re in "${CONTENT_DENY[@]}"; do
    # -a: treat as text. Skip lines that carry the explicit ignore marker.
    while IFS= read -r line; do
      [[ "$line" == *safety:ignore* ]] && continue
      if [[ "$re" == *'@['* ]]; then
        # Email rule: only block if at least one address on the line isn't on the allow list.
        echo "$line" | grep -aoE -e "$re" | grep -avE -e "$EMAIL_OK" >/dev/null || continue
      fi
      block "$label  (looks like a secret or personal address; rule: ${re:0:48}…)"
      hits=1
    done < <(printf '%s\n' "$text" | grep -aE -e "$re" || true)
  done
  if [ -f .safety-denylist ]; then
    if printf '%s\n' "$text" | grep -aFq -f <(grep -v '^[[:space:]]*$' .safety-denylist); then
      block "$label  (contains a string from .safety-denylist)"
      hits=1
    fi
  fi
  return $hits
}

# A file with a NUL byte in its first 8 KB is binary (fonts, images, keystores): skip its contents.
# "|| true" because head closing the pipe early makes git show exit non-zero under pipefail.
is_text() {
  local nuls
  nuls=$(git show "$1" 2>/dev/null | head -c 8000 | LC_ALL=C tr -cd '\000' | wc -c) || true
  [ "${nuls:-0}" -eq 0 ]
}

# Note: scan_stream must run in this shell, not in a pipeline, or its failure count would be lost.
scan_blob() { # $1 = git object spec like :path or HEAD:path, $2 = label
  is_text "$1" || return 0
  scan_stream "$2" < <(git show "$1") || true
}

# ---- Modes -----------------------------------------------------------------------------------
case "$mode" in
  --staged)
    while IFS= read -r f; do
      [ -z "$f" ] && continue
      check_path "$f"
      scan_blob ":$f" "$f"
    done < <(git diff --cached --name-only --diff-filter=ACMR)
    ;;
  --tracked)
    while IFS= read -r f; do
      check_path "$f"
      scan_blob ":$f" "$f"
    done < <(git ls-files)
    ;;
  --history)
    while IFS= read -r f; do
      [ -z "$f" ] && continue
      check_path "$f"
    done < <(git log --all --pretty=format: --name-only | sort -u)
    # Added lines in every commit. Commit-level labels only, so the output never repeats a secret.
    scan_stream "somewhere in history (run: git log -p --all -S<string>)" \
      < <(git log --all -p --no-color --pretty=format:'commit %h' | grep -aE '^(\+[^+]|commit )') || true
    ;;
  --public-review)
    echo "Details to review before making this repository public (not secrets, but personal or internal)."
    echo "The package name com.ofirpaz.* is expected and is not listed."
    review=0
    hits="$(git grep -cIE 'trig_[A-Za-z0-9]{12,}|claude\.ai/artifact/[A-Za-z0-9]{10,}|Ofir|ofir-paz|Ophir|friends?' -- . ':!tools' ':!licenses' || true)"
    if [ -n "$hits" ]; then
      review=1
      echo "$hits" | awk -F: '{printf "  %3d match(es)  %s\n", $NF, substr($0, 1, length($0)-length($NF)-1)}'
      echo "  Internal IDs (task id / artifact url):"
      git grep -nIoE 'trig_[A-Za-z0-9]{12,}|claude\.ai/artifact/[A-Za-z0-9]{10,}' -- . ':!tools' | sed 's/^/    /' | cut -c1-120 || true
    fi
    git log --all --format='%an <%ae>' | sort -u | sed 's/^/  commit author: /'
    if [ "$review" = 1 ]; then
      echo "Review each file: remove it, generalise it, or decide it is fine to be public." >&2
      exit 3
    fi
    exit 0
    ;;
  *)
    echo "Unknown mode: $mode" >&2
    exit 2
    ;;
esac

if [ "$failures" -gt 0 ]; then
  echo >&2
  echo "Safety check failed: $failures problem(s). Nothing was committed or pushed." >&2
  echo "Unstage or remove the files above. If one is a deliberate exception, see the header of tools/check-repo-safety.sh." >&2
  exit 1
fi
echo "Safety check passed ($mode)."
