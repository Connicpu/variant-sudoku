# Phase 1: Delayed Fog Triggers Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let a fog trigger wait until its cells are both correct and already uncovered, evaluated repeatedly so one reveal can set off the next, without changing how any existing fog puzzle behaves.

**Architecture:** `FogTrigger` gains an opt-in `requiresReveal` flag that defaults to false. `visibleFog` in `engine/src/main/kotlin/dev/connie/sudoku/state/PlayState.kt` evaluates triggers in a loop until nothing new is revealed; for triggers without the flag the loop settles after one pass, so results are identical to today. `visibleFog` becomes public so the generator's traced solver (phase 2) can call it. `Puzzle.contentHash` includes the flag only when it is set, so saved progress for existing puzzles keeps matching.

**Tech Stack:** Kotlin/JVM 17, kotlinx.serialization 1.7.3, JUnit Jupiter 5, Gradle (`./gradlew`).

**Spec:** `docs/superpowers/specs/2026-12-13-designed-solve-path-generator-design.md`, sections "Fog model change (phase 1)" and "Testing" (Engine, phase 1).

## Global Constraints

- Existing fog puzzles (lights-only and trigger-based) must behave exactly as before.
- `requiresReveal` defaults to false and is omitted from serialized JSON (`PuzzleJson` uses `encodeDefaults = false`).
- `Puzzle.contentHash` appends the flag only when it is set.
- The SudokuPad and f-puzzles importers never set the flag.
- Covered cells show nothing, givens included.
- Build with `source /workspace/android-env.sh` first; `JAVA_HOME` is not set otherwise.
- Work on branch `cursor/phase1-fog-triggers` off `main`. Do not merge without review.
- Docs describe the project as it is, never changelog-style.

## File structure

| File | Responsibility in this phase |
| --- | --- |
| `engine/src/main/kotlin/dev/connie/sudoku/model/Puzzle.kt` | Add `requiresReveal` to `FogTrigger`; update the KDoc of `Fog` and `FogTrigger`. |
| `engine/src/main/kotlin/dev/connie/sudoku/state/PlayState.kt` | Fixpoint trigger evaluation in `visibleFog`; make `visibleFog` public. |
| `engine/src/main/kotlin/dev/connie/sudoku/progress/Progress.kt` | `Puzzle.contentHash` includes the flag only when set. |
| `engine/src/test/kotlin/dev/connie/sudoku/FogTriggerTest.kt` (new) | Delayed triggers, cascades, undo, serialization, imports, content hash, hidden givens. |
| `engine/src/test/kotlin/dev/connie/sudoku/FogGoldenTest.kt` (new) | Old and new visibility agree on catalog fog puzzles. |
| `engine/src/test/resources/fog/*.json` (new) | Copies of catalog fog puzzles for the golden test. |

## Task 1: Baseline and golden fixtures

**Files:**
- Create: `engine/src/test/resources/fog/*.json`
- Create: `engine/src/test/kotlin/dev/connie/sudoku/FogGoldenTest.kt`

**Interfaces:**
- Produces: `FogGoldenTest.legacyVisibleFog(puzzle: Puzzle, grid: Grid, values: List<Int>): List<Boolean>`, a copy of today's `visibleFog`, used by later tasks to compare.

- [ ] **Step 1: Create the branch and record the baseline**

```bash
cd /workspace/variant-sudoku
source /workspace/android-env.sh
git checkout main && git pull --ff-only
git checkout -b cursor/phase1-fog-triggers
./gradlew test 2>&1 | tail -5
```

Expected: `BUILD SUCCESSFUL`. If it fails before any change, stop and report.

- [ ] **Step 2: Copy catalog fog puzzles into test resources**

```bash
mkdir -p engine/src/test/resources/fog
python3 - <<'PY'
import json, os, shutil
src = "/workspace/sudoku-catalog/site/puzzles"
dst = "engine/src/test/resources/fog"
kinds = set()
for name in sorted(os.listdir(src)):
    if not name.endswith(".json"):
        continue
    fog = json.load(open(os.path.join(src, name))).get("fog")
    if fog is None:
        continue
    shutil.copy(os.path.join(src, name), os.path.join(dst, name))
    kinds.add((bool(fog.get("lights")), bool(fog.get("triggers"))))
print(len(os.listdir(dst)), sorted(kinds))
PY
```

