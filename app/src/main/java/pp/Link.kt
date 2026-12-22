package pp
import java.io.*
import java.net.Socket
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.*

/** AES-256-GCM channel. Fresh salts from both sides stop replays; a wrong key fails to decrypt. */
class Link(private val s: Socket, key: ByteArray, host: Boolean) {
    private val input = DataInputStream(BufferedInputStream(s.getInputStream()))
    private val out = DataOutputStream(BufferedOutputStream(s.getOutputStream()))
    private val txKey: SecretKeySpec
    private val rxKey: SecretKeySpec
    private var tx = 0L
    private var rx = 0L
    init {
        s.soTimeout = 10000
        val mine = ByteArray(16).also { SecureRandom().nextBytes(it) }
        out.write(mine); out.flush()
        val theirs = ByteArray(16).also { input.readFully(it) }
        val salts = if (host) mine + theirs else theirs + mine
        fun derive(label: String) = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256")); SecretKeySpec(doFinal(label.toByteArray() + salts), "AES")
        }
        txKey = derive(if (host) "h" else "c"); rxKey = derive(if (host) "c" else "h")
    }
    private fun crypt(mode: Int, k: SecretKeySpec, n: Long, d: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").run {
        init(mode, k, GCMParameterSpec(128, java.nio.ByteBuffer.allocate(12).putLong(4, n).array())); doFinal(d)
    }
    @Synchronized fun send(type: Char, data: ByteArray = ByteArray(0)) {
        val e = crypt(Cipher.ENCRYPT_MODE, txKey, tx++, byteArrayOf(type.code.toByte()) + data)
        out.writeInt(e.size); out.write(e); out.flush()
    }
    fun send(type: Char, text: String) = send(type, text.toByteArray())
    fun receive(): Pair<Char, ByteArray> {
        val n = input.readInt()
        require(n in 17..2_000_000)
        val e = ByteArray(n).also { input.readFully(it) }
        val p = crypt(Cipher.DECRYPT_MODE, rxKey, rx++, e)
        s.soTimeout = 30000
        return p[0].toInt().toChar() to p.copyOfRange(1, p.size)
    }
}
fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
fun String.unhex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
