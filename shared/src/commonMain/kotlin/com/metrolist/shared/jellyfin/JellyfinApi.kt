package com.metrolist.shared.jellyfin

import com.metrolist.shared.BuildConfig
import com.metrolist.shared.auth.YouTubeSessionState
import com.metrolist.shared.deviceconnect.getDefaultDeviceName
import com.metrolist.shared.network.createHttpClient
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.utils.Logger
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.content.TextContent
import io.ktor.http.contentType
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import io.ktor.http.takeFrom
import kotlinx.coroutines.CancellationException
import kotlin.uuid.Uuid

class JellyfinException(
    message: String,
    val status: Int? = null,
) : Exception(message)

/** The server only lets administrators make this change; the UI tells other users instead of trying. */
class JellyfinAdminRequiredException : Exception("This change needs a Jellyfin server administrator")

class JellyfinApi(
    private val http: HttpClient,
    private val settingsProvider: () -> Settings = { Settings.shared },
) {
    private val settings: Settings get() = settingsProvider()

    val serverUrl: String get() = settings.jellyfinServerUrl
    val userId: String get() = settings.jellyfinUserId
    val userName: String get() = settings.jellyfinUserName

    /** The signed-in user's profile picture, or blank when they have none. */
    val userImageUrl: String get() = settings.jellyfinUserImageUrl

    /** Only administrators may change item metadata and artwork, including playlist descriptions and covers. */
    val isAdministrator: Boolean get() = isLoggedIn && settings.jellyfinUserIsAdmin

    val isLoggedIn: Boolean
        get() = settings.jellyfinServerUrl.isNotBlank() && settings.jellyfinUserId.isNotBlank() && settings.jellyfinAccessToken.isNotBlank()

    val deviceId: String
        get() = settings.jellyfinDeviceId.ifBlank { Uuid.random().toHexString().also { settings.jellyfinDeviceId = it } }

    fun authorizationHeader(token: String? = settings.jellyfinAccessToken.takeIf(String::isNotBlank)): String =
        buildString {
            append("MediaBrowser ")
            append("Client=\"").append(CLIENT_NAME.encodeURLParameter()).append("\", ")
            append("Device=\"").append(getDefaultDeviceName().encodeURLParameter()).append("\", ")
            append("DeviceId=\"").append(deviceId.encodeURLParameter()).append("\", ")
            append("Version=\"").append(BuildConfig.APP_VERSION.encodeURLParameter()).append('"')
            if (token != null) append(", Token=\"").append(token.encodeURLParameter()).append('"')
        }

    /** Headers a player needs to fetch an authenticated Jellyfin URL. */
    fun authHeaders(): Map<String, String> = mapOf(HttpHeaders.Authorization to authorizationHeader())

    fun url(
        path: String,
        server: String = serverUrl,
        params: Map<String, Any?> = emptyMap(),
    ): String =
        URLBuilder()
            .takeFrom(server.trimEnd('/') + "/" + path.trimStart('/'))
            .apply { params.forEach { (key, value) -> if (value != null) parameters.append(key, value.toString()) } }
            .buildString()

    fun imageUrl(
        itemId: String,
        tag: String? = null,
        maxWidth: Int = DEFAULT_IMAGE_WIDTH,
        type: String = "Primary",
    ): String = url("Items/$itemId/Images/$type", params = mapOf("tag" to tag, "maxWidth" to maxWidth, "quality" to 90))

    // Auth

    suspend fun publicInfo(server: String): JellyfinPublicSystemInfo = request { http.get(url("System/Info/Public", server)) }

    suspend fun authenticateByName(
        server: String,
        username: String,
        password: String,
    ): JellyfinAuthenticationResult =
        request {
            http.post(url("Users/AuthenticateByName", server)) {
                header(HttpHeaders.Authorization, authorizationHeader(token = null))
                contentType(ContentType.Application.Json)
                setBody(JellyfinAuthenticateByName(username, password))
            }
        }

    suspend fun isQuickConnectEnabled(server: String): Boolean =
        runCatching { request<Boolean> { http.get(url("QuickConnect/Enabled", server)) } }.getOrDefault(false)

    suspend fun initiateQuickConnect(server: String): JellyfinQuickConnectResult =
        request { http.post(url("QuickConnect/Initiate", server)) { header(HttpHeaders.Authorization, authorizationHeader(token = null)) } }

    suspend fun quickConnectState(
        server: String,
        secret: String,
    ): JellyfinQuickConnectResult =
        request {
            http.get(url("QuickConnect/Connect", server, mapOf("secret" to secret))) {
                header(HttpHeaders.Authorization, authorizationHeader(token = null))
            }
        }

    suspend fun authenticateWithQuickConnect(
        server: String,
        secret: String,
    ): JellyfinAuthenticationResult =
        request {
            http.post(url("Users/AuthenticateWithQuickConnect", server)) {
                header(HttpHeaders.Authorization, authorizationHeader(token = null))
                contentType(ContentType.Application.Json)
                setBody(JellyfinQuickConnectDto(secret))
            }
        }

    fun saveSession(
        server: String,
        info: JellyfinPublicSystemInfo,
        result: JellyfinAuthenticationResult,
    ) {
        val user = result.user ?: throw JellyfinException("Jellyfin returned no user")
        val token = result.accessToken?.takeIf(String::isNotBlank) ?: throw JellyfinException("Jellyfin returned no access token")
        settings.jellyfinServerUrl = server
        settings.jellyfinServerId = result.serverId ?: info.id.orEmpty()
        settings.jellyfinServerName = info.serverName.orEmpty()
        settings.jellyfinUserId = user.id
        settings.jellyfinUserName = user.name.orEmpty()
        settings.jellyfinUserImageUrl = userImageUrl(server, user)
        settings.jellyfinUserIsAdmin = user.policy?.isAdministrator == true
        settings.jellyfinAccessToken = token
        YouTubeSessionState.dismissExpiredSessionNotice()
    }

    /**
     * Refreshes the signed-in user's name and picture, as upstream refreshes the Google account on start. The picture
     * URL carries the image tag, so a changed picture gets a new URL and image caches don't keep the old one.
     */
    suspend fun refreshCurrentUser() {
        if (!isLoggedIn) return
        val server = serverUrl
        val user =
            try {
                get<JellyfinUser>("Users/Me")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                // Offline or unreachable: keep the stored name and picture, as upstream keeps the stored Google account.
                Logger.w("JellyfinApi", "Refreshing the signed-in user failed", e)
                return
            }
        // The session may have changed while the request ran.
        if (!isLoggedIn || server != serverUrl || !user.id.equals(userId, ignoreCase = true)) return
        settings.jellyfinUserName = user.name.orEmpty()
        settings.jellyfinUserImageUrl = userImageUrl(server, user)
        settings.jellyfinUserIsAdmin = user.policy?.isAdministrator == true
    }

    private fun userImageUrl(
        server: String,
        user: JellyfinUser,
    ): String =
        user.primaryImageTag
            ?.takeIf(String::isNotBlank)
            ?.let { tag -> url("UserImage", server, mapOf("userId" to user.id, "tag" to tag)) }
            .orEmpty()

    suspend fun logout() {
        // Best effort: the local sign-out goes ahead when the server can't be reached.
        if (isLoggedIn) {
            val _ = runCatching { send { http.post(url("Sessions/Logout")) { authorize() } } }
        }
        settings.jellyfinAccessToken = ""
        settings.jellyfinUserId = ""
        settings.jellyfinUserName = ""
        settings.jellyfinUserImageUrl = ""
        settings.jellyfinUserIsAdmin = false
    }

    // Authenticated calls

    suspend inline fun <reified T> get(
        path: String,
        params: Map<String, Any?> = emptyMap(),
    ): T = request { httpClient.get(url(path, params = params)) { authorize() } }

    suspend fun post(
        path: String,
        params: Map<String, Any?> = emptyMap(),
    ) {
        send { http.post(url(path, params = params)) { authorize() } }
    }

    // Reified so Ktor serializes the body's declared type instead of guessing from Any.
    suspend inline fun <reified B : Any> postJson(
        path: String,
        body: B,
        params: Map<String, Any?> = emptyMap(),
    ) {
        send {
            httpClient.post(url(path, params = params)) {
                authorize()
                contentType(ContentType.Application.Json)
                setBody(body)
            }
        }
    }

    suspend inline fun <reified B : Any, reified T> postJsonForResult(
        path: String,
        body: B,
        params: Map<String, Any?> = emptyMap(),
    ): T =
        request {
            httpClient.post(url(path, params = params)) {
                authorize()
                contentType(ContentType.Application.Json)
                setBody(body)
            }
        }

    /** Posts [body] as-is with [type], for endpoints that take raw content such as Jellyfin's base64 image uploads. */
    suspend fun postText(
        path: String,
        body: String,
        type: ContentType,
    ) {
        send {
            http.post(url(path)) {
                authorize()
                setBody(TextContent(body, type))
            }
        }
    }

    suspend fun delete(
        path: String,
        params: Map<String, Any?> = emptyMap(),
    ) {
        send { http.delete(url(path, params = params)) { authorize() } }
    }

    @PublishedApi
    internal val httpClient: HttpClient get() = http

    @PublishedApi
    internal fun HttpRequestBuilder.authorize() {
        header(HttpHeaders.Authorization, authorizationHeader())
    }

    @PublishedApi
    internal suspend inline fun <reified T> request(block: () -> HttpResponse): T = send(block).body()

    @PublishedApi
    internal suspend inline fun send(block: () -> HttpResponse): HttpResponse {
        val response = block()
        if (response.status == HttpStatusCode.Unauthorized) onUnauthorized(response)
        if (!response.status.isSuccess()) {
            throw JellyfinException("Jellyfin request failed: ${response.status}", response.status.value)
        }
        return response
    }

    @PublishedApi
    internal fun onUnauthorized(response: HttpResponse) {
        val sent = response.call.request.headers[HttpHeaders.Authorization] ?: return
        val token = settings.jellyfinAccessToken.takeIf(String::isNotBlank) ?: return
        // Only a request made with the current token ends the session: a failed sign-in carries none, and a request
        // that started before the user signed in again carries the old one.
        if (sent == authorizationHeader(token)) JellyfinSession.expire(settings)
    }

    companion object {
        const val CLIENT_NAME = Finlist.NAME
        const val DEFAULT_IMAGE_WIDTH = 544

        /**
         * The addresses to try for what the user typed, accepting a trailing slash or the web UI path. Without a scheme,
         * https comes first and plain http second; the sign-in only uses http for servers on the local network.
         */
        fun serverUrlCandidates(input: String): List<String> {
            val trimmed = input.trim().trimEnd('/')
            if (trimmed.isBlank()) return emptyList()
            val withSchemes = if ("://" in trimmed) listOf(trimmed) else listOf("https://$trimmed", "http://$trimmed")
            return withSchemes.map { it.removeSuffix("/web/index.html").removeSuffix("/web").trimEnd('/') }
        }
    }
}

object Jellyfin {
    val api: JellyfinApi by lazy { JellyfinApi(createHttpClient()) }
    val backend: MusicBackend by lazy { JellyfinBackend(api) }
}
