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
    // Exported for LINE (different uid) only: refuse every other caller so the
    // LLM API key in this cursor cannot be harvested by arbitrary apps.
    // getCallingPackage() is system-verified (a caller cannot spoof another
    // package name); a signature check is impossible because NPatch-repacked
    // LINE is signed differently from this app. The settings app itself reads
    // its own prefs and never queries this provider, so LINE is the only
    // legitimate caller. Only the /settings path exists.
    String caller = getCallingPackage();
    String path = uri == null ? null : uri.getPath();
    if (!EffectSettings.LINE_PACKAGE.equals(caller)
        || (path != null && !path.isEmpty() && !"/settings".equals(path))) {
      return new MatrixCursor(new String[] {EffectSettings.KEY_EFFECT});
    }
    EffectSettings settings =
        context == null ? EffectSettings.defaults() : EffectSettings.loadCached(context);
    MatrixCursor cursor =
        new MatrixCursor(
            new String[] {
              EffectSettings.KEY_EFFECT,
              EffectSettings.KEY_SIZE,
              EffectSettings.KEY_SPEED,
              EffectSettings.KEY_DENSITY,
              EffectSettings.KEY_CHAT_TAGS,
              EffectSettings.KEY_CATEGORIES_JSON,
              EffectSettings.KEY_NATIVE_MERGE,
              EffectSettings.KEY_ANIM_SPEED,
              EffectSettings.KEY_TRANSITION,
              EffectSettings.KEY_MESSAGE_ANIM,
              EffectSettings.KEY_STICKER_SPEED,
              EffectSettings.KEY_FOLDER_SWITCH_ANIM,
              EffectSettings.KEY_BOTTOM_NAV_BOUNCE,
              EffectSettings.KEY_SWIPE_BACK,
              EffectSettings.KEY_GLOBAL_EFFECT,
              EffectSettings.KEY_SHOW_UNREAD_FOLDER,
              EffectSettings.KEY_PAGE_EFFECTS,
              EffectSettings.KEY_TRANSLATE_ENABLED,
              EffectSettings.KEY_TRANSLATE_TARGET,
              EffectSettings.KEY_TRANSLATE_INCOMING_TARGET,
              EffectSettings.KEY_TRANSLATE_OUTGOING_TARGET,
              EffectSettings.KEY_TRANSLATE_ENGINE,
              EffectSettings.KEY_LLM_ENDPOINT,
              EffectSettings.KEY_LLM_MODEL,
              EffectSettings.KEY_LLM_API_KEY,
              EffectSettings.KEY_MATERIAL_YOU
            });
    cursor.addRow(
        new Object[] {
          settings.effect,
          settings.sizePercent,
          settings.speedPercent,
          settings.densityPercent,
          settings.categoriesEnabled ? 1 : 0,
          context == null ? null : Categories.configJson(context),
          settings.nativeMergeEnabled ? 1 : 0,
          settings.animSpeedPercent,
          settings.transitionStyle,
          settings.messageAnim,
          settings.stickerSpeedPercent,
          settings.folderSwitchAnim ? 1 : 0,
          settings.bottomNavBounce ? 1 : 0,
          settings.swipeBack ? 1 : 0,
          settings.globalEffect ? 1 : 0,
          settings.showUnreadFolder ? 1 : 0,
          settings.pageEffectsMask,
          settings.translateEnabled ? 1 : 0,
          settings.translateOutgoingTarget,
          settings.translateIncomingTarget,
          settings.translateOutgoingTarget,
          settings.translateEngine,
          settings.llmEndpoint,
          settings.llmModel,
          // API key lives only in the module app's private prefs; handed to LINE
          // transiently through this cursor/broadcast, never cached there.
          context == null ? ""
              : context.getSharedPreferences(
                      EffectSettings.SECRETS_PREFS_NAME, Context.MODE_PRIVATE)
                  .getString(EffectSettings.KEY_LLM_API_KEY, ""),
          settings.materialYou ? 1 : 0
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
