# Designed solve path generator

## Summary

The generator today picks a random solved grid, scatters clues over it, and then removes
givens until its logical grader can only just finish. Nothing decides where a solve starts,
how it moves, or why any clue is there. This design adds a second way to build a puzzle, the
**designed** build. It plans the solve path first and then builds the puzzle to follow it.
Every clue and given is added because the solve was stuck without it. A scorer then checks the
finished solve against five properties of an intentional puzzle and rejects anything that falls
short.

The designed build is general. It works for every rule set the generator knows, and fog of war
is one important case with a few extra mechanics. Easy 9×9 puzzles are the focus. Difficulty is
a per-recipe setting, with easy as the default and the only level defined for now. The existing
random build stays as it is, one recipe at a time.

## Background

The random build (`Generator.generate`) works in four steps:

1. `randomSolution` finds a solved grid with a depth-first search over the engine's
   propagation, with random branch order. It respects the recipe's whole-grid rules (anti-knight,
   anti-king, anti-queen on 9, nonconsecutive, adjacent-9) but no clues.
2. `Layout.place` picks one symmetry and places clue shapes read off that grid (thermometers,
   arrows, cages, dots, X/V) as symmetric sets, scored by `aestheticScore`.
3. `reduceGivens` removes givens, symmetric groups first, as long as `Grader.grade` still
   solves the puzzle within the recipe's `maxRounds`. `restoreGivens` adds some back for
   recipes with `minGivens`.
4. `check` confirms with the engine's backtracking `Solver` that the solution is unique and
   matches the stored one.

`Grader` never guesses. A round runs every engine constraint's `eliminate` (house hidden
singles and naked pairs, thermometer, arrow, cage, dot, X/V and chess-move eliminations) and
then places naked singles. A plain puzzle passes when the rounds fill the grid.

The app's fog rules are those of `visibleFog` in `state/PlayState.kt`:

- Cells listed in `Fog.lights` start clear, and every other cell starts covered. The importers
  fill `lights` from f-puzzles and SudokuPad `foglight`. An f-puzzles `fogofwar` list names the
  covered cells instead, and the importer turns it into the lights that are its complement.
- With no triggers, every cell holding its correct digit, givens included, clears itself and its
  king neighbourhood (the 3×3 around it).
- When the puzzle has `triggereffect` triggers, they replace the 3×3 rule. Each trigger reveals
  only its listed `reveal` cells, once every cell in its `cells` holds its correct digit.
- A covered cell shows nothing, givens included.

For fog, the current `Grader` models only the subset the random generator emits: `Design.puzzle`
writes `Fog(lights = emptyList())` with no triggers, so no cell starts lit and a correct digit
(a given counts) clears its cell and the eight around it. The grader never reads `Fog.lights` or
`Fog.triggers`, so it does not reproduce hand-made fog puzzles that start with lit cells or use
triggers. Within that model, only drawn clues whose cells are all uncovered are used, and
digits are placed only in uncovered cells. Each reveal pass restarts from the digits known so
far, and the round count accumulates across passes.

This produces puzzles that are valid and unique but arbitrary. The grader answers "can this be
solved?" and says nothing about whether the route is any good. The effect is worst for fog.
Clues and fog bits land wherever they land, and the solve wanders. On December 13, 2026 the fog
recipes (`fog-thermo`, `fog-knight`) were taken out of the daily top-ups for this reason.
The recipes still exist and keep working.

## What "intentional" means

A designed puzzle must have all five properties. Each becomes a scorer check (see Scorer).

1. **Nothing is decoration.** Every clue and every given is needed. Removing any one makes the
   puzzle unsolvable by the logical solver, or pushes it past the recipe's round limit.
2. **A clear break-in.** There is one findable starting deduction in one compact spot.
3. **Steady flow.** Each step unlocks the next. There are no stalls and no single step where a
   flood of digits appears.
4. **No box hogs the solve.** The solve may not stay inside one box for a long run, and one box
   may not take too large a share of the early progress. Boxes that open late are fine. A
   puzzle where half the boxes see no action until the rest are half solved is acceptable.
5. **Aha steps.** Some steps need two different sources together: two clues, or a clue and a
   whole-grid rule such as anti-knight, beyond plain row, column and box logic. Easy rewards
   them but does not require one; harder levels can.
6. **Within a difficulty budget.** Each technique has a cost, and the whole solve must fit the
   level's budget, so harder moves such as contradictions are allowed but rationed.

## Scope

In scope: the traced solver, the clue proposer, the witness grid, the builder, the scorer,
designed recipes, and one small engine change for fog (delayed givens).

Out of scope: difficulty levels above easy, any change to the random build, changes to the
catalog's publishing steps, and changes to how the app plays non-fog puzzles. Symmetry in designed builds is only
a soft scoring preference (see Builder), never a requirement.

## Delivery in phases

This is one design but four changes, delivered as four pull requests in this order. Each phase
is testable by itself and leaves the generator working.

1. **Engine fog change.** Delayed fog triggers, with a golden test that existing fog puzzles
   behave exactly as before. It does not depend on any generator work.
2. **Traced solver, scorer and calibration.** The traced solver and scorer sit beside `Grader`,
   which random recipes keep using unchanged; a test holds the traced solver's rounds equal to
   `Grade.rounds` for every recipe. The scorer is calibrated against the hand-made catalog puzzles. No new puzzles
   are generated yet, so nothing user-visible changes.
3. **Builder and witness grid.** The construct-along-the-path loop with the clue proposer, the
   grid search with extra constraints, budgets, and determinism.
4. **Designed recipes and rollout.** The recipe settings, the designed recipes, the catalog
   script changes, a sample batch for Connie, and the switch-over after her approval.

## Architecture

```mermaid
flowchart LR
  R[Recipe + seed] --> B[Builder]
  B <--> S[Traced solver]
  B <--> P[Clue proposer]
  B <--> W[Witness grid]
  B --> C[Scorer]
  C -->|pass| U[check-unique.sh, then catalog]
  C -->|fail with reason| B
```

| Piece | File | New or changed |
| --- | --- | --- |
| Traced solver | `TracedSolver.kt` | New. `Grader` delegates to it. |
| Clue proposer | `Builder.kt`, `ClueShapes.kt` | New. `Layout.kt` keeps its own shape code. |
| Witness grid | `Builder.kt` (`GridSearch`) | New. Follows `Generator.randomSolution`. |
| Builder | `Builder.kt` | New. Thermometers and arrows (see Builder). |
| Scorer | `Scorer.kt` | New. |
| Recipe settings | `Recipes.kt`, `Difficulty.kt` | `Difficulty.kt` holds the profile; `Recipes.kt` is unchanged. |
| Fog model | `Design.kt`, engine `Puzzle.kt`, `PlayState.kt`, `Progress.kt` | Changed. |

