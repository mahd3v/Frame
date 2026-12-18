package com.moviebox.app

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL

val Silver = Color(0xFFC0C6CE)
val Bg = Color(0xFF0A0A0C)
val Card = Color(0xFF17181C)
val Vazir = FontFamily(Font(R.font.vazirmatn_regular), Font(R.font.vazirmatn_bold, FontWeight.Bold))

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Silver, background = Bg, surface = Card)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(Modifier.fillMaxSize(), color = Bg) { App() }
                }
            }
        }
    }
}

data class PlayReq(
    val movie: Movie, val source: Source?, val localFile: File?, val subtitle: File?,
    val epLabel: String = "", val season: Int = 0, val episode: Int = 0,
    val startPositionMs: Long = 0,
)

sealed class Screen {
    object Home : Screen()
    object Search : Screen()
    object Downloads : Screen()
    object Settings : Screen()
    data class Detail(val movie: Movie) : Screen()
    data class Player(val req: PlayReq) : Screen()
}

@Composable
fun NetImage(url: String, modifier: Modifier) {
    var bmp by remember(url) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(url) {
        if (url.isNotBlank()) withContext(Dispatchers.IO) {
            runCatching { URL(url).openStream().use { BitmapFactory.decodeStream(it) } }
                .getOrNull()?.let { bmp = it }
        }
    }
    val b = bmp
    if (b != null) Image(b.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop)
    else Box(modifier.background(Card), contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.Movie, null, tint = Color.DarkGray, modifier = Modifier.size(36.dp))
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    var updateMsg by remember { mutableStateOf<String?>(null) }
    var homeRefresh by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    fun checkUpdate(manual: Boolean) {
        scope.launch {
            val rel = withContext(Dispatchers.IO) { Api.latestRelease("mohamadzavare/Frame") }
            if (rel == null) { if (manual) updateMsg = "به‌روزرسانی پیدا نشد (ریپو یا ریلیز هنوز ساخته نشده)"; return@launch }
            val (tag, url) = rel
            if (tag == BuildConfig.VERSION_NAME) { if (manual) updateMsg = "آخرین نسخه را داری (۱٫۸)"; return@launch }
            updateMsg = "نسخه $tag در حال دانلود…"
            val dest = File(ctx.cacheDir, "frame-update.apk")
            val ok = withContext(Dispatchers.IO) { Api.downloadFile(url, dest) { } }
            if (ok) {
                val uri = FileProvider.getUriForFile(ctx, "com.moviebox.app.files", dest)
                ctx.startActivity(Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            } else updateMsg = "دانلود به‌روزرسانی ناموفق بود"
        }
    }
    LaunchedEffect(Unit) { checkUpdate(false) }

    // قسمت بعدی خودکار: منبع قسمت بعد را پیدا و پخش کن
    fun playNextEpisode(req: PlayReq) {
        val show = req.movie
        scope.launch {
            Toast.makeText(ctx, "در حال پیدا کردن قسمت بعدی…", Toast.LENGTH_LONG).show()
            val candidates = listOf(req.season to req.episode + 1, req.season + 1 to 1)
            for ((s, e) in candidates) {
                val sources = withContext(Dispatchers.IO) { Api.episodeSources(show, s, e) }
                val best = sources.firstOrNull { it.isDirect } ?: sources.firstOrNull { it.seeds > 0 } ?: sources.firstOrNull()
                if (best != null) {
                    screen = Screen.Player(PlayReq(show, best, null, null,
                        "فصل $s قسمت $e", s, e))
                    return@launch
                }
            }
            Toast.makeText(ctx, "قسمت بعدی پیدا نشد", Toast.LENGTH_LONG).show()
            screen = Screen.Detail(show)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (val s = screen) {
                is Screen.Home -> HomeScreen(homeRefresh,
                    open = { screen = Screen.Detail(it) },
                    resume = { entry ->
                        screen = Screen.Player(PlayReq(entry.movie,
                            Source(entry.sourceName, "", "", 0, 0,
                                if (entry.magnet.startsWith("http")) "" else entry.magnet, "",
                                url = if (entry.magnet.startsWith("http")) entry.magnet else ""),
                            null, null, entry.epLabel, entry.season, entry.episode,
                            entry.positionMs))
                    })
                is Screen.Search -> SearchScreen { screen = Screen.Detail(it) }
                is Screen.Downloads -> DownloadsScreen { entry ->
                    screen = Screen.Player(PlayReq(
                        Movie(entry.magnet.hashCode().toString(), entry.title, 0, 0.0, "", "", "",
                            emptyList(), "", 0),
                        null, File(entry.filePath), null))
                }
                is Screen.Settings -> SettingsScreen(updateMsg) { checkUpdate(true) }
                is Screen.Detail -> DetailScreen(s.movie, onBack = { screen = Screen.Home }) { req ->
                    screen = Screen.Player(req)
                }
                is Screen.Player -> PlayerScreen(s.req,
                    onBack = { homeRefresh++; screen = Screen.Home },
                    onEnded = {
                        if (s.req.movie.isTv && s.req.season > 0) playNextEpisode(s.req)
                        else { homeRefresh++; screen = Screen.Home }
                    })
            }
        }
        if (screen !is Screen.Player) {
            Surface(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                shape = RoundedCornerShape(50),
                color = Color(0xE61A1B20),
                shadowElevation = 10.dp,
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF2E3038)),
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
                    listOf(
                        Triple(Icons.Filled.Home, "خانه", screen is Screen.Home),
                        Triple(Icons.Filled.Search, "جستجو", screen is Screen.Search),
                        Triple(Icons.Filled.Download, "دانلودها", screen is Screen.Downloads),
                        Triple(Icons.Filled.Settings, "تنظیمات", screen is Screen.Settings),
                    ).forEachIndexed { i, (icon, label, sel) ->
                        Column(
                            Modifier.clip(RoundedCornerShape(50))
                                .background(if (sel) Silver else Color.Transparent)
                                .clickable {
                                    when (i) {
                                        0 -> { homeRefresh++; screen = Screen.Home }
                                        1 -> screen = Screen.Search
                                        2 -> screen = Screen.Downloads
                                        else -> screen = Screen.Settings
                                    }
                                }.padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(icon, label, tint = if (sel) Color.Black else Silver)
                            Text(label, color = if (sel) Color.Black else Silver, fontFamily = Vazir, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MovieCard(m: Movie, onClick: () -> Unit) {
    Column(Modifier.width(118.dp).clickable { onClick() }) {
        NetImage(m.poster, Modifier.width(118.dp).height(172.dp).clip(RoundedCornerShape(10.dp)))
        Spacer(Modifier.height(5.dp))
        Text(m.title, color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold,
            fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${if (m.isTv) "سریال • " else ""}${m.year}  ★ ${String.format("%.1f", m.rating)}",
            color = Silver, fontFamily = Vazir, fontSize = 12.sp)
    }
}

@Composable
fun RowTitle(title: String) {
    Text(title, color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 18.sp,
        modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 8.dp))
}

@Composable
fun HomeScreen(refresh: Int, open: (Movie) -> Unit, resume: (ContinueEntry) -> Unit) {
    val ctx = LocalContext.current
    var rows by remember { mutableStateOf<List<Pair<String, List<Movie>>>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var sourceNote by remember { mutableStateOf("") }
    val continueList = remember(refresh) { Library.continueList(ctx) }
    val favorites = remember(refresh) { Library.favorites(ctx) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val key = Prefs.tmdbKey(ctx)
            if (key.isNotBlank()) {
                val r = listOf(
                    "ترند فیلم هفته" to Api.tmdbRow(key, "trending/movie/week"),
                    "ترند سریال هفته" to Api.tmdbTvRow(key, "trending/tv/week"),
                    "محبوب‌ترین فیلم‌ها" to Api.tmdbRow(key, "movie/popular"),
                    "محبوب‌ترین سریال‌ها" to Api.tmdbTvRow(key, "tv/popular"),
                    "بهترین امتیاز فیلم‌ها" to Api.tmdbRow(key, "movie/top_rated"),
                    "بهترین امتیاز سریال‌ها" to Api.tmdbTvRow(key, "tv/top_rated"),
                ).filter { it.second.isNotEmpty() }
                if (r.isNotEmpty()) { rows = r; sourceNote = "کاتالوگ: TMDB"; loading = false; return@withContext }
            }
            rows = listOf(
                "پردانلودترین‌ها" to Api.ytsRow("download_count"),
                "بهترین امتیازها" to Api.ytsRow("rating"),
                "محبوب‌ترین‌ها" to Api.ytsRow("like_count"),
                "تازه‌ترین‌ها" to Api.ytsRow("date_added"),
            ).filter { it.second.isNotEmpty() }
            sourceNote = "TMDB جواب نداد؛ کاتالوگ: YTS (سریال ندارد)"
            loading = false
        }
    }
    if (loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Silver)
                Text("در حال گرفتن فیلم‌ها…", color = Silver, fontFamily = Vazir)
            }
        }
        return
    }
    val hero = rows.firstOrNull()?.second?.firstOrNull()
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.PlayCircle, null, tint = Silver, modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(8.dp))
                Text("فریم", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                Spacer(Modifier.width(8.dp))
                Text("نسخه ۱٫۸", color = Silver, fontFamily = Vazir, fontSize = 12.sp)
            }
            Text(sourceNote, color = Color.Gray, fontFamily = Vazir, fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 16.dp))
        }
        if (continueList.isNotEmpty()) item {
            RowTitle("ادامه تماشا")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 16.dp)) {
                items(continueList) { e ->
                    Column(Modifier.width(160.dp).clickable { resume(e) }) {
                        Box {
                            NetImage(e.movie.backdrop.ifBlank { e.movie.poster },
                                Modifier.width(160.dp).height(95.dp).clip(RoundedCornerShape(10.dp)))
                            Icon(Icons.Filled.PlayCircle, null, tint = Color.White,
                                modifier = Modifier.align(Alignment.Center).size(40.dp))
                        }
                        if (e.durationMs > 0) LinearProgressIndicator(
                            progress = { (e.positionMs.toFloat() / e.durationMs).coerceIn(0f, 1f) },
                            modifier = Modifier.width(160.dp).padding(top = 4.dp), color = Silver)
                        Text(e.movie.title + if (e.epLabel.isNotBlank()) " • ${e.epLabel}" else "",
                            color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold,
                            fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (favorites.isNotEmpty()) item {
            RowTitle("علاقه‌مندی‌های من")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 16.dp)) {
                items(favorites) { m -> MovieCard(m) { open(m) } }
            }
        }
        if (hero != null) item {
            Box(Modifier.fillMaxWidth().height(300.dp).padding(12.dp).clip(RoundedCornerShape(16.dp))
                .clickable { open(hero) }) {
                NetImage(hero.backdrop.ifBlank { hero.poster }, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f)))))
                Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                    Text(hero.title, color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 26.sp)
                    Text("${hero.year}  ★ ${String.format("%.1f", hero.rating)}  ${hero.genres.joinToString("، ")}",
                        color = Silver, fontFamily = Vazir)
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { open(hero) }, colors = ButtonDefaults.buttonColors(containerColor = Silver)) {
                        Icon(Icons.Filled.PlayArrow, null, tint = Color.Black)
                        Text("پخش", color = Color.Black, fontFamily = Vazir, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        items(rows) { (title, movies) ->
            RowTitle(title)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 16.dp)) {
                items(movies) { m -> MovieCard(m) { open(m) } }
            }
        }
        if (rows.isEmpty()) item {
            Text("فیلم‌ها نیامد؛ اینترنت را چک کن و اپ را دوباره باز کن.", color = Silver,
                fontFamily = Vazir, modifier = Modifier.padding(24.dp))
        }
        item { Spacer(Modifier.height(20.dp)) }
    }
}

