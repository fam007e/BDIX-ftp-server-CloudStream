#!/usr/bin/env bash
# Copies the extension-facing API from Animetail into src/main/kotlin (vendored, do not hand-edit).
# To update: change ANIMETAIL_REF, run this, commit the diff, let CI build it.
set -euo pipefail
ANIMETAIL_REF="${1:-96f4617786e9b703c462767081fb6248ee2ed913}"
here="$(cd "$(dirname "$0")" && pwd)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

git -C "$tmp" init -q
git -C "$tmp" fetch -q --depth 1 https://github.com/Animetailapp/Animetail "$ANIMETAIL_REF"
git -C "$tmp" checkout -q FETCH_HEAD

out="$here/src/main/kotlin"
rm -rf "$out"
api="$tmp/source-api/src/main/kotlin/eu/kanade/tachiyomi"
net="$tmp/core/common/src/main/java/eu/kanade/tachiyomi/network"
core="$tmp/core/common/src/main"

copy() { mkdir -p "$out/$(dirname "$2")"; cp -r "$1" "$out/$2"; }

copy "$api/animesource" eu/kanade/tachiyomi/animesource
copy "$api/util" eu/kanade/tachiyomi/util
copy "$api/torrentutils/model" eu/kanade/tachiyomi/torrentutils/model
for f in Requests OkHttpExtensions HttpException ProgressListener ProgressResponseBody AndroidCookieJar \
    interceptor/RateLimitInterceptor interceptor/SpecificHostRateLimitInterceptor \
    interceptor/UncaughtExceptionInterceptor interceptor/UserAgentInterceptor; do
    copy "$net/$f.kt" "eu/kanade/tachiyomi/network/$f.kt"
done
copy "$core/kotlin/mihon/core/common/extensions/JsonObject.kt" mihon/core/common/extensions/JsonObject.kt
copy "$core/java/tachiyomi/core/common/util/system/LogcatExtensions.kt" tachiyomi/core/common/util/system/LogcatExtensions.kt
copy "$core/java/tachiyomi/core/common/util/lang/RxCoroutineBridge.kt" tachiyomi/core/common/util/lang/RxCoroutineBridge.kt

# Compose is only used for one optimisation hint.
grep -rl 'androidx.compose.runtime.Stable' "$out" | xargs sed -i '/androidx\.compose\.runtime\.Stable/d;/^ *@Stable$/d'
cp "$tmp/LICENSE" "$here/LICENSE.Animetail"
echo "$ANIMETAIL_REF" > "$here/UPSTREAM"
