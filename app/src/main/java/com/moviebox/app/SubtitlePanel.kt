package com.moviebox.app

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val SubRed = Color(0xFFE50914)
private val SubPanelBg = Color(0xFF0B0B0D)
private val SubPanelBorder = Color(0xFF3A3A3E)
private val SubPreviewBg = Color(0xFF161616)

// ترتیب نمایش در چیدمان راست‌به‌چپ، عین ویدیو: سفید سمت راست است.
val SubtitleTextColors = listOf(
    Color.White, Color(0xFFFFD84D), Color(0xFF55B7F5),
    Color(0xFF62E6A8), Color(0xFFFF4B33),
)
val SubtitleBackgroundColors = listOf(
    Color.Black, Color(0xFF354052), Color(0xFF55565A), Color(0xFF6E2B35),
    Color(0xFF245C43), Color(0xFF2F3DB8), SubRed, Color.White,
)

/** همه تنظیم‌های ظاهری زیرنویس؛ روی گوشی ذخیره می‌شوند و در پخش بعدی هم می‌مانند. */
data class SubtitleStyle(
    val textSize: Float = 20f,
    val scalePercent: Float = 100f,
    val textColorIndex: Int = 0,
    val backgroundEnabled: Boolean = false,
    val backgroundColorIndex: Int = 0,
    val backgroundTransparency: Float = 0f,
    val bold: Boolean = true,
    val outline: Boolean = true,
    val shadow: Boolean = true,
    val softFade: Boolean = true,
    val outlineWidth: Float = 2.4f,
    // ۰ اولی پایین/دومی بالا، ۱ هر دو پایین، ۲ هر دو بالا، ۳ اولی بالا/دومی پایین
    val positionMode: Int = 0,
    val bottomDistance: Float = 28f,
    val topDistance: Float = 22f,
    // تأخیر هماهنگی بر حسب میلی‌ثانیه؛ مثبت یعنی دیرتر، منفی یعنی زودتر
    val subtitleDelayMs: Long = 0L,
    val audioDelayMs: Long = 0L,
) {
    val effectiveTextSize: Float get() = textSize * scalePercent / 100f
    val textColor: Color get() = SubtitleTextColors[textColorIndex.coerceIn(SubtitleTextColors.indices)]
    val backgroundColor: Color
        get() = SubtitleBackgroundColors[backgroundColorIndex.coerceIn(SubtitleBackgroundColors.indices)]
            .copy(alpha = ((100f - backgroundTransparency) / 100f).coerceIn(0f, 1f))
}

fun loadSubtitleStyle(ctx: Context): SubtitleStyle {
    fun f(key: String, def: Float) = Prefs.get(ctx, key).toFloatOrNull() ?: def
    fun i(key: String, def: Int) = Prefs.get(ctx, key).toIntOrNull() ?: def
    fun b(key: String, def: Boolean) = Prefs.get(ctx, key).let {
        if (it.isBlank()) def else it == "1"
    }
    return SubtitleStyle(
        textSize = f("sub_text_size", 20f).coerceIn(12f, 34f),
        scalePercent = f("sub_scale", 100f).coerceIn(60f, 160f),
        textColorIndex = i("sub_text_color", 0).coerceIn(SubtitleTextColors.indices),
        backgroundEnabled = b("sub_bg_enabled", false),
        backgroundColorIndex = i("sub_bg_color", 0).coerceIn(SubtitleBackgroundColors.indices),
        backgroundTransparency = f("sub_bg_transparency", 0f).coerceIn(0f, 100f),
        bold = b("sub_bold", true),
        outline = b("sub_outline", true),
        shadow = b("sub_shadow", true),
        softFade = b("sub_soft_fade", true),
        outlineWidth = f("sub_outline_width", 2.4f).coerceIn(0f, 6f),
        positionMode = i("sub_position", 0).coerceIn(0, 3),
        bottomDistance = f("sub_bottom_distance", 28f).coerceIn(0f, 120f),
        topDistance = f("sub_top_distance", 22f).coerceIn(0f, 120f),
        subtitleDelayMs = (Prefs.get(ctx, "sub_delay_ms").toLongOrNull() ?: 0L)
            .coerceIn(-5000L, 5000L),
        audioDelayMs = (Prefs.get(ctx, "audio_delay_ms").toLongOrNull() ?: 0L)
            .coerceIn(-5000L, 5000L),
    )
}

