package tw.yuzhen.sakuraalways;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Answers the overlay's request for the current settings by broadcasting them back to LINE. This
 * is the fallback channel for setups where LINE cannot resolve the settings content provider.
 */
public final class SettingsRequestReceiver extends BroadcastReceiver {

  @Override
  public void onReceive(Context context, Intent intent) {
    EffectSettings settings = EffectSettings.loadCached(context);
    Intent reply = new Intent(EffectSettings.ACTION_SETTINGS_CHANGED);
    reply.setPackage(EffectSettings.LINE_PACKAGE);
    reply.putExtras(settings.toBundle());
    context.sendBroadcast(reply);
  }
}
