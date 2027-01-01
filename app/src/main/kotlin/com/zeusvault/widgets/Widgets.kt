package com.zeusvault.widgets

import androidx.core.graphics.createBitmap
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.zeusvault.MainActivity
import com.zeusvault.ZeusApp
import com.zeusvault.core.brand.Brands
import com.zeusvault.core.schema.Fmt
import com.zeusvault.core.session.AmbientData
import com.zeusvault.core.session.AmbientDue
import com.zeusvault.core.session.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate
import java.time.temporal.ChronoUnit

object Widgets {
    @Volatile private var pending = false

    /**
     * Widgets can't be seen while Zeus Vault is on screen, and a widget composition running beside the
     * app's own UI can disturb it, so updates wait until the app goes to the background.
     */
    fun updateAll(context: Context) {
        if (ZeusApp.isForeground) { pending = true; return }
        updateNow(context)
    }

    fun flushPending(context: Context) {
        if (pending) { pending = false; updateNow(context) }
    }

    private fun updateNow(context: Context) {
        CoroutineScope(Dispatchers.Default).launch {
            runCatching { DuesWidget().updateAll(context) }
            runCatching { SpendWidget().updateAll(context) }
        }
    }

    internal data class PaletteColors(
        val bg: androidx.glance.unit.ColorProvider,
        val text: androidx.glance.unit.ColorProvider,
        val muted: androidx.glance.unit.ColorProvider,
        val peach: androidx.glance.unit.ColorProvider,
        val violet: androidx.glance.unit.ColorProvider,
    )

    internal fun colorsFor(id: String): PaletteColors {
        val p = com.zeusvault.ui.theme.Palettes.byId(id)
        return PaletteColors(
            bg = ColorProvider(day = p.light.surface, night = p.dark.surface),
            text = ColorProvider(day = p.light.text, night = p.dark.text),
            muted = ColorProvider(day = p.light.muted, night = p.dark.muted),
            peach = ColorProvider(day = p.light.peachInk, night = p.dark.peachInk),
            violet = ColorProvider(day = p.light.violet5, night = p.dark.violet5),
        )
    }

    @Volatile internal var bg = ColorProvider(day = Color(0xFFFBFAFF), night = Color(0xFF221E3F))
    @Volatile internal var text = ColorProvider(day = Color(0xFF2B2550), night = Color(0xFFF2EFFF))
    @Volatile internal var muted = ColorProvider(day = Color(0xFF6A638F), night = Color(0xFFA9A1D4))
    @Volatile internal var peach = ColorProvider(day = Color(0xFFB9481E), night = Color(0xFFFF9F7A))
    @Volatile internal var violet = ColorProvider(day = Color(0xFF6F5CE8), night = Color(0xFFA797FF))

    /** Widgets follow the colour theme chosen in Appearance. */
    internal fun applyPalette(id: String) {
        val c = colorsFor(id)
        bg = c.bg; text = c.text; muted = c.muted; peach = c.peach; violet = c.violet
    }

