package com.metrolist.android.jellyfin

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.metrolist.android.deviceconnect.AndroidDeviceConnect
import com.metrolist.shared.jellyfin.LocalNetworkPermission
import kotlinx.coroutines.CompletableDeferred

/** Requests ACCESS_LOCAL_NETWORK for a Jellyfin server on the LAN; null below Android 17, where no permission exists. */
@Composable
fun rememberLocalNetworkPermission(): LocalNetworkPermission? {
    val permission = AndroidDeviceConnect.requiredLocalNetworkPermission() ?: return null
    val context = LocalContext.current
    val pending = remember { arrayOfNulls<CompletableDeferred<Boolean>>(1) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            pending[0]?.complete(granted)
            pending[0] = null
        }
    return remember(context, launcher) {
        object : LocalNetworkPermission {
            override val isGranted: Boolean get() = AndroidDeviceConnect.canUseLocalNetwork(context)

            override suspend fun request(): Boolean {
                val result = CompletableDeferred<Boolean>()
                pending[0]?.cancel()
                pending[0] = result
                launcher.launch(permission)
                return result.await()
            }
        }
    }
}
