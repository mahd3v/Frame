package com.moviebox.app

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * منبع مستقیم ایرانی (بر پایهٔ پروژهٔ آزاد CCloud با لایسنس MIT):
 * سه سرور دارد و مثل خودش اگر یکی جواب نداد، به‌ترتیب روی بعدی سوییچ می‌شود
 * تا شانس پیدا شدن لینک دوبله/زیرنویس فارسی بیشتر شود. برای کاربر نامرئی است؛
 * خروجی‌اش فقط Sourceهای «بخش ایران» است و در هر خطا بی‌سروصدا خالی برمی‌گردد.
 */
object CCloud {
    private val hosts = listOf(
        "https://server-hi-speed-iran.info",
        "https://hostinnegar.com",
        "https://windowsdiba.info",
    )
    private const val KEY = "4F5A9C3D9A86FA54EACEDDD635185"
    private val http = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .build()

    // کش جلسه: آیدی/نتیجه جستجو و فصل‌ها تا قسمت بعدی دوباره جستجو نشود
    private val searchCache = java.util.concurrent.ConcurrentHashMap<String, JSONObject>()
    private val seasonsCache = java.util.concurrent.ConcurrentHashMap<Int, JSONArray>()

    /** درخواست با failover: سرور اصلی، بعد دو پشتیبان (جایگزینی هاست مثل CCloud). */
    private fun get(path: String): String? {
        for (host in hosts) {
            try {
                val req = Request.Builder().url(host + path)
                    .header("User-Agent", "Frame/5.2 Android").build()
                http.newCall(req).execute().use { r ->
                    if (r.isSuccessful) {
                        val body = r.body?.string()
                        if (!body.isNullOrBlank()) return body
                    }
                }
            } catch (e: Exception) { /* سرور بعدی */ }
        }
        return null
    }

