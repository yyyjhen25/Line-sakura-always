package tw.yuzhen.sakuraalways;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

/**
 * Settings shared between the Sakura settings app and the overlay running inside LINE.
 *
 * <p>The settings app owns the source of truth in its own SharedPreferences and exposes it through
 * {@link SettingsProvider}. The LINE process queries that provider on resume, caches the result in
 * LINE's own preferences, and also accepts live updates by broadcast (see {@link SakuraModule}).
 * The broadcast path matters because Android package-visibility rules can, on some setups, stop
 * LINE from resolving another app's content provider.
 *
 * <p>0.6.0 adds animation settings (global speed, iOS-like transitions, message/sticker/folder/
 * bottom-nav animation). They ride the same transport; older settings apps simply lack the
 * columns/keys and every animation value falls back to the LINE default, so upgrading changes
 * nothing until the user opts in on the animation settings page.
 */
public final class EffectSettings {

  // Falling effects. The picker id is the index into EFFECT_VALUES / EFFECT_NAMES:
  // 0 櫻花, 1 雪花, 2 楓葉, 3 雨滴, 4 關閉, then 0.9.0 adds 5 愛心, 6 星星,
  // 7 泡泡, 8 螢火蟲, 9 銀杏, 10 紙片. Ids 0-4 keep their stored string values,
  // so existing preferences migrate unchanged; unknown values fall back to sakura.
  public static final String EFFECT_SAKURA = "sakura";
  public static final String EFFECT_SNOW = "snow";
  public static final String EFFECT_MAPLE = "maple";
  public static final String EFFECT_RAIN = "rain";
  public static final String EFFECT_OFF = "off";
  public static final String EFFECT_HEART = "heart";
  public static final String EFFECT_STAR = "star";
  public static final String EFFECT_BUBBLE = "bubble";
  public static final String EFFECT_FIREFLY = "firefly";
  public static final String EFFECT_GINKGO = "ginkgo";
  public static final String EFFECT_CONFETTI = "confetti";
  // 1.4.0: meteor streaks + twinkling starfield (AMOLED companions).
  public static final String EFFECT_METEOR = "meteor";
  public static final String EFFECT_STARFIELD = "starfield";
  // 1.6.5 weather effects (also manually selectable): warm sun motes, wind-blown
  // leaves, cloud wisps, thunder rain with lightning glow, fog bands, rainbow motes.
  public static final String EFFECT_SUN = "sun";
  public static final String EFFECT_WIND_LEAVES = "wind_leaves";
  public static final String EFFECT_CLOUD = "cloud";
  public static final String EFFECT_THUNDER = "thunder";
  public static final String EFFECT_FOG = "fog";
  public static final String EFFECT_RAINBOW = "rainbow";
  // Plural aliases for the 0.9.0 effects (same stored values).
  public static final String EFFECT_HEARTS = EFFECT_HEART;
  public static final String EFFECT_STARS = EFFECT_STAR;
  public static final String EFFECT_BUBBLES = EFFECT_BUBBLE;
  public static final String EFFECT_FIREFLIES = EFFECT_FIREFLY;

  /** Picker order; index = effect id (see above). */
  public static final String[] EFFECT_VALUES = {
    EFFECT_SAKURA, EFFECT_SNOW, EFFECT_MAPLE, EFFECT_RAIN, EFFECT_OFF,
    EFFECT_HEART, EFFECT_STAR, EFFECT_BUBBLE, EFFECT_FIREFLY, EFFECT_GINKGO, EFFECT_CONFETTI,
    EFFECT_METEOR, EFFECT_STARFIELD,
    EFFECT_SUN, EFFECT_WIND_LEAVES, EFFECT_CLOUD, EFFECT_THUNDER, EFFECT_FOG, EFFECT_RAINBOW
  };
  /** Display names matching {@link #EFFECT_VALUES} by index (no emoji; UI may add its own). */
  public static final String[] EFFECT_NAMES = {
    "櫻花", "雪花", "楓葉", "雨滴", "關閉", "愛心", "星星", "泡泡", "螢火蟲", "銀杏", "紙片",
    "流星", "星空", "晴天太陽", "刮風落葉", "陰天雲絮", "雷雨微光", "霧氣", "彩虹光點"
  };
  public static final int EFFECT_COUNT = EFFECT_VALUES.length;

  /** Effect value for a picker id; out-of-range ids fall back to sakura. */
  public static String effectForId(int id) {
    return id >= 0 && id < EFFECT_VALUES.length ? EFFECT_VALUES[id] : EFFECT_SAKURA;
  }

  /** Picker id for an effect value; unknown values report sakura (0), matching migration. */
  public static int idForEffect(String effect) {
    String normalized = normalizeEffect(effect);
    if (normalized == null) return 0;
    for (int i = 0; i < EFFECT_VALUES.length; i++) {
      if (EFFECT_VALUES[i].equals(normalized)) return i;
    }
    return 0;
  }

  /**
   * Canonical stored value for an effect, accepting plural spellings ("hearts", "stars",
   * "sparkles", "bubbles", "fireflies") so a value written by any picker variant still
   * resolves. Returns null for anything unknown; callers fall back to sakura.
   */
  public static String normalizeEffect(String effect) {
    if (effect == null) return null;
    switch (effect) {
      case EFFECT_SAKURA:
      case EFFECT_SNOW:
      case EFFECT_MAPLE:
      case EFFECT_RAIN:
      case EFFECT_OFF:
      case EFFECT_HEART:
      case EFFECT_STAR:
      case EFFECT_BUBBLE:
      case EFFECT_FIREFLY:
      case EFFECT_GINKGO:
      case EFFECT_CONFETTI:
      case EFFECT_METEOR:
      case EFFECT_STARFIELD:
      case EFFECT_SUN:
      case EFFECT_WIND_LEAVES:
      case EFFECT_CLOUD:
      case EFFECT_THUNDER:
      case EFFECT_FOG:
      case EFFECT_RAINBOW:
        return effect;
      case "hearts":
        return EFFECT_HEART;
      case "stars":
      case "sparkle":
      case "sparkles":
        return EFFECT_STAR;
      case "bubbles":
        return EFFECT_BUBBLE;
      case "fireflies":
        return EFFECT_FIREFLY;
      case "meteors":
      case "shooting_star":
        return EFFECT_METEOR;
      case "star_field":
      case "night_sky":
        return EFFECT_STARFIELD;
      default:
        return null;
    }
  }

  // Screen transition (1.6.9): iOS slide is the only style. The other ten
  // picker styles (系統預設／淡入／縮放淡入／立方體／翻頁／門開／堆疊／
  // 底部彈出／縮放／無動畫) and the hidden legacy ios_zoom / click_zoom
  // values were removed for personal use; any stored or backed-up value
  // normalizes to ios_push, so old prefs/backups migrate silently. Chat
  // enter/exit runs the system-window slide, other screens the decor slide,
  // swipe-back keeps its own gesture (incl. 1.6.7 scrim).
  public static final String TRANSITION_IOS_PUSH = "ios_push";

  /** Canonical style: always iOS slide since 1.6.9. */
  public static String normalizeTransition(String style) {
    return TRANSITION_IOS_PUSH;
  }

  public static String transitionName(String style) {
    return "iOS 滑入";
  }

  // Message appearance animation (0.6.0, experimental).
  public static final String MESSAGE_DEFAULT = "default";
  public static final String MESSAGE_IOS_BOUNCE = "ios_bounce";
  public static final String MESSAGE_OFF = "off";

  public static final String PREFS_NAME = "sakura_settings";
  public static final String KEY_EFFECT = "effect";
  public static final String KEY_SIZE = "size_percent";
  public static final String KEY_SPEED = "speed_percent";
  public static final String KEY_DENSITY = "density_percent";
  public static final String KEY_CHAT_TAGS = "chat_tags_enabled";
  public static final String KEY_CATEGORIES_JSON = "categories_json";
  public static final String KEY_NATIVE_MERGE = "native_merge_enabled";
  public static final String KEY_ANIM_SPEED = "anim_speed_percent";
  public static final String KEY_TRANSITION = "transition_style";
  public static final String KEY_MESSAGE_ANIM = "message_anim";
  public static final String KEY_STICKER_SPEED = "sticker_speed_percent";
  public static final String KEY_FOLDER_SWITCH_ANIM = "folder_switch_anim";
  public static final String KEY_BOTTOM_NAV_BOUNCE = "bottom_nav_bounce";
  public static final String KEY_SWIPE_BACK = "swipe_back";
  public static final String KEY_GLOBAL_EFFECT = "global_effect";
  public static final String KEY_SHOW_UNREAD_FOLDER = "show_unread_folder";
  public static final String KEY_PAGE_EFFECTS = "page_effects_mask";
  public static final String KEY_MATERIAL_YOU = "material_you";
  /** Performance diagnostics (1.0.1, default on, cheap counters only). */
  public static final String KEY_PERF_DIAG = "perf_diag_enabled";
  /** Performance guard (1.0.2, default on): trim/throttle/restart under memory pressure. */
  public static final String KEY_PERF_GUARD = "perf_guard_enabled";
  /** Accent colour override (1.1.0); 0 = sakura default / Material You. */
  public static final String KEY_ACCENT_COLOR = "accent_color";
  /** AMOLED pure-black background (1.4.0, default off). */
  public static final String KEY_AMOLED = "amoled_black";
  // 1.6.5 weather-linked effect. Only the mapped result travels to LINE:
  // code/effect/scales/fetch time/city label. Coordinates never leave the
  // settings app (and only coarse, rounded ones go to Open-Meteo).
  public static final String KEY_WEATHER_LINK = "weather_link_enabled";
  public static final String KEY_WEATHER_CITY = "weather_city";
  public static final String KEY_WEATHER_CODE = "weather_code";
  public static final String KEY_WEATHER_IS_DAY = "weather_is_day";
  public static final String KEY_WEATHER_PRECIP = "weather_precip_mm";
  public static final String KEY_WEATHER_EFFECT = "weather_effect";
  public static final String KEY_WEATHER_DENSITY = "weather_density_percent";
  public static final String KEY_WEATHER_SPEED = "weather_speed_percent";
  public static final String KEY_WEATHER_FETCHED_AT = "weather_fetched_at";
  public static final String KEY_WEATHER_LABEL = "weather_label";
  public static final String KEY_WEATHER_WIND_DIR = "weather_wind_dir_deg";
  /** Elastic message bubbles (1.6.10, default off): spring press/drag feedback. */
  public static final String KEY_ELASTIC_BUBBLES = "elastic_bubbles_enabled";
  /** Liquid Glass bars (1.6.10, default off): translucent capsule overlays. */
  public static final String KEY_LIQUID_GLASS = "liquid_glass_enabled";
  /** Settings-app only: location mode + rounded coarse coords (never transported). */
  public static final String KEY_WEATHER_FOLLOW_LOCATION = "weather_follow_location";
  public static final String KEY_WEATHER_LAT = "weather_lat_rounded";
  public static final String KEY_WEATHER_LON = "weather_lon_rounded";
  /** Weather observation is trusted for 3h; older falls back to manual effect. */
  public static final long WEATHER_MAX_AGE_MS = 3L * 60 * 60 * 1000;

