package com.moviebox.app

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDate
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class HomeQuote(val text: String, val fullText: String, val movie: Movie)

/**
 * دیالوگ روزانه بالای خانه. ترتیب همه دیالوگ‌ها یک بار درهم چیده و روی گوشی
 * ذخیره می‌شود؛ هر روز فقط خانه بعدی همان ترتیب دیده می‌شود. تا وقتی همه
 * دیالوگ‌های یک چرخه دیده نشده‌اند هیچ‌کدام تکرار نمی‌شود و در شروع چرخه
 * تازه هم اولین دیالوگ با آخرین دیالوگ چرخه قبل یکی نیست.
 */
object HomeQuotes {
    private const val ORDER_KEY = "home_quote_order_v1"
    private const val POSITION_KEY = "home_quote_position_v1"
    private const val DAY_KEY = "home_quote_day_v1"

    // متن کامل هر دیالوگ؛ کپسول فقط وقتی بریده شود با لمس اول باز می‌شود.
    private val fullTexts = mapOf(
        278 to "امید، چیز خوبیه؛ شاید بهترین چیز، و چیزهای خوب هیچ‌وقت نمی‌میرن",
        238 to "پیشنهادی بهش می‌دم که نتونه ردش کنه",
        155 to "یا قهرمان می‌میری، یا اون‌قدر زنده می‌مونی که خودت شرور بشی",
        13 to "زندگی مثل یه جعبه شکلاته؛ هیچ‌وقت نمی‌دونی چی گیرت میاد",
        550 to "قانون اول باشگاه مشت‌زنی: درباره باشگاه مشت‌زنی حرف نمی‌زنی",
        27205 to "یه ایده می‌تونه دنیا رو عوض کنه و مسیر آدم‌ها رو از نو بسازه",
        157336 to "عشق تنها چیزیه که از زمان و فضا فراتر می‌ره",
        603 to "اگه حقیقت رو می‌خوای، دنبالم بیا و خودت ببینش",
        98 to "کاری که در زندگی می‌کنیم، در ابدیت طنین‌انداز می‌شه",
        597 to "من پادشاه دنیام!",
        120 to "حتی کوچیک‌ترین آدم‌ها هم می‌تونن مسیر آینده رو عوض کنن",
        671 to "خوشبختی رو حتی تو تاریک‌ترین وقت‌ها هم می‌شه پیدا کرد",
        475557 to "همیشه یه لبخند بزن و بذار دنیا حدس بزنه چرا",
        496243 to "بهترین نقشه، نقشه نداشتنه؛ چون هیچ‌چیز طبق برنامه پیش نمی‌ره",
        129 to "هر پایانی، شروع یه قصه تازه‌ست",
        354912 to "خانواده مهم‌تر از همه‌چیز تو دنیاست",
        14160 to "ماجراجویی اون بیرون منتظرته؛ فقط باید بری دنبالش",
        862 to "تا ابد و فراتر از اون!",
        8587 to "گذشته می‌تونه دردناک باشه؛ یا ازش فرار می‌کنی یا ازش درس می‌گیری",
        299534 to "هر کاری لازم باشه می‌کنیم، هر چقدر هم که سخت باشه",
        324857 to "هر کسی می‌تونه ماسک بزنه؛ تو هم می‌تونی قهرمان باشی",
        244786 to "نه همین؟ یا با تمام وجودت می‌خوای بهترین باشی؟",
        313369 to "به سلامتی آدم‌های رؤیاپرداز، حتی اگه گاهی احمق به نظر برسن",
        194 to "زندگی یه نمایش عجیبه و هر لحظه‌اش می‌تونه غافلگیرت کنه",
        11216 to "زندگی مثل فیلم نیست؛ زندگی خیلی سخت‌تره",
        101 to "قانون اول: نه زن، نه بچه؛ فقط کار و تمرکز",
        680 to "راه رو می‌دونی، حالا باید خودت توش قدم برداری",
        769 to "تا جایی که یادمه، همیشه دلم می‌خواست گنگستر باشم",
        424 to "هر کسی که یک جان رو نجات بده، انگار دنیای کامل رو نجات داده",
        122 to "هر پایانی، یه شروع تازه‌ست؛ فقط باید ادامه بدی",
    )

