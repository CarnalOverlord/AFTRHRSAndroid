package za.co.aftrhrs.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import za.co.aftrhrs.BuildConfig

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
fun AboutAftrhrsSheet(onDismiss: () -> Unit, onContactSupport: () -> Unit) {
    val context = LocalContext.current
    fun open(url: String) = PublicLinks.open(context, url)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("About AFTRHRS", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.bodyMedium)
            Text("© 2026 AFTRHRS", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { open(PublicLinks.CHILD_SAFETY_STANDARDS) }) {
                Icon(Icons.Default.HealthAndSafety, contentDescription = null)
                Text(" Child Safety Standards")
            }
            TextButton(onClick = { open(PublicLinks.COMMUNITY_GUIDELINES) }) {
                Icon(Icons.Default.Description, contentDescription = null)
                Text(" Community Guidelines")
            }
            TextButton(onClick = { open(PublicLinks.PRIVACY) }) {
                Icon(Icons.Default.Description, contentDescription = null)
                Text(" Privacy Policy")
            }
            TextButton(onClick = { open(PublicLinks.TERMS) }) {
                Icon(Icons.Default.Description, contentDescription = null)
                Text(" Terms of Use / End User Licence Agreement")
            }
            TextButton(onClick = onContactSupport) {
                Icon(Icons.Default.SupportAgent, contentDescription = null)
                Text(" Contact Support")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Done") }
            Spacer(Modifier.height(24.dp))
        }
    }
}
