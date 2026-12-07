# Puzzle generator

Makes quick, easy 9×9 variant sudoku for the catalog. It is a pure Kotlin/JVM Gradle module
that uses the app engine (`:engine`) for its rules, propagation, uniqueness search, and catalog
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

Each written puzzle prints one tab-separated line: id, title, recipe, givens, clues, solver
rounds, difficulty, seed. The exit code is 0 when every requested puzzle was made, 4 when some
recipe ran out of seeds, and 1 for bad options.

## Recipes

| Recipe | Rules |
| --- | --- |
| `thermo` | Thermometers |
| `knight-thermo` | Anti-knight plus a few thermometers |
| `knight` | Anti-knight, givens only |
| `knight-arrow` | Anti-knight plus arrows |
| `fog-thermo` | Fog of war plus thermometers |
| `fog-knight` | Fog of war, anti-knight, thermometers |
| `arrow` | Arrows with one-cell circles |
| `king` | Anti-king, givens only |
| `king-thermo` | Anti-king plus a few thermometers |
| `king-arrow` | Anti-king plus arrows |
| `killer` | Killer cages (no repeats) |
| `kropki` | Some white and black kropki dots (not all dots given) |
| `xv` | Some X and V clues (not all given) |
| `nonconsecutive` | Nonconsecutive, givens only |

Recipes live in `Recipes.kt`: which whole-grid rules apply, how many of each clue to draw, the
most givens a finished puzzle may keep, and the most solver rounds allowed.

## How a puzzle is made

1. **Solved grid.** A depth-first search with random branch order, using the engine's own
   propagation, finds a grid that obeys the recipe's whole-grid rules (anti-knight, anti-king,
   nonconsecutive).
2. **Clues.** Clues are read off that grid: thermometers are walks of 3–6 cells along rising
   digits; arrows are a one-cell circle with a 2–3 cell shaft summing to it; cages are 2–4
   orthogonally joined cells with different digits; dots and X/V marks are chosen from the edges
   that qualify. Thermometers and arrows do not share cells, and two diagonal steps never cross
   in the same 2×2 block.
3. **Givens.** Starting from the full grid, givens are removed one at a time in random order.
   A removal sticks only when the logical grader still finishes the puzzle within the recipe's
   round limit.
4. **Trimming.** Clues the solve does not need are dropped the same way, then givens are
   reduced once more.
5. **Checks.** The engine's backtracking search must find exactly one solution and it must equal
   the stored solution, the solution must pass every rule, every given must match it, and the
   givens must stay under the recipe's limit. A seed that fails any step is skipped.

## Grading

`Grader` never guesses. In each round every rule in the app engine removes the candidates it
can (hidden singles and naked pairs in rows, columns and boxes; thermometer, arrow, cage, dot,
X/V, and chess-move eliminations) and then naked singles are placed. A puzzle passes when those
rounds fill the grid. Plain recipes allow at most 8 rounds; fog recipes allow 30, counted across
the reveals. Difficulty on the catalog's 1–5 scale is 1 for 6 rounds or fewer and 2 otherwise,
which matches how the catalog rates CTC "easy" puzzles.

For fog of war the grader plays the way the app does: no cells start lit, a correct digit (a
given counts) clears its cell and the eight around it, and the solver may use only the
whole-grid rules, the digits already on the board, and drawn clues that are fully uncovered.
It places digits only in uncovered cells. The puzzle passes when that loop clears the grid.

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

## Tests

`./gradlew :generator:test` makes one puzzle per recipe and checks uniqueness, givens against
the solution, the round limit, fog, determinism by seed, and that written rows are marked
generated.
