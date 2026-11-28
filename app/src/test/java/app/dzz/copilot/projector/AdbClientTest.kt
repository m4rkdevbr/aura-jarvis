package app.dzz.copilot.projector

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.math.BigInteger
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import javax.crypto.Cipher
import kotlin.concurrent.thread

class AdbClientTest {
    private val keys = AdbKeys.generate()

    @Test
    fun signatureIsPkcs1OverSha1DigestInfo() {
        val token = ByteArray(20) { it.toByte() }
        val sig = AdbKeys.sign(keys.private, token)
        val plain = Cipher.getInstance("RSA/ECB/PKCS1Padding").apply { init(Cipher.DECRYPT_MODE, keys.public) }.doFinal(sig)
        assertEquals(35, plain.size)
        assertArrayEquals(token, plain.copyOfRange(15, 35))
        assertEquals(0x30.toByte(), plain[0])
    }

    @Test
    fun androidPublicKeyFormat() {
        val pub = keys.public as RSAPublicKey
        val text = String(AdbKeys.androidPublicKey(pub, "aura@celular"), Charsets.UTF_8)
        assertTrue(text.endsWith(" aura@celular\u0000"))
        val raw = Base64.getDecoder().decode(text.substringBefore(' '))
        assertEquals(524, raw.size)
        val b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(64, b.int)
        val n0inv = b.int.toLong() and 0xffffffffL
        val mod = ByteArray(256).also { b.get(it) }
        val rr = ByteArray(256).also { b.get(it) }
        assertEquals(65537, b.int)
        val n = BigInteger(1, mod.reversedArray())
        assertEquals(pub.modulus, n)
        val two32 = BigInteger.ONE.shiftLeft(32)
        assertEquals(two32.subtract(BigInteger.ONE), n.mod(two32).multiply(BigInteger.valueOf(n0inv)).mod(two32))
        assertEquals(BigInteger.ONE.shiftLeft(4096).mod(n), BigInteger(1, rr.reversedArray()))
    }

    @Test
    fun keysSurviveSaveAndLoad() {
        val again = AdbKeys.load(AdbKeys.save(keys))!!
        assertArrayEquals(keys.public.encoded, again.public.encoded)
        assertArrayEquals(keys.private.encoded, again.private.encoded)
    }

