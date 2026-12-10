package com.myai.core.domain

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ServerUrlPolicyTest {
    @Test fun httpsAlwaysOk() = assertNull(ServerUrlPolicy.validate("https://example.org/v1"))

    @Test fun lanHttpOk() {
        assertNull(ServerUrlPolicy.validate("http://192.168.1.20:8080"))
        assertNull(ServerUrlPolicy.validate("http://10.0.2.2:8080"))
        assertNull(ServerUrlPolicy.validate("http://my-pc.local:8080"))
        assertNull(ServerUrlPolicy.validate("http://172.20.0.5:8080"))
    }

    @Test fun publicHttpRejected() {
        assertNotNull(ServerUrlPolicy.validate("http://example.com"))
        assertNotNull(ServerUrlPolicy.validate("http://172.40.0.5"))
    }

    @Test fun disguisedPublicHostsRejected() {
        assertNotNull(ServerUrlPolicy.validate("http://192.168.1.1.example.com"))
        assertNotNull(ServerUrlPolicy.validate("http://[2001:db8::1]:8080"))
        assertNotNull(ServerUrlPolicy.validate("http://134744072/"))
    }

    @Test fun localIpv6Ok() {
        assertNull(ServerUrlPolicy.validate("http://[::1]:8080"))
        assertNull(ServerUrlPolicy.validate("http://[fd00::5]:8080"))
    }

    @Test fun garbageRejected() {
        assertNotNull(ServerUrlPolicy.validate("not a url"))
        assertNotNull(ServerUrlPolicy.validate("ftp://192.168.1.2"))
    }
}
