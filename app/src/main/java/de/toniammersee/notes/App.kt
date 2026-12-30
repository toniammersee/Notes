package de.toniammersee.notes

import android.app.Application
import de.toniammersee.notes.data.Hub
import de.toniammersee.notes.data.Prefs
import de.toniammersee.notes.data.Repo

class App : Application() {
    lateinit var prefs: Prefs; private set
    lateinit var repo: Repo; private set
    lateinit var hub: Hub; private set

    override fun onCreate() {
        super.onCreate(); it = this
        prefs = Prefs(this); repo = Repo(this); hub = Hub(this, repo, prefs)
    }
    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); if (level >= TRIM_MEMORY_BACKGROUND || level == TRIM_MEMORY_RUNNING_CRITICAL) repo.files.trim() }

    companion object { lateinit var it: App; private set }
}
