package tw.yuzhen.sakuraalways;

import android.app.Activity;
import android.Manifest;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;

/**
 * Sakura settings.
 *
 * <p>Sakura moonlight: deep plum night, petal pink, moon gold spent
 * sparingly (selected-tab dot, version marks, preview crescent). The hero of
 * the app is the live falling preview; everything under it stays quiet —
 * grouped settings in opaque cards, navigation and status as plain list
 * rows, glass reserved for the control layer (floating capsule tab bar
 * 首頁／效果／分類／效能／更多, glass circle to open LINE, detail-page back
 * button). Detail pages （動畫／外觀／診斷／說明） live under 更多 and return
 * to their tab on back (predictive back included). Every setting keeps its
 * previous storage, broadcast and handler wiring.
 */
public final class MainActivity extends Activity {

  // ---- effect picker ids (0.9.0) ---------------------------------------------
  // Picker contract: id = index into EffectSettings.EFFECT_VALUES
  // (0櫻花 1雪花 2楓葉 3雨絲 4關閉 5愛心 6星星 7泡泡 8螢火蟲 9銀杏 10紙片
  //  11流星 12星空);
  // the stored/broadcast value is that string, via EffectSettings.effectForId.
  static final String[] EFFECT_LABELS = {
      "櫻花", "雪花", "楓葉", "雨絲", "關閉",
      "愛心", "星星", "泡泡", "螢火蟲", "銀杏", "紙片", "流星", "星空",
      "晴天太陽", "刮風落葉", "陰天雲絮", "雷雨微光", "霧氣", "彩虹光點"
  };
  static final String[] EFFECT_VALUES = EffectSettings.EFFECT_VALUES;
  /** Per-effect icon tint for picker tiles (sakura theme; readable in dark). */
  private static final int[] EFFECT_TINTS = {
      Color.rgb(232, 98, 143), Color.rgb(110, 168, 216), Color.rgb(216, 110, 52),
      Color.rgb(96, 150, 190), Color.rgb(140, 140, 150),
      Color.rgb(230, 72, 110), Color.rgb(232, 172, 44), Color.rgb(84, 178, 205),
      Color.rgb(168, 190, 60), Color.rgb(222, 178, 52), Color.rgb(150, 104, 220),
      Color.rgb(120, 180, 255), Color.rgb(255, 214, 110),
      Color.rgb(245, 176, 65), Color.rgb(124, 179, 66), Color.rgb(144, 164, 184),
      Color.rgb(92, 107, 192), Color.rgb(176, 190, 197), Color.rgb(240, 98, 146)
  };

  static int effectIdFor(String value) {
    return EffectSettings.idForEffect(value);
  }

  private static int indexOfValue(String[] values, String value) {
    for (int i = 0; i < values.length; i++) {
      if (values[i].equals(value)) return i;
    }
    return 0;
  }

  // ---- tabs & detail pages ----------------------------------------------------
  private static final int TAB_HOME = 0;
  private static final int TAB_EFFECT = 1;
  private static final int TAB_CATEGORY = 2;
  private static final int TAB_PERF = 3;
  private static final int TAB_MORE = 4;
  private static final String[] TAB_LABELS = {"首頁", "效果", "分類", "效能", "更多"};
  private static final int[] TAB_ICONS = {
      UiKit.ICON_HOME, UiKit.ICON_EFFECT, UiKit.ICON_FOLDER,
      UiKit.ICON_PULSE, UiKit.ICON_MORE
  };
  private static final int DETAIL_ANIMATION = 0;
  private static final int DETAIL_APPEARANCE = 1;
  private static final int DETAIL_DIAGNOSTICS = 2;
  private static final int DETAIL_HELP = 3;
  private static final int DETAIL_BACKUP = 4;
  private static final int DETAIL_OTHER = 5;
  private static final int DETAIL_ABOUT = 6;

  // ---- palette (resolved per light/dark + Material You in onCreate) ----------
  private boolean darkMode;
  private boolean materialYou;
  private boolean amoled;
  private int accentColor;
  private boolean perfDiagEnabled = true;
  private boolean perfGuardEnabled = true;
  private TextView perfStatusView;
  private TextView perfResultView;
  private TextView deviceResultView;
  private boolean deviceIncludeUsage = true;
  // 1.0.4 visual dashboard views (效能 tab).
  private PerfDashboard.GaugeView dashGauge;
  private TextView dashBatteryStats;
  private PerfDashboard.UsageBarView dashRamBar;
  private TextView dashRamLabel;
  private PerfDashboard.UsageBarView dashStorageBar;
  private TextView dashStorageLabel;
  private PerfDashboard.UsageBarView dashHeapBar;
  private TextView dashLineStats;
  private PerfDashboard.TrendView dashMemoryTrend;
  private TextView dashMemoryCaption;
  private PerfDashboard.TrendView dashBatteryTrend;
  private TextView dashBatteryCaption;
  private PerfDashboard.HBarView dashTopApps;
  private TextView dashDeviceLine;
  private TextView dashStatusLine;
  private final android.os.Handler dashHandler =
      new android.os.Handler(android.os.Looper.getMainLooper());
  private final Runnable dashAutoRefresh = new Runnable() {
    @Override public void run() {
      if (currentTab == TAB_PERF && currentDetail < 0) {
        refreshDashboard(false);
        dashHandler.postDelayed(this, 2000);
      }
    }
  };
  private boolean rootGranted;
  private TextView rootStatusView;
  private LinearLayout rootActions;
  private PerfDashboard.HBarView rootProcChart;
  private LinearLayout rootProcRows;
  private TextView rootOutputView;
  private ThemeColors theme;
  private int colorBg;
  private int colorSurface;
  private int colorSurfaceVariant;
  private int colorTitle;
  private int colorText;
  private int colorMuted;
  private int colorAccent;
  private int colorOnAccent;
  private int colorPrimaryContainer;
  private int colorOnPrimaryContainer;
  private int colorOutline;

  private void initPalette() {
    theme = ThemeColors.resolve(this, materialYou, accentColor, amoled);
    darkMode = theme.dark;
    colorBg = theme.bg;
    colorSurface = theme.surface;
    colorSurfaceVariant = theme.surfaceVariant;
    colorTitle = theme.title;
    colorText = theme.text;
    colorMuted = theme.muted;
    colorAccent = theme.accent;
    colorOnAccent = theme.onAccent;
    colorPrimaryContainer = theme.primaryContainer;
    colorOnPrimaryContainer = theme.onPrimaryContainer;
    colorOutline = theme.outline;
  }

  // ---- settings state (mirrors EffectSettings; saved/broadcast as before) ----
  private String effect;
  private int sizePercent;
  private int speedPercent;
  private int densityPercent;
  private boolean categoriesEnabled;
  private boolean nativeMergeEnabled;
  private int pageEffectsMask;
  private final Switch[] pageSwitches = new Switch[EffectSettings.PAGE_COUNT];
  private boolean showUnreadFolder;
  // 1.6.5 weather link state (mirrors EffectSettings weather fields).
  private boolean weatherLinkEnabled;
  private boolean weatherFollowLocation;
  private String weatherCity = "宜蘭市";
  private int weatherCode = -1;
  private boolean weatherIsDay = true;
  private float weatherPrecipMm;
  private String weatherEffect;
  private int weatherDensityPercent = 100;
  private int weatherSpeedPercent = 100;
  private long weatherFetchedAt;
  private String weatherLabel = "";
  private int weatherWindDirDeg = -1;
  private double weatherLatRounded = Double.NaN;
  private double weatherLonRounded = Double.NaN;
  private boolean weatherFetching;
  private String weatherStatusNote = "";
  private Switch weatherSwitch;
  private TextView weatherStatusView;
  private TextView weatherCitySummary;
  private TextView weatherModeSummary;
  private Switch unreadFolderSwitch;
  private Switch categoriesSwitch;
  private Switch nativeMergeSwitch;
  private int animSpeedPercent;
  private String transitionStyle;
  private String messageAnim;
  private int stickerSpeedPercent;
  private boolean folderSwitchAnim;
  private boolean bottomNavBounce;
  private boolean swipeBack;
  // 1.6.10 elastic bubbles + Liquid Glass (default off).
  private boolean elasticBubbles;
  private boolean liquidGlass;
  private SeekBar animSpeedSeek;
  private SeekBar stickerSpeedSeek;
  private TextView animSpeedValue;
  private TextView stickerSpeedValue;
  private Switch folderSwitchSwitch;
  private Switch bottomNavSwitch;
  private Switch swipeBackSwitch;
  private Switch elasticBubblesSwitch;
  private Switch liquidGlassSwitch;
  private UiKit.Segmented messageSegmented;
  private FrameLayout animPreviewFrame;
  private TextView animPreviewCard;
  private TextView animPreviewBubble;
  private boolean refreshingAnimUi;
  // 1.5.1 fine-grained motion tuning state (mirrors EffectSettings).
  private int springStiffness, springDampingPercent, transitionDurationMs;
  private int parallaxPercent, transitionDepthPercent, rubberBandPercent;
  private int swipeThresholdPercent, swipeFlingDp, swipeProjectionMs;
  private int edgeShadowPercent, staggerMs, pressDepthPercent;
  private int switchPopPercent, segmentElasticPercent, indicatorRubberPercent;
  private String listScrollEffect;
  private int listScrollStrength, shimmerSpeedPercent, bannerHoldMs;
  private boolean shimmerEnabled, heroMorphEnabled;
  private String bannerStyle, loadingStyle;
  private int heroMorphPercent, messageBouncePercent, navBouncePercent;
  private int folderSlideDp, folderFadePercent;
  private int particleSwayPercent, particleSpinPercent, particleWindPercent;
  // 1.5.2 scroll physics + click-zoom.
  private int scrollSmoothPercent, scrollFrictionPercent, scrollOverscrollPercent;
  private boolean scrollFrameGuard;
  private int clickZoomStartPercent, clickZoomDimPercent;
  private Switch scrollFrameGuardSwitch;
  private boolean syncingMainSliders;
  private boolean advancedExpanded;
  private LinearLayout advancedContainer;
  private TextView advancedChevron;
  // Last tap origin (fractions of window) for click-zoom page swaps.
  private float tapOriginX = 0.5f, tapOriginY = 0.5f;
  private float tapDownX, tapDownY;
  private long tapDownTime;
  private final java.util.Map<String, SeekBar> tuningSeeks = new java.util.HashMap<>();
  private final java.util.Map<String, TextView> tuningValues = new java.util.HashMap<>();
  private UiKit.Segmented listScrollSegmented, bannerSegmented, loadingSegmented;
  private Switch shimmerSwitch, heroMorphSwitch;
  private View shimmerBar, loadingPreview, topBanner;
  private android.animation.ValueAnimator shimmerAnimator, loadingAnimator;
  private FrameLayout rootFrame;
  private Categories.Config config;
  private String selectedCategoryId;
  private View onboardingCard;
  private final List<View> presetTiles = new ArrayList<>();
  private LinearLayout categoryChipRow;
  private LinearLayout chatChecklist;
  private EditText chatSearch;
  private TextView syncStatus;
  private TextView probeResultView;
  // 1.6.9 hook health lights (diagnostics page top card).
  private LinearLayout healthRows;
  private TextView healthSummaryView;

  private final List<SakuraView> previews = new ArrayList<>();
  private final List<View> effectTiles = new ArrayList<>();
  private final List<UiKit.IconView> effectTileIcons = new ArrayList<>();
  private final List<TextView> effectTileLabels = new ArrayList<>();
  private SeekBar sizeSeek;
  private SeekBar speedSeek;
  private SeekBar densitySeek;
  private TextView sizeValue;
  private TextView speedValue;
  private TextView densityValue;
  private final List<TextView> effectHeroChips = new ArrayList<>();

  // Live status summaries (home status card + 更多 rows).
  private TextView homeEffectValue;
  private TextView homeCategoryValue;
  private TextView homeAnimValue;
  private TextView homeEffectChip;
  private TextView homeCategoryChip;
  private TextView homeAnimChip;
  private TextView homeStatEffect;
  private TextView homeStatCategories;
  private boolean floatingGlass;
  private TextView homeAppearanceValue;
  private TextView homeDiagValue;
  private TextView moreAnimSummary;
  private TextView moreAppearanceSummary;
  private TextView moreDiagSummary;

