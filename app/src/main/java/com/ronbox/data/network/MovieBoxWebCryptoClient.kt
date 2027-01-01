package com.ronbox.data.network

import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * MovieBox high-definition playback resolver ported from AnyFilm.
 *
 * The unencrypted `h5-api.aoneroom.com/wefeed-h5api-bff/subject/play` endpoint is often capped
 * at 480p. Full 720p/1080p+ streams are served by:
 *   1. `officialmoviebox.com/wefeed-h5api-bff/subject/play/v2` via an ECDH P-256 + HKDF-SHA256
 *      + HMAC-SHA256 signed session returning AES-GCM encrypted stream metadata.
 *   2. `h5.aoneroom.com/wefeed-h5-bff/web/subject/play` and `/web/subject/download` with
 *      `X-No-High-Risk-Restrict: 1`.
 */
object MovieBoxWebCryptoClient {

    private const val TAG = "MovieBoxWebCrypto"
    const val OFFICIAL_ORIGIN = "https://officialmoviebox.com"
    const val ALT_ORIGIN = "https://moviebox01.com"
    const val H5_ORIGIN = "https://h5.aoneroom.com"
    private const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    private val STALE_SESSION_REASONS = setOf(
        "KEY_MISSING",
        "KEY_EXPIRED_OR_NOT_FOUND",
        "IP_MISMATCH"
    )

    private val sessionCache = ConcurrentHashMap<String, CryptoSession>()
    private val sessionLock = Any()
    private val secureRandom = SecureRandom()

    private data class CryptoSession(
        val kid: String,
        val site: String,
        val expiresAtSec: Long,
        val serverTimeOffsetMs: Long,
        val aesKeyBytes: ByteArray,
        val signKeyBytes: ByteArray
    )

    fun resolvePlayV2(
        client: OkHttpClient,
        subjectId: String,
        detailPath: String,
        season: Int,
        episode: Int
    ): MovieBoxWebPlay? {
        if (subjectId.isBlank() || detailPath.isBlank()) return null
        for (originBase in listOf(OFFICIAL_ORIGIN, ALT_ORIGIN)) {
            val result = resolvePlayV2ForOrigin(client, originBase, subjectId, detailPath, season, episode)
            if (result != null && result.streams.isNotEmpty()) {
                return result
            }
        }
        return null
    }

