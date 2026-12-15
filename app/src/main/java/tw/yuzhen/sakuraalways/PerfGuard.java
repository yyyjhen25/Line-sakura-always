package tw.yuzhen.sakuraalways;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentCallbacks2;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 1.0.2 performance guard, built from the 1.0.1 diagnosis on the user's phone:
 * after 113 minutes heap 504/512MB (at the cap), PSS 1484MB, GC 852,
 * 1452 main-thread blocks. Memory-pressure lag: something in LINE/Knot
 * accumulates until GC thrash makes every interaction block.
 *
 * <p>Mitigation only — Sakura cannot fix Knot/LINE internals. Tiers:
 *
 * <ul>
 *   <li>heap &gt;= 85%: trim caches (Application.onTrimMemory dispatch +
 *       best-effort image-cache clears by reflection) and slow category
 *       scans to 10s. Resume below 80%.
 *   <li>heap &gt;= 88%: throttled System.gc() hint (at most every 5 min),
 *       only after a trim, so freed cache objects actually leave the heap.
 *   <li>heap &gt;= 92% and LINE in background for 60s: restart the LINE
 *       process (kill own pid; next open is a fresh process, replacing the
 *       user's manual force-stop). Never in foreground, never during a
 *       call, 30-min cooldown, max 4 auto-restarts/day, persisted counters.
 *   <li>PSS &gt; 900MB (1.3.0): trim caches even when heap % is low — the
 *       141-minute run showed PSS climbing to ~943MB at heap 169/512MB.
 *       Scan throttle releases below 850MB PSS and 80% heap.
 *   <li>Jank (frame/block &gt; 500ms): slow category scans for 30s.
 * </ul>
 *
 * <p>1.0.5: the guard never pauses the falling overlay. Falling continues
 * unless the user turns the effect/page off or swipe-back hides it.
 *
 * <p>Sampling is 30s on the main handler (heap read is cheap; PSS via
 * Debug.getPss at that cadence is negligible). All events go to the perf
 * report via {@link PerfDiag#guardEvent}; counts/times only, no content.
 */
final class PerfGuard {

  private static final String TAG = "SakuraAlways";
  private static final String PREFS = "sakura_perf_guard";
  static final String ACTION_RESTART_LINE = "tw.yuzhen.sakuraalways.RESTART_LINE";

  static final int TRIM_PERCENT = 85;
  static final int GC_PERCENT = 88;
  static final int RESTART_PERCENT = 92;
  static final int RESUME_PERCENT = 80;
  static final long PSS_TRIM_MB = 900L;
  static final long PSS_RESUME_MB = 850L;
  private static final long SAMPLE_MS = 30_000L;
  private static final long BACKGROUND_BEFORE_RESTART_MS = 60_000L;
  private static final long RESTART_COOLDOWN_MS = 30L * 60_000L;
  private static final int MAX_AUTO_RESTARTS_PER_DAY = 4;
  private static final long GC_MIN_INTERVAL_MS = 5L * 60_000L;
  private static final long TRIM_MIN_INTERVAL_MS = 2L * 60_000L;
  private static final long JANK_SCAN_THROTTLE_MS = 30_000L;
  private static final long MANUAL_RESTART_MIN_INTERVAL_MS = 60_000L;

  private static volatile boolean enabled = true;
  private static volatile boolean foreground;
  private static volatile Context appContext;
  private static volatile boolean memoryThrottled;
  private static volatile long jankScanThrottleUntilElapsed;
  private static long backgroundSinceElapsed;
  private static long lastTrimAt;
  private static long lastGcAt;
  private static long lastManualRestartAt;
  private static boolean loopStarted;

  private static final Handler mainHandler = new Handler(Looper.getMainLooper());

  private static final Runnable sampler =
      new Runnable() {
        @Override
        public void run() {
          if (!enabled) return;
          try {
            sample();
          } catch (Throwable t) {
            Log.w(TAG, "PerfGuard sample failed", t);
          }
          mainHandler.postDelayed(this, SAMPLE_MS);
        }
      };

  private PerfGuard() {}

  static synchronized void setEnabled(Context context, boolean guardEnabled) {
    if (context != null) appContext = context.getApplicationContext();
    enabled = guardEnabled;
    if (!enabled) {
      mainHandler.removeCallbacks(sampler);
      loopStarted = false;
      jankScanThrottleUntilElapsed = 0;
      setThrottled(false, "guard-off");
      return;
    }
    if (!loopStarted) {
      loopStarted = true;
      mainHandler.postDelayed(sampler, SAMPLE_MS);
    }
  }

  static void onResume(Activity activity) {
    if (activity != null) appContext = activity.getApplicationContext();
    foreground = true;
    backgroundSinceElapsed = 0;
  }

  static void onPause(Activity activity) {
    foreground = false;
    backgroundSinceElapsed = SystemClock.elapsedRealtime();
  }

  /**
   * Frame/block >500ms: slow category scans for 30s (self-throttle).
   * The falling overlay is intentionally never paused by the guard.
   */
  static void onJank() {
    if (!enabled) return;
    long until = SystemClock.elapsedRealtime() + JANK_SCAN_THROTTLE_MS;
    if (until <= jankScanThrottleUntilElapsed) return;
    boolean wasThrottled = scanThrottled();
    jankScanThrottleUntilElapsed = until;
    mainHandler.post(
        () -> {
          applyScanThrottle();
          if (!wasThrottled) PerfDiag.guardEvent("jank-throttle scans-10s-30s");
          mainHandler.postDelayed(
              PerfGuard::maybeReleaseJankScanThrottle, JANK_SCAN_THROTTLE_MS + 500L);
        });
  }

  private static boolean scanThrottled() {
    return memoryThrottled
        || SystemClock.elapsedRealtime() < jankScanThrottleUntilElapsed;
  }

  private static void applyScanThrottle() {
    ChatFolders.setGuardThrottled(scanThrottled());
  }

  private static void maybeReleaseJankScanThrottle() {
    if (SystemClock.elapsedRealtime() < jankScanThrottleUntilElapsed) return;
    jankScanThrottleUntilElapsed = 0;
    applyScanThrottle();
  }

  private static void sample() {
    Context ctx = appContext;
    if (ctx == null) return;
    long used = PerfDiag.heapUsedMb();
    long max = Math.max(1, PerfDiag.heapMaxMb());
    int percent = (int) (used * 100 / max);
    long pss = PerfDiag.pssMb();
    long now = System.currentTimeMillis();
    boolean heapPressure = percent >= TRIM_PERCENT;
    boolean pssPressure = pss > PSS_TRIM_MB;

    if (heapPressure || pssPressure) {
      String reason = pssPressure && !heapPressure
          ? "pss-" + pss + "MB heap-" + percent + "%"
          : "heap-" + percent + "% pss-" + pss + "MB";
      if (!memoryThrottled) setThrottled(true, reason);
      if (now - lastTrimAt >= TRIM_MIN_INTERVAL_MS) {
        lastTrimAt = now;
        trimCaches(ctx, percent, reason);
      }
      if (heapPressure && percent >= GC_PERCENT && now - lastGcAt >= GC_MIN_INTERVAL_MS) {
        lastGcAt = now;
        PerfDiag.guardEvent("gc-hint heap-" + percent + "%");
        // Hint only; ART may ignore it. Off the sampler's critical path is
        // unnecessary — a hint is cheap, the collection it may trigger is
        // the same one GC thrash would run anyway, but earlier and once.
        System.gc();
      }
    } else if (percent < RESUME_PERCENT && pss <= PSS_RESUME_MB && memoryThrottled) {
      setThrottled(false, "heap-" + percent + "% pss-" + pss + "MB");
    }

    if (percent >= RESTART_PERCENT && !foreground && backgroundSinceElapsed > 0) {
      long backgroundMs = SystemClock.elapsedRealtime() - backgroundSinceElapsed;
      if (backgroundMs >= BACKGROUND_BEFORE_RESTART_MS) {
        maybeAutoRestart(ctx, percent);
      }
    }
  }

  private static void setThrottled(boolean throttled, String reason) {
    if (memoryThrottled == throttled && throttled) return;
    memoryThrottled = throttled;
    applyScanThrottle();
    if (throttled) {
      PerfDiag.guardEvent("throttle-on " + reason + " scans-10s");
    } else {
      PerfDiag.guardEvent("throttle-off " + reason);
    }
  }

  /**
   * Best-effort cache trim. Application.onTrimMemory dispatches to every
   * registered ComponentCallbacks2 in the process (LINE's own included),
   * which is the same signal Android sends under real pressure. Image
   * libraries are cleared by reflection when present; every step is
   * guarded so a missing/renamed class is a no-op, never a crash.
   */
  private static void trimCaches(Context ctx, int percent, String reason) {
    int cleared = 0;
    try {
      Context app = ctx.getApplicationContext();
      if (app instanceof Application) {
        ((Application) app).onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL);
        cleared++;
      }
    } catch (Throwable ignored) {
    }
    // Glide: Glide.get(ctx).clearMemory() (main thread — sampler is main).
    cleared += reflectClear(
        "com.bumptech.glide.Glide", "get", new Class<?>[] {Context.class},
        new Object[] {ctx}, "clearMemory");
    // Fresco: Fresco.getImagePipeline().clearMemoryCaches()
    cleared += reflectClear(
        "com.facebook.drawee.backends.pipeline.Fresco", "getImagePipeline",
        new Class<?>[0], new Object[0], "clearMemoryCaches");
    // Coil: Coil.imageLoader(ctx).memoryCache.clear() — memoryCache may be null.
    try {
      Class<?> coil = Class.forName("coil.Coil");
      Object loader = coil.getMethod("imageLoader", Context.class).invoke(null, ctx);
      if (loader != null) {
        Object cache = loader.getClass().getMethod("getMemoryCache").invoke(loader);
        if (cache != null) {
          cache.getClass().getMethod("clear").invoke(cache);
          cleared++;
        }
      }
    } catch (Throwable ignored) {
    }
    PerfDiag.guardEvent("trim " + reason + " caches-cleared=" + cleared);
  }

  private static int reflectClear(
      String className, String factory, Class<?>[] paramTypes, Object[] args, String clear) {
    try {
      Class<?> clazz = Class.forName(className);
      Method factoryMethod = clazz.getMethod(factory, paramTypes);
      Object instance = factoryMethod.invoke(null, args);
      if (instance == null) return 0;
      instance.getClass().getMethod(clear).invoke(instance);
      return 1;
    } catch (Throwable ignored) {
      return 0;
    }
  }

  private static boolean inCall(Context ctx) {
    try {
      AudioManager audio = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
      if (audio == null) return false;
      int mode = audio.getMode();
      return mode == AudioManager.MODE_IN_CALL
          || mode == AudioManager.MODE_IN_COMMUNICATION;
    } catch (Throwable ignored) {
      return true; // Unknown: do not restart.
    }
  }

  private static void maybeAutoRestart(Context ctx, int percent) {
    if (foreground || inCall(ctx)) return;
    SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    long now = System.currentTimeMillis();
    String today = new SimpleDateFormat("yyyy-MM-dd", Locale.TAIWAN).format(new Date(now));
    int countToday = today.equals(prefs.getString("restart_day", ""))
        ? prefs.getInt("restart_count", 0) : 0;
    long lastRestart = prefs.getLong("last_restart_at", 0);
    if (countToday >= MAX_AUTO_RESTARTS_PER_DAY) {
      PerfDiag.guardEvent("auto-restart-skipped daily-cap heap-" + percent + "%");
      backgroundSinceElapsed = SystemClock.elapsedRealtime(); // re-check later, not every sample
      return;
    }
    if (now - lastRestart < RESTART_COOLDOWN_MS) {
      backgroundSinceElapsed = SystemClock.elapsedRealtime();
      return;
    }
    // Commit (not apply): counters must survive the kill below.
    prefs.edit()
        .putString("restart_day", today)
        .putInt("restart_count", countToday + 1)
        .putLong("last_restart_at", now)
        .commit();
    PerfDiag.guardEvent(
        "auto-restart heap-" + percent + "% background-60s count-today=" + (countToday + 1));
    PerfDiag.persistAndReport(true);
    Log.w(TAG, "PerfGuard auto-restarting LINE process (heap " + percent + "%)");
    // Background only: killing our own process is the force-stop the user
    // used to do by hand. Chat data is LINE's persisted store; nothing of
    // Sakura's is in flight (categories/settings are prefs-backed).
    Process.killProcess(Process.myPid());
  }

  /**
   * Manual one-tap restart from the settings app. The broadcast is
   * unauthenticated (any app could send it), so: background-only (the
   * settings app being foreground means LINE is background), 60s rate
   * limit, never during a call. The settings app relaunches LINE ~1s
   * after sending; we kill after 700ms so the launch lands on a fresh
   * process. If LINE was not running, no receiver exists and the launch
   * simply opens it.
   */
  static void manualRestart(Context context) {
    if (context != null) appContext = context.getApplicationContext();
    long now = System.currentTimeMillis();
    if (foreground) {
      PerfDiag.guardEvent("manual-restart-skipped foreground");
      return;
    }
    if (now - lastManualRestartAt < MANUAL_RESTART_MIN_INTERVAL_MS) return;
    Context ctx = appContext;
    if (ctx != null && inCall(ctx)) {
      PerfDiag.guardEvent("manual-restart-skipped in-call");
      return;
    }
    lastManualRestartAt = now;
    PerfDiag.guardEvent("manual-restart");
    PerfDiag.persistAndReport(true);
    mainHandler.postDelayed(
        () -> {
          Log.w(TAG, "PerfGuard manual restart: killing LINE process");
          Process.killProcess(Process.myPid());
        },
        700L);
  }
}
