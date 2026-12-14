package com.pulseguard.core.common.result

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppResultTest {

    @Test
    fun `map transforms Success value and preserves Error`() {
        val success: AppResult<Int> = AppResult.Success(21)
        val mapped = success.map { it * 2 }
        assertEquals(42, mapped.getOrNull())

        val error: AppResult<Int> = AppResult.Error(AppError.Conflict("Replay detected"))
        val mappedError = error.map { it * 2 }
        assertTrue(mappedError is AppResult.Error)
        assertNull(mappedError.getOrNull())
    }

    @Test
    fun `onSuccess and onError invoke matching callbacks only`() {
        var successCalled = false
        var errorCalled = false

        AppResult.Success("ok")
            .onSuccess { successCalled = true }
            .onError { errorCalled = true }

        assertTrue(successCalled)
        assertTrue(!errorCalled)
    }
}
