package com.firewall.app

import android.content.Context
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import java.io.ByteArrayInputStream

/**
 * يشغّل نفق WireGuard إلى خادم VPN يختاره المستخدم (عبر ملف .conf).
 * عند تشغيله تخرج كل اتصالات الهاتف من عنوان IP الخادم، ويرى مزوّد الإنترنت
 * اتصالاً مشفّراً فقط.
 */
object PrivacyTunnel {

    private var backend: GoBackend? = null

    private val tunnel = object : Tunnel {
        override fun getName(): String = "privacy"
        override fun onStateChange(newState: Tunnel.State) {}
    }

    private fun backend(ctx: Context): GoBackend =
        backend ?: GoBackend(ctx.applicationContext).also { backend = it }

    /** يتحقق من صحة النص ويرمي استثناءً إذا كان الملف غير صالح. */
    fun validate(text: String): Config =
        Config.parse(ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)))

    fun isUp(ctx: Context): Boolean = try {
        backend(ctx).getState(tunnel) == Tunnel.State.UP
    } catch (_: Exception) {
        false
    }

    /** استدعِها من خيط خلفي بعد الحصول على موافقة VPN. */
    fun up(ctx: Context, configText: String) {
        backend(ctx).setState(tunnel, Tunnel.State.UP, validate(configText))
    }

    /** استدعِها من خيط خلفي. */
    fun down(ctx: Context) {
        backend(ctx).setState(tunnel, Tunnel.State.DOWN, null)
    }
}