Expected: 72 files, and the kinds include lights with no triggers, no lights with no triggers, and triggers. If `/workspace/sudoku-catalog` is missing, stop and report.

- [ ] **Step 3: Write the golden test with a copy of today's `visibleFog`**

Create `engine/src/test/kotlin/dev/connie/sudoku/FogGoldenTest.kt`:

```kotlin
package dev.connie.sudoku

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.grid.Grid
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.state.PlayState
import dev.connie.sudoku.state.visibleFog
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FogGoldenTest {
    /** Today's visibleFog, kept verbatim as the reference for existing puzzles. */
    private fun legacyVisibleFog(puzzle: Puzzle, grid: Grid, values: List<Int>): List<Boolean> {
        val fog = puzzle.fog ?: return emptyList()
        val revealed = BooleanArray(grid.cellCount)
        for (light in fog.lights) {
            val index = runCatching { grid.indexOf(light) }.getOrNull() ?: continue
            revealed[index] = true
        }
        val solution = puzzle.solution
        if (fog.triggers.isNotEmpty()) {
            if (solution != null) {
                for (trigger in fog.triggers) {
                    val ready = trigger.cells.all { address ->
                        val index = runCatching { grid.indexOf(address) }.getOrNull() ?: return@all false
                        val expected = solution.getOrNull(index) ?: return@all false
                        expected != EMPTY && values.getOrNull(index) == expected
                    }
                    if (!ready) continue
                    for (address in trigger.reveal) {
                        val index = runCatching { grid.indexOf(address) }.getOrNull() ?: continue
                        revealed[index] = true
                    }
                }
            }
        } else if (solution != null) {
            for (index in values.indices) {
                val expected = solution.getOrNull(index) ?: continue
                if (expected == EMPTY || values.getOrNull(index) != expected) continue
                revealed[index] = true
                for (neighbor in grid.king(index)) revealed[neighbor] = true
            }
        }
        return revealed.toList()
    }

    private fun fogPuzzles(): List<Puzzle> {
        val dir = File("src/test/resources/fog")
        return dir.listFiles { f -> f.extension == "json" }.orEmpty().sortedBy { it.name }
            .map { PuzzleJson.decode(it.readText()) }
    }

    @Test
    fun fixturesCoverLightsAndTriggers() {
        val puzzles = fogPuzzles()
        assertTrue(puzzles.size >= 40, "only ${puzzles.size} fog fixtures")
        assertTrue(puzzles.any { it.fog!!.triggers.isEmpty() && it.fog!!.lights.isNotEmpty() })
        assertTrue(puzzles.any { it.fog!!.triggers.isNotEmpty() })
    }

    @Test
    fun visibilityMatchesTodaysRulesOnEveryCatalogFogPuzzle() {
        val random = Random(20261213)
        for (puzzle in fogPuzzles()) {
            val loaded = puzzle.load()
            val grid = loaded.grid
            val solution = puzzle.solution ?: continue
            val givens = PlayState.start(puzzle).values
            val states = mutableListOf(List(grid.cellCount) { EMPTY }, givens, solution)
            repeat(6) { k ->
                val share = (k + 1) / 7.0
                states += solution.indices.map { i ->
                    if (givens[i] != EMPTY || random.nextDouble() < share) solution[i] else EMPTY
                }
            }
            for (values in states) {
                assertEquals(
                    legacyVisibleFog(puzzle, grid, values),
                    visibleFog(puzzle, grid, values),
                    puzzle.id,
                )
            }
        }
    }
}
```

`visibleFog` is `internal` today and the tests are in the same module, so the call compiles.

- [ ] **Step 4: Run the golden test on unchanged code**

Run: `./gradlew :engine:test --tests 'dev.connie.sudoku.FogGoldenTest'`
Expected: PASS. This is the baseline; the same test must still pass after Task 3.

- [ ] **Step 5: Commit**

```bash
git add engine/src/test/resources/fog engine/src/test/kotlin/dev/connie/sudoku/FogGoldenTest.kt
git commit -m "Add golden fog fixtures and a reference copy of today's visibility"
```

## Task 2: The `requiresReveal` flag, serialization and content hash

