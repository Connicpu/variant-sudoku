package dev.connie.sudoku.generator

/**
 * A catalog recipe built along its solve path by [Builder]. Designed recipes are the generated
 * puzzles the daily routine adds (through tools/add-designed.sh); [base] supplies the rules,
 * clue limits and title nouns, [profile] the difficulty, [maxClues] an optional cap on
 * finished clues after pruning, and [thermoCellsByTier] optional per-tier thermometer length
 * overrides applied when `--tier` targets a difficulty tier.
 */
data class DesignedRecipe(
    val name: String,
    val base: Recipe,
    val profile: DifficultyProfile = Difficulty.DesignedEasy,
    val maxClues: Int? = null,
    val thermoCellsByTier: Map<DesignedTier, IntRange> = emptyMap(),
) {
    /**
     * Returns [base] adjusted for a requested [tier], or [base] unchanged when [tier] is null
     * or this recipe has no override for [tier].
     */
    fun baseFor(tier: DesignedTier?): Recipe {
        val cells = tier?.let { thermoCellsByTier[it] } ?: return base
        return base.copy(thermoCells = cells)
    }
}

object DesignedRecipes {
    val all: List<DesignedRecipe> = listOf(
        DesignedRecipe(
            name = "designed-thermo",
            base = Recipes.byName("thermo").copy(
                thermoCells = 4..7,
                thermoMaxTurns = 2,
                preferLongThermos = true,
            ),
            maxClues = 11,
            thermoCellsByTier = mapOf(
                DesignedTier.Breezy to 5..7,
                DesignedTier.Moderate to 5..7,
                DesignedTier.Tricky to 4..7,
                DesignedTier.Chewy to 3..7,
            ),
        ),
        DesignedRecipe(
            name = "designed-knight-long-thermo",
            base = Recipes.byName("knight-long-thermo").copy(
                minGivens = 0,
                maxGivens = 0,
            ),
        ),
        DesignedRecipe("designed-knight-arrow", Recipes.byName("knight-arrow")),
        DesignedRecipe("designed-fog-thermo", Recipes.byName("fog-thermo")),
    )

    fun byName(name: String): DesignedRecipe =
        all.firstOrNull { it.name == name } ?: throw IllegalArgumentException("Unknown designed recipe " + name + ". Known: " + all.joinToString { it.name })
}