Package: `dev.connie.sudoku.generator`, as now. The engine change is in
`dev.connie.sudoku.model` and `dev.connie.sudoku.state`.

## Fog model change (phase 1)

### What the app does today

`Fog` holds `lights` (cells visible at the start), `triggers` and `outsideCovered`. In
`visibleFog` (`PlayState.kt`), the lights start clear. If `triggers` is empty, every cell
whose value matches the solution, givens included, clears itself and its eight neighbours. If
`triggers` is non-empty, only triggers reveal anything: each trigger whose `cells` all hold
their solution digits reveals its `reveal` cells, and nothing else is revealed.

Two consequences matter here:

- **Givens that never clear fog already work.** Because a non-empty trigger list replaces the
  3×3 clear, the generator can emit the standard trigger for every non-given cell (the cell
  alone as `cells`, the cell plus its king neighbours as `reveal`) and no trigger for the
  givens. A given is then visible when something else clears it and never clears anything
  itself. No app change is needed.
- **A given that clears fog only once it is itself uncovered cannot be expressed.** A trigger
  fires as soon as its cells hold the right digits, and a given always does. So a trigger on a
  given opens its 3×3 at the very start, which gives the player a second break-in and breaks the
  designed path.

### The change

`FogTrigger` gains an opt-in flag:

```kotlin
data class FogTrigger(
    val cells: List<String> = emptyList(),
    val reveal: List<String> = emptyList(),
    /** Fire only once every cell in [cells] is correct and already uncovered. */
    val requiresReveal: Boolean = false,
)
```

`visibleFog` changes in one way. Instead of a single pass over the triggers, it repeats until
nothing new is revealed:

1. Start with the lights revealed.
2. For each trigger not yet fired, it is ready when every cell in `cells` holds its solution
   digit and, if `requiresReveal` is set, every cell in `cells` is currently revealed.
3. Fire every ready trigger by revealing its `reveal` cells, and repeat from step 2 until a pass
   fires nothing.

A hidden given therefore stays hidden until something uncovers its cell. Then its trigger fires
and may uncover more, which can in turn make another delayed trigger ready, so one reveal can
cascade. Because `visibleFog` is computed from the current values on every call, removing a
digit takes its reveals back, as it does now.

### Existing puzzles stay exactly as they are

- The flag defaults to false and is omitted from serialized JSON (`PuzzleJson` uses
  `encodeDefaults = false`), so every existing puzzle file and catalog row is byte-identical.
- Readiness of a trigger without the flag does not depend on what is revealed, so for puzzles
  with no flagged trigger the repeat loop settles after its first pass and returns the same
  result as the old code. The no-trigger 3×3 branch is untouched.
- `Puzzle.contentHash` appends `>reveal` for a trigger only when the flag is set. Hashes, and
  so saved progress, of existing puzzles do not change.
- The SudokuPad importers (`readFogTriggers` in `SudokuPadScl.kt` and the f-puzzles reader in
  `PuzzleImporter.kt`) never set the flag. SudokuPad has no equivalent, so a puzzle that uses
  delayed triggers exists only in this app's own format and is never produced by an import.
- A golden test (see Testing) runs old and new `visibleFog` side by side over every fog puzzle
  in the catalog, with the empty board, the givens only, and several partial and full solution
  states, and requires identical results.

As part of this phase, a test also confirms that covered cells draw no digits, givens included,
since delayed givens rely on that.

## Traced solver (phase 2)

`TracedSolver` is a logic-only solve loop with a log; it never guesses. It has two modes:

- **Grader-compatible** makes exactly `Grader`'s deductions (the engine's house elimination:
  placed digits, naked pairs and hidden singles; every clue's engine elimination; only fully
  visible clues under fog). A test holds its rounds and solved flag equal to `Grade` for every
  current recipe. `Grader` itself is unchanged and still grades random recipes, and a second
  test pins every recipe's generated puzzle and grade byte for byte.
- **Full** is what the scorer uses. It runs the house techniques of the difficulty profile
  (see Techniques) and, under fog, the visible part of partly covered clues (see Fog mode).

### Techniques

Full mode replaces the engine's combined house elimination with one step per technique, run in
this order each round over rows, columns and boxes (or regions):

| Technique | Deduction |
| --- | --- |
| `sees` | A placed digit leaves the other cells of its houses |
| `naked-pair` | Two cells of a house with the same two candidates claim them |
| `hidden-single` | A digit with one spot in a full house goes there |
| `hidden-pair` | Two digits with the same two spots in a house: those cells keep only them |
| `pointing` | A digit's spots in a box all in one row or column: the rest of that line loses it |
| `claiming` | A digit's spots in a row or column all in one box: the rest of the box loses it |

Two clue-and-house techniques follow (`ClueLogic.kt`; `Difficulty.Easy.clueTechniques`):

| Technique | Deduction |
| --- | --- |
| `clue-pointing` | A group that must all differ (killer cage, renban line, strict thermometer) must contain some digits: every digit of every cage combination still possible, or all its candidates when there are as many as cells. When such a digit's spots in the group lie in one row, column or box, the rest of that house loses it. This covers a cage acting as a naked pair or triple. |
| `innies` | The 45 rule: exact cages inside a full row, column or box leave up to three remaining cells a known total (a derived cage); cages that cover the house and stick out leave up to two outside cells a known total. Under fog it uses only wholly visible cages. |

Last in the order comes the contradiction, which runs only in a round where every other
technique made no progress, so break-ins and aha steps come from ordinary deductions when they
exist. It tries each remaining candidate d of each empty cell:

| Technique | Deduction |
| --- | --- |
| `one-step-contradiction` (depth 1) | Placing d removes d from the cell's row, column and box and from its whole-grid rule peers (anti-knight and so on), as plain sees. Then one clue judged on its own (one cage, thermo, arrow, Kropki spec, line) finds no fill, a house has no place left for a digit, or a peer has no candidates. Then d is removed, logged with the clue that broke (or the house) as its source. No follow-up placements, no second clue combined, no further rounds. |
| `two-step-contradiction` (depth 2) | As depth 1, but one round of the other Easy techniques, then its naked singles and their sees, may run before the break must appear. No nested guess. Tried only in cells with at most three candidates, where a person would try a guess. |

A stalled round tries guesses the way a person picks them: depth 1 before depth 2, and within a
depth cells with fewer candidates first, then by cell index, digits ascending. It removes only
the first refuted candidate; the next round goes back to the cheaper techniques. Depth is a
profile setting (`contradictionDepth`, Easy 2) and each step logs its depth. Under fog the
trial sees only what the beat sees: visible digits, visible clues and the visible parts of
partial clues. A placement that follows a contradiction in the same round is not tested for an
aha, because the round cannot be replayed without the guess. Grader-compatible mode never uses
it.

