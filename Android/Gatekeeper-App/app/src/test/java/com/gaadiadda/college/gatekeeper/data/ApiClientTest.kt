package com.gaadiadda.college.gatekeeper.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ApiClientTest {
    @Test
    fun enforcesHttpsForRemoteHosts() {
        assertEquals(
            "https://gaadiadda-collage-edition.onrender.com/",
            ApiClient.normalizeAndValidateBaseUrl("https://gaadiadda-collage-edition.onrender.com", allowLoopbackHttp = false),
        )
        assertNull(
            ApiClient.normalizeAndValidateBaseUrl("http://gaadiadda-collage-edition.onrender.com", allowLoopbackHttp = false),
        )
        assertNull(
            ApiClient.normalizeAndValidateBaseUrl("http://example.com", allowLoopbackHttp = true),
        )
    }

    @Test
    fun allowsLoopbackHttpOnlyWhenExplicitlyEnabled() {
        assertEquals(
            "http://10.0.2.2:3000/",
            ApiClient.normalizeAndValidateBaseUrl("http://10.0.2.2:3000", allowLoopbackHttp = true),
        )
        assertNull(
            ApiClient.normalizeAndValidateBaseUrl("http://10.0.2.2:3000", allowLoopbackHttp = false),
        )
    }
}
