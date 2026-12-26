package za.co.aftrhrs.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LikesStatusTest {
    @Test fun visibleOwnersComeOnlyFromOthersAndAreDeduplicated() = runBlocking {
        val feed = Json.parseToJsonElement("""{
            "mine":[{"id":"mine-status","userId":"me"}],
            "others":[{"id":"s1","userId":"received"},{"id":"s2","userId":"sent"},
                {"id":"s3","userId":"match"},{"id":"s4","userId":"match"},
                {"id":"s5"},{"userId":null},{"userId":""},{"userId":" "},{"userId":7},null],
            "crushes":[{"userId":"anonymous"}]
        }""")
        assertEquals(setOf("received", "sent", "match"), loadLikesStatusOwners { feed })
    }

    @Test fun emptyOrUnavailableFeedDoesNotBlockLikes() = runBlocking {
        listOf("{}", """{"others":[]}""", """{"others":null}""", "[]").forEach { body ->
            assertEquals(emptySet<String>(), loadLikesStatusOwners { Json.parseToJsonElement(body) })
        }
        assertEquals(emptySet<String>(), loadLikesStatusOwners { error("Status feed unavailable") })
    }

    @Test fun cancellationPropagatesInsteadOfPublishingStaleOwners() {
        assertThrows(CancellationException::class.java) {
            runBlocking { loadLikesStatusOwners { throw CancellationException("Tab changed") } }
        }
    }
}
