package com.moviebox.app

/**
 * منطق «هوشمند» فریم بدون هیچ کلید هوش مصنوعی: فهم درخواست فارسی کاربر
 * (نوع، ژانر، حال‌وهوا، سال، امتیاز، زبان، «مثلِ فلان عنوان») و تبدیلش به
 * جستجوی TMDB. اگر کاربر کلید اختیاری هوش مصنوعی وارد کرده باشد، خروجی آن
 * فقط روی همین ساختار سوار می‌شود و در هر خطا به همین مسیر برمی‌گردیم.
 */
enum class SmartType { ANY, MOVIE, TV, ANIME }

data class SmartIntent(
    val type: SmartType = SmartType.ANY,
    val genres: List<String> = emptyList(),
    val similarTo: String = "",
    val keywords: String = "",
    val yearFrom: Int = 0,
    val yearTo: Int = 0,
    val minRating: Double = 0.0,
    val language: String = "",
    val summary: String = "",
)

/** ژانر فارسی -> (آی‌دی فیلم TMDB، آی‌دی سریال TMDB)؛ آی‌دی‌ها یکی نیستند. */
val SMART_GENRES: Map<String, Pair<Int, Int>> = linkedMapOf(
    "اکشن" to (28 to 10759),
    "ماجراجویی" to (12 to 10759),
    "انیمیشن" to (16 to 16),
    "کمدی" to (35 to 35),
    "جنایی" to (80 to 80),
    "مستند" to (99 to 99),
    "درام" to (18 to 18),
    "خانوادگی" to (10751 to 10751),
    "فانتزی" to (14 to 10765),
    "تاریخی" to (36 to 36),
    "ترسناک" to (27 to 9648),
    "معمایی" to (9648 to 9648),
    "عاشقانه" to (10749 to 18),
    "علمی‌تخیلی" to (878 to 10765),
    "هیجانی" to (53 to 9648),
    "جنگی" to (10752 to 10768),
    "وسترن" to (37 to 37),
    "موزیکال" to (10402 to 10764),
)

private val GENRE_KEYWORDS: Map<String, List<String>> = mapOf(
    "اکشن" to listOf("اکشن", "بزن‌بزن", "بزن بزن", "رزمی", "نبرد", "حماسی", "پرهیجان", "پر هیجان"),
    "ماجراجویی" to listOf("ماجراجویی", "ماجراجویانه", "سفر"),
    "انیمیشن" to listOf("انیمیشن", "کارتون", "کارتونی"),
    "کمدی" to listOf("کمدی", "خنده‌دار", "خنده دار", "طنز", "شاد", "بخندم", "خنده"),
    "جنایی" to listOf("جنایی", "مافیا", "گانگستر", "قاچاق", "دزدی", "سرقت", "پلیسی"),
    "مستند" to listOf("مستند"),
    "درام" to listOf("درام", "غمگین", "گریه", "احساسی", "تأثیرگذار", "تاثیرگذار", "تاریک", "سنگین", "عمیق"),
    "خانوادگی" to listOf("خانوادگی", "کودک", "بچه", "نوجوان"),
    "فانتزی" to listOf("فانتزی", "جادویی", "جادو", "اژدها", "افسانه‌ای", "افسانه ای"),
    "تاریخی" to listOf("تاریخی", "قدیمی", "باستانی"),
    "ترسناک" to listOf("ترسناک", "وحشت", "ترس", "جن", "ارواح", "زامبی"),
    "معمایی" to listOf("معمایی", "رازآلود", "راز آلود", "کارآگاهی", "کاراگاهی", "قتل"),
    "عاشقانه" to listOf("عاشقانه", "عشقی", "رمانتیک", "عشق"),
    "علمی‌تخیلی" to listOf("علمی‌تخیلی", "علمی تخیلی", "فضایی", "فضا", "ربات", "آینده", "بیگانه"),
    "هیجانی" to listOf("هیجانی", "هیجان", "دلهره", "تعلیق", "نفس‌گیر", "نفس گیر"),
    "جنگی" to listOf("جنگی", "جنگ"),
    "وسترن" to listOf("وسترن", "کابوی"),
    "موزیکال" to listOf("موزیکال", "موسیقی"),
)

private val LANGUAGE_KEYWORDS: Map<String, String> = mapOf(
    "ایرانی" to "fa", "فارسی" to "fa", "ترکی" to "tr", "ترکیه" to "tr",
    "کره‌ای" to "ko", "کره ای" to "ko", "ژاپنی" to "ja", "هندی" to "hi",
    "فرانسوی" to "fr", "انگلیسی" to "en", "آمریکایی" to "en", "اسپانیایی" to "es",
)

