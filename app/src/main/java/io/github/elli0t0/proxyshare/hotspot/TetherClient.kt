package io.github.elli0t0.proxyshare.hotspot

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.IBinder
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import rikka.shizuku.Shizuku

/**
 * Binds the Shizuku user service ([TetherService], shell process)
 * and hands out its [ITetherService] binder. One binding at a time;
 * [disconnect] unbinds with remove, so the helper process exits.
 */
object TetherClient {

    /** Bump when the AIDL contract changes; Shizuku replaces old helpers. */
    const val CONTRACT_VERSION = 1

    private const val TAG = "TetherClient"
    private const val BIND_TIMEOUT_MS = 10_000L

    private var boundService: ITetherService? = null
    private var pendingBind: CompletableDeferred<ITetherService>? = null

    private fun userServiceArgs(packageName: String): Shizuku.UserServiceArgs =
        Shizuku.UserServiceArgs(
            ComponentName(packageName, TetherService::class.java.name),
        )
            .daemon(false)
            .processNameSuffix("hotspot")
            .version(CONTRACT_VERSION)

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val service = binder?.let { ITetherService.Stub.asInterface(it) }
            if (service == null) {
                pendingBind?.completeExceptionally(
                    IllegalStateException("Shizuku returned a null binder."),
                )
            } else {
                boundService = service
                pendingBind?.complete(service)
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            boundService = null
        }
    }

    /** The bound helper, binding first if needed. Throws on timeout. */
    suspend fun connect(context: Context): ITetherService {
        boundService?.let { existing ->
            if (existing.asBinder().pingBinder()) return existing
            boundService = null
        }
        val deferred = CompletableDeferred<ITetherService>()
        pendingBind = deferred
        Shizuku.bindUserService(userServiceArgs(context.packageName), connection)
        return try {
            withTimeout(BIND_TIMEOUT_MS) { deferred.await() }
        } catch (timeout: TimeoutCancellationException) {
            pendingBind = null
            // Technical detail goes to the log, not the screen.
            Log.w(
                TAG,
                "bindUserService: no binder within ${BIND_TIMEOUT_MS}ms " +
                    "(Shizuku version=${runCatching { Shizuku.getVersion() }.getOrNull()}, " +
                    "UserServiceArgs version=$CONTRACT_VERSION)",
                timeout,
            )
            throw IllegalStateException(
                "The hotspot helper did not start. " +
                    "Make sure Shizuku is running and try again.",
                timeout,
            )
        }
    }

    fun disconnect(context: Context) {
        boundService = null
        pendingBind = null
        runCatching {
            Shizuku.unbindUserService(userServiceArgs(context.packageName), connection, true)
        }
    }
}
