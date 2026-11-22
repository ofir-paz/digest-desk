#!/usr/bin/env bash
# Builds the web reader (web/) into a static site for GitHub Pages, with the app's own reader page, fonts and
# chart code copied in, so the web and the app always render editions the same way.
#
#   tools/build-web.sh <out-dir> <origin>
#   tools/build-web.sh build/web https://ofir-paz.github.io
#
# <origin> is where the site is served from (scheme://host[:port], no path). It goes into the edition frame's
# security policy, which can't use 'self' because the frame runs in an opaque origin.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"

out="${1:?usage: tools/build-web.sh <out-dir> <origin>}"
origin="${2:?usage: tools/build-web.sh <out-dir> <origin>}"
origin="${origin%/}"
if [[ ! "$origin" =~ ^https?://[A-Za-z0-9.-]+(:[0-9]+)?$ ]]; then
  echo "origin must look like https://host or http://host:port, with no path: $origin" >&2
  exit 1
fi

src=core/reader/src/main/assets/reader
# It never deletes anything: the output folder must be new or empty.
if [[ -e "$out" && -n "$(ls -A "$out")" ]]; then
  echo "$out is not empty; give a new folder" >&2
  exit 1
fi
mkdir -p "$out/reader/fonts" "$out/licenses"

cp web/index.html web/app.css web/app.js web/frame.js web/icon.svg "$out/"
sed "s#__ORIGIN__#$origin#g" web/frame.html > "$out/frame.html"

cp "$src/charts.js" "$src/reader.js" "$src/desk.js" "$out/reader/"
# In the app, fonts are served from /fonts/; here they sit beside the stylesheet.
sed 's#url(/fonts/#url(fonts/#g' "$src/reader.css" > "$out/reader/reader.css"
cp "$src"/fonts/*.woff2 core/designsystem/src/main/res/font/*.ttf "$out/reader/fonts/"
cp licenses/fonts/* "$out/licenses/"

# Nothing may point at the site root: the site lives under /<repo>/.
if grep -n 'url(/' "$out/reader/reader.css" "$out/app.css"; then
  echo "an absolute url() is left in the CSS" >&2
  exit 1
fi
if grep -q '__ORIGIN__' "$out/frame.html"; then
  echo "frame.html still has the origin placeholder" >&2
  exit 1
fi

touch "$out/.nojekyll"
echo "Built the web reader in $out for $origin"