private val STOP_WORDS = setOf(
    "یه", "یک", "میخوام", "می‌خوام", "میخواهم", "باشه", "باشد", "معرفی", "پیشنهاد",
    "کن", "بده", "بدید", "لطفا", "لطفاً", "برام", "برایم", "فیلم", "سریال", "انیمه",
    "مثل", "شبیه", "مانند", "زیاد", "کم", "خیلی", "قوی", "خوب", "عالی", "دیدن",
    "ببینم", "تماشا", "امشب", "امروز", "داستان", "داستانش", "درباره", "که", "و",
    "با", "از", "به", "در", "رو", "را", "های", "ها", "است", "هست", "باشند",
    "جدید", "تازه", "امتیاز", "بالا", "بهترین", "شاهکار", "محبوب", "معروف",
)

/** نرمال‌سازی فارسی: ی/ک عربی، ارقام فارسی و نیم‌فاصله‌های اضافه. */
fun normalizeFa(text: String): String = text
    .replace('ي', 'ی').replace('ك', 'ک').replace('ة', 'ه')
    .map { c -> if (c in '۰'..'۹') '0' + (c - '۰') else c }
    .joinToString("")
    .replace(Regex("\\s+"), " ")
    .trim()

private fun extractSimilarTo(q: String): String {
    val m = Regex("""(?:مثل|شبیه|مانند)\s+(.+)""").find(q) ?: return ""
    var rest = m.groupValues[1].trim().trim('«', '»', '"', '\'')
    // دنباله‌های دستوری درخواست از اسم عنوان جدا شوند
    val tails = listOf(
        "میخوام", "می‌خوام", "معرفی کن", "پیشنهاد بده", "پیشنهاد کن", "باشه",
        "اکشنش زیاد", "اکشن زیاد", "داستان قوی", "داستانش قوی",
    )
    for (tail in tails) {
        val idx = rest.indexOf(tail)
        if (idx > 0) rest = rest.substring(0, idx)
    }
    return rest.trim().trim('«', '»', '"', '\'', '،', ',')
}

fun parseSmartIntent(raw: String, currentYear: Int = 2026): SmartIntent {
    val q = normalizeFa(raw)
    val lower = q.lowercase()
    val type = when {
        "انیمه" in q -> SmartType.ANIME
        "سریال" in q -> SmartType.TV
        "فیلم" in q -> SmartType.MOVIE
        else -> SmartType.ANY
    }
    val genres = mutableListOf<String>()
    for ((genre, words) in GENRE_KEYWORDS) {
        if (words.any { it in q } && genre !in genres) genres += genre
    }
    if (type == SmartType.ANIME && "انیمیشن" !in genres) genres.add(0, "انیمیشن")

    val language = LANGUAGE_KEYWORDS.entries.firstOrNull { it.key in q }?.value
        ?: if (type == SmartType.ANIME) "ja" else ""

    var yearFrom = 0
    var yearTo = 0
    Regex("""(19|20)\d{2}""").find(q)?.value?.toIntOrNull()?.let { yearFrom = it; yearTo = it }
    if (yearFrom == 0 && ("جدید" in q || "تازه" in q)) yearFrom = currentYear - 2
    if ("کلاسیک" in q) yearTo = 1980

    val minRating = when {
        "شاهکار" in q || "بهترین" in q -> 8.0
        "امتیاز بالا" in q || "امتیازش بالا" in q -> 7.5
        else -> 0.0
    }

    val similarTo = extractSimilarTo(q)

    // کلمات باقی‌مانده برای جستجوی داستانی (وقتی اسم عنوان را نمی‌داند)
    val genreWords = GENRE_KEYWORDS.values.flatten().toSet() + SMART_GENRES.keys
    val keywords = if (similarTo.isNotBlank()) "" else q
        .replace(Regex("[«»\"'،,.!?؟:؛]"), " ")
        .split(" ")
        .filter { it.length > 2 && it !in STOP_WORDS && it !in genreWords &&
            it !in LANGUAGE_KEYWORDS.keys && !it.all { c -> c.isDigit() } }
        .joinToString(" ")

    val parts = mutableListOf<String>()
    parts += when (type) {
        SmartType.ANIME -> "انیمه"
        SmartType.TV -> "سریال"
        SmartType.MOVIE -> "فیلم"
        SmartType.ANY -> "فیلم و سریال"
    }
    if (genres.isNotEmpty()) parts += genres.joinToString(" و ")
    if (similarTo.isNotBlank()) parts += "شبیه «$similarTo»"
    if (minRating > 0) parts += "امتیاز بالا"
    if (yearFrom > 0 && yearTo == yearFrom) parts += "سال ${faDigits(yearFrom)}"
    else if (yearFrom > 0) parts += "جدید"

    return SmartIntent(
        type = type, genres = genres, similarTo = similarTo, keywords = keywords,
        yearFrom = yearFrom, yearTo = yearTo, minRating = minRating,
        language = language, summary = parts.joinToString(" • "),
    )
}