val GENRES = listOf(
    "همه" to 0, "اکشن" to 28, "کمدی" to 35, "درام" to 18, "ترسناک" to 27,
    "علمی‌تخیلی" to 878, "جنایی" to 80, "انیمیشن" to 16, "ماجراجویی" to 12,
    "عاشقانه" to 10749, "هیجانی" to 53,
)
val YTS_GENRES = mapOf(28 to "action", 35 to "comedy", 18 to "drama", 27 to "horror",
    878 to "sci-fi", 80 to "crime", 16 to "animation", 12 to "adventure",
    10749 to "romance", 53 to "thriller")

@Composable
fun FilterChips(options: List<String>, selected: Int, onPick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, label ->
            FilterChip(selected = i == selected, onClick = { onPick(i) },
                label = { Text(label, fontFamily = Vazir) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Silver, selectedLabelColor = Color.Black,
                    labelColor = Silver))
        }
    }
}


data class GenreCard(val label: String, val params: String, val c1: Long, val c2: Long, val icon: androidx.compose.ui.graphics.vector.ImageVector)

val GENRE_CARDS = listOf(
    GenreCard("درام", "&with_genres=18", 0xFF3A2A1A, 0xFF120D08, Icons.Filled.TheaterComedy),
    GenreCard("عاشقانه", "&with_genres=10749", 0xFF5A1020, 0xFF16060B, Icons.Filled.Favorite),
    GenreCard("کمدی", "&with_genres=35", 0xFF6B4A00, 0xFF1A1200, Icons.Filled.EmojiEmotions),
    GenreCard("فیلم کوتاه", "&with_runtime.lte=40", 0xFF4A2A10, 0xFF140B05, Icons.Filled.Movie),
    GenreCard("جنایی", "&with_genres=80", 0xFF40101A, 0xFF0E0508, Icons.Filled.LocalPolice),
    GenreCard("هیجان‌انگیز", "&with_genres=53", 0xFF0A2A44, 0xFF040E18, Icons.Filled.Bolt),
    GenreCard("خانوادگی", "&with_genres=10751", 0xFF4A3410, 0xFF161006, Icons.Filled.FamilyRestroom),
    GenreCard("فانتزی", "&with_genres=14", 0xFF34104A, 0xFF0E0518, Icons.Filled.AutoAwesome),
    GenreCard("اکشن", "&with_genres=28", 0xFF5A1808, 0xFF180602, Icons.Filled.SportsMartialArts),
    GenreCard("علمی‌تخیلی", "&with_genres=878", 0xFF082A4A, 0xFF020E1C, Icons.Filled.RocketLaunch),
    GenreCard("ماجراجویی", "&with_genres=12", 0xFF0E3A2A, 0xFF04120C, Icons.Filled.Explore),
    GenreCard("انیمیشن", "&with_genres=16", 0xFF144A5A, 0xFF06161C, Icons.Filled.Animation),
    GenreCard("انیمه", "&with_genres=16&with_original_language=ja", 0xFF4A1044, 0xFF16051A, Icons.Filled.Star),
    GenreCard("جنگی", "&with_genres=10752", 0xFF2E3418, 0xFF0C0E06, Icons.Filled.Shield),
    GenreCard("ترسناک", "&with_genres=27", 0xFF1A1A22, 0xFF050508, Icons.Filled.Nightlight),
    GenreCard("زندگی‌نامه", "&with_genres=36&with_keywords=5565", 0xFF3A3018, 0xFF120E06, Icons.Filled.Person),
    GenreCard("موزیکال", "&with_genres=10402", 0xFF44104A, 0xFF14041C, Icons.Filled.MusicNote),
    GenreCard("کلاسیک", "&primary_release_date.lte=1969-12-31&sort_by=vote_average.desc", 0xFF33302A, 0xFF100E0A, Icons.Filled.History),
    GenreCard("ایرانی", "&with_original_language=fa", 0xFF0E4428, 0xFF04160C, Icons.Filled.Flag),
    GenreCard("کودک و نوجوان", "&with_genres=10751,16&certification_country=US&certification.lte=PG", 0xFF14506B, 0xFF061A22, Icons.Filled.ChildCare),
    GenreCard("تاریخی", "&with_genres=36", 0xFF44331A, 0xFF161006, Icons.Filled.AccountBalance),
    GenreCard("ورزشی", "&with_keywords=6075", 0xFF0E4A1E, 0xFF041608, Icons.Filled.SportsSoccer),
    GenreCard("مستند", "&with_genres=99", 0xFF24384A, 0xFF0A121A, Icons.Filled.Videocam),
    GenreCard("معمایی", "&with_genres=9648", 0xFF1E1E3A, 0xFF08081A, Icons.Filled.Psychology),
    GenreCard("وسترن", "&with_genres=37", 0xFF5A3410, 0xFF1C1004, Icons.Filled.Landscape),
    GenreCard("موزیک", "&with_genres=10402", 0xFF2A104A, 0xFF0E041C, Icons.Filled.LibraryMusic),
)