  // ---- 1.5.1 fine-grained motion tuning (iOS-animation concepts, own code) ----
  // Hero = shared-element morph, Gemini = scroll-driven list transforms,
  // SkeletonView/TABAnimated = shimmer, NVActivityIndicatorView = loading
  // styles, TKSwitcher/PinterestSegment = elastic segmented bubble,
  // TKRubberIndicator = rubber tab indicator, NotificationBanner = top
  // banner, GetStream effects = particle sway/spin/wind. No Swift code or
  // libraries are used; every value below is clamped in the constructor and
  // defaults reproduce 1.5.0 behaviour, so old prefs/backups keep working.
  public static final String LIST_SCROLL_NONE = "none";
  public static final String LIST_SCROLL_SCALE = "scale";
  public static final String LIST_SCROLL_FADE = "fade";
  public static final String LIST_SCROLL_TILT = "tilt";
  /** 1.5.2: rows drift against scroll direction (parallax displacement). */
  public static final String LIST_SCROLL_PARALLAX = "parallax";
  public static final String[] LIST_SCROLL_VALUES = {
      LIST_SCROLL_NONE, LIST_SCROLL_SCALE, LIST_SCROLL_FADE, LIST_SCROLL_TILT,
      LIST_SCROLL_PARALLAX};
  public static final String[] LIST_SCROLL_NAMES = {"無", "縮放", "淡出", "傾斜", "視差"};

  public static final String BANNER_NONE = "none";
  public static final String BANNER_SLIDE = "slide";
  public static final String BANNER_FADE = "fade";
  public static final String BANNER_POP = "pop";
  public static final String[] BANNER_VALUES = {
      BANNER_SLIDE, BANNER_FADE, BANNER_POP, BANNER_NONE};
  public static final String[] BANNER_NAMES = {"頂部滑入", "淡入", "彈出", "關閉"};

  public static final String LOADING_DOTS = "dots";
  public static final String LOADING_RING = "ring";
  public static final String LOADING_BARS = "bars";
  public static final String LOADING_NONE = "none";
  public static final String[] LOADING_VALUES = {
      LOADING_DOTS, LOADING_RING, LOADING_BARS, LOADING_NONE};
  public static final String[] LOADING_NAMES = {"圓點", "圓環", "音波條", "關閉"};

  public static final String KEY_SPRING_STIFFNESS = "spring_stiffness";
  public static final String KEY_SPRING_DAMPING = "spring_damping_percent";
  public static final String KEY_TRANSITION_MS = "transition_duration_ms";
  public static final String KEY_PARALLAX = "parallax_percent";
  public static final String KEY_TRANSITION_DEPTH = "transition_depth_percent";
  public static final String KEY_RUBBER_BAND = "rubber_band_percent";
  public static final String KEY_SWIPE_THRESHOLD = "swipe_threshold_percent";
  public static final String KEY_SWIPE_FLING = "swipe_fling_dp";
  public static final String KEY_SWIPE_PROJECTION = "swipe_projection_ms";
  public static final String KEY_EDGE_SHADOW = "edge_shadow_percent";
  public static final String KEY_STAGGER_MS = "stagger_ms";
  public static final String KEY_PRESS_DEPTH = "press_depth_percent";
  public static final String KEY_SWITCH_POP = "switch_pop_percent";
  public static final String KEY_SEGMENT_ELASTIC = "segment_elastic_percent";
  public static final String KEY_INDICATOR_RUBBER = "indicator_rubber_percent";
  public static final String KEY_LIST_SCROLL = "list_scroll_effect";
  public static final String KEY_LIST_SCROLL_STRENGTH = "list_scroll_strength";
  public static final String KEY_SHIMMER = "shimmer_enabled";
  public static final String KEY_SHIMMER_SPEED = "shimmer_speed_percent";
  public static final String KEY_BANNER_STYLE = "banner_style";
  public static final String KEY_BANNER_HOLD_MS = "banner_hold_ms";
  public static final String KEY_LOADING_STYLE = "loading_style";
  public static final String KEY_HERO_MORPH = "hero_morph_enabled";
  public static final String KEY_HERO_MORPH_PERCENT = "hero_morph_percent";
  public static final String KEY_MESSAGE_BOUNCE = "message_bounce_percent";
  public static final String KEY_NAV_BOUNCE = "nav_bounce_percent";
  public static final String KEY_FOLDER_SLIDE_DP = "folder_slide_dp";
  public static final String KEY_FOLDER_FADE = "folder_fade_percent";
  public static final String KEY_PARTICLE_SWAY = "particle_sway_percent";
  public static final String KEY_PARTICLE_SPIN = "particle_spin_percent";
  public static final String KEY_PARTICLE_WIND = "particle_wind_percent";
  // ---- 1.5.2 list-scroll physics + frame guard ----
  // Smooth = lerp follow of the scroll transform (higher = silkier, laggier);
  // friction = glide inertia (100 = stock, higher = longer glide);
  // overscroll = edge rubber strength; frame guard auto-degrades the
  // effect when frames run long so scrolling stays smooth first.
  public static final String KEY_SCROLL_SMOOTH = "scroll_smooth_percent";
  public static final String KEY_SCROLL_FRICTION = "scroll_friction_percent";
  public static final String KEY_SCROLL_OVERSCROLL = "scroll_overscroll_percent";
  public static final String KEY_SCROLL_FRAME_GUARD = "scroll_frame_guard";
  public static final String KEY_CLICK_ZOOM_START = "click_zoom_start_percent";
  public static final String KEY_CLICK_ZOOM_DIM = "click_zoom_dim_percent";

  public static boolean isKnownListScroll(String v) {
    for (String x : LIST_SCROLL_VALUES) if (x.equals(v)) return true;
    return false;
  }
  public static boolean isKnownBanner(String v) {
    for (String x : BANNER_VALUES) if (x.equals(v)) return true;
    return false;
  }
  public static boolean isKnownLoading(String v) {
    for (String x : LOADING_VALUES) if (x.equals(v)) return true;
    return false;
  }

  // Per-page falling-effect toggles (0.8.1), stored as a bitmask.
  public static final int PAGE_UNKNOWN = -1;
  public static final int PAGE_CHAT_ROOM = 0;
  public static final int PAGE_CHAT_LIST = 1;
  public static final int PAGE_HOME = 2;
  public static final int PAGE_VOOM = 3;
  public static final int PAGE_TODAY = 4;
  public static final int PAGE_WALLET = 5;
  public static final int PAGE_OTHER = 6;
  public static final int PAGE_COUNT = 7;
  public static final int PAGE_MASK_ALL = (1 << PAGE_COUNT) - 1;
  public static final String[] PAGE_NAMES =
      {"聊天室", "聊天列表", "主頁", "逛逛/VOOM", "TODAY", "錢包", "其他頁面"};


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
  /** 0 = animations off / instant, 100 = original speed, 200 = twice as fast. */
  public static final int MIN_ANIM_SPEED = 0;
  public static final int MAX_ANIM_SPEED = 200;
  public static final int MIN_STICKER_SPEED = 50;
  public static final int MAX_STICKER_SPEED = 200;

  // IPC payload caps (1.0 audit). The LINE process is a different package and,
  // under NPatch, a different signer, so broadcasts/provider calls cannot be
  // signature-checked; instead every transported value is size-capped here in
  // the constructor, whichever channel (provider cursor, broadcast bundle,
  // prefs cache) it arrived by. Legit values are far below these caps:
  // categories JSON is chunked at 40k x <=64.
  public static final int MAX_CATEGORIES_JSON_CHARS = 4_000_000;
  /** Chunked LINE->app broadcasts: 40k-char chunks, at most 64 of them. */
  public static final int MAX_CHUNK_CHARS = 45_000;
  public static final int MAX_CHUNK_TOTAL = 64;

  /**
   * A chunked-broadcast session id is the sender's epoch-millis timestamp
   * (same device clock on both sides). Reject non-numeric, absurdly old
   * (>24h, e.g. replayed) or future (>10min) sessions; a legit sync is
   * delivered within seconds, and a dropped one re-syncs on the next edit.
   */
  public static boolean isPlausibleChunkSession(String session) {
    if (session == null || session.isEmpty() || session.length() > 20) return false;
    try {
      long ts = Long.parseLong(session);
      long now = System.currentTimeMillis();
      return ts > now - 86_400_000L && ts < now + 600_000L;
    } catch (NumberFormatException e) {
      return false;
    }
  }

  /** Shared structural validation for chunked LINE->app broadcast payloads. */
  public static boolean isPlausibleChunk(String session, int index, int total, String chunk) {
    return isPlausibleChunkSession(session)
        && total > 0 && total <= MAX_CHUNK_TOTAL
        && index >= 0 && index < total
        && chunk != null && chunk.length() <= MAX_CHUNK_CHARS;
  }

