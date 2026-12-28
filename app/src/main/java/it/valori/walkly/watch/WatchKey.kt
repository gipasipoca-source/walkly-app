package it.valori.walkly.watch

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** La chiave dell'orologio: resta sul telefono, cifrata con una chiave del Keystore di Android che non può uscirne. */
object WatchKey {
    private const val ALIAS = "watch"
    private fun prefs(c: Context) = c.getSharedPreferences("watch", Context.MODE_PRIVATE)

    /** Accetta 32 cifre esadecimali, anche con 0x davanti o spazi in mezzo; null se non è una chiave. */
    fun parse(text: String): ByteArray? {
        val hex = text.filterNot { it.isWhitespace() }.removePrefix("0x").removePrefix("0X")
        if (hex.length != 32 || hex.any { Character.digit(it, 16) < 0 || it.code > 127 }) return null
        return ByteArray(16) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    fun exists(c: Context): Boolean = prefs(c).contains("key")

    fun save(c: Context, key: ByteArray): Boolean = try {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, master()) }
        prefs(c).edit().putString("key", Base64.encodeToString(cipher.iv + cipher.doFinal(key), Base64.NO_WRAP)).apply()
        true
    } catch (e: Exception) {
        false
    }

    fun load(c: Context): ByteArray? = try {
        val data = Base64.decode(requireNotNull(prefs(c).getString("key", null)), Base64.NO_WRAP)
        Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, master(), GCMParameterSpec(128, data, 0, 12))
            doFinal(data, 12, data.size - 12)
        }
    } catch (e: Exception) {
        null
    }

    fun clear(c: Context) = prefs(c).edit().remove("key").apply()

    private fun master(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build(),
            )
            generateKey()
        }
    }
}