@Composable
fun GenreCardView(g: GenreCard, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.height(104.dp).clip(RoundedCornerShape(18.dp))
        .background(Brush.horizontalGradient(listOf(Color(g.c1), Color(g.c2))))
        .clickable { onClick() }) {
        // نوار فیلم سینمایی
        Column(Modifier.align(Alignment.CenterStart).padding(start = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            repeat(5) {
                Box(Modifier.width(14.dp).height(9.dp).clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.28f)))
            }
        }
        Icon(g.icon, null, tint = Color.White.copy(alpha = 0.20f),
            modifier = Modifier.size(84.dp).align(Alignment.BottomStart).padding(start = 22.dp))
        Box(Modifier.fillMaxSize().background(
            Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)))))
        Column(Modifier.align(Alignment.CenterEnd).padding(end = 16.dp),
            horizontalAlignment = Alignment.End) {
            Text(g.label, color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 21.sp)
            Box(Modifier.padding(top = 5.dp).width(44.dp).height(3.dp)
                .clip(RoundedCornerShape(2.dp)).background(Silver))
        }
    }
}

@Composable
fun SearchScreen(open: (Movie) -> Unit) {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Movie>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var showResults by remember { mutableStateOf(false) }
    var resultTitle by remember { mutableStateOf("") }
    var advanced by remember { mutableStateOf(false) }
    var typeIdx by remember { mutableStateOf(0) }
    var genreIdx by remember { mutableStateOf(0) }
    var yearIdx by remember { mutableStateOf(0) }
    var ratingIdx by remember { mutableStateOf(0) }
    val years = listOf(0, 2026, 2025, 2024, 2023, 2020, 2015, 2010)
    val ratings = listOf(0.0, 6.0, 7.0, 8.0)
    val scope = rememberCoroutineScope()

    fun run(title: String, block: () -> List<Movie>) {
        resultTitle = title; showResults = true; loading = true
        scope.launch {
            results = withContext(Dispatchers.IO) { block() }
            loading = false
        }
    }
    fun searchText() {
        if (q.isBlank()) return
        run("نتیجه جستجو: $q") {
            val key = Prefs.tmdbKey(ctx)
            if (typeIdx == 1) Api.tmdbSearchTv(key, q)
            else {
                val tmdb = Api.tmdbSearch(key, q)
                val yts = Api.ytsSearch(q)
                yts + tmdb.filter { t -> yts.none { it.title.equals(t.title, true) && it.year == t.year } }
            }
        }
    }
    fun applyAdvanced() {
        run("جستجوی پیشرفته") {
            val key = Prefs.tmdbKey(ctx)
            val isTv = typeIdx == 1
            val genreId = GENRES[genreIdx].second
            val tmdb = Api.tmdbDiscover(key, isTv, genreId, years[yearIdx], ratings[ratingIdx])
            if (tmdb.isNotEmpty() || isTv) tmdb
            else Api.ytsFilter(YTS_GENRES[genreId] ?: "", ratings[ratingIdx].toInt())
        }
    }
    fun openGenre(g: GenreCard) {
        run(g.label) {
            val key = Prefs.tmdbKey(ctx)
            val list = Api.tmdbDiscoverParams(key, false, g.params)
            if (list.isNotEmpty()) list
            else Api.tmdbDiscoverParams(key, true, g.params.replace("primary_release_date", "first_air_date"))
        }
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Spacer(Modifier.height(10.dp))
            Text("جستجو فیلم و سریال", color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 26.sp,
                modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("نام فیلم یا سریال...", color = Color.Gray, fontFamily = Vazir) },
                leadingIcon = {
                    IconButton(onClick = { searchText() }) {
                        Icon(Icons.Filled.Search, "جستجو", tint = Color.White)
                    }
                },
                trailingIcon = {
                    IconButton(onClick = {
                        val intent = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
                        }
                        runCatching { ctx.startActivity(intent) }
                            .onFailure { Toast.makeText(ctx, "جستجوی صوتی در دسترس نیست", Toast.LENGTH_SHORT).show() }
                    }) { Icon(Icons.Filled.Mic, "جستجوی صوتی", tint = Silver) }
                },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { searchText() }),
                shape = RoundedCornerShape(50),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                    focusedBorderColor = Silver, unfocusedBorderColor = Color(0xFF3A3C44),
                    focusedContainerColor = Color(0xFF141519), unfocusedContainerColor = Color(0xFF141519)))
            Spacer(Modifier.height(12.dp))
            Button(onClick = { advanced = !advanced },
                Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White)) {
                Icon(Icons.Filled.Tune, null, tint = Color.Black)
                Spacer(Modifier.width(8.dp))
                Text("جستجوی پیشرفته", color = Color.Black, fontFamily = Vazir,
                    fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            if (advanced) {
                Spacer(Modifier.height(8.dp))
                FilterChips(listOf("فیلم", "سریال"), typeIdx) { typeIdx = it }
                Text("ژانر", color = Color.Gray, fontFamily = Vazir, fontSize = 12.sp)
                FilterChips(GENRES.map { it.first }, genreIdx) { genreIdx = it }
                Text("سال", color = Color.Gray, fontFamily = Vazir, fontSize = 12.sp)
                FilterChips(years.map { if (it == 0) "همه" else it.toString() }, yearIdx) { yearIdx = it }
                Text("حداقل امتیاز", color = Color.Gray, fontFamily = Vazir, fontSize = 12.sp)
                FilterChips(ratings.map { if (it == 0.0) "همه" else "★ $it+" }, ratingIdx) { ratingIdx = it }
                Button(onClick = { applyAdvanced() },
                    colors = ButtonDefaults.buttonColors(containerColor = Silver)) {
                    Text("اعمال فیلترها", color = Color.Black, fontFamily = Vazir, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (showResults) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(resultTitle, color = Color.White, fontFamily = Vazir,
                        fontWeight = FontWeight.Bold, fontSize = 19.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { showResults = false; results = emptyList() }) {
                        Text("ژانرها", color = Silver, fontFamily = Vazir)
                    }
                }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Silver)
                if (!loading && results.isEmpty())
                    Text("نتیجه‌ای پیدا نشد", color = Color.Gray, fontFamily = Vazir)
            }
            items(results) { m ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card)
                    .clickable { open(m) }.padding(10.dp)) {
                    NetImage(m.poster, Modifier.width(64.dp).height(92.dp).clip(RoundedCornerShape(8.dp)))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(m.title, color = Color.White, fontFamily = Vazir,
                            fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("${if (m.isTv) "سریال • " else ""}${m.year}  ★ ${String.format("%.1f", m.rating)}",
                            color = Silver, fontFamily = Vazir)
                        Text(m.genres.joinToString("، "), color = Color.Gray, fontFamily = Vazir, fontSize = 12.sp)
                    }
                }
            }
        } else {
            item {
                Text("ژانرها", color = Color.White, fontFamily = Vazir,
                    fontWeight = FontWeight.Bold, fontSize = 22.sp)
            }
            items(GENRE_CARDS.chunked(2)) { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GenreCardView(pair[0], Modifier.weight(1f)) { openGenre(pair[0]) }
                    if (pair.size > 1) GenreCardView(pair[1], Modifier.weight(1f)) { openGenre(pair[1]) }
                    else Spacer(Modifier.weight(1f))
                }
            }
        }
        item { Spacer(Modifier.height(14.dp)) }
    }
}

