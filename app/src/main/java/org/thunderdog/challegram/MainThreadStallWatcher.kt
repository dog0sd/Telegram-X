package org.thunderdog.challegram

import android.os.Handler
import android.os.Looper
import android.os.SystemClock

object MainThreadStallWatcher {
  private const val CHECK_INTERVAL_MS = 20L
  private const val STALL_THRESHOLD_MS = 80L

  @Volatile
  private var lastTick = SystemClock.uptimeMillis()

  @JvmStatic
  fun start() {
    val mainLooper = Looper.getMainLooper()
    val handler = Handler(mainLooper)
    val ticker = object : Runnable {
      override fun run() {
        lastTick = SystemClock.uptimeMillis()
        handler.postDelayed(this, CHECK_INTERVAL_MS)
      }
    }
    handler.post(ticker)
    Thread({
      var stalledTick = 0L
      var stack: String? = null
      while (true) {
        Thread.sleep(CHECK_INTERVAL_MS)
        val tick = lastTick
        val stalledFor = SystemClock.uptimeMillis() - tick
        if (stalledFor > STALL_THRESHOLD_MS) {
          if (tick != stalledTick) {
            stalledTick = tick
            stack = mainLooper.thread.stackTrace.joinToString("\n") { "  at $it" }
          }
        } else if (stack != null) {
          Log.e("Main thread stalled for %dms:\n%s", tick - stalledTick, stack)
          stack = null
        }
      }
    }, "MainThreadStallWatcher").apply {
      isDaemon = true
      start()
    }
  }
}
