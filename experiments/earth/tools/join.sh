#!/usr/bin/env bash
# Merge region work from other branches, keeping only its sources: join.sh COMMIT...
# Generated tables and the jars made from them keep this branch's version; run rebuild.sh afterwards. Stops at the first real conflict:
# resolve it, git add, git commit, and run again with the commits that are left.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
# Of the jars only those that rebuild.sh makes: the others (animals, guide, ...) come from other threads, finished.
made=(':(glob)**/elysium_atlas.jar' ':(glob)**/elysium_flora.jar' ':(glob)**/elysium_grass.jar' minecraft/elysium-atlas/src/main/resources/data/elysium ':(glob)minecraft/elysium-atlas/src/main/resources/elysium_atlas/*.json'
  minecraft/elysium-atlas/src/main/resources/resourcepacks/regional_leaves minecraft/elysium-grass/src/main/resources/regions.json experiments/earth/data/regions.json
  minecraft/elysium-flora/tools/tree_models.json minecraft/elysium-flora/src/main/resources/data/elysium_flora/structure/tree)
flora=minecraft/elysium-flora/src/main/resources  # some of it is written by hand: only what conflicts is dropped
[ -z "$(git status --porcelain -uno)" ] || { echo "commit your changes first"; exit 1; }
for c in "$@"; do
  git merge-base --is-ancestor "$c" HEAD && { echo "$c: already in"; continue; }
  git merge --no-ff --no-commit "$c" >/dev/null 2>&1 || true
  [ -f "$(git rev-parse --git-path MERGE_HEAD)" ] || { echo "$c: git could not start the merge"; exit 1; }
  # Back to ours, and without the generated files that only theirs has.
  # (A jar changed on both sides keeps our bytes and so shows no difference, only a conflict.)
  { git diff --name-only -z HEAD -- "${made[@]}"; git diff --name-only -z --diff-filter=U -- "${made[@]}"; } | sort -zu | while IFS= read -r -d '' f; do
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
