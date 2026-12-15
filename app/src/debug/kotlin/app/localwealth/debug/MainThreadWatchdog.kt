package app.localwealth.debug

import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/** Debug builds only: logs the main thread's stack whenever it stalls for more than 1.5 s (tag LW-STALL). */
class MainThreadWatchdog : ContentProvider() {
    override fun onCreate(): Boolean {
        val main = Handler(Looper.getMainLooper())
        Thread({
            while (true) {
                val answered = java.util.concurrent.atomic.AtomicBoolean(false)
                main.post { answered.set(true) }
                val start = SystemClock.uptimeMillis()
                var reported = false
                while (!answered.get()) {
                    Thread.sleep(100)
                    if (!reported && SystemClock.uptimeMillis() - start > 1500) {
                        reported = true
                        val trace = Looper.getMainLooper().thread.stackTrace.take(40).joinToString("\n  at ")
                        android.util.Log.w("LW-STALL", "main thread stalled:\n  at $trace")
                    }
                }
                Thread.sleep(500)
            }
        }, "lw-watchdog").apply { isDaemon = true; start() }
        return true
    }
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) = null
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}
