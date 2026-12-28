package com.moviebox.app

import android.content.Context
import java.time.LocalDate
import kotlin.random.Random
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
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

/** روی صفحه خانه، داخل یک Box تمام‌صفحه و بعد از محتوا صدا زده شود. */
@Composable
fun QuoteIsland(
    quote: String,
    movie: String,
    poster: @Composable (Modifier) -> Unit,
    onWatch: () -> Unit,
    // مقدار اسکرول خانه (پیکسل)؛ کپسول بسته همراه بالای خانه بالا می‌رود و
    // از صفحه خارج می‌شود، ولی جزیره بازشده سر جایش می‌ماند.
    capsuleShiftPx: () -> Int = { 0 },
) {
    var open by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val w = remember { Animatable(0f) }
    val h = remember { Animatable(0f) }
    val page = remember { Animatable(0f) }
    val timer = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(open) {
        if (open) {
            timer.snapTo(1f)
            val a = launch { w.animateTo(1f, spring(0.73f, 420f)) }
            val b = launch { delay(40); h.animateTo(1f, spring(0.72f, 300f)) }
            joinAll(a, b)
            timer.animateTo(0f, tween(7000, easing = LinearEasing))
            open = false
        } else {
            launch { h.animateTo(0f, spring(0.93f, 420f)) }
            launch { delay(50); w.animateTo(0f, spring(0.84f, 360f)) }
        }
    }
    BackHandler(open && !leaving) { open = false }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenWidth = maxWidth
        val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val p = page.value
        val q = h.value.coerceIn(0f, 1f)

        if (open || q > 0.01f) Box(
            Modifier.fillMaxSize()
                .background(Color.Black.copy(alpha = 0.6f * q))
                .clickable(remember { MutableInteractionSource() }, null) { if (!leaving) open = false }
        )

        val density = LocalDensity.current
        val shiftDp = with(density) { capsuleShiftPx().coerceAtLeast(0).toDp() }
        fun size(small: Dp, card: Dp, full: Dp, t: Float) = lerp(lerp(small, card, t), full, p)
        val width = size(maxWidth - 159.dp, maxWidth - 40.dp, maxWidth, w.value)
        val height = size(52.dp, 224.dp, maxHeight, h.value)
        val x = size(51.dp, 20.dp, 0.dp, w.value)
        val y = size(top + 8.dp - shiftDp, top + 4.dp, 0.dp, h.value)
        val shape = RoundedCornerShape(size(26.dp, 32.dp, 0.dp, q).coerceAtLeast(0.dp))

        Box(
            Modifier.align(AbsoluteAlignment.TopLeft)
                .absoluteOffset(x, y)
                .size(width, height)
                .clip(shape)
                .background(Color(0xFF1B1A1E))
                .border(1.dp, Color.White.copy(alpha = 0.1f * (1 - p)), shape)
                .clickable(enabled = !open && shiftDp < 60.dp) { open = true }
                .pointerInput(Unit) {
                    detectVerticalDragGestures { _, dy -> if (dy < -8 && !leaving) open = false }
                }
        ) {
            // پوستر با حلقه تایمر
            val avatar = lerp(46.dp, 54.dp, q)
            Box(
                Modifier.padding(start = lerp(3.dp, 16.dp, w.value).coerceAtLeast(0.dp),
                        top = lerp(3.dp, 18.dp, q))
                    .size(avatar)
                    .alpha((1 - p * 3).coerceIn(0f, 1f))
                    .drawBehind {
                        val s = 3.5.dp.toPx()
                        drawArc(Color(0xFFE50914), -90f, 360f * timer.value, false,
                            topLeft = Offset(s / 2, s / 2),
                            size = Size(this.size.width - s, this.size.height - s),
                            style = Stroke(s))
                    }
                    .padding(5.dp)
            ) { poster(Modifier.fillMaxSize().clip(CircleShape)) }

            // متن حالت کپسول
            Column(
                Modifier.align(Alignment.CenterStart)
                    .padding(start = 58.dp, end = 12.dp)
                    .alpha((1 - h.value * 3).coerceIn(0f, 1f))
            ) {
                Text("«$quote»", color = Color.White, fontFamily = Vazir, fontSize = 13.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(movie, color = Color.Gray, fontFamily = Vazir, fontSize = 10.sp, maxLines = 1)
            }

            // محتوای کارت: پشت سر هم ظاهر می‌شود
            fun step(i: Int) = Modifier.graphicsLayer {
                val t = ((h.value - 0.35f - i * 0.12f) / 0.4f).coerceIn(0f, 1f)
                alpha = t * (1 - page.value * 3).coerceIn(0f, 1f)
                translationY = -10.dp.toPx() * (1 - t)
                scaleX = 0.94f + 0.06f * t
                scaleY = scaleX
            }
            if (q > 0.3f) Box(
                Modifier.align(Alignment.TopCenter)
                    .wrapContentHeight(Alignment.Top, unbounded = true)
                    .requiredSize(screenWidth - 40.dp, 224.dp)
            ) {
                Column(step(0).padding(start = 82.dp, top = 24.dp)) {
                    Text(movie, color = Color.White, fontFamily = Vazir, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text("دیالوگ امروز", color = Color.Gray, fontFamily = Vazir, fontSize = 12.sp)
                }
                Text("«$quote»", step(1).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 90.dp),
                    color = Color.White, fontFamily = Vazir, fontSize = 18.sp, lineHeight = 32.sp,
                    fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2)
                Button(
                    onClick = {
                        if (!leaving) scope.launch {
                            leaving = true
                            timer.stop()
                            page.animateTo(1f, spring(0.88f, 240f))
                            onWatch()
                            delay(400)
                            open = false; page.snapTo(0f); leaving = false
                        }
                    },
                    modifier = step(2).align(Alignment.BottomCenter).padding(bottom = 14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE50914)),
                ) { Text("برای دیدن فیلم لمس کن", color = Color.White, fontFamily = Vazir) }
            }
        }
    }
}

/** اتصال کد ارسالی به دیالوگ روزانه و صفحه اثر؛ رفتار QuoteIsland دست نخورده است. */
@Composable
fun DailyQuoteIsland(open: (Movie) -> Unit, capsuleShiftPx: () -> Int = { 0 }) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val quote = remember { HomeQuotes.today(ctx) }
    val movie = quote.movie
    val posterFile = movie.poster.substringAfterLast("/")
    val framePoster = "https://frameapp.cv/api/box-office-image/w500/$posterFile"
    QuoteIsland(
        quote = quote.fullText,
        movie = movie.title,
        poster = { modifier ->
            NetImage(
                framePoster,
                modifier,
                fallbackText = movie.title.take(1),
                fallbackUrl = movie.poster,
            )
        },
        onWatch = { open(movie) },
        capsuleShiftPx = capsuleShiftPx,
    )
}
