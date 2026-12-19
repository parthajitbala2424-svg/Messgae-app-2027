package com.example.util

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Forward-secrecy symmetric ratchet (HKDF-SHA256 KDF chain) and Group Sender Key helper
 * providing per-message ephemeral AES-256-GCM keys inspired by the Signal Double Ratchet.
 */
object E2eeRatchetHelper {
    private const val HMAC_ALG = "HmacSHA256"
    private const val AES_TRANSFORM = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val IV_BYTES = 12
    const val RATCHET_PREFIX = "e2ee2:"

    data class ChainState(
        val chainKey: ByteArray,
        val index: Int = 0
    )

    data class DerivedMessageKey(
        val messageKey: ByteArray,
        val nextState: ChainState
    )

    /**
     * HKDF-SHA256 Extract + Expand (RFC 5869) returning [outputLen] bytes.
     */
    fun hkdfSha256(
        ikm: ByteArray,
        salt: ByteArray = ByteArray(32),
        info: ByteArray = "ChatWave-Ratchet-v2".toByteArray(Charsets.UTF_8),
        outputLen: Int = 32
    ): ByteArray {
        val prk = hmacSha256(salt, ikm)
        val result = ByteArray(outputLen)
        var t = ByteArray(0)
        var offset = 0
        var counter = 1
        while (offset < outputLen) {
            val mac = Mac.getInstance(HMAC_ALG)
            mac.init(SecretKeySpec(prk, HMAC_ALG))
            mac.update(t)
            mac.update(info)
            mac.update(counter.toByte())
            t = mac.doFinal()
            val toCopy = minOf(t.size, outputLen - offset)
            System.arraycopy(t, 0, result, offset, toCopy)
            offset += toCopy
            counter++
        }
        return result
    }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance(HMAC_ALG)
        mac.init(SecretKeySpec(if (key.isEmpty()) ByteArray(32) else key, HMAC_ALG))
        return mac.doFinal(data)
    }

    /**
     * Steps the symmetric ratchet forward by one message, producing a unique per-message key
     * and an updated chain key so compromising a later key cannot decrypt earlier messages.
     */
    fun ratchetStep(state: ChainState): DerivedMessageKey {
        val messageKey = hmacSha256(state.chainKey, byteArrayOf(0x01))
        val nextChainKey = hmacSha256(state.chainKey, byteArrayOf(0x02))
        return DerivedMessageKey(
            messageKey = messageKey,
            nextState = ChainState(chainKey = nextChainKey, index = state.index + 1)
        )
    }

    /**
     * Derives the exact message key at [targetIndex] starting from [rootState] (max 256 steps).
     */
    fun deriveKeyAtIndex(rootState: ChainState, targetIndex: Int): ByteArray? {
        if (targetIndex < rootState.index || targetIndex - rootState.index > 256) return null
        var cur = rootState
        var msgKey: ByteArray? = null
        while (cur.index <= targetIndex) {
            val step = ratchetStep(cur)
            if (cur.index == targetIndex) {
                msgKey = step.messageKey
            }
            cur = step.nextState
        }
        return msgKey
    }

    /**
     * Generates a 32-byte Group Sender Key seed bound to a specific group chat ID.
     */
    fun generateGroupSenderKey(groupId: String, senderUid: String): ByteArray {
        val randomSeed = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val info = "ChatWave-SenderKey:$groupId:$senderUid".toByteArray(Charsets.UTF_8)
        return hkdfSha256(ikm = randomSeed, info = info, outputLen = 32)
    }

    /**
     * Encrypts plaintext with a specific ratchet message key & index, encoding as `e2ee2:<idx>:<ivB64>:<ctB64>`.
     */
    fun encryptWithMessageKey(
        plaintext: String,
        messageKey: ByteArray,
        messageIndex: Int,
        encoder: (ByteArray) -> String
    ): String {
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance(AES_TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(messageKey.copyOf(32), "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD("idx=$messageIndex".toByteArray(Charsets.UTF_8))
        val ct = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return "$RATCHET_PREFIX$messageIndex:${encoder(iv)}:${encoder(ct)}"
    }

    /**
     * Decrypts a payload encoded by [encryptWithMessageKey], verifying the GCM tag and index AAD.
     */
    fun decryptWithMessageKey(
        payload: String,
        messageKey: ByteArray,
        decoder: (String) -> ByteArray
    ): String? {
        if (!payload.startsWith(RATCHET_PREFIX)) return null
        val parts = payload.removePrefix(RATCHET_PREFIX).split(':')
        if (parts.size != 3) return null
        val idx = parts[0].toIntOrNull() ?: return null
        return try {
            val iv = decoder(parts[1])
            val ct = decoder(parts[2])
            val cipher = Cipher.getInstance(AES_TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(messageKey.copyOf(32), "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD("idx=$idx".toByteArray(Charsets.UTF_8))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }
}
