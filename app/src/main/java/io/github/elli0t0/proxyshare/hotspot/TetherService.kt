package io.github.elli0t0.proxyshare.hotspot

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import org.lsposed.hiddenapibypass.HiddenApiBypass
import kotlin.system.exitProcess

/**
 * The Shizuku user service: runs in the shell process (uid 2000, or
 * root under Sui). For now it only answers [checkCompatibility] and
 * [getContractVersion]; start/stop/getStatus are stubs until the
 * session step. No tethering happens here yet.
 */
class TetherService : ITetherService.Stub {

    private val context: Context

    @Suppress("unused")
    constructor() : this(acquireSystemContext())

    constructor(context: Context) {
        this.context = context
    }

    override fun start(vpnMode: String?, dnsServers: String?): String =
        notImplemented("start")

    override fun stop(): String = notImplemented("stop")

    override fun getStatus(): String = notImplemented("getStatus")

    override fun getContractVersion(): Int = TetherClient.CONTRACT_VERSION

    /** Shizuku asks the helper to exit when it is replaced or unbound. */
    override fun destroy() {
        exitProcess(0)
    }

    /**
     * Report, as JSON, whether the test-network APIs Hotspot Mode
     * needs exist on this device, plus the verdict from
     * [evaluateCompatibility].
     */
    override fun checkCompatibility(): String = runCatching {
        runCatching { HiddenApiBypass.addHiddenApiExemptions("L") }
        val facts = CompatibilityFacts(
            sdkInt = Build.VERSION.SDK_INT,
            abis = Build.SUPPORTED_ABIS.toList(),
            hasTestNetworkManager = hasTestNetworkManager(),
            hasCreateTunInterface = hasMethod(
                "android.net.TestNetworkManager", "createTunInterface",
            ),
            hasSetupTestNetwork = hasMethod(
                "android.net.TestNetworkManager", "setupTestNetwork",
            ),
            hasTeardownTestNetwork = hasMethod(
                "android.net.TestNetworkManager", "teardownTestNetwork",
            ),
            hasSetPreferTestNetworks = hasMethod(
                "android.net.TetheringManager", "setPreferTestNetworks",
            ),
        )
        val result = evaluateCompatibility(facts)
        JSONObject().apply {
            put("verdict", result.verdict.name)
            put("reasons", JSONArray(result.reasons))
            put("sdkInt", facts.sdkInt)
            put("abis", JSONArray(facts.abis))
            put("testNetworkManager", facts.hasTestNetworkManager)
            put("createTunInterface", facts.hasCreateTunInterface)
            put("setupTestNetwork", facts.hasSetupTestNetwork)
            put("teardownTestNetwork", facts.hasTeardownTestNetwork)
            put("setPreferTestNetworks", facts.hasSetPreferTestNetworks)
        }.toString()
    }.getOrElse { failure ->
        JSONObject().apply {
            put("verdict", "ERROR")
            put(
                "reasons",
                JSONArray(
                    listOf(
                        "checkCompatibility: ${failure.javaClass.simpleName}: " +
                            failure.message,
                    ),
                ),
            )
        }.toString()
    }

    @SuppressLint("WrongConstant")
    private fun hasTestNetworkManager(): Boolean {
        val hasClass = runCatching {
            Class.forName("android.net.TestNetworkManager")
        }.isSuccess
        if (!hasClass) return false
        return runCatching { context.getSystemService("test_network") }
            .getOrNull() != null
    }

    private fun hasMethod(className: String, methodName: String): Boolean =
        runCatching {
            Class.forName(className).declaredMethods.any { it.name == methodName }
        }.getOrDefault(false)

    private fun notImplemented(operation: String): String = JSONObject().apply {
        put("ok", false)
        put("error", "$operation is not implemented yet")
    }.toString()

    companion object {
        @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
        private fun acquireSystemContext(): Context {
            val activityThread = Class.forName("android.app.ActivityThread")
            val systemMain = activityThread.getMethod("systemMain").invoke(null)
            return activityThread.getMethod("getSystemContext")
                .invoke(systemMain) as Context
        }
    }
}
