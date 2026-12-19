package app.cosmoscope.ui.dialogs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cosmoscope.errors.FriendlyError
import app.cosmoscope.ui.glass.ErrorNote
import app.cosmoscope.ui.theme.CosmosColors
import app.cosmoscope.update.DownloadState
import app.cosmoscope.update.UpdateInfo
import app.cosmoscope.update.UpdateManager
import kotlinx.coroutines.launch

private val Dim = Color.White.copy(alpha = 0.6f)

@Composable
fun UpdateAvailableDialog(
    updateInfo: UpdateInfo,
    onDismiss: () -> Unit,
    /** A required update cannot be dismissed. */
    forced: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var downloadState by remember { mutableStateOf<DownloadState>(DownloadState.Idle) }
    val busy = downloadState is DownloadState.Downloading || downloadState is DownloadState.Verifying

    AlertDialog(
        onDismissRequest = { if (!busy && !forced) onDismiss() },
        containerColor = Color(0xFF0B1020),
        title = { Text("Update available", color = Color.White) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Version ${updateInfo.versionName}" + if (forced) " \u00B7 required" else "", color = Dim, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                Text(updateInfo.changelog.ifBlank { "Bug fixes and improvements." }, color = Color.White, fontSize = 14.sp)
                Text(
                    "Release page",
                    Modifier.clickable(role = Role.Button, onClickLabel = "Open the release page in the browser") {
                        UpdateManager.openReleasePage(context, updateInfo.releaseUrl)
                    }.padding(vertical = 10.dp),
                    color = CosmosColors.Accent, fontSize = 13.sp,
                )
                when (val state = downloadState) {
                    is DownloadState.Downloading -> {
                        LinearProgressIndicator(
                            progress = { state.progress },
                            color = CosmosColors.Accent,
                            trackColor = Color.White.copy(alpha = 0.18f),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text("Downloading ${(state.progress * 100).toInt()}%", color = Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                    is DownloadState.Verifying -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = CosmosColors.Accent)
                        Text("Checking the file's SHA-256 integrity\u2026", color = Color.White, fontSize = 13.sp)
                    }
                    is DownloadState.CorruptHashMismatch -> ErrorNote(
                        FriendlyError(
                            "The downloaded file failed its SHA-256 check and was removed. It may be corrupt, so it was not installed. Try again.",
                            "SHA-256 of the downloaded file did not match the value announced in version.json.",
                        ),
                        color = CosmosColors.Danger,
                    )
                    is DownloadState.ReadyToInstall -> Text("Download verified. Ready to install.", color = CosmosColors.Accent, fontSize = 13.sp)
                    is DownloadState.Error -> ErrorNote(FriendlyError(state.message, state.details), color = CosmosColors.Danger)
                    else -> Unit
                }
            }
        },
        confirmButton = {
            when (val state = downloadState) {
                is DownloadState.ReadyToInstall -> TextButton(onClick = { UpdateManager.installApk(context, state.file) }) {
                    Text("Install now", color = CosmosColors.Accent)
                }
                is DownloadState.Downloading, is DownloadState.Verifying -> Unit
                else -> TextButton(onClick = {
                    scope.launch {
                        val file = UpdateManager.downloadAndVerifyApk(context, updateInfo) { newState -> downloadState = newState }
                        if (file != null) UpdateManager.installApk(context, file)
                    }
                }) { Text("Update", color = CosmosColors.Accent) }
            }
        },
        dismissButton = {
            if (!busy && !forced) TextButton(onClick = onDismiss) { Text("Later", color = Color.White) }
        },
    )
}