    /** Tapping a widget opens Zeus Vault behind the lock, then goes straight to the screen. */
    internal fun open(context: Context, route: String) = actionStartActivity(
        com.zeusvault.core.session.RouteGate.sign(context, Intent(context, MainActivity::class.java), route).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    internal fun amount(paise: Long?, show: Boolean) = when {
        paise == null -> ""
        !show -> "₹ ••••"
        else -> Fmt.money(BigDecimal.valueOf(paise, 2)).substringBefore('.')
    }

    internal fun hiddenWhileLocked(context: Context, s: Settings): Boolean {
        val km = context.getSystemService(KeyguardManager::class.java)
        return !s.widgetsWhenLocked && km?.isKeyguardLocked == true
    }

    internal suspend fun data(context: Context): Pair<AmbientData, Settings> {
        val app = (context.applicationContext as ZeusApp).container
        val settings = app.settings.current()
        applyPalette(settings.appearance.palette)
        return app.ambient.read() to settings
    }
}

@Composable
private fun BrandChip(key: String?, title: String) {
    val b = Brands.match(key) ?: Brands.byKey(key)
    val m = Brands.monogram(key ?: title)
    val bgColor = Color(b?.bg ?: m.bg)
    val fg = Color(b?.fg ?: m.fg)
    Box(
        modifier = GlanceModifier.size(30.dp).cornerRadius(11.dp).background(bgColor),
        contentAlignment = Alignment.Center,
    ) {
        Text(b?.short ?: m.text, style = TextStyle(color = ColorProvider(fg, fg), fontSize = if ((b?.short ?: m.text).length > 3) 8.sp else 10.sp, fontWeight = FontWeight.Bold))
    }
}

@Composable
private fun Locked(context: Context) {
    Box(GlanceModifier.fillMaxSize().background(Widgets.bg).cornerRadius(26.dp).padding(14.dp).clickable(Widgets.open(context, "home")), contentAlignment = Alignment.Center) {
        Text("Unlock your phone to see Zeus Vault", style = TextStyle(color = Widgets.muted, fontSize = 13.sp, fontWeight = FontWeight.Bold))
    }
}

private fun daysText(d: AmbientDue): String {
    val dueDate = runCatching { LocalDate.parse(d.date) }.getOrNull() ?: return d.date
    val days = ChronoUnit.DAYS.between(LocalDate.now(), dueDate)
    return when {
        days < 0 -> "${-days} days late"
        days == 0L -> "Today"
        days == 1L -> "Tomorrow"
        else -> "In $days days"
    }
}

class DuesWidget : GlanceAppWidget() {
    companion object {
        private val SMALL = DpSize(110.dp, 110.dp)
        private val WIDE = DpSize(250.dp, 110.dp)
    }

    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (data, settings) = Widgets.data(context)
        provideContent { DuesUi.Content(context, data, settings) }
    }
}

