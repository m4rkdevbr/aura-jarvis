package app.dzz.copilot.projector

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyPair
import java.security.interfaces.RSAPublicKey

/**
 * Minimal ADB-over-TCP client (no libraries): connect with RSA auth, run shell commands,
 * read raw command output (screencap) and push files. Not thread-safe: callers serialize.
 */
class AdbClient(
    private val host: String,
    private val port: Int,
    private val keys: KeyPair,
    private val keyName: String = "aura@celular",
) {
    class NeedsApproval : IOException("Aceite \"Permitir depuração\" na tela do projetor")

    private var socket: Socket? = null
    private var input: DataInputStream? = null
    private var output: OutputStream? = null
    private var maxPayload = 4096
    private var nextLocalId = 1

    val connected: Boolean get() = socket?.let { it.isConnected && !it.isClosed } == true

    /**
     * Opens the link. When the projector does not know this phone yet, it sends our public key
     * and waits up to [approvalWaitMs] for the user to press "Permitir" on the projector.
     */
    fun connect(approvalWaitMs: Int = 30_000, onApprovalNeeded: () -> Unit = {}) {
        close()
        val s = Socket()
        s.tcpNoDelay = true
        s.connect(InetSocketAddress(host, port), 4_000)
        s.soTimeout = 8_000
        socket = s
        input = DataInputStream(s.getInputStream())
        output = s.getOutputStream()
        send(AdbWire.CNXN, AdbWire.VERSION, AdbWire.MAX_PAYLOAD, AdbWire.cstring("host::aura"))
        var signed = false
        while (true) {
            val m = read()
            when (m.cmd) {
                AdbWire.CNXN -> {
                    maxPayload = m.arg1.coerceIn(1024, AdbWire.MAX_PAYLOAD)
                    s.soTimeout = 15_000
                    return
                }
                AdbWire.AUTH -> {
                    if (m.arg0 != AdbWire.AUTH_TOKEN) continue
                    if (!signed) {
                        signed = true
                        send(AdbWire.AUTH, AdbWire.AUTH_SIGNATURE, 0, AdbKeys.sign(keys.private, m.data))
                    } else {
                        // Key unknown to the projector: offer it and wait for the on-screen "Allow".
                        onApprovalNeeded()
                        send(AdbWire.AUTH, AdbWire.AUTH_RSAPUBLICKEY, 0, AdbKeys.androidPublicKey(keys.public as RSAPublicKey, keyName))
                        s.soTimeout = approvalWaitMs
                        try {
                            val reply = read()
                            if (reply.cmd == AdbWire.CNXN) {
                                maxPayload = reply.arg1.coerceIn(1024, AdbWire.MAX_PAYLOAD)
                                s.soTimeout = 15_000
                                return
                            }
                        } catch (_: SocketTimeoutException) {
                        }
                        close()
                        throw NeedsApproval()
                    }
                }
                AdbWire.STLS -> {
                    close()
                    throw IOException("O projetor pede ADB com TLS (depuração sem fio do Android 11+); ative a depuração pela rede na porta 5555")
                }
                else -> Unit
            }
        }
    }

    fun close() {
        runCatching { socket?.close() }
        socket = null
        input = null
        output = null
    }

    /** Runs a shell command and returns its text output. */
    fun shell(command: String): String = run("shell:$command").toString(Charsets.UTF_8)

    /** Raw bytes of a command (no terminal), e.g. "screencap -p". */
    fun exec(command: String): ByteArray = run("exec:$command")

    private fun run(destination: String): ByteArray {
        val local = open(destination)
        val buf = ByteArrayOutputStream()
        while (true) {
            val m = read()
            if (m.arg1 != local.first) continue
            when (m.cmd) {
                AdbWire.WRTE -> {
                    buf.write(m.data)
                    send(AdbWire.OKAY, local.first, local.second)
                }
                AdbWire.CLSE -> {
                    send(AdbWire.CLSE, local.first, local.second)
                    return buf.toByteArray()
                }
            }
        }
    }

    /** Copies [data] to [remotePath] on the projector (ADB sync SEND). */
    fun push(data: InputStream, remotePath: String, mode: Int = 0x81a4 /* 0100644 */, progress: (Long) -> Unit = {}) {
        val local = open("sync:")
        val spec = "$remotePath,$mode".toByteArray(Charsets.UTF_8)
        writeStream(local, AdbWire.syncPacket("SEND", spec.size, spec))
        val chunk = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = readFully(data, chunk)
            if (n <= 0) break
            writeStream(local, AdbWire.syncPacket("DATA", n, chunk.copyOf(n)))
            total += n
            progress(total)
        }
        writeStream(local, AdbWire.syncPacket("DONE", (System.currentTimeMillis() / 1000).toInt()))
        val resp = ByteArrayOutputStream()
        while (resp.size() < 8) {
            val m = read()
            if (m.arg1 != local.first) continue
            if (m.cmd == AdbWire.WRTE) {
                resp.write(m.data)
                send(AdbWire.OKAY, local.first, local.second)
            } else if (m.cmd == AdbWire.CLSE) {
                throw IOException("O projetor fechou o envio")
            }
        }
        val r = resp.toByteArray()
        val id = String(r, 0, 4, Charsets.US_ASCII)
        if (id != "OKAY") {
            val len = ByteBuffer.wrap(r, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            val msg = String(r, 8, minOf(len, r.size - 8).coerceAtLeast(0), Charsets.UTF_8)
            closeStream(local)
            throw IOException("Falha no envio: $msg")
        }
        writeStream(local, AdbWire.syncPacket("QUIT", 0))
        closeStream(local)
    }

    // ---------------- internals ----------------

    /** Returns (local id, remote id). */
    private fun open(destination: String): Pair<Int, Int> {
        if (!connected) throw IOException("Sem conexão com o projetor")
        val local = nextLocalId++
        send(AdbWire.OPEN, local, 0, AdbWire.cstring(destination))
        while (true) {
            val m = read()
            if (m.arg1 != local) continue
            if (m.cmd == AdbWire.OKAY) return local to m.arg0
            if (m.cmd == AdbWire.CLSE) throw IOException("O projetor recusou: $destination")
        }
    }

    private fun writeStream(stream: Pair<Int, Int>, payload: ByteArray) {
        var off = 0
        while (off < payload.size) {
            val n = minOf(maxPayload, payload.size - off)
            send(AdbWire.WRTE, stream.first, stream.second, payload.copyOfRange(off, off + n))
            off += n
            while (true) {
                val m = read()
                if (m.arg1 != stream.first) continue
                if (m.cmd == AdbWire.OKAY) break
                if (m.cmd == AdbWire.WRTE) {
                    send(AdbWire.OKAY, stream.first, stream.second)
                    continue
                }
                if (m.cmd == AdbWire.CLSE) throw IOException("O projetor fechou a conexão")
            }
        }
    }

    private fun closeStream(stream: Pair<Int, Int>) {
        send(AdbWire.CLSE, stream.first, stream.second)
        val s = socket ?: return
        val old = s.soTimeout
        try {
            s.soTimeout = 2_000
            while (true) {
                val m = read()
                if (m.cmd == AdbWire.CLSE && m.arg1 == stream.first) break
            }
        } catch (_: IOException) {
        } finally {
            runCatching { s.soTimeout = old }
        }
    }

    private fun send(cmd: Int, arg0: Int, arg1: Int, data: ByteArray? = null) {
        val out = output ?: throw IOException("Sem conexão com o projetor")
        out.write(AdbWire.encode(cmd, arg0, arg1, data))
        out.flush()
    }

    private fun read(): AdbWire.Message {
        val inp = input ?: throw IOException("Sem conexão com o projetor")
        val head = ByteArray(24)
        inp.readFully(head)
        val h = try {
            AdbWire.header(head)
        } catch (e: IllegalArgumentException) {
            throw IOException(e.message)
        }
        val data = ByteArray(h[3])
        inp.readFully(data)
        return AdbWire.Message(h[0], h[1], h[2], data)
    }

    private fun readFully(s: InputStream, buf: ByteArray): Int {
        var off = 0
        while (off < buf.size) {
            val n = s.read(buf, off, buf.size - off)
            if (n < 0) break
            off += n
        }
        return off
    }
}
