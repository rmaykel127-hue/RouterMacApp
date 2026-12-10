package com.maykel.routermac.router

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RouterCompatibilityTest {
    private val supported = RouterCompatibility(
        manufacturer = "OPTICTIMES",
        model = "ZK9004WT",
        supportedFirmwareVersions = setOf("v1.0.3"),
    )

    @Test
    fun requiresExactManufacturerModelAndExplicitFirmwareMatch() {
        assertTrue(supported.matches(RouterIdentity("OPTICTIMES", "ZK9004WT", "v1.0.3")))
        assertFalse(supported.matches(RouterIdentity("Other", "ZK9004WT", "v1.0.3")))
        assertFalse(supported.matches(RouterIdentity("OPTICTIMES", "ZK9004WT Plus", "v1.0.3")))
        assertFalse(supported.matches(RouterIdentity("OPTICTIMES", "ZK9004WT", "v1.0.4")))
    }

    @Test
    fun missingIdentityPartsAndUnlistedFirmwareNeverMatch() {
        assertFalse(supported.matches(RouterIdentity("OPTICTIMES", "ZK9004WT", null)))
        assertFalse(supported.matches(RouterIdentity(null, "ZK9004WT", "v1.0.3")))
        assertFalse(supported.matches(RouterIdentity("OPTICTIMES", null, "v1.0.3")))
        assertFalse(
            RouterCompatibility("OPTICTIMES", "ZK9004WT", emptySet())
                .matches(RouterIdentity("OPTICTIMES", "ZK9004WT", "v1.0.3")),
        )
    }

    @Test
    fun explicitComparisonIgnoresOnlyCaseAndSurroundingWhitespace() {
        assertTrue(supported.matches(RouterIdentity(" optictimes ", "zk9004wt", "V1.0.3")))
    }
}
