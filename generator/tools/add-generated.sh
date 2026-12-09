#!/usr/bin/env bash
# Generate, verify, add, and publish knight-long-thermo puzzles.
#
# Usage:
#   /workspace/sudoku-catalog/tools/add-generated.sh N [--no-publish] [--seed N] [--date YYYYMMDD]
#
# Makes extra candidates with the knight-long-thermo recipe, keeps N that are:
#   - source generated, grade "easy" (not "very easy")
#   - at least 4 thermometers, each of length 6-9
#   - at least 6 givens
#   - not a duplicate title, id, solution, given set, or thermometer set of the
#     live catalog or of another kept candidate
# Then runs check-unique.sh, promotes only the kept ids into the site, and
# publishes without --delete unless --no-publish is passed.
#
# Each run writes a fresh staging folder:
#   /workspace/sudoku-puzzles/generated/YYYYMMDD-knight-long-thermo-HHMMSS
set -euo pipefail

N=""
PUBLISH=1
SEED=""
DATE="$(date +%Y%m%d)"
while [[ $# -gt 0 ]]; do
  case "$1" in
    --no-publish) PUBLISH=0; shift ;;
    --seed) SEED="$2"; shift 2 ;;
    --date) DATE="$2"; shift 2 ;;
    -h|--help) sed -n '2,18p' "$0"; exit 0 ;;
    *)
      if [[ -z $N && $1 =~ ^[0-9]+$ ]]; then N="$1"; shift
      else echo "unknown argument: $1" >&2; exit 2
      fi
      ;;
  esac
done
if [[ -z $N ]]; then
  echo "usage: $0 N [--no-publish] [--seed N] [--date YYYYMMDD]" >&2
  exit 2
fi

REPO=/workspace/variant-sudoku
SITE=/workspace/sudoku-catalog/site
STAGING="/workspace/sudoku-puzzles/generated/${DATE}-knight-long-thermo-$(date +%H%M%S)"
mkdir -p "$STAGING"

# Extra candidates so grade and duplicate filtering can drop some.
WANT=$(( N * 3 ))
if (( WANT < N + 6 )); then WANT=$(( N + 6 )); fi

source /workspace/android-env.sh

generate_batch() {
  local count="$1"
  local args=(--out "$STAGING" --count "$count" --recipe knight-long-thermo --date "$DATE" --avoid "$SITE/index.json" --attempts 80)
  if [[ -n $SEED ]]; then args+=(--seed "$SEED"); fi
  (cd "$REPO" && ./gradlew -q :generator:generate --args="${args[*]}")
}

filter_kept() {
  python3 - "$STAGING" "$SITE" "$N" << 'PY'
import json, sys
from pathlib import Path

staging, site, need = Path(sys.argv[1]), Path(sys.argv[2]), int(sys.argv[3])

def thermos(d):
    for c in d.get("constraints") or []:
        if c.get("type") == "thermometer":
            return c.get("lines") or []
    return []

def clue_key(d):
    return tuple(sorted(tuple(line) for line in thermos(d)))

def given_key(d):
    givens = d.get("givens") or {}
    if isinstance(givens, dict):
        return tuple(sorted(givens.items()))
    return tuple(givens)

site_index = json.loads((site / "index.json").read_text())
titles = {row["title"].lower() for row in site_index["puzzles"]}
ids = {row["id"] for row in site_index["puzzles"]}
sols, clues, given_sets = set(), set(), set()
for p in (site / "puzzles").glob("*.json"):
    d = json.loads(p.read_text())
    sols.add(tuple(d.get("solution") or []))
    key = clue_key(d)
    if key:
        clues.add(key)
    gk = given_key(d)
    if gk:
        given_sets.add(gk)

staged = json.loads((staging / "index.json").read_text())
kept = []
for row in staged["puzzles"]:
    if len(kept) >= need:
        break
    pid = row["id"]
    body = json.loads((staging / "puzzles" / f"{pid}.json").read_text())
    grade = (body.get("generator") or {}).get("grade")
    lines = thermos(body)
    lens = [len(line) for line in lines]
    givens = len(body.get("givens") or {})
    sol = tuple(body.get("solution") or [])
    key = clue_key(body)
    gk = given_key(body)
    reasons = []
    if body.get("source") != "generated" or row.get("source") != "generated":
        reasons.append("not generated")
    if grade != "easy":
        reasons.append(f"grade {grade}")
    if len(lines) < 4:
        reasons.append(f"{len(lines)} thermos")
    if not lens or min(lens) < 6 or max(lens) > 9:
        reasons.append(f"lengths {lens}")
    if givens < 6:
        reasons.append(f"givens {givens}")
    if row["title"].lower() in titles:
        reasons.append("title clash")
    if pid in ids:
        reasons.append("id clash")
    if sol in sols:
        reasons.append("duplicate solution")
    if key and key in clues:
        reasons.append("duplicate thermometer set")
    if gk and gk in given_sets:
        reasons.append("duplicate givens")
    if reasons:
        print(f"skip {pid} {row['title']}: {', '.join(reasons)}")
        continue
    kept.append(pid)
    titles.add(row["title"].lower())
    ids.add(pid)
    sols.add(sol)
    if key:
        clues.add(key)
    if gk:
        given_sets.add(gk)
    print(f"keep {pid} {row['title']} givens={givens} thermos={len(lines)} lengths={sorted(lens, reverse=True)} grade={grade}")

(staging / "keep.txt").write_text("\n".join(kept) + ("\n" if kept else ""))
if len(kept) < need:
    print(f"only {len(kept)} of {need} candidates passed the filters", file=sys.stderr)
    sys.exit(4)
PY
}

generate_batch "$WANT" || true

set +e
filter_kept
status=$?
set -e
round=1
while [[ $status -eq 4 && $round -le 3 ]]; do
  echo "Not enough kept candidates; generating $WANT more (retry $round)." >&2
  # Nudge the seed so a retry does not reprint the same candidates.
  if [[ -n $SEED ]]; then SEED=$(( SEED + 1000 )); else SEED=$(( RANDOM * 1000 + round )); fi
  generate_batch "$WANT" || true
  set +e
  filter_kept
  status=$?
  set -e
  round=$(( round + 1 ))
done
if [[ $status -ne 0 ]]; then
  echo "Could not keep $N knight-long-thermo puzzles. Staging: $STAGING" >&2
  exit "$status"
fi

mapfile -t KEEP < "$STAGING/keep.txt"
files=()
for id in "${KEEP[@]}"; do
  files+=("$STAGING/puzzles/${id}.json")
done
/workspace/sudoku-catalog/check-unique.sh "${files[@]}"

python3 "$REPO/generator/promote.py" "$STAGING" "$SITE" --only "${KEEP[@]}"

if [[ $PUBLISH -eq 1 ]]; then
  /workspace/sudoku-catalog/publish.sh
fi

echo "staging: $STAGING"
echo "kept:"
printf '  %s\n' "${KEEP[@]}"