  public final String effect;
  public final int sizePercent;
  public final int speedPercent;
  public final int densityPercent;
  public final boolean categoriesEnabled;
  public final boolean nativeMergeEnabled;
  public final String categoriesJson;
  // Animation settings (0.6.0); defaults reproduce stock LINE behavior.
  public final int animSpeedPercent;
  public final String transitionStyle;
  public final String messageAnim;
  public final int stickerSpeedPercent;
  public final boolean folderSwitchAnim;
  public final boolean bottomNavBounce;
  /** Telegram-style left-edge swipe-right-to-go-back in chat (0.6.3). */
  public final boolean swipeBack;
  /** Falling effect on every LINE page, not only chat rooms (0.8.0, default off). */
  public final boolean globalEffect;
  /** Dynamic native folder 未讀 (0.8.0, default on). @我 removed in 0.8.3. */
  public final boolean showUnreadFolder;
  /** Per-page falling toggles bitmask (0.8.1); replaces the single global switch. */
  public final int pageEffectsMask;
  /** Material You dynamic color (0.8.4, default off = sakura pink). */
  public final boolean materialYou;
  public final boolean perfDiagEnabled;
  public final boolean perfGuardEnabled;
  /** Accent override ARGB (1.1.0); 0 keeps sakura / Material You accent. */
  public final int accentColor;
  /** AMOLED pure-black palette for settings app + in-LINE dialogs (1.4.0). */
  public final boolean amoled;
  // 1.6.5 weather link state (mutable so every legacy constructor defaults it
  // off; readers stamp it after construction, copy helpers preserve it).
  public boolean weatherLinkEnabled;
  // 1.6.10 elastic bubbles + Liquid Glass (mutable like weather state so
  // every legacy constructor defaults them off; readers stamp after build).
  public boolean elasticBubblesEnabled;
  public boolean liquidGlassEnabled;
  public String weatherCity = "宜蘭市";
  public int weatherCode = -1;
  public boolean weatherIsDay = true;
  public float weatherPrecipMm;
  public String weatherEffect;
  public int weatherDensityPercent = 100;
  public int weatherSpeedPercent = 100;
  public long weatherFetchedAt;
  public String weatherLabel = "";
  /** Wind direction degrees (from), -1 unknown; drives leaf drift direction. */
  public int weatherWindDirDeg = -1;
  // 1.5.1 fine-grained motion tuning; defaults = 1.5.0 behaviour.
  public final int springStiffness;
  public final int springDampingPercent;
  public final int transitionDurationMs;
  public final int parallaxPercent;
  public final int transitionDepthPercent;
  public final int rubberBandPercent;
  public final int swipeThresholdPercent;
  public final int swipeFlingDp;
  public final int swipeProjectionMs;
  public final int edgeShadowPercent;
  public final int staggerMs;
  public final int pressDepthPercent;
  public final int switchPopPercent;
  public final int segmentElasticPercent;
  public final int indicatorRubberPercent;
  public final String listScrollEffect;
  public final int listScrollStrength;
  public final boolean shimmerEnabled;
  public final int shimmerSpeedPercent;
  public final String bannerStyle;
  public final int bannerHoldMs;
  public final String loadingStyle;
  public final boolean heroMorphEnabled;
  public final int heroMorphPercent;
  public final int messageBouncePercent;
  public final int navBouncePercent;
  public final int folderSlideDp;
  public final int folderFadePercent;
  public final int particleSwayPercent;
  public final int particleSpinPercent;
  public final int particleWindPercent;
  public final int scrollSmoothPercent;
  public final int scrollFrictionPercent;
  public final int scrollOverscrollPercent;
  public final boolean scrollFrameGuard;
  public final int clickZoomStartPercent;
  public final int clickZoomDimPercent;

  public EffectSettings(String effect, int sizePercent, int speedPercent, int densityPercent) {
    this(effect, sizePercent, speedPercent, densityPercent, true, true, null);
  }

  public EffectSettings(
      String effect, int sizePercent, int speedPercent, int densityPercent,
      boolean categoriesEnabled) {
    this(effect, sizePercent, speedPercent, densityPercent, categoriesEnabled, true, null);
  }

  public EffectSettings(
      String effect, int sizePercent, int speedPercent, int densityPercent,
      boolean categoriesEnabled, boolean nativeMergeEnabled) {
    this(effect, sizePercent, speedPercent, densityPercent, categoriesEnabled,
        nativeMergeEnabled, null);
  }

  public EffectSettings(
      String effect, int sizePercent, int speedPercent, int densityPercent,
      boolean categoriesEnabled, boolean nativeMergeEnabled, String categoriesJson) {
    this(effect, sizePercent, speedPercent, densityPercent, categoriesEnabled,
        nativeMergeEnabled, categoriesJson,
        100, TRANSITION_IOS_PUSH, MESSAGE_DEFAULT, 100, false, false, false);
  }

  public EffectSettings(
      String effect, int sizePercent, int speedPercent, int densityPercent,
      boolean categoriesEnabled, boolean nativeMergeEnabled, String categoriesJson,
      int animSpeedPercent, String transitionStyle, String messageAnim,
      int stickerSpeedPercent, boolean folderSwitchAnim, boolean bottomNavBounce,
      boolean swipeBack) {
    this(effect, sizePercent, speedPercent, densityPercent, categoriesEnabled,
        nativeMergeEnabled, categoriesJson, animSpeedPercent, transitionStyle, messageAnim,
        stickerSpeedPercent, folderSwitchAnim, bottomNavBounce, swipeBack,
        false, true);
  }

  public EffectSettings(
      String effect, int sizePercent, int speedPercent, int densityPercent,
      boolean categoriesEnabled, boolean nativeMergeEnabled, String categoriesJson,
      int animSpeedPercent, String transitionStyle, String messageAnim,
      int stickerSpeedPercent, boolean folderSwitchAnim, boolean bottomNavBounce,
      boolean swipeBack, boolean globalEffect, boolean showUnreadFolder) {
    this(effect, sizePercent, speedPercent, densityPercent, categoriesEnabled,
        nativeMergeEnabled, categoriesJson, animSpeedPercent, transitionStyle, messageAnim,
        stickerSpeedPercent, folderSwitchAnim, bottomNavBounce, swipeBack,
        globalEffect ? PAGE_MASK_ALL : (1 << PAGE_CHAT_ROOM),
        showUnreadFolder, false);
  }

  public EffectSettings(
      String effect, int sizePercent, int speedPercent, int densityPercent,
      boolean categoriesEnabled, boolean nativeMergeEnabled, String categoriesJson,
      int animSpeedPercent, String transitionStyle, String messageAnim,
      int stickerSpeedPercent, boolean folderSwitchAnim, boolean bottomNavBounce,
      boolean swipeBack, int pageEffectsMask, boolean showUnreadFolder,
      boolean materialYou) {
    this(effect, sizePercent, speedPercent, densityPercent, categoriesEnabled,
        nativeMergeEnabled, categoriesJson, animSpeedPercent, transitionStyle, messageAnim,
        stickerSpeedPercent, folderSwitchAnim, bottomNavBounce, swipeBack,
        pageEffectsMask, showUnreadFolder, materialYou, true, true);
  }

  public EffectSettings(
      String effect, int sizePercent, int speedPercent, int densityPercent,
      boolean categoriesEnabled, boolean nativeMergeEnabled, String categoriesJson,
      int animSpeedPercent, String transitionStyle, String messageAnim,
      int stickerSpeedPercent, boolean folderSwitchAnim, boolean bottomNavBounce,
      boolean swipeBack, int pageEffectsMask, boolean showUnreadFolder,
      boolean materialYou, boolean perfDiagEnabled) {
    this(effect, sizePercent, speedPercent, densityPercent, categoriesEnabled,
        nativeMergeEnabled, categoriesJson, animSpeedPercent, transitionStyle, messageAnim,
        stickerSpeedPercent, folderSwitchAnim, bottomNavBounce, swipeBack,
        pageEffectsMask, showUnreadFolder, materialYou, perfDiagEnabled, true);
  }

  public EffectSettings(
      String effect, int sizePercent, int speedPercent, int densityPercent,
      boolean categoriesEnabled, boolean nativeMergeEnabled, String categoriesJson,
      int animSpeedPercent, String transitionStyle, String messageAnim,
      int stickerSpeedPercent, boolean folderSwitchAnim, boolean bottomNavBounce,
      boolean swipeBack, int pageEffectsMask, boolean showUnreadFolder,
      boolean materialYou, boolean perfDiagEnabled, boolean perfGuardEnabled) {
    this(effect, sizePercent, speedPercent, densityPercent, categoriesEnabled,
        nativeMergeEnabled, categoriesJson, animSpeedPercent, transitionStyle, messageAnim,
        stickerSpeedPercent, folderSwitchAnim, bottomNavBounce, swipeBack,
        pageEffectsMask, showUnreadFolder, materialYou, perfDiagEnabled,
        perfGuardEnabled, 0);
  }

  public EffectSettings(
      String effect, int sizePercent, int speedPercent, int densityPercent,
      boolean categoriesEnabled, boolean nativeMergeEnabled, String categoriesJson,
      int animSpeedPercent, String transitionStyle, String messageAnim,
      int stickerSpeedPercent, boolean folderSwitchAnim, boolean bottomNavBounce,
      boolean swipeBack, int pageEffectsMask, boolean showUnreadFolder,
      boolean materialYou, boolean perfDiagEnabled, boolean perfGuardEnabled,
      int accentColor) {
    this(effect, sizePercent, speedPercent, densityPercent, categoriesEnabled,
        nativeMergeEnabled, categoriesJson, animSpeedPercent, transitionStyle, messageAnim,
        stickerSpeedPercent, folderSwitchAnim, bottomNavBounce, swipeBack,
        pageEffectsMask, showUnreadFolder, materialYou, perfDiagEnabled,
        perfGuardEnabled, accentColor, false);
  }

