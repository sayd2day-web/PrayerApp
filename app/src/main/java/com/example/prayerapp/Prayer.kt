package com.example.prayerapp

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import com.batoulapps.adhan.CalculationMethod
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.Madhab
import com.batoulapps.adhan.PrayerTimes
import com.batoulapps.adhan.data.DateComponents
import java.util.Calendar
import java.util.Date

data class PrayerItem(val name: String, val time: Date)

object Prayer {
    const val CHANNEL = "prayer_times"
    private const val PREFS = "prayer_prefs"

    fun hasLocation(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("has", false)

    private fun coords(ctx: Context): Coordinates {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return Coordinates(
            p.getFloat("lat", 30.0444f).toDouble(),
            p.getFloat("lng", 31.2357f).toDouble()
        )
    }

    private fun saveLoc(ctx: Context, l: Location) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat("lat", l.latitude.toFloat())
            .putFloat("lng", l.longitude.toFloat())
            .putBoolean("has", true)
            .apply()
    }

    @Suppress("DEPRECATION")
    fun refreshLocation(ctx: Context, onDone: () -> Unit) {
        if (ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
            != PackageManager.PERMISSION_GRANTED) return
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        var best: Location? = null
        for (p in lm.getProviders(true)) {
            val l = try { lm.getLastKnownLocation(p) } catch (e: Exception) { null }
            val b = best
            if (l != null && (b == null || l.time > b.time)) best = l
        }
        val found = best
        if (found != null) {
            saveLoc(ctx, found)
            onDone()
            return
        }
        try {
            lm.requestSingleUpdate(
                LocationManager.NETWORK_PROVIDER,
                object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        saveLoc(ctx, location)
                        onDone()
                    }
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                    @Deprecated("old api")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                },
                Looper.getMainLooper()
            )
        } catch (e: Exception) {
        }
    }

    fun timesFor(ctx: Context, cal: Calendar): List<PrayerItem> {
        val params = CalculationMethod.EGYPTIAN.parameters
        params.madhab = Madhab.SHAFI
        val dc = DateComponents(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
        val t = PrayerTimes(coords(ctx), dc, params)
        return listOf(
            PrayerItem("الفجر", t.fajr),
            PrayerItem("الشروق", t.sunrise),
            PrayerItem("الظهر", t.dhuhr),
            PrayerItem("العصر", t.asr),
            PrayerItem("المغرب", t.maghrib),
            PrayerItem("العشاء", t.isha)
        )
    }

    fun next(ctx: Context): PrayerItem {
        val now = Date()
        val cal = Calendar.getInstance()
        for (i in 0..1) {
            val list = timesFor(ctx, cal).filter { it.name != "الشروق" }
            val n = list.firstOrNull { it.time.after(now) }
            if (n != null) return n
            cal.add(Calendar.DAY_OF_MONTH, 1)
        }
        return timesFor(ctx, cal)[0]
    }

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "مواعيد الصلاة", NotificationManager.IMPORTANCE_HIGH)
        )
    }

    fun notify(ctx: Context, title: String) {
        ensureChannel(ctx)
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(title.hashCode(), n)
    }

    fun scheduleNext(ctx: Context) {
        val n = next(ctx)
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val i = Intent(ctx, AlarmReceiver::class.java).putExtra("name", n.name)
        val pi = PendingIntent.getBroadcast(
            ctx, 1001, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            if (am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, n.time.time, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, n.time.time, pi)
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, n.time.time, pi)
        }
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val name = intent.getStringExtra("name") ?: "الصلاة"
        Prayer.notify(ctx, "حان الآن موعد صلاة $name")
        Prayer.scheduleNext(ctx)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Prayer.ensureChannel(ctx)
        Prayer.scheduleNext(ctx)
    }
}