**Files:**
- Modify: `engine/src/main/kotlin/dev/connie/sudoku/model/Puzzle.kt:95-116`
- Modify: `engine/src/main/kotlin/dev/connie/sudoku/progress/Progress.kt` (`Puzzle.contentHash`)
- Create: `engine/src/test/kotlin/dev/connie/sudoku/FogTriggerTest.kt`

**Interfaces:**
- Produces: `FogTrigger(cells: List<String> = emptyList(), reveal: List<String> = emptyList(), requiresReveal: Boolean = false)`.

- [ ] **Step 1: Write the failing tests**

Create `engine/src/test/kotlin/dev/connie/sudoku/FogTriggerTest.kt`:

```kotlin
package dev.connie.sudoku

import dev.connie.sudoku.io.PuzzleImporter
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.Fog
import dev.connie.sudoku.model.FogTrigger
import dev.connie.sudoku.progress.contentHash
import dev.connie.sudoku.samples.SamplePuzzles
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class FogTriggerTest {
    private val base = SamplePuzzles.byId("classic-4")

    @Test
    fun flagDefaultsToOffAndIsNotWritten() {
        assertFalse(FogTrigger(listOf("r1c1"), listOf("r1c1")).requiresReveal)
        val puzzle = base.copy(fog = Fog(triggers = listOf(FogTrigger(listOf("r1c3"), listOf("r1c3")))))
        assertFalse(PuzzleJson.encode(puzzle).contains("requiresReveal"))
    }

    @Test
    fun flagRoundTripsThroughJson() {
        val puzzle = base.copy(
            fog = Fog(triggers = listOf(FogTrigger(listOf("r1c3"), listOf("r1c3"), requiresReveal = true))),
        )
        val text = PuzzleJson.encode(puzzle)
        assertTrue(text.contains("\"requiresReveal\": true"))
        assertEquals(puzzle.fog, PuzzleJson.decode(text).fog)
    }

    @Test
    fun contentHashIgnoresTheFlagWhenOffAndChangesWhenOn() {
        val plain = base.copy(fog = Fog(triggers = listOf(FogTrigger(listOf("r1c3"), listOf("r1c3")))))
        val explicitOff = base.copy(
            fog = Fog(triggers = listOf(FogTrigger(listOf("r1c3"), listOf("r1c3"), requiresReveal = false))),
        )
        val on = base.copy(
            fog = Fog(triggers = listOf(FogTrigger(listOf("r1c3"), listOf("r1c3"), requiresReveal = true))),
        )
        assertEquals(plain.contentHash(), explicitOff.contentHash())
        assertNotEquals(plain.contentHash(), on.contentHash())
    }

    @Test
    fun importsNeverSetTheFlag() {
        val imported = PuzzleImporter.import(
            """
            {"size":4,"title":"Mist","author":"Ada","ruleset":"Fog of war.",
             "solution":[1,2,3,4,3,4,1,2,2,1,4,3,4,3,2,1],
             "grid":[[{},{},{},{}],[{},{},{},{}],[{},{},{},{}],[{},{},{},{}]],
             "foglight":["R1C1"]}
            """.trimIndent(),
        )
        assertTrue(imported.puzzle.fog!!.triggers.none { it.requiresReveal })
    }
}
```

The import test covers the f-puzzles path. The SudokuPad path builds `FogTrigger` in `readFogTriggers` (`SudokuPadScl.kt`) with two positional arguments, so it also leaves the flag at its default; Task 5 runs the existing `SclImportTest` to confirm.

- [ ] **Step 2: Run the tests to verify they fail**

Run: `./gradlew :engine:test --tests 'dev.connie.sudoku.FogTriggerTest'`
Expected: compile failure, "unresolved reference: requiresReveal".

- [ ] **Step 3: Add the flag**

In `engine/src/main/kotlin/dev/connie/sudoku/model/Puzzle.kt`, replace `FogTrigger`:

```kotlin
@Serializable
data class FogTrigger(
    val cells: List<String> = emptyList(),
    val reveal: List<String> = emptyList(),
    /** Fire only once every cell in [cells] is correct and already uncovered. */
    val requiresReveal: Boolean = false,
)
```

Update the KDoc above `Fog` so it says that a trigger with `requiresReveal` set also waits until every cell in its `cells` is uncovered, and that reveals are re-checked so one reveal can set off the next.

- [ ] **Step 4: Keep the content hash stable**

