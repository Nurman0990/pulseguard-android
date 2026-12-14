package com.pulseguard.core.common.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InMemoryTokenStorageTest {

    @Test
    fun `saveTokens and clearTokens preserve deviceId while clearAll clears everything`() {
        val storage = InMemoryTokenStorage()
        storage.saveDeviceId("device-123")
        storage.saveTokens("access-1", "refresh-1")

        assertEquals("access-1", storage.getAccessToken())
        assertEquals("refresh-1", storage.getRefreshToken())
        assertEquals("device-123", storage.getDeviceId())

        storage.clearTokens()
        assertNull(storage.getAccessToken())
        assertNull(storage.getRefreshToken())
        assertEquals("device-123", storage.getDeviceId())

        storage.clearAll()
        assertNull(storage.getDeviceId())
    }
}
