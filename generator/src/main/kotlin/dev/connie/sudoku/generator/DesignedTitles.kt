package dev.connie.sudoku.generator

import kotlin.random.Random

/**
 * Generates cozy, evocative, non-repeating titles for designed puzzles using a curated
 * modifier × noun vocabulary (140 × 140 = 19,600 unique two-word titles).
 *
 * Selection tracks both exact normalized titles and per-word usage counts across the
 * existing catalog (`avoidTitles`) and any titles already assigned in the current run,
 * preferring unused pairs whose modifier and noun have been used the fewest times.
 * Falls back to three-word combinations and numbered suffixes if all two-word pairs
 * are exhausted.
 */
object DesignedTitles {
    val MODIFIERS: List<String> = listOf(
        // Colors & materials (28)
        "Amber", "Auburn", "Brass", "Bronze", "Carmine", "Celadon", "Ceramic",
        "Chalky", "Cobalt", "Copper", "Coral", "Crimson", "Ebony", "Emerald",
        "Flannel", "Gilded", "Indigo", "Ivory", "Jade", "Linen", "Mahogany",
        "Marbled", "Ochre", "Opal", "Pewter", "Russet", "Saffron", "Velvet",
        // Light, sky & weather (24)
        "Auroral", "Breezy", "Brisk", "Cloudless", "Crisp", "Dappled", "Dewy",
        "Dusky", "Frosty", "Glowing", "Hazy", "Lunar", "Misty", "Moonlit",
        "Pale", "Radiant", "Rosy", "Shaded", "Shimmering", "Snowy", "Solar",
        "Starlit", "Sunlit", "Twilight",
        // Nature & botanical (26)
        "Alder", "Alpine", "Aspen", "Birch", "Bramble", "Cedar", "Clover",
        "Cypress", "Fern", "Hazel", "Heather", "Holly", "Ivy", "Juniper",
        "Laurel", "Lichen", "Maple", "Mossy", "Oaken", "Olive", "Pine",
        "Rowan", "Sage", "Spruce", "Thistle", "Willow",
        // Texture, craft & culinary (24)
        "Braided", "Caramel", "Carved", "Cinnamon", "Clay", "Etched", "Glazed",
        "Honeyed", "Knitted", "Laced", "Mellow", "Nutmeg", "Painted", "Roasted",
        "Salted", "Satin", "Spiced", "Stitched", "Tartan", "Toasted", "Waxed",
        "Wicker", "Wooden", "Woven",
        // Mood, season, motion & time (38)
        "Autumn", "Calm", "Cozy", "Distant", "Drifting", "Early", "Evening",
        "Faded", "Gentle", "Hidden", "Hollow", "Hushed", "Lazy", "Little",
        "Lofty", "Lonesome", "Morning", "Narrow", "Nested", "Nimble", "Northern",
        "Olden", "Patient", "Peaceful", "Quiet", "Rambling", "Secret", "Serene",
        "Sheltered", "Silent", "Sleepy", "Slow", "Soft", "Southern", "Still",
        "Timeless", "Wandering", "Winding",
    )

    val NOUNS: List<String> = listOf(
        // Water & coast (22)
        "Anchorage", "Atoll", "Basin", "Bay", "Bayou", "Breakwater", "Brook",
        "Canal", "Cascade", "Cove", "Creek", "Estuary", "Fjord", "Harbor",
        "Inlet", "Lagoon", "Marsh", "Pier", "Pond", "Reef", "Shoal", "Stream",
        // Landscapes & trails (24)
        "Archway", "Bluff", "Canyon", "Clearing", "Crag", "Dell", "Dune",
        "Foothill", "Glade", "Glen", "Gorge", "Grove", "Knoll", "Meadow",
        "Moor", "Orchard", "Overlook", "Pass", "Pasture", "Ridge", "Terrace",
        "Trail", "Valley", "Wreath",
        // Buildings & cozy places (28)
        "Abbey", "Alcove", "Apothecary", "Arbor", "Atelier", "Bakery", "Barn",
        "Belfry", "Boathouse", "Bookshop", "Bridge", "Cabin", "Carousel", "Chalet",
        "Conservatory", "Cottage", "Courtyard", "Ferry", "Gazebo", "Greenhouse",
        "Hearth", "Inn", "Keep", "Lighthouse", "Mill", "Pavilion", "Teahouse",
        "Windmill",
        // Objects, crafts & curios (34)
        "Almanac", "Anvil", "Astrolabe", "Banner", "Basket", "Beacon", "Bell",
        "Bellows", "Bobbin", "Bough", "Chalice", "Chime", "Clockwork", "Compass",
        "Cradle", "Crown", "Diorama", "Emblem", "Feather", "Fiddle", "Flask",
        "Flute", "Goblet", "Harp", "Hourglass", "Inkwell", "Keepsake", "Kettle",
        "Keyhole", "Kite", "Lantern", "Locket", "Loom", "Lute",
        // More objects, curios & landmarks (32)
        "Map", "Medallion", "Mirror", "Mosaic", "Mural", "Nectar", "Oar",
        "Obelisk", "Origami", "Pagoda", "Palette", "Parcel", "Pebble", "Pendulum",
        "Pergola", "Prism", "Quill", "Quilt", "Ribbon", "Riddle", "Sailboat",
        "Satchel", "Scroll", "Shell", "Shrine", "Skiff", "Spire", "Sundial",
        "Tapestry", "Telescope", "Thimble", "Trellis",
    )

