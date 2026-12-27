package com.moviebox.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlin.random.Random

data class HomeQuote(val text: String, val movie: Movie)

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

    private fun quote(
        text: String, id: Int, title: String, original: String, year: Int,
        rating: Double, posterPath: String, genres: List<String> = emptyList(),
    ) = HomeQuote(
        text,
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

/** کپسول دیالوگ بالای خانه؛ پوستر گرد فیلم با حلقه گرادیانی شبیه استوری. */
@Composable
fun HomeQuoteCapsule(open: (Movie) -> Unit, modifier: Modifier = Modifier) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val quote = remember { HomeQuotes.today(ctx) }
    val movie = quote.movie
    val posterFile = movie.poster.substringAfterLast("/")
    val framePoster = "https://frameapp.cv/api/box-office-image/w500/$posterFile"

    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xFF1C1C1F))
            .clickable { open(movie) }
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // حلقه استوری: گرادیان دور پوستر گرد ۴۰dp؛ خود پوستر کوچک و گرد است.
        Box(
            Modifier.size(44.dp).clip(CircleShape)
                .background(
                    Brush.sweepGradient(
                        listOf(
                            Color(0xFFFEDA75), Color(0xFFFA7E1E),
                            Color(0xFFD62976), Color(0xFF962FBF),
                            Color(0xFF4F5BD5), Color(0xFFFEDA75),
                        ),
                    ),
                )
                .padding(1.dp),
            contentAlignment = Alignment.Center,
        ) {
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
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "«${quote.text}...»",
                color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 12.sp,
                lineHeight = 15.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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
}
