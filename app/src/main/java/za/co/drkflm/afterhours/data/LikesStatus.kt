package za.co.aftrhrs.data

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** The authenticated status feed, not likes or crushes, determines visible status rings. */
internal suspend fun loadLikesStatusOwners(fetch: suspend () -> JsonElement): Set<String> = try {
    val others = (fetch() as? JsonObject)?.get("others") as? JsonArray
    others.orEmpty().mapNotNull { row ->
        ((row as? JsonObject)?.get("userId") as? JsonPrimitive)
            ?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() }
    }.toSet()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    // Statuses are optional. Fail closed rather than showing stale/inaccessible rings.
    emptySet()
}
