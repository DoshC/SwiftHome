package dev.swifthome.launcher.cleanup

import android.content.Context
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher

/**
 * Minimal ADB client that talks to the TV's *own* network debugging service
 * (127.0.0.1:5555). It lets SwiftHome disable/enable preinstalled apps the
 * same way `adb shell pm disable-user` does from a computer - offline, with no
 * extra app. The first time, the TV asks "Allow debugging?" for SwiftHome's key.
 *
 * Implements just the legacy ADB transport: CNXN, AUTH (RSA), OPEN shell, WRTE, CLSE.
 * Everything blocks: call from a background thread.
 */
class LocalAdb(context: Context) {

    private val keyDir = File(context.filesDir, "adbkey").apply { mkdirs() }

    /** Runs `shell:[command]` and returns its output. Throws [IOException] on failure. */
    fun shell(command: String, port: Int = DEFAULT_PORT): String {
        Socket().use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1", port), CONNECT_TIMEOUT_MS)
            // Long enough for the user to answer the "Allow debugging?" prompt.
            socket.soTimeout = AUTH_TIMEOUT_MS
            val input = DataInputStream(socket.getInputStream())
            val output = socket.getOutputStream()

            send(output, CNXN, VERSION, MAX_PAYLOAD, "host::\u0000".toByteArray())
            authenticate(input, output)

            socket.soTimeout = IO_TIMEOUT_MS
            send(output, OPEN, LOCAL_ID, 0, "shell:$command\u0000".toByteArray())
            val result = ByteArrayOutputStream()
            while (true) {
                val m = read(input)
                when (m.command) {
                    OKAY -> Unit
                    WRTE -> {
                        result.write(m.payload)
                        send(output, OKAY, LOCAL_ID, m.arg0, ByteArray(0))
                    }
                    CLSE -> return result.toString("UTF-8")
                    else -> Unit
                }
            }
        }
    }

    /** CNXN handshake; signs the device token, or offers our public key (TV shows the prompt). */
    private fun authenticate(input: DataInputStream, output: OutputStream) {
        var offeredKey = false
        var signed = false
        while (true) {
            val m = read(input)
            when (m.command) {
                CNXN -> return
                AUTH -> if (m.arg0 == AUTH_TOKEN) {
                    if (!signed) {
                        signed = true
                        send(output, AUTH, AUTH_SIGNATURE, 0, sign(m.payload))
                    } else if (!offeredKey) {
                        offeredKey = true
                        send(output, AUTH, AUTH_RSAPUBLICKEY, 0, publicKeyBlob())
                    } else {
                        throw IOException("debugging not allowed")
                    }
                }
                else -> throw IOException("unexpected ADB reply")
            }
        }
    }

    // --- Keys -----------------------------------------------------------------

    private val keyPair: KeyPair by lazy { loadOrCreateKey() }

    private fun loadOrCreateKey(): KeyPair {
        val priv = File(keyDir, "private.der")
        val pub = File(keyDir, "public.der")
        val kf = KeyFactory.getInstance("RSA")
        if (priv.exists() && pub.exists()) {
            return KeyPair(
                kf.generatePublic(X509EncodedKeySpec(pub.readBytes())),
                kf.generatePrivate(PKCS8EncodedKeySpec(priv.readBytes())),
            )
        }
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        priv.writeBytes(pair.private.encoded)
        pub.writeBytes(pair.public.encoded)
        return pair
    }

    /** adbd checks RSA_sign(SHA1, token): PKCS#1 v1.5 over the SHA-1 DigestInfo prefix + token. */
    private fun sign(token: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, keyPair.private)
        return cipher.doFinal(SHA1_DIGEST_INFO + token)
    }

    /** Public key in Android's "mincrypt" layout, base64, plus a name - as adbkey.pub. */
    private fun publicKeyBlob(): ByteArray {
        val key = keyPair.public as RSAPublicKey
        val words = 2048 / 32
        val r32 = BigInteger.ONE.shiftLeft(32)
        val n = key.modulus
        val n0inv = r32.subtract(n.mod(r32).modInverse(r32)).toInt()
        val rr = BigInteger.ONE.shiftLeft(4096).mod(n)

        val buf = ByteBuffer.allocate(4 + 4 + words * 4 * 2 + 4).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(words)
        buf.putInt(n0inv)
        putLittleWords(buf, n, words)
        putLittleWords(buf, rr, words)
        buf.putInt(key.publicExponent.toInt())
        val b64 = Base64.encodeToString(buf.array(), Base64.NO_WRAP)
        return "$b64 SwiftHome@tv\u0000".toByteArray()
    }

    private fun putLittleWords(buf: ByteBuffer, value: BigInteger, words: Int) {
        val mask = BigInteger.valueOf(0xFFFFFFFFL)
        var v = value
        repeat(words) {
            buf.putInt(v.and(mask).toInt())
            v = v.shiftRight(32)
        }
    }

    // --- Wire format ------------------------------------------------------------

    private class Message(val command: Int, val arg0: Int, val arg1: Int, val payload: ByteArray)

    private fun send(out: OutputStream, command: Int, arg0: Int, arg1: Int, payload: ByteArray) {
        val header = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(command).putInt(arg0).putInt(arg1).putInt(payload.size)
            .putInt(payload.sumOf { it.toInt() and 0xFF })
            .putInt(command.inv())
        out.write(header.array())
        out.write(payload)
        out.flush()
    }

    private fun read(input: DataInputStream): Message {
        val header = ByteArray(24)
        input.readFully(header)
        val b = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val command = b.int
        val arg0 = b.int
        val arg1 = b.int
        val length = b.int
        if (length < 0 || length > 1 shl 20) throw IOException("bad ADB packet")
        val payload = ByteArray(length)
        input.readFully(payload)
        return Message(command, arg0, arg1, payload)
    }

    companion object {
        const val DEFAULT_PORT = 5555
        private const val CONNECT_TIMEOUT_MS = 2_000
        private const val AUTH_TIMEOUT_MS = 60_000
        private const val IO_TIMEOUT_MS = 15_000
        private const val VERSION = 0x01000000
        private const val MAX_PAYLOAD = 4096
        private const val LOCAL_ID = 1

        private const val CNXN = 0x4e584e43
        private const val AUTH = 0x48545541
        private const val OPEN = 0x4e45504f
        private const val OKAY = 0x59414b4f
        private const val WRTE = 0x45545257
        private const val CLSE = 0x45534c43

        private const val AUTH_TOKEN = 1
        private const val AUTH_SIGNATURE = 2
        private const val AUTH_RSAPUBLICKEY = 3

        private val SHA1_DIGEST_INFO = byteArrayOf(
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14,
        )
    }
}