    private fun quote(
        text: String, id: Int, title: String, original: String, year: Int,
        rating: Double, posterPath: String, genres: List<String> = emptyList(),
    ) = HomeQuote(
        text,
        fullTexts[id] ?: text,
        Movie(
            id = "tmdb$id", title = title, year = year, rating = rating,
            poster = "https://image.tmdb.org/t/p/w500$posterPath",
            // بنر بزرگ زیر کپسول همان پوستر همان عنوان است، با کیفیت بالا و
            // از دامنه فریم تا بدون VPN هم بیاید؛ هر روز با دیالوگ عوض می‌شود.
            backdrop = "https://frameapp.cv/api/box-office-image/w1280$posterPath",
            overview = "", genres = genres, imdb = "",
            runtime = 0, originalTitle = original, englishTitle = original,
        ),
    )

    val all: List<HomeQuote> = listOf(
        quote("امید، چیز خوبیه؛ بهترین چیزه", 278, "رستگاری در شاوشنک", "The Shawshank Redemption", 1994, 8.7, "/gISscMM1gFzffxjJ8R5Pbip8pUn.jpg", listOf("درام", "جنایی")),
        quote("پیشنهادی می‌دم نتونی رد کنی", 238, "پدرخوانده", "The Godfather", 1972, 8.7, "/gelPQwf35BtjdEKWYD1jYnkLJX3.jpg", listOf("جنایی", "درام")),
        quote("قهرمان بمیر، شرور نشو", 155, "شوالیه تاریکی", "The Dark Knight", 2008, 8.5, "/j0NNGfcbrYRKO8szyrJj4E2h03y.jpg", listOf("اکشن", "جنایی")),
        quote("زندگی مثل یه جعبه شکلاته", 13, "فارست گامپ", "Forrest Gump", 1994, 8.5, "/eIg4fdtUnmgQJ4PkQiPulP5PUB9.jpg", listOf("درام", "عاشقانه")),
        quote("قانون اول: درباره‌ش حرف نزن", 550, "باشگاه مشت‌زنی", "Fight Club", 1999, 8.4, "/lWCgc8JFI5OVOZGA1TW3wtJBZIZ.jpg", listOf("درام")),
        quote("یه ایده دنیا رو عوض می‌کنه", 27205, "تلقین", "Inception", 2010, 8.4, "/rKUx9KF9qSGQQ5njENeDXwxgH0O.jpg", listOf("علمی‌تخیلی", "اکشن")),
        quote("عشق، فراتر از زمان و فضاست", 157336, "در میان ستاره‌ای", "Interstellar", 2014, 8.5, "/wATQX43h29TojNIbcwLuPg7OPqi.jpg", listOf("علمی‌تخیلی", "درام")),
        quote("حقیقت رو می‌خوای؟ دنبالم بیا", 603, "ماتریکس", "The Matrix", 1999, 8.3, "/dXNAPwY7VrqMAo51EKhhCJfaGb5.jpg", listOf("علمی‌تخیلی", "اکشن")),
        quote("کاری که می‌کنیم، ابدی می‌شه", 98, "گلادیاتور", "Gladiator", 2000, 8.2, "/Iup20WLzhUKCpjYf5LyueE0RB4.jpg", listOf("اکشن", "درام")),
        quote("من پادشاه دنیام!", 597, "تایتانیک", "Titanic", 1997, 7.9, "/jjiEYkwLNJoiFhO7iBwXFsGmsGN.jpg", listOf("عاشقانه", "درام")),
        quote("حتی کوچیک‌ترین‌ها سرنوشت‌سازن", 120, "ارباب حلقه‌ها: یاران حلقه", "The Lord of the Rings: The Fellowship of the Ring", 2001, 8.5, "/lMHionGEY1CiTvyagBVqpdYX2cY.jpg", listOf("فانتزی", "ماجراجویی")),
        quote("خوشبختی حتی تو تاریکی هم هست", 671, "هری پاتر و سنگ جادو", "Harry Potter and the Philosopher's Stone", 2001, 7.9, "/wuMc08IPKEatf9rnMNXvIDxqP4W.jpg", listOf("فانتزی", "خانوادگی")),
        quote("همیشه یه لبخند بزن", 475557, "جوکر", "Joker", 2019, 8.1, "/2H1gUMv5shIZdkQ6NlQVF4Ps9x7.jpg", listOf("جنایی", "درام")),
        quote("بهترین نقشه، بی‌نقشه بودنه", 496243, "انگل", "Parasite", 2019, 8.5, "/9FuoiB8dAvzsuiinHRUXQ50sg2U.jpg", listOf("درام", "کمدی")),
        quote("هر پایانی، شروع یه قصه‌ست", 129, "شهر اشباح", "Spirited Away", 2001, 8.5, "/ieFlYbTCUNHnjVOyrlXUc0EYPjZ.jpg", listOf("انیمیشن", "خانوادگی")),
        quote("خانواده مهم‌تر از همه‌ست", 354912, "کوکو", "Coco", 2017, 8.2, "/97xk74fAyYNmkD7Rx5ESFlFAwAY.jpg", listOf("انیمیشن", "خانوادگی")),
        quote("ماجراجویی اون بیرون منتظرته", 14160, "بالا", "Up", 2009, 8.0, "/mFvoEwSfLqbcWwFsDjQebn9bzFe.jpg", listOf("انیمیشن", "خانوادگی")),
        quote("تا ابد و فراتر از اون!", 862, "داستان اسباب‌بازی", "Toy Story", 1995, 8.0, "/w82zgCi80Ottr5hEyMQlRXpI2jW.jpg", listOf("انیمیشن", "خانوادگی")),
        quote("گذشته درس می‌ده", 8587, "شیر شاه", "The Lion King", 1994, 8.2, "/175jpIE36DeB5LLszmY1KQ4YnEs.jpg", listOf("انیمیشن", "خانوادگی")),
        quote("هر کاری لازم باشه می‌کنیم", 299534, "انتقام‌جویان: پایان بازی", "Avengers: Endgame", 2019, 8.2, "/3tHI8WXY4zbJCY6wApi7DIMdgFZ.jpg", listOf("اکشن", "ماجراجویی")),
        quote("هر کسی می‌تونه ماسک بزنه", 324857, "مرد عنکبوتی: به درون دنیای عنکبوتی", "Spider-Man: Into the Spider-Verse", 2018, 8.4, "/A1GAv8yAgPZ42PPYDq8ocJgLeob.jpg", listOf("انیمیشن", "اکشن")),
        quote("نه همین؟ یا با تمام وجودت؟", 244786, "شلاق", "Whiplash", 2014, 8.4, "/7fn624j5lj3xTme2SgiLCeuedmO.jpg", listOf("درام", "موسیقی")),
        quote("به سلامتی آدم‌های رؤیاپرداز", 313369, "لا لا لند", "La La Land", 2016, 7.9, "/qtiKeXJqn7wU334linGggjoGUCS.jpg", listOf("عاشقانه", "موسیقی")),
        quote("زندگی یه نمایش عجیبه", 194, "امیلی", "Amélie", 2001, 7.9, "/tdXtLG6L1QMwrv0MNdW6B9IwC8B.jpg", listOf("کمدی", "عاشقانه")),
        quote("زندگی مثل فیلم نیست، سخت‌تره", 11216, "سینما پارادیزو", "Cinema Paradiso", 1988, 8.4, "/9af3JQqJ8ca8MY6H4K8JytDOYpw.jpg", listOf("درام", "عاشقانه")),
        quote("قانون اول: نه زن، نه بچه", 101, "لئون: حرفه‌ای", "Léon: The Professional", 1994, 8.3, "/o100MvrbBQJsNHRKxAqdua3QUkb.jpg", listOf("اکشن", "جنایی")),
        quote("راه رو می‌دونی، حالا برو", 680, "قصه‌های عامه‌پسند", "Pulp Fiction", 1994, 8.5, "/7ZCY8941NaveXbYvg8znIIktK05.jpg", listOf("جنایی", "درام")),
        quote("تا جایی که یادمه، گنگستر بودم", 769, "رفقای خوب", "GoodFellas", 1990, 8.5, "/dvTAZI2ZpM3D6vFGVS5WUEtq8pF.jpg", listOf("جنایی", "درام")),
        quote("نجات یک جان، نجات دنیاست", 424, "فهرست شیندلر", "Schindler's List", 1993, 8.6, "/6o56Cc3QADv2DMBmvh4NJCMqH9C.jpg", listOf("درام", "تاریخی")),
        quote("هر پایانی، یه شروع تازه‌ست", 122, "ارباب حلقه‌ها: بازگشت پادشاه", "The Lord of the Rings: The Return of the King", 2003, 8.5, "/mGi03SrfRvTB82qtrgUDjMI2tHi.jpg", listOf("فانتزی", "ماجراجویی")),
    )