In `Puzzle.contentHash` (`Progress.kt`), replace the trigger loop:

```kotlin
        fog?.triggers.orEmpty().forEach { trigger ->
            append(trigger.cells.joinToString(",")).append('>').append(trigger.reveal.joinToString(","))
            if (trigger.requiresReveal) append(">revealed")
            append('\n')
        }
```

- [ ] **Step 5: Run the tests to verify they pass**

Run: `./gradlew :engine:test --tests 'dev.connie.sudoku.FogTriggerTest' --tests 'dev.connie.sudoku.ProgressTest'`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add engine/src/main/kotlin/dev/connie/sudoku/model/Puzzle.kt engine/src/main/kotlin/dev/connie/sudoku/progress/Progress.kt engine/src/test/kotlin/dev/connie/sudoku/FogTriggerTest.kt
git commit -m "Add an opt-in requiresReveal flag to fog triggers"
```

## Task 3: Fixpoint evaluation in `visibleFog`, made public

**Files:**
- Modify: `engine/src/main/kotlin/dev/connie/sudoku/state/PlayState.kt:668-706`
- Modify: `engine/src/test/kotlin/dev/connie/sudoku/FogTriggerTest.kt`

**Interfaces:**
- Produces: `fun visibleFog(puzzle: Puzzle, grid: Grid, values: List<Int>): List<Boolean>` (public, same package `dev.connie.sudoku.state`).

Grid of `classic-4`, row-major index = (row − 1) × 4 + (col − 1):

```
1 2 3 4
3 4 1 2
2 1 4 3
4 3 2 1
```

Tests use a copy with no givens, so only `lights` and entered digits decide visibility.

- [ ] **Step 1: Write the failing tests**

Append to `FogTriggerTest.kt` (add imports `dev.connie.sudoku.engine.load`, `dev.connie.sudoku.state.PlayState`):

```kotlin
    private val blank = base.copy(givens = emptyMap())

    private fun shown(puzzle: dev.connie.sudoku.model.Puzzle, state: PlayState, address: String) =
        state.showsCell(puzzle, puzzle.load().grid.indexOf(address))

    @Test
    fun delayedTriggerWaitsUntilItsCellIsUncovered() {
        val puzzle = blank.copy(
            fog = Fog(
                lights = listOf("r1c1"),
                triggers = listOf(
                    FogTrigger(listOf("r4c4"), listOf("r4c4"), requiresReveal = true),
                    FogTrigger(listOf("r4c4"), listOf("r1c4"), requiresReveal = true),
                ),
            ),
        )
        val loaded = puzzle.load()
        val hidden = PlayState.start(puzzle).enterDigit(loaded, loaded.grid.indexOf("r4c4"), 1)
        assertFalse(shown(puzzle, hidden, "r4c4"))
        assertFalse(shown(puzzle, hidden, "r1c4"))
    }

    @Test
    fun delayedTriggerFiresOnceItsCellIsUncoveredAndCascades() {
        val puzzle = blank.copy(
            fog = Fog(
                lights = listOf("r1c1"),
                triggers = listOf(
                    // r1c1 correct and lit reveals r4c4.
                    FogTrigger(listOf("r1c1"), listOf("r4c4")),
                    // r4c4's reveal waits until r4c4 itself is uncovered.
                    FogTrigger(listOf("r4c4"), listOf("r3c3"), requiresReveal = true),
                    // r3c3 correct and uncovered reveals r1c4: the second step of the cascade.
                    FogTrigger(listOf("r3c3"), listOf("r1c4"), requiresReveal = true),
                ),
            ),
        )
        val loaded = puzzle.load()
        var state = PlayState.start(puzzle)
        state = state.enterDigit(loaded, loaded.grid.indexOf("r4c4"), 1)
        state = state.enterDigit(loaded, loaded.grid.indexOf("r3c3"), 4)
        assertFalse(shown(puzzle, state, "r4c4"))
        state = state.enterDigit(loaded, loaded.grid.indexOf("r1c1"), 1)
        assertTrue(shown(puzzle, state, "r4c4"))
        assertTrue(shown(puzzle, state, "r3c3"))
        assertTrue(shown(puzzle, state, "r1c4"))
    }

    @Test
    fun removingADigitTakesDelayedRevealsBack() {
        val puzzle = blank.copy(
            fog = Fog(
                lights = listOf("r1c1"),
                triggers = listOf(
                    FogTrigger(listOf("r1c1"), listOf("r4c4")),
                    FogTrigger(listOf("r4c4"), listOf("r3c3"), requiresReveal = true),
                ),
            ),
        )
        val loaded = puzzle.load()
        var state = PlayState.start(puzzle)
        state = state.enterDigit(loaded, loaded.grid.indexOf("r4c4"), 1)
        state = state.enterDigit(loaded, loaded.grid.indexOf("r1c1"), 1)
        assertTrue(shown(puzzle, state, "r3c3"))
        val undone = state.clearCell(loaded, loaded.grid.indexOf("r1c1"))
        assertFalse(shown(puzzle, undone, "r3c3"))
    }

    @Test
    fun plainTriggerStillFiresOnACoveredCorrectCell() {
        val puzzle = blank.copy(
            fog = Fog(triggers = listOf(FogTrigger(listOf("r4c4"), listOf("r1c1")))),
        )
        val loaded = puzzle.load()
        val state = PlayState.start(puzzle).enterDigit(loaded, loaded.grid.indexOf("r4c4"), 1)
        assertTrue(shown(puzzle, state, "r1c1"))
    }