  public EffectSettings(
      String effect, int sizePercent, int speedPercent, int densityPercent,
      boolean categoriesEnabled, boolean nativeMergeEnabled, String categoriesJson,
      int animSpeedPercent, String transitionStyle, String messageAnim,
      int stickerSpeedPercent, boolean folderSwitchAnim, boolean bottomNavBounce,
      boolean swipeBack, int pageEffectsMask, boolean showUnreadFolder,
      boolean materialYou, boolean perfDiagEnabled, boolean perfGuardEnabled,
      int accentColor, boolean amoled) {
    this(effect, sizePercent, speedPercent, densityPercent, categoriesEnabled,
        nativeMergeEnabled, categoriesJson, animSpeedPercent, transitionStyle, messageAnim,
        stickerSpeedPercent, folderSwitchAnim, bottomNavBounce, swipeBack,
        pageEffectsMask, showUnreadFolder, materialYou, perfDiagEnabled,
        perfGuardEnabled, accentColor, amoled,
        440, 85, 300, 20, 50, 55, 35, 800, 250, 50,
        26, 50, 50, 50, 50, LIST_SCROLL_NONE, 50, false, 100,
        BANNER_SLIDE, 1800, LOADING_DOTS, false, 50, 50, 50,
        16, 15, 100, 100, 0, 60, 100, 50, true, 30, 40);
  }

  /** 1.5.1 signature; scroll physics defaults apply. */
  public EffectSettings(
      String effect, int sizePercent, int speedPercent, int densityPercent,
      boolean categoriesEnabled, boolean nativeMergeEnabled, String categoriesJson,
      int animSpeedPercent, String transitionStyle, String messageAnim,
      int stickerSpeedPercent, boolean folderSwitchAnim, boolean bottomNavBounce,
      boolean swipeBack, int pageEffectsMask, boolean showUnreadFolder,
      boolean materialYou, boolean perfDiagEnabled, boolean perfGuardEnabled,
      int accentColor, boolean amoled,
      int springStiffness, int springDampingPercent, int transitionDurationMs,
      int parallaxPercent, int transitionDepthPercent, int rubberBandPercent,
      int swipeThresholdPercent, int swipeFlingDp, int swipeProjectionMs,
      int edgeShadowPercent, int staggerMs, int pressDepthPercent,
      int switchPopPercent, int segmentElasticPercent, int indicatorRubberPercent,
      String listScrollEffect, int listScrollStrength, boolean shimmerEnabled,
      int shimmerSpeedPercent, String bannerStyle, int bannerHoldMs,
      String loadingStyle, boolean heroMorphEnabled, int heroMorphPercent,
      int messageBouncePercent, int navBouncePercent, int folderSlideDp,
      int folderFadePercent, int particleSwayPercent, int particleSpinPercent,
      int particleWindPercent) {
    this(effect, sizePercent, speedPercent, densityPercent, categoriesEnabled,
        nativeMergeEnabled, categoriesJson, animSpeedPercent, transitionStyle,
        messageAnim, stickerSpeedPercent, folderSwitchAnim, bottomNavBounce,
        swipeBack, pageEffectsMask, showUnreadFolder, materialYou,
        perfDiagEnabled, perfGuardEnabled, accentColor, amoled,
        springStiffness, springDampingPercent, transitionDurationMs, parallaxPercent,
        transitionDepthPercent, rubberBandPercent, swipeThresholdPercent, swipeFlingDp,
        swipeProjectionMs, edgeShadowPercent, staggerMs, pressDepthPercent,
        switchPopPercent, segmentElasticPercent, indicatorRubberPercent,
        listScrollEffect, listScrollStrength, shimmerEnabled, shimmerSpeedPercent,
        bannerStyle, bannerHoldMs, loadingStyle, heroMorphEnabled, heroMorphPercent,
        messageBouncePercent, navBouncePercent, folderSlideDp, folderFadePercent,
        particleSwayPercent, particleSpinPercent, particleWindPercent,
        60, 100, 50, true, 30, 40);
  }

  public EffectSettings(
      String effect, int sizePercent, int speedPercent, int densityPercent,
      boolean categoriesEnabled, boolean nativeMergeEnabled, String categoriesJson,
      int animSpeedPercent, String transitionStyle, String messageAnim,
      int stickerSpeedPercent, boolean folderSwitchAnim, boolean bottomNavBounce,
      boolean swipeBack, int pageEffectsMask, boolean showUnreadFolder,
      boolean materialYou, boolean perfDiagEnabled, boolean perfGuardEnabled,
      int accentColor, boolean amoled,
      int springStiffness, int springDampingPercent, int transitionDurationMs,
      int parallaxPercent, int transitionDepthPercent, int rubberBandPercent,
      int swipeThresholdPercent, int swipeFlingDp, int swipeProjectionMs,
      int edgeShadowPercent, int staggerMs, int pressDepthPercent,
      int switchPopPercent, int segmentElasticPercent, int indicatorRubberPercent,
      String listScrollEffect, int listScrollStrength, boolean shimmerEnabled,
      int shimmerSpeedPercent, String bannerStyle, int bannerHoldMs,
      String loadingStyle, boolean heroMorphEnabled, int heroMorphPercent,
      int messageBouncePercent, int navBouncePercent, int folderSlideDp,
      int folderFadePercent, int particleSwayPercent, int particleSpinPercent,
      int particleWindPercent, int scrollSmoothPercent, int scrollFrictionPercent,
      int scrollOverscrollPercent, boolean scrollFrameGuard,
      int clickZoomStartPercent, int clickZoomDimPercent) {
    String normalizedEffect = normalizeEffect(effect);
    this.effect = normalizedEffect != null ? normalizedEffect : EFFECT_SAKURA;
    this.sizePercent = clamp(sizePercent, MIN_SIZE, MAX_SIZE);
    this.speedPercent = clamp(speedPercent, MIN_SPEED, MAX_SPEED);
    this.densityPercent = clamp(densityPercent, MIN_DENSITY, MAX_DENSITY);
    this.categoriesEnabled = categoriesEnabled;
    this.nativeMergeEnabled = nativeMergeEnabled;
    // Oversized config JSON is dropped, never truncated (truncation would
    // store corrupt JSON); the last good config stays in charge via LWW.
    this.categoriesJson =
        categoriesJson != null && categoriesJson.length() <= MAX_CATEGORIES_JSON_CHARS
            ? categoriesJson : null;
    this.animSpeedPercent = clamp(animSpeedPercent, MIN_ANIM_SPEED, MAX_ANIM_SPEED);
    this.transitionStyle = normalizeTransition(transitionStyle);
    this.messageAnim = isKnownMessageAnim(messageAnim) ? messageAnim : MESSAGE_DEFAULT;
    this.stickerSpeedPercent =
        clamp(stickerSpeedPercent, MIN_STICKER_SPEED, MAX_STICKER_SPEED);
    this.folderSwitchAnim = folderSwitchAnim;
    this.bottomNavBounce = bottomNavBounce;
    this.swipeBack = swipeBack;
    this.pageEffectsMask = pageEffectsMask & PAGE_MASK_ALL;
    this.globalEffect = this.pageEffectsMask == PAGE_MASK_ALL;
    this.showUnreadFolder = showUnreadFolder;
    this.materialYou = materialYou;
    this.perfDiagEnabled = perfDiagEnabled;
    this.perfGuardEnabled = perfGuardEnabled;
    this.accentColor = accentColor;
    this.amoled = amoled;
    // New 1.5.1 (flash/jank fix on the 1.5.0 base): the abandoned
    // 1.5.1-1.5.3 fine-tuning values are ignored wherever they were stored
    // (prefs, provider, broadcast, backup). Every tuning field is pinned to
    // its 1.5.0 default, list-scroll/shimmer/hero effects are off, so no
    // stored value can reintroduce the complex behaviour or its jank.
    this.springStiffness = 440;
    this.springDampingPercent = 85;
    this.transitionDurationMs = 300;
    this.parallaxPercent = 20;
    this.transitionDepthPercent = 50;
    this.rubberBandPercent = 55;
    this.swipeThresholdPercent = 35;
    this.swipeFlingDp = 800;
    this.swipeProjectionMs = 250;
    this.edgeShadowPercent = 50;
    this.staggerMs = 26;
    this.pressDepthPercent = 50;
    this.switchPopPercent = 50;
    this.segmentElasticPercent = 50;
    this.indicatorRubberPercent = 50;
    this.listScrollEffect = LIST_SCROLL_NONE;
    this.listScrollStrength = 50;
    this.shimmerEnabled = false;
    this.shimmerSpeedPercent = 100;
    this.bannerStyle = BANNER_SLIDE;
    this.bannerHoldMs = 1800;
    this.loadingStyle = LOADING_DOTS;
    this.heroMorphEnabled = false;
    this.heroMorphPercent = 50;
    this.messageBouncePercent = 50;
    this.navBouncePercent = 50;
    this.folderSlideDp = 16;
    this.folderFadePercent = 15;
    this.particleSwayPercent = 100;
    this.particleSpinPercent = 100;
    this.particleWindPercent = 0;
    this.scrollSmoothPercent = 60;
    this.scrollFrictionPercent = 100;
    this.scrollOverscrollPercent = 50;
    this.scrollFrameGuard = true;
    this.clickZoomStartPercent = 30;
    this.clickZoomDimPercent = 40;
  }

  /** Spring response (seconds) from stiffness: omega = sqrt(k). */
  public float springResponse() {
    return (float) (2.0 * Math.PI / Math.sqrt(springStiffness));
  }
  public float springDamping() {
    return springDampingPercent / 100f;
  }

  public boolean pageEnabled(int page) {
    return page >= 0 && page < PAGE_COUNT && (pageEffectsMask & (1 << page)) != 0;
  }


