package tw.yuzhen.sakuraalways;

import android.app.Activity;
import android.app.AlertDialog;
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
 * Sakura Always settings.
 *
 * <p>Sakura moonlight: deep plum night, petal pink, moon gold spent
 * sparingly (selected-tab dot, version marks, preview crescent). The hero of
 * the app is the live falling preview; everything under it stays quiet —
 * grouped settings in opaque cards, navigation and status as plain list
 * rows, glass reserved for the control layer (floating capsule tab bar
 * 首頁／效果／分類／翻譯／更多, glass circle to open LINE, detail-page back
 * button). Detail pages （動畫／外觀／診斷／說明） live under 更多 and return
 * to their tab on back (predictive back included). Every setting keeps its
 * previous storage, broadcast and handler wiring.
 */
public final class MainActivity extends Activity {

  // ---- effect picker ids (0.9.0) ---------------------------------------------
  // Picker contract: id = index into EffectSettings.EFFECT_VALUES
  // (0櫻花 1雪花 2楓葉 3雨絲 4關閉 5愛心 6星星 7泡泡 8螢火蟲 9銀杏 10紙片);
  // the stored/broadcast value is that string, via EffectSettings.effectForId.
  static final String[] EFFECT_LABELS = {
      "櫻花", "雪花", "楓葉", "雨絲", "關閉",
      "愛心", "星星", "泡泡", "螢火蟲", "銀杏", "紙片"
  };
  static final String[] EFFECT_VALUES = EffectSettings.EFFECT_VALUES;
  /** Per-effect icon tint for picker tiles (sakura theme; readable in dark). */
  private static final int[] EFFECT_TINTS = {
      Color.rgb(232, 98, 143), Color.rgb(110, 168, 216), Color.rgb(216, 110, 52),
      Color.rgb(96, 150, 190), Color.rgb(140, 140, 150),
      Color.rgb(230, 72, 110), Color.rgb(232, 172, 44), Color.rgb(84, 178, 205),
      Color.rgb(168, 190, 60), Color.rgb(222, 178, 52), Color.rgb(150, 104, 220)
  };

  static int effectIdFor(String value) {
    return EffectSettings.idForEffect(value);
  }

  // ---- tabs & detail pages ----------------------------------------------------
  private static final int TAB_HOME = 0;
  private static final int TAB_EFFECT = 1;
  private static final int TAB_CATEGORY = 2;
  private static final int TAB_TRANSLATE = 3;
  private static final int TAB_MORE = 4;
  private static final String[] TAB_LABELS = {"首頁", "效果", "分類", "翻譯", "更多"};
  private static final int[] TAB_ICONS = {
      UiKit.ICON_HOME, UiKit.ICON_EFFECT, UiKit.ICON_FOLDER,
      UiKit.ICON_TRANSLATE, UiKit.ICON_MORE
  };
  private static final int DETAIL_ANIMATION = 0;
  private static final int DETAIL_APPEARANCE = 1;
  private static final int DETAIL_DIAGNOSTICS = 2;
  private static final int DETAIL_HELP = 3;

  // ---- palette (resolved per light/dark + Material You in onCreate) ----------
  private boolean darkMode;
  private boolean materialYou;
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
    theme = ThemeColors.resolve(this, materialYou);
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
  private boolean translateEnabled;
  private String translateIncomingTarget;
  private String translateOutgoingTarget;
  private String translateEngine;
  private String llmEndpoint;
  private String llmModel;
  private String llmApiKey;
  private Switch translateSwitch;
  private UiKit.Segmented incomingSegmented;
  private UiKit.Segmented outgoingSegmented;
  private UiKit.Segmented engineSegmented;
  private View llmFields;
  private TextView translateExampleIncoming;
  private TextView translateExampleOutgoing;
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
  private SeekBar animSpeedSeek;
  private SeekBar stickerSpeedSeek;
  private TextView animSpeedValue;
  private TextView stickerSpeedValue;
  private Switch folderSwitchSwitch;
  private Switch bottomNavSwitch;
  private Switch swipeBackSwitch;
  private UiKit.Segmented transitionSegmented;
  private UiKit.Segmented messageSegmented;
  private FrameLayout animPreviewFrame;
  private TextView animPreviewCard;
  private TextView animPreviewBubble;
  private boolean refreshingAnimUi;
  private Categories.Config config;
  private String selectedCategoryId;
  private View onboardingCard;
  private EditText llmEndpointInput;
  private EditText llmModelInput;
  private final List<View> presetTiles = new ArrayList<>();
  private LinearLayout categoryChipRow;
  private LinearLayout chatChecklist;
  private EditText chatSearch;
  private TextView syncStatus;
  private TextView probeResultView;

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
  private TextView homeTranslateValue;
  private TextView homeAnimValue;
  private TextView moreAnimSummary;
  private TextView moreAppearanceSummary;
  private TextView moreDiagSummary;

  // ---- navigation state --------------------------------------------------------
  private FrameLayout contentHost;
  private LinearLayout bottomBar;
  private UiKit.GlassTabBar tabBar;
  private final View[] tabPages = new View[TAB_LABELS.length];
  private final View[] detailPages = new View[4];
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
    translateEnabled = saved.translateEnabled;
    translateIncomingTarget = saved.translateIncomingTarget;
    translateOutgoingTarget = saved.translateOutgoingTarget;
    translateEngine = saved.translateEngine;
    llmEndpoint = saved.llmEndpoint;
    llmModel = saved.llmModel;
    llmApiKey = getSharedPreferences(EffectSettings.SECRETS_PREFS_NAME, MODE_PRIVATE)
        .getString(EffectSettings.KEY_LLM_API_KEY, "");
    showUnreadFolder = saved.showUnreadFolder;
    materialYou = saved.materialYou;
    animSpeedPercent = saved.animSpeedPercent;
    transitionStyle = saved.transitionStyle;
    messageAnim = saved.messageAnim;
    stickerSpeedPercent = saved.stickerSpeedPercent;
    folderSwitchAnim = saved.folderSwitchAnim;
    bottomNavBounce = saved.bottomNavBounce;
    swipeBack = saved.swipeBack;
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
    tabPages[TAB_TRANSLATE] = buildTranslatePage();
    tabPages[TAB_MORE] = buildMorePage();
    detailPages[DETAIL_ANIMATION] = buildAnimationDetailPage();
    detailPages[DETAIL_APPEARANCE] = buildAppearanceDetailPage();
    detailPages[DETAIL_DIAGNOSTICS] = buildDiagnosticsDetailPage();
    detailPages[DETAIL_HELP] = buildHelpDetailPage();

    setContentView(buildRoot());

