package tw.yuzhen.sakuraalways;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Log;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Last-resort crash diagnostics inside the LINE process (0.5.3).
 *
 * <p>Custom-folder chat taps still crashed LINE on 0.5.2 and the user is phone-only (no
 * logcat), so we capture the uncaught exception ourselves: stack frames (class/method/line
 * only — exception messages are dropped because they can embed chat names/ids), commit it
 * synchronously to LINE SharedPreferences, then chain to the original handler so LINE's own
 * crash behavior is unchanged. On the next LINE start the stored report is broadcast to the
 * settings app, which shows it in the probe section for copy/paste.
 */
final class CrashCapture {

  private static final String TAG = "SakuraAlways";
  private static final String PREFS = "sakura_crash_report";
  private static final String KEY_REPORT = "report";
  static final String ACTION_DIAGNOSTICS = "tw.yuzhen.sakuraalways.DIAGNOSTICS";

  private static volatile boolean installed;
  private static volatile boolean flushedThisProcess;

  private CrashCapture() {}

  /** Installs the handler; safe to call repeatedly, context may be null (resolved lazily). */
  static synchronized void install(Context context) {
    if (installed) return;
    final Context appContext = resolveContext(context);
    if (appContext == null) return;
    try {
      Thread.UncaughtExceptionHandler original = Thread.getDefaultUncaughtExceptionHandler();
      Thread.setDefaultUncaughtExceptionHandler(
          (thread, error) -> {
            try {
              String report = buildReport(thread, error);
              appContext
                  .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                  .edit()
                  .putString(KEY_REPORT, report)
                  .commit();
            } catch (Throwable ignored) {
              // Never mask the original crash.
            }
            if (original != null) {
              original.uncaughtException(thread, error);
            } else {
              android.os.Process.killProcess(android.os.Process.myPid());
              System.exit(10);
            }
          });
      installed = true;
      Log.i(TAG, "CrashCapture installed");
    } catch (Throwable t) {
      Log.w(TAG, "CrashCapture install failed", t);
    }
  }

  /** Broadcasts any stored crash report to the settings app once per process, then clears it. */
  static void flushStoredReport(Context context) {
    if (flushedThisProcess || context == null) return;
    flushedThisProcess = true;
    try {
      SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
      String report = prefs.getString(KEY_REPORT, null);
      if (report == null || report.isEmpty()) return;
      sendDiagnostics(context, "crash", report);
      prefs.edit().remove(KEY_REPORT).apply();
      Log.i(TAG, "CrashCapture flushed stored crash report to settings app");
    } catch (Throwable t) {
      Log.w(TAG, "CrashCapture flush failed", t);
    }
  }

  /** Sends a diagnostics payload (hook status / crash report) to the settings app. */
  static void sendDiagnostics(Context context, String kind, String text) {
    try {
      Intent intent = new Intent(ACTION_DIAGNOSTICS);
      intent.setClassName(EffectSettings.MODULE_PACKAGE,
          EffectSettings.MODULE_PACKAGE + ".ProbeReceiver");
      intent.putExtra("kind", kind);
      intent.putExtra("text", text);
      context.sendBroadcast(intent);
    } catch (Throwable t) {
      Log.w(TAG, "sendDiagnostics failed", t);
    }
  }

  private static Context resolveContext(Context context) {
    if (context != null) return context.getApplicationContext();
    try {
      Class<?> activityThread = Class.forName("android.app.ActivityThread");
      Method currentApplication = activityThread.getDeclaredMethod("currentApplication");
      currentApplication.setAccessible(true);
      Object app = currentApplication.invoke(null);
      if (app instanceof Context) return ((Context) app).getApplicationContext();
    } catch (Throwable ignored) {
      // Retried on first activity resume with a real context.
    }
    return null;
  }

  private static String buildReport(Thread thread, Throwable error) {
    StringBuilder out = new StringBuilder();
    out.append("Sakura Always 崩潰報告\n");
    out.append("時間: ")
        .append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.TAIWAN).format(new Date()))
        .append('\n');
    out.append("執行緒: ").append(thread != null ? thread.getName() : "?").append('\n');
    out.append("Hook 狀態:\n").append(NativeFolders.hookStatusText()).append('\n');
    Throwable current = error;
    int depth = 0;
    while (current != null && depth < 5) {
      out.append(depth == 0 ? "例外: " : "Caused by: ")
          .append(current.getClass().getName())
          .append('\n');
      StackTraceElement[] frames = current.getStackTrace();
      int limit = Math.min(frames.length, 60);
      for (int i = 0; i < limit; i++) {
        StackTraceElement frame = frames[i];
        out.append("  at ")
            .append(frame.getClassName())
            .append('.')
            .append(frame.getMethodName())
            .append('(')
            .append(frame.getFileName() != null ? frame.getFileName() : "?")
            .append(':')
            .append(frame.getLineNumber())
            .append(")\n");
      }
      if (frames.length > limit) {
        out.append("  ... ").append(frames.length - limit).append(" more\n");
      }
      current = current.getCause();
      depth++;
    }
    return out.toString();
  }
}
