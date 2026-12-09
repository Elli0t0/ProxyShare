package io.github.elli0t0.proxyshare.hotspot

/** Can this phone do Hotspot Mode? Pure logic, no Android imports. */
enum class HotspotVerdict { SUPPORTED, UNSUPPORTED_YET, UNSUPPORTED }

/** Facts the shell-side check reports about the device. */
data class CompatibilityFacts(
    val sdkInt: Int,
    val abis: List<String>,
    val hasTestNetworkManager: Boolean,
    val hasCreateTunInterface: Boolean,
    val hasSetupTestNetwork: Boolean,
    val hasTeardownTestNetwork: Boolean,
    val hasSetPreferTestNetworks: Boolean,
)

data class CompatibilityResult(
    val verdict: HotspotVerdict,
    val reasons: List<String>,
)

/**
 * SUPPORTED only on SDK 33+ with an ARM ABI and every test-network
 * API present. SDK 30-32 is UNSUPPORTED_YET (no APEX installer is
 * ported); below 30 is UNSUPPORTED.
 */
fun evaluateCompatibility(facts: CompatibilityFacts): CompatibilityResult {
    if (facts.sdkInt < 30) {
        return CompatibilityResult(
            HotspotVerdict.UNSUPPORTED,
            listOf(
                "Android SDK ${facts.sdkInt} is too old: " +
                    "Hotspot Mode needs Android 13 (SDK 33) or newer.",
            ),
        )
    }
    if (facts.sdkInt < 33) {
        return CompatibilityResult(
            HotspotVerdict.UNSUPPORTED_YET,
            listOf(
                "Android SDK ${facts.sdkInt} is not supported yet: " +
                    "Hotspot Mode needs Android 13 (SDK 33) or newer.",
            ),
        )
    }
    val missing = mutableListOf<String>()
    if ("arm64-v8a" !in facts.abis && "armeabi-v7a" !in facts.abis) {
        missing += "No ARM ABI (arm64-v8a or armeabi-v7a); this phone reports " +
            facts.abis.joinToString(", ").ifEmpty { "none" } + "."
    }
    if (!facts.hasTestNetworkManager) {
        missing += "Missing android.net.TestNetworkManager " +
            "(getSystemService(\"test_network\") returned nothing)."
    }
    if (!facts.hasCreateTunInterface) {
        missing += "Missing TestNetworkManager.createTunInterface."
    }
    if (!facts.hasSetupTestNetwork) {
        missing += "Missing TestNetworkManager.setupTestNetwork."
    }
    if (!facts.hasTeardownTestNetwork) {
        missing += "Missing TestNetworkManager.teardownTestNetwork."
    }
    if (!facts.hasSetPreferTestNetworks) {
        missing += "Missing TetheringManager.setPreferTestNetworks."
    }
    return if (missing.isEmpty()) {
        CompatibilityResult(
            HotspotVerdict.SUPPORTED,
            listOf("All required test-network APIs are present."),
        )
    } else {
        CompatibilityResult(HotspotVerdict.UNSUPPORTED, missing)
    }
}
