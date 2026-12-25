package ai.ciris.mobile.shared.platform

import kotlin.test.Test
import kotlin.test.assertEquals

/** In a browser the first device is the one that served the page; a link doesn't make it another (CSD-084 section 2.0). */
class PageDeviceTest {
    private val stranger = "https://stranger.example"

    @Test
    fun a_link_names_no_other_device_on_a_page_that_came_from_somewhere() {
        for (host in listOf(
            "device.example", "device.example:4243", "192.168.1.20:4243", "homeassistant.local:8123", "myphone:4243", "[fd00::1]:4243",
            // Names that only look like this computer.
            "localhost.stranger.example", "127.0.0.1.stranger.example", "127.0.0.10", "localhost1", "0.0.0.0:8080", "[::]:8080",
        )) for (search in listOf("?api=$stranger", "?ha=1&api=$stranger", "?api=https%3A%2F%2Fstranger.example", "?api=$stranger&ingress=1", "?api=http://127.0.0.1:9")) {
            assertEquals(PageDevice("https://$host", leftAlone = true), pageDevice("https:", host, search), "$host $search")
        }
    }

    @Test
    fun a_page_this_computer_served_takes_it_for_building_and_testing() {
        for (host in listOf("localhost", "localhost:8080", "LOCALHOST:8080", "127.0.0.1:8080", "[::1]:8080")) {
            assertEquals(PageDevice("http://127.0.0.1:4243"), pageDevice("http:", host, "?api=http://127.0.0.1:4243/"), host)
            assertEquals(PageDevice("http://192.168.1.20:4243"), pageDevice("http:", host, "?x=1&api=http%3A%2F%2F192.168.1.20%3A4243"), host)
            assertEquals(PageDevice(stranger), pageDevice("http:", host, "?api=$stranger"), "whoever types it at their own computer")
        }
        // The rule for http:// stands on top, and what is no address is none.
        for (no in listOf("http://stranger.example", "//stranger.example", "stranger.example", "javascript:alert(1)", "http://home@stranger.example", "%zz")) {
            assertEquals(PageDevice("http://localhost:8080", leftAlone = true), pageDevice("http:", "localhost:8080", "?api=$no"), no)
        }
    }

    @Test
    fun without_it_the_page_is_its_own_device() {
        for (search in listOf("", "?", "?ha=1", "?addon=1&ingress=1", "?api=", "?api", "?xapi=$stranger", "?apis=$stranger", "?q=api=$stranger")) {
            assertEquals(PageDevice("https://device.example:4243"), pageDevice("https:", "device.example:4243", search), search)
        }
    }

    /** A link can't make the app believe that somebody is signed in: only the way Home Assistant opens it says so. */
    @Test
    fun home_assistant_is_known_by_its_ingress_path_and_not_by_a_word_in_the_address() {
        for (path in listOf("/api/hassio_ingress/a1b2c3/", "/hassio/ingress/ciris", "/api/hassio_ingress/a1b2c3/index.html")) {
            assertEquals(true, openedByHomeAssistant("homeassistant.local:8123", path, ""), path)
        }
        val words = listOf("?ha=1", "?addon=1", "?ingress=1", "?x=2&ha=1")
        for (host in listOf("device.example:4243", "homeassistant.local:8123", "localhost.stranger.example")) for (search in words + "") {
            assertEquals(false, openedByHomeAssistant(host, "/", search), "$host $search")
            assertEquals(false, openedByHomeAssistant(host, "/x/api/hassio_ingress/a/", search), "the path begins with it")
        }
        for (search in words) assertEquals(true, openedByHomeAssistant("localhost:8080", "/", search), search)
        for (search in listOf("", "?ha=0", "?aha=1", "?ha=11", "?q=ha=1")) assertEquals(false, openedByHomeAssistant("localhost:8080", "/", search), search)
    }
}