    private fun resolvePlayV2ForOrigin(
        client: OkHttpClient,
        originBase: String,
        subjectId: String,
        detailPath: String,
        season: Int,
        episode: Int
    ): MovieBoxWebPlay? {
        val origin = originBase.trimEnd('/')
        val queryParams = mutableListOf(
            "subjectId" to subjectId,
            "detailPath" to detailPath
        )
        if (season > 0) {
            queryParams.add("se" to season.toString())
            queryParams.add("ep" to episode.coerceAtLeast(1).toString())
        }
        queryParams.add("streamSignType" to "1")

        val encodedQuery = queryParams.joinToString("&") { (k, v) -> "${rfcEncode(k)}=${rfcEncode(v)}" }
        val playUrl = "$origin/wefeed-h5api-bff/subject/play/v2?$encodedQuery"

        val detailSe = if (season > 0) season.toString() else ""
        val detailEp = if (season > 0) episode.coerceAtLeast(1).toString() else ""
        val referer = "$origin/movies/$detailPath?id=$subjectId&type=${rfcEncode("/movie/detail")}" +
            "&detailSe=$detailSe&detailEp=$detailEp&lang=en"

        val fingerprintJson = JSONObject()
            .put("v", 1)
            .put("d", JSONObject().put("t", TimeZone.getDefault().id))
            .put(
                "e", JSONObject()
                    .put("c", "u").put("g", "u").put("h", "u").put("m", "u")
                    .put("s", "u").put("l", "u").put("a", "u").put("p", "u").put("w", "u")
            )
            .put("url", referer)
            .put("pId", "ssr-movieboxId")
            .toString()
        val fingerprint = base64UrlEncode(fingerprintJson.toByteArray(Charsets.UTF_8))

        for (attempt in 0..1) {
            val session = getOrCreateSession(client, origin, referer) ?: continue
            val reqIdBytes = ByteArray(16).also { secureRandom.nextBytes(it) }
            val requestId = base64UrlEncode(reqIdBytes)
            val timestamp = ((System.currentTimeMillis() + session.serverTimeOffsetMs) / 1000L).toString()

            val sortedParams = queryParams.sortedBy { it.first }
            val signature = signPlayV2Request(session.signKeyBytes, sortedParams, session.kid, requestId, timestamp)

            val request = Request.Builder()
                .url(playUrl)
                .header("Cookie", "token=")
                .header("Accept", "application/json")
                .header("User-Agent", MOBILE_UA)
                .header("x-client-info", """{"timezone":"${TimeZone.getDefault().id}"}""")
                .header("x-source", "")
                .header("X-Request-Lang", "en")
                .header("Referer", referer)
                .header("Origin", origin)
                .header("X-Play-Fingerprint", fingerprint)
                .header("X-Play-Key-Id", session.kid)
                .header("X-Play-Request-Id", requestId)
                .header("X-Play-Sign-Version", "1")
                .header("X-Play-Timestamp", timestamp)
                .header("X-Play-Signature", signature)
                .get()
                .build()

            try {
                client.newCall(request).execute().use { response ->
                    val status = response.code
                    val raw = response.body?.string().orEmpty()
                    if (raw.isBlank()) {
                        if (status == 429) return null
                        return@use
                    }
                    val root = JSONObject(raw)
                    val reason = root.optString("reason").ifBlank { root.optString("message") }
                    if (attempt == 0 && reason in STALE_SESSION_REASONS) {
                        sessionCache.remove(origin)
                        return@use
                    }
                    if (status !in 200..299 || root.optInt("code", -1) != 0) {
                        Log.w(TAG, "play/v2 rejected: http=$status code=${root.optInt("code", -1)} reason=$reason")
                        return null
                    }
                    val data = root.optJSONObject("data") ?: return null
                    val decryptedRoot = decryptPlayV2Payload(root, data, session, requestId) ?: root
                    val parsed = MovieBoxWebContract.parsePlay(decryptedRoot, season, episode)
                    if (parsed.streams.isNotEmpty()) {
                        Log.i(
                            TAG,
                            "play/v2 resolved ${parsed.streams.size} HD stream(s) for $subjectId (max=${parsed.streams.maxOf { it.resolution }}p)"
                        )
                    }
                    val streamId = parsed.streams.firstOrNull()?.id.orEmpty()
                    val captions = if (streamId.isNotEmpty()) {
                        fetchH5Captions(client, subjectId, streamId, detailPath)
                    } else {
                        emptyList()
                    }
                    return parsed.copy(captions = captions)
                }
            } catch (e: Exception) {
                Log.w(TAG, "play/v2 request failed (attempt=$attempt): ${e.message}")
            }
        }
        return null
    }

    /** Fallback to `h5.aoneroom.com/wefeed-h5-bff/web/subject/play` with `X-No-High-Risk-Restrict: 1`. */
    fun resolveH5WebPlay(
        client: OkHttpClient,
        subjectId: String,
        detailPath: String,
        season: Int,
        episode: Int
    ): MovieBoxWebPlay? {
        val se = season.coerceAtLeast(0)
        val ep = episode.coerceAtLeast(0)
        val path = "/wefeed-h5-bff/web/subject/play?subjectId=${rfcEncode(subjectId)}&se=$se&ep=$ep&detail_path=${rfcEncode(detailPath)}"
        val json = h5GetJson(client, path, subjectId, detailPath) ?: return null
        val parsed = MovieBoxWebContract.parsePlay(json, season, episode)
        if (parsed.streams.isEmpty()) return parsed
        val streamId = parsed.streams.firstOrNull()?.id.orEmpty()
        val captions = if (streamId.isNotEmpty()) {
            fetchH5Captions(client, subjectId, streamId, detailPath)
        } else {
            emptyList()
        }
        return parsed.copy(captions = captions)
    }

