package com.metrolist.shared.jellyfin

import com.metrolist.shared.jellyfin.JellyfinTrust.trustingPinnedJellyfinCertificate
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException

/** The fork's rules for upstream's shared OkHttp client, which every other client is built from. */
fun OkHttpClient.Builder.withJellyfinForkRules(): OkHttpClient.Builder =
    trustingPinnedJellyfinCertificate()
        .addInterceptor(ServerOnlyGuard)
        // Redirects are followed below application interceptors, so each hop is checked again before its request is sent.
        .addNetworkInterceptor(ServerOnlyGuard)

class ServerOnlyBlockedException(
    host: String,
) : IOException("Not connecting to $host: Finlist is set to use only the Jellyfin server")

/** The fallback behind [JellyfinServerOnly]'s source checks. */
private object ServerOnlyGuard : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val host = chain.request().url.host
        if (!JellyfinServerOnly.allowsHost(host)) {
            JellyfinServerOnly.reportBlocked(host)
            throw ServerOnlyBlockedException(host)
        }
        return chain.proceed(chain.request())
    }
}
