package com.metrolist.shared.utils

import com.metrolist.shared.BuildConfig

// jellyfin-fork: the Sentry DSNs belong to upstream Metrolist, so crash reporting stays off in this fork.
@Suppress("UNUSED_PARAMETER")
fun isCrashReportingAvailable(appVersion: String = BuildConfig.APP_VERSION): Boolean = false
