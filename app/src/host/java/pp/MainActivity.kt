package pp
import android.Manifest.permission.*
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.net.NetworkInterface
import java.security.SecureRandom

class MainActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val prefs = getSharedPreferences("pp", 0)
        val key = prefs.getString("key", null) ?: ByteArray(32).also { SecureRandom().nextBytes(it) }.hex()
            .also { prefs.edit().putString("key", it).apply() }
        val ips = NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }.filter { !it.isLinkLocalAddress }.joinToString("\n") { it.hostAddress ?: "" }
        setContent {
            MaterialTheme(darkColorScheme()) { Surface(Modifier.fillMaxSize()) {
                val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) {
                    if (checkSelfPermission(CAMERA) == 0) startForegroundService(Intent(this, HostService::class.java))
                }
                Column(Modifier.safeDrawingPadding().padding(20.dp), Arrangement.spacedBy(12.dp)) {
                    Text("Host", style = MaterialTheme.typography.headlineMedium)
                    Text("Addresses:\n$ips")
                    Text("Secret key (keep private):")
                    SelectionContainer { Text(key) }
                    Button({ ask.launch(arrayOf(CAMERA, POST_NOTIFICATIONS)) }) { Text("Start") }
                    Button({ stopService(Intent(this@MainActivity, HostService::class.java)) }) { Text("Stop") }
                    OutlinedButton({ startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))) }) { Text("Allow file access") }
                }
            } }
        }
    }
}