/** The dues widget's layout, separate so it can be rendered in tests. */
object DuesUi {
    @Composable
    fun Content(context: Context, data: AmbientData, settings: Settings) {
        run {
            if (Widgets.hiddenWhileLocked(context, settings)) { Locked(context); return@run }
            val open = data.dues.filter { it.status == "OPEN" || it.status == "OVERDUE" }.sortedWith(compareBy({ it.status != "OVERDUE" }, { it.date }))
            val wide = LocalSize.current.width >= 200.dp
            Column(
                GlanceModifier.fillMaxSize().background(Widgets.bg).cornerRadius(26.dp).padding(14.dp).clickable(Widgets.open(context, "reminders")),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(ImageProvider(com.zeusvault.R.drawable.zv_mark), contentDescription = null, modifier = GlanceModifier.size(18.dp))
                    Spacer(GlanceModifier.width(6.dp))
                    Text(if (wide) "Upcoming dues" else "Next due", style = TextStyle(color = Widgets.peach, fontSize = 12.sp, fontWeight = FontWeight.Bold))
                }
                Spacer(GlanceModifier.height(8.dp))
                if (open.isEmpty()) {
                    Text("All dues paid", style = TextStyle(color = Widgets.text, fontSize = 15.sp, fontWeight = FontWeight.Bold))
                } else if (!wide) {
                    val d = open.first()
                    BrandChip(d.brandKey, d.title)
                    Spacer(GlanceModifier.height(6.dp))
                    Text(d.title, maxLines = 1, style = TextStyle(color = Widgets.text, fontSize = 14.sp, fontWeight = FontWeight.Bold))
                    Text(daysText(d), style = TextStyle(color = if (d.status == "OVERDUE") Widgets.peach else Widgets.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold))
                    Text(Widgets.amount(d.amountPaise, settings.widgetsShowAmounts), style = TextStyle(color = Widgets.text, fontSize = 16.sp, fontWeight = FontWeight.Bold))
                } else {
                    open.take(3).forEach { d ->
                        Row(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            BrandChip(d.brandKey, d.title)
                            Spacer(GlanceModifier.width(8.dp))
                            Column(GlanceModifier.defaultWeight()) {
                                Text(d.title, maxLines = 1, style = TextStyle(color = Widgets.text, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                                Text(daysText(d), style = TextStyle(color = if (d.status == "OVERDUE") Widgets.peach else Widgets.muted, fontSize = 11.sp, fontWeight = FontWeight.Bold))
                            }
                            Text(Widgets.amount(d.amountPaise, settings.widgetsShowAmounts), style = TextStyle(color = Widgets.text, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                        }
                    }
                    Text("${Widgets.amount(data.dueThisMonthPaise, settings.widgetsShowAmounts)} this month", style = TextStyle(color = Widgets.muted, fontSize = 11.sp, fontWeight = FontWeight.Bold))
                }
            }
        }
    }
}

class SpendWidget : GlanceAppWidget() {
    companion object {
        private val WIDE = DpSize(250.dp, 110.dp)
        private val TALL = DpSize(250.dp, 180.dp)
        private val palette = intArrayOf(0xFF6F5CE8.toInt(), 0xFFFF8656.toInt(), 0xFFA595F8.toInt(), 0xFFFFB08C.toInt(), 0xFFABA5CF.toInt())
    }

    override val sizeMode = SizeMode.Responsive(setOf(WIDE, TALL))

    private fun ring(values: List<Long>, dark: Boolean): Bitmap {
        val size = 180
        val bmp = createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val stroke = 30f
        val rect = RectF(stroke, stroke, size - stroke, size - stroke)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.BUTT }
        p.color = if (dark) 0xFF2F2960.toInt() else 0xFFE9E3FF.toInt()
        c.drawArc(rect, 0f, 360f, false, p)
        val total = values.sum().toFloat()
        if (total > 0) {
            var start = -90f
            values.take(5).forEachIndexed { i, v ->
                val sweep = 360f * v / total
                p.color = palette[i % palette.size]
                c.drawArc(rect, start, (sweep - 2f).coerceAtLeast(1f), false, p)
                start += sweep
            }
        }
        return bmp
    }

    private fun bars(values: List<Long>): Bitmap {
        val w = 300; val h = 70
        val bmp = createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val bw = w / (values.size.coerceAtLeast(1) * 2f)
        values.forEachIndexed { i, v ->
            p.color = if (i == values.lastIndex) palette[0] else palette[2]
            val bh = ((h - 4) * v.coerceAtLeast(0).toFloat() / max).coerceIn(0f, h.toFloat())
            val x = i * 2 * bw + bw / 2
            c.drawRoundRect(RectF(x, h - bh, x + bw, h.toFloat()), 8f, 8f, p)
        }
        return bmp
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (data, settings) = Widgets.data(context)
        val dark = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val ringBmp = ring(data.sources.map { it.paise }, dark)
        val barBmp = bars(data.lastSixMonths)
        provideContent { SpendUi.Content(context, data, settings, ringBmp, barBmp) }
    }
}

/** The spending widget's layout, separate so it can be rendered in tests. */
object SpendUi {
    @Composable
    fun Content(context: Context, data: AmbientData, settings: Settings, ringBmp: Bitmap, barBmp: Bitmap) {
        run {
            if (Widgets.hiddenWhileLocked(context, settings)) { Locked(context); return@run }
            val tall = LocalSize.current.height >= 170.dp
            Column(GlanceModifier.fillMaxSize().background(Widgets.bg).cornerRadius(26.dp).padding(14.dp).clickable(Widgets.open(context, "expenses"))) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(ImageProvider(com.zeusvault.R.drawable.zv_mark), contentDescription = null, modifier = GlanceModifier.size(18.dp))
                    Spacer(GlanceModifier.width(6.dp))
                    Text("Spent this month", style = TextStyle(color = Widgets.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold))
                }
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(GlanceModifier.defaultWeight()) {
                        Text(Widgets.amount(data.spentPaise, settings.widgetsShowAmounts), style = TextStyle(color = Widgets.text, fontSize = 20.sp, fontWeight = FontWeight.Bold))
                        data.sources.take(if (tall) 5 else 3).forEach { s ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(s.label, maxLines = 1, modifier = GlanceModifier.defaultWeight(), style = TextStyle(color = Widgets.muted, fontSize = 11.sp, fontWeight = FontWeight.Bold))
                                Text(Widgets.amount(s.paise, settings.widgetsShowAmounts), style = TextStyle(color = Widgets.text, fontSize = 11.sp, fontWeight = FontWeight.Bold))
                            }
                        }
                    }
                    Spacer(GlanceModifier.width(8.dp))
                    Image(ImageProvider(ringBmp), contentDescription = "Spending by payment source", modifier = GlanceModifier.size(72.dp))
                }
                if (tall && data.lastSixMonths.isNotEmpty()) {
                    Spacer(GlanceModifier.height(6.dp))
                    Image(ImageProvider(barBmp), contentDescription = "Last six months", modifier = GlanceModifier.fillMaxWidth().height(44.dp))
                }
            }
        }
    }
}

class DuesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DuesWidget()
}

class SpendWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SpendWidget()
}