  /** Copy with the categories config attached (settings app side, before transport). */
  public EffectSettings withCategoriesJson(String json) {
    return copyWeatherFrom(new EffectSettings(
        effect, sizePercent, speedPercent, densityPercent, categoriesEnabled,
        nativeMergeEnabled, json,
        animSpeedPercent, transitionStyle, messageAnim, stickerSpeedPercent,
        folderSwitchAnim, bottomNavBounce, swipeBack,
        pageEffectsMask, showUnreadFolder,
        materialYou, perfDiagEnabled, perfGuardEnabled, accentColor, amoled,
        springStiffness, springDampingPercent, transitionDurationMs, parallaxPercent,
        transitionDepthPercent, rubberBandPercent, swipeThresholdPercent, swipeFlingDp,
        swipeProjectionMs, edgeShadowPercent, staggerMs, pressDepthPercent,
        switchPopPercent, segmentElasticPercent, indicatorRubberPercent,
        listScrollEffect, listScrollStrength, shimmerEnabled, shimmerSpeedPercent,
        bannerStyle, bannerHoldMs, loadingStyle, heroMorphEnabled, heroMorphPercent,
        messageBouncePercent, navBouncePercent, folderSlideDp, folderFadePercent,
        particleSwayPercent, particleSpinPercent, particleWindPercent,
        scrollSmoothPercent, scrollFrictionPercent, scrollOverscrollPercent,
        scrollFrameGuard, clickZoomStartPercent, clickZoomDimPercent), this);
  }

  /** Copies weather-link state from {@code other} into this, returns this. */
  public EffectSettings copyWeatherFrom(EffectSettings other) {
    if (other == null) return this;
    weatherLinkEnabled = other.weatherLinkEnabled;
    weatherCity = other.weatherCity;
    weatherCode = other.weatherCode;
    weatherIsDay = other.weatherIsDay;
    weatherPrecipMm = other.weatherPrecipMm;
    weatherEffect = other.weatherEffect;
    weatherDensityPercent = other.weatherDensityPercent;
    weatherSpeedPercent = other.weatherSpeedPercent;
    weatherFetchedAt = other.weatherFetchedAt;
    weatherLabel = other.weatherLabel;
    weatherWindDirDeg = other.weatherWindDirDeg;
    elasticBubblesEnabled = other.elasticBubblesEnabled;
    liquidGlassEnabled = other.liquidGlassEnabled;
    return this;
  }

  private static EffectSettings copyWeatherFrom(EffectSettings target, EffectSettings other) {
    return target.copyWeatherFrom(other);
  }

  /** True when weather link is on and the observation is fresh enough to trust. */
  public boolean weatherFresh() {
    if (!weatherLinkEnabled || weatherFetchedAt <= 0) return false;
    long age = System.currentTimeMillis() - weatherFetchedAt;
    return age >= -600_000L && age <= WEATHER_MAX_AGE_MS
        && normalizeEffect(weatherEffect) != null;
  }

  /**
   * Effect actually rendered: weather-mapped when linked+fresh, else manual.
   * Manual 關閉 stays a master off even with weather link on.
   */
  public String effectiveEffect() {
    if (EFFECT_OFF.equals(effect)) return EFFECT_OFF;
    return weatherFresh() ? normalizeEffect(weatherEffect) : effect;
  }

  /** Diagnostics line; state/code/effect/age only, never coordinates. */
  public String weatherDiagnosticLine() {
    long ageMin = weatherFetchedAt <= 0 ? -1
        : Math.max(0, (System.currentTimeMillis() - weatherFetchedAt) / 60000L);
    String state = !weatherLinkEnabled ? "off"
        : weatherFetchedAt <= 0 ? "no-data"
        : weatherFresh() ? "active" : "stale-fallback";
    return "weather-link: state=" + state + " code=" + weatherCode
        + " day=" + (weatherIsDay ? 1 : 0)
        + " precip=" + weatherPrecipMm + "mm"
        + " effect=" + effectiveEffect()
        + " manual=" + effect
        + " density=" + weatherDensityPercent + "% speed=" + weatherSpeedPercent + "%"
        + " city=" + weatherCity + " ageMin=" + ageMin;
  }

  public static EffectSettings defaults() {
    return new EffectSettings(EFFECT_SAKURA, 100, 100, 100);
  }

  public boolean isOff() {
    return EFFECT_OFF.equals(effectiveEffect());
  }

  public float sizeScale() {
    return sizePercent / 100f;
  }

  public float speedScale() {
    float scale = speedPercent / 100f;
    if (weatherFresh() && !EFFECT_OFF.equals(effect)) {
      scale *= clamp(weatherSpeedPercent, 30, 200) / 100f;
    }
    return scale;
  }

  public float densityScale() {
    float scale = densityPercent / 100f;
    if (weatherFresh() && !EFFECT_OFF.equals(effect)) {
      scale *= clamp(weatherDensityPercent, 20, 250) / 100f;
    }
    return scale;
  }

  /** True when every animation setting is at its stock-LINE default. */
  public boolean animationIsDefault() {
    return animSpeedPercent == 100
        && MESSAGE_DEFAULT.equals(messageAnim)
        && stickerSpeedPercent == 100
        && !folderSwitchAnim
        && !bottomNavBounce
        && !swipeBack;
  }

  public boolean sameAs(EffectSettings other) {
    return other != null
        && effect.equals(other.effect)
        && sizePercent == other.sizePercent
        && speedPercent == other.speedPercent
        && densityPercent == other.densityPercent
        && categoriesEnabled == other.categoriesEnabled
        && nativeMergeEnabled == other.nativeMergeEnabled
        && animSpeedPercent == other.animSpeedPercent
        && transitionStyle.equals(other.transitionStyle)
        && messageAnim.equals(other.messageAnim)
        && stickerSpeedPercent == other.stickerSpeedPercent
        && folderSwitchAnim == other.folderSwitchAnim
        && bottomNavBounce == other.bottomNavBounce
        && swipeBack == other.swipeBack
        && pageEffectsMask == other.pageEffectsMask
        && showUnreadFolder == other.showUnreadFolder
        && materialYou == other.materialYou
        && perfDiagEnabled == other.perfDiagEnabled
        && perfGuardEnabled == other.perfGuardEnabled
        && accentColor == other.accentColor
        && amoled == other.amoled
        && springStiffness == other.springStiffness
        && springDampingPercent == other.springDampingPercent
        && transitionDurationMs == other.transitionDurationMs
        && parallaxPercent == other.parallaxPercent
        && transitionDepthPercent == other.transitionDepthPercent
        && rubberBandPercent == other.rubberBandPercent
        && swipeThresholdPercent == other.swipeThresholdPercent
        && swipeFlingDp == other.swipeFlingDp
        && swipeProjectionMs == other.swipeProjectionMs
        && edgeShadowPercent == other.edgeShadowPercent
        && staggerMs == other.staggerMs
        && pressDepthPercent == other.pressDepthPercent
        && switchPopPercent == other.switchPopPercent
        && segmentElasticPercent == other.segmentElasticPercent
        && indicatorRubberPercent == other.indicatorRubberPercent
        && listScrollEffect.equals(other.listScrollEffect)
        && listScrollStrength == other.listScrollStrength
        && shimmerEnabled == other.shimmerEnabled
        && shimmerSpeedPercent == other.shimmerSpeedPercent
        && bannerStyle.equals(other.bannerStyle)
        && bannerHoldMs == other.bannerHoldMs
        && loadingStyle.equals(other.loadingStyle)
        && heroMorphEnabled == other.heroMorphEnabled
        && heroMorphPercent == other.heroMorphPercent
        && messageBouncePercent == other.messageBouncePercent
        && navBouncePercent == other.navBouncePercent
        && folderSlideDp == other.folderSlideDp
        && folderFadePercent == other.folderFadePercent
        && particleSwayPercent == other.particleSwayPercent
        && particleSpinPercent == other.particleSpinPercent
        && particleWindPercent == other.particleWindPercent
        && scrollSmoothPercent == other.scrollSmoothPercent
        && scrollFrictionPercent == other.scrollFrictionPercent
        && scrollOverscrollPercent == other.scrollOverscrollPercent
        && scrollFrameGuard == other.scrollFrameGuard
        && clickZoomStartPercent == other.clickZoomStartPercent
        && clickZoomDimPercent == other.clickZoomDimPercent
        && elasticBubblesEnabled == other.elasticBubblesEnabled
        && liquidGlassEnabled == other.liquidGlassEnabled
        && weatherLinkEnabled == other.weatherLinkEnabled
        && weatherCode == other.weatherCode
        && weatherFetchedAt == other.weatherFetchedAt
        && java.util.Objects.equals(weatherEffect, other.weatherEffect)
        && java.util.Objects.equals(weatherCity, other.weatherCity);
  }

  public static boolean isKnownEffect(String effect) {
    return normalizeEffect(effect) != null;
  }

  public static boolean isKnownTransition(String style) {
    return TRANSITION_IOS_PUSH.equals(style);
  }

  public static boolean isKnownMessageAnim(String anim) {
    return MESSAGE_DEFAULT.equals(anim)
        || MESSAGE_IOS_BOUNCE.equals(anim)
        || MESSAGE_OFF.equals(anim);
  }

  /** Pre-0.6.3 settings have no swipe-back key; iOS slide is the only
   *  transition since 1.6.9, so the default is on. */
  static boolean swipeBackDefaultFor(String transitionStyle) {
    return true;
  }

  // 1.5.1 tuning tail shared by prefs/bundle/provider readers. Missing
  // keys/columns (old app, old backup) fall back to the 1.5.0 defaults.
  private interface TuningReader {
    int getInt(String key, int fallback);
    boolean getBool(String key, boolean fallback);
    String getString(String key, String fallback);
  }

