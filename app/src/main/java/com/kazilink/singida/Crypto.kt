package com.kazilink.singida

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.*
import java.security.spec.*
import java.util.Base64
import javax.crypto.*
import javax.crypto.spec.*

object Crypto {
    fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    private fun decode(value: String) = Base64.getDecoder().decode(value)

    fun derive(pair: KeyPair, remote: String, chat: String): SecretKey {
        val public = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(decode(remote)))
        val secret = KeyAgreement.getInstance("ECDH").run {
            init(pair.private)
            doPhase(public, true)
            generateSecret()
        }
        val hmac = Mac.getInstance("HmacSHA256")
        hmac.init(SecretKeySpec(ByteArray(32), "HmacSHA256"))
        val prk = hmac.doFinal(secret)
        hmac.init(SecretKeySpec(prk, "HmacSHA256"))
        return SecretKeySpec(hmac.doFinal("KaziLink-v1/$chat".toByteArray() + 1.toByte()), "AES")
    }

    fun seal(key: SecretKey, data: ByteArray, aad: String): Map<String, String> {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        require(cipher.iv.size == 12)
        cipher.updateAAD(aad.toByteArray())
        return mapOf("cipherText" to encode(cipher.doFinal(data)), "iv" to encode(cipher.iv))
    }

    fun unseal(key: SecretKey, data: String, iv: String, aad: String): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, decode(iv)))
        cipher.updateAAD(aad.toByteArray())
        return cipher.doFinal(decode(data))
    }
}

object Identity {
    private val pairs = mutableMapOf<String, KeyPair>()
    @Synchronized fun get(context: Context, uid: String): KeyPair = pairs.getOrPut(uid) {
        val alias = "singida.$uid"
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val curve = ECGenParameterSpec("secp256r1")
        if (Build.VERSION.SDK_INT >= 31) {
            if (!keys.containsAlias(alias)) {
                KeyPairGenerator.getInstance("EC", "AndroidKeyStore").apply {
                    initialize(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_AGREE_KEY)
                        .setAlgorithmParameterSpec(curve).build())
                    generateKeyPair()
                }
            }
            KeyPair(keys.getCertificate(alias).publicKey, keys.getKey(alias, null) as PrivateKey)
        } else {
            // Android 8–11 can protect a wrapping key but cannot perform Keystore ECDH.
            val wrapping = keys.getKey(alias, null) as? SecretKey ?:
                KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
                    init(KeyGenParameterSpec.Builder(alias,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setKeySize(256).setBlockModes("GCM").setEncryptionPaddings("NoPadding").build())
                    generateKey()
                }
            val prefs = context.getSharedPreferences(alias, Context.MODE_PRIVATE)
            val encoded = prefs.getString("public", null)
            if (encoded == null) {
                val pair = KeyPairGenerator.getInstance("EC").run { initialize(curve); generateKeyPair() }
                val sealed = Crypto.seal(wrapping, pair.private.encoded, alias)
                check(prefs.edit().putString("public", Crypto.encode(pair.public.encoded))
                    .putString("private", sealed.getValue("cipherText"))
                    .putString("iv", sealed.getValue("iv")).commit())
                pair
            } else {
                val factory = KeyFactory.getInstance("EC")
                val privateBytes = Crypto.unseal(wrapping, prefs.getString("private", null)!!,
                    prefs.getString("iv", null)!!, alias)
                KeyPair(factory.generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(encoded))),
                    factory.generatePrivate(PKCS8EncodedKeySpec(privateBytes)))
            }
        }
    }
}
