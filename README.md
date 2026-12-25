# Variant Sudoku

A Kotlin framework for variant sudoku, aimed at the range of puzzles featured on Cracking the Cryptic and shared as SudokuPad or f-puzzles links.

The rules engine is a Kotlin Multiplatform library. Shared puzzle logic, including the importer, lives in `commonMain`. The JVM target keeps the catalog command-line tools and the file catalog writer. File progress, SHA-256, and raw deflate call the JDK on JVM and Android, which is what the generator and the engine tests run. Wasm uses the same raw-deflate format through a Kotlin inflater. Android and wasmJs compile the shared logic. The Android app is a thin shell around a Compose Multiplatform UI, and the same UI runs in the browser from static files at `/play/`. It draws the grid (regions, thermos, arrows, cages, kropki dots, outside clues, pencil marks) and accepts digits. The description and the Rules list under it fold into one row, and the grid uses the height that frees. That row stays as it was left, including after another puzzle is opened. The Rules list names each constraint that is actually attached, including the standard houses and fog, with a one-line definition of the variant that puzzle uses. A short list stays open. A long one can be folded. The grid stays on the cream theme when the phone is in night mode. An author cell shade fills the whole cell first, in the colour on the feature. A selected cell is a soft blue wash, a peer is a warm grey, a same-digit cell is a pale lilac, a center-mark match is a soft sage, and a conflict is peach. Lines, cages, arrows, and the other features are painted over those washes, and a thin outline in the same hue marks selection, same-digit cells, and conflicts. On fog the outline is a light tint of that hue and the cell is not filled. Fog covers unrevealed cells after the features. Digits and pencil marks are drawn last, including on fog. Bundled samples are always available. A home-server catalog can add puzzles without reinstalling. There are no ads and no analytics. The only network use is that optional catalog.

The launcher icon is an adaptive icon. Its background is the app's green field. Its foreground is a cream 3×3 grid with the digits 1–9, one per cell, in reading order. The grid sits inside the 66dp safe zone of the 108dp canvas, and the grid lines are thinner than the digits. A monochrome layer repeats that grid in a single opaque color on a transparent ground, for Android 13 themed icons.

## Layout

```
engine/     Puzzle model, rules, importer, solver, samples, catalog tool.
            Kotlin Multiplatform. commonMain is the shared logic, including the
            importer. jvmMain holds the catalog CLI. File progress, SHA-256, and
            raw deflate call the JDK on JVM and Android. Wasm inflates the same
            streams in Kotlin.
shared/     Compose Multiplatform UI. Android is the phone app. wasmJs is the
            browser app: it loads the catalog from the same origin, keeps settings
            and solve progress in localStorage, and draws digits on the canvas.
            Depends on :engine.
app/        Android application. Application id dev.connie.sudoku. Depends on :shared.
generator/  Procedural puzzle generator (Kotlin/JVM, depends on :engine). See generator/README.md.
catalog/    Static files to host: index.json and puzzles/<id>.json.
```

Packages inside `engine`:

| Package | Role |
| --- | --- |
| `model` | `Puzzle`, geometric `Feature`s, and serializable `ConstraintSpec`s. No rule behaviour. |
| `grid` | Parsed geometry, digit masks, and the candidate grid a rule mutates. |
| `rules` | One class per variant, plus `ConstraintRegistry`. |
| `engine` | `LoadedPuzzle`, which binds a puzzle to its rules. |
| `state` | `PlayState`: digits, corner and centre pencil marks, colours, undo, timer. |
| `io` | JSON codec, lz-string decompression, f-puzzles and SudokuPad import. |
| `solver` | Backtracking search that calls the same rules. |
| `samples` | Six bundled puzzles with known solutions. |
| `catalog` | Static catalog model and the import tool. |

A drawing and a rule are different objects. A thermometer line can be drawn without enforcing the increase, and an anti-knight rule can be declared with nothing on the grid. The importer usually emits both: a feature for the pen, and a constraint for the logic. f-puzzles names its rules in fields. SudokuPad SCL often does not, so that importer reads the rules text and only enforces a drawing when the text names it. A rule the embedded solution would break is left as a drawing.

## Adding a variant