/** درصد تطابق نمایشی بر اساس رتبه در نتیجه‌ها و امتیاز عنوان. */
fun smartMatchPercent(index: Int, rating: Double): Int {
    val base = 97 - index * 2 + ((rating - 7.0) * 2).toInt()
    return base.coerceIn(68, 99)
}

data class SmartPick<T>(val item: T, val reason: String, val votes: Int)

/**
 * ادغام پیشنهادها از چند بذر سلیقه: تکراری‌ها حذف، هرچه از بذرهای بیشتری
 * پیشنهاد شده بالاتر؛ دلیل اولین بذر می‌ماند.
 */
fun <T> dedupeRecommendations(
    picks: List<Pair<T, String>>,
    keyOf: (T) -> String,
    excludeKeys: Set<String> = emptySet(),
    limit: Int = 20,
): List<SmartPick<T>> {
    val byKey = LinkedHashMap<String, SmartPick<T>>()
    for ((item, reason) in picks) {
        val key = keyOf(item)
        if (key in excludeKeys) continue
        val old = byKey[key]
        byKey[key] = if (old == null) SmartPick(item, reason, 1)
                     else old.copy(votes = old.votes + 1)
    }
    return byKey.values.sortedByDescending { it.votes }.take(limit)
}

/** قسمت قبلی برای خلاصه: (فصل، قسمت) یا null برای قسمت اول فصل اول. */
fun previousEpisode(season: Int, episode: Int, prevSeasonLastEpisode: Int = 0): Pair<Int, Int>? = when {
    episode > 1 -> season to episode - 1
    season > 1 && prevSeasonLastEpisode > 0 -> (season - 1) to prevSeasonLastEpisode
    season > 1 -> (season - 1) to -1 // قسمت آخر فصل قبل هنوز معلوم نیست؛ از TMDB گرفته می‌شود
    else -> null
}

/**
 * فیلتر سخت همهٔ نتیجه‌ها برای هر نوع درخواست: نوع، انیمه‌بودن، همهٔ
 * ژانرهای خواسته‌شده، زبان، امتیاز و بازهٔ سال باید واقعاً روی عنوان باشد؛
 * پیشنهاد خام TMDB به‌تنهایی قابل اعتماد نیست.
 */
fun matchesSmartIntent(movie: Movie, intent: SmartIntent): Boolean {
    if (intent.type == SmartType.ANIME) {
        if (16 !in movie.genreIds) return false
        if (movie.originalLanguage.isNotBlank() && movie.originalLanguage != "ja") return false
    }
    if (intent.type == SmartType.MOVIE && movie.isTv) return false
    if (intent.type == SmartType.TV && !movie.isTv) return false
    for (g in intent.genres) {
        val ids = SMART_GENRES[g] ?: continue
        val wanted = if (movie.isTv) ids.second else ids.first
        if (movie.genreIds.isNotEmpty() && wanted !in movie.genreIds) return false
    }
    if (intent.language.isNotBlank() && movie.originalLanguage.isNotBlank() &&
        movie.originalLanguage != intent.language) return false
    if (intent.minRating > 0 && movie.rating in 0.1..intent.minRating - 0.5) return false
    if (intent.yearFrom > 0 && movie.year in 1 until intent.yearFrom) return false
    if (intent.yearTo > 0 && movie.year > intent.yearTo) return false
    return true
}

/** امتیاز ربط برای مرتب‌سازی: پیشنهاد چندبذری و ژانر مشترک بالاتر از محبوبیت خام. */
fun smartRelevance(movie: Movie, intent: SmartIntent, votes: Int): Double {
    var score = votes * 10.0 + movie.rating
    for (g in intent.genres) {
        val ids = SMART_GENRES[g] ?: continue
        val wanted = if (movie.isTv) ids.second else ids.first
        if (wanted in movie.genreIds) score += 3.0
    }
    if (intent.type == SmartType.ANIME && 16 in movie.genreIds) score += 5.0
    return score
}

// ---------- پروفایل سلیقه کاربر (آنبوردینگ) ----------

