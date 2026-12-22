package dev.vibribbonee.backpackart.art

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/** One picture found: [still] is small, for the list; [file] is what goes to the backpack. */
data class Found(val id: String, val title: String, val still: String, val file: String)

class SearchException(message: String, val keyProblem: Boolean = false) : IOException(message)

/**
 * Where pictures can be searched. The free libraries need nothing; KLIPY and GIPHY need the user's own key; LOY's
 * library is browsed by category as a guest. Only the search words (and a key, or LOY's guest login) reach them.
 */
enum class Source(val needsKey: Boolean, val searches: Boolean = true) {
    OPENVERSE(false), COMMONS(false), KLIPY(true), GIPHY(true), LOY(false, searches = false)
}

/** A page of results, and whether there are more. */
data class Results(val found: List<Found>, val more: Boolean)

/** The searches themselves. No Android in it, so the parsing is tested on its own. */
object PictureSearch {
    const val PAGE = 24
    private const val AGENT = "BackpackArt (Android app; https://github.com/vibribbonee/led-backpack-album-art)"

    /** [page] counts from 0. [moving] asks for GIFs only, where the source can tell. */
    fun search(source: Source, words: String, page: Int, moving: Boolean, key: String = ""): Results {
        val q = enc(words.trim())
        return when (source) {
            Source.OPENVERSE -> parseOpenverse(text("https://api.openverse.org/v1/images/?q=$q&page_size=$OPENVERSE_PAGE&page=${page + 1}" + if (moving) "&extension=gif" else "&mature=false"))
            Source.COMMONS -> {
                val filter = enc(if (moving) " filemime:image/gif" else " filetype:bitmap")
                parseCommons(text("https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=search&gsrsearch=$q$filter&gsrnamespace=6&gsrlimit=$PAGE&gsroffset=${page * PAGE}&prop=imageinfo&iiprop=url%7Csize&iiurlwidth=$THUMB"))
            }
            Source.KLIPY -> parseKlipy(text("https://api.klipy.com/api/v1/${enc(key.trim())}/gifs/search?q=$q&per_page=$PAGE&page=${page + 1}&content_filter=medium"))
            Source.GIPHY -> Giphy.search(key, words, page * PAGE).let { list -> Results(list.map { Found(it.id, it.title, it.still, it.gif) }, list.size == Giphy.PAGE) }
            Source.LOY -> throw SearchException("LOY's library is browsed by category")
        }
    }

    internal fun parseOpenverse(answer: String): Results {
        val o = JSONObject(answer)
        val list = o.optJSONArray("results").objects().mapNotNull { r ->
            val file = r.optString("url").takeIf { it.startsWith("https://") } ?: return@mapNotNull null
            // Very large originals would take long to fetch for 64 LEDs.
            if (r.optLong("filesize", 0) > MAX_FILE) return@mapNotNull null
            Found(r.optString("id"), r.optString("title"), r.optString("thumbnail").takeIf { it.startsWith("https://") } ?: file, file)
        }
        return Results(list, o.optInt("page_count", 0) > o.optInt("page", 1))
    }

    internal fun parseCommons(answer: String): Results {
        val o = JSONObject(answer)
        val pages = o.optJSONObject("query")?.optJSONObject("pages") ?: return Results(emptyList(), false)
        val list = pages.keys().asSequence().mapNotNull { pages.optJSONObject(it) }
            .sortedBy { it.optInt("index", Int.MAX_VALUE) }
            .mapNotNull { p ->
                val info = p.optJSONArray("imageinfo")?.optJSONObject(0) ?: return@mapNotNull null
                val small = info.optString("thumburl").ifEmpty { info.optString("url") }.takeIf { it.startsWith("https://") } ?: return@mapNotNull null
                // Wikimedia's small copy of a long animation is only its first frame, so moving ones come whole when not too large.
                val whole = info.optString("url").takeIf { it.startsWith("https://") && it.endsWith(".gif", true) && info.optLong("size", Long.MAX_VALUE) <= MAX_FILE }
                Found(p.optString("pageid"), p.optString("title").removePrefix("File:").substringBeforeLast('.'), small, whole ?: small)
            }.toList()
        return Results(list, o.has("continue"))
    }