  private static EffectSettings withTuning(EffectSettings base, TuningReader r) {
    return copyWeatherFrom(new EffectSettings(
        base.effect, base.sizePercent, base.speedPercent, base.densityPercent,
        base.categoriesEnabled, base.nativeMergeEnabled, base.categoriesJson,
        base.animSpeedPercent, base.transitionStyle, base.messageAnim,
        base.stickerSpeedPercent, base.folderSwitchAnim, base.bottomNavBounce,
        base.swipeBack, base.pageEffectsMask, base.showUnreadFolder,
        base.materialYou, base.perfDiagEnabled, base.perfGuardEnabled,
        base.accentColor, base.amoled,
        r.getInt(KEY_SPRING_STIFFNESS, 440), r.getInt(KEY_SPRING_DAMPING, 85),
        r.getInt(KEY_TRANSITION_MS, 300), r.getInt(KEY_PARALLAX, 20),
        r.getInt(KEY_TRANSITION_DEPTH, 50), r.getInt(KEY_RUBBER_BAND, 55),
        r.getInt(KEY_SWIPE_THRESHOLD, 35), r.getInt(KEY_SWIPE_FLING, 800),
        r.getInt(KEY_SWIPE_PROJECTION, 250), r.getInt(KEY_EDGE_SHADOW, 50),
        r.getInt(KEY_STAGGER_MS, 26), r.getInt(KEY_PRESS_DEPTH, 50),
        r.getInt(KEY_SWITCH_POP, 50), r.getInt(KEY_SEGMENT_ELASTIC, 50),
        r.getInt(KEY_INDICATOR_RUBBER, 50),
        r.getString(KEY_LIST_SCROLL, LIST_SCROLL_NONE),
        r.getInt(KEY_LIST_SCROLL_STRENGTH, 50),
        r.getBool(KEY_SHIMMER, false), r.getInt(KEY_SHIMMER_SPEED, 100),
        r.getString(KEY_BANNER_STYLE, BANNER_SLIDE),
        r.getInt(KEY_BANNER_HOLD_MS, 1800),
        r.getString(KEY_LOADING_STYLE, LOADING_DOTS),
        r.getBool(KEY_HERO_MORPH, false), r.getInt(KEY_HERO_MORPH_PERCENT, 50),
        r.getInt(KEY_MESSAGE_BOUNCE, 50), r.getInt(KEY_NAV_BOUNCE, 50),
        r.getInt(KEY_FOLDER_SLIDE_DP, 16), r.getInt(KEY_FOLDER_FADE, 15),
        r.getInt(KEY_PARTICLE_SWAY, 100), r.getInt(KEY_PARTICLE_SPIN, 100),
        r.getInt(KEY_PARTICLE_WIND, 0),
        r.getInt(KEY_SCROLL_SMOOTH, 60), r.getInt(KEY_SCROLL_FRICTION, 100),
        r.getInt(KEY_SCROLL_OVERSCROLL, 50), r.getBool(KEY_SCROLL_FRAME_GUARD, true),
        r.getInt(KEY_CLICK_ZOOM_START, 30), r.getInt(KEY_CLICK_ZOOM_DIM, 40)), base);
  }

  /** Stamps validated weather state onto a freshly built settings object. */
  private static EffectSettings stampWeather(EffectSettings s, boolean enabled, String city,
      int code, boolean isDay, float precip, String effect, int density, int speed,
      long fetchedAt, String label, int windDir) {
    s.weatherLinkEnabled = enabled;
    s.weatherCity = city == null || city.isEmpty() || city.length() > 32 ? "宜蘭市" : city;
    s.weatherCode = code < -1 || code > 99 ? -1 : code;
    s.weatherIsDay = isDay;
    s.weatherPrecipMm = Float.isNaN(precip) ? 0f : Math.max(0f, Math.min(50f, precip));
    s.weatherEffect = normalizeEffect(effect);
    s.weatherDensityPercent = clamp(density, 20, 250);
    s.weatherSpeedPercent = clamp(speed, 30, 200);
    long now = System.currentTimeMillis();
    s.weatherFetchedAt = fetchedAt <= 0 || fetchedAt > now + 600_000L ? 0 : fetchedAt;
    s.weatherLabel = label == null || label.length() > 32 ? "" : label;
    s.weatherWindDirDeg = windDir < 0 || windDir > 360 ? -1 : windDir;
    return s;
  }

  private static EffectSettings stampElasticGlass(EffectSettings s, boolean elastic,
      boolean glass) {
    s.elasticBubblesEnabled = elastic;
    s.liquidGlassEnabled = glass;
    return s;
  }

  public static EffectSettings fromPreferences(SharedPreferences prefs) {
    return stampElasticGlass(withTuning(stampWeather(new EffectSettings(
        prefs.getString(KEY_EFFECT, EFFECT_SAKURA),
        prefs.getInt(KEY_SIZE, 100),
        prefs.getInt(KEY_SPEED, 100),
        prefs.getInt(KEY_DENSITY, 100),
        prefs.getBoolean(KEY_CHAT_TAGS, true),
        prefs.getBoolean(KEY_NATIVE_MERGE, true),
        prefs.getString(KEY_CATEGORIES_JSON, null),
        prefs.getInt(KEY_ANIM_SPEED, 100),
        prefs.getString(KEY_TRANSITION, TRANSITION_IOS_PUSH),
        prefs.getString(KEY_MESSAGE_ANIM, MESSAGE_DEFAULT),
        prefs.getInt(KEY_STICKER_SPEED, 100),
        prefs.getBoolean(KEY_FOLDER_SWITCH_ANIM, false),
        prefs.getBoolean(KEY_BOTTOM_NAV_BOUNCE, false),
        prefs.contains(KEY_SWIPE_BACK)
            ? prefs.getBoolean(KEY_SWIPE_BACK, false)
            : swipeBackDefaultFor(prefs.getString(KEY_TRANSITION, TRANSITION_IOS_PUSH)),
        pageMaskFrom(prefs.contains(KEY_PAGE_EFFECTS),
            prefs.getInt(KEY_PAGE_EFFECTS, 0), prefs.getBoolean(KEY_GLOBAL_EFFECT, false)),
        prefs.getBoolean(KEY_SHOW_UNREAD_FOLDER, true),
        // 1.3.0: legacy translation/LLM preference keys are ignored.
        prefs.getBoolean(KEY_MATERIAL_YOU, false),
        prefs.getBoolean(KEY_PERF_DIAG, true),
        prefs.getBoolean(KEY_PERF_GUARD, true),
        prefs.getInt(KEY_ACCENT_COLOR, 0),
        prefs.getBoolean(KEY_AMOLED, false)),
        prefs.getBoolean(KEY_WEATHER_LINK, false),
        prefs.getString(KEY_WEATHER_CITY, "宜蘭市"),
        prefs.getInt(KEY_WEATHER_CODE, -1),
        prefs.getBoolean(KEY_WEATHER_IS_DAY, true),
        prefs.getFloat(KEY_WEATHER_PRECIP, 0f),
        prefs.getString(KEY_WEATHER_EFFECT, null),
        prefs.getInt(KEY_WEATHER_DENSITY, 100),
        prefs.getInt(KEY_WEATHER_SPEED, 100),
        prefs.getLong(KEY_WEATHER_FETCHED_AT, 0L),
        prefs.getString(KEY_WEATHER_LABEL, ""),
        prefs.getInt(KEY_WEATHER_WIND_DIR, -1)), new TuningReader() {
      public int getInt(String k, int f) { return prefs.getInt(k, f); }
      public boolean getBool(String k, boolean f) { return prefs.getBoolean(k, f); }
      public String getString(String k, String f) { return prefs.getString(k, f); }
    }), prefs.getBoolean(KEY_ELASTIC_BUBBLES, false),
        prefs.getBoolean(KEY_LIQUID_GLASS, false));
  }

  /** Migration: pre-0.8.1 global on -> every page on; global off -> chat room only. */
  static int pageMaskFrom(boolean present, int mask, boolean legacyGlobal) {
    if (present) return mask & PAGE_MASK_ALL;
    return legacyGlobal ? PAGE_MASK_ALL : (1 << PAGE_CHAT_ROOM);
  }

