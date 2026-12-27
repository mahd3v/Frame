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

private val BoxFeatureCard = Color(0xFF17171B)
private val BoxFeatureBorder = Color(0xFF2C2C33)
private val BoxFeatureMuted = Color(0xFFB8B8BE)

private val boxFeatureHttp = OkHttpClient.Builder()
    .connectTimeout(12, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .callTimeout(30, TimeUnit.SECONDS)
    .build()

private fun boxFeatureGet(url: String, accept: String = "application/json",
                          headers: Map<String, String> = emptyMap()): String? = try {
    val builder = Request.Builder().url(url)
        .header("User-Agent", "Frame Android")
        .header("Accept", accept)
        .header("Cache-Control", "no-cache")
    headers.forEach { (name, value) -> builder.header(name, value) }
    val req = builder.build()
    boxFeatureHttp.newCall(req).execute().use { r ->
        if (r.isSuccessful) r.body?.string()?.takeIf { it.isNotBlank() } else null
    }
} catch (e: Exception) {
    null
}

private fun boxFeatureGetHtml(url: String): String? =
    boxFeatureGet(url, "text/html,application/xhtml+xml")

private fun boxFaNum(n: Int): String = faDigits(n)

private fun boxFaTime(ms: Long): String {
    val t = Instant.ofEpochMilli(ms).atZone(ZoneId.of("Asia/Tehran")).toLocalTime()
    return "%02d:%02d".format(t.hour, t.minute)
        .map { c -> if (c.isDigit()) '۰' + (c - '0') else c }.joinToString("")
}

private val boxJalaliMonths = listOf(
    "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
    "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند")

private val boxGregorianMonthsFa = listOf(
    "ژانویه", "فوریه", "مارس", "آوریل", "مه", "ژوئن",
    "ژوئیه", "اوت", "سپتامبر", "اکتبر", "نوامبر", "دسامبر")

private fun boxJalaliLabel(date: LocalDate, withYear: Boolean = false): String {
    val (jy, jm, jd) = gregorianToJalali(date)
    return "${boxFaNum(jd)} ${boxJalaliMonths[jm - 1]}" +
        if (withYear) " ${boxFaNum(jy)}" else ""
}

private fun boxGregorianLabel(date: LocalDate): String =
    "${boxFaNum(date.dayOfMonth)} ${boxGregorianMonthsFa[date.monthValue - 1]} ${boxFaNum(date.year)}"

@Composable
private fun BoxFeatureHeader(title: String, subtitle: String,
                          actionLabel: String? = null,
                          onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 30.sp)
            Text(subtitle, color = BoxFeatureMuted, fontFamily = Vazir,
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
                        .border(1.dp, BoxFeatureBorder, RoundedCornerShape(50))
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
private fun BoxFeatureStateBox(text: String, retryLabel: String? = null,
                            onRetry: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(BoxFeatureCard).border(1.dp, BoxFeatureBorder, RoundedCornerShape(18.dp))
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, color = BoxFeatureMuted, fontFamily = Vazir, fontSize = 15.sp,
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


private fun resolveBoxMovie(ctx: android.content.Context, title: String,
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


enum class BoxOfficeTab(val label: String) {
    TODAY("روزانه"), WEEK("آخر هفته"), MONTH("ماهانه"), ALL_TIME("همه دوران")
}

data class BoxOfficeRow(
    val rank: Int,
    val title: String,
    val gross: Long,
    val lastRank: Int?,
    val isNew: Boolean,
    val estimated: Boolean = false,
    val movie: Movie? = null,
    val posterFallback: String = "",
    val backdropFallback: String = "",
)

data class BoxOfficeChart(
    val rows: List<BoxOfficeRow>,
    val periodLabel: String,
    val scopeLabel: String,
    val grossLabel: String,
    val sourceNote: String,
    val fetchedAtMs: Long = System.currentTimeMillis(),
    val chartDateEpochDay: Long = 0L,
    val stale: Boolean = false,
    val fromCache: Boolean = false,
)

private const val THE_NUMBERS_BASE = "https://www.the-numbers.com"
private const val BOX_CACHE_TTL_MS = 30L * 60L * 1000L
private const val BOX_BACKGROUND_MAX_AGE_MS = 6L * 60L * 60L * 1000L
private const val BOX_ALL_TIME_MAX_AGE_MS = 24L * 60L * 60L * 1000L

private data class CachedBoxOffice(val chart: BoxOfficeChart, val fetchedAtMs: Long)
private val boxChartCache = mutableMapOf<BoxOfficeTab, CachedBoxOffice>()

private fun boxCacheKey(tab: BoxOfficeTab) = "box_office_cache_v3_${tab.name}"

/** پوستر/بک‌دراپ باکس‌آفیس همیشه از دامنه فریم می‌آید؛ کش قدیمی مستقیم هم تبدیل می‌شود. */
private fun boxFrameImageUrl(raw: String, size: String): String {
    val value = raw.trim()
    if (value.isBlank()) return ""
    if (value.startsWith("https://frameapp.cv/api/box-office-image/")) {
        return value.replace(Regex("/api/box-office-image/(w185|w500|w780|w1280)/"),
            "/api/box-office-image/$size/")
    }
    val match = Regex(
        """image\.tmdb\.org/t/p/(?:w185|w500|w780|w1280|original)/([A-Za-z0-9._-]+\.(?:jpg|jpeg|png|webp))""",
        RegexOption.IGNORE_CASE).find(value) ?: return value
    return "https://frameapp.cv/api/box-office-image/$size/${match.groupValues[1]}"
}

private fun boxRowWithFrameImages(row: BoxOfficeRow): BoxOfficeRow {
    val movie = row.movie ?: return row
    val poster = boxFrameImageUrl(movie.poster, "w500")
    val backdrop = boxFrameImageUrl(movie.backdrop, "w1280")
    return row.copy(
        movie = movie.copy(poster = poster, backdrop = backdrop),
        // کیفیت کم نمی‌شود: پشتیبان هم همان پوستر/بک‌دراپ کامل است و
        // کش قدیمی w185/w780 هنگام خواندن به اندازه کامل تبدیل می‌شود.
        posterFallback = poster,
        backdropFallback = backdrop,
    )
}

private fun boxMovieToJson(m: Movie) = JSONObject().apply {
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

private fun boxMovieFromJson(m: JSONObject) = Movie(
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

private fun saveBoxOfficeCache(ctx: android.content.Context,
                               tab: BoxOfficeTab, chart: BoxOfficeChart) {
    val cached = CachedBoxOffice(chart, chart.fetchedAtMs)
    synchronized(boxChartCache) { boxChartCache[tab] = cached }
    runCatching {
        val rows = JSONArray()
        chart.rows.forEach { row ->
            rows.put(JSONObject().apply {
                put("rank", row.rank); put("title", row.title)
                put("gross", row.gross)
                if (row.lastRank != null) put("lastRank", row.lastRank)
                put("isNew", row.isNew); put("estimated", row.estimated)
                put("posterFallback", row.posterFallback)
                put("backdropFallback", row.backdropFallback)
                row.movie?.let { put("movie", boxMovieToJson(it)) }
            })
        }
        val obj = JSONObject().apply {
            put("fetchedAtMs", chart.fetchedAtMs)
            put("periodLabel", chart.periodLabel)
            put("scopeLabel", chart.scopeLabel)
            put("grossLabel", chart.grossLabel)
            put("sourceNote", chart.sourceNote)
            put("chartDateEpochDay", chart.chartDateEpochDay)
            put("stale", chart.stale)
            put("rows", rows)
        }
        ctx.getSharedPreferences("moviebox", 0).edit()
            .putString(boxCacheKey(tab), obj.toString()).apply()
    }
}

private fun loadBoxOfficeCache(ctx: android.content.Context,
                               tab: BoxOfficeTab): CachedBoxOffice? {
    synchronized(boxChartCache) { boxChartCache[tab]?.let { return it } }
    val raw = runCatching {
        val prefs = ctx.getSharedPreferences("moviebox", 0)
        prefs.getString(boxCacheKey(tab), null)
            ?: prefs.getString("box_office_cache_v2_${tab.name}", null)
    }.getOrNull() ?: return null
    val cached = runCatching {
        val obj = JSONObject(raw)
        val fetchedAt = obj.optLong("fetchedAtMs")
        val rowsJson = obj.optJSONArray("rows") ?: JSONArray()
        val rows = (0 until rowsJson.length()).mapNotNull { i ->
            val r = rowsJson.optJSONObject(i) ?: return@mapNotNull null
            val title = r.optString("title").trim()
            if (title.isBlank()) return@mapNotNull null
            BoxOfficeRow(
                rank = r.optInt("rank", i + 1), title = title,
                gross = r.optLong("gross"),
                lastRank = if (r.has("lastRank")) r.optInt("lastRank") else null,
                isNew = r.optBoolean("isNew"),
                estimated = r.optBoolean("estimated"),
                movie = r.optJSONObject("movie")?.let(::boxMovieFromJson),
                posterFallback = r.optString("posterFallback"),
                backdropFallback = r.optString("backdropFallback"),
            ).let(::boxRowWithFrameImages)
        }.sortedBy { it.rank }
        if (fetchedAt <= 0L || rows.isEmpty()) null else CachedBoxOffice(
            BoxOfficeChart(
                rows = rows,
                periodLabel = obj.optString("periodLabel"),
                scopeLabel = obj.optString("scopeLabel"),
                grossLabel = obj.optString("grossLabel"),
                sourceNote = obj.optString("sourceNote"),
                fetchedAtMs = fetchedAt,
                chartDateEpochDay = obj.optLong("chartDateEpochDay"),
                stale = obj.optBoolean("stale"),
            ), fetchedAt)
    }.getOrNull() ?: return null
    synchronized(boxChartCache) { boxChartCache[tab] = cached }
    return cached
}

private fun clearBoxOfficeCache(ctx: android.content.Context, tab: BoxOfficeTab) {
    synchronized(boxChartCache) { boxChartCache.remove(tab) }
    runCatching {
        ctx.getSharedPreferences("moviebox", 0).edit()
            .remove(boxCacheKey(tab)).apply()
    }
}

data class ParsedBoxChart(val date: LocalDate, val rows: List<BoxOfficeRow>)

private val englishMonths = mapOf(
    "January" to 1, "February" to 2, "March" to 3, "April" to 4,
    "May" to 5, "June" to 6, "July" to 7, "August" to 8,
    "September" to 9, "October" to 10, "November" to 11, "December" to 12)

private fun htmlText(raw: String): String {
    var text = raw.replace(Regex("(?is)<script.*?</script>|<style.*?</style>"), " ")
        .replace(Regex("(?is)<br\\s*/?>"), " ")
        .replace(Regex("(?is)<[^>]+>"), " ")
    text = text.replace("&nbsp;", " ").replace("&amp;", "&")
        .replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">")
    text = Regex("&#(\\d+);").replace(text) { m ->
        m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: " "
    }
    text = Regex("&#x([0-9a-fA-F]+);").replace(text) { m ->
        m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: " "
    }
    return text.replace(Regex("\\s+"), " ").trim()
}

/**
 * جدول عمومی The Numbers را می‌خواند. رتبه‌های «-» منبع بر اساس ترتیب فروش
 * شماره می‌گیرند و جدول خلاصه تکراری پایین صفحه وارد رتبه‌بندی نمی‌شود.
 */
fun parseTheNumbersChart(html: String): ParsedBoxChart? {
    val titleStart = html.indexOf("Box Office Chart for", ignoreCase = true)
    val dateScope = if (titleStart >= 0) html.substring(titleStart) else html
    val dateMatch = Regex(
        "(January|February|March|April|May|June|July|August|September|October|November|December)" +
            "\\s+(\\d{1,2}),\\s+(\\d{4})").find(dateScope) ?: return null
    val date = runCatching {
        LocalDate.of(dateMatch.groupValues[3].toInt(),
            englishMonths.getValue(dateMatch.groupValues[1]),
            dateMatch.groupValues[2].toInt())
    }.getOrNull() ?: return null

    val rawRows = mutableListOf<BoxOfficeRow>()
    val rowRegex = Regex("(?is)<tr\\b[^>]*>(.*?)</tr>")
    val cellRegex = Regex("(?is)<td\\b[^>]*>(.*?)</td>")
    for (rowMatch in rowRegex.findAll(html)) {
        val cells = cellRegex.findAll(rowMatch.groupValues[1])
            .map { htmlText(it.groupValues[1]) }.toList()
        // جدول اصلی روزانه ۱۰ و آخر هفته ۹ ستون دارد؛ خلاصه تکراری ۵ ستون است.
        if (cells.size < 8) continue
        if (!cells[0].matches(Regex("\\d+|-"))) continue
        val prev = cells[1].trim()
        if (!prev.matches(Regex("\\(\\d+\\)|\\(new\\)|\\(-\\)", RegexOption.IGNORE_CASE)))
            continue
        val title = cells[2].trim()
        if (title.isBlank() || title.startsWith("Reporting", ignoreCase = true)) continue
        val gross = cells[3].replace(Regex("[^0-9]"), "").toLongOrNull() ?: continue
        if (gross <= 0L) continue
        rawRows += BoxOfficeRow(
            rank = 0, title = title, gross = gross,
            lastRank = Regex("\\((\\d+)\\)").find(prev)?.groupValues?.get(1)?.toIntOrNull(),
            isNew = prev.equals("(new)", ignoreCase = true),
        )
    }
    if (rawRows.isEmpty()) return null
    val rows = rawRows.sortedByDescending { it.gross }
        .distinctBy { it.title.lowercase() }
        .mapIndexed { i, row -> row.copy(rank = i + 1) }
    return ParsedBoxChart(date, rows)
}

private fun fetchTheNumbers(path: String): ParsedBoxChart? {
    val html = boxFeatureGetHtml(THE_NUMBERS_BASE + path) ?: return null
    return parseTheNumbersChart(html)
}

private fun northAmericaToday(): LocalDate =
    LocalDate.now(ZoneId.of("America/New_York"))

private val persianWeekdays = listOf(
    "دوشنبه", "سه‌شنبه", "چهارشنبه", "پنجشنبه", "جمعه", "شنبه", "یکشنبه")

private fun gregorianWeekdayLabel(date: LocalDate): String =
    "${persianWeekdays[date.dayOfWeek.value - 1]} ${boxGregorianLabel(date)}"

fun boxOfficeIsStale(tab: BoxOfficeTab, chartDate: LocalDate,
                     today: LocalDate = northAmericaToday()): Boolean = when (tab) {
    BoxOfficeTab.TODAY, BoxOfficeTab.MONTH -> chartDate.isBefore(today.minusDays(3))
    BoxOfficeTab.WEEK -> chartDate.isBefore(today.minusDays(10))
    BoxOfficeTab.ALL_TIME -> false
}

private fun boxOfficeTooOld(tab: BoxOfficeTab, chartDate: LocalDate,
                            today: LocalDate = northAmericaToday()): Boolean = when (tab) {
    BoxOfficeTab.TODAY, BoxOfficeTab.MONTH -> chartDate.isBefore(today.minusDays(7))
    BoxOfficeTab.WEEK -> chartDate.isBefore(today.minusDays(17))
    BoxOfficeTab.ALL_TIME -> false
}

private fun enrichBoxRows(ctx: android.content.Context,
                          rows: List<BoxOfficeRow>): List<BoxOfficeRow> {
    val pool = Executors.newFixedThreadPool(6)
    try {
        val futures = rows.take(20).map { row ->
            pool.submit<BoxOfficeRow> {
                if (row.movie?.poster?.isNotBlank() == true &&
                    row.movie.backdrop.isNotBlank()) {
                    return@submit boxRowWithFrameImages(row)
                }
                val movie = runCatching {
                    resolveBoxMovie(ctx, row.title, 0, "", isTv = false)
                }.getOrNull()
                if (movie == null) row else boxRowWithFrameImages(row.copy(movie = movie))
            }
        }
        return futures.mapIndexed { i, f ->
            runCatching { f.get() }.getOrDefault(rows[i])
        }
    } finally {
        pool.shutdown()
    }
}

private const val BOX_SOURCE_NOTE =
    "منبع: The Numbers • خودکار هر ۳۰ دقیقه در این صفحه و هر ۶ ساعت در پس‌زمینه بررسی می‌شود"

private fun fetchBoxOfficeDirect(ctx: android.content.Context,
                           tab: BoxOfficeTab): BoxOfficeChart? {
    val today = northAmericaToday()
    return when (tab) {
        BoxOfficeTab.TODAY -> {
            val parsed = fetchTheNumbers("/daily-box-office-chart") ?: return null
            if (boxOfficeTooOld(tab, parsed.date, today)) return null
            val stale = boxOfficeIsStale(tab, parsed.date, today)
            BoxOfficeChart(
                rows = enrichBoxRows(ctx, parsed.rows.take(20)),
                periodLabel = when {
                    parsed.date == today ->
                        "جدول روزانه امروز آمریکای شمالی • " +
                            gregorianWeekdayLabel(parsed.date)
                    stale ->
                        "داده تازه‌تر هنوز منتشر نشده است؛ آخرین جدول روزانه • " +
                            gregorianWeekdayLabel(parsed.date)
                    else ->
                        "آخرین جدول روزانه منتشرشده • " +
                            gregorianWeekdayLabel(parsed.date)
                },
                scopeLabel = "فروش داخلی آمریکا و کانادا",
                grossLabel = "فروش روز",
                sourceNote = BOX_SOURCE_NOTE,
                chartDateEpochDay = parsed.date.toEpochDay(),
                stale = stale,
            )
        }
        BoxOfficeTab.WEEK -> {
            val parsed = fetchTheNumbers("/weekend-box-office-chart") ?: return null
            if (boxOfficeTooOld(tab, parsed.date, today)) return null
            val stale = boxOfficeIsStale(tab, parsed.date, today)
            val end = parsed.date.plusDays(2)
            val currentWeekend = !today.isBefore(parsed.date) && !today.isAfter(end)
            BoxOfficeChart(
                rows = enrichBoxRows(ctx, parsed.rows.take(20)),
                periodLabel = (when {
                    currentWeekend -> "آخر هفته جاری"
                    stale -> "داده تازه‌تر هنوز منتشر نشده است؛ آخرین آخر هفته"
                    else -> "آخرین آخر هفته منتشرشده"
                }) + " • ${boxGregorianLabel(parsed.date)} تا ${boxGregorianLabel(end)}",
                scopeLabel = "فروش داخلی آمریکا و کانادا",
                grossLabel = "فروش آخر هفته",
                sourceNote = BOX_SOURCE_NOTE,
                chartDateEpochDay = parsed.date.toEpochDay(),
                stale = stale,
            )
        }
        BoxOfficeTab.MONTH -> {
            val latest = fetchTheNumbers("/daily-box-office-chart") ?: return null
            if (boxOfficeTooOld(tab, latest.date, today)) return null
            val stale = boxOfficeIsStale(tab, latest.date, today)
            val dates = (1..latest.date.dayOfMonth).map {
                LocalDate.of(latest.date.year, latest.date.monthValue, it)
            }
            val pool = Executors.newFixedThreadPool(8)
            val charts = try {
                dates.map { date ->
                    pool.submit<ParsedBoxChart?> {
                        if (date == latest.date) latest else fetchTheNumbers(
                            "/box-office-chart/daily/%04d/%02d/%02d".format(
                                date.year, date.monthValue, date.dayOfMonth))
                    }
                }.mapNotNull { runCatching { it.get() }.getOrNull() }
                    .filter { it.date in dates }
                    .distinctBy { it.date }
            } finally {
                pool.shutdown()
            }
            // رتبه ماه با چند روز گمشده قابل اعتماد نیست؛ در این حالت کش معتبر
            // قبلی یا پیام خطا بهتر از رتبه‌بندی ناقص است.
            val minimum = maxOf(1, (dates.size * 9 + 9) / 10)
            if (charts.size < minimum) return null
            val totals = linkedMapOf<String, Long>()
            charts.forEach { chart ->
                chart.rows.forEach { row ->
                    totals[row.title] = (totals[row.title] ?: 0L) + row.gross
                }
            }
            val rows = totals.entries.sortedByDescending { it.value }
                .take(20).mapIndexed { i, (title, gross) ->
                    BoxOfficeRow(i + 1, title, gross, null, false)
                }
            if (rows.isEmpty()) return null
            val missing = dates.size - charts.size
            BoxOfficeChart(
                rows = enrichBoxRows(ctx, rows),
                periodLabel = buildString {
                    if (stale) append("داده تازه‌تر هنوز منتشر نشده است؛ ")
                    append("فروش ${boxGregorianMonthsFa[latest.date.monthValue - 1]} ")
                    append("${boxFaNum(latest.date.year)} تا ")
                    append(gregorianWeekdayLabel(latest.date))
                    append(" • جمع ${boxFaNum(charts.size)} جدول روزانه منتشرشده")
                    if (missing > 0) append(" • ${boxFaNum(missing)} روز گرفته نشد")
                },
                scopeLabel = "فروش داخلی آمریکا و کانادا",
                grossLabel = "فروش ماه تا آخرین جدول",
                sourceNote = "جمع خودکار جدول‌های روزانه منتشرشده؛ $BOX_SOURCE_NOTE",
                chartDateEpochDay = latest.date.toEpochDay(),
                stale = stale,
            )
        }
        BoxOfficeTab.ALL_TIME -> {
            val key = Prefs.tmdbKey(ctx)
            val movies = Api.tmdbDiscoverParams(
                key, isTv = false,
                params = "&sort_by=revenue.desc&vote_count.gte=0")
                .take(20)
            if (movies.isEmpty()) return null
            val pool = Executors.newFixedThreadPool(6)
            try {
                val futures = movies.map { movie ->
                    pool.submit<Pair<Movie, Long>> {
                        movie to Api.tmdbMovieRevenue(key, movie)
                    }
                }
                val ranked = futures.mapNotNull {
                    runCatching { it.get() }.getOrNull()
                }.filter { it.second > 0 }
                    .sortedByDescending { it.second }
                if (ranked.isEmpty()) return null
                BoxOfficeChart(
                    rows = ranked.mapIndexed { i, (movie, revenue) ->
                        BoxOfficeRow(
                            rank = i + 1,
                            title = movie.englishTitle.ifBlank { movie.originalTitle }
                                .ifBlank { movie.title },
                            gross = revenue, lastRank = null, isNew = false,
                            movie = movie).let(::boxRowWithFrameImages)
                    },
                    periodLabel = "پرفروش‌ترین فیلم‌های تاریخ بر اساس فروش جهانی ثبت‌شده",
                    scopeLabel = "فروش جهانی",
                    grossLabel = "فروش جهانی",
                    sourceNote = "منبع فروش جهانی: TMDB • خودکار هر ۲۴ ساعت بررسی می‌شود",
                    chartDateEpochDay = today.toEpochDay(),
                )
            } finally {
                pool.shutdown()
            }
        }
    }
}

/**
 * مسیر اصلی باکس‌آفیس از دامنه فریم است تا جدول و پوسترها روی اینترنت ایران
 * بدون VPN بیایند. مسیر مستقیم فقط پشتیبان شبکه‌هایی است که منبع را باز می‌کنند.
 */
private fun fetchBoxOfficeViaFrame(ctx: android.content.Context,
                                   tab: BoxOfficeTab): BoxOfficeChart? {
    val tabName = when (tab) {
        BoxOfficeTab.TODAY -> "today"
        BoxOfficeTab.WEEK -> "week"
        BoxOfficeTab.MONTH -> "month"
        BoxOfficeTab.ALL_TIME -> "all-time"
    }
    val body = boxFeatureGet(
        "https://frameapp.cv/api/box-office?tab=$tabName",
        headers = mapOf("x-frame-tmdb-key" to Prefs.tmdbKey(ctx))) ?: return null
    val payload = runCatching { JSONObject(body) }.getOrNull() ?: return null
    if (!payload.optBoolean("ok") || payload.optString("tab") != tabName) return null
    val rowsJson = payload.optJSONArray("rows") ?: return null
    val rows = (0 until rowsJson.length()).mapNotNull { i ->
        val r = rowsJson.optJSONObject(i) ?: return@mapNotNull null
        val title = r.optString("title").trim()
        if (title.isBlank()) return@mapNotNull null
        val movieJson = r.optJSONObject("movie")
        BoxOfficeRow(
            rank = r.optInt("rank", i + 1),
            title = title,
            gross = r.optLong("gross"),
            lastRank = if (r.has("lastRank") && !r.isNull("lastRank"))
                r.optInt("lastRank") else null,
            isNew = r.optBoolean("isNew"),
            estimated = r.optBoolean("estimated"),
            movie = movieJson?.let(::boxMovieFromJson),
            posterFallback = movieJson?.optString("posterFallback").orEmpty(),
            backdropFallback = movieJson?.optString("backdropFallback").orEmpty(),
        ).let(::boxRowWithFrameImages)
    }.sortedBy { it.rank }
    if (rows.isEmpty()) return null
    val chartDate = runCatching {
        LocalDate.parse(payload.optString("chartDate")).toEpochDay()
    }.getOrDefault(0L)
    if (chartDate <= 0L) return null
    return BoxOfficeChart(
        rows = rows,
        periodLabel = payload.optString("periodLabel"),
        scopeLabel = payload.optString("scopeLabel"),
        grossLabel = payload.optString("grossLabel"),
        sourceNote = payload.optString("sourceNote"),
        fetchedAtMs = payload.optLong("fetchedAt").takeIf { it > 0 }
            ?: System.currentTimeMillis(),
        chartDateEpochDay = chartDate,
        stale = payload.optBoolean("stale"),
    )
}

private fun boxChartComplete(chart: BoxOfficeChart): Boolean =
    chart.rows.isNotEmpty() && chart.rows.all { row ->
        val movie = row.movie
        movie != null && movie.poster.isNotBlank() && movie.backdrop.isNotBlank()
    }

private fun fetchBoxOffice(ctx: android.content.Context,
                           tab: BoxOfficeTab): BoxOfficeChart? {
    val viaFrame = fetchBoxOfficeViaFrame(ctx, tab)
    if (viaFrame != null && boxChartComplete(viaFrame)) return viaFrame
    if (viaFrame != null) {
        // مثل بتا، ردیف بدون فیلم/پوستر دوباره غنی می‌شود؛ بعد همه
        // تصویرها به مسیر دامنه فریم و اندازه کامل تبدیل می‌شوند.
        val enriched = viaFrame.copy(
            rows = enrichBoxRows(ctx, viaFrame.rows).map(::boxRowWithFrameImages))
        if (boxChartComplete(enriched)) return enriched
        // جدول ناقص را به‌عنوان تازه ذخیره نمی‌کنیم تا قاب جایگزین
        // برای ۳۰ دقیقه قفل نشود؛ تلاش بعدی دوباره از سرور می‌گیرد.
        return enriched.copy(fetchedAtMs = 0L)
    }
    return fetchBoxOfficeDirect(ctx, tab)
}

private fun loadBoxOffice(ctx: android.content.Context, tab: BoxOfficeTab,
                          forceRefresh: Boolean = false,
                          maxAgeMs: Long = BOX_CACHE_TTL_MS): BoxOfficeChart? {
    val cached = loadBoxOfficeCache(ctx, tab)
    val now = System.currentTimeMillis()
    if (!forceRefresh && cached != null && now - cached.fetchedAtMs <= maxAgeMs) {
        return cached.chart
    }
    val fresh = runCatching { fetchBoxOffice(ctx, tab) }.getOrNull()
    if (fresh != null && fresh.rows.isNotEmpty()) {
        if (boxChartComplete(fresh)) {
            saveBoxOfficeCache(ctx, tab, fresh)
            return fresh
        }
        // اگر کش کامل قبلی برای همان جدول هست، همان پوسترهای واقعی
        // حفظ می‌شوند؛ وگرنه جدول ناقص فقط همین بار نشان داده می‌شود.
        val cachedChart = cached?.chart
        if (cachedChart != null && boxChartComplete(cachedChart) &&
            cachedChart.chartDateEpochDay == fresh.chartDateEpochDay) {
            return cachedChart.copy(fromCache = true)
        }
        return fresh
    }
    // کش قدیمی جلوی تلاش تازه را نمی‌گیرد: اول همیشه منبع بررسی شده است.
    // فقط اگر شبکه/منبع جواب نداد، داده ذخیره‌شده با تاریخ خودش برمی‌گردد؛
    // جدول خیلی قدیمی اصلاً به‌عنوان رتبه‌بندی نشان داده نمی‌شود.
    if (cached != null && cached.chart.chartDateEpochDay > 0L) {
        val chartDate = LocalDate.ofEpochDay(cached.chart.chartDateEpochDay)
        if (!boxOfficeTooOld(tab, chartDate)) {
            return cached.chart.copy(
                stale = cached.chart.stale || boxOfficeIsStale(tab, chartDate),
                fromCache = true,
                sourceNote = cached.chart.sourceNote +
                    " • تازه‌سازی خودکار این بار انجام نشد؛ این همان جدول ذخیره‌شده با تاریخ بالاست",
            )
        }
    }
    return null
}

/** تازه‌سازی دوره‌ای پس‌زمینه؛ از Worker شش‌ساعته صدا زده می‌شود. */
fun refreshBoxOfficeAutomatically(ctx: android.content.Context) {
    loadBoxOffice(ctx, BoxOfficeTab.TODAY, forceRefresh = true)
    loadBoxOffice(ctx, BoxOfficeTab.WEEK, forceRefresh = true)
    loadBoxOffice(ctx, BoxOfficeTab.MONTH,
        maxAgeMs = BOX_BACKGROUND_MAX_AGE_MS)
    loadBoxOffice(ctx, BoxOfficeTab.ALL_TIME,
        maxAgeMs = BOX_ALL_TIME_MAX_AGE_MS)
}

private fun moneyLabel(gross: Long): String = when {
    gross >= 1_000_000_000L -> "$" + "%.2fB".format(gross / 1_000_000_000.0)
    gross >= 1_000_000L -> "$" + "%.1fM".format(gross / 1_000_000.0)
    gross >= 1_000L -> "$" + "%.0fK".format(gross / 1_000.0)
    else -> "$$gross"
}

/**
 * وضعیت باکس‌آفیس بیرون از صفحه می‌ماند تا برگشت از جزئیات، همان تب و
 * همان جای اسکرول و همان جدول را نشان دهد، نه شروع دوباره از آخر هفته.
 */
class BoxOfficeUiState {
    var tab by mutableStateOf(BoxOfficeTab.WEEK)
    var chart by mutableStateOf<BoxOfficeChart?>(null)
    var chartTab by mutableStateOf<BoxOfficeTab?>(null)
    var reloadTick by mutableIntStateOf(0)
    val listState = LazyListState()
    val tabScrollState = ScrollState(0)
}

@Composable
fun BoxOfficeScreen(openDetail: (Movie) -> Unit,
                    openSmart: (Movie) -> Unit,
                    openCalendar: () -> Unit,
                    state: BoxOfficeUiState = remember { BoxOfficeUiState() }) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var resolvingTitle by remember { mutableStateOf<String?>(null) }

    // صفحه باز هم خودش هر ۳۰ دقیقه منبع را بررسی می‌کند؛ کاربر لازم نیست
    // برنامه را ببندد، تب عوض کند یا دکمه‌ای بزند.
    LaunchedEffect(Unit) {
        while (true) {
            delay(BOX_CACHE_TTL_MS)
            state.reloadTick++
        }
    }

    LaunchedEffect(state.tab, state.reloadTick) {
        val existing = state.chart
        if (existing != null && state.chartTab == state.tab &&
            System.currentTimeMillis() - existing.fetchedAtMs <= BOX_CACHE_TTL_MS) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        if (state.chartTab != state.tab) state.chart = null
        try {
            val loaded = withContext(Dispatchers.IO) { loadBoxOffice(ctx, state.tab) }
            state.chart = loaded
            state.chartTab = if (loaded != null) state.tab else null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            state.chart = null
            state.chartTab = null
        } finally {
            loading = false
        }
    }

    fun resolve(row: BoxOfficeRow, smart: Boolean) {
        val known = row.movie
        if (known != null) {
            if (smart) openSmart(known) else openDetail(known)
            return
        }
        if (resolvingTitle != null) return
        resolvingTitle = row.title
        scope.launch {
            val movie = try {
                withContext(Dispatchers.IO) {
                    resolveBoxMovie(ctx, row.title, 0, "", isTv = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            resolvingTitle = null
            if (movie == null) {
                Toast.makeText(ctx, "این فیلم در فریم پیدا نشد",
                    Toast.LENGTH_LONG).show()
            } else if (smart) openSmart(movie) else openDetail(movie)
        }
    }

    LazyColumn(
        state = state.listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            BoxFeatureHeader("باکس‌آفیس", "فیلم‌های روز دنیا و فروش سینماها",
                "تقویم پخش") { openCalendar() }
            Spacer(Modifier.height(18.dp))
            // هر چهار تب هم‌عرض و کامل داخل عرض گوشی‌اند؛ اسکرول افقی باعث
            // بریده‌شدن «همه دوران» در اسکرین‌شات محمد شده بود.
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BoxOfficeTab.values().forEach { t ->
                    val isSelected = t == state.tab
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(50))
                            .background(if (isSelected) Red else Color(0xFF26262C))
                            .border(1.dp, if (isSelected) Red else BoxFeatureBorder,
                                RoundedCornerShape(50))
                            .clickable { state.tab = t }
                            .padding(horizontal = 4.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(t.label, color = Color.White, fontFamily = Vazir,
                            fontWeight = FontWeight.Bold, fontSize = 13.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center)
                    }
                }
            }
            if (loading) {
                Spacer(Modifier.height(14.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = Red)
            }
        }
        val current = state.chart
        if (!loading && current == null) {
            item {
                BoxFeatureStateBox(
                    "جدول تازه باکس‌آفیس گرفته نشد؛ اینترنت را بررسی کن و دوباره تلاش کن.",
                    "تلاش دوباره") {
                    clearBoxOfficeCache(ctx, state.tab)
                    state.reloadTick++
                }
            }
        }
        if (current != null) {
            item {
                Text(current.periodLabel,
                    color = if (current.stale) Color(0xFFFFC46B) else Color.White,
                    fontFamily = Vazir, fontWeight = FontWeight.Bold,
                    fontSize = 15.sp, lineHeight = 24.sp)
                Text(current.scopeLabel, color = Color(0xFFFF6B74),
                    fontFamily = Vazir, fontWeight = FontWeight.Bold,
                    fontSize = 13.sp)
                Text(
                    if (current.fromCache)
                        "از داده ذخیره‌شده • آخرین بررسی موفق ${boxFaTime(current.fetchedAtMs)} به وقت تهران"
                    else
                        "به‌روزرسانی خودکار • آخرین بررسی ${boxFaTime(current.fetchedAtMs)} به وقت تهران",
                    color = BoxFeatureMuted, fontFamily = Vazir, fontSize = 12.sp)
            }
            val hero = current.rows.firstOrNull()
            if (hero != null) {
                item {
                    Box(
                        Modifier.fillMaxWidth().height(218.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(Brush.verticalGradient(
                                listOf(Color(0xFF5A0D13), Color(0xFF16090B))))
                            .border(1.dp, BoxFeatureBorder, RoundedCornerShape(22.dp))
                            .clickable { resolve(hero, smart = false) },
                    ) {
                        NetImage(hero.movie?.backdrop?.ifBlank { hero.movie.poster }
                            ?: hero.movie?.poster ?: "",
                            Modifier.fillMaxSize(), hero.title.take(1),
                            fallbackUrl = hero.movie?.poster.orEmpty())
                        Box(Modifier.fillMaxSize().background(
                            Brush.verticalGradient(listOf(
                                Color.Transparent, Color.Black.copy(alpha = 0.88f)))))
                        Box(
                            Modifier.align(Alignment.TopStart).padding(14.dp)
                                .size(54.dp).clip(RoundedCornerShape(15.dp))
                                .background(Red),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(boxFaNum(hero.rank), color = Color.White,
                                fontFamily = Vazir, fontWeight = FontWeight.Bold,
                                fontSize = 24.sp)
                        }
                        IconButton(
                            onClick = { resolve(hero, smart = true) },
                            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                        ) {
                            Icon(Icons.Filled.Notifications, "اعلان هوشمند",
                                tint = Color.White, modifier = Modifier.size(27.dp))
                        }
                        Row(
                            Modifier.align(Alignment.BottomCenter)
                                .fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(hero.movie?.title?.ifBlank { hero.title }
                                    ?: hero.title,
                                    color = Color.White, fontFamily = Vazir,
                                    fontWeight = FontWeight.Bold, fontSize = 21.sp,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if ((hero.movie?.title ?: hero.title) != hero.title) {
                                    Text(hero.title, color = BoxFeatureMuted,
                                        fontFamily = Vazir, fontSize = 13.sp,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(current.grossLabel, color = BoxFeatureMuted,
                                    fontFamily = Vazir, fontSize = 12.sp)
                                Text(moneyLabel(hero.gross), color = Color.White,
                                    fontFamily = Vazir, fontWeight = FontWeight.Bold,
                                    fontSize = 24.sp)
                                if (hero.estimated) Text("برآوردی",
                                    color = Color(0xFFFFC46B), fontFamily = Vazir,
                                    fontSize = 11.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("رتبه‌بندی ${current.scopeLabel}", color = Color.White,
                        fontFamily = Vazir, fontWeight = FontWeight.Bold,
                        fontSize = 19.sp)
                }
            }
            items(current.rows.drop(1), key = { it.rank.toString() + it.title }) { row ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                        .background(BoxFeatureCard)
                        .border(1.dp, BoxFeatureBorder, RoundedCornerShape(20.dp))
                        .clickable { resolve(row, smart = false) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(boxFaNum(row.rank), color = Red, fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 22.sp,
                        modifier = Modifier.width(34.dp),
                        textAlign = TextAlign.Center)
                    NetImage(row.movie?.poster ?: "",
                        Modifier.width(62.dp).height(82.dp)
                            .clip(RoundedCornerShape(12.dp)), row.title.take(1))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(row.movie?.title?.ifBlank { row.title } ?: row.title,
                            color = Color.White, fontFamily = Vazir,
                            fontWeight = FontWeight.Bold, fontSize = 16.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if ((row.movie?.title ?: row.title) != row.title) {
                            Text(row.title, color = BoxFeatureMuted, fontFamily = Vazir,
                                fontSize = 12.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                        }
                        Text(current.grossLabel, color = BoxFeatureMuted,
                            fontFamily = Vazir, fontSize = 12.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(moneyLabel(row.gross), color = Color.White,
                            fontFamily = Vazir, fontWeight = FontWeight.Bold,
                            fontSize = 18.sp)
                        val movement = when {
                            row.isNew -> "جدید" to Color(0xFF5FE08A)
                            row.lastRank == null -> "—" to BoxFeatureMuted
                            row.lastRank > row.rank ->
                                "صعود ${boxFaNum(row.lastRank - row.rank)}" to
                                    Color(0xFF5FE08A)
                            row.lastRank < row.rank ->
                                "نزول ${boxFaNum(row.rank - row.lastRank)}" to BoxFeatureMuted
                            else -> "—" to BoxFeatureMuted
                        }
                        Text(movement.first, color = movement.second,
                            fontFamily = Vazir, fontWeight = FontWeight.Bold,
                            fontSize = 12.sp)
                        if (row.estimated) Text("برآوردی",
                            color = Color(0xFFFFC46B), fontFamily = Vazir,
                            fontSize = 11.sp)
                        IconButton(onClick = { resolve(row, smart = true) },
                            modifier = Modifier.size(34.dp)) {
                            if (resolvingTitle == row.title) {
                                CircularProgressIndicator(color = Red,
                                    modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.Notifications, "اعلان هوشمند",
                                    tint = BoxFeatureMuted, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(BoxFeatureCard)
                        .border(1.dp, BoxFeatureBorder, RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.BarChart, null, tint = Color(0xFFFFC46B),
                        modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("با زدن هر فیلم، کیفیت‌های موجود و اعلان انتشار را ببین",
                            color = Color.White, fontFamily = Vazir, fontSize = 14.sp)
                        Text(current.sourceNote, color = BoxFeatureMuted,
                            fontFamily = Vazir, fontSize = 11.sp, lineHeight = 18.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

// ---------------- اعلان هوشمند ----------------

@Composable
private fun SmartToggleRow(title: String, subtitle: String, checked: Boolean,
                           onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(BoxFeatureCard)
            .border(1.dp, BoxFeatureBorder, RoundedCornerShape(20.dp))
            .clickable { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Notifications, null,
            tint = if (checked) Red else BoxFeatureMuted,
            modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(subtitle, color = BoxFeatureMuted, fontFamily = Vazir,
                fontSize = 13.sp)
        }
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Red,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = Color(0xFF3A3A40),
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

@Composable
fun SmartNotificationScreen(movie: Movie, seasonHint: Int = 0,
                            episodeHint: Int = 0, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val existing = remember(movie.id, movie.imdb) {
        FavNotify.smartRuleFor(ctx, movie)
    }
    var newEpisode by remember { mutableStateOf(existing?.newEpisode ?: true) }
    var goodQuality by remember { mutableStateOf(existing?.goodQuality ?: true) }
    var persianDub by remember { mutableStateOf(existing?.persianDub ?: false) }
    var persianSubtitle by remember {
        mutableStateOf(existing?.persianSubtitle ?: true)
    }
    var minQuality by remember { mutableIntStateOf(existing?.minQuality ?: 1080) }
    var nextInfo by remember { mutableStateOf<String>("") }
    var saving by remember { mutableStateOf(false) }
    val inList = remember(movie.id, movie.imdb) { Library.isWatchlisted(ctx, movie) }

    LaunchedEffect(movie.id) {
        if (movie.isTv) {
            val next = try {
                withContext(Dispatchers.IO) {
                    Api.tmdbNextEpisode(Prefs.tmdbKey(ctx), movie)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            nextInfo = when {
                next != null -> {
                    val date = runCatching { LocalDate.parse(next.airDate) }
                        .getOrNull()
                    "فصل ${boxFaNum(next.season)} • قسمت بعدی: قسمت ${boxFaNum(next.episode)}" +
                        if (date != null) " • ${boxJalaliLabel(date, withYear = true)}"
                        else ""
                }
                seasonHint > 0 && episodeHint > 0 ->
                    "فصل ${boxFaNum(seasonHint)} • قسمت ${boxFaNum(episodeHint)}"
                seasonHint > 0 -> "فصل ${boxFaNum(seasonHint)}"
                else -> "سریال"
            }
        } else {
            nextInfo = listOf("فیلم",
                if (movie.year > 0) boxFaNum(movie.year) else "")
                .filter { it.isNotBlank() }.joinToString(" • ")
        }
    }

    val preview = remember(newEpisode, goodQuality, persianDub,
        persianSubtitle, minQuality, movie.title, movie.isTv) {
        val subject = if (movie.isTv) "قسمت تازه «${movie.title}»"
            else "«${movie.title}»"
        when {
            goodQuality && minQuality > 0 ->
                "$subject با کیفیت ${minQuality}p رسید"
            goodQuality -> "$subject با کیفیت خوب رسید"
            movie.isTv && newEpisode -> "$subject منتشر شد"
            persianDub -> "دوبله فارسی $subject آمد"
            persianSubtitle -> "زیرنویس فارسی $subject آمد"
            else -> "برای «${movie.title}» اعلانی انتخاب نشده است"
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            BoxFeatureHeader("اعلان هوشمند",
                "خبرت می‌کنیم؛ لازم نیست هی سر بزنی")
            Spacer(Modifier.height(18.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                    .background(BoxFeatureCard)
                    .border(1.dp, BoxFeatureBorder, RoundedCornerShape(22.dp))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NetImage(movie.poster,
                    Modifier.width(92.dp).height(112.dp)
                        .clip(RoundedCornerShape(16.dp)), movie.title.take(1))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(movie.title, color = Color.White, fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 21.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val original = movie.englishTitle.ifBlank { movie.originalTitle }
                    if (original.isNotBlank() && original != movie.title) {
                        Text(original, color = BoxFeatureMuted, fontFamily = Vazir,
                            fontSize = 13.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(7.dp))
                    Text(nextInfo, color = Color(0xFFFF3B47), fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 14.sp,
                        lineHeight = 22.sp)
                    if (inList) {
                        Spacer(Modifier.height(7.dp))
                        Box(Modifier.clip(RoundedCornerShape(50)).background(Red)
                            .padding(horizontal = 14.dp, vertical = 5.dp)) {
                            Text("در لیست من", color = Color.White,
                                fontFamily = Vazir, fontWeight = FontWeight.Bold,
                                fontSize = 12.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("چه وقت خبرت کنیم؟", color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 20.sp)
        }
        if (movie.isTv) {
            item {
                SmartToggleRow("قسمت جدید منتشر شد",
                    "به محض آمدن قسمت تازه", newEpisode) { newEpisode = it }
            }
        }
        item {
            SmartToggleRow("کیفیت خوب رسید",
                if (minQuality > 0)
                    "${minQuality}p یا بهتر، بدون نسخه دوربینی"
                else "هر کیفیت واقعی، بدون نسخه دوربینی",
                goodQuality) { goodQuality = it }
        }
        item {
            SmartToggleRow("دوبله فارسی آمد", "فقط نسخه دوبله‌شده",
                persianDub) { persianDub = it }
        }
        item {
            SmartToggleRow("زیرنویس فارسی آمد", "زیرنویس چسبیده یا جدا",
                persianSubtitle) { persianSubtitle = it }
        }
        item {
            Spacer(Modifier.height(4.dp))
            Text("حداقل کیفیت", color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(720 to "720p", 1080 to "1080p", 2160 to "2160p",
                    0 to "هر کیفیتی").forEach { (value, label) ->
                    val isSelected = minQuality == value
                    Box(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(if (isSelected) Red else Color(0xFF26262C))
                            .border(1.dp, if (isSelected) Red else BoxFeatureBorder,
                                RoundedCornerShape(50))
                            .clickable { minQuality = value }
                            .padding(horizontal = 20.dp, vertical = 9.dp),
                    ) {
                        Text(label, color = Color.White, fontFamily = Vazir,
                            fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(BoxFeatureCard)
                    .border(1.dp, BoxFeatureBorder, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(54.dp).clip(RoundedCornerShape(14.dp))
                        .background(Red),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("F", color = Color.White, fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 28.sp)
                }
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text("فریم • همین حالا", color = BoxFeatureMuted,
                        fontFamily = Vazir, fontSize = 12.sp)
                    Text(preview, color = Color.White, fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 15.sp,
                        lineHeight = 24.sp)
                    Text("برای پخش بزن", color = Color(0xFFFF3B47),
                        fontFamily = Vazir, fontWeight = FontWeight.Bold,
                        fontSize = 12.sp)
                }
            }
            if (!FavNotify.hasPermission(ctx)) {
                Spacer(Modifier.height(10.dp))
                Text("اجازه اعلان گوشی داده نشده است؛ اعلان داخل فریم می‌آید، " +
                    "ولی برای نوتیفیکیشن گوشی اجازه اعلان را روشن کن.",
                    color = Color(0xFFFFC46B), fontFamily = Vazir,
                    fontSize = 13.sp, lineHeight = 22.sp)
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    if (saving) return@Button
                    saving = true
                    val rule = SmartRule(
                        key = existing?.key ?: FavNotify.smartKey(movie),
                        movie = movie,
                        newEpisode = movie.isTv && newEpisode,
                        goodQuality = goodQuality,
                        persianDub = persianDub,
                        persianSubtitle = persianSubtitle,
                        minQuality = minQuality,
                        seasonHint = seasonHint,
                        episodeHint = episodeHint,
                    )
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                FavNotify.saveSmartRuleWithBaseline(ctx, rule)
                            }
                            Toast.makeText(ctx,
                                if (rule.anyEnabled) "اعلان هوشمند ذخیره شد"
                                else "اعلان هوشمند این عنوان خاموش شد",
                                Toast.LENGTH_SHORT).show()
                            onBack()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Toast.makeText(ctx,
                                "ذخیره اعلان ناموفق بود؛ دوباره تلاش کن",
                                Toast.LENGTH_LONG).show()
                        } finally {
                            saving = false
                        }
                    }
                },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth().height(58.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Red),
                shape = RoundedCornerShape(50),
            ) {
                if (saving) {
                    CircularProgressIndicator(color = Color.White,
                        modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(9.dp))
                    Text("در حال ذخیره و بررسی وضعیت فعلی…", color = Color.White,
                        fontFamily = Vazir, fontWeight = FontWeight.Bold,
                        fontSize = 15.sp)
                } else {
                    Icon(Icons.Filled.Check, null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("ذخیره اعلان", color = Color.White, fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