    internal fun parseKlipy(answer: String): Results {
        val o = JSONObject(answer)
        if (!o.optBoolean("result", true)) throw SearchException("KLIPY did not accept the key", keyProblem = true)
        val data = o.optJSONObject("data")
        val list = (data?.optJSONArray("data") ?: o.optJSONArray("data")).objects().mapNotNull { g ->
            val files = g.optJSONObject("file") ?: g.optJSONObject("files") ?: return@mapNotNull null
            fun url(size: String, kind: String) = files.optJSONObject(size)?.optJSONObject(kind)?.optString("url")?.takeIf { it.startsWith("https://") }
            val gif = url("sm", "gif") ?: url("xs", "gif") ?: url("md", "gif") ?: return@mapNotNull null
            Found(g.optString("id"), g.optString("title"), url("xs", "jpg") ?: url("sm", "jpg") ?: gif, gif)
        }
        return Results(list, data?.optBoolean("has_next", false) ?: false)
    }

    /** The picture itself, up to a few megabytes. */
    fun download(url: String): ByteArray = get(url, MAX_FILE)
    fun still(url: String): ByteArray = get(url, MAX_STILL)

    internal fun text(url: String) = String(get(url, MAX_ANSWER), Charsets.UTF_8)

    /** POSTs [fields] and one [file] as a form with a file in it, as a browser uploads one. */
    internal fun upload(url: String, fields: Map<String, String>, fileName: String, type: String, file: ByteArray, limit: Int = MAX_ANSWER): ByteArray {
        val (contentType, body) = multipart(fields, fileName, type, file)
        return get(url, limit, body = body, type = contentType)
    }

    internal fun multipart(fields: Map<String, String>, fileName: String, type: String, file: ByteArray): Pair<String, ByteArray> {
        val b = "----bpa" + java.util.UUID.randomUUID().toString().replace("-", "")
        val out = ByteArrayOutputStream()
        fun w(s: String) = out.write(s.toByteArray())
        for ((k, v) in fields) w("--$b\r\nContent-Disposition: form-data; name=\"$k\"\r\n\r\n$v\r\n")
        w("--$b\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$fileName\"\r\nContent-Type: $type\r\n\r\n")
        out.write(file)
        w("\r\n--$b--\r\n")
        return "multipart/form-data; boundary=$b" to out.toByteArray()
    }

    internal fun get(start: String, limit: Int, form: String? = null, body: ByteArray? = form?.toByteArray(), type: String = "application/x-www-form-urlencoded"): ByteArray {
        var url = URL(start)
        repeat(4) {
            if (url.protocol != "https") throw SearchException("Not a secure address")
            val c = url.openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 8000; c.readTimeout = 15000
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", AGENT)
                if (body != null) {
                    c.requestMethod = "POST"; c.doOutput = true
                    c.setRequestProperty("Content-Type", type)
                    c.outputStream.use { it.write(body) }
                }
                when (val status = c.responseCode) {
                    in 300..399 -> { url = URL(url, c.getHeaderField("Location") ?: throw SearchException("HTTP $status")); return@repeat }
                    401, 403 -> throw SearchException("The key was not accepted", keyProblem = true)
                    429 -> throw SearchException("Too many searches for now. Try again in a while")
                    !in 200..299 -> throw SearchException("HTTP $status")
                }
                return c.inputStream.use { input ->
                    val out = ByteArrayOutputStream(); val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        out.write(buf, 0, n)
                        if (out.size() > limit) throw SearchException("Too large")
                    }
                    out.toByteArray()
                }
            } finally { c.disconnect() }
        }
        throw SearchException("Too many redirects")
    }

    internal fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
    private fun JSONArray?.objects() = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    /** Openverse allows no more without an account. */
    private const val OPENVERSE_PAGE = 20
    const val THUMB = 128
    private const val MAX_ANSWER = 1024 * 1024
    private const val MAX_STILL = 512 * 1024
    const val MAX_FILE = 4 * 1024 * 1024
}