1. Add a `@Serializable` subtype of `ConstraintSpec` in `model/ConstraintSpec.kt`, with a `@SerialName` that is the JSON `type`.
2. Implement `Constraint` (`validate` and `eliminate`).
3. Add a branch in `ConstraintRegistry`. Both `when` expressions are exhaustive, so a new spec does not compile until it is registered.

Nothing else has to change. `LoadedPuzzle` and `Solver` walk the registry. If the rule also has a new drawing, add a `Feature` subtype; the grid painter switches on features, not on rules.

`validate` should report a conflict only when the filled digits already make the rule impossible, so an unfinished grid stays quiet. `eliminate` may delete candidates. A deletion must be sound: that digit cannot occur in any completion of this rule. Skipping a deletion is fine; the solver will branch.

```kotlin
class GermanWhisperConstraint(...) : Constraint {
    override fun validate(board: BoardView): List<Conflict> { /* adjacent gap already too small */ }
    override fun eliminate(state: SolveState) { /* drop digits with no legal neighbour */ }
}
```

## Puzzle format

Version 1 JSON. `type` discriminates features and constraints. Omitted fields use their defaults (`version` defaults to 1). Cell addresses are 1-indexed, `r1c1` at the top left. An empty solution cell is `-1`. Digits are an explicit list (normally `1..n`) and may include `0`; at most 62 symbols.

`regions` omitted means "use the regular boxes". An empty list means no region borders. `boxRows` / `boxCols` describe the boxes used by `boxes` and `disjoint-groups`. On a square grid with neither regions nor a box size, the usual factorization is assumed: 9 is 3×3, 6 is 2×3, 8 is 2×4, other squares are √n × √n. A 6×6 with 3×2 boxes sets the box size explicitly.

```json
{
  "id": "thermo-4",
  "title": "Short thermos",
  "author": "Variant Sudoku",
  "rules": "Standard 4×4 sudoku. Digits on a thermometer increase from the bulb.",
  "rows": 4,
  "cols": 4,
  "digits": [1, 2, 3, 4],
  "boxRows": 2,
  "boxCols": 2,
  "givens": { "r2c1": 3, "r4c1": 4, "r3c4": 3 },
  "solution": [1, 2, 3, 4, 3, 4, 1, 2, 2, 1, 4, 3, 4, 3, 2, 1],
  "features": [
    { "type": "line", "id": "thermo-0", "cells": ["r1c1", "r1c2", "r1c3", "r1c4"], "style": "thermometer", "color": "#b0b7c3" }
  ],
  "constraints": [
    { "type": "rows" },
    { "type": "columns" },
    { "type": "boxes" },
    { "type": "thermometer", "lines": [["r1c1", "r1c2", "r1c3", "r1c4"]] }
  ]
}
```

Other fields worth knowing:

- `entered`, `startingCornerMarks`, `startingCenterMarks`, `startingColors` seed a resumed session. Givens cannot be edited.
- `notes` holds importer warnings.
- `features` of type `raw` keep an f-puzzles object the importer does not understand (`source` plus the original JSON).
- A kropki edge is either `["r1c1","r1c2"]` or `{"cells":["r1c1","r1c2"],"value":2}`.

Constraint `type` values:

