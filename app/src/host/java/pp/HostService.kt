package pp
import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.*
import android.os.*
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import java.io.*
import java.net.*
import java.util.concurrent.Executors
import kotlin.concurrent.thread

class HostService : LifecycleService() {
    private var server: ServerSocket? = null
    private var client: Socket? = null
    @Volatile private var link: Link? = null
    private var front = false
    private val frames = Executors.newSingleThreadExecutor()
    private var lock: PowerManager.WakeLock? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (server != null) return START_NOT_STICKY
        notice("Waiting for your controller")
        lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pp:host").apply { acquire() }
        val key = getSharedPreferences("pp", 0).getString("key", "")!!.unhex()
        val ss = ServerSocket(8765).also { server = it }
        thread {
            while (!ss.isClosed) try {
                ss.accept().use { s ->
                    client = s
                    val l = Link(s, key, true)
                    var cmd = l.receive()          // proves the controller has the key
                    link = l; notice("CAMERA LIVE: controller connected"); camera(true)
                    while (true) { handle(l, cmd.first, String(cmd.second)); cmd = l.receive() }
                }
            } catch (_: Exception) {
            } finally {
                if (link != null) { link = null; camera(false); if (!ss.isClosed) notice("Waiting for your controller") }
            }
        }
        return START_NOT_STICKY
    }

    private fun handle(l: Link, type: Char, arg: String) {
        val root = Environment.getExternalStorageDirectory().canonicalFile
        val f = File(root, arg).canonicalFile
        require(f.path.startsWith(root.path))
        when (type) {
            'S' -> {
                val b = getSystemService(BatteryManager::class.java)
                l.send('S', "Battery ${b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%" +
                    (if (b.isCharging) " charging" else "") + " · ${root.usableSpace shr 30} GB free")
            }
            'C' -> { front = !front; camera(true) }
            'L' -> l.send('L', arg + "\n" + f.listFiles().orEmpty().sortedBy { it.name }
                .joinToString("\n") { it.name + if (it.isDirectory) "/" else "" })
            'G' -> if (f.isFile) {
                l.send('N', f.name)
                f.inputStream().use { i ->
                    val buf = ByteArray(64 * 1024)
                    while (true) { val n = i.read(buf); if (n < 0) break; l.send('F', buf.copyOf(n)) }
                }
                l.send('E')
            }
        }
    }

    private fun camera(on: Boolean) = ContextCompat.getMainExecutor(this).execute {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val p = future.get()
            p.unbindAll()
            if (on && link != null) {
                val a = ImageAnalysis.Builder().build()
                var last = 0L
                a.setAnalyzer(frames) { img ->
                    img.use {
                        val now = SystemClock.elapsedRealtime()
                        if (now - last >= 125) {
                            last = now
                            val raw = it.toBitmap()
                            val m = Matrix().apply { postRotate(it.imageInfo.rotationDegrees.toFloat()) }
                            val out = ByteArrayOutputStream()
                            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).compress(Bitmap.CompressFormat.JPEG, 50, out)
                            try { link?.send('J', out.toByteArray()) } catch (_: Exception) {}
                        }
                    }
                }
                p.bindToLifecycle(this, if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, a)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun notice(text: String) {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("pp", "Host", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "pp").setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("PrivatePhone").setContentText(text).setOngoing(true).build()
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA)
    }

    override fun onDestroy() {
        server?.close(); client?.close(); lock?.release(); frames.shutdown()
        super.onDestroy()
    }
}
