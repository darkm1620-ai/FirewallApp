package com.firewall.app

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.VpnService
import android.os.Build
import android.os.Bundle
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
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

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

    private val consentLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            if (r.resultCode == RESULT_OK) startFirewall()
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
            addView(text("تحكّم بوصول التطبيقات إلى الإنترنت", 13f, cMuted))
        }
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(logo, LinearLayout.LayoutParams(dp(52), dp(52)))
            addView(titles)
        })
        root.addView(gap(14))

        // بطاقة الحالة وزر التشغيل
        fwStatus = text("", 16f, cText, true).apply { gravity = Gravity.CENTER }
        fwToggle = button("تشغيل الجدار", cAccent) { onToggleFirewall() }
        root.addView(card(
            fwStatus, gap(10),
            fwToggle.also {
                it.layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(52))
            },
            gap(6),
            text("فعّل المفتاح بجانب أي تطبيق لقطع الإنترنت عنه.", 12f, cMuted)
        ))

        // البحث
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
        root.addView(search, matchWrap().apply { bottomMargin = dp(8) })

        // قائمة التطبيقات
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
        root.addView(list, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
        refreshUi()
    }

    // ───────────────────────── الحالة ─────────────────────────

    private fun refreshUi() {
        val on = Prefs.isRunning(this)
        fwStatus.text = if (on) "● الجدار يعمل — محظور ${blocked.size} تطبيق"
        else "○ الجدار متوقف (${blocked.size} تطبيق محدد)"
        fwStatus.setTextColor(if (on) cOk else cBad)
        fwToggle.text = if (on) "إيقاف الجدار" else "تشغيل الجدار"
        fwToggle.background = rounded(if (on) cBad else cAccent, 14)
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
        val consent = VpnService.prepare(this)
        if (consent != null) consentLauncher.launch(consent) else startFirewall()
    }

    private fun startFirewall() {
        Prefs.setBlocked(this, blocked)
        val i = Intent(this, FirewallService::class.java)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
        window.decorView.postDelayed({ refreshUi() }, 600)
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }
}
