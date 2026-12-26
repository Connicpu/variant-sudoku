package dev.connie.sudoku.generator

/**
 * A catalog recipe built along its solve path by [Builder]. Designed recipes are the generated
 * puzzles the daily routine adds (through tools/add-designed.sh); [base] supplies the rules,
 * clue limits and title nouns, [profile] the difficulty, and [maxClues] an optional cap on
 * finished clues after pruning.
 */
data class DesignedRecipe(
    val name: String,
    val base: Recipe,
    val profile: DifficultyProfile = Difficulty.DesignedEasy,
    val maxClues: Int? = null,
)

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