    private fun shuffledOrder(previousLast: Int = -1): List<Int> {
        val order = all.indices.shuffled(Random(System.nanoTime())).toMutableList()
        if (order.size > 1 && order.first() == previousLast) {
            val swapWith = order.indexOfFirst { it != previousLast }
            val first = order[0]
            order[0] = order[swapWith]
            order[swapWith] = first
        }
        return order
    }

    private fun storedOrder(ctx: Context): List<Int>? {
        val order = Prefs.get(ctx, ORDER_KEY).split(",")
            .mapNotNull { it.trim().toIntOrNull() }
        return order.takeIf {
            it.size == all.size && it.toSet() == all.indices.toSet()
        }
    }

    private fun save(ctx: Context, order: List<Int>, position: Int, day: Long) {
        Prefs.set(ctx, ORDER_KEY, order.joinToString(","))
        Prefs.set(ctx, POSITION_KEY, position.toString())
        Prefs.set(ctx, DAY_KEY, day.toString())
    }

    /** دیالوگ امروز؛ با عوض شدن روز فقط یک خانه جلو می‌رود. */
    fun today(ctx: Context): HomeQuote {
        val today = LocalDate.now().toEpochDay()
        var order = storedOrder(ctx)
        var position = Prefs.get(ctx, POSITION_KEY).toIntOrNull() ?: 0
        val storedDay = Prefs.get(ctx, DAY_KEY).toLongOrNull()

        if (order == null || position !in all.indices || storedDay == null) {
            order = shuffledOrder()
            position = 0
            save(ctx, order, position, today)
            return all[order[position]]
        }
        if (storedDay < today) {
            // حتی اگر چند روز برنامه باز نشده باشد، فقط دیالوگ بعدی دیده‌نشده
            // می‌آید؛ دیالوگ‌های ندیده رد نمی‌شوند تا تکرار زودرس پیش نیاید.
            position++
            if (position >= order.size) {
                val previousLast = order.last()
                order = shuffledOrder(previousLast)
                position = 0
            }
            save(ctx, order, position, today)
        }
        return all[order[position]]
    }
}

