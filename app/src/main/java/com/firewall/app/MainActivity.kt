package com.firewall.app

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.net.URL

class MainActivity : AppCompatActivity() {

    data class AppItem(val label: String, val pkg: String, val icon: Drawable)

    // ألوان مستوحاة من الأيقونة (برتقالي ناري على خلفية داكنة)
    private val cBg = Color.parseColor("#0B1220")
    private val cCard = Color.parseColor("#141E33")
    private val cAccent = Color.parseColor("#F97316")
    private val cOk = Color.parseColor("#22C55E")
    private val cBad = Color.parseColor("#EF4444")
    private val cText = Color.parseColor("#E5E7EB")
    private val cMuted = Color.parseColor("#94A3B8")

    private val allApps = ArrayList<AppItem>()
    private val shown = ArrayList<AppItem>()
    private val blocked = HashSet<String>()

    private lateinit var adapter: BaseAdapter
    private lateinit var fwStatus: TextView
    private lateinit var fwToggle: Button
    private lateinit var pvStatus: TextView
    private lateinit var pvToggle: Button
    private lateinit var pvFile: TextView
    private lateinit var pvIp: TextView
    private lateinit var fwScreen: View
    private lateinit var pvScreen: View
    private lateinit var tabFw: Button
    private lateinit var tabPv: Button

    private var afterConsent: (() -> Unit)? = null

