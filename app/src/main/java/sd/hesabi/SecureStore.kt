package sd.hesabi

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * تخزين محلي مشفّر: AES-256-GCM بمفتاح داخل Android Keystore (لا يخرج من الجهاز).
 * الكتابة عبر ملف مؤقت ثم استبدال، مع نسخة احتياطية سليمة، ولا يُحذف أي ملف تالف (يُعاد تسميته فقط).
 */
class SecureStore(private val ctx: Context) {
    private val main get() = File(ctx.filesDir, "hesabi.dat")
    private val bak get() = File(ctx.filesDir, "hesabi.bak")
    private val tmp get() = File(ctx.filesDir, "hesabi.tmp")

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return g.generateKey()
    }

    private fun enc(text: String): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val iv = c.iv
        val body = c.doFinal(text.toByteArray(Charsets.UTF_8))
        return byteArrayOf(iv.size.toByte()) + iv + body
    }

    private fun dec(b: ByteArray): String {
        val n = b[0].toInt()
        val iv = b.copyOfRange(1, 1 + n)
        val body = b.copyOfRange(1 + n, b.size)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return String(c.doFinal(body), Charsets.UTF_8)
    }

    fun save(json: String) {
        tmp.writeBytes(enc(json))
        // لا نكتب فوق النسخة الاحتياطية إلا إذا كان الملف الحالي سليماً فعلاً
        if (main.exists() && runCatching { dec(main.readBytes()) }.isSuccess) main.copyTo(bak, overwrite = true)
        if (!tmp.renameTo(main)) {
            main.delete()
            tmp.renameTo(main)
        }
    }

    fun load(): String? {
        for (f in listOf(main, bak)) {
            if (!f.exists()) continue
            try {
                return dec(f.readBytes())
            } catch (_: Exception) {
                f.renameTo(File(ctx.filesDir, "hesabi.corrupt." + System.currentTimeMillis()))
            }
        }
        return null
    }

    private companion object {
        const val ALIAS = "hesabi_key"
    }
}
