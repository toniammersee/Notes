package de.toniammersee.notes.ink

import android.view.MotionEvent

/**
 * Manche Samsung-Geräte melden Stiftbewegungen bei gedrückter S-Pen-Taste mit eigenen Aktionen (211 bis 214)
 * statt mit DOWN, UP, MOVE und CANCEL. Hier werden sie übersetzt und die Taste gemerkt.
 */
object SPen {
    var button = false; private set
    private val map = mapOf(211 to MotionEvent.ACTION_DOWN, 212 to MotionEvent.ACTION_UP, 213 to MotionEvent.ACTION_MOVE, 214 to MotionEvent.ACTION_CANCEL)
    fun normal(e: MotionEvent, next: (MotionEvent) -> Boolean): Boolean {
        val a = map[e.action] ?: run { if (e.actionMasked == MotionEvent.ACTION_DOWN) button = false; return next(e) }
        button = true; val c = MotionEvent.obtain(e).apply { action = a }
        return try { next(c) } finally { c.recycle(); if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) button = false }
    }
}
