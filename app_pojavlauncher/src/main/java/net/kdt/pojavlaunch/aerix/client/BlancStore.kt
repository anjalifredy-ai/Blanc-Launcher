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

    fun owns(id: String): Boolean = isOwnerAccount() || (prefs?.getStringSet("owned", emptySet())?.contains(id) == true)

    fun grant(id: String) {
        val p = prefs ?: return
        p.edit().putStringSet("owned", (p.getStringSet("owned", emptySet()) ?: emptySet()) + id).apply()
    }

    /** Up to 8 emotes on the wheel, in order. */
    fun wheel(): List<String> = prefs?.getString("wheel", "")?.split(",")?.filter { it.isNotBlank() } ?: emptyList()
    fun setWheel(ids: List<String>) { prefs?.edit()?.putString("wheel", ids.take(8).joinToString(","))?.apply() }
}

data class BlancEmote(val id: String, val title: String, val category: String, val glyph: String, val priceInr: Int)

object BlancEmotes {
    /** Every emote is premium. */
    val all: List<BlancEmote> = listOf(
        "Greetings" to listOf("Wave" to "👋", "Salute" to "🫡", "Bow" to "🙇", "Blow Kiss" to "😘", "Peace Sign" to "✌️", "Hello There" to "🖐️"),
        "Dance" to listOf("Floss" to "🕺", "Disco" to "🪩", "Breakdance" to "🤸", "Moonwalk" to "🌙", "Robot" to "🤖", "Macarena" to "💃", "Hype Jump" to "🎉", "Shuffle" to "👟", "Twist" to "🌀", "Conga" to "🪘"),
        "Fun" to listOf("Backflip" to "🤸‍♂️", "Cartwheel" to "🎡", "Spin" to "🔄", "Superhero" to "🦸", "Flex" to "💪", "Laugh" to "😂", "Facepalm" to "🤦", "Shrug" to "🤷", "Clap" to "👏", "Cheer" to "📣"),
        "Pose" to listOf("Sit" to "🪑", "Lay Down" to "🛌", "Thinking" to "🤔", "Victory" to "🏆", "Sleep" to "😴", "Meditate" to "🧘", "Zombie Walk" to "🧟", "Ninja" to "🥷", "Crying" to "😭", "Angry" to "😡"),
        "Combat" to listOf("Sword Spin" to "⚔️", "Bow Draw" to "🏹", "Fist Bump" to "👊", "Taunt" to "😈", "Roar" to "🦁", "Shield Up" to "🛡️")
    ).flatMap { (cat, list) ->
        list.mapIndexed { i, (name, glyph) ->
            BlancEmote(id = name.lowercase().replace(' ', '_'), title = name, category = cat, glyph = glyph, priceInr = intArrayOf(19, 29, 39, 49, 69)[(name.length + i) % 5])
        }
    }
}
