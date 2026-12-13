package tw.yuzhen.sakuraalways;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;

/**
 * Answers the overlay's request for the current settings by broadcasting them back to LINE. This
 * is the fallback channel for setups where LINE cannot resolve the settings content provider.
 *
 * <p>Exported, and the sender (LINE, another package/signer under NPatch) cannot be
 * signature-checked, so any app could trigger a reply. The reply is package-targeted at LINE
 * only — the triggerer never receives the settings or the LLM API key — but replies are still
 * action-checked and rate-limited so this cannot be used to spam LINE with settings broadcasts.
 * The legit requester throttles itself to one request per 10s (SakuraModule), so a 3s floor
 * here never drops a real request.
 */
public final class SettingsRequestReceiver extends BroadcastReceiver {

  private static volatile long lastReplyAtElapsed;

  @Override
  public void onReceive(Context context, Intent intent) {
    try {
      if (!EffectSettings.ACTION_REQUEST_SETTINGS.equals(intent.getAction())) return;
      long now = SystemClock.elapsedRealtime();
      if (now - lastReplyAtElapsed < 3_000L) return;
      lastReplyAtElapsed = now;
      String key = context.getSharedPreferences(EffectSettings.SECRETS_PREFS_NAME, Context.MODE_PRIVATE)
          .getString(EffectSettings.KEY_LLM_API_KEY, "");
      EffectSettings settings =
          EffectSettings.loadCached(context).withCategoriesJson(Categories.configJson(context))
              .withLlmApiKey(key == null ? "" : key);
      Intent reply = new Intent(EffectSettings.ACTION_SETTINGS_CHANGED);
      reply.setPackage(EffectSettings.LINE_PACKAGE);
      reply.putExtras(settings.toBundle());
      context.sendBroadcast(reply);
    } catch (Throwable ignored) {}
  }
}
