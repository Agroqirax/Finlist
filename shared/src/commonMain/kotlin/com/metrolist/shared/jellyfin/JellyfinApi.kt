package com.metrolist.shared.jellyfin

import com.metrolist.shared.BuildConfig
import com.metrolist.shared.deviceconnect.getDefaultDeviceName
import com.metrolist.shared.network.createHttpClient
import com.metrolist.shared.settings.Settings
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
import io.ktor.http.URLBuilder
import io.ktor.http.contentType
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import io.ktor.http.takeFrom
import kotlin.uuid.Uuid

class JellyfinException(
    message: String,
    val status: Int? = null,
) : Exception(message)

class JellyfinApi(
    private val http: HttpClient,
    private val settingsProvider: () -> Settings = { Settings.shared },
) {
    private val settings: Settings get() = settingsProvider()

    val serverUrl: String get() = settings.jellyfinServerUrl
    val userId: String get() = settings.jellyfinUserId
    val userName: String get() = settings.jellyfinUserName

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
        settings.jellyfinAccessToken = token
    }

    suspend fun logout() {
        if (isLoggedIn) runCatching { send { http.post(url("Sessions/Logout")) { authorize() } } }
        settings.jellyfinAccessToken = ""
        settings.jellyfinUserId = ""
        settings.jellyfinUserName = ""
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
        if (!response.status.isSuccess()) {
            throw JellyfinException("Jellyfin request failed: ${response.status}", response.status.value)
        }
        return response
    }

    companion object {
        const val CLIENT_NAME = "Metrolist Jellyfin"
        const val DEFAULT_IMAGE_WIDTH = 544

        /** Accepts what users type: missing scheme, trailing slash or the web UI path. */
        fun normalizeServerUrl(input: String): String {
            val trimmed = input.trim().trimEnd('/')
            val withScheme = if ("://" in trimmed) trimmed else "https://$trimmed"
            return withScheme.removeSuffix("/web/index.html").removeSuffix("/web").trimEnd('/')
        }
    }
}

object Jellyfin {
    val api: JellyfinApi by lazy { JellyfinApi(createHttpClient()) }
    val backend: MusicBackend by lazy { JellyfinBackend(api) }
}
