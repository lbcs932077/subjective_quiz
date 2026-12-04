package com.yiqiu.subjectivequiz.model

/** The exit window starts only at the home root, never while navigating back through editors. */
class BackExitGuard(private val intervalMillis: Long = 2000L) {
    private var previous: Long? = null
    fun onBack(now: Long): Boolean {
        val last = previous
        if (last != null && now >= last && now - last <= intervalMillis) { reset(); return true }
        previous = now
        return false
    }
    fun reset() { previous = null }
}
