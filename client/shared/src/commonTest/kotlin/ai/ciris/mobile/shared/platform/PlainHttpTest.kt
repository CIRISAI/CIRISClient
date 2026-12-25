package ai.ciris.mobile.shared.platform

import kotlin.test.Test
import kotlin.test.assertEquals

/** **Unencrypted only at home** (CSD-084, CIRISClient#746): the table of addresses. */
class PlainHttpTest {
    private fun wrong(expected: Boolean, addresses: String) =
        addresses.trimIndent().lines().filter { mayConnect(it) != expected }

    @Test
    fun atHomeAndOnThisDevice() = assertEquals(emptyList(), wrong(true, """
        http://localhost:4243
        HTTP://LocalHost:4243/v1/
        http://127.0.0.1
        http://127.1:4243
        http://2130706433
        http://0.0.0.0:4243
        http://10.0.2.2:4243
        http://10.255.255.255
        http://172.16.0.1
        http://172.31.255.255:4243
        http://192.168.1.20:4243
        http://192.168.1.20.:4243
        http://169.254.10.10
        http://100.64.0.1
        http://100.127.255.255
        http://[::1]:4243
        http://[fe80::1%25en0]:4243
        http://[FD12:3456:789a::1]
        http://[fc00::1]
        http://[febf::1]
        http://[::ffff:192.168.1.20]:4243
        http://[::ffff:c0a8:114]
        http://mydesktop:4243
        http://my-desktop_2
        http://mydesktop.
        http://nas.local:4243
        http://NAS.LOCAL.:4243
        http://attic.nas.local
        http://nas.home.arpa
        http://nas.internal:4243
        http://nas.lan
        http://müller.local
        192.168.1.20:4243
        mydesktop
        http://eric@192.168.1.20
        http://example.com@192.168.1.20
    """))

    @Test
    fun anywhereElse() = assertEquals(emptyList(), wrong(false, """
        http://example.com
        HTTP://EXAMPLE.COM:4243
        http://example.com.
        example.com:4243
        http://8.8.8.8
        8.8.8.8:4243
        http://134744072
        http://8.8
        http://192.0.2.7:4243
        http://172.15.255.255
        http://172.32.0.1
        http://192.167.1.1
        http://192.169.1.1
        http://100.63.255.255
        http://100.128.0.1
        http://169.253.1.1
        http://192.168.1.20.example.com
        http://127.0.0.1.example.com
        http://localhost.example.com
        http://nas.local.example.com
        http://nas.lan.example.com
        http://fritz.box
        http://nas.arpa
        http://nas.notlocal
        http://naslan.com
        http://127.0.0.1@example.com
        http://192.168.1.20:4243@example.com
        http://a@b@example.com
        http://example.com/192.168.1.20
        http://example.com?http://192.168.1.20
        http://example.com#192.168.1.20
        http://example.com\192.168.1.20
        http://192.168.1.20\@example.com
        http://010.0.0.1
        http://0x7f.0.0.1
        http://0x7f000001
        http://192.168.1.256
        http://1.2.3.4.5
        http://4294967296
        http://127.0.0.1%2eexample.com
        http://example。com
        http://exаmple
        http://[2001:db8::1]:4243
        http://[2606:4700::1111]
        http://[::ffff:8.8.8.8]
        http://[::ffff:808:808]
        http://[64:ff9b::7f00:1]
        http://[::2]
        http://[fec0::1]
        http://[fe80::1
        http://[1:2:3]
        http://[::1::]
        http://192.168.1.20 .example.com
        http://nas..local
        http://.local
        http://
        ftp://192.168.1.20
        ws://192.168.1.20
        file:///etc
    """))

    @Test
    fun encryptedAnywhere() = assertEquals(emptyList(), wrong(true, """
        https://example.com
        HTTPS://8.8.8.8:4243
        https://192.168.1.20
        https://[2001:db8::1]
    """))
}