    // Predictive back (targetSdk 35): legacy onBackPressed may not fire.
    if (android.os.Build.VERSION.SDK_INT >= 33) {
      getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
          android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
          () -> {
            if (currentDetail >= 0) showTab(detailReturnTab, true);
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
        case 3: startTab = TAB_TRANSLATE; break;
        case 4: startTab = TAB_MORE; startDetail = DETAIL_DIAGNOSTICS; break;
        case 5: startTab = TAB_MORE; startDetail = DETAIL_HELP; break;
        case 6: startTab = TAB_MORE; startDetail = DETAIL_APPEARANCE; break;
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

  @Override
  public void onBackPressed() {
    if (currentDetail >= 0) {
      showTab(detailReturnTab, true);
    } else {
      super.onBackPressed();
    }
  }

  // ---- root scaffold: backdrop, scrolling content, floating glass controls ---

  private View buildRoot() {
    FrameLayout root = new FrameLayout(this);
    root.setBackground(backdropGradient());
    // Decorative colour blobs behind the glass layer; blurred on API 31+.
    for (int i = 0; i < 2; i++) {
      View blob = new View(this);
      GradientDrawable blobBg = new GradientDrawable();
      blobBg.setShape(GradientDrawable.OVAL);
      // One faint moon-gold glow, one petal wash; nothing louder behind glass.
      blobBg.setColor(ThemeColors.withAlpha(
          i == 0 ? theme.moonGold : colorAccent, darkMode ? 42 : 52));
      blob.setBackground(blobBg);
      FrameLayout.LayoutParams blobParams = new FrameLayout.LayoutParams(dp(300), dp(300));
      blobParams.gravity = i == 0 ? Gravity.TOP | Gravity.END : Gravity.BOTTOM | Gravity.START;
      blobParams.setMargins(dp(-100), dp(-80), dp(-100), dp(-40));
      blob.setLayoutParams(blobParams);
      if (android.os.Build.VERSION.SDK_INT >= 31) {
        blob.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(
            80f, 80f, android.graphics.Shader.TileMode.CLAMP));
      }
      root.addView(blob);
    }

    contentHost = new FrameLayout(this);
    root.addView(contentHost, new FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

    bottomBar = buildBottomBar();
    FrameLayout.LayoutParams barParams = new FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
    barParams.gravity = Gravity.BOTTOM;
    barParams.setMargins(dp(16), 0, dp(16), dp(16));
    root.addView(bottomBar, barParams);

    // Edge-to-edge (targetSdk 35): keep content clear of the status bar and
    // lift the floating bar above the gesture/nav inset; page scroll views
    // carry enough bottom padding to slide under the glass.
    root.setOnApplyWindowInsetsListener((view, insets) -> {
      contentHost.setPadding(0, insets.getSystemWindowInsetTop(), 0, 0);
      FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) bottomBar.getLayoutParams();
      params.bottomMargin = dp(16) + insets.getSystemWindowInsetBottom();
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

    tabBar = new UiKit.GlassTabBar(this, theme, TAB_LABELS, TAB_ICONS);
    tabBar.setListener(index -> showTab(index, true));
    bar.addView(tabBar, new LinearLayout.LayoutParams(0, dp(64), 1f));

    View spacer = new View(this);
    bar.addView(spacer, new LinearLayout.LayoutParams(dp(12), dp(64)));

    // Glass circle: chat glyph + LINE caption, accent-tinted glass.
    LinearLayout lineButton = new LinearLayout(this);
    lineButton.setOrientation(LinearLayout.VERTICAL);
    lineButton.setGravity(Gravity.CENTER);
    lineButton.setBackground(new UiKit.GlassDrawable(colorAccent, theme, dp(32), this));
    lineButton.setElevation(dp(14));
    UiKit.capsuleOutline(lineButton, dp(32));
    lineButton.setClickable(true);
    lineButton.setContentDescription("開啟 LINE 看效果");
    UiKit.IconView chatIcon = new UiKit.IconView(this, UiKit.ICON_CHAT, colorOnAccent);
    lineButton.addView(chatIcon, new LinearLayout.LayoutParams(dp(24), dp(24)));
    TextView lineLabel = text("LINE", 9, colorOnAccent, true);
    lineLabel.setGravity(Gravity.CENTER);
    lineLabel.setIncludeFontPadding(false);
    lineButton.addView(lineLabel);
    lineButton.setOnClickListener(view -> openLine());
    UiKit.pressable(lineButton, 0.92f);
    bar.addView(lineButton, new LinearLayout.LayoutParams(dp(64), dp(64)));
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
  }

  private void showDetail(int detail, int returnTab, boolean animate) {
    currentDetail = detail;
    detailReturnTab = returnTab;
    swapContent(detailPages[detail], animate, 1);
    refreshSummaries();
  }

  /** Page swap with a soft spring settle (fade + slight rise/slide). */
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
    page.setScaleX(0.985f);
    page.setScaleY(0.985f);
    page.animate().alpha(1f).translationX(0f).translationY(0f)
        .scaleX(1f).scaleY(1f)
        .setDuration(360)
        .setInterpolator(new android.view.animation.OvershootInterpolator(0.85f))
        .start();
  }

  // ---- shared building blocks --------------------------------------------------

  /** Scrollable page; bottom padding lets content slide under the glass bar. */
  private View pageScroll(LinearLayout content) {
    content.setOrientation(LinearLayout.VERTICAL);
    content.setPadding(dp(18), dp(24), dp(18), dp(124));
    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    scroll.setClipToPadding(false);
    scroll.setVerticalScrollBarEnabled(false);
    scroll.addView(content, new ScrollView.LayoutParams(
        ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
    return scroll;
  }

  /** Large-title page header. The title alone carries the page: no eyebrow. */
  private View pageHeader(String title, String subtitle) {
    LinearLayout header = new LinearLayout(this);
    header.setOrientation(LinearLayout.VERTICAL);
    header.setPadding(dp(4), dp(8), dp(4), dp(22));
    header.addView(text(title, UiKit.TEXT_DISPLAY, colorTitle, true));
    if (subtitle != null) {
      TextView sub = text(subtitle, UiKit.TEXT_BODY, colorMuted, false);
      sub.setPadding(0, dp(6), 0, 0);
      sub.setLineSpacing(0, 1.35f);
      header.addView(sub);
    }
    return header;
  }

  /** Detail header: glass circle back button + title. Back returns to its tab. */
  private View detailHeader(String title, String subtitle) {
    LinearLayout header = new LinearLayout(this);
    header.setOrientation(LinearLayout.VERTICAL);
    header.setPadding(dp(0), dp(0), dp(0), dp(22));
    LinearLayout bar = new LinearLayout(this);
    bar.setOrientation(LinearLayout.HORIZONTAL);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    FrameLayout back = new FrameLayout(this);
    back.setBackground(new UiKit.GlassDrawable(theme, dp(24), this));
    back.setElevation(dp(8));
    UiKit.capsuleOutline(back, dp(24));
    back.setClickable(true);
    back.setContentDescription("返回");
    UiKit.IconView chevron = new UiKit.IconView(this, UiKit.ICON_CHEVRON_LEFT, colorTitle);
    FrameLayout.LayoutParams chevronParams = new FrameLayout.LayoutParams(dp(22), dp(22));
    chevronParams.gravity = Gravity.CENTER;
    back.addView(chevron, chevronParams);
    back.setOnClickListener(view -> showTab(detailReturnTab, true));
    UiKit.pressable(back, 0.9f);
    bar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
    TextView backLabel = text("返回", UiKit.TEXT_BODY, colorTitle, true);
    backLabel.setPadding(dp(10), 0, 0, 0);
    bar.addView(backLabel);
    header.addView(bar);
    TextView titleView = text(title, UiKit.TEXT_DISPLAY, colorTitle, true);
    titleView.setPadding(dp(4), dp(16), 0, 0);
    header.addView(titleView);
    if (subtitle != null) {
      TextView sub = text(subtitle, UiKit.TEXT_BODY, colorMuted, false);
      sub.setPadding(dp(4), dp(6), 0, 0);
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
    card.setPadding(dp(20), dp(18), dp(20), dp(18));
    card.setBackground(UiKit.rounded(colorSurface, dp(UiKit.RADIUS_CARD),
        theme.cardStroke, Math.max(1, dp(1))));
    card.setElevation(dp(1));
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
    group.setPadding(dp(4), 0, dp(4), 0);
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    params.topMargin = dp(30);
    group.setLayoutParams(params);
    return group;
  }

  /** Opaque sub-card tier inside a page (fields, grouped rows). */
  private LinearLayout subCard(String title, String subtitle) {
    LinearLayout card = new LinearLayout(this);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setPadding(dp(16), dp(16), dp(16), dp(16));
    card.setBackground(UiKit.rounded(theme.surfaceContainerLow, dp(UiKit.RADIUS_SUBCARD),
        theme.cardStroke, Math.max(1, dp(1))));
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    params.topMargin = dp(12);
    card.setLayoutParams(params);
    if (title != null) card.addView(text(title, UiKit.TEXT_HEADLINE, colorTitle, true));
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
    TextView view = text(label, UiKit.TEXT_LABEL, colorText, true);
    view.setPadding(0, dp(20), 0, dp(8));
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
    GradientDrawable bg = new GradientDrawable();
    bg.setShape(GradientDrawable.OVAL);
    int familyTint = ThemeColors.mix(tint, colorAccent, 0.38f);
    bg.setColor(ThemeColors.withAlpha(
        ThemeColors.mix(colorPrimaryContainer, familyTint, darkMode ? 0.34f : 0.26f), 235));
    medallion.setBackground(bg);
    UiKit.IconView icon = new UiKit.IconView(this, iconKind,
        ThemeColors.mix(familyTint, colorTitle, darkMode ? 0.12f : 0.22f));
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
    row.setMinimumHeight(dp(72));
    row.setPadding(dp(8), dp(12), dp(4), dp(12));
    row.setBackground(new RippleDrawable(
        ColorStateList.valueOf(colorPrimaryContainer), null,
        UiKit.rounded(Color.WHITE, dp(UiKit.RADIUS_TILE), 0, 0)));
    row.setClickable(true);
    row.addView(iconMedallion(iconKind, tint, 48, 25));
    LinearLayout texts = new LinearLayout(this);
    texts.setOrientation(LinearLayout.VERTICAL);
    texts.setPadding(dp(16), 0, dp(8), 0);
    texts.addView(text(title, UiKit.TEXT_BODY, colorText, true));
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
    row.setMinimumHeight(dp(56));
    row.setPadding(0, dp(6), 0, dp(6));
    LinearLayout texts = new LinearLayout(this);
    texts.setOrientation(LinearLayout.VERTICAL);
    texts.addView(text(label, UiKit.TEXT_BODY, colorText, true));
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
    sw.setThumbTintList(new ColorStateList(
        new int[][] {{android.R.attr.state_checked}, {}},
        new int[] {colorOnAccent, darkMode ? Color.rgb(160, 140, 152) : Color.WHITE}));
    sw.setTrackTintList(new ColorStateList(
        new int[][] {{android.R.attr.state_checked}, {}},
        new int[] {colorAccent, colorSurfaceVariant}));
    sw.setOnCheckedChangeListener((button, isChecked) -> listener.onChecked(isChecked));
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
        UiKit.rounded(colorAccent, dp(18), 0, 0),
        null));
    button.setMinimumHeight(dp(54));
    UiKit.pressable(button, 0.96f);
  }

  private void styleTonalButton(Button button) {
    button.setAllCaps(false);
    button.setTextSize(UiKit.TEXT_BODY);
    button.setTextColor(colorOnPrimaryContainer);
    button.setBackground(new RippleDrawable(
        ColorStateList.valueOf(colorPrimaryContainer),
        UiKit.rounded(theme.secondaryContainer, dp(18),
            theme.cardStroke, Math.max(1, dp(1))),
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
    LinearLayout header = new LinearLayout(this);
    header.setOrientation(LinearLayout.HORIZONTAL);
    header.setGravity(Gravity.CENTER_VERTICAL);
    header.setPadding(0, dp(16), 0, 0);
    header.addView(text(label, UiKit.TEXT_BODY, colorText, true),
        new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    valueView.setText(initial + "%");
    valueView.setTextSize(UiKit.TEXT_LABEL);
    valueView.setTypeface(Typeface.DEFAULT_BOLD);
    valueView.setTextColor(colorTitle);
    valueView.setBackground(UiKit.rounded(theme.secondaryContainer, dp(999), 0, 0));
    valueView.setPadding(dp(12), dp(4), dp(12), dp(4));
    header.addView(valueView);
    root.addView(header);

    SeekBar seek = new SeekBar(this);
    seek.setMinimumHeight(dp(48));
    seek.setProgressTintList(ColorStateList.valueOf(colorAccent));
    seek.setThumbTintList(ColorStateList.valueOf(colorAccent));
    seek.setProgressBackgroundTintList(ColorStateList.valueOf(colorSurfaceVariant));
    seek.setMax(max - min);
    seek.setProgress(initial - min);
    seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
      @Override
      public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
        int value = min + progress;
        valueView.setText(value + "%");
        listener.onValue(value);
        if (fromUser) applySettings(false);
      }

      @Override public void onStartTrackingTouch(SeekBar seekBar) {}

      @Override public void onStopTrackingTouch(SeekBar seekBar) {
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
        new int[] {theme.nightPlumSoft, theme.nightPlum});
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

  private View buildHomePage() {
    LinearLayout root = new LinearLayout(this);
    root.addView(buildHomeHero());
    onboardingCard = buildOnboardingCard();
    root.addView(onboardingCard);

    // Status as quiet list rows under the hero, not another card.
    LinearLayout status = quietGroup();
    TextView statusTitle = text("目前狀態", UiKit.TEXT_HEADLINE, colorTitle, true);
    statusTitle.setPadding(dp(8), 0, 0, dp(4));
    status.addView(statusTitle);
    homeEffectValue = new TextView(this);
    homeCategoryValue = new TextView(this);
    homeTranslateValue = new TextView(this);
    homeAnimValue = new TextView(this);
    status.addView(statusRow(UiKit.ICON_EFFECT, EFFECT_TINTS[0], "飄落效果",
        homeEffectValue, view -> showTab(TAB_EFFECT, true)));
    status.addView(divider(68));
    status.addView(statusRow(UiKit.ICON_FOLDER, Color.rgb(84, 150, 110), "聊天室分類",
        homeCategoryValue, view -> showTab(TAB_CATEGORY, true)));
    status.addView(divider(68));
    status.addView(statusRow(UiKit.ICON_TRANSLATE, Color.rgb(70, 140, 200), "AI 翻譯",
        homeTranslateValue, view -> showTab(TAB_TRANSLATE, true)));
    status.addView(divider(68));
    status.addView(statusRow(UiKit.ICON_ANIMATION, Color.rgb(150, 104, 180), "動畫",
        homeAnimValue, view -> showDetail(DETAIL_ANIMATION, TAB_HOME, true)));
    root.addView(status);

    Button reset = new Button(this);
    reset.setText("恢復預設（櫻花・100%）");
    styleTonalButton(reset);
    reset.setOnClickListener(view -> resetSettings());
    root.addView(reset, spacedParams(dp(28)));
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
    titleRow.addView(text("Sakura Always", UiKit.TEXT_DISPLAY,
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
    TextView title = text("第一次使用，先看這四步", UiKit.TEXT_HEADLINE, colorTitle, true);
    title.setPadding(dp(10), 0, 0, 0);
    titleRow.addView(title);
    card.addView(titleRow);
    String[][] steps = {
        {"1", "用 NPatch 嵌入 LINE",
            "重新打包 LINE 時同時嵌入 Sakura Always（有用 Knot 就一起嵌入），"
                + "打包的 keystore 固定不要換，之後更新才能直接覆蓋安裝、保留資料。"},
        {"2", "開啟 LINE Labs 聊天室分類",
            "LINE「主頁 → 設定 → LINE Labs」開啟「聊天室分類」，"
                + "自訂分類才會併入原生分類列。"},
        {"3", "長按訊息翻譯",
            "長按對方訊息會出現翻譯，譯文直接併在泡泡下方；"
                + "聊天室右下角的翻譯按鈕可把你打的中文翻成外文。"},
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
      View.OnClickListener action) {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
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
    UiKit.IconView chevron = new UiKit.IconView(this, UiKit.ICON_CHEVRON_RIGHT, colorMuted);
    row.addView(chevron, new LinearLayout.LayoutParams(dp(18), dp(18)));
    row.setOnClickListener(action);
    UiKit.pressable(row, 0.985f);
    return row;
  }

  // ---- 效果 ----------------------------------------------------------------------

  private View buildEffectPage() {
    LinearLayout root = new LinearLayout(this);
    root.addView(pageHeader("飄落效果", "選一種效果，調整大小、速度與密度，回到 LINE 立刻生效。"));

    LinearLayout hero = card();
    hero.setPadding(dp(12), dp(12), dp(12), dp(12));
    hero.setBackground(UiKit.gradient(theme.nightPlumSoft, theme.nightPlum,
        dp(UiKit.RADIUS_HERO), Color.argb(64, 255, 255, 255), Math.max(1, dp(1))));
    // Top margin comes from card(); the header already spaced the page.
    ((LinearLayout.LayoutParams) hero.getLayoutParams()).topMargin = 0;
    hero.addView(buildPreview(232, true));
    root.addView(hero);

    LinearLayout pickerCard = card();
    pickerCard.addView(text("選擇效果", UiKit.TEXT_HEADLINE, colorTitle, true));
    TextView pickerSub = text("點選即套用，預覽會同步更新。雨絲是細長的雨，不是大顆水滴。",
        UiKit.TEXT_LABEL, colorMuted, false);
    pickerSub.setPadding(0, dp(3), 0, dp(10));
    pickerCard.addView(pickerSub);
    pickerCard.addView(buildEffectPicker());
    root.addView(pickerCard);
    root.addView(buildPresetCard());

    LinearLayout sliderCard = card();
    sliderCard.addView(text("大小・速度・密度", UiKit.TEXT_HEADLINE, colorTitle, true));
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
    pagesCard.addView(text("飄落頁面", UiKit.TEXT_HEADLINE, colorTitle, true));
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

  private View buildPresetCard() {
    LinearLayout card = card();
    card.addView(text("季節預設", UiKit.TEXT_HEADLINE, colorTitle, true));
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
      tile.animate().scaleX(1f).scaleY(1f).setDuration(320)
          .setInterpolator(new android.view.animation.OvershootInterpolator(2.6f)).start();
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
    for (TextView chip : effectHeroChips) {
      chip.setText(EffectSettings.EFFECT_OFF.equals(effect)
          ? "目前關閉"
          : "目前：" + EFFECT_LABELS[selectedId]);
    }
  }

  // ---- settings apply / reset / summaries ---------------------------------------

  private void applySettings(boolean broadcast) {
    EffectSettings settings =
        new EffectSettings(effect, sizePercent, speedPercent, densityPercent, categoriesEnabled,
            nativeMergeEnabled, null,
            animSpeedPercent, transitionStyle, messageAnim, stickerSpeedPercent,
            folderSwitchAnim, bottomNavBounce, swipeBack,
            pageEffectsMask, showUnreadFolder,
            translateEnabled, translateIncomingTarget, translateOutgoingTarget, translateEngine,
            llmEndpoint, llmModel, llmApiKey, materialYou)
            .withCategoriesJson(Categories.configJson(this));
    settings.saveCached(this);
    // API key: module-app private prefs only, never the shared settings cache.
    getSharedPreferences(EffectSettings.SECRETS_PREFS_NAME, MODE_PRIVATE)
        .edit().putString(EffectSettings.KEY_LLM_API_KEY, llmApiKey).apply();
    for (SakuraView view : previews) view.setSettings(settings);
    refreshSummaries();
    if (broadcast) {
      Intent intent = new Intent(EffectSettings.ACTION_SETTINGS_CHANGED);
      intent.setPackage(EffectSettings.LINE_PACKAGE);
      intent.putExtras(settings.toBundle());
      sendBroadcast(intent);
    }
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
    applyAnimationPreset(100, EffectSettings.TRANSITION_DEFAULT,
        EffectSettings.MESSAGE_DEFAULT, 100, false, false, false, false);
    refreshEffectTiles();
    applySettings(true);
    Toast.makeText(this, "已恢復預設", Toast.LENGTH_SHORT).show();
  }

  private String effectSummaryText() {
    if (EffectSettings.EFFECT_OFF.equals(effect)) return "目前關閉";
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

  private String translateSummaryText() {
    if (!translateEnabled) return "目前關閉";
    return (EffectSettings.ENGINE_LLM.equals(translateEngine) ? "LLM API" : "免費 Google")
        + "・對方→" + EffectSettings.targetLabel(translateIncomingTarget)
        + "・我→" + EffectSettings.targetLabel(translateOutgoingTarget);
  }

  private String animSummaryText() {
    String transition;
    switch (transitionStyle == null ? "" : transitionStyle) {
      case EffectSettings.TRANSITION_IOS_PUSH: transition = "iOS 滑入"; break;
      case EffectSettings.TRANSITION_IOS_ZOOM: transition = "iOS 縮放淡入"; break;
      case EffectSettings.TRANSITION_NONE: transition = "無轉場"; break;
      default: transition = "LINE 預設轉場"; break;
    }
    return transition + "・速度 " + animSpeedPercent + "%・右滑返回"
        + (swipeBack ? "開" : "關");
  }

  /** Live status lines on 首頁 and 更多. */
  private void refreshSummaries() {
    if (homeEffectValue != null) homeEffectValue.setText(effectSummaryText());
    if (homeCategoryValue != null && config != null) {
      homeCategoryValue.setText(categorySummaryText());
    }
    if (homeTranslateValue != null) homeTranslateValue.setText(translateSummaryText());
    if (homeAnimValue != null) homeAnimValue.setText(animSummaryText());
    if (moreAnimSummary != null) moreAnimSummary.setText(animSummaryText());
    if (moreAppearanceSummary != null) {
      moreAppearanceSummary.setText(materialYou
          ? "Material You 動態取色"
          : "櫻花粉主題");
    }
    if (moreDiagSummary != null) {
      moreDiagSummary.setText(ProbeReceiver.diagnosticsText(this) != null
          ? "有診斷資料，點開可複製"
          : "Hook 狀態與崩潰報告");
    }
    refreshEffectTiles();
  }

  // ---- 分類 ----------------------------------------------------------------------

  private View buildCategoryPage() {
    LinearLayout root = new LinearLayout(this);
    root.addView(pageHeader("聊天室分類",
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
    listCard.addView(text("分類列表", UiKit.TEXT_HEADLINE, colorTitle, true));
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
    assignCard.addView(text("勾選聊天", UiKit.TEXT_HEADLINE, colorTitle, true));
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

  // ---- 翻譯 ----------------------------------------------------------------------

  private static final String[] TARGET_OPTIONS = {"繁體中文", "English", "日本語"};
  private static final String[] TARGET_VALUES = {
      EffectSettings.TARGET_ZH_TW, EffectSettings.TARGET_EN, EffectSettings.TARGET_JA
  };
  private static final String[] ENGINE_OPTIONS = {"免費 Google", "自訂 LLM"};
  private static final String[] ENGINE_VALUES = {
      EffectSettings.ENGINE_GOOGLE, EffectSettings.ENGINE_LLM
  };

  private static int indexOfValue(String[] values, String value) {
    for (int i = 0; i < values.length; i++) {
      if (values[i].equals(value)) return i;
    }
    return 0;
  }

  private View buildTranslatePage() {
    LinearLayout root = new LinearLayout(this);
    root.addView(pageHeader("AI 翻譯",
        "長按對方訊息翻譯，或打中文一鍵變通順的外文。"));

    // Hero: chat-bubble preview of both directions.
    LinearLayout hero = card();
    ((LinearLayout.LayoutParams) hero.getLayoutParams()).topMargin = 0;
    hero.setBackground(UiKit.gradient(
        ThemeColors.withAlpha(theme.surfaceContainerHigh, 255),
        ThemeColors.withAlpha(ThemeColors.mix(colorSurface, colorPrimaryContainer, 0.5f), 255),
        dp(UiKit.RADIUS_CARD), theme.cardStroke, Math.max(1, dp(1))));
    hero.addView(text("範例預覽", UiKit.TEXT_HEADLINE, colorTitle, true));
    TextView heroSub = text("長按對方訊息、或打中文點翻譯按鈕，就是這樣翻。",
        UiKit.TEXT_LABEL, colorMuted, false);
    heroSub.setPadding(0, dp(3), 0, dp(8));
    hero.addView(heroSub);
    TextView incomingCaption = text("對方訊息", UiKit.TEXT_CAPTION, colorMuted, false);
    incomingCaption.setPadding(dp(4), dp(6), 0, 0);
    hero.addView(incomingCaption);
    translateExampleIncoming = exampleBubble("", false);
    hero.addView(translateExampleIncoming);
    TextView outgoingCaption = text("我的輸入", UiKit.TEXT_CAPTION, colorMuted, false);
    outgoingCaption.setPadding(0, dp(12), dp(4), 0);
    outgoingCaption.setGravity(Gravity.END);
    hero.addView(outgoingCaption);
    translateExampleOutgoing = exampleBubble("", true);
    hero.addView(translateExampleOutgoing);
    root.addView(hero);

    LinearLayout enableCard = quietGroup();
    ((LinearLayout.LayoutParams) enableCard.getLayoutParams()).topMargin = dp(22);
    translateSwitch = new Switch(this);
    enableCard.addView(switchRow(translateSwitch, "啟用 AI 翻譯",
        "聊天室右下角翻譯按鈕＋長按訊息翻譯，LINE 原生長按選單不受影響；"
            + "關閉後不顯示翻譯按鈕與小按鈕",
        translateEnabled,
        checked -> { translateEnabled = checked; applySettings(true); }));
    root.addView(enableCard);

    LinearLayout languageCard = card();
    languageCard.addView(text("雙向目標語言", UiKit.TEXT_HEADLINE, colorTitle, true));
    TextView languageSub = text("兩個方向分開設定，互不影響。",
        UiKit.TEXT_LABEL, colorMuted, false);
    languageSub.setPadding(0, dp(3), 0, dp(4));
    languageCard.addView(languageSub);
    languageCard.addView(sectionLabel("對方訊息翻譯成（長按訊息）"));
    incomingSegmented = new UiKit.Segmented(this, theme, TARGET_OPTIONS, UiKit.TEXT_BODY);
    incomingSegmented.setSelected(indexOfValue(TARGET_VALUES, translateIncomingTarget), false);
    incomingSegmented.setListener(index -> {
      translateIncomingTarget = TARGET_VALUES[index];
      refreshTranslateExamples();
      applySettings(true);
    });
    languageCard.addView(incomingSegmented);
    languageCard.addView(sectionLabel("我的輸入翻譯成（輸入翻譯，長按翻譯按鈕切換本次聊天）"));
    outgoingSegmented = new UiKit.Segmented(this, theme, TARGET_OPTIONS, UiKit.TEXT_BODY);
    outgoingSegmented.setSelected(indexOfValue(TARGET_VALUES, translateOutgoingTarget), false);
    outgoingSegmented.setListener(index -> {
      translateOutgoingTarget = TARGET_VALUES[index];
      refreshTranslateExamples();
      applySettings(true);
    });
    languageCard.addView(outgoingSegmented);
    root.addView(languageCard);

    LinearLayout engineCard = card();
    engineCard.addView(text("翻譯引擎", UiKit.TEXT_HEADLINE, colorTitle, true));
    TextView engineSub = text("免費 Google 免金鑰；自訂 LLM 更通順自然。",
        UiKit.TEXT_LABEL, colorMuted, false);
    engineSub.setPadding(0, dp(3), 0, dp(12));
    engineCard.addView(engineSub);
    engineSegmented = new UiKit.Segmented(this, theme, ENGINE_OPTIONS, UiKit.TEXT_BODY);
    engineSegmented.setSelected(indexOfValue(ENGINE_VALUES, translateEngine), false);
    engineSegmented.setListener(index -> {
      translateEngine = ENGINE_VALUES[index];
      refreshLlmFieldsVisibility(true);
      applySettings(true);
    });
    engineCard.addView(engineSegmented);

    LinearLayout llmColumn = new LinearLayout(this);
    llmColumn.setOrientation(LinearLayout.VERTICAL);
    llmColumn.addView(sectionLabel("LLM API（選自訂引擎時填）"));
    View endpointField = llmField("API endpoint（留空 = OpenAI）",
        "https://api.openai.com/v1/chat/completions", llmEndpoint, false,
        value -> llmEndpoint = value);
    llmEndpointInput = (EditText) endpointField.getTag();
    llmColumn.addView(endpointField);
    View modelField = llmField("模型（留空 = gpt-4o-mini）", "gpt-4o-mini", llmModel, false,
        value -> llmModel = value);
    llmModelInput = (EditText) modelField.getTag();
    llmColumn.addView(modelField);
    llmColumn.addView(llmField("API key（只存在本 App，不寫入 LINE）", "sk-…", llmApiKey, true,
        value -> llmApiKey = value));
    llmFields = llmColumn;
    engineCard.addView(llmColumn);
    root.addView(engineCard);

    // Privacy note: deliberately small, one line of trust.
    LinearLayout privacy = new LinearLayout(this);
    privacy.setOrientation(LinearLayout.HORIZONTAL);
    privacy.setGravity(Gravity.TOP);
    privacy.setPadding(dp(8), dp(18), dp(8), 0);
    UiKit.IconView lock = new UiKit.IconView(this, UiKit.ICON_LOCK, colorMuted);
    LinearLayout.LayoutParams lockParams = new LinearLayout.LayoutParams(dp(18), dp(18));
    lockParams.topMargin = dp(1);
    privacy.addView(lock, lockParams);
    TextView privacyText = text(
        "隱私：翻譯時，你點選的訊息／輸入文字會送到翻譯服務（免費版送到 Google；"
            + "LLM 版送到你填的 API）。不點翻譯就不會送出，文字不會寫進紀錄或診斷。",
        UiKit.TEXT_CAPTION, colorMuted, false);
    privacyText.setPadding(dp(8), 0, 0, 0);
    privacyText.setLineSpacing(0, 1.4f);
    privacy.addView(privacyText, new LinearLayout.LayoutParams(0,
        LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    root.addView(privacy);

    refreshLlmFieldsVisibility(false);
    refreshTranslateExamples();
    return pageScroll(root);
  }

  private void refreshLlmFieldsVisibility(boolean animate) {
    if (llmFields == null) return;
    boolean show = EffectSettings.ENGINE_LLM.equals(translateEngine);
    if (show) {
      llmFields.setVisibility(View.VISIBLE);
      if (animate) {
        llmFields.setAlpha(0f);
        llmFields.setTranslationY(dp(8));
        llmFields.animate().alpha(1f).translationY(0f).setDuration(300)
            .setInterpolator(new android.view.animation.OvershootInterpolator(0.9f)).start();
      }
    } else {
      llmFields.setVisibility(View.GONE);
    }
  }

  /** Chat-bubble example line for the translation preview. */
  private TextView exampleBubble(String value, boolean mine) {
    TextView bubble = text(value, 14, mine ? Color.WHITE : colorText, false);
    bubble.setBackground(UiKit.rounded(
        mine ? theme.success : (darkMode ? Color.rgb(74, 58, 68) : Color.WHITE),
        dp(20), mine ? 0 : colorOutline, mine ? 0 : Math.max(1, dp(1))));
    bubble.setPadding(dp(16), dp(11), dp(16), dp(11));
    bubble.setLineSpacing(0, 1.35f);
    bubble.setElevation(dp(2));
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    params.gravity = mine ? Gravity.END : Gravity.START;
    params.topMargin = dp(6);
    bubble.setLayoutParams(params);
    return bubble;
  }

  private void refreshTranslateExamples() {
    if (translateExampleIncoming != null) {
      String sample;
      switch (translateIncomingTarget == null ? "" : translateIncomingTarget) {
        case EffectSettings.TARGET_JA: sample = "明日も予定どおりで大丈夫？"; break;
        case EffectSettings.TARGET_EN: sample = "Hey, are we still on for tomorrow?"; break;
        default: sample = "嘿，明天還照計畫嗎？"; break;
      }
      translateExampleIncoming.setText(
          "Hey, are we still on for tomorrow?\n→ "
              + EffectSettings.targetLabel(translateIncomingTarget) + "：" + sample);
    }
    if (translateExampleOutgoing != null) {
      String sample;
      switch (translateOutgoingTarget == null ? "" : translateOutgoingTarget) {
        case EffectSettings.TARGET_JA: sample = "明日少し遅れます、ごめんね。"; break;
        case EffectSettings.TARGET_ZH_TW: sample = "我明天會晚一點到，抱歉。"; break;
        default: sample = "I'll be a bit late tomorrow, sorry."; break;
      }
      translateExampleOutgoing.setText(
          "我明天會晚一點到，抱歉\n→ "
              + EffectSettings.targetLabel(translateOutgoingTarget) + "：" + sample);
    }
  }

  private interface FieldListener {
    void onValue(String value);
  }

  private View llmField(String label, String hint, String initial, boolean password,
      FieldListener listener) {
    LinearLayout column = new LinearLayout(this);
    column.setOrientation(LinearLayout.VERTICAL);
    TextView name = text(label, UiKit.TEXT_LABEL, colorText, true);
    name.setPadding(0, dp(12), 0, dp(6));
    column.addView(name);
    EditText field = new EditText(this);
    field.setHint(hint);
    field.setText(initial);
    field.setTextSize(UiKit.TEXT_BODY);
    field.setTextColor(colorText);
    field.setHintTextColor(colorMuted);
    field.setSingleLine(true);
    if (password) {
      field.setInputType(android.text.InputType.TYPE_CLASS_TEXT
          | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
    }
    field.setBackground(UiKit.rounded(theme.surfaceContainerLow, dp(16),
        theme.cardStroke, Math.max(1, dp(1))));
    field.setPadding(dp(16), dp(12), dp(16), dp(12));
    field.setMinimumHeight(dp(54));
    field.addTextChangedListener(new TextWatcher() {
      @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
      @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
      @Override public void afterTextChanged(Editable s) {
        listener.onValue(s.toString().trim());
        applySettings(true);
      }
    });
    column.addView(field);
    column.setTag(field);
    return column;
  }

  // ---- 更多 ----------------------------------------------------------------------

  private View buildMorePage() {
    LinearLayout root = new LinearLayout(this);
    root.addView(pageHeader("更多", "動畫手感、外觀取色、診斷與使用說明。"));

    LinearLayout menu = quietGroup();
    ((LinearLayout.LayoutParams) menu.getLayoutParams()).topMargin = 0;
    moreAnimSummary = new TextView(this);
    moreAppearanceSummary = new TextView(this);
    moreDiagSummary = new TextView(this);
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

    LinearLayout resetCard = quietGroup();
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
  // "categories"). The LLM API key is NEVER exported and never imported: it
  // stays in the module-app private secrets prefs. An endpoint carrying a
  // query string or userinfo (where a token could hide) is also left out.
  private static final int BACKUP_VERSION = 1;
  private static final int BACKUP_MAX_CHARS = 1024 * 1024;

  private View buildBackupCard() {
    LinearLayout card = card();
    card.addView(text("備份與還原", UiKit.TEXT_HEADLINE, colorTitle, true));
    TextView sub = text(
        "把效果、分類、翻譯與動畫設定匯出成 JSON，換手機或重裝後貼回來還原。"
            + "備份不含 LLM API key；含分類指派的聊天 ID，請妥善保管、不要公開分享。",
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

  /** Endpoint safe to export: plain https URL without query/userinfo secrets. */
  private static String exportableEndpoint(String endpoint) {
    if (endpoint == null) return "";
    String trimmed = endpoint.trim();
    if (trimmed.contains("?") || trimmed.contains("@") || trimmed.contains("#")) return "";
    return trimmed;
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
    settings.put(EffectSettings.KEY_TRANSLATE_ENABLED, translateEnabled);
    settings.put(EffectSettings.KEY_TRANSLATE_INCOMING_TARGET, translateIncomingTarget);
    settings.put(EffectSettings.KEY_TRANSLATE_OUTGOING_TARGET, translateOutgoingTarget);
    settings.put(EffectSettings.KEY_TRANSLATE_ENGINE, translateEngine);
    settings.put(EffectSettings.KEY_LLM_ENDPOINT, exportableEndpoint(llmEndpoint));
    settings.put(EffectSettings.KEY_LLM_MODEL, llmModel == null ? "" : llmModel);
    settings.put(EffectSettings.KEY_MATERIAL_YOU, materialYou);
    // Deliberately absent: KEY_LLM_API_KEY (secret, stays on this device).
    org.json.JSONObject root = new org.json.JSONObject();
    root.put("app", "Sakura Always");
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
      intent.putExtra(Intent.EXTRA_SUBJECT, "Sakura Always 設定備份");
      intent.putExtra(Intent.EXTRA_TEXT, buildBackupJson());
      startActivity(Intent.createChooser(intent, "匯出 Sakura Always 備份"));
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
            + "目前的設定與分類會被備份取代；LLM API key 不會被匯入或覆蓋。")
        .setView(wrap)
        .setNegativeButton("取消", null)
        .setPositiveButton("驗證", (dialog, which) -> validateImport(input.getText().toString()))
        .show();
  }

  /** Parsed + validated backup, ready for the confirm dialog. */
  private static final class BackupData {
    EffectSettings settings; // llmApiKey always empty here; current key is kept
    Categories.Config categories; // null when the backup has no categories
    boolean containedApiKey;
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
      throw new IllegalArgumentException("備份內容太長，不像是 Sakura Always 的備份");
    }
    org.json.JSONObject root;
    try {
      root = new org.json.JSONObject(raw.trim());
    } catch (Throwable t) {
      throw new IllegalArgumentException("不是有效的 JSON，請確認有完整貼上");
    }
    int version = backupInt(root, "backupVersion", BACKUP_VERSION);
    if (version > BACKUP_VERSION) {
      throw new IllegalArgumentException("備份版本較新，請先更新 Sakura Always");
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
      data.containedApiKey = settingsJson.has(EffectSettings.KEY_LLM_API_KEY)
          && !settingsJson.optString(EffectSettings.KEY_LLM_API_KEY, "").isEmpty();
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
      String incoming = backupString(settingsJson,
          EffectSettings.KEY_TRANSLATE_INCOMING_TARGET, translateIncomingTarget);
      String outgoing = backupString(settingsJson,
          EffectSettings.KEY_TRANSLATE_OUTGOING_TARGET,
          backupString(settingsJson, EffectSettings.KEY_TRANSLATE_TARGET,
              translateOutgoingTarget));
      if (!EffectSettings.isKnownTarget(incoming) || !EffectSettings.isKnownTarget(outgoing)) {
        throw new IllegalArgumentException("翻譯目標語言不正確");
      }
      String engine = backupString(settingsJson, EffectSettings.KEY_TRANSLATE_ENGINE,
          translateEngine);
      if (!EffectSettings.ENGINE_GOOGLE.equals(engine)
          && !EffectSettings.ENGINE_LLM.equals(engine)) {
        throw badField(EffectSettings.KEY_TRANSLATE_ENGINE);
      }
      String endpoint = backupString(settingsJson, EffectSettings.KEY_LLM_ENDPOINT, llmEndpoint);
      if (!endpoint.isEmpty() && !endpoint.startsWith("https://")) {
        throw new IllegalArgumentException("LLM endpoint 必須是 https:// 開頭");
      }
      // EffectSettings constructor clamps every numeric range and re-validates
      // enums; the API key slot is forced empty so an imported key is ignored.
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
          backupBool(settingsJson, EffectSettings.KEY_TRANSLATE_ENABLED, translateEnabled),
          incoming, outgoing, engine, endpoint,
          backupString(settingsJson, EffectSettings.KEY_LLM_MODEL, llmModel),
          "", backupBool(settingsJson, EffectSettings.KEY_MATERIAL_YOU, materialYou));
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
          .append("翻譯：").append(s.translateEnabled
              ? (EffectSettings.ENGINE_LLM.equals(s.translateEngine) ? "LLM API" : "免費 Google")
                  + "・對方→" + EffectSettings.targetLabel(s.translateIncomingTarget)
                  + "・我→" + EffectSettings.targetLabel(s.translateOutgoingTarget)
              : "關閉")
          .append("\n動畫速度：").append(s.animSpeedPercent)
          .append("%・右滑返回").append(s.swipeBack ? "開" : "關")
          .append("\n外觀：").append(s.materialYou ? "Material You" : "櫻花粉主題");
    }
    if (data.categories != null) {
      if (summary.length() > 0) summary.append("\n");
      summary.append("分類：").append(data.categories.categories.size())
          .append(" 個・已指派 ").append(data.categories.assignments.size()).append(" 個聊天");
    }
    summary.append("\n\n套用後會取代目前設定並同步到 LINE。");
    if (data.containedApiKey) {
      summary.append("\n備份裡含有 API key，將被忽略，保留目前裝置上的 key。");
    }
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
      translateEnabled = s.translateEnabled;
      translateIncomingTarget = s.translateIncomingTarget;
      translateOutgoingTarget = s.translateOutgoingTarget;
      translateEngine = s.translateEngine;
      llmEndpoint = s.llmEndpoint;
      llmModel = s.llmModel;
      // llmApiKey intentionally untouched: backups never carry the secret.
      materialYouChanged = materialYou != s.materialYou;
      materialYou = s.materialYou;
      applyAnimationPreset(s.animSpeedPercent, s.transitionStyle, s.messageAnim,
          s.stickerSpeedPercent, s.folderSwitchAnim, s.bottomNavBounce, s.swipeBack, false);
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
    if (translateSwitch != null) translateSwitch.setChecked(translateEnabled);
    if (incomingSegmented != null) {
      incomingSegmented.setSelected(indexOfValue(TARGET_VALUES, translateIncomingTarget), true);
    }
    if (outgoingSegmented != null) {
      outgoingSegmented.setSelected(indexOfValue(TARGET_VALUES, translateOutgoingTarget), true);
    }
    if (engineSegmented != null) {
      engineSegmented.setSelected(indexOfValue(ENGINE_VALUES, translateEngine), true);
    }
    refreshLlmFieldsVisibility(false);
    refreshTranslateExamples();
    // setText fires the field watcher, which re-stores the same value.
    if (llmEndpointInput != null) llmEndpointInput.setText(llmEndpoint);
    if (llmModelInput != null) llmModelInput.setText(llmModel);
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
    card.addView(text("關於", UiKit.TEXT_HEADLINE, colorTitle, true));
    String versionName = appVersionName();
    TextView intro = text(
        "Sakura Always " + (versionName.isEmpty() ? "" : versionName)
            + "（" + appVersionCode() + "）\n讓 LINE 聊天室整年飄著你喜歡的東西："
            + "飄落效果、原生聊天室分類、AI 翻譯與 iOS 風格動畫。",
        UiKit.TEXT_LABEL, colorMuted, false);
    intro.setPadding(0, dp(6), 0, 0);
    intro.setLineSpacing(0, 1.4f);
    card.addView(intro);

    card.addView(aboutBlock("致謝",
        "靈感來自 Knot 對 LINE 客製體驗的探索；本專案為獨立實作，"
            + "未複製 Knot 的程式碼。模組載入使用 NPatch 與 libxposed API。"));
    card.addView(aboutBlock("隱私摘要",
        "設定與分類只存在你的裝置上。翻譯時，只有你點選的訊息／輸入文字會送到"
            + "翻譯服務（免費版送到 Google；LLM 版送到你填的 API），不點就不送，"
            + "文字不寫入紀錄或診斷。LLM API key 只存在本 App 私有空間，"
            + "不會寫入 LINE 快取，也不會出現在備份裡。檢查更新只向 GitHub 查詢"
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
    TextView heading = text("版本", UiKit.TEXT_HEADLINE, colorTitle, true);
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
    versionRow.addView(text("Sakura Always " + (versionName.isEmpty() ? "?" : versionName)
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
        connection.setRequestProperty("User-Agent", "SakuraAlways/" + appVersionName());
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

  private static final String[] TRANSITION_OPTIONS = {"LINE 預設", "iOS 滑入", "iOS 縮放", "無動畫"};
  private static final String[] TRANSITION_VALUES = {
      EffectSettings.TRANSITION_DEFAULT, EffectSettings.TRANSITION_IOS_PUSH,
      EffectSettings.TRANSITION_IOS_ZOOM, EffectSettings.TRANSITION_NONE
  };
  private static final String[] MESSAGE_OPTIONS = {"LINE 預設", "iOS 彈跳", "關閉"};
  private static final String[] MESSAGE_VALUES = {
      EffectSettings.MESSAGE_DEFAULT, EffectSettings.MESSAGE_IOS_BOUNCE,
      EffectSettings.MESSAGE_OFF
  };

  private View buildAnimationDetailPage() {
    LinearLayout root = new LinearLayout(this);
    root.addView(detailHeader("動畫設定",
        "仿照 iOS／Telegram 的動畫手感：畫面從右邊滑入，聊天室往右滑可返回。"
            + "預設全部是 LINE 原本的樣子，調整後即時同步到 LINE，不用重新打包。"));

    LinearLayout hero = card();
    ((LinearLayout.LayoutParams) hero.getLayoutParams()).topMargin = 0;
    hero.setPadding(dp(14), dp(14), dp(14), dp(14));
    hero.addView(buildAnimationPreview());
    LinearLayout presets = new LinearLayout(this);
    presets.setOrientation(LinearLayout.HORIZONTAL);
    presets.setPadding(0, dp(10), 0, 0);
    // iOS preset is deliberately slim for smoothness: system window transition +
    // swipe-back only. Experimental observers stay off unless enabled manually.
    presets.addView(actionButton("iOS 風格", view -> applyAnimationPreset(
        120, EffectSettings.TRANSITION_IOS_PUSH, EffectSettings.MESSAGE_DEFAULT,
        100, false, false, true, true)));
    presets.addView(actionButton("極速", view -> applyAnimationPreset(
        200, EffectSettings.TRANSITION_NONE, EffectSettings.MESSAGE_OFF,
        100, false, false, true, true)));
    presets.addView(actionButton("恢復預設", view -> applyAnimationPreset(
        100, EffectSettings.TRANSITION_DEFAULT, EffectSettings.MESSAGE_DEFAULT,
        100, false, false, false, true)));
    hero.addView(presets);
    root.addView(hero);

    LinearLayout speedCard = card();
    speedCard.addView(text("速度", UiKit.TEXT_HEADLINE, colorTitle, true));
    animSpeedValue = new TextView(this);
    animSpeedSeek = addSlider(speedCard, "全域動畫速度（0% = 關閉動畫）",
        EffectSettings.MIN_ANIM_SPEED, EffectSettings.MAX_ANIM_SPEED, animSpeedPercent,
        animSpeedValue, value -> animSpeedPercent = value);
    stickerSpeedValue = new TextView(this);
    stickerSpeedSeek = addSlider(speedCard, "貼圖動畫速度（實驗性）",
        EffectSettings.MIN_STICKER_SPEED, EffectSettings.MAX_STICKER_SPEED,
        stickerSpeedPercent, stickerSpeedValue, value -> stickerSpeedPercent = value);
    root.addView(speedCard);

    LinearLayout transitionCard = card();
    transitionCard.addView(text("畫面轉場", UiKit.TEXT_HEADLINE, colorTitle, true));
    TextView transitionNote = text(
        "iOS 滑入：新畫面從右滑入、舊畫面往左滑出；返回時反向。轉場由系統合成，"
            + "時長固定，全域速度不影響轉場本身。iOS 縮放：縮放淡入為主。",
        UiKit.TEXT_LABEL, colorMuted, false);
    transitionNote.setPadding(0, dp(3), 0, dp(12));
    transitionNote.setLineSpacing(0, 1.35f);
    transitionCard.addView(transitionNote);
    transitionSegmented = new UiKit.Segmented(this, theme, TRANSITION_OPTIONS, UiKit.TEXT_LABEL);
    transitionSegmented.setSelected(indexOfValue(TRANSITION_VALUES, transitionStyle), false);
    transitionSegmented.setListener(index -> {
      transitionStyle = TRANSITION_VALUES[index];
      applySettings(true);
      playAnimationPreview();
    });
    transitionCard.addView(transitionSegmented);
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
    gestureCard.addView(text("手勢與細節", UiKit.TEXT_HEADLINE, colorTitle, true));
    swipeBackSwitch = new Switch(this);
    gestureCard.addView(switchRow(swipeBackSwitch, "右滑返回",
        "像 Telegram 一樣：在聊天室從左邊緣往右拖，畫面跟著手指移動，"
            + "拖過約三分之一或快速甩動放開就返回列表，拖不夠會彈回。"
            + "只認左邊緣的水平手勢，不影響上下捲動與訊息操作。",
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
    root.addView(gestureCard);
    return pageScroll(root);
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

    animPreviewFrame.setOnClickListener(view -> playAnimationPreview());
    UiKit.pressable(animPreviewFrame, 0.99f);
    animPreviewFrame.setLayoutParams(new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, dp(190)));
    return animPreviewFrame;
  }

  /** Plays the chosen transition + message bounce on the preview card, iOS curve included. */
  private void playAnimationPreview() {
    if (animPreviewCard == null || animPreviewFrame == null) return;
    int width = animPreviewFrame.getWidth();
    if (width <= 0) return;
    long duration = animSpeedPercent <= 0 ? 0
        : Math.max(80, Math.min(800, Math.round(350 * 100.0 / animSpeedPercent)));
    android.view.animation.PathInterpolator ios =
        new android.view.animation.PathInterpolator(0.32f, 0.72f, 0f, 1f);
    animPreviewCard.animate().cancel();
    animPreviewCard.setTranslationX(0f);
    animPreviewCard.setScaleX(1f);
    animPreviewCard.setScaleY(1f);
    animPreviewCard.setAlpha(1f);
    if (duration == 0
        || EffectSettings.TRANSITION_NONE.equals(transitionStyle)
        || EffectSettings.TRANSITION_DEFAULT.equals(transitionStyle)) {
      // Instant / stock: just flash the bubble so the tap still gives feedback.
      playBubblePreview(duration);
      return;
    }
    if (EffectSettings.TRANSITION_IOS_PUSH.equals(transitionStyle)) {
      animPreviewCard.setTranslationX(width);
      animPreviewCard.animate().translationX(0f).setDuration(duration)
          .setInterpolator(ios)
          .withEndAction(() -> playBubblePreview(duration))
          .start();
    } else {
      animPreviewCard.setScaleX(0.92f);
      animPreviewCard.setScaleY(0.92f);
      animPreviewCard.setAlpha(0f);
      animPreviewCard.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(duration)
          .setInterpolator(new android.view.animation.OvershootInterpolator(0.9f))
          .withEndAction(() -> playBubblePreview(duration))
          .start();
    }
  }

  private void playBubblePreview(long duration) {
    if (animPreviewBubble == null) return;
    if (!EffectSettings.MESSAGE_IOS_BOUNCE.equals(messageAnim) || duration == 0) return;
    animPreviewBubble.animate().cancel();
    animPreviewBubble.setScaleX(0.6f);
    animPreviewBubble.setScaleY(0.6f);
    animPreviewBubble.setAlpha(0f);
    animPreviewBubble.animate().scaleX(1f).scaleY(1f).alpha(1f)
        .setDuration(Math.max(120, duration))
        .setInterpolator(new android.view.animation.OvershootInterpolator(1.6f))
        .start();
  }

  private void applyAnimationPreset(int speed, String transition, String message,
      int stickerSpeed, boolean folderSwitch, boolean bottomNav, boolean swipeBackValue,
      boolean broadcast) {
    animSpeedPercent = speed;
    transitionStyle = transition;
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
      if (transitionSegmented != null) {
        transitionSegmented.setSelected(indexOfValue(TRANSITION_VALUES, transition), true);
      }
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
    root.addView(detailHeader("外觀", "Material You 取色與 Liquid Glass 玻璃介面。"));

    LinearLayout hero = card();
    ((LinearLayout.LayoutParams) hero.getLayoutParams()).topMargin = 0;
    hero.addView(text("目前配色", UiKit.TEXT_HEADLINE, colorTitle, true));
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
        "開啟後依系統桌布動態取色（Android 12+），設定 App、翻譯對話框與編輯分類對話框同步換色；"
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
    root.addView(toggleCard);

    LinearLayout noteCard = quietGroup();
    ((LinearLayout.LayoutParams) noteCard.getLayoutParams()).topMargin = dp(18);
    TextView note = text(
        "介面採 Liquid Glass 玻璃風：底部膠囊導航與控制層是半透明玻璃，"
            + "內容卡片維持不透明，捲動時內容會從玻璃底下透出來。"
            + "切換取色後 App 會即時重建套用，LINE 內對話框下次開啟時換色。",
        UiKit.TEXT_LABEL, colorMuted, false);
    note.setPadding(dp(8), 0, dp(8), 0);
    note.setLineSpacing(0, 1.4f);
    noteCard.addView(note);
    root.addView(noteCard);
    return pageScroll(root);
  }

  // ---- detail: 探測與診斷 -----------------------------------------------------------

  private View buildDiagnosticsDetailPage() {
    LinearLayout root = new LinearLayout(this);
    root.addView(detailHeader("探測與診斷", "Hook 狀態、崩潰報告與原生分類探測。"));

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
      clipboard.setPrimaryClip(android.content.ClipData.newPlainText("sakura-probe", result));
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
        "先備份聊天記錄，重新打包 LINE 時同時嵌入 Knot 與 Sakura Always，"
            + "並保持 MicroG 支援開啟。更新模組後也要重新打包，設定才會生效。"));
    card.addView(helpBlock("小提示",
        "底部右邊的圓形按鈕可以直接開啟 LINE 看效果；"
            + "效果、分類與翻譯的調整都會即時同步，不用重開 App。"));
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
    ProbeReceiver.onProbeStored = () -> runOnUiThread(this::refreshProbeResult);
    refreshProbeResult();
    reloadConfigFromPrefs();
  }

  @Override
  protected void onPause() {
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