/**
 * پوستر گرد با حلقه استوری.
 *
 * اندازه و شکل دایره در کپسول و جزیره دقیقاً ثابت و سمت راست است؛ هیچ
 * انیمیشن مقیاس، چرخش یا برشی روی آن اعمال نمی‌شود. در جزیره بازشده،
 * حلقه نوار قرمز تایمر است که در ۷ ثانیه خالی می‌شود و بخش بنفش جای آن
 * را می‌گیرد تا جزیره خودکار بسته شود.
 */
@Composable
private fun StoryRingPoster(
    movie: Movie,
    framePoster: String,
    timerRemaining: Float? = null,
) {
    Box(
        Modifier.size(44.dp).clip(CircleShape)
            .background(
                if (timerRemaining == null) {
                    Brush.sweepGradient(
                        listOf(
                            Color(0xFFFEDA75), Color(0xFFFA7E1E),
                            Color(0xFFD62976), Color(0xFF962FBF),
                            Color(0xFF4F5BD5), Color(0xFFFEDA75),
                        ),
                    )
                } else {
                    Brush.linearGradient(
                        listOf(Color(0xFF5A3A80), Color(0xFF5A3A80)),
                    )
                },
            )
            .padding(1.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (timerRemaining != null) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 3.dp.toPx()
                drawArc(
                    color = Color(0xFFE50914),
                    startAngle = -90f,
                    sweepAngle = 360f * timerRemaining.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = Offset(stroke / 2f, stroke / 2f),
                    size = Size(size.width - stroke, size.height - stroke),
                    style = Stroke(width = stroke),
                )
            }
        }
        Box(
            Modifier.size(42.dp).clip(CircleShape).background(Color.Black)
                .padding(1.dp),
            contentAlignment = Alignment.Center,
        ) {
            NetImage(
                framePoster,
                Modifier.size(40.dp).clip(CircleShape),
                fallbackText = movie.title.take(1),
                fallbackUrl = movie.poster,
            )
        }
    }
}

