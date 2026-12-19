package com.firewall.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import android.text.Editable
import android.text.TextWatcher

class MainActivity : AppCompatActivity() {

    data class AppItem(val label: String, val pkg: String, val icon: android.graphics.drawable.Drawable)

    private val allApps = ArrayList<AppItem>()
    private val shown = ArrayList<AppItem>()
    private val blocked = HashSet<String>()

    private lateinit var status: TextView
    private lateinit var toggle: Button
    private lateinit var adapter: BaseAdapter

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

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(dp(16), dp(36), dp(16), dp(8))
        }

        root.addView(TextView(this).apply {
            text = "🛡️ جدار الحماية"
            textSize = 24f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        })

        status = TextView(this).apply {
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(8))
        }
        root.addView(status)

        toggle = Button(this).apply {
            textSize = 17f
            setOnClickListener { onToggle() }
        }
        root.addView(toggle, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        root.addView(TextView(this).apply {
            text = "اختر التطبيقات التي تريد حظر الإنترنت عنها (العلامة ✓ = محظور):"
            textSize = 13f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, dp(10), 0, dp(4))
        })

        val search = EditText(this).apply {
            hint = "بحث عن تطبيق..."
            setHintTextColor(Color.parseColor("#64748B"))
            setTextColor(Color.WHITE)
            setSingleLine()
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    val q = s?.toString()?.trim()?.lowercase().orEmpty()
                    shown.clear()
                    shown.addAll(if (q.isEmpty()) allApps
                    else allApps.filter { it.label.lowercase().contains(q) })
                    adapter.notifyDataSetChanged()
                }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        root.addView(search)

        val list = ListView(this).apply { divider = null }
        adapter = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(p: Int) = shown[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, v: View?, parent: ViewGroup?): View {
                val item = shown[p]
                val row = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                }
                row.addView(ImageView(this@MainActivity).apply { setImageDrawable(item.icon) },
                    LinearLayout.LayoutParams(dp(40), dp(40)))
                row.addView(TextView(this@MainActivity).apply {
                    text = item.label
                    textSize = 16f
                    setTextColor(Color.WHITE)
                    setPadding(dp(12), 0, dp(12), 0)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(CheckBox(this@MainActivity).apply {
                    isChecked = blocked.contains(item.pkg)
                    setOnCheckedChangeListener { _, on ->
                        if (on) blocked.add(item.pkg) else blocked.remove(item.pkg)
                        Prefs.setBlocked(this@MainActivity, blocked)
                        if (Prefs.isRunning(this@MainActivity)) startFirewall()
                    }
                })
                return row
            }
        }
        list.adapter = adapter
        root.addView(list, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
        refreshUi()
    }

    private fun refreshUi() {
        val on = Prefs.isRunning(this)
        status.text = if (on) "● الجدار يعمل — محظور ${blocked.size} تطبيق"
        else "○ الجدار متوقف"
        status.setTextColor(Color.parseColor(if (on) "#22C55E" else "#F87171"))
        toggle.text = if (on) "إيقاف الجدار" else "تشغيل الجدار"
    }

    private fun onToggle() {
        if (Prefs.isRunning(this)) {
            startService(Intent(this, FirewallService::class.java).setAction(FirewallService.ACTION_STOP))
            window.decorView.postDelayed({ refreshUi() }, 400)
            return
        }
        if (blocked.isEmpty()) {
            Toast.makeText(this, "اختر تطبيقاً واحداً على الأقل لحظره", Toast.LENGTH_LONG).show()
            return
        }
        val consent = VpnService.prepare(this)
        if (consent != null) {
            startActivityForResult(consent, 1)
        } else {
            startFirewall()
        }
    }

    private fun startFirewall() {
        Prefs.setBlocked(this, blocked)
        val i = Intent(this, FirewallService::class.java)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
        window.decorView.postDelayed({ refreshUi() }, 500)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1 && resultCode == Activity.RESULT_OK) startFirewall()
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }
}
