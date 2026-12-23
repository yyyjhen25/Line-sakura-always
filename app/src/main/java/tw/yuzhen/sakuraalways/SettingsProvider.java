package tw.yuzhen.sakuraalways;

import android.content.ContentProvider;
import android.content.Context;
import android.content.ContentValues;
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
    // Exported for LINE (different uid) only: refuse every other caller so
    // settings cannot be harvested by arbitrary apps.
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
              EffectSettings.KEY_MATERIAL_YOU,
              EffectSettings.KEY_PERF_DIAG,
              EffectSettings.KEY_PERF_GUARD,
              EffectSettings.KEY_ACCENT_COLOR,
              EffectSettings.KEY_AMOLED,
              EffectSettings.KEY_SPRING_STIFFNESS,
              EffectSettings.KEY_SPRING_DAMPING,
              EffectSettings.KEY_TRANSITION_MS,
              EffectSettings.KEY_PARALLAX,
              EffectSettings.KEY_TRANSITION_DEPTH,
              EffectSettings.KEY_RUBBER_BAND,
              EffectSettings.KEY_SWIPE_THRESHOLD,
              EffectSettings.KEY_SWIPE_FLING,
              EffectSettings.KEY_SWIPE_PROJECTION,
              EffectSettings.KEY_EDGE_SHADOW,
              EffectSettings.KEY_STAGGER_MS,
              EffectSettings.KEY_PRESS_DEPTH,
              EffectSettings.KEY_SWITCH_POP,
              EffectSettings.KEY_SEGMENT_ELASTIC,
              EffectSettings.KEY_INDICATOR_RUBBER,
              EffectSettings.KEY_LIST_SCROLL,
              EffectSettings.KEY_LIST_SCROLL_STRENGTH,
              EffectSettings.KEY_SHIMMER,
              EffectSettings.KEY_SHIMMER_SPEED,
              EffectSettings.KEY_BANNER_STYLE,
              EffectSettings.KEY_BANNER_HOLD_MS,
              EffectSettings.KEY_LOADING_STYLE,
              EffectSettings.KEY_HERO_MORPH,
              EffectSettings.KEY_HERO_MORPH_PERCENT,
              EffectSettings.KEY_MESSAGE_BOUNCE,
              EffectSettings.KEY_NAV_BOUNCE,
              EffectSettings.KEY_FOLDER_SLIDE_DP,
              EffectSettings.KEY_FOLDER_FADE,
              EffectSettings.KEY_PARTICLE_SWAY,
              EffectSettings.KEY_PARTICLE_SPIN,
              EffectSettings.KEY_PARTICLE_WIND,
              EffectSettings.KEY_SCROLL_SMOOTH,
              EffectSettings.KEY_SCROLL_FRICTION,
              EffectSettings.KEY_SCROLL_OVERSCROLL,
              EffectSettings.KEY_SCROLL_FRAME_GUARD,
              EffectSettings.KEY_CLICK_ZOOM_START,
              EffectSettings.KEY_CLICK_ZOOM_DIM,
              EffectSettings.KEY_WEATHER_LINK,
              EffectSettings.KEY_WEATHER_CITY,
              EffectSettings.KEY_WEATHER_CODE,
              EffectSettings.KEY_WEATHER_IS_DAY,
              EffectSettings.KEY_WEATHER_PRECIP,
              EffectSettings.KEY_WEATHER_EFFECT,
              EffectSettings.KEY_WEATHER_DENSITY,
              EffectSettings.KEY_WEATHER_SPEED,
              EffectSettings.KEY_WEATHER_FETCHED_AT,
              EffectSettings.KEY_WEATHER_LABEL,
              EffectSettings.KEY_WEATHER_WIND_DIR,
              EffectSettings.KEY_ELASTIC_BUBBLES,
              EffectSettings.KEY_LIQUID_GLASS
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
          settings.materialYou ? 1 : 0,
          settings.perfDiagEnabled ? 1 : 0,
          settings.perfGuardEnabled ? 1 : 0,
          settings.accentColor,
          settings.amoled ? 1 : 0,
          settings.springStiffness,
          settings.springDampingPercent,
          settings.transitionDurationMs,
          settings.parallaxPercent,
          settings.transitionDepthPercent,
          settings.rubberBandPercent,
          settings.swipeThresholdPercent,
          settings.swipeFlingDp,
          settings.swipeProjectionMs,
          settings.edgeShadowPercent,
          settings.staggerMs,
          settings.pressDepthPercent,
          settings.switchPopPercent,
          settings.segmentElasticPercent,
          settings.indicatorRubberPercent,
          settings.listScrollEffect,
          settings.listScrollStrength,
          settings.shimmerEnabled ? 1 : 0,
          settings.shimmerSpeedPercent,
          settings.bannerStyle,
          settings.bannerHoldMs,
          settings.loadingStyle,
          settings.heroMorphEnabled ? 1 : 0,
          settings.heroMorphPercent,
          settings.messageBouncePercent,
          settings.navBouncePercent,
          settings.folderSlideDp,
          settings.folderFadePercent,
          settings.particleSwayPercent,
          settings.particleSpinPercent,
          settings.particleWindPercent,
          settings.scrollSmoothPercent,
          settings.scrollFrictionPercent,
          settings.scrollOverscrollPercent,
          settings.scrollFrameGuard ? 1 : 0,
          settings.clickZoomStartPercent,
          settings.clickZoomDimPercent,
          settings.weatherLinkEnabled ? 1 : 0,
          settings.weatherCity,
          settings.weatherCode,
          settings.weatherIsDay ? 1 : 0,
          settings.weatherPrecipMm,
          settings.weatherEffect,
          settings.weatherDensityPercent,
          settings.weatherSpeedPercent,
          settings.weatherFetchedAt,
          settings.weatherLabel,
          settings.weatherWindDirDeg,
          settings.elasticBubblesEnabled ? 1 : 0,
          settings.liquidGlassEnabled ? 1 : 0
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
