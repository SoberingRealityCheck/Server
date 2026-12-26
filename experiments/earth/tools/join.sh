#!/usr/bin/env bash
# Merge region work from other branches, keeping only its sources: join.sh COMMIT...
# Generated tables and jars keep this branch's version; run rebuild.sh afterwards. Stops at the first real conflict:
# resolve it, git add, git commit, and run again with the commits that are left.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
made=(':(glob)**/*.jar' minecraft/elysium-atlas/src/main/resources/data/elysium ':(glob)minecraft/elysium-atlas/src/main/resources/elysium_atlas/*.json'
  minecraft/elysium-atlas/src/main/resources/resourcepacks/regional_leaves minecraft/elysium-grass/src/main/resources/regions.json experiments/earth/data/regions.json)
flora=minecraft/elysium-flora/src/main/resources  # some of it is written by hand: only what conflicts is dropped
[ -z "$(git status --porcelain -uno)" ] || { echo "commit your changes first"; exit 1; }
for c in "$@"; do
  git merge-base --is-ancestor "$c" HEAD && { echo "$c: already in"; continue; }
  git merge --no-ff --no-commit "$c" >/dev/null 2>&1 || true
  [ -f "$(git rev-parse --git-path MERGE_HEAD)" ] || { echo "$c: git could not start the merge"; exit 1; }
  # Back to ours, and without the generated files that only theirs has.
  git diff --name-only -z HEAD -- "${made[@]}" | while IFS= read -r -d '' f; do
    if git cat-file -e "HEAD:$f" 2>/dev/null; then git checkout -q HEAD -- "$f"; else git rm -qf --ignore-unmatch -- "$f"; fi
  done
  git diff --name-only -z --diff-filter=U -- "$flora" | while IFS= read -r -d '' f; do
    if git cat-file -e "HEAD:$f" 2>/dev/null; then git checkout -q HEAD -- "$f"; else git rm -qf -- "$f"; fi
  done
  if left="$(git diff --name-only --diff-filter=U)" && [ -n "$left" ]; then echo "$c: resolve by hand:"; echo "$left"; exit 2; fi
  git commit -qm "Join $(git log -1 --format='%h %s' "$c")${TRAILER:+

$TRAILER}"
  echo "$c: joined, $(git diff --name-only HEAD~1 | wc -l | tr -d ' ') files"
done
