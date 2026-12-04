#!/usr/bin/env python3
"""Copy generated puzzles from a staging catalog into a live catalog tree.

    python3 generator/promote.py STAGING_DIR SITE_DIR [--only ID ...] [--dry-run]

Appends each staged index row to SITE_DIR/index.json and copies
STAGING_DIR/puzzles/<id>.json to SITE_DIR/puzzles/. Existing rows keep their order and
fields; the file is written back with two-space indents. An id that already exists
in the site index or puzzles folder is skipped. Only rows with "source": "generated" are
promoted. A copy of the old index goes to SITE_DIR/../backups/index.json.<UTC stamp>.pre-generated,
outside the published tree.
Run check-unique.sh on the staged files first; this script does not check puzzles.
"""
import json
import shutil
import sys
import time
from pathlib import Path


def main(argv):
    args = [a for a in argv if not a.startswith("--")]
    dry = "--dry-run" in argv
    only = set()
    if "--only" in argv:
        only = set(argv[argv.index("--only") + 1:])
        args = args[: len(args) - len(only)]
    if len(args) != 2:
        print(__doc__.strip(), file=sys.stderr)
        return 1
    staging, site = Path(args[0]), Path(args[1])
    staged = json.loads((staging / "index.json").read_text())
    index_path = site / "index.json"
    index = json.loads(index_path.read_text())
    have = {row["id"] for row in index["puzzles"]}
    added = []
    for row in staged["puzzles"]:
        pid = row["id"]
        if only and pid not in only:
            continue
        if row.get("source") != "generated":
            print(f"skip {pid}: not marked generated")
            continue
        if pid in have or (site / "puzzles" / f"{pid}.json").exists():
            print(f"skip {pid}: already in the site")
            continue
        body = json.loads((staging / "puzzles" / f"{pid}.json").read_text())
        if body.get("source") != "generated" or body.get("id") != pid:
            print(f"skip {pid}: puzzle file is not a generated puzzle with that id")
            continue
        added.append(row)
    for row in added:
        print(("would add " if dry else "add ") + f"{row['id']}  {row['title']}")
    if dry or not added:
        return 0
    stamp = time.strftime("%Y%m%d-%H%M%S", time.gmtime())
    backups = site.resolve().parent / "backups"
    backups.mkdir(exist_ok=True)
    shutil.copy2(index_path, backups / f"index.json.{stamp}.pre-generated")
    for row in added:
        shutil.copy2(staging / "puzzles" / f"{row['id']}.json", site / "puzzles" / f"{row['id']}.json")
    index["puzzles"].extend(added)
    newest = max([index.get("updatedAt", "")] + [r.get("updatedAt", "") for r in added])
    index["updatedAt"] = newest
    index_path.write_text(json.dumps(index, indent=2, ensure_ascii=False) + "\n")
    print(f"{len(added)} added; backup {backups}/index.json.{stamp}.pre-generated")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
