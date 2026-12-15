package app.localwealth

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import app.localwealth.core.security.AppLockManager
import app.localwealth.ingest.work.Notifications
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

@HiltAndroidApp
class LwApplication : Application(), Configuration.Provider {
    @Inject lateinit var appLock: AppLockManager
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var txDao: dagger.Lazy<app.localwealth.core.database.dao.TransactionDao>
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        appLock.install()
        Notifications.ensureChannels(this)
        // Keep the home-screen widget current when new transactions land, even with the app closed.
        @OptIn(kotlinx.coroutines.FlowPreview::class)
        scope.launch {
            txDao.get().observeLatestChange().drop(1).debounce(2_000).collect { app.localwealth.widget.SafeToSpendWidget.refresh(this@LwApplication) }
        }
    }
}
