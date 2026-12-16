package uk.co.traynor.privategallery

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import uk.co.traynor.privategallery.launcher.NovaLauncherActivity
import uk.co.traynor.privategallery.novaos2.NovaSystemOverview
import uk.co.traynor.privategallery.ui.PrivateGalleryTheme

class TestEditionLauncherActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PrivateGalleryTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("NovaOS Test Edition", style = MaterialTheme.typography.headlineMedium)
                        NovaSystemOverview("Backup & restore testing",
                            "Import an encrypted archive into this app’s separate storage.", Icons.Default.Security)
                        Text("Set up a new Test Edition PIN. Use the archive’s recovery key to restore your backup.")
                        Button(onClick = { startActivity(Intent(this@TestEditionLauncherActivity, MainActivity::class.java)) }) {
                            Text("Open Test Workspace")
                        }
                        OutlinedButton(onClick = {
                            startActivity(Intent(this@TestEditionLauncherActivity, NovaLauncherActivity::class.java))
                        }) { Text("Preview restored Nova Home") }
                    }
                }
            }
        }
    }
}
