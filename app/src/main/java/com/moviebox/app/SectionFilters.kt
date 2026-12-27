package com.moviebox.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import java.text.Normalizer

enum class SectionSort(val label: String) {
    SECTION("ترتیب بخش"),
    RATING("امتیاز IMDb"),
    NEWEST("جدیدترین"),
    OLDEST("قدیمی‌ترین"),
    POPULAR("محبوب‌ترین"),
}

enum class SectionType(val label: String) {
    ALL("همه"),
    MOVIE("فیلم"),
    TV("سریال"),
}

/**
 * فیلتر واقعی یک بخش خانه. روی همان عنوان‌های بخش اعمال می‌شود و صفحه‌بندی
 * هنگام فعال بودن، صفحه‌های بعدی همان بخش را می‌گردد تا نتیجه کافی پیدا شود.
 */
data class SectionFilter(
    val query: String = "",
    val genres: Set<String> = emptySet(),
    val allGenres: Boolean = false,
    val minRating: Double = 0.0,
    val yearFrom: Int = 0,
    val yearTo: Int = 0,
    val topImdb: Boolean = false,
    val sort: SectionSort = SectionSort.SECTION,
    val type: SectionType = SectionType.ALL,
) {
    val isActive: Boolean get() = query.isNotBlank() || genres.isNotEmpty() ||
        minRating > 0.0 || yearFrom > 0 || yearTo > 0 || topImdb ||
        sort != SectionSort.SECTION || type != SectionType.ALL

    val activeCount: Int get() = listOf(
        query.isNotBlank(), genres.isNotEmpty(), minRating > 0.0,
        yearFrom > 0 || yearTo > 0, topImdb,
        sort != SectionSort.SECTION, type != SectionType.ALL,
    ).count { it }

    fun matches(movie: Movie): Boolean {
        if (type == SectionType.MOVIE && movie.isTv) return false
        if (type == SectionType.TV && !movie.isTv) return false
        val rating = movie.rating.takeIf { it.isFinite() } ?: 0.0
        if (minRating > 0.0 && rating < minRating) return false
        if (topImdb && rating < 8.0) return false
        if (yearFrom > 0 && (movie.year <= 0 || movie.year < yearFrom)) return false
        if (yearTo > 0 && (movie.year <= 0 || movie.year > yearTo)) return false
        if (query.isNotBlank()) {
            val wanted = normalizeFilterText(query)
            val haystack = listOf(movie.title, movie.originalTitle, movie.englishTitle)
                .joinToString(" ") { normalizeFilterText(it) }
            if (wanted.split(' ').filter { it.isNotBlank() }.any { it !in haystack }) return false
        }
        if (genres.isNotEmpty()) {
            val checks = genres.map { genre -> movieHasGenre(movie, genre) }
            if (if (allGenres) checks.any { !it } else checks.none { it }) return false
        }
        return true
    }

    fun apply(movies: List<Movie>): List<Movie> {
        val filtered = movies.filter(::matches)
        return when (sort) {
            SectionSort.SECTION -> filtered
            SectionSort.RATING -> filtered.sortedWith(
                compareByDescending<Movie> { it.rating.takeIf { r -> r.isFinite() } ?: 0.0 }
                    .thenByDescending { it.popularity.takeIf { p -> p.isFinite() } ?: 0.0 })
            SectionSort.NEWEST -> filtered.sortedWith(
                compareByDescending<Movie> { it.year }
                    .thenByDescending { it.rating.takeIf { r -> r.isFinite() } ?: 0.0 })
            SectionSort.OLDEST -> filtered.sortedWith(
                compareBy<Movie> { if (it.year > 0) it.year else Int.MAX_VALUE }
                    .thenByDescending { it.rating.takeIf { r -> r.isFinite() } ?: 0.0 })
            SectionSort.POPULAR -> filtered.sortedWith(
                compareByDescending<Movie> { it.popularity.takeIf { p -> p.isFinite() } ?: 0.0 }
                    .thenByDescending { it.rating.takeIf { r -> r.isFinite() } ?: 0.0 })
        }
    }

    fun summary(): List<String> = buildList {
        if (query.isNotBlank()) add("«${query.trim()}»")
        if (genres.isNotEmpty()) add(genres.joinToString(if (allGenres) " + " else "، "))
        if (topImdb) add("آثار برتر IMDb")
        if (minRating > 0.0) add("امتیاز ${formatFilterRating(minRating)}+")
        when {
            yearFrom > 0 && yearTo > 0 -> add("$yearFrom تا $yearTo")
            yearFrom > 0 -> add("از $yearFrom")
            yearTo > 0 -> add("تا $yearTo")
        }
        if (type != SectionType.ALL) add(type.label)
        if (sort != SectionSort.SECTION) add(sort.label)
    }
}

