package dev.connie.sudoku.generator

/**
 * A catalog recipe built along its solve path by [Builder]. Designed recipes are the generated
 * puzzles the daily routine adds (through tools/add-designed.sh); [base] supplies the rules,
 * clue limits and title nouns, and [profile] the difficulty.
 */
data class DesignedRecipe(
    val name: String,
    val base: Recipe,
    val profile: DifficultyProfile = Difficulty.DesignedEasy,
)

object DesignedRecipes {
    val all: List<DesignedRecipe> = listOf(
        DesignedRecipe("designed-thermo", Recipes.byName("thermo")),
        DesignedRecipe("designed-knight-long-thermo", Recipes.byName("knight-long-thermo")),
        DesignedRecipe("designed-knight-arrow", Recipes.byName("knight-arrow")),
        DesignedRecipe("designed-fog-thermo", Recipes.byName("fog-thermo")),
    )

    fun byName(name: String): DesignedRecipe =
        all.firstOrNull { it.name == name } ?: throw IllegalArgumentException("Unknown designed recipe " + name + ". Known: " + all.joinToString { it.name })
}
