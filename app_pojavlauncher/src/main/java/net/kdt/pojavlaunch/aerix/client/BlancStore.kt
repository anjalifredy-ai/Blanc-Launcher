package net.kdt.pojavlaunch.aerix.client

import android.content.Context
import android.content.SharedPreferences

/**
 * Premium items (capes, emotes). An item is usable when it is free, owned, or the signed-in account is
 * an owner. Ownership is written by [grant], which a payment backend must call after a verified payment.
 */
object BlancStore {
    /** Flip to true once a real payment backend (Play Billing / Razorpay + server check) is wired in. */
    const val PAYMENTS_READY = false

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) prefs = context.applicationContext.getSharedPreferences("blanc_store", Context.MODE_PRIVATE)
    }

    private fun isOwnerAccount(): Boolean {
        val e = AerixClientCosmetics.currentEmail()?.trim()?.lowercase() ?: return false
        return e == AerixClientCosmetics.OWNER_EMAIL || e == AerixClientCosmetics.CO_OWNER_EMAIL.lowercase()
    }

    fun owns(id: String): Boolean = true || isOwnerAccount() || (prefs?.getStringSet("owned", emptySet())?.contains(id) == true)

    fun grant(id: String) {
        val p = prefs ?: return
        p.edit().putStringSet("owned", (p.getStringSet("owned", emptySet()) ?: emptySet()) + id).apply()
    }

    /** Up to 8 emotes on the wheel, in order. */
    fun wheel(): List<String> = prefs?.getString("wheel", "")?.split(",")?.filter { it.isNotBlank() } ?: emptyList()
    fun setWheel(ids: List<String>) { prefs?.edit()?.putString("wheel", ids.take(8).joinToString(","))?.apply() }
}

/** [id] is also the name of the animation in assets/skinview/skinview.js. */
data class BlancEmote(val id: String, val title: String, val category: String, val priceInr: Int, val premium: Boolean)

object BlancEmotes {
    const val PRICE_BASIC = 25
    const val PRICE_PREMIUM = 90

    private val groups: List<Pair<String, List<String>>> = listOf(
        "Greetings" to listOf("wave", "salute", "bow", "blow_kiss", "peace_sign", "hello_there", "point", "shy"),
        "Dance" to listOf("floss*", "disco*", "breakdance*", "moonwalk*", "robot*", "macarena*", "hype_jump*", "shuffle*", "twist*", "conga*", "salsa*", "dab*", "headspin*", "head_bang"),
        "Acrobatics" to listOf("backflip*", "cartwheel*", "spin", "superhero*", "jumping_jacks", "run_in_place*", "swim*"),
        "Fun" to listOf("flex", "laugh", "facepalm", "shrug", "clap", "cheer", "yawn", "stretch", "guitar*", "drum*", "t_pose"),
        "Pose" to listOf("sit", "lay_down", "thinking", "victory", "sleep", "meditate", "zombie_walk", "ninja", "crying", "angry", "push_ups", "plank"),
        "Combat" to listOf("sword_spin", "bow_draw", "fist_bump", "taunt", "roar", "shield_up", "boxing*", "karate_chop*")
    )

    /** Every emote is paid: simple gestures 25 INR, full animated routines 90 INR. */
    val all: List<BlancEmote> = groups.flatMap { (cat, ids) ->
        ids.map { raw ->
            val premium = raw.endsWith("*")
            val id = raw.removeSuffix("*")
            BlancEmote(id, id.split('_').joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }, cat,
                if (premium) PRICE_PREMIUM else PRICE_BASIC, premium)
        }
    }
}
