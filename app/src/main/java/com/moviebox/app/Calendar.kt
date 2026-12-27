package com.moviebox.app

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

private val FeatureCard = Color(0xFF17171B)
private val FeatureBorder = Color(0xFF2C2C33)
private val FeatureMuted = Color(0xFFB8B8BE)

private val featureHttp = OkHttpClient.Builder()
    .connectTimeout(12, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .callTimeout(30, TimeUnit.SECONDS)
    .build()

private fun featureGet(url: String, accept: String = "application/json"): String? = try {
    val req = Request.Builder().url(url)
        .header("User-Agent", "Frame Android")
        .header("Accept", accept)
        .header("Cache-Control", "no-cache")
        .build()
    featureHttp.newCall(req).execute().use { r ->
        if (r.isSuccessful) r.body?.string()?.takeIf { it.isNotBlank() } else null
    }
} catch (e: Exception) {
    null
}

private fun faNum(n: Int): String = faDigits(n)

private fun faTime(ms: Long): String {
    val t = Instant.ofEpochMilli(ms).atZone(ZoneId.of("Asia/Tehran")).toLocalTime()
    return "%02d:%02d".format(t.hour, t.minute)
        .map { c -> if (c.isDigit()) '۰' + (c - '0') else c }.joinToString("")
}

private val jalaliMonths = listOf(
    "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
    "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند")

/** تبدیل تاریخ میلادی به شمسی برای نوار هفته تقویم. */
fun gregorianToJalali(date: LocalDate): Triple<Int, Int, Int> {
    var gy = date.year
    val gm = date.monthValue
    val gd = date.dayOfMonth
    val gdm = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
    var jy: Int
    if (gy > 1600) {
        jy = 979
        gy -= 1600
    } else {
        jy = 0
        gy -= 621
    }
    val gy2 = if (gm > 2) gy + 1 else gy
    var days = 365 * gy + (gy2 + 3) / 4 - (gy2 + 99) / 100 +
        (gy2 + 399) / 400 - 80 + gd + gdm[gm - 1]
    jy += 33 * (days / 12053)
    days %= 12053
    jy += 4 * (days / 1461)
    days %= 1461
    if (days > 365) {
        jy += (days - 1) / 365
        days = (days - 1) % 365
    }
    val jm = if (days < 186) 1 + days / 31 else 7 + (days - 186) / 30
    val jd = 1 + if (days < 186) days % 31 else (days - 186) % 30
    return Triple(jy, jm, jd)
}

private fun jalaliLabel(date: LocalDate, withYear: Boolean = false): String {
    val (jy, jm, jd) = gregorianToJalali(date)
    return "${faNum(jd)} ${jalaliMonths[jm - 1]}" +
        if (withYear) " ${faNum(jy)}" else ""
}

@Composable
private fun FeatureHeader(title: String, subtitle: String,
                          actionLabel: String? = null,
                          onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 30.sp)
            Text(subtitle, color = FeatureMuted, fontFamily = Vazir,
                fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("FRAME", color = Red, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 20.sp)
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(Color(0xFF26262C))
                        .border(1.dp, FeatureBorder, RoundedCornerShape(50))
                        .clickable { onAction() }
                        .padding(horizontal = 13.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.BarChart, null, tint = Color(0xFFFFC46B),
                        modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(actionLabel, color = Color.White, fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun FeatureStateBox(text: String, retryLabel: String? = null,
                            onRetry: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(FeatureCard).border(1.dp, FeatureBorder, RoundedCornerShape(18.dp))
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, color = FeatureMuted, fontFamily = Vazir, fontSize = 15.sp,
            textAlign = TextAlign.Center, lineHeight = 25.sp)
        if (retryLabel != null && onRetry != null) {
            Spacer(Modifier.height(14.dp))
            Button(onClick = onRetry,
                colors = ButtonDefaults.buttonColors(containerColor = Red),
                shape = RoundedCornerShape(50)) {
                Text(retryLabel, color = Color.White, fontFamily = Vazir,
                    fontWeight = FontWeight.Bold)
            }
        }
    }
}

// ---------------- تقویم پخش ----------------

enum class CalendarCategory(val label: String) {
    ALL("همه"), HOLLYWOOD("هالیوودی"), TURKISH("ترکی"),
    KOREAN("کره‌ای"), ANIME("انیمه"), OTHER("سایر")
}

data class CalendarEntry(
    val key: String,
    val originalTitle: String,
    val season: Int,
    val episode: Int,
    val episodeName: String,
    val airMs: Long,
    val hasExactTime: Boolean,
    val runtimeMin: Int,
    val category: CalendarCategory,
    val genreFa: String,
    val poster: String,
    val posterFallback: String = "",
    val imdb: String,
    val year: Int,
    val weight: Int,
    val inList: Boolean,
    val hasRule: Boolean = false,
    val movie: Movie? = null,
    val seasonEpisodes: Map<Int, List<Int>> = emptyMap(),
) {
    val groupedSeasonEpisodes: Map<Int, List<Int>>
        get() = if (seasonEpisodes.isEmpty()) {
            mapOf(season to listOf(episode))
        } else {
            seasonEpisodes.mapValues { (_, episodes) ->
                episodes.distinct().sorted()
            }.toSortedMap()
        }

    val isLive: Boolean
        get() {
            if (!hasExactTime || runtimeMin <= 0) return false
            val now = System.currentTimeMillis()
            return now in airMs until airMs + runtimeMin * 60_000L
        }
}

private fun calendarEpisodeNumbersLabel(episodes: List<Int>): String {
    val sorted = episodes.distinct().sorted()
    if (sorted.isEmpty()) return ""
    val segments = mutableListOf<String>()
    var start = sorted.first()
    var previous = sorted.first()
    fun addSegment() {
        segments += when {
            start == previous -> faNum(start)
            previous == start + 1 -> "${faNum(start)} و ${faNum(previous)}"
            else -> "${faNum(start)} تا ${faNum(previous)}"
        }
    }
    for (episode in sorted.drop(1)) {
        if (episode == previous + 1) {
            previous = episode
        } else {
            addSegment()
            start = episode
            previous = episode
        }
    }
    addSegment()
    return when (segments.size) {
        1 -> segments.first()
        2 -> "${segments[0]} و ${segments[1]}"
        else -> segments.dropLast(1).joinToString("، ") +
            " و " + segments.last()
    }
}

fun calendarEpisodeLabel(entry: CalendarEntry): String =
    entry.groupedSeasonEpisodes.entries.joinToString(" • ") { (season, episodes) ->
        val episodeWord = if (episodes.size == 1) "قسمت" else "قسمت‌های"
        "فصل ${faNum(season)} • $episodeWord " +
            calendarEpisodeNumbersLabel(episodes)
    }

/**
 * TVmaze برای انتشار هم‌زمان چند قسمت، هر قسمت را یک ردیف جدا می‌دهد.
 * همه قسمت‌های یک سریال در یک ساعت (یا بدون ساعت دقیق در همان روز) باید
 * یک کارت باشند؛ ساعت متفاوت عمداً کارت جدا می‌ماند.
 */
fun groupCalendarEntries(entries: List<CalendarEntry>): List<CalendarEntry> {
    fun identity(entry: CalendarEntry): String =
        if (entry.imdb.isNotBlank()) {
            "imdb:${entry.imdb.lowercase()}"
        } else {
            "title:${Titles.norm(entry.originalTitle)}:${entry.year}"
        }
    fun categoryPriority(category: CalendarCategory): Int = when (category) {
        CalendarCategory.ANIME -> 0
        CalendarCategory.TURKISH -> 1
        CalendarCategory.KOREAN -> 2
        CalendarCategory.HOLLYWOOD -> 3
        CalendarCategory.OTHER -> 4
        CalendarCategory.ALL -> 5
    }

    return entries.groupBy { entry ->
        identity(entry) to if (entry.hasExactTime) entry.airMs else 0L
    }.values.map { group ->
        val sorted = group.sortedWith(
            compareBy<CalendarEntry> { it.season }.thenBy { it.episode })
        val first = sorted.first()
        val bestMetadata = sorted.sortedWith(
            compareByDescending<CalendarEntry> { it.poster.isNotBlank() }
                .thenByDescending { it.weight }).first()
        val seasonEpisodes = sorted.flatMap { entry ->
            entry.groupedSeasonEpisodes.entries.flatMap { (season, episodes) ->
                episodes.map { episode -> season to episode }
            }
        }.groupBy({ it.first }, { it.second })
            .mapValues { (_, episodes) -> episodes.distinct().sorted() }
            .toSortedMap()
        val signature = seasonEpisodes.entries.joinToString("-") { (season, episodes) ->
            "s${season}e" + episodes.joinToString(".")
        }
        bestMetadata.copy(
            key = identity(first) + ":" +
                (if (first.hasExactTime) first.airMs else 0L) + ":" + signature,
            originalTitle = first.originalTitle,
            season = first.season,
            episode = first.episode,
            episodeName = first.episodeName,
            airMs = if (first.hasExactTime) first.airMs else 0L,
            hasExactTime = first.hasExactTime,
            runtimeMin = sorted.maxOf { it.runtimeMin },
            category = sorted.minBy { categoryPriority(it.category) }.category,
            genreFa = sorted.firstOrNull { it.genreFa.isNotBlank() }?.genreFa.orEmpty(),
            poster = sorted.firstOrNull { it.poster.isNotBlank() }?.poster.orEmpty(),
            posterFallback = sorted.firstOrNull {
                it.posterFallback.isNotBlank()
            }?.posterFallback.orEmpty(),
            imdb = sorted.firstOrNull { it.imdb.isNotBlank() }?.imdb.orEmpty(),
            year = sorted.firstOrNull { it.year > 0 }?.year ?: 0,
            weight = sorted.maxOf { it.weight },
            inList = sorted.any { it.inList },
            hasRule = sorted.any { it.hasRule },
            movie = sorted.firstNotNullOfOrNull { it.movie },
            seasonEpisodes = seasonEpisodes,
        )
    }.sortedWith(
        compareByDescending<CalendarEntry> { it.inList }
            .thenByDescending { it.hasRule }
            .thenBy { if (it.hasExactTime) it.airMs else Long.MAX_VALUE }
            .thenByDescending { it.weight }
            .thenBy { Titles.norm(it.originalTitle) }
            .thenBy { it.season }
            .thenBy { it.episode })
}

private fun genreFa(genres: JSONArray?): String {
    val map = mapOf(
        "Drama" to "درام", "Comedy" to "کمدی", "Action" to "اکشن",
        "Thriller" to "هیجان‌انگیز", "Romance" to "عاشقانه",
        "Crime" to "جنایی", "Science-Fiction" to "علمی‌تخیلی",
        "Fantasy" to "فانتزی", "Horror" to "ترسناک",
        "Animation" to "انیمیشن", "Anime" to "انیمه",
        "Mystery" to "معمایی", "Adventure" to "ماجراجویی",
        "Family" to "خانوادگی", "History" to "تاریخی",
        "War" to "جنگی", "Western" to "وسترن", "Music" to "موسیقی",
        "Supernatural" to "فراطبیعی", "Legal" to "حقوقی",
        "Medical" to "پزشکی", "Espionage" to "جاسوسی",
    )
    if (genres == null) return ""
    for (i in 0 until genres.length()) {
        val g = genres.optString(i)
        if (g != "Anime") return map[g] ?: g
    }
    return "انیمه"
}

private fun resolveTmdbMovie(ctx: android.content.Context, title: String,
                             year: Int, imdb: String, isTv: Boolean): Movie? {
    val key = Prefs.tmdbKey(ctx)
    // روی اینترنت ایران، TMDB باز نمی‌شود؛ تقویم نباید برای بازکردن عنوان
    // منتظر آن بماند. کاتالوگ داخلی با IMDb/نام اصلی کار می‌کند.
    if (!Api.iranMode) {
        if (imdb.isNotBlank()) {
            Api.tmdbFindByImdb(key, imdb, isTv)?.let { return it }
        }
        if (title.isNotBlank()) {
            val hits = Api.tmdbSearchAll(key, title).filter { it.isTv == isTv }
            val wanted = Titles.norm(title)
            val exact = hits.filter { m ->
                Titles.normAliases(m).any { it == wanted } &&
                    (year <= 0 || m.year == 0 || kotlin.math.abs(m.year - year) <= 1)
            }
            (exact.maxByOrNull { it.popularity }
                ?: hits.firstOrNull { m ->
                    Titles.normAliases(m).any { it == wanted }
                })?.let { return it }
        }
    }
    if (title.isNotBlank()) {
        val wanted = Titles.norm(title)
        Api.persianCatalogSearch(key, title)
            .filter { it.isTv == isTv }
            .firstOrNull { m ->
                (imdb.isNotBlank() && m.imdb.equals(imdb, true)) ||
                    Titles.normAliases(m).any { it == wanted }
            }?.let { return it }
    }
    if (imdb.isNotBlank() && title.isNotBlank()) {
        return Movie(
            id = "imdb$imdb", title = title, year = year, rating = 0.0,
            poster = "", backdrop = "", overview = "", genres = emptyList(),
            imdb = imdb, runtime = 0, isTv = isTv, originalTitle = title)
    }
    return null
}

private val calendarCache = mutableMapOf<LocalDate, List<CalendarEntry>>()

data class CalendarLoadResult(
    val entries: List<CalendarEntry>,
    val fromCache: Boolean = false,
    val fetchedAtMs: Long = System.currentTimeMillis(),
    val partial: Boolean = false,
)

/**
 * پوستر تقویم همیشه از دامنه فریم و با مسیر تمیز می‌آید. کش‌های beta.24
 * که URL قدیمی queryدار یا مستقیم دارند هم همین‌جا به مسیر تازه تبدیل
 * می‌شوند تا بعد از آپدیت، بدون پاک‌کردن داده، عکس‌ها برگردند.
 */
private fun calendarPosterUrl(raw: String): String {
    val value = raw.trim()
    if (value.isBlank()) return ""
    if (value.startsWith("https://frameapp.cv/api/calendar-image/")) return value
    val decoded = runCatching {
        java.net.URLDecoder.decode(value, "UTF-8")
    }.getOrDefault(value)
    val match = Regex(
        """static\.tvmaze\.com/uploads/images/(original_untouched|medium_portrait)/(\d+)/(\d+\.(?:jpg|jpeg|png|webp))""",
        RegexOption.IGNORE_CASE).find(decoded) ?: return value
    return "https://frameapp.cv/api/calendar-image/" +
        "${match.groupValues[1]}/${match.groupValues[2]}/${match.groupValues[3]}"
}

private fun calendarPosterFallback(raw: String): String {
    val primary = calendarPosterUrl(raw)
    return if (primary.contains("/original_untouched/")) {
        primary.replace("/original_untouched/", "/medium_portrait/")
    } else ""
}

private fun calendarMovieToJson(m: Movie) = JSONObject().apply {
    put("id", m.id); put("title", m.title); put("year", m.year)
    put("rating", if (m.rating.isFinite()) m.rating else 0.0)
    put("poster", m.poster); put("backdrop", m.backdrop)
    put("overview", m.overview); put("genres", JSONArray(m.genres))
    put("imdb", m.imdb); put("runtime", m.runtime); put("isTv", m.isTv)
    put("trailer", m.trailer)
    put("popularity", if (m.popularity.isFinite()) m.popularity else 0.0)
    put("originalTitle", m.originalTitle); put("englishTitle", m.englishTitle)
    put("genreIds", JSONArray(m.genreIds))
    put("originalLanguage", m.originalLanguage)
}

private fun calendarMovieFromJson(m: JSONObject) = Movie(
    m.optString("id"), m.optString("title"), m.optInt("year"),
    m.optDouble("rating").takeIf { it.isFinite() } ?: 0.0,
    m.optString("poster"), m.optString("backdrop"), m.optString("overview"),
    m.optJSONArray("genres")?.let { a ->
        (0 until a.length()).map { a.optString(it) } } ?: emptyList(),
    m.optString("imdb"), m.optInt("runtime"),
    isTv = m.optBoolean("isTv"), trailer = m.optString("trailer"),
    popularity = m.optDouble("popularity").takeIf { it.isFinite() } ?: 0.0,
    originalTitle = m.optString("originalTitle"),
    englishTitle = m.optString("englishTitle"),
    genreIds = m.optJSONArray("genreIds")?.let { a ->
        (0 until a.length()).map { a.optInt(it) } } ?: emptyList(),
    originalLanguage = m.optString("originalLanguage"))

private fun calendarEntryToJson(e: CalendarEntry) = JSONObject().apply {
    put("key", e.key); put("originalTitle", e.originalTitle)
    put("season", e.season); put("episode", e.episode)
    put("episodeName", e.episodeName); put("airMs", e.airMs)
    put("hasExactTime", e.hasExactTime); put("runtimeMin", e.runtimeMin)
    put("category", e.category.name); put("genreFa", e.genreFa)
    put("poster", e.poster); put("posterFallback", e.posterFallback)
    put("imdb", e.imdb); put("year", e.year)
    put("weight", e.weight)
    put("seasonEpisodes", JSONObject().apply {
        e.groupedSeasonEpisodes.forEach { (season, episodes) ->
            put(season.toString(), JSONArray(episodes))
        }
    })
    e.movie?.let { put("movie", calendarMovieToJson(it)) }
}

private fun calendarEntryFromJson(o: JSONObject): CalendarEntry? {
    val title = o.optString("originalTitle").trim()
    val season = o.optInt("season"); val episode = o.optInt("episode")
    if (title.isBlank() || season <= 0 || episode <= 0) return null
    val grouped = mutableMapOf<Int, List<Int>>()
    o.optJSONObject("seasonEpisodes")?.let { map ->
        map.keys().forEach { key ->
            val arr = map.optJSONArray(key)
            if (arr != null) grouped[key.toIntOrNull() ?: season] =
                (0 until arr.length()).map { arr.optInt(it) }.filter { it > 0 }
        }
    }
    return CalendarEntry(
        key = o.optString("key").ifBlank { "$title:$season:$episode" },
        originalTitle = title, season = season, episode = episode,
        episodeName = o.optString("episodeName"), airMs = o.optLong("airMs"),
        hasExactTime = o.optBoolean("hasExactTime"),
        runtimeMin = o.optInt("runtimeMin"),
        category = runCatching {
            CalendarCategory.valueOf(o.optString("category"))
        }.getOrDefault(CalendarCategory.OTHER),
        genreFa = o.optString("genreFa"),
        poster = calendarPosterUrl(o.optString("poster")),
        posterFallback = calendarPosterUrl(o.optString("posterFallback"))
            .ifBlank { calendarPosterFallback(o.optString("poster")) },
        imdb = o.optString("imdb"), year = o.optInt("year"),
        weight = o.optInt("weight"), inList = false,
        movie = o.optJSONObject("movie")?.let { calendarMovieFromJson(it) },
        seasonEpisodes = grouped)
}

private fun saveCalendarCache(ctx: android.content.Context, date: LocalDate,
                              entries: List<CalendarEntry>, fetchedAtMs: Long) {
    if (entries.isEmpty()) return
    runCatching {
        val payload = JSONObject().apply {
            put("fetchedAt", fetchedAtMs)
            put("entries", JSONArray().apply {
                entries.forEach { put(calendarEntryToJson(it)) }
            })
        }
        ctx.getSharedPreferences("moviebox", 0).edit()
            .putString("calendar_cache_v1_$date", payload.toString()).apply()
    }
}

private fun readCalendarCache(ctx: android.content.Context,
                              date: LocalDate): CalendarLoadResult? {
    val raw = ctx.getSharedPreferences("moviebox", 0)
        .getString("calendar_cache_v1_$date", null) ?: return null
    val payload = runCatching { JSONObject(raw) }.getOrNull() ?: return null
    val arr = payload.optJSONArray("entries") ?: return null
    val entries = (0 until arr.length()).mapNotNull {
        arr.optJSONObject(it)?.let { o -> calendarEntryFromJson(o) }
    }
    if (entries.isEmpty()) return null
    return CalendarLoadResult(
        entries = entries, fromCache = true,
        fetchedAtMs = payload.optLong("fetchedAt"))
}

/**
 * مسیر اصلی تقویم از دامنه خود فریم است؛ گوشی روی اینترنت ایران مستقیم به
 * دامنه خارجی برنامه پخش وصل نمی‌شود. پاسخ در لبه کش می‌شود و پوسترها هم
 * از همان دامنه می‌آیند. نام هیچ منبعی در رابط کاربر نمی‌آید.
 */
private fun loadCalendarViaFrame(date: LocalDate): CalendarLoadResult? {
    val body = featureGet("https://frameapp.cv/api/calendar?date=$date")
        ?: return null
    val payload = runCatching { JSONObject(body) }.getOrNull() ?: return null
    if (!payload.optBoolean("ok") || payload.optString("date") != date.toString()) {
        return null
    }
    val arr = payload.optJSONArray("entries") ?: return null
    val entries = (0 until arr.length()).mapNotNull {
        arr.optJSONObject(it)?.let { o -> calendarEntryFromJson(o) }
    }
    return CalendarLoadResult(
        entries = entries,
        fetchedAtMs = payload.optLong("fetchedAt").takeIf { it > 0 }
            ?: System.currentTimeMillis(),
        partial = payload.optBoolean("partial"))
}

private fun loadCalendar(ctx: android.content.Context,
                         date: LocalDate): CalendarLoadResult {
    val tehran = ZoneId.of("Asia/Tehran")
    val favorites = (Library.watchlist(ctx) + Library.heartFavorites(ctx)).distinctBy { it.id to it.isTv }
    val rules = FavNotify.smartRules(ctx)
    fun inList(imdb: String, title: String): Boolean = favorites.any { fav ->
        (imdb.isNotBlank() && fav.imdb.equals(imdb, true)) ||
            Titles.normAliases(fav).contains(Titles.norm(title))
    }
    fun hasRule(imdb: String, title: String): Boolean = rules.any { rule ->
        (imdb.isNotBlank() && rule.movie.imdb.equals(imdb, true)) ||
            Titles.normAliases(rule.movie).contains(Titles.norm(title))
    }
    // کش فقط داده پخش را نگه می‌دارد؛ وضعیت لیست و اعلان هر بار تازه می‌شود.
    fun decorate(entries: List<CalendarEntry>): List<CalendarEntry> =
        entries.map { entry ->
            entry.copy(
                inList = inList(entry.imdb, entry.originalTitle),
                hasRule = hasRule(entry.imdb, entry.originalTitle))
        }.let { groupCalendarEntries(it) }

    synchronized(calendarCache) {
        calendarCache[date]?.let { cached ->
            return CalendarLoadResult(decorate(cached))
        }
    }

    // اول مسیر دامنه فریم (بدون VPN)، بعد کش ذخیره‌شده، و فقط اگر هیچ‌کدام
    // نبود مسیر مستقیم قدیمی برای شبکه‌هایی که آن را باز می‌کنند.
    loadCalendarViaFrame(date)?.let { remote ->
        val grouped = groupCalendarEntries(remote.entries)
        val enriched = enrichCalendar(ctx, grouped)
        synchronized(calendarCache) { calendarCache[date] = enriched }
        saveCalendarCache(ctx, date, enriched, remote.fetchedAtMs)
        return remote.copy(entries = decorate(enriched))
    }
    readCalendarCache(ctx, date)?.let { cached ->
        synchronized(calendarCache) { calendarCache[date] = cached.entries }
        return cached.copy(entries = decorate(cached.entries))
    }

    data class JobSpec(val url: String, val countryHint: String)
    val jobs = mutableListOf<JobSpec>()
    // فقط روزهایی که با تبدیل به ساعت تهران می‌توانند در روز انتخابی بیفتند:
    // غرب تهران (US/GB/TR و وب) روز قبل+خود روز؛ شرق تهران (KR/JP) خود روز+روز بعد.
    for (country in listOf("US", "GB", "TR")) {
        for (d in listOf(date.minusDays(1), date)) {
            jobs += JobSpec(
                "https://api.tvmaze.com/schedule?country=$country&date=$d", country)
        }
    }
    for (country in listOf("KR", "JP")) {
        for (d in listOf(date, date.plusDays(1))) {
            jobs += JobSpec(
                "https://api.tvmaze.com/schedule?country=$country&date=$d", country)
        }
    }
    for (d in listOf(date.minusDays(1), date)) {
        jobs += JobSpec("https://api.tvmaze.com/schedule/web?date=$d", "")
    }
    // جدول کامل همه کشورها؛ جدول‌های کشوری بالا فقط چند کشور را پوشش می‌دادند
    // و سریال‌های بقیه دنیا (روسیه، تایلند، مکزیک و…) جا می‌ماندند.
    jobs += JobSpec("https://api.tvmaze.com/schedule/full", "")
    val pool = Executors.newFixedThreadPool(6)
    val raw = try {
        jobs.map { job ->
            pool.submit<List<CalendarEntry>> {
                val body = featureGet(job.url) ?: return@submit emptyList()
                val arr = runCatching { JSONArray(body) }.getOrNull()
                    ?: return@submit emptyList()
                val out = mutableListOf<CalendarEntry>()
                for (i in 0 until arr.length()) {
                    val ep = arr.optJSONObject(i) ?: continue
                    val show = ep.optJSONObject("_embedded")?.optJSONObject("show")
                        ?: ep.optJSONObject("show") ?: continue
                    val type = show.optString("type")
                    if (type != "Scripted" && type != "Animation") continue
                    val season = ep.optInt("season")
                    val number = ep.optInt("number")
                    if (season <= 0 || number <= 0) continue
                    val title = show.optString("name").trim()
                    if (title.isBlank()) continue
                    val airtime = ep.optString("airtime").trim()
                    val hasExact = airtime.isNotBlank()
                    val airMs = runCatching {
                        Instant.parse(ep.optString("airstamp")).toEpochMilli()
                    }.getOrDefault(0L)
                    val airDate = runCatching {
                        LocalDate.parse(ep.optString("airdate"))
                    }.getOrNull()
                    val belongs = if (hasExact && airMs > 0) {
                        Instant.ofEpochMilli(airMs).atZone(tehran).toLocalDate() == date
                    } else {
                        airDate == date
                    }
                    if (!belongs) continue
                    val language = show.optString("language")
                    val genres = show.optJSONArray("genres")
                    val genreList = if (genres == null) emptyList()
                        else (0 until genres.length()).map { genres.optString(it) }
                    val country = show.optJSONObject("network")
                        ?.optJSONObject("country")?.optString("code")
                        ?.ifBlank { null }
                        ?: show.optJSONObject("webChannel")
                            ?.optJSONObject("country")?.optString("code")
                            ?.ifBlank { null }
                        ?: job.countryHint
                    val category = when {
                        "Anime" in genreList ||
                            (language == "Japanese" && type == "Animation") ->
                            CalendarCategory.ANIME
                        language == "Turkish" || country == "TR" ->
                            CalendarCategory.TURKISH
                        language == "Korean" || country == "KR" ->
                            CalendarCategory.KOREAN
                        language == "English" -> CalendarCategory.HOLLYWOOD
                        else -> CalendarCategory.OTHER
                    }
                    val imdb = show.optJSONObject("externals")
                        ?.optString("imdb").orEmpty()
                    val rawPoster = show.optJSONObject("image")
                        ?.optString("original").orEmpty()
                        .ifBlank {
                            show.optJSONObject("image")?.optString("medium").orEmpty()
                        }
                    val poster = calendarPosterUrl(rawPoster)
                    val posterFallback = calendarPosterUrl(
                        show.optJSONObject("image")?.optString("medium").orEmpty())
                        .ifBlank { calendarPosterFallback(rawPoster) }
                    val year = show.optString("premiered").take(4).toIntOrNull() ?: 0
                    val runtime = ep.optInt("runtime").takeIf { it > 0 }
                        ?: show.optInt("averageRuntime").takeIf { it > 0 }
                        ?: show.optInt("runtime")
                    out += CalendarEntry(
                        key = (imdb.ifBlank { Titles.norm(title) }) +
                            ":$season:$number",
                        originalTitle = title,
                        season = season, episode = number,
                        episodeName = ep.optString("name"),
                        airMs = airMs, hasExactTime = hasExact && airMs > 0,
                        runtimeMin = runtime,
                        category = category,
                        genreFa = genreFa(genres),
                        poster = poster, posterFallback = posterFallback,
                        imdb = imdb, year = year,
                        weight = show.optInt("weight"),
                        inList = inList(imdb, title),
                        hasRule = hasRule(imdb, title),
                    )
                }
                out
            }
        }.flatMap { runCatching { it.get() }.getOrDefault(emptyList()) }
    } finally {
        pool.shutdown()
    }
    if (raw.isEmpty()) return CalendarLoadResult(emptyList())
    val dedupedEpisodes = raw.groupBy { it.key }.values.map { group ->
        group.sortedWith(
            compareByDescending<CalendarEntry> { it.hasExactTime }
                .thenByDescending { it.poster.isNotBlank() }
                .thenByDescending { it.weight }).first()
    }
    // انتشار هم‌زمان چند قسمت یک سریال فقط یک کارت می‌شود.
    val deduped = groupCalendarEntries(dedupedEpisodes)
    val enriched = enrichCalendar(ctx, deduped)
    synchronized(calendarCache) { calendarCache[date] = enriched }
    val fetchedAt = System.currentTimeMillis()
    saveCalendarCache(ctx, date, enriched, fetchedAt)
    return CalendarLoadResult(decorate(enriched), fetchedAtMs = fetchedAt)
}

private fun enrichCalendar(ctx: android.content.Context,
                           deduped: List<CalendarEntry>): List<CalendarEntry> {
    // روی اینترنت ایران غنی‌سازی TMDB انجام نمی‌شود؛ وگرنه تقویم آماده هم
    // پشت تایم‌اوت‌های آن می‌ماند. نام اصلی و پوستر تقویم کافی است.
    if (Api.iranMode) return deduped
    val enrichPool = Executors.newFixedThreadPool(6)
    return try {
        val targets = deduped.take(60)
        val tasks = targets.map { entry ->
            java.util.concurrent.Callable<CalendarEntry> {
                val movie = runCatching {
                    resolveTmdbMovie(ctx, entry.originalTitle, entry.year,
                        entry.imdb, isTv = true)
                }.getOrNull()
                if (movie == null) entry else entry.copy(movie = movie)
            }
        }
        // سقف کلی غنی‌سازی: تقویم نباید برای عنوان فارسی معطل بماند.
        val futures = enrichPool.invokeAll(tasks, 5, TimeUnit.SECONDS)
        val head = futures.mapIndexed { i, f ->
            if (f.isCancelled) targets[i]
            else runCatching { f.get() }.getOrDefault(targets[i])
        }
        head + deduped.drop(60)
    } finally {
        enrichPool.shutdownNow()
    }
}

/**
 * وضعیت تقویم بیرون از خود صفحه نگه داشته می‌شود تا رفتن به جزئیات و برگشت،
 * روز/دسته/اسکرول/کارت‌های قبلی را دقیقاً همان‌طور برگرداند.
 */
class CalendarUiState {
    var selected by mutableStateOf(LocalDate.now(ZoneId.of("Asia/Tehran")))
    var category by mutableStateOf(CalendarCategory.ALL)
    var entries by mutableStateOf<List<CalendarEntry>>(emptyList())
    var notice by mutableStateOf<String?>(null)
    var reloadTick by mutableIntStateOf(0)
    var loadedDate: LocalDate? = null
    var loadedReloadTick: Int = -1
    val listState = LazyListState()
    val categoryScrollState = ScrollState(0)
}

@Composable
fun CalendarScreen(openDetail: (Movie, Int, Int) -> Unit,
                   openSmart: (Movie, Int, Int) -> Unit,
                   openBoxOffice: () -> Unit,
                   state: CalendarUiState = remember { CalendarUiState() }) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val today = remember { LocalDate.now(ZoneId.of("Asia/Tehran")) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var resolvingKey by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.selected, state.reloadTick) {
        if (state.loadedDate == state.selected &&
            state.loadedReloadTick == state.reloadTick &&
            state.entries.isNotEmpty()) {
            loading = false
            failed = false
            return@LaunchedEffect
        }
        loading = true
        failed = false
        if (state.loadedDate != state.selected) state.entries = emptyList()
        try {
            val loaded = withContext(Dispatchers.IO) {
                loadCalendar(ctx, state.selected)
            }
            state.entries = loaded.entries
            state.notice = when {
                loaded.fromCache ->
                    "اینترنت برای تازه‌سازی تقویم جواب نداد؛ برنامه ذخیره‌شده " +
                        "ساعت ${faTime(loaded.fetchedAtMs)} نشان داده می‌شود."
                loaded.partial ->
                    "بخشی از برنامه پخش این روز گرفته نشد؛ کارت‌های موجود کامل‌اند."
                else -> null
            }
            state.loadedDate = state.selected
            state.loadedReloadTick = state.reloadTick
            failed = loaded.entries.isEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            state.entries = emptyList()
            state.notice = null
            failed = true
        } finally {
            loading = false
        }
    }

    fun resolve(entry: CalendarEntry, smart: Boolean) {
        if (resolvingKey != null) return
        val known = entry.movie
        if (known != null) {
            if (smart) openSmart(known, entry.season, entry.episode)
            else openDetail(known, entry.season, entry.episode)
            return
        }
        resolvingKey = entry.key
        scope.launch {
            val movie = try {
                withContext(Dispatchers.IO) {
                    resolveTmdbMovie(ctx, entry.originalTitle, entry.year,
                        entry.imdb, isTv = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            resolvingKey = null
            if (movie == null) {
                Toast.makeText(ctx,
                    "این عنوان در فریم پیدا نشد؛ شاید هنوز ثبت نشده باشد",
                    Toast.LENGTH_LONG).show()
            } else if (smart) openSmart(movie, entry.season, entry.episode)
            else openDetail(movie, entry.season, entry.episode)
        }
    }

    val weekStart = remember(state.selected) {
        val offset = (state.selected.dayOfWeek.value + 1) % 7
        state.selected.minusDays(offset.toLong())
    }
    val weekDays = remember(weekStart) { (0..6).map { weekStart.plusDays(it.toLong()) } }
    val dayNames = listOf("شنبه", "یکشنبه", "دوشنبه", "سه‌شنبه",
        "چهارشنبه", "پنجشنبه", "جمعه")
    val filtered = state.entries.filter {
        state.category == CalendarCategory.ALL || it.category == state.category
    }
    val anyLive = filtered.any { it.isLive }

    LazyColumn(
        state = state.listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            FeatureHeader("تقویم پخش", "برنامه روزانه سریال‌های دنیا",
                "باکس‌آفیس") { openBoxOffice() }
            Spacer(Modifier.height(18.dp))
            // طرح ۱ تأییدشده: نوار شیشه‌ای یکپارچه، هفت سگمنت هم‌عرض و
            // فقط روز انتخابی با قرص قرمز داخلی؛ بدون کارت جدا برای هر روز.
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color(0xFF17171C).copy(alpha = 0.94f))
                    .border(1.dp, Color.White.copy(alpha = 0.16f),
                        RoundedCornerShape(28.dp))
                    .padding(horizontal = 6.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                weekDays.forEachIndexed { i, day ->
                    val isSelected = day == state.selected
                    Column(
                        Modifier.weight(1f).height(70.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(if (isSelected) Red else Color.Transparent)
                            .clickable { state.selected = day }
                            .padding(horizontal = 1.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(dayNames[i],
                            color = if (isSelected) Color.White else FeatureMuted,
                            fontFamily = Vazir,
                            fontWeight = if (isSelected) FontWeight.Bold
                                else FontWeight.Normal,
                            fontSize = 11.sp, maxLines = 1, softWrap = false,
                            textAlign = TextAlign.Center)
                        Spacer(Modifier.height(5.dp))
                        Text(faNum(gregorianToJalali(day).third),
                            color = Color.White, fontFamily = Vazir,
                            fontWeight = FontWeight.Bold, fontSize = 20.sp,
                            maxLines = 1, softWrap = false,
                            textAlign = TextAlign.Center)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(state.categoryScrollState),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CalendarCategory.values().forEach { cat ->
                    val isSelected = cat == state.category
                    Box(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(if (isSelected) Red else Color(0xFF26262C))
                            .border(1.dp, if (isSelected) Red else FeatureBorder,
                                RoundedCornerShape(50))
                            .clickable { state.category = cat }
                            .padding(horizontal = 17.dp, vertical = 8.dp),
                    ) {
                        Text(cat.label, color = Color.White, fontFamily = Vazir,
                            fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val dayName = dayNames[(state.selected.dayOfWeek.value + 1) % 7]
                Text(
                    (if (state.selected == today) "امروز" else dayName) +
                        " • $dayName ${jalaliLabel(state.selected)}",
                    color = Color.White, fontFamily = Vazir,
                    fontWeight = FontWeight.Bold, fontSize = 17.sp,
                    modifier = Modifier.weight(1f))
                if (anyLive) {
                    Box(Modifier.clip(RoundedCornerShape(50)).background(Red)
                        .padding(horizontal = 15.dp, vertical = 5.dp)) {
                        Text("زنده", color = Color.White, fontFamily = Vazir,
                            fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
            if (loading) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = Red)
            }
            state.notice?.let { notice ->
                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF2A2118))
                        .border(1.dp, Color(0xFF6B4A1F), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(notice, color = Color(0xFFFFC46B), fontFamily = Vazir,
                        fontSize = 13.sp, lineHeight = 21.sp)
                }
            }
        }
        if (!loading && filtered.isEmpty()) {
            item {
                FeatureStateBox(
                    if (failed)
                        "برنامه پخش این روز گرفته نشد. تقویم به VPN نیاز ندارد؛ " +
                            "اینترنت گوشی را بررسی کن و دوباره تلاش کن."
                    else "برای این دسته در این روز قسمت تازه‌ای ثبت نشده است.",
                    "تلاش دوباره") {
                    synchronized(calendarCache) { calendarCache.remove(state.selected) }
                    state.reloadTick++
                }
            }
        }
        items(filtered, key = { it.key }) { entry ->
            val title = entry.movie?.title?.ifBlank { entry.originalTitle }
                ?: entry.originalTitle
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(FeatureCard)
                    .border(1.dp, FeatureBorder, RoundedCornerShape(20.dp))
                    .clickable { resolve(entry, smart = false) }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NetImage(entry.movie?.poster?.ifBlank { entry.poster }
                    ?: entry.poster,
                    Modifier.width(82.dp).height(104.dp)
                        .clip(RoundedCornerShape(14.dp)),
                    entry.originalTitle.take(1),
                    fallbackUrl = entry.poster.ifBlank { entry.posterFallback },
                    secondFallbackUrl = entry.posterFallback)
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, color = Color.White, fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 18.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (title != entry.originalTitle) {
                        Text(entry.originalTitle, color = FeatureMuted,
                            fontFamily = Vazir, fontSize = 13.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(calendarEpisodeLabel(entry),
                        color = Color(0xFFFF3B47), fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 15.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        lineHeight = 21.sp)
                    Text(listOf(entry.category.label, entry.genreFa)
                        .filter { it.isNotBlank() }.joinToString(" • "),
                        color = FeatureMuted, fontFamily = Vazir, fontSize = 13.sp)
                    if (entry.inList) {
                        Spacer(Modifier.height(5.dp))
                        Text("در لیست من", color = Color(0xFFFF6B74),
                            fontFamily = Vazir, fontWeight = FontWeight.Bold,
                            fontSize = 12.sp)
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(82.dp)) {
                    Row(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(if (entry.isLive) Red else Color(0xFF26262C))
                            .border(1.dp, FeatureBorder, RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Schedule, null, tint = Color.White,
                            modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (entry.hasExactTime) faTime(entry.airMs)
                            else "زمان نامشخص",
                            color = Color.White, fontFamily = Vazir,
                            fontWeight = FontWeight.Bold, fontSize = 12.sp,
                            maxLines = 1)
                    }
                    Spacer(Modifier.height(12.dp))
                    Column(
                        Modifier.clip(RoundedCornerShape(12.dp))
                            .clickable { resolve(entry, smart = true) }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (resolvingKey == entry.key) {
                            CircularProgressIndicator(color = Red,
                                modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.Notifications, "اعلان هوشمند",
                                tint = if (entry.hasRule) Red else FeatureMuted,
                                modifier = Modifier.size(27.dp))
                        }
                        Text(if (entry.hasRule) "یادآوری" else "بدون اعلان",
                            color = if (entry.hasRule) Color(0xFFFF3B47)
                                else FeatureMuted,
                            fontFamily = Vazir, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

