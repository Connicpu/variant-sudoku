# Puzzle generator

Makes quick, easy 9×9 variant sudoku for the catalog. It is a Kotlin/JVM Gradle module
that uses the engine's JVM target (`:engine`) for its rules, propagation, uniqueness search, and catalog
files, so a generated puzzle is checked by the same code the app plays it with.

Every puzzle it writes is marked as generated: `"source": "generated"` on the index row and in
the puzzle file, author `Philline (generated)`, rating `Generated: easy` (or `very easy`), and a
`generator` block in the puzzle file with the tool, recipe, seed, grade, and solver rounds. The
app shows these with a "Generated" badge and a Made by filter.

## Running

```
./gradlew :generator:generate --args="--out /path/to/staging --count 6"
./gradlew :generator:generate --args="--list"
./gradlew :generator:generate --args="--out staging --count 3 --recipe thermo,fog-thermo,knight-thermo --seed 2000 --avoid /workspace/sudoku-catalog/site/index.json"
```

| Option | Meaning |
| --- | --- |
| `--out DIR` | Catalog folder to write: `index.json` plus `puzzles/<id>.json`, the live catalog's layout. Created if missing; rows already there are kept. |
| `--count N` | Puzzles to make (default 1). |
| `--recipe A,B,…` | Recipes to rotate through (default: all, in the order `--list` prints). |
| `--seed N` | First seed (default random). Each puzzle uses the next seed that works, and the same recipe and seed always give the same puzzle. |
| `--date YYYYMMDD` | Date in the ids (default today). Ids look like `gen-20261204-thermo-7d0`. |
| `--avoid FILE` | An `index.json` whose titles and ids must not be reused. Repeatable. |
| `--attempts N` | Seeds to try per puzzle before giving up (default 40). |
| `--backfill-traces DIR` | Write a `buildTrace` into designed puzzle JSON under DIR. Grids and `contentHash()` stay the same. |
| `--classify PATH [--json]` | Classify a designed puzzle JSON file or directory into Breezy (`2`), Moderate (`3`), Tricky (`4`), or Chewy (`5`) using the calibrated solve-trace curve. |
| `--tier breezy\|moderate\|tricky\|chewy` | With `--designed`, keep only puzzles whose classified tier matches. Seeds in another tier are logged as failed seeds (`tier mismatch: got Tricky (18.9m), want Chewy`) and the search continues within `--attempts`. Without `--tier`, every tier is kept. |

Each written puzzle prints one tab-separated line: id, title, recipe, givens, clues, solver
rounds, difficulty, seed. The exit code is 0 when every requested puzzle was made, 4 when some
recipe ran out of seeds, and 1 for bad options.

## Recipes

| Recipe | Rules |
| --- | --- |
| `thermo` | Thermometers |
| `knight-thermo` | Anti-knight plus thermometers |
| `knight-long-thermo` | Anti-knight plus long thermometers (6–9 cells, up to 4 bends, at least 6 givens) |
| `knight` | Anti-knight, givens only |
| `knight-arrow` | Anti-knight plus arrows |
| `fog-thermo` | Fog of war plus thermometers |
| `fog-knight` | Fog of war, anti-knight, thermometers |
| `arrow` | Arrows with one-cell circles |
| `king` | Anti-king, givens only |
| `king-thermo` | Anti-king plus thermometers |
| `king-arrow` | Anti-king plus arrows |
| `killer` | Killer cages (no repeats) |
| `kropki` | Some white and black kropki dots (not all dots given) |
| `xv` | Some X and V clues (not all given) |
| `queen9` | The digit 9 cannot repeat on a diagonal |
| `adjacent-9` | Orthogonal neighbours cannot sum to 9 |
| `nonconsecutive` | Nonconsecutive, givens only |

Recipes live in `Recipes.kt`: which whole-grid rules apply, how many of each clue to draw, the
most givens a finished puzzle may keep, and the most solver rounds allowed.

## How a puzzle is made

1. **Solved grid.** A depth-first search with random branch order, using the engine's own
   propagation, finds a grid that obeys the recipe's whole-grid rules (anti-knight, anti-king,
   anti-queen on 9, nonconsecutive).
2. **Symmetry and clues.** Each puzzle picks one symmetry: 180° rotation, a left-right or
   top-bottom mirror, or a 90° turn. Clues are placed as matching pairs or four-way sets.
   Thermometers are rising walks of 3–6 cells, arrows are a one-cell circle with a shaft of
   2–3 cells that sums to it, and cages are dominoes, straight runs, L shapes, or 2×2 squares.
   A shape is a straight run or a single bend, and a bend is preferred when it lands on a box
   edge. Lines do not share cells or cross in the same 2×2 block, and the set is spread across
   the boxes instead of piled in one. An aesthetic score adds those four things up — symmetry,
   smoothness, spread, and a clean grid — and the symmetry with the highest score that fills
   the recipe is kept. Thermometer and arrow recipes aim for about 6–10 of those clues; the
   other clue recipes use the same placement with their own counts. The clues stay on the grid
   even when a smaller set would still solve.
