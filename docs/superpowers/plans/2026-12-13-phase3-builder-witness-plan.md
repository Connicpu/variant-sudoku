# Phase 3: Builder and Witness Grid Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (- [ ]) syntax for tracking.

**Goal:** Build puzzles along their solve path, as specified in docs/superpowers/specs/2026-12-13-designed-solve-path-generator-design.md (Witness grid and wishes, Clue proposer, Builder, Fog puzzles), with the traced solver and scorer from phase 2 as the final gate, and prove it with a dev-only --design command.

**Architecture:** New files in the generator module next to Generator: Builder.kt (witness, grid search, move scoring, prune, fog emission) and ClueShapes.kt (line walks for candidates and wishes). The builder keeps a witness grid that satisfies the whole-grid rules and everything placed, never a fixed solution. Random-recipe generation, Grader, Layout, Design and Recipes keep their output byte for byte; GraderUnchangedTest pins it. No recipe is added to the routine.

**Tech Stack:** Kotlin/JVM 17, JUnit 5. Heavy runs go to the homelab job runner (/workspace/sudoku-jobs/bin/sudoku-job-client).

## Global Constraints

- Grader, Generator, Layout, Recipes and Design output stay byte-identical; GraderUnchangedTest must pass.
- Never write to /workspace/sudoku-catalog; --design refuses an output folder inside it. Samples go to /workspace/sudoku-design-samples/.
- No new routine recipe; the builder reads existing Recipe objects (thermo, knight-long-thermo, fog-thermo) for shapes, globals and fog.
- Run gradle after "source /workspace/android-env.sh". Full ./gradlew test must pass.
- Docs describe the design as it is.

## File structure

| File | Responsibility |
| --- | --- |
| generator/.../Builder.kt | Builder(recipe, seed, profile): setup (symmetry, fog window, witness), the stuck loop (candidates, wishes, givens), band tightening, prune, fog emission, scorer and uniqueness gate; GridSearch; StartWindow; Designed |
| generator/.../ClueShapes.kt | Space (cells and diagonal crossings taken), thermoWalks (rising walks for candidates), randomWalk (shapes for wishes) |
| generator/.../Difficulty.kt | progressRange (2..8) for the progress term |
| generator/.../Main.kt | --design RECIPE[,RECIPE] --out DIR [--count N] [--seed S] [--attempts A], seeds in parallel, summary.md |
| generator/src/test/.../BuilderTest.kt | Symmetry and window draws, grid search with a wish and givens, walks that respect placed lines |

## Task 1: Draws and grid search

**Files:** Builder.kt (companion, GridSearch). Test: BuilderTest.symmetryIsDrawnWithTheSpecShares, theFogWindowIsTopLeftHalfTheTime, theGridSearchHonoursAWishedThermometerAndGivens.

- [x] Symmetry per seed: Rot180 30%, MirrorH 15%, MirrorV 15%, Rot90 10%, none 30%. Window: top-left 50%, each other corner and the center 12.5%.
- [x] GridSearch: Generator's random depth-first search with propagation, taking clues and givens; 5,000 nodes per restart; full grids are validated, partial ones only checked for contradiction.

## Task 2: Shapes

**Files:** ClueShapes.kt. Test: BuilderTest.walksAvoidPlacedCellsAndCrossings.

- [x] Space from placed lines: no shared cell, no two diagonals crossing in one 2x2 block.
- [x] thermoWalks(lengths, maxTurns, space, area, rises): self-avoiding king walks, turn limit, no reversal, kept step by step by a rising test on the witness.
- [x] randomWalk for wishes: shapes without values.

## Task 3: Builder loop

**Files:** Builder.kt.

- [x] Setup: symmetry, fog window, witness from the whole-grid rules.
- [x] Stuck: candidates (up to 60 rising thermos that touch an undetermined cell, in fog wholly visible), then up to 6 wishes when none places 2 or more (grid search per wish; the found grid becomes the witness), then up to 30 visible undetermined cells as givens with the given cost 4 + 8 × lateness.
- [x] Move score: progress (2..8 full credit), freshness, interaction (aha placement; 6 while the aha slot is open), reveal in fog, shape smoothness, length for preferLongThermos, symmetry 0.5. The first placing move must pass the scorer's break-in check. When no move places, the clue that removes the most candidates is a setup step.
- [x] Tighten: while the solve is longer than the band, add the candidate or given that shortens it most.
- [x] Prune: drop givens, then clues, latest first, while the puzzle still solves inside the band.
- [x] Gate: Scorer.score passes every check and Solver finds exactly one solution.
- [x] Fog: lights = the window; a trigger per cell revealing its king neighbourhood; givens are delayed (requiresReveal); rules text says so.

## Task 4: --design and samples

**Files:** Main.kt.

- [x] --design writes <id>.json, <id>.design.json and summary.md (built count, seeds tried, seconds per seed, failed seeds with reasons).
- [x] Run on the job runner; copy samples to /workspace/sudoku-design-samples/<date>/.

## Task 5: Docs and full test run

- [x] Spec Builder sections describe what is built; generator README gains the --design command.
- [x] Full ./gradlew test, GraderUnchangedTest included.

## Later in phase 3

- [ ] Arrows, cages, dots and X/V as candidates and wishes (wishes with picked values).
- [ ] Never-clearing and normal fog givens after delayed ones, per the spec's order.
- [ ] Calibrate the move weights on built samples.

## Self-review

- Spec coverage: witness, wishes (thermometer shapes), proposer cap, scoring terms, symmetry, given cost, fog window and emission, break-in, gate. Other clue kinds and the full fog given order are listed under Later.
- Byte-identical: no change to Generator, Layout, Design, Recipes or Grader.