| type | Meaning |
| --- | --- |
| `rows`, `columns`, `boxes`, `regions` | The house rules. Irregular sudoku uses `regions` instead of `boxes`. |
| `killer` | `cages: [{cells, sum, op, contains}]`. Digits do not repeat unless `unique` is false. `op` is `=`, `>`, `>=`, `<`, `<=`, or `!=` and compares the cage with `sum`. `contains` lists digits that must each appear at least once. A missing sum is distinctness only. |
| `thermometer` | Bulb is the first cell. Strictly increasing, or non-decreasing when `slow` is true. |
| `arrow` | `arrows: [{bulb, lines}]`. Shaft cells outside the bulb sum to the bulb. One bulb cell is that digit. A pill reads its cells in order as a multi-digit number, so 1 then 2 is 12, not 3. The grid draws that pill as one capsule, and the shaft leaves the capsule edge beside the first shaft cell. Several shafts on one arrow add together. Separate arrows on the same bulb each sum to it. |
| `german-whisper`, `dutch-whisper`, `whisper` | Adjacent cells on the line differ by at least `minDifference` (5, 4, or whatever `whisper` is given). |
| `renban` | The line is a set of consecutive digits, any order, no repeats. |
| `zipper` | On an odd-length line, cells the same distance from the centre sum to the centre digit. On an even-length line, every equidistant pair, including the two middle cells, sums to one common total. |
| `nabner` | No two cells on the line differ by 1. A digit may repeat when the other rules allow it. |
| `parity-line` | Adjacent cells on the line alternate odd and even. Separate from `parity`, which marks individual even and odd cells. |
| `region-sum` | Each contiguous run of the line inside one region has the same sum. |
| `palindrome` | The line reads the same forwards and backwards. With `counting: true`, each digit on the line also appears that many times, so a 2 on the line occurs twice. |
| `between` | Interior cells lie strictly between the two endpoints. |
| `entropic` | Every three adjacent cells use three different bands. Bands default to three contiguous slices of the digit set (1–3, 4–6, 7–9 on a 9). |
| `modular` | Every three adjacent cells have three different residues mod 3. |
| `kropki` | White dots are an exact difference (default 1). Black dots are an exact ratio (default 2). `negativeWhite` / `negativeBlack` forbid that relation on every other orthogonal edge. |
| `xv` | X sums to `xSum` (10), V sums to `vSum` (5). `negative` forbids both sums on unmarked orthogonal edges. `forbiddenSums` adds further totals, such as 15, that unmarked edges cannot make. |
| `negative-sum` | Every orthogonal edge, except pairs listed in `except`, is forbidden from summing to any value in `sums`. `{ "type": "negative-sum", "sums": [3] }` means no adjacent pair sums to 3. A rule such as "no two adjacent cells sum to 9" is this constraint. |
| `consecutive` | Marked edges differ by 1. `negative` forbids that on every other orthogonal edge. |
| `nonconsecutive` | No two orthogonally adjacent cells differ by 1. An empty `cells` list covers the whole grid. A list limits the rule to pairs whose both cells are in it. |
| `inequality` | Each pair is `[smaller, larger]`. The grid draws a chevron on the shared border: the point faces the smaller cell and the open side faces the larger cell. |
| `anti-knight`, `anti-king` | Equal digits cannot be a knight move or a king move apart. Anti-king can be limited to a set of digits, so only those digits are forbidden from touching. |
| `anti-bishop`, `anti-queen` | Equal digits cannot repeat on a diagonal of any length. Anti-queen is that bishop rule; it can be limited to a set of digits, often only 9. |
| `diagonal` | `which` is `main` (top-left to bottom-right), `anti`, or `both`. |
| `disjoint-groups` | Cells in the same position within each box are a house. Needs a regular box size. |
| `sandwich` | Outside clue. Digits strictly between the lowest and highest digit (1 and 9 on a standard grid) sum to the clue. |
| `little-killer` | The listed diagonal sums to the clue. |
| `x-sum` | From that side, if the first digit is X, the first X cells sum to the clue. |
| `skyscraper` | Count of buildings visible from that side. Taller than everything in front. |
| `quadruple` | The listed digits appear at least that many times in the cells. Other digits may appear too. |
| `parity` | `even` and `odd` cells. |
| `min-max` | A minimum is smaller than every orthogonal neighbour. A maximum is larger. |
| `extra-region` | Extra all-different groups. |
| `clone` | Corresponding cells of two regions are equal. |
| `dutch-flat-mates` | Every `digit` has `above` directly above it or `below` directly below it, or both. Omitted values use the digit set: the upper median, the minimum, and the maximum. On 1–9 that is 5, 1, and 9. |
| `cell-sum` | `groups: [{cells, sum}]`. Each listed set of cells sums to `sum`. Repeats are allowed, so a region perimeter or any other named set can carry a total. |
| `pseudoku` | Each house in `houses` (`rows`, `columns`, `boxes`) contains exactly one repeated digit: one value appears twice, and no value appears more than twice. A finished house is not all-different. |

