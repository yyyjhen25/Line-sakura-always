package tw.yuzhen.sakuraalways;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

/**
 * Settings shared between the Sakura Always settings app and the overlay running inside LINE.
 *
 * <p>The settings app owns the source of truth in its own SharedPreferences and exposes it through
 * {@link SettingsProvider}. The LINE process queries that provider on resume, caches the result in
 * LINE's own preferences, and also accepts live updates by broadcast (see {@link SakuraModule}).
 * The broadcast path matters because Android package-visibility rules can, on some setups, stop
 * LINE from resolving another app's content provider.
 */
public final class EffectSettings {

  public static final String EFFECT_SAKURA = "sakura";
  public static final String EFFECT_SNOW = "snow";
  public static final String EFFECT_MAPLE = "maple";
  public static final String EFFECT_RAIN = "rain";
  public static final String EFFECT_OFF = "off";

  public static final String PREFS_NAME = "sakura_settings";
  public static final String KEY_EFFECT = "effect";
  public static final String KEY_SIZE = "size_percent";
  public static final String KEY_SPEED = "speed_percent";
  public static final String KEY_DENSITY = "density_percent";

  public static final String MODULE_PACKAGE = "tw.yuzhen.sakuraalways";
  public static final String LINE_PACKAGE = "jp.naver.line.android";
  public static final String PROVIDER_AUTHORITY = "tw.yuzhen.sakuraalways.settings";
  public static final String ACTION_SETTINGS_CHANGED = "tw.yuzhen.sakuraalways.SETTINGS_CHANGED";
  public static final String ACTION_REQUEST_SETTINGS = "tw.yuzhen.sakuraalways.REQUEST_SETTINGS";

  public static final int MIN_SIZE = 50;
  public static final int MAX_SIZE = 200;
  public static final int MIN_SPEED = 30;
  public static final int MAX_SPEED = 250;
  public static final int MIN_DENSITY = 20;
  public static final int MAX_DENSITY = 250;

  public final String effect;
  public final int sizePercent;
  public final int speedPercent;
  public final int densityPercent;

  public EffectSettings(String effect, int sizePercent, int speedPercent, int densityPercent) {
    this.effect = isKnownEffect(effect) ? effect : EFFECT_SAKURA;
    this.sizePercent = clamp(sizePercent, MIN_SIZE, MAX_SIZE);
    this.speedPercent = clamp(speedPercent, MIN_SPEED, MAX_SPEED);
    this.densityPercent = clamp(densityPercent, MIN_DENSITY, MAX_DENSITY);
  }

  public static EffectSettings defaults() {
    return new EffectSettings(EFFECT_SAKURA, 100, 100, 100);
  }

  public boolean isOff() {
    return EFFECT_OFF.equals(effect);
  }

  public float sizeScale() {
    return sizePercent / 100f;
  }

  public float speedScale() {
    return speedPercent / 100f;
  }

  public float densityScale() {
    return densityPercent / 100f;
  }

  public boolean sameAs(EffectSettings other) {
    return other != null
        && effect.equals(other.effect)
        && sizePercent == other.sizePercent
        && speedPercent == other.speedPercent
        && densityPercent == other.densityPercent;
  }

  public static boolean isKnownEffect(String effect) {
    return EFFECT_SAKURA.equals(effect)
        || EFFECT_SNOW.equals(effect)
        || EFFECT_MAPLE.equals(effect)
        || EFFECT_RAIN.equals(effect)
        || EFFECT_OFF.equals(effect);
  }

  public static EffectSettings fromPreferences(SharedPreferences prefs) {
    return new EffectSettings(
        prefs.getString(KEY_EFFECT, EFFECT_SAKURA),
        prefs.getInt(KEY_SIZE, 100),
        prefs.getInt(KEY_SPEED, 100),
        prefs.getInt(KEY_DENSITY, 100));
  }

  public void saveToPreferences(SharedPreferences prefs) {
    prefs
        .edit()
        .putString(KEY_EFFECT, effect)
        .putInt(KEY_SIZE, sizePercent)
        .putInt(KEY_SPEED, speedPercent)
        .putInt(KEY_DENSITY, densityPercent)
        .apply();
  }

  /** Reads the cache stored in whichever app this code is currently running in. */
  public static EffectSettings loadCached(Context context) {
    return fromPreferences(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE));
  }

  public void saveCached(Context context) {
    saveToPreferences(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE));
  }

  public Bundle toBundle() {
    Bundle bundle = new Bundle();
    bundle.putString(KEY_EFFECT, effect);
    bundle.putInt(KEY_SIZE, sizePercent);
    bundle.putInt(KEY_SPEED, speedPercent);
    bundle.putInt(KEY_DENSITY, densityPercent);
    return bundle;
  }

  public static EffectSettings fromBundle(Bundle bundle) {
    if (bundle == null || !bundle.containsKey(KEY_EFFECT)) return null;
    return new EffectSettings(
        bundle.getString(KEY_EFFECT, EFFECT_SAKURA),
        bundle.getInt(KEY_SIZE, 100),
        bundle.getInt(KEY_SPEED, 100),
        bundle.getInt(KEY_DENSITY, 100));
  }

  /**
   * Asks the settings app for the current values. Returns null when the provider cannot be
   * reached, so the caller can fall back to its cache and the broadcast handshake.
   */
  public static EffectSettings queryProvider(Context context) {
    Cursor cursor = null;
    try {
      Uri uri = Uri.parse("content://" + PROVIDER_AUTHORITY + "/settings");
      cursor = context.getContentResolver().query(uri, null, null, null, null);
      if (cursor == null || !cursor.moveToFirst()) return null;
      return new EffectSettings(
          cursor.getString(cursor.getColumnIndexOrThrow(KEY_EFFECT)),
          cursor.getInt(cursor.getColumnIndexOrThrow(KEY_SIZE)),
          cursor.getInt(cursor.getColumnIndexOrThrow(KEY_SPEED)),
          cursor.getInt(cursor.getColumnIndexOrThrow(KEY_DENSITY)));
    } catch (Throwable ignored) {
      return null;
    } finally {
      if (cursor != null) cursor.close();
    }
  }

  private static int clamp(int value, int min, int max) {
    return Math.max(min, Math.min(max, value));
  }
}