    private fun normTitle(t: String): String {
        // همه لهجه‌ها و حروف خاص زبان‌ها (ترکی، سوئدی، آلمانی، فرانسوی و...) به لاتین ساده
        // برگردند تا املای اسم فیلم در هر زبانی با منبع یکی شود و تطابق رد نشود.
        var folded = java.text.Normalizer.normalize(t.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        folded = folded
            .replace("ı", "i").replace("ß", "ss").replace("æ", "ae").replace("œ", "oe")
            .replace("ø", "o").replace("å", "a").replace("ð", "d").replace("þ", "th")
            .replace("ł", "l").replace("đ", "d").replace("ŋ", "n")
        return folded.replace(Regex("[^a-z0-9\u0600-\u06FF]+"), " ").trim()
    }
    /** جستجو با هر دو عنوان به‌صورت موازی؛ نتیجه کش می‌شود. */
    private fun search(movie: Movie): JSONObject? {
        val cacheKey = "${movie.id}|${movie.isTv}|${movie.title}|${movie.originalTitle}"
        searchCache[cacheKey]?.let { return it }
        val queries = listOf(movie.title, movie.originalTitle).map { it.trim() }
            .filter { it.isNotBlank() }.distinct()
        if (queries.isEmpty()) return null
        val wantedType = if (movie.isTv) "serie" else "movie"
        val wantedTitles = queries.map { normTitle(it) }
        val pool = java.util.concurrent.Executors.newFixedThreadPool(queries.size)
        val bodies = try {
            queries.map { query -> pool.submit<String?> {
                val encoded = URLEncoder.encode(query, "UTF-8").replace("+", "%20")
                get("/api/search/$encoded/$KEY/")
            } }.map { runCatching { it.get() }.getOrNull() }
        } finally { pool.shutdown() }
        var best: JSONObject? = null
        var bestScore = -1
        for ((qi, body) in bodies.withIndex()) {
            if (body == null) continue
            val query = queries[qi]
            val posters = runCatching { JSONObject(body).optJSONArray("posters") }.getOrNull() ?: continue
            for (i in 0 until posters.length()) {
                val item = posters.optJSONObject(i) ?: continue
                if (item.optString("type") != wantedType) continue
                val title = normTitle(item.optString("title"))
                var score = 0
                for (wanted in wantedTitles) {
                    score = maxOf(score, when {
                        title == wanted -> 4
                        title.startsWith(wanted) || wanted.startsWith(title) -> 2
                        title.contains(wanted) || wanted.contains(title) -> 1
                        else -> 0
                    })
                }
                if (score == 0) {
                    val desc = normTitle(item.optString("description"))
                    if (wantedTitles.any { it.isNotBlank() && desc.contains(it) }) score = 3
                    else if (query == movie.originalTitle.trim()) score = 3
                    else continue
                }
                val year = item.optInt("year")
                if (movie.year > 0 && year > 0) {
                    val diff = kotlin.math.abs(year - movie.year)
                    if (diff == 0) score += 3 else if (diff > 3) continue
                }
                if (score > bestScore) { bestScore = score; best = item }
            }
        }
        if (best != null) searchCache[cacheKey] = best
        return best
    }

    /**
     * برچسب محمد برای بخش ایران: زیرنویس این منبع چسبیده روی ویدیوست، پس
     * «720p • زیرنویس چسبیده»؛ دوبله «1080p • دوبله»؛ هیچ‌کدام فقط «720p».
     */
    private fun qualityLabel(raw: String, fallback: String = ""): String {
        val text = "$raw $fallback"
        val res = Regex("(2160|1440|1080|720|576|480|360)").find(text)?.value
        val lang = when {
            text.contains("دوبله") -> " • دوبله"
            text.contains("زیرنویس") || text.contains("زیر نویس") -> " • زیرنویس چسبیده"
            else -> ""
        }
        val size = Regex("(?i)([0-9]+(?:\\.[0-9]+)?\\s*(?:GB|MB))").find(raw)?.value ?: ""
        return (if (res != null) res + "p" else "مستقیم") + lang +
            if (size.isNotBlank() && !size.startsWith("00")) " • $size" else ""
    }

    private fun toSources(arr: JSONArray?, name: String, fallbackQuality: String = ""): List<Source> {
        if (arr == null) return emptyList()
        val out = mutableListOf<Source>()
        for (i in 0 until arr.length()) {
            val src = arr.optJSONObject(i) ?: continue
            val url = src.optString("url").trim()
            if (url.isBlank() || !url.startsWith("http")) continue
            out += Source(
                name = name, quality = qualityLabel(src.optString("quality"), fallbackQuality),
                size = "", seeds = 0, peers = 0, magnet = "",
                provider = "منبع ۲", url = url,
            )
        }
        return out
    }

    fun movieSources(movie: Movie): List<Source> = runCatching {
        val hit = search(movie) ?: return emptyList()
        toSources(hit.optJSONArray("sources"), movie.title)
    }.getOrDefault(emptyList())

    private val persianOrdinals = mapOf(
        "اول" to 1, "دوم" to 2, "سوم" to 3, "چهارم" to 4, "پنجم" to 5,
        "ششم" to 6, "هفتم" to 7, "هشتم" to 8, "نهم" to 9, "دهم" to 10,
    )

    /** شماره فصل از عنوان فارسی («فصل اول 720 زیرنویس») یا عدد داخل عنوان. */
    private fun seasonNumber(title: String): Int {
        for ((word, n) in persianOrdinals) if (title.contains("فصل $word")) return n
        return Regex("فصل\\s*(\\d+)").find(title)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }

    fun episodeSources(show: Movie, season: Int, episode: Int): List<Source> = runCatching {
        val hit = search(show) ?: return emptyList()
        val id = hit.optInt("id")
        if (id <= 0) return emptyList()
        val seasons = seasonsCache[id] ?: run {
            val body = get("/api/season/by/serie/$id/$KEY/") ?: return emptyList()
            val parsed = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
            seasonsCache[id] = parsed; parsed
        }
        val out = mutableListOf<Source>()
        // هر کیفیت/دوبله یک «فصل» جداست؛ قسمت را از همهٔ نسخه‌های همان فصل جمع می‌کنیم
        for (i in 0 until seasons.length()) {
            val seasonObj = seasons.optJSONObject(i) ?: continue
            if (seasonNumber(seasonObj.optString("title")) != season) continue
            val episodes = seasonObj.optJSONArray("episodes") ?: continue
            for (j in 0 until episodes.length()) {
                val ep = episodes.optJSONObject(j) ?: continue
                val epNum = ep.optString("title").trim().toIntOrNull() ?: (j + 1)
                if (epNum != episode) continue
                out += toSources(ep.optJSONArray("sources"),
                    "${show.title} S%02dE%02d".format(season, episode),
                    seasonObj.optString("title"))
            }
        }
        out
    }.getOrDefault(emptyList())
}
