package app.inkdark.reader

import android.app.Application
import app.inkdark.reader.core.Prefs
import app.inkdark.reader.data.LibraryStore
import app.inkdark.reader.security.AppLockStore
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
    lateinit var lockStore: AppLockStore
        private set
    lateinit var lockManager: LockManager
        private set
    lateinit var updateManager: UpdateManager
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        library = LibraryStore(this)
        lockStore = AppLockStore(this)
        lockManager = LockManager(lockStore)
        lockManager.initOnLaunch()
        updateManager = UpdateManager(this)
    }
}
