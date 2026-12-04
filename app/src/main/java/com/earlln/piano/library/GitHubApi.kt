package com.earlln.piano.library

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Why a library operation failed, in words the user can act on. */
class SyncException(val kind: Kind, message: String, val status: Int = 0) : Exception(message) {
    enum class Kind { CONFIG, NETWORK, AUTH, RATE, ACCESS, HTTP, MISSING, EXISTS }
}

/** Where the scores live: a GitHub repository (`owner/name`), a token and optionally a branch. */
data class RepoConfig(val repo: String, val token: String, val branch: String = "") {
    val isComplete: Boolean get() = repo.isNotBlank() && token.isNotBlank()
}

/**
 * The few GitHub REST calls the library needs.
 *
 * Errors are mapped exactly as Earlln Sheet Music maps them, so the two apps say the same
 * thing about the same problem.
 */
class GitHubApi(private val config: RepoConfig) {

    fun json(path: String, method: String = "GET", body: JSONObject? = null): JSONObject {
        val text = String(call(path, method, body, raw = false), Charsets.UTF_8)
        return try {
            JSONObject(text)
        } catch (error: org.json.JSONException) {
            throw SyncException(SyncException.Kind.HTTP, "GitHub 응답을 읽지 못했습니다. 잠시 후 다시 시도하세요.")
        }
    }

    /** A blob's bytes, straight from the git object store. */
    fun blob(sha: String): ByteArray = call("/repos/${config.repo}/git/blobs/$sha", "GET", null, raw = true)

    private fun call(path: String, method: String, body: JSONObject?, raw: Boolean): ByteArray {
        val requestBody = body?.toString()?.toRequestBody(JSON)
        // A token or repository name holding a character a request cannot carry (a line
        // break, a non-ASCII letter) makes OkHttp throw here; it used to close the app.
        val request = try {
            Request.Builder()
                .url(BASE + path)
                .method(method, requestBody)
                .header("Authorization", "Bearer ${config.token}")
                .header("Accept", if (raw) "application/vnd.github.raw+json" else "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("Cache-Control", "no-store")
                .build()
        } catch (error: IllegalArgumentException) {
            throw SyncException(
                SyncException.Kind.CONFIG,
                "토큰이나 저장소 이름에 쓸 수 없는 글자가 있습니다. 다시 복사해서 붙여 넣어 주세요.",
            )
        }
        val response = try {
            client.newCall(request).execute()
        } catch (error: IOException) {
            throw SyncException(SyncException.Kind.NETWORK, "인터넷에 연결할 수 없습니다.")
        }
        response.use {
            val bytes = try {
                it.body?.bytes() ?: ByteArray(0)
            } catch (error: IOException) {
                throw SyncException(SyncException.Kind.NETWORK, "인터넷에 연결할 수 없습니다.")
            }
            if (it.isSuccessful) return bytes
            val status = it.code
            val message = runCatching { JSONObject(String(bytes, Charsets.UTF_8)).optString("message") }
                .getOrDefault("")
            throw when {
                status == 401 -> SyncException(SyncException.Kind.AUTH, "토큰이 올바르지 않거나 만료되었습니다.", status)
                status == 403 && message.contains("rate limit", ignoreCase = true) ->
                    SyncException(SyncException.Kind.RATE, "GitHub 요청 한도를 넘었습니다. 잠시 후 다시 시도하세요.", status)
                status == 403 || status == 404 -> SyncException(
                    SyncException.Kind.ACCESS,
                    "저장소에 접근할 수 없습니다. 저장소 이름과 토큰 권한을 확인하세요.",
                    status,
                )
                else -> SyncException(SyncException.Kind.HTTP, "GitHub 오류 $status: $message", status)
            }
        }
    }

    private companion object {
        const val BASE = "https://api.github.com"
        val JSON = "application/json".toMediaType()
        val client: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(120, TimeUnit.SECONDS)
                .build()
        }
    }
}