### Difficulty budget

Each technique use has a cost from the profile (`techniqueCost`). One use is one technique
applied by one source in one round (a pointing that clears three cells is one use); each
refuted candidate is its own use. Sees, singles and a clue's own logic cost nothing. The total
must fit the profile's `budget`.

| Technique | Easy cost |
| --- | --- |
| sees, naked and hidden singles, a clue's own logic | 0 |
| naked pair | 0.5 |
| hidden pair, pointing, claiming, clue pointing | 1 |
| innies | 2 |
| one-step contradiction | 2 |
| two-step contradiction | 5 |

The Easy budget is 18.5: the lower quartile of the budget used by the 34 solved hand-made easy
9x9 puzzles that need no contradiction (13.5; minimum 6, median 16.5, upper quartile 22) plus 5.
The five extra points let a light solve afford about two one-step contradictions or one
two-step contradiction on top of its ordinary techniques; two-step costs 2.5 times one-step.

The `DesignedEasy` budget is 22, the upper quartile of the same 34 puzzles, so designed puzzles
may use a little more logic than the easiest hand-made ones.

**Fog discount.** In a fog puzzle a harder deduction is easier to spot early, because it can only
use lit cells and visible clues (the fog solver enforces that) and the lit area is small. The
profile's `fogCostFloor` scales each technique use by clamp(lit cells / all cells, floor, 1),
counting the cells lit when its beat starts. `DesignedEasy` uses floor 0.25: a pointing pair
in the starting box costs 0.25, the same pointing with the whole grid lit costs 1. `Easy` keeps
floor 1 (no discount); none of the 30 hand-made fog puzzles solves with the Easy techniques, so
the discount would not change their calibration.

**Fog clue reach.** With the profile's `fogClueReach` (on in `DesignedEasy`, off in `Easy`), a
visible clue in a fog puzzle may also read its covered cells that touch one of its visible cells,
orthogonally or diagonally: a thermometer or arrow that runs one cell into the fog constrains
that cell, and through it the visible part. Deeper covered cells, and clues with no visible
cell, stay unread, and a digit is only placed in a lit cell. The technique cost discount still
counts lit cells only.

Calibration's report includes a fog cost table when any hand-made fog puzzle solves. It compares
their technique cost, as scored and with the designed fog discount, against the calibration
`Easy` budget (18.5), not the designed budget of 22. `--fog-only` scores just the fog-of-war puzzles.

Clue logic is the engine's per clue, including cage and arrow sum combinations (a cage keeps
only digits that appear in some combination reaching its total; an arrow keeps only bulb values
and shaft digits that some shaft total can match). Every step records its technique: a house
technique, the clue's constraint type, `partial-arrow`, or `naked-single` for placements, which
also list every technique that removed a candidate from the cell. `Difficulty.Easy` allows all
six house techniques; a profile with fewer makes the solver skip the others.

### Input

The solver takes a `LoadedPuzzle` (from `puzzle.load()`), the givens, and the puzzle's `Fog`
(its lights and triggers), not a `Design`. `Design` is specific to generated puzzles, and calibration runs the same solver
on hand-made catalog puzzles.

For every puzzle, generated or hand-made, the solving copy (`SpecSplitter`) puts each clue item
in its own constraint spec: each thermometer line, arrow, killer cage, little-killer clue and
each line of the line types (whispers, renban, zipper, nabner, parity, region-sum, palindrome,
between). Kropki and XV marks are split only for fog visibility: the visible marks of one spec
run merged as one constraint under one source (the spec), because the engine reasons across
neighbouring marks and running them apart changes the result. Negative Kropki/XV and XV with
forbidden sums stay whole; other spec types also stay whole. The engine records eliminations by constraint id, and one spec
holding all the thermometers would not say which thermometer did the work. A test confirms that
the split and combined forms give identical results (rounds, placements per beat and grid) for
every recipe; calibration also counts mismatches over the catalog. Under fog, visibility is
decided per clue item in both forms. The printed puzzle keeps the combined form.

### Sources

Every elimination the engine records carries a constraint id. The solver maps each id to a
source:

| Source | Meaning |
| --- | --- |
| `House` | Row, column or box logic (the technique is recorded on the step) |
| `Global(rule)` | A whole-grid rule such as anti-knight |
| `Clue(id)` | One clue item: `<spec id>#<k>` for item k of a split spec, or the spec id for a spec kept whole (its `id`, or `<type>-<index>`) |

A clue item's cells are the cell addresses in its spec; under fog it is usable once all of them
are visible. Specs with no cell addresses (outside clues) count as always visible.

### The log

```kotlin
data class SolveLog(val beats: List<Beat>, val solved: Boolean)
data class Beat(val index: Int, val rounds: IntRange, val steps: List<Step>)
data class Step(
    val round: Int,
    val kind: StepKind,          // Placement or Elimination
    val cell: Int,
    val digits: Int,             // placed digit, or a bit mask of eliminated digits
    val sources: Set<Source>,
)
```

- **Round** is numbered exactly as `Grader` counts rounds today.
- A **beat** is the unit the flow checks use. For a plain puzzle it is one round. For a fog puzzle
  it is one reveal pass, which is a run of rounds that ends when nothing more can be placed
  among the visible cells. Fog passes restart from the known digits, so counting rounds for
  flow would mistake the restart for a stall.
- An **elimination** step groups the digits one source removed from one cell in one round. It
  is attributed to the source whose constraint removed them first, since the engine records
  only the first remover.
- A **placement** step has the placed digit and, as its sources, every source that eliminated
  a candidate from that cell. A naked single exists only because every other digit was
  eliminated, so each of those eliminations contributed.
- A step is logged only the first time it appears. A fog pass that re-derives an earlier
  elimination does not log it again.

### Fog mode

Fog mode mirrors `visibleFog` exactly, including lights, triggers and delayed triggers, by
calling it (it is public in the engine), so the log can never disagree with the app:

- Visibility starts from `Fog.lights`. A digit is **known** to the player only when its cell is
  visible. A given under fog is unknown until its cell is uncovered. Today's `Grader` treats
  every given as known from the start, which is right for the generated fog puzzles it grades,
  since their givens clear their own cells at the start. It is not right in general: a trigger
  puzzle can keep a given covered, and hand-made puzzles such as "Given but Hidden" do. The
  traced solver follows the app here.
- When a visible cell is placed or a given is uncovered, the values go through `visibleFog`
  and visibility is recomputed. Within a beat, deduced digits are placed in cell order and
  visibility is recomputed after each, so a placement can uncover a cell whose digit the same
  beat already deduced (the grader does the same). That is what makes triggers and delayed triggers behave as in
  the app.
