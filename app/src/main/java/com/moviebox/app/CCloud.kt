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
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    // کش جلسه: آیدی/نتیجه جستجو و فصل‌ها تا قسمت بعدی دوباره جستجو نشود.
    // شکست‌ها هم کوتاه کش می‌شوند تا عنوان پیدا‌نشده در هر قسمت دوباره
    // سه سرور را با تایم‌اوت کامل امتحان نکند.
    private val searchCache = java.util.concurrent.ConcurrentHashMap<String, JSONObject>()
    private val seasonsCache = java.util.concurrent.ConcurrentHashMap<Int, JSONArray>()
    private val searchFailAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val seasonsFailAt = java.util.concurrent.ConcurrentHashMap<Int, Long>()
    private const val FAIL_CACHE_MS = 120_000L

    /**
     * درخواست با failover و مهلت کلی: سرور اصلی، بعد دو پشتیبان؛ ولی مجموع
     * هر سه از ۱۸ ثانیه بیشتر نمی‌شود تا منبع کند کاربر را نگه ندارد.
     */
    private fun get(path: String): String? {
        val deadline = System.currentTimeMillis() + 18_000L
        for (host in hosts) {
            val remaining = deadline - System.currentTimeMillis()
            if (remaining <= 0) break
            try {
                val req = Request.Builder().url(host + path)
                    .header("User-Agent", "okhttp/4.9.0").build()
                val client = http.newBuilder()
                    .callTimeout(remaining, TimeUnit.MILLISECONDS).build()
                client.newCall(req).execute().use { r ->
                    if (r.isSuccessful) {
                        val body = r.body?.string()
                        if (!body.isNullOrBlank()) return body
                    }
                }
            } catch (e: Exception) { /* سرور بعدی */ }
        }
        return null
    }

    private fun asciiDigits(t: String): String = t.map { c -> when {
        c in '۰'..'۹' -> '0' + (c - '۰')
        c in '٠'..'٩' -> '0' + (c - '٠')
        else -> c
    } }.joinToString("")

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
        val cacheKey = "${movie.id}|${movie.isTv}|${movie.year}|${movie.title}|${movie.originalTitle}"
        searchCache[cacheKey]?.let { return it }
        if (System.currentTimeMillis() - (searchFailAt[cacheKey] ?: 0L) < FAIL_CACHE_MS)
            return null
        val queries = listOf(movie.title, movie.originalTitle).map { it.trim() }
            .filter { it.isNotBlank() }.distinct()
        if (queries.isEmpty()) return null
        val wantedType = if (movie.isTv) "serie" else "movie"
        val wantedTitles = queries.map { normTitle(it) }.filter { it.isNotBlank() }.distinct()
        if (wantedTitles.isEmpty()) return null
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
                if (title.isNotBlank()) for (wanted in wantedTitles) {
                    score = maxOf(score, when {
                        title == wanted -> 4
                        title.startsWith(wanted) || wanted.startsWith(title) -> 2
                        title.contains(wanted) || wanted.contains(title) -> 1
                        else -> 0
                    })
                }
                if (score == 0) {
                    // نتیجهٔ بی‌ربطِ جستجوی عنوان اصلی نباید از تطابق واقعی
                    // عنوان جلو بزند؛ فقط آخرین شانس با کمترین امتیاز است.
                    val desc = normTitle(item.optString("description"))
                    if (wantedTitles.any { desc.contains(it) }) score = 2
                    else if (query == movie.originalTitle.trim()) score = 1
                    else continue
                }
                val year = item.optInt("year").takeIf { it > 0 }
                    ?: Regex("(?:19|20)\\d{2}")
                        .find(asciiDigits(item.optString("year")))?.value?.toIntOrNull() ?: 0
                if (movie.year > 0 && year > 0) {
                    val diff = kotlin.math.abs(year - movie.year)
                    if (diff == 0) score += 3 else if (diff > 3) continue
                }
                if (score > bestScore) { bestScore = score; best = item }
            }
        }
        if (best != null) {
            if (searchCache.size > 200) searchCache.clear()
            searchCache[cacheKey] = best
            searchFailAt.remove(cacheKey)
        } else searchFailAt[cacheKey] = System.currentTimeMillis()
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
        val seenUrls = mutableSetOf<String>()
        for (i in 0 until arr.length()) {
            val src = arr.optJSONObject(i) ?: continue
            val url = src.optString("url").trim()
            if (!url.startsWith("http://") && !url.startsWith("https://")) continue
            if (!seenUrls.add(url)) continue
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
        "یازدهم" to 11, "دوازدهم" to 12, "سیزدهم" to 13, "چهاردهم" to 14,
        "پانزدهم" to 15, "شانزدهم" to 16, "هفدهم" to 17, "هجدهم" to 18,
        "نوزدهم" to 19, "بیستم" to 20, "بیست و یکم" to 21, "بیست و دوم" to 22,
        "بیست و سوم" to 23, "بیست و چهارم" to 24, "بیست و پنجم" to 25,
        "بیست و ششم" to 26, "بیست و هفتم" to 27, "بیست و هشتم" to 28,
        "بیست و نهم" to 29, "سی‌ام" to 30, "سی ام" to 30,
    )

    /** شماره فصل از عنوان فارسی («فصل اول/یازدهم/۲») یا Season/S02. */
    private fun seasonNumber(title: String): Int {
        val t = asciiDigits(title)
        for ((word, n) in persianOrdinals.entries.sortedByDescending { it.key.length })
            if (t.contains("فصل $word")) return n
        Regex("فصل\\s*(\\d+)").find(t)?.groupValues?.get(1)?.toIntOrNull()
            ?.let { return it }
        Regex("(?i)\\bseason\\s*(\\d+)").find(t)?.groupValues?.get(1)?.toIntOrNull()
            ?.let { return it }
        return Regex("(?i)(?:^|[^a-z])s(\\d{1,2})(?:[^0-9]|$)")
            .find(t)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }

    /** شماره قسمت از عنوان («۵»، «قسمت ۵»، «E05»)؛ وگرنه جای آن در فهرست. */
    private fun episodeNumber(title: String, fallback: Int): Int {
        val t = asciiDigits(title).trim()
        t.toIntOrNull()?.let { return it }
        Regex("قسمت\\s*(\\d+)").find(t)?.groupValues?.get(1)?.toIntOrNull()
            ?.let { return it }
        for ((word, n) in persianOrdinals.entries.sortedByDescending { it.key.length })
            if (t.contains("قسمت $word")) return n
        Regex("(?i)episode\\s*(\\d+)").find(t)?.groupValues?.get(1)?.toIntOrNull()
            ?.let { return it }
        Regex("(?i)(?:^|[^a-z])e(\\d{1,3})(?:[^0-9]|$)")
            .find(t)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }
        return fallback
    }

    private fun fetchSeasons(id: Int): JSONArray? {
        seasonsCache[id]?.let { return it }
        if (System.currentTimeMillis() - (seasonsFailAt[id] ?: 0L) < FAIL_CACHE_MS)
            return null
        val body = get("/api/season/by/serie/$id/$KEY/")
        val parsed = body?.let { runCatching { JSONArray(it) }.getOrNull() }
        if (parsed == null) {
            seasonsFailAt[id] = System.currentTimeMillis()
            return null
        }
        if (seasonsCache.size > 100) seasonsCache.clear()
        seasonsCache[id] = parsed
        seasonsFailAt.remove(id)
        return parsed
    }

    fun episodeSources(show: Movie, season: Int, episode: Int): List<Source> = runCatching {
        val hit = search(show) ?: return emptyList()
        val id = hit.optInt("id")
        if (id <= 0) return emptyList()
        val seasons = fetchSeasons(id) ?: return emptyList()
        val out = mutableListOf<Source>()
        // هر کیفیت/دوبله یک «فصل» جداست؛ قسمت را از همهٔ نسخه‌های همان فصل جمع می‌کنیم
        for (i in 0 until seasons.length()) {
            val seasonObj = seasons.optJSONObject(i) ?: continue
            if (seasonNumber(seasonObj.optString("title")) != season) continue
            val episodes = seasonObj.optJSONArray("episodes") ?: continue
            for (j in 0 until episodes.length()) {
                val ep = episodes.optJSONObject(j) ?: continue
                val epNum = episodeNumber(ep.optString("title"), j + 1)
                if (epNum != episode) continue
                out += toSources(ep.optJSONArray("sources"),
                    "${show.title} S%02dE%02d".format(season, episode),
                    seasonObj.optString("title"))
            }
        }
        out
    }.getOrDefault(emptyList())

    // ---------- حالت بدون فیلترشکن: کاتالوگ و جستجو از همین منبع ----------
    // وقتی TMDB باز نمی‌شود، خانه و جستجو از کاتالوگ همین منبع می‌آیند؛
    // پوسترها هم از همین منبع‌اند و لینک‌ها از قبل روی هر عنوان هستند.

    private fun parseRuntime(raw: String): Int {
        val t = asciiDigits(raw).trim()
        if (t.isBlank()) return 0
        val hours = Regex("(\\d+)\\s*ساعت").find(t)?.groupValues?.get(1)?.toIntOrNull()
        val mins = Regex("(\\d+)\\s*دقیقه").find(t)?.groupValues?.get(1)?.toIntOrNull()
        if (hours != null || mins != null) return (hours ?: 0) * 60 + (mins ?: 0)
        val colon = t.split(":").map { it.trim().toIntOrNull() }
        if (colon.size == 2 && colon.all { it != null } && colon[0]!! <= 12)
            return colon[0]!! * 60 + colon[1]!!
        // «105» یا «105 دقیقه»؛ چسباندن همهٔ رقم‌ها («1:45» -> 145) غلط بود.
        return t.filter { it.isDigit() }.toIntOrNull()?.takeIf { it in 1..600 } ?: 0
    }

    private fun parseItem(item: JSONObject, isTvHint: Boolean? = null): Movie? {
        val id = item.optInt("id")
        val title = item.optString("title").trim()
        if (id <= 0 || title.isBlank()) return null
        // آیتم‌های تبلیغی/به‌روزرسانی خود منبع در کاتالوگ نیایند
        if (title.contains("به روزرسانی") || title.contains("به‌روزرسانی") ||
            title.contains("بروزرسانی")) return null
        val isTv = when (item.optString("type").trim().lowercase()) {
            "serie", "series", "tv" -> true
            "movie", "film" -> false
            else -> isTvHint ?: false
        }
        val genres = mutableListOf<String>()
        item.optJSONArray("genres")?.let { a ->
            for (i in 0 until a.length()) {
                val g = a.optJSONObject(i)?.optString("title")
                    ?: a.optString(i)
                g.trim().takeIf { it.isNotBlank() }?.let { genres += it }
            }
        }
        val rating = item.optDouble("imdb").takeIf { it.isFinite() && it > 0 }
            ?: item.optDouble("rating").takeIf { it.isFinite() && it > 0 } ?: 0.0
        val year = item.optInt("year").takeIf { it > 0 }
            ?: Regex("(?:19|20)\\d{2}")
                .find(asciiDigits(item.optString("year")))?.value?.toIntOrNull() ?: 0
        fun imageUrl(raw: String): String {
            val u = raw.trim()
            return if (u.startsWith("//")) "https:$u" else u
        }
        val poster = imageUrl(item.optString("image"))
        return Movie(
            id = "cc$id", title = title, year = year,
            rating = rating,
            poster = poster,
            backdrop = imageUrl(item.optString("cover")).ifBlank { poster },
            overview = item.optString("description"), genres = genres,
            imdb = "", runtime = parseRuntime(item.optString("duration")),
            torrents = if (isTv) emptyList() else toSources(item.optJSONArray("sources"), title),
            isTv = isTv, originalTitle = title,
        )
    }

    private fun catalogList(path: String, isTvHint: Boolean): List<Movie> {
        val body = get(path) ?: return emptyList()
        val arr = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
        val seen = mutableSetOf<String>()
        return (0 until arr.length())
            .mapNotNull { i -> arr.optJSONObject(i)?.let { parseItem(it, isTvHint) } }
            .filter { seen.add(it.id + it.isTv) }
    }

    /** ردیف‌های خانه در حالت بدون فیلترشکن، موازی از کاتالوگ منبع دوم. */
    fun catalogHome(): List<Pair<String, List<Movie>>> {
        val specs = listOf(
            Triple("جدیدترین فیلم‌ها", "/api/movie/by/filtres/0/created/0/$KEY", false),
            Triple("جدیدترین سریال‌ها", "/api/serie/by/filtres/0/created/0/$KEY", true),
            Triple("محبوب‌ترین فیلم‌ها", "/api/movie/by/filtres/0/imdb/0/$KEY", false),
            Triple("محبوب‌ترین سریال‌ها", "/api/serie/by/filtres/0/imdb/0/$KEY", true),
            Triple("تازه‌ترین فیلم‌ها", "/api/movie/by/filtres/0/year/0/$KEY", false),
            Triple("تازه‌ترین سریال‌ها", "/api/serie/by/filtres/0/year/0/$KEY", true),
        )
        val pool = java.util.concurrent.Executors.newFixedThreadPool(specs.size)
        return try {
            specs.map { (title, path, isTv) -> pool.submit<Pair<String, List<Movie>>> {
                title to catalogList(path, isTv)
            } }.mapNotNull { runCatching { it.get() }.getOrNull() }
                .filter { it.second.isNotEmpty() }
        } finally { pool.shutdown() }
    }

    /** جستجو در حالت بدون فیلترشکن از کاتالوگ منبع دوم. */
    fun catalogSearch(query: String): List<Movie> {
        if (query.isBlank()) return emptyList()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20")
        val body = get("/api/search/$encoded/$KEY/") ?: return emptyList()
        val posters = runCatching { JSONObject(body).optJSONArray("posters") }.getOrNull()
            ?: return emptyList()
        val seen = mutableSetOf<String>()
        return (0 until posters.length())
            .mapNotNull { posters.optJSONObject(it)?.let(::parseItem) }
            .filter { seen.add(it.id + it.isTv) }
    }

    private fun seasonsOf(show: Movie): JSONArray? {
        val id = show.id.removePrefix("cc").toIntOrNull()
            ?: search(show)?.optInt("id")?.takeIf { it > 0 } ?: return null
        return fetchSeasons(id)
    }

    /** فصل‌های سریال در حالت بدون فیلترشکن. */
    fun seriesSeasons(show: Movie): List<Int> = runCatching {
        val seasons = seasonsOf(show) ?: return emptyList()
        (0 until seasons.length()).mapNotNull {
            seasons.optJSONObject(it)?.optString("title")?.let(::seasonNumber)
                ?.takeIf { n -> n > 0 }
        }.distinct().sorted()
    }.getOrDefault(emptyList())

    /** قسمت‌های یک فصل در حالت بدون فیلترشکن. */
    fun seriesEpisodes(show: Movie, season: Int): List<Episode> = runCatching {
        val seasons = seasonsOf(show) ?: return emptyList()
        val numbers = sortedSetOf<Int>()
        for (i in 0 until seasons.length()) {
            val seasonObj = seasons.optJSONObject(i) ?: continue
            if (seasonNumber(seasonObj.optString("title")) != season) continue
            val episodes = seasonObj.optJSONArray("episodes") ?: continue
            for (j in 0 until episodes.length()) {
                val ep = episodes.optJSONObject(j) ?: continue
                numbers += episodeNumber(ep.optString("title"), j + 1)
            }
        }
        numbers.map { Episode(season, it, "", "", show.backdrop, 0.0) }
    }.getOrDefault(emptyList())

    /**
     * عناوین مرتبط در حالت بدون فیلترشکن، از کاتالوگ همین منبع:
     * اول قسمت‌های دیگر همان مجموعه (جستجوی هم‌نام پایه، مرتب سال)،
     * بعد هم‌ژانرها با اولویت هم‌کشور بودن؛ پوستر و لینک‌ها از همین منبع‌اند.
     */
    fun relatedTitles(movie: Movie): List<Movie> = runCatching {
        val out = LinkedHashMap<String, Movie>()
        fun baseOf(t: String) = t.trim()
            .replace(Regex("[\\s:\\-–—]*[0-9\\u06F0-\\u06F9\\u0660-\\u0669]+$"), "").trim()
        val bases = listOf(movie.title, movie.originalTitle).map(::baseOf)
            .filter { it.length >= 3 }.distinct()
        val baseNorms = bases.map(::normTitle).filter { it.isNotBlank() }.distinct()
        val selfNorms = listOf(movie.title, movie.originalTitle).map(::normTitle)
            .filter { it.isNotBlank() }.distinct()
        fun isSelf(m: Movie): Boolean {
            if (m.id == movie.id) return true
            val names = listOf(m.title, m.originalTitle).map(::normTitle)
            return names.any { it in selfNorms } &&
                (movie.year <= 0 || m.year <= 0 || m.year == movie.year)
        }
        // ۱) قسمت‌های دیگر همان مجموعه
        val found = LinkedHashMap<String, Movie>()
        if (bases.isNotEmpty()) {
            val pool = java.util.concurrent.Executors
                .newFixedThreadPool(bases.size.coerceAtLeast(1))
            try {
                bases.map { base -> pool.submit<List<Movie>> { catalogSearch(base) } }
                    .flatMap { runCatching { it.get() }.getOrDefault(emptyList()) }
                    .forEach { found.putIfAbsent(it.id, it) }
            } finally { pool.shutdown() }
        }
        found.values
            .filter { it.isTv == movie.isTv && it.poster.isNotBlank() && !isSelf(it) }
            .filter { candidate ->
                val names = listOf(candidate.title, candidate.originalTitle)
                    .map(::normTitle).filter { it.isNotBlank() }
                names.any { name -> baseNorms.any { b -> name == b || name.startsWith("$b ") } }
            }
            .sortedBy { it.year }
            .forEach { out.putIfAbsent(it.id, it) }
        // ۲) هم‌ژانر/هم‌کشور از کاتالوگ: ژانر و کشور خود عنوان از نتیجه جستجوی منبع
        if (out.size < 12) {
            val selfRaw = search(movie)
            val pseudo = setOf(16, 18, 22, 25)
            val genreIds = mutableListOf<Int>()
            selfRaw?.optJSONArray("genres")?.let { a ->
                for (i in 0 until a.length()) {
                    val g = a.optJSONObject(i) ?: continue
                    val gid = g.optInt("id")
                    if (gid > 0 && gid !in pseudo) genreIds += gid
                }
            }
            val countryIds = mutableSetOf<Int>()
            selfRaw?.optJSONArray("country")?.let { a ->
                for (i in 0 until a.length()) a.optJSONObject(i)?.optInt("id")
                    ?.takeIf { it > 0 }?.let { countryIds += it }
            }
            val type = if (movie.isTv) "serie" else "movie"
            val paths = genreIds.take(2).map { "/api/$type/by/filtres/$it/imdb/0/$KEY" } +
                listOf("/api/$type/by/filtres/0/imdb/0/$KEY")
            for (path in paths.distinct()) {
                if (out.size >= 12) break
                val body = get(path) ?: continue
                val arr = runCatching { JSONArray(body) }.getOrNull() ?: continue
                val candidates = mutableListOf<Pair<Int, Movie>>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val m = parseItem(item) ?: continue
                    if (m.isTv != movie.isTv || m.poster.isBlank() || isSelf(m)) continue
                    var score = 0
                    item.optJSONArray("genres")?.let { a ->
                        for (j in 0 until a.length()) {
                            val gid = a.optJSONObject(j)?.optInt("id") ?: 0
                            if (gid in genreIds) score += 2
                        }
                    }
                    item.optJSONArray("country")?.let { a ->
                        for (j in 0 until a.length()) {
                            val cid = a.optJSONObject(j)?.optInt("id") ?: 0
                            if (cid in countryIds) score += 3
                        }
                    }
                    if (movie.genres.isNotEmpty() && m.genres.any { it in movie.genres }) score += 2
                    candidates += score to m
                }
                val ranked = candidates.filter { it.first > 0 }
                    .sortedWith(compareByDescending<Pair<Int, Movie>> { it.first }
                        .thenByDescending { it.second.rating })
                for ((_, candidate) in ranked) {
                    if (out.size >= 12) break
                    out.putIfAbsent(candidate.id, candidate)
                }
            }
        }
        out.values.take(12)
    }.getOrDefault(emptyList())
}
