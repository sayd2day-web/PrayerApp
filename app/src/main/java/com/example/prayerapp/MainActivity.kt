package com.example.prayerapp

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prayer.ensureChannel(this)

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

        setContentView(ScrollView(this).apply { addView(root) })

        requestPerms()
        render()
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
}