@Composable
fun SourceRow(src: Source, onPlay: () -> Unit, onDownload: () -> Unit) {
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
        .clip(RoundedCornerShape(12.dp)).background(Card).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("${src.quality}  •  ${src.size}  •  ${src.provider}", color = Color.White,
                fontFamily = Vazir, fontWeight = FontWeight.Bold)
            Text(if (src.isDirect) "پخش مستقیم • بدون تورنت" else "سیدر: ${src.seeds}   پیر: ${src.peers}",
                color = if (src.isDirect) Color(0xFF8FE388) else Silver, fontFamily = Vazir, fontSize = 13.sp)
            Text(src.name, color = Color.Gray, fontFamily = Vazir, fontSize = 11.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = {
            val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("link", src.url.ifBlank { src.magnet }))
            Toast.makeText(ctx, "لینک کپی شد", Toast.LENGTH_SHORT).show()
        }) { Icon(Icons.Filled.ContentCopy, null, tint = Silver) }
        IconButton(onClick = onDownload) { Icon(Icons.Filled.Download, null, tint = Silver) }
        Button(onClick = onPlay, colors = ButtonDefaults.buttonColors(containerColor = Silver)) {
            Icon(Icons.Filled.PlayArrow, null, tint = Color.Black)
            Text("پخش", color = Color.Black, fontFamily = Vazir, fontWeight = FontWeight.Bold)
        }
    }
}

