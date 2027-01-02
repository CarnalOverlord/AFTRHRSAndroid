package za.co.aftrhrs.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import io.ktor.http.HttpMethod
import za.co.aftrhrs.AppViewModel
import za.co.aftrhrs.data.ApiClient
import za.co.aftrhrs.data.ReportContract
import za.co.aftrhrs.data.SingleSubmissionGuard

@Composable
fun MemberReportDialog(
    vm: AppViewModel,
    memberId: String,
    memberName: String,
    conversationId: String? = null,
    groupId: String? = null,
    blockAfterReport: Boolean = false,
    contentType: String? = null,
    contentId: String? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var reason by remember(memberId, contentType, contentId) { mutableStateOf(ReportContract.ordinaryReasons.first()) }
    var details by remember(memberId, contentType, contentId) { mutableStateOf("") }
    var busy by remember(memberId, contentType, contentId) { mutableStateOf(false) }
    val submissionLock = remember(memberId, contentType, contentId) { SingleSubmissionGuard() }
    var submitted by remember(memberId, contentType, contentId) { mutableStateOf(false) }
    var error by remember(memberId, contentType, contentId) { mutableStateOf<String?>(null) }
    var confirmation by remember(memberId, contentType, contentId) { mutableStateOf<String?>(null) }
    val childSafety = ReportContract.isChildSafety(reason)

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (submitted) "Report submitted" else if (contentId != null) "Report this item" else "Report $memberName") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (submitted) {
                    Text(confirmation ?: if (ReportContract.isChildSafety(reason))
                        "Your report has been submitted. Child safety concerns receive priority review. Thank you for bringing this to our attention."
                    else "Your report has been submitted. Thank you for helping keep the community safe.")
                } else {
                    Text("Choose the reason that best describes your concern.", style = MaterialTheme.typography.bodyMedium)
                    Text("Reported member: $memberName", style = MaterialTheme.typography.labelLarge)
                    if (contentId != null) Text("Selected item: ${ReportContract.contentLabel(contentType)}", style = MaterialTheme.typography.labelLarge)
                    Text("Community concerns", color = MaterialTheme.colorScheme.secondary)
                    ReportContract.ordinaryReasons.forEach { option ->
                        ReasonRow(option, reason == option) { reason = option; error = null }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("Child Safety Concerns", color = MaterialTheme.colorScheme.secondary)
                    ReportContract.childSafetyReasons.forEach { option ->
                        ReasonRow(option, reason == option) { reason = option; error = null }
                    }
                    if (childSafety) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text("Child safety concern", style = MaterialTheme.typography.titleSmall)
                            Text("Submitting this child-safety report immediately suspends the reported active account and revokes its sessions while the safety team investigates. This is a precaution, not a final finding. If you identify a supported media item, member access to that item is blocked as well. Please report in good faith and give factual details. Do not download, screenshot, copy, forward or attach suspected child sexual abuse material.")
                            Spacer(Modifier.height(6.dp))
                            Text("If a child is in immediate danger, contact local emergency services or police.")
                            TextButton(onClick = { PublicLinks.open(context, PublicLinks.CHILD_SAFETY_STANDARDS) { error = "Unable to open the Child Safety Standards. Check your connection and try again." } }) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                                Text(" Child Safety Standards")
                            }
                        }
                    }
                    OutlinedTextField(
                        value = details,
                        onValueChange = { details = it.take(1000); error = null },
                        label = { Text("Additional factual information (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 5,
                    )
                    Text("Do not attach or include graphic material. A report can be submitted without proof.", style = MaterialTheme.typography.bodySmall)
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            if (submitted) {
                TextButton(onClick = onDismiss) { Text("Done") }
            } else {
                TextButton(enabled = !busy, onClick = {
                    if (!busy && submissionLock.tryBegin()) {
                        busy = true
                        error = null
                        vm.runTask {
                            var reportAccepted = false
                            try {
                                val result = ApiClient.request(
                                    "reports",
                                    HttpMethod.Post,
                                    ReportContract.request(memberId, reason, details, conversationId, groupId, contentType, contentId),
                                ).jsonObject
                                reportAccepted = true
                                if (blockAfterReport) ApiClient.request("blocks", HttpMethod.Post, za.co.aftrhrs.data.obj("userId" to memberId))
                                if (ReportContract.isChildSafety(reason)) {
                                    val suspension = if (result["subjectSuspended"]?.jsonPrimitive?.booleanOrNull == true)
                                        "The reported account is suspended while the AFTRHRS safety team reviews the case."
                                    else "The report is with the AFTRHRS safety team for review."
                                    val media = if (result["reportedMediaRestricted"]?.jsonPrimitive?.booleanOrNull == true)
                                        " The reported media item is blocked from member access while it is reviewed."
                                    else ""
                                    confirmation = "Your child safety report has been submitted. $suspension$media"
                                }
                                submitted = true
                            } catch (e: Exception) {
                                if (reportAccepted) {
                                    confirmation = "Your report was submitted, but we could not complete the block. You can block this member from their profile."
                                    submitted = true
                                } else {
                                    error = e.message ?: "We could not submit your report. Please try again."
                                }
                            } finally {
                                submissionLock.finish()
                                busy = false
                            }
                        }
                    }
                }) {
                    if (busy) CircularProgressIndicator()
                    else Text(if (blockAfterReport) "Submit report & block" else "Submit report")
                }
            }
        },
        dismissButton = {
            if (!submitted) TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun ReasonRow(reason: String, selected: Boolean, onSelect: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        RadioButton(selected = selected, onClick = onSelect)
        Text(reason, modifier = Modifier.padding(top = 12.dp))
    }
}
