package tw.yuzhen.sakuraalways;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Receives category configs edited inside LINE (0.4.1 in-LINE management), in chunks, and
 * stores them so the settings app stays consistent. Deliberately does NOT broadcast settings
 * back to LINE: the config already came from LINE, and echoing it would loop. Stale configs
 * are dropped by {@link Categories#storeConfigChunk} (last-writer-wins by timestamp).
 */
public final class CategoriesReceiver extends BroadcastReceiver {

  /** Set by MainActivity while visible so its category UI refreshes when a sync lands. */
  static Runnable onConfigStored;

  @Override
  public void onReceive(Context context, Intent intent) {
    try {
      // Exported (LINE is another package/signer, so no signature check is
      // possible): validate action + structure/size/session timestamp and
      // reject absurd payloads. Explicit-component intents bypass the
      // manifest intent-filter, so the action check here is load-bearing.
      if (!Categories.ACTION_CATEGORIES_CHANGED.equals(intent.getAction())) return;
      String session = intent.getStringExtra("session");
      int index = intent.getIntExtra("index", -1);
      int total = intent.getIntExtra("total", 0);
      String chunk = intent.getStringExtra("chunk");
      if (!EffectSettings.isPlausibleChunk(session, index, total, chunk)) return;
      Categories.Config accepted =
          Categories.storeConfigChunk(context, session, index, total, chunk);
      if (accepted != null && onConfigStored != null) {
        onConfigStored.run();
      }
    } catch (Throwable ignored) {
      // A malformed chunk must never crash the settings app; next edit re-syncs.
    }
  }
}
