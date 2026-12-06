package com.metrolist.shared.jellyfin

import com.metrolist.shared.deviceconnect.AccountIdentity
import com.metrolist.shared.deviceconnect.AccountIdentitySnapshot
import com.metrolist.shared.deviceconnect.DeviceCrypto
import com.metrolist.shared.deviceconnect.toBase64
import com.metrolist.shared.settings.Settings

/**
 * Device Connect's account scope for Jellyfin: devices signed in as the same user on the same server pair as one
 * account, as upstream pairs devices signed in to one Google account. Signed out, a device is anonymous.
 *
 * The scope is a filter, not authentication: current peers still confirm a pairing code on both devices. The account
 * proof only matters to old peers that can't pair with a code, and both devices can derive it from the ids alone,
 * because Jellyfin issues each device its own access token and shares no secret between them.
 */
internal object JellyfinDeviceConnect {
    private var cached: Pair<String, AccountIdentitySnapshot>? = null

    fun snapshot(): AccountIdentitySnapshot {
        val settings = Settings.shared
        val scope = settings.jellyfinUserId.takeIf(String::isNotBlank)?.let { "jellyfin:${settings.jellyfinServerId}:$it".lowercase() }
        cached?.let { (key, identity) -> if (key == scope.orEmpty()) return identity }
        val identity =
            if (scope == null) {
                AccountIdentitySnapshot(secret = "", fingerprint = "", anonymous = true, resolved = true)
            } else {
                AccountIdentitySnapshot(
                    secret = DeviceCrypto.hmacSha256(scope.encodeToByteArray(), PROOF_LABEL.encodeToByteArray()).toBase64(),
                    fingerprint = AccountIdentity.accountFingerprint(scope),
                    anonymous = false,
                    resolved = true,
                )
            }
        cached = scope.orEmpty() to identity
        return identity
    }

    private const val PROOF_LABEL = "finlist-device-connect/jellyfin-account-proof"
}