    /** Fake adbd: knows no key first, accepts the offered public key, answers shell and sync. */
    @Test
    fun authShellAndPushAgainstFakeAdbd() {
        val server = ServerSocket(0)
        val pushed = ByteArrayOutputStream()
        var offeredKey = ""
        val adbd = thread {
            server.accept().use { s ->
                val inp = DataInputStream(s.getInputStream())
                val out = s.getOutputStream()
                fun read(): AdbWire.Message {
                    val head = ByteArray(24).also { inp.readFully(it) }
                    val h = AdbWire.header(head)
                    val data = ByteArray(h[3]).also { inp.readFully(it) }
                    return AdbWire.Message(h[0], h[1], h[2], data)
                }
                fun send(cmd: Int, a0: Int, a1: Int, d: ByteArray? = null) = out.write(AdbWire.encode(cmd, a0, a1, d))
                val token = ByteArray(20) { 7 }
                assertEquals(AdbWire.CNXN, read().cmd)
                send(AdbWire.AUTH, AdbWire.AUTH_TOKEN, 0, token)
                assertEquals(AdbWire.AUTH_SIGNATURE, read().arg0) // unknown key: reject
                send(AdbWire.AUTH, AdbWire.AUTH_TOKEN, 0, token)
                val pk = read()
                assertEquals(AdbWire.AUTH_RSAPUBLICKEY, pk.arg0)
                offeredKey = String(pk.data, Charsets.UTF_8)
                send(AdbWire.CNXN, AdbWire.VERSION, 4096, AdbWire.cstring("device::ro.product.model=T950S;"))
                // shell
                val open = read()
                assertEquals(AdbWire.OPEN, open.cmd)
                assertEquals("shell:getprop ro.product.model\u0000", String(open.data, Charsets.UTF_8))
                send(AdbWire.OKAY, 99, open.arg0)
                send(AdbWire.WRTE, 99, open.arg0, "T950S\n".toByteArray())
                assertEquals(AdbWire.OKAY, read().cmd)
                send(AdbWire.CLSE, 99, open.arg0)
                assertEquals(AdbWire.CLSE, read().cmd)
                // sync push
                val sync = read()
                assertEquals("sync:\u0000", String(sync.data, Charsets.UTF_8))
                send(AdbWire.OKAY, 100, sync.arg0)
                val stream = ByteArrayOutputStream()
                while (true) {
                    val m = read()
                    if (m.cmd == AdbWire.CLSE) break
                    if (m.cmd != AdbWire.WRTE) continue
                    stream.write(m.data)
                    send(AdbWire.OKAY, 100, sync.arg0)
                    val all = stream.toByteArray()
                    if (all.size >= 8 && String(all, all.size - 8, 4, Charsets.US_ASCII) == "QUIT") break
                    if (containsDone(all)) {
                        send(AdbWire.WRTE, 100, sync.arg0, AdbWire.syncPacket("OKAY", 0))
                        assertEquals(AdbWire.OKAY, read().cmd)
                    }
                }
                pushed.write(dataOf(stream.toByteArray()))
                send(AdbWire.CLSE, 100, sync.arg0)
            }
        }
        val client = AdbClient("127.0.0.1", server.localPort, keys)
        var asked = false
        client.connect(approvalWaitMs = 5_000) { asked = true }
        assertTrue(asked)
        assertEquals("T950S", client.shell("getprop ro.product.model").trim())
        val payload = ByteArray(150_000) { (it * 31).toByte() }
        client.push(ByteArrayInputStream(payload), "/sdcard/Download/x.bin")
        adbd.join(5_000)
        client.close()
        server.close()
        assertTrue(offeredKey.endsWith(" aura@celular\u0000"))
        assertArrayEquals(payload, pushed.toByteArray())
    }

    @Test
    fun refusedApprovalSaysSo() {
        val server = ServerSocket(0)
        val adbd = thread {
            server.accept().use { s ->
                val inp = DataInputStream(s.getInputStream())
                val out = s.getOutputStream()
                fun skip() { val h = AdbWire.header(ByteArray(24).also { inp.readFully(it) }); inp.readFully(ByteArray(h[3])) }
                skip()
                out.write(AdbWire.encode(AdbWire.AUTH, AdbWire.AUTH_TOKEN, 0, ByteArray(20)))
                skip()
                out.write(AdbWire.encode(AdbWire.AUTH, AdbWire.AUTH_TOKEN, 0, ByteArray(20)))
                skip()
                Thread.sleep(1_500) // user never taps "Permitir"
            }
        }
        try {
            AdbClient("127.0.0.1", server.localPort, keys).connect(approvalWaitMs = 500)
            fail("devia pedir autorização")
        } catch (_: AdbClient.NeedsApproval) {
        }
        adbd.join(3_000)
        server.close()
    }

    /** Sync stream → the DATA payloads only. */
    private fun dataOf(stream: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        val b = ByteBuffer.wrap(stream).order(ByteOrder.LITTLE_ENDIAN)
        while (b.remaining() >= 8) {
            val id = ByteArray(4).also { b.get(it) }.toString(Charsets.US_ASCII)
            val len = b.int
            when (id) {
                "SEND" -> b.position(b.position() + len)
                "DATA" -> { val d = ByteArray(len).also { b.get(it) }; out.write(d) }
                else -> Unit
            }
        }
        return out.toByteArray()
    }

    private fun containsDone(stream: ByteArray): Boolean {
        val b = ByteBuffer.wrap(stream).order(ByteOrder.LITTLE_ENDIAN)
        while (b.remaining() >= 8) {
            val id = ByteArray(4).also { b.get(it) }.toString(Charsets.US_ASCII)
            val len = b.int
            if (id == "DONE") return true
            if (id == "SEND" || id == "DATA") {
                if (b.remaining() < len) return false
                b.position(b.position() + len)
            }
        }
        return false
    }
}