Feature `type` values: `line` (styles include `plain`, `thermometer`, `whisper`, `renban`, `region-sum`, `palindrome`, `between`, `entropic`, `modular`, `zipper`, `nabner`, `parity-line`), `arrow`, `cage`, `edge` (`kropki-white`, `kropki-black`, `xv-x`, `xv-v`, `consecutive`, `inequality`), `corner`, `outside`, `cell-mark` (`circle`, `square`, `dot`, `min`, `max`), `cell-shade`, `highlight`, `label`, `shape`, `raw`. A zipper line is drawn thin, with a short tooth at the middle of each segment. Nabner lines are rust and parity lines are rose. Like the other lines, they are clipped to cells the fog has revealed, and a broken line lights the cells named by its conflict. A cell-mark square is a filled grey square. A circle on an odd or even cell is a filled grey circle. A one-cell circle with no fill, or a pure white fill, is an open ring: the paper shows inside, a dark line rings it at about four-fifths of the cell, and it is drawn over the lines. It is not an open ring on a thermometer bulb. A light grey circle such as `#CFCFCF` is that open ring only when it sits on the first or last cell of a between line; a thermometer bulb in that grey stays filled. A coloured fill stays filled. A circle that matches an arrow bulb is the arrow's own bulb. The filled marks sit under the lines and the digits. A thermometer still ends in its filled bulb. A `cell-shade` lists the cells that share one `fill` and paints a lighter tint of that colour across each whole cell, under the lines, the highlights, and the digits. The stored fill is unchanged. A feature type this build does not know is left out.

Outside clues use `side` (`top`, `bottom`, `left`, `right`) and a 0-based `index`. Little killers also carry `direction` (`DR`, `DL`, `UR`, `UL`) and `start`. The sum sits in that margin cell, beside a short arrow whose line runs through the first cell of the diagonal. Only a side that has a clue gives up space for it. A cage feature draws `label` when it is set, and otherwise draws `total`, so a comparison cage can show `>3` or a contained digit.

`PlayState` is a second JSON document: values, corner marks, centre marks, colours, letter labels, undo snapshots, and a timer. Letters are A–I. The 1–9 / A–I switch is the last chip on the same row as the digit, corner, centre, and colour modes, and letters are entered with those modes. Selecting a cell that shows a letter highlights the other visible cells with that letter, and a second tap selects them. Placing a letter clears that letter from the pencil marks of cells it sees. A letter key dims once the letter has been placed once in every row. They are kept when a digit is placed in the cell, hidden while that digit is showing, and they are not part of the solution. A placed letter or a letter pencil mark marks the puzzle in progress, the same way a digit pencil mark does, and clearing them returns the puzzle to not started. They do not count toward solved. The same letter twice in a row, column, box, or other no-repeat rule is marked as a conflict. A letter and a digit do not conflict. `elapsedMillis` is the accumulated time. While `timerRunning` is true, the displayed time adds `now - timerAnchorEpochMillis`. On the play screen the clock is one line, `mm:ss` until an hour and `h:mm:ss` after, beside Pause, Undo, and Redo. `freeze` bakes that in for a save. Undo stores full board snapshots (capped at 200). Entering a digit clears that cell's pencil marks. In Digit mode one selected cell places or clears the digit. Several selected cells receive that digit when no two of them share a box or irregular region; if two share a region, the digit is toggled as a corner mark. Clear follows the same split. Each of those edits is one undo step. Givens are rejected by the edit functions. A corner mark and a centre mark are drawn in the conflict red when a cell they see already holds that digit. On a fog puzzle these read only cells the player can see: a cell still under fog counts as empty for conflicts, red pencil marks, same-digit highlighting, and a double tap, so a given hidden by fog never shows through. A digit key does not dim because of a hidden given; a digit typed under fog still counts toward it. Once fog lifts from a cell, its digit counts again.

Selecting a cell in a killer cage with an exact sum of distinct digits shows a compact Σ button on the clock row, beside Pause, Undo, and Redo. That row stays one line and scrolls sideways when the labels need more room. The popup lists every combination of that size that adds to the sum. A combination is grey when the digits the player can currently see already rule it out; a digit still covered by fog does not count. Tapping a combination that is still possible strikes it through. Strikes are saved with the puzzle, cleared when the puzzle is restarted, and do not count as progress or toward the solution. Cages without an exact sum of distinct digits do not show the button.

