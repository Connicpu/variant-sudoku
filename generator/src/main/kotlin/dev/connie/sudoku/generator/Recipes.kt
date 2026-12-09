package dev.connie.sudoku.generator

/**
 * What a generated puzzle is made of. Ranges are how many clues of each kind the
 * generator places. They stay on the grid; givens are what gets trimmed.
 */
data class Recipe(
    val name: String,
    val description: String,
    val globals: Set<GlobalRule> = emptySet(),
    val thermos: IntRange = 0..0,
    val arrows: IntRange = 0..0,
    val cages: IntRange = 0..0,
    val dots: IntRange = 0..0,
    val xv: IntRange = 0..0,
    val fog: Boolean = false,
    /** Shortest and longest thermometer, counting the bulb. */
    val thermoCells: IntRange = 3..6,
    /** Most direction changes allowed on one thermometer. 1 is a single bend. */
    val thermoMaxTurns: Int = 1,
    /** Try longer thermometers before shorter ones. */
    val preferLongThermos: Boolean = false,
    /** Most givens a finished puzzle may keep. */
    val maxGivens: Int,
    /** Fewest givens to leave, even when the logic would still finish with fewer. */
    val minGivens: Int = 0,
    /** Most solver rounds allowed; keeps the puzzle quick. */
    val maxRounds: Int,
    /** Title nouns, picked at random. */
    val nouns: List<String>,
)

object Recipes {
    val all: List<Recipe> = listOf(
        Recipe(
            name = "thermo",
            description = "Classic sudoku with thermometers.",
            thermos = 6..10,
            maxGivens = 20,
            maxRounds = 8,
            nouns = listOf("Thermos", "Thermometers", "Heat", "Warmth"),
        ),
        Recipe(
            name = "knight-thermo",
            description = "Anti-knight sudoku with thermometers.",
            globals = setOf(GlobalRule.AntiKnight),
            thermos = 6..8,
            maxGivens = 20,
            maxRounds = 8,
            nouns = listOf("Knights", "Knight Thermos", "Gallop", "Hot Knights"),
        ),
        Recipe(
            name = "knight-long-thermo",
            description = "Anti-knight sudoku with long, winding thermometers.",
            globals = setOf(GlobalRule.AntiKnight),
            thermos = 3..5,
            thermoCells = 6..9,
            thermoMaxTurns = 4,
            preferLongThermos = true,
            maxGivens = 22,
            minGivens = 6,
            maxRounds = 8,
            nouns = listOf("Long Knights", "Long Gallop", "Winding Knights", "Long Hot Knights"),
        ),
        Recipe(
            name = "knight",
            description = "Anti-knight sudoku with givens only.",
            globals = setOf(GlobalRule.AntiKnight),
            maxGivens = 26,
            maxRounds = 8,
            nouns = listOf("Knights", "Gallop", "Stable", "Jousting"),
        ),
        Recipe(
            name = "knight-arrow",
            description = "Anti-knight sudoku with arrows.",
            globals = setOf(GlobalRule.AntiKnight),
            arrows = 6..8,
            maxGivens = 20,
            maxRounds = 8,
            nouns = listOf("Knight Arrows", "Galloping Arrows", "Jousting Arrows"),
        ),
        Recipe(
            name = "fog-thermo",
            description = "Fog of war with thermometers; correct digits clear the fog.",
            thermos = 8..12,
            fog = true,
            maxGivens = 16,
            maxRounds = 30,
            nouns = listOf("Mist", "Fog", "Haze", "Foggy Thermos"),
        ),
        Recipe(
            name = "fog-knight",
            description = "Fog of war, anti-knight, with thermometers.",
            globals = setOf(GlobalRule.AntiKnight),
            thermos = 6..9,
            fog = true,
            maxGivens = 16,
            maxRounds = 30,
            nouns = listOf("Knights in the Mist", "Foggy Knights", "Night Ride"),
        ),
        Recipe(
            name = "arrow",
            description = "Classic sudoku with arrows.",
            arrows = 6..10,
            maxGivens = 20,
            maxRounds = 8,
            nouns = listOf("Arrows", "Quiver", "Archery", "Fletching"),
        ),
        Recipe(
            name = "king",
            description = "Anti-king sudoku with givens only.",
            globals = setOf(GlobalRule.AntiKing),
            maxGivens = 26,
            maxRounds = 8,
            nouns = listOf("Kings", "Court", "Crown", "Throne"),
        ),
        Recipe(
            name = "king-thermo",
            description = "Anti-king sudoku with thermometers.",
            globals = setOf(GlobalRule.AntiKing),
            thermos = 6..8,
            maxGivens = 22,
            maxRounds = 8,
            nouns = listOf("Royal Thermos", "King Thermos", "Warm Court", "Hot Kings"),
        ),
        Recipe(
            name = "king-arrow",
            description = "Anti-king sudoku with arrows.",
            globals = setOf(GlobalRule.AntiKing),
            arrows = 6..8,
            maxGivens = 22,
            maxRounds = 8,
            nouns = listOf("Royal Arrows", "King's Quiver", "Court Archers"),
        ),
        Recipe(
            name = "killer",
            description = "Sudoku with killer cages.",
            cages = 14..18,
            maxGivens = 18,
            maxRounds = 8,
            nouns = listOf("Cages", "Killer", "Sums", "Pens"),
        ),
        Recipe(
            name = "kropki",
            description = "Sudoku with some kropki dots (not all dots given).",
            dots = 18..24,
            maxGivens = 20,
            maxRounds = 8,
            nouns = listOf("Dots", "Kropki", "Beads", "Pearls"),
        ),
        Recipe(
            name = "xv",
            description = "Sudoku with some X and V clues (not all given).",
            xv = 16..22,
            maxGivens = 20,
            maxRounds = 8,
            nouns = listOf("Crosses", "XV", "Fives and Tens", "Roman Numerals"),
        ),
        Recipe(
            name = "adjacent-9",
            description = "No two orthogonally adjacent cells sum to 9.",
            globals = setOf(GlobalRule.Adjacent9),
            maxGivens = 30,
            maxRounds = 8,
            nouns = listOf("Nines", "Neighbours", "Borders", "Sums"),
        ),
        Recipe(
            name = "queen9",
            description = "Sudoku where the digit 9 cannot repeat on a diagonal.",
            globals = setOf(GlobalRule.Queen9),
            maxGivens = 30,
            maxRounds = 8,
            nouns = listOf("Nines", "Queens", "Diagonals", "Nein"),
        ),
        Recipe(
            name = "nonconsecutive",
            description = "Nonconsecutive sudoku with givens only.",
            globals = setOf(GlobalRule.Nonconsecutive),
            maxGivens = 20,
            maxRounds = 8,
            nouns = listOf("Gaps", "Spacing", "Elbow Room"),
        ),
    )

    fun byName(name: String): Recipe =
        all.firstOrNull { it.name == name } ?: throw IllegalArgumentException(
            "Unknown recipe '$name'. Known: ${all.joinToString { it.name }}",
        )

    val adjectives: List<String> = listOf(
        "Amber", "Quiet", "Morning", "Gentle", "Copper", "Velvet", "Paper", "Maple", "Willow",
        "Harbor", "Saffron", "Juniper", "Silver", "Meadow", "Lantern", "Cobalt", "Clover",
        "Sunday", "Pebble", "Hazel", "Orchard", "Linen", "Coral", "Cedar", "Honey", "Tidal",
        "Breezy", "Cozy", "Misty", "Sleepy",
    )
}