  public void saveToPreferences(SharedPreferences prefs) {
    prefs
        .edit()
        .putString(KEY_EFFECT, effect)
        .putInt(KEY_SIZE, sizePercent)
        .putInt(KEY_SPEED, speedPercent)
        .putInt(KEY_DENSITY, densityPercent)
        .putBoolean(KEY_CHAT_TAGS, categoriesEnabled)
        .putBoolean(KEY_NATIVE_MERGE, nativeMergeEnabled)
        .putString(KEY_CATEGORIES_JSON, categoriesJson)
        .putInt(KEY_ANIM_SPEED, animSpeedPercent)
        .putString(KEY_TRANSITION, transitionStyle)
        .putString(KEY_MESSAGE_ANIM, messageAnim)
        .putInt(KEY_STICKER_SPEED, stickerSpeedPercent)
        .putBoolean(KEY_FOLDER_SWITCH_ANIM, folderSwitchAnim)
        .putBoolean(KEY_BOTTOM_NAV_BOUNCE, bottomNavBounce)
        .putBoolean(KEY_SWIPE_BACK, swipeBack)
        .putBoolean(KEY_GLOBAL_EFFECT, globalEffect)
        .putBoolean(KEY_SHOW_UNREAD_FOLDER, showUnreadFolder)
        .putInt(KEY_PAGE_EFFECTS, pageEffectsMask)
        .putBoolean(KEY_MATERIAL_YOU, materialYou)
        .putBoolean(KEY_PERF_DIAG, perfDiagEnabled)
        .putBoolean(KEY_PERF_GUARD, perfGuardEnabled)
        .putInt(KEY_ACCENT_COLOR, accentColor)
        .putBoolean(KEY_AMOLED, amoled)
        .putInt(KEY_SPRING_STIFFNESS, springStiffness)
        .putInt(KEY_SPRING_DAMPING, springDampingPercent)
        .putInt(KEY_TRANSITION_MS, transitionDurationMs)
        .putInt(KEY_PARALLAX, parallaxPercent)
        .putInt(KEY_TRANSITION_DEPTH, transitionDepthPercent)
        .putInt(KEY_RUBBER_BAND, rubberBandPercent)
        .putInt(KEY_SWIPE_THRESHOLD, swipeThresholdPercent)
        .putInt(KEY_SWIPE_FLING, swipeFlingDp)
        .putInt(KEY_SWIPE_PROJECTION, swipeProjectionMs)
        .putInt(KEY_EDGE_SHADOW, edgeShadowPercent)
        .putInt(KEY_STAGGER_MS, staggerMs)
        .putInt(KEY_PRESS_DEPTH, pressDepthPercent)
        .putInt(KEY_SWITCH_POP, switchPopPercent)
        .putInt(KEY_SEGMENT_ELASTIC, segmentElasticPercent)
        .putInt(KEY_INDICATOR_RUBBER, indicatorRubberPercent)
        .putString(KEY_LIST_SCROLL, listScrollEffect)
        .putInt(KEY_LIST_SCROLL_STRENGTH, listScrollStrength)
        .putBoolean(KEY_SHIMMER, shimmerEnabled)
        .putInt(KEY_SHIMMER_SPEED, shimmerSpeedPercent)
        .putString(KEY_BANNER_STYLE, bannerStyle)
        .putInt(KEY_BANNER_HOLD_MS, bannerHoldMs)
        .putString(KEY_LOADING_STYLE, loadingStyle)
        .putBoolean(KEY_HERO_MORPH, heroMorphEnabled)
        .putInt(KEY_HERO_MORPH_PERCENT, heroMorphPercent)
        .putInt(KEY_MESSAGE_BOUNCE, messageBouncePercent)
        .putInt(KEY_NAV_BOUNCE, navBouncePercent)
        .putInt(KEY_FOLDER_SLIDE_DP, folderSlideDp)
        .putInt(KEY_FOLDER_FADE, folderFadePercent)
        .putInt(KEY_PARTICLE_SWAY, particleSwayPercent)
        .putInt(KEY_PARTICLE_SPIN, particleSpinPercent)
        .putInt(KEY_PARTICLE_WIND, particleWindPercent)
        .putInt(KEY_SCROLL_SMOOTH, scrollSmoothPercent)
        .putInt(KEY_SCROLL_FRICTION, scrollFrictionPercent)
        .putInt(KEY_SCROLL_OVERSCROLL, scrollOverscrollPercent)
        .putBoolean(KEY_SCROLL_FRAME_GUARD, scrollFrameGuard)
        .putInt(KEY_CLICK_ZOOM_START, clickZoomStartPercent)
        .putInt(KEY_CLICK_ZOOM_DIM, clickZoomDimPercent)
        .putBoolean(KEY_WEATHER_LINK, weatherLinkEnabled)
        .putString(KEY_WEATHER_CITY, weatherCity)
        .putInt(KEY_WEATHER_CODE, weatherCode)
        .putBoolean(KEY_WEATHER_IS_DAY, weatherIsDay)
        .putFloat(KEY_WEATHER_PRECIP, weatherPrecipMm)
        .putString(KEY_WEATHER_EFFECT, weatherEffect)
        .putInt(KEY_WEATHER_DENSITY, weatherDensityPercent)
        .putInt(KEY_WEATHER_SPEED, weatherSpeedPercent)
        .putLong(KEY_WEATHER_FETCHED_AT, weatherFetchedAt)
        .putString(KEY_WEATHER_LABEL, weatherLabel)
        .putInt(KEY_WEATHER_WIND_DIR, weatherWindDirDeg)
        .putBoolean(KEY_ELASTIC_BUBBLES, elasticBubblesEnabled)
        .putBoolean(KEY_LIQUID_GLASS, liquidGlassEnabled)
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
    bundle.putBoolean(KEY_CHAT_TAGS, categoriesEnabled);
    bundle.putBoolean(KEY_NATIVE_MERGE, nativeMergeEnabled);
    if (categoriesJson != null) bundle.putString(KEY_CATEGORIES_JSON, categoriesJson);
    bundle.putInt(KEY_ANIM_SPEED, animSpeedPercent);
    bundle.putString(KEY_TRANSITION, transitionStyle);
    bundle.putString(KEY_MESSAGE_ANIM, messageAnim);
    bundle.putInt(KEY_STICKER_SPEED, stickerSpeedPercent);
    bundle.putBoolean(KEY_FOLDER_SWITCH_ANIM, folderSwitchAnim);
    bundle.putBoolean(KEY_BOTTOM_NAV_BOUNCE, bottomNavBounce);
    bundle.putBoolean(KEY_SWIPE_BACK, swipeBack);
    bundle.putBoolean(KEY_GLOBAL_EFFECT, globalEffect);
    bundle.putBoolean(KEY_SHOW_UNREAD_FOLDER, showUnreadFolder);
    bundle.putInt(KEY_PAGE_EFFECTS, pageEffectsMask);
    bundle.putBoolean(KEY_MATERIAL_YOU, materialYou);
    bundle.putBoolean(KEY_PERF_DIAG, perfDiagEnabled);
    bundle.putBoolean(KEY_PERF_GUARD, perfGuardEnabled);
    bundle.putInt(KEY_ACCENT_COLOR, accentColor);
    bundle.putBoolean(KEY_AMOLED, amoled);
    bundle.putInt(KEY_SPRING_STIFFNESS, springStiffness);
    bundle.putInt(KEY_SPRING_DAMPING, springDampingPercent);
    bundle.putInt(KEY_TRANSITION_MS, transitionDurationMs);
    bundle.putInt(KEY_PARALLAX, parallaxPercent);
    bundle.putInt(KEY_TRANSITION_DEPTH, transitionDepthPercent);
    bundle.putInt(KEY_RUBBER_BAND, rubberBandPercent);
    bundle.putInt(KEY_SWIPE_THRESHOLD, swipeThresholdPercent);
    bundle.putInt(KEY_SWIPE_FLING, swipeFlingDp);
    bundle.putInt(KEY_SWIPE_PROJECTION, swipeProjectionMs);
    bundle.putInt(KEY_EDGE_SHADOW, edgeShadowPercent);
    bundle.putInt(KEY_STAGGER_MS, staggerMs);
    bundle.putInt(KEY_PRESS_DEPTH, pressDepthPercent);
    bundle.putInt(KEY_SWITCH_POP, switchPopPercent);
    bundle.putInt(KEY_SEGMENT_ELASTIC, segmentElasticPercent);
    bundle.putInt(KEY_INDICATOR_RUBBER, indicatorRubberPercent);
    bundle.putString(KEY_LIST_SCROLL, listScrollEffect);
    bundle.putInt(KEY_LIST_SCROLL_STRENGTH, listScrollStrength);
    bundle.putBoolean(KEY_SHIMMER, shimmerEnabled);
    bundle.putInt(KEY_SHIMMER_SPEED, shimmerSpeedPercent);
    bundle.putString(KEY_BANNER_STYLE, bannerStyle);
    bundle.putInt(KEY_BANNER_HOLD_MS, bannerHoldMs);
    bundle.putString(KEY_LOADING_STYLE, loadingStyle);
    bundle.putBoolean(KEY_HERO_MORPH, heroMorphEnabled);
    bundle.putInt(KEY_HERO_MORPH_PERCENT, heroMorphPercent);
    bundle.putInt(KEY_MESSAGE_BOUNCE, messageBouncePercent);
    bundle.putInt(KEY_NAV_BOUNCE, navBouncePercent);
    bundle.putInt(KEY_FOLDER_SLIDE_DP, folderSlideDp);
    bundle.putInt(KEY_FOLDER_FADE, folderFadePercent);
    bundle.putInt(KEY_PARTICLE_SWAY, particleSwayPercent);
    bundle.putInt(KEY_PARTICLE_SPIN, particleSpinPercent);
    bundle.putInt(KEY_PARTICLE_WIND, particleWindPercent);
    bundle.putInt(KEY_SCROLL_SMOOTH, scrollSmoothPercent);
    bundle.putInt(KEY_SCROLL_FRICTION, scrollFrictionPercent);
    bundle.putInt(KEY_SCROLL_OVERSCROLL, scrollOverscrollPercent);
    bundle.putBoolean(KEY_SCROLL_FRAME_GUARD, scrollFrameGuard);
    bundle.putInt(KEY_CLICK_ZOOM_START, clickZoomStartPercent);
    bundle.putInt(KEY_CLICK_ZOOM_DIM, clickZoomDimPercent);
    bundle.putBoolean(KEY_WEATHER_LINK, weatherLinkEnabled);
    bundle.putString(KEY_WEATHER_CITY, weatherCity);
    bundle.putInt(KEY_WEATHER_CODE, weatherCode);
    bundle.putBoolean(KEY_WEATHER_IS_DAY, weatherIsDay);
    bundle.putFloat(KEY_WEATHER_PRECIP, weatherPrecipMm);
    if (weatherEffect != null) bundle.putString(KEY_WEATHER_EFFECT, weatherEffect);
    bundle.putInt(KEY_WEATHER_DENSITY, weatherDensityPercent);
    bundle.putInt(KEY_WEATHER_SPEED, weatherSpeedPercent);
    bundle.putLong(KEY_WEATHER_FETCHED_AT, weatherFetchedAt);
    bundle.putString(KEY_WEATHER_LABEL, weatherLabel);
    bundle.putInt(KEY_WEATHER_WIND_DIR, weatherWindDirDeg);
    bundle.putBoolean(KEY_ELASTIC_BUBBLES, elasticBubblesEnabled);
    bundle.putBoolean(KEY_LIQUID_GLASS, liquidGlassEnabled);
    return bundle;
  }