```

Check before running: in `delayedTriggerFiresOnceItsCellIsUncoveredAndCascades`, r1c1 is a light, so it is uncovered from the start; entering 1 there makes the first trigger fire. If `clearCell` is not the method that empties a cell, use the one `SclImportTest.customFogTriggerReplacesTheThreeByThree` uses.

- [ ] **Step 2: Run the tests to verify they fail**

Run: `./gradlew :engine:test --tests 'dev.connie.sudoku.FogTriggerTest'`
Expected: FAIL in `delayedTriggerWaitsUntilItsCellIsUncovered` (r4c4 and r1c4 are revealed today) and in the cascade test.

- [ ] **Step 3: Implement fixpoint evaluation and make the function public**

Replace `visibleFog` in `PlayState.kt`:

```kotlin
/**
 * SudokuPad fog visibility for [values]. Lights start clear. With no triggers, every
 * cell that already matches the solution also clears the 3×3 around it, including
 * givens. Triggers replace that 3×3 and reveal only their listed cells. A trigger
 * with [FogTrigger.requiresReveal] also waits until every cell in its [FogTrigger.cells]
 * is uncovered. Triggers are re-checked until nothing new is revealed, so one reveal
 * can set off the next.
 */
fun visibleFog(puzzle: Puzzle, grid: Grid, values: List<Int>): List<Boolean> {
    val fog = puzzle.fog ?: return emptyList()
    val revealed = BooleanArray(grid.cellCount)
    for (light in fog.lights) {
        val index = runCatching { grid.indexOf(light) }.getOrNull() ?: continue
        revealed[index] = true
    }
    val solution = puzzle.solution
    if (fog.triggers.isNotEmpty()) {
        if (solution != null) {
            fun indexOf(address: String): Int? = runCatching { grid.indexOf(address) }.getOrNull()
            fun correct(address: String): Boolean {
                val index = indexOf(address) ?: return false
                val expected = solution.getOrNull(index) ?: return false
                return expected != EMPTY && values.getOrNull(index) == expected
            }
            val fired = BooleanArray(fog.triggers.size)
            var changed = true
            while (changed) {
                changed = false
                fog.triggers.forEachIndexed { t, trigger ->
                    if (fired[t]) return@forEachIndexed
                    val ready = trigger.cells.all { address ->
                        correct(address) && (!trigger.requiresReveal || indexOf(address)?.let { revealed[it] } == true)
                    }
                    if (!ready) return@forEachIndexed
                    fired[t] = true
                    for (address in trigger.reveal) {
                        val index = indexOf(address) ?: continue
                        if (!revealed[index]) {
                            revealed[index] = true
                            changed = true
                        }
                    }
                }
            }
        }
    } else if (solution != null) {
        for (index in values.indices) {
            val expected = solution.getOrNull(index) ?: continue
            if (expected == EMPTY || values.getOrNull(index) != expected) continue
            revealed[index] = true
            for (neighbor in grid.king(index)) revealed[neighbor] = true
        }
    }
    return revealed.toList()
}
```

A trigger whose reveal adds nothing new does not set `changed`, so the loop ends. With no `requiresReveal` trigger, readiness never depends on `revealed`, so every trigger that can fire does so in the first pass.

- [ ] **Step 4: Run the new tests and the golden test**

Run: `./gradlew :engine:test --tests 'dev.connie.sudoku.FogTriggerTest' --tests 'dev.connie.sudoku.FogGoldenTest' --tests 'dev.connie.sudoku.SclImportTest' --tests 'dev.connie.sudoku.CatalogTest'`
Expected: PASS, including `visibilityMatchesTodaysRulesOnEveryCatalogFogPuzzle`.

- [ ] **Step 5: Confirm the generator still builds against the engine**

Run: `./gradlew :generator:test`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add engine/src/main/kotlin/dev/connie/sudoku/state/PlayState.kt engine/src/test/kotlin/dev/connie/sudoku/FogTriggerTest.kt
git commit -m "Evaluate fog triggers to a fixpoint and support delayed triggers"
```