A puzzle file may also carry `source` (same values as the index row: `generated` or `human`, omitted meaning hand-set) and, for a generated puzzle, `generator`: `{"tool", "recipe", "seed", "grade", "rounds"}`, which records how it was made. A designed puzzle may also carry `buildTrace`: the beats that add each clue or given and the deductions those beats unlock, used by the "How it was built" replay after the puzzle is solved. The trace is omitted when absent and is not part of the content hash that names a saved session.

## Importing f-puzzles and SudokuPad

`PuzzleImporter.import` accepts:

- This project's JSON.
- An f-puzzles JSON object (`size` + `grid`), including the fields documented by the community `fpuzzles-data` types: thermos, arrows, killer cages, kropki (`difference` / `ratio`), XV, whispers, renban, zipper lines, nabner lines, parity lines, region-sum, palindrome, between, entropic, modular, sandwich, little killer, X-sum, skyscraper, quadruples, odd/even, min/max, diagonals, anti-knight, anti-king, anti-bishop, anti-queen, disjoint groups, extra regions, clones, cosmetic lines, circles, rectangles, and text.
- The same payload compressed the way f-puzzles and SudokuPad compress it: lz-string `compressToBase64` (the `?load=` and `?puzzleid=fpuzzles…` links) or `compressToEncodedURIComponent`. Raw-deflate base64 is accepted as a fallback.
- SudokuPad's own SCL payload, either compressed (`scl` + lz-string) or as the compact object the puzzle API returns. That import keeps cells, regions, cages and their totals, lines, arrows, circles, rectangles, kropki and XV marks, underlays, in-cell text, fog lights, and custom fog triggers. Fog lights may be written `foglight: r1c1,r2c2` or as a compact run such as `r3c3r2c7`. Title, author, rules, and an embedded solution come from `metadata` or from cage notes. A rule is guessed from that text, from catalog `--tag` values, and from line colour and thermo bulbs, including lines whose tips stop off a cell centre and arrow circles drawn underneath the grid. A guessed rule is dropped when the embedded solution breaks it. Little killers, diagonals, sandwich clues, negative kropki, and cages that allow repeats are recognised from the usual wording. When regions leave a margin, row and column houses cover only the cells that belong to a region. Rows and columns still apply when regions leave some cells uncovered, and a house the solution breaks is not enforced. f-puzzles `triggereffect` fog links are imported too.
- A SudokuPad cells object (`cells` plus optional `metadata`, `cages`, `lines`, `arrows`). Lines in that older object are drawn and not assigned a rule.

`diagonal+` is the main diagonal (`r == c`). `diagonal-` is the other one. A `whispers` value of 5 becomes a German whisper, 4 a Dutch whisper, and anything else a generic whisper with that minimum gap. `nonconsecutive`, and `"difference"` / `"ratio"` / `"xv"` inside `negative`, become the negative forms. Cages with a non-numeric label stay as drawings. `fromConstraint` cages are drawings of a rule that already has its own entry.

Fog of war is part of the puzzle and the play session. `fog.lights` (f-puzzles `foglight`, or the complement of `fogofwar`) start visible; every other cell is covered. With no `fog.triggers`, a correct digit clears the 3×3 around that cell, and deleting it puts the fog back unless another correct digit still covers the cell. `fog.triggers` are SudokuPad's custom reveals: each `{cells, reveal}` uncovers `reveal` once every cell in `cells` matches the solution, and those triggers replace the 3×3. A trigger with `requiresReveal: true` also waits until every cell in `cells` is uncovered, so a given under fog stays hidden, and clears nothing, until something else uncovers it. Triggers are checked again after each reveal, so one reveal can set off the next. The flag is off when it is left out; SudokuPad and f-puzzles imports never set it. A covered given is not drawn. The app draws covered cells as fog and still lets you select one and type. A highlighted fog cell keeps the fog fill and shows a light outline in the highlight hue. A puzzle with no `solution` can show the cover, but digits cannot lift it.

A puzzle is completed when its grid matches `solution`, including cells the solution leaves empty (`-1`). Those cells have to stay empty. If there is no solution, completion still means a full grid that passes the rules.

f-puzzles `zipperline` and `nabner` become zipper and nabner lines. `parityline` and `oddevenline` become parity lines. SudokuPad lines become those rules when the rules text or a catalog tag names zipper, nabner, or a parity line. Anything else (indexers, lockout, …) is stored as a `raw` feature and mentioned in `notes`, and the rules text is kept. The grid can still draw a raw polyline. Those rules are not enforced yet.