    /** Fallback to `h5.aoneroom.com/wefeed-h5-bff/web/subject/download` (reads `data.downloads`). */
    fun resolveH5WebDownloads(
        client: OkHttpClient,
        subjectId: String,
        detailPath: String,
        season: Int,
        episode: Int
    ): MovieBoxWebPlay? {
        val se = season.coerceAtLeast(0)
        val ep = episode.coerceAtLeast(0)
        val path = "/wefeed-h5-bff/web/subject/download?subjectId=${rfcEncode(subjectId)}&se=$se&ep=$ep&detail_path=${rfcEncode(detailPath)}"
        val json = h5GetJson(client, path, subjectId, detailPath) ?: return null
        val parsed = MovieBoxWebContract.parseDownloads(json, season, episode)
        if (parsed.streams.isEmpty()) return parsed
        val streamId = parsed.streams.firstOrNull()?.id.orEmpty()
        val captions = if (streamId.isNotEmpty()) {
            fetchH5Captions(client, subjectId, streamId, detailPath)
        } else {
            emptyList()
        }
        return parsed.copy(captions = captions)
    }

    private fun fetchH5Captions(
        client: OkHttpClient,
        subjectId: String,
        streamId: String,
        detailPath: String
    ): List<MovieBoxWebCaption> {
        val path = "/wefeed-h5-bff/web/subject/caption?format=MP4&id=${rfcEncode(streamId)}&subjectId=${rfcEncode(subjectId)}"
        val json = h5GetJson(client, path, subjectId, detailPath)
        val primary = if (json != null) MovieBoxWebContract.parseCaptions(json) else emptyList()
        if (primary.isNotEmpty()) return primary

        // Fallback matching AnyFilm g63.java: officialmoviebox.com h5api caption endpoint
        return try {
            val officialPath = "/wefeed-h5api-bff/subject/caption?format=${rfcEncode("MP4")}" +
                "&id=${rfcEncode(streamId)}&subjectId=${rfcEncode(subjectId)}&detailPath=${rfcEncode(detailPath)}"
            val referer = "$OFFICIAL_ORIGIN/movies/$detailPath?id=$subjectId&type=${rfcEncode("/movie/detail")}&lang=en"
            val req = Request.Builder()
                .url("$OFFICIAL_ORIGIN$officialPath")
                .header("Cookie", "token=")
                .header("Accept", "application/json")
                .header("User-Agent", MOBILE_UA)
                .header("x-client-info", """{"timezone":"${TimeZone.getDefault().id}"}""")
                .header("x-source", "")
                .header("X-Request-Lang", "en")
                .header("Referer", referer)
                .header("Origin", OFFICIAL_ORIGIN)
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return emptyList()
                MovieBoxWebContract.parseCaptions(JSONObject(body))
            }
        } catch (e: Exception) {
            Log.w(TAG, "officialmoviebox caption fallback failed: ${e.message}")
            emptyList()
        }
    }

    private fun h5GetJson(
        client: OkHttpClient,
        pathWithQuery: String,
        subjectId: String,
        detailPath: String
    ): JSONObject? {
        val referer = "$H5_ORIGIN/spa/videoPlayPage/movies/$detailPath?id=$subjectId&type=/movie/detail"
        return try {
            val req = Request.Builder()
                .url("$H5_ORIGIN$pathWithQuery")
                .header("Accept", "application/json")
                .header("Referer", referer)
                .header("X-No-High-Risk-Restrict", "1")
                .header("User-Agent", MOBILE_UA)
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return null
                JSONObject(body)
            }
        } catch (e: Exception) {
            Log.w(TAG, "H5 web API failed for $pathWithQuery: ${e.message}")
            null
        }
    }

    private fun getOrCreateSession(
        client: OkHttpClient,
        origin: String,
        referer: String
    ): CryptoSession? {
        val existing = sessionCache[origin]
        if (existing != null && existing.expiresAtSec * 1000L > System.currentTimeMillis() + existing.serverTimeOffsetMs + 10_000L) {
            return existing
        }
        synchronized(sessionLock) {
            val recheck = sessionCache[origin]
            if (recheck != null && recheck.expiresAtSec * 1000L > System.currentTimeMillis() + recheck.serverTimeOffsetMs + 10_000L) {
                return recheck
            }
            val created = negotiateSession(client, origin, referer) ?: return null
            sessionCache[origin] = created
            return created
        }
    }

    private fun negotiateSession(
        client: OkHttpClient,
        origin: String,
        referer: String
    ): CryptoSession? {
        return try {
            val keyPairGen = KeyPairGenerator.getInstance("EC")
            keyPairGen.initialize(ECGenParameterSpec("secp256r1"), secureRandom)
            val keyPair = keyPairGen.generateKeyPair()
            val clientPub = keyPair.public as ECPublicKey
            val clientPriv = keyPair.private as ECPrivateKey

            val point = clientPub.w
            val uncompressed = ByteArray(65)
            uncompressed[0] = 4
            copyFixed32(point.affineX, uncompressed, 1)
            copyFixed32(point.affineY, uncompressed, 33)

            val payload = JSONObject()
                .put("v", 1)
                .put("client_public_key", base64UrlEncode(uncompressed))
                .toString()

            val request = Request.Builder()
                .url("$origin/wefeed-h5api-bff/play/crypto/session")
                .header("Cookie", "token=")
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .header("User-Agent", MOBILE_UA)
                .header("x-client-info", """{"timezone":"${TimeZone.getDefault().id}"}""")
                .header("x-source", "")
                .header("X-Request-Lang", "en")
                .header("Referer", referer)
                .header("Origin", origin)
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "crypto/session HTTP ${response.code}")
                    return null
                }
                val raw = response.body?.string().orEmpty()
                if (raw.isBlank()) return null
                val root = JSONObject(raw)
                if (root.optInt("code", -1) != 0) return null
                val crypto = root.optJSONObject("crypto") ?: return null
                if (crypto.optString("status") != "ok") return null

                val kid = crypto.optString("kid")
                val site = crypto.optString("site")
                val salt = base64UrlDecode(crypto.optString("salt"))
                val serverPubBytes = base64UrlDecode(crypto.optString("server_public_key"))
                if (kid.isBlank() || serverPubBytes.size != 65 || serverPubBytes[0] != 4.toByte()) {
                    return null
                }

                val x = BigInteger(1, serverPubBytes.copyOfRange(1, 33))
                val y = BigInteger(1, serverPubBytes.copyOfRange(33, 65))
                val serverPub = KeyFactory.getInstance("EC")
                    .generatePublic(ECPublicKeySpec(ECPoint(x, y), clientPub.params))

                val agreement = KeyAgreement.getInstance("ECDH")
                agreement.init(clientPriv)
                agreement.doPhase(serverPub, true)
                val sharedSecret = agreement.generateSecret()

                val aesInfo = JSONArray().put("wefeed-play").put(1).put(kid).put(site).toString().toByteArray(Charsets.UTF_8)
                val signInfo = JSONArray().put("wefeed-play-sign").put(1).put(kid).put(site).toString().toByteArray(Charsets.UTF_8)
                val aesKey = hkdfSha256(sharedSecret, salt, aesInfo)
                val signKey = hkdfSha256(sharedSecret, salt, signInfo)

                val serverTime = crypto.optLong("server_time", root.optLong("server_time", System.currentTimeMillis() / 1000L))
                val expiresAt = crypto.optLong("expires_at", serverTime + 300L)
                val offsetMs = (serverTime * 1000L) - System.currentTimeMillis()

                CryptoSession(kid, site, expiresAt, offsetMs, aesKey, signKey)
            }
        } catch (e: Exception) {
            Log.w(TAG, "crypto/session failed: ${e.message}")
            null
        }
    }

    private fun decryptPlayV2Payload(
        root: JSONObject,
        data: JSONObject,
        session: CryptoSession,
        requestId: String
    ): JSONObject? {
        val ivStr = data.optString("iv")
        val cipherStr = data.optString("ciphertext")
        if (ivStr.isBlank() || cipherStr.isBlank()) return root

        return try {
            val iv = base64UrlDecode(ivStr)
            val ciphertext = base64UrlDecode(cipherStr)
            val aad = JSONArray()
                .put(1)
                .put(session.kid)
                .put(session.site)
                .put(requestId)
                .toString()
                .toByteArray(Charsets.UTF_8)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(session.aesKeyBytes, "AES"), GCMParameterSpec(128, iv))
            cipher.updateAAD(aad)
            val plain = cipher.doFinal(ciphertext)
            JSONObject(root.toString()).put("data", JSONObject(String(plain, Charsets.UTF_8)))
        } catch (e: Exception) {
            Log.w(TAG, "AES-GCM decrypt failed for play/v2: ${e.message}")
            null
        }
    }

    private fun signPlayV2Request(
        signKey: ByteArray,
        sortedParams: List<Pair<String, String>>,
        kid: String,
        requestId: String,
        timestamp: String
    ): String {
        val out = ByteArrayOutputStream()
        out.write("wefeed-play-sign-v1".toByteArray(Charsets.UTF_8))
        out.write(ByteBuffer.allocate(4).putInt(sortedParams.size).array())
        for ((k, v) in sortedParams) {
            writeLenPrefixed(out, k)
            writeLenPrefixed(out, v)
        }
        writeLenPrefixed(out, kid)
        writeLenPrefixed(out, requestId)
        writeLenPrefixed(out, "1")
        writeLenPrefixed(out, timestamp)

        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(signKey, "HmacSHA256"))
        return base64UrlEncode(mac.doFinal(out.toByteArray()))
    }

    private fun writeLenPrefixed(out: ByteArrayOutputStream, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        out.write(ByteBuffer.allocate(4).putInt(bytes.size).array())
        out.write(bytes)
    }

    private fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray): ByteArray {
        val effectiveSalt = if (salt.isEmpty()) ByteArray(32) else salt
        val prkMac = Mac.getInstance("HmacSHA256")
        prkMac.init(SecretKeySpec(effectiveSalt, "HmacSHA256"))
        val prk = prkMac.doFinal(ikm)

        val okm = ByteArray(32)
        var t = ByteArray(0)
        var pos = 0
        var counter = 1
        while (pos < 32) {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(prk, "HmacSHA256"))
            mac.update(t)
            mac.update(info)
            mac.update(counter.toByte())
            t = mac.doFinal()
            val copy = minOf(t.size, 32 - pos)
            System.arraycopy(t, 0, okm, pos, copy)
            pos += copy
            counter++
        }
        return okm
    }

    private fun copyFixed32(value: BigInteger, dest: ByteArray, destOffset: Int) {
        val raw = value.toByteArray()
        val srcOffset = if (raw.size > 32) raw.size - 32 else 0
        val count = minOf(raw.size, 32)
        System.arraycopy(raw, srcOffset, dest, destOffset + (32 - count), count)
    }

    private fun rfcEncode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun base64UrlEncode(bytes: ByteArray): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        val sb = StringBuilder(((bytes.size * 4) + 2) / 3)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val has1 = i + 1 < bytes.size
            val has2 = i + 2 < bytes.size
            val b1 = if (has1) bytes[i + 1].toInt() and 0xFF else 0
            val b2 = if (has2) bytes[i + 2].toInt() and 0xFF else 0
            sb.append(alphabet[b0 ushr 2])
            sb.append(alphabet[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            if (has1) sb.append(alphabet[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
            if (has2) sb.append(alphabet[b2 and 0x3F])
            i += 3
        }
        return sb.toString()
    }

    private fun base64UrlDecode(input: String): ByteArray {
        val clean = input.trimEnd('=')
        val out = ByteArray((clean.length * 3) / 4)
        var acc = 0
        var bits = 0
        var idx = 0
        for (ch in clean) {
            val v = when (ch) {
                in 'A'..'Z' -> ch - 'A'
                in 'a'..'z' -> ch - 'a' + 26
                in '0'..'9' -> ch - '0' + 52
                '-', '+' -> 62
                '_', '/' -> 63
                else -> continue
            }
            acc = (acc shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out[idx++] = ((acc ushr bits) and 0xFF).toByte()
            }
        }
        return out.copyOf(idx)
    }
}
