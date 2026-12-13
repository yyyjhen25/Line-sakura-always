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
  // Plural aliases for the 0.9.0 effects (same stored values).
  public static final String EFFECT_HEARTS = EFFECT_HEART;
  public static final String EFFECT_STARS = EFFECT_STAR;
  public static final String EFFECT_BUBBLES = EFFECT_BUBBLE;
  public static final String EFFECT_FIREFLIES = EFFECT_FIREFLY;

  /** Picker order; index = effect id (see above). */
  public static final String[] EFFECT_VALUES = {
    EFFECT_SAKURA, EFFECT_SNOW, EFFECT_MAPLE, EFFECT_RAIN, EFFECT_OFF,
    EFFECT_HEART, EFFECT_STAR, EFFECT_BUBBLE, EFFECT_FIREFLY, EFFECT_GINKGO, EFFECT_CONFETTI
  };
  /** Display names matching {@link #EFFECT_VALUES} by index (no emoji; UI may add its own). */
  public static final String[] EFFECT_NAMES = {
    "櫻花", "雪花", "楓葉", "雨滴", "關閉", "愛心", "星星", "泡泡", "螢火蟲", "銀杏", "紙片"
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
      default:
        return null;
    }
  }

  // Animation transition styles (0.6.0).
  public static final String TRANSITION_DEFAULT = "default";
  public static final String TRANSITION_IOS_PUSH = "ios_push";
  public static final String TRANSITION_IOS_ZOOM = "ios_zoom";
  public static final String TRANSITION_NONE = "none";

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
  public static final String KEY_TRANSLATE_ENABLED = "translate_enabled";
  /** Legacy single target (pre-0.8.3); migrated to the outgoing target. */
  public static final String KEY_TRANSLATE_TARGET = "translate_target";
  public static final String KEY_TRANSLATE_INCOMING_TARGET = "translate_incoming_target";
  public static final String KEY_TRANSLATE_OUTGOING_TARGET = "translate_outgoing_target";
  public static final String KEY_TRANSLATE_ENGINE = "translate_engine";
  public static final String KEY_LLM_ENDPOINT = "llm_endpoint";
  public static final String KEY_LLM_MODEL = "llm_model";
  public static final String KEY_LLM_API_KEY = "llm_api_key";
  public static final String KEY_MATERIAL_YOU = "material_you";
  /** Separate module-app-only prefs for the API key; never written to the shared cache. */
  public static final String SECRETS_PREFS_NAME = "sakura_secrets";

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

  // AI translation (0.8.1).
  public static final String ENGINE_GOOGLE = "google";
  public static final String ENGINE_LLM = "llm";
  public static final String TARGET_EN = "en";
  public static final String TARGET_ZH_TW = "zh-TW";
  public static final String TARGET_JA = "ja";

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
  // categories JSON is chunked at 40k x <=64, endpoints/models/keys are short.
  public static final int MAX_CATEGORIES_JSON_CHARS = 4_000_000;
  public static final int MAX_LLM_ENDPOINT_CHARS = 2048;
  public static final int MAX_LLM_MODEL_CHARS = 256;
  public static final int MAX_LLM_API_KEY_CHARS = 512;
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
  public final boolean translateEnabled;
  /** 對方訊息翻譯成 (0.8.3, default 繁體中文). */
  public final String translateIncomingTarget;
  /** 我的輸入翻譯成 (0.8.3, default English). */
  public final String translateOutgoingTarget;
  public final String translateEngine;
  public final String llmEndpoint;
  public final String llmModel;
  /** Transient: transported to LINE by bundle/provider, never saved to the shared cache. */
  public final String llmApiKey;
  /** Material You dynamic color (0.8.4, default off = sakura pink). */
  public final boolean materialYou;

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
        100, TRANSITION_DEFAULT, MESSAGE_DEFAULT, 100, false, false, false);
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
        showUnreadFolder,
        true, TARGET_ZH_TW, TARGET_EN, ENGINE_GOOGLE, "", "", "", false);
  }

  public EffectSettings(
      String effect, int sizePercent, int speedPercent, int densityPercent,
      boolean categoriesEnabled, boolean nativeMergeEnabled, String categoriesJson,
      int animSpeedPercent, String transitionStyle, String messageAnim,
      int stickerSpeedPercent, boolean folderSwitchAnim, boolean bottomNavBounce,
      boolean swipeBack, int pageEffectsMask, boolean showUnreadFolder,
      boolean translateEnabled, String translateIncomingTarget, String translateOutgoingTarget,
      String translateEngine, String llmEndpoint, String llmModel, String llmApiKey,
      boolean materialYou) {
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
    this.transitionStyle = isKnownTransition(transitionStyle) ? transitionStyle
        : TRANSITION_DEFAULT;
    this.messageAnim = isKnownMessageAnim(messageAnim) ? messageAnim : MESSAGE_DEFAULT;
    this.stickerSpeedPercent =
        clamp(stickerSpeedPercent, MIN_STICKER_SPEED, MAX_STICKER_SPEED);
    this.folderSwitchAnim = folderSwitchAnim;
    this.bottomNavBounce = bottomNavBounce;
    this.swipeBack = swipeBack;
    this.pageEffectsMask = pageEffectsMask & PAGE_MASK_ALL;
    this.globalEffect = this.pageEffectsMask == PAGE_MASK_ALL;
    this.showUnreadFolder = showUnreadFolder;
    this.translateEnabled = translateEnabled;
    this.translateIncomingTarget =
        isKnownTarget(translateIncomingTarget) ? translateIncomingTarget : TARGET_ZH_TW;
    this.translateOutgoingTarget =
        isKnownTarget(translateOutgoingTarget) ? translateOutgoingTarget : TARGET_EN;
    this.translateEngine = ENGINE_LLM.equals(translateEngine) ? ENGINE_LLM : ENGINE_GOOGLE;
    this.llmEndpoint = capped(llmEndpoint, MAX_LLM_ENDPOINT_CHARS);
    this.llmModel = capped(llmModel, MAX_LLM_MODEL_CHARS);
    this.llmApiKey = capped(llmApiKey, MAX_LLM_API_KEY_CHARS);
    this.materialYou = materialYou;
  }

  public boolean pageEnabled(int page) {
    return page >= 0 && page < PAGE_COUNT && (pageEffectsMask & (1 << page)) != 0;
  }

  public static boolean isKnownTarget(String target) {
    return TARGET_EN.equals(target) || TARGET_ZH_TW.equals(target) || TARGET_JA.equals(target);
  }

  public static String targetLabel(String target) {
    if (TARGET_ZH_TW.equals(target)) return "繁體中文";
    if (TARGET_JA.equals(target)) return "日本語";
    return "English";
  }

  /** Copy with the categories config attached (settings app side, before transport). */
  public EffectSettings withCategoriesJson(String json) {
    return new EffectSettings(
        effect, sizePercent, speedPercent, densityPercent, categoriesEnabled,
        nativeMergeEnabled, json,
        animSpeedPercent, transitionStyle, messageAnim, stickerSpeedPercent,
        folderSwitchAnim, bottomNavBounce, swipeBack,
        pageEffectsMask, showUnreadFolder,
        translateEnabled, translateIncomingTarget, translateOutgoingTarget,
        translateEngine, llmEndpoint, llmModel,
        llmApiKey, materialYou);
  }

  /**
   * Copy with a different LLM endpoint/model. Used by the broadcast-fallback
   * path in LINE, which must not accept an endpoint from an unauthenticated
   * broadcast (any app can send one; a spoofed endpoint would receive the
   * user's message text on the next explicit translate tap). The endpoint
   * only ever comes from the caller-checked provider or the cache it filled.
   */
  public EffectSettings withLlmEndpointModel(String endpoint, String model) {
    return new EffectSettings(
        effect, sizePercent, speedPercent, densityPercent, categoriesEnabled,
        nativeMergeEnabled, categoriesJson,
        animSpeedPercent, transitionStyle, messageAnim, stickerSpeedPercent,
        folderSwitchAnim, bottomNavBounce, swipeBack,
        pageEffectsMask, showUnreadFolder,
        translateEnabled, translateIncomingTarget, translateOutgoingTarget,
        translateEngine, endpoint, model,
        llmApiKey, materialYou);
  }

  public EffectSettings withLlmApiKey(String key) {
    return new EffectSettings(
        effect, sizePercent, speedPercent, densityPercent, categoriesEnabled,
        nativeMergeEnabled, categoriesJson,
        animSpeedPercent, transitionStyle, messageAnim, stickerSpeedPercent,
        folderSwitchAnim, bottomNavBounce, swipeBack,
        pageEffectsMask, showUnreadFolder,
        translateEnabled, translateIncomingTarget, translateOutgoingTarget,
        translateEngine, llmEndpoint, llmModel,
        key, materialYou);
  }

  public static EffectSettings defaults() {
    // translateEnabled defaults ON (constructor chain), deliberately: the
    // toggle only shows the 🌐 button/chip. Message text is sent nowhere
    // until the user explicitly taps one of them (see Translate); there is
    // no auto-translate path. Turning the toggle off removes both.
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

  /** True when every animation setting is at its stock-LINE default. */
  public boolean animationIsDefault() {
    return animSpeedPercent == 100
        && TRANSITION_DEFAULT.equals(transitionStyle)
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
        && translateEnabled == other.translateEnabled
        && translateIncomingTarget.equals(other.translateIncomingTarget)
        && translateOutgoingTarget.equals(other.translateOutgoingTarget)
        && translateEngine.equals(other.translateEngine)
        && llmEndpoint.equals(other.llmEndpoint)
        && llmModel.equals(other.llmModel)
        && materialYou == other.materialYou;
  }

  public static boolean isKnownEffect(String effect) {
    return normalizeEffect(effect) != null;
  }

  public static boolean isKnownTransition(String style) {
    return TRANSITION_DEFAULT.equals(style)
        || TRANSITION_IOS_PUSH.equals(style)
        || TRANSITION_IOS_ZOOM.equals(style)
        || TRANSITION_NONE.equals(style);
  }

  public static boolean isKnownMessageAnim(String anim) {
    return MESSAGE_DEFAULT.equals(anim)
        || MESSAGE_IOS_BOUNCE.equals(anim)
        || MESSAGE_OFF.equals(anim);
  }

  /** Pre-0.6.3 settings have no swipe-back key: users who already customized the
   *  transition to an iOS style get swipe-back on; stock users stay stock. */
  static boolean swipeBackDefaultFor(String transitionStyle) {
    return TRANSITION_IOS_PUSH.equals(transitionStyle)
        || TRANSITION_IOS_ZOOM.equals(transitionStyle);
  }

  public static EffectSettings fromPreferences(SharedPreferences prefs) {
    return new EffectSettings(
        prefs.getString(KEY_EFFECT, EFFECT_SAKURA),
        prefs.getInt(KEY_SIZE, 100),
        prefs.getInt(KEY_SPEED, 100),
        prefs.getInt(KEY_DENSITY, 100),
        prefs.getBoolean(KEY_CHAT_TAGS, true),
        prefs.getBoolean(KEY_NATIVE_MERGE, true),
        prefs.getString(KEY_CATEGORIES_JSON, null),
        prefs.getInt(KEY_ANIM_SPEED, 100),
        prefs.getString(KEY_TRANSITION, TRANSITION_DEFAULT),
        prefs.getString(KEY_MESSAGE_ANIM, MESSAGE_DEFAULT),
        prefs.getInt(KEY_STICKER_SPEED, 100),
        prefs.getBoolean(KEY_FOLDER_SWITCH_ANIM, false),
        prefs.getBoolean(KEY_BOTTOM_NAV_BOUNCE, false),
        prefs.contains(KEY_SWIPE_BACK)
            ? prefs.getBoolean(KEY_SWIPE_BACK, false)
            : swipeBackDefaultFor(prefs.getString(KEY_TRANSITION, TRANSITION_DEFAULT)),
        pageMaskFrom(prefs.contains(KEY_PAGE_EFFECTS),
            prefs.getInt(KEY_PAGE_EFFECTS, 0), prefs.getBoolean(KEY_GLOBAL_EFFECT, false)),
        prefs.getBoolean(KEY_SHOW_UNREAD_FOLDER, true),
        prefs.getBoolean(KEY_TRANSLATE_ENABLED, true),
        prefs.getString(KEY_TRANSLATE_INCOMING_TARGET, TARGET_ZH_TW),
        prefs.getString(KEY_TRANSLATE_OUTGOING_TARGET,
            prefs.getString(KEY_TRANSLATE_TARGET, TARGET_EN)),
        prefs.getString(KEY_TRANSLATE_ENGINE, ENGINE_GOOGLE),
        prefs.getString(KEY_LLM_ENDPOINT, ""),
        prefs.getString(KEY_LLM_MODEL, ""),
        "", prefs.getBoolean(KEY_MATERIAL_YOU, false));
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
        .putBoolean(KEY_TRANSLATE_ENABLED, translateEnabled)
        .putString(KEY_TRANSLATE_TARGET, translateOutgoingTarget)
        .putString(KEY_TRANSLATE_INCOMING_TARGET, translateIncomingTarget)
        .putString(KEY_TRANSLATE_OUTGOING_TARGET, translateOutgoingTarget)
        .putString(KEY_TRANSLATE_ENGINE, translateEngine)
        .putString(KEY_LLM_ENDPOINT, llmEndpoint)
        .putString(KEY_LLM_MODEL, llmModel)
        .putBoolean(KEY_MATERIAL_YOU, materialYou)
        // llmApiKey deliberately not persisted here: this cache also lives inside LINE.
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
    bundle.putBoolean(KEY_TRANSLATE_ENABLED, translateEnabled);
    bundle.putString(KEY_TRANSLATE_TARGET, translateOutgoingTarget);
    bundle.putString(KEY_TRANSLATE_INCOMING_TARGET, translateIncomingTarget);
    bundle.putString(KEY_TRANSLATE_OUTGOING_TARGET, translateOutgoingTarget);
    bundle.putString(KEY_TRANSLATE_ENGINE, translateEngine);
    bundle.putString(KEY_LLM_ENDPOINT, llmEndpoint);
    bundle.putString(KEY_LLM_MODEL, llmModel);
    bundle.putString(KEY_LLM_API_KEY, llmApiKey);
    bundle.putBoolean(KEY_MATERIAL_YOU, materialYou);
    return bundle;
  }

  public static EffectSettings fromBundle(Bundle bundle) {
    // A legit settings bundle has ~26 keys; reject absurd payloads outright.
    if (bundle == null || bundle.size() > 64 || !bundle.containsKey(KEY_EFFECT)) return null;
    return new EffectSettings(
        bundle.getString(KEY_EFFECT, EFFECT_SAKURA),
        bundle.getInt(KEY_SIZE, 100),
        bundle.getInt(KEY_SPEED, 100),
        bundle.getInt(KEY_DENSITY, 100),
        bundle.getBoolean(KEY_CHAT_TAGS, true),
        bundle.getBoolean(KEY_NATIVE_MERGE, true),
        bundle.getString(KEY_CATEGORIES_JSON),
        bundle.getInt(KEY_ANIM_SPEED, 100),
        bundle.getString(KEY_TRANSITION, TRANSITION_DEFAULT),
        bundle.getString(KEY_MESSAGE_ANIM, MESSAGE_DEFAULT),
        bundle.getInt(KEY_STICKER_SPEED, 100),
        bundle.getBoolean(KEY_FOLDER_SWITCH_ANIM, false),
        bundle.getBoolean(KEY_BOTTOM_NAV_BOUNCE, false),
        bundle.containsKey(KEY_SWIPE_BACK)
            ? bundle.getBoolean(KEY_SWIPE_BACK, false)
            : swipeBackDefaultFor(bundle.getString(KEY_TRANSITION, TRANSITION_DEFAULT)),
        pageMaskFrom(bundle.containsKey(KEY_PAGE_EFFECTS),
            bundle.getInt(KEY_PAGE_EFFECTS, 0), bundle.getBoolean(KEY_GLOBAL_EFFECT, false)),
        bundle.getBoolean(KEY_SHOW_UNREAD_FOLDER, true),
        bundle.getBoolean(KEY_TRANSLATE_ENABLED, true),
        bundle.getString(KEY_TRANSLATE_INCOMING_TARGET, TARGET_ZH_TW),
        bundle.getString(KEY_TRANSLATE_OUTGOING_TARGET,
            bundle.getString(KEY_TRANSLATE_TARGET, TARGET_EN)),
        bundle.getString(KEY_TRANSLATE_ENGINE, ENGINE_GOOGLE),
        bundle.getString(KEY_LLM_ENDPOINT, ""),
        bundle.getString(KEY_LLM_MODEL, ""),
        bundle.getString(KEY_LLM_API_KEY, ""),
        bundle.getBoolean(KEY_MATERIAL_YOU, false));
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
      int translateEnabledIndex = cursor.getColumnIndex(KEY_TRANSLATE_ENABLED);
      int translateTargetIndex = cursor.getColumnIndex(KEY_TRANSLATE_TARGET);
      int translateIncomingIndex = cursor.getColumnIndex(KEY_TRANSLATE_INCOMING_TARGET);
      int translateOutgoingIndex = cursor.getColumnIndex(KEY_TRANSLATE_OUTGOING_TARGET);
      int translateEngineIndex = cursor.getColumnIndex(KEY_TRANSLATE_ENGINE);
      int llmEndpointIndex = cursor.getColumnIndex(KEY_LLM_ENDPOINT);
      int llmModelIndex = cursor.getColumnIndex(KEY_LLM_MODEL);
      int llmApiKeyIndex = cursor.getColumnIndex(KEY_LLM_API_KEY);
      int materialYouIndex = cursor.getColumnIndex(KEY_MATERIAL_YOU);
      return new EffectSettings(
          cursor.getString(cursor.getColumnIndexOrThrow(KEY_EFFECT)),
          cursor.getInt(cursor.getColumnIndexOrThrow(KEY_SIZE)),
          cursor.getInt(cursor.getColumnIndexOrThrow(KEY_SPEED)),
          cursor.getInt(cursor.getColumnIndexOrThrow(KEY_DENSITY)),
          tagsIndex < 0 || cursor.getInt(tagsIndex) != 0,
          nativeMergeIndex < 0 || cursor.getInt(nativeMergeIndex) != 0,
          categoriesIndex < 0 ? null : cursor.getString(categoriesIndex),
          animSpeedIndex < 0 ? 100 : cursor.getInt(animSpeedIndex),
          transitionIndex < 0 ? TRANSITION_DEFAULT : cursor.getString(transitionIndex),
          messageAnimIndex < 0 ? MESSAGE_DEFAULT : cursor.getString(messageAnimIndex),
          stickerSpeedIndex < 0 ? 100 : cursor.getInt(stickerSpeedIndex),
          folderSwitchIndex >= 0 && cursor.getInt(folderSwitchIndex) != 0,
          bottomNavIndex >= 0 && cursor.getInt(bottomNavIndex) != 0,
          swipeBackIndex >= 0
              ? cursor.getInt(swipeBackIndex) != 0
              : swipeBackDefaultFor(
                  transitionIndex < 0 ? TRANSITION_DEFAULT : cursor.getString(transitionIndex)),
          pageMaskFrom(pageEffectsIndex >= 0,
              pageEffectsIndex < 0 ? 0 : cursor.getInt(pageEffectsIndex),
              globalEffectIndex >= 0 && cursor.getInt(globalEffectIndex) != 0),
          showUnreadIndex < 0 || cursor.getInt(showUnreadIndex) != 0,
          translateEnabledIndex < 0 || cursor.getInt(translateEnabledIndex) != 0,
          translateIncomingIndex < 0 ? TARGET_ZH_TW : cursor.getString(translateIncomingIndex),
          translateOutgoingIndex >= 0 ? cursor.getString(translateOutgoingIndex)
              : translateTargetIndex < 0 ? TARGET_EN : cursor.getString(translateTargetIndex),
          translateEngineIndex < 0 ? ENGINE_GOOGLE : cursor.getString(translateEngineIndex),
          llmEndpointIndex < 0 ? "" : cursor.getString(llmEndpointIndex),
          llmModelIndex < 0 ? "" : cursor.getString(llmModelIndex),
          llmApiKeyIndex < 0 ? "" : cursor.getString(llmApiKeyIndex),
          materialYouIndex >= 0 && cursor.getInt(materialYouIndex) != 0);
    } catch (Throwable ignored) {
      return null;
    } finally {
      if (cursor != null) cursor.close();
    }
  }

  private static int clamp(int value, int min, int max) {
    return Math.max(min, Math.min(max, value));
  }

  /** Trimmed value, or "" when null/absurdly long (dropped, not truncated). */
  private static String capped(String value, int maxChars) {
    if (value == null) return "";
    String trimmed = value.trim();
    return trimmed.length() <= maxChars ? trimmed : "";
  }
}
