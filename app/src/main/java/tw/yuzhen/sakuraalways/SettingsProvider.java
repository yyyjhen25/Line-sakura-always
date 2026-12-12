package tw.yuzhen.sakuraalways;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

/** Read-only provider so the overlay inside LINE can fetch the settings chosen in this app. */
public final class SettingsProvider extends ContentProvider {

  @Override
  public boolean onCreate() {
    return true;
  }

  @Override
  public Cursor query(
      Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
    Context context = getContext();
    EffectSettings settings =
        context == null ? EffectSettings.defaults() : EffectSettings.loadCached(context);
    MatrixCursor cursor =
        new MatrixCursor(
            new String[] {
              EffectSettings.KEY_EFFECT,
              EffectSettings.KEY_SIZE,
              EffectSettings.KEY_SPEED,
              EffectSettings.KEY_DENSITY
            });
    cursor.addRow(
        new Object[] {
          settings.effect, settings.sizePercent, settings.speedPercent, settings.densityPercent
        });
    return cursor;
  }

  @Override
  public String getType(Uri uri) {
    return "vnd.android.cursor.item/vnd.tw.yuzhen.sakuraalways.settings";
  }

  @Override
  public Uri insert(Uri uri, ContentValues values) {
    return null;
  }

  @Override
  public int delete(Uri uri, String selection, String[] selectionArgs) {
    return 0;
  }

  @Override
  public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
    return 0;
  }
}
