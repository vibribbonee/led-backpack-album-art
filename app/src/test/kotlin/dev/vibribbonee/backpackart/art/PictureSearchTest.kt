package dev.vibribbonee.backpackart.art

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PictureSearchTest {
    @Test fun openverse() {
        val r = PictureSearch.parseOpenverse("""{"result_count":2,"page_count":3,"page":1,"results":[
            {"id":"a1","title":"Cat walk","url":"https://upload.example.org/cat.gif","thumbnail":"https://api.openverse.org/v1/images/a1/thumb/","filesize":40000},
            {"id":"a2","title":"Huge","url":"https://upload.example.org/huge.gif","thumbnail":"https://api.openverse.org/v1/images/a2/thumb/","filesize":90000000},
            {"id":"a3","title":"Plain","url":"http://upload.example.org/plain.gif"}]}""")
        assertEquals(listOf(Found("a1", "Cat walk", "https://api.openverse.org/v1/images/a1/thumb/", "https://upload.example.org/cat.gif")), r.found)
        assertTrue(r.more)
    }

    @Test fun commonsKeepsTheSearchOrderAndUsesTheSmallCopy() {
        val r = PictureSearch.parseCommons("""{"continue":{"gsroffset":24},"query":{"pages":{
            "9":{"pageid":9,"title":"File:Second one.gif","index":2,"imageinfo":[{"thumburl":"https://upload.wikimedia.org/thumb/b/128px-Second.gif","url":"https://upload.wikimedia.org/b/Second.gif","size":300000}]},
            "5":{"pageid":5,"title":"File:First one.gif","index":1,"imageinfo":[{"thumburl":"https://upload.wikimedia.org/thumb/a/128px-First.gif","url":"https://upload.wikimedia.org/a/First.gif","size":90000000}]}}}}""")
        assertEquals(listOf("First one", "Second one"), r.found.map { it.title })
        assertEquals("https://upload.wikimedia.org/thumb/a/128px-First.gif", r.found[0].file) // too large: the small copy
        assertEquals("https://upload.wikimedia.org/b/Second.gif", r.found[1].file) // small enough: whole, so it moves
        assertTrue(r.more)
        assertFalse(PictureSearch.parseCommons("""{"batchcomplete":""}""").more)
    }

    @Test fun klipy() {
        val r = PictureSearch.parseKlipy("""{"result":true,"data":{"data":[{"id":7,"title":"Wave","file":{
            "sm":{"gif":{"url":"https://static.klipy.com/sm.gif"},"jpg":{"url":"https://static.klipy.com/sm.jpg"}},
            "xs":{"gif":{"url":"https://static.klipy.com/xs.gif"},"jpg":{"url":"https://static.klipy.com/xs.jpg"}}}}],"has_next":true}}""")
        assertEquals(listOf(Found("7", "Wave", "https://static.klipy.com/xs.jpg", "https://static.klipy.com/sm.gif")), r.found)
        assertTrue(r.more)
    }

    @Test fun loySignsLikeLoySpace() {
        // Sorted by name, empty fields left out, then the key; all through MD5.
        val fields = mapOf("w" to "64", "userid" to "12", "tags" to "", "h" to "64")
        assertEquals(LoyLibrary.md5("h=64&userid=12&w=64&key=k3y"), LoyLibrary.sign(fields, "k3y"))
        assertEquals("900150983cd24fb0d6963f7d28e17f72", LoyLibrary.md5("abc"))
    }

    @Test fun loyCategoriesComeFromItsConfig() {
        val c = LoyLibrary.parseCategories(JSONObject("""{"status":0,"data":{"config_tags":[{"id":"12","qry_type":"3","mark":"x","mark_en":"Animals"},{"id":"","mark_en":"Broken"}],"svr":[]}}"""))
        assertEquals(listOf(LoyLibrary.Category("12", "3", "Animals")), c)
        val made = LoyLibrary.parseMaterials(JSONObject("""{"status":0,"data":[{"id":"1","url":"/Public/Upload/a.gif"},{"id":"2","url":"http://store-cdn.popled.cn/b.png"}]}"""))
        assertEquals(listOf("https://store-cdn.popled.cn/Public/Upload/a.gif", "https://store-cdn.popled.cn/b.png"), made.map { it.file })
    }

    @Test fun loyMaterialsUseTheCdn() {
        val list = LoyLibrary.parseMaterials(JSONObject("""{"status":0,"data":[{"id":"3","name_en":"Heart","url":"https://lmq6store.popled.cn/Public/Upload/heart.gif"},{"id":"4","url":""}]}"""))
        assertEquals(listOf(Found("3", "Heart", "https://store-cdn.popled.cn/Public/Upload/heart.gif", "https://store-cdn.popled.cn/Public/Upload/heart.gif")), list)
    }
}
