#!/usr/bin/env bash
# Usage: tools/office-record/record.sh <web-repo (andpar-ref, read-only)> <out-dir> [lib ...]
# Records every call the web's own tests/office-<lib>.test.mjs make into lib/office-<lib>.ts as (fn, args, result) vectors
# (default libs: walk view) and writes <out-dir>/web-vectors-<lib>.jsonl.gz holding only that lib's own functions (fn prefix "<lib>."),
# ready to copy to core/reducer/src/test/resources/office/. Needs node >= 24 (type stripping); the web repo is never written.
set -euo pipefail
WEB=$(readlink -f "$1"); OUT=$(readlink -f "$2"); shift 2
LIBS=("$@"); [ ${#LIBS[@]} -gt 0 ] || LIBS=(walk view)
HERE=$(dirname "$(readlink -f "$0")")
mkdir -p "$OUT"
for lib in "${LIBS[@]}"; do
  raw="$OUT/raw-$lib.jsonl"; : > "$raw"
  (cd "$WEB" && OFFICE_REC_OUT="$raw" node --import "$HERE/register.mjs" "tests/office-$lib.test.mjs" >/dev/null)
  grep "^{\"fn\":\"$lib\." "$raw" | gzip -9n > "$OUT/web-vectors-$lib.jsonl.gz"
  echo "$lib: $(grep -c "^{\"fn\":\"$lib\." "$raw") vectors, $(stat -c %s "$OUT/web-vectors-$lib.jsonl.gz") bytes gz"
  rm -f "$raw"
done
node "$HERE/gen-durations.mjs" "$WEB" | gzip -9n > "$OUT/web-vectors-format.jsonl.gz"; echo "format: written"
