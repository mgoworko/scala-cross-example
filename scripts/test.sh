#!/usr/bin/env bash
# Builds and starts one variant of the application, and compares its answers with check-expected.txt.
# Usage: test.sh jvm|native|node|chrome. It needs an empty database, see README.md. It is what CI runs.
set -euo pipefail
cd "$(dirname "$0")/.."
url=http://127.0.0.1:${PORT:-38080} # Chrome always uses 38080
directory=$(mktemp -d)
trap 'rm -rf "$directory"' EXIT

case $1 in
  jvm)
    sbt -batch appJVM/compile "export appJVM/Runtime/fullClasspath" | tee "$directory/sbt.log"
    # Not simply the last line: in CI sbt ends its output with an escape sequence
    server=(java -cp "$(grep '^/.*\.jar' "$directory/sbt.log" | tail -1)" io.github.mgoworko.example.Main) ;;
  native)
    sbt -batch appNative/nativeLink
    server=(app/native/target/scala-3.3.7/scala-cross-example) ;;
  node)
    sbt -batch node/fastLinkJS
    server=("${NODE:-node}" node/dist/js/main.js) ;;
  chrome)
    sbt -batch browser/fastLinkJS
    server=(scripts/run-chrome.py) ;;
  *) echo "unknown variant: $1" >&2; exit 2 ;;
esac

if curl -s -o /dev/null "$url"; then echo "something else is running on $url" >&2; exit 1; fi
"${server[@]}" > "$directory/server.log" 2>&1 &
pid=$!
trap 'kill $pid 2>/dev/null || true; wait $pid 2>/dev/null || true; rm -rf "$directory"' EXIT

for _ in $(seq 120); do
  curl -sf -m 5 -o /dev/null "$url/health" && break
  kill -0 $pid 2>/dev/null || break
  sleep 0.5
done
result=0
scripts/check.py "$url" > "$directory/answers.txt" || result=1
echo "--- log of the server: migrations, requests, responses and SQL"
cat "$directory/server.log"
echo "--- answers"
cat "$directory/answers.txt"
echo "--- result"
diff scripts/check-expected.txt "$directory/answers.txt" || result=1
if [[ $result == 0 ]]; then echo "$1: all answers as expected"; else echo "$1: failed" >&2; fi
exit $result