/**
 * LOY's own picture library, the one LOY SPACE shows, used as a guest just as LOY SPACE does when you skip signing in:
 * a made-up name, with its MD5 as password. Read from LOY SPACE 1.2.19; their server, so it may change or stop.
 * Each request is signed: the fields sorted by name as `name=value&` (empty ones left out), then `key=` and the key the
 * login answered, all through MD5.
 */
class LoyLibrary(val guest: String, val pass: String = md5(guest)) {
    private var user = ""
    private var key = ""
    /** Signed in with the user's own LOY PLAY account (email or phone), not as a made-up guest. */
    val account get() = pass != md5(guest)

    /** A tab of LOY's library: its tag, the kind of list it asks for, and its English name. */
    data class Category(val tag: String, val type: String, val name: String)

    /**
     * The tabs, as LOY SPACE makes them: the list in `get_config` (asked without signing in), keeping those that
     * `query_material_count_groupby_tags` says have pictures at this size.
     */
    fun categories(mine: String = "Mine", favourites: String = "Favourites"): List<Category> {
        val all = parseCategories(JSONObject(post("get_config", mapOf("tags_type" to "2"))))
        val filled = runCatching { call("query_material_count_groupby_tags", mapOf("w" to "64", "h" to "64", "lang" to "2", "shape" to "0")).optJSONArray("data") }.getOrNull()
        val tags = filled?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("tag")?.ifEmpty { null } }.toSet() }
        val shown = if (tags.isNullOrEmpty()) all else all.filter { it.tag in tags }.ifEmpty { all }
        // With an account, its own uploads and favourites first, as LOY PLAY's profile lists them (types 5 and 3).
        return if (account) listOf(Category("", MINE, mine), Category("", FAVOURITES, favourites)) + shown else shown
    }

    fun page(c: Category, page: Int): Results {
        val o = call("query_material_list", mapOf("page_count" to "${PictureSearch.PAGE}", "page_index" to "$page", "w" to "64", "h" to "64", "type" to c.type, "lang" to "2") + (if (c.tag.isEmpty()) emptyMap() else mapOf("tags" to c.tag)))
        val list = parseMaterials(o)
        return Results(list, list.size == PictureSearch.PAGE)
    }

    /** LOY's search: by the words people tagged their pictures with. One page of up to 100. */
    fun search(words: String): Results =
        Results(parseMaterials(call("query_material_list_by_tag_diy", mapOf("page_count" to "100", "page_index" to "0", "w" to "64", "h" to "64", "tag_diy" to words.trim(), "lang" to "2"))), false)

    /**
     * The pictures behind programs LOY SPACE saved on the backpack, by their keys (hex, as [Program] has them). LOY
     * SPACE uploads each picture with its key when it saves one, and asks `query_pgm_log` for them back, as the backpack
     * cannot send pictures. Only the keys go out. Keys LOY does not know are left out of the answer.
     */
    fun programs(keys: List<String>): Map<String, String> {
        val asked = keys.filter { it.length == 40 && "0000000000" !in it }.distinct()
        if (asked.isEmpty()) return emptyMap()
        return asked.chunked(20).flatMap { some -> parseProgramLog(call("query_pgm_log", mapOf("key" to some.joinToString(",")))).toList() }.toMap()
    }

    /**
     * Puts a picture saved on the backpack on LOY's server under its program [programKey], as LOY SPACE does when it
     * saves one: the file goes up (`material_upload`), then its address is logged against the key (`pgm_log_add`).
     * [programs] then finds it for any phone, this app's or LOY SPACE's. The file is LOY's to keep from then on.
     */
    fun keepProgram(programKey: String, file: ByteArray, width: Int, height: Int, gif: Boolean, again: Boolean = true) {
        if (user.isEmpty()) login()
        val fields = mapOf("userid" to user, "w" to "$width", "h" to "$height", "name" to "", "mark" to "", "resize" to "1", "nodb" to "1", "ts" to System.currentTimeMillis().toString())
        val answer = JSONObject(String(PictureSearch.upload(BASE + "material_upload", fields + ("token" to sign(fields, key)),
            if (gif) "picture.gif" else "picture.png", if (gif) "image/gif" else "image/png", file), Charsets.UTF_8))
        if (answer.optInt("status") in 101..103 && again) { user = ""; return keepProgram(programKey, file, width, height, gif, false) }
        val url = answer.optJSONObject("data")?.optString("url")?.takeIf { answer.optInt("status", -1) == 0 && it.startsWith("http") }
            ?: throw SearchException("LOY's server did not take the picture (${answer.optInt("status", -1)})")
        call("pgm_log_add", mapOf("url" to url, "key" to programKey, "data" to JSONObject().put("id_res", programKey).toString()))
    }

    /** Signs in now, to check an account: false for a wrong email, phone or password. */
    fun signsIn(): Boolean = try { login(); true } catch (e: SearchException) { if (e.message == WRONG) false else throw e }

    private fun login() {
        var o = JSONObject(post("login", mapOf("user" to guest, "pwd" to pass)))
        // 202: no such user, or the wrong password. A guest is made then, as LOY SPACE does; an account is not.
        if (o.optInt("status") == 202) {
            if (account) throw SearchException(WRONG)
            o = JSONObject(post("register", mapOf("user" to guest, "pwd" to pass)))
        }
        val d = o.optJSONObject("data")
        if (o.optInt("status", -1) != 0 || d == null) throw SearchException("LOY's server did not let us in (${o.optInt("status", -1)})")
        user = d.optString("userid"); key = d.optString("key")
    }

    private fun call(name: String, fields: Map<String, String>, again: Boolean = true): JSONObject {
        if (user.isEmpty()) login()
        val all = fields + mapOf("userid" to user, "ts" to System.currentTimeMillis().toString())
        val o = JSONObject(post(name, all + ("token" to sign(all, key))))
        // 101 to 103: the login ran out.
        if (o.optInt("status") in 101..103 && again) { user = ""; return call(name, fields, false) }
        if (o.optInt("status", -1) != 0) throw SearchException("LOY's server said no (${o.optInt("status", -1)})")
        return o
    }

    private fun post(name: String, fields: Map<String, String>) =
        String(PictureSearch.get(BASE + name, 1024 * 1024, fields.entries.joinToString("&") { "${it.key}=${PictureSearch.enc(it.value)}" }), Charsets.UTF_8)

    companion object {
        const val BASE = "https://wxbtapp-cdn.popled.cn/"
        private const val WRONG = "Wrong email, phone or password"
        const val MINE = "5"
        const val FAVOURITES = "3"
        /** LOY's user agreement and privacy policy, as LOY PLAY links them. */
        const val TERMS = "https://app.popled.cn/loy/privacy/en-US/userPrivacy.html"
        const val PRIVACY = "https://app.popled.cn/loy/privacy/en-US/index.html"
        private const val PUBLIC = "https://store-cdn.popled.cn/"

        /** Where LOY SPACE keeps a password against the contact set with it. Signed with LOY's fixed key ([LoyKey]), no guest login. */
        private const val DEVICE_INFO = PUBLIC + "api/device/get_device_info"
        private const val SAVE_DEVICE_INFO = PUBLIC + "api/device/save_device_info"

        /**
         * The Bluetooth password LOY SPACE saved for the backpack named [bleName] (e.g. "YS1234567890"), but only to
         * whoever gives the phone or email [contact] stored with it. Null when the server has none, the id is odd, or
         * the contact does not match. This is LOY SPACE's own "retrieve password": the server hands back the stored
         * phone and password to any signed request for the id, and the match is checked here, exactly as LOY SPACE does.
         */
        fun recoverPassword(bleName: String, contact: String, loyKey: String): String? {
            val device = deviceId(bleName) ?: return null
            if (contact.isBlank()) return null
            val ts = System.currentTimeMillis().toString()
            val form = "device=${PictureSearch.enc(device)}&type=1&ts=$ts&token=${md5(loyKey + ts)}"
            return matchPassword(String(PictureSearch.get(DEVICE_INFO, 64 * 1024, form), Charsets.UTF_8), contact)
        }

        /**
         * Keeps [password] on LOY's server for the backpack named [bleName], with [contact] to get it back by, as LOY
         * SPACE does when a password is set there: so [recoverPassword] (and LOY SPACE's own) can find it. An empty
         * [password] blanks what was kept. True when LOY took it. Note LOY's server gives it to any signed request.
         */
        fun savePassword(bleName: String, password: String, contact: String, loyKey: String): Boolean {
            val device = deviceId(bleName) ?: return false
            val ts = System.currentTimeMillis().toString()
            val form = "device=${PictureSearch.enc(device)}&type=1&data=${PictureSearch.enc(keptPassword(password, contact))}&ts=$ts&token=${md5(loyKey + ts)}"
            return JSONObject(String(PictureSearch.get(SAVE_DEVICE_INFO, 64 * 1024, form), Charsets.UTF_8)).optInt("error", -1) == 0
        }

        /** What LOY SPACE stores: `{"pwd":…,"phone":…}`, or `{}` to blank it. */
        internal fun keptPassword(password: String, contact: String) =
            if (password.isEmpty()) "{}" else JSONObject().put("pwd", password).put("phone", contact.trim()).toString()

        /** The 10-digit id LOY addresses the backpack by: the digits after its name prefix ("YS", "TL"). */
        internal fun deviceId(bleName: String) = bleName.dropWhile { !it.isDigit() }.take(10).takeIf { it.length >= 6 }

        /** The stored password from [answer], only if the stored contact equals [contact]; the match is LOY SPACE's own. */
        internal fun matchPassword(answer: String, contact: String): String? {
            val inner = JSONObject(answer).optJSONObject("data")?.optString("data")?.takeIf { it.isNotBlank() }?.let { JSONObject(it) } ?: return null
            return inner.optString("pwd").takeIf { it.length == 6 && inner.optString("phone").trim().equals(contact.trim(), ignoreCase = true) }
        }

        internal fun sign(fields: Map<String, String>, key: String) =
            md5(fields.toSortedMap().filterValues { it.isNotEmpty() }.entries.joinToString("") { "${it.key}=${it.value}&" } + "key=" + key)

        internal fun md5(s: String) = MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

        /** `get_config`'s `config_tags`: `id` is the tag, `qry_type` the kind of list, `mark_en` the name. */
        internal fun parseCategories(o: JSONObject): List<Category> {
            val data = o.optJSONObject("data")?.optJSONArray("config_tags") ?: return emptyList()
            return (0 until data.length()).mapNotNull { data.optJSONObject(it) }.mapNotNull { c ->
                val tag = c.optString("id").ifEmpty { return@mapNotNull null }
                Category(tag, c.optString("qry_type"), c.optString("mark_en").ifEmpty { c.optString("mark") }.ifEmpty { tag })
            }
        }

        /** `query_pgm_log`'s answer: key to the picture's address, for those whose address is a file we can fetch. */
        internal fun parseProgramLog(o: JSONObject): Map<String, String> {
            val data = o.optJSONArray("data") ?: return emptyMap()
            return (0 until data.length()).mapNotNull { data.optJSONObject(it) }.mapNotNull { m ->
                val key = m.optString("key").lowercase().ifEmpty { return@mapNotNull null }
                val url = fix(m.optString("url")) ?: return@mapNotNull null
                key to url
            }.toMap()
        }

        /** LOY SPACE swaps this host for its CDN in every answer; so do we. Plain http and paths are made whole and secure. */
        private fun fix(u: String) = when {
            u.isBlank() -> ""
            u.startsWith("/") -> PUBLIC.trimEnd('/') + u
            u.startsWith("http://") -> "https://" + u.removePrefix("http://")
            else -> u
        }.replace("https://lmq6store.popled.cn", "https://store-cdn.popled.cn").takeIf { it.startsWith("https://") }

        internal fun parseMaterials(o: JSONObject): List<Found> {
            val data = o.optJSONArray("data") ?: return emptyList()
            return (0 until data.length()).mapNotNull { data.optJSONObject(it) }.mapNotNull { m ->
                // The picture itself is `url`, also LOY SPACE's preview.
                val file = fix(m.optString("url")) ?: return@mapNotNull null
                Found(m.optString("id"), m.optString("name_en").ifEmpty { m.optString("m_name") }.ifEmpty { m.optString("name") }, file, file)
            }
        }
    }
}