- The app draws clues clipped to uncovered cells, so a player sees the parts of a clue inside
  uncovered cells and nothing under fog. Grader-compatible mode uses a clue only once all its
  cells are uncovered. Full mode also uses the visible part of a partly covered clue, with only
  deductions that hold however the covered part continues; covered digits are never known:
  - **Thermometer:** the visible run that starts at the bulb is itself a thermometer. A visible
    run without the bulb shows no direction, so it only says its cells differ (strict thermos;
    slow thermos give nothing).
  - **Whispers and parity lines:** each visible run of two or more cells keeps the rule, which
    is about neighbours on the line. **Entropic** lines: visible runs of three or more.
  - **Nabner:** the visible cells keep the rule (it holds for every pair on the line).
    **Renban:** the visible cells differ.
  - **Between lines:** with both end circles visible, the visible middle cells lie between them.
  - **Killer cage:** the total is printed in the cage's first cell in reading order. With that
    cell visible, the visible cells sum to at most the total (less than it for a `<` cage) and,
    for killer cages, differ. Without it they only differ.
  - **Arrow:** with a one-cell bulb visible, the visible shaft cells sum to at most the bulb
    (`PartialArrow`): the bulb is at least their least total, and each visible shaft cell at most
    the bulb's largest digit less the others' least.
  - **Kropki dots and XV marks** sit on the edge between two cells; the app shows a mark
    (clipped) when either of its two cells is uncovered, and a mark's visibility depends only on
    those two cells.
  - **Little killers** and other outside clues are visible unless the puzzle lists them in
    `outsideCovered`.
  - Palindromes, zippers, region-sum lines and the other types are used only when fully visible.
- Digits are placed only in visible cells.

### Aha detection

Aha steps are placements or eliminations that need two non-house sources (clues or global
rules) together, found with the **pairwise necessity test** from the candidate snapshot taken
at the start of the step's round:

- **Placement:** the sources are every non-house source that removed a candidate from the cell.
  The round is replayed once without each; a source is necessary when the cell is no longer
  single without it.
- **Elimination:** the sources are the eliminating rule and the non-house rules that changed
  this cell or one of its row, column or box peers earlier in the round (up to six). The round
  is replayed up to the eliminating rule once without each; a source is necessary when the
  digits are no longer removed without it.

Two or more necessary sources make an aha step between them. The snapshot is 81 candidate masks per round, so keeping them is cheap. Without the test,
a cell that happens to be reduced by two sources would count as interaction, and in an
anti-knight puzzle that is nearly every cell.

### Beyond Easy

The Easy set leaves these deductions out on purpose. Calibration lists which of them would make
progress where a hand-made puzzle stalls (`StallProbe.kt`), with the 2026-12-13 counts over the
42 easy 9x9 puzzles that still stall with contradictions up to depth 2:

| Deduction | Example at the stall | Stalled easy 9x9 it helps |
| --- | --- | --- |
| Naked or hidden triple | Tiger (naked), Zip-a-Dee-Doo-Dah (hidden) | 3 naked, 3 hidden |
| X-wing | Tiger | 1 |
| Refuted guess (longer chain) | A guess that Easy logic refutes only after three or more rounds, or with a nested guess | 36 |

Longer chains stay beyond Easy. Hand-made fog puzzles mostly stall for the same reason, not
because of fog: 23 of the 30 also stall with every clue visible. The other 7 solve with fog off
but not under fog, where the opening depends on clues the first view does not show.

## Witness grid and wishes (phase 3)

### The witness is not fixed

The builder does not start from one solved grid. It keeps a **witness**, any complete grid that
satisfies the recipe's whole-grid rules and everything placed so far. The witness is only used
to read clue values (a cage total, whether a dot is black) and to decide which digits a given
shows. It can be swapped at any time.

**Why swapping is safe.** The solve log depends only on the placed clues and givens, never on
the hidden grid. Each deduction follows from them alone. So every grid consistent with them
makes the same deductions in the same order, and a new witness keeps the whole path so far
valid. This holds in fog too: a digit the solver has placed is forced by the placed clues, so
every consistent grid has that digit there, and the same cells are uncovered in the same
order.

**Why it cannot dead-end.** A clue or given is placed only after a real grid has confirmed
that the puzzle with it still has a solution. The builder never paints itself into a corner,
which is the usual trap of building along a path without a final grid in mind.

This also answers the problem that a random grid may not have interesting digits where a
thermometer would be good. If no proposal from the current witness is interesting, the builder
can ask for a different grid.

### Wishes

A **wish** is a clue shape the builder wants but the witness cannot supply:

- For a thermometer or an arrow, a wish is a shape with no values: for example an 8-cell
  thermometer that snakes from box 4 into box 5.
- A cage, dot or X/V has no meaning without its value, so a wish for one includes the value
  the builder picks, such as a cage total from the feasible range for its size, or a V between
  two named cells.

The **grid search** looks for a new witness for a wish:

- `GridSearch` (in `Builder.kt`) is `Generator.randomSolution`'s depth-first search with random
  branch order and the engine's `propagate`, taking the placed givens as starting digits and the
  placed clues plus the wished one through a `Design` (`Design.constraints()` turns every clue
  kind into its engine constraint). Partial grids are only checked for contradiction; a full
  grid is validated against every rule.
- The builder prints givens from the witness, which is the unique solution once the puzzle is
  finished, so `Design` is used unchanged.
- Its limit per call is 5,000 nodes per attempt with up to 5 restarts for a wish (20 for the
  setup witness), so a hopeless wish fails cheaply.
- If it finds a grid, that grid becomes the witness and the clue is placed. If it does not, the
  wish is dropped and the builder tries another candidate or wish.
- Its random choices come from a generator seeded from the recipe seed and the step number, so
  the search is reproducible.

## Clue proposer (phase 3)

Given the witness, the proposer lists candidate clues of the kinds the recipe allows.

- The builder proposes thermometers and arrows, whichever the recipe allows (`thermos`,
  `arrows`). `ClueShapes.kt` holds the walks: `thermoWalks` enumerates
  self-avoiding king walks within the recipe's length and turn limits (`thermoCells`, capped
  at 8 cells because a 9-cell thermometer fixes all its digits on its own, and `thermoMaxTurns`), with no reversal, kept step by step when they rise in the witness;
  `randomWalk` draws shapes without values for wishes. `Space` keeps lines from sharing cells or
  crossing in one 2×2 block, the same rule as `Layout`'s `LineSpace`. `Layout.kt` keeps its own
  copies, so the random build's output does not change.