A SudokuPad short link such as `https://sudokupad.app/abc123` only names a puzzle on their server. The importer does not fetch it. Paste the f-puzzles JSON, or a link that actually contains `?load=` or `?puzzleid=fpuzzles`.

## Bundled samples

`SamplePuzzles` includes a classic 4×4, a classic 9×9, an irregular 4×4, a killer 4×4, a thermometer 4×4, and a 6×6 that combines a thermometer, an arrow, kropki dots, parity, and a cage. Tests check that each known solution validates, that a corrupted grid does not, and that the two classic puzzles have a single solution under the solver.

## Puzzle catalog

Puzzles can be added by dropping files on any static web server (nginx, Caddy, or a k3s pod behind Tailscale). The app never posts data. It only reads two paths:

| Request | Body |
| --- | --- |
| `GET /index.json` | Catalog listing. |
| `GET /puzzles/<id>.json` | One puzzle in the internal format above. |

`<id>` is the puzzle's `id`: letters, digits, `.`, `_`, and `-`, up to 81 characters, starting with a letter or digit.

`index.json`:

```json
{
  "version": 1,
  "updatedAt": "2026-11-30T00:00:00Z",
  "puzzles": [
    {
      "id": "thermo-4",
      "title": "Short thermos",
      "author": "Variant Sudoku",
      "tags": ["thermo", "fog-of-war"],
      "difficulty": 3,
      "rating": "3/5",
      "sourceUrl": "https://sudokupad.app/example",
      "updatedAt": "2026-11-30T00:00:00Z"
    }
  ]
}
```

`version` defaults to 1 when it is left out. `source` says who made the puzzle: `generated` for a puzzle from the generator, `human` for a hand-set one. It is omitted on hand-set rows, and a row without it is hand-set, so older catalogs need no change. `tags` use a lowercase hyphenated vocabulary (`thermo`, `killer`, `german-whispers`, `renban`, `zipper`, `nabner`, `parity-line`, `region-sum`, `arrow`, `anti-knight`, `knight-move`, `anti-king`, `king-move`, `anti-bishop`, `bishop-move`, `anti-queen`, `queen-move`, `fog-of-war`, …). `classic` is only for a puzzle with house rules and no other drawing or rule. `difficulty` is an integer from 1 (easiest) to 5. `rating` keeps the source's own words, such as `3/5` or `tough`, and is omitted when there are none. `sourceUrl` is the SudokuPad or f-puzzles link, and `videoUrl` is the video. Both are omitted when absent. `updatedAt` is ISO-8601 UTC. The top-level `updatedAt` is the newest puzzle timestamp.

`catalog/` in this repo is that layout, filled with the bundled samples. Copy its contents to the site root so `index.json` and `puzzles/<id>.json` are served from `/`. The Android app always loads the catalog from `https://sudoku.cczhome.net`. The web app loads `/index.json` and `/puzzles/<id>.json` from the host that served the page, so the same files work at `https://sudoku.cczhome.net` and at another name such as `sudoku.home.lan`. The app downloads `index.json` on launch and when the list is pulled down, so a puzzle added on the server shows up without reinstalling. The list filters are Variant, Progress, Made by (when any puzzle is generated), and Difficulty. Each section stays closed until it is opened and shows the current choice in its header, such as Progress: In progress. Whether a section is open is remembered. A puzzle matches if it has any selected tag, and, when a difficulty is selected, that exact level, and the chosen maker. A generated puzzle carries a lilac "Generated" badge beside its title. `index.json` only has to be an object with a `puzzles` array; `{"puzzles": []}` is a valid empty catalog. A gear in the title row opens Settings. That screen holds the offline download: how many puzzles are saved, the download or update button and its progress, remove, and the switch that fetches new or changed files on an unmetered connection when the app opens. That switch is on by default. Errors from a refresh or a download are shown there. The puzzle list only adds a short line when the server has puzzles the phone does not. Download all for offline saves every puzzle named by `index.json`. The download can be cancelled and continued later; files already saved stay. Remove offline data deletes the puzzle files and leaves solve progress in place. The list is whatever `index.json` names, so a puzzle that is not listed is not shown. A saved session for an unlisted puzzle is downloaded when the server has the file. A bundled sample is never requested, and a missing unlisted file is skipped. Opening a puzzle that is already on the phone does not use the network. When the network fails, the list is the saved index. Samples bundled in the app remain available either way, and a server puzzle with the same id replaces the bundled copy while the server or the saved file is present.

