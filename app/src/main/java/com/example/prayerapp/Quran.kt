package com.example.prayerapp

import android.content.Context
import android.graphics.Typeface
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class Ayah(val number: Int, val text: String, val tafsir: String)

object Quran {

    val names = listOf(
        "الفاتحة", "البقرة", "آل عمران", "النساء", "المائدة", "الأنعام", "الأعراف", "الأنفال",
        "التوبة", "يونس", "هود", "يوسف", "الرعد", "إبراهيم", "الحجر", "النحل", "الإسراء",
        "الكهف", "مريم", "طه", "الأنبياء", "الحج", "المؤمنون", "النور", "الفرقان", "الشعراء",
        "النمل", "القصص", "العنكبوت", "الروم", "لقمان", "السجدة", "الأحزاب", "سبأ", "فاطر",
        "يس", "الصافات", "ص", "الزمر", "غافر", "فصلت", "الشورى", "الزخرف", "الدخان",
        "الجاثية", "الأحقاف", "محمد", "الفتح", "الحجرات", "ق", "الذاريات", "الطور", "النجم",
        "القمر", "الرحمن", "الواقعة", "الحديد", "المجادلة", "الحشر", "الممتحنة", "الصف",
        "الجمعة", "المنافقون", "التغابن", "الطلاق", "التحريم", "الملك", "القلم", "الحاقة",
        "المعارج", "نوح", "الجن", "المزمل", "المدثر", "القيامة", "الإنسان", "المرسلات",
        "النبأ", "النازعات", "عبس", "التكوير", "الانفطار", "المطففين", "الانشقاق", "البروج",
        "الطارق", "الأعلى", "الغاشية", "الفجر", "البلد", "الشمس", "الليل", "الضحى", "الشرح",
        "التين", "العلق", "القدر", "البينة", "الزلزلة", "العاديات", "القارعة", "التكاثر",
        "العصر", "الهمزة", "الفيل", "قريش", "الماعون", "الكوثر", "الكافرون", "النصر",
        "المسد", "الإخلاص", "الفلق", "الناس"
    )

    private val fontUrls = listOf(
        "https://raw.githubusercontent.com/google/fonts/main/ofl/amiriquran/AmiriQuran-Regular.ttf",
        "https://cdn.jsdelivr.net/gh/google/fonts@main/ofl/amiriquran/AmiriQuran-Regular.ttf"
    )
    private var cachedFont: Typeface? = null

    fun loadFont(ctx: Context): Typeface? {
        val cached = cachedFont
        if (cached != null) return cached
        val f = File(ctx.filesDir, "AmiriQuran-Regular.ttf")
        if (!f.exists() || f.length() < 50000) {
            for (u in fontUrls) {
                try {
                    val c = URL(u).openConnection() as HttpURLConnection
                    c.connectTimeout = 15000
                    c.readTimeout = 30000
                    try {
                        if (c.responseCode == 200) {
                            val bytes = c.inputStream.use { it.readBytes() }
                            if (bytes.size > 50000) {
                                f.writeBytes(bytes)
                            }
                        }
                    } finally {
                        c.disconnect()
                    }
                } catch (e: Exception) {
                }
                if (f.exists() && f.length() > 50000) break
            }
        }
        if (!f.exists()) return null
        return try {
            val t = Typeface.createFromFile(f)
            cachedFont = t
            t
        } catch (e: Exception) {
            f.delete()
            null
        }
    }

    private val marks = Regex("[\\u0610-\\u061A\\u064B-\\u065F\\u0670\\u06D6-\\u06ED]")

    private fun clean(text: String, surah: Int, n: Int): String {
        if (n != 1 || surah == 1 || surah == 9) return text
        val parts = text.trim().split(" ")
        if (parts.size > 4 && parts[0].replace(marks, "") == "بسم") {
            return parts.drop(4).joinToString(" ")
        }
        return text
    }

    private fun download(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        try {
            if (c.responseCode != 200) throw Exception("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun parse(raw: String, surah: Int): List<Ayah> {
        val data = JSONObject(raw).getJSONArray("data")
        var text: org.json.JSONArray? = null
        var tafsir: org.json.JSONArray? = null
        for (i in 0 until data.length()) {
            val o = data.getJSONObject(i)
            val id = o.getJSONObject("edition").getString("identifier")
            if (id == "quran-uthmani") text = o.getJSONArray("ayahs")
            if (id == "ar.muyassar") tafsir = o.getJSONArray("ayahs")
        }
        if (text == null) throw Exception("بيانات ناقصة")
        val out = ArrayList<Ayah>()
        for (i in 0 until text.length()) {
            val a = text.getJSONObject(i)
            val num = a.getInt("numberInSurah")
            val t = tafsir?.getJSONObject(i)?.getString("text") ?: ""
            out.add(Ayah(num, clean(a.getString("text"), surah, num), t))
        }
        return out
    }

    fun load(ctx: Context, surah: Int): List<Ayah> {
        val f = File(ctx.filesDir, "surah_$surah.json")
        if (f.exists()) {
            try {
                return parse(f.readText(), surah)
            } catch (e: Exception) {
                f.delete()
            }
        }
        val raw = download(
            "https://api.alquran.cloud/v1/surah/$surah/editions/quran-uthmani,ar.muyassar"
        )
        val ayahs = parse(raw, surah)
        f.writeText(raw)
        return ayahs
    }
}