- Arrows are walks of 3 or 4 cells (a bulb and a 2- or 3-cell shaft, one bend at most), from the
  same `thermoWalks` enumeration, kept when the shaft sums to the bulb in the witness. Wished
  arrows are random walks of the same sizes, bulb first; the grid search makes them hold.
  Cages, dots and X/V are not yet proposed.
- Candidates must overlap at least one cell that is not yet determined, or they cannot help.
  In fog they must lie entirely in currently uncovered cells.
- The list is capped at 60 candidates per step. If more qualify, the cap is filled by shape
  smoothness and number of undetermined cells, with seeded ties.
- The shape parts of `aestheticScore` apply to candidates: smooth lines, spread across the
  boxes, and a clean grid. Its symmetry part does not; symmetry in the designed build is a soft
  scoring preference in the builder (see below). The random build keeps its symmetric sets.

## Builder (phase 3)

`Builder` takes a recipe and a seed and returns a finished design or a failure reason.

### The loop

1. **Setup.** Draw the witness with the grid search using only the whole-grid rules. Draw the
   symmetry preference with a generator seeded from the recipe seed: 180° rotation (`Rot180`)
   with probability 30%, left-right mirror (`MirrorH`) 15%, top-bottom mirror (`MirrorV`) 15%,
   90° turn (`Rot90`) 10%, or no symmetry 30%. Only tests pin the choice, through the builder's
   `symmetryPin` argument; `Recipe` has no symmetry field.
   For fog, draw the starting window (below).