/** کپسول دیالوگ بالای خانه؛ پوستر گرد فیلم با حلقه گرادیانی شبیه استوری. */
@Composable
fun HomeQuoteCapsule(
    open: (Movie) -> Unit,
    modifier: Modifier = Modifier,
    onIslandProgress: (Float) -> Unit = {},
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val density = LocalDensity.current
    val quote = remember { HomeQuotes.today(ctx) }
    val movie = quote.movie
    val posterFile = movie.poster.substringAfterLast("/")
    val framePoster = "https://frameapp.cv/api/box-office-image/w500/$posterFile"
    var textTruncated by remember(quote) { mutableStateOf(false) }
    var expanded by remember(quote) { mutableStateOf(false) }
    // جای و اندازه واقعی کپسول روی صفحه؛ جزیره از دقیقاً همین‌جا باز می‌شود
    // تا همان کپسول به جزیره تبدیل شود، نه یک کارت جدا.
    var capsuleX by remember(quote) { mutableStateOf(0f) }
    var capsuleY by remember(quote) { mutableStateOf(0f) }
    var capsuleWidth by remember(quote) { mutableStateOf(231f) }

    Row(
        modifier = modifier
            .height(48.dp)
            .onGloballyPositioned { coords ->
                if (!expanded) {
                    val pos = coords.positionInWindow()
                    capsuleX = with(density) { pos.x.toDp().value }
                    capsuleY = with(density) { pos.y.toDp().value }
                    capsuleWidth = with(density) { coords.size.width.toDp().value }
                }
            }
            .alpha(if (expanded) 0f else 1f)
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xFF1B1A1E))
            .clickable {
                // فقط دیالوگ بریده‌شده جزیره را باز می‌کند؛ دیالوگ کامل با
                // همان لمس اول مستقیم صفحه اثر را باز می‌کند.
                if (textTruncated) expanded = true else open(movie)
            }
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StoryRingPoster(movie, framePoster)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "«${quote.fullText}»",
                color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 12.sp,
                lineHeight = 15.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { textTruncated = it.hasVisualOverflow },
            )
            Text(
                movie.title,
                color = Silver, fontFamily = Vazir, fontSize = 9.sp,
                lineHeight = 11.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(6.dp))
    }

    if (expanded) {
        QuoteIsland(
            quote = quote,
            framePoster = framePoster,
            startX = capsuleX,
            startY = capsuleY,
            startWidth = capsuleWidth,
            onProgress = onIslandProgress,
            onClose = { expanded = false },
            onOpenMovie = {
                onIslandProgress(0f)
                expanded = false
                open(movie)
            },
        )
    }
}

// فنر پروتوتایپ با جرم ۱: نسبت میرایی از ضریب میرایی به دست می‌آید.
private fun prototypeSpring(stiffness: Float, damping: Float) = spring<Float>(
    dampingRatio = damping / (2f * sqrt(stiffness)),
    stiffness = stiffness,
)

private fun lerpFloat(from: Float, to: Float, t: Float) = from + (to - from) * t

