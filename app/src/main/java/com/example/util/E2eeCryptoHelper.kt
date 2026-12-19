package com.example.util

import android.content.Context
import android.util.Base64
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object E2eeCryptoHelper {
    private const val E2EE_PREFIX = "e2ee:"
    private const val PREF_PREFIX = "chatwave_e2ee_"
    private const val KEY_PRIV = "ec_priv_b64"
    private const val KEY_PUB = "ec_pub_b64"

    private fun prefs(context: Context, uid: String) =
        context.applicationContext.getSharedPreferences("$PREF_PREFIX$uid", Context.MODE_PRIVATE)

    @Synchronized
    fun getOrCreatePublicKeyBase64(context: Context, uid: String): String {
        if (uid.isBlank()) return ""
        val sp = prefs(context, uid)
        val existingPub = sp.getString(KEY_PUB, null)
        val existingPriv = sp.getString(KEY_PRIV, null)
        if (!existingPub.isNullOrBlank() && !existingPriv.isNullOrBlank()) {
            return existingPub
        }
        return try {
            val kpg = KeyPairGenerator.getInstance("EC")
            kpg.initialize(ECGenParameterSpec("secp256r1"))
            val kp = kpg.generateKeyPair()
            val pubB64 = Base64.encodeToString(kp.public.encoded, Base64.NO_WRAP)
            val privB64 = Base64.encodeToString(kp.private.encoded, Base64.NO_WRAP)
            sp.edit()
                .putString(KEY_PUB, pubB64)
                .putString(KEY_PRIV, privB64)
                .apply()
            pubB64
        } catch (_: Exception) {
            ""
        }
    }

    private fun getPrivateKey(context: Context, uid: String): PrivateKey? {
        val privB64 = prefs(context, uid).getString(KEY_PRIV, null) ?: return null
        return try {
            val bytes = Base64.decode(privB64, Base64.NO_WRAP)
            KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(bytes))
        } catch (_: Exception) {
            null
        }
    }

    private fun decodePublicKey(pubB64: String): PublicKey? {
        if (pubB64.isBlank()) return null
        return try {
            val bytes = Base64.decode(pubB64, Base64.NO_WRAP)
            KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes))
        } catch (_: Exception) {
            null
        }
    }

    private fun deriveSharedAesKey(
        context: Context,
        myUid: String,
        peerPublicKeyB64: String
    ): SecretKeySpec? {
        val priv = getPrivateKey(context, myUid) ?: run {
            getOrCreatePublicKeyBase64(context, myUid)
            getPrivateKey(context, myUid)
        } ?: return null
        val peerPub = decodePublicKey(peerPublicKeyB64) ?: return null
        return try {
            val ka = KeyAgreement.getInstance("ECDH")
            ka.init(priv)
            ka.doPhase(peerPub, true)
            val secret = ka.generateSecret()
            val aesKeyBytes = MessageDigest.getInstance("SHA-256").digest(secret)
            SecretKeySpec(aesKeyBytes, "AES")
        } catch (_: Exception) {
            null
        }
    }

    fun isEncryptedPayload(text: String): Boolean = text.startsWith(E2EE_PREFIX)

    fun encryptMessage(
        context: Context,
        myUid: String,
        peerPublicKeyB64: String,
        plaintext: String
    ): String {
        if (plaintext.isBlank() || peerPublicKeyB64.isBlank()) return plaintext
        val aesKey = deriveSharedAesKey(context, myUid, peerPublicKeyB64) ?: return plaintext
        return try {
            val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
            val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
            val cipherB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
            "$E2EE_PREFIX$ivB64:$cipherB64"
        } catch (_: Exception) {
            plaintext
        }
    }

    fun decryptMessage(
        context: Context,
        myUid: String,
        peerPublicKeyB64: String,
        payload: String
    ): String {
        if (!isEncryptedPayload(payload)) return payload
        if (peerPublicKeyB64.isBlank()) return "🔒 Encrypted message (awaiting peer key)"
        val body = payload.removePrefix(E2EE_PREFIX)
        val sep = body.indexOf(':')
        if (sep <= 0 || sep >= body.lastIndex) return "🔒 Encrypted message"
        val ivB64 = body.substring(0, sep)
        val cipherB64 = body.substring(sep + 1)
        val aesKey = deriveSharedAesKey(context, myUid, peerPublicKeyB64)
            ?: return "🔒 Encrypted message (key unavailable)"
        return try {
            val iv = Base64.decode(ivB64, Base64.NO_WRAP)
            val encrypted = Base64.decode(cipherB64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (_: Exception) {
            "🔒 Encrypted on another device key"
        }
    }

    fun safetyFingerprint(myPubB64: String, peerPubB64: String): String {
        if (myPubB64.isBlank() || peerPubB64.isBlank()) return "Not verified"
        val pair = listOf(myPubB64, peerPubB64).sorted().joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256").digest(pair.toByteArray(Charsets.UTF_8))
        return digest.take(12).chunked(2).joinToString(" ") { bytes ->
            val v = ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
            (v % 10000).toString().padStart(4, '0')
        }
    }

    /**
     * Generates a deterministic 60-digit (12 x 5-digit) E2EE Safety Number matching WhatsApp/Signal format.
     */
    fun safetyNumber60Digit(myPubB64: String, peerPubB64: String): String {
        if (myPubB64.isBlank() || peerPubB64.isBlank()) return "00000 ".repeat(12).trim()
        val pair = listOf(myPubB64, peerPubB64).sorted().joinToString("|")
        val md = MessageDigest.getInstance("SHA-256")
        val d1 = md.digest(pair.toByteArray(Charsets.UTF_8))
        val d2 = md.digest(d1 + pair.toByteArray(Charsets.UTF_8))
        val combined = d1 + d2 // 64 bytes -> take 12 chunks of 5 bytes? 12 * 4 bytes = 48 bytes
        val blocks = (0 until 12).map { idx ->
            val off = idx * 4
            val v = ((combined[off].toLong() and 0xFFL) shl 24) or
                ((combined[off + 1].toLong() and 0xFFL) shl 16) or
                ((combined[off + 2].toLong() and 0xFFL) shl 8) or
                (combined[off + 3].toLong() and 0xFFL)
            (v % 100_000L).toString().padStart(5, '0')
        }
        return blocks.joinToString(" ")
    }

    fun safetyQrPayload(myUid: String, peerUid: String, myPubB64: String, peerPubB64: String): String {
        val code = safetyNumber60Digit(myPubB64, peerPubB64).replace(" ", "")
        val uids = listOf(myUid, peerUid).sorted().joinToString(":")
        return "chatwave://safety?u=$uids&c=$code"
    }
}