  public static EffectSettings fromBundle(Bundle bundle) {
    // A legit settings bundle has ~26 keys; reject absurd payloads outright.
    if (bundle == null || bundle.size() > 128 || !bundle.containsKey(KEY_EFFECT)) return null;
    return stampElasticGlass(withTuning(stampWeather(new EffectSettings(
        bundle.getString(KEY_EFFECT, EFFECT_SAKURA),
        bundle.getInt(KEY_SIZE, 100),
        bundle.getInt(KEY_SPEED, 100),
        bundle.getInt(KEY_DENSITY, 100),
        bundle.getBoolean(KEY_CHAT_TAGS, true),
        bundle.getBoolean(KEY_NATIVE_MERGE, true),
        bundle.getString(KEY_CATEGORIES_JSON),
        bundle.getInt(KEY_ANIM_SPEED, 100),
        bundle.getString(KEY_TRANSITION, TRANSITION_IOS_PUSH),
        bundle.getString(KEY_MESSAGE_ANIM, MESSAGE_DEFAULT),
        bundle.getInt(KEY_STICKER_SPEED, 100),
        bundle.getBoolean(KEY_FOLDER_SWITCH_ANIM, false),
        bundle.getBoolean(KEY_BOTTOM_NAV_BOUNCE, false),
        bundle.containsKey(KEY_SWIPE_BACK)
            ? bundle.getBoolean(KEY_SWIPE_BACK, false)
            : swipeBackDefaultFor(bundle.getString(KEY_TRANSITION, TRANSITION_IOS_PUSH)),
        pageMaskFrom(bundle.containsKey(KEY_PAGE_EFFECTS),
            bundle.getInt(KEY_PAGE_EFFECTS, 0), bundle.getBoolean(KEY_GLOBAL_EFFECT, false)),
        bundle.getBoolean(KEY_SHOW_UNREAD_FOLDER, true),
        // Legacy translation/LLM bundle keys from older builds are ignored.
        bundle.getBoolean(KEY_MATERIAL_YOU, false),
        bundle.getBoolean(KEY_PERF_DIAG, true),
        bundle.getBoolean(KEY_PERF_GUARD, true),
        bundle.getInt(KEY_ACCENT_COLOR, 0),
        bundle.getBoolean(KEY_AMOLED, false)),
        bundle.getBoolean(KEY_WEATHER_LINK, false),
        bundle.getString(KEY_WEATHER_CITY, "宜蘭市"),
        bundle.getInt(KEY_WEATHER_CODE, -1),
        bundle.getBoolean(KEY_WEATHER_IS_DAY, true),
        bundle.getFloat(KEY_WEATHER_PRECIP, 0f),
        bundle.getString(KEY_WEATHER_EFFECT),
        bundle.getInt(KEY_WEATHER_DENSITY, 100),
        bundle.getInt(KEY_WEATHER_SPEED, 100),
        bundle.getLong(KEY_WEATHER_FETCHED_AT, 0L),
        bundle.getString(KEY_WEATHER_LABEL, ""),
        bundle.getInt(KEY_WEATHER_WIND_DIR, -1)), new TuningReader() {
      public int getInt(String k, int f) { return bundle.getInt(k, f); }
      public boolean getBool(String k, boolean f) { return bundle.getBoolean(k, f); }
      public String getString(String k, String f) { return bundle.getString(k, f); }
    }), bundle.getBoolean(KEY_ELASTIC_BUBBLES, false),
        bundle.getBoolean(KEY_LIQUID_GLASS, false));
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
      // Older settings apps lack newer columns; every missing column defaults to stock
      // behavior (chat tags/native merge on, animation untouched).
      int tagsIndex = cursor.getColumnIndex(KEY_CHAT_TAGS);
      int categoriesIndex = cursor.getColumnIndex(KEY_CATEGORIES_JSON);
      int nativeMergeIndex = cursor.getColumnIndex(KEY_NATIVE_MERGE);
      int animSpeedIndex = cursor.getColumnIndex(KEY_ANIM_SPEED);
      int transitionIndex = cursor.getColumnIndex(KEY_TRANSITION);
      int messageAnimIndex = cursor.getColumnIndex(KEY_MESSAGE_ANIM);
      int stickerSpeedIndex = cursor.getColumnIndex(KEY_STICKER_SPEED);
      int folderSwitchIndex = cursor.getColumnIndex(KEY_FOLDER_SWITCH_ANIM);
      int bottomNavIndex = cursor.getColumnIndex(KEY_BOTTOM_NAV_BOUNCE);
      int swipeBackIndex = cursor.getColumnIndex(KEY_SWIPE_BACK);
      int globalEffectIndex = cursor.getColumnIndex(KEY_GLOBAL_EFFECT);
      int showUnreadIndex = cursor.getColumnIndex(KEY_SHOW_UNREAD_FOLDER);
      int pageEffectsIndex = cursor.getColumnIndex(KEY_PAGE_EFFECTS);
      int materialYouIndex = cursor.getColumnIndex(KEY_MATERIAL_YOU);
      int perfDiagIndex = cursor.getColumnIndex(KEY_PERF_DIAG);
      int perfGuardIndex = cursor.getColumnIndex(KEY_PERF_GUARD);
      int accentIndex = cursor.getColumnIndex(KEY_ACCENT_COLOR);
      int amoledIndex = cursor.getColumnIndex(KEY_AMOLED);
      int wLinkIndex = cursor.getColumnIndex(KEY_WEATHER_LINK);
      int wCityIndex = cursor.getColumnIndex(KEY_WEATHER_CITY);
      int wCodeIndex = cursor.getColumnIndex(KEY_WEATHER_CODE);
      int wDayIndex = cursor.getColumnIndex(KEY_WEATHER_IS_DAY);
      int wPrecipIndex = cursor.getColumnIndex(KEY_WEATHER_PRECIP);
      int wEffectIndex = cursor.getColumnIndex(KEY_WEATHER_EFFECT);
      int wDensityIndex = cursor.getColumnIndex(KEY_WEATHER_DENSITY);
      int wSpeedIndex = cursor.getColumnIndex(KEY_WEATHER_SPEED);
      int wFetchedIndex = cursor.getColumnIndex(KEY_WEATHER_FETCHED_AT);
      int wLabelIndex = cursor.getColumnIndex(KEY_WEATHER_LABEL);
      int wWindDirIndex = cursor.getColumnIndex(KEY_WEATHER_WIND_DIR);
      int elasticIndex = cursor.getColumnIndex(KEY_ELASTIC_BUBBLES);
      int glassIndex = cursor.getColumnIndex(KEY_LIQUID_GLASS);
      final Cursor c = cursor;
      return stampElasticGlass(withTuning(stampWeather(new EffectSettings(
          cursor.getString(cursor.getColumnIndexOrThrow(KEY_EFFECT)),
          cursor.getInt(cursor.getColumnIndexOrThrow(KEY_SIZE)),
          cursor.getInt(cursor.getColumnIndexOrThrow(KEY_SPEED)),
          cursor.getInt(cursor.getColumnIndexOrThrow(KEY_DENSITY)),
          tagsIndex < 0 || cursor.getInt(tagsIndex) != 0,
          nativeMergeIndex < 0 || cursor.getInt(nativeMergeIndex) != 0,
          categoriesIndex < 0 ? null : cursor.getString(categoriesIndex),
          animSpeedIndex < 0 ? 100 : cursor.getInt(animSpeedIndex),
          transitionIndex < 0 ? TRANSITION_IOS_PUSH : cursor.getString(transitionIndex),
          messageAnimIndex < 0 ? MESSAGE_DEFAULT : cursor.getString(messageAnimIndex),
          stickerSpeedIndex < 0 ? 100 : cursor.getInt(stickerSpeedIndex),
          folderSwitchIndex >= 0 && cursor.getInt(folderSwitchIndex) != 0,
          bottomNavIndex >= 0 && cursor.getInt(bottomNavIndex) != 0,
          swipeBackIndex >= 0
              ? cursor.getInt(swipeBackIndex) != 0
              : swipeBackDefaultFor(
                  transitionIndex < 0 ? TRANSITION_IOS_PUSH : cursor.getString(transitionIndex)),
          pageMaskFrom(pageEffectsIndex >= 0,
              pageEffectsIndex < 0 ? 0 : cursor.getInt(pageEffectsIndex),
              globalEffectIndex >= 0 && cursor.getInt(globalEffectIndex) != 0),
          showUnreadIndex < 0 || cursor.getInt(showUnreadIndex) != 0,
          // Legacy translation/LLM provider columns are ignored if present.
          materialYouIndex >= 0 && cursor.getInt(materialYouIndex) != 0,
          perfDiagIndex < 0 || cursor.getInt(perfDiagIndex) != 0,
          perfGuardIndex < 0 || cursor.getInt(perfGuardIndex) != 0,
          accentIndex < 0 ? 0 : cursor.getInt(accentIndex),
          amoledIndex >= 0 && cursor.getInt(amoledIndex) != 0),
          wLinkIndex >= 0 && cursor.getInt(wLinkIndex) != 0,
          wCityIndex < 0 ? "宜蘭市" : cursor.getString(wCityIndex),
          wCodeIndex < 0 ? -1 : cursor.getInt(wCodeIndex),
          wDayIndex < 0 || cursor.getInt(wDayIndex) != 0,
          wPrecipIndex < 0 ? 0f : cursor.getFloat(wPrecipIndex),
          wEffectIndex < 0 ? null : cursor.getString(wEffectIndex),
          wDensityIndex < 0 ? 100 : cursor.getInt(wDensityIndex),
          wSpeedIndex < 0 ? 100 : cursor.getInt(wSpeedIndex),
          wFetchedIndex < 0 ? 0L : cursor.getLong(wFetchedIndex),
          wLabelIndex < 0 ? "" : cursor.getString(wLabelIndex),
          wWindDirIndex < 0 ? -1 : cursor.getInt(wWindDirIndex)), new TuningReader() {
        public int getInt(String k, int f) {
          int i = c.getColumnIndex(k);
          return i < 0 ? f : c.getInt(i);
        }
        public boolean getBool(String k, boolean f) {
          int i = c.getColumnIndex(k);
          return i < 0 ? f : c.getInt(i) != 0;
        }
        public String getString(String k, String f) {
          int i = c.getColumnIndex(k);
          String v = i < 0 ? null : c.getString(i);
          return v == null ? f : v;
        }
      }), elasticIndex >= 0 && cursor.getInt(elasticIndex) != 0,
          glassIndex >= 0 && cursor.getInt(glassIndex) != 0);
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