  // ---- navigation state --------------------------------------------------------
  private FrameLayout contentHost;
  private LinearLayout bottomBar;
  private UiKit.GlassTabBar tabBar;
  private final View[] tabPages = new View[TAB_LABELS.length];
  private final View[] detailPages = new View[7];
  private int currentTab = TAB_HOME;
  private int currentDetail = -1;
  private int detailReturnTab = TAB_MORE;

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);

    EffectSettings saved = EffectSettings.loadCached(this);
    effect = saved.effect;
    sizePercent = saved.sizePercent;
    speedPercent = saved.speedPercent;
    densityPercent = saved.densityPercent;
    categoriesEnabled = saved.categoriesEnabled;
    nativeMergeEnabled = saved.nativeMergeEnabled;
    pageEffectsMask = saved.pageEffectsMask;
    // 1.3.0 removed translation; clear any legacy secret left by older builds.
    getSharedPreferences("sakura_secrets", MODE_PRIVATE).edit().clear().apply();
    showUnreadFolder = saved.showUnreadFolder;
    materialYou = saved.materialYou;
    amoled = saved.amoled;
    accentColor = saved.accentColor;
    perfDiagEnabled = saved.perfDiagEnabled;
    perfGuardEnabled = saved.perfGuardEnabled;
    animSpeedPercent = saved.animSpeedPercent;
    transitionStyle = saved.transitionStyle;
    messageAnim = saved.messageAnim;
    stickerSpeedPercent = saved.stickerSpeedPercent;
    folderSwitchAnim = saved.folderSwitchAnim;
    bottomNavBounce = saved.bottomNavBounce;
    swipeBack = saved.swipeBack;
    elasticBubbles = saved.elasticBubblesEnabled;
    liquidGlass = saved.liquidGlassEnabled;
    weatherLinkEnabled = saved.weatherLinkEnabled;
    weatherCity = saved.weatherCity;
    weatherCode = saved.weatherCode;
    weatherIsDay = saved.weatherIsDay;
    weatherPrecipMm = saved.weatherPrecipMm;
    weatherEffect = saved.weatherEffect;
    weatherDensityPercent = saved.weatherDensityPercent;
    weatherSpeedPercent = saved.weatherSpeedPercent;
    weatherFetchedAt = saved.weatherFetchedAt;
    weatherLabel = saved.weatherLabel;
    weatherWindDirDeg = saved.weatherWindDirDeg;
    android.content.SharedPreferences weatherPrefs =
        getSharedPreferences(EffectSettings.PREFS_NAME, MODE_PRIVATE);
    weatherFollowLocation = weatherPrefs.getBoolean(
        EffectSettings.KEY_WEATHER_FOLLOW_LOCATION, false);
    weatherLatRounded = weatherPrefs.getFloat(EffectSettings.KEY_WEATHER_LAT, Float.NaN);
    weatherLonRounded = weatherPrefs.getFloat(EffectSettings.KEY_WEATHER_LON, Float.NaN);
    loadTuningFrom(saved);
    floatingGlass = getSharedPreferences("sakura_ui", MODE_PRIVATE)
        .getBoolean("floating_glass", false);
    config = Categories.loadConfig(this);
    if (!config.categories.isEmpty()) selectedCategoryId = config.categories.get(0).id;

    initPalette();
    getWindow().setStatusBarColor(colorBg);
    getWindow().setNavigationBarColor(colorBg);
    if (android.os.Build.VERSION.SDK_INT >= 30) {
      android.view.WindowInsetsController controller =
          getWindow().getDecorView().getWindowInsetsController();
      if (controller != null) {
        int appearance = darkMode ? 0
            : android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        controller.setSystemBarsAppearance(appearance,
            android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
      }
    }

    tabPages[TAB_HOME] = buildHomePage();
    tabPages[TAB_EFFECT] = buildEffectPage();
    tabPages[TAB_CATEGORY] = buildCategoryPage();
    tabPages[TAB_PERF] = buildPerfPage();
    tabPages[TAB_MORE] = buildMorePage();
    detailPages[DETAIL_ANIMATION] = buildAnimationDetailPage();
    detailPages[DETAIL_APPEARANCE] = buildAppearanceDetailPage();
    detailPages[DETAIL_DIAGNOSTICS] = buildDiagnosticsDetailPage();
    detailPages[DETAIL_HELP] = buildHelpDetailPage();
    detailPages[DETAIL_BACKUP] = buildBackupDetailPage();
    detailPages[DETAIL_OTHER] = buildOtherDetailPage();
    detailPages[DETAIL_ABOUT] = buildAboutDetailPage();

    setContentView(buildRoot());

    // Predictive back (targetSdk 35): legacy onBackPressed may not fire.
    if (android.os.Build.VERSION.SDK_INT >= 33) {
      getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
          android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
          () -> {
            if (currentDetail >= 0) showTab(detailReturnTab, true);
            else if (currentTab != TAB_HOME) showTab(TAB_HOME, true);
            else finish();
          });
    }

    // Restore position after recreate() (Material You toggle) or a legacy
    // "page" extra from the pre-0.9.0 list menu.
    int startTab = getIntent() != null ? getIntent().getIntExtra("tab", TAB_HOME) : TAB_HOME;
    int startDetail = getIntent() != null ? getIntent().getIntExtra("detail", -1) : -1;
    if (getIntent() != null && getIntent().hasExtra("page")) {
      switch (getIntent().getIntExtra("page", -1)) {
        case 0: startTab = TAB_EFFECT; break;
        case 1: startTab = TAB_CATEGORY; break;
        case 2: startTab = TAB_MORE; startDetail = DETAIL_ANIMATION; break;
        case 3: startTab = TAB_HOME; break; // legacy translation page removed in 1.3.0
        case 4: startTab = TAB_MORE; startDetail = DETAIL_DIAGNOSTICS; break;
        case 5: startTab = TAB_MORE; startDetail = DETAIL_HELP; break;
        case 6: startTab = TAB_MORE; startDetail = DETAIL_APPEARANCE; break;
        case 7: startTab = TAB_PERF; break;
        default: break;
      }
    }
    currentTab = Math.max(0, Math.min(TAB_LABELS.length - 1, startTab));
    tabBar.setSelected(currentTab, false);
    if (startDetail >= 0 && startDetail < detailPages.length) {
      showDetail(startDetail, currentTab, false);
    } else {
      showTab(currentTab, false);
    }

    refreshEffectTiles();
    applySettings(false);
  }

  private void loadTuningFrom(EffectSettings s) {
    springStiffness = s.springStiffness;
    springDampingPercent = s.springDampingPercent;
    transitionDurationMs = s.transitionDurationMs;
    parallaxPercent = s.parallaxPercent;
    transitionDepthPercent = s.transitionDepthPercent;
    rubberBandPercent = s.rubberBandPercent;
    swipeThresholdPercent = s.swipeThresholdPercent;
    swipeFlingDp = s.swipeFlingDp;
    swipeProjectionMs = s.swipeProjectionMs;
    edgeShadowPercent = s.edgeShadowPercent;
    staggerMs = s.staggerMs;
    pressDepthPercent = s.pressDepthPercent;
    switchPopPercent = s.switchPopPercent;
    segmentElasticPercent = s.segmentElasticPercent;
    indicatorRubberPercent = s.indicatorRubberPercent;
    listScrollEffect = s.listScrollEffect;
    listScrollStrength = s.listScrollStrength;
    shimmerEnabled = s.shimmerEnabled;
    shimmerSpeedPercent = s.shimmerSpeedPercent;
    bannerStyle = s.bannerStyle;
    bannerHoldMs = s.bannerHoldMs;
    loadingStyle = s.loadingStyle;
    heroMorphEnabled = s.heroMorphEnabled;
    heroMorphPercent = s.heroMorphPercent;
    messageBouncePercent = s.messageBouncePercent;
    navBouncePercent = s.navBouncePercent;
    folderSlideDp = s.folderSlideDp;
    folderFadePercent = s.folderFadePercent;
    particleSwayPercent = s.particleSwayPercent;
    particleSpinPercent = s.particleSpinPercent;
    particleWindPercent = s.particleWindPercent;
    scrollSmoothPercent = s.scrollSmoothPercent;
    scrollFrictionPercent = s.scrollFrictionPercent;
    scrollOverscrollPercent = s.scrollOverscrollPercent;
    scrollFrameGuard = s.scrollFrameGuard;
    clickZoomStartPercent = s.clickZoomStartPercent;
    clickZoomDimPercent = s.clickZoomDimPercent;
    Motion.configure(s);
  }

  private EffectSettings currentSettings() {
    EffectSettings settings = new EffectSettings(effect, sizePercent, speedPercent, densityPercent,
        categoriesEnabled, nativeMergeEnabled, null,
        animSpeedPercent, transitionStyle, messageAnim, stickerSpeedPercent,
        folderSwitchAnim, bottomNavBounce, swipeBack,
        pageEffectsMask, showUnreadFolder,
        materialYou, perfDiagEnabled, perfGuardEnabled,
        accentColor, amoled,
        springStiffness, springDampingPercent, transitionDurationMs, parallaxPercent,
        transitionDepthPercent, rubberBandPercent, swipeThresholdPercent, swipeFlingDp,
        swipeProjectionMs, edgeShadowPercent, staggerMs, pressDepthPercent,
        switchPopPercent, segmentElasticPercent, indicatorRubberPercent,
        listScrollEffect, listScrollStrength, shimmerEnabled, shimmerSpeedPercent,
        bannerStyle, bannerHoldMs, loadingStyle, heroMorphEnabled, heroMorphPercent,
        messageBouncePercent, navBouncePercent, folderSlideDp, folderFadePercent,
        particleSwayPercent, particleSpinPercent, particleWindPercent,
        scrollSmoothPercent, scrollFrictionPercent, scrollOverscrollPercent,
        scrollFrameGuard, clickZoomStartPercent, clickZoomDimPercent);
    settings.weatherLinkEnabled = weatherLinkEnabled;
    settings.weatherCity = weatherCity;
    settings.weatherCode = weatherCode;
    settings.weatherIsDay = weatherIsDay;
    settings.weatherPrecipMm = weatherPrecipMm;
    settings.weatherEffect = weatherEffect;
    settings.weatherDensityPercent = weatherDensityPercent;
    settings.weatherSpeedPercent = weatherSpeedPercent;
    settings.weatherFetchedAt = weatherFetchedAt;
    settings.weatherLabel = weatherLabel;
    settings.weatherWindDirDeg = weatherWindDirDeg;
    settings.elasticBubblesEnabled = elasticBubbles;
    settings.liquidGlassEnabled = liquidGlass;
    return settings;
  }

  @Override
  public void onBackPressed() {
    if (currentDetail >= 0) {
      showTab(detailReturnTab, true);
    } else if (currentTab != TAB_HOME) {
      showTab(TAB_HOME, true);
    } else {
      super.onBackPressed();
    }
  }

  // ---- root scaffold: backdrop, scrolling content, floating glass controls ---

  private View buildRoot() {
    FrameLayout root = new FrameLayout(this);
    rootFrame = root;
    // NPatch-clean backdrop: one flat neutral, no decorative wash.
    root.setBackgroundColor(colorBg);

    contentHost = new FrameLayout(this);
    root.addView(contentHost, new FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

    bottomBar = buildBottomBar();
    bottomBar.setVisibility(floatingGlass ? View.VISIBLE : View.GONE);
    FrameLayout.LayoutParams barParams = new FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
    barParams.gravity = Gravity.BOTTOM;
    if (floatingGlass) barParams.setMargins(dp(16), 0, dp(16), dp(16));
    root.addView(bottomBar, barParams);

    // Edge-to-edge (targetSdk 35): keep content clear of the status bar and
    // lift the floating bar above the gesture/nav inset; page scroll views
    // carry enough bottom padding to slide under the glass.
    root.setOnApplyWindowInsetsListener((view, insets) -> {
      contentHost.setPadding(0, insets.getSystemWindowInsetTop(), 0, 0);
      FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) bottomBar.getLayoutParams();
      params.bottomMargin = (floatingGlass ? dp(16) : 0)
          + insets.getSystemWindowInsetBottom();
      bottomBar.setLayoutParams(params);
      return insets;
    });
    return root;
  }

  private GradientDrawable backdropGradient() {
    return new GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        new int[] {
          colorBg,
          ThemeColors.withAlpha(colorPrimaryContainer, darkMode ? 88 : 104),
          ThemeColors.withAlpha(colorAccent, darkMode ? 30 : 24),
          colorBg
        });
  }

  /** Floating capsule tab bar + separate glass circle 開啟 LINE button. */
  private LinearLayout buildBottomBar() {
    LinearLayout bar = new LinearLayout(this);
    bar.setOrientation(LinearLayout.HORIZONTAL);
    bar.setGravity(Gravity.BOTTOM);
    if (!floatingGlass) {
      bar.setBackgroundColor(colorBg);
      bar.setPadding(dp(8), dp(4), dp(8), dp(4));
      bar.setElevation(dp(8));
    }

    tabBar = new UiKit.GlassTabBar(this, theme, TAB_LABELS, TAB_ICONS, floatingGlass);
    tabBar.setListener(index -> showTab(index, true));
    bar.addView(tabBar, new LinearLayout.LayoutParams(0, dp(64), 1f));

    View spacer = new View(this);
    bar.addView(spacer, new LinearLayout.LayoutParams(dp(floatingGlass ? 12 : 2), dp(64)));

    // Glass circle: chat glyph + LINE caption, accent-tinted glass.
    LinearLayout lineButton = new LinearLayout(this);
    lineButton.setOrientation(LinearLayout.VERTICAL);
    lineButton.setGravity(Gravity.CENTER);
    if (floatingGlass) {
      lineButton.setBackground(new UiKit.GlassDrawable(colorAccent, theme, dp(32), this));
      lineButton.setElevation(dp(14));
      UiKit.capsuleOutline(lineButton, dp(32));
    }
    lineButton.setClickable(true);
    lineButton.setContentDescription("開啟 LINE 看效果");
    UiKit.IconView chatIcon = new UiKit.IconView(this, UiKit.ICON_CHAT,
        floatingGlass ? colorOnAccent : colorTitle);
    lineButton.addView(chatIcon, new LinearLayout.LayoutParams(dp(24), dp(24)));
    TextView lineLabel = text("LINE", 11, floatingGlass ? colorOnAccent : colorTitle, true);
    lineLabel.setGravity(Gravity.CENTER);
    lineLabel.setIncludeFontPadding(false);
    lineButton.addView(lineLabel);
    lineButton.setOnClickListener(view -> openLine());
    UiKit.pressable(lineButton, 0.92f);
    bar.addView(lineButton, new LinearLayout.LayoutParams(dp(floatingGlass ? 64 : 54), dp(64)));
    return bar;
  }

  private void openLine() {
    Intent intent = getPackageManager().getLaunchIntentForPackage(EffectSettings.LINE_PACKAGE);
    if (intent == null) {
      Toast.makeText(this, "找不到 LINE", Toast.LENGTH_SHORT).show();
    } else {
      startActivity(intent);
    }
  }

  // ---- navigation --------------------------------------------------------------

  private void showTab(int tab, boolean animate) {
    int previousTab = currentTab;
    currentTab = tab;
    currentDetail = -1;
    tabBar.setSelected(tab, animate);
    swapContent(tabPages[tab], animate, tab >= previousTab ? 1 : -1);
    refreshSummaries();
    dashHandler.removeCallbacks(dashAutoRefresh);
    if (tab == TAB_PERF) {
      refreshDashboard();
      dashHandler.postDelayed(dashAutoRefresh, 2000);
    }
  }

  private void showDetail(int detail, int returnTab, boolean animate) {
    dashHandler.removeCallbacks(dashAutoRefresh);
    currentDetail = detail;
    detailReturnTab = returnTab;
    swapContent(detailPages[detail], animate, 1);
    refreshSummaries();
  }

  /** Page swap with a spring settle (settings app internal). */
  private void swapContent(View page, boolean animate, int direction) {
    if (page.getParent() instanceof ViewGroup) {
      ((ViewGroup) page.getParent()).removeView(page);
    }
    contentHost.removeAllViews();
    contentHost.addView(page, new FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    page.animate().cancel();
    if (!animate) {
      page.setAlpha(1f);
      page.setTranslationX(0f);
      page.setTranslationY(0f);
      page.setScaleX(1f);
      page.setScaleY(1f);
      return;
    }
    page.setAlpha(0f);
    page.setTranslationX(direction * dp(22));
    page.setTranslationY(dp(10));
    float heroStart = heroMorphEnabled
        ? 1f - 0.12f * (heroMorphPercent / 100f) : 0.985f;
    page.setScaleX(heroStart);
    page.setScaleY(heroStart);
    page.animate().alpha(1f).translationX(0f).translationY(0f)
        .scaleX(1f).scaleY(1f)
        .setDuration(Math.max(120, transitionDurationMs + 120))
        .setInterpolator(Motion.snappy())
        .start();
    // anime.js-style stagger: list rows cascade in under the page spring.
    Motion.staggerIn(page, dp(14));
  }

  /** Records tap origin for click-zoom; never consumes the event. */
  @Override
  public boolean dispatchTouchEvent(MotionEvent event) {
    try {
      int action = event.getActionMasked();
      if (action == MotionEvent.ACTION_DOWN) {
        tapDownX = event.getX();
        tapDownY = event.getY();
        tapDownTime = event.getEventTime();
      } else if (action == MotionEvent.ACTION_UP) {
        float dx = event.getX() - tapDownX;
        float dy = event.getY() - tapDownY;
        float slop = dp(24);
        if (dx * dx + dy * dy < slop * slop
            && event.getEventTime() - tapDownTime < 600) {
          int w = getWindow().getDecorView().getWidth();
          int h = getWindow().getDecorView().getHeight();
          if (w > 0 && h > 0) {
            tapOriginX = Math.max(0f, Math.min(1f, event.getX() / w));
            tapOriginY = Math.max(0f, Math.min(1f, event.getY() / h));
          }
        }
      }
    } catch (Throwable ignored) {
    }
    return super.dispatchTouchEvent(event);
  }

  // ---- shared building blocks --------------------------------------------------

  /** Scrollable page; bottom padding lets content slide under the glass bar. */
  private View pageScroll(LinearLayout content) {
    content.setOrientation(LinearLayout.VERTICAL);
    content.setPadding(dp(20), dp(12), dp(20), dp(40));
    SmoothScrollView scroll = new SmoothScrollView(content);
    scroll.setFillViewport(true);
    scroll.setClipToPadding(false);
    scroll.setVerticalScrollBarEnabled(false);
    scroll.setOverScrollMode(scrollOverscrollPercent <= 0
        ? View.OVER_SCROLL_NEVER : View.OVER_SCROLL_ALWAYS);
    scroll.addView(content, new ScrollView.LayoutParams(
        ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
    return scroll;
  }

  /**
   * 1.5.2 silky list scroll for every settings page. Scroll path is
   * allocation-free: transforms lerp toward their target on Choreographer
   * frames (smoothness + friction), rows use a hardware layer only while
   * scrolling, and the frame guard degrades effect strength automatically
   * when frames run long — smoothness first, effect second.
   */
  private final class SmoothScrollView extends ScrollView {
    private final LinearLayout content;
    private float[] smoothed = new float[0];
    private boolean frameScheduled;
    private long lastFrameNanos;
    private float degrade = 1f;
    private float edgePull;
    private float lastTouchY;
    private boolean touching;

    SmoothScrollView(LinearLayout content) {
      super(MainActivity.this);
      this.content = content;
    }

    @Override
    public void fling(int velocityY) {
      // Friction = glide inertia: 100 stock, higher glides longer.
      super.fling(Math.round(velocityY * scrollFrictionPercent / 100f));
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
      int action = event.getActionMasked();
      if (action == MotionEvent.ACTION_DOWN) {
        touching = true;
        lastTouchY = event.getY();
        edgePull = 0f;
        content.animate().cancel();
      } else if (action == MotionEvent.ACTION_MOVE && touching) {
        float dy = event.getY() - lastTouchY;
        lastTouchY = event.getY();
        boolean atTop = getScrollY() <= 0;
        boolean atBottom = content.getHeight() - getHeight() - getScrollY() <= 0;
        if (scrollOverscrollPercent > 0
            && ((atTop && dy > 0) || (atBottom && dy < 0) || edgePull != 0f)) {
          edgePull += dy;
          float rubber = (float) (Math.signum(edgePull)
              * Math.pow(Math.abs(edgePull), 0.72)
              * (scrollOverscrollPercent / 50f));
          content.setTranslationY(Math.max(-dp(90), Math.min(dp(90), rubber)));
        }
      } else if (action == MotionEvent.ACTION_UP
          || action == MotionEvent.ACTION_CANCEL) {
        touching = false;
        if (edgePull != 0f) {
          edgePull = 0f;
          content.animate().translationY(0f).setDuration(320)
              .setInterpolator(Motion.snappy()).start();
        }
      }
      return super.dispatchTouchEvent(event);
    }

    @Override
    protected void onScrollChanged(int x, int y, int oldX, int oldY) {
      super.onScrollChanged(x, y, oldX, oldY);
      scheduleFrame();
    }

    private void scheduleFrame() {
      if (frameScheduled) return;
      if (listScrollEffect == null
          || EffectSettings.LIST_SCROLL_NONE.equals(listScrollEffect)
          || listScrollStrength <= 0) {
        resetTransforms();
        return;
      }
      frameScheduled = true;
      Choreographer.getInstance().postFrameCallback(this::doFrame);
    }

    private void resetTransforms() {
      for (int i = 0; i < content.getChildCount(); i++) {
        View child = content.getChildAt(i);
        child.setScaleX(1f); child.setScaleY(1f);
        child.setAlpha(1f); child.setRotationX(0f);
        if (child.getTranslationY() != 0f && !touching) child.setTranslationY(0f);
        child.setLayerType(View.LAYER_TYPE_NONE, null);
      }
    }

    private void doFrame(long frameNanos) {
      frameScheduled = false;
      // Frame guard: long gaps shrink the effect, clean frames restore it.
      if (lastFrameNanos != 0 && scrollFrameGuard) {
        long gapMs = (frameNanos - lastFrameNanos) / 1_000_000L;
        if (gapMs > 34) degrade = Math.max(0.15f, degrade * 0.6f);
        else if (gapMs < 20) degrade = Math.min(1f, degrade + 0.03f);
      }
      if (!scrollFrameGuard) degrade = 1f;
      lastFrameNanos = frameNanos;
      int count = content.getChildCount();
      if (smoothed.length < count) smoothed = new float[count];
      int viewport = getHeight();
      if (viewport <= 0) return;
      float strength = listScrollStrength / 100f * degrade;
      // Lerp alpha: smoothness + friction both stretch the follow.
      float alpha = Math.max(0.03f, Math.min(1f,
          (1f - scrollSmoothPercent / 100f) * 100f
              / Math.max(30, scrollFrictionPercent) * 1.6f));
      int scrollY = getScrollY();
      boolean unsettled = false;
      for (int i = 0; i < count; i++) {
        View child = content.getChildAt(i);
        float centre = child.getTop() + child.getHeight() / 2f - scrollY;
        float signed = (centre - viewport / 2f) / (viewport / 2f);
        float target = Math.max(-1f, Math.min(1f, signed));
        float cur = smoothed[i] + (target - smoothed[i]) * alpha;
        smoothed[i] = cur;
        if (Math.abs(target - cur) > 0.002f) unsettled = true;
        float distance = Math.abs(cur);
        if (child.getLayerType() != View.LAYER_TYPE_HARDWARE) {
          child.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        }
        child.setScaleX(1f); child.setScaleY(1f);
        child.setAlpha(1f); child.setRotationX(0f);
        if (!touching && edgePull == 0f) child.setTranslationY(0f);
        switch (listScrollEffect) {
          case EffectSettings.LIST_SCROLL_SCALE: {
            float scale = 1f - 0.10f * strength * distance;
            child.setScaleX(scale); child.setScaleY(scale);
            break;
          }
          case EffectSettings.LIST_SCROLL_FADE:
            child.setAlpha(1f - 0.55f * strength * distance);
            break;
          case EffectSettings.LIST_SCROLL_TILT:
            child.setCameraDistance(viewport * 4f);
            child.setRotationX(10f * strength * cur);
            break;
          case EffectSettings.LIST_SCROLL_PARALLAX:
            child.setTranslationY(-cur * dp(26) * strength);
            break;
          default:
            break;
        }
      }
      if (unsettled) scheduleFrame();
      else {
        // Settled: drop hardware layers so idle pages cost no extra memory.
        for (int i = 0; i < count; i++) {
          content.getChildAt(i).setLayerType(View.LAYER_TYPE_NONE, null);
        }
        lastFrameNanos = 0;
      }
    }
  }

  /** Knot-style header: plain back chevron + 22sp title, gray subtitle. */
  private View pageHeader(String title, String subtitle) {
    LinearLayout header = new LinearLayout(this);
    header.setOrientation(LinearLayout.VERTICAL);
    header.setPadding(0, dp(8), 0, dp(8));
    LinearLayout bar = new LinearLayout(this);
    bar.setOrientation(LinearLayout.HORIZONTAL);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    bar.setMinimumHeight(dp(48));
    UiKit.IconView back = new UiKit.IconView(this, UiKit.ICON_CHEVRON_LEFT, colorTitle);
    back.setClickable(true);
    back.setContentDescription("返回");
    back.setOnClickListener(view -> showTab(TAB_HOME, true));
    bar.addView(back, new LinearLayout.LayoutParams(dp(28), dp(28)));
    TextView titleView = text(title, 22, colorTitle, true);
    titleView.setPadding(dp(8), 0, 0, 0);
    bar.addView(titleView);
    header.addView(bar);
    if (subtitle != null) {
      TextView sub = text(subtitle, UiKit.TEXT_LABEL, colorMuted, false);
      sub.setPadding(dp(36), dp(2), 0, 0);
      sub.setLineSpacing(0, 1.35f);
      header.addView(sub);
    }
    return header;
  }

  /** Detail header: same Knot row, back returns to its category list. */
  private View detailHeader(String title, String subtitle) {
    LinearLayout header = new LinearLayout(this);
    header.setOrientation(LinearLayout.VERTICAL);
    header.setPadding(0, dp(8), 0, dp(8));
    LinearLayout bar = new LinearLayout(this);
    bar.setOrientation(LinearLayout.HORIZONTAL);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    bar.setMinimumHeight(dp(48));
    UiKit.IconView back = new UiKit.IconView(this, UiKit.ICON_CHEVRON_LEFT, colorTitle);
    back.setClickable(true);
    back.setContentDescription("返回");
    back.setOnClickListener(view -> showTab(detailReturnTab, true));
    bar.addView(back, new LinearLayout.LayoutParams(dp(28), dp(28)));
    TextView titleView = text(title, 22, colorTitle, true);
    titleView.setPadding(dp(8), 0, 0, 0);
    bar.addView(titleView);
    header.addView(bar);
    if (subtitle != null) {
      TextView sub = text(subtitle, UiKit.TEXT_LABEL, colorMuted, false);
      sub.setPadding(dp(36), dp(2), 0, 0);
      sub.setLineSpacing(0, 1.35f);
      header.addView(sub);
    }
    return header;
  }

  /**
   * Opaque content card (glass is only for controls). Reserved for grouped
   * settings that belong together; navigation, status and notes use
   * {@link #quietGroup} rows instead of another identical card.
   */
  private LinearLayout card() {
    LinearLayout card = new LinearLayout(this);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setPadding(0, dp(4), 0, dp(4));
    card.setElevation(0);
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    params.topMargin = dp(14);
    card.setLayoutParams(params);
    return card;
  }

  /**
   * Card-less section: plain rows on the page background, separated from the
   * section above by space alone. Same LinearLayout contract as
   * {@link #card}, so children and wiring are interchangeable.
   */
  private LinearLayout quietGroup() {
    LinearLayout group = new LinearLayout(this);
    group.setOrientation(LinearLayout.VERTICAL);
    group.setPadding(0, dp(4), 0, dp(4));
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    params.topMargin = dp(14);
    group.setLayoutParams(params);
    return group;
  }

  /** Opaque sub-card tier inside a page (fields, grouped rows). */
  private LinearLayout subCard(String title, String subtitle) {
    LinearLayout card = new LinearLayout(this);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setPadding(dp(16), dp(16), dp(16), dp(16));
    card.setBackground(UiKit.rounded(colorSurfaceVariant,
        dp(UiKit.RADIUS_SUBCARD), 0, 0));
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    params.topMargin = dp(12);
    card.setLayoutParams(params);
    if (title != null) card.addView(text(title, 13, theme.section, false));
    if (subtitle != null) {
      TextView sub = text(subtitle, UiKit.TEXT_LABEL, colorMuted, false);
      sub.setPadding(0, dp(3), 0, dp(6));
      sub.setLineSpacing(0, 1.3f);
      card.addView(sub);
    }
    return card;
  }

  private TextView text(String value, int sizeSp, int color, boolean bold) {
    TextView view = new TextView(this);
    view.setText(value);
    view.setTextSize(sizeSp);
    view.setTextColor(color);
    if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
    return view;
  }

  private TextView sectionLabel(String label) {
    TextView view = text(label, 13, theme.section, false);
    view.setPadding(0, dp(28), 0, dp(8));
    view.setLineSpacing(0, 1.3f);
    return view;
  }

  private LinearLayout.LayoutParams spacedParams(int topMargin) {
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    params.topMargin = topMargin;
    return params;
  }

  private View divider(int startMarginDp) {
    View divider = new View(this);
    divider.setBackgroundColor(ThemeColors.withAlpha(colorOutline, 105));
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
    params.setMargins(dp(startMarginDp), 0, 0, 0);
    divider.setLayoutParams(params);
    return divider;
  }

  /** Icon medallion used by menu rows and quick tiles. */
  private FrameLayout iconMedallion(int iconKind, int tint, int sizeDp, int iconDp) {
    FrameLayout medallion = new FrameLayout(this);
    // NPatch rows use a plain glyph, not a coloured medallion.
    int familyTint = ThemeColors.mix(tint, colorTitle, 0.68f);
    UiKit.IconView icon = new UiKit.IconView(this, iconKind, familyTint);
    FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(dp(iconDp), dp(iconDp));
    params.gravity = Gravity.CENTER;
    medallion.addView(icon, params);
    medallion.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
    return medallion;
  }

  /** Tappable list row: medallion, title, live summary, chevron. */
  private View menuRow(int iconKind, int tint, String title, TextView summary,
      View.OnClickListener action) {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setLayoutParams(new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    row.setMinimumHeight(dp(62));
    row.setPadding(0, dp(12), 0, dp(12));
    row.setBackground(new RippleDrawable(
        ColorStateList.valueOf(colorPrimaryContainer), null,
        UiKit.rounded(Color.WHITE, dp(UiKit.RADIUS_TILE), 0, 0)));
    row.setClickable(true);
    LinearLayout texts = new LinearLayout(this);
    texts.setOrientation(LinearLayout.VERTICAL);
    texts.setPadding(0, 0, dp(8), 0);
    texts.addView(text(title, UiKit.TEXT_BODY, colorText, false));
    summary.setTextSize(UiKit.TEXT_LABEL);
    summary.setTextColor(colorMuted);
    summary.setPadding(0, dp(3), 0, 0);
    summary.setLineSpacing(0, 1.25f);
    texts.addView(summary);
    row.addView(texts, new LinearLayout.LayoutParams(0,
        LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    UiKit.IconView chevron = new UiKit.IconView(this, UiKit.ICON_CHEVRON_RIGHT, colorMuted);
    row.addView(chevron, new LinearLayout.LayoutParams(dp(20), dp(20)));
    row.setOnClickListener(action);
    UiKit.pressable(row, 0.98f);
    return row;
  }

  private interface SwitchListener {
    void onChecked(boolean checked);
  }

  /** 56dp+ switch row: label + description left, tinted switch right. */
  private View switchRow(Switch sw, String label, String desc, boolean checked,
      SwitchListener listener) {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setLayoutParams(new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    row.setMinimumHeight(dp(62));
    row.setPadding(0, dp(10), 0, dp(10));
    LinearLayout texts = new LinearLayout(this);
    texts.setOrientation(LinearLayout.VERTICAL);
    texts.addView(text(label, UiKit.TEXT_BODY, colorText, false));
    if (desc != null && !desc.isEmpty()) {
      TextView d = text(desc, UiKit.TEXT_LABEL, colorMuted, false);
      d.setPadding(0, dp(2), dp(10), 0);
      d.setLineSpacing(0, 1.3f);
      texts.addView(d);
    }
    row.addView(texts, new LinearLayout.LayoutParams(0,
        LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    sw.setChecked(checked);
    sw.setShowText(false);
    sw.setMinimumWidth(dp(58));
    sw.setMinimumHeight(dp(40));
    sw.setThumbTintList(new ColorStateList(
        new int[][] {{android.R.attr.state_checked}, {}},
        new int[] {colorOnAccent, darkMode ? Color.rgb(160, 140, 152) : Color.WHITE}));
    sw.setTrackTintList(new ColorStateList(
        new int[][] {{android.R.attr.state_checked}, {}},
        new int[] {colorAccent, colorSurfaceVariant}));
    sw.setOnCheckedChangeListener((button, isChecked) -> {
      Motion.pop(sw);
      sw.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
      listener.onChecked(isChecked);
    });
    row.addView(sw);
    row.setOnClickListener(view -> sw.toggle());
    UiKit.pressable(row, 0.99f);
    return row;
  }

  private void stylePrimaryButton(Button button) {
    button.setAllCaps(false);
    button.setTextSize(UiKit.TEXT_BODY);
    button.setTypeface(Typeface.DEFAULT_BOLD);
    button.setTextColor(colorOnAccent);
    button.setBackground(new RippleDrawable(
        ColorStateList.valueOf(Color.argb(60, 255, 255, 255)),
        UiKit.rounded(colorAccent, dp(10), 0, 0),
        null));
    button.setMinimumHeight(dp(54));
    UiKit.pressable(button, 0.96f);
  }

  private void styleTonalButton(Button button) {
    button.setAllCaps(false);
    button.setTextSize(UiKit.TEXT_BODY);
    button.setTextColor(colorText);
    button.setBackground(new RippleDrawable(
        ColorStateList.valueOf(colorPrimaryContainer),
        UiKit.rounded(colorSurfaceVariant, dp(10), 0, 0),
        null));
    button.setMinimumHeight(dp(52));
    UiKit.pressable(button, 0.96f);
  }

  private Button actionButton(String label, View.OnClickListener listener) {
    Button button = new Button(this);
    button.setText(label);
    styleTonalButton(button);
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(52), 1f);
    params.setMargins(dp(4), dp(4), dp(4), dp(4));
    button.setLayoutParams(params);
    button.setOnClickListener(listener);
    return button;
  }

  private interface SliderListener {
    void onValue(int value);
  }

  private SeekBar addSlider(LinearLayout root, String label, int min, int max, int initial,
      TextView valueView, SliderListener listener) {
    return addSliderUnit(root, label, min, max, initial, "%", valueView, listener);
  }

  private SeekBar addSliderUnit(LinearLayout root, String label, int min, int max,
      int initial, String unit, TextView valueView, SliderListener listener) {
    LinearLayout header = new LinearLayout(this);
    header.setOrientation(LinearLayout.HORIZONTAL);
    header.setGravity(Gravity.CENTER_VERTICAL);
    header.setPadding(0, dp(16), 0, 0);
    header.addView(text(label, UiKit.TEXT_BODY, colorText, true),
        new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    valueView.setText(initial + unit);
    valueView.setTextSize(UiKit.TEXT_LABEL);
    valueView.setTypeface(Typeface.DEFAULT_BOLD);
    valueView.setTextColor(colorTitle);
    valueView.setPadding(dp(12), dp(4), 0, dp(4));
    header.addView(valueView);
    root.addView(header);

    SeekBar seek = new SeekBar(this);
    seek.setMinimumHeight(dp(52));
    seek.setPadding(dp(4), 0, dp(4), 0);
    // NPatch thick pill slider: tall rounded track, white thumb inside accent.
    android.graphics.drawable.ShapeDrawable trackShape =
        new android.graphics.drawable.ShapeDrawable(
            new android.graphics.drawable.shapes.RoundRectShape(
                new float[] {dp(18), dp(18), dp(18), dp(18), dp(18), dp(18), dp(18), dp(18)},
                null, null));
    trackShape.getPaint().setColor(colorSurfaceVariant);
    trackShape.setIntrinsicHeight(dp(34));
    android.graphics.drawable.ShapeDrawable fillShape =
        new android.graphics.drawable.ShapeDrawable(
            new android.graphics.drawable.shapes.RoundRectShape(
                new float[] {dp(18), dp(18), dp(18), dp(18), dp(18), dp(18), dp(18), dp(18)},
                null, null));
    fillShape.getPaint().setColor(colorAccent);
    fillShape.setIntrinsicHeight(dp(34));
    android.graphics.drawable.ClipDrawable fillClip =
        new android.graphics.drawable.ClipDrawable(fillShape, Gravity.START,
            android.graphics.drawable.ClipDrawable.HORIZONTAL);
    android.graphics.drawable.LayerDrawable layers =
        new android.graphics.drawable.LayerDrawable(
            new android.graphics.drawable.Drawable[] {trackShape, fillClip});
    layers.setId(0, android.R.id.background);
    layers.setId(1, android.R.id.progress);
    seek.setProgressDrawable(layers);
    GradientDrawable thumb = new GradientDrawable();
    thumb.setShape(GradientDrawable.OVAL);
    thumb.setColor(Color.WHITE);
    thumb.setStroke(Math.max(1, dp(1)), ThemeColors.withAlpha(colorOutline, 160));
    thumb.setSize(dp(30), dp(30));
    seek.setThumb(thumb);
    seek.setSplitTrack(false);
    seek.setMax(max - min);
    seek.setProgress(initial - min);
    seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
      @Override
      public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
        int value = min + progress;
        valueView.setText(value + unit);
        listener.onValue(value);
        if (fromUser) applySettings(false);
      }

      @Override public void onStartTrackingTouch(SeekBar seekBar) {
        valueView.animate().cancel();
        valueView.animate().scaleX(1.18f).scaleY(1.18f)
            .setDuration(Motion.PRESS_DOWN_MS).setInterpolator(Motion.snappy()).start();
      }

      @Override public void onStopTrackingTouch(SeekBar seekBar) {
        valueView.animate().scaleX(1f).scaleY(1f)
            .setDuration(Motion.PRESS_UP_MS).setInterpolator(Motion.press()).start();
        applySettings(true);
      }
    });
    root.addView(seek);
    return seek;
  }

  /**
   * Live falling-effect preview: petals against deep plum night in both
   * modes, a small moon-gold crescent in the corner. This is the signature
   * surface of the app, so it gets the largest radius and the most height.
   */
  private View buildPreview(int heightDp, boolean withEffectChip) {
    FrameLayout frame = new FrameLayout(this);
    GradientDrawable bg = new GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        amoled ? new int[] {Color.BLACK, Color.BLACK}
            : new int[] {theme.nightPlumSoft, theme.nightPlum});
    bg.setCornerRadius(dp(24));
    bg.setStroke(Math.max(1, dp(1)), Color.argb(56, 255, 255, 255));
    frame.setBackground(bg);
    UiKit.capsuleOutline(frame, dp(24));
    frame.setClipToOutline(true);

    UiKit.IconView moon = new UiKit.IconView(this, UiKit.ICON_MOON,
        ThemeColors.withAlpha(theme.moonGold, 225));
    FrameLayout.LayoutParams moonParams = new FrameLayout.LayoutParams(dp(20), dp(20));
    moonParams.gravity = Gravity.TOP | Gravity.END;
    moonParams.setMargins(0, dp(14), dp(16), 0);
    frame.addView(moon, moonParams);

    SakuraView view = new SakuraView(this);
    previews.add(view);
    view.setClickable(false);
    view.setFocusable(false);
    frame.addView(view, new FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

    if (withEffectChip) {
      TextView chip = text("", UiKit.TEXT_LABEL, Color.WHITE, true);
      chip.setBackground(UiKit.rounded(
          Color.argb(120, 20, 12, 18), dp(999),
          Color.argb(90, 255, 255, 255), Math.max(1, dp(1))));
      chip.setPadding(dp(14), dp(6), dp(14), dp(6));
      effectHeroChips.add(chip);
      FrameLayout.LayoutParams chipParams = new FrameLayout.LayoutParams(
          FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
      chipParams.gravity = Gravity.BOTTOM | Gravity.START;
      chipParams.setMargins(dp(14), 0, 0, dp(12));
      frame.addView(chip, chipParams);
    }
    TextView label = text("預覽", UiKit.TEXT_CAPTION, Color.argb(170, 255, 255, 255), false);
    FrameLayout.LayoutParams labelParams = new FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
    labelParams.gravity = Gravity.BOTTOM | Gravity.END;
    labelParams.setMargins(0, 0, dp(14), dp(10));
    frame.addView(label, labelParams);

    frame.setLayoutParams(new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, dp(heightDp)));
    return frame;
  }

  private String appVersionName() {
    try {
      return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
    } catch (Throwable ignored) {
      return "";
    }
  }

  // ---- 首頁 ----------------------------------------------------------------------


  // ---- 1.1.0 Morphe/NPatch-style helpers ------------------------------------
  // Card list + status marks, settings search, time greeting, accent picker.
  // Short paths: search jumps straight to the owning tab/detail.

  private String greetingText() {
    int hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
    if (hour < 5) return "夜深了，還沒睡嗎";
    if (hour < 11) return "早安，今天想飄什麼";
    if (hour < 14) return "午安，休息一下";
    if (hour < 18) return "下午好";
    if (hour < 23) return "晚安，今天過得好嗎";
    return "夜深了，早點休息";
  }

  /** Small status chip: dot + label, accent-tinted when on, quiet when off. */
  private TextView statusChip() {
    TextView chip = text("", UiKit.TEXT_CAPTION, colorOnPrimaryContainer, true);
    chip.setPadding(dp(10), dp(3), dp(10), dp(3));
    chip.setSingleLine(true);
    return chip;
  }

  private void setChip(TextView chip, boolean on, String label) {
    chip.setText((on ? "● " : "○ ") + label);
    chip.setTextColor(on ? colorOnPrimaryContainer : colorMuted);
    chip.setBackground(UiKit.rounded(
        on ? colorPrimaryContainer : theme.surfaceContainerLow, dp(999),
        theme.cardStroke, Math.max(1, dp(1))));
  }

  private static final String[][] SEARCH_INDEX = {
      {"飄落效果", "櫻花 雪花 楓葉 雨 愛心 星星 泡泡 螢火蟲 銀杏 紙片 大小 速度 密度 頁面 季節", "tab1"},
      {"聊天室分類", "分類 家人 工作 朋友 重要 未讀 原生 群組 指派", "tab2"},
      {"效能儀表板", "效能 電池 記憶體 卡頓 Root 耗電 溫度", "tab3"},
      {"動畫設定", "動畫 iOS 滑入 轉場 右滑返回 速度 貼圖 彈跳 健康燈", "detail0"},
      {"外觀", "外觀 Material You 取色 accent 顏色 主題 玻璃 AMOLED 純黑 流星 星空", "detail1"},
      {"探測與診斷", "診斷 效能報告 守護 重啟 LINE 崩潰 手機報告", "detail2"},
      {"使用說明", "說明 NPatch 安裝 更新 keystore", "detail3"},
      {"備份", "備份 匯出 匯入 JSON 還原", "detail4"},
      {"關於", "關於 更新 版本 GitHub", "detail6"},
      {"其他", "其他 診斷 說明 恢復預設", "detail5"},
  };

  /** Settings search (Morphe-style): type, tap a result, land on its page. */
  private View buildSettingsSearch(int returnTab) {
    LinearLayout wrap = new LinearLayout(this);
    wrap.setOrientation(LinearLayout.VERTICAL);
    EditText input = new EditText(this);
    input.setHint("搜尋設定...");
    input.setSingleLine(true);
    input.setTextColor(colorText);
    input.setHintTextColor(colorMuted);
    input.setTextSize(UiKit.TEXT_BODY);
    input.setMinimumHeight(dp(52));
    input.setPadding(dp(18), dp(8), dp(18), dp(8));
    input.setBackground(UiKit.rounded(colorSurfaceVariant, dp(999), 0, 0));
    wrap.addView(input);
    LinearLayout results = new LinearLayout(this);
    results.setOrientation(LinearLayout.VERTICAL);
    wrap.addView(results);
    input.addTextChangedListener(new TextWatcher() {
      @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
      @Override public void onTextChanged(CharSequence c, int a, int b, int d) {}
      @Override public void afterTextChanged(Editable e) {
        results.removeAllViews();
        String q = e.toString().trim().toLowerCase();
        if (q.isEmpty()) return;
        int shown = 0;
        for (String[] entry : SEARCH_INDEX) {
          if (shown >= 5) break;
          if (!(entry[0] + " " + entry[1]).toLowerCase().contains(q)) continue;
          shown++;
          LinearLayout hit = new LinearLayout(MainActivity.this);
          hit.setOrientation(LinearLayout.HORIZONTAL);
          hit.setGravity(Gravity.CENTER_VERTICAL);
          hit.setPadding(0, dp(14), 0, dp(14));
          hit.setLayoutParams(new LinearLayout.LayoutParams(
              LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
          hit.addView(text(entry[0], UiKit.TEXT_BODY, colorText, false),
              new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
          hit.addView(new UiKit.IconView(MainActivity.this, UiKit.ICON_CHEVRON_RIGHT, colorMuted),
              new LinearLayout.LayoutParams(dp(20), dp(20)));
          hit.setClickable(true);
          String dest = entry[2];
          hit.setOnClickListener(view -> {
            if (dest.startsWith("detail")) {
              showDetail(Integer.parseInt(dest.substring(6)), returnTab, true);
            } else {
              showTab(Integer.parseInt(dest.substring(3)), true);
            }
          });
          UiKit.pressable(hit, 0.98f);
          results.addView(hit);
        }
        if (shown == 0) {
          TextView none = text("找不到「" + q + "」，換個關鍵字試試",
              UiKit.TEXT_LABEL, colorMuted, false);
          none.setPadding(dp(18), dp(10), 0, 0);
          results.addView(none);
        }
      }
    });
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    params.topMargin = dp(14);
    wrap.setLayoutParams(params);
    return wrap;
  }

  private String accentName(int color) {
    if (color == 0) return "櫻花粉";
    if (color == ACCENT_GOLD) return "月光金";
    if (color == ACCENT_BLUE) return "夜空藍";
    if (color == ACCENT_GREEN) return "新芽綠";
    return "自訂色";
  }

  private static final int ACCENT_GOLD = Color.rgb(201, 150, 62);
  private static final int ACCENT_BLUE = Color.rgb(62, 116, 201);
  private static final int ACCENT_GREEN = Color.rgb(52, 168, 110);

  private void applyAccent(int color, int returnTab, int returnDetail) {
    accentColor = color;
    applySettings(true);
    getIntent().putExtra("tab", returnTab);
    if (returnDetail >= 0) getIntent().putExtra("detail", returnDetail);
    else getIntent().removeExtra("detail");
    getIntent().removeExtra("page");
    recreate();
  }

  /** Custom accent: simple HSV sliders with live preview (Morphe picker idea). */
  private void showAccentPicker() {
    float[] hsv = new float[3];
    Color.colorToHSV(accentColor != 0 ? accentColor : colorAccent, hsv);
    LinearLayout body = new LinearLayout(this);
    body.setOrientation(LinearLayout.VERTICAL);
    body.setPadding(dp(22), dp(10), dp(22), dp(4));
    View preview = new View(this);
    preview.setLayoutParams(new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, dp(56)));
    body.addView(preview);
    String[] labels = {"色相", "飽和", "明度"};
    int[] maxes = {360, 100, 100};
    for (int i = 0; i < 3; i++) {
      final int idx = i;
      body.addView(sectionLabel(labels[i]));
      SeekBar seek = new SeekBar(this);
      seek.setMax(maxes[i]);
      seek.setProgress(idx == 0 ? (int) hsv[0] : (int) (hsv[idx] * 100));
      seek.setProgressTintList(ColorStateList.valueOf(colorAccent));
      seek.setThumbTintList(ColorStateList.valueOf(colorAccent));
      seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
        @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
          hsv[idx] = idx == 0 ? progress : progress / 100f;
          preview.setBackground(UiKit.rounded(Color.HSVToColor(hsv), dp(16), 0, 0));
        }
        @Override public void onStartTrackingTouch(SeekBar bar) {}
        @Override public void onStopTrackingTouch(SeekBar bar) {}
      });
      body.addView(seek);
    }
    preview.setBackground(UiKit.rounded(Color.HSVToColor(hsv), dp(16), 0, 0));
    new AlertDialog.Builder(this)
        .setTitle("自訂 accent 顏色")
        .setView(body)
        .setNegativeButton("取消", null)
        .setPositiveButton("套用", (dialog, which) ->
            applyAccent(Color.HSVToColor(hsv), TAB_MORE, DETAIL_APPEARANCE))
        .show();
  }

  /** Peach status banner, after NPatch's Shizuku warning card. */
  private View buildHomeBanner() {
    LinearLayout banner = new LinearLayout(this);
    banner.setOrientation(LinearLayout.HORIZONTAL);
    banner.setGravity(Gravity.CENTER_VERTICAL);
    banner.setPadding(dp(20), dp(18), dp(20), dp(18));
    banner.setBackground(UiKit.rounded(theme.warningBg, dp(UiKit.RADIUS_CARD), 0, 0));
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    params.topMargin = dp(22);
    banner.setLayoutParams(params);
    FrameLayout badge = new FrameLayout(this);
    GradientDrawable badgeBg = new GradientDrawable();
    badgeBg.setShape(GradientDrawable.OVAL);
    badgeBg.setColor(ThemeColors.withAlpha(theme.warningText, darkMode ? 52 : 42));
    badge.setBackground(badgeBg);
    UiKit.IconView icon = new UiKit.IconView(this, UiKit.ICON_PULSE, theme.warningText);
    FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(dp(26), dp(26));
    iconParams.gravity = Gravity.CENTER;
    badge.addView(icon, iconParams);
    banner.addView(badge, new LinearLayout.LayoutParams(dp(52), dp(52)));
    LinearLayout texts = new LinearLayout(this);
    texts.setOrientation(LinearLayout.VERTICAL);
    texts.setPadding(dp(16), 0, 0, 0);
    texts.addView(text(perfGuardEnabled ? "效能守護已開啟" : "效能守護未開啟",
        UiKit.TEXT_HEADLINE, theme.warningText, true));
    TextView sub = text(perfGuardEnabled
            ? "記憶體壓力時自動清快取，飄落照常；背景過高時自動重啟 LINE。"
            : "可在效能頁開啟，緩解 LINE 用久變卡。",
        UiKit.TEXT_LABEL, colorText, false);
    sub.setPadding(0, dp(3), 0, 0);
    sub.setLineSpacing(0, 1.3f);
    texts.addView(sub);
    banner.addView(texts, new LinearLayout.LayoutParams(0,
        LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    banner.setClickable(true);
    banner.setOnClickListener(view -> showTab(TAB_PERF, true));
    UiKit.pressable(banner, 0.985f);
    return banner;
  }

  /** Two NPatch stat cards: small label, arrow, one big number/value. */
  private View buildHomeStats() {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    rowParams.topMargin = dp(14);
    row.setLayoutParams(rowParams);
    homeStatEffect = new TextView(this);
    homeStatCategories = new TextView(this);
    row.addView(statCard("飄落效果", homeStatEffect, view -> showTab(TAB_EFFECT, true)),
        new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    View gap = new View(this);
    row.addView(gap, new LinearLayout.LayoutParams(dp(14), 1));
    row.addView(statCard("聊天室分類", homeStatCategories,
        view -> showTab(TAB_CATEGORY, true)),
        new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    return row;
  }

  private View statCard(String label, TextView value, View.OnClickListener action) {
    LinearLayout card = new LinearLayout(this);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setPadding(dp(20), dp(18), dp(20), dp(18));
    card.setBackground(UiKit.rounded(colorSurface, dp(UiKit.RADIUS_CARD), 0, 0));
    LinearLayout top = new LinearLayout(this);
    top.setOrientation(LinearLayout.HORIZONTAL);
    top.setGravity(Gravity.CENTER_VERTICAL);
    top.setLayoutParams(new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    top.addView(text(label, UiKit.TEXT_BODY, colorMuted, false),
        new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    UiKit.IconView arrow = new UiKit.IconView(this, UiKit.ICON_CHEVRON_RIGHT, colorMuted);
    top.addView(arrow, new LinearLayout.LayoutParams(dp(20), dp(20)));
    card.addView(top);
    value.setTextSize(32);
    value.setTypeface(Typeface.DEFAULT_BOLD);
    value.setTextColor(colorTitle);
    value.setSingleLine(true);
    value.setPadding(0, dp(8), 0, 0);
    card.addView(value);
    card.setClickable(true);
    card.setOnClickListener(action);
    UiKit.pressable(card, 0.98f);
    return card;
  }

  private String lineVersionName() {
    try {
      return getPackageManager().getPackageInfo(EffectSettings.LINE_PACKAGE, 0).versionName;
    } catch (Throwable ignored) {
      return "未安裝";
    }
  }

  private View infoRow(String label, String value) {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.VERTICAL);
    row.setPadding(0, dp(9), 0, dp(9));
    row.addView(text(label, UiKit.TEXT_BODY, colorText, false));
    TextView valueView = text(value, UiKit.TEXT_LABEL, colorMuted, false);
    valueView.setPadding(0, dp(2), 0, 0);
    row.addView(valueView);
    return row;
  }

  /** NPatch info list: label over value, one grouped card. */
  private LinearLayout buildHomeInfoCard() {
    LinearLayout card = card();
    card.addView(infoRow("Sakura 版本", appVersionName()));
    card.addView(infoRow("LINE 版本", lineVersionName()));
    card.addView(infoRow("系統版本", android.os.Build.VERSION.RELEASE
        + " (API " + android.os.Build.VERSION.SDK_INT + ")"));
    card.addView(infoRow("裝置", android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL));
    card.addView(infoRow("系統架構",
        android.os.Build.SUPPORTED_ABIS.length > 0 ? android.os.Build.SUPPORTED_ABIS[0] : ""));
    return card;
  }

  private View buildHomePage() {
    LinearLayout root = new LinearLayout(this);
    TextView homeTitle = text("模組設定", 22, colorTitle, true);
    homeTitle.setPadding(0, dp(16), 0, dp(4));
    root.addView(homeTitle);
    root.addView(buildSettingsSearch(TAB_HOME));
    onboardingCard = buildOnboardingCard();
    root.addView(onboardingCard);

    root.addView(sectionLabel("模組設定"));
    homeEffectValue = new TextView(this);
    homeCategoryValue = new TextView(this);
    homeAnimValue = new TextView(this);
    homeAppearanceValue = new TextView(this);
    homeDiagValue = new TextView(this);
    root.addView(menuRow(UiKit.ICON_EFFECT, EFFECT_TINTS[0], "效果",
        homeEffectValue, view -> showTab(TAB_EFFECT, true)));
    root.addView(menuRow(UiKit.ICON_FOLDER, EFFECT_TINTS[0], "分類",
        homeCategoryValue, view -> showTab(TAB_CATEGORY, true)));
    root.addView(menuRow(UiKit.ICON_ANIMATION, EFFECT_TINTS[0], "動畫",
        homeAnimValue, view -> showDetail(DETAIL_ANIMATION, TAB_HOME, true)));
    TextView perfSummary = text("電池、記憶體、LINE 卡頓與 Root 工具",
        UiKit.TEXT_LABEL, colorMuted, false);
    root.addView(menuRow(UiKit.ICON_PULSE, EFFECT_TINTS[0], "效能",
        perfSummary, view -> showTab(TAB_PERF, true)));
    root.addView(menuRow(UiKit.ICON_PALETTE, EFFECT_TINTS[0], "外觀",
        homeAppearanceValue,
        view -> showDetail(DETAIL_APPEARANCE, TAB_HOME, true)));
    TextView backupSummary = text("匯出或匯入設定 JSON", UiKit.TEXT_LABEL, colorMuted, false);
    root.addView(menuRow(UiKit.ICON_BOOK, EFFECT_TINTS[0], "備份",
        backupSummary, view -> showDetail(DETAIL_BACKUP, TAB_HOME, true)));
    root.addView(menuRow(UiKit.ICON_MORE, EFFECT_TINTS[0], "其他",
        homeDiagValue, view -> showDetail(DETAIL_OTHER, TAB_HOME, true)));
    TextView aboutSummary = text("Sakura " + appVersionName() + "，版本與更新",
        UiKit.TEXT_LABEL, colorMuted, false);
    root.addView(menuRow(UiKit.ICON_MOON, EFFECT_TINTS[0], "關於",
        aboutSummary, view -> showDetail(DETAIL_ABOUT, TAB_HOME, true)));

    root.addView(sectionLabel("LINE"));
    TextView lineSummary = text("開啟 LINE 查看效果", UiKit.TEXT_LABEL, colorMuted, false);
    root.addView(menuRow(UiKit.ICON_CHAT, EFFECT_TINTS[0], "開啟 LINE",
        lineSummary, view -> openLine()));
    TextView resetSummary = text("效果、分類、動畫回到預設值",
        UiKit.TEXT_LABEL, colorMuted, false);
    root.addView(menuRow(UiKit.ICON_RESET, theme.error, "恢復預設",
        resetSummary, view -> resetSettings()));
    return pageScroll(root);
  }

  private View buildBackupDetailPage() {
    LinearLayout root = new LinearLayout(this);
    root.addView(detailHeader("備份", null));
    root.addView(sectionLabel("備份"));
    root.addView(buildBackupCard());
    return pageScroll(root);
  }

  private View buildOtherDetailPage() {
    LinearLayout root = new LinearLayout(this);
    root.addView(detailHeader("其他", null));
    root.addView(sectionLabel("其他"));
    TextView diagSummary = text("Hook 狀態、效能報告與崩潰報告",
        UiKit.TEXT_LABEL, colorMuted, false);
    root.addView(menuRow(UiKit.ICON_PULSE, EFFECT_TINTS[0], "探測與診斷",
        diagSummary, view -> showDetail(DETAIL_DIAGNOSTICS, TAB_HOME, true)));
    TextView helpSummary = text("NPatch 安裝與更新方式", UiKit.TEXT_LABEL, colorMuted, false);
    root.addView(menuRow(UiKit.ICON_BOOK, EFFECT_TINTS[0], "使用說明",
        helpSummary, view -> showDetail(DETAIL_HELP, TAB_HOME, true)));
    TextView resetSummary = text("效果、分類、動畫回到預設值",
        UiKit.TEXT_LABEL, colorMuted, false);
    root.addView(menuRow(UiKit.ICON_RESET, theme.error, "恢復預設",
        resetSummary, view -> resetSettings()));
    return pageScroll(root);
  }

  private View buildAboutDetailPage() {
    LinearLayout root = new LinearLayout(this);
    root.addView(detailHeader("關於", null));
    root.addView(sectionLabel("關於"));
    root.addView(buildVersionCard());
    root.addView(buildAboutCard());
    root.addView(sectionLabel("版本資訊"));
    root.addView(buildHomeInfoCard());
    return pageScroll(root);
  }

  /**
   * Home hero: a deep-plum night panel in both modes — pale petal title,
   * moon-gold version, and the live falling preview taking most of the
   * panel. Everything below it stays quiet.
   */
  private View buildHomeHero() {
    LinearLayout hero = new LinearLayout(this);
    hero.setOrientation(LinearLayout.VERTICAL);
    hero.setPadding(dp(22), dp(24), dp(22), dp(16));
    hero.setBackground(UiKit.gradient(theme.nightPlumSoft, theme.nightPlum,
        dp(UiKit.RADIUS_HERO), Color.argb(64, 255, 255, 255), Math.max(1, dp(1))));
    hero.setElevation(dp(4));

    LinearLayout titleRow = new LinearLayout(this);
    titleRow.setOrientation(LinearLayout.HORIZONTAL);
    titleRow.setGravity(Gravity.CENTER_VERTICAL);
    titleRow.addView(text("Sakura", UiKit.TEXT_DISPLAY,
            Color.rgb(255, 238, 245), true),
        new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    String versionName = appVersionName();
    if (!versionName.isEmpty()) {
      TextView version = text(versionName, UiKit.TEXT_LABEL, theme.moonGold, true);
      version.setBackground(UiKit.rounded(Color.argb(46, 255, 255, 255), dp(999),
          ThemeColors.withAlpha(theme.moonGold, 120), Math.max(1, dp(1))));
      version.setPadding(dp(12), dp(4), dp(12), dp(4));
      titleRow.addView(version);
    }
    hero.addView(titleRow);
    TextView subtitle = text("讓 LINE 聊天室整年飄著你喜歡的東西。",
        UiKit.TEXT_BODY, Color.rgb(219, 193, 209), false);
    subtitle.setPadding(0, dp(6), 0, dp(18));
    hero.addView(subtitle);
    hero.addView(buildPreview(216, true));
    return hero;
  }


  // ---- 1.0 polish: first-run onboarding -------------------------------------
  // Shown on the home page until dismissed once (flag in its own prefs file,
  // never in the shared settings cache that travels to LINE). The About
  // section can re-show it, so dismissing is not a one-way door.
  private static final String UI_PREFS_NAME = "sakura_ui";
  private static final String KEY_ONBOARDING_DISMISSED = "onboarding_dismissed_v1";

  private boolean onboardingDismissed() {
    return getSharedPreferences(UI_PREFS_NAME, MODE_PRIVATE)
        .getBoolean(KEY_ONBOARDING_DISMISSED, false);
  }

  private View buildOnboardingCard() {
    LinearLayout card = card();
    LinearLayout titleRow = new LinearLayout(this);
    titleRow.setOrientation(LinearLayout.HORIZONTAL);
    titleRow.setGravity(Gravity.CENTER_VERTICAL);
    UiKit.IconView moon = new UiKit.IconView(this, UiKit.ICON_MOON, theme.moonGold);
    titleRow.addView(moon, new LinearLayout.LayoutParams(dp(22), dp(22)));
    TextView title = text("第一次使用，先看這四步", 13, theme.section, false);
    title.setPadding(dp(10), 0, 0, 0);
    titleRow.addView(title);
    card.addView(titleRow);
    String[][] steps = {
        {"1", "用 NPatch 嵌入 LINE",
            "重新打包 LINE 時同時嵌入 Sakura（有用 Knot 就一起嵌入），"
                + "打包的 keystore 固定不要換，之後更新才能直接覆蓋安裝、保留資料。"},
        {"2", "開啟 LINE Labs 聊天室分類",
            "LINE「主頁 → 設定 → LINE Labs」開啟「聊天室分類」，"
                + "自訂分類才會併入原生分類列。"},
        {"3", "右滑返回",
            "在聊天室由左向右拖曳即可回到列表，放手速度與位置會決定完成或彈回。"},
        {"4", "右滑返回",
            "在「更多 → 動畫設定」開啟右滑返回後，聊天室從左邊緣往右拖就能回到列表，"
                + "像 Telegram 一樣跟手。"},
    };
    for (String[] step : steps) {
      LinearLayout row = new LinearLayout(this);
      row.setOrientation(LinearLayout.HORIZONTAL);
      row.setPadding(0, dp(14), 0, 0);
      TextView number = text(step[0], UiKit.TEXT_LABEL, colorOnPrimaryContainer, true);
      number.setGravity(Gravity.CENTER);
      number.setBackground(UiKit.rounded(colorPrimaryContainer, dp(999), 0, 0));
      row.addView(number, new LinearLayout.LayoutParams(dp(26), dp(26)));
      LinearLayout texts = new LinearLayout(this);
      texts.setOrientation(LinearLayout.VERTICAL);
      texts.setPadding(dp(12), 0, 0, 0);
      texts.addView(text(step[1], UiKit.TEXT_BODY, colorText, true));
      TextView body = text(step[2], UiKit.TEXT_LABEL, colorMuted, false);
      body.setPadding(0, dp(2), 0, 0);
      body.setLineSpacing(0, 1.35f);
      texts.addView(body);
      row.addView(texts, new LinearLayout.LayoutParams(0,
          LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
      card.addView(row);
    }
    Button dismiss = new Button(this);
    dismiss.setText("知道了，開始使用");
    stylePrimaryButton(dismiss);
    dismiss.setOnClickListener(view -> {
      getSharedPreferences(UI_PREFS_NAME, MODE_PRIVATE)
          .edit().putBoolean(KEY_ONBOARDING_DISMISSED, true).apply();
      card.animate().alpha(0f).translationY(dp(8)).setDuration(240)
          .withEndAction(() -> card.setVisibility(View.GONE)).start();
    });
    card.addView(dismiss, spacedParams(dp(18)));
    if (onboardingDismissed()) card.setVisibility(View.GONE);
    return card;
  }

  /** About-section re-show: clears the flag and returns to the home card. */
  private void reshowOnboarding() {
    getSharedPreferences(UI_PREFS_NAME, MODE_PRIVATE)
        .edit().putBoolean(KEY_ONBOARDING_DISMISSED, false).apply();
    if (onboardingCard != null) {
      onboardingCard.animate().cancel();
      onboardingCard.setAlpha(1f);
      onboardingCard.setTranslationY(0f);
      onboardingCard.setVisibility(View.VISIBLE);
    }
    showTab(TAB_HOME, true);
  }

  private View statusRow(int iconKind, int tint, String label, TextView value,
      TextView chip, View.OnClickListener action) {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setLayoutParams(new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    row.setMinimumHeight(dp(64));
    row.setPadding(dp(8), dp(10), dp(4), dp(10));
    row.setClickable(true);
    row.addView(iconMedallion(iconKind, tint, 44, 23));
    LinearLayout texts = new LinearLayout(this);
    texts.setOrientation(LinearLayout.VERTICAL);
    texts.setPadding(dp(16), 0, dp(8), 0);
    texts.addView(text(label, UiKit.TEXT_BODY, colorText, true));
    value.setTextSize(UiKit.TEXT_LABEL);
    value.setTextColor(colorMuted);
    value.setPadding(0, dp(2), 0, 0);
    texts.addView(value);
    row.addView(texts, new LinearLayout.LayoutParams(0,
        LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    if (chip != null) row.addView(chip);
    UiKit.IconView chevron = new UiKit.IconView(this, UiKit.ICON_CHEVRON_RIGHT, colorMuted);
    LinearLayout.LayoutParams chevronParams =
        new LinearLayout.LayoutParams(dp(18), dp(18));
    chevronParams.leftMargin = dp(6);
    row.addView(chevron, chevronParams);
    row.setOnClickListener(action);
    UiKit.pressable(row, 0.985f);
    return row;
  }

  // ---- 效果 ----------------------------------------------------------------------

  private View buildEffectPage() {
    LinearLayout root = new LinearLayout(this);
    root.addView(pageHeader("效果", "選一種效果，調整大小、速度與密度，回到 LINE 立刻生效。"));

    LinearLayout hero = card();
    hero.setPadding(dp(12), dp(12), dp(12), dp(12));
    hero.setBackground(UiKit.gradient(theme.nightPlumSoft, theme.nightPlum,
        dp(UiKit.RADIUS_HERO), Color.argb(64, 255, 255, 255), Math.max(1, dp(1))));
    // Top margin comes from card(); the header already spaced the page.
    ((LinearLayout.LayoutParams) hero.getLayoutParams()).topMargin = 0;
    hero.addView(buildPreview(232, true));
    root.addView(hero);

    LinearLayout pickerCard = card();
    pickerCard.addView(text("選擇效果", 13, theme.section, false));
    TextView pickerSub = text("點選即套用，預覽會同步更新。雨絲是細長的雨，不是大顆水滴。",
        UiKit.TEXT_LABEL, colorMuted, false);
    pickerSub.setPadding(0, dp(3), 0, dp(10));
    pickerCard.addView(pickerSub);
    pickerCard.addView(buildEffectPicker());
    root.addView(pickerCard);
    root.addView(buildWeatherCard());
    root.addView(buildPresetCard());

    LinearLayout sliderCard = card();
    sliderCard.addView(text("大小・速度・密度", 13, theme.section, false));
    sizeValue = new TextView(this);
    speedValue = new TextView(this);
    densityValue = new TextView(this);
    sizeSeek = addSlider(sliderCard, "大小", EffectSettings.MIN_SIZE, EffectSettings.MAX_SIZE,
        sizePercent, sizeValue, value -> sizePercent = value);
    speedSeek = addSlider(sliderCard, "速度", EffectSettings.MIN_SPEED, EffectSettings.MAX_SPEED,
        speedPercent, speedValue, value -> speedPercent = value);
    densitySeek = addSlider(sliderCard, "密度", EffectSettings.MIN_DENSITY,
        EffectSettings.MAX_DENSITY, densityPercent, densityValue, value -> densityPercent = value);
    root.addView(sliderCard);

    LinearLayout pagesCard = card();
    pagesCard.addView(text("飄落頁面", 13, theme.section, false));
    TextView pagesSub = text("每個 LINE 頁面單獨開關。", UiKit.TEXT_LABEL, colorMuted, false);
    pagesSub.setPadding(0, dp(3), 0, dp(6));
    pagesCard.addView(pagesSub);
    String[] pageDescs = {
        "聊天室裡飄", "聊天分頁的列表", "主頁分頁", "逛逛／VOOM 分頁",
        "TODAY 分頁", "錢包分頁", "設定、個人檔案等其他畫面"
    };
    for (int page = 0; page < EffectSettings.PAGE_COUNT; page++) {
      final int pageIndex = page;
      if (page > 0) pagesCard.addView(divider(0));
      pageSwitches[page] = new Switch(this);
      pagesCard.addView(switchRow(pageSwitches[page],
          EffectSettings.PAGE_NAMES[page], pageDescs[page],
          (pageEffectsMask & (1 << page)) != 0,
          checked -> {
            if (checked) pageEffectsMask |= (1 << pageIndex);
            else pageEffectsMask &= ~(1 << pageIndex);
            applySettings(true);
          }));
    }
    root.addView(pagesCard);
    return pageScroll(root);
  }


  // ---- 1.0 polish: seasonal effect presets ------------------------------------
  // One tap sets effect + size/speed/density together. Values stay inside the
  // existing slider ranges; manual tweaks afterwards simply un-match the tile.
  private static final String[] PRESET_NAMES = {"春櫻", "夏夜螢火", "秋楓", "冬雪"};
  private static final String[] PRESET_DESCS = {
      "櫻花・輕柔飄落", "螢火蟲・緩慢明滅", "楓葉・翻轉落下", "雪花・細密安靜"};
  private static final String[] PRESET_EFFECTS = {
      EffectSettings.EFFECT_SAKURA, EffectSettings.EFFECT_FIREFLY,
      EffectSettings.EFFECT_MAPLE, EffectSettings.EFFECT_SNOW};
  private static final int[][] PRESET_VALUES = {
      {110, 70, 130}, {90, 60, 80}, {110, 80, 110}, {90, 60, 150}};


  // ---- 1.6.5 天氣連動 ---------------------------------------------------------
  // Settings app fetches Open-Meteo (no key); LINE only receives the mapped
  // effect. Location: preset city, or coarse device location rounded to
  // 0.1 degree (~11km) before any request; precise coords never stored/logged.

  private View buildWeatherCard() {
    LinearLayout card = card();
    card.addView(text("天氣連動", 13, theme.section, false));
    weatherSwitch = new Switch(this);
    card.addView(switchRow(weatherSwitch, "依天氣自動換效果",
        "晴天太陽、雨天雨絲、刮風落葉、夜晚星空。開啟時只把城市或粗略定位"
            + "（四捨五入約 11 公里）送到 Open-Meteo 查天氣，不儲存精確位置。",
        weatherLinkEnabled, checked -> {
          weatherLinkEnabled = checked;
          applySettings(true);
          refreshWeatherUi();
          if (checked) refreshWeather(true);
        }));
    card.addView(divider(0));
    weatherModeSummary = new TextView(this);
    card.addView(menuRow(UiKit.ICON_SPARKLE, colorAccent, "位置方式",
        weatherModeSummary, view -> showWeatherModePicker()));
    card.addView(divider(0));
    weatherCitySummary = new TextView(this);
    card.addView(menuRow(UiKit.ICON_HOME, colorAccent, "城市",
        weatherCitySummary, view -> showWeatherCityPicker()));
    weatherStatusView = text("", UiKit.TEXT_LABEL, colorMuted, false);
    weatherStatusView.setPadding(0, dp(8), 0, dp(2));
    weatherStatusView.setLineSpacing(0, 1.3f);
    weatherStatusView.setOnClickListener(view -> {
      if (weatherLinkEnabled) refreshWeather(true);
    });
    card.addView(weatherStatusView);
    refreshWeatherUi();
    return card;
  }

  private void showWeatherModePicker() {
    String[] modes = {"跟隨定位（粗略）", "自行設定城市"};
    new AlertDialog.Builder(this)
        .setTitle("位置方式")
        .setSingleChoiceItems(modes, weatherFollowLocation ? 0 : 1, (dialog, which) -> {
          dialog.dismiss();
          weatherFollowLocation = which == 0;
          getSharedPreferences(EffectSettings.PREFS_NAME, MODE_PRIVATE).edit()
              .putBoolean(EffectSettings.KEY_WEATHER_FOLLOW_LOCATION,
                  weatherFollowLocation)
              .apply();
          refreshWeatherUi();
          if (weatherFollowLocation) {
            ensureLocationPermission();
          }
          if (weatherLinkEnabled) refreshWeather(true);
        })
        .setNegativeButton("取消", null)
        .show();
  }

  private void showWeatherCityPicker() {
    new AlertDialog.Builder(this)
        .setTitle("選擇城市")
        .setSingleChoiceItems(WeatherLink.CITY_NAMES,
            WeatherLink.cityIndex(weatherCity), (dialog, which) -> {
              dialog.dismiss();
              weatherCity = WeatherLink.CITY_NAMES[which];
              weatherFollowLocation = false;
              getSharedPreferences(EffectSettings.PREFS_NAME, MODE_PRIVATE).edit()
                  .putBoolean(EffectSettings.KEY_WEATHER_FOLLOW_LOCATION, false)
                  .apply();
              applySettings(true);
              refreshWeatherUi();
              if (weatherLinkEnabled) refreshWeather(true);
            })
        .setNegativeButton("取消", null)
        .show();
  }

  private boolean hasCoarseLocation() {
    return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
        == PackageManager.PERMISSION_GRANTED;
  }

  private void ensureLocationPermission() {
    if (!hasCoarseLocation()) {
      requestPermissions(
          new String[] {Manifest.permission.ACCESS_COARSE_LOCATION}, 1650);
    }
  }

  @Override
  public void onRequestPermissionsResult(int requestCode, String[] permissions,
      int[] grantResults) {
    super.onRequestPermissionsResult(requestCode, permissions, grantResults);
    if (requestCode != 1650) return;
    boolean granted = grantResults.length > 0
        && grantResults[0] == PackageManager.PERMISSION_GRANTED;
    if (!granted) {
      // Denied: stay on manual city, never block the feature.
      weatherFollowLocation = false;
      getSharedPreferences(EffectSettings.PREFS_NAME, MODE_PRIVATE).edit()
          .putBoolean(EffectSettings.KEY_WEATHER_FOLLOW_LOCATION, false).apply();
      weatherStatusNote = "未授權定位，改用手動城市";
      refreshWeatherUi();
    }
    if (weatherLinkEnabled) refreshWeather(true);
  }

  private String weatherLocationLabel() {
    if (!weatherFollowLocation) return weatherCity;
    return Double.isNaN(weatherLatRounded) ? "定位中" : "已定位（粗略）";
  }

  private void refreshWeatherUi() {
    if (weatherModeSummary != null) {
      weatherModeSummary.setText(weatherFollowLocation
          ? "跟隨定位（粗略，約 11 公里）" : "自行設定城市");
    }
    if (weatherCitySummary != null) {
      weatherCitySummary.setText(weatherFollowLocation
          ? weatherLocationLabel() + "・點此改手動城市" : weatherCity);
    }
    if (weatherStatusView == null) return;
    if (!weatherLinkEnabled) {
      weatherStatusView.setText("關閉中，效果依上方手動選擇。");
      return;
    }
    if (weatherFetching) {
      weatherStatusView.setText(weatherLocationLabel() + "・更新天氣中…");
      return;
    }
    if (weatherFetchedAt <= 0 || weatherEffect == null) {
      weatherStatusView.setText(weatherLocationLabel()
          + "・尚無天氣資料，點此立即更新；無資料時用手動效果。"
          + (weatherStatusNote.isEmpty() ? "" : "（" + weatherStatusNote + "）"));
      return;
    }
    long ageMin = Math.max(0, (System.currentTimeMillis() - weatherFetchedAt) / 60000L);
    String time = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.TAIWAN)
        .format(new java.util.Date(weatherFetchedAt));
    boolean stale = System.currentTimeMillis() - weatherFetchedAt
        > EffectSettings.WEATHER_MAX_AGE_MS;
    weatherStatusView.setText(weatherLocationLabel() + "・" + weatherLabel
        + " → " + WeatherLink.effectName(weatherEffect)
        + "（密度 " + weatherDensityPercent + "%・速度 " + weatherSpeedPercent + "%）"
        + "\n更新於 " + time + "（" + ageMin + " 分鐘前）"
        + (stale ? "・資料過舊，已退回手動效果，點此更新" : "・點此立即更新")
        + (weatherStatusNote.isEmpty() ? "" : "\n" + weatherStatusNote));
  }

  /** Fetch when cache is older than 30min (or forced). Settings app only. */
  private void refreshWeather(boolean force) {
    if (!weatherLinkEnabled || weatherFetching) return;
    long age = System.currentTimeMillis() - weatherFetchedAt;
    if (!force && weatherFetchedAt > 0 && age < 30L * 60 * 1000) return;
    weatherFetching = true;
    refreshWeatherUi();
    if (weatherFollowLocation && hasCoarseLocation()) {
      requestCoarseLocationThenFetch();
    } else {
      fetchWeatherAsync(WeatherLink.cityIndex(weatherCity), Double.NaN, Double.NaN);
    }
  }

  private void requestCoarseLocationThenFetch() {
    try {
      LocationManager manager = (LocationManager) getSystemService(LOCATION_SERVICE);
      Location last = null;
      if (manager != null) {
        for (String provider : new String[] {
            LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER,
            LocationManager.PASSIVE_PROVIDER}) {
          try {
            Location candidate = manager.getLastKnownLocation(provider);
            if (candidate != null && (last == null
                || candidate.getTime() > last.getTime())) {
              last = candidate;
            }
          } catch (Throwable ignored) {}
        }
      }
      long lastAge = last == null ? Long.MAX_VALUE
          : System.currentTimeMillis() - last.getTime();
      if (last != null && lastAge < 30L * 60 * 1000) {
        onCoarseLocation(last);
        return;
      }
      if (manager == null) {
        fetchWeatherAsync(WeatherLink.cityIndex(weatherCity), Double.NaN, Double.NaN);
        return;
      }
      // One coarse fix, then stop listening; precise value is rounded and dropped.
      LocationListener listener = new LocationListener() {
        @Override public void onLocationChanged(Location location) {
          try { manager.removeUpdates(this); } catch (Throwable ignored) {}
          onCoarseLocation(location);
        }
        @Override public void onProviderDisabled(String provider) {}
        @Override public void onProviderEnabled(String provider) {}
        @Override public void onStatusChanged(String p, int st, Bundle e) {}
      };
      String provider = manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
          ? LocationManager.NETWORK_PROVIDER : LocationManager.GPS_PROVIDER;
      manager.requestLocationUpdates(provider, 0L, 0f, listener, getMainLooper());
      // Fall back to manual city if no fix arrives promptly.
      new android.os.Handler(getMainLooper()).postDelayed(() -> {
        if (weatherFetching) {
          try { manager.removeUpdates(listener); } catch (Throwable ignored) {}
          weatherStatusNote = "定位逾時，暫用" + weatherCity;
          fetchWeatherAsync(WeatherLink.cityIndex(weatherCity), Double.NaN, Double.NaN);
        }
      }, 8000L);
    } catch (Throwable ignored) {
      fetchWeatherAsync(WeatherLink.cityIndex(weatherCity), Double.NaN, Double.NaN);
    }
  }

  private void onCoarseLocation(Location location) {
    // Round to 0.1 degree (~11km) immediately; only the rounded value is kept.
    double lat = Math.round(location.getLatitude() * 10.0) / 10.0;
    double lon = Math.round(location.getLongitude() * 10.0) / 10.0;
    boolean moved = Double.isNaN(weatherLatRounded)
        || Math.abs(lat - weatherLatRounded) >= 0.1
        || Math.abs(lon - weatherLonRounded) >= 0.1;
    weatherLatRounded = lat;
    weatherLonRounded = lon;
    getSharedPreferences(EffectSettings.PREFS_NAME, MODE_PRIVATE).edit()
        .putFloat(EffectSettings.KEY_WEATHER_LAT, (float) lat)
        .putFloat(EffectSettings.KEY_WEATHER_LON, (float) lon)
        .apply();
    if (!moved && weatherFetchedAt > 0
        && System.currentTimeMillis() - weatherFetchedAt < 30L * 60 * 1000) {
      weatherFetching = false;
      refreshWeatherUi();
      return;
    }
    fetchWeatherAsync(-1, lat, lon);
  }

  private void fetchWeatherAsync(int cityIndex, double lat, double lon) {
    new Thread(() -> {
      WeatherLink.Observation obs = cityIndex >= 0
          ? WeatherLink.fetch(cityIndex)
          : WeatherLink.fetchCoords(lat, lon);
      runOnUiThread(() -> {
        weatherFetching = false;
        if (obs == null) {
          weatherStatusNote = "天氣更新失敗（離線或服務無回應），沿用上次資料";
          refreshWeatherUi();
          return;
        }
        WeatherLink.Mapping mapping = WeatherLink.map(
            obs.code, obs.isDay, obs.precipMm, obs.windKmh, obs.gustKmh);
        weatherCode = obs.code;
        weatherIsDay = obs.isDay;
        weatherPrecipMm = obs.precipMm;
        weatherEffect = mapping.effect;
        weatherDensityPercent = mapping.densityPercent;
        weatherSpeedPercent = mapping.speedPercent;
        weatherFetchedAt = obs.fetchedAt;
        weatherLabel = mapping.label;
        weatherWindDirDeg = obs.windDirDeg;
        weatherStatusNote = "";
        applySettings(true);
        refreshWeatherUi();
      });
    }, "sakura-weather").start();
  }

  private View buildPresetCard() {
    LinearLayout card = card();
    card.addView(text("季節預設", 13, theme.section, false));
    TextView sub = text("一鍵套用整組效果與大小、速度、密度，之後仍可微調。",
        UiKit.TEXT_LABEL, colorMuted, false);
    sub.setPadding(0, dp(3), 0, dp(10));
    card.addView(sub);
    LinearLayout column = new LinearLayout(this);
    column.setOrientation(LinearLayout.VERTICAL);
    for (int rowIndex = 0; rowIndex < 2; rowIndex++) {
      LinearLayout row = new LinearLayout(this);
      row.setOrientation(LinearLayout.HORIZONTAL);
      for (int col = 0; col < 2; col++) {
        row.addView(presetTile(rowIndex * 2 + col));
      }
      column.addView(row);
    }
    card.addView(column);
    return card;
  }

  private View presetTile(int index) {
    LinearLayout tile = new LinearLayout(this);
    tile.setOrientation(LinearLayout.VERTICAL);
    tile.setGravity(Gravity.CENTER_VERTICAL);
    tile.setClickable(true);
    tile.setContentDescription(PRESET_NAMES[index] + "預設");
    tile.setPadding(dp(16), dp(12), dp(16), dp(12));
    LinearLayout titleRow = new LinearLayout(this);
    titleRow.setOrientation(LinearLayout.HORIZONTAL);
    titleRow.setGravity(Gravity.CENTER_VERTICAL);
    int effectId = effectIdFor(PRESET_EFFECTS[index]);
    UiKit.IconView icon = new UiKit.IconView(
        this, UiKit.ICON_EFFECT_BASE + effectId, EFFECT_TINTS[effectId]);
    titleRow.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));
    TextView name = text(PRESET_NAMES[index], UiKit.TEXT_BODY, colorText, true);
    name.setPadding(dp(8), 0, 0, 0);
    titleRow.addView(name);
    tile.addView(titleRow);
    TextView desc = text(PRESET_DESCS[index] + "・" + PRESET_VALUES[index][0] + "/"
            + PRESET_VALUES[index][1] + "/" + PRESET_VALUES[index][2] + "%",
        UiKit.TEXT_CAPTION, colorMuted, false);
    desc.setPadding(0, dp(4), 0, 0);
    tile.addView(desc);
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(76), 1f);
    params.setMargins(dp(4), dp(4), dp(4), dp(4));
    tile.setLayoutParams(params);
    tile.setOnClickListener(view -> applyEffectPreset(index));
    UiKit.pressable(tile, 0.96f);
    presetTiles.add(tile);
    return tile;
  }

  private void applyEffectPreset(int index) {
    effect = PRESET_EFFECTS[index];
    sizePercent = PRESET_VALUES[index][0];
    speedPercent = PRESET_VALUES[index][1];
    densityPercent = PRESET_VALUES[index][2];
    if (sizeSeek != null) sizeSeek.setProgress(sizePercent - EffectSettings.MIN_SIZE);
    if (speedSeek != null) speedSeek.setProgress(speedPercent - EffectSettings.MIN_SPEED);
    if (densitySeek != null) {
      densitySeek.setProgress(densityPercent - EffectSettings.MIN_DENSITY);
    }
    refreshEffectTiles();
    applySettings(true);
    Toast.makeText(this, "已套用「" + PRESET_NAMES[index] + "」", Toast.LENGTH_SHORT).show();
  }

  private void refreshPresetTiles() {
    for (int i = 0; i < presetTiles.size(); i++) {
      boolean active = PRESET_EFFECTS[i].equals(effect)
          && PRESET_VALUES[i][0] == sizePercent
          && PRESET_VALUES[i][1] == speedPercent
          && PRESET_VALUES[i][2] == densityPercent;
      presetTiles.get(i).setBackground(UiKit.rounded(
          active ? colorPrimaryContainer : Color.TRANSPARENT,
          dp(UiKit.RADIUS_TILE),
          active ? colorAccent : theme.cardStroke,
          Math.max(1, dp(active ? 2 : 1))));
    }
  }

  /** 3-column tile grid for effect ids 0..10. */
  private View buildEffectPicker() {
    LinearLayout column = new LinearLayout(this);
    column.setOrientation(LinearLayout.VERTICAL);
    LinearLayout row = null;
    for (int id = 0; id < EFFECT_LABELS.length; id++) {
      if (id % 3 == 0) {
        row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        column.addView(row);
      }
      row.addView(effectTile(id));
    }
    // Pad the final row so tiles keep a consistent width.
    int remainder = EFFECT_LABELS.length % 3;
    if (remainder != 0 && row != null) {
      for (int i = remainder; i < 3; i++) {
        View spacer = new View(this);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(84), 1f);
        params.setMargins(dp(4), dp(4), dp(4), dp(4));
        spacer.setLayoutParams(params);
        row.addView(spacer);
      }
    }
    return column;
  }

  private View effectTile(int id) {
    LinearLayout tile = new LinearLayout(this);
    tile.setOrientation(LinearLayout.VERTICAL);
    tile.setGravity(Gravity.CENTER);
    tile.setClickable(true);
    tile.setContentDescription(EFFECT_LABELS[id]);
    UiKit.IconView icon = new UiKit.IconView(
        this, UiKit.ICON_EFFECT_BASE + id, EFFECT_TINTS[id]);
    tile.addView(icon, new LinearLayout.LayoutParams(dp(32), dp(32)));
    TextView label = text(EFFECT_LABELS[id], UiKit.TEXT_LABEL, colorText, false);
    label.setGravity(Gravity.CENTER);
    label.setPadding(0, dp(6), 0, 0);
    tile.addView(label);
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(84), 1f);
    params.setMargins(dp(4), dp(4), dp(4), dp(4));
    tile.setLayoutParams(params);
    tile.setOnClickListener(view -> {
      effect = EffectSettings.effectForId(id);
      refreshEffectTiles();
      applySettings(true);
      // Spring pop on the newly selected tile.
      tile.setScaleX(0.92f);
      tile.setScaleY(0.92f);
      tile.animate().scaleX(1f).scaleY(1f).setDuration(Motion.PRESS_UP_MS)
          .setInterpolator(Motion.press()).start();
    });
    UiKit.pressable(tile, 0.94f);
    effectTiles.add(tile);
    effectTileIcons.add(icon);
    effectTileLabels.add(label);
    return tile;
  }

  private void refreshEffectTiles() {
    int selectedId = effectIdFor(effect);
    for (int id = 0; id < effectTiles.size(); id++) {
      boolean selected = id == selectedId;
      effectTiles.get(id).setBackground(UiKit.rounded(
          selected ? colorPrimaryContainer : Color.TRANSPARENT,
          dp(UiKit.RADIUS_TILE),
          selected ? colorAccent : theme.cardStroke,
          Math.max(1, dp(selected ? 2 : 1))));
      effectTiles.get(id).setElevation(0);
      effectTileIcons.get(id).setColor(
          selected ? EFFECT_TINTS[id]
              : ThemeColors.mix(EFFECT_TINTS[id], colorMuted, 0.35f));
      effectTileLabels.get(id).setTextColor(selected ? colorOnPrimaryContainer : colorText);
      effectTileLabels.get(id).setTypeface(
          selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }
    refreshPresetTiles();
    EffectSettings effective = currentSettings();
    for (TextView chip : effectHeroChips) {
      chip.setText(EffectSettings.EFFECT_OFF.equals(effect)
          ? "目前關閉"
          : effective.weatherFresh()
              ? "天氣：" + WeatherLink.effectName(effective.effectiveEffect())
              : "目前：" + EFFECT_LABELS[selectedId]);
    }
  }

  // ---- settings apply / reset / summaries ---------------------------------------

  private void applySettings(boolean broadcast) {
    EffectSettings settings = currentSettings()
        .withCategoriesJson(Categories.configJson(this));
    Motion.configure(settings);
    updateScrollModes();
    settings.saveCached(this);
    for (SakuraView view : previews) view.setSettings(settings);
    refreshSummaries();
    if (broadcast) {
      Intent intent = new Intent(EffectSettings.ACTION_SETTINGS_CHANGED);
      intent.setPackage(EffectSettings.LINE_PACKAGE);
      intent.putExtras(settings.toBundle());
      sendBroadcast(intent);
      showTopBanner("已同步到 LINE");
    }
  }

  private void updateScrollModes() {
    int mode = scrollOverscrollPercent <= 0
        ? View.OVER_SCROLL_NEVER : View.OVER_SCROLL_ALWAYS;
    for (View page : tabPages) setScrollModeDeep(page, mode, 0);
    for (View page : detailPages) setScrollModeDeep(page, mode, 0);
  }

  private void setScrollModeDeep(View view, int mode, int depth) {
    if (view == null || depth > 3) return;
    if (view instanceof SmoothScrollView) view.setOverScrollMode(mode);
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) {
        setScrollModeDeep(group.getChildAt(i), mode, depth + 1);
      }
    }
  }

  /** NotificationBanner-style top banner (settings app; style/hold tunable). */
  private void showTopBanner(String message) {
    if (rootFrame == null || bannerStyle == null
        || EffectSettings.BANNER_NONE.equals(bannerStyle)) return;
    if (topBanner != null && topBanner.getParent() instanceof ViewGroup) {
      ((ViewGroup) topBanner.getParent()).removeView(topBanner);
    }
    TextView banner = text(message, UiKit.TEXT_LABEL, colorOnAccent, true);
    banner.setGravity(Gravity.CENTER);
    banner.setPadding(dp(18), dp(12), dp(18), dp(12));
    banner.setBackground(UiKit.rounded(colorAccent, dp(16), 0, 0));
    banner.setElevation(dp(10));
    FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
    params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
    params.topMargin = dp(14);
    rootFrame.addView(banner, params);
    topBanner = banner;
    banner.animate().cancel();
    switch (bannerStyle) {
      case EffectSettings.BANNER_FADE:
        banner.setAlpha(0f);
        banner.animate().alpha(1f).setDuration(220)
            .setInterpolator(Motion.snappy()).start();
        break;
      case EffectSettings.BANNER_POP:
        banner.setScaleX(0.7f); banner.setScaleY(0.7f); banner.setAlpha(0f);
        banner.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(360)
            .setInterpolator(Motion.bouncy()).start();
        break;
      default: // slide
        banner.setTranslationY(-dp(70));
        banner.animate().translationY(0f).setDuration(360)
            .setInterpolator(Motion.snappy()).start();
        break;
    }
    banner.postDelayed(() -> {
      if (topBanner != banner) return;
      banner.animate().alpha(0f).translationY(-dp(24)).setDuration(240)
          .withEndAction(() -> {
            if (banner.getParent() instanceof ViewGroup) {
              ((ViewGroup) banner.getParent()).removeView(banner);
            }
            if (topBanner == banner) topBanner = null;
          }).start();
    }, bannerHoldMs);
  }

  private void resetSettings() {
    effect = EffectSettings.EFFECT_SAKURA;
    sizePercent = 100;
    speedPercent = 100;
    densityPercent = 100;
    if (sizeSeek != null) sizeSeek.setProgress(100 - EffectSettings.MIN_SIZE);
    if (speedSeek != null) speedSeek.setProgress(100 - EffectSettings.MIN_SPEED);
    if (densitySeek != null) densitySeek.setProgress(100 - EffectSettings.MIN_DENSITY);
    categoriesEnabled = true;
    if (categoriesSwitch != null) categoriesSwitch.setChecked(true);
    nativeMergeEnabled = true;
    if (nativeMergeSwitch != null) nativeMergeSwitch.setChecked(true);
    pageEffectsMask = 1 << EffectSettings.PAGE_CHAT_ROOM;
    for (int page = 0; page < EffectSettings.PAGE_COUNT; page++) {
      if (pageSwitches[page] != null) {
        pageSwitches[page].setChecked(page == EffectSettings.PAGE_CHAT_ROOM);
      }
    }
    showUnreadFolder = true;
    if (unreadFolderSwitch != null) unreadFolderSwitch.setChecked(true);
    loadTuningFrom(EffectSettings.defaults());
    applyAnimationPreset(100, EffectSettings.TRANSITION_IOS_PUSH,
        EffectSettings.MESSAGE_DEFAULT, 100, false, false, false, false);
    refreshTuningUi();
    refreshEffectTiles();
    applySettings(true);
    Toast.makeText(this, "已恢復預設", Toast.LENGTH_SHORT).show();
  }

  private String effectSummaryText() {
    if (EffectSettings.EFFECT_OFF.equals(effect)) return "目前關閉";
    if (weatherLinkEnabled && weatherEffect != null && weatherFetchedAt > 0
        && System.currentTimeMillis() - weatherFetchedAt
            <= EffectSettings.WEATHER_MAX_AGE_MS) {
      return "天氣連動・" + weatherLocationLabel() + weatherLabel + " → "
          + WeatherLink.effectName(weatherEffect);
    }
    return EFFECT_LABELS[effectIdFor(effect)]
        + "・大小 " + sizePercent + "%・速度 " + speedPercent
        + "%・密度 " + densityPercent + "%・飄落頁面 "
        + Integer.bitCount(pageEffectsMask) + "/" + EffectSettings.PAGE_COUNT;
  }

  private String categorySummaryText() {
    if (!categoriesEnabled) return "目前關閉";
    return (nativeMergeEnabled ? "原生合併開啟" : "懸浮 chip 模式")
        + "・" + config.categories.size() + " 個分類・已指派 "
        + config.assignments.size() + " 個聊天";
  }


  private String animSummaryText() {
    String transition = EffectSettings.transitionName(transitionStyle);
    return transition + "・速度 " + animSpeedPercent + "%・右滑返回"
        + (swipeBack ? "開" : "關");
  }

  /** Live status lines on 首頁 and 更多. */
  private void refreshSummaries() {
    if (homeEffectValue != null) homeEffectValue.setText(effectSummaryText());
    if (homeStatEffect != null) homeStatEffect.setText(EFFECT_LABELS[effectIdFor(effect)]);
    if (homeStatCategories != null && config != null) {
      homeStatCategories.setText(String.valueOf(config.categories.size()));
    }
    if (homeCategoryValue != null && config != null) {
      homeCategoryValue.setText(categorySummaryText());
    }
    if (homeAnimValue != null) homeAnimValue.setText(animSummaryText());
    if (moreAnimSummary != null) moreAnimSummary.setText(animSummaryText());
    if (homeAppearanceValue != null) {
      homeAppearanceValue.setText((materialYou
          ? "Material You 動態取色" : "櫻花粉主題")
          + (amoled ? "・AMOLED 純黑" : "")
          + (accentColor != 0 ? "・" + accentName(accentColor) : ""));
    }
    if (homeDiagValue != null) {
      homeDiagValue.setText(ProbeReceiver.diagnosticsText(this) != null
          ? "有診斷資料，點開可複製" : "診斷、使用說明與恢復預設");
    }
    if (moreAppearanceSummary != null) {
      moreAppearanceSummary.setText((materialYou
          ? "Material You 動態取色" : "櫻花粉主題")
          + (amoled ? "・AMOLED 純黑" : "")
          + (accentColor != 0 ? "・" + accentName(accentColor) : ""));
    }
    if (moreDiagSummary != null) {
      moreDiagSummary.setText(ProbeReceiver.diagnosticsText(this) != null
          ? "有診斷資料，點開可複製"
          : "Hook 狀態與崩潰報告");
    }
    if (homeEffectChip != null) setChip(homeEffectChip,
        !EffectSettings.EFFECT_OFF.equals(effect), EFFECT_LABELS[effectIdFor(effect)]);
    if (homeCategoryChip != null) setChip(homeCategoryChip, categoriesEnabled,
        categoriesEnabled ? config.categories.size() + " 個分類" : "已關閉");
    if (homeAnimChip != null) setChip(homeAnimChip, swipeBack,
        swipeBack ? "右滑返回開" : animSpeedPercent + "%");
    refreshEffectTiles();
  }

  // ---- 分類 ----------------------------------------------------------------------

  private View buildCategoryPage() {
    LinearLayout root = new LinearLayout(this);
    root.addView(pageHeader("分類",
        "家人／工作／朋友／重要，併入 LINE 原生分類列，同一個聊天可屬於多個分類。"));

    LinearLayout switches = card();
    ((LinearLayout.LayoutParams) switches.getLayoutParams()).topMargin = 0;
    categoriesSwitch = new Switch(this);
    switches.addView(switchRow(categoriesSwitch,
        "顯示自訂分類", "在原生分類列後顯示自訂分類", categoriesEnabled,
        checked -> { categoriesEnabled = checked; applySettings(true); }));
    switches.addView(divider(0));
    nativeMergeSwitch = new Switch(this);
    switches.addView(switchRow(nativeMergeSwitch,
        "真正併入原生分類", "原生渲染＋原生篩選，不支援時自動退回懸浮 chip", nativeMergeEnabled,
        checked -> { nativeMergeEnabled = checked; applySettings(true); }));
    switches.addView(divider(0));
    unreadFolderSwitch = new Switch(this);
    switches.addView(switchRow(unreadFolderSwitch,
        "顯示未讀分類", "自動分類：所有有未讀訊息的聊天（含群組）", showUnreadFolder,
        checked -> { showUnreadFolder = checked; applySettings(true); }));
    root.addView(switches);

    LinearLayout noteCard = quietGroup();
    ((LinearLayout.LayoutParams) noteCard.getLayoutParams()).topMargin = dp(18);
    TextView note = text(
        "先在 LINE「主頁 → 設定 → LINE Labs」開啟「聊天室分類」。開啟原生合併時，"
            + "自訂分類會直接出現在 LINE 原生分類列裡，點了由 LINE 自己篩選聊天列表；"
            + "最後一顆「編輯」可以新增／改名／刪除分類與勾選聊天。"
            + "若 LINE 版本不支援原生合併，會自動退回懸浮 chip 列。"
            + "分類也可以在這裡編輯，兩邊會自動同步。",
        UiKit.TEXT_LABEL, colorMuted, false);
    note.setPadding(dp(8), 0, dp(8), 0);
    note.setLineSpacing(0, 1.4f);
    noteCard.addView(note);
    root.addView(noteCard);

    root.addView(buildCategoryManager());
    return pageScroll(root);
  }

  private View buildCategoryManager() {
    LinearLayout column = new LinearLayout(this);
    column.setOrientation(LinearLayout.VERTICAL);

    LinearLayout listCard = card();
    listCard.addView(text("分類列表", 13, theme.section, false));
    TextView listSub = text("點分類切換要編輯的分類，數字是已指派聊天數",
        UiKit.TEXT_LABEL, colorMuted, false);
    listSub.setPadding(0, dp(3), 0, dp(6));
    listCard.addView(listSub);
    HorizontalScrollView chipScroll = new HorizontalScrollView(this);
    chipScroll.setHorizontalScrollBarEnabled(false);
    categoryChipRow = new LinearLayout(this);
    categoryChipRow.setOrientation(LinearLayout.HORIZONTAL);
    chipScroll.addView(categoryChipRow);
    listCard.addView(chipScroll);
    LinearLayout actions = new LinearLayout(this);
    actions.setOrientation(LinearLayout.HORIZONTAL);
    actions.addView(actionButton("新增", view -> promptCategoryName(null)));
    actions.addView(actionButton("改名", view -> promptCategoryName(selectedCategory())));
    Button deleteButton = actionButton("刪除", view -> confirmDeleteCategory());
    deleteButton.setTextColor(theme.error);
    actions.addView(deleteButton);
    listCard.addView(actions);
    column.addView(listCard);

    LinearLayout assignCard = card();
    assignCard.addView(text("勾選聊天", 13, theme.section, false));
    TextView assignSub = text("搜尋後勾選加入目前分類；同一聊天可屬於多個分類",
        UiKit.TEXT_LABEL, colorMuted, false);
    assignSub.setPadding(0, dp(3), 0, dp(10));
    assignCard.addView(assignSub);

    LinearLayout syncRow = new LinearLayout(this);
    syncRow.setOrientation(LinearLayout.HORIZONTAL);
    syncRow.setGravity(Gravity.CENTER_VERTICAL);
    Button sync = new Button(this);
    sync.setText("同步聊天清單");
    styleTonalButton(sync);
    sync.setLayoutParams(new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT, dp(52)));
    sync.setPadding(dp(20), 0, dp(20), 0);
    sync.setOnClickListener(view -> requestChatListSync());
    syncRow.addView(sync);
    syncStatus = text("", UiKit.TEXT_LABEL, colorMuted, false);
    syncStatus.setPadding(dp(12), 0, 0, 0);
    syncStatus.setLineSpacing(0, 1.3f);
    syncRow.addView(syncStatus, new LinearLayout.LayoutParams(0,
        LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    assignCard.addView(syncRow);

    chatSearch = new EditText(this);
    chatSearch.setHint("搜尋聊天名稱，勾選加入目前分類");
    chatSearch.setSingleLine(true);
    chatSearch.setTextColor(colorText);
    chatSearch.setHintTextColor(colorMuted);
    chatSearch.setTextSize(UiKit.TEXT_BODY);
    chatSearch.setMinimumHeight(dp(54));
    chatSearch.setPadding(dp(20), dp(10), dp(20), dp(10));
    chatSearch.setBackground(UiKit.rounded(theme.surfaceContainerLow, dp(18),
        theme.cardStroke, Math.max(1, dp(1))));
    LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    searchParams.topMargin = dp(12);
    chatSearch.setLayoutParams(searchParams);
    chatSearch.addTextChangedListener(new TextWatcher() {
      @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

      @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
        refreshChatChecklist();
      }

      @Override public void afterTextChanged(Editable s) {}
    });
    assignCard.addView(chatSearch);

    chatChecklist = new LinearLayout(this);
    chatChecklist.setOrientation(LinearLayout.VERTICAL);
    assignCard.addView(chatChecklist);
    column.addView(assignCard);
    refreshCategoryChips();
    return column;
  }

  private Categories.Category selectedCategory() {
    return selectedCategoryId == null ? null : config.byId(selectedCategoryId);
  }

  private void refreshCategoryChips() {
    if (categoryChipRow == null) return;
    categoryChipRow.removeAllViews();
    for (Categories.Category category : config.categories) {
      Button chip = new Button(this);
      int count = config.chatIdsIn(category.id).size();
      chip.setText(category.name + "・" + count);
      chip.setAllCaps(false);
      chip.setTextSize(14);
      boolean selected = category.id.equals(selectedCategoryId);
      chip.setBackground(UiKit.rounded(
          selected ? category.color : Color.TRANSPARENT, dp(999),
          category.color, Math.max(1, dp(selected ? 1 : 2))));
      chip.setTextColor(selected ? Color.WHITE : colorText);
      chip.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
      chip.setPadding(dp(18), 0, dp(18), 0);
      LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
          LinearLayout.LayoutParams.WRAP_CONTENT, dp(50));
      params.setMargins(dp(4), dp(6), dp(4), dp(6));
      chip.setLayoutParams(params);
      UiKit.pressable(chip, 0.94f);
      chip.setOnClickListener(view -> {
        selectedCategoryId = category.id;
        refreshCategoryChips();
        refreshChatChecklist();
      });
      categoryChipRow.addView(chip);
    }
  }

  private void promptCategoryName(Categories.Category existing) {
    EditText input = new EditText(this);
    input.setSingleLine(true);
    input.setHint("分類名稱（最多 8 字）");
    input.setTextColor(colorText);
    input.setHintTextColor(colorMuted);
    input.setPadding(dp(20), dp(12), dp(20), dp(12));
    input.setBackground(UiKit.rounded(theme.surfaceContainerLow, dp(999),
        theme.cardStroke, Math.max(1, dp(1))));
    if (existing != null) input.setText(existing.name);
    new AlertDialog.Builder(this)
        .setTitle(existing == null ? "新增分類" : "改名")
        .setView(input)
        .setNegativeButton("取消", null)
        .setPositiveButton("確定", (dialog, which) -> {
          String name = input.getText().toString().trim();
          if (name.isEmpty()) return;
          if (name.length() > 8) name = name.substring(0, 8);
          if (existing == null) {
            String id = "cat" + System.currentTimeMillis();
            config.categories.add(new Categories.Category(
                id, name, Categories.customColor(config.categories.size())));
            selectedCategoryId = id;
          } else {
            existing.name = name;
          }
          saveConfigAndPush();
        })
        .show();
  }

  private void confirmDeleteCategory() {
    Categories.Category category = selectedCategory();
    if (category == null) return;
    if (config.categories.size() <= 1) {
      Toast.makeText(this, "至少保留一個分類", Toast.LENGTH_SHORT).show();
      return;
    }
    new AlertDialog.Builder(this)
        .setTitle("刪除「" + category.name + "」？")
        .setMessage("裡面的聊天指派會一併移除，聊天本身不受影響。")
        .setNegativeButton("取消", null)
        .setPositiveButton("刪除", (dialog, which) -> {
          config.categories.remove(category);
          config.removeCategoryAssignments(category.id);
          selectedCategoryId = config.categories.get(0).id;
          saveConfigAndPush();
        })
        .show();
  }

  private void saveConfigAndPush() {
    Categories.saveConfig(this, config);
    refreshCategoryChips();
    refreshChatChecklist();
    applySettings(true);
  }

  private void requestChatListSync() {
    Intent intent = new Intent(Categories.ACTION_REQUEST_CHAT_LIST);
    intent.setPackage(EffectSettings.LINE_PACKAGE);
    sendBroadcast(intent);
    if (syncStatus != null) syncStatus.setText("已要求 LINE 同步…");
    Toast.makeText(this, "若沒反應，先打開 LINE 聊天分頁再回來同步", Toast.LENGTH_SHORT).show();
  }

  private void refreshChatChecklist() {
    if (chatChecklist == null) return;
    List<Categories.ChatInfo> chats = Categories.loadChatList(this);
    long receivedAt = Categories.chatListReceivedAt(this);
    if (syncStatus != null) {
      syncStatus.setText(chats.isEmpty()
          ? "尚無聊天清單，先開 LINE 聊天分頁"
          : "共 " + chats.size() + " 個聊天"
              + (receivedAt > 0
                  ? "・" + new java.text.SimpleDateFormat("HH:mm").format(receivedAt) + " 同步"
                  : ""));
    }
    chatChecklist.removeAllViews();
    String query = chatSearch == null ? "" : chatSearch.getText().toString().trim().toLowerCase();
    int shown = 0;
    for (Categories.ChatInfo chat : chats) {
      if (!query.isEmpty() && !chat.name.toLowerCase().contains(query)) continue;
      if (++shown > 300) break;
      chatChecklist.addView(chatCheckRow(chat));
    }
    if (shown == 0) {
      TextView empty = text(chats.isEmpty()
              ? "還沒收到聊天清單。打開 LINE 聊天分頁（模組會自動同步），或按「同步聊天清單」。"
              : "沒有符合搜尋的聊天。",
          UiKit.TEXT_BODY, colorText, false);
      empty.setPadding(0, dp(12), 0, dp(8));
      empty.setLineSpacing(0, 1.35f);
      chatChecklist.addView(empty);
    }
  }

  private View chatCheckRow(Categories.ChatInfo chat) {
    boolean assigned = config.isAssigned(chat.id, selectedCategoryId);
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(dp(12), dp(10), dp(14), dp(10));
    row.setMinimumHeight(dp(60));
    row.setBackground(UiKit.rounded(
        assigned ? colorPrimaryContainer : Color.TRANSPARENT,
        dp(UiKit.RADIUS_TILE),
        assigned ? colorAccent : theme.cardStroke,
        Math.max(1, dp(1))));
    LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    rowParams.topMargin = dp(8);
    row.setLayoutParams(rowParams);
    CheckBox check = new CheckBox(this);
    check.setButtonTintList(ColorStateList.valueOf(colorAccent));
    check.setChecked(assigned);
    check.setOnCheckedChangeListener((button, checked) -> {
      if (selectedCategoryId == null) return;
      // Multi-category: check adds this membership only, uncheck removes only it;
      // the chat's other categories are untouched.
      if (checked) config.addAssignment(chat.id, selectedCategoryId);
      else config.removeAssignment(chat.id, selectedCategoryId);
      Categories.saveConfig(this, config);
      refreshCategoryChips();
      refreshChatChecklist();
      applySettings(true);
    });
    row.addView(check);
    LinearLayout texts = new LinearLayout(this);
    texts.setOrientation(LinearLayout.VERTICAL);
    texts.setPadding(dp(6), 0, 0, 0);
    texts.addView(text(chat.name, UiKit.TEXT_BODY, colorText, assigned));
    String detail = chat.type == null ? "" : chat.type;
    List<Categories.Category> memberships = config.categoriesOf(chat.id);
    if (!memberships.isEmpty()) {
      StringBuilder names = new StringBuilder();
      for (Categories.Category member : memberships) {
        if (names.length() > 0) names.append("、");
        names.append(member.name);
      }
      detail += (detail.isEmpty() ? "" : "・") + "在「" + names + "」";
    }
    if (!detail.isEmpty()) {
      TextView detailView = text(detail, UiKit.TEXT_CAPTION, colorMuted, false);
      detailView.setPadding(0, dp(2), 0, 0);
      texts.addView(detailView);
    }
    row.addView(texts, new LinearLayout.LayoutParams(0,
        LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    // Membership colour dots on the right.
    for (Categories.Category member : memberships) {
      View dot = new View(this);
      GradientDrawable dotBg = new GradientDrawable();
      dotBg.setShape(GradientDrawable.OVAL);
      dotBg.setColor(member.color);
      dotBg.setStroke(Math.max(1, dp(1)), colorSurface);
      dot.setBackground(dotBg);
      LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dp(14), dp(14));
      dotParams.setMargins(dp(3), 0, 0, 0);
      dotParams.gravity = Gravity.CENTER_VERTICAL;
      dot.setLayoutParams(dotParams);
      row.addView(dot);
    }
    row.setClickable(true);
    row.setOnClickListener(view -> check.setChecked(!check.isChecked()));
    UiKit.pressable(row, 0.99f);
    return row;
  }

  // ---- 效能 (1.0.4 visual dashboard + optional root) --------------------------

  private View buildPerfPage() {
    LinearLayout root = new LinearLayout(this);
    root.addView(pageHeader("效能", "電池、記憶體與 LINE 卡頓，一眼看懂；Root 為可選進階工具。"));
    dashStatusLine = text("狀態：讀取中…（本頁每 2 秒自動更新）",
        UiKit.TEXT_LABEL, colorMuted, false);
    dashStatusLine.setPadding(dp(4), 0, dp(4), dp(12));
    root.addView(dashStatusLine);

    // Hero: battery gauge + key stats.
    LinearLayout hero = card();
    ((LinearLayout.LayoutParams) hero.getLayoutParams()).topMargin = 0;
    LinearLayout heroRow = new LinearLayout(this);
    heroRow.setOrientation(LinearLayout.HORIZONTAL);
    heroRow.setGravity(Gravity.CENTER_VERTICAL);
    dashGauge = new PerfDashboard.GaugeView(this, theme);
    heroRow.addView(dashGauge, new LinearLayout.LayoutParams(dp(148), dp(148)));
    LinearLayout stats = new LinearLayout(this);
    stats.setOrientation(LinearLayout.VERTICAL);
    stats.setPadding(dp(14), 0, 0, 0);
    dashDeviceLine = text("讀取裝置資訊中…", UiKit.TEXT_BODY, colorTitle, true);
    dashDeviceLine.setLineSpacing(0, 1.3f);
    stats.addView(dashDeviceLine);
    dashBatteryStats = text("", UiKit.TEXT_LABEL, colorMuted, false);
    dashBatteryStats.setLineSpacing(0, 1.45f);
    dashBatteryStats.setPadding(0, dp(6), 0, 0);
    stats.addView(dashBatteryStats);
    heroRow.addView(stats, new LinearLayout.LayoutParams(0,
        LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    hero.addView(heroRow);
    root.addView(hero);

    root.addView(sectionLabel("記憶體與儲存"));
    LinearLayout memory = card();
    memory.addView(text("記憶體與儲存", 13, theme.section, false));
    dashRamLabel = text("RAM 讀取中…", UiKit.TEXT_LABEL, colorMuted, false);
    dashRamLabel.setPadding(0, dp(10), 0, dp(6));
    memory.addView(dashRamLabel);
    dashRamBar = new PerfDashboard.UsageBarView(this, theme);
    memory.addView(dashRamBar, new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, dp(14)));
    dashStorageLabel = text("儲存讀取中…", UiKit.TEXT_LABEL, colorMuted, false);
    dashStorageLabel.setPadding(0, dp(16), 0, dp(6));
    memory.addView(dashStorageLabel);
    dashStorageBar = new PerfDashboard.UsageBarView(this, theme);
    memory.addView(dashStorageBar, new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, dp(14)));
    root.addView(memory);

    root.addView(sectionLabel("LINE 狀態"));
    LinearLayout line = card();
    line.addView(text("LINE 狀態", 13, theme.section, false));
    dashLineStats = text("尚無 LINE 效能報告：需 NPatch 重新打包 LINE（嵌入 Sakura）並開啟 LINE 使用一段時間，報告會自動回傳；也可按下方重新整理向 LINE 索取。",
        UiKit.TEXT_LABEL, colorMuted, false);
    dashLineStats.setLineSpacing(0, 1.45f);
    dashLineStats.setPadding(0, dp(6), 0, dp(8));
    line.addView(dashLineStats);
    dashHeapBar = new PerfDashboard.UsageBarView(this, theme);
    line.addView(dashHeapBar, new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, dp(14)));
    dashMemoryCaption = text("LINE heap 趨勢", UiKit.TEXT_LABEL, colorText, true);
    dashMemoryCaption.setPadding(0, dp(16), 0, dp(4));
    line.addView(dashMemoryCaption);
    dashMemoryTrend = new PerfDashboard.TrendView(this, theme);
    line.addView(dashMemoryTrend, new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, dp(110)));
    root.addView(line);

    root.addView(sectionLabel("耗電趨勢"));
    LinearLayout battery = card();
    battery.addView(text("耗電趨勢", 13, theme.section, false));
    dashBatteryCaption = text("電池電量取樣（開啟本頁時記錄，保留 7 天）",
        UiKit.TEXT_LABEL, colorMuted, false);
    dashBatteryCaption.setPadding(0, dp(4), 0, dp(4));
    battery.addView(dashBatteryCaption);
    dashBatteryTrend = new PerfDashboard.TrendView(this, theme);
    battery.addView(dashBatteryTrend, new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, dp(110)));
    root.addView(battery);

    root.addView(sectionLabel("App 前景時間（24 小時）"));
    LinearLayout apps = card();
    apps.addView(text("App 前景時間（24 小時）", 13, theme.section, false));
    dashTopApps = new PerfDashboard.HBarView(this, theme);
    LinearLayout.LayoutParams appsParams = new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    appsParams.topMargin = dp(10);
    apps.addView(dashTopApps, appsParams);
    Button usageButton = new Button(this);
    usageButton.setText("授權 App 用量");
    styleTonalButton(usageButton);
    usageButton.setOnClickListener(view -> {
      if (DeviceReport.hasUsageAccess(this)) {
        Toast.makeText(this, "已授權", Toast.LENGTH_SHORT).show();
        refreshDashboard();
      } else {
        Toast.makeText(this, "在系統設定找到 Sakura 並允許使用情形存取權",
            Toast.LENGTH_LONG).show();
        try {
          startActivity(DeviceReport.usageAccessIntent());
        } catch (Throwable ignored) {
          Toast.makeText(this, "無法開啟系統設定", Toast.LENGTH_SHORT).show();
        }
      }
    });
    apps.addView(usageButton, spacedParams(dp(12)));
    root.addView(apps);

    root.addView(buildRootCard());

    // Actions: refresh + copy reports (text reports kept from 1.0.1/1.0.3).
    LinearLayout actions = quietGroup();
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    Button refresh = new Button(this);
    refresh.setText("重新整理");
    stylePrimaryButton(refresh);
    refresh.setOnClickListener(view -> {
      Intent intent = new Intent(PerfDiag.ACTION_REQUEST_PERF);
      intent.setPackage(EffectSettings.LINE_PACKAGE);
      sendBroadcast(intent);
      refreshDashboard();
    });
    LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(0, dp(52), 1f);
    refreshParams.setMargins(0, 0, dp(4), 0);
    row.addView(refresh, refreshParams);
    Button copyDevice = new Button(this);
    copyDevice.setText("複製手機報告");
    styleTonalButton(copyDevice);
    copyDevice.setOnClickListener(view -> copyText("sakura-device",
        DeviceReport.build(this, deviceIncludeUsage), "手機效能報告已複製"));
    LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(0, dp(52), 1f);
    copyParams.setMargins(dp(4), 0, 0, 0);
    row.addView(copyDevice, copyParams);
    actions.addView(row);
    Button copyPerf = new Button(this);
    copyPerf.setText("複製 LINE 效能報告");
    styleTonalButton(copyPerf);
    copyPerf.setOnClickListener(view -> {
      String result = ProbeReceiver.perfText(this);
      if (result == null) {
        Toast.makeText(this, "尚無 LINE 效能報告", Toast.LENGTH_SHORT).show();
      } else {
        copyText("sakura-perf", result, "LINE 效能報告已複製");
      }
    });
    actions.addView(copyPerf, spacedParams(dp(10)));
    root.addView(actions);
    return pageScroll(root);
  }

  private void copyText(String label, String value, String toast) {
    android.content.ClipboardManager clipboard =
        (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText(label, value));
    Toast.makeText(this, toast, Toast.LENGTH_SHORT).show();
  }

  /** Optional root section: nothing runs until the user taps 取得 Root. */
  private View buildRootCard() {
    LinearLayout card = card();
    card.addView(text("Root 進階工具（可選）", 13, theme.section, false));
    TextView note = text(
        "不需要 Root 也能用上面的全部功能。Root 只在你按下按鈕時才會請求，"
            + "用來讀取系統電池／記憶體資訊、清理 App 快取與停止指定程序；"
            + "清理與停止都會先跳確認。",
        UiKit.TEXT_LABEL, colorMuted, false);
    note.setLineSpacing(0, 1.35f);
    note.setPadding(0, dp(4), 0, dp(8));
    card.addView(note);
    rootStatusView = text(RootTools.suBinaryPresent()
            ? "狀態：偵測到 su，尚未請求授權"
            : "狀態：未偵測到 su（此裝置可能未 Root），其餘功能不受影響",
        UiKit.TEXT_LABEL, colorText, true);
    card.addView(rootStatusView);
    Button request = new Button(this);
    request.setText("取得 Root 授權");
    stylePrimaryButton(request);
    request.setOnClickListener(view -> {
      rootStatusView.setText("狀態：請求 Root 中…（請在系統彈窗允許）");
      new Thread(() -> {
        RootTools.Result result = RootTools.requestRoot();
        runOnUiThread(() -> {
          rootGranted = result.ok;
          rootStatusView.setText(result.ok
              ? "狀態：Root 已授權"
              : "狀態：未取得 Root（" + firstLine(result.output) + "）");
          rootActions.setVisibility(result.ok ? View.VISIBLE : View.GONE);
          if (result.ok) loadRootMemInfo();
        });
      }).start();
    });
    card.addView(request, spacedParams(dp(12)));

    rootActions = new LinearLayout(this);
    rootActions.setOrientation(LinearLayout.VERTICAL);
    rootActions.setVisibility(View.GONE);
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    Button batteryDump = new Button(this);
    batteryDump.setText("電池資訊");
    styleTonalButton(batteryDump);
    batteryDump.setOnClickListener(view -> runRootTask("讀取電池資訊中…",
        () -> RootTools.batteryDump().output));
    LinearLayout.LayoutParams batteryParams = new LinearLayout.LayoutParams(0, dp(52), 1f);
    batteryParams.setMargins(0, 0, dp(4), 0);
    row.addView(batteryDump, batteryParams);
    Button memInfo = new Button(this);
    memInfo.setText("記憶體程序");
    styleTonalButton(memInfo);
    memInfo.setOnClickListener(view -> loadRootMemInfo());
    LinearLayout.LayoutParams memParams = new LinearLayout.LayoutParams(0, dp(52), 1f);
    memParams.setMargins(dp(4), 0, 0, 0);
    row.addView(memInfo, memParams);
    rootActions.addView(row, spacedParams(dp(10)));
    Button trim = new Button(this);
    trim.setText("清理 App 快取");
    styleTonalButton(trim);
    trim.setOnClickListener(view -> new AlertDialog.Builder(this)
        .setTitle("清理 App 快取？")
        .setMessage("會請系統清除各 App 的快取資料（不刪聊天記錄與 App 資料）。"
            + "清理後部分 App 首次開啟會重新載入圖片，屬正常現象。")
        .setNegativeButton("取消", null)
        .setPositiveButton("清理", (dialog, which) -> runRootTask("清理快取中…", () -> {
          RootTools.Result result = RootTools.trimCaches();
          return result.ok ? "快取清理完成" : "清理失敗：" + firstLine(result.output);
        }))
        .show());
    rootActions.addView(trim, spacedParams(dp(10)));
    TextView procTitle = text("記憶體占用最高程序（PSS，點列可停止）",
        UiKit.TEXT_LABEL, colorText, true);
    procTitle.setPadding(0, dp(16), 0, dp(4));
    rootActions.addView(procTitle);
    rootProcChart = new PerfDashboard.HBarView(this, theme);
    rootActions.addView(rootProcChart);
    rootProcRows = new LinearLayout(this);
    rootProcRows.setOrientation(LinearLayout.VERTICAL);
    rootActions.addView(rootProcRows);
    rootOutputView = text("", 12, colorText, false);
    rootOutputView.setTypeface(Typeface.MONOSPACE);
    rootOutputView.setTextIsSelectable(true);
    rootOutputView.setPadding(dp(14), dp(14), dp(14), dp(14));
    rootOutputView.setBackground(UiKit.rounded(theme.surfaceContainerLow, dp(16),
        theme.cardStroke, Math.max(1, dp(1))));
    rootOutputView.setVisibility(View.GONE);
    rootActions.addView(rootOutputView, spacedParams(dp(12)));
    card.addView(rootActions);
    return card;
  }

  private interface RootTask {
    String run();
  }

  private void runRootTask(String busyText, RootTask task) {
    if (!rootGranted) {
      Toast.makeText(this, "請先取得 Root 授權", Toast.LENGTH_SHORT).show();
      return;
    }
    rootOutputView.setVisibility(View.VISIBLE);
    rootOutputView.setText(busyText);
    new Thread(() -> {
      String output;
      try {
        output = task.run();
      } catch (Throwable error) {
        output = "失敗：" + error.getClass().getSimpleName();
      }
      String shown = output == null || output.isEmpty() ? "（無輸出）" : output;
      runOnUiThread(() -> rootOutputView.setText(shown));
    }).start();
  }

  private void loadRootMemInfo() {
    if (!rootGranted) return;
    rootOutputView.setVisibility(View.VISIBLE);
    rootOutputView.setText("讀取記憶體程序中…");
    new Thread(() -> {
      RootTools.MemInfo info = RootTools.memInfo(10);
      runOnUiThread(() -> {
        rootOutputView.setText(info.summary.isEmpty() ? "（無摘要）" : info.summary);
        List<PerfDashboard.HBarView.Row> rows = new ArrayList<>();
        for (RootTools.ProcRow proc : info.top) {
          rows.add(new PerfDashboard.HBarView.Row(proc.process, proc.pssKb / 1024.0,
              Math.round(proc.pssKb / 1024.0) + " MB"));
        }
        rootProcChart.setRows(rows, "尚無程序資料");
        rootProcChart.animateIn();
        rootProcRows.removeAllViews();
        for (RootTools.ProcRow proc : info.top) {
          if (!RootTools.canForceStop(proc.process)) continue;
          TextView rowView = text("停止 " + proc.process + "（"
              + Math.round(proc.pssKb / 1024.0) + " MB）",
              UiKit.TEXT_LABEL, theme.error, false);
          rowView.setPadding(dp(8), dp(10), dp(8), dp(10));
          rowView.setClickable(true);
          rowView.setOnClickListener(view -> confirmForceStop(proc.process));
          UiKit.pressable(rowView, 0.98f);
          rootProcRows.addView(rowView);
        }
      });
    }).start();
  }

  private void confirmForceStop(String packageName) {
    new AlertDialog.Builder(this)
        .setTitle("停止 " + packageName + "？")
        .setMessage("會強制停止此 App，未儲存的內容可能遺失；"
            + "系統關鍵程序與 Sakura 本身不在可停止清單。")
        .setNegativeButton("取消", null)
        .setPositiveButton("停止", (dialog, which) -> runRootTask("停止中…", () -> {
          RootTools.Result result = RootTools.forceStop(packageName);
          return result.ok ? "已停止 " + packageName
              : "停止失敗：" + firstLine(result.output);
        }))
        .show();
  }

  private static String firstLine(String value) {
    if (value == null || value.isEmpty()) return "未知原因";
    int newline = value.indexOf('\n');
    return newline < 0 ? value : value.substring(0, newline);
  }

  /** Refreshes every dashboard chart from device snapshot + LINE perf report. */
  private void refreshDashboard() { refreshDashboard(true); }

  private void refreshDashboard(boolean animate) {
    if (dashGauge == null) return;
    try {
      DeviceReport.Snapshot snap = DeviceReport.snapshot(this, deviceIncludeUsage);
      dashGauge.setValue(snap.batteryLevel, snap.charging);
      if (animate) dashGauge.animateIn(); else dashGauge.showStatic();
      dashDeviceLine.setText(snap.deviceLabel + "\n" + snap.androidLabel);
      StringBuilder stats = new StringBuilder();
      stats.append("健康 ").append(snap.healthLabel);
      if (snap.tempC > 0) {
        stats.append(" · ").append(String.format(java.util.Locale.US, "%.1f", snap.tempC))
            .append("°C");
      }
      if (snap.hasCurrent) stats.append("\n電流 ").append(snap.currentMa).append(" mA");
      if (snap.drainPerHour >= 0) {
        stats.append("\n耗電約 ").append(String.format(java.util.Locale.US, "%.1f",
            snap.drainPerHour)).append("%/小時");
      } else {
        stats.append(snap.charging ? "\n充電中" + snap.pluggedLabel : "\n耗電估算取樣中");
      }
      stats.append("\n熱狀態 ").append(snap.thermalLabel);
      if (snap.refreshRate > 0) {
        stats.append(" · ").append(Math.round(snap.refreshRate)).append("Hz");
      }
      if (snap.powerSave) stats.append(" · 省電模式");
      stats.append("\n").append(snap.networkLabel);
      dashBatteryStats.setText(stats.toString());

      dashRamLabel.setText("RAM 使用 " + Math.round(snap.ramUsedPct) + "%（可用 "
          + DeviceReport.formatGb(snap.ramAvail) + " / "
          + DeviceReport.formatGb(snap.ramTotal) + "，壓力 " + snap.pressureLabel + "）");
      dashRamBar.setValue(snap.ramUsedPct, true);
      if (animate) dashRamBar.animateIn(); else dashRamBar.showStatic();
      dashStorageLabel.setText("儲存使用 " + Math.round(snap.storageUsedPct) + "%（可用 "
          + DeviceReport.formatGb(snap.storageFree) + " / "
          + DeviceReport.formatGb(snap.storageTotal) + "）");
      dashStorageBar.setValue(snap.storageUsedPct, true);
      if (animate) dashStorageBar.animateIn(); else dashStorageBar.showStatic();

      // Battery trend from samples.
      List<float[]> batteryPoints = new ArrayList<>();
      for (long[] sample : snap.batterySamples) {
        batteryPoints.add(new float[] {sample[0] / 60000f, sample[1]});
      }
      dashBatteryTrend.setPoints(batteryPoints,
          "取樣不足：隔一段時間再回來，趨勢會自己長出來");
      if (animate) dashBatteryTrend.animateIn(); else dashBatteryTrend.showStatic();
      dashBatteryCaption.setText("電池電量取樣 " + snap.batterySamples.size()
          + " 筆（開啟本頁時記錄，保留 7 天）"
          + (snap.drainPerHour >= 0
              ? " · 耗電約 " + String.format(java.util.Locale.US, "%.1f", snap.drainPerHour)
                  + "%/小時" : ""));

      // Top apps bar chart.
      List<PerfDashboard.HBarView.Row> appRows = new ArrayList<>();
      for (DeviceReport.AppUsage usage : snap.topApps24h) {
        appRows.add(new PerfDashboard.HBarView.Row(usage.label,
            usage.foregroundMs / 60000.0, DeviceReport.formatDuration(usage.foregroundMs)));
      }
      dashTopApps.setRows(appRows, snap.usageGranted
          ? "尚無前景使用資料"
          : "尚未授權「使用情形存取權」，按下方按鈕開啟");
      if (animate) dashTopApps.animateIn(); else dashTopApps.showStatic();
      String time = new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.TAIWAN)
          .format(new java.util.Date());
      if (dashStatusLine != null) {
        dashStatusLine.setText(snap.error.isEmpty()
            ? "狀態：已更新 " + time + " · 每 2 秒自動更新"
            : "狀態：" + snap.error + "（" + time + "）");
      }
    } catch (Throwable error) {
      // 1.2.1: never blank silently — show the reason on the page.
      if (dashStatusLine != null) {
        dashStatusLine.setText("狀態：讀取失敗 " + error.getClass().getSimpleName()
            + "，請按重新整理；仍失敗請截圖此行回報");
      }
      if (dashDeviceLine != null && dashDeviceLine.getText().length() == 0) {
        dashDeviceLine.setText("裝置資訊讀取失敗");
      }
    }
    refreshDashboardLine(animate);
  }

  /** Parses the 1.0.1 LINE perf report into heap bar, jank stats and trend. */
  private void refreshDashboardLine(boolean animate) {
    String report = ProbeReceiver.perfText(this);
    if (report == null) {
      dashLineStats.setText("尚無 LINE 效能報告：需 NPatch 重新打包 LINE（嵌入 Sakura）並開啟 LINE 使用一段時間，報告會自動回傳；也可按下方重新整理向 LINE 索取。");
      dashHeapBar.setValue(0, true);
      dashMemoryTrend.setPoints(new ArrayList<>(), "尚無 LINE 記憶體趨勢");
      return;
    }
    long heapUsed = -1, heapMax = -1, pss = -1, gc = -1;
    long frames = -1, jank50 = -1, worst = -1, blocks = -1;
    List<float[]> trend = new ArrayList<>();
    java.util.regex.Matcher heapMatcher = java.util.regex.Pattern
        .compile("heap (\\d+)/(\\d+)MB，PSS (\\d+)MB，GC 次數 (\\d+)").matcher(report);
    if (heapMatcher.find()) {
      heapUsed = Long.parseLong(heapMatcher.group(1));
      heapMax = Long.parseLong(heapMatcher.group(2));
      pss = Long.parseLong(heapMatcher.group(3));
      gc = Long.parseLong(heapMatcher.group(4));
    }
    java.util.regex.Matcher frameMatcher = java.util.regex.Pattern
        .compile("幀: 共 (\\d+)，>16ms (\\d+)，>50ms (\\d+)，>100ms (\\d+)，>500ms (\\d+)，最差 (\\d+)ms")
        .matcher(report);
    if (frameMatcher.find()) {
      frames = Long.parseLong(frameMatcher.group(1));
      jank50 = Long.parseLong(frameMatcher.group(3));
      worst = Long.parseLong(frameMatcher.group(6));
    }
    java.util.regex.Matcher blockMatcher = java.util.regex.Pattern
        .compile("主執行緒阻塞 >500ms: (\\d+) 次").matcher(report);
    if (blockMatcher.find()) blocks = Long.parseLong(blockMatcher.group(1));
    for (String line : report.split("\n")) {
      String trimmed = line.trim();
      // Trend samples: epoch,heapMB,pssMB,gc
      if (trimmed.matches("^\\d{9,},\\d+,\\d+,\\d+$")) {
        String[] parts = trimmed.split(",");
        trend.add(new float[] {Long.parseLong(parts[0]) / 60f,
            Long.parseLong(parts[1])});
      }
    }
    StringBuilder stats = new StringBuilder();
    if (heapUsed >= 0 && heapMax > 0) {
      long pct = heapUsed * 100 / heapMax;
      stats.append("heap ").append(heapUsed).append("/").append(heapMax)
          .append("MB（").append(pct).append("%，守護門檻 85%/92%）");
      dashHeapBar.setValue(pct, true);
    } else {
      stats.append("heap 資料解析中");
      dashHeapBar.setValue(0, true);
    }
    if (animate) dashHeapBar.animateIn(); else dashHeapBar.showStatic();
    if (pss >= 0) stats.append("\nPSS ").append(pss).append("MB · GC ").append(gc).append(" 次");
    if (frames > 0) {
      double jankPct = jank50 >= 0 ? jank50 * 100.0 / frames : 0;
      stats.append("\n幀 ").append(frames).append("，>50ms 卡頓 ").append(jank50)
          .append("（").append(String.format(java.util.Locale.US, "%.1f", jankPct))
          .append("%），最差 ").append(worst).append("ms");
    }
    if (blocks >= 0) stats.append("\n主執行緒阻塞 >500ms：").append(blocks).append(" 次");
    dashLineStats.setText(stats.toString());
    dashMemoryTrend.setPoints(trend, "LINE 記憶體趨勢取樣不足，使用一段時間後回來看");
    if (animate) dashMemoryTrend.animateIn(); else dashMemoryTrend.showStatic();
    dashMemoryCaption.setText("LINE heap 趨勢（" + trend.size() + " 筆取樣）");
  }

  // ---- 更多 ----------------------------------------------------------------------

  private View buildMorePage() {
    LinearLayout root = new LinearLayout(this);
    root.addView(pageHeader("其他", "動畫手感、外觀取色、診斷與使用說明。"));
    root.addView(buildSettingsSearch(TAB_MORE));

    TextView toolsLabel = text("工具", UiKit.TEXT_LABEL, colorMuted, true);
    toolsLabel.setPadding(dp(6), dp(20), 0, 0);
    root.addView(toolsLabel);
    LinearLayout menu = card();
    ((LinearLayout.LayoutParams) menu.getLayoutParams()).topMargin = dp(8);
    moreAnimSummary = new TextView(this);
    moreAppearanceSummary = new TextView(this);
    moreDiagSummary = new TextView(this);
    TextView perfSummary = text("電池、記憶體、LINE 卡頓與 Root 工具", UiKit.TEXT_LABEL, colorMuted, false);
    menu.addView(menuRow(UiKit.ICON_PULSE, Color.rgb(70, 160, 150), "效能儀表板", perfSummary,
        view -> showTab(TAB_PERF, true)));
    menu.addView(divider(72));
    menu.addView(menuRow(UiKit.ICON_ANIMATION, Color.rgb(150, 104, 180), "動畫設定", moreAnimSummary,
        view -> showDetail(DETAIL_ANIMATION, TAB_MORE, true)));
    menu.addView(divider(72));
    menu.addView(menuRow(UiKit.ICON_PALETTE, Color.rgb(150, 104, 220), "外觀",
        moreAppearanceSummary,
        view -> showDetail(DETAIL_APPEARANCE, TAB_MORE, true)));
    menu.addView(divider(72));
    menu.addView(menuRow(UiKit.ICON_PULSE, Color.rgb(70, 160, 150), "探測與診斷",
        moreDiagSummary,
        view -> showDetail(DETAIL_DIAGNOSTICS, TAB_MORE, true)));
    menu.addView(divider(72));
    TextView helpSummary = text("NPatch 安裝與更新方式", UiKit.TEXT_LABEL, colorMuted, false);
    menu.addView(menuRow(UiKit.ICON_BOOK, Color.rgb(96, 140, 200), "使用說明", helpSummary,
        view -> showDetail(DETAIL_HELP, TAB_MORE, true)));
    root.addView(menu);

    TextView manageLabel = text("管理", UiKit.TEXT_LABEL, colorMuted, true);
    manageLabel.setPadding(dp(6), dp(22), 0, 0);
    root.addView(manageLabel);
    LinearLayout resetCard = card();
    ((LinearLayout.LayoutParams) resetCard.getLayoutParams()).topMargin = dp(8);
    TextView resetSummary = text("效果、分類、動畫回到預設值", UiKit.TEXT_LABEL, colorMuted, false);
    resetCard.addView(menuRow(UiKit.ICON_RESET, theme.error, "恢復預設", resetSummary,
        view -> resetSettings()));
    root.addView(resetCard);

    root.addView(buildBackupCard());
    root.addView(buildVersionCard());
    root.addView(buildAboutCard());

    TextView footer = text("設定會自動儲存，回到 LINE 就會套用。",
        UiKit.TEXT_CAPTION, colorMuted, false);
    footer.setGravity(Gravity.CENTER);
    footer.setPadding(dp(16), dp(24), dp(16), 0);
    root.addView(footer);
    return pageScroll(root);
  }


  // ---- 1.0 polish: settings backup (export / import) ---------------------------
  // Backup JSON reuses the existing key names (EffectSettings.KEY_*) and the
  // existing categories config format (Categories.configToJson, nested under
  // "categories"). Legacy translation/LLM fields in old backups are ignored.
  private static final int BACKUP_VERSION = 1;
  private static final int BACKUP_MAX_CHARS = 1024 * 1024;

  private View buildBackupCard() {
    LinearLayout card = card();
    card.addView(text("備份與還原", 13, theme.section, false));
    TextView sub = text(
        "把效果、分類與動畫設定匯出成 JSON，換手機或重裝後貼回來還原。"
            + "含分類指派的聊天 ID，請妥善保管、不要公開分享。",
        UiKit.TEXT_LABEL, colorMuted, false);
    sub.setPadding(0, dp(3), 0, dp(12));
    sub.setLineSpacing(0, 1.35f);
    card.addView(sub);
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    Button export = new Button(this);
    export.setText("匯出備份");
    stylePrimaryButton(export);
    export.setOnClickListener(view -> exportBackup());
    LinearLayout.LayoutParams exportParams = new LinearLayout.LayoutParams(0, dp(52), 1f);
    exportParams.setMargins(0, 0, dp(4), 0);
    row.addView(export, exportParams);
    Button importButton = new Button(this);
    importButton.setText("匯入備份");
    styleTonalButton(importButton);
    importButton.setOnClickListener(view -> promptImportBackup());
    LinearLayout.LayoutParams importParams = new LinearLayout.LayoutParams(0, dp(52), 1f);
    importParams.setMargins(dp(4), 0, 0, 0);
    row.addView(importButton, importParams);
    card.addView(row);
    return card;
  }

  private String buildBackupJson() throws org.json.JSONException {
    org.json.JSONObject settings = new org.json.JSONObject();
    settings.put(EffectSettings.KEY_EFFECT, effect);
    settings.put(EffectSettings.KEY_SIZE, sizePercent);
    settings.put(EffectSettings.KEY_SPEED, speedPercent);
    settings.put(EffectSettings.KEY_DENSITY, densityPercent);
    settings.put(EffectSettings.KEY_CHAT_TAGS, categoriesEnabled);
    settings.put(EffectSettings.KEY_NATIVE_MERGE, nativeMergeEnabled);
    settings.put(EffectSettings.KEY_PAGE_EFFECTS, pageEffectsMask);
    settings.put(EffectSettings.KEY_SHOW_UNREAD_FOLDER, showUnreadFolder);
    settings.put(EffectSettings.KEY_ANIM_SPEED, animSpeedPercent);
    settings.put(EffectSettings.KEY_TRANSITION, transitionStyle);
    settings.put(EffectSettings.KEY_MESSAGE_ANIM, messageAnim);
    settings.put(EffectSettings.KEY_STICKER_SPEED, stickerSpeedPercent);
    settings.put(EffectSettings.KEY_FOLDER_SWITCH_ANIM, folderSwitchAnim);
    settings.put(EffectSettings.KEY_BOTTOM_NAV_BOUNCE, bottomNavBounce);
    settings.put(EffectSettings.KEY_SWIPE_BACK, swipeBack);
    settings.put(EffectSettings.KEY_MATERIAL_YOU, materialYou);
    settings.put(EffectSettings.KEY_PERF_DIAG, perfDiagEnabled);
    settings.put(EffectSettings.KEY_PERF_GUARD, perfGuardEnabled);
    settings.put(EffectSettings.KEY_ACCENT_COLOR, accentColor);
    settings.put(EffectSettings.KEY_AMOLED, amoled);
    settings.put(EffectSettings.KEY_ELASTIC_BUBBLES, elasticBubbles);
    settings.put(EffectSettings.KEY_LIQUID_GLASS, liquidGlass);
    settings.put(EffectSettings.KEY_WEATHER_LINK, weatherLinkEnabled);
    settings.put(EffectSettings.KEY_WEATHER_CITY, weatherCity);
    settings.put(EffectSettings.KEY_WEATHER_FOLLOW_LOCATION, weatherFollowLocation);
    settings.put(EffectSettings.KEY_SPRING_STIFFNESS, springStiffness);
    settings.put(EffectSettings.KEY_SPRING_DAMPING, springDampingPercent);
    settings.put(EffectSettings.KEY_TRANSITION_MS, transitionDurationMs);
    settings.put(EffectSettings.KEY_PARALLAX, parallaxPercent);
    settings.put(EffectSettings.KEY_TRANSITION_DEPTH, transitionDepthPercent);
    settings.put(EffectSettings.KEY_RUBBER_BAND, rubberBandPercent);
    settings.put(EffectSettings.KEY_SWIPE_THRESHOLD, swipeThresholdPercent);
    settings.put(EffectSettings.KEY_SWIPE_FLING, swipeFlingDp);
    settings.put(EffectSettings.KEY_SWIPE_PROJECTION, swipeProjectionMs);
    settings.put(EffectSettings.KEY_EDGE_SHADOW, edgeShadowPercent);
    settings.put(EffectSettings.KEY_STAGGER_MS, staggerMs);
    settings.put(EffectSettings.KEY_PRESS_DEPTH, pressDepthPercent);
    settings.put(EffectSettings.KEY_SWITCH_POP, switchPopPercent);
    settings.put(EffectSettings.KEY_SEGMENT_ELASTIC, segmentElasticPercent);
    settings.put(EffectSettings.KEY_INDICATOR_RUBBER, indicatorRubberPercent);
    settings.put(EffectSettings.KEY_LIST_SCROLL, listScrollEffect);
    settings.put(EffectSettings.KEY_LIST_SCROLL_STRENGTH, listScrollStrength);
    settings.put(EffectSettings.KEY_SHIMMER, shimmerEnabled);
    settings.put(EffectSettings.KEY_SHIMMER_SPEED, shimmerSpeedPercent);
    settings.put(EffectSettings.KEY_BANNER_STYLE, bannerStyle);
    settings.put(EffectSettings.KEY_BANNER_HOLD_MS, bannerHoldMs);
    settings.put(EffectSettings.KEY_LOADING_STYLE, loadingStyle);
    settings.put(EffectSettings.KEY_HERO_MORPH, heroMorphEnabled);
    settings.put(EffectSettings.KEY_HERO_MORPH_PERCENT, heroMorphPercent);
    settings.put(EffectSettings.KEY_MESSAGE_BOUNCE, messageBouncePercent);
    settings.put(EffectSettings.KEY_NAV_BOUNCE, navBouncePercent);
    settings.put(EffectSettings.KEY_FOLDER_SLIDE_DP, folderSlideDp);
    settings.put(EffectSettings.KEY_FOLDER_FADE, folderFadePercent);
    settings.put(EffectSettings.KEY_PARTICLE_SWAY, particleSwayPercent);
    settings.put(EffectSettings.KEY_PARTICLE_SPIN, particleSpinPercent);
    settings.put(EffectSettings.KEY_PARTICLE_WIND, particleWindPercent);
    settings.put(EffectSettings.KEY_SCROLL_SMOOTH, scrollSmoothPercent);
    settings.put(EffectSettings.KEY_SCROLL_FRICTION, scrollFrictionPercent);
    settings.put(EffectSettings.KEY_SCROLL_OVERSCROLL, scrollOverscrollPercent);
    settings.put(EffectSettings.KEY_SCROLL_FRAME_GUARD, scrollFrameGuard);
    settings.put(EffectSettings.KEY_CLICK_ZOOM_START, clickZoomStartPercent);
    settings.put(EffectSettings.KEY_CLICK_ZOOM_DIM, clickZoomDimPercent);
    org.json.JSONObject root = new org.json.JSONObject();
    root.put("app", "Sakura");
    root.put("backupVersion", BACKUP_VERSION);
    root.put("exportedAt", System.currentTimeMillis());
    root.put("appVersion", appVersionName());
    root.put("settings", settings);
    root.put("categories", new org.json.JSONObject(Categories.configToJson(config)));
    return root.toString(2);
  }

  private void exportBackup() {
    try {
      Intent intent = new Intent(Intent.ACTION_SEND);
      intent.setType("text/plain");
      intent.putExtra(Intent.EXTRA_SUBJECT, "Sakura 設定備份");
      intent.putExtra(Intent.EXTRA_TEXT, buildBackupJson());
      startActivity(Intent.createChooser(intent, "匯出 Sakura 備份"));
    } catch (Throwable t) {
      Toast.makeText(this, "匯出失敗，請再試一次", Toast.LENGTH_SHORT).show();
    }
  }

  private void promptImportBackup() {
    EditText input = new EditText(this);
    input.setHint("貼上備份 JSON");
    input.setTextColor(colorText);
    input.setHintTextColor(colorMuted);
    input.setTextSize(UiKit.TEXT_LABEL);
    input.setGravity(Gravity.TOP | Gravity.START);
    input.setMinLines(6);
    input.setMaxLines(12);
    input.setPadding(dp(16), dp(12), dp(16), dp(12));
    input.setBackground(UiKit.rounded(theme.surfaceContainerLow, dp(16),
        theme.cardStroke, Math.max(1, dp(1))));
    LinearLayout wrap = new LinearLayout(this);
    wrap.setOrientation(LinearLayout.VERTICAL);
    wrap.setPadding(dp(20), dp(8), dp(20), 0);
    wrap.addView(input);
    new AlertDialog.Builder(this)
        .setTitle("匯入備份")
        .setMessage("貼上先前匯出的 JSON。套用前會先驗證並顯示內容摘要，"
            + "目前的設定與分類會被備份取代。")
        .setView(wrap)
        .setNegativeButton("取消", null)
        .setPositiveButton("驗證", (dialog, which) -> validateImport(input.getText().toString()))
        .show();
  }

  /** Parsed + validated backup, ready for the confirm dialog. */
  private static final class BackupData {
    EffectSettings settings;
    Categories.Config categories; // null when the backup has no categories
  }

  private static IllegalArgumentException badField(String field) {
    return new IllegalArgumentException("欄位「" + field + "」格式不正確");
  }

  private static String backupString(org.json.JSONObject obj, String key, String fallback) {
    if (!obj.has(key) || obj.isNull(key)) return fallback;
    Object value = obj.opt(key);
    if (!(value instanceof String)) throw badField(key);
    return (String) value;
  }

  private static int backupInt(org.json.JSONObject obj, String key, int fallback) {
    if (!obj.has(key) || obj.isNull(key)) return fallback;
    Object value = obj.opt(key);
    if (!(value instanceof Number)) throw badField(key);
    return ((Number) value).intValue();
  }

  private static boolean backupBool(org.json.JSONObject obj, String key, boolean fallback) {
    if (!obj.has(key) || obj.isNull(key)) return fallback;
    Object value = obj.opt(key);
    if (!(value instanceof Boolean)) throw badField(key);
    return (Boolean) value;
  }

  private BackupData parseBackup(String raw) {
    if (raw == null || raw.trim().isEmpty()) {
      throw new IllegalArgumentException("沒有貼上任何內容");
    }
    if (raw.length() > BACKUP_MAX_CHARS) {
      throw new IllegalArgumentException("備份內容太長，不像是 Sakura 的備份");
    }
    org.json.JSONObject root;
    try {
      root = new org.json.JSONObject(raw.trim());
    } catch (Throwable t) {
      throw new IllegalArgumentException("不是有效的 JSON，請確認有完整貼上");
    }
    int version = backupInt(root, "backupVersion", BACKUP_VERSION);
    if (version > BACKUP_VERSION) {
      throw new IllegalArgumentException("備份版本較新，請先更新 Sakura");
    }
    org.json.JSONObject settingsJson = root.optJSONObject("settings");
    org.json.JSONObject categoriesJson = root.optJSONObject("categories");
    if ((root.has("settings") && settingsJson == null)
        || (root.has("categories") && categoriesJson == null)) {
      throw new IllegalArgumentException("settings／categories 格式不正確");
    }
    if (settingsJson == null && categoriesJson == null) {
      throw new IllegalArgumentException("找不到 settings 或 categories，不是有效的備份");
    }
    BackupData data = new BackupData();
    if (settingsJson != null) {
      // Legacy translation/LLM fields are deliberately not read or validated.
      String importedEffect = backupString(settingsJson, EffectSettings.KEY_EFFECT, effect);
      if (EffectSettings.normalizeEffect(importedEffect) == null) {
        throw badField(EffectSettings.KEY_EFFECT);
      }
      String transition = backupString(settingsJson, EffectSettings.KEY_TRANSITION,
          transitionStyle);
      if (!EffectSettings.isKnownTransition(transition)) {
        throw badField(EffectSettings.KEY_TRANSITION);
      }
      String message = backupString(settingsJson, EffectSettings.KEY_MESSAGE_ANIM, messageAnim);
      if (!EffectSettings.isKnownMessageAnim(message)) {
        throw badField(EffectSettings.KEY_MESSAGE_ANIM);
      }
      String listScroll = backupString(settingsJson, EffectSettings.KEY_LIST_SCROLL,
          listScrollEffect);
      if (!EffectSettings.isKnownListScroll(listScroll)) {
        throw badField(EffectSettings.KEY_LIST_SCROLL);
      }
      String banner = backupString(settingsJson, EffectSettings.KEY_BANNER_STYLE, bannerStyle);
      if (!EffectSettings.isKnownBanner(banner)) {
        throw badField(EffectSettings.KEY_BANNER_STYLE);
      }
      String loading = backupString(settingsJson, EffectSettings.KEY_LOADING_STYLE,
          loadingStyle);
      if (!EffectSettings.isKnownLoading(loading)) {
        throw badField(EffectSettings.KEY_LOADING_STYLE);
      }
      // EffectSettings constructor clamps every numeric range and re-validates enums.
      // 1.5.1 tuning keys are optional: old backups keep current tuning values.
      data.settings = new EffectSettings(
          importedEffect,
          backupInt(settingsJson, EffectSettings.KEY_SIZE, sizePercent),
          backupInt(settingsJson, EffectSettings.KEY_SPEED, speedPercent),
          backupInt(settingsJson, EffectSettings.KEY_DENSITY, densityPercent),
          backupBool(settingsJson, EffectSettings.KEY_CHAT_TAGS, categoriesEnabled),
          backupBool(settingsJson, EffectSettings.KEY_NATIVE_MERGE, nativeMergeEnabled),
          null,
          backupInt(settingsJson, EffectSettings.KEY_ANIM_SPEED, animSpeedPercent),
          transition, message,
          backupInt(settingsJson, EffectSettings.KEY_STICKER_SPEED, stickerSpeedPercent),
          backupBool(settingsJson, EffectSettings.KEY_FOLDER_SWITCH_ANIM, folderSwitchAnim),
          backupBool(settingsJson, EffectSettings.KEY_BOTTOM_NAV_BOUNCE, bottomNavBounce),
          backupBool(settingsJson, EffectSettings.KEY_SWIPE_BACK, swipeBack),
          backupInt(settingsJson, EffectSettings.KEY_PAGE_EFFECTS, pageEffectsMask),
          backupBool(settingsJson, EffectSettings.KEY_SHOW_UNREAD_FOLDER, showUnreadFolder),
          backupBool(settingsJson, EffectSettings.KEY_MATERIAL_YOU, materialYou),
          backupBool(settingsJson, EffectSettings.KEY_PERF_DIAG, perfDiagEnabled),
          backupBool(settingsJson, EffectSettings.KEY_PERF_GUARD, perfGuardEnabled),
          backupInt(settingsJson, EffectSettings.KEY_ACCENT_COLOR, accentColor),
          backupBool(settingsJson, EffectSettings.KEY_AMOLED, amoled),
          backupInt(settingsJson, EffectSettings.KEY_SPRING_STIFFNESS, springStiffness),
          backupInt(settingsJson, EffectSettings.KEY_SPRING_DAMPING, springDampingPercent),
          backupInt(settingsJson, EffectSettings.KEY_TRANSITION_MS, transitionDurationMs),
          backupInt(settingsJson, EffectSettings.KEY_PARALLAX, parallaxPercent),
          backupInt(settingsJson, EffectSettings.KEY_TRANSITION_DEPTH, transitionDepthPercent),
          backupInt(settingsJson, EffectSettings.KEY_RUBBER_BAND, rubberBandPercent),
          backupInt(settingsJson, EffectSettings.KEY_SWIPE_THRESHOLD, swipeThresholdPercent),
          backupInt(settingsJson, EffectSettings.KEY_SWIPE_FLING, swipeFlingDp),
          backupInt(settingsJson, EffectSettings.KEY_SWIPE_PROJECTION, swipeProjectionMs),
          backupInt(settingsJson, EffectSettings.KEY_EDGE_SHADOW, edgeShadowPercent),
          backupInt(settingsJson, EffectSettings.KEY_STAGGER_MS, staggerMs),
          backupInt(settingsJson, EffectSettings.KEY_PRESS_DEPTH, pressDepthPercent),
          backupInt(settingsJson, EffectSettings.KEY_SWITCH_POP, switchPopPercent),
          backupInt(settingsJson, EffectSettings.KEY_SEGMENT_ELASTIC, segmentElasticPercent),
          backupInt(settingsJson, EffectSettings.KEY_INDICATOR_RUBBER, indicatorRubberPercent),
          listScroll,
          backupInt(settingsJson, EffectSettings.KEY_LIST_SCROLL_STRENGTH, listScrollStrength),
          backupBool(settingsJson, EffectSettings.KEY_SHIMMER, shimmerEnabled),
          backupInt(settingsJson, EffectSettings.KEY_SHIMMER_SPEED, shimmerSpeedPercent),
          banner,
          backupInt(settingsJson, EffectSettings.KEY_BANNER_HOLD_MS, bannerHoldMs),
          loading,
          backupBool(settingsJson, EffectSettings.KEY_HERO_MORPH, heroMorphEnabled),
          backupInt(settingsJson, EffectSettings.KEY_HERO_MORPH_PERCENT, heroMorphPercent),
          backupInt(settingsJson, EffectSettings.KEY_MESSAGE_BOUNCE, messageBouncePercent),
          backupInt(settingsJson, EffectSettings.KEY_NAV_BOUNCE, navBouncePercent),
          backupInt(settingsJson, EffectSettings.KEY_FOLDER_SLIDE_DP, folderSlideDp),
          backupInt(settingsJson, EffectSettings.KEY_FOLDER_FADE, folderFadePercent),
          backupInt(settingsJson, EffectSettings.KEY_PARTICLE_SWAY, particleSwayPercent),
          backupInt(settingsJson, EffectSettings.KEY_PARTICLE_SPIN, particleSpinPercent),
          backupInt(settingsJson, EffectSettings.KEY_PARTICLE_WIND, particleWindPercent),
          backupInt(settingsJson, EffectSettings.KEY_SCROLL_SMOOTH, scrollSmoothPercent),
          backupInt(settingsJson, EffectSettings.KEY_SCROLL_FRICTION, scrollFrictionPercent),
          backupInt(settingsJson, EffectSettings.KEY_SCROLL_OVERSCROLL,
              scrollOverscrollPercent),
          backupBool(settingsJson, EffectSettings.KEY_SCROLL_FRAME_GUARD, scrollFrameGuard),
          backupInt(settingsJson, EffectSettings.KEY_CLICK_ZOOM_START, clickZoomStartPercent),
          backupInt(settingsJson, EffectSettings.KEY_CLICK_ZOOM_DIM, clickZoomDimPercent));
      data.settings.elasticBubblesEnabled = backupBool(
          settingsJson, EffectSettings.KEY_ELASTIC_BUBBLES, elasticBubbles);
      data.settings.liquidGlassEnabled = backupBool(
          settingsJson, EffectSettings.KEY_LIQUID_GLASS, liquidGlass);
      data.settings.weatherLinkEnabled = backupBool(
          settingsJson, EffectSettings.KEY_WEATHER_LINK, weatherLinkEnabled);
      String city = backupString(settingsJson, EffectSettings.KEY_WEATHER_CITY, weatherCity);
      data.settings.weatherCity = WeatherLink.CITY_NAMES[WeatherLink.cityIndex(city)];
      data.settings.weatherLabel = backupBool(
          settingsJson, EffectSettings.KEY_WEATHER_FOLLOW_LOCATION, false)
          ? "follow" : "";
    }
    if (categoriesJson != null) {
      data.categories = Categories.parseConfig(categoriesJson.toString());
      if (data.categories == null) {
        throw new IllegalArgumentException("categories 內容不正確（至少要有一個分類）");
      }
    }
    return data;
  }

  private void validateImport(String raw) {
    BackupData data;
    try {
      data = parseBackup(raw);
    } catch (IllegalArgumentException e) {
      new AlertDialog.Builder(this)
          .setTitle("備份驗證失敗")
          .setMessage(e.getMessage() + "。目前的設定沒有被更動。")
          .setPositiveButton("知道了", null)
          .show();
      return;
    }
    StringBuilder summary = new StringBuilder();
    if (data.settings != null) {
      EffectSettings s = data.settings;
      summary.append("效果：").append(EFFECT_LABELS[effectIdFor(s.effect)])
          .append("・大小 ").append(s.sizePercent).append("%・速度 ")
          .append(s.speedPercent).append("%・密度 ").append(s.densityPercent).append("%\n")
          .append("動畫速度：").append(s.animSpeedPercent)
          .append("%・右滑返回").append(s.swipeBack ? "開" : "關")
          .append("\n外觀：").append(s.materialYou ? "Material You" : "櫻花粉主題")
          .append(s.amoled ? "・AMOLED 純黑" : "")
          .append(s.accentColor != 0 ? "・自訂 accent" : "");
    }
    if (data.categories != null) {
      if (summary.length() > 0) summary.append("\n");
      summary.append("分類：").append(data.categories.categories.size())
          .append(" 個・已指派 ").append(data.categories.assignments.size()).append(" 個聊天");
    }
    summary.append("\n\n套用後會取代目前設定並同步到 LINE。");
    new AlertDialog.Builder(this)
        .setTitle("套用這份備份？")
        .setMessage(summary.toString())
        .setNegativeButton("取消", null)
        .setPositiveButton("套用備份", (dialog, which) -> applyBackup(data))
        .show();
  }

  private void applyBackup(BackupData data) {
    boolean materialYouChanged = false;
    if (data.settings != null) {
      EffectSettings s = data.settings;
      effect = s.effect;
      sizePercent = s.sizePercent;
      speedPercent = s.speedPercent;
      densityPercent = s.densityPercent;
      categoriesEnabled = s.categoriesEnabled;
      nativeMergeEnabled = s.nativeMergeEnabled;
      pageEffectsMask = s.pageEffectsMask;
      showUnreadFolder = s.showUnreadFolder;
      materialYouChanged = materialYou != s.materialYou || accentColor != s.accentColor
          || amoled != s.amoled;
      materialYou = s.materialYou;
      amoled = s.amoled;
      accentColor = s.accentColor;
      perfDiagEnabled = s.perfDiagEnabled;
      perfGuardEnabled = s.perfGuardEnabled;
      elasticBubbles = s.elasticBubblesEnabled;
      liquidGlass = s.liquidGlassEnabled;
      if (elasticBubblesSwitch != null) elasticBubblesSwitch.setChecked(elasticBubbles);
      if (liquidGlassSwitch != null) liquidGlassSwitch.setChecked(liquidGlass);
      weatherLinkEnabled = s.weatherLinkEnabled;
      weatherCity = s.weatherCity;
      weatherFollowLocation = "follow".equals(s.weatherLabel);
      weatherLabel = "";
      if (weatherSwitch != null) weatherSwitch.setChecked(weatherLinkEnabled);
      getSharedPreferences(EffectSettings.PREFS_NAME, MODE_PRIVATE).edit()
          .putBoolean(EffectSettings.KEY_WEATHER_FOLLOW_LOCATION,
              weatherFollowLocation).apply();
      refreshWeatherUi();
      loadTuningFrom(s);
      applyAnimationPreset(s.animSpeedPercent, s.transitionStyle, s.messageAnim,
          s.stickerSpeedPercent, s.folderSwitchAnim, s.bottomNavBounce, s.swipeBack, false);
      refreshTuningUi();
    }
    if (data.categories != null) {
      config = data.categories;
      selectedCategoryId = config.categories.isEmpty() ? null : config.categories.get(0).id;
      // Stamp as a fresh app-side edit so LINE accepts it (last-writer-wins).
      Categories.saveConfig(this, config);
    }
    // Refresh every visible control so no page shows pre-import values.
    if (sizeSeek != null) sizeSeek.setProgress(sizePercent - EffectSettings.MIN_SIZE);
    if (speedSeek != null) speedSeek.setProgress(speedPercent - EffectSettings.MIN_SPEED);
    if (densitySeek != null) {
      densitySeek.setProgress(densityPercent - EffectSettings.MIN_DENSITY);
    }
    for (int page = 0; page < EffectSettings.PAGE_COUNT; page++) {
      if (pageSwitches[page] != null) {
        pageSwitches[page].setChecked((pageEffectsMask & (1 << page)) != 0);
      }
    }
    if (categoriesSwitch != null) categoriesSwitch.setChecked(categoriesEnabled);
    if (nativeMergeSwitch != null) nativeMergeSwitch.setChecked(nativeMergeEnabled);
    if (unreadFolderSwitch != null) unreadFolderSwitch.setChecked(showUnreadFolder);
    refreshCategoryChips();
    refreshChatChecklist();
    refreshEffectTiles();
    applySettings(true);
    Toast.makeText(this, "備份已還原", Toast.LENGTH_SHORT).show();
    if (materialYouChanged) {
      getIntent().putExtra("tab", TAB_MORE);
      getIntent().removeExtra("detail");
      getIntent().removeExtra("page");
      recreate();
    }
  }

  // ---- 1.0 polish: About ---------------------------------------------------------

  private View buildAboutCard() {
    LinearLayout card = card();
    card.addView(text("關於", 13, theme.section, false));
    String versionName = appVersionName();
    TextView intro = text(
        "Sakura " + (versionName.isEmpty() ? "" : versionName)
            + "（" + appVersionCode() + "）\n讓 LINE 聊天室整年飄著你喜歡的東西："
            + "飄落效果、原生聊天室分類與 iOS 風格動畫。",
        UiKit.TEXT_LABEL, colorMuted, false);
    intro.setPadding(0, dp(6), 0, 0);
    intro.setLineSpacing(0, 1.4f);
    card.addView(intro);

    card.addView(aboutBlock("致謝",
        "靈感來自 Knot 對 LINE 客製體驗的探索；本專案為獨立實作，"
            + "未複製 Knot 的程式碼。模組載入使用 NPatch 與 libxposed API。"));
    card.addView(aboutBlock("隱私摘要",
        "設定與分類只存在你的裝置上，不會送到任何伺服器。"
            + "檢查更新只向 GitHub 查詢"
            + "最新版本，不送出任何資料。診斷只收集類別／方法名稱與堆疊框架，"
            + "不含聊天名稱或 ID。"));

    Button github = new Button(this);
    github.setText("GitHub：yyyjhen25/Line-sakura-always");
    styleTonalButton(github);
    github.setOnClickListener(view -> {
      try {
        startActivity(new Intent(Intent.ACTION_VIEW,
            android.net.Uri.parse("https://github.com/yyyjhen25/Line-sakura-always")));
      } catch (Throwable t) {
        Toast.makeText(this, "無法開啟 GitHub", Toast.LENGTH_SHORT).show();
      }
    });
    card.addView(github, spacedParams(dp(16)));
    Button guide = new Button(this);
    guide.setText("重新顯示新手提示");
    styleTonalButton(guide);
    guide.setOnClickListener(view -> reshowOnboarding());
    card.addView(guide, spacedParams(dp(10)));
    return card;
  }

  private View aboutBlock(String title, String body) {
    LinearLayout block = new LinearLayout(this);
    block.setOrientation(LinearLayout.VERTICAL);
    block.setPadding(0, dp(16), 0, 0);
    block.addView(text(title, UiKit.TEXT_BODY, colorTitle, true));
    TextView bodyView = text(body, UiKit.TEXT_LABEL, colorMuted, false);
    bodyView.setPadding(0, dp(3), 0, 0);
    bodyView.setLineSpacing(0, 1.4f);
    block.addView(bodyView);
    return block;
  }

  // ---- 版本與更新 (0.9.1) ---------------------------------------------------------

  private TextView updateStatus;
  private Button updateButton;
  private String updateUrl;
  private boolean checkingUpdate;

  private View buildVersionCard() {
    LinearLayout card = quietGroup();
    TextView heading = text("版本", 13, theme.section, false);
    heading.setPadding(dp(8), 0, 0, 0);
    card.addView(heading);
    LinearLayout versionRow = new LinearLayout(this);
    versionRow.setOrientation(LinearLayout.HORIZONTAL);
    versionRow.setGravity(Gravity.CENTER_VERTICAL);
    versionRow.setPadding(dp(8), dp(6), 0, dp(2));
    // Moon-gold dot: version is one of the few places gold is spent.
    View goldDot = new View(this);
    GradientDrawable dotBg = new GradientDrawable();
    dotBg.setShape(GradientDrawable.OVAL);
    dotBg.setColor(theme.moonGold);
    goldDot.setBackground(dotBg);
    LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dp(7), dp(7));
    dotParams.setMargins(0, 0, dp(8), 0);
    versionRow.addView(goldDot, dotParams);
    String versionName = appVersionName();
    versionRow.addView(text("Sakura " + (versionName.isEmpty() ? "?" : versionName)
            + "（" + appVersionCode() + "）",
        UiKit.TEXT_BODY, colorText, false));
    card.addView(versionRow);
    updateStatus = text("更新會發布在 GitHub Releases。", UiKit.TEXT_LABEL, colorMuted, false);
    updateStatus.setPadding(dp(8), 0, 0, 0);
    card.addView(updateStatus);
    updateButton = new Button(this);
    updateButton.setText("檢查更新");
    styleTonalButton(updateButton);
    updateButton.setOnClickListener(view -> {
      if (updateUrl != null) {
        try {
          startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(updateUrl)));
        } catch (Throwable t) {
          Toast.makeText(this, "無法開啟更新頁面", Toast.LENGTH_SHORT).show();
        }
      } else {
        checkForUpdate();
      }
    });
    card.addView(updateButton, spacedParams(dp(12)));
    return card;
  }

  private long appVersionCode() {
    try {
      android.content.pm.PackageInfo info =
          getPackageManager().getPackageInfo(getPackageName(), 0);
      return android.os.Build.VERSION.SDK_INT >= 28
          ? info.getLongVersionCode() : info.versionCode;
    } catch (Throwable ignored) {
      return 0;
    }
  }

  /** GitHub Releases latest for yyyjhen25/Line-sakura-always; no data sent. */
  private void checkForUpdate() {
    if (checkingUpdate) return;
    checkingUpdate = true;
    updateButton.setEnabled(false);
    updateStatus.setText("檢查中…");
    new Thread(() -> {
      String message;
      String url = null;
      boolean newer = false;
      try {
        java.net.HttpURLConnection connection = (java.net.HttpURLConnection)
            new java.net.URL("https://api.github.com/repos/yyyjhen25/Line-sakura-always"
                + "/releases/latest").openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(15000);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "Sakura/" + appVersionName());
        int code = connection.getResponseCode();
        if (code == 404) {
          message = "GitHub 上還沒有 Release。";
        } else if (code < 200 || code >= 300) {
          message = "檢查失敗（HTTP " + code + "），稍後再試。";
        } else {
          StringBuilder body = new StringBuilder();
          try (java.io.BufferedReader reader = new java.io.BufferedReader(
              new java.io.InputStreamReader(
                  connection.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
              body.append(line);
              if (body.length() > 262144) break;
            }
          }
          org.json.JSONObject json = new org.json.JSONObject(body.toString());
          String tag = json.optString("tag_name", "");
          String htmlUrl = json.optString("html_url", "");
          String latest = tag.startsWith("v") ? tag.substring(1) : tag;
          if (compareVersions(latest, appVersionName()) > 0) {
            newer = true;
            url = htmlUrl.isEmpty()
                ? "https://github.com/yyyjhen25/Line-sakura-always/releases" : htmlUrl;
            message = "有新版本 " + tag + "，點按鈕前往下載。";
          } else {
            message = "已是最新版（GitHub 最新 " + (tag.isEmpty() ? "?" : tag) + "）。";
          }
        }
        connection.disconnect();
      } catch (Throwable t) {
        message = "檢查失敗，請確認網路後再試。";
      }
      String finalMessage = message;
      String finalUrl = url;
      boolean finalNewer = newer;
      runOnUiThread(() -> {
        checkingUpdate = false;
        updateUrl = finalNewer ? finalUrl : null;
        updateStatus.setText(finalMessage);
        updateButton.setText(finalNewer ? "前往下載新版本" : "檢查更新");
        updateButton.setEnabled(true);
      });
    }).start();
  }

  /** Numeric dotted-version compare; non-numeric parts count as 0. */
  private static int compareVersions(String a, String b) {
    String[] left = a.split("[^0-9]+");
    String[] right = b.split("[^0-9]+");
    for (int i = 0; i < Math.max(left.length, right.length); i++) {
      int l = i < left.length && !left[i].isEmpty() ? Integer.parseInt(left[i]) : 0;
      int r = i < right.length && !right[i].isEmpty() ? Integer.parseInt(right[i]) : 0;
      if (l != r) return Integer.compare(l, r);
    }
    return 0;
  }

  // ---- detail: 動畫設定 -----------------------------------------------------------

  // 1.6.9: iOS slide is the only transition; no picker list.
  private static final String[] MESSAGE_OPTIONS = {"LINE 預設", "iOS 彈跳", "關閉"};
  private static final String[] MESSAGE_VALUES = {
      EffectSettings.MESSAGE_DEFAULT, EffectSettings.MESSAGE_IOS_BOUNCE,
      EffectSettings.MESSAGE_OFF
  };

  private View buildAnimationDetailPage() {
    LinearLayout root = new LinearLayout(this);
    root.addView(detailHeader("動畫",
        "整體速度、畫面轉場與右滑返回。聊天室進出以滑入動畫呈現，"
            + "右滑返回維持自己的手勢動畫。"));

    LinearLayout hero = card();
    ((LinearLayout.LayoutParams) hero.getLayoutParams()).topMargin = 0;
    hero.setPadding(dp(14), dp(14), dp(14), dp(14));
    hero.addView(buildAnimationPreview());
    root.addView(hero);

    LinearLayout speedCard = card();
    speedCard.addView(text("速度", 13, theme.section, false));
    animSpeedValue = new TextView(this);
    animSpeedSeek = addSlider(speedCard, "整體速度",
        EffectSettings.MIN_ANIM_SPEED, EffectSettings.MAX_ANIM_SPEED, animSpeedPercent,
        animSpeedValue, value -> animSpeedPercent = value);
    root.addView(speedCard);

    LinearLayout transitionCard = card();
    transitionCard.addView(text("畫面轉場", 13, theme.section, false));
    TextView transitionNote = text(
        "只有 iOS 滑入：聊天室進出走系統視窗滑入，其他畫面 decor 滑入；"
            + "右滑返回維持自己的手勢動畫（含暗幕與邊緣陰影）。"
            + "全域速度滑桿縮放 decor 轉場時長，0% 為立即切換。",
        UiKit.TEXT_LABEL, colorMuted, false);
    transitionNote.setPadding(0, dp(3), 0, dp(6));
    transitionNote.setLineSpacing(0, 1.35f);
    transitionCard.addView(transitionNote);
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setMinimumHeight(dp(54));
    row.setPadding(0, dp(9), 0, dp(9));
    row.setClickable(true);
    LinearLayout texts = new LinearLayout(this);
    texts.setOrientation(LinearLayout.VERTICAL);
    texts.setPadding(0, 0, dp(8), 0);
    texts.addView(text("iOS 滑入", UiKit.TEXT_BODY, colorText, false));
    TextView desc = text("新畫面從右滑入，舊畫面留在原地", UiKit.TEXT_LABEL, colorMuted, false);
    desc.setPadding(0, dp(2), 0, 0);
    texts.addView(desc);
    row.addView(texts, new LinearLayout.LayoutParams(0,
        LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    TextView check = text("✓", 20, colorAccent, true);
    check.setGravity(Gravity.CENTER);
    row.addView(check, new LinearLayout.LayoutParams(dp(28), dp(28)));
    row.setOnClickListener(view -> playAnimationPreview());
    UiKit.pressable(row, 0.98f);
    transitionCard.addView(row);
    transitionCard.addView(sectionLabel("訊息動畫（實驗性）"));
    messageSegmented = new UiKit.Segmented(this, theme, MESSAGE_OPTIONS, UiKit.TEXT_BODY);
    messageSegmented.setSelected(indexOfValue(MESSAGE_VALUES, messageAnim), false);
    messageSegmented.setListener(index -> {
      messageAnim = MESSAGE_VALUES[index];
      applySettings(true);
      playAnimationPreview();
    });
    transitionCard.addView(messageSegmented);
    TextView messageNote = text(
        "LINE 聊天室是 Compose 繪製，沒有逐則訊息的 View 可動畫；"
            + "iOS 彈跳是盡力而為的實驗功能，沒有效果時不會影響聊天。",
        UiKit.TEXT_LABEL, colorMuted, false);
    messageNote.setPadding(0, dp(10), 0, 0);
    messageNote.setLineSpacing(0, 1.35f);
    transitionCard.addView(messageNote);
    root.addView(transitionCard);

    LinearLayout gestureCard = card();
    gestureCard.addView(text("手勢與細節", 13, theme.section, false));
    swipeBackSwitch = new Switch(this);
    gestureCard.addView(switchRow(swipeBackSwitch, "右滑返回",
        "像 Telegram 一樣：在聊天室與所有子頁面（設定、個人檔案、貼圖等）"
            + "往右拖，畫面跟著手指移動，拖過約三分之一或快速甩動放開就返回上一頁，"
            + "拖不夠會彈回。主頁五個分頁不生效；只認水平手勢，不影響上下捲動。",
        swipeBack,
        checked -> { swipeBack = checked; if (!refreshingAnimUi) applySettings(true); }));
    gestureCard.addView(divider(0));
    folderSwitchSwitch = new Switch(this);
    gestureCard.addView(switchRow(folderSwitchSwitch, "分類切換滑動動畫", "", folderSwitchAnim,
        checked -> { folderSwitchAnim = checked; if (!refreshingAnimUi) applySettings(true); }));
    gestureCard.addView(divider(0));
    bottomNavSwitch = new Switch(this);
    gestureCard.addView(switchRow(bottomNavSwitch, "底部導航彈跳（實驗性）", "", bottomNavBounce,
        checked -> { bottomNavBounce = checked; if (!refreshingAnimUi) applySettings(true); }));
    gestureCard.addView(divider(0));
    elasticBubblesSwitch = new Switch(this);
    gestureCard.addView(switchRow(elasticBubblesSwitch, "彈性訊息氣泡（實驗性）",
        "按壓聊天室訊息時有 spring 彈性回饋；只觀察觸控、不攔截，"
            + "右滑返回、長按預覽、右滑回覆照常。LINE 聊天室為 Compose 繪製，"
            + "多數情況是整頁微彈性。",
        elasticBubbles,
        checked -> { elasticBubbles = checked; if (!refreshingAnimUi) applySettings(true); }));
    root.addView(gestureCard);
    LinearLayout stickerCard = card();
    stickerCard.addView(text("貼圖", 13, theme.section, false));
    stickerSpeedValue = new TextView(this);
    stickerSpeedSeek = addSlider(stickerCard, "貼圖動畫速度（實驗性）",
        EffectSettings.MIN_STICKER_SPEED, EffectSettings.MAX_STICKER_SPEED,
        stickerSpeedPercent, stickerSpeedValue, value -> stickerSpeedPercent = value);
    root.addView(stickerCard);
    return pageScroll(root);
  }

  // ---- 1.5.1 fine-grained tuning cards (Knot-style list, sliders) ----

  private interface TuningSetter { void set(int value); }

  private void tuningSlider(LinearLayout card, String key, String label,
      int min, int max, int initial, String unit, TuningSetter setter) {
    TextView value = new TextView(this);
    SeekBar seek = addSliderUnit(card, label, min, max, initial, unit, value,
        v -> {
          setter.set(v);
          Motion.configure(currentSettings());
          // Advanced duplicates keep the main sliders honest.
          if (!syncingMainSliders && !refreshingAnimUi
              && !key.startsWith("main")) {
            syncingMainSliders = true;
            try {
              setTuningSeek("mainSpringFeel", springFeelValue());
              setTuningSeek("mainThreshold", swipeThresholdPercent);
              setTuningSeek("mainTransitionMs", transitionDurationMs);
              setTuningSeek("mainParallax", parallaxPercent);
              setTuningSeek("mainWind", particleWindPercent);
              setTuningSeek("mainListStrength", listScrollStrength);
            } finally {
              syncingMainSliders = false;
            }
          }
        });
    tuningSeeks.put(key, seek);
    tuningValues.put(key, value);
    seek.setTag(unit + "|" + min);
  }

  private void tuningSliderDesc(LinearLayout card, String key, String label,
      String desc, int min, int max, int initial, String unit, TuningSetter setter) {
    tuningSlider(card, key, label, min, max, initial, unit, setter);
    TextView d = text(desc, UiKit.TEXT_LABEL, colorMuted, false);
    d.setPadding(0, dp(1), 0, dp(4));
    d.setLineSpacing(0, 1.3f);
    card.addView(d);
  }

  /** Spring-feel slider position (0 soft .. 100 snappy); 50 = 1.5.1 default. */
  private int springFeelValue() {
    if (springStiffness <= 440) {
      return Math.max(0, Math.min(50,
          Math.round(50f * (springStiffness - 120) / 320f)));
    }
    return Math.max(50, Math.min(100,
        50 + Math.round(50f * (springStiffness - 440) / 460f)));
  }

  private void applySpringFeel(int feel) {
    if (feel <= 50) {
      springStiffness = 120 + Math.round(320f * feel / 50f);
      springDampingPercent = 120 - Math.round(35f * feel / 50f);
    } else {
      springStiffness = 440 + Math.round(460f * (feel - 50) / 50f);
      springDampingPercent = 85 - Math.round(40f * (feel - 50) / 50f);
    }
  }

  /** 1.5.2 main card: only the seven adjustments that matter most. */
  private LinearLayout buildMainTuningCard() {
    LinearLayout card = card();
    card.addView(text("主要調整", 13, theme.section, false));
    animSpeedValue = new TextView(this);
    animSpeedSeek = addSlider(card, "整體速度",
        EffectSettings.MIN_ANIM_SPEED, EffectSettings.MAX_ANIM_SPEED, animSpeedPercent,
        animSpeedValue, value -> animSpeedPercent = value);
    TextView speedDesc = text("所有動畫一起變快或變慢，0% 是直接關閉動畫",
        UiKit.TEXT_LABEL, colorMuted, false);
    speedDesc.setPadding(0, dp(1), 0, dp(4));
    card.addView(speedDesc);
    tuningSliderDesc(card, "mainSpringFeel", "彈簧手感",
        "左邊柔軟慢慢停，右邊俐落帶一點彈跳；中間是現在的手感",
        0, 100, springFeelValue(), "",
        v -> { if (!syncingMainSliders && !refreshingAnimUi) {
          applySpringFeel(v); syncAdvancedSliders(); } });
    tuningSliderDesc(card, "mainThreshold", "右滑返回門檻",
        "聊天室往右拖多遠才返回，數字越小越容易返回",
        10, 70, swipeThresholdPercent, "%",
        v -> { swipeThresholdPercent = v; syncAdvancedSliders(); });
    tuningSliderDesc(card, "mainTransitionMs", "轉場時長",
        "換畫面動畫跑多久，短一點俐落、長一點優雅",
        120, 900, transitionDurationMs, "ms",
        v -> { transitionDurationMs = v; syncAdvancedSliders(); });
    tuningSliderDesc(card, "mainParallax", "視差",
        "iOS 滑入時舊畫面跟著退多遠，越大層次感越強",
        0, 60, parallaxPercent, "%",
        v -> { parallaxPercent = v; syncAdvancedSliders(); });
    tuningSliderDesc(card, "mainWind", "飄落風向",
        "櫻花往左吹還是往右吹，0 是直直落下",
        -100, 100, particleWindPercent, "%",
        v -> { particleWindPercent = v; syncAdvancedSliders(); });
    card.addView(sectionLabel("列表滾動"));
    listScrollSegmented = new UiKit.Segmented(
        this, theme, EffectSettings.LIST_SCROLL_NAMES, UiKit.TEXT_BODY);
    listScrollSegmented.setSelected(
        indexOfValue(EffectSettings.LIST_SCROLL_VALUES, listScrollEffect), false);
    listScrollSegmented.setListener(index -> {
      listScrollEffect = EffectSettings.LIST_SCROLL_VALUES[index];
      applySettings(true);
    });
    card.addView(listScrollSegmented);
    TextView scrollDesc = text(
        "上下滑列表時每一列的動畫，設定 App 立即看得到；"
            + "LINE 聊天列表與聊天室上下滑也會盡力套用，順暢永遠優先。",
        UiKit.TEXT_LABEL, colorMuted, false);
    scrollDesc.setPadding(0, dp(8), 0, dp(2));
    scrollDesc.setLineSpacing(0, 1.3f);
    card.addView(scrollDesc);
    tuningSliderDesc(card, "mainListStrength", "滾動效果強度",
        "效果明顯程度，太強會眼花，建議先從一半開始",
        0, 100, listScrollStrength, "%",
        v -> { listScrollStrength = v; syncAdvancedSliders(); });
    scrollFrameGuardSwitch = new Switch(this);
    card.addView(switchRow(scrollFrameGuardSwitch, "幀率保護",
        "滑動掉幀時自動把效果變淡，先保順暢不卡頓", scrollFrameGuard,
        checked -> { scrollFrameGuard = checked;
          if (!refreshingAnimUi) applySettings(true); }));
    return card;
  }

  /** Push main-slider values into the advanced duplicates without loops. */
  private void syncAdvancedSliders() {
    if (syncingMainSliders || refreshingAnimUi) return;
    syncingMainSliders = true;
    try {
      setTuningSeek("stiffness", springStiffness);
      setTuningSeek("damping", springDampingPercent);
      setTuningSeek("threshold", swipeThresholdPercent);
      setTuningSeek("transitionMs", transitionDurationMs);
      setTuningSeek("parallax", parallaxPercent);
      setTuningSeek("wind", particleWindPercent);
      setTuningSeek("listStrength", listScrollStrength);
    } finally {
      syncingMainSliders = false;
    }
  }

  private void setTuningSeek(String key, int value) {
    SeekBar seek = tuningSeeks.get(key);
    if (seek == null || seek.getTag() == null) return;
    String[] tag = String.valueOf(seek.getTag()).split("\\|");
    seek.setProgress(value - Integer.parseInt(tag[1]));
  }

  private void refreshTuningUi() {
    boolean wasRefreshing = refreshingAnimUi;
    refreshingAnimUi = true;
    try {
    java.util.Map<String, Integer> values = new java.util.HashMap<>();
    values.put("stiffness", springStiffness);
    values.put("damping", springDampingPercent);
    values.put("transitionMs", transitionDurationMs);
    values.put("parallax", parallaxPercent);
    values.put("depth", transitionDepthPercent);
    values.put("rubber", rubberBandPercent);
    values.put("threshold", swipeThresholdPercent);
    values.put("fling", swipeFlingDp);
    values.put("projection", swipeProjectionMs);
    values.put("shadow", edgeShadowPercent);
    values.put("stagger", staggerMs);
    values.put("press", pressDepthPercent);
    values.put("switchPop", switchPopPercent);
    values.put("segment", segmentElasticPercent);
    values.put("indicator", indicatorRubberPercent);
    values.put("listStrength", listScrollStrength);
    values.put("shimmerSpeed", shimmerSpeedPercent);
    values.put("bannerHold", bannerHoldMs);
    values.put("hero", heroMorphPercent);
    values.put("messageBounce", messageBouncePercent);
    values.put("navBounce", navBouncePercent);
    values.put("folderSlide", folderSlideDp);
    values.put("folderFade", folderFadePercent);
    values.put("sway", particleSwayPercent);
    values.put("spin", particleSpinPercent);
    values.put("wind", particleWindPercent);
    values.put("mainSpringFeel", springFeelValue());
    values.put("mainThreshold", swipeThresholdPercent);
    values.put("mainTransitionMs", transitionDurationMs);
    values.put("mainParallax", parallaxPercent);
    values.put("mainWind", particleWindPercent);
    values.put("mainListStrength", listScrollStrength);
    values.put("scrollSmooth", scrollSmoothPercent);
    values.put("scrollFriction", scrollFrictionPercent);
    values.put("scrollOverscroll", scrollOverscrollPercent);
    values.put("clickZoomStart", clickZoomStartPercent);
    values.put("clickZoomDim", clickZoomDimPercent);
    for (java.util.Map.Entry<String, Integer> e : values.entrySet()) {
      SeekBar seek = tuningSeeks.get(e.getKey());
      TextView value = tuningValues.get(e.getKey());
      if (seek == null || value == null) continue;
      String[] tag = String.valueOf(seek.getTag()).split("\\|");
      int min = Integer.parseInt(tag[1]);
      seek.setProgress(e.getValue() - min);
      value.setText(e.getValue() + tag[0]);
    }
    if (listScrollSegmented != null) {
      listScrollSegmented.setSelected(
          indexOfValue(EffectSettings.LIST_SCROLL_VALUES, listScrollEffect), false);
    }
    if (bannerSegmented != null) {
      bannerSegmented.setSelected(
          indexOfValue(EffectSettings.BANNER_VALUES, bannerStyle), false);
    }
    if (loadingSegmented != null) {
      loadingSegmented.setSelected(
          indexOfValue(EffectSettings.LOADING_VALUES, loadingStyle), false);
    }
    if (scrollFrameGuardSwitch != null) {
      scrollFrameGuardSwitch.setChecked(scrollFrameGuard);
    }
    if (shimmerSwitch != null) shimmerSwitch.setChecked(shimmerEnabled);
    if (heroMorphSwitch != null) heroMorphSwitch.setChecked(heroMorphEnabled);
    refreshPreviewExtras();
    } finally {
      refreshingAnimUi = wasRefreshing;
    }
  }

  private LinearLayout buildSpringCard() {
    LinearLayout card = card();
    card.addView(text("彈簧手感", 13, theme.section, false));
    TextView note = text("套用到 LINE 右滑返回、訊息與導航彈跳，"
        + "以及設定 App 的頁面、開關與分段控制。剛性越大越快，阻尼越小越彈。",
        UiKit.TEXT_LABEL, colorMuted, false);
    note.setPadding(0, dp(3), 0, 0);
    note.setLineSpacing(0, 1.35f);
    card.addView(note);
    tuningSlider(card, "stiffness", "彈簧剛性", 80, 900, springStiffness, "",
        v -> springStiffness = v);
    tuningSlider(card, "damping", "彈簧阻尼", 30, 150, springDampingPercent, "%",
        v -> springDampingPercent = v);
    tuningSlider(card, "stagger", "列表依序進場間隔", 0, 120, staggerMs, "ms",
        v -> staggerMs = v);
    return card;
  }

  private LinearLayout buildTransitionTuningCard() {
    LinearLayout card = card();
    card.addView(text("轉場微調", 13, theme.section, false));
    tuningSlider(card, "transitionMs", "轉場時長", 120, 900, transitionDurationMs, "ms",
        v -> transitionDurationMs = v);
    tuningSlider(card, "parallax", "視差比例（iOS 滑入）", 0, 60, parallaxPercent, "%",
        v -> parallaxPercent = v);
    return card;
  }

  private LinearLayout buildSwipeTuningCard() {
    LinearLayout card = card();
    card.addView(text("右滑返回微調", 13, theme.section, false));
    tuningSlider(card, "rubber", "橡皮筋阻力", 0, 100, rubberBandPercent, "%",
        v -> rubberBandPercent = v);
    tuningSlider(card, "threshold", "完成門檻（畫面寬度）", 10, 70,
        swipeThresholdPercent, "%", v -> swipeThresholdPercent = v);
    tuningSlider(card, "fling", "甩動完成速度", 200, 1600, swipeFlingDp, "dp/s",
        v -> swipeFlingDp = v);
    tuningSlider(card, "projection", "速度投影時間", 0, 600, swipeProjectionMs, "ms",
        v -> swipeProjectionMs = v);
    tuningSlider(card, "shadow", "邊緣陰影濃度", 0, 100, edgeShadowPercent, "%",
        v -> edgeShadowPercent = v);
    return card;
  }

  private LinearLayout buildMicroTuningCard() {
    LinearLayout card = card();
    card.addView(text("微互動", 13, theme.section, false));
    tuningSlider(card, "press", "按壓縮放深度", 0, 100, pressDepthPercent, "%",
        v -> pressDepthPercent = v);
    tuningSlider(card, "switchPop", "開關彈跳強度", 0, 100, switchPopPercent, "%",
        v -> switchPopPercent = v);
    tuningSlider(card, "segment", "分段控制彈性", 0, 100, segmentElasticPercent, "%",
        v -> segmentElasticPercent = v);
    tuningSlider(card, "indicator", "頁籤指示器橡皮筋", 0, 100,
        indicatorRubberPercent, "%", v -> indicatorRubberPercent = v);
    tuningSlider(card, "messageBounce", "訊息彈跳強度", 0, 100,
        messageBouncePercent, "%", v -> messageBouncePercent = v);
    tuningSlider(card, "navBounce", "底部導航彈跳強度", 0, 100,
        navBouncePercent, "%", v -> navBouncePercent = v);
    tuningSlider(card, "folderSlide", "分類切換滑動距離", 0, 48, folderSlideDp, "dp",
        v -> folderSlideDp = v);
    tuningSlider(card, "folderFade", "分類切換淡出", 0, 60, folderFadePercent, "%",
        v -> folderFadePercent = v);
    return card;
  }

  private LinearLayout buildListTuningCard() {
    LinearLayout card = card();
    card.addView(text("列表滾動物理", 13, theme.section, false));
    TextView note = text("效果樣式與強度在主要調整區；這裡調滑動本身的手感。"
        + "設定 App 所有列表立即套用，LINE 聊天列表與聊天室上下滑盡力套用"
        + "（原生列表逐列、Compose 畫面整體微動），幀率保護開著時掉幀自動降級。",
        UiKit.TEXT_LABEL, colorMuted, false);
    note.setPadding(0, dp(3), 0, dp(4));
    note.setLineSpacing(0, 1.35f);
    card.addView(note);
    tuningSliderDesc(card, "scrollSmooth", "跟隨平滑",
        "效果跟著手指的柔順程度，越高越絲滑但越慢半拍",
        0, 95, scrollSmoothPercent, "%", v -> scrollSmoothPercent = v);
    tuningSliderDesc(card, "scrollFriction", "慣性滑行",
        "放手後滑多遠，100 是原本手感，越高滑越遠",
        30, 250, scrollFrictionPercent, "%", v -> scrollFrictionPercent = v);
    tuningSliderDesc(card, "scrollOverscroll", "邊緣回彈",
        "滑到底再拉的橡皮筋強度，0 是完全不回彈",
        0, 100, scrollOverscrollPercent, "%", v -> scrollOverscrollPercent = v);
    tuningSlider(card, "listStrength", "列表捲動強度", 0, 100, listScrollStrength, "%",
        v -> listScrollStrength = v);
    shimmerSwitch = new Switch(this);
    card.addView(switchRow(shimmerSwitch, "骨架屏 shimmer",
        "在上方預覽顯示骨架掃光（設定 App）", shimmerEnabled,
        checked -> {
          shimmerEnabled = checked;
          refreshPreviewExtras();
          if (!refreshingAnimUi) applySettings(true);
        }));
    tuningSlider(card, "shimmerSpeed", "骨架掃光速度", 30, 300, shimmerSpeedPercent, "%",
        v -> { shimmerSpeedPercent = v; refreshPreviewExtras(); });
    card.addView(sectionLabel("頂部橫幅樣式（設定 App）"));
    bannerSegmented = new UiKit.Segmented(
        this, theme, EffectSettings.BANNER_NAMES, UiKit.TEXT_BODY);
    bannerSegmented.setSelected(
        indexOfValue(EffectSettings.BANNER_VALUES, bannerStyle), false);
    bannerSegmented.setListener(index -> {
      bannerStyle = EffectSettings.BANNER_VALUES[index];
      applySettings(true);
    });
    card.addView(bannerSegmented);
    tuningSlider(card, "bannerHold", "橫幅停留時間", 800, 4000, bannerHoldMs, "ms",
        v -> bannerHoldMs = v);
    card.addView(sectionLabel("載入動畫樣式（設定 App 預覽）"));
    loadingSegmented = new UiKit.Segmented(
        this, theme, EffectSettings.LOADING_NAMES, UiKit.TEXT_BODY);
    loadingSegmented.setSelected(
        indexOfValue(EffectSettings.LOADING_VALUES, loadingStyle), false);
    loadingSegmented.setListener(index -> {
      loadingStyle = EffectSettings.LOADING_VALUES[index];
      refreshPreviewExtras();
      applySettings(true);
    });
    card.addView(loadingSegmented);
    return card;
  }

  private LinearLayout buildParticleTuningCard() {
    LinearLayout card = card();
    card.addView(text("飄落粒子", 13, theme.section, false));
    tuningSlider(card, "sway", "左右搖擺", 0, 200, particleSwayPercent, "%",
        v -> particleSwayPercent = v);
    tuningSlider(card, "spin", "旋轉速度", 0, 200, particleSpinPercent, "%",
        v -> particleSpinPercent = v);
    tuningSlider(card, "wind", "風向（負左、正右）", -100, 100, particleWindPercent, "%",
        v -> particleWindPercent = v);
    return card;
  }

  private View buildAnimationPreview() {
    animPreviewFrame = new FrameLayout(this);
    GradientDrawable bg = new GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        new int[] {theme.nightPlumSoft, theme.nightPlum});
    bg.setCornerRadius(dp(24));
    bg.setStroke(Math.max(1, dp(1)), Color.argb(50, 255, 255, 255));
    animPreviewFrame.setBackground(bg);
    UiKit.capsuleOutline(animPreviewFrame, dp(24));
    animPreviewFrame.setClipToOutline(true);

    TextView behind = text("聊天列表", UiKit.TEXT_BODY, Color.argb(160, 255, 255, 255), false);
    FrameLayout.LayoutParams behindParams = new FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
    behindParams.gravity = Gravity.CENTER_VERTICAL | Gravity.START;
    behindParams.setMargins(dp(18), 0, 0, 0);
    animPreviewFrame.addView(behind, behindParams);

    animPreviewCard = text("聊天室", UiKit.TEXT_HEADLINE, Color.rgb(66, 42, 52), true);
    animPreviewCard.setBackground(UiKit.rounded(Color.WHITE, dp(18), 0, 0));
    animPreviewCard.setGravity(Gravity.CENTER);
    animPreviewCard.setElevation(dp(6));
    FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(dp(180), dp(96));
    cardParams.gravity = Gravity.CENTER;
    animPreviewFrame.addView(animPreviewCard, cardParams);

    animPreviewBubble = text("嗨，晚點見", UiKit.TEXT_BODY, Color.WHITE, false);
    animPreviewBubble.setBackground(UiKit.rounded(theme.success, dp(18), 0, 0));
    animPreviewBubble.setGravity(Gravity.CENTER);
    animPreviewBubble.setPadding(dp(16), dp(8), dp(16), dp(8));
    animPreviewBubble.setElevation(dp(4));
    FrameLayout.LayoutParams bubbleParams = new FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
    bubbleParams.gravity = Gravity.BOTTOM | Gravity.END;
    bubbleParams.setMargins(0, 0, dp(16), dp(14));
    animPreviewFrame.addView(animPreviewBubble, bubbleParams);

    TextView label = text("點我預覽轉場", UiKit.TEXT_CAPTION,
        Color.argb(170, 255, 255, 255), false);
    FrameLayout.LayoutParams labelParams = new FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
    labelParams.gravity = Gravity.TOP | Gravity.END;
    labelParams.setMargins(0, dp(10), dp(14), 0);
    animPreviewFrame.addView(label, labelParams);

    // Skeleton shimmer bar (TABAnimated/SkeletonView concept, settings only).
    shimmerBar = new View(this);
    shimmerBar.setBackground(UiKit.rounded(
        Color.argb(70, 255, 255, 255), dp(8), 0, 0));
    FrameLayout.LayoutParams shimmerParams = new FrameLayout.LayoutParams(dp(150), dp(16));
    shimmerParams.gravity = Gravity.TOP | Gravity.START;
    shimmerParams.setMargins(dp(16), dp(16), 0, 0);
    animPreviewFrame.addView(shimmerBar, shimmerParams);
    // Loading indicator preview (NVActivityIndicatorView concept, settings only).
    loadingPreview = new LoadingPreviewView(this);
    FrameLayout.LayoutParams loadingParams =
        new FrameLayout.LayoutParams(dp(54), dp(24));
    loadingParams.gravity = Gravity.BOTTOM | Gravity.START;
    loadingParams.setMargins(dp(16), 0, 0, dp(14));
    animPreviewFrame.addView(loadingPreview, loadingParams);
    refreshPreviewExtras();

    animPreviewFrame.setOnClickListener(view -> playAnimationPreview());
    UiKit.pressable(animPreviewFrame, 0.99f);
    animPreviewFrame.setLayoutParams(new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, dp(190)));
    return animPreviewFrame;
  }

  /** Plays the iOS slide + message bounce on the preview card. */
  private void playAnimationPreview() {
    if (animPreviewCard == null || animPreviewFrame == null) return;
    int width = animPreviewFrame.getWidth();
    if (width <= 0) return;
    long duration = animSpeedPercent <= 0 ? 0
        : Math.max(80, Math.min(1200,
            Math.round(transitionDurationMs * 100.0 / animSpeedPercent)));
    android.view.animation.PathInterpolator ios =
        new android.view.animation.PathInterpolator(0.32f, 0.72f, 0f, 1f);
    animPreviewCard.animate().cancel();
    animPreviewCard.setTranslationY(0f);
    animPreviewCard.setScaleX(1f);
    animPreviewCard.setScaleY(1f);
    animPreviewCard.setAlpha(1f);
    animPreviewCard.setRotationY(0f);
    if (duration == 0) {
      animPreviewCard.setTranslationX(0f);
      playBubblePreview(duration);
      return;
    }
    animPreviewCard.setTranslationX(width);
    animPreviewCard.animate()
        .translationX(0f)
        .setDuration(duration)
        .setInterpolator(ios)
        .withEndAction(() -> playBubblePreview(duration))
        .start();
  }

  private void playBubblePreview(long duration) {
    if (animPreviewBubble == null) return;
    if (!EffectSettings.MESSAGE_IOS_BOUNCE.equals(messageAnim) || duration == 0) return;
    animPreviewBubble.animate().cancel();
    float bs = 1f - 0.8f * (messageBouncePercent / 100f);
    animPreviewBubble.setScaleX(bs);
    animPreviewBubble.setScaleY(bs);
    animPreviewBubble.setAlpha(0f);
    animPreviewBubble.animate().scaleX(1f).scaleY(1f).alpha(1f)
        .setDuration(Math.max(120, duration))
        .setInterpolator(Motion.bouncy())
        .start();
  }

  private void refreshPreviewExtras() {
    if (shimmerBar != null) {
      shimmerBar.setVisibility(shimmerEnabled ? View.VISIBLE : View.GONE);
      if (shimmerAnimator != null) shimmerAnimator.cancel();
      if (shimmerEnabled) {
        shimmerAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f);
        shimmerAnimator.setDuration(
            Math.max(300, Math.round(1400 * 100.0 / shimmerSpeedPercent)));
        shimmerAnimator.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        shimmerAnimator.setRepeatMode(android.animation.ValueAnimator.REVERSE);
        shimmerAnimator.addUpdateListener(anim -> {
          float f = (Float) anim.getAnimatedValue();
          shimmerBar.setAlpha(0.25f + 0.75f * f);
          shimmerBar.setTranslationX(dp(90) * f);
        });
        shimmerAnimator.start();
      }
    }
    if (loadingPreview instanceof LoadingPreviewView) {
      ((LoadingPreviewView) loadingPreview).setStyle(loadingStyle);
    }
  }

  /** NVActivityIndicatorView-style loading preview: dots / ring / bars. */
  private final class LoadingPreviewView extends View {
    private String style = EffectSettings.LOADING_DOTS;
    private final android.graphics.Paint paint =
        new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    private float phase;

    LoadingPreviewView(android.content.Context context) {
      super(context);
      paint.setColor(Color.WHITE);
      paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
      loadingAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f);
      loadingAnimator.setDuration(900);
      loadingAnimator.setRepeatCount(android.animation.ValueAnimator.INFINITE);
      loadingAnimator.addUpdateListener(anim -> {
        phase = (Float) anim.getAnimatedValue();
        if (getVisibility() == View.VISIBLE) invalidate();
      });
      loadingAnimator.start();
    }

    void setStyle(String newStyle) {
      style = newStyle == null ? EffectSettings.LOADING_NONE : newStyle;
      setVisibility(EffectSettings.LOADING_NONE.equals(style) ? View.GONE : View.VISIBLE);
      invalidate();
    }

    @Override protected void onDraw(android.graphics.Canvas canvas) {
      super.onDraw(canvas);
      float w = getWidth(), h = getHeight();
      if (EffectSettings.LOADING_RING.equals(style)) {
        paint.setStyle(android.graphics.Paint.Style.STROKE);
        paint.setStrokeWidth(dp(3));
        float r = Math.min(w, h) / 2f - dp(3);
        canvas.drawArc(w / 2f - r, h / 2f - r, w / 2f + r, h / 2f + r,
            phase * 360f, 270f, false, paint);
        paint.setStyle(android.graphics.Paint.Style.FILL);
        return;
      }
      if (EffectSettings.LOADING_BARS.equals(style)) {
        paint.setStrokeWidth(dp(4));
        for (int i = 0; i < 5; i++) {
          float x = dp(6) + i * dp(10);
          float amp = (float) Math.abs(Math.sin((phase + i * 0.15f) * Math.PI));
          float half = dp(3) + amp * (h / 2f - dp(4));
          canvas.drawLine(x, h / 2f - half, x, h / 2f + half, paint);
        }
        return;
      }
      for (int i = 0; i < 3; i++) {
        float bounce = (float) Math.max(0,
            Math.sin((phase * 2f - i * 0.25f) * Math.PI));
        canvas.drawCircle(dp(10) + i * dp(17), h - dp(7) - bounce * dp(10),
            dp(4), paint);
      }
    }
  }

  private void applyAnimationPreset(int speed, String transition, String message,
      int stickerSpeed, boolean folderSwitch, boolean bottomNav, boolean swipeBackValue,
      boolean broadcast) {
    animSpeedPercent = speed;
    transitionStyle = EffectSettings.TRANSITION_IOS_PUSH; // 1.6.9: only style
    messageAnim = message;
    stickerSpeedPercent = stickerSpeed;
    folderSwitchAnim = folderSwitch;
    bottomNavBounce = bottomNav;
    swipeBack = swipeBackValue;
    refreshingAnimUi = true;
    try {
      if (animSpeedSeek != null) {
        animSpeedSeek.setProgress(speed - EffectSettings.MIN_ANIM_SPEED);
      }
      if (stickerSpeedSeek != null) {
        stickerSpeedSeek.setProgress(stickerSpeed - EffectSettings.MIN_STICKER_SPEED);
      }
      if (folderSwitchSwitch != null) folderSwitchSwitch.setChecked(folderSwitch);
      if (bottomNavSwitch != null) bottomNavSwitch.setChecked(bottomNav);
      if (swipeBackSwitch != null) swipeBackSwitch.setChecked(swipeBackValue);
      if (messageSegmented != null) {
        messageSegmented.setSelected(indexOfValue(MESSAGE_VALUES, message), true);
      }
    } finally {
      refreshingAnimUi = false;
    }
    if (broadcast) {
      applySettings(true);
      playAnimationPreview();
    }
  }

  // ---- detail: 外觀 ----------------------------------------------------------------

  private View buildAppearanceDetailPage() {
    LinearLayout root = new LinearLayout(this);
    root.addView(detailHeader("外觀", "AMOLED 純黑、Material You 取色、懸浮底欄與 accent 顏色。"));

    LinearLayout hero = card();
    ((LinearLayout.LayoutParams) hero.getLayoutParams()).topMargin = 0;
    hero.addView(text("目前配色", 13, theme.section, false));
    TextView heroSub = text(materialYou
            ? "Material You：依系統桌布動態取色。"
            : "櫻花粉主題：固定粉色系，深色／淺色跟隨系統。",
        UiKit.TEXT_LABEL, colorMuted, false);
    heroSub.setPadding(0, dp(3), 0, dp(14));
    hero.addView(heroSub);
    LinearLayout swatches = new LinearLayout(this);
    swatches.setOrientation(LinearLayout.HORIZONTAL);
    int[] swatchColors = {
        colorAccent, colorPrimaryContainer, theme.moonGold,
        theme.surfaceContainerHigh, colorSurfaceVariant
    };
    String[] swatchNames = {"櫻花粉", "容器", "月光金", "卡片", "底層"};
    for (int i = 0; i < swatchColors.length; i++) {
      LinearLayout swatch = new LinearLayout(this);
      swatch.setOrientation(LinearLayout.VERTICAL);
      swatch.setGravity(Gravity.CENTER_HORIZONTAL);
      View dot = new View(this);
      GradientDrawable dotBg = new GradientDrawable();
      dotBg.setShape(GradientDrawable.OVAL);
      dotBg.setColor(swatchColors[i]);
      dotBg.setStroke(Math.max(1, dp(1)), theme.cardStroke);
      dot.setBackground(dotBg);
      dot.setElevation(dp(2));
      swatch.addView(dot, new LinearLayout.LayoutParams(dp(44), dp(44)));
      TextView name = text(swatchNames[i], UiKit.TEXT_CAPTION, colorMuted, false);
      name.setGravity(Gravity.CENTER);
      name.setPadding(0, dp(6), 0, 0);
      swatch.addView(name);
      swatches.addView(swatch, new LinearLayout.LayoutParams(0,
          LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    }
    hero.addView(swatches);
    root.addView(hero);

    LinearLayout toggleCard = quietGroup();
    ((LinearLayout.LayoutParams) toggleCard.getLayoutParams()).topMargin = dp(22);
    Switch materialYouSwitch = new Switch(this);
    toggleCard.addView(switchRow(materialYouSwitch,
        "Material You 取色",
        "開啟後依系統桌布動態取色（Android 12+），設定 App 與編輯分類對話框同步換色；"
            + "關閉為櫻花粉主題",
        materialYou,
        checked -> {
          materialYou = checked;
          applySettings(true);
          getIntent().putExtra("tab", TAB_MORE);
          getIntent().putExtra("detail", DETAIL_APPEARANCE);
          getIntent().removeExtra("page");
          recreate();
        }));
    toggleCard.addView(divider(0));
    Switch amoledSwitch = new Switch(this);
    toggleCard.addView(switchRow(amoledSwitch,
        "AMOLED 純黑背景",
        "背景與卡片改為純黑（#000000），省電且配流星／星空效果最好；"
            + "設定 App 與 LINE 內對話框同步，開啟時強制深色",
        amoled,
        checked -> {
          amoled = checked;
          applySettings(true);
          getIntent().putExtra("tab", TAB_MORE);
          getIntent().putExtra("detail", DETAIL_APPEARANCE);
          getIntent().removeExtra("page");
          recreate();
        }));
    toggleCard.addView(divider(0));
    Switch floatingSwitch = new Switch(this);
    toggleCard.addView(switchRow(floatingSwitch,
        "懸浮分頁底欄",
        "在主畫面使用懸浮 Liquid Glass 分頁底欄；關閉為 Knot 式分類清單",
        floatingGlass,
        checked -> {
          floatingGlass = checked;
          getSharedPreferences(UI_PREFS_NAME, MODE_PRIVATE)
              .edit().putBoolean("floating_glass", checked).apply();
          getIntent().putExtra("tab", TAB_MORE);
          getIntent().putExtra("detail", DETAIL_APPEARANCE);
          getIntent().removeExtra("page");
          recreate();
        }));
    toggleCard.addView(divider(0));
    liquidGlassSwitch = new Switch(this);
    toggleCard.addView(switchRow(liquidGlassSwitch, "LINE Liquid Glass（實驗性）",
        "LINE 主頁底欄與聊天室頂欄／輸入列加上半透明玻璃膠囊"
            + "（無即時模糊）；Knot 隱藏分頁時自動不顯示。",
        liquidGlass,
        checked -> { liquidGlass = checked; applySettings(true); }));
    root.addView(toggleCard);

    LinearLayout accentCard = card();
    accentCard.addView(text("Accent 顏色", 13, theme.section, false));
    TextView accentSub = text(
        "選一個 accent，設定 App 與 LINE 內對話框同步換色；"
            + "Material You 開啟時保留桌布中性色，只換 accent。",
        UiKit.TEXT_LABEL, colorMuted, false);
    accentSub.setPadding(0, dp(3), 0, dp(14));
    accentSub.setLineSpacing(0, 1.35f);
    accentCard.addView(accentSub);
    LinearLayout accentRow = new LinearLayout(this);
    accentRow.setOrientation(LinearLayout.HORIZONTAL);
    int[][] presets = {
        {0, Color.rgb(232, 98, 143)}, {ACCENT_GOLD, ACCENT_GOLD},
        {ACCENT_BLUE, ACCENT_BLUE}, {ACCENT_GREEN, ACCENT_GREEN}};
    String[] presetNames = {"櫻花粉", "月光金", "夜空藍", "新芽綠"};
    for (int i = 0; i < presets.length; i++) {
      final int value = presets[i][0];
      LinearLayout item = new LinearLayout(this);
      item.setOrientation(LinearLayout.VERTICAL);
      item.setGravity(Gravity.CENTER_HORIZONTAL);
      item.setClickable(true);
      item.setContentDescription(presetNames[i]);
      View dot = new View(this);
      GradientDrawable dotBg = new GradientDrawable();
      dotBg.setShape(GradientDrawable.OVAL);
      dotBg.setColor(presets[i][1]);
      dotBg.setStroke(Math.max(1, dp(accentColor == value ? 3 : 1)),
          accentColor == value ? colorTitle : theme.cardStroke);
      dot.setBackground(dotBg);
      dot.setElevation(dp(2));
      item.addView(dot, new LinearLayout.LayoutParams(dp(48), dp(48)));
      TextView name = text(presetNames[i], UiKit.TEXT_CAPTION,
          accentColor == value ? colorTitle : colorMuted, accentColor == value);
      name.setGravity(Gravity.CENTER);
      name.setPadding(0, dp(6), 0, 0);
      item.addView(name);
      item.setOnClickListener(view -> applyAccent(value, TAB_MORE, DETAIL_APPEARANCE));
      UiKit.pressable(item, 0.92f);
      accentRow.addView(item, new LinearLayout.LayoutParams(0,
          LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    }
    LinearLayout customItem = new LinearLayout(this);
    customItem.setOrientation(LinearLayout.VERTICAL);
    customItem.setGravity(Gravity.CENTER_HORIZONTAL);
    customItem.setClickable(true);
    customItem.setContentDescription("自訂 accent 顏色");
    View customDot = new View(this);
    GradientDrawable customBg = new GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        new int[] {Color.rgb(232, 98, 143), ACCENT_GOLD, ACCENT_GREEN, ACCENT_BLUE});
    customBg.setShape(GradientDrawable.OVAL);
    boolean customSelected = accentColor != 0 && accentColor != ACCENT_GOLD
        && accentColor != ACCENT_BLUE && accentColor != ACCENT_GREEN;
    customBg.setStroke(Math.max(1, dp(customSelected ? 3 : 1)),
        customSelected ? colorTitle : theme.cardStroke);
    customDot.setBackground(customBg);
    customDot.setElevation(dp(2));
    customItem.addView(customDot, new LinearLayout.LayoutParams(dp(48), dp(48)));
    TextView customName = text("自訂", UiKit.TEXT_CAPTION,
        customSelected ? colorTitle : colorMuted, customSelected);
    customName.setGravity(Gravity.CENTER);
    customName.setPadding(0, dp(6), 0, 0);
    customItem.addView(customName);
    customItem.setOnClickListener(view -> showAccentPicker());
    UiKit.pressable(customItem, 0.92f);
    accentRow.addView(customItem, new LinearLayout.LayoutParams(0,
        LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    accentCard.addView(accentRow);
    root.addView(accentCard);

    LinearLayout noteCard = quietGroup();
    ((LinearLayout.LayoutParams) noteCard.getLayoutParams()).topMargin = dp(18);
    TextView note = text(
        "介面採 NPatch 式清爽分組：大標題、藍色分區標籤、淺灰分組卡與平面底欄；"
            + "開啟懸浮分頁底欄後，導航改為 Liquid Glass 膠囊。切換取色後 App 會即時重建套用，"
            + "LINE 內對話框下次開啟時換色。",
        UiKit.TEXT_LABEL, colorMuted, false);
    note.setPadding(dp(8), 0, dp(8), 0);
    note.setLineSpacing(0, 1.4f);
    noteCard.addView(note);
    root.addView(noteCard);
    return pageScroll(root);
  }

  // ---- detail: 探測與診斷 -----------------------------------------------------------

  /** 1.0.1 效能診斷 card: lag-episode report from the LINE process. */
  private View buildPerfCard() {
    LinearLayout card = card();
    ((LinearLayout.LayoutParams) card.getLayoutParams()).topMargin = 0;
    card.addView(text("效能診斷", 13, theme.section, false));
    TextView note = text(
        "記錄幀時間、主執行緒阻塞與記憶體趨勢，找出 LINE 用久變卡的原因。"
            + "只記數字與頁面類別名，不含聊天內容。卡頓發生後（或強制停止重開 LINE 後）"
            + "回來這裡按「複製效能報告」貼給 Lunette。",
        UiKit.TEXT_BODY, colorMuted, false);
    note.setLineSpacing(0, 1.35f);
    note.setPadding(0, dp(3), 0, dp(6));
    card.addView(note);
    Switch perfSwitch = new Switch(this);
    card.addView(switchRow(perfSwitch, "啟用效能診斷",
        "低開銷計數器，預設開啟；關閉後 LINE 內停止記錄",
        perfDiagEnabled,
        checked -> {
          perfDiagEnabled = checked;
          applySettings(true);
          refreshHealth();
        }));
    perfStatusView = text("記憶體狀態：尚無報告（開啟 LINE 使用一段時間後按重新整理）",
        UiKit.TEXT_BODY, colorText, true);
    perfStatusView.setPadding(0, dp(10), 0, dp(2));
    card.addView(perfStatusView);
    Switch guardSwitch = new Switch(this);
    card.addView(switchRow(guardSwitch, "效能守護",
        "heap ≥85% 清快取＋分類掃描降頻（不暫停飄落）；≥92% 且 LINE 在背景 60 秒自動重啟"
            + "（前景與通話中永不重啟，每日上限 4 次）；卡頓時只讓掃描降頻 30 秒",
        perfGuardEnabled,
        checked -> {
          perfGuardEnabled = checked;
          applySettings(true);
          refreshHealth();
        }));
    Button restartLine = new Button(this);
    restartLine.setText("一鍵重啟 LINE");
    styleTonalButton(restartLine);
    restartLine.setOnClickListener(view ->
        new AlertDialog.Builder(this)
            .setTitle("重啟 LINE？")
            .setMessage("會結束 LINE 目前的 process 並重新開啟，效果等同強制停止後重開。"
                + "聊天記錄不受影響；正在通話時不會執行。")
            .setNegativeButton("取消", null)
            .setPositiveButton("重啟", (dialog, which) -> {
              Intent intent = new Intent(PerfGuard.ACTION_RESTART_LINE);
              intent.setPackage(EffectSettings.LINE_PACKAGE);
              sendBroadcast(intent);
              Toast.makeText(this, "正在重啟 LINE…", Toast.LENGTH_SHORT).show();
              // LINE kills its process ~700ms after the broadcast; launch
              // after that so the intent lands on a fresh process. If LINE
              // was not running, this simply opens it.
              new android.os.Handler(android.os.Looper.getMainLooper())
                  .postDelayed(this::openLine, 1100L);
            })
            .show());
    card.addView(restartLine, spacedParams(dp(10)));
    perfResultView = text("尚無效能報告。開啟 LINE 使用一段時間後回來看。",
        12, colorText, false);
    perfResultView.setTypeface(Typeface.MONOSPACE);
    perfResultView.setTextIsSelectable(true);
    perfResultView.setPadding(dp(14), dp(14), dp(14), dp(14));
    perfResultView.setBackground(UiKit.rounded(theme.surfaceContainerLow, dp(16),
        theme.cardStroke, Math.max(1, dp(1))));
    card.addView(perfResultView, spacedParams(dp(12)));

    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    Button refresh = new Button(this);
    refresh.setText("重新整理");
    styleTonalButton(refresh);
    refresh.setOnClickListener(view -> {
      Intent intent = new Intent(PerfDiag.ACTION_REQUEST_PERF);
      intent.setPackage(EffectSettings.LINE_PACKAGE);
      sendBroadcast(intent);
      Toast.makeText(this, "已向 LINE 要求最新報告（LINE 需在執行中）",
          Toast.LENGTH_SHORT).show();
    });
    LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(0, dp(52), 1f);
    refreshParams.setMargins(0, 0, dp(4), 0);
    row.addView(refresh, refreshParams);
    Button copy = new Button(this);
    copy.setText("複製效能報告");
    stylePrimaryButton(copy);
    copy.setOnClickListener(view -> {
      String result = ProbeReceiver.perfText(this);
      if (result == null) {
        Toast.makeText(this, "尚無效能報告", Toast.LENGTH_SHORT).show();
        return;
      }
      android.content.ClipboardManager clipboard =
          (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
      clipboard.setPrimaryClip(android.content.ClipData.newPlainText("sakura-perf", result));
      Toast.makeText(this, "效能報告已複製", Toast.LENGTH_SHORT).show();
    });
    LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(0, dp(52), 1f);
    copyParams.setMargins(dp(4), 0, 0, 0);
    row.addView(copy, copyParams);
    card.addView(row, spacedParams(dp(12)));

    LinearLayout row2 = new LinearLayout(this);
    row2.setOrientation(LinearLayout.HORIZONTAL);
    Button share = new Button(this);
    share.setText("分享報告");
    styleTonalButton(share);
    share.setOnClickListener(view -> {
      String result = ProbeReceiver.perfText(this);
      if (result == null) {
        Toast.makeText(this, "尚無效能報告", Toast.LENGTH_SHORT).show();
        return;
      }
      Intent send = new Intent(Intent.ACTION_SEND);
      send.setType("text/plain");
      send.putExtra(Intent.EXTRA_SUBJECT, "Sakura 效能診斷報告");
      send.putExtra(Intent.EXTRA_TEXT, result);
      startActivity(Intent.createChooser(send, "分享效能報告"));
    });
    LinearLayout.LayoutParams shareParams = new LinearLayout.LayoutParams(0, dp(52), 1f);
    shareParams.setMargins(0, 0, dp(4), 0);
    row2.addView(share, shareParams);
    Button clear = new Button(this);
    clear.setText("清除效能資料");
    styleTonalButton(clear);
    clear.setTextColor(theme.error);
    clear.setOnClickListener(view -> {
      Intent intent = new Intent(PerfDiag.ACTION_CLEAR_PERF);
      intent.setPackage(EffectSettings.LINE_PACKAGE);
      sendBroadcast(intent);
      getSharedPreferences("sakura_probe_result", MODE_PRIVATE)
          .edit().remove("perf").apply();
      refreshPerfResult();
      Toast.makeText(this, "效能資料已清除", Toast.LENGTH_SHORT).show();
    });
    LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(0, dp(52), 1f);
    clearParams.setMargins(dp(4), 0, 0, 0);
    row2.addView(clear, clearParams);
    card.addView(row2, spacedParams(dp(10)));
    refreshPerfResult();
    return card;
  }

  private void refreshPerfResult() {
    String result = ProbeReceiver.perfText(this);
    if (perfResultView != null && result != null) perfResultView.setText(result);
    if (perfStatusView != null) {
      perfStatusView.setText("記憶體狀態：" + perfStatusSummary(result));
    }
  }

  /** One-line heap/PSS summary parsed from the latest perf report. */
  private static String perfStatusSummary(String report) {
    if (report == null) return "尚無報告（開啟 LINE 使用一段時間後按重新整理）";
    for (String line : report.split("\n")) {
      if (line.startsWith("記憶體: ")) {
        String summary = line.substring("記憶體: ".length());
        java.util.regex.Matcher m = java.util.regex.Pattern
            .compile("heap (\\d+)/(\\d+)MB").matcher(summary);
        if (m.find()) {
          long used = Long.parseLong(m.group(1));
          long max = Math.max(1, Long.parseLong(m.group(2)));
          summary += "（heap " + (used * 100 / max) + "%，守護門檻 85%/92%）";
        }
        return summary;
      }
    }
    return "尚無報告（開啟 LINE 使用一段時間後按重新整理）";
  }


  /** 1.0.3 whole-device performance report (settings app, local only). */
  private View buildDeviceReportCard() {
    LinearLayout card = card();
    card.addView(text("手機效能報告", 13, theme.section, false));
    TextView note = text(
        "收集裝置、電池、記憶體、儲存、螢幕與熱狀態，產生一份可複製給 Lunette "
            + "分析整支手機效能與電力的報告。只含裝置數字，不含聊天內容或帳號；"
            + "App 前景時間需你授權「使用情形存取權」，且只在你複製/分享時才會送出。",
        UiKit.TEXT_BODY, colorMuted, false);
    note.setLineSpacing(0, 1.35f);
    note.setPadding(0, dp(3), 0, dp(6));
    card.addView(note);
    Switch usageSwitch = new Switch(this);
    card.addView(switchRow(usageSwitch, "包含 App 前景使用時間",
        "授權後列出最近 24 小時與 7 天 Top App；關閉則報告不含 App 名稱",
        deviceIncludeUsage,
        checked -> {
          deviceIncludeUsage = checked;
          refreshDeviceReport();
        }));
    deviceResultView = text("產生中…", 12, colorText, false);
    deviceResultView.setTypeface(Typeface.MONOSPACE);
    deviceResultView.setTextIsSelectable(true);
    deviceResultView.setPadding(dp(14), dp(14), dp(14), dp(14));
    deviceResultView.setBackground(UiKit.rounded(theme.surfaceContainerLow, dp(16),
        theme.cardStroke, Math.max(1, dp(1))));
    card.addView(deviceResultView, spacedParams(dp(12)));

    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    Button refresh = new Button(this);
    refresh.setText("重新整理");
    styleTonalButton(refresh);
    refresh.setOnClickListener(view -> refreshDeviceReport());
    LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(0, dp(52), 1f);
    refreshParams.setMargins(0, 0, dp(4), 0);
    row.addView(refresh, refreshParams);
    Button copy = new Button(this);
    copy.setText("複製手機報告");
    stylePrimaryButton(copy);
    copy.setOnClickListener(view -> {
      String result = DeviceReport.build(this, deviceIncludeUsage);
      android.content.ClipboardManager clipboard =
          (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
      clipboard.setPrimaryClip(android.content.ClipData.newPlainText("sakura-device", result));
      Toast.makeText(this, "手機效能報告已複製", Toast.LENGTH_SHORT).show();
    });
    LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(0, dp(52), 1f);
    copyParams.setMargins(dp(4), 0, 0, 0);
    row.addView(copy, copyParams);
    card.addView(row, spacedParams(dp(12)));

    LinearLayout row2 = new LinearLayout(this);
    row2.setOrientation(LinearLayout.HORIZONTAL);
    Button share = new Button(this);
    share.setText("分享報告");
    styleTonalButton(share);
    share.setOnClickListener(view -> {
      Intent send = new Intent(Intent.ACTION_SEND);
      send.setType("text/plain");
      send.putExtra(Intent.EXTRA_SUBJECT, "Sakura 手機效能報告");
      send.putExtra(Intent.EXTRA_TEXT, DeviceReport.build(this, deviceIncludeUsage));
      startActivity(Intent.createChooser(send, "分享手機效能報告"));
    });
    LinearLayout.LayoutParams shareParams = new LinearLayout.LayoutParams(0, dp(52), 1f);
    shareParams.setMargins(0, 0, dp(4), 0);
    row2.addView(share, shareParams);
    Button usage = new Button(this);
    usage.setText(DeviceReport.hasUsageAccess(this) ? "App 用量已授權" : "授權 App 用量");
    styleTonalButton(usage);
    usage.setOnClickListener(view -> {
      if (DeviceReport.hasUsageAccess(this)) {
        Toast.makeText(this, "已授權，報告會包含 App 前景時間", Toast.LENGTH_SHORT).show();
        refreshDeviceReport();
      } else {
        Toast.makeText(this, "在系統設定找到 Sakura 並允許使用情形存取權",
            Toast.LENGTH_LONG).show();
        try {
          startActivity(DeviceReport.usageAccessIntent());
        } catch (Throwable ignored) {
          Toast.makeText(this, "無法開啟系統設定", Toast.LENGTH_SHORT).show();
        }
      }
    });
    LinearLayout.LayoutParams usageParams = new LinearLayout.LayoutParams(0, dp(52), 1f);
    usageParams.setMargins(dp(4), 0, 0, 0);
    row2.addView(usage, usageParams);
    card.addView(row2, spacedParams(dp(10)));

    Button clear = new Button(this);
    clear.setText("清除電池取樣");
    styleTonalButton(clear);
    clear.setTextColor(theme.error);
    clear.setOnClickListener(view -> {
      DeviceReport.clearSamples(this);
      refreshDeviceReport();
      Toast.makeText(this, "電池取樣已清除", Toast.LENGTH_SHORT).show();
    });
    card.addView(clear, spacedParams(dp(10)));
    refreshDeviceReport();
    return card;
  }

  private void refreshDeviceReport() {
    if (deviceResultView == null) return;
    try {
      deviceResultView.setText(DeviceReport.build(this, deviceIncludeUsage));
    } catch (Throwable error) {
      deviceResultView.setText("報告產生失敗：" + error.getClass().getSimpleName());
    }
  }


  // ---- 1.6.9 hook health lights ----------------------------------------------

  private java.util.List<HookHealth.Row> currentHealthRows() {
    HookHealth.Inputs in = new HookHealth.Inputs();
    in.hookStatus = ProbeReceiver.hookStatusText(this);
    in.perfReport = ProbeReceiver.perfText(this);
    in.categoriesOn = categoriesEnabled;
    in.nativeMergeOn = nativeMergeEnabled;
    in.swipeBackOn = swipeBack;
    in.effectOff = EffectSettings.EFFECT_OFF.equals(effect);
    in.weatherLinkOn = weatherLinkEnabled;
    in.perfDiagOn = perfDiagEnabled;
    in.perfGuardOn = perfGuardEnabled;
    return HookHealth.evaluate(in);
  }

  private int healthColor(HookHealth.Level level) {
    switch (level) {
      case OK: return darkMode ? Color.rgb(88, 214, 141) : Color.rgb(34, 150, 84);
      case DEGRADED: return darkMode ? Color.rgb(255, 204, 0) : Color.rgb(190, 138, 0);
      case FAILED: return theme.error;
      default: return colorMuted;
    }
  }

  /** Knot-style list: one feature per row, status light + word at the right. */
  private View buildHealthCard() {
    LinearLayout card = card();
    ((LinearLayout.LayoutParams) card.getLayoutParams()).topMargin = 0;
    card.addView(text("Hook 健康燈", 13, theme.section, false));
    healthSummaryView = text("", UiKit.TEXT_LABEL, colorMuted, false);
    healthSummaryView.setPadding(0, dp(3), 0, dp(6));
    healthSummaryView.setLineSpacing(0, 1.35f);
    card.addView(healthSummaryView);
    healthRows = new LinearLayout(this);
    healthRows.setOrientation(LinearLayout.VERTICAL);
    card.addView(healthRows);
    refreshHealth();
    return card;
  }

  private void refreshHealth() {
    if (healthRows == null) return;
    java.util.List<HookHealth.Row> rows = currentHealthRows();
    if (healthSummaryView != null) {
      healthSummaryView.setText(HookHealth.summaryText(rows)
          + "・綠正常／黃降級（fallback 中）／紅失敗／灰尚未檢查或已關閉");
    }
    healthRows.removeAllViews();
    for (int i = 0; i < rows.size(); i++) {
      HookHealth.Row row = rows.get(i);
      if (i > 0) healthRows.addView(divider(22));
      LinearLayout line = new LinearLayout(this);
      line.setOrientation(LinearLayout.HORIZONTAL);
      line.setGravity(Gravity.CENTER_VERTICAL);
      line.setMinimumHeight(dp(56));
      line.setPadding(0, dp(9), 0, dp(9));
      line.setContentDescription(row.title + "：" + row.levelLabel() + "，" + row.detail);
      View dot = new View(this);
      GradientDrawable dotBg = new GradientDrawable();
      dotBg.setShape(GradientDrawable.OVAL);
      dotBg.setColor(healthColor(row.level));
      dot.setBackground(dotBg);
      LinearLayout.LayoutParams dotParams =
          new LinearLayout.LayoutParams(dp(10), dp(10));
      dotParams.setMargins(0, 0, dp(12), 0);
      line.addView(dot, dotParams);
      LinearLayout texts = new LinearLayout(this);
      texts.setOrientation(LinearLayout.VERTICAL);
      texts.setPadding(0, 0, dp(8), 0);
      texts.addView(text(row.title, UiKit.TEXT_BODY, colorText, false));
      TextView detail = text(row.detail, UiKit.TEXT_LABEL, colorMuted, false);
      detail.setPadding(0, dp(2), 0, 0);
      detail.setLineSpacing(0, 1.3f);
      texts.addView(detail);
      line.addView(texts, new LinearLayout.LayoutParams(0,
          LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
      TextView status = text(row.levelLabel(), UiKit.TEXT_LABEL,
          healthColor(row.level), true);
      line.addView(status);
      healthRows.addView(line);
    }
  }

  private View buildDiagnosticsDetailPage() {
    LinearLayout root = new LinearLayout(this);
    root.addView(detailHeader("探測與診斷", "Hook 健康燈、手機效能報告、LINE 效能診斷與崩潰報告。"));
    root.addView(buildHealthCard());
    root.addView(buildPerfCard());
    root.addView(buildDeviceReportCard());

    LinearLayout card = card();
    ((LinearLayout.LayoutParams) card.getLayoutParams()).topMargin = 0;
    TextView note = text(
        "顯示原生分類 Hook 安裝狀態、LINE 崩潰報告（若有）與探測結果。"
            + "只收集類別／方法／鍵名／表名與堆疊框架，不含聊天名稱或 ID。"
            + "若 LINE 閃退，重新開啟 LINE 後回來這裡按「複製結果」貼給 Lunette。",
        UiKit.TEXT_BODY, colorMuted, false);
    note.setLineSpacing(0, 1.35f);
    card.addView(note);

    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    Button run = new Button(this);
    run.setText("執行探測");
    styleTonalButton(run);
    run.setOnClickListener(view -> {
      Intent intent = new Intent(NativeProbe.ACTION_REQUEST_PROBE);
      intent.setPackage(EffectSettings.LINE_PACKAGE);
      sendBroadcast(intent);
      Toast.makeText(this, "已要求探測，請確認 LINE 已開啟並停在聊天分頁，約 10–30 秒後回來看結果",
          Toast.LENGTH_LONG).show();
    });
    LinearLayout.LayoutParams runParams = new LinearLayout.LayoutParams(0, dp(52), 1f);
    runParams.setMargins(0, 0, dp(4), 0);
    row.addView(run, runParams);
    Button copy = new Button(this);
    copy.setText("複製診斷結果");
    stylePrimaryButton(copy);
    copy.setOnClickListener(view -> {
      String result = ProbeReceiver.diagnosticsText(this);
      if (result == null) {
        Toast.makeText(this, "尚無探測結果", Toast.LENGTH_SHORT).show();
        return;
      }
      android.content.ClipboardManager clipboard =
          (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
      clipboard.setPrimaryClip(android.content.ClipData.newPlainText("sakura-probe",
          HookHealth.reportText(currentHealthRows(), appVersionName()) + "\n" + result));
      Toast.makeText(this, "探測結果已複製", Toast.LENGTH_SHORT).show();
    });
    LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(0, dp(52), 1f);
    copyParams.setMargins(dp(4), 0, 0, 0);
    row.addView(copy, copyParams);
    card.addView(row, spacedParams(dp(14)));
    Button clearDiag = new Button(this);
    clearDiag.setText("清除診斷資料");
    styleTonalButton(clearDiag);
    clearDiag.setTextColor(theme.error);
    clearDiag.setOnClickListener(view -> confirmClearDiagnostics());
    card.addView(clearDiag, spacedParams(dp(10)));

    probeResultView = text("尚無探測結果。", 12, colorText, false);
    probeResultView.setTypeface(Typeface.MONOSPACE);
    probeResultView.setTextIsSelectable(true);
    probeResultView.setPadding(dp(14), dp(14), dp(14), dp(14));
    probeResultView.setBackground(UiKit.rounded(theme.surfaceContainerLow, dp(16),
        theme.cardStroke, Math.max(1, dp(1))));
    card.addView(probeResultView, spacedParams(dp(12)));
    // Collapsible: diagnostics hidden until expanded, copy stays one tap away.
    row.setVisibility(View.GONE);
    clearDiag.setVisibility(View.GONE);
    probeResultView.setVisibility(View.GONE);
    Button toggle = new Button(this);
    toggle.setText("展開診斷");
    styleTonalButton(toggle);
    toggle.setOnClickListener(view -> {
      boolean expand = probeResultView.getVisibility() != View.VISIBLE;
      probeResultView.setVisibility(expand ? View.VISIBLE : View.GONE);
      row.setVisibility(expand ? View.VISIBLE : View.GONE);
      clearDiag.setVisibility(expand ? View.VISIBLE : View.GONE);
      toggle.setText(expand ? "收合診斷" : "展開診斷");
    });
    card.addView(toggle, spacedParams(dp(12)));
    root.addView(card);
    return pageScroll(root);
  }


  /**
   * Clears every stored diagnostics copy in this app: probe chunks, hook
   * status and the crash report relayed from LINE (all in sakura_probe_result;
   * the other two names are the LINE-side stores, cleared here too so no stale
   * local copy can resurface). Settings and categories are untouched.
   */
  private void confirmClearDiagnostics() {
    if (ProbeReceiver.diagnosticsText(this) == null) {
      Toast.makeText(this, "目前沒有診斷資料", Toast.LENGTH_SHORT).show();
      return;
    }
    new AlertDialog.Builder(this)
        .setTitle("清除診斷資料？")
        .setMessage("會刪掉已儲存的 Hook 狀態、崩潰報告與探測結果，無法復原。"
            + "設定與分類不受影響；之後 LINE 仍會回報新的診斷。")
        .setNegativeButton("取消", null)
        .setPositiveButton("清除", (dialog, which) -> {
          for (String prefsName : new String[] {
              "sakura_probe_result", "sakura_probe", "sakura_crash_report"}) {
            getSharedPreferences(prefsName, MODE_PRIVATE).edit().clear().apply();
          }
          refreshProbeResult();
          Toast.makeText(this, "診斷資料已清除", Toast.LENGTH_SHORT).show();
        })
        .show();
  }

  private void refreshProbeResult() {
    refreshHealth();
    refreshPerfResult();
    refreshDeviceReport();
    if (probeResultView == null) return;
    String result = ProbeReceiver.diagnosticsText(this);
    probeResultView.setText(result != null ? result : "尚無探測結果。");
    refreshSummaries();
  }

  // ---- detail: 使用說明 --------------------------------------------------------------

  private View buildHelpDetailPage() {
    LinearLayout root = new LinearLayout(this);
    root.addView(detailHeader("使用說明", "NPatch 安裝與更新方式。"));

    LinearLayout card = card();
    ((LinearLayout.LayoutParams) card.getLayoutParams()).topMargin = 0;
    TextView note = text(
        "設定會自動儲存，回到 LINE 聊天室就會套用；LINE 正在執行時也會即時更新。"
            + "雨絲是細長的雨，不是大顆 Q 版水滴。",
        UiKit.TEXT_BODY, colorText, false);
    note.setLineSpacing(0, 1.35f);
    card.addView(note);
    card.addView(helpBlock("Local 模式",
        "安裝本模組後，在 NPatch 管理器啟用並把 LINE 加入作用域，強制停止後重開 LINE。"));
    card.addView(helpBlock("Integrated／Knot 打包模式",
        "先備份聊天記錄，重新打包 LINE 時同時嵌入 Knot 與 Sakura，"
            + "並保持 MicroG 支援開啟。更新模組後也要重新打包，設定才會生效。"));
    card.addView(helpBlock("小提示",
        "底部右邊的圓形按鈕可以直接開啟 LINE 看效果；"
            + "效果、分類與動畫的調整都會即時同步，不用重開 App。"));
    root.addView(card);
    return pageScroll(root);
  }

  private View helpBlock(String title, String body) {
    LinearLayout block = new LinearLayout(this);
    block.setOrientation(LinearLayout.VERTICAL);
    block.setPadding(0, dp(20), 0, 0);
    block.addView(text(title, UiKit.TEXT_BODY, colorTitle, true));
    TextView bodyView = text(body, UiKit.TEXT_LABEL, colorMuted, false);
    bodyView.setPadding(0, dp(3), 0, 0);
    bodyView.setLineSpacing(0, 1.35f);
    block.addView(bodyView);
    return block;
  }

  // ---- lifecycle sync ----------------------------------------------------------------

  @Override
  protected void onResume() {
    super.onResume();
    ChatListReceiver.onChatListStored = () -> runOnUiThread(this::refreshChatChecklist);
    // LINE-side edits (0.4.1) sync back here; refresh without pushing anything to LINE.
    CategoriesReceiver.onConfigStored = () -> runOnUiThread(this::reloadConfigFromPrefs);
    ProbeReceiver.onProbeStored = () -> runOnUiThread(() -> {
      refreshProbeResult();
      if (currentTab == TAB_PERF && currentDetail < 0) refreshDashboard();
    });
    refreshProbeResult();
    if (currentTab == TAB_PERF && currentDetail < 0) {
      refreshDashboard();
      dashHandler.removeCallbacks(dashAutoRefresh);
      dashHandler.postDelayed(dashAutoRefresh, 2000);
    }
    reloadConfigFromPrefs();
    if (weatherLinkEnabled) refreshWeather(false);
    refreshWeatherUi();
  }

  @Override
  protected void onPause() {
    dashHandler.removeCallbacks(dashAutoRefresh);
    ChatListReceiver.onChatListStored = null;
    CategoriesReceiver.onConfigStored = null;
    ProbeReceiver.onProbeStored = null;
    super.onPause();
  }

  /** Picks up category edits made inside LINE; never broadcasts back (would loop). */
  private void reloadConfigFromPrefs() {
    Categories.Config loaded = Categories.loadConfig(this);
    if (loaded.updatedAt >= config.updatedAt) {
      config = loaded;
      if (selectedCategoryId == null || config.byId(selectedCategoryId) == null) {
        selectedCategoryId = config.categories.isEmpty() ? null : config.categories.get(0).id;
      }
      refreshCategoryChips();
    }
    refreshChatChecklist();
    refreshSummaries();
  }

  private int dp(int value) {
    return UiKit.dp(this, value);
  }
}
