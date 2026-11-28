package app.dzz.copilot.projector

import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * The ADB wire format (pure, no sockets): 24-byte little-endian headers and the RSA key
 * handshake the projector asks for when "secure ADB" is on. Same protocol the PC's adb speaks
 * to 192.168.0.84:5555, so the phone needs no PC in the middle.
 */
object AdbWire {
    const val CNXN = 0x4e584e43
    const val OPEN = 0x4e45504f
    const val OKAY = 0x59414b4f
    const val CLSE = 0x45534c43
    const val WRTE = 0x45545257
    const val AUTH = 0x48545541
    const val STLS = 0x534c5453

    const val VERSION = 0x01000001
    const val MAX_PAYLOAD = 256 * 1024

    const val AUTH_TOKEN = 1
    const val AUTH_SIGNATURE = 2
    const val AUTH_RSAPUBLICKEY = 3

    class Message(val cmd: Int, val arg0: Int, val arg1: Int, val data: ByteArray)

    fun encode(cmd: Int, arg0: Int, arg1: Int, data: ByteArray? = null): ByteArray {
        val len = data?.size ?: 0
        var sum = 0
        data?.forEach { sum += it.toInt() and 0xff }
        val b = ByteBuffer.allocate(24 + len).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(cmd).putInt(arg0).putInt(arg1).putInt(len).putInt(sum).putInt(cmd.inv())
        if (data != null) b.put(data)
        return b.array()
    }

    /** Header fields: cmd, arg0, arg1, payload length. Throws on a header that is not ADB. */
    fun header(head: ByteArray): IntArray {
        require(head.size >= 24) { "Cabeçalho ADB curto" }
        val h = ByteBuffer.wrap(head, 0, 24).order(ByteOrder.LITTLE_ENDIAN)
        val cmd = h.int
        val arg0 = h.int
        val arg1 = h.int
        val len = h.int
        h.int // checksum (ignored since adb 1.0.0.1)
        val magic = h.int
        if (magic != cmd.inv() || len < 0 || len > 16 * 1024 * 1024) throw IllegalArgumentException("Pacote ADB inválido")
        return intArrayOf(cmd, arg0, arg1, len)
    }

    fun syncPacket(id: String, value: Int, body: ByteArray? = null): ByteArray {
        val len = body?.size ?: 0
        val b = ByteBuffer.allocate(8 + len).order(ByteOrder.LITTLE_ENDIAN)
        b.put(id.toByteArray(Charsets.US_ASCII)).putInt(value)
        if (body != null) b.put(body)
        return b.array()
    }

    fun cstring(text: String): ByteArray = (text + "\u0000").toByteArray(Charsets.UTF_8)
}

/** The phone's own ADB identity: an RSA-2048 key, like ~/.android/adbkey on a PC. */
object AdbKeys {
    /** DER prefix of a SHA-1 DigestInfo: adb's RSA_sign(NID_sha1, token) signs prefix + token. */
    private val SHA1_PREFIX = byteArrayOf(
        0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14,
    )

    fun generate(): KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()

    fun save(pair: KeyPair): String {
        val enc = Base64.getEncoder()
        return enc.encodeToString(pair.private.encoded) + "\n" + enc.encodeToString(pair.public.encoded)
    }

    fun load(text: String): KeyPair? = runCatching {
        val lines = text.trim().lines()
        val dec = Base64.getDecoder()
        val kf = KeyFactory.getInstance("RSA")
        KeyPair(
            kf.generatePublic(X509EncodedKeySpec(dec.decode(lines[1].trim()))),
            kf.generatePrivate(PKCS8EncodedKeySpec(dec.decode(lines[0].trim()))),
        )
    }.getOrNull()

    /** Signs the 20-byte AUTH token the way adbd checks it (PKCS#1 v1.5 over a SHA-1 DigestInfo). */
    fun sign(key: PrivateKey, token: ByteArray): ByteArray {
        val sig = Signature.getInstance("NONEwithRSA")
        sig.initSign(key)
        sig.update(SHA1_PREFIX)
        sig.update(token)
        return sig.sign()
    }

    /**
     * Android's own public key format (android_pubkey_encode): words, n0inv, modulus, R^2 mod n,
     * exponent, all little-endian; then base64 + " name" + NUL. adbd shows this to the user.
     */
    fun androidPublicKey(key: RSAPublicKey, name: String): ByteArray {
        val words = 64
        val n = key.modulus
        require(n.bitLength() <= words * 32) { "Chave RSA precisa ter 2048 bits" }
        val two32 = BigInteger.ONE.shiftLeft(32)
        val n0inv = n.mod(two32).modInverse(two32).negate().mod(two32).toLong().toInt()
        val rr = BigInteger.ONE.shiftLeft(words * 32 * 2).mod(n)
        val b = ByteBuffer.allocate(4 + 4 + words * 4 * 2 + 4).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(words).putInt(n0inv)
        b.put(littleEndian(n, words * 4))
        b.put(littleEndian(rr, words * 4))
        b.putInt(key.publicExponent.toInt())
        val text = Base64.getEncoder().encodeToString(b.array()) + " " + name
        return AdbWire.cstring(text)
    }

    private fun littleEndian(value: BigInteger, size: Int): ByteArray {
        val big = value.toByteArray() // big-endian, may carry a leading sign byte
        val out = ByteArray(size)
        for (i in big.indices) {
            val pos = big.size - 1 - i
            if (i < size) out[i] = big[pos]
        }
        return out
    }
}
