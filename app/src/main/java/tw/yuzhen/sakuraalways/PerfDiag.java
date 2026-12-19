package tw.yuzhen.sakuraalways;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Debug;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Choreographer;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/**
 * 1.0.1 performance diagnostics (diagnose-first build for the "LINE lags after
 * a while, needs force-stop" report, which predates Sakura — Knot-only).
 *
 * <p>Low overhead, no behavior change: sampled frame times via Choreographer
 * (foreground only), a main-thread heartbeat watchdog, and a 60s memory trend
 * ring buffer persisted in LINE prefs (24h). Counts only — no chat content,
 * names or IDs; the only strings recorded are activity class names.
 *
 * <p>Reports ride the existing diagnostics broadcast channel
 * ({@link CrashCapture#sendDiagnostics}, kind "perf") to the settings app,
 * throttled, and on demand via ACTION_REQUEST_PERF.
 */
final class PerfDiag {

  private static final String TAG = "SakuraAlways";
  private static final String PREFS = "sakura_perf_diag";
  private static final String KEY_TREND = "trend";
  private static final String KEY_LAST_REPORT = "last_report";
  static final String ACTION_REQUEST_PERF = "tw.yuzhen.sakuraalways.REQUEST_PERF";
  static final String ACTION_CLEAR_PERF = "tw.yuzhen.sakuraalways.CLEAR_PERF";

  private static final long SAMPLE_INTERVAL_MS = 60_000L;
  private static final int TREND_MAX = 1440; // 24h at 1/min
  private static final int BLOCK_EVENTS_MAX = 50;
  private static final long REPORT_THROTTLE_MS = 60_000L;

  private static volatile boolean enabled = true;
  private static volatile boolean foreground;
  private static volatile Context appContext;
  private static volatile String currentActivity = "-";
  private static volatile boolean overlayActive;

  private static final long processStartElapsed = SystemClock.elapsedRealtime();
  private static final long processStartWall = System.currentTimeMillis();

  // Frame stats (main thread only).
  private static long lastFrameNanos;
  private static long frames;
  private static long jank16, jank50, jank100, jank500;
  private static long worstFrameMs;
  private static String worstFrameActivity = "-";

  // Counters (any thread).
  private static volatile long activitySwitches;
  private static volatile long scanCount;
  private static volatile long categoryEvents;

  // Watchdog (1.3.0): 250ms heartbeat vs 500ms threshold. The old 1000ms
  // heartbeat made normal age approach 1000ms, falsely opening an episode
  // every second; consecutive detections now merge into ONE episode with a
  // peak, logged once when it closes.
  private static final long HEARTBEAT_MS = 250L;
  private static final long BLOCK_THRESHOLD_MS = 500L;
  private static volatile long lastHeartbeatElapsed = SystemClock.elapsedRealtime();
  private static volatile boolean blockEpisodeOpen;
  private static volatile long episodeStartWall;
  private static volatile long episodePeakMs;
  private static volatile String episodeActivity = "-";
  private static volatile long episodeHeapMb;
  private static volatile String episodeGc = "-";
  private static long blockEvents;
  private static long worstBlockMs;
  private static final ArrayDeque<String> blockLog = new ArrayDeque<>();

  private static final ArrayDeque<String> trend = new ArrayDeque<>();
  // 1.0.2 performance-guard events (trim/throttle/restart), counts+times only.
  private static final ArrayDeque<String> guardLog = new ArrayDeque<>();
  private static boolean trendLoaded;
  private static long lastReportAt;
  private static boolean loopsStarted;

  private static final Handler mainHandler = new Handler(Looper.getMainLooper());