2. **Break-in.** Choose the first clue with the break-in rule below.
3. **Run.** Run the traced solver on everything placed so far, until it solves or is stuck.
4. **Stuck.** Gather candidates from the proposer (up to 60). If none places 2 or more digits,
   draw up to 6 wished shapes and run the grid search for each; a found grid becomes the
   witness for that trial. If still none places 2 or more, try up to 30 visible undetermined
   cells as givens. Trial-solve each: place it, run the traced solver, and measure what it
   adds. Keep the best-scoring move that places a digit. When no move places anything (an empty
   grid with short thermometers), place the clue that removes the most candidates as a setup
   step. In fog, when no clue removes anything either, pick the highest-scoring given (the candidates it removes, minus the given's cost) among the givens that uncover more of the grid.
   Every placing move after the first is checked on its own trial log: it is dropped if it
   undoes a passing break-in (check 3) or sets off a flood (check 4), since a new clue can shift
   earlier beats. In fog, a move whose biggest beat places more digits than before (beyond the
   progress range) loses up to the reveal weight, so reveals open a few cells per beat.
5. **Repeat** from step 3 until the traced solver solves the grid (at most 40 steps).
6. **Tighten.** While the solve is longer than the round band, add a move that shortens it, up
   to 12 times. Moves aim at the late cells, the ones placed in the second half of the placing
   beats: clues through them (thermometers or arrows, up to 60 of each kind), else up to 6 wished
   clues through them,
   else up to 30 of them as givens. Among the moves that shorten the solve, the builder takes
   the one whose trial log fails the fewest of checks 3 to 9, then the one with the fewest
   rounds; ties prefer clues. Moves only shorten: once the solve fits the band, anything added
   to fix a check would be an unused clue or given (check 2).
7. **Prune.** Remove givens, then clues, latest first, whenever the puzzle still solves inside
   the band and a passing break-in still passes.
8. **Finish.** The scorer must pass every check and the engine's search must find exactly one
   solution; otherwise the seed fails with the reason.

Adding a clue only adds eliminations, so earlier deductions remain valid. A clue added for a
later stage may also fire in an earlier round of the final solve. The log of the finished puzzle,
not the build order, is what the scorer reads.

### Scoring a candidate

Each trial is scored by the sum of these terms. The weights are starting defaults and are
calibrated (see Testing).

| Term | Value | Weight |
| --- | --- | --- |
| Progress | Newly placed digits `n`. 1.0 for `n` in 2..8; falls linearly to 0 at `n = 0` and at `n = 16`. | 3 |
| Freshness | Share of the new placements that fall in boxes not used by the last two beats that placed digits. | 2 |
| Interaction | 1 if any new placement is an aha step (pairwise necessity test), else 0. | 2 (6 while the aha slot is open) |
| Reveal (fog only) | Newly uncovered cells divided by 9, capped at 1. | 2 |
| Shape | The clue's `shapeSmoothness` / 100. | 1 |
| Length (recipes with `preferLongThermos`) | Thermometer length divided by 9. | 1 |
| Symmetry | 1 if the candidate or wish is the image, under the chosen symmetry, of a clue of the same kind already placed; 0 otherwise. Always 0 when no symmetry was chosen. | 0.5 |

A trial with `n = 0` only counts as a setup step (step 4). Ties are broken by a draw from `Random(seed * 31 + step)`.

### Symmetry as a soft preference

Symmetry is a preference in the builder's candidate scoring, not a rule. The random build places
clues in symmetric sets because it has no sense of a solve path; in a designed build a forced
symmetry can conflict with a good early break-in, so nothing requires it.

- A candidate or wish earns the symmetry term when applying the chosen symmetry to the cells of
  a clue already placed gives exactly its cells. For a thermometer or an arrow the direction
  counts too: the image must keep the bulb at the corresponding end. For a dot or X/V clue the
  kind must match (white or black, X or V), and for a cage the total must match.
- A wish is scored the same way, by its shape, before the grid search is run.
- The bonus is small by design. Its starting weight is 0.5 (calibrated), against 3 for progress
  and 2 for interaction (6 while the aha slot is open), so it decides between candidates that
  are otherwise close and never outweighs real progress or interaction.
- It never overrides a hard rule. Candidates discarded by the break-in rule, by the fog rule
  that a clue counts only once all its cells are uncovered, by `n = 0`, or by the box limit,
  stay discarded however symmetric they are.
- The chosen symmetry is recorded in `<id>.design.json` for tuning.
- The scorer does not check symmetry at all.

### Given lateness

A given that only becomes useful late in the solve is confusing for the break-in: it sits on the
board from the start, looking like part of the opening, but the player cannot use it until much
later. Givens are already a last resort and already counted. On top of that, a given costs more
the later the solve first uses it.

**When a given is first used.** A given's lateness is measured by the beat where the solve first
uses it, not by the beat where the builder added it. A given placed early but first needed late
is just as confusing as one added late. The first-use beat is found with the same removal
re-solve that pruning uses for "used": remove the given, run the traced solver on the puzzle
as it stands, and compare the placements of each beat with those of the puzzle that has the
given. The first-use beat is the first beat whose placements differ, that is, the first beat
where a placement relied on the given. (Eliminations are not compared: a given always changes
round 1 house eliminations.) If removing the given leaves the puzzle solved inside the round band, the given
is decoration and pruning removes it.

**Where counting starts.** For a given that is visible from the start, counting starts at the
first beat. For a fog given that starts covered (a delayed or never-clearing given), counting
starts at the beat where its cell becomes visible. A covered cell shows nothing, so a hidden
given cannot confuse the break-in; it only appears to the player when its cell is uncovered.
What matters is how long it then waits before it is useful. A delayed given that is used in the
beat it appears has lateness 0, which is what it is designed to do. A delayed given that appears
early and is only needed much later is penalized like any other late given. A normal
fog-clearing given clears its own cell at the start, so it counts from the first beat.

**Builder cost.** A given candidate's trial score is reduced by

```
given_cost = base_given_cost + lateness_weight × lateness
lateness   = (first_use_beat − visible_beat) / expected_beats
```

Beats are numbered from 1. `visible_beat` is 1 for a given visible from the start, and otherwise
the beat in which the given's cell becomes visible. `expected_beats` is the middle of the
recipe's round band: 5 for plain recipes (band 3..7) and 15 for fog recipes (band 6..24). The
builder does not know the final length of the solve yet, so it uses this expected length. The
fraction is not capped, so a very late given costs even more.

Starting values, calibrated (see Testing): `base_given_cost` 4 and `lateness_weight` 8. A given
first used at the start costs 4. A given first used halfway through the expected solve
(`lateness` 0.5) costs 8, and one first used at the expected end costs 12. The best a clue or
wish can score is 11.5 (3 + 2 + 2 + 2 + 1 + 1 + 0.5), and a reasonable one, with sweet-spot
progress and nothing else, scores 3. Even a given with a perfect trial score of 11.5 nets at
most 3.5 once its lateness reaches 0.5, so from the middle of the solve on, a late given loses
to any reasonable clue or wish. An early given can still outscore a weak clue, which is
acceptable because givens are only tried when no clue or wish produces `n >= 2`. Among givens,
the cost prefers the one the solve uses soonest.

**Scorer.** After pruning, the scorer computes each remaining given's first-use beat and writes
it, with the beat the given became visible and its lateness, to `<id>.design.json`. It also
writes the total given lateness, the sum of the lateness values of all givens. When two
candidate puzzles are otherwise equal, the one with fewer givens wins, then the one with the
smaller total given lateness.

**Ceiling.** A puzzle fails when any given's lateness is above 0.5 (calibrated), that is, when a
given is first used more than half the solve after it became visible. Here the solve's length is
the number of beats in the finished log, so lateness is `(first_use_beat − visible_beat) /
total_beats`. The failure reason names the given.

### Steering rules

- **Break-in.** The first clue must produce at least one placement in the first two beats, from
  placed digits alone, with all new placements in one box or along that one clue. It may place
  at most 6 digits. A single clear start beats several weak ones, so a first-clue candidate is
  discarded when the trial puts placements in more than one place. A thermometer long enough that
  its length forces its bulb and tip is the model case.
- **Progress sweet spot.** Unlocking about 2 to 8 digits per added clue is best. Nothing is
  useless and a flood is a flood of singles. This range is a field of the difficulty profile.
- **Travel.** The builder keeps a loose plan of which boxes to visit. The freshness term
  favours progress away from where the last two beats landed. A candidate that would extend a
  run of beats confined to one box past its limit (below) is discarded.
- **Interaction and the aha slot.** One aha step is reserved in the middle third of the solve,
  counted as the share of non-given cells placed (from 33% to 66%). If no aha step has occurred
  by the start of that window, the interaction term's weight rises from 2 to 6 for candidates
  and wishes until one occurs, so that one is created.
- **Fog.** The hard rule is the solver's: a clue counts only once all its cells are uncovered.
  The reveal term rewards a clue whose unlocked digits clear fog over room for the next clue.
  That keeps each reveal pointing somewhere.
- **Givens are the last resort.** A given is considered only when no clue or wish produces
  `n >= 2`. Candidates are the visible undetermined cells, each trial scored for the digit
  from the witness. Plain puzzles use plain givens. Fog puzzles try kinds in the order given
  below. A given's trial score also pays the lateness cost (see Given lateness). The scorer
  counts givens and, between two otherwise equal puzzles, fewer and earlier givens win.
- **Deterministic.** Ties are broken by seed, and all random choices come from
  `Random` objects derived from the recipe seed and the step number. The same recipe and seed
  give the same puzzle.

## Fog puzzles (phases 1, 3 and 4)

### Starting window

A designed fog puzzle starts with one box uncovered through `Fog.lights` (nine cells), even if
it has no givens. This is the baseline break-in, because hand-set fog puzzles often start that
way. The seed picks the window: the top-left box with probability 50%, and each of the other
three corner boxes and the center box with probability 12.5%. Only tests pin the choice,
through the builder's `windowPin` argument; `Recipe` has no window field.

The first clue must lie completely inside the window and give a deduction right away, with no
givens. A given or two in the fog is only the fallback start, used when no clue inside the
window produces a placement.

### Givens

Given kinds rank in this order of preference. The builder currently makes only the first two:
a designed fog puzzle has no givens or delayed givens, never never-clearing or normal ones.

1. **None.** The best result and the goal.
2. **Delayed given.** Clears fog only once its own cell has been uncovered
   (`requiresReveal = true`).
3. **Never-clearing given.** No trigger at all.
4. **Normal fog-clearing given.** Last resort.

A delayed or never-clearing given sits in a cell that is visible when the builder needs it but
that the player reaches later in the solve. It adds its digit then, and a delayed one opens
fog around itself when it arrives. A normal given on a covered cell would clear its 3×3 at the
start and hand the player a second break-in, which is what the delayed kind exists to avoid.

### What gets emitted

For a designed fog puzzle the builder builds the plain puzzle with `Design` (`fog = false`)
and adds a `Fog` with:

- `lights`: the window.
- `triggers`: for every non-given cell, a trigger with that cell alone as `cells` and its
  king neighbours plus itself as `reveal`. For each given (always delayed), the same trigger
  with `requiresReveal = true`.

A fog puzzle with no givens is allowed in designed mode, since the
window is the start. The check in `Generator.generate` that rejects fog puzzles with no givens
(`recipe.fog && givens.isEmpty()`) applies only to the random build.

The rules text gains a sentence that the grid is covered in fog except one box that starts
uncovered, and that a correct digit clears the fog from its cell and the cells around it. When
the puzzle has givens, another sentence says a given clears fog only once its own cell has been
uncovered.

## Scorer (phase 2)

The scorer reads the finished puzzle's log and returns pass or fail with a reason. It runs as
the final gate and also prunes.

### Checks

| # | Check | Passes when | Easy default |
| --- | --- | --- | --- |
| 1 | Solves without guessing | The traced solver fills the grid with the stored solution. The catalog's `check-unique.sh` still runs afterward. | |
| 2 | Every clue and given is used | See Pruning. | |
| 3 | Clear break-in | The first beat that places a digit is within the first 2 beats and either places 1 to 6 digits in at most 2 boxes or along one clue, or has at most 2 clues placing digits on their own (a placement that rests on exactly one clue or rule; placements that need several sources together are follow-ons and are not counted), however many digits or boxes. Long thermometers pass this way. In fog they also sit in the starting window. Beats that only refute a candidate do not count toward the 2 beats (see Steady flow). With the designed profile the break-in must also be earned: by the first placement (a step before its round, or a technique that touched a cell placed in it) the solve uses a technique costing 1 or more (hidden pair, pointing, claiming, clue-pointing, innies, a contradiction) or a two-source step: an elimination that needs two sources together before the first placement round, or an aha step on a cell placed in that round. A clue's own logic, sees and singles do not count. | 2 beats, 1–6 digits, 2 boxes, or 2 clues alone; designed: earned (cost 1) |
| 4 | Steady flow | No two consecutive beats place nothing. A beat that places nothing but applies a contradiction refutation is progress, not idle, and counts as 0 placements for the flood limit and the round band; more than 2 such beats in a row are a stall.  No beat places more than 24 digits (30% of the grid) unless it starts when 49 or more cells (60%) are already filled, which is the final cleanup. | 24 digits, 60% |
| 5 | No box hogs | No run of more than 3 consecutive beats that place only in one box. No box takes more than one third of the placements in the first half of the solve. | 3 beats, 33% |
| 6 | Aha steps | At least the profile's minimum of aha steps. Easy requires none; harder profiles can. The report records an aha bonus (1 per step, up to 3) for ranking candidates; no check reads it. | Easy: 0 |
| 7 | Difficulty band | The round count is inside the recipe's band. | Plain 3..7; fog 6..24 |
| 8 | Given lateness | No given is first used more than half the solve after it became visible (see Given lateness). | 0.5 |
| 9 | Budget | The solve's total technique cost fits the profile budget (see Difficulty budget), with the fog discount when the profile has one. The report gives the budget used. | Easy: 18.5; designed: 22, fog floor 0.25 |

Notes:

- "Steady flow" is measured in placements. The grader stops the moment a round changes
  nothing, so a finished solve never has a round with zero progress of any kind. What a stall
  means here is a beat that places no digit.
- A beat with no placement can exist in a plain puzzle (a round that only narrows candidates).
  A fog pass always places something, or the solve would have ended. So check 4 is a real
  constraint on plain puzzles, and for fog it limits the flood.
- Check 5 deliberately does not ask every box to see action early.

### Pruning

The scorer removes anything unused, then solves again to confirm the result:

1. Any clue that appears as a source in no logged step is dropped first.
2. For each clue and each given still present, one at a time, remove it and re-solve with the
   traced solver. If the puzzle is still solved within the band's maximum round count, the item was decoration, and it
   is removed for good. Clue items are tried first, in order of fewest logged steps, ties
   broken by index; givens follow in cell order, so pruning is deterministic. When scoring a
   finished puzzle without pruning (calibration), check 2 counts an item as decoration when the
   puzzle without it still solves within the larger of the band maximum and the puzzle's own
   round count.
3. After each removal the log and its checks are recomputed.

If pruning takes the puzzle below the recipe's minimum count for a clue kind, or removes the
last aha step, the candidate fails with that reason.

### Output

For each finished puzzle the generator writes the scores and a short log (beats, placements
per beat, sources, and the aha steps) to `<id>.design.json`, together with each given's
first-use beat, the beat it became visible, its lateness, and the total given lateness. The file sits next to the puzzle
in the staging folder, outside `puzzles/`, so `promote.py` does not copy it into the catalog
and the app's file format does not change. It exists for tuning. When a puzzle feels off to
play, the log shows why.

## Recipe settings and the difficulty profile

`Recipe` has no build, difficulty, window or symmetry fields. The builder takes the profile
(default `Difficulty.DesignedEasy`) and optional `symmetryPin` and `windowPin` as constructor arguments,
and only tests pin. The random build is unchanged and still builds from `Recipes.all`.

`Difficulty` holds two profiles: `Easy`, which calibration uses for hand-made puzzles, and
`DesignedEasy`, the builder's default, which is `Easy` with an earned break-in
(`breakInTechniqueCost` 1; 0 turns the rule off), a budget of 22 and the fog discount
(`fogCostFloor` 0.25). Harder designed profiles copy `DesignedEasy`. Each entry maps to a **profile** in
`Difficulty.kt` that holds every tunable the builder and scorer use: the round band, the
progress range (2..8), the break-in limits (2 beats, 1–6 digits, 2 boxes, or 2 clues alone), the refutation-run cap (2), the flood cap and
cleanup threshold (30%, 60%), the aha minimum and bonus (Easy: 0, 1 per step up to 3), the
house and clue techniques, the contradiction depth (2), the technique costs and budget, the box limits (3 beats, one third), the given costs
(`base_given_cost` 4, `lateness_weight` 8, `expected_beats`), the given lateness ceiling (0.5),
and the candidate weights, including the symmetry weight (0.5).
Adding a level later means adding a profile.

In designed mode the clue ranges on `Recipe` (`thermos`, `arrows`) only decide which kinds
the builder proposes: a kind whose range ends above 0 is proposed. The builder does not count
clues against the range, and the scorer does not check it. The builder fails a puzzle with
more givens than the recipe's `maxGivens`. `maxRounds` and `minGivens` are not used by the
designed build; the profile's round band takes over from `maxRounds`.

Rules for `Recipes.all`:

- Designed recipes live in `DesignedRecipes.kt`, apart from `Recipes.all`. `--designed
  --recipe A,B` names them. They are not in `--list`, which prints the random recipes.
- The random build's default rotation is `Recipes.all` and does not include designed
  recipes.
- `GeneratorInfo.recipe` names the base recipe (for example `thermo` for
  `designed-thermo`), and `GeneratorInfo.grade` is `designed easy`.

Designed recipes, each built on the random recipe of the same rules:

| Recipe | Base recipe | Rules |
| --- | --- | --- |
| `designed-thermo` | `thermo` | Thermometers (4–7 cells by default, up to 2 bends, preferring longer ones; `--tier` sets 5–7 for Breezy/Moderate, 4–7 for Tricky, 3–7 for Chewy; at most 11 thermometers, except with `--tier chewy`, which lifts the cap) |
| `designed-knight-long-thermo` | `knight-long-thermo` | Anti-knight, long thermometers (6–9 cells, up to 4 bends) |
| `designed-knight-arrow` | `knight-arrow` | Anti-knight, arrows |
| `designed-fog-thermo` | `fog-thermo` | Fog of war with thermometers, starting window |

More can follow in the same way, because the builder is general. The designed fog recipes use
the base recipe's `fog = true` plus the window.

## Budgets and failure

Each seed has a budget:

| Budget | Default |
| --- | --- |
| Wishes | 40 |
| Grid searches | 150 |
| Trial solves per step | 60 candidates and 6 wishes |
| Wall time (backstop) | 120 seconds |

The counted budgets normally end a seed, so results do not depend on machine speed. The wall
clock is a backstop only. If it trips, the seed is skipped and logged as a timeout.

When a seed exhausts a budget, or the builder or scorer cannot produce a passing puzzle, the
generator moves to the next seed and logs the reason (budget spent, no break-in candidate, check
that failed). `--attempts` keeps its meaning and default of 40 seeds per puzzle. The exit code
is unchanged: 0 when every requested puzzle was made, 4 when a recipe ran out of seeds, and 1
for bad options.

If larger budgets are ever needed, the generator can run on Connie's homelab. Her sysadmin
agent deploys it there. That is an option and not a requirement of this design.

## Catalog and publishing

Designed puzzles go through the same gate as every generated puzzle:

- They keep `source: "generated"` and the same author and rating. A generated puzzle is
  never labelled hand-made.
- Their catalog rows carry the tag `designed`, beside the rule tags and `easy`. `--designed`
  writes it, and `add-designed.sh` adds it to a kept row that lacks it.
- Each must pass `check-unique.sh` before promotion. The traced solver finishing is not a
  substitute.
- `promote.py` and `publish.sh` are reused as they are, and `publish.sh` never runs with
  `--delete`.
- `add-generated.sh` is specific to `knight-long-thermo` (it filters on at least four
  thermometers and at least six givens). Designed puzzles go through the separate
  `tools/add-designed.sh`, which builds them with `--designed` on the job runner and takes
  `--recipe` to pick designed recipes.

## Testing

Tests are in `generator/src/test` and `engine/src/test`.

**Engine (phase 1)**

- Delayed trigger fires only when its cells are correct and uncovered.
- A cascade: one reveal fires a delayed trigger whose reveal fires the next.
- Removing a digit retracts its reveals, delayed ones included.
- Golden test: old and new `visibleFog` agree on every fog puzzle in the catalog (lights-only
  and trigger-based) over the empty board, givens only, partial states and the full solution.
- JSON round trip omits the flag when false; `contentHash` for existing puzzles is unchanged.

**Traced solver and scorer (phase 2)**

- Rounds from the traced solver equal `Grade.rounds` for every current recipe, plain and fog.
- Split and combined clue specs give identical results.
- Source attribution on small hand-built puzzles with known answers.
- Each scorer check, with a passing and a failing puzzle: break-in too wide or too late, a
  two-beat stall, a 25-digit flood past the 30% cap, a break-in from two clues alone with many digits, refutation rounds as progress and the 2-round cap, a four-beat run in one box, fewer aha
  steps than a profile's minimum, rounds outside the band, a solve over budget.
- Contradictions: a depth-1 refutation names the breaking clue, depth 0 and Grader mode never
  refute, a contradiction round has no other technique, and the budget counts uses as above.
- The aha test on a puzzle where two sources are both needed and on one where one source would
  have been enough.
- Pruning removes a decorative clue and a decorative given and keeps the rest.
- Given lateness ordering: the same given first used at the start, halfway and late gets
  increasing costs (4, 8 and 12 at the expected length), and a late given scores below a
  reasonable clue or wish.
- Given lateness uses the first-use beat: a given added early but first needed late is charged
  for the late beat.
- Given lateness ceiling: a puzzle with a given first used after half the solve fails check 8,
  and one whose givens are all first used by then passes.
- Delayed fog given: one used in the beat it becomes visible has lateness 0; one that becomes
  visible early and is first used after half the solve fails the ceiling.
- Fog: the traced solver agrees with `visibleFog` for lights, triggers and delayed givens, on
  generated puzzles and on the hand-made fog puzzles in the catalog, including trigger puzzles.
- Fog: a given that starts covered is not known to the traced solver until its cell is uncovered.

**Builder and witness (phase 3)**

- A grid found for a wish satisfies every placed clue, given and the wished shape.
- Swapping the witness leaves the solve log of the placed clues unchanged.
- The same recipe and seed give the same puzzle, and different seeds give different ones.
- Budget exhaustion returns a reason and the next seed is used.
- Every finished designed puzzle is unique under the engine's `Solver`, has givens that match
  the solution, and has its first clue in the fog window for fog recipes.

**Recipes (phase 4)**

- `BuilderTest` checks the designed recipe list, that each uses `DesignedEasy`, and the catalog rows.
- Default rotation excludes designed recipes.

### Calibration

The scorer's thresholds are tuned before any generated puzzle is judged. The calibration run
scores the hand-made puzzles in `/workspace/sudoku-catalog/site/index.json` (those with no
`source` of `generated`). The catalog has 303. The run uses the 108 rated easy or very easy
(difficulty 1 or 2), of which 106 are 9×9 and 4 have fog. The traced solver takes each puzzle's
own `Fog`, with its lights and triggers, and computes visibility with the engine's `visibleFog`,
so hand-made fog puzzles are graded as the app plays them, not with the current `Grader`'s
no-lights, no-triggers model. The 4 easy hand-made fog puzzles all start with lit cells and have
no triggers. The catalog has 29 hand-made fog puzzles in all, 4 of them with triggers; the other
25 are also scored and reported separately, to give the fog thresholds more puzzles to compare
against. Puzzles with no stored solution get
one from the engine's `Solver`. Puzzles the traced solver cannot finish, because they need
techniques it does not have, are reported and left out. The report lists how many pass each
check.

The expectation is that good hand-made puzzles mostly pass. Each check that fails for a large
share of them is examined puzzle by puzzle, and the threshold is moved only when the puzzles
are actually fine. A threshold stays when the failures are real flaws. The tuned values replace
the starting defaults in this document, in the profile, and in the tests. The weights in the
builder score are tuned the same way, by running generated puzzles through the scorer and
adjusting until most seeds pass.

## Rollout

1. Land phases 1 to 3. Nothing generated changes.
2. Land the designed recipes (phase 4) and generate a small sample batch, for example 3 of
   `designed-knight-long-thermo` and 3 of `designed-fog-thermo`, into a staging folder. Each
   passes `check-unique.sh`. Send Connie their titles to play. They are not added to the live
   catalog until she says so.
3. After she approves the designed recipes, the daily routine switches to them. Generated fog
   puzzles return to the routine only after she approves the designed fog recipes. Until then fog
   stays out.
4. She reviews the non-thermo designed types later, as with the random build.