/**
 * همان کپسول، بازشده به شکل جزیره داینامیک.
 *
 * فنرها دقیقاً مال پروتوتایپ‌اند (جرم ۱): باز شدن عرض stiffness=420 و
 * damping=30 بدون تأخیر، ارتفاع 300/25 با ۴۰ میلی‌ثانیه تأخیر؛ بستن
 * ارتفاع 420/38 بدون تأخیر، عرض 360/32 با ۵۰ میلی‌ثانیه تأخیر. محتوا
 * مرحله‌ای با پیشرفت ارتفاع وارد می‌شود. فقط دکمه قرمز صفحه اثر را باز
 * می‌کند؛ لمس بیرون جزیره یا کشیدن آن به بالا می‌بنددش. دایره و حلقه
 * در تمام مدت همان اندازه و رنگ ثابت را دارند؛ تایمر و تغییر شکل ندارند.
 */
@Composable
private fun QuoteIsland(
    quote: HomeQuote,
    framePoster: String,
    startX: Float,
    startY: Float,
    startWidth: Float,
    onProgress: (Float) -> Unit,
    onClose: () -> Unit,
    onOpenMovie: () -> Unit,
) {
    val movie = quote.movie
    val scope = rememberCoroutineScope()
    val widthProgress = remember { Animatable(0f) }
    val heightProgress = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    val timerRemaining = remember { Animatable(1f) }

    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            launch { heightProgress.animateTo(0f, prototypeSpring(420f, 38f)) }
            launch {
                delay(50)
                widthProgress.animateTo(0f, prototypeSpring(360f, 32f))
            }
        }
    }

    LaunchedEffect(Unit) {
        launch { widthProgress.animateTo(1f, prototypeSpring(420f, 30f)) }
        launch {
            delay(40)
            heightProgress.animateTo(1f, prototypeSpring(300f, 25f))
        }
        launch {
            // نوار قرمز دور دایره در ۷ ثانیه خالی می‌شود و جزیره خودکار
            // با همان فنرهای بستن بسته می‌شود.
            timerRemaining.animateTo(
                0f,
                tween(durationMillis = 7000, easing = LinearEasing),
            )
            close()
        }
    }
    // خانه پشت جزیره با پیشرفت ارتفاع تا ۹۶٪ کوچک و تیره می‌شود.
    LaunchedEffect(heightProgress) {
        snapshotFlow { heightProgress.value }.collect { onProgress(it.coerceIn(0f, 1f)) }
    }
    LaunchedEffect(closing, widthProgress.value, heightProgress.value) {
        if (closing && widthProgress.value <= 0.01f && heightProgress.value <= 0.01f) {
            onProgress(0f)
            onClose()
        }
    }

    val w = widthProgress.value
    val h = heightProgress.value
    val q = h.coerceIn(0f, 1f)

    Dialog(
        onDismissRequest = { close() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val screenWidth = maxWidth.value
            // لمس هر نقطه بیرون جزیره آن را می‌بندد.
            Box(
                Modifier.fillMaxSize().clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { close() },
            )
            val islandWidth = lerpFloat(startWidth, screenWidth - 40f, w)
            val islandHeight = lerpFloat(48f, 224f, h)
            val radius = lerpFloat(24f, 32f, q)
            val shape = RoundedCornerShape(radius.dp)
            Box(
                Modifier
                    .offset(
                        x = lerpFloat(startX, 20f, w).dp,
                        y = lerpFloat(startY, startY - 8f, h).dp,
                    )
                    .width(islandWidth.dp)
                    .height(islandHeight.dp)
                    .shadow((20f * q).dp, shape)
                    .clip(shape)
                    .background(Color(0xFF1B1A1E))
                    .border(
                        1.dp,
                        Color.White.copy(alpha = 0.06f + 0.10f * q),
                        shape,
                    )
                    // لمس خود جزیره کاری نمی‌کند؛ فقط دکمه قرمز صفحه اثر
                    // را باز می‌کند. کشیدن به بالا جزیره را می‌بندد.
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {}
                    .pointerInput(Unit) {
                        var dragY = 0f
                        detectVerticalDragGestures(
                            onDragStart = { dragY = 0f },
                            onVerticalDrag = { change, amount ->
                                dragY += amount
                                if (dragY < -25.dp.toPx()) {
                                    change.consume()
                                    close()
                                }
                            },
                        )
                    },
            ) {
                // متن کوچک کپسول هنگام باز شدن محو و تار می‌شود.
                val miniAlpha = (1f - h * 3f).coerceIn(0f, 1f)
                if (miniAlpha > 0f) {
                    Column(
                        Modifier.align(Alignment.TopStart)
                            .padding(start = 58.dp, top = 8.dp)
                            .width((startWidth - 66f).coerceAtLeast(60f).dp)
                            .alpha(miniAlpha)
                            .blur((q * 6f).dp),
                    ) {
                        Text(
                            "«${quote.fullText}»",
                            color = Color.White, fontFamily = Vazir,
                            fontWeight = FontWeight.Bold, fontSize = 13.sp,
                            lineHeight = 20.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            movie.title,
                            color = Silver, fontFamily = Vazir, fontSize = 10.sp,
                            lineHeight = 13.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // ورود مرحله‌ای محتوا با پیشرفت ارتفاع، مثل پروتوتایپ.
                fun stage(index: Int): Float =
                    ((h - 0.35f - index * 0.12f) / 0.4f).coerceIn(0f, 1f)

                fun Modifier.stageIn(index: Int): Modifier {
                    val t = stage(index)
                    return this
                        .alpha(t)
                        .blur(((1f - t) * 5f).dp)
                        .graphicsLayer {
                            translationY = (1f - t) * -10f * density
                            val s = lerpFloat(0.94f, 1f, t)
                            scaleX = s
                            scaleY = s
                        }
                }

                // عنوان و «دیالوگ امروز» بالا، کنار دایره.
                Column(
                    Modifier.align(Alignment.TopStart)
                        .padding(start = 82.dp, top = 22.dp)
                        .widthIn(max = 240.dp)
                        .stageIn(0),
                ) {
                    Text(
                        movie.title,
                        color = Color.White, fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 14.sp,
                        lineHeight = 20.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "دیالوگ امروز",
                        color = Silver, fontFamily = Vazir, fontSize = 11.sp,
                        lineHeight = 15.sp, maxLines = 1,
                    )
                }

                // دیالوگ کامل وسط جزیره.
                val quoteSize = when {
                    quote.fullText.length <= 42 -> 18.sp
                    quote.fullText.length <= 58 -> 16.sp
                    else -> 15.sp
                }
                Text(
                    "«${quote.fullText}»",
                    color = Color.White, fontFamily = Vazir,
                    fontWeight = FontWeight.Bold, fontSize = quoteSize,
                    lineHeight = quoteSize * 1.8f,
                    textAlign = TextAlign.Center, maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.TopCenter)
                        .padding(top = 88.dp, start = 16.dp, end = 16.dp)
                        .fillMaxWidth()
                        .stageIn(1),
                )

                // دکمه قرمز پایین؛ تنها راه باز شدن صفحه اثر از جزیره.
                Box(
                    Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = 18.dp)
                        .stageIn(2)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFFE50914))
                        .clickable(enabled = stage(2) > 0.6f) { onOpenMovie() }
                        .padding(horizontal = 30.dp, vertical = 10.dp),
                ) {
                    Text(
                        "برای دیدن فیلم لمس کن",
                        color = Color.White, fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 13.sp,
                        lineHeight = 18.sp, maxLines = 1,
                    )
                }

                // همان دایره ثابت کپسول، سمت راست؛ اندازه و شکلش در تمام
                // انیمیشن یکی است و نوار قرمز تایمر دور آن خالی می‌شود.
                Box(
                    Modifier.align(Alignment.TopStart)
                        .padding(
                            start = lerpFloat(4f, 16f, w).dp,
                            top = lerpFloat(2f, 18f, h).dp,
                        ),
                ) {
                    StoryRingPoster(movie, framePoster, timerRemaining.value)
                }
            }
        }
    }
}