/** دانلود آفلاین: تورنت در پس‌زمینه دانلود می‌شود و در صفحه دانلودها دیده می‌شود */
fun startOfflineDownload(ctx: android.content.Context, title: String, src: Source,
                         scope: kotlinx.coroutines.CoroutineScope) {
    if (src.isDirect) {
        // دانلود مستقیم فایل (HLS دانلود نمی‌شود؛ فقط لینک فایل مستقیم)
        if (src.url.contains(".m3u8", true)) {
            Toast.makeText(ctx, "این منبع فقط پخش مستقیم است و دانلود ندارد", Toast.LENGTH_LONG).show()
            return
        }
        Library.saveDownload(ctx, DownloadEntry(title, src.url, "", false))
        Toast.makeText(ctx, "دانلود شروع شد؛ در صفحه دانلودها ببین", Toast.LENGTH_LONG).show()
        scope.launch(Dispatchers.IO) {
            val ext = src.url.substringBefore("?").substringAfterLast(".", "mp4").take(4)
            val dest = File(ctx.filesDir, "downloads/${title.hashCode()}.$ext")
            val ok = Api.downloadFile(src.url, dest) { }
            Library.saveDownload(ctx, DownloadEntry(title, src.url, if (ok) dest.absolutePath else "", ok))
        }
        return
    }
    Library.saveDownload(ctx, DownloadEntry(title, src.magnet, "", false))
    Toast.makeText(ctx, "دانلود شروع شد؛ در صفحه دانلودها ببین", Toast.LENGTH_LONG).show()
    scope.launch(Dispatchers.IO) {
        val f = TorrentStream.start(ctx, src.magnet)
        if (f != null) {
            Library.saveDownload(ctx, DownloadEntry(title, src.magnet, f.absolutePath, false))
            while (TorrentStream.activeMagnet == src.magnet) {
                val (p, _, _) = TorrentStream.progress()
                if (p >= 0.999f) {
                    Library.saveDownload(ctx, DownloadEntry(title, src.magnet, f.absolutePath, true))
                    break
                }
                delay(3000)
            }
        }
    }
}

