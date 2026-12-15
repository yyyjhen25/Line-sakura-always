package tw.yuzhen.sakuraalways;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * Receives native-folder probe results (identifiers only) from the hooked LINE process,
 * plus 0.5.3 diagnostics: per-hook install status and captured crash reports.
 */
public final class ProbeReceiver extends BroadcastReceiver {

  static Runnable onProbeStored;

  private static final String PREFS = "sakura_probe_result";

  @Override
  public void onReceive(Context context, Intent intent) {
    try {
      // Exported (LINE is another package/signer): whitelist actions and
      // validate structure/size/session timestamp; see CategoriesReceiver.
      String action = intent.getAction();
      if (!NativeProbe.ACTION_PROBE_RESULT.equals(action)
          && !CrashCapture.ACTION_DIAGNOSTICS.equals(action)) return;
      String kind = intent.getStringExtra("kind");
      if (kind != null) {
        if (!kind.equals("hook_status") && !kind.equals("crash") && !kind.equals("perf")) return;
        String text = intent.getStringExtra("text");
        if (text == null || text.length() > 20000) return;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(kind, text)
            .apply();
        if (onProbeStored != null) onProbeStored.run();
        return;
      }
      String session = intent.getStringExtra("session");
      int index = intent.getIntExtra("index", -1);
      int total = intent.getIntExtra("total", 0);
      String chunk = intent.getStringExtra("chunk");
      if (!EffectSettings.isPlausibleChunk(session, index, total, chunk)) return;
      SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
      SharedPreferences.Editor editor = prefs.edit();
      if (!session.equals(prefs.getString("session", ""))) {
        // Keep diagnostics across probe sessions; only reset probe chunks.
        String hookStatus = prefs.getString("hook_status", null);
        String crash = prefs.getString("crash", null);
        String perf = prefs.getString("perf", null);
        editor.clear().putString("session", session).putInt("total", total);
        if (hookStatus != null) editor.putString("hook_status", hookStatus);
        if (crash != null) editor.putString("crash", crash);
        if (perf != null) editor.putString("perf", perf);
      }
      editor.putString("chunk" + index, chunk).apply();
      if (resultText(context) != null && onProbeStored != null) onProbeStored.run();
    } catch (Throwable ignored) {
    }
  }

  static String resultText(Context context) {
    SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    int total = prefs.getInt("total", 0);
    if (total <= 0) return null;
    StringBuilder out = new StringBuilder();
    for (int i = 0; i < total; i++) {
      String chunk = prefs.getString("chunk" + i, null);
      if (chunk == null) return null;
      out.append(chunk);
    }
    return out.toString();
  }

  static String hookStatusText(Context context) {
    return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString("hook_status", null);
  }

  static String perfText(Context context) {
    return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString("perf", null);
  }

  static String crashText(Context context) {
    return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString("crash", null);
  }

  /** Everything the probe section shows, for one-tap copy. */
  static String diagnosticsText(Context context) {
    StringBuilder out = new StringBuilder();
    String hookStatus = hookStatusText(context);
    if (hookStatus != null) out.append(hookStatus).append("\n\n");
    String crash = crashText(context);
    if (crash != null) out.append(crash).append("\n\n");
    String probe = resultText(context);
    if (probe != null) out.append(probe);
    return out.length() == 0 ? null : out.toString();
  }
}
