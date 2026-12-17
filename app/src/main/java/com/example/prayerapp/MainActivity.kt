package com.example.prayerapp

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.widget.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var nextTitle: TextView
    private lateinit var countdown: TextView
    private lateinit var locText: TextView
    private lateinit var list: LinearLayout
    private lateinit var content: FrameLayout
    private lateinit var prayerScreen: View
    private lateinit var tabPrayer: Button
    private lateinit var tabQuran: Button
    private var quranListScreen: View? = null
    private var currentScreen = "prayer"
    private var quranSize = 24f
    private var body: TextView? = null
    private val handler = Handler(Looper.getMainLooper())
    private val fmt = SimpleDateFormat("hh:mm a", Locale("ar"))
    private var nextItem: PrayerItem? = null

    private val tick = object : Runnable {
        override fun run() {
            updateCountdown()
            handler.postDelayed(this, 1000)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun bg(color: String) = GradientDrawable().apply {
        setColor(Color.parseColor(color)); cornerRadius = dp(16).toFloat()
    }

    private fun lp(top: Int = 10) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(top) }

    private fun btn(text: String, color: String, onClick: () -> Unit) = Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 15f
        setTextColor(Color.WHITE)
        background = bg(color)
        setOnClickListener { onClick() }
    }

    private fun tabLp() = LinearLayout.LayoutParams(
        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
    ).apply { marginStart = dp(4); marginEnd = dp(4) }

    private fun headLp() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { marginEnd = dp(6) }

    private fun ar(n: Int) = n.toString().map { ('٠'.code + (it - '0')).toChar() }.joinToString("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prayer.ensureChannel(this)
        quranSize = getSharedPreferences("ui", MODE_PRIVATE).getFloat("qsize", 24f)

        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B1F2A"))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        content = FrameLayout(this)
        outer.addView(content, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#07141B"))
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        tabPrayer = btn("🕌 الصلاة", "#374151") { showPrayer() }
        tabQuran = btn("📖 المصحف", "#374151") { showQuranList() }
        tabs.addView(tabPrayer, tabLp())
        tabs.addView(tabQuran, tabLp())
        outer.addView(tabs)
        setContentView(outer)

        prayerScreen = buildPrayerScreen()
        showPrayer()
        requestPerms()
        Prayer.scheduleNext(this)
        updateLocation()
    }

    override fun onResume() {
        super.onResume()
        handler.post(tick)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tick)
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        when (currentScreen) {
            "surah" -> showQuranList()
            "list" -> showPrayer()
            else -> super.onBackPressed()
        }
    }

    // ---------- screens ----------

    private fun setScreen(v: View) {
        content.removeAllViews()
        content.addView(v, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }

    private fun highlight(prayer: Boolean) {
        tabPrayer.background = bg(if (prayer) "#166534" else "#374151")
        tabQuran.background = bg(if (prayer) "#374151" else "#166534")
    }

    private fun showPrayer() {
        currentScreen = "prayer"
        highlight(true)
        setScreen(prayerScreen)
        render()
    }

    private fun showQuranList() {
        currentScreen = "list"
        highlight(false)
        var v = quranListScreen
        if (v == null) {
            v = buildQuranList()
            quranListScreen = v
        }
        setScreen(v)
    }

    private fun messageScreen(msg: String): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0B1F2A"))
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        box.addView(TextView(this).apply {
            text = msg
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        })
        box.addView(btn("→ رجوع للفهرس", "#374151") { showQuranList() }, lp(20))
        return box
    }

    // ---------- prayer ----------

    private fun buildPrayerScreen(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B1F2A"))
            setPadding(dp(18), dp(36), dp(18), dp(24))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        root.addView(TextView(this).apply {
            text = "🕌 مواعيد الصلاة"
            textSize = 24f
            setTextColor(Color.WHITE)
            gravity = Gravity.START
        })

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = bg("#14532D")
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        nextTitle = TextView(this).apply {
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        countdown = TextView(this).apply {
            textSize = 40f
            setTextColor(Color.parseColor("#FDE68A"))
            gravity = Gravity.CENTER
        }
        card.addView(nextTitle)
        card.addView(countdown)
        root.addView(card, lp(18))

        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(list, lp(14))

        locText = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#9CA3AF"))
            gravity = Gravity.START
        }
        root.addView(locText, lp(14))

        root.addView(btn("📍 تحديث موقعي", "#2563EB") { requestPerms(); updateLocation() }, lp(10))
        root.addView(btn("🔔 جرّب التنبيه", "#374151") {
            Prayer.notify(this, "تجربة التنبيه ✅")
        }, lp(10))

        return ScrollView(this).apply { addView(root) }
    }

    private fun requestPerms() {
        val need = mutableListOf<String>()
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
            != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.POST_NOTIFICATIONS)
        if (need.isNotEmpty()) requestPermissions(need.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        updateLocation()
    }

    private fun updateLocation() {
        Prayer.refreshLocation(this) {
            render()
            Prayer.scheduleNext(this)
        }
    }

    private fun render() {
        val n = Prayer.next(this)
        nextItem = n
        nextTitle.text = "الصلاة القادمة: ${n.name}"
        locText.text = (if (Prayer.hasLocation(this)) "الموقع: حسب موقعك الحالي"
        else "الموقع: القاهرة (افتراضي)، اضغط تحديث موقعي") +
                "\nطريقة الحساب: الهيئة المصرية العامة للمساحة"
        list.removeAllViews()
        Prayer.timesFor(this, Calendar.getInstance()).forEach { p ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(14), dp(16), dp(14))
                background = bg(if (p.name == n.name) "#166534" else "#12303D")
            }
            row.addView(TextView(this).apply {
                text = p.name
                textSize = 20f
                setTextColor(Color.WHITE)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(TextView(this).apply {
                text = fmt.format(p.time)
                textSize = 20f
                setTextColor(Color.parseColor("#FDE68A"))
            })
            list.addView(row, lp(8))
        }
    }

    private fun updateCountdown() {
        val cur = nextItem
        if (cur == null || cur.time.time <= System.currentTimeMillis()) render()
        val n = nextItem ?: return
        val sec = ((n.time.time - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
        countdown.text = String.format(
            Locale.US, "%02d:%02d:%02d", sec / 3600, (sec % 3600) / 60, sec % 60
        )
    }

    // ---------- quran ----------

    private fun buildQuranList(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B1F2A"))
            setPadding(dp(16), dp(36), dp(16), dp(16))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        col.addView(TextView(this).apply {
            text = "📖 المصحف الشريف"
            textSize = 24f
            setTextColor(Color.WHITE)
            gravity = Gravity.START
        })
        col.addView(TextView(this).apply {
            text = "اختار السورة. أول مرة بتتحمّل من الإنترنت، وبعدها بتفتح من غير نت."
            textSize = 13f
            setTextColor(Color.parseColor("#9CA3AF"))
            gravity = Gravity.START
        }, lp(6))
        for (i in 1..114) {
            val row = TextView(this).apply {
                text = "${ar(i)}.  سورة ${Quran.names[i - 1]}"
                textSize = 20f
                setTextColor(Color.WHITE)
                background = bg("#12303D")
                setPadding(dp(16), dp(14), dp(16), dp(14))
                gravity = Gravity.START
                setOnClickListener { openSurah(i) }
            }
            col.addView(row, lp(8))
        }
        return ScrollView(this).apply { addView(col) }
    }

    private fun openSurah(n: Int) {
        currentScreen = "surah"
        setScreen(messageScreen("جاري تحميل سورة ${Quran.names[n - 1]}..."))
        Thread {
            try {
                val font = Quran.loadFont(this)
                val ayahs = Quran.load(this, n)
                runOnUiThread {
                    if (currentScreen == "surah") setScreen(buildSurahScreen(n, ayahs, font))
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (currentScreen == "surah") {
                        setScreen(messageScreen(
                            "تعذر التحميل: ${e.message}\nتأكد من الإنترنت وحاول تاني"))
                    }
                }
            }
        }.start()
    }

    private fun changeSize(d: Float) {
        quranSize = (quranSize + d).coerceIn(18f, 48f)
        getSharedPreferences("ui", MODE_PRIVATE).edit().putFloat("qsize", quranSize).apply()
        body?.textSize = quranSize
    }

    private fun showTafsir(n: Int, a: Ayah) {
        val tv = TextView(this).apply {
            text = if (a.tafsir.isBlank()) "لا يوجد تفسير لهذه الآية" else a.tafsir
            textSize = 18f
            setTextColor(Color.WHITE)
            setLineSpacing(0f, 1.4f)
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        val sv = ScrollView(this).apply { addView(tv) }
        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("سورة ${Quran.names[n - 1]} - آية ${ar(a.number)} (التفسير الميسر)")
            .setView(sv)
            .setPositiveButton("إغلاق", null)
            .show()
    }

    private fun buildSurahScreen(n: Int, ayahs: List<Ayah>, font: Typeface?): View {
        val pageColor = Color.parseColor("#FFF8E7")
        val ink = Color.parseColor("#1F2937")
        val gold = Color.parseColor("#B8860B")
        val green = Color.parseColor("#166534")

        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B1F2A"))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(36), dp(14), dp(6))
        }
        bar.addView(btn("→", "#374151") { showQuranList() }, headLp())
        bar.addView(TextView(this).apply {
            text = "اضغط على أي آية لعرض تفسيرها"
            textSize = 13f
            setTextColor(Color.parseColor("#9CA3AF"))
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(btn("A-", "#374151") { changeSize(-2f) }, headLp())
        bar.addView(btn("A+", "#374151") { changeSize(2f) }, headLp())
        screen.addView(bar)

        val frame = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(pageColor)
                cornerRadius = dp(10).toFloat()
                setStroke(dp(3), gold)
            }
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                cornerRadius = dp(6).toFloat()
                setStroke(dp(1), green)
            }
            setPadding(dp(12), dp(12), dp(12), dp(18))
        }

        inner.addView(TextView(this).apply {
            text = "سورة ${Quran.names[n - 1]}"
            textSize = 26f
            setTextColor(green)
            typeface = font
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FDF1C7"))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(2), gold)
            }
            setPadding(dp(8), dp(10), dp(8), dp(10))
        }, lp(0))

        if (n != 1 && n != 9) {
            inner.addView(TextView(this).apply {
                text = "بِسْمِ ٱللَّهِ ٱلرَّحْمَٰنِ ٱلرَّحِيمِ"
                textSize = 26f
                setTextColor(ink)
                typeface = font
                gravity = Gravity.CENTER
            }, lp(14))
        }

        val sb = SpannableStringBuilder()
        ayahs.forEach { a ->
            val start = sb.length
            sb.append(a.text)
            sb.setSpan(object : ClickableSpan() {
                override fun onClick(widget: View) {
                    showTafsir(n, a)
                }

                override fun updateDrawState(ds: TextPaint) {
                    ds.isUnderlineText = false
                    ds.color = ink
                }
            }, start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val ms = sb.length
            sb.append(" \uFD3F${ar(a.number)}\uFD3E ")
            sb.setSpan(ForegroundColorSpan(gold), ms, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

        val tv = TextView(this).apply {
            text = sb
            textSize = quranSize
            setTextColor(ink)
            typeface = font
            setLineSpacing(0f, 1.7f)
            gravity = Gravity.START
            movementMethod = LinkMovementMethod.getInstance()
            highlightColor = Color.TRANSPARENT
            justificationMode = Layout.JUSTIFICATION_MODE_INTER_WORD
        }
        body = tv
        inner.addView(tv, lp(14))

        frame.addView(inner)
        val sc = ScrollView(this).apply {
            setPadding(dp(10), dp(4), dp(10), dp(14))
            clipToPadding = false
            addView(frame)
        }
        screen.addView(sc, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        return screen
    }
}
