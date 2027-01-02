package app.inkdark.reader

import android.app.Application
import app.inkdark.reader.automation.AutomationRuntime
import app.inkdark.reader.core.Prefs
import app.inkdark.reader.data.ContentIndexStore
import app.inkdark.reader.data.LibraryStore
import app.inkdark.reader.data.ReadingGoalsStore
import app.inkdark.reader.data.ReadingStatsStore
import app.inkdark.reader.security.AppLockStore
import app.inkdark.reader.security.ClipboardGuard
import app.inkdark.reader.security.LockManager
import app.inkdark.reader.update.UpdateManager

/**
 * InkDark application graph. Reading, library and lock state are entirely local
 * (SharedPreferences-backed stores, no database, no background services). The updater is the
 * only component allowed to use the network, and only for signed releases.
 */
class InkDarkApp : Application() {

    lateinit var prefs: Prefs
        private set
    lateinit var library: LibraryStore
        private set
    lateinit var contentIndex: ContentIndexStore
        private set
    lateinit var goals: ReadingGoalsStore
        private set
    lateinit var stats: ReadingStatsStore
        private set
    lateinit var lockStore: AppLockStore
        private set
    lateinit var lockManager: LockManager
        private set
    lateinit var updateManager: UpdateManager
        private set
    lateinit var automation: AutomationRuntime
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        library = LibraryStore(this)
        contentIndex = ContentIndexStore(this)
        goals = ReadingGoalsStore(this)
        stats = ReadingStatsStore(this)
        lockStore = AppLockStore(this)
        lockManager = LockManager(lockStore)
        lockManager.initOnLaunch()
        updateManager = UpdateManager(this)
        automation = AutomationRuntime(this)
        automation.onScreenOff = {
            if (prefs.settings.value.clearClipboardOnScreenOff) ClipboardGuard.clearNow(this)
        }
        // Local hygiene on launch: optional auto-trim of stale recents (favorites kept) and
        // content-index pruning. Both only touch app-private stores.
        val initial = prefs.settings.value
        if (initial.autoTrimRecents) runCatching { library.trimOlderThan(initial.recentsMaxAgeDays) }
        if (initial.autoPruneIndex) runCatching { contentIndex.pruneQueued(initial.indexMaxAgeDays, initial.indexMaxEntries) }
    }
}