    private val WORD_SPLIT = Regex("[^a-zA-Z]+")

    /** Picks one title deterministically for [seed] given [avoidTitles]. */
    fun pick(
        seed: Long,
        avoidTitles: Collection<String> = emptyList(),
        modifiers: List<String> = MODIFIERS,
        nouns: List<String> = NOUNS,
    ): String = Pool(avoidTitles, modifiers, nouns).next(seed)

    /**
     * Stateful title pool for assigning multiple unique titles in one run without
     * re-scanning the catalog on every call. Call [next] from a single thread in
     * deterministic seed order.
     */
    class Pool(
        avoidTitles: Collection<String> = emptyList(),
        private val modifiers: List<String> = MODIFIERS,
        private val nouns: List<String> = NOUNS,
    ) {
        init {
            require(modifiers.isNotEmpty()) { "modifiers must not be empty" }
            require(nouns.isNotEmpty()) { "nouns must not be empty" }
        }

        private val usedTitles = HashSet<String>(avoidTitles.size * 2 + 16)
        private val wordCounts = HashMap<String, Int>(modifiers.size + nouns.size + 64)

        init {
            for (title in avoidTitles) record(title)
        }

        /** Records an already-existing or newly-assigned title in the pool. */
        fun record(title: String) {
            val norm = title.trim().lowercase()
            if (norm.isEmpty()) return
            usedTitles += norm
            for (word in norm.split(WORD_SPLIT)) {
                if (word.isNotEmpty()) wordCounts[word] = (wordCounts[word] ?: 0) + 1
            }
        }

        /** Picks, records, and returns the next unused title for [seed]. */
        fun next(seed: Long): String {
            val rng = Random(seed xor 0x517CC1B727220A95L)
            val mCounts = IntArray(modifiers.size) { wordCounts[modifiers[it].lowercase()] ?: 0 }
            val nCounts = IntArray(nouns.size) { wordCounts[nouns[it].lowercase()] ?: 0 }
            val mTie = IntArray(modifiers.size) { rng.nextInt() }
            val nTie = IntArray(nouns.size) { rng.nextInt() }

            val mOrder = modifiers.indices.sortedWith(compareBy<Int>({ mCounts[it] }, { mTie[it] }))
            val nOrder = nouns.indices.sortedWith(compareBy<Int>({ nCounts[it] }, { nTie[it] }))

            // Fast path: the globally least-used modifier + noun pair is unused.
            val firstM = mOrder[0]
            val firstN = nOrder[0]
            val firstCandidate = "${modifiers[firstM]} ${nouns[firstN]}"
            if (firstCandidate.lowercase() !in usedTitles) {
                record(firstCandidate)
                return firstCandidate
            }

            // General 2-word search: minimum (mCount + nCount), then minimum max(mCount, nCount),
            // then deterministic tie-breaker. Sorted order allows early exit once no pair can beat bestSum.
            val minNounCount = nCounts[nOrder[0]]
            var bestM = -1
            var bestN = -1
            var bestSum = Int.MAX_VALUE
            var bestPeak = Int.MAX_VALUE
            var bestMTie = Int.MAX_VALUE
            var bestNTie = Int.MAX_VALUE

            for (mi in mOrder) {
                val mc = mCounts[mi]
                if (mc + minNounCount > bestSum) break
                for (ni in nOrder) {
                    val nc = nCounts[ni]
                    val sum = mc + nc
                    if (sum > bestSum) break
                    val peak = maxOf(mc, nc)
                    if (sum == bestSum && peak > bestPeak) continue
                    if (sum == bestSum && peak == bestPeak) {
                        if (mTie[mi] > bestMTie || (mTie[mi] == bestMTie && nTie[ni] >= bestNTie)) continue
                    }
                    val candidate = "${modifiers[mi]} ${nouns[ni]}"
                    if (candidate.lowercase() in usedTitles) continue
                    bestM = mi
                    bestN = ni
                    bestSum = sum
                    bestPeak = peak
                    bestMTie = mTie[mi]
                    bestNTie = nTie[ni]
                }
            }
            if (bestM >= 0) {
                val chosen = "${modifiers[bestM]} ${nouns[bestN]}"
                record(chosen)
                return chosen
            }

            // Fallback 1: 3-word combination ("Mod1 Mod2 Noun") with distinct modifiers, least-used first.
            if (modifiers.size >= 2) {
                val mLimit = minOf(mOrder.size, 24)
                val nLimit = minOf(nOrder.size, 24)
                for (a in 0 until mLimit) {
                    val m1 = mOrder[a]
                    for (b in a + 1 until mLimit) {
                        val m2 = mOrder[b]
                        for (c in 0 until nLimit) {
                            val n = nOrder[c]
                            val candidate = "${modifiers[m1]} ${modifiers[m2]} ${nouns[n]}"
                            if (candidate.lowercase() !in usedTitles) {
                                record(candidate)
                                return candidate
                            }
                        }
                    }
                }
            }

            // Fallback 2: numbered suffix ("Mod Noun #N"), guaranteed to terminate.
            val base = "${modifiers[firstM]} ${nouns[firstN]}"
            var suffix = 2
            while (true) {
                val candidate = "$base #$suffix"
                if (candidate.lowercase() !in usedTitles) {
                    record(candidate)
                    return candidate
                }
                suffix++
            }
        }
    }
}
