package net.kaki87.swile

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val KEY_ALIAS = "swile_password"
private const val DIRECTORY = "https://directory.swile.co"
private const val BFF = "https://employee-bff-api.swile.co"
private const val NEOBANK = "https://neobank-api.swile.co"
private const val CLIENT_ID = "533bf5c8dbd05ef18fd01e2bbbab3d7f69e3511dd08402862b5de63b9a238923"

class ApiException(val status: Int, message: String, val code: String? = null) : Exception(message)

/** Token and optional password, kept in app-private storage. The password is encrypted with an Android Keystore key. */
class Session(context: Context) {
    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)

    var email: String
        get() = prefs.getString("email", "") ?: ""
        set(v) = prefs.edit().putString("email", v).apply()

    var savedPassword: String?
        get() = prefs.getString("password", null)?.let { runCatching { decrypt(it) }.getOrNull() }
        set(v) {
            if (v == null) prefs.edit().remove("password").apply()
            else prefs.edit().putString("password", encrypt(v)).apply()
        }

    var refreshToken: String?
        get() = prefs.getString("refreshToken", null)
        set(v) = prefs.edit().putString("refreshToken", v).apply()

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply { init(spec) }.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val data = cipher.iv + cipher.doFinal(plain.toByteArray())
        return Base64.encodeToString(data, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val data = Base64.decode(encoded, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            .apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12)) }
        return String(cipher.doFinal(data, 12, data.size - 12))
    }

    val token: String?
        get() = if (System.currentTimeMillis() < prefs.getLong("expiresAt", 0)) prefs.getString("token", null) else null

    fun saveAuth(accessToken: String, refresh: String?, expiresInSeconds: Long) {
        prefs.edit()
            .putString("token", accessToken)
            .putString("refreshToken", refresh)
            .putLong("expiresAt", System.currentTimeMillis() + (expiresInSeconds - 60) * 1000)
            .apply()
    }

    fun clearToken() = prefs.edit().remove("token").remove("expiresAt").remove("refreshToken").apply()
}

class Api(private val session: Session) {

    fun login(email: String, password: String, authenticationCode: String? = null) {
        val params = mutableListOf(
            "grant_type" to "password",
            "client_id" to CLIENT_ID,
            "username" to email,
            "password" to password,
        )
        if (!authenticationCode.isNullOrBlank()) params.add("authentication_code" to authenticationCode)
        val form = formBody(*params.toTypedArray())
        val res = json(call("POST", "$DIRECTORY/oauth/token", form, "application/x-www-form-urlencoded", auth = false))
            ?: throw ApiException(0, "Réponse vide")
        session.email = email
        session.saveAuth(res.getString("access_token"), res.optString("refresh_token").takeIf { it.isNotBlank() && it != "null" }, res.optLong("expires_in", 3600))
    }

    fun refresh(): Boolean {
        val refresh = session.refreshToken ?: return false
        return try {
            val form = formBody(
                "grant_type" to "refresh_token",
                "client_id" to CLIENT_ID,
                "refresh_token" to refresh,
            )
            val res = json(call("POST", "$DIRECTORY/oauth/token", form, "application/x-www-form-urlencoded", auth = false))
                ?: return false
            session.saveAuth(res.getString("access_token"), res.optString("refresh_token", refresh), res.optLong("expires_in", 3600))
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getWallets(): JSONObject {
        return json(call("GET", "$BFF/api/wallets/get-wallets", auth = true, apiVersion = 1))
            ?: throw ApiException(0, "Réponse vide")
    }

    fun getWalletOperations(walletId: String, before: String? = null, per: Int = 20): JSONObject {
        val q = StringBuilder("$NEOBANK/api/v1/operations/list-wallet-operations?wallet_id=${enc(walletId)}&per=$per")
        if (!before.isNullOrBlank()) q.append("&before=${enc(before)}")
        return json(call("GET", q.toString(), auth = true, apiVersion = 1))
            ?: throw ApiException(0, "Empty response")
    }

    fun getUserOperations(before: String? = null, per: Int = 20): JSONObject {
        val q = StringBuilder("$NEOBANK/api/v1/operations/list-user-operations?per=$per")
        if (!before.isNullOrBlank()) q.append("&before=${enc(before)}")
        return json(call("GET", q.toString(), auth = true, apiVersion = 1))
            ?: throw ApiException(0, "Empty response")
    }

    // The original app pages operation lists with `before`, so the cursor is sent under that name.
    fun getUserOperationsV3(before: String? = null, per: Int = 20): JSONObject {
        val q = StringBuilder("$NEOBANK/api/v3/user/operations?per=$per")
        if (!before.isNullOrBlank()) q.append("&before=${enc(before)}")
        return json(call("GET", q.toString(), auth = true))
            ?: throw ApiException(0, "Empty response")
    }

    private fun formBody(vararg pairs: Pair<String, String>): String =
        pairs.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun call(method: String, url: String, body: String? = null, type: String? = null, auth: Boolean = false, apiVersion: Int? = null): String? {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("Accept", "application/json")
            if (apiVersion != null) conn.setRequestProperty("X-API-Version", apiVersion.toString())
            if (auth) conn.setRequestProperty("Authorization", "Bearer " + (session.token ?: throw ApiException(401, "Session expired")))
            if (body != null) {
                conn.doOutput = true
                if (type != null) conn.setRequestProperty("Content-Type", type)
                conn.outputStream.use { it.write(body.toByteArray()) }
            }
            val status = conn.responseCode
            val text = (if (status < 400) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }
            if (status >= 400) {
                val o = errorBody(text)
                val code = o?.optString("code")?.ifEmpty { o.optString("error") }?.ifEmpty { null }
                throw ApiException(status, errorMessage(o, text) ?: "Error $status", code)
            }
            return text?.takeIf { it.isNotBlank() }
        } finally {
            conn.disconnect()
        }
    }

    private fun errorBody(text: String?): JSONObject? = runCatching { JSONObject(text!!) }.getOrNull()

    private fun errorMessage(o: JSONObject?, text: String?): String? =
        o?.optString("error_description")?.ifEmpty { o.optString("message").ifEmpty { o.optString("error") } }?.ifEmpty { null }
            ?: text?.takeIf { it.isNotBlank() }

    private fun parse(text: String?): Any? = text?.let { JSONTokener(it).nextValue() }
    private fun json(text: String?): JSONObject? = parse(text) as? JSONObject
}

fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key)
fun JSONObject.obj(key: String): JSONObject? = optJSONObject(key)
fun JSONObject.arr(key: String): JSONArray = optJSONArray(key) ?: JSONArray()
inline fun JSONArray.forEachObject(block: (JSONObject) -> Unit) {
    for (i in 0 until length()) optJSONObject(i)?.let(block)
}
