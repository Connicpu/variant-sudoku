# Phase 2: Traced Solver, Scorer and Calibration Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (- [ ]) syntax for tracking.

**Goal:** Add the traced solver, the solve-path scorer and a read-only calibration run over the hand-made catalog puzzles, as specified in docs/superpowers/specs/2026-12-13-designed-solve-path-generator-design.md (Traced solver, Given lateness, Scorer, Calibration).

**Architecture:** New files in the generator module (package dev.connie.sudoku.generator) next to Grader. Random-recipe generation and Grader are not touched; a test pins the traced solver's rounds to Grade.rounds for every recipe. The traced solver runs the grader's round loop per clue item and logs steps; the scorer reads the log plus removal re-solves; calibration writes report.md, report.json and per-puzzle <id>.design.json outside the catalog.

**Tech Stack:** Kotlin/JVM 17, JUnit 5, kotlinx-serialization-json (buildJsonObject; the generator has no serialization plugin).

## Global Constraints

- Do not change Grader, Generator, Recipes, Layout, Design or their output. The daily routine depends on them.
- Do not tune thresholds; Difficulty.Easy holds the spec defaults.
- Calibration reads /workspace/sudoku-catalog/site only; reports go to a folder outside it.
- Run gradle after "source /workspace/android-env.sh". Full ./gradlew test must pass.
- Docs describe the design as it is.

## File structure

| File | Responsibility |
| --- | --- |
| generator/.../SolveLog.kt | Source (House, Global(rule), Clue(id)), StepKind, Step, Beat, AhaStep, SolveLog |
| generator/.../SpecSplitter.kt | Constraint list to SplitSpec items (source, cells, parent spec); merge back for the combined form |
| generator/.../TracedSolver.kt | solve(LoadedPuzzle) and solveParts(puzzle, parts, givens); plain and fog (visibleFog) modes; aha test; deadline |
| generator/.../Difficulty.kt | DifficultyProfile with every tunable; Difficulty.Easy |
| generator/.../Scorer.kt | score (checks 1-8, used via removal re-solve, given first use and lateness), evaluate (checks 3-8 on a log), givenCost, prune |
| generator/.../DesignReport.kt | <id>.design.json |
| generator/.../Calibration.kt | Runs the scorer over hand-made index rows, writes the report |
| generator/.../Main.kt | --calibrate INDEX --report DIR |
| generator/src/test/.../TracedSolverTest.kt, ScorerTest.kt | Tests |

## Task 1: Log types and spec splitting

**Files:** Create SolveLog.kt, SpecSplitter.kt. Test: TracedSolverTest.splittingGivesOneSourcePerClueItem.

- [ ] Write the test: split [RowsSpec, ThermometerSpec(two lines), AntiKingSpec] gives sources [House, Clue("thermometer-1#0"), Clue("thermometer-1#1"), Global("anti-king")], item 2 cells {r2c1, r2c2}; a KropkiSpec splits into marks that share the spec's source and run together; a negative XvSpec stays one item.
- [ ] Run it, expect compile failure.
- [ ] Implement: HOUSES = rows/columns/boxes/regions; GLOBALS = anti-knight, anti-king, anti-bishop, anti-queen, negative-sum, nonconsecutive, diagonal, disjoint-groups, extra-region, dutch-flat-mates, pseudoku; everything else is a clue. Split thermometer lines, arrows, killer cages, little-killer clues and the line types (whispers, renban, zipper, nabner, parity-line, region-sum, palindrome, between) into items with id "<spec id or type-index>#k". Cells come from the r<row>c<col> addresses in the item's JSON. Kropki and XV marks (non-negative) are split for fog visibility only: they keep the spec's source and always run merged. split=false keeps all items (fog visibility is per item) but logs them under the spec id; merge() joins items of one spec back into one spec for the combined form.
- [ ] Run, expect pass. Commit.

## Task 2: Traced solver, plain mode, equal to Grader

**Files:** Create TracedSolver.kt. Tests: combinedSolverMatchesGraderAndSplitMatchesCombinedForEveryRecipe, everyPlacementIsLoggedOnceWithSourcesAndBeatsCoverTheRounds.

- [ ] Write the tests: for every recipe (seed 100, as GeneratorTest), the combined traced solve has Generated.grade rounds and solved; the split solve has the same rounds, solved flag, board and placements per beat. Every placement is logged once with sources, beats cover all rounds, plain beats equal rounds, aha steps have two or more non-house sources.
- [ ] Run, expect failure.
- [ ] Implement the Grader.run loop over a puzzle copy whose constraints are the items (merged per spec when combined). Diff candidates before and after each constraint: the first removal of a digit is logged as an Elimination from that item's source (keepOnly records digits that were already gone, so the record list is not used). A placement's sources are every source that eliminated from its cell. Plain: one beat per round.
- [ ] Run, expect pass. Commit.

## Task 3: Fog mode through visibleFog