fun formatFilterRating(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString()
    else String.format(java.util.Locale.US, "%.1f", value)

private fun normalizeFilterText(raw: String): String {
    val folded = Normalizer.normalize(raw, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .lowercase()
        .replace('ي', 'ی').replace('ك', 'ک')
        .replace('\u200c', ' ')
    return folded.replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
}

/** نام‌های معادل ژانر در TMDB/کاتالوگ/YTS؛ تطبیق دقیق واژه‌ای، نه حدسی. */
private val SECTION_GENRE_ALIASES: Map<String, Set<String>> = mapOf(
    "اکشن" to setOf("اکشن", "action", "اکشن و ماجراجویی", "action adventure"),
    "ماجراجویی" to setOf("ماجراجویی", "adventure", "اکشن و ماجراجویی", "action adventure"),
    "انیمیشن" to setOf("انیمیشن", "animation", "کارتون"),
    "کمدی" to setOf("کمدی", "comedy"),
    "جنایی" to setOf("جنایی", "crime", "پلیسی"),
    "مستند" to setOf("مستند", "documentary"),
    "درام" to setOf("درام", "drama"),
    "خانوادگی" to setOf("خانوادگی", "family"),
    "فانتزی" to setOf("فانتزی", "fantasy", "علمی تخیلی و فانتزی", "sci fi fantasy"),
    "تاریخی" to setOf("تاریخی", "history", "زندگی نامه", "biography"),
    "ترسناک" to setOf("ترسناک", "horror", "وحشت"),
    "معمایی" to setOf("معمایی", "mystery"),
    "عاشقانه" to setOf("عاشقانه", "romance", "رمانتیک"),
    "علمی‌تخیلی" to setOf("علمی تخیلی", "science fiction", "sci fi",
        "علمی تخیلی و فانتزی", "sci fi fantasy"),
    "هیجانی" to setOf("هیجانی", "thriller", "هیجان انگیز"),
    "جنگی" to setOf("جنگی", "war", "جنگی و سیاسی", "war politics"),
    "وسترن" to setOf("وسترن", "western"),
    "موزیکال" to setOf("موزیکال", "musical", "موزیک", "music"),
)

private fun movieHasGenre(movie: Movie, genre: String): Boolean {
    val ids = SMART_GENRES[genre]
    // شناسه ژانر کاتالوگ منبع دوم با TMDB یکی نیست؛ برای آن فقط نام ژانر ملاک است.
    if (ids != null && movie.genreIds.isNotEmpty() && !movie.id.startsWith("cc")) {
        val wanted = if (movie.isTv) ids.second else ids.first
        if (wanted in movie.genreIds) return true
        // بعضی عنوان‌های محلی شناسه ژانر فیلم و سریال را قاطی ذخیره کرده‌اند.
        if (ids.first in movie.genreIds || ids.second in movie.genreIds) return true
    }
    val aliases = SECTION_GENRE_ALIASES[genre].orEmpty()
        .map(::normalizeFilterText).toSet()
    return movie.genres.any { normalizeFilterText(it) in aliases }
}

/** دکمه فیلتر کنار عنوان هر بخش؛ فعال بودن با قرمز و شمار انتخاب‌ها معلوم است. */
@Composable
fun SectionFilterButton(filter: SectionFilter, onClick: () -> Unit) {
    val active = filter.isActive
    Box(
        Modifier.size(38.dp).clip(CircleShape)
            .background(if (active) Red else Color(0xFF1C1C22))
            .border(1.dp, if (active) Red else Color(0xFF34343E), CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Tune, "فیلتر این بخش", tint = Color.White,
            modifier = Modifier.size(20.dp))
        if (active) {
            Box(
                Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-3).dp)
                    .size(17.dp).clip(CircleShape).background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                Text(filter.activeCount.toString(), color = Red, fontSize = 10.sp,
                    fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SectionFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, fontFamily = Vazir, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal) },
        leadingIcon = if (selected) ({
            Icon(Icons.Filled.Check, null, modifier = Modifier.size(16.dp))
        }) else null,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = Red,
            selectedLabelColor = Color.White,
            selectedLeadingIconColor = Color.White,
            containerColor = Color(0xFF1C1C22),
            labelColor = Silver,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true, selected = selected,
            borderColor = Color(0xFF34343E), selectedBorderColor = Red),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterChipFlow(content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
private fun FilterSectionTitle(text: String) {
    Text(text, color = Color.White, fontFamily = Vazir,
        fontWeight = FontWeight.Bold, fontSize = 15.sp)
    Spacer(Modifier.height(8.dp))
}

/** پاپ‌آپ فیلتر هر بخش؛ اعمال و پاک‌کردن هر دو واقعی‌اند. */
@Composable
fun SectionFilterDialog(
    sectionTitle: String,
    current: SectionFilter,
    onDismiss: () -> Unit,
    onApply: (SectionFilter) -> Unit,
) {
    var draft by remember(sectionTitle, current) { mutableStateOf(current) }
    val ratings = listOf(0.0, 6.0, 7.0, 7.5, 8.0, 8.5)
    val years = listOf(
        Triple("همه سال‌ها", 0, 0),
        Triple("۲۰۲۴ به بعد", 2024, 0),
        Triple("۲۰۲۰ به بعد", 2020, 0),
        Triple("دهه ۲۰۱۰", 2010, 2019),
        Triple("دهه ۲۰۰۰", 2000, 2009),
        Triple("کلاسیک، قبل از ۲۰۰۰", 0, 1999),
    )

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFF111116),
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.92f),
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 14.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(Red),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Tune, null, tint = Color.White,
                            modifier = Modifier.size(21.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("فیلتر این بخش", color = Color.White, fontFamily = Vazir,
                            fontWeight = FontWeight.Bold, fontSize = 19.sp)
                        Text(sectionTitle, color = Silver, fontFamily = Vazir,
                            fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, "بستن", tint = Color.White)
                    }
                }
                HorizontalDivider(color = Color(0xFF292932))
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                ) {
                    OutlinedTextField(
                        value = draft.query,
                        onValueChange = { draft = draft.copy(query = it) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = {
                            Text("نام فیلم یا سریال در همین بخش", color = Silver, fontFamily = Vazir)
                        },
                        leadingIcon = { Icon(Icons.Filled.Search, null, tint = Silver) },
                        trailingIcon = if (draft.query.isNotEmpty()) ({
                            IconButton(onClick = { draft = draft.copy(query = "") }) {
                                Icon(Icons.Filled.Close, "پاک کردن نام", tint = Silver)
                            }
                        }) else null,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Red, unfocusedBorderColor = Color(0xFF34343E),
                            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                            cursorColor = Red,
                        ),
                    )
                    Spacer(Modifier.height(20.dp))

                    FilterSectionTitle("فیلترهای معروف")
                    FilterChipFlow {
                        SectionFilterChip("آثار برتر IMDb", draft.topImdb) {
                            val enabled = !draft.topImdb
                            draft = draft.copy(
                                topImdb = enabled,
                                sort = if (enabled) SectionSort.RATING else draft.sort,
                            )
                        }
                        SectionFilterChip("امتیاز ۷ به بالا", draft.minRating == 7.0) {
                            draft = draft.copy(minRating = if (draft.minRating == 7.0) 0.0 else 7.0)
                        }
                        SectionFilterChip("جدیدهای ۲۰۲۴ به بعد",
                            draft.yearFrom == 2024 && draft.yearTo == 0) {
                            draft = if (draft.yearFrom == 2024 && draft.yearTo == 0)
                                draft.copy(yearFrom = 0, yearTo = 0)
                            else draft.copy(yearFrom = 2024, yearTo = 0)
                        }
                        SectionFilterChip("کلاسیک‌ها",
                            draft.yearFrom == 0 && draft.yearTo == 1999) {
                            draft = if (draft.yearFrom == 0 && draft.yearTo == 1999)
                                draft.copy(yearFrom = 0, yearTo = 0)
                            else draft.copy(yearFrom = 0, yearTo = 1999)
                        }
                        SectionFilterChip("محبوب‌ترین‌ها", draft.sort == SectionSort.POPULAR) {
                            draft = draft.copy(sort = if (draft.sort == SectionSort.POPULAR)
                                SectionSort.SECTION else SectionSort.POPULAR)
                        }
                    }
                    Spacer(Modifier.height(22.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Star, null, tint = Color(0xFFFFC107),
                            modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(6.dp))
                        FilterSectionTitle("حداقل امتیاز IMDb")
                    }
                    FilterChipFlow {
                        ratings.forEach { rating ->
                            SectionFilterChip(
                                if (rating == 0.0) "همه" else "${formatFilterRating(rating)}+",
                                draft.minRating == rating,
                            ) { draft = draft.copy(minRating = rating) }
                        }
                    }
                    Spacer(Modifier.height(22.dp))

                    FilterSectionTitle("ژانر")
                    FilterChipFlow {
                        SMART_GENRES.keys.forEach { genre ->
                            SectionFilterChip(genre, genre in draft.genres) {
                                draft = draft.copy(genres = if (genre in draft.genres)
                                    draft.genres - genre else draft.genres + genre)
                            }
                        }
                    }
                    if (draft.genres.size > 1) {
                        Spacer(Modifier.height(10.dp))
                        FilterChipFlow {
                            SectionFilterChip("هرکدام از ژانرها", !draft.allGenres) {
                                draft = draft.copy(allGenres = false)
                            }
                            SectionFilterChip("همه ژانرها با هم", draft.allGenres) {
                                draft = draft.copy(allGenres = true)
                            }
                        }
                    }
                    Spacer(Modifier.height(22.dp))

                    FilterSectionTitle("سال ساخت")
                    FilterChipFlow {
                        years.forEach { (label, from, to) ->
                            SectionFilterChip(label,
                                draft.yearFrom == from && draft.yearTo == to) {
                                draft = draft.copy(yearFrom = from, yearTo = to)
                            }
                        }
                    }
                    Spacer(Modifier.height(22.dp))

                    FilterSectionTitle("نوع اثر")
                    FilterChipFlow {
                        SectionType.entries.forEach { type ->
                            SectionFilterChip(type.label, draft.type == type) {
                                draft = draft.copy(type = type)
                            }
                        }
                    }
                    Spacer(Modifier.height(22.dp))

                    FilterSectionTitle("مرتب‌سازی")
                    FilterChipFlow {
                        SectionSort.entries.forEach { sort ->
                            SectionFilterChip(sort.label, draft.sort == sort) {
                                draft = draft.copy(sort = sort)
                            }
                        }
                    }
                }
                HorizontalDivider(color = Color(0xFF292932))
                Row(
                    Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = { draft = SectionFilter() },
                        modifier = Modifier.weight(1f).height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF3A3A46)),
                    ) {
                        Text("پاک کردن همه", fontFamily = Vazir, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { onApply(draft) },
                        modifier = Modifier.weight(1.35f).height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Red),
                    ) {
                        Text("اعمال فیلتر", color = Color.White, fontFamily = Vazir,
                            fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                }
            }
        }
    }
}

/** خلاصه انتخاب‌های فعال زیر عنوان بخش، با پاک‌کردن سریع. */
@Composable
fun ActiveSectionFilterBar(filter: SectionFilter, onClear: () -> Unit) {
    if (!filter.isActive) return
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            filter.summary().joinToString(" • "),
            color = Color(0xFFFF8A94), fontFamily = Vazir, fontSize = 12.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onClear, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
            Icon(Icons.Filled.Close, null, tint = Red, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(3.dp))
            Text("پاک کردن", color = Red, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
    }
}
