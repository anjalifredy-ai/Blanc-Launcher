package net.kdt.pojavlaunch.aerix.feed

import android.content.Context

/** Last few searches per screen ("music", "feed"), shown as chips when the search box is empty. */
object SearchHistory {
    private fun p(c: Context) = c.getSharedPreferences("blanc_search", Context.MODE_PRIVATE)
    fun recent(c: Context, scope: String): List<String> = p(c).getString(scope, "").orEmpty().split("\n").filter { it.isNotBlank() }
    fun add(c: Context, scope: String, q: String) {
        val t = q.trim().take(60); if (t.length < 2) return
        p(c).edit().putString(scope, (listOf(t) + recent(c, scope).filter { !it.equals(t, true) }).take(8).joinToString("\n")).apply()
    }
    fun clear(c: Context, scope: String) { p(c).edit().remove(scope).apply() }
}
