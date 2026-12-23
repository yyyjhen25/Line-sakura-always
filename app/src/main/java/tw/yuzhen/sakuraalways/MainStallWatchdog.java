package tw.yuzhen.sakuraalways;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 1.6.1 main-thread stall watchdog: distinguishes a true main-thread freeze
 * from a transparent Sakura layer eating touches (the two suspects left
 * after 1.6.0, where swipe tracking was already "completed" yet the screen
 * still stuck).
 *
 * <p>A heartbeat runnable re-posts itself on the main looper every 500ms; a
 * daemon background thread checks its age every 250ms. If the heartbeat is
 * stale for more than {@link #STALL_THRESHOLD_MS}, the background thread
 * captures the main thread's stack trace (class/method + line only — no
 * arguments, no content, no file names) and keeps it as the last stall for
 * diagnostics ({@code anim-main-stall} in the hook status / perf report).
 * Capture is throttled to once per episode, re-captured at most every 10s
 * while the same stall continues, so a long freeze updates its duration
 * without spamming. The watchdog never posts work that blocks main: the
 * heartbeat is one timestamp write, and stack capture/formatting happens
 * entirely on the background thread.
 *
 * <p>False-positive guard: if the watchdog thread itself was suspended
 * (process frozen / device doze), its own loop gap is large; that wake-up
 * resets the heartbeat baseline instead of reporting a stall. In the
 * background with the process alive the heartbeat keeps ticking, so an
 * idle background LINE does not report stalls either.
 *
 * <p>Always on in the LINE process (independent of the perf-diag toggle):
 * one 500ms heartbeat + one sleeping thread is negligible, and the stall
 * evidence is exactly what is missing when the screen sticks.
 */
final class MainStallWatchdog {

  private static final String TAG = "SakuraAlways";
  private static final long HEARTBEAT_MS = 500L;
  private static final long CHECK_MS = 250L;
  private static final long STALL_THRESHOLD_MS = 2_000L;
  private static final long RECAPTURE_MS = 10_000L;
  private static final int MAX_FRAMES = 48;
  private static final int MAX_STACK_CHARS = 4_000;

  private static volatile boolean started;
  private static volatile long lastHeartbeatElapsed = SystemClock.elapsedRealtime();
  private static volatile String currentActivity = "-";

  // Episode state (background thread writes, any thread reads for diag).
  private static volatile boolean episodeOpen;
  private static volatile long episodeStartWall;
  private static volatile long episodePeakMs;
  private static volatile String episodeActivity = "-";
  private static volatile long lastCaptureElapsed;
  private static volatile int stallCount;
  private static volatile String lastStall = "none";

  private static final Handler mainHandler = new Handler(Looper.getMainLooper());
  private static final Runnable heartbeat =
      new Runnable() {
        @Override
        public void run() {
          lastHeartbeatElapsed = SystemClock.elapsedRealtime();
          mainHandler.postDelayed(this, HEARTBEAT_MS);
        }
      };

  private MainStallWatchdog() {}

  /** Idempotent; called from Animations.install (LINE main process). */
  static synchronized void start() {
    if (started) return;
    started = true;
    lastHeartbeatElapsed = SystemClock.elapsedRealtime();
    mainHandler.post(heartbeat);
    Thread watchdog = new Thread(MainStallWatchdog::loop, "sakura-main-stall-watchdog");
    watchdog.setDaemon(true);
    // Below-normal priority: evidence collection must never compete with UI.
    watchdog.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 2));
    watchdog.start();
  }

  /** Last resumed activity simple name only (no titles/content). */
  static void noteActivity(String simpleName) {
    if (simpleName != null && !simpleName.isEmpty()) currentActivity = simpleName;
  }

  private static void loop() {
    long lastWakeElapsed = SystemClock.elapsedRealtime();
    while (started) {
      try {
        Thread.sleep(CHECK_MS);
      } catch (InterruptedException e) {
        return;
      }
      try {
        long now = SystemClock.elapsedRealtime();
        long ownGapMs = now - lastWakeElapsed;
        lastWakeElapsed = now;
        if (ownGapMs > CHECK_MS * 6) {
          // We were suspended too (frozen process / doze): the heartbeat
          // age says nothing about a main-thread stall. Re-baseline.
          lastHeartbeatElapsed = now;
          closeEpisode();
          continue;
        }
        long ageMs = now - lastHeartbeatElapsed;
        if (ageMs > STALL_THRESHOLD_MS) {
          if (!episodeOpen) {
            episodeOpen = true;
            stallCount++;
            episodeStartWall = System.currentTimeMillis();
            episodePeakMs = ageMs;
            episodeActivity = currentActivity;
            capture(now, ageMs, true);
          } else {
            if (ageMs > episodePeakMs) episodePeakMs = ageMs;
            if (now - lastCaptureElapsed >= RECAPTURE_MS) {
              capture(now, episodePeakMs, true);
            } else {
              // Keep the reported duration current without re-capturing.
              lastStall = format(episodePeakMs, true, lastStack);
            }
          }
        } else if (episodeOpen) {
          closeEpisode();
        }
      } catch (Throwable t) {
        // The watchdog must never die or disturb LINE.
        Log.w(TAG, "main-stall watchdog guard", t);
      }
    }
  }

  private static volatile String lastStack = "";

  private static void capture(long nowElapsed, long stallMs, boolean ongoing) {
    lastCaptureElapsed = nowElapsed;
    lastStack = mainStackText();
    lastStall = format(stallMs, ongoing, lastStack);
    Log.w(TAG, "anim-main-stall " + lastStall);
  }

  private static void closeEpisode() {
    if (!episodeOpen) return;
    episodeOpen = false;
    lastStall = format(episodePeakMs, false, lastStack);
  }

  private static String format(long stallMs, boolean ongoing, String stack) {
    return "count=" + stallCount
        + " last=" + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.TAIWAN)
            .format(new Date(episodeStartWall))
        + " act=" + episodeActivity
        + " stallMs=" + stallMs
        + " ongoing=" + ongoing
        + " stack: " + stack;
  }

  /** Main thread stack, class/method+line only. Runs on the bg thread. */
  private static String mainStackText() {
    try {
      StackTraceElement[] frames = Looper.getMainLooper().getThread().getStackTrace();
      StringBuilder out = new StringBuilder();
      int limit = Math.min(frames.length, MAX_FRAMES);
      for (int i = 0; i < limit; i++) {
        StackTraceElement frame = frames[i];
        if (i > 0) out.append(" <- ");
        out.append(frame.getClassName()).append('.').append(frame.getMethodName())
            .append(':').append(frame.getLineNumber());
        if (out.length() > MAX_STACK_CHARS) {
          out.append(" <- ...(truncated)");
          break;
        }
      }
      if (frames.length > limit) {
        out.append(" <- ...(").append(frames.length - limit).append(" more)");
      }
      return out.length() == 0 ? "(empty stack)" : out.toString();
    } catch (Throwable t) {
      return "(capture failed: " + t.getClass().getSimpleName() + ")";
    }
  }

  /** One-line diagnostics value for {@code anim-main-stall:}. */
  static String statusText() {
    if (!started) return "watchdog not started";
    if (stallCount == 0) {
      return "none (watchdog on, threshold=" + STALL_THRESHOLD_MS + "ms act="
          + currentActivity + ")";
    }
    return lastStall;
  }
}
