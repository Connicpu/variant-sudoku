#!/usr/bin/env bash
# Build, verify, add, and publish designed puzzles (the generated puzzles the routine adds).
#
# Usage:
#   /workspace/sudoku-catalog/tools/add-designed.sh N [--no-publish] [--recipe A,B] [--seed S]
#       [--date YYYYMMDD | --release-date YYYY-MM-DD] [--site DIR] [--ref REF | --dir PATH] [--attempts A] [--cpus N]
#       [--tag TAG ...] [--tier breezy|moderate|tricky|chewy]
#
# Builds N designed puzzles on the job runner (the build is too slow for the box), rotating
# through the designed recipes (default: all; see --designed in the generator help), then on
# the box:
#   - checks each staged puzzle is source "generated", has a dsn- id and a non-empty matching title,
#     passed its design report, carries a build trace, and clashes with no id or title in the site
#   - gives each kept row the tag "designed", beside its rule and difficulty tags, if it lacks it
#   - audits the givens: every given equals the solution digit in its cell, and the givens are
#     exactly the ones in the puzzle's design report
#   - runs check-unique.sh on the staged files
#   - backs up SITE/index.json into SITE/../backups/
#   - promotes them with promote.py (source "generated" only) and publishes without --delete,
#     unless --no-publish is passed
# Exits 4 if fewer than N puzzles were built or passed the checks; nothing is promoted then.
#
# --site DIR promotes into another catalog tree (a scratch copy for testing); publishing is only
# allowed for the live site. --ref picks the commit the job runner builds (default main); --dir
# sends a working tree instead.
#
# --tier keeps only puzzles whose classified difficulty tier matches (breezy, moderate, tricky,
# or chewy); seeds in other tiers are logged as failed seeds and the search continues within
# --attempts. Without --tier every classified tier is kept.
#
# Each run writes a fresh staging folder:
#   /workspace/sudoku-puzzles/designed/YYYYMMDD-HHMMSS
set -euo pipefail

LIVE_SITE=/workspace/sudoku-catalog/site
N=""
PUBLISH=1
RECIPES=""
SEED=""
DATE="$(date +%Y%m%d)"
RELEASE_DATE=""
SITE="$LIVE_SITE"
REF=main
DIR=""
ATTEMPTS=15
CPUS=""
EXTRA_TAGS=""
TIER=""
while [[ $# -gt 0 ]]; do
  case "$1" in
    --no-publish) PUBLISH=0; shift ;;
    --recipe) RECIPES="$2"; shift 2 ;;
    --seed) SEED="$2"; shift 2 ;;
    --date) DATE="${2//-/}"; shift 2 ;;
    --release-date) RELEASE_DATE="$2"; DATE="${2//-/}"; shift 2 ;;
    --site) SITE="$2"; shift 2 ;;
    --ref) REF="$2"; shift 2 ;;
    --dir) DIR="$2"; shift 2 ;;
    --attempts) ATTEMPTS="$2"; shift 2 ;;
    --cpus) CPUS="$2"; shift 2 ;;
    --tier)
      TIER="$(printf '%s' "${2:-}" | tr '[:upper:]' '[:lower:]')"
      case "$TIER" in
        breezy|moderate|tricky|chewy) ;;
        *) echo "--tier must be one of breezy, moderate, tricky, chewy (got '${2:-}')" >&2; exit 2 ;;
      esac
      shift 2
      ;;
    --tag)
      if [[ -n $EXTRA_TAGS ]]; then EXTRA_TAGS="$EXTRA_TAGS,$2"; else EXTRA_TAGS="$2"; fi
      shift 2
      ;;
    -h|--help) sed -n '2,32p' "$0"; exit 0 ;;
    *)
      if [[ -z $N && $1 =~ ^[0-9]+$ && $1 -gt 0 ]]; then N="$1"; shift
      else echo "unknown argument: $1" >&2; exit 2
      fi
      ;;
  esac
