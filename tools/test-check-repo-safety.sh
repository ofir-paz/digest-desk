#!/usr/bin/env bash
# Regression test for tools/check-repo-safety.sh. Builds a throwaway repo, stages bad and good files,
# and checks the exit code AND the reason. Fake secrets are assembled at run time so this file itself
# contains nothing that looks like one.
set -uo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
T="$(mktemp -d)"; trap 'rm -rf "$T"' EXIT
cd "$T" && git init -q -b main && git config user.email t@example.com && git config user.name t
printf '.safety-denylist\n' > .gitignore   # exactly like the real repo
FAKE_PW="Zk9-test-password-value-123"; echo "$FAKE_PW" > .safety-denylist
rep() { printf "$1%.0s" $(seq 1 "$2"); }
pass=0; fail=0
clean() { git reset -q 2>/dev/null; find . -mindepth 1 -maxdepth 1 ! -name .git ! -name .gitignore ! -name .safety-denylist -exec rm -rf {} +; mkdir -p tools; cp "$HERE/check-repo-safety.sh" tools/; }
t() { # label, expected exit, expected substring in output ("" = none)
  git add -A; out=$(./tools/check-repo-safety.sh --staged 2>&1); rc=$?
  if [ "$rc" = "$2" ] && { [ -z "$3" ] || grep -qF -- "$3" <<<"$out"; }; then pass=$((pass+1)); echo "ok    $1"
  else fail=$((fail+1)); echo "FAIL  $1 (exit $rc, wanted $2 / '$3')"; echo "$out" | head -4; fi
  clean
}
clean
echo "-- must be blocked"
echo x > desk-signing.p12;                                        t "keystore file" 1 "never-commit rule"
mkdir signing; echo x > signing/notes.txt;                        t "file under signing/" 1 "never-commit rule"
echo "token = ghp_$(rep a 36)" > a.txt;                           t "GitHub classic token" 1 "looks like a secret"
echo "K=github_pat_$(rep B 40)" > a.sh;                           t "GitHub fine-grained token" 1 "looks like a secret"
echo "key sk-ant-api03-$(rep c 30)" > a.md;                       t "Anthropic API key" 1 "looks like a secret"
printf -- '-----BEGIN PRIVATE KEY-----\nabc\n' > k.txt;           t "PEM private key" 1 "looks like a secret"  # safety:ignore (fake test value)
echo "api_key: \"$(rep x 8)0123456789ABCDEF\"" > c.yml;           t "generic api_key assignment" 1 "looks like a secret"
echo "contact someone.real@gmail.com" > r.md;                     t "personal email address" 1 "personal"  # safety:ignore (fake test value)
echo "pw is $FAKE_PW ok" > n.md;                                  t "string from .safety-denylist" 1 "safety-denylist"
mkdir -p seed-data-repo/editions/issue-9; echo '<div/>' > seed-data-repo/editions/issue-9/edition.html; t "real edition under seed-data-repo" 1 "never-commit rule"
mkdir -p app/src/main/assets; echo '{}' > app/src/main/assets/edition.json; t "edition.json outside synthetic/" 1 "never-commit rule"
mkdir -p reference/desk-export/saved; echo '{}' > reference/desk-export/saved/x.json; t "desk-export data" 1 "never-commit rule"
echo apk > app-debug.apk;                                         t "built apk" 1 "never-commit rule"
echo "pw" > .safety-denylist.bak; git add -f .safety-denylist; t "force-adding .safety-denylist" 1 "never-commit rule"
echo "$FAKE_PW" > .safety-denylist
echo "-- must pass"
mkdir signing; echo "how to sign" > signing/README.md;             t "signing/README.md" 0 ""
mkdir -p app/src/test/resources/synthetic/issue-1; echo '<div>fake</div>' > app/src/test/resources/synthetic/issue-1/edition.html; t "synthetic fixture" 0 ""
echo "Co-Authored-By: Claude <noreply@anthropic.com>; git@github.com:x/y.git" > ok.md; t "allow-listed emails" 0 ""
echo "someone@example.com" > ok2.md;                              t "example.com email" 0 ""
echo "token = \"ghp_$(rep a 36)\"  # safety:ignore" > ok3.md;     t "explicit safety:ignore marker" 0 ""
echo "The Zotero-API-Key header is sent" > ok4.md;                t "docs naming an API-key header" 0 ""
printf '\x00\x01ghp_%s' "$(rep a 36)" > bin.dat;                  t "binary file is skipped" 0 ""
echo; echo "$pass passed, $fail failed"
[ "$fail" = 0 ]
