package com.example

import com.example.data.RemoteConfigManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteConfigManagerTest {

    @Test
    fun testSemanticVersionComparison() {
        // Lower versions
        assertTrue(RemoteConfigManager.isVersionLower("1.0", "1.9.10"))
        assertTrue(RemoteConfigManager.isVersionLower("1.9.2", "1.9.10"))
        assertTrue(RemoteConfigManager.isVersionLower("1.9.9", "1.9.10"))
        assertTrue(RemoteConfigManager.isVersionLower("1.0.0", "1.0.1"))
        assertTrue(RemoteConfigManager.isVersionLower("v1.2.3", "1.2.4"))

        // Equal versions
        assertFalse(RemoteConfigManager.isVersionLower("1.0", "1.0"))
        assertFalse(RemoteConfigManager.isVersionLower("1.0.0", "1.0"))
        assertFalse(RemoteConfigManager.isVersionLower("1.0", "1.0.0"))
        assertFalse(RemoteConfigManager.isVersionLower("1.9.10", "1.9.10"))

        // Higher versions
        assertFalse(RemoteConfigManager.isVersionLower("1.9.10", "1.9.2"))
        assertFalse(RemoteConfigManager.isVersionLower("2.0.0", "1.9.10"))
        assertFalse(RemoteConfigManager.isVersionLower("1.10.0", "1.9.10"))

        // Invalid / blank min version
        assertFalse(RemoteConfigManager.isVersionLower("1.0", ""))
        assertFalse(RemoteConfigManager.isVersionLower("1.0", "0"))
    }
}
