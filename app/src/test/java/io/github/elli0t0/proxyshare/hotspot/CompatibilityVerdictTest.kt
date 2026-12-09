package io.github.elli0t0.proxyshare.hotspot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompatibilityVerdictTest {

    private fun facts(
        sdkInt: Int = 35,
        abis: List<String> = listOf("arm64-v8a", "armeabi-v7a"),
        testNetworkManager: Boolean = true,
        createTunInterface: Boolean = true,
        setupTestNetwork: Boolean = true,
        teardownTestNetwork: Boolean = true,
        setPreferTestNetworks: Boolean = true,
    ) = CompatibilityFacts(
        sdkInt = sdkInt,
        abis = abis,
        hasTestNetworkManager = testNetworkManager,
        hasCreateTunInterface = createTunInterface,
        hasSetupTestNetwork = setupTestNetwork,
        hasTeardownTestNetwork = teardownTestNetwork,
        hasSetPreferTestNetworks = setPreferTestNetworks,
    )

    @Test
    fun supportedWhenEverythingPresent() {
        val result = evaluateCompatibility(facts())
        assertEquals(HotspotVerdict.SUPPORTED, result.verdict)
    }

    @Test
    fun supportedOnSdk33With32BitArmOnly() {
        val result = evaluateCompatibility(
            facts(sdkInt = 33, abis = listOf("armeabi-v7a")),
        )
        assertEquals(HotspotVerdict.SUPPORTED, result.verdict)
    }

    @Test
    fun sdk30To32IsUnsupportedYet() {
        for (sdk in listOf(30, 31, 32)) {
            val result = evaluateCompatibility(facts(sdkInt = sdk))
            assertEquals(HotspotVerdict.UNSUPPORTED_YET, result.verdict)
        }
    }

    @Test
    fun belowSdk30IsUnsupported() {
        val result = evaluateCompatibility(facts(sdkInt = 29))
        assertEquals(HotspotVerdict.UNSUPPORTED, result.verdict)
    }

    @Test
    fun missingApiIsUnsupportedWithReason() {
        val result = evaluateCompatibility(facts(setPreferTestNetworks = false))
        assertEquals(HotspotVerdict.UNSUPPORTED, result.verdict)
        assertTrue(result.reasons.any { it.contains("setPreferTestNetworks") })
    }

    @Test
    fun missingTestNetworkManagerIsUnsupported() {
        val result = evaluateCompatibility(facts(testNetworkManager = false))
        assertEquals(HotspotVerdict.UNSUPPORTED, result.verdict)
        assertTrue(result.reasons.any { it.contains("TestNetworkManager") })
    }

    @Test
    fun noArmAbiIsUnsupported() {
        val result = evaluateCompatibility(facts(abis = listOf("x86_64")))
        assertEquals(HotspotVerdict.UNSUPPORTED, result.verdict)
        assertTrue(result.reasons.any { it.contains("ARM") })
    }

    @Test
    fun everyMissingPieceGetsItsOwnReason() {
        val result = evaluateCompatibility(
            facts(
                abis = emptyList(),
                testNetworkManager = false,
                createTunInterface = false,
                setupTestNetwork = false,
                teardownTestNetwork = false,
                setPreferTestNetworks = false,
            ),
        )
        assertEquals(HotspotVerdict.UNSUPPORTED, result.verdict)
        assertEquals(6, result.reasons.size)
    }
}