**Tests:** fogBeatsFollowVisibleFogAndPlaceOnlyInVisibleCells, aHiddenGivenIsNotKnownUntilVisible (4x4 puzzles: givens r4c1, r4c2, r4c4 with lights r4c1-r4c3; r4c4 either lit or behind a requiresReveal trigger).

- [ ] Write the tests: each beat's visibleAtStart equals visibleFog(board before the beat); each placement's cell is visible when placed; with r4c4 hidden, beat 1 does not place r4c3 and r4c4 is not visible at beat 1; with r4c4 lit, beat 1 places r4c3 = 2.
- [ ] Run, expect failure.
- [ ] Implement: board = givens plus placements; each beat computes visibleFog(board), knows only visible board digits, loads only clue items whose cells are all visible, runs to stuck, then commits deduced digits in visible cells in cell order, recomputing visibleFog after each (so a placement can uncover the next, as Grader does). A wrong digit or a beat with no placement ends unsolved. Record each cell's first visible beat.
- [ ] Run, expect pass (and Task 2 tests still pass for the fog recipes). Commit.

## Task 4: Pairwise aha test

**Tests:** twoThermosThatAreBothNeededMakeAnAha, aRedundantSecondClueIsNotAnAha.

- [ ] Write the tests on 4x4 puzzles: thermos [r1c1,r1c2,r1c3] and [r2c2,r1c1] place r1c1 = 2 in round 1 with both necessary; a 4-cell thermo plus a redundant [r1c1,r2c1] is not an aha at r1c1.
- [ ] Implement: for a placement with 2..8 non-house sources, replay its round from the round-start snapshot without each source; a source is necessary when the cell is no longer single; two or more necessary sources make an AhaStep.
- [ ] Run, expect pass. Commit.

## Task 5: Difficulty profile and log checks 3-8

**Files:** Create Difficulty.kt, Scorer.kt (evaluate, givenCost). Tests in ScorerTest using synthetic logs on a 9x9 grid.

- [ ] Write tests: break-in (late, spread, too many digits, pass); stall (two idle beats fail, one passes); flood (21 digits with 20 filled fails, with 50 filled passes); hogging (4-beat box run, box share over a third of the first half); band too short/long; no aha; lateness 0.5 passes and 0.75 fails; givenCost grows with lateness and is 4 at zero.
- [ ] Implement checks with Easy defaults: break-in beat <= 2, 1-6 digits, one box or one clue item, inside the start view under fog; no more than 1 idle beat in a row; no beat over 25% of cells unless 60% are filled; box runs <= 3 and box share <= 1/3 of the first ceil(n/2) placements; at least 1 aha; band 4..8 plain, 6..24 fog; lateness ceiling 0.5; given cost 4 + 8 x lateness beats / expected (6 plain, 15 fog).
- [ ] Run, expect pass. Commit.

## Task 6: score, used, given lateness, prune, design.json

**Tests:** scoringAGeneratedPuzzleGivesEightChecksAndADesignRecord, pruningRemovesAnExtraGivenAndStaysSolved.

- [ ] Write the tests.
- [ ] Implement score: unsolved puzzles fail check 1 and leave 2-8 unevaluated. Used: a clue item with no logged step, or whose removal still solves within max(band max, own rounds), is unused; the same removal re-solve for each given gives its first-use beat (first beat whose placements differ) and lateness = (first use - first visible beat) / beats. prune: drop unused items, then clue items by fewest logged steps, then givens in cell order, while still solved within the band. DesignReport writes checks, a short beat log, aha steps, per-given visible/first-use/lateness and total lateness.
- [ ] Run, expect pass. Commit.

## Task 7: Calibration command

**Files:** Create Calibration.kt; modify Main.kt.

- [ ] Implement --calibrate INDEX --report DIR: every index row without source "generated"; solve for a missing solution with the engine Solver (node limit 20,000); a per-puzzle time budget (10 s, via the solver deadline) reports slow puzzles as not scored; groups easy 9x9 (difficulty <= 2), all, fog; per-check pass rates (check 1 over scored, 2-8 over solved), all-checks pass rate, failure reason counts with example titles, split/combined mismatch count.
- [ ] Run it into /workspace/sudoku-calibration/<date>/ and read the report. Commit.

## Task 8: Docs and full test run

- [ ] Spec: Grader stays beside the traced solver in phase 2; clue ids; Kropki/XV kept whole; first use compares placements; pruning order and the calibration decoration rule; fog cell-order cascade.
- [ ] generator/README.md: scoring and calibration section.
- [ ] ./gradlew test, push, open the PR (do not merge).

## Self-review

Spec coverage: split solving and split==combined (Tasks 1-2), LoadedPuzzle input (2), beats and stalls (2, 5), removal re-solve and first use (6), aha (4), hogging and flood (5), given lateness and ceiling (5-6), band (5), design.json (6), fog via visibleFog with lights/triggers/requiresReveal (3). Grader and generation untouched (Global Constraints, Task 2 test).