done
if [[ -z $N ]]; then
  echo "usage: $0 N [--no-publish] [--recipe A,B] [--seed S] [--date YYYYMMDD | --release-date YYYY-MM-DD] [--site DIR] [--ref REF | --dir PATH] [--tag TAG ...] [--tier breezy|moderate|tricky|chewy]" >&2
  exit 2
fi
SITE="$(realpath -m "$SITE")"
if [[ $PUBLISH -eq 1 && $SITE != "$(realpath -m "$LIVE_SITE")" ]]; then
  echo "--site $SITE is not the live site; pass --no-publish to promote into it without publishing" >&2
  exit 2
fi
[[ -f $SITE/index.json && -d $SITE/puzzles ]] || { echo "not a catalog tree: $SITE" >&2; exit 2; }

JOB=/workspace/sudoku-jobs/bin/sudoku-job-client
REPO=/workspace/variant-sudoku
STAGING="/workspace/sudoku-puzzles/designed/${DATE}-$(date +%H%M%S)"
mkdir -p "$STAGING"

args=(--designed "$N" --out /out/staging --date "$DATE" --attempts "$ATTEMPTS" --avoid /catalog/index.json)
[[ -n $RECIPES ]] && args+=(--recipe "$RECIPES")
[[ -n $SEED ]] && args+=(--seed "$SEED")
[[ -n $TIER ]] && args+=(--tier "$TIER")
if [[ -n $DIR ]]; then source_args=(--dir "$DIR"); else source_args=("$REF"); fi
[[ -n $CPUS ]] && source_args+=(--cpus "$CPUS")

echo "building $N designed puzzles on the job runner..."
id="$("$JOB" run "${source_args[@]}" -- "${args[@]}" | grep -oE '^[0-9]{8}-[0-9]{6}-[A-Za-z0-9-]+' | head -1)"
[[ -n $id ]] || { echo "could not start the job" >&2; exit 3; }
echo "job $id"
set +e
"$JOB" wait "$id" >/dev/null
wait_rc=$?
set -e
# Don't trust the wait alone: confirm the job really succeeded before collecting anything.
job_state=""
for _try in 1 2 3 4 5 6; do
  job_state="$("$JOB" status "$id" 2>/dev/null | sed -n 's/^state: //p' | head -1)"
  [[ -n $job_state ]] && break
  sleep 10
done
if [[ $job_state != succeeded ]]; then
  echo "add-designed: FAILED, job $id is not succeeded (state: ${job_state:-unknown}, wait exit $wait_rc); nothing promoted. Staging: $STAGING" >&2
  echo "  see: $JOB logs $id" >&2
  exit 4
fi
"$JOB" collect "$id" "$STAGING/job" >/dev/null
BUILT="$STAGING/job/out/staging"
if [[ ! -f $BUILT/index.json ]]; then
  echo "add-designed: FAILED, the job built nothing (job $id); see: $JOB logs $id" >&2
  exit 4
fi
cp "$BUILT/summary.md" "$STAGING/summary.md" 2>/dev/null || true

set +e
python3 - "$BUILT" "$SITE" "$N" "$STAGING/keep.txt" "$EXTRA_TAGS" "$RELEASE_DATE" <<'PY'
import json, re, sys
from pathlib import Path