  private static final Choreographer.FrameCallback frameCallback =
      new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
          if (!enabled || !foreground) {
            lastFrameNanos = 0;
            return;
          }
          if (lastFrameNanos != 0) {
            long deltaMs = (frameTimeNanos - lastFrameNanos) / 1_000_000L;
            // Ignore resume gaps / screen-off; real jank is well under this.
            if (deltaMs > 0 && deltaMs < 10_000L) {
              frames++;
              if (deltaMs > 16) jank16++;
              if (deltaMs > 50) jank50++;
              if (deltaMs > 100) jank100++;
              if (deltaMs > 500) jank500++;
              if (deltaMs > 500) PerfGuard.onJank();
              if (deltaMs > worstFrameMs) {
                worstFrameMs = deltaMs;
                worstFrameActivity = currentActivity;
              }
            }
          }
          lastFrameNanos = frameTimeNanos;
          Choreographer.getInstance().postFrameCallback(this);
        }
      };

  private static final Runnable heartbeat =
      new Runnable() {
        @Override
        public void run() {
          lastHeartbeatElapsed = SystemClock.elapsedRealtime();
          if (enabled) mainHandler.postDelayed(this, HEARTBEAT_MS);
        }
      };

  private static final Runnable sampler =
      new Runnable() {
        @Override
        public void run() {
          if (!enabled) return;
          if (foreground) {
            sampleMemory();
            persistAndReport(false);
          }
          mainHandler.postDelayed(this, SAMPLE_INTERVAL_MS);
        }
      };

  private PerfDiag() {}

  static synchronized void start(Context context, boolean diagEnabled) {
    if (context != null) appContext = context.getApplicationContext();
    enabled = diagEnabled;
    if (!enabled) {
      stopLoops();
      return;
    }
    loadTrend();
    if (!loopsStarted) {
      loopsStarted = true;
      lastHeartbeatElapsed = SystemClock.elapsedRealtime();
      mainHandler.post(heartbeat);
      mainHandler.postDelayed(sampler, SAMPLE_INTERVAL_MS);
      Thread watchdog = new Thread(PerfDiag::watchdogLoop, "sakura-perf-watchdog");
      watchdog.setDaemon(true);
      watchdog.start();
    }
  }

  static void setEnabled(Context context, boolean diagEnabled) {
    start(context, diagEnabled);
    if (diagEnabled && foreground) {
      lastFrameNanos = 0;
      Choreographer.getInstance().postFrameCallback(frameCallback);
    }
  }

  private static synchronized void stopLoops() {
    loopsStarted = false;
    mainHandler.removeCallbacks(heartbeat);
    mainHandler.removeCallbacks(sampler);
    Choreographer.getInstance().removeFrameCallback(frameCallback);
  }

  static void onResume(Activity activity) {
    if (activity == null) return;
    appContext = activity.getApplicationContext();
    String name = activity.getClass().getSimpleName();
    if (!name.equals(currentActivity)) activitySwitches++;
    currentActivity = name;
    foreground = true;
    if (!enabled) return;
    start(activity, true);
    lastFrameNanos = 0;
    Choreographer.getInstance().removeFrameCallback(frameCallback);
    Choreographer.getInstance().postFrameCallback(frameCallback);
  }

  static void onPause(Activity activity) {
    foreground = false;
    Choreographer.getInstance().removeFrameCallback(frameCallback);
    lastFrameNanos = 0;
    if (enabled) {
      sampleMemory();
      persistAndReport(false);
    }
  }

  static void setOverlayActive(boolean active) {
    overlayActive = active;
  }

  static void countScan() {
    if (enabled) scanCount++;
  }


  static void guardEvent(String event) {
    String line = timeNow() + " " + event
        + " heap=" + heapUsedMb() + "/" + heapMaxMb() + "MB pss=" + pssMb() + "MB";
    synchronized (guardLog) {
      guardLog.addLast(line);
      while (guardLog.size() > 50) guardLog.removeFirst();
    }
    Log.w(TAG, "PerfGuard " + line);
  }

  static void countCategoryEvent() {
    if (enabled) categoryEvents++;
  }

  private static void watchdogLoop() {
    while (loopsStarted) {
      try {
        Thread.sleep(250L);
      } catch (InterruptedException e) {
        return;
      }
      if (!enabled || !foreground) {
        closeEpisode(false);
        continue;
      }
      long blockedMs = SystemClock.elapsedRealtime() - lastHeartbeatElapsed;
      if (blockedMs > BLOCK_THRESHOLD_MS) {
        if (!blockEpisodeOpen) {
          blockEpisodeOpen = true;
          blockEvents++;
          episodeStartWall = System.currentTimeMillis();
          episodePeakMs = blockedMs;
          episodeActivity = currentActivity;
          episodeHeapMb = heapUsedMb();
          episodeGc = gcCount();
          if (blockedMs > worstBlockMs) worstBlockMs = blockedMs;
          PerfGuard.onJank(); // once per episode, not per detection
        } else if (blockedMs > episodePeakMs) {
          episodePeakMs = blockedMs;
          if (blockedMs > worstBlockMs) worstBlockMs = blockedMs;
        }
      } else {
        closeEpisode(true);
      }
    }
  }

  /** Log the merged episode once (peak + context), then optionally report. */
  private static void closeEpisode(boolean report) {
    if (!blockEpisodeOpen) return;
    blockEpisodeOpen = false;
    String line =
        new SimpleDateFormat("HH:mm:ss", Locale.TAIWAN).format(new Date(episodeStartWall))
            + " episode peak=" + episodePeakMs + "ms"
            + " uptime=" + uptimeMin() + "m"
            + " act=" + episodeActivity
            + " heap=" + episodeHeapMb + "/" + heapMaxMb() + "MB"
            + " gc=" + episodeGc;
    synchronized (blockLog) {
      blockLog.addLast(line);
      while (blockLog.size() > BLOCK_EVENTS_MAX) blockLog.removeFirst();
    }
    Log.w(TAG, "PerfDiag main-thread " + line);
    if (report) {
      // Episode over: push a fresh report so the settings app has it even if
      // the user force-stops LINE right after the lag.
      mainHandler.post(() -> persistAndReport(true));
    }
  }

  private static void sampleMemory() {
    Context ctx = appContext;
    if (ctx == null) return;
    loadTrend();
    String line =
        (System.currentTimeMillis() / 1000L)
            + "," + heapUsedMb()
            + "," + pssMb()
            + "," + gcCount();
    synchronized (trend) {
      trend.addLast(line);
      while (trend.size() > TREND_MAX) trend.removeFirst();
    }
  }

  private static void loadTrend() {
    if (trendLoaded) return;
    Context ctx = appContext;
    if (ctx == null) return;
    trendLoaded = true;
    try {
      String saved = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
          .getString(KEY_TREND, "");
      if (saved == null || saved.isEmpty()) return;
      synchronized (trend) {
        for (String line : saved.split("\n")) {
          if (!line.isEmpty()) trend.addLast(line);
        }
        while (trend.size() > TREND_MAX) trend.removeFirst();
      }
    } catch (Throwable ignored) {
    }
  }

  static synchronized void clear(Context context) {
    if (context != null) appContext = context.getApplicationContext();
    synchronized (trend) {
      trend.clear();
    }
    synchronized (blockLog) {
      blockLog.clear();
    }
    synchronized (guardLog) {
      guardLog.clear();
    }
    frames = jank16 = jank50 = jank100 = jank500 = worstFrameMs = 0;
    blockEvents = worstBlockMs = 0;
    blockEpisodeOpen = false;
    episodePeakMs = 0;
    activitySwitches = scanCount = categoryEvents = 0;
    Context ctx = appContext;
    if (ctx != null) {
      ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply();
    }
  }

  /** Build report, persist trend+report in LINE prefs, broadcast (throttled). */
  static void persistAndReport(boolean force) {
    Context ctx = appContext;
    if (ctx == null || !enabled) return;
    try {
      String report = buildReport();
      SharedPreferences.Editor editor =
          ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
      synchronized (trend) {
        editor.putString(KEY_TREND, String.join("\n", trend));
      }
      editor.putString(KEY_LAST_REPORT, report).apply();
      long now = System.currentTimeMillis();
      if (force || now - lastReportAt >= REPORT_THROTTLE_MS) {
        lastReportAt = now;
        CrashCapture.sendDiagnostics(ctx, "perf", report);
      }
    } catch (Throwable t) {
      Log.w(TAG, "PerfDiag persist failed", t);
    }
  }

  static String buildReport() {
    StringBuilder out = new StringBuilder();
    out.append("Sakura 效能診斷\n");
    out.append("產生時間: ").append(timeNow()).append('\n');
    out.append("process 啟動: ")
        .append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.TAIWAN)
            .format(new Date(processStartWall)))
        .append("，已運行 ").append(uptimeMin()).append(" 分鐘\n");
    out.append("目前頁面: ").append(currentActivity)
        .append("，前景: ").append(foreground)
        .append("，飄落 overlay: ").append(overlayActive).append('\n');
    out.append("記憶體: heap ").append(heapUsedMb()).append('/').append(heapMaxMb())
        .append("MB，PSS ").append(pssMb()).append("MB，GC 次數 ").append(gcCount())
        .append('\n');
    out.append("記憶體趨勢: ").append(trendSummary()).append('\n');
    out.append("幀: 共 ").append(frames)
        .append("，>16ms ").append(jank16)
        .append("，>50ms ").append(jank50)
        .append("，>100ms ").append(jank100)
        .append("，>500ms ").append(jank500)
        .append("，最差 ").append(worstFrameMs).append("ms @")
        .append(worstFrameActivity).append('\n');
    out.append("主執行緒阻塞 episode >500ms: ").append(blockEvents)
        .append(" 次，最長約 ").append(worstBlockMs).append("ms\n");
    synchronized (blockLog) {
      for (String line : blockLog) out.append("  ").append(line).append('\n');
    }
    if (blockEpisodeOpen) {
      out.append("  (進行中) episode peak=").append(episodePeakMs)
          .append("ms act=").append(episodeActivity).append('\n');
    }
    out.append("效能守護事件:\n");
    synchronized (guardLog) {
      if (guardLog.isEmpty()) out.append("  (無)\n");
      for (String line : guardLog) out.append("  ").append(line).append('\n');
    }
    // 1.6.1: same stall evidence as the hook status (anim-main-stall);
    // the watchdog runs even when perf diag itself is toggled off.
    out.append("  anim-main-stall: ").append(MainStallWatchdog.statusText()).append('\n');
    out.append("活動切換: ").append(activitySwitches)
        .append("，分類掃描: ").append(scanCount)
        .append("，分類事件: ").append(categoryEvents).append('\n');
    out.append("趨勢取樣(每分鐘 epoch,heapMB,pssMB,gc，最近 30 筆):\n");
    synchronized (trend) {
      int skip = Math.max(0, trend.size() - 30);
      int i = 0;
      for (String line : trend) {
        if (i++ < skip) continue;
        out.append("  ").append(line).append('\n');
      }
    }
    return out.toString();
  }

  private static String trendSummary() {
    synchronized (trend) {
      if (trend.size() < 2) return "取樣不足（" + trend.size() + " 筆）";
      String[] first = trend.peekFirst().split(",");
      String[] last = trend.peekLast().split(",");
      try {
        long spanMin = (Long.parseLong(last[0]) - Long.parseLong(first[0])) / 60L;
        long heapDelta = Long.parseLong(last[1]) - Long.parseLong(first[1]);
        long pssDelta = Long.parseLong(last[2]) - Long.parseLong(first[2]);
        String rate = spanMin > 0
            ? String.format(Locale.US, "%.1f", heapDelta * 60.0 / spanMin) : "?";
        return trend.size() + " 筆/" + spanMin + " 分鐘，heap 變化 " + heapDelta
            + "MB（約 " + rate + "MB/小時），PSS 變化 " + pssDelta + "MB";
      } catch (Throwable e) {
        return trend.size() + " 筆";
      }
    }
  }

  private static long uptimeMin() {
    return (SystemClock.elapsedRealtime() - processStartElapsed) / 60_000L;
  }

  static long heapUsedMb() {
    Runtime rt = Runtime.getRuntime();
    return (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L);
  }

  static long heapMaxMb() {
    return Runtime.getRuntime().maxMemory() / (1024L * 1024L);
  }

  static long pssMb() {
    try {
      return Debug.getPss() / 1024L;
    } catch (Throwable e) {
      return -1;
    }
  }

  private static String gcCount() {
    try {
      String value = Debug.getRuntimeStat("art.gc.gc-count");
      return value != null ? value : "?";
    } catch (Throwable e) {
      return "?";
    }
  }

  private static String timeNow() {
    return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.TAIWAN).format(new Date());
  }
}
