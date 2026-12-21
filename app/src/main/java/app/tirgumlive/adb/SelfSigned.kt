package app.tirgumlive.adb

import java.io.ByteArrayOutputStream
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature

/** The certificate of the adb key's TLS connection: self-signed, CN=Tirgum, 1970 to 2048. adbd looks only at its key. */
internal object SelfSigned {
    fun certificate(key: PrivateKey, public: PublicKey): ByteArray {
        val sha256Rsa = seq(tlv(0x06, 0x2a, 0x86, 0x48, 0x86, 0xf7, 0x0d, 0x01, 0x01, 0x0b), tlv(0x05))
        val name = seq(tlv(0x31, seq(tlv(0x06, 0x55, 0x04, 0x03), tlv(0x0c, "Tirgum".toByteArray()))))
        val dates = seq(tlv(0x17, "700101000000Z".toByteArray()), tlv(0x17, "480101000000Z".toByteArray()))
        val body = seq(tlv(0xa0, tlv(0x02, 0x02)), tlv(0x02, 0x01), sha256Rsa, name, dates, name, public.encoded)
        val signed = Signature.getInstance("SHA256withRSA").run { initSign(key); update(body); sign() }
        return seq(body, sha256Rsa, tlv(0x03, byteArrayOf(0) + signed))
    }

    private fun seq(vararg parts: ByteArray) = tlv(0x30, parts.fold(ByteArray(0)) { a, b -> a + b })
    private fun tlv(tag: Int, vararg value: Int) = tlv(tag, ByteArray(value.size) { value[it].toByte() })

    private fun tlv(tag: Int, value: ByteArray): ByteArray = ByteArrayOutputStream().apply {
        write(tag)
        val n = value.size
        when {
            n < 0x80 -> write(n)
            n < 0x100 -> { write(0x81); write(n) }
            else -> { write(0x82); write(n shr 8); write(n) }
        }
        write(value)
    }.toByteArray()
}
