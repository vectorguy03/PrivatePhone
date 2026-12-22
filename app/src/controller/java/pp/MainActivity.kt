package pp
import android.content.ContentValues
import android.graphics.BitmapFactory
import android.os.*
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import java.io.OutputStream
import java.net.*
import java.util.concurrent.Executors
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {
    private var status by mutableStateOf("Not connected")
    private var frame by mutableStateOf<android.graphics.Bitmap?>(null)
    private var dir by mutableStateOf("")
    private var files by mutableStateOf(listOf<String>())
    @Volatile private var run = 0
    @Volatile private var link: Link? = null
    @Volatile private var socket: Socket? = null
    private val io = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("pp", 0) }

    private fun cmd(t: Char, a: String = "") = io.execute { try { link?.send(t, a) } catch (_: Exception) {} }

    private fun connect() {
        val me = ++run
        socket?.close()
        val host = prefs.getString("host", "")!!
        val key = prefs.getString("key", "")!!
        if (host.isEmpty() || key.length != 64) return
        thread {
            while (me == run) {
                var out: OutputStream? = null
                try {
                    status = "Connecting…"
                    Socket().use { s ->
                        socket = s
                        s.connect(InetSocketAddress(host, 8765), 8000)
                        val l = Link(s, key.unhex(), false)
                        link = l; l.send('S'); l.send('L', dir)
                        var ping = 0L
                        while (me == run) {
                            val (t, d) = l.receive()
                            when (t) {
                                'J' -> frame = BitmapFactory.decodeByteArray(d, 0, d.size)
                                'S' -> status = String(d)
                                'L' -> String(d).split("\n").let { dir = it[0]; files = it.drop(1).filter { n -> n.isNotEmpty() } }
                                'N' -> {
                                    val v = ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, String(d)) }
                                    out = contentResolver.openOutputStream(contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)!!)
                                    status = "Downloading ${String(d)}"
                                }
                                'F' -> out?.write(d)
                                'E' -> { out?.close(); out = null; status = "Saved to Downloads" }
                            }
                            if (SystemClock.elapsedRealtime() - ping > 5000 && out == null) { ping = SystemClock.elapsedRealtime(); cmd('S') }
                        }
                    }
                } catch (e: Exception) {
                    if (me == run) status = "Retrying: ${e.message}"
                } finally { out?.close() }
                if (me == run) Thread.sleep(3000)
            }
        }
    }

    override fun onStart() { super.onStart(); connect() }
    override fun onStop() { run++; socket?.close(); super.onStop() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContent {
            MaterialTheme(darkColorScheme()) { Surface(Modifier.fillMaxSize()) {
                var host by remember { mutableStateOf(prefs.getString("host", "")!!) }
                var key by remember { mutableStateOf(prefs.getString("key", "")!!) }
                LazyColumn(Modifier.safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        OutlinedTextField(host, { host = it.trim() }, label = { Text("Host address") })
                        OutlinedTextField(key, { key = it.trim().lowercase() }, label = { Text("Secret key") }, singleLine = true,
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                        Button({
                            if (key.matches(Regex("[0-9a-f]{64}"))) { prefs.edit().putString("host", host).putString("key", key).apply(); connect() }
                            else status = "Key must be 64 characters"
                        }) { Text("Connect") }
                        Text(status)
                        frame?.let { Image(it.asImageBitmap(), "Live camera", Modifier.fillMaxWidth().height(360.dp)) }
                        Button({ cmd('C') }) { Text("Switch camera") }
                        Text("Files: /$dir")
                        TextButton({ cmd('L', dir.substringBeforeLast('/', "")) }) { Text("⬆ Up / refresh") }
                    }
                    items(files) { n ->
                        Text(n, Modifier.fillMaxWidth().clickable {
                            val path = listOf(dir, n.removeSuffix("/")).filter { it.isNotEmpty() }.joinToString("/")
                            cmd(if (n.endsWith("/")) 'L' else 'G', path)
                        }.padding(8.dp))
                    }
                }
            } }
        }
    }
}
