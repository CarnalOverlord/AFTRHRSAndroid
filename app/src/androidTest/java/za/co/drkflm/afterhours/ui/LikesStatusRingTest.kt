package za.co.aftrhrs.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class LikesStatusRingTest {
    @get:Rule val compose = createComposeRule()

    @Test fun statusRingOpensOwnerAndProfileRowStaysIndependentAcrossAllTabs() {
        val tabs = listOf("Liked you", "You liked", "Matches")
        val owners = listOf("received", "sent", "match")
        val profiles = mutableListOf<String>()
        val statuses = mutableListOf<String>()
        val data = owners.map { owner ->
            Json.parseToJsonElement("""[
                {"id":"$owner","displayName":"Status $owner"},
                {"id":"plain-$owner","displayName":"Plain $owner"}
            ]""").jsonArray
        }
        compose.setContent {
            MaterialTheme {
                var tab by remember { mutableIntStateOf(0) }
                LikesContent(tab, data[tab], 7, owners.toSet(), { tab = it },
                    { profiles.add(it) }, { statuses.add(it) })
            }
        }

        tabs.forEachIndexed { index, label ->
            val owner = owners[index]
            compose.onNodeWithText(label).performClick()
            compose.onNodeWithText("Crushes on you").assertIsDisplayed()
            compose.onNodeWithText("Only the count is visible. Crushes stay private.").assertIsDisplayed()
            compose.onNodeWithText("7").assertIsDisplayed()
            compose.onNodeWithContentDescription("View status for Status $owner").assertHasClickAction().performTouchInput { click() }
            compose.runOnIdle {
                assertEquals(owners.take(index + 1), statuses)
                assertEquals(index * 2, profiles.size)
            }
            compose.onNodeWithContentDescription("View status for Plain $owner").assertDoesNotExist()
            compose.onNodeWithText("Status $owner").performClick()
            compose.onNodeWithText("Plain $owner").performClick()
            compose.runOnIdle {
                assertEquals(listOf(owner, "plain-$owner"), profiles.takeLast(2))
                assertEquals(owners.take(index + 1), statuses)
            }
        }
    }
}
