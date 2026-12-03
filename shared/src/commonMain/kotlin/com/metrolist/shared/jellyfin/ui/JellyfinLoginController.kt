package com.metrolist.shared.jellyfin.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrolist.shared.jellyfin.Jellyfin
import com.metrolist.shared.jellyfin.JellyfinApi
import com.metrolist.shared.jellyfin.JellyfinException
import com.metrolist.shared.jellyfin.JellyfinPublicSystemInfo
import com.metrolist.shared.jellyfin.LocalNetworkPermission
import com.metrolist.shared.jellyfin.resolvesToLocalNetwork
import com.metrolist.shared.utils.Logger
import io.ktor.http.Url
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class JellyfinLoginStep { SERVER, CREDENTIALS, QUICK_CONNECT }

enum class JellyfinLoginError { UNREACHABLE, LOCAL_NETWORK, SIGN_IN, QUICK_CONNECT }

private class LocalNetworkDeniedException : Exception("Local network access denied")

class JellyfinLoginController(
    private val scope: CoroutineScope,
    private val api: JellyfinApi = Jellyfin.api,
) {
    var step by mutableStateOf(JellyfinLoginStep.SERVER)
        private set
    val server = TextFieldState(api.serverUrl)
    val username = TextFieldState()
    val password = TextFieldState()
    var serverInfo by mutableStateOf<JellyfinPublicSystemInfo?>(null)
        private set
    var quickConnectAvailable by mutableStateOf(false)
        private set
    var quickConnectCode by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<JellyfinLoginError?>(null)
        private set

    private var serverUrl: String = ""
    private var job: Job? = null

    fun connect(localNetwork: LocalNetworkPermission? = null) {
        val candidate = JellyfinApi.normalizeServerUrl(server.text.toString())
        if (candidate.isBlank() || busy) return
        run(JellyfinLoginError.UNREACHABLE) {
            if (localNetwork != null && !localNetwork.isGranted && resolvesToLocalNetwork(Url(candidate).host)) {
                if (!localNetwork.request()) throw LocalNetworkDeniedException()
            }
            val info = api.publicInfo(candidate)
            serverUrl = candidate
            server.setTextAndPlaceCursorAtEnd(candidate)
            serverInfo = info
            quickConnectAvailable = api.isQuickConnectEnabled(candidate)
            step = JellyfinLoginStep.CREDENTIALS
        }
    }

    fun signIn() {
        val info = serverInfo ?: return
        val name = username.text.toString().trim()
        if (name.isBlank() || busy) return
        run(JellyfinLoginError.SIGN_IN) {
            // The field is left alone on success: clearing it read as a rejected password, and the screen closes anyway.
            api.saveSession(serverUrl, info, api.authenticateByName(serverUrl, name, password.text.toString()))
        }
    }

    fun startQuickConnect() {
        val info = serverInfo ?: return
        if (busy) return
        step = JellyfinLoginStep.QUICK_CONNECT
        run(JellyfinLoginError.QUICK_CONNECT) {
            var state = api.initiateQuickConnect(serverUrl)
            quickConnectCode = state.code
            val deadline = QUICK_CONNECT_TIMEOUT_MS / QUICK_CONNECT_POLL_MS
            var polls = 0
            while (!state.authenticated) {
                if (++polls > deadline) throw JellyfinException("Quick Connect timed out")
                delay(QUICK_CONNECT_POLL_MS)
                state = api.quickConnectState(serverUrl, state.secret)
            }
            api.saveSession(serverUrl, info, api.authenticateWithQuickConnect(serverUrl, state.secret))
            quickConnectCode = null
        }
    }

    fun cancelQuickConnect() {
        job?.cancel()
        quickConnectCode = null
        busy = false
        step = JellyfinLoginStep.CREDENTIALS
    }

    fun changeServer() {
        job?.cancel()
        busy = false
        error = null
        quickConnectCode = null
        serverInfo = null
        step = JellyfinLoginStep.SERVER
    }

    fun logout() {
        scope.launch {
            api.logout()
            changeServer()
        }
    }

    private fun run(
        failure: JellyfinLoginError,
        block: suspend () -> Unit,
    ) {
        job?.cancel()
        error = null
        busy = true
        val attempt = ++generation
        job =
            scope.launch {
                try {
                    block()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    Logger.w(TAG, "Jellyfin ${failure.name.lowercase()} failed", e)
                    error = if (e is LocalNetworkDeniedException) JellyfinLoginError.LOCAL_NETWORK else failure
                    if (failure == JellyfinLoginError.QUICK_CONNECT) {
                        quickConnectCode = null
                        step = JellyfinLoginStep.CREDENTIALS
                    }
                } finally {
                    // A cancelled earlier attempt must not clear the state of the one that replaced it.
                    if (attempt == generation) busy = false
                }
            }
    }

    private var generation = 0

    private companion object {
        const val TAG = "JellyfinLogin"
        const val QUICK_CONNECT_POLL_MS = 3_000L
        const val QUICK_CONNECT_TIMEOUT_MS = 10 * 60_000L
    }
}