3. **Givens.** Starting from the full grid, a symmetric group of givens is removed when the
   logical grader still finishes the puzzle within the recipe's round limit. If the group has
   to stay, its cells are tried one by one, so symmetry is kept when the logic allows it and
   broken when that is what keeps the puzzle easy.
4. **Checks.** The engine's backtracking search must find exactly one solution and it must equal
   the stored solution, the solution must pass every rule, every given must match it, and the
   givens must stay under the recipe's limit. A seed that cannot place the recipe's minimum
   number of clues, or that needs too many givens to stay inside the round limit, is skipped.

## Grading

`Grader` never guesses. In each round every rule in the app engine removes the candidates it
can (hidden singles and naked pairs in rows, columns and boxes; thermometer, arrow, cage, dot,
X/V, and chess-move eliminations) and then naked singles are placed. A puzzle passes when those
rounds fill the grid. Plain recipes allow at most 8 rounds; fog recipes allow 30, counted across
the reveals. Difficulty on the catalog's 1–5 scale is 1 for 6 rounds or fewer and 2 otherwise,
which matches how the catalog rates CTC "easy" puzzles.

For fog of war the grader models the puzzles this generator writes, not every fog puzzle the app can
play: no cells start lit and there are no custom triggers, so a correct digit (a given counts)
clears its cell and the eight around it. The app also supports lit cells (`fog.lights`) and custom
triggers, which the grader does not read. The solver may use only the whole-grid rules, the digits
already on the board, and drawn clues that are fully uncovered. It places digits only in
uncovered cells. The puzzle passes when that loop clears the grid.

## Solve-path scoring and calibration

The traced solver (TracedSolver.kt) solves with logic only and logs every step. Each clue
item is its own source: one thermometer line, arrow, cage, line or little-killer clue.
Kropki and XV marks have their own fog visibility but run and log as one source per spec.
Every first elimination and every placement is logged with its sources and technique, and a
placement or elimination that needs two clue or global sources together is an aha. A beat is one round
without fog and one reveal pass with fog; under fog it calls the engine's visibleFog, so
lights, triggers and reveal-gated triggers work for hand-made puzzles too.

Its full mode, used by the scorer, adds hidden pairs, pointing and claiming to the house
logic (Techniques.kt), clue pointing and the 45 rule for cages, renbans and thermos
(ClueLogic.kt), and under fog uses the visible part of partly covered clues
(PartialView.kt). Last, only in a round where nothing else moves, it removes a candidate whose
placement is refuted directly: after plain sees one clue alone, a house or a cell breaks
(one-step-contradiction), or, at depth 2, after one more round of the other techniques
(two-step-contradiction, cells with up to three candidates). A stalled round removes only the
first refuted candidate, trying depth 1 first and cells with fewer candidates first. Each step
logs its depth and the
breaking clue. Aha steps are not required at Easy; the report records a bonus for them. Its Grader-compatible mode makes exactly Grader's deductions. Random
recipes still grade with Grader; tests keep that mode equal to Grader and pin each recipe's
output byte for byte.

The scorer (Scorer.kt) checks a puzzle against the solve-path rules with the thresholds in
Difficulty.kt: solved, every clue and given used, an early small break-in (small, or from at most two clues placing on their own), no stalls (a round that only refutes a candidate is progress, at most twice in a row) or
floods, no box hogging, the profile's minimum of aha steps (none at Easy), the round band, given
lateness, and the difficulty budget: each technique use has a cost in Difficulty.kt and the
total must fit the budget; the report gives the budget used. It writes an
<id>.design.json with the checks, a short beat log and each given's first use.

A dev-only command builds puzzles along their solve path with the phase 3 builder
(Builder.kt, ClueShapes.kt) and writes them, their design reports and a summary.md to a folder
outside the catalog (an --out path inside /workspace/sudoku-catalog is refused, symlinks
resolved); it is not part of the routine:

    ./gradlew :generator:generate --args="--design thermo,knight-long-thermo,fog-thermo --out /path/to/samples --count 3"

The builder keeps a witness grid instead of a fixed solution, adds the best thermometer or arrow, wished
clue or given whenever the traced solver is stuck, tightens a solve only while it is
longer than the round band, with moves aimed at the cells it reaches late, prunes what the solve does not need,
and keeps a puzzle only when the scorer passes every check and the solution is unique.
A finished designed puzzle also stores a `buildTrace` in its JSON: each remaining clue
or given in the order it was added, a stuck pause when the solver needs the next clue,
then the placements and notable deductions that follow, with the cells, arrows, and
pencil-mark candidates the replay draws. The trace is not part of `contentHash()`.

Calibration scores the hand-made puzzles of a catalog index without changing it:

    ./gradlew :generator:generate --args="--calibrate /workspace/sudoku-catalog/site/index.json --report /path/to/report-dir"