Solve progress stays on the phone, in the app's private files. The list keeps each puzzle's mark in memory, together with the content hash of the body it was saved against. A mark is shown only when that hash matches the body last decoded or downloaded, so a replaced puzzle does not keep the old session. Returning to the list does not open every puzzle again. A puzzle already decoded opens on its board; one that is only on disk is read off the main thread. Saves are written off the main thread, and the save started when the puzzle screen closes still finishes. Each save is named with the puzzle id and a hash of the givens, rules, fog, and solution. Opening a puzzle starts the clock from zero, or continues a saved clock from its elapsed time. A clock the player paused stays paused, and a solved puzzle stays stopped. Opening a saved session restores digits, corner and centre marks, colours, fog reveals, undo and redo, and the elapsed timer. Time the app spends closed is not added. Leaving the app pauses the clock, and coming back continues it. If the puzzle body changes, the hash no longer matches and the old session is left unused. A puzzle is in progress when the board has a digit, corner mark, centre mark, or cell colour beyond the puzzle's givens and starting marks. The clock does not count, and opening the puzzle without entering anything leaves it not started. Undoing or clearing back to that board, or restarting, drops the session. The list reads the board, so a session with nothing entered is not started. A grid that satisfies the rules is marked completed; that mark stays if the board is restarted. After a solve, a puzzle that carries a build trace shows How it was built on the solved banner. That replay starts from the empty or fog-window board, pauses when the solver is stuck, draws each clue on its own, and steps through the deductions with highlights, arrows, and pencil-mark candidates that strike out as digits are ruled out. Play, pause, step, a scrubber, and a speed toggle sit under the board; Exit returns to the solved grid. The Progress chips filter the list to in progress, completed, or not started, and the list opens on In progress when any puzzle is.

Add one puzzle with a single command. The source can be a SudokuPad short link, an f-puzzles link, a file, or the puzzle text:

```
./gradlew :engine:importCatalog --args="--out catalog --puzzle https://sudokupad.app/2ceny7avjt --difficulty 3 --rating 3/5 --tag fog-of-war,ctc --video-url https://www.youtube.com/watch?v=example"
```

A short `sudokupad.app/<id>` link is fetched from SudokuPad's public puzzle API. An f-puzzles `?load=` link, a `?puzzleid=fpuzzles…` link, and a `fpuz…` payload are decoded locally. The command converts the puzzle, checks that the rules load, checks a supplied solution, and runs the uniqueness solver. It then writes `puzzles/<id>.json` and rewrites `index.json`. An existing id is replaced.

```
0  written
1  usage error
2  the source could not be read or converted
3  the rules do not load, or a supplied solution is illegal
4  the solver finished and the puzzle has no solution, or more than one
5  --require-unique was set and the solver hit its node limit
```

`--allow-non-unique` writes a puzzle the solver has shown is not unique. `--skip-solver` skips the search. `--require-unique` refuses to write when the search stops at `--node-limit` (default 200000). `--puzzle -` reads the puzzle text from stdin.

Rebuild the sample catalog, without the solver, with:

```
./gradlew :engine:exportSampleCatalog
```

## Installing an APK

This build is for sideloading, not a store. JDK 17 or newer and an Android SDK are required (`sdk.dir` in `local.properties`, or `ANDROID_HOME`).

```
./gradlew packageApks
```

That writes:

- `dist/variant-sudoku-debug.apk` — debug signature, for day-to-day installs from this machine.
- `dist/variant-sudoku-release.apk` — the release build to keep on the phone.

The first run creates `.signing/release.keystore` and `.signing/keystore.properties` with a random local password. Neither is committed. Back up `.signing/`. Updates install over the existing app only when they are signed with that same key. If the directory is lost, the phone copy has to be uninstalled before a newly signed APK will install. Debug and release builds are signed differently, so one must be uninstalled before installing the other.

```
adb install -r dist/variant-sudoku-release.apk
```