    private val consentLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            if (r.resultCode == RESULT_OK) afterConsent?.invoke()
            afterConsent = null
        }

    private val pickConfig =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                try {
                    val text = contentResolver.openInputStream(uri)
                        ?.bufferedReader()?.use { it.readText() }.orEmpty()
                    importConfig(text)
                } catch (e: Exception) {
                    toast("تعذّرت قراءة الملف")
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL

        blocked.addAll(Prefs.getBlocked(this))
        loadApps()
        buildUi()

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 10)
        }
    }

    // ───────────────────────── أدوات مساعدة للتصميم ─────────────────────────

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    private fun rounded(color: Int, radiusDp: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
    }

    private fun text(
        s: String, size: Float = 15f, color: Int = cText, bold: Boolean = false
    ) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun button(label: String, color: Int, onClick: () -> Unit) = Button(this).apply {
        text = label
        textSize = 16f
        isAllCaps = false
        setTextColor(Color.WHITE)
        typeface = Typeface.DEFAULT_BOLD
        background = rounded(color, 14)
        stateListAnimator = null
        setOnClickListener { onClick() }
    }

    private fun card(vararg views: View) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(cCard, 18)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        views.forEach { addView(it) }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) }
    }

    private fun gap(h: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(h))
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    )

    // ───────────────────────── بناء الواجهة ─────────────────────────

    private fun loadApps() {
        val pm = packageManager
        pm.getInstalledApplications(0)
            .filter { it.packageName != packageName }
            .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
            .map { AppItem(it.loadLabel(pm).toString(), it.packageName, it.loadIcon(pm)) }
            .sortedBy { it.label.lowercase() }
            .forEach { allApps.add(it) }
        shown.addAll(allApps)
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(cBg)
            setPadding(dp(16), dp(32), dp(16), dp(8))
        }

        // الرأس: الأيقونة + العنوان
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher_foreground)
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(Color.WHITE, 14)
            outlineProvider = ViewOutlineProvider.BACKGROUND
            clipToOutline = true
        }
        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(12), 0)
            addView(text("جدار الحماية", 22f, Color.WHITE, true))
            addView(text("تحكّم بالإنترنت وأخفِ هويتك", 13f, cMuted))
        }
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(logo, LinearLayout.LayoutParams(dp(52), dp(52)))
            addView(titles)
        })
        root.addView(gap(12))

        // التبويبات
        tabFw = button("🧱  الجدار", cAccent) { selectTab(0) }
        tabPv = button("🕶️  الخصوصية", cCard) { selectTab(1) }
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(tabFw, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) })
            addView(tabPv, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(6) })
        })
        root.addView(gap(12))

        fwScreen = buildFirewallScreen()
        pvScreen = buildPrivacyScreen()
        val frame = FrameLayout(this).apply {
            addView(fwScreen)
            addView(pvScreen)
        }
        root.addView(frame, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
        selectTab(0)
        refreshUi()
    }

    private fun selectTab(i: Int) {
        fwScreen.visibility = if (i == 0) View.VISIBLE else View.GONE
        pvScreen.visibility = if (i == 1) View.VISIBLE else View.GONE
        tabFw.background = rounded(if (i == 0) cAccent else cCard, 14)
        tabPv.background = rounded(if (i == 1) cAccent else cCard, 14)
    }

    private fun buildFirewallScreen(): View {
        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        fwStatus = text("", 16f, cText, true).apply { gravity = Gravity.CENTER }
        fwToggle = button("تشغيل الجدار", cAccent) { onToggleFirewall() }
        screen.addView(card(
            fwStatus, gap(10),
            fwToggle.also { it.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)) },
            gap(6),
            text("فعّل المفتاح بجانب أي تطبيق لقطع الإنترنت عنه.", 12f, cMuted)
        ))

        val search = EditText(this).apply {
            hint = "ابحث عن تطبيق..."
            setHintTextColor(cMuted)
            setTextColor(cText)
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine()
            background = rounded(cCard, 14)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    val q = s?.toString()?.trim()?.lowercase().orEmpty()
                    shown.clear()
                    shown.addAll(
                        if (q.isEmpty()) allApps
                        else allApps.filter { it.label.lowercase().contains(q) }
                    )
                    adapter.notifyDataSetChanged()
                }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        screen.addView(search, matchWrap().apply { bottomMargin = dp(8) })

        val list = ListView(this).apply {
            divider = null
            clipToPadding = false
        }
        adapter = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(p: Int) = shown[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, v: View?, parent: ViewGroup?): View {
                val item = shown[p]
                val row = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = rounded(cCard, 14)
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                }
                row.addView(ImageView(this@MainActivity).apply { setImageDrawable(item.icon) },
                    LinearLayout.LayoutParams(dp(40), dp(40)))
                row.addView(text(item.label, 16f).apply {
                    setPadding(dp(12), 0, dp(12), 0)
                    maxLines = 1
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(Switch(this@MainActivity).apply {
                    isChecked = blocked.contains(item.pkg)
                    setOnCheckedChangeListener { _, on ->
                        if (on) blocked.add(item.pkg) else blocked.remove(item.pkg)
                        Prefs.setBlocked(this@MainActivity, blocked)
                        if (Prefs.isRunning(this@MainActivity)) startFirewall()
                        refreshUi()
                    }
                })
                val wrap = FrameLayout(this@MainActivity)
                wrap.setPadding(0, dp(3), 0, dp(3))
                wrap.addView(row)
                return wrap
            }
        }
        list.adapter = adapter
        screen.addView(list, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return screen
    }

    private fun buildPrivacyScreen(): View {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(24))
        }

        pvStatus = text("", 16f, cText, true).apply { gravity = Gravity.CENTER }
        pvToggle = button("تشغيل إخفاء الـ IP", cAccent) { onTogglePrivacy() }
        content.addView(card(
            pvStatus, gap(10),
            pvToggle.also { it.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)) }
        ))

        pvFile = text("", 14f, cMuted)
        content.addView(card(
            text("1) ملف خادم VPN", 15f, Color.WHITE, true),
            gap(4), pvFile, gap(10),
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(button("استيراد ملف .conf", Color.parseColor("#1F2C4A")) {
                    pickConfig.launch(arrayOf("*/*"))
                }, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(6) })
                addView(button("لصق الإعدادات", Color.parseColor("#1F2C4A")) { showPasteDialog() },
                    LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginStart = dp(6) })
            }
        ))

        pvIp = text("عنوان IP الحالي: لم يُفحص بعد", 14f, cText)
        content.addView(card(
            text("2) تحقّق من عنوانك", 15f, Color.WHITE, true),
            gap(4), pvIp,
            text("عند الضغط يتصل التطبيق بخدمة api.ipify.org ليعرف عنوانك العام.", 12f, cMuted),
            gap(10),
            button("افحص IP الآن", Color.parseColor("#1F2C4A")) { checkIp() }.also {
                it.layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(46))
            }
        ))

        content.addView(card(
            text("كيف تعمل الميزة؟", 15f, Color.WHITE, true), gap(4),
            text("تمرّ كل اتصالات هاتفك عبر نفق مشفّر (WireGuard) إلى خادم VPN تختاره أنت. " +
                    "تظهر للمواقع عنوان IP الخادم بدل عنوانك، ويرى مزوّد الإنترنت اتصالاً مشفّراً " +
                    "فقط ولا يعرف المواقع التي تزورها.", 13f, cMuted)
        ))

        content.addView(card(
            text("⚠️ أمور يجب أن تعرفها", 15f, Color.WHITE, true), gap(4),
            text(
                "• إخفاء الـ IP يحتاج خادماً خارجياً؛ لا يمكن لأي تطبيق إخفاءه بدونه. " +
                        "احصل على ملف إعدادات WireGuard (.conf) من مزوّد VPN تثق به " +
                        "(مثل Proton VPN أو Mullvad أو Cloudflare WARP). بعضها مجاني وبعضها مدفوع.\n\n" +
                        "• مزوّد الـ VPN نفسه يستطيع رؤية نشاطك، فاختر مزوّداً موثوقاً ولا يحفظ السجلات.\n\n" +
                        "• هذا يخفي الموقع التقريبي المستنتج من الـ IP فقط. موقع GPS تعرفه التطبيقات " +
                        "التي منحتها إذن الموقع ولا يخفيه أي VPN، لذلك راجع أذونات الموقع.\n\n" +
                        "• لا يعمل مع الجدار في الوقت نفسه، لأن أندرويد يسمح بـ VPN واحد فقط؛ " +
                        "تشغيل أحدهما يوقف الآخر.\n\n" +
                        "• تأكد أن ملفك يحتوي سطر DNS حتى لا تتسرّب طلبات DNS إلى مزوّد الإنترنت.",
                13f, cMuted
            ),
            gap(10),
            button("فتح إعدادات الموقع", Color.parseColor("#1F2C4A")) {
                startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            }.also {
                it.layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(46))
            }
        ))

        return ScrollView(this).apply {
            isFillViewport = false
            addView(content)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
    }

    // ───────────────────────── الحالة والتحديث ─────────────────────────

    private fun refreshUi() {
        val fwOn = Prefs.isRunning(this)
        fwStatus.text = if (fwOn) "● الجدار يعمل — محظور ${blocked.size} تطبيق"
        else "○ الجدار متوقف (${blocked.size} تطبيق محدد)"
        fwStatus.setTextColor(if (fwOn) cOk else cBad)
        fwToggle.text = if (fwOn) "إيقاف الجدار" else "تشغيل الجدار"
        fwToggle.background = rounded(if (fwOn) cBad else cAccent, 14)

        val pvOn = PrivacyTunnel.isUp(this)
        pvStatus.text = if (pvOn) "● الـ IP مخفي — الاتصال مشفّر" else "○ إخفاء الـ IP متوقف"
        pvStatus.setTextColor(if (pvOn) cOk else cBad)
        pvToggle.text = if (pvOn) "إيقاف الإخفاء" else "تشغيل إخفاء الـ IP"
        pvToggle.background = rounded(if (pvOn) cBad else cAccent, 14)

        val cfg = Prefs.getWgConfig(this)
        pvFile.text = if (cfg.isNullOrBlank()) "لم يتم استيراد أي ملف بعد."
        else if (!cfg.contains("DNS", ignoreCase = true))
            "تم استيراد ملف ✓ — تنبيه: لا يحتوي سطر DNS."
        else "تم استيراد ملف ✓"
    }

    // ───────────────────────── الجدار ─────────────────────────

    private fun onToggleFirewall() {
        if (Prefs.isRunning(this)) {
            startService(Intent(this, FirewallService::class.java)
                .setAction(FirewallService.ACTION_STOP))
            window.decorView.postDelayed({ refreshUi() }, 400)
            return
        }
        if (blocked.isEmpty()) {
            toast("اختر تطبيقاً واحداً على الأقل لحظره")
            return
        }
        requestVpnThen { startFirewall() }
    }

    private fun startFirewall() {
        // أندرويد يسمح بـ VPN واحد فقط: أوقف نفق الخصوصية أولاً
        Thread {
            try { if (PrivacyTunnel.isUp(this)) PrivacyTunnel.down(this) } catch (_: Exception) {}
            runOnUiThread {
                Prefs.setBlocked(this, blocked)
                val i = Intent(this, FirewallService::class.java)
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
                window.decorView.postDelayed({ refreshUi() }, 600)
            }
        }.start()
    }

    // ───────────────────────── إخفاء الـ IP ─────────────────────────

    private fun onTogglePrivacy() {
        if (PrivacyTunnel.isUp(this)) {
            Thread {
                try { PrivacyTunnel.down(this) } catch (_: Exception) {}
                runOnUiThread { refreshUi() }
            }.start()
            return
        }
        val cfg = Prefs.getWgConfig(this)
        if (cfg.isNullOrBlank()) {
            toast("استورد ملف إعدادات WireGuard أولاً")
            return
        }
        requestVpnThen { startPrivacy(cfg) }
    }

    private fun startPrivacy(cfg: String) {
        if (Prefs.isRunning(this)) {
            startService(Intent(this, FirewallService::class.java)
                .setAction(FirewallService.ACTION_STOP))
        }
        pvStatus.text = "… جارٍ الاتصال"
        Thread {
            var error: String? = null
            try {
                PrivacyTunnel.up(this, cfg)
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            }
            runOnUiThread {
                refreshUi()
                if (error != null) toast("فشل الاتصال: $error")
            }
        }.start()
    }

    private fun importConfig(text: String) {
        try {
            PrivacyTunnel.validate(text)
            Prefs.setWgConfig(this, text)
            toast("تم استيراد الملف بنجاح")
        } catch (e: Exception) {
            toast("الملف غير صالح: ${e.message ?: "تحقق من أنه ملف WireGuard"}")
        }
        refreshUi()
    }

    private fun showPasteDialog() {
        val input = EditText(this).apply {
            hint = "[Interface]\nPrivateKey = ...\nAddress = ...\nDNS = ...\n\n[Peer]\n..."
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 8
            gravity = Gravity.TOP or Gravity.START
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        AlertDialog.Builder(this)
            .setTitle("الصق إعدادات WireGuard")
            .setView(input)
            .setPositiveButton("حفظ") { _, _ -> importConfig(input.text.toString()) }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun checkIp() {
        pvIp.text = "عنوان IP الحالي: … جارٍ الفحص"
        Thread {
            val ip = try {
                val c = URL("https://api.ipify.org").openConnection().apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                }
                c.getInputStream().bufferedReader().use { it.readText().trim() }
            } catch (_: Exception) {
                null
            }
            runOnUiThread {
                pvIp.text = if (ip != null) "عنوان IP الحالي: $ip"
                else "تعذّر الفحص — تأكد من الاتصال بالإنترنت"
            }
        }.start()
    }

    // ───────────────────────── موافقة VPN ─────────────────────────

    private fun requestVpnThen(action: () -> Unit) {
        val consent = VpnService.prepare(this)
        if (consent != null) {
            afterConsent = action
            consentLauncher.launch(consent)
        } else {
            action()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }
}
