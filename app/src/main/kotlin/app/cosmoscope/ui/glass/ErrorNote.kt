package app.cosmoscope.ui.glass

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cosmoscope.errors.FriendlyError
import app.cosmoscope.ui.theme.CosmosColors

/**
 * A problem told in plain words. When there is technical text behind it, a small "Technical details" link opens it
 * (selectable, with a Copy button that adds the app and Android versions for a bug report).
 */
@Composable
fun ErrorNote(
    error: FriendlyError,
    modifier: Modifier = Modifier,
    color: Color = CosmosColors.Warn,
    fontSize: TextUnit = 13.sp,
) {
    var open by remember(error) { mutableStateOf(false) }
    var copied by remember(error) { mutableStateOf(false) }
    val context = LocalContext.current
    Column(modifier) {
        Text(error.message, color = color, fontSize = fontSize)
        val details = error.details ?: return@Column
        Text(
            if (open) "Hide technical details" else "Technical details",
            Modifier.clickable(role = Role.Button, onClickLabel = if (open) "Hide the technical details of this problem" else "Show the technical details of this problem") { open = !open }
                .padding(vertical = 10.dp),
            color = CosmosColors.Accent, fontSize = 12.sp,
        )
        if (open) {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.35f)).padding(10.dp)) {
                SelectionContainer {
                    Text(details, color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp, lineHeight = 15.sp, fontFamily = FontFamily.Monospace)
                }
            }
            Text(
                if (copied) "Copied" else "Copy details",
                Modifier.clickable(role = Role.Button, onClickLabel = "Copy the technical details") {
                    val version = try { context.packageManager.getPackageInfo(context.packageName, 0).versionName } catch (e: Exception) { "?" }
                    val text = "Cosmoscope $version, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n${error.message}\n\n$details"
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Cosmoscope error details", text))
                    copied = true
                }.padding(vertical = 10.dp),
                color = CosmosColors.Accent, fontSize = 12.sp,
            )
        }
    }
}