/** سلیقه‌ای که کاربر در آنبوردینگ/تنظیمات انتخاب کرده؛ مبنای پیشنهاد شخصی خانه. */
data class TasteProfile(
    val genres: List<String> = emptyList(),
    val types: List<String> = emptyList(),      // فیلم / سریال / انیمه
    val languages: List<String> = emptyList(),  // کد زبان: fa tr ko ja en
    val moods: List<String> = emptyList(),
    val freshness: String = "",                 // new / classic / any
) {
    val isEmpty get() = genres.isEmpty() && types.isEmpty() &&
        languages.isEmpty() && moods.isEmpty()
}

/** حال‌وهوا -> ژانرهای معادل در SMART_GENRES */
val TASTE_MOOD_GENRES: Map<String, List<String>> = linkedMapOf(
    "پرهیجان" to listOf("اکشن", "هیجانی"),
    "خنده‌دار" to listOf("کمدی"),
    "احساسی" to listOf("درام", "عاشقانه"),
    "تاریک و سنگین" to listOf("درام", "جنایی", "معمایی"),
    "خانوادگی" to listOf("خانوادگی"),
)

/** همه ژانرهای مؤثر سلیقه: انتخاب مستقیم + ژانرهای حال‌وهوا، بدون تکرار. */
fun tasteGenres(taste: TasteProfile): List<String> =
    (taste.genres + taste.moods.flatMap { TASTE_MOOD_GENRES[it].orEmpty() }).distinct()

/**
 * تبدیل سلیقه به چند نیت discover: هر نوع انتخابی × هر زبان انتخابی
 * (سقف ۶ نیت تا درخواست‌ها زیاد نشود). انیمه همیشه ژاپنی و انیمیشن است.
 */
fun tasteIntents(taste: TasteProfile, currentYear: Int = 2026): List<SmartIntent> {
    val genres = tasteGenres(taste)
    val types = taste.types.ifEmpty { listOf("فیلم", "سریال") }
    val yearFrom = if (taste.freshness == "new") currentYear - 3 else 0
    val yearTo = if (taste.freshness == "classic") 2000 else 0
    val out = mutableListOf<SmartIntent>()
    for (t in types) {
        val type = when (t) {
            "فیلم" -> SmartType.MOVIE
            "سریال" -> SmartType.TV
            "انیمه" -> SmartType.ANIME
            else -> SmartType.ANY
        }
        val langs = when {
            type == SmartType.ANIME -> listOf("ja")
            taste.languages.isNotEmpty() -> taste.languages
            else -> listOf("")
        }
        for (lang in langs) {
            val g = if (type == SmartType.ANIME)
                (listOf("انیمیشن") + genres).distinct() else genres
            out += SmartIntent(type = type, genres = g, language = lang,
                yearFrom = yearFrom, yearTo = yearTo, summary = "سلیقه تو")
        }
    }
    return out.take(6)
}

/**
 * فیلتر سلیقه‌ای: نوع/انیمه/زبان/سال سخت، ولی ژانر «حداقل یکی» است
 * (کاربر چند ژانر دوست دارد؛ لازم نیست همه روی یک عنوان باشد).
 */
fun matchesTasteIntent(movie: Movie, intent: SmartIntent): Boolean {
    if (intent.type == SmartType.ANIME) {
        if (16 !in movie.genreIds) return false
        if (movie.originalLanguage.isNotBlank() && movie.originalLanguage != "ja") return false
    }
    if (intent.type == SmartType.MOVIE && movie.isTv) return false
    if (intent.type == SmartType.TV && !movie.isTv) return false
    if (intent.language.isNotBlank() && movie.originalLanguage.isNotBlank() &&
        movie.originalLanguage != intent.language) return false
    if (intent.yearFrom > 0 && movie.year in 1 until intent.yearFrom) return false
    if (intent.yearTo > 0 && movie.year > intent.yearTo) return false
    val wanted = intent.genres.filter { it != "انیمیشن" }
    if (wanted.isNotEmpty() && movie.genreIds.isNotEmpty()) {
        val hit = wanted.any { g ->
            val ids = SMART_GENRES[g] ?: return@any false
            (if (movie.isTv) ids.second else ids.first) in movie.genreIds
        }
        if (!hit) return false
    }
    return true
}

/** دلیل مشخص هر کارت پیشنهاد بر اساس ژانر مشترک با سلیقه کاربر. */
fun tasteReason(movie: Movie, taste: TasteProfile): String {
    val shared = tasteGenres(taste).filter { g ->
        val ids = SMART_GENRES[g] ?: return@filter false
        (if (movie.isTv) ids.second else ids.first) in movie.genreIds
    }
    return when {
        shared.isNotEmpty() -> "چون ${shared.take(2).joinToString(" و ")} دوست داری"
        taste.moods.isNotEmpty() -> "مطابق حال‌وهوای ${taste.moods.first()}"
        else -> "بر اساس سلیقه‌ات"
    }
}
