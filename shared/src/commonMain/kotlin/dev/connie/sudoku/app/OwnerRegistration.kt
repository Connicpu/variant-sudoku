package dev.connie.sudoku.app

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

const val OWNER_REGISTER_URL = "http://sudoku.ts.connieh.com/api/solve-logs/register-owner"
const val OWNER_UNLOCK_TAP_COUNT = 7
const val OWNER_UNLOCK_WINDOW_MS = 3_000L

/**
 * Counts rapid taps within [windowMs] and returns true on the [requiredTaps]-th tap,
 * then resets so subsequent opens require another full sequence.
 */
class RapidTapUnlock(
    private val requiredTaps: Int = OWNER_UNLOCK_TAP_COUNT,
    private val windowMs: Long = OWNER_UNLOCK_WINDOW_MS,
) {
    private var count = 0
    private var firstTapMs = 0L

    fun recordTap(nowMs: Long): Boolean {
        if (count == 0 || nowMs < firstTapMs || nowMs - firstTapMs > windowMs) {
            count = 1
            firstTapMs = nowMs
            return requiredTaps <= 1
        }
        count += 1
        if (count >= requiredTaps) {
            reset()
            return true
        }
        return false
    }

    fun reset() {
        count = 0
        firstTapMs = 0L
    }
}

private val OwnerKeyPattern = Regex("""^v1\.[0-9a-f]{32}\.[0-9a-f]{64}$""")

/** Parses `{"ownerKey": "v1.<nonce>.<sig>"}` from the Tailscale registration endpoint. */
fun parseOwnerRegistrationResponse(body: String): String? = runCatching {
    val root = Json.parseToJsonElement(body) as? JsonObject ?: return null
    val key = (root["ownerKey"] as? JsonPrimitive)?.contentOrNull?.trim() ?: return null
    key.takeIf { OwnerKeyPattern.matches(it) }
}.getOrNull()
