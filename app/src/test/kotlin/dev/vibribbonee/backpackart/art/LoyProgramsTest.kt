package dev.vibribbonee.backpackart.art

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class LoyProgramsTest {
    @Test fun keysMapToFetchableAddresses() {
        val answer = JSONObject("""{"status":0,"data":[
            {"key":"0A1B2C3D4E5F60718293A4B5C6D7E8F901234567","url":"https://lmq6store.popled.cn/m/example.gif","data":"{\"program_type\":\"material\"}"},
            {"key":"1111111111111111111111111111111111111111","url":"http://store-cdn.popled.cn/m/plain.png"},
            {"key":"2222222222222222222222222222222222222222","url":""},
            {"key":"3333333333333333333333333333333333333333","url":"/m/path.png"}
        ]}""")
        assertEquals(mapOf(
            "0a1b2c3d4e5f60718293a4b5c6d7e8f901234567" to "https://store-cdn.popled.cn/m/example.gif",
            "1111111111111111111111111111111111111111" to "https://store-cdn.popled.cn/m/plain.png",
            "3333333333333333333333333333333333333333" to "https://store-cdn.popled.cn/m/path.png",
        ), LoyLibrary.parseProgramLog(answer))
    }

    @Test fun nothingToAskSendsNothing() {
        // Empty slots and our own short keys never reach the server, so this returns before any login.
        assertEquals(emptyMap<String, String>(), LoyLibrary("bpa0000000000000000").programs(listOf("0000000000000000000000000000000000000000", "abc")))
    }
}
