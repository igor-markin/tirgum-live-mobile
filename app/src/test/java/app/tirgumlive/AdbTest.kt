package app.tirgumlive

import android.util.Base64
import app.tirgumlive.adb.AdbKey
import app.tirgumlive.adb.AdbMessage
import app.tirgumlive.adb.AdbProtocol
import app.tirgumlive.adb.SelfSigned
import app.tirgumlive.shell.ShellMain
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPrivateKey
import java.security.spec.PKCS8EncodedKeySpec

/** The app's own Wireless debugging client: what can be checked without a phone. Pairing itself needs a real adbd. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class AdbTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun certificateParsesAndVerifies() {
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val der = SelfSigned.certificate(pair.private, pair.public)
        val cert = CertificateFactory.getInstance("X.509").generateCertificate(der.inputStream()) as X509Certificate
        cert.verify(pair.public)
        cert.checkValidity()
        assertEquals("CN=Tirgum", cert.subjectX500Principal.name)
        assertArrayEquals(pair.public.encoded, cert.publicKey.encoded)
    }

    /** The key is made once; its public part is what adbd expects: base64 of 524 bytes, then the name. */
    @Test fun keyIsKeptAndEncodedForAdbd() {
        val file = File(folder.root, "adb/key.pk8")
        val first = AdbKey(file, "Tirgum").adbPublicKey
        assertArrayEquals(first, AdbKey(file, "Tirgum").adbPublicKey)
        val text = first.toString(Charsets.US_ASCII)
        assertTrue(text.endsWith(" Tirgum\u0000"))
        val raw = Base64.decode(text.substringBefore(' '), Base64.DEFAULT)
        assertEquals(524, raw.size)
        val buffer = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(64, buffer.int)
        val n0inv = buffer.int.toLong() and 0xffffffffL
        val modulus = BigInteger(1, ByteArray(256).also { buffer.get(it) }.reversedArray())
        val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(file.readBytes())) as RSAPrivateKey
        assertEquals(key.modulus, modulus)
        val word = BigInteger.ONE.shiftLeft(32)
        assertEquals(word - BigInteger.ONE, (modulus * BigInteger.valueOf(n0inv)).mod(word))
        val rr = BigInteger(1, ByteArray(256).also { buffer.get(it) }.reversedArray())
        assertEquals(BigInteger.ONE.shiftLeft(4096).mod(modulus), rr)
        assertEquals(65537, buffer.int)
    }

    /** A damaged key file does not stop the app: a new key is made (and the phone is paired again). */
    @Test fun damagedKeyIsMadeAgain() {
        val file = folder.newFile("key.pk8").apply { writeText("not a key") }
        assertTrue(AdbKey(file, "Tirgum").adbPublicKey.isNotEmpty())
        assertTrue(file.length() > 1000)
    }

    @Test fun messageHasTheAdbHeader() {
        val m = AdbMessage(AdbProtocol.A_OPEN, 1, 0, "shell:true")
        val b = ByteBuffer.wrap(m.toByteArray()).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("OPEN", ByteArray(4).also { b.get(it) }.toString(Charsets.US_ASCII))
        assertEquals(listOf(1, 0, 11), List(3) { b.int })
        assertEquals("shell:true\u0000".sumOf { it.code }, b.int)
        assertTrue(m.validate())
        assertFalse(AdbMessage(m.command, 1, 0, m.data_length, m.data_crc32 + 1, m.magic, m.data).validate())
    }

    /** The old shell process starts only an installed APK: the path goes into a shell command. */
    @Test fun relaunchTakesOnlyAnInstalledApk() {
        assertTrue(ShellMain.isInstalledApk("/data/app/~~aB3_x==/io.github.igor_markin.tirgumlive-Zz9-_w==/base.apk"))
        for (bad in listOf("/sdcard/base.apk", "/data/app/x'; id; '/base.apk", "/data/app/a b/base.apk", "/data/app/x/base.apk; id", "/data/app/../local/tmp/base.apk"))
            assertFalse(bad, ShellMain.isInstalledApk(bad))
    }
}
