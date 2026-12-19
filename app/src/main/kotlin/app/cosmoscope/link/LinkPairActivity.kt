package app.cosmoscope.link

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cosmoscope.ui.theme.CosmosTheme

/**
 * The pairing screen. Another app starts it FOR A RESULT; Android then says who it is.
 * Same signing key: linked at once. Different keys: the person compares one 6-digit code. Only listed partners can link.
 */
class LinkPairActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val caller = callingActivity?.packageName
        if (caller == null || caller !in LinkConstants.PARTNERS || !LinkSecurity.isInstalled(this, caller)) {
            setResult(Activity.RESULT_CANCELED); finish(); return
        }
        if (LinkSecurity.certDigests(this, caller).isEmpty()) {
            Toast.makeText(this, "That app's identity could not be checked.", Toast.LENGTH_LONG).show()
            setResult(Activity.RESULT_CANCELED); finish(); return
        }
        val label = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(caller, 0)).toString() }.getOrDefault(caller)

        if (LinkSecurity.sameSigner(this, packageName, caller)) {
            LinkGrants.link(this, caller, LinkConstants.DEFAULT_PARTNER_SCOPES)
            Toast.makeText(this, "Linked with $label", Toast.LENGTH_SHORT).show()
            setResult(Activity.RESULT_OK); finish(); return
        }

        val code = LinkSecurity.pairingCode(this, packageName, caller)
        val fingerprint = LinkSecurity.shortFingerprint(this, caller)
        setContent {
            CosmosTheme {
                AlertDialog(
                    onDismissRequest = { setResult(Activity.RESULT_CANCELED); finish() },
                    title = { Text("Link $label?") },
                    text = {
                        Column {
                            Text("Check that $label shows this same code:")
                            Spacer(Modifier.height(8.dp))
                            Text(code, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text("App: $caller\nCertificate: $fingerprint", style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(12.dp))
                            Text("$label will be allowed to:", style = MaterialTheme.typography.labelLarge)
                            LinkConstants.DEFAULT_PARTNER_SCOPES.forEach { s -> Text("\u2022 " + (LinkConstants.SCOPE_WORDS[s] ?: s), style = MaterialTheme.typography.bodySmall) }
                            Spacer(Modifier.height(8.dp))
                            Text("It cannot change anything in Cosmoscope, open screens, or use the network through Cosmoscope.", style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            LinkGrants.link(this@LinkPairActivity, caller, LinkConstants.DEFAULT_PARTNER_SCOPES)
                            setResult(Activity.RESULT_OK); finish()
                        }) { Text("Codes match, link") }
                    },
                    dismissButton = { TextButton(onClick = { setResult(Activity.RESULT_CANCELED); finish() }) { Text("Cancel") } }
                )
            }
        }
    }
}