built, site, need, keep_path = Path(sys.argv[1]), Path(sys.argv[2]), int(sys.argv[3]), Path(sys.argv[4])
extra_tags = [t.strip() for t in (sys.argv[5] if len(sys.argv) > 5 else "").split(",") if t.strip()]
release_date = (sys.argv[6] if len(sys.argv) > 6 else "").strip()
site_index = json.loads((site / "index.json").read_text())
ids = {r["id"] for r in site_index["puzzles"]}
titles = {r["title"].lower() for r in site_index["puzzles"]}
staged = json.loads((built / "index.json").read_text())
kept = []
tagged = False
for row in staged["puzzles"]:
    pid = row["id"]
    body = json.loads((built / "puzzles" / f"{pid}.json").read_text())
    report = json.loads((built / "reports" / f"{pid}.design.json").read_text())
    reasons = []
    if row.get("source") != "generated" or body.get("source") != "generated":
        reasons.append("not generated")
    if row.get("difficulty") not in (2, 3, 4, 5):
        reasons.append(f"unexpected difficulty {row.get('difficulty')!r}")
    if not any(t in ("easy", "moderate", "tricky", "chewy") for t in (row.get("tags") or [])):
        reasons.append("missing difficulty tag")
    if not pid.startswith("dsn-") or not (row.get("title") or "").strip() or body.get("title") != row["title"]:
        reasons.append("id not marked designed or invalid/mismatched title")
    if pid in ids or row["title"].lower() in titles:
        reasons.append("id or title clash")
    if not report.get("passed"):
        reasons.append("design report did not pass")
    if not (body.get("buildTrace") or {}).get("beats"):
        reasons.append("missing build trace")
    sol, cols = body.get("solution") or [], body.get("cols", 9)
    givens = body.get("givens") or {}
    for cell, digit in givens.items():
        m = re.fullmatch(r"r(\d+)c(\d+)", cell)
        if not m or len(sol) != 81 or sol[(int(m[1]) - 1) * cols + int(m[2]) - 1] != digit:
            reasons.append(f"given {cell}={digit} is not the solution digit")
    designed = sorted(g["cell"] for g in report.get("givens") or [])
    if sorted(givens) != designed:
        reasons.append(f"givens {sorted(givens)} differ from the design report {designed}")
    if reasons:
        print(f"skip {pid} {row['title']}: {'; '.join(reasons)}")
        continue
    row_tags = list(row.get("tags") or [])
    for tag in ["designed"] + extra_tags:
        if tag not in row_tags:
            row_tags.append(tag)
            tagged = True
    row["tags"] = row_tags
    if release_date:
        row["releaseDate"] = release_date
        tagged = True
    if len(kept) < need:
        kept.append(pid)
        ids.add(pid); titles.add(row["title"].lower())
        print(f"keep {pid} {row['title']} givens={len(givens)} audit=ok")
keep_path.write_text("".join(k + "\n" for k in kept))
if tagged:
    (built / "index.json").write_text(json.dumps(staged, indent=4, ensure_ascii=False) + "\n")
if len(kept) < need:
    print(f"only {len(kept)} of {need} designed puzzles were built and passed the checks", file=sys.stderr)
    sys.exit(4)
PY
status=$?
set -e
if [[ $status -ne 0 ]]; then
  echo "add-designed: FAILED, fewer than $N puzzles; nothing promoted. Staging: $STAGING" >&2
  exit 4
fi

mapfile -t KEEP < "$STAGING/keep.txt"
files=()
for pid in "${KEEP[@]}"; do files+=("$BUILT/puzzles/${pid}.json"); done

/workspace/sudoku-catalog/check-unique.sh "${files[@]}"

BACKUPS="$(dirname "$SITE")/backups"
mkdir -p "$BACKUPS"
cp -p "$SITE/index.json" "$BACKUPS/index.json.$(date -u +%Y%m%d-%H%M%S).pre-designed"

python3 "$REPO/generator/promote.py" "$BUILT" "$SITE" --only "${KEEP[@]}"

DAILY_BUILDER="$(dirname "$0")/build-daily-index.py"
if [[ -f $DAILY_BUILDER ]]; then
  python3 "$DAILY_BUILDER" --site "$SITE"
fi

if [[ $PUBLISH -eq 1 ]]; then
  /workspace/sudoku-catalog/publish.sh
fi

echo "staging: $STAGING"
echo "added:"
python3 - "$BUILT" "${KEEP[@]}" <<'PY'
import json, sys
from pathlib import Path
built = Path(sys.argv[1])
rows = {r["id"]: r for r in json.loads((built / "index.json").read_text())["puzzles"]}
for pid in sys.argv[2:]:
    print(f"  {pid}  {rows[pid]['title']}")
PY
