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

class LoyRecoverTest {
    @Test fun idIsTheDigitsAfterThePrefix() {
        assertEquals("1234567890", LoyLibrary.deviceId("YS1234567890"))
        assertEquals("0000000000", LoyLibrary.deviceId("TL0000000000"))
        assertEquals(null, LoyLibrary.deviceId("YS123")) // too short
    }

    @Test fun passwordComesBackOnlyForTheMatchingContact() {
        val answer = """{"data":{"data":"{\"phone\":\"someone@example.test\",\"pwd\":\"246801\"}"}}"""
        assertEquals("246801", LoyLibrary.matchPassword(answer, "someone@example.test"))
        assertEquals("246801", LoyLibrary.matchPassword(answer, "  SOMEONE@example.test ")) // trim, case
        assertEquals(null, LoyLibrary.matchPassword(answer, "wrong@example.test"))
        assertEquals(null, LoyLibrary.matchPassword("""{"data":{}}""", "x"))
    }

    /** What is kept comes back from LOY's answer (as its server wraps it) to the same contact only; blanked keeps none. */
    @Test fun aKeptPasswordComesBack() {
        fun answer(kept: String) = org.json.JSONObject().put("status", 1).put("data", org.json.JSONObject().put("device", "0000000001").put("type", 1).put("data", kept)).toString()
        val kept = LoyLibrary.keptPassword("135790", " someone@example.test ")
        assertEquals("135790", LoyLibrary.matchPassword(answer(kept), "someone@example.test"))
        assertEquals(null, LoyLibrary.matchPassword(answer(kept), "other@example.test"))
        assertEquals("{}", LoyLibrary.keptPassword("", "someone@example.test"))
        assertEquals(null, LoyLibrary.matchPassword(answer("{}"), "someone@example.test"))
    }

    /** The upload is a browser's: each field, then the file with its name and type, between one boundary. */
    @Test fun anUploadIsAFormWithTheFile() {
        val (type, body) = PictureSearch.multipart(linkedMapOf("w" to "64", "name" to ""), "picture.gif", "image/gif", byteArrayOf(0x47, 0x49, 0x46))
        val b = type.substringAfter("boundary=")
        assertEquals(true, type.startsWith("multipart/form-data; boundary=") && b.length > 10)
        assertEquals("--$b\r\nContent-Disposition: form-data; name=\"w\"\r\n\r\n64\r\n" +
            "--$b\r\nContent-Disposition: form-data; name=\"name\"\r\n\r\n\r\n" +
            "--$b\r\nContent-Disposition: form-data; name=\"file\"; filename=\"picture.gif\"\r\nContent-Type: image/gif\r\n\r\nGIF\r\n--$b--\r\n", String(body))
    }
}