fun saveSubtitleStyle(ctx: Context, s: SubtitleStyle) {
    Prefs.set(ctx, "sub_text_size", s.textSize.toString())
    Prefs.set(ctx, "sub_scale", s.scalePercent.toString())
    Prefs.set(ctx, "sub_text_color", s.textColorIndex.toString())
    Prefs.set(ctx, "sub_bg_enabled", if (s.backgroundEnabled) "1" else "0")
    Prefs.set(ctx, "sub_bg_color", s.backgroundColorIndex.toString())
    Prefs.set(ctx, "sub_bg_transparency", s.backgroundTransparency.toString())
    Prefs.set(ctx, "sub_bold", if (s.bold) "1" else "0")
    Prefs.set(ctx, "sub_outline", if (s.outline) "1" else "0")
    Prefs.set(ctx, "sub_shadow", if (s.shadow) "1" else "0")
    Prefs.set(ctx, "sub_soft_fade", if (s.softFade) "1" else "0")
    Prefs.set(ctx, "sub_outline_width", s.outlineWidth.toString())
    Prefs.set(ctx, "sub_position", s.positionMode.toString())
    Prefs.set(ctx, "sub_bottom_distance", s.bottomDistance.toString())
    Prefs.set(ctx, "sub_top_distance", s.topDistance.toString())
    Prefs.set(ctx, "sub_delay_ms", s.subtitleDelayMs.coerceIn(-5000L, 5000L).toString())
    Prefs.set(ctx, "audio_delay_ms", s.audioDelayMs.coerceIn(-5000L, 5000L).toString())
}

/** متن زیرنویس با همان رنگ/حاشیه/سایه/پس‌زمینه‌ای که در پنل انتخاب شده است. */
@Composable
fun StyledSubtitleText(text: String, style: SubtitleStyle, modifier: Modifier = Modifier) {
    var shown by remember(text) { mutableStateOf(!style.softFade) }
    LaunchedEffect(text, style.softFade) { shown = true }
    val alpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(if (style.softFade) 220 else 0), label = "subtitleFade")
    val fontSize = style.effectiveTextSize.sp
    val lineHeight = (style.effectiveTextSize * 1.35f).sp
    val weight = if (style.bold) FontWeight.Bold else FontWeight.Normal
    Box(
        modifier.graphicsLayer { this.alpha = alpha }
            .clip(RoundedCornerShape(8.dp))
            .background(if (style.backgroundEnabled) style.backgroundColor else Color.Transparent)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (style.outline && style.outlineWidth > 0f) {
            Text(
                text, color = Color.Black, fontFamily = Vazir, fontWeight = weight,
                fontSize = fontSize, lineHeight = lineHeight, textAlign = TextAlign.Center,
                style = TextStyle(drawStyle = Stroke(
                    width = style.outlineWidth, join = StrokeJoin.Round)),
            )
        }
        Text(
            text, color = style.textColor, fontFamily = Vazir, fontWeight = weight,
            fontSize = fontSize, lineHeight = lineHeight, textAlign = TextAlign.Center,
            style = TextStyle(shadow = if (style.shadow)
                Shadow(Color.Black.copy(alpha = 0.9f), Offset(2f, 2f), 4f) else null),
        )
    }
}

data class SubtitleTrackOption(
    val label: String, val selected: Boolean, val onClick: () -> Unit,
)