@Composable
fun DetailScreen(movie0: Movie, onBack: () -> Unit, play: (PlayReq) -> Unit) {
    val ctx = LocalContext.current
    var movie by remember { mutableStateOf(movie0) }
    var sources by remember { mutableStateOf(movie0.torrents) }
    var subs by remember { mutableStateOf<List<Subtitle>>(emptyList()) }
    var chosenSub by remember { mutableStateOf<File?>(null) }
    var chosenSubName by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var msg by remember { mutableStateOf<String?>(null) }
    var isFav by remember { mutableStateOf(Library.isFavorite(ctx, movie0)) }
    // سریال
    var seasons by remember { mutableStateOf<List<Int>>(emptyList()) }
    var season by remember { mutableStateOf(1) }
    var episodes by remember { mutableStateOf<List<Episode>>(emptyList()) }
    var selectedEp by remember { mutableStateOf<Episode?>(null) }
    var epSources by remember { mutableStateOf<List<Source>>(emptyList()) }
    var epLoading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(movie0.id) {
        withContext(Dispatchers.IO) {
            val key = Prefs.tmdbKey(ctx)
            if (movie0.isTv) {
                val (full, ss) = Api.tmdbTvDetail(key, movie0)
                movie = full; seasons = ss
                season = ss.firstOrNull() ?: 1
                episodes = Api.tmdbEpisodes(key, full, season)
                subs = Api.subtitles(full.imdb, full.title, Prefs.openSubtitlesKey(ctx))
            } else {
                val full = Api.tmdbDetail(key, movie0)
                movie = full
                val addon = Api.builtInStreams(full.imdb, false)
                val apibay = Api.apibay("${full.title} ${full.year}")
                sources = (addon + full.torrents + apibay)
                    .distinctBy { it.url.ifBlank { it.magnet.substringBefore("&dn") } }
                    .sortedWith(Api.sourceOrder)
                subs = Api.subtitles(full.imdb, full.title, Prefs.openSubtitlesKey(ctx))
            }
            loading = false
        }
    }
    fun loadSeason(s: Int) {
        season = s; selectedEp = null; epSources = emptyList(); epLoading = true
        scope.launch {
            episodes = withContext(Dispatchers.IO) { Api.tmdbEpisodes(Prefs.tmdbKey(ctx), movie, s) }
            epLoading = false
        }
    }
    fun loadEpisode(ep: Episode) {
        selectedEp = ep; epSources = emptyList(); epLoading = true
        scope.launch {
            epSources = withContext(Dispatchers.IO) { Api.episodeSources(movie, ep.season, ep.number) }
            epLoading = false
        }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Box(Modifier.fillMaxWidth().height(280.dp)) {
                NetImage(movie.backdrop.ifBlank { movie.poster }, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                    listOf(Color.Transparent, Bg))))
                IconButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) {
                    Icon(Icons.Filled.ArrowBack, null, tint = Color.White)
                }
                IconButton(onClick = { isFav = Library.toggleFavorite(ctx, movie) },
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                    Icon(if (isFav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, null,
                        tint = if (isFav) Color(0xFFFF5A76) else Color.White)
                }
                Row(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                    NetImage(movie.poster, Modifier.width(96.dp).height(140.dp).clip(RoundedCornerShape(10.dp)))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.align(Alignment.Bottom)) {
                        Text(movie.title, color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                        Text("${if (movie.isTv) "سریال • " else ""}${movie.year}  ★ ${String.format("%.1f", movie.rating)}" +
                            if (movie.runtime > 0) "  ${movie.runtime} دقیقه" else "",
                            color = Silver, fontFamily = Vazir)
                        Text(movie.genres.joinToString("، "), color = Color.Gray, fontFamily = Vazir, fontSize = 13.sp)
                    }
                }
            }
            if (movie.overview.isNotBlank())
                Text(movie.overview, color = Color.LightGray, fontFamily = Vazir,
                    modifier = Modifier.padding(16.dp), lineHeight = 26.sp)
            if (movie.cast.isNotEmpty())
                Text("بازیگران: " + movie.cast.joinToString("، "), color = Silver, fontFamily = Vazir,
                    modifier = Modifier.padding(horizontal = 16.dp))
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp), color = Silver)
            msg?.let { Text(it, color = Color(0xFFFFC46B), fontFamily = Vazir, modifier = Modifier.padding(16.dp)) }
        }

        if (movie.isTv) {
            item {
                Text("فصل‌ها", color = Color.White, fontFamily = Vazir,
                    fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(16.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    seasons.forEach { s ->
                        FilterChip(selected = s == season, onClick = { loadSeason(s) },
                            label = { Text("فصل $s", fontFamily = Vazir) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Silver, selectedLabelColor = Color.Black,
                                labelColor = Silver))
                    }
                }
                if (epLoading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp), color = Silver)
            }
            items(episodes) { ep ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selectedEp?.number == ep.number) Color(0xFF26282E) else Card)
                    .clickable { loadEpisode(ep) }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    NetImage(ep.still, Modifier.width(110.dp).height(64.dp).clip(RoundedCornerShape(8.dp)))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("قسمت ${ep.number}" + if (ep.name.isNotBlank()) " • ${ep.name}" else "",
                            color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold)
                        if (ep.overview.isNotBlank())
                            Text(ep.overview, color = Color.Gray, fontFamily = Vazir, fontSize = 12.sp,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Filled.PlayCircle, null, tint = Silver)
                }
            }
            if (selectedEp != null) {
                item {
                    Text("منبع‌های فصل ${selectedEp!!.season} قسمت ${selectedEp!!.number}",
                        color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold,
                        fontSize = 18.sp, modifier = Modifier.padding(16.dp))
                }
                if (!epLoading && epSources.isEmpty()) item {
                    Text("منبعی برای این قسمت پیدا نشد.", color = Silver, fontFamily = Vazir,
                        modifier = Modifier.padding(horizontal = 16.dp))
                }
                items(epSources) { src ->
                    val ep = selectedEp!!
                    SourceRow(src,
                        onPlay = { play(PlayReq(movie, src, null, chosenSub,
                            "فصل ${ep.season} قسمت ${ep.number}", ep.season, ep.number)) },
                        onDownload = { startOfflineDownload(ctx,
                            "${movie.title} فصل ${ep.season} قسمت ${ep.number}", src, scope) })
                }
            }
        } else {
            item {
                Text("منبع‌های پخش", color = Color.White, fontFamily = Vazir,
                    fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(16.dp))
            }
            if (!loading && sources.isEmpty()) item {
                Text("منبعی پیدا نشد.", color = Silver, fontFamily = Vazir, modifier = Modifier.padding(horizontal = 16.dp))
            }
            items(sources) { src ->
                SourceRow(src,
                    onPlay = { play(PlayReq(movie, src, null, chosenSub)) },
                    onDownload = { startOfflineDownload(ctx, movie.title, src, scope) })
            }
        }

        item {
            Text("زیرنویس (فارسی اول)", color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(16.dp))
            if (chosenSubName.isNotBlank())
                Text("زیرنویس انتخاب‌شده: $chosenSubName", color = Color(0xFF8FE388),
                    fontFamily = Vazir, modifier = Modifier.padding(horizontal = 16.dp))
        }
        if (!loading && subs.isEmpty()) item {
            Text("زیرنویسی پیدا نشد.", color = Silver, fontFamily = Vazir, modifier = Modifier.padding(horizontal = 16.dp))
        }
        items(subs) { sub ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(12.dp)).background(Card).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (sub.lang == "fa") "فارسی" else "انگلیسی", color = Color.White,
                        fontFamily = Vazir, fontWeight = FontWeight.Bold)
                    Text(sub.name, color = Color.Gray, fontFamily = Vazir, fontSize = 11.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${sub.downloads} دانلود", color = Silver, fontFamily = Vazir, fontSize = 12.sp)
                }
                OutlinedButton(onClick = {
                    val key = Prefs.openSubtitlesKey(ctx)
                    msg = "در حال دانلود زیرنویس…"
                    scope.launch {
                        val f = withContext(Dispatchers.IO) {
                            Api.downloadSubtitle(key, sub, File(ctx.filesDir, "subs"))
                        }
                        if (f != null) { chosenSub = f; chosenSubName = sub.name; msg = "زیرنویس آماده شد؛ حالا پخش را بزن." }
                        else msg = "دانلود زیرنویس ناموفق بود؛ شاید سهمیه روزانه تمام شده باشد."
                    }
                }) { Text("دانلود و اتصال", fontFamily = Vazir, color = Silver) }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun DownloadsScreen(playLocal: (DownloadEntry) -> Unit) {
    val ctx = LocalContext.current
    var list by remember { mutableStateOf(Library.downloads(ctx)) }
    var activeProgress by remember { mutableStateOf(0f) }
    var activeRate by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            list = Library.downloads(ctx)
            val (p, r, _) = TorrentStream.progress()
            activeProgress = p; activeRate = r
            delay(2000)
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("دانلودها", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        Text("دانلود آفلاین با تورنت انجام می‌شود؛ سرعتش به سیدر بستگی دارد و هم‌زمان فقط یک دانلود فعال است.",
            color = Color.Gray, fontFamily = Vazir, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        if (list.isEmpty())
            Text("هنوز دانلودی نداری. روی آیکن دانلود کنار هر منبع بزن.", color = Silver, fontFamily = Vazir)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list) { e ->
                val isActive = TorrentStream.activeMagnet == e.magnet && !e.done
                val file = File(e.filePath)
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Card).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(e.title, color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(when {
                            e.done -> "تمام شد • ${if (file.exists()) Api.humanSize(file.length()) else ""}"
                            isActive -> "در حال دانلود: ${(activeProgress * 100).toInt()}٪ • ${Api.humanSize(activeRate)}/s"
                            e.filePath.isNotBlank() && file.exists() -> "ناتمام • ${Api.humanSize(file.length())} گرفته شده"
                            else -> "در صف / متوقف"
                        }, color = Silver, fontFamily = Vazir, fontSize = 13.sp)
                        if (isActive) LinearProgressIndicator(progress = { activeProgress },
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp), color = Silver)
                    }
                    if (e.filePath.isNotBlank() && file.exists() && file.length() > 1024 * 1024)
                        IconButton(onClick = { playLocal(e) }) {
                            Icon(Icons.Filled.PlayArrow, null, tint = Silver)
                        }
                    IconButton(onClick = {
                        if (TorrentStream.activeMagnet == e.magnet) TorrentStream.stop()
                        runCatching { file.delete() }
                        Library.removeDownload(ctx, e)
                        list = Library.downloads(ctx)
                    }) { Icon(Icons.Filled.Delete, null, tint = Color(0xFFFF8A8A)) }
                }
            }
        }
    }
}