## Task 4: Covered givens stay hidden

**Files:**
- Modify: `engine/src/test/kotlin/dev/connie/sudoku/FogTriggerTest.kt`

**Interfaces:**
- Consumes: `PlayState.showsCell(puzzle: Puzzle, index: Int)`, which the app's board drawing uses (`MainActivity.kt`, `fun visible(index: Int) = play.showsCell(loaded.puzzle, index)`) to decide whether a cell is fogged. A cell that `showsCell` reports hidden is not drawn, given or not.

- [ ] **Step 1: Write the test**

Append to `FogTriggerTest.kt`:

```kotlin
    @Test
    fun coveredGivenIsNotShownAndDelayedGivenDoesNotOpenTheFog() {
        val puzzle = base.copy(
            givens = mapOf("r4c4" to 1),
            fog = Fog(
                lights = listOf("r1c1"),
                triggers = listOf(
                    FogTrigger(listOf("r1c2"), listOf("r1c2")),
                    FogTrigger(listOf("r4c4"), listOf("r4c3", "r3c4"), requiresReveal = true),
                ),
            ),
        )
        val state = PlayState.start(puzzle)
        assertFalse(shown(puzzle, state, "r4c4"))
        assertFalse(shown(puzzle, state, "r4c3"))
        assertFalse(shown(puzzle, state, "r3c4"))
    }

    @Test
    fun plainTriggerOnAGivenStillFiresAtTheStart() {
        val puzzle = base.copy(
            givens = mapOf("r4c4" to 1),
            fog = Fog(
                lights = listOf("r1c1"),
                triggers = listOf(FogTrigger(listOf("r4c4"), listOf("r4c3"))),
            ),
        )
        assertTrue(shown(puzzle, PlayState.start(puzzle), "r4c3"))
    }
```

- [ ] **Step 2: Run the tests**

Run: `./gradlew :engine:test --tests 'dev.connie.sudoku.FogTriggerTest'`
Expected: PASS. If `coveredGivenIsNotShownAndDelayedGivenDoesNotOpenTheFog` fails, the app shows or uses covered givens; stop and report instead of changing drawing code.

- [ ] **Step 3: Commit**

```bash
git add engine/src/test/kotlin/dev/connie/sudoku/FogTriggerTest.kt
git commit -m "Test that covered givens stay hidden and delayed givens do not open fog"
```

## Task 5: Full verification

- [ ] **Step 1: Run every test**

```bash
source /workspace/android-env.sh
./gradlew test 2>&1 | tail -5
```

Expected: `BUILD SUCCESSFUL`, including `:engine:test`, `:generator:test` and the app module's tests.

- [ ] **Step 2: Check that no existing puzzle file changes**

```bash
git status --short
git diff main --stat
```

Expected: only the files listed in "File structure" changed. No catalog or sample puzzle JSON is modified.

- [ ] **Step 3: Push and open a pull request**

```bash
git push -u origin cursor/phase1-fog-triggers
gh pr create --base main --title "Fog: delayed triggers that wait until their cells are uncovered" --body "Phase 1 of the designed solve path generator (docs/superpowers/specs/2026-12-13-designed-solve-path-generator-design.md). Adds opt-in requiresReveal on FogTrigger, fixpoint trigger evaluation, public visibleFog, and a golden test that existing fog puzzles are unchanged."
```

Do not merge.
