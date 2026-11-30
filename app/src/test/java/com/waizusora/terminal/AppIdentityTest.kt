package com.waizusora.terminal

import org.junit.Assert.assertEquals
import org.junit.Test

class AppIdentityTest {
    @Test fun applicationIdIsStable() {
        assertEquals("com.waizusora.terminal", AppIdentity.APPLICATION_ID)
    }
    @Test fun initialVersionIsDefined() {
        assertEquals("0.1.0", AppIdentity.VERSION_NAME)
    }
}