@Composable
fun PlayerScreen(req: PlayReq, onBack: () -> Unit, onEnded: () -> Unit) {
    val ctx = LocalContext.current
    var status by remember { mutableStateOf("در حال وصل شدن به تورنت…") }
    var file by remember { mutableStateOf<File?>(req.localFile) }
    var ready by remember { mutableStateOf(req.localFile != null || req.source?.isDirect == true) }
    var failed by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    var progress by remember { mutableStateOf(0f) }
    var rate by remember { mutableStateOf(0L) }
    var peers by remember { mutableStateOf(0) }
    var seeds by remember { mutableStateOf(0) }
    var locked by remember { mutableStateOf(false) }
    var speedIdx by remember { mutableStateOf(1) }
    val speeds = listOf(0.5f, 1f, 1.25f, 1.5f, 2f)
    var playerRef by remember { mutableStateOf<ExoPlayer?>(null) }
    var exited by remember { mutableStateOf(false) }

    fun savePosition() {
        val pl = playerRef ?: return
        val src = req.source ?: return
        runCatching {
            Library.saveContinue(ctx, ContinueEntry(
                req.movie, req.epLabel, src.magnet.ifBlank { src.url }, src.name,
                pl.currentPosition, pl.duration.coerceAtLeast(0), req.season, req.episode))
        }
    }

    // خروج فوری: هیچ کاری روی نخ اصلی بلاک نمی‌شود؛ لغو تورنت پس‌زمینه است
    fun exit() {
        if (exited) return
        exited = true
        savePosition()
        runCatching { playerRef?.stop(); playerRef?.release() }
        playerRef = null
        req.source?.let { src ->
            val downloading = Library.downloads(ctx).filter { !it.done }.map { it.magnet }.toSet()
            TorrentStream.stopUnlessDownloading(src.magnet, downloading)
        }
        onBack()
    }
    BackHandler { exit() }

    LaunchedEffect(req.source?.magnet, req.source?.url, req.localFile?.absolutePath, attempt) {
        val src = req.source ?: return@LaunchedEffect
        if (src.isDirect) { ready = true; return@LaunchedEffect }
        failed = null; ready = false; file = null
        progress = 0f; rate = 0; peers = 0; seeds = 0
        status = "در حال وصل شدن به تورنت…"
        val startedAt = System.currentTimeMillis()
        // وضعیت زنده حتی هنگام گرفتن متادیتا (پیر/سیدر/سرعت/زمان سپری‌شده)
        val ticker = launch {
            while (true) {
                val st = TorrentStream.stats()
                progress = st.progress; rate = st.rate; peers = st.peers; seeds = st.seeds
                delay(1000)
            }
        }
        val f = withContext(Dispatchers.IO) { TorrentStream.start(ctx, src.magnet) }
        if (exited) { ticker.cancel(); return@LaunchedEffect }
        if (f == null) {
            ticker.cancel()
            failed = TorrentStream.error
                ?: "به تورنت وصل نشد؛ سیدر این منبع کم است یا اینترنت ضعیف است."
            return@LaunchedEffect
        }
        file = f
        status = "وصل شد؛ در حال گرفتن ابتدای فیلم…"
        var waited = 0
        while (true) {
            val st = TorrentStream.stats()
            progress = st.progress; rate = st.rate; peers = st.peers; seeds = st.seeds
            val have = if (f.exists()) f.length() else 0L
            status = "دانلود: ${(st.progress * 100).toInt()}٪  •  ${Api.humanSize(st.rate)}/s" +
                "  •  سیدر: ${st.seeds}  •  پیر: ${st.peers}"
            if (have > 8 * 1024 * 1024 || st.progress > 0.03f) { ready = true; break }
            if (exited) break
            // اگر ۶۰ ثانیه هیچ داده‌ای نیامد، به‌جای چرخیدن ابدی خطا بده
            if (waited >= 60 && have == 0L) {
                failed = "از این منبع داده‌ای نمی‌آید؛ سیدرش کم است. منبع دیگری را امتحان کن."
                TorrentStream.stop()
                break
            }
            delay(1000); waited++
        }
        ticker.cancel()
        @Suppress("UNUSED_EXPRESSION") startedAt
    }
    DisposableEffect(Unit) {
        onDispose {
            // فقط ذخیره موقعیت و لغو غیربلاک‌کننده؛ release پخش‌کننده پایین انجام می‌شود
            if (!exited) {
                savePosition()
                req.source?.let { src ->
                    val downloading = Library.downloads(ctx).filter { !it.done }.map { it.magnet }.toSet()
                    TorrentStream.stopUnlessDownloading(src.magnet, downloading)
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        if (!locked) Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { exit() }) { Icon(Icons.Filled.ArrowBack, null, tint = Color.White) }
            Text(req.movie.title + if (req.epLabel.isNotBlank()) " • ${req.epLabel}" else "",
                color = Color.White, fontFamily = Vazir, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            TextButton(onClick = {
                speedIdx = (speedIdx + 1) % speeds.size
                playerRef?.setPlaybackSpeed(speeds[speedIdx])
            }) { Text("${speeds[speedIdx]}x", color = Silver, fontFamily = Vazir, fontWeight = FontWeight.Bold) }
            IconButton(onClick = { locked = true }) {
                Icon(Icons.Filled.Lock, null, tint = Color.White)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val err = failed
            if (ready && (file != null || req.source?.isDirect == true)) {
                val directUrl = req.source?.url ?: ""
                val player = remember(file?.absolutePath, directUrl, attempt) {
                    val httpFactory = DefaultHttpDataSource.Factory()
                        .setUserAgent("Frame/1.8 Android")
                        .setDefaultRequestProperties(req.source?.headers ?: emptyMap())
                    ExoPlayer.Builder(ctx)
                        .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
                        .build().apply {
                        val builder = MediaItem.Builder()
                            .setUri(if (directUrl.isNotBlank()) Uri.parse(directUrl) else Uri.fromFile(file))
                        val sub = req.subtitle
                        if (sub != null && sub.exists()) {
                            builder.setSubtitleConfigurations(listOf(
                                MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(sub))
                                    .setMimeType(MimeTypes.APPLICATION_SUBRIP)
                                    .setLanguage("fa").setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()))
                        }
                        setMediaItem(builder.build())
                        if (req.startPositionMs > 0) seekTo(req.startPositionMs)
                        prepare(); playWhenReady = true
                        addListener(object : Player.Listener {
                            override fun onPlaybackStateChanged(state: Int) {
                                if (state == Player.STATE_ENDED && !exited) onEnded()
                            }
                            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                                failed = "پخش این منبع مستقیم ناموفق بود؛ منبع دیگری را امتحان کن."
                                ready = false
                            }
                        })
                    }
                }
                playerRef = player
                DisposableEffect(player) {
                    onDispose {
                        runCatching { player.stop() }
                        runCatching { player.release() }
                        if (playerRef === player) playerRef = null
                    }
                }
                AndroidView(factory = { c ->
                    PlayerView(c).apply { this.player = player; useController = !locked }
                }, update = { it.useController = !locked },
                    modifier = Modifier.fillMaxSize())
                LaunchedEffect(player) {
                    while (true) {
                        delay(5000)
                        savePosition()
                        val st = TorrentStream.stats()
                        progress = st.progress; rate = st.rate; peers = st.peers; seeds = st.seeds
                    }
                }
            } else if (err != null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)) {
                        Icon(Icons.Filled.CloudOff, null, tint = Silver, modifier = Modifier.size(48.dp))
                        Spacer(Modifier.height(16.dp))
                        Text(err, color = Color.White, fontFamily = Vazir)
                        Spacer(Modifier.height(20.dp))
                        Button(onClick = { attempt++ },
                            colors = ButtonDefaults.buttonColors(containerColor = Silver)) {
                            Icon(Icons.Filled.Refresh, null, tint = Color.Black)
                            Spacer(Modifier.width(6.dp))
                            Text("تلاش دوباره", color = Color.Black, fontFamily = Vazir,
                                fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = { exit() }) {
                            Text("برگشت و انتخاب منبع دیگر", color = Silver, fontFamily = Vazir)
                        }
                    }
                }
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        CircularProgressIndicator(color = Silver)
                        Spacer(Modifier.height(16.dp))
                        Text(status, color = Color.White, fontFamily = Vazir)
                        Spacer(Modifier.height(8.dp))
                        Text("سیدر: $seeds  •  پیر: $peers  •  سرعت: ${Api.humanSize(rate)}/s",
                            color = Silver, fontFamily = Vazir, fontSize = 13.sp)
                        Spacer(Modifier.height(8.dp))
                        Text("شروع پخش به سیدر و سرعت اینترنت بستگی دارد؛ منبع با سیدر بیشتر سریع‌تر شروع می‌شود. حداکثر ۶۰ ثانیه صبر می‌کند و بعد خطا می‌دهد.",
                            color = Color.Gray, fontFamily = Vazir, fontSize = 13.sp)
                    }
                }
            }
            if (locked) IconButton(onClick = { locked = false },
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)
                    .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(50))) {
                Icon(Icons.Filled.LockOpen, null, tint = Color.White)
            }
        }
        if (req.source != null && !req.source.isDirect && !locked) {
            LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth(), color = Silver)
            Text("دانلود فیلم: ${(progress * 100).toInt()}٪  •  ${Api.humanSize(rate)}/s" +
                "  •  سیدر: $seeds  •  پیر: $peers" +
                if (req.movie.isTv) "  •  قسمت بعدی خودکار پخش می‌شود" else "",
                color = Silver, fontFamily = Vazir, fontSize = 12.sp, modifier = Modifier.padding(10.dp))
        }
    }
}

@Composable
fun SettingsScreen(updateMsg: String?, checkUpdate: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("تنظیمات", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        Text("فریم نسخه ۱٫۸", color = Silver, fontFamily = Vazir)
        Spacer(Modifier.height(24.dp))
        OutlinedButton(onClick = checkUpdate) { Text("بررسی به‌روزرسانی", fontFamily = Vazir, color = Silver) }
        updateMsg?.let { Text(it, color = Silver, fontFamily = Vazir, modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.height(24.dp))
        Text("درباره فریم", color = Color.White, fontFamily = Vazir, fontWeight = FontWeight.Bold)
        Text("کاتالوگ فیلم و سریال با پوستر و توضیحات، پخش مستقیم و تورنت و زیرنویس فارسی؛ بدون نیاز به هیچ کلید یا حسابی.",
            color = Color.Gray, fontFamily = Vazir, fontSize = 13.sp)
        Spacer(Modifier.height(16.dp))
        Text("منبع‌ها: کاتالوگ TMDB/YTS، منبع‌های داخلی پخش مستقیم و تورنت، زیرنویس OpenSubtitles.",
            color = Color.Gray, fontFamily = Vazir, fontSize = 12.sp)
    }
}
