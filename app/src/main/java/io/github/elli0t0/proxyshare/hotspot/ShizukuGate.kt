package io.github.elli0t0.proxyshare.hotspot

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import rikka.shizuku.Shizuku

/** What stands between the app and a usable Shizuku binder. */
sealed interface ShizukuState {
    data object NotInstalled : ShizukuState
    data object NotRunning : ShizukuState
    data object PermissionRequired : ShizukuState
    data class Ready(val uid: Int, val isRoot: Boolean) : ShizukuState
}

/**
 * Shizuku presence/permission gate for Hotspot Mode. Logic follows
 * shizzi's ShizukuGate: a live binder decides first, the installed
 * check only separates "not installed" from "not running".
 */
object ShizukuGate {

    const val PERMISSION_REQUEST_CODE = 4001

    private const val ROOT_UID = 0
    private const val RELEASES_URL = "https://github.com/RikkaApps/Shizuku/releases"
    private val SHIZUKU_PACKAGES = listOf("moe.shizuku.privileged.api", "moe.shizuku.redirect")

    fun currentState(context: Context): ShizukuState {
        if (!isBinderLive()) {
            return if (isShizukuInstalled(context)) {
                ShizukuState.NotRunning
            } else {
                ShizukuState.NotInstalled
            }
        }
        if (Shizuku.isPreV11()) return ShizukuState.NotRunning
        if (!hasPermission()) return ShizukuState.PermissionRequired
        val uid = runCatching { Shizuku.getUid() }.getOrDefault(-1)
        return ShizukuState.Ready(uid = uid, isRoot = uid == ROOT_UID)
    }

    private fun isBinderLive(): Boolean {
        if (Shizuku.pingBinder()) return true
        return runCatching { Shizuku.getUid() }.isSuccess
    }

    private fun isShizukuInstalled(context: Context): Boolean =
        SHIZUKU_PACKAGES.any { candidate ->
            runCatching { context.packageManager.getPackageInfo(candidate, 0) }.isSuccess
        }

    fun hasPermission(): Boolean = runCatching {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    fun requestPermission() {
        Shizuku.requestPermission(PERMISSION_REQUEST_CODE)
    }

    /** The one action that fits [state]: install, open, or grant. */
    fun remedy(context: Context, state: ShizukuState) {
        when (state) {
            ShizukuState.NotInstalled -> openReleasesPage(context)
            ShizukuState.NotRunning -> launchShizuku(context)
            ShizukuState.PermissionRequired -> requestPermission()
            is ShizukuState.Ready -> Unit
        }
    }

    private fun launchShizuku(context: Context) {
        val launch = SHIZUKU_PACKAGES.firstNotNullOfOrNull { candidate ->
            context.packageManager.getLaunchIntentForPackage(candidate)
        }?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (launch == null) {
            openReleasesPage(context)
        } else {
            runCatching { context.startActivity(launch) }
        }
    }

    private fun openReleasesPage(context: Context) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_URL))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }
}