It writes report.md, report.json and design/<id>.design.json. Each puzzle has a 20 s time
limit, which --puzzle-seconds N changes; slower ones are listed as not scored. The homelab job
runner (sudoku-job-client) runs calibrations with more threads and a longer limit.
For each puzzle that stalls, the report also lists which harder techniques (naked or hidden
triples, X-wing, a guess the Easy techniques refute) would make progress at the stall (StallProbe.kt).
A puzzle with no stored solution is first solved by the full solver with fog off; if that
stalls, the puzzle is reported as not solved without a brute-force search.

## Feeding the catalog

Generated puzzles go through the same gate as imported ones:

```
# 1. Generate into a staging folder, avoiding titles already in the catalog.
./gradlew :generator:generate --args="--out /workspace/sudoku-puzzles/generated/20261204 --count 3 --avoid /workspace/sudoku-catalog/site/index.json"

# 2. Uniqueness gate with the catalog checker (CP-SAT plus the app engine).
/workspace/sudoku-catalog/check-unique.sh /workspace/sudoku-puzzles/generated/20261204/puzzles/*.json

# 3. Copy the rows and files into the site tree (appends; existing rows are untouched;
#    the old index is backed up to sudoku-catalog/backups/).
python3 generator/promote.py /workspace/sudoku-puzzles/generated/20261204 /workspace/sudoku-catalog/site

# 4. Recheck the whole index, then publish without --delete.
/workspace/sudoku-catalog/check-unique.sh --index
/workspace/sudoku-catalog/publish.sh
```

`promote.py` takes `--only ID …` to promote a subset and `--dry-run` to list what it would add.
It skips ids already in the site and rows that are not marked generated.

### Designed puzzles

The daily routine adds designed puzzles only. `--designed N` builds N puzzles with the
designed builder, rotating through the designed recipes in `DesignedRecipes.kt`
(`designed-thermo`, `designed-knight-long-thermo`, `designed-knight-arrow`, `designed-fog-thermo`), into a staging catalog folder plus
`reports/<id>.design.json` and `summary.md`. Ids are `dsn-DATE-RECIPE-SEED` and titles start
with "Designed". Each catalog row is tagged "designed", beside its rule and easy tags, and
keeps source "generated". Each puzzle file includes a `buildTrace` for the in-app
replay. It exits 4 when it builds fewer than N. Existing designed puzzles can be
given a trace with `--backfill-traces`; republish those files and bump the catalog
`updatedAt` so clients fetch the new bodies.

The build takes minutes per puzzle, so the catalog script runs it on the job runner:

```
/workspace/sudoku-catalog/tools/add-designed.sh N [--no-publish] [--recipe A,B] [--site DIR] [--ref REF | --dir PATH] [--tier breezy|moderate|tricky|chewy]
```

The script builds on the job runner (`--ref`, default `main`, or `--dir` for a working tree),
collects into a fresh folder under `/workspace/sudoku-puzzles/designed/`, checks each puzzle
(source "generated", designed id and title, passed design report, no id or title clash),
audits the givens against the solution and the design report, runs `check-unique.sh`, backs
up `index.json` into `backups/`, promotes with `promote.py --only`, and publishes without
`--delete` unless `--no-publish`. If fewer than N puzzles pass, it promotes nothing and exits 4.
`--site DIR` promotes into a scratch copy of the catalog instead (only with `--no-publish`).
`--tier` passes through to `--designed`, so the run keeps only puzzles in that tier.

## Tests

`./gradlew :generator:test` makes one puzzle per recipe and checks uniqueness, givens against
the solution, the round limit, fog, determinism by seed, and that written rows are marked
generated.

## Daily knight-long-thermo batch

`knight-long-thermo` is anti-knight sudoku with long, winding thermometers. Thermometers
are 6–9 cells (counting the bulb) and may bend up to 4 times. After the usual given
reduction, solution digits are restored until the puzzle has at least 6 givens, so the
solve stays quick. The catalog script keeps only puzzles the grader labels **easy**
(not very easy), with at least 4 such thermometers, and rejects a title, id, solution,
given set, or thermometer set that is already in the live catalog.

End to end, for N new puzzles (use `--no-publish` to stop before publishing):

```
/workspace/sudoku-catalog/tools/add-generated.sh N
```

Daily routine (3 puzzles):

```
/workspace/sudoku-catalog/tools/add-generated.sh 3
```

That command generates extra candidates, filters them, runs `check-unique.sh`, promotes
only the kept ids with `generator/promote.py --only`, and runs `publish.sh` without
`--delete`. Staging for the run is a fresh folder under
`/workspace/sudoku-puzzles/generated/`.

Manual steps, if you want to inspect candidates first:

```
./gradlew :generator:generate --args="--out /workspace/sudoku-puzzles/generated/STAGING --count 12 --recipe knight-long-thermo --avoid /workspace/sudoku-catalog/site/index.json --attempts 80"
/workspace/sudoku-catalog/check-unique.sh /workspace/sudoku-puzzles/generated/STAGING/puzzles/*.json
python3 generator/promote.py /workspace/sudoku-puzzles/generated/STAGING /workspace/sudoku-catalog/site --only ID [ID ...]
/workspace/sudoku-catalog/publish.sh
```