@Composable
private fun SubSliderRow(
    label: String, value: Float, range: ClosedFloatingPointRange<Float>,
    valueText: String, onChange: (Float) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontFamily = Vazir, fontSize = 15.sp,
            modifier = Modifier.width(150.dp))
        Slider(value = value, onValueChange = onChange, valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = SubRed, activeTrackColor = SubRed,
                inactiveTrackColor = Color(0xFF34343A)),
            modifier = Modifier.weight(1f))
        Text(valueText, color = Color.White, fontFamily = Vazir, fontSize = 14.sp,
            textAlign = TextAlign.End, modifier = Modifier.width(64.dp))
    }
}

@Composable
private fun SubColorRow(
    label: String, colors: List<Color>, selected: Int, onPick: (Int) -> Unit,
) {
    Text(label, color = Color.White, fontFamily = Vazir, fontSize = 15.sp,
        modifier = Modifier.padding(top = 10.dp, bottom = 8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState())) {
        colors.forEachIndexed { index, color ->
            Box(
                Modifier.size(38.dp).clip(CircleShape).background(color)
                    .border(if (index == selected) 3.dp else 1.dp,
                        if (index == selected) SubRed else Color(0xFF55565C), CircleShape)
                    .clickable { onPick(index) },
                contentAlignment = Alignment.Center,
            ) {
                if (index == selected) Icon(Icons.Filled.Check, null,
                    tint = if (color == Color.White || color == Color(0xFFFFD84D))
                        Color.Black else Color.White,
                    modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun SubCheck(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clip(RoundedCornerShape(10.dp))
            .clickable { onChange(!checked) }.padding(horizontal = 4.dp, vertical = 4.dp)) {
        Checkbox(checked = checked, onCheckedChange = onChange,
            colors = CheckboxDefaults.colors(
                checkedColor = SubRed, checkmarkColor = Color.White,
                uncheckedColor = Color(0xFF777780)))
        Text(label, color = Color.White, fontFamily = Vazir, fontSize = 14.sp, maxLines = 1)
    }
}

@Composable
private fun SubChoice(label: String, selected: Boolean, modifier: Modifier = Modifier,
                      onClick: () -> Unit) {
    Row(
        modifier.height(48.dp).clip(RoundedCornerShape(12.dp))
            .background(if (selected) SubRed else Color(0xFF111114))
            .border(1.dp, if (selected) SubRed else SubPanelBorder, RoundedCornerShape(12.dp))
            .clickable { onClick() }.padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (selected) {
            Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, color = Color.White,
            fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun delayText(ms: Long): String {
    val sec = ms / 1000f
    return if (ms == 0L) "0.0s" else "%+.1fs".format(sec)
}

@Composable
private fun DelayControl(
    label: String, valueMs: Long, onChange: (Long) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontFamily = Vazir,
            fontWeight = FontWeight.Bold, fontSize = 16.sp,
            modifier = Modifier.weight(1f))
        Text(delayText(valueMs), color = SubRed, fontFamily = Vazir,
            fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
    Slider(
        value = valueMs / 1000f,
        onValueChange = { v ->
            onChange((kotlin.math.round(v * 10f).toLong() * 100L).coerceIn(-5000L, 5000L))
        },
        valueRange = -5f..5f,
        steps = 99,
        colors = SliderDefaults.colors(
            thumbColor = Color.White, activeTrackColor = SubRed,
            inactiveTrackColor = Color(0xFF34343A)),
        modifier = Modifier.fillMaxWidth(),
    )
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // در چیدمان راست‌به‌چپ، دکمه اول سمت راست طرح است: ‎-۰٫۱
        Box(
            Modifier.width(86.dp).height(38.dp).clip(RoundedCornerShape(50))
                .background(Color(0xFF26262C))
                .border(1.dp, SubPanelBorder, RoundedCornerShape(50))
                .clickable {
                    onChange((valueMs - 100L).coerceIn(-5000L, 5000L))
                },
            contentAlignment = Alignment.Center,
        ) {
            Text("-۰٫۱", color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        Text("ثانیه", color = Silver, fontFamily = Vazir, fontSize = 13.sp,
            textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        Box(
            Modifier.width(86.dp).height(38.dp).clip(RoundedCornerShape(50))
                .background(Color(0xFF26262C))
                .border(1.dp, SubPanelBorder, RoundedCornerShape(50))
                .clickable {
                    onChange((valueMs + 100L).coerceIn(-5000L, 5000L))
                },
            contentAlignment = Alignment.Center,
        ) {
            Text("+۰٫۱", color = Color.White, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
    }
}

@Composable
private fun SubtitlePreview(style: SubtitleStyle, compact: Boolean = false) {
    Box(
        Modifier.fillMaxWidth().height(if (compact) 92.dp else 150.dp)
            .clip(RoundedCornerShape(14.dp)).background(SubPreviewBg)
            .border(1.dp, SubPanelBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        val primaryTop = style.positionMode == 2 || style.positionMode == 3
        val secondaryTop = style.positionMode == 0 || style.positionMode == 2
        if (!compact) {
            Box(Modifier.fillMaxSize()
                .padding(top = if (secondaryTop && style.positionMode == 2) 42.dp else 0.dp,
                    bottom = if (!secondaryTop && style.positionMode == 1) 42.dp else 0.dp),
                contentAlignment = if (secondaryTop) Alignment.TopCenter else Alignment.BottomCenter) {
                StyledSubtitleText("Secondary Subtitle Sample", style)
            }
        }
        Box(Modifier.fillMaxSize(),
            contentAlignment = if (primaryTop) Alignment.TopCenter else Alignment.BottomCenter) {
            StyledSubtitleText("نمونه زیرنویس اول (فارسی)", style)
        }
    }
}

@Composable
private fun BackgroundControls(style: SubtitleStyle, onStyle: (SubtitleStyle) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 12.dp)) {
        Checkbox(checked = style.backgroundEnabled,
            onCheckedChange = { onStyle(style.copy(backgroundEnabled = it)) },
            colors = CheckboxDefaults.colors(
                checkedColor = SubRed, checkmarkColor = Color.White,
                uncheckedColor = Color(0xFF777780)))
        Text("پس‌زمینه زیرنویس", color = Color.White, fontFamily = Vazir, fontSize = 15.sp)
    }
    SubColorRow("رنگ پس‌زمینه زیرنویس", SubtitleBackgroundColors,
        style.backgroundColorIndex) { onStyle(style.copy(backgroundColorIndex = it)) }
    SubSliderRow("شفافیت پس‌زمینه", style.backgroundTransparency, 0f..100f,
        "${style.backgroundTransparency.toInt()}%") {
        onStyle(style.copy(backgroundTransparency = it))
    }
}

@Composable
private fun SubtitleResultRow(
    sub: Subtitle, selectedPrimary: Boolean, selectedSecondary: Boolean,
    downloadingKey: String?, onPick: (Subtitle, Boolean) -> Unit,
) {
    val lang = when (sub.lang) { "fa" -> "فارسی"; "en" -> "انگلیسی"; else -> sub.lang }
    val meta = buildList {
        add("${sub.downloads} دانلود")
        if (sub.year > 0) add(sub.year.toString())
        if (sub.season > 0 && sub.episode > 0) add("فصل ${sub.season} قسمت ${sub.episode}")
        if (sub.trusted) add("معتبر")
        if (sub.hearingImpaired) add("ناشنوایان")
        if (sub.machineTranslated || sub.aiTranslated) add("ترجمه ماشینی")
        if (sub.fps > 0) add("${sub.fps}fps")
    }.joinToString(" • ")
    Column(
        Modifier.fillMaxWidth().padding(vertical = 5.dp)
            .clip(RoundedCornerShape(14.dp)).background(Color(0xFF121216))
            .border(1.dp, if (selectedPrimary || selectedSecondary) SubRed else SubPanelBorder,
                RoundedCornerShape(14.dp)).padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(lang, color = SubRed, fontFamily = Vazir,
                fontWeight = FontWeight.Bold, fontSize = 15.sp)
            if (sub.matchScore > 0) {
                Spacer(Modifier.width(8.dp))
                Text("تطابق ${sub.matchScore.coerceAtMost(100)}٪", color = Color.White, fontFamily = Vazir,
                    fontWeight = FontWeight.Bold, fontSize = 12.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(SubRed)
                        .padding(horizontal = 8.dp, vertical = 3.dp))
            }
            Spacer(Modifier.weight(1f))
            Text(meta, color = Silver, fontFamily = Vazir, fontSize = 12.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(sub.release.ifBlank { sub.name }, color = Color.White, fontFamily = Vazir,
            fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 5.dp))
        if (sub.name.isNotBlank() && sub.name != sub.release)
            Text(sub.name, color = Color.Gray, fontFamily = Vazir, fontSize = 12.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (sub.matchReason.isNotBlank())
            Text(sub.matchReason, color = Color(0xFF9ED8B2), fontFamily = Vazir,
                fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
        Row(Modifier.padding(top = 9.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val primaryBusy = downloadingKey == "${sub.id}:primary"
            val secondaryBusy = downloadingKey == "${sub.id}:secondary"
            Button(
                onClick = { onPick(sub, false) }, enabled = downloadingKey == null,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (selectedPrimary) SubRed else Color(0xFF26262C),
                    contentColor = Color.White),
                shape = RoundedCornerShape(10.dp),
            ) {
                if (primaryBusy) CircularProgressIndicator(
                    color = SubRed, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text(if (selectedPrimary) "زیرنویس اصلی ✓" else "زیرنویس اصلی",
                    fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            OutlinedButton(
                onClick = { onPick(sub, true) }, enabled = downloadingKey == null,
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = if (selectedSecondary) SubRed else Color.White),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp, if (selectedSecondary) SubRed else SubPanelBorder),
                shape = RoundedCornerShape(10.dp),
            ) {
                if (secondaryBusy) CircularProgressIndicator(
                    color = SubRed, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text(if (selectedSecondary) "زیرنویس دوم ✓" else "زیرنویس دوم",
                    fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
    }
}

/**
 * پنل تنظیمات پلیر و زیرنویس، عین ویدیوی محمد:
 * راست «زیرنویس»، وسط «کادر و تصویر»، چپ «جست‌وجوی زیرنویس»
 * (به‌جای تب «کنترل‌ها»ی ویدیو، طبق دستور محمد).
 */
@Composable
fun SubtitleSettingsPanel(
    style: SubtitleStyle,
    onStyleChange: (SubtitleStyle) -> Unit,
    aspectIdx: Int,
    onAspectChange: (Int) -> Unit,
    trackOptions: List<SubtitleTrackOption>,
    secondaryLabel: String,
    onClearSecondary: () -> Unit,
    smartInfo: String,
    smartResults: List<Subtitle>,
    smartLoading: Boolean,
    smartError: String,
    onSmartSearch: () -> Unit,
    manualInitialQuery: String,
    manualResults: List<Subtitle>,
    manualLoading: Boolean,
    manualError: String,
    onManualSearch: (String, String) -> Unit,
    selectedPrimaryId: String,
    selectedSecondaryId: String,
    downloadingKey: String?,
    message: String?,
    onPickSubtitle: (Subtitle, Boolean) -> Unit,
    onClose: () -> Unit,
) {
    var tab by remember { mutableIntStateOf(0) } // ۰ زیرنویس، ۱ کادر و تصویر، ۲ جست‌وجوی زیرنویس
    var searchMode by remember { mutableIntStateOf(0) } // ۰ هوشمند، ۱ دستی
    var manualQuery by remember(manualInitialQuery) { mutableStateOf(manualInitialQuery) }
    var manualLanguages by remember { mutableStateOf("fa,en") }
    // تأخیرها پیش‌نویس‌اند و با «اعمال تنظیم» روی پخش می‌نشینند تا حرکت
    // اسلایدر وسط فیلم صدا را چند بار جلو/عقب نبرد.
    var draftSubtitleDelay by remember(style.subtitleDelayMs) {
        mutableLongStateOf(style.subtitleDelayMs) }
    var draftAudioDelay by remember(style.audioDelayMs) {
        mutableLongStateOf(style.audioDelayMs) }

    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
        .clickable { onClose() }, contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth(0.94f).widthIn(max = 920.dp)
                .fillMaxHeight(0.92f).heightIn(max = 560.dp)
                .clip(RoundedCornerShape(18.dp)).background(SubPanelBg)
                .border(1.dp, SubPanelBorder, RoundedCornerShape(18.dp))
                .clickable(interactionSource = remember { MutableInteractionSource() },
                    indication = null) {}
                .padding(horizontal = 22.dp, vertical = 16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Settings, null, tint = SubRed, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(8.dp))
                Text("تنظیمات پلیر و زیرنویس", color = Color.White, fontFamily = Vazir,
                    fontWeight = FontWeight.Bold, fontSize = 19.sp)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, "بستن", tint = Color.White)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .border(1.dp, SubPanelBorder, RoundedCornerShape(14.dp)).padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                listOf("زیرنویس", "کادر و تصویر", "جست‌وجوی زیرنویس").forEachIndexed { index, label ->
                    Box(
                        Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(11.dp))
                            .background(if (tab == index) SubRed else Color.Transparent)
                            .clickable { tab = index },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, color = if (tab == index) Color.White else Color(0xFFB8B8BE),
                            fontFamily = Vazir, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            HorizontalDivider(color = SubPanelBorder, modifier = Modifier.padding(vertical = 14.dp))

            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                when (tab) {
                    0 -> {
                        Text("هماهنگی زیرنویس و صدا", color = Color.White,
                            fontFamily = Vazir, fontWeight = FontWeight.Bold,
                            fontSize = 18.sp)
                        Text("اگر زیرنویس جلو یا عقب است، اینجا دقیق تنظیمش کن",
                            color = Silver, fontFamily = Vazir, fontSize = 13.sp,
                            modifier = Modifier.padding(top = 3.dp, bottom = 12.dp))
                        DelayControl("تأخیر زیرنویس", draftSubtitleDelay) {
                            draftSubtitleDelay = it
                        }
                        Spacer(Modifier.height(16.dp))
                        DelayControl("تأخیر صدا", draftAudioDelay) {
                            draftAudioDelay = it
                        }
                        Spacer(Modifier.height(16.dp))
                        Row(Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    onStyleChange(style.copy(
                                        subtitleDelayMs = draftSubtitleDelay,
                                        audioDelayMs = draftAudioDelay))
                                    onClose()
                                },
                                modifier = Modifier.weight(1.25f).height(52.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SubRed, contentColor = Color.White),
                                shape = RoundedCornerShape(50),
                            ) {
                                Icon(Icons.Filled.Check, null,
                                    modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(7.dp))
                                Text("اعمال تنظیم", fontFamily = Vazir,
                                    fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            }
                            Button(
                                onClick = {
                                    draftSubtitleDelay = 0L
                                    draftAudioDelay = 0L
                                },
                                modifier = Modifier.weight(1f).height(52.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF26262C),
                                    contentColor = Color.White),
                                shape = RoundedCornerShape(50),
                            ) {
                                Text("بازگشت پیش‌فرض", fontFamily = Vazir,
                                    fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        SubtitlePreview(style)
                        Spacer(Modifier.height(10.dp))
                        SubSliderRow("اندازه متن", style.textSize, 12f..34f,
                            style.textSize.toInt().toString()) {
                            onStyleChange(style.copy(textSize = it))
                        }
                        SubSliderRow("مقیاس", style.scalePercent, 60f..160f,
                            "${style.scalePercent.toInt()}%") {
                            onStyleChange(style.copy(scalePercent = it))
                        }
                        SubColorRow("رنگ متن", SubtitleTextColors, style.textColorIndex) {
                            onStyleChange(style.copy(textColorIndex = it))
                        }
                        BackgroundControls(style, onStyleChange)
                        Row(Modifier.fillMaxWidth().padding(top = 10.dp)
                            .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            SubCheck("ضخیم (Bold)", style.bold) {
                                onStyleChange(style.copy(bold = it)) }
                            SubCheck("حاشیه دور متن", style.outline) {
                                onStyleChange(style.copy(outline = it)) }
                            SubCheck("سایه", style.shadow) {
                                onStyleChange(style.copy(shadow = it)) }
                            SubCheck("محو شدن نرم", style.softFade) {
                                onStyleChange(style.copy(softFade = it)) }
                        }
                        SubSliderRow("ضخامت حاشیه", style.outlineWidth, 0f..6f,
                            "%.1fpx".format(style.outlineWidth)) {
                            onStyleChange(style.copy(outlineWidth = it))
                        }
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = {
                                onStyleChange(SubtitleStyle())
                                onAspectChange(0)
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.Transparent, contentColor = SubRed),
                            border = BorderStroke(1.dp, SubRed),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("بازگشت تنظیمات پیش‌فرض", fontFamily = Vazir,
                                fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }
                    1 -> {
                        SubtitlePreview(style, compact = true)
                        Text("مکان نمایش زیرنویس (تکی / دوتایی)", color = Color.White,
                            fontFamily = Vazir, fontSize = 15.sp,
                            modifier = Modifier.padding(top = 14.dp, bottom = 9.dp))
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("اولی پایین، دومی بالا", "هر دو پایین",
                                "هر دو بالا", "اولی بالا، دومی پایین")
                                .forEachIndexed { index, label ->
                                    SubChoice(label, style.positionMode == index) {
                                        onStyleChange(style.copy(positionMode = index))
                                    }
                                }
                        }
                        BackgroundControls(style, onStyleChange)
                        SubSliderRow("فاصله از پایین", style.bottomDistance, 0f..120f,
                            style.bottomDistance.toInt().toString()) {
                            onStyleChange(style.copy(bottomDistance = it))
                        }
                        SubSliderRow("فاصله از بالا", style.topDistance, 0f..120f,
                            style.topDistance.toInt().toString()) {
                            onStyleChange(style.copy(topDistance = it))
                        }
                        Text("نسبت تصویر ویدیو", color = Color.White, fontFamily = Vazir,
                            fontSize = 15.sp, modifier = Modifier.padding(top = 12.dp, bottom = 9.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("اصلی", "تمام‌صفحه", "کشیده").forEachIndexed { index, label ->
                                SubChoice(label, aspectIdx == index, Modifier.weight(1f)) {
                                    onAspectChange(index)
                                }
                            }
                        }
                    }
                    else -> {
                        Text("زیرنویس فعلی", color = Color.White, fontFamily = Vazir,
                            fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            trackOptions.forEach { option ->
                                SubChoice(option.label, option.selected) { option.onClick() }
                            }
                            if (secondaryLabel.isNotBlank())
                                SubChoice("حذف زیرنویس دوم", false) { onClearSecondary() }
                        }
                        if (secondaryLabel.isNotBlank())
                            Text("زیرنویس دوم: $secondaryLabel", color = Silver,
                                fontFamily = Vazir, fontSize = 13.sp,
                                modifier = Modifier.padding(top = 7.dp))
                        Spacer(Modifier.height(16.dp))
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
                                .border(1.dp, SubPanelBorder, RoundedCornerShape(13.dp))
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            listOf("جست‌وجوی هوشمند", "جست‌وجوی دستی")
                                .forEachIndexed { index, label ->
                                    Box(
                                        Modifier.weight(1f).height(46.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (searchMode == index) SubRed
                                                else Color.Transparent)
                                            .clickable { searchMode = index },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(label,
                                            color = if (searchMode == index) Color.White
                                                else Color(0xFFB8B8BE),
                                            fontFamily = Vazir, fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp)
                                    }
                                }
                        }
                        Spacer(Modifier.height(12.dp))
                        message?.let {
                            Text(it, color = Color(0xFFFFC46B), fontFamily = Vazir,
                                fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
                        }
                        if (searchMode == 0) {
                            Text(smartInfo, color = Silver, fontFamily = Vazir, fontSize = 14.sp)
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = onSmartSearch, enabled = !smartLoading,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SubRed, contentColor = Color.White),
                                shape = RoundedCornerShape(11.dp),
                            ) {
                                if (smartLoading) CircularProgressIndicator(
                                    color = Color.Black, modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp)
                                else Icon(Icons.Filled.Search, null, modifier = Modifier.size(19.dp))
                                Spacer(Modifier.width(7.dp))
                                Text(if (smartLoading) "در حال جست‌وجو…" else "جست‌وجوی هوشمند دوباره",
                                    fontFamily = Vazir, fontWeight = FontWeight.Bold)
                            }
                            if (smartError.isNotBlank())
                                Text(smartError, color = Color(0xFFFF8A7A), fontFamily = Vazir,
                                    modifier = Modifier.padding(top = 10.dp))
                            if (!smartLoading && smartResults.isEmpty() && smartError.isBlank())
                                Text("برای این عنوان زیرنویسی پیدا نشد؛ جست‌وجوی دستی را امتحان کن.",
                                    color = Color.Gray, fontFamily = Vazir,
                                    modifier = Modifier.padding(top = 12.dp))
                            smartResults.forEach { sub ->
                                SubtitleResultRow(sub, sub.id == selectedPrimaryId,
                                    sub.id == selectedSecondaryId, downloadingKey, onPickSubtitle)
                            }
                        } else {
                            OutlinedTextField(
                                value = manualQuery, onValueChange = { manualQuery = it },
                                label = { Text("نام فیلم یا سریال", fontFamily = Vazir) },
                                placeholder = { Text("مثلاً Off Campus S01E01", fontFamily = Vazir) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = {
                                    onManualSearch(manualQuery, manualLanguages)
                                }),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = SubRed,
                                    unfocusedBorderColor = SubPanelBorder,
                                    focusedLabelColor = SubRed,
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    cursorColor = SubRed),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                listOf("fa" to "فارسی", "en" to "انگلیسی", "fa,en" to "هر دو")
                                    .forEach { (value, label) ->
                                        SubChoice(label, manualLanguages == value) {
                                            manualLanguages = value
                                        }
                                    }
                                Spacer(Modifier.weight(1f))
                                Button(
                                    onClick = { onManualSearch(manualQuery, manualLanguages) },
                                    enabled = !manualLoading && manualQuery.isNotBlank(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = SubRed, contentColor = Color.White),
                                    shape = RoundedCornerShape(11.dp),
                                ) {
                                    if (manualLoading) CircularProgressIndicator(
                                        color = Color.Black, modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp)
                                    else Icon(Icons.Filled.Search, null,
                                        modifier = Modifier.size(19.dp))
                                    Spacer(Modifier.width(7.dp))
                                    Text("جست‌وجو", fontFamily = Vazir,
                                        fontWeight = FontWeight.Bold)
                                }
                            }
                            if (manualError.isNotBlank())
                                Text(manualError, color = Color(0xFFFF8A7A), fontFamily = Vazir,
                                    modifier = Modifier.padding(top = 10.dp))
                            if (!manualLoading && manualResults.isEmpty() && manualError.isBlank())
                                Text("عبارت را بنویس و جست‌وجو کن؛ نتیجه موردنظرت را به‌عنوان زیرنویس اصلی یا دوم انتخاب کن.",
                                    color = Color.Gray, fontFamily = Vazir,
                                    modifier = Modifier.padding(top = 12.dp))
                            manualResults.forEach { sub ->
                                SubtitleResultRow(sub, sub.id == selectedPrimaryId,
                                    sub.id == selectedSecondaryId, downloadingKey, onPickSubtitle)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}
