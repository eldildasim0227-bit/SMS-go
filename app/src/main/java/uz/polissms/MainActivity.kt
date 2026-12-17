package uz.polissms

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.telephony.SmsManager
import android.text.InputType
import android.util.Xml
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import org.xmlpull.v1.XmlPullParser
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.*
import java.util.zip.ZipInputStream

// status: 0 navbatda, 1 yuborildi, 2 xato, 3 noto'g'ri qator
class Row(val name: String, val phone: String, val text: String, var status: Int)

class MainActivity : Activity() {
    private val GREEN = 0xFF0B7A5B.toInt()
    private val BG = 0xFFF2F5F4.toInt()
    private val TEXT = 0xFF1A1D21.toInt()
    private val MUTED = 0xFF6B7280.toInt()
    private val LINE = 0xFFE2E5EA.toInt()
    private val RED = 0xFFD64545.toInt()
    private val ORANGE = 0xFFE08A00.toInt()
    private val BLUE = 0xFF2563EB.toInt()
    private val GRAY = 0xFF8A94A0.toInt()
    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private var rows = listOf<Row>()
    @Volatile private var running = false
    private lateinit var fileTv: TextView
    private lateinit var logv: TextView
    private lateinit var progTv: TextView
    private lateinit var bar: ProgressBar
    private lateinit var delay: EditText
    private lateinit var btnSend: Button
    private lateinit var listBox: LinearLayout
    private val statTvs = ArrayList<TextView>()
    private val statusTvs = ArrayList<TextView>()
    private val ACTION = "uz.polissms.SENT"
    private val prefs by lazy { getSharedPreferences("p", MODE_PRIVATE) }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val idx = i.getIntExtra("i", -1)
            if (idx in rows.indices) {
                rows[idx].status = if (resultCode == Activity.RESULT_OK) 1 else 2
                runOnUiThread { refresh() }
            }
        }
    }

    // ---- dizayn yordamchilari ----
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun bg(color: Int, r: Int = 14, stroke: Int = 0): GradientDrawable = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(r).toFloat()
        if (stroke != 0) setStroke(dp(1), stroke)
    }

    private fun tint(c: Int): Int = (c and 0x00FFFFFF) or 0x1F000000

    private fun label(t: String, sz: Float, color: Int, bold: Boolean = false): TextView = TextView(this).apply {
        text = t; textSize = sz; setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = bg(Color.WHITE, 16)
        elevation = dp(2).toFloat()
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(0, 0, 0, dp(12)) }
    }

    private fun btn(t: String, color: Int, filled: Boolean, click: () -> Unit): Button = Button(this).apply {
        text = t; isAllCaps = false; textSize = 16f; typeface = Typeface.DEFAULT_BOLD
        setTextColor(if (filled) Color.WHITE else color)
        background = if (filled) bg(color, 12) else bg(Color.WHITE, 12, color)
        stateListAnimator = null
        setOnClickListener { click() }
        layoutParams = LinearLayout.LayoutParams(MATCH, dp(52)).apply { setMargins(0, dp(6), 0, dp(6)) }
    }

    private fun tile(title: String, color: Int): LinearLayout {
        val v = label("0", 24f, color, true).apply { gravity = Gravity.CENTER }
        statTvs.add(v)
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = bg(tint(color), 12)
            setPadding(dp(6), dp(12), dp(6), dp(12))
            addView(v)
            addView(label(title, 12f, MUTED).apply { gravity = Gravity.CENTER })
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }
        }
    }

    private fun tileRow(vararg t: LinearLayout): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        for (x in t) addView(x)
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = GREEN

        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(GREEN)
            setPadding(dp(20), dp(12), dp(20), dp(18))
            addView(label("SMS goooooooo", 26f, Color.WHITE, true))
            addView(label("Aksiya muddati tugayotgan polislar haqida ommaviy xabar", 13f, 0xCCFFFFFF.toInt()))
        }
        page.addView(header)

        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(14), dp(14), dp(24)) }

        // 1. Fayl
        val c1 = card()
        c1.addView(label("1. Mijozlar ro'yxati", 15f, TEXT, true))
        c1.addView(btn("Excel (.xlsx) faylni tanlash", GREEN, true) {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 1)
        })
        fileTv = label("Fayl tanlanmagan", 13f, MUTED)
        c1.addView(fileTv)
        body.addView(c1)

        // 2. Pauza
        val c2 = card()
        c2.addView(label("2. Har bir SMS orasidagi pauza (soniya)", 15f, TEXT, true))
        delay = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER; setText("3"); textSize = 16f
            background = bg(BG, 10, LINE)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(0, dp(8), 0, 0) }
        }
        c2.addView(delay)
        body.addView(c2)

        // 3. Yuborish
        val c3 = card()
        c3.addView(label("3. Yuborish", 15f, TEXT, true))
        btnSend = btn("Hammasiga yuborish", GREEN, true) {
            if (rows.none { it.status == 0 || it.status == 2 }) { toast("Yuboriladigan qator yo'q") }
            else if (checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED)
                requestPermissions(arrayOf(Manifest.permission.SEND_SMS), 2)
            else confirmStart()
        }
        c3.addView(btnSend)
        c3.addView(btn("To'xtatish", RED, false) { running = false })
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressTintList = ColorStateList.valueOf(GREEN)
            layoutParams = LinearLayout.LayoutParams(MATCH, dp(10)).apply { setMargins(0, dp(10), 0, dp(4)) }
        }
        c3.addView(bar)
        progTv = label("0 / 0", 13f, MUTED)
        c3.addView(progTv)
        body.addView(c3)

        // Statistika
        val c4 = card()
        c4.addView(label("Statistika", 15f, TEXT, true))
        c4.addView(tileRow(tile("Jami", BLUE), tile("Yuborildi", GREEN), tile("Xato", RED)))
        c4.addView(tileRow(tile("Navbatda", GRAY), tile("Noto'g'ri", ORANGE), tile("Muvaffaqiyat", GREEN)))
        body.addView(c4)

        // Mijozlar
        val c5 = card()
        c5.addView(label("Mijozlar", 15f, TEXT, true))
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        c5.addView(listBox)
        body.addView(c5)

        // Tarix
        val c6 = card()
        c6.addView(label("Tarix", 15f, TEXT, true))
        logv = label("", 13f, MUTED).apply { setLineSpacing(0f, 1.25f); setPadding(0, dp(6), 0, 0) }
        c6.addView(logv)
        body.addView(c6)

        page.addView(ScrollView(this).apply {
            addView(body)
            layoutParams = LinearLayout.LayoutParams(MATCH, 0, 1f)
        })
        setContentView(page)

        val f = IntentFilter(ACTION)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, f, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(receiver, f)
        buildList(); showLog(); refresh()
    }

    override fun onDestroy() { super.onDestroy(); unregisterReceiver(receiver) }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, g: IntArray) {
        if (rc == 2 && g.isNotEmpty() && g[0] == PackageManager.PERMISSION_GRANTED) confirmStart()
        else toast("SMS yuborish ruxsati berilmadi")
    }

    private fun fileName(u: Uri): String = try {
        contentResolver.query(u, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0) c.getString(i) ?: "" else ""
            } else ""
        } ?: ""
    } catch (e: Exception) { "" }

    override fun onActivityResult(rc: Int, res: Int, d: Intent?) {
        super.onActivityResult(rc, res, d)
        if (rc == 1 && res == RESULT_OK && d?.data != null) {
            try {
                rows = readXlsx(d.data!!)
                fileTv.text = "${fileName(d.data!!)}\nYuklandi: ${rows.size} ta qator"
            } catch (e: Exception) {
                toast("Faylni o'qib bo'lmadi. .xlsx formatda saqlang.")
            }
            buildList(); refresh()
        }
    }

    private fun confirmStart() {
        val n = rows.count { it.status == 0 || it.status == 2 }
        AlertDialog.Builder(this).setMessage("$n ta SMS yuboriladi. Davom etasizmi?")
            .setPositiveButton("Ha") { _, _ -> start() }.setNegativeButton("Yo'q", null).show()
    }

    private fun setBusy(busy: Boolean) {
        btnSend.isEnabled = !busy
        btnSend.alpha = if (busy) 0.55f else 1f
        btnSend.text = if (busy) "Yuborilmoqda..." else "Hammasiga yuborish"
    }

    private fun start() {
        val gap = (delay.text.toString().toLongOrNull() ?: 3L).coerceAtLeast(1L) * 1000
        running = true
        setBusy(true)
        Thread {
            val sm = if (Build.VERSION.SDK_INT >= 31) getSystemService(SmsManager::class.java)
            else @Suppress("DEPRECATION") SmsManager.getDefault()
            for ((i, r) in rows.withIndex()) {
                if (!running) break
                if (r.status == 1 || r.status == 3) continue
                try {
                    val parts = sm.divideMessage(r.text)
                    val pi = PendingIntent.getBroadcast(
                        this, i, Intent(ACTION).setPackage(packageName).putExtra("i", i),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                    val sents = ArrayList<PendingIntent?>()
                    for (k in parts.indices) sents.add(if (k == parts.size - 1) pi else null)
                    sm.sendMultipartTextMessage(r.phone, null, parts, sents, null)
                } catch (e: Exception) { r.status = 2 }
                runOnUiThread { refresh() }
                Thread.sleep(gap)
            }
            Thread.sleep(4000)
            running = false
            saveLog()
            runOnUiThread { setBusy(false); refresh(); showLog() }
        }.start()
    }

    private fun applyStatus(st: TextView, s: Int) {
        val (t, c) = when (s) {
            1 -> Pair("Yuborildi ✓", GREEN)
            2 -> Pair("Xato", RED)
            3 -> Pair("Noto'g'ri", ORANGE)
            else -> Pair("Navbatda", GRAY)
        }
        st.text = t; st.setTextColor(c); st.background = bg(tint(c), 20)
    }

    private fun buildList() {
        listBox.removeAllViews(); statusTvs.clear()
        if (rows.isEmpty()) { listBox.addView(label("Hali fayl yuklanmagan", 13f, MUTED)); return }
        for ((i, r) in rows.withIndex()) {
            if (i > 0) listBox.addView(View(this).apply {
                setBackgroundColor(LINE)
                layoutParams = LinearLayout.LayoutParams(MATCH, dp(1))
            })
            val left = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
                addView(label(if (r.name.isEmpty()) "(ismsiz)" else r.name, 15f, TEXT, true))
                addView(label(if (r.phone.isEmpty()) "raqam yo'q" else r.phone, 12f, MUTED))
            }
            val st = label("", 12f, GRAY, true).apply { setPadding(dp(10), dp(4), dp(10), dp(4)) }
            statusTvs.add(st)
            listBox.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(8))
                addView(left); addView(st)
            })
        }
    }

    private fun refresh() {
        val n = rows.size
        val s = rows.count { it.status == 1 }
        val f = rows.count { it.status == 2 }
        val bad = rows.count { it.status == 3 }
        val q = rows.count { it.status == 0 }
        val valid = n - bad
        val vals = listOf("$n", "$s", "$f", "$q", "$bad", (if (valid > 0) s * 100 / valid else 0).toString() + "%")
        for (i in vals.indices) if (i < statTvs.size) statTvs[i].text = vals[i]
        bar.max = maxOf(n, 1)
        bar.progress = s + f
        progTv.text = "${s + f} / $n"
        for (i in rows.indices) if (i < statusTvs.size) applyStatus(statusTvs[i], rows[i].status)
    }

    private fun saveLog() {
        val s = rows.count { it.status == 1 }
        val f = rows.count { it.status == 2 }
        val failed = rows.filter { it.status == 2 }.take(5).joinToString { it.name }
        val line = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date()) +
            " | jami ${rows.size}, yuborildi $s, xato $f" + (if (f > 0) " ($failed)" else "")
        val old = prefs.getString("log", "") ?: ""
        val all = (listOf(line) + old.split("\n").filter { it.isNotBlank() }).take(20)
        prefs.edit().putString("log", all.joinToString("\n")).apply()
    }

    private fun showLog() {
        val t = prefs.getString("log", "") ?: ""
        logv.text = if (t.isBlank()) "Hali yuborish bo'lmagan" else t
    }

    // ---- Excel (.xlsx) o'qish ----
    private fun phone(raw: String): String {
        var s = raw.trim()
        if (s.contains('E') || s.contains('e')) s = try { BigDecimal(s).toPlainString() } catch (e: Exception) { s }
        s = s.removeSuffix(".0")
        var d = s.filter { it.isDigit() }
        if (d.length == 9) d = "998$d"
        return if (d.length == 12 && d.startsWith("998")) "+$d" else ""
    }

    private fun colIdx(ref: String): Int {
        var c = 0
        for (ch in ref) { if (ch.isLetter()) c = c * 26 + (ch.uppercaseChar() - 'A' + 1) else break }
        return c - 1
    }

    private fun readXlsx(uri: Uri): List<Row> {
        var sharedBytes: ByteArray? = null
        var sheetBytes: ByteArray? = null
        ZipInputStream(contentResolver.openInputStream(uri)).use { z ->
            var e = z.nextEntry
            while (e != null) {
                if (e.name == "xl/sharedStrings.xml") sharedBytes = z.readBytes()
                else if (e.name == "xl/worksheets/sheet1.xml") sheetBytes = z.readBytes()
                e = z.nextEntry
            }
        }
        val sb0 = sheetBytes ?: return emptyList()
        val shared = ArrayList<String>()
        sharedBytes?.let { bytes ->
            val p = Xml.newPullParser(); p.setInput(bytes.inputStream(), "UTF-8")
            var inT = false; val sb = StringBuilder(); var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> { if (p.name == "si") sb.setLength(0); if (p.name == "t") inT = true }
                    XmlPullParser.TEXT -> if (inT) sb.append(p.text)
                    XmlPullParser.END_TAG -> { if (p.name == "t") inT = false; if (p.name == "si") shared.add(sb.toString()) }
                }
                ev = p.next()
            }
        }
        val cells = TreeMap<Int, TreeMap<Int, String>>()
        val p = Xml.newPullParser(); p.setInput(sb0.inputStream(), "UTF-8")
        var rowN = 0; var col = 0; var type = ""; var inV = false; val sb = StringBuilder(); var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "row" -> rowN = p.getAttributeValue(null, "r")?.toIntOrNull() ?: (rowN + 1)
                    "c" -> { col = colIdx(p.getAttributeValue(null, "r") ?: "A1"); type = p.getAttributeValue(null, "t") ?: ""; sb.setLength(0) }
                    "v", "t" -> inV = true
                }
                XmlPullParser.TEXT -> if (inV) sb.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) {
                    "v", "t" -> inV = false
                    "c" -> {
                        val v = if (type == "s") shared.getOrElse(sb.toString().trim().toIntOrNull() ?: -1) { "" } else sb.toString()
                        cells.getOrPut(rowN) { TreeMap() }[col] = v
                    }
                }
            }
            ev = p.next()
        }
        val out = ArrayList<Row>()
        for ((rn, m) in cells) {
            if (rn == 1) continue
            val name = (m[0] ?: "").trim(); val ph = phone(m[1] ?: ""); val text = (m[2] ?: "").trim()
            if (name.isEmpty() && text.isEmpty() && (m[1] ?: "").isBlank()) continue
            out.add(Row(name, ph, text, if (ph.isNotEmpty() && text.isNotEmpty()) 0 else 3))
        }
        return out
    }
}