`./gradlew :engine:test` runs the engine tests. `./gradlew :app:assembleDebug` builds only the debug APK. `./gradlew :engine:checkUnique --args="catalog/puzzles/classic-9.json"` loads one puzzle JSON file and prints how many solutions it has, stopping at 2.

## Web

The browser app is the same screen as the phone app, compiled to WebAssembly. Serve it as static files at `/play/` on the host that already serves the catalog, for example `https://sudoku.cczhome.net/play/`. A link to one puzzle is `/play/#<id>`. Opening a puzzle, settings, or the list updates the hash, and the browser Back and Forward buttons follow those addresses. Progress, the saved catalog, and the settings switches stay in `localStorage` for that host, so a reload keeps the board.

Keyboard on the play screen, in the style of SudokuPad: digits and the arrow keys enter digits and move the selection, Backspace or Delete clears, and Ctrl or Cmd with Z undoes (Ctrl+Shift+Z or Ctrl+Y redoes). Z, X, C, and V pick Digit, Corner, Center, and Color, and Space cycles Digit, Corner, Center, Color, and back to Digit, all without modifiers. Holding Shift while typing a digit enters a corner mark, and holding Ctrl or Cmd while typing a digit enters a center mark, for that key press only; the selected mode button stays as it was. While the A–I row is on, letter keys A–I enter letters, so C enters the letter C and only Z, X, and V pick modes; Shift or Ctrl with a letter enters a letter corner or center mark. The phone app has no keyboard handling.

JDK 17 or newer is enough. An Android SDK is not required for this build.

```
./gradlew packageWeb
```

That writes `dist/play/` (`index.html`, the `.wasm` and `.js` files, and the loader). Copy that directory to the site so it is served at `/play/`. Paths in the page are relative to the directory, so the folder can have another name as long as the catalog stays at the host root (`/index.json` and `/puzzles/<id>.json`).

The server has to send `Content-Type: application/wasm` for `.wasm` files. Browsers refuse to compile the module without that type, and the page then never draws. HTML stays `text/html`. A current Chrome, Edge, Firefox, or Safari can run the app (they implement WasmGC). An older browser gets a short message instead of a blank page.

The web build does not download every puzzle on its own. Opening a puzzle fetches that file. Download all in Settings still writes files into `localStorage`, which browsers limit to a few megabytes.

## Design choices

These are the calls a later puzzle is likely to bump into.

- German whispers differ by at least 5. Dutch whispers differ by at least 4. Both are the same implementation with a different default.
- A zipper of odd length uses the centre cell as the sum. A zipper of even length has no centre cell: the pairs, including the two middle cells, share one total, and that total need not be a digit on the line.
- Nabner forbids a difference of 1 between any two cells on the line, not only neighbours. It does not forbid a repeated digit.
- A parity line alternates odd and even along the line. The separate `parity` rule is the even and odd cells.
- Killer cages do not repeat digits. Set `unique` to false for a sum that allows repeats.
- An arrow's bulb is not part of the shaft sum, even when the line starts inside the bulb. Digits may repeat on an arrow unless a house forbids it.
- A quadruple clue is a minimum multiset: the digits shown must appear at least that often, and the cells may contain other digits.
- Sandwich clues sit between the smallest and largest digit in the digit set, which is 1 and 9 when the digits are 1–9.
- Negative kropki and negative XV look at orthogonal neighbours only.
- Region-sum segments are maximal contiguous runs that stay in one region. A line that leaves a region and comes back has two segments.
- Entropic bands, when not listed, split the sorted digits into three contiguous groups as evenly as possible, extras going to the earlier groups.
- Disjoint groups need a regular box tiling. An irregular grid that still has rectangular boxes keeps that box size so disjoint groups can apply.
- The solver is a teaching and checking tool: propagate with the plug-in rules, fill naked singles, claim naked pairs inside a full house, then branch on the cell with the fewest candidates. It stops after two solutions when the question is uniqueness. Skyscraper candidate deletion is shallow; the contradiction check is not. Search has a node cap.
- A counting palindrome is a palindrome whose digits equal their own counts on that line.
- Dutch flat mates look one cell up or down, not at a diagonal neighbour.
- Pseudoku replaces all-different inside the houses it names. Those cells do not see each other.
