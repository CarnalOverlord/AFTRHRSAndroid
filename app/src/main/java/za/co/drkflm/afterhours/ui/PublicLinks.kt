package za.co.aftrhrs.ui

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri

object PublicLinks {
    const val CHILD_SAFETY_STANDARDS = "https://aftrhrs.co.za/child-safety"
    const val CHILD_SAFETY_REPORT = "https://aftrhrs.co.za/contact?topic=child-safety"
    const val COMMUNITY_GUIDELINES = "https://aftrhrs.co.za/community-guidelines"
    const val PRIVACY = "https://aftrhrs.co.za/privacy"
    const val TERMS = "https://aftrhrs.co.za/eula"
    const val SUPPORT = "https://aftrhrs.co.za/contact"

    fun open(context: Context, url: String, onUnavailable: () -> Unit = {}) {
        val parsed = runCatching { url.toUri() }.getOrNull()
        val uri = if (parsed != null && parsed.path == "/media-consent" && parsed.host in setOf("aftrhrs.co.za", "app.aftrhrs.co.za")) {
            parsed.buildUpon().scheme("https").authority("app.aftrhrs.co.za").build()
        } else parsed
        if (uri?.scheme != "https" || uri.host !in setOf("aftrhrs.co.za", "app.aftrhrs.co.za")) {
            onUnavailable()
            return
        }
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
            .onFailure { onUnavailable() }
    }
}
