package net.kdt.pojavlaunch.aerix.ads

import android.content.Context
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import net.kdt.pojavlaunch.R

/**
 * One banner shown while the game is starting (the wait is there anyway), taken away the moment the
 * game window appears. Never shown in the launcher, in the game, or in menus.
 *
 * Failing to load (offline, no fill) leaves the screen exactly as it was: nothing is added until an ad
 * has actually arrived, so there is never an empty box.
 */
object BlancAds {
    private const val PREFS = "blanc_ads"
    private const val KEY_ENABLED = "enabled"

    private var view: AdView? = null
    private var host: ViewGroup? = null
    private var holder: FrameLayout? = null
    private var initialised = false
    private var retries = 0

    fun enabled(c: Context): Boolean =
        runCatching { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true) }.getOrDefault(true)

    fun setEnabled(c: Context, on: Boolean) {
        runCatching { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, on).apply() }
    }

    /** Call when the game activity builds its layout. [layout] is the one holding the game surface and the controls. */
    @JvmStatic
    fun attach(layout: ViewGroup) {
        detach()
        retries = 0
        val ctx = layout.context
        if (!enabled(ctx)) return
        runCatching {
            if (!initialised) { MobileAds.initialize(ctx.applicationContext) {}; initialised = true }
            host = layout
            val ad = AdView(ctx).apply {
                setAdSize(AdSize.MEDIUM_RECTANGLE)
                adUnitId = ctx.getString(R.string.blanc_admob_banner_id)
                adListener = object : AdListener() {
                    override fun onAdLoaded() { show(layout, this@apply) }
                    override fun onAdFailedToLoad(e: LoadAdError) {
                        // Leave the screen alone, remember why, and try again a few times while the loading screen is up.
                        runCatching { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("last_error", "${e.code}: ${e.message}").apply() }
                        if (retries++ < 6) postDelayed({ if (view === this@apply) loadAd(AdRequest.Builder().build()) }, 6000L)
                    }
                }
            }
            view = ad
            ad.loadAd(AdRequest.Builder().build())
        }
    }

    private fun show(layout: ViewGroup, ad: AdView) {
        if (view !== ad || host !== layout || holder != null) return
        val box = FrameLayout(layout.context).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            // Added under the control buttons would be better still, but a banner here must not eat the touches the
            // game needs, so the holder itself never intercepts anything outside the ad.
            isClickable = false
        }
        (ad.parent as? ViewGroup)?.removeView(ad)
        box.addView(ad, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        layout.addView(box, minOf(1, layout.childCount))
        holder = box
    }

    /** Takes the ad away. Called when the game window is up (and whenever the screen is torn down). */
    @JvmStatic
    fun detach() {
        runCatching {
            holder?.let { (it.parent as? ViewGroup)?.removeView(it) }
            view?.destroy()
        }
        holder = null
        view = null
        host = null
    }
}
