package ro.tratament.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.tratament.app.sync.WebDav

/** HTTP necriptat și certificatul propriu sunt permise doar în rețeaua locală. */
class WebDavSafetyTest {
    @Test
    fun localHosts() {
        listOf("192.168.1.10", "10.0.0.5", "172.20.1.1", "127.0.0.1", "100.101.102.103", "nas.local", "nas", "fd00::1", "[fe80::1]")
            .forEach { assertTrue(it, WebDav.isLocalHost(it, resolve = false)) }
    }

    @Test
    fun publicHosts() {
        listOf("8.8.8.8", "172.32.0.1", "100.128.0.1", "example.com", "2001:4860:4860::8888")
            .forEach { assertFalse(it, WebDav.isLocalHost(it, resolve = false)) }
    }
}
