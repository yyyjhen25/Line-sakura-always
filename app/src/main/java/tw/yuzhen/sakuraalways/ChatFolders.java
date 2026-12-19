package tw.yuzhen.sakuraalways;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.Intent;
import android.content.res.Configuration;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Custom chat categories riding on LINE Labs' native chat-folder row (0.4.0).
 *
 * <p>History: 0.3.x drew per-row tag chips in an overlay. That failed in AndVM testing: chips
 * chased rows while scrolling, a full semantics scan on every tab froze LINE on Home, and the
 * stability-gated 0.3.3 then showed nothing at all. 0.4.0 abandons per-row chips. Instead we
 * detect the native folder row （全部/好友/群組/官方帳號/社群， from LINE Labs 聊天室分類） and append our
 * own custom category chips （家人/工作/朋友/重要/自訂） in an overlay strip aligned to that row.
 * Tapping a custom chip opens a panel listing that category's chats, and tapping a chat opens
 * the chat room. Since 0.4.1 categories are also manageable inside LINE itself — the strip's
 * 「編輯」chip, a long-press on any custom chip, or the panel's edit button opens management
 * dialogs (add/rename/delete categories, searchable assignment checklist reading LINE's local
 * DB directly), so the user no longer alternates between LINE and the settings app. Edits on
 * either side sync to the other, last-writer-wins by config timestamp (see {@link Categories}).
 *
 * <p>Detection reuses the 0.3.2 text-node collection (view tree + accessibility semantics tree,
 * which is how Compose screens expose their text) with the 0.3.3 stability guards — node caps,
 * a hard per-scan time budget, a remembered enumeration path, try/catch everywhere — but fixes
 * 0.3.3's fatal gate: it required header/filter texts in the cheap view-tree check, yet on
 * Compose screens those texts exist only in the semantics tree, so the full scan never ran and
 * nothing ever showed. Here absence of view-tree signals never proves "not chat tab"; only
 * positive evidence （好友 sub-tab selected) hides us cheaply, otherwise a budgeted probe scan
 * runs at most every 2.5s until the chat tab is confirmed, then about once a second (we only
 * need the folder row's position, never row contents, so scrolling needs no tracking at all).
 *
 * <p>Opening a chat: primary mechanism is LINE's own non-obfuscated launch path — {@code
 * com.linecorp.line.chat.request.ChatHistoryRequest(chatId, isGroup)} as the {@code
 * chatHistoryRequest} extra to {@code ChatHistoryActivityLaunchActivity} (the same shape Knot
 * uses for notification/jump intents; learned from its source, implemented independently).
 * Fallbacks: MainActivity with a {@code chatId} extra, then an accessibility click on a visible
 * row with the chat's title, then a toast.
 */
final class ChatFolders {

  private static final String TAG = "SakuraAlways";
  private static final String CONTAINER_TAG = "tw.yuzhen.sakuraalways.chatfolders";
  private static final String[] NATIVE_FOLDERS = {"全部", "好友", "群組", "官方帳號", "社群", "AI"};
  private static final Set<String> BOTTOM_TAB_LABELS = new HashSet<>();

  static {
    BOTTOM_TAB_LABELS.add("主頁");
    BOTTOM_TAB_LABELS.add("聊天");
    BOTTOM_TAB_LABELS.add("逛逛");
    BOTTOM_TAB_LABELS.add("TODAY");
    BOTTOM_TAB_LABELS.add("錢包");
    BOTTOM_TAB_LABELS.add("通話");
    BOTTOM_TAB_LABELS.add("貼文");
    BOTTOM_TAB_LABELS.add("新聞");
    BOTTOM_TAB_LABELS.add("購物");
  }

  private static WeakReference<Activity> activityRef = new WeakReference<>(null);
  private static FrameLayout container;
  private static HorizontalScrollView stripScroll;
  private static LinearLayout strip;
  private static boolean enabled;
  private static boolean nativeMergeEnabled = true;
  private static boolean showUnreadFolder = true;
  private static volatile String checklistDiagnostics = "checklist: not read yet";
  private static Categories.Config config = Categories.defaults();
  private static String configJson;
  private static boolean onChatTab;
  private static long lastProbeAt;
  // Per-page falling toggles (0.8.1): which LINE page is showing, from bottom-tab
  // semantics. Detection runs even when categories are off.
  interface PageListener {
    void onPageChanged(Activity activity, int page);
  }

  private static PageListener pageListener;
  private static int currentPage = EffectSettings.PAGE_UNKNOWN;
  private static long lastPageProbeAt;

  static void setPageListener(PageListener listener) {
    pageListener = listener;
  }

  static int currentPage() {
    return currentPage;
  }

  // Set by requestScanSoon() (bottom-tab touch-up): the next scan that actually runs
  // may probe immediately, bypassing the periodic/probe throttles below. This keeps
  // page/strip detection event-driven on tab taps even though the periodic scan is
  // slowed to 2.5s while native folders are active (0.9.5). Cleared by scan() once
  // the probe decision is made; a deferred scan (return-cover window) keeps it.
  private static boolean forceProbeOnNextScan;

  /** Tab taps change the page without a resume; re-scan shortly after touch-up. */
  static void requestScanSoon() {
    handler.removeCallbacks(scanSoonRunnable);
    handler.postDelayed(scanSoonRunnable, 350);
  }

  // Arms the force-probe flag only when the delayed scan runs (tab content has
  // settled by then); an intervening periodic scan must not consume it early.
  private static final Runnable scanSoonRunnable =
      () -> {
        forceProbeOnNextScan = true;
        scan();
      };

  private static void reportPage(Activity activity, int page) {
    if (page == EffectSettings.PAGE_UNKNOWN) return;
    boolean changed = page != currentPage;
    currentPage = page;
    if (changed && pageListener != null && activity != null) {
      pageListener.onPageChanged(activity, page);
    }
  }

  /** Maps collected texts to a page; UNKNOWN when the selected tab is not visible. */
  private static int pageFromTexts(Activity activity, List<TextItem> texts, Signals signals) {
    int height = Math.max(1, activity.getWindow().getDecorView().getHeight());
    boolean sawBottomLabel = false;
    for (TextItem item : texts) {
      if (item.rect.top > height * 0.82f && BOTTOM_TAB_LABELS.contains(item.text)) {
        sawBottomLabel = true;
        if (item.selected) {
          switch (item.text) {
            case "主頁": return EffectSettings.PAGE_HOME;
            case "聊天": return EffectSettings.PAGE_CHAT_LIST;
            case "逛逛": return EffectSettings.PAGE_VOOM;
            case "TODAY": return EffectSettings.PAGE_TODAY;
            case "錢包": return EffectSettings.PAGE_WALLET;
            default: return EffectSettings.PAGE_OTHER;
          }
        }
      }
    }
    if (signals != null && (signals.chatTab || signals.friendsSelected)) {
      return EffectSettings.PAGE_CHAT_LIST;
    }
    if (!sawBottomLabel
        && !activity.getClass().getSimpleName().contains("MainActivity")) {
      return EffectSettings.PAGE_OTHER;
    }
    return EffectSettings.PAGE_UNKNOWN;
  }
  private static String lastSignature;
  private static String lastLoggedState = "";
  private static final Handler handler = new Handler(Looper.getMainLooper());
  private static Runnable periodic;
  private static long scanDeadlineNanos;
  private static final long SCAN_BUDGET_NANOS = 35_000_000L;
  private static int a11yPath; // 0 unknown, 1 reflection, 2 provider text search, 3 bounded scan
  private static Method getChildIdMethod;
  private static Field childNodeIdsField;
  private static boolean childIdReflectionTried;
  private static int bruteForceLimit = 2500;

  private static volatile List<Categories.ChatInfo> chatCache = new ArrayList<>();
  private static volatile long lastExportAt;
  private static volatile boolean exporting;

  // In-LINE management state (0.4.1).
  private static String selectedCategoryId; // chip whose panel/management is open
  private static Signals lastSignals;
  private static int lastTextsCount;
  private static WeakReference<Dialog> currentDialog = new WeakReference<>(null);
  private static boolean dialogTransition;
  private static Runnable pendingChatRefresh;
  private static final Runnable configSyncRunnable =
      () -> {
        Activity activity = activityRef.get();
        if (activity != null) broadcastConfig(activity.getApplicationContext());
      };

  private ChatFolders() {}

  // ---- dynamic folder (0.8.0): 未讀 (@我 removed in 0.8.3) ------------------

  static String dynamicDiagnostics() {
    int groups = 0, unread = 0;
    for (Categories.ChatInfo chat : chatCache) {
      if ("群組".equals(chat.type) || "多人聊天".equals(chat.type)) groups++;
      if (chat.unread > 0) unread++;
    }
    return "  dynamic-folders: unread=" + unread
        + " groups-in-checklist=" + groups + " " + checklistDiagnostics
        + " showUnread=" + showUnreadFolder + "\n";
  }

  /**
   * 1.6.1: the category-strip container spans the whole decor (MATCH_PARENT)
   * so the strip can be positioned anywhere, but it is NOT interactive
   * itself — only the chips inside are. onTouchEvent always returns false
   * so any touch the chips/scroll strip do not consume falls through to
   * LINE underneath; dispatch still reaches the children first. A stale
   * container can therefore never eat touches over the whole screen.
   */
  private static final class TouchThroughFrameLayout extends FrameLayout {
    TouchThroughFrameLayout(Activity activity) {
      super(activity);
      SakuraView.makeTouchThrough(this, false);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
      return false;
    }
  }

  /** Chip row: chips are interactive, the row between them is not. */
  private static final class TouchThroughLinearLayout extends LinearLayout {
    TouchThroughLinearLayout(Activity activity) {
      super(activity);
      SakuraView.makeTouchThrough(this, false);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
      return false;
    }
  }

  // ---- lifecycle ---------------------------------------------------------

  static synchronized void attach(Activity activity, EffectSettings settings) {
    enabled = settings.categoriesEnabled;
    nativeMergeEnabled = settings.nativeMergeEnabled;
    showUnreadFolder = settings.showUnreadFolder;
    materialYou = settings.materialYou;
    accentColor = settings.accentColor;
    amoled = settings.amoled;
    sheetContext = activity.getApplicationContext();
    applyConfig(settings);
    NativeFolders.setConfig(enabled, nativeMergeEnabled, config, showUnreadFolder);
    if (activityRef.get() == activity && container != null && container.getParent() != null) {
      lastSignature = null;
      long defer = Animations.returnWorkDeferDelayMs();
      if (defer > 0) handler.postDelayed(ChatFolders::scan, defer + 50);
      else scan();
      return;
    }
    detach(activityRef.get());
    activityRef = new WeakReference<>(activity);
    lastSignature = null;
    lastLoggedState = "";
    onChatTab = false;
    lastProbeAt = 0;
    try {
      View decor = activity.getWindow().getDecorView();
      if (!(decor instanceof ViewGroup)) return;
      ViewGroup root = (ViewGroup) decor;
      View existing = root.findViewWithTag(CONTAINER_TAG);
      if (existing instanceof FrameLayout) {
        container = (FrameLayout) existing;
        container.removeAllViews();
        // 1.6.1: re-assert touch-through on the reused container.
        SakuraView.makeTouchThrough(container, false);
      } else {
        if (existing != null) root.removeView(existing);
        container = new TouchThroughFrameLayout(activity);
        container.setTag(CONTAINER_TAG);
        root.addView(
            container,
            new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
      }
      container.bringToFront();
      stripScroll = new HorizontalScrollView(activity);
      stripScroll.setHorizontalScrollBarEnabled(false);
      stripScroll.setVisibility(View.GONE);
      // 1.6.1: the scroll strip is interactive only inside its own strip
      // bounds (chip scrolling); it is never focusable, and hideStrip()
      // GONEs it. No touch listener here — scrolling must keep working.
      stripScroll.setClickable(false);
      stripScroll.setLongClickable(false);
      stripScroll.setFocusable(false);
      stripScroll.setFocusableInTouchMode(false);
      strip = new TouchThroughLinearLayout(activity);
      strip.setOrientation(LinearLayout.HORIZONTAL);
      strip.setGravity(Gravity.CENTER_VERTICAL);
      stripScroll.addView(
          strip,
          new FrameLayout.LayoutParams(
              FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.MATCH_PARENT));
      container.addView(stripScroll, new FrameLayout.LayoutParams(0, 0));
      stopPeriodic();
      periodic =
          () -> {
            if (activityRef.get() != null) {
              scan();
              handler.postDelayed(periodic, periodicDelayMs());
            }
          };
      long defer = Animations.returnWorkDeferDelayMs();
      handler.postDelayed(periodic, 300 + defer);
      decor.postDelayed(ChatFolders::scan, 300 + defer);
      decor.postDelayed(ChatFolders::scan, 1200 + defer);
      if (defer > 0) {
        handler.postDelayed(() -> exportChatListAsync(activity, false), defer + 50);
      } else {
        exportChatListAsync(activity, false);
      }
      Log.i(TAG, "ChatFolders attached to " + activity.getClass().getName());
    } catch (Throwable t) {
      Log.e(TAG, "ChatFolders attach failed", t);
    }
  }

  static synchronized void updateSettings(EffectSettings settings) {
    PerfDiag.countCategoryEvent();
    enabled = settings.categoriesEnabled;
    nativeMergeEnabled = settings.nativeMergeEnabled;
    showUnreadFolder = settings.showUnreadFolder;
    materialYou = settings.materialYou;
    accentColor = settings.accentColor;
    amoled = settings.amoled;
    applyConfig(settings);
    NativeFolders.setConfig(enabled, nativeMergeEnabled, config, showUnreadFolder);
    Activity activity = activityRef.get();
    if (!enabled) hideStrip();
    lastSignature = null;
    if (activity != null) {
      long defer = Animations.returnWorkDeferDelayMs();
      if (defer > 0) handler.postDelayed(ChatFolders::scan, defer + 50);
      else activity.runOnUiThread(ChatFolders::scan);
    }
  }

  private static void applyConfig(EffectSettings settings) {
    if (settings.categoriesJson != null
        && !settings.categoriesJson.equals(configJson)) {
      Categories.Config parsed = Categories.parseConfig(settings.categoriesJson);
      // Last-writer-wins: never let a stale settings-app config (e.g. an effect-slider
      // broadcast sent before the app received our LINE-side edit) overwrite newer edits.
      if (parsed != null && parsed.updatedAt >= config.updatedAt) {
        config = parsed;
        configJson = settings.categoriesJson;
        lastSignature = null;
      }
    }
  }

  /**
   * Persists a LINE-side category edit: stamps origin/time, caches the JSON in LINE's prefs
   * (survives restart before the app syncs), refreshes the chip strip immediately, and
   * broadcasts the config back to the settings app (debounced, chunked like the chat list).
   */
  private static void persistConfigFromLine(Activity activity) {
    try {
      config.touch(Categories.ORIGIN_LINE);
      configJson = Categories.configToJson(config);
      activity
          .getSharedPreferences(EffectSettings.PREFS_NAME, Context.MODE_PRIVATE)
          .edit()
          .putString(EffectSettings.KEY_CATEGORIES_JSON, configJson)
          .apply();
      handler.removeCallbacks(configSyncRunnable);
      handler.postDelayed(configSyncRunnable, 600);
      NativeFolders.setConfig(enabled, nativeMergeEnabled, config, showUnreadFolder);
      refreshStrip(activity);
    } catch (Throwable t) {
      Log.w(TAG, "persist config from LINE failed", t);
    }
  }

  private static void broadcastConfig(Context context) {
    try {
      String json = configJson != null ? configJson : Categories.configToJson(config);
      int chunkSize = 40_000;
      int total = Math.max(1, (json.length() + chunkSize - 1) / chunkSize);
      String session = String.valueOf(System.currentTimeMillis());
      for (int i = 0; i < total; i++) {
        Intent intent = new Intent(Categories.ACTION_CATEGORIES_CHANGED);
        intent.setClassName(
            EffectSettings.MODULE_PACKAGE, EffectSettings.MODULE_PACKAGE + ".CategoriesReceiver");
        intent.putExtra("session", session);
        intent.putExtra("index", i);
        intent.putExtra("total", total);
        intent.putExtra(
            "chunk", json.substring(i * chunkSize, Math.min(json.length(), (i + 1) * chunkSize)));
        context.sendBroadcast(intent);
      }
      Log.i(TAG, "ChatFolders config synced to app, updatedAt=" + config.updatedAt);
    } catch (Throwable t) {
      Log.w(TAG, "broadcast config failed", t);
    }
  }

  /** Rebinds the chip strip right away (config/selection changed) without a full scan. */
  private static void refreshStrip(Activity activity) {
    lastSignature = null;
    try {
      View decor = activity.getWindow().getDecorView();
      if (enabled && onChatTab && lastSignals != null && decor instanceof ViewGroup
          && container != null) {
        bindStrip(activity, (ViewGroup) decor, lastSignals, lastTextsCount);
      }
    } catch (Throwable t) {
      Log.w(TAG, "refreshStrip failed", t);
    }
  }

  /**
   * Periodic scan cadence (0.9.5). When LINE's native folders carry our categories
   * there is no overlay strip to position, so the scan only re-checks page/strip
   * state and can run every 2.5s; tab taps still re-scan event-driven via
   * {@link #requestScanSoon()}. The overlay-strip fallback keeps the faster
   * 700ms/1s cadence so the strip appears/tracks promptly. Note the cadence is
   * re-evaluated after each scan, so a native->overlay transition is picked up
   * within one (slow) interval at worst.
   */
  // 1.0.2 performance guard: slow periodic scans under memory pressure.
  private static volatile boolean guardThrottled;

  static void setGuardThrottled(boolean throttled) {
    guardThrottled = throttled;
  }

  private static long periodicDelayMs() {
    if (guardThrottled) return 10_000;
    if (enabled && NativeFolders.isActive()) return 2500;
    // Categories off: no strip to position, the scan only re-checks which
    // page is showing for the per-page falling toggles. Tab taps force an
    // immediate probe (requestScanSoon) and resume scans at 300/1200ms, so
    // once the page is known the periodic backstop can also run at 2.5s.
    // While the page is still unknown keep the fast cadence to discover it.
    if (!enabled && currentPage != EffectSettings.PAGE_UNKNOWN) return 2500;
    return onChatTab ? 1000 : 700;
  }

  private static void stopPeriodic() {
    if (periodic != null) {
      handler.removeCallbacks(periodic);
      periodic = null;
    }
  }

  static synchronized void detach(Activity activity) {
    if (activity != null && activityRef.get() != null && activityRef.get() != activity) return;
    try {
      dismissCurrentDialog();
      stopPeriodic();
      // No scan work may outlive detach (pause): drop pending tab-tap and
      // deferred scans so they cannot fire against a paused/destroyed page.
      handler.removeCallbacks(scanSoonRunnable);
      forceProbeOnNextScan = false;
      if (container != null && container.getParent() instanceof ViewGroup) {
        ((ViewGroup) container.getParent()).removeView(container);
      }
      // 1.6.1: sweep any duplicate tagged container left in this decor.
      if (activity != null && activity.getWindow() != null) {
        View decor = activity.getWindow().peekDecorView();
        if (decor instanceof ViewGroup) {
          ViewGroup root = (ViewGroup) decor;
          for (int i = root.getChildCount() - 1; i >= 0; i--) {
            View child = root.getChildAt(i);
            if (CONTAINER_TAG.equals(child.getTag())) root.removeView(child);
          }
        }
      }
    } catch (Throwable t) {
      Log.w(TAG, "ChatFolders detach failed", t);
    } finally {
      container = null;
      stripScroll = null;
      strip = null;
      onChatTab = false;
      lastSignature = null;
      lastSignals = null;
      selectedCategoryId = null;
      pendingChatRefresh = null;
      if (activityRef.get() == activity) activityRef = new WeakReference<>(null);
    }
  }

  // ---- scanning ----------------------------------------------------------

  private static final class TextItem {
    final View view;
    final String text;
    final Rect rect;
    final boolean selected;

    TextItem(View view, String text, Rect rect, boolean selected) {
      this.view = view;
      this.text = text;
      this.rect = rect;
      this.selected = selected;
    }
  }

  private static final class Signals {
    boolean chatTab;
    boolean mainTabs;
    boolean friendsSelected;
    boolean folderFound;
    Rect folderRow; // union of native folder chip rects
    int folderRight; // right edge of rightmost visible native chip
    int searchBottom;
    int headerBottom;
  }

  // Coalesces deferred scans: during the return-cover window the periodic
  // timer, attach and updateSettings can each ask for a scan; without this
  // they pile up and all fire back-to-back when the window ends.
  private static boolean deferredScanPending;

  private static synchronized void scan() {
    PerfDiag.countScan();
    if (Animations.shouldDeferReturnWork()) {
      if (!deferredScanPending) {
        deferredScanPending = true;
        handler.postDelayed(
            () -> {
              deferredScanPending = false;
              scan();
            },
            Animations.returnWorkDeferDelayMs() + 50);
      }
      return;
    }
    Activity activity = activityRef.get();
    if (activity == null || activity.isFinishing() || activity.isDestroyed()
        || container == null) return;
    long now = System.currentTimeMillis();
    try {
      View decor = activity.getWindow().getDecorView();
      if (!(decor instanceof ViewGroup)) return;
      ViewGroup root = (ViewGroup) decor;
      if (root.getWidth() == 0 || root.getHeight() == 0) return;
      if (container.getParent() == root
          && root.getChildAt(root.getChildCount() - 1) != container) {
        container.bringToFront();
      }
      int[] decorLocation = new int[2];
      decor.getLocationOnScreen(decorLocation);

      // Cheap pass: view-tree texts only. Positive evidence of the 好友 sub-tab hides us at
      // once; absence of signals proves nothing (Compose texts are semantics-only — requiring
      // them here was 0.3.3's bug), so unknown screens get a budgeted probe every 2.5s.
      List<TextItem> viewTexts = new ArrayList<>();
      collectTextItems(root, decorLocation, viewTexts, 300, new int[1]);
      Signals cheap = computeSignals(activity, root, viewTexts);
      int cheapPage = pageFromTexts(activity, viewTexts, cheap);
      boolean nativeActive = NativeFolders.isActive();
      // A tab tap (requestScanSoon) forces one immediate probe decision, so the
      // 2.5s native-mode throttles below never delay page/strip detection after
      // the user actually switches tabs. Forcing only applies where a probe
      // could help: overlay strip (not native) and unknown page.
      boolean forced = forceProbeOnNextScan;
      forceProbeOnNextScan = false;
      boolean stripNeedsProbe = enabled && !nativeActive
          && !cheap.friendsSelected
          && (forced || onChatTab || cheap.chatTab || now - lastProbeAt >= 2500);
      // Page probe (a11y semantics scan) throttles with the periodic cadence:
      // 900ms in overlay mode, 2.5s while native folders are active (0.9.5)
      // or categories are off (page-only detection; tab taps force a probe).
      long pageProbeIntervalMs =
          (enabled && nativeActive)
                  || (!enabled && currentPage != EffectSettings.PAGE_UNKNOWN)
              ? 2500 : 900;
      boolean pageNeedsProbe = cheapPage == EffectSettings.PAGE_UNKNOWN
          && (forced || now - lastPageProbeAt >= pageProbeIntervalMs);
      if (!stripNeedsProbe && !pageNeedsProbe) {
        reportPage(activity, cheapPage);
        if (!enabled || cheap.friendsSelected || nativeActive) {
          if (cheap.friendsSelected) {
            onChatTab = false;
            dismissCurrentDialog();
          }
          if (nativeActive && enabled) onChatTab = true;
          hideStrip();
        } else if (!onChatTab && !cheap.chatTab) {
          hideStrip();
        }
        return;
      }
      lastProbeAt = now;
      lastPageProbeAt = now;
      scanDeadlineNanos = System.nanoTime() + SCAN_BUDGET_NANOS;
      List<TextItem> collected = new ArrayList<>(viewTexts);
      A11yStats stats = new A11yStats();
      collectA11yTexts(root, decorLocation, collected, stats);
      List<TextItem> texts = dedupeTexts(collected);
      Signals signals = computeSignals(activity, root, texts);
      if (cheap.chatTab) signals.chatTab = true;
      int page = pageFromTexts(activity, texts, signals);
      reportPage(activity, page != EffectSettings.PAGE_UNKNOWN ? page : cheapPage);
      if (!enabled || NativeFolders.isActive()) {
        if (nativeActive && enabled) onChatTab = true;
        hideStrip();
        return;
      }

      if (!signals.chatTab) {
        onChatTab = false;
        hideStrip();
        dismissCurrentDialog();
        logState("notChatTab texts=" + texts.size() + " aborted=" + stats.aborted);
        return;
      }
      boolean wasOnChatTab = onChatTab;
      onChatTab = true;
      if (!wasOnChatTab) exportChatListAsync(activity, false);
      if (stats.aborted && stripScroll.getVisibility() == View.VISIBLE) {
        return; // partial data: keep current strip rather than repositioning wrongly
      }
      bindStrip(activity, root, signals, texts.size());
    } catch (Throwable t) {
      Log.e(TAG, "ChatFolders scan failed", t);
    }
  }

  private static void hideStrip() {
    if (stripScroll != null) stripScroll.setVisibility(View.GONE);
    lastSignature = null;
  }

  private static void logState(String state) {
    if (!state.equals(lastLoggedState)) {
      lastLoggedState = state;
      Log.i(TAG, "ChatFolders " + state);
    }
  }

  private static Signals computeSignals(Activity activity, ViewGroup root, List<TextItem> texts) {
    Signals signals = new Signals();
    int width = Math.max(1, root.getWidth());
    int height = Math.max(1, root.getHeight());
    boolean headerChat = false;
    boolean headerFriends = false;
    boolean chatPillSelected = false;
    boolean friendsPillSelected = false;
    boolean search = false;
    Set<String> bottomLabels = new HashSet<>();
    List<TextItem> folderCandidates = new ArrayList<>();
    TextItem allChip = null;

    for (TextItem item : texts) {
      Rect rect = item.rect;
      if (rect.width() <= 0 || rect.height() <= 0) continue;
      String text = item.text;
      boolean nearTop = rect.top < height * 0.20f;
      boolean leftSide = rect.left < width * 0.55f;
      if (nearTop && leftSide && text.startsWith("聊天")) {
        headerChat = true;
        signals.headerBottom = Math.max(signals.headerBottom, rect.bottom);
        if (item.selected || hasPillBackground(activity, item.view, width)) {
          chatPillSelected = true;
        }
      } else if (nearTop && leftSide && "好友".equals(text) && rect.top < height * 0.14f) {
        headerFriends = true;
        signals.headerBottom = Math.max(signals.headerBottom, rect.bottom);
        if (item.selected || hasPillBackground(activity, item.view, width)) {
          friendsPillSelected = true;
        }
      }
      if (rect.top < height * 0.32f && "搜尋".equals(text)) {
        search = true;
        signals.searchBottom = Math.max(signals.searchBottom, rect.bottom);
      }
      if (rect.top >= height * 0.08f && rect.top < height * 0.40f && isNativeFolder(text)) {
        folderCandidates.add(item);
        if ("全部".equals(text)) allChip = item;
      }
      if (rect.top > height * 0.82f && BOTTOM_TAB_LABELS.contains(text)) {
        bottomLabels.add(text);
      }
    }

    signals.mainTabs = bottomLabels.size() >= 3;
    if (allChip != null) {
      int centerY = (allChip.rect.top + allChip.rect.bottom) / 2;
      Rect union = new Rect(allChip.rect);
      int count = 0;
      for (TextItem item : folderCandidates) {
        int cy = (item.rect.top + item.rect.bottom) / 2;
        if (Math.abs(cy - centerY) <= dp(activity, 14)) {
          union.union(item.rect);
          signals.folderRight = Math.max(signals.folderRight, item.rect.right);
          count++;
        }
      }
      if (count >= 2) {
        signals.folderFound = true;
        signals.folderRow = union;
      }
    }
    signals.friendsSelected = friendsPillSelected && !chatPillSelected;
    if (signals.friendsSelected) {
      signals.chatTab = false;
    } else {
      signals.chatTab =
          signals.folderFound
              || chatPillSelected
              || (headerChat && search)
              || (headerChat && signals.mainTabs);
    }
    return signals;
  }

  private static boolean isNativeFolder(String text) {
    for (String folder : NATIVE_FOLDERS) if (folder.equals(text)) return true;
    return false;
  }

  private static boolean hasPillBackground(Activity activity, View view, int rootWidth) {
    View current = view;
    for (int depth = 0; current != null && depth < 4; depth++) {
      if (current.isSelected() || current.isActivated()) return true;
      if (current.getBackground() != null
          && current.getWidth() >= dp(activity, 36)
          && current.getWidth() < rootWidth * 0.45f
          && current.getHeight() >= dp(activity, 24)
          && current.getHeight() <= dp(activity, 76)) {
        return true;
      }
      current = current.getParent() instanceof View ? (View) current.getParent() : null;
    }
    return false;
  }

  // ---- chip strip --------------------------------------------------------

  private static void bindStrip(Activity activity, ViewGroup root, Signals signals, int texts) {
    lastSignals = signals;
    lastTextsCount = texts;
    int width = root.getWidth();
    boolean dark = isDark(activity, root);
    String signature =
        (configJson == null ? "" : configJson.hashCode())
            + "|"
            + selectedCategoryId
            + "|"
            + signals.folderFound
            + "|"
            + (signals.folderRow == null ? "" : signals.folderRow.toShortString())
            + "|"
            + signals.searchBottom
            + "|"
            + dark
            + "|"
            + width
            + "|"
            + showUnreadFolder
            + "|"
            + chatCache.size();
    if (signature.equals(lastSignature) && stripScroll.getVisibility() == View.VISIBLE) return;
    lastSignature = signature;

    strip.removeAllViews();
    if (!signals.folderFound) {
      // Labs folder row not found: our strip still works below the search bar, with a hint
      // chip explaining how to enable the native row we normally piggyback on.
      strip.addView(hintChip(activity, dark));
    }
    if (showUnreadFolder) strip.addView(dynamicChip(activity, dark));
    for (Categories.Category category : config.categories) {
      strip.addView(categoryChip(activity, category, dark));
    }
    strip.addView(editChip(activity, dark));

    int stripHeight = dp(activity, 40);
    int top;
    int left;
    if (signals.folderFound && signals.folderRow != null) {
      int centerY = (signals.folderRow.top + signals.folderRow.bottom) / 2;
      stripHeight = Math.max(dp(activity, 36), signals.folderRow.height() + dp(activity, 14));
      top = centerY - stripHeight / 2;
      left = Math.max(signals.folderRight + dp(activity, 10), (int) (width * 0.42f));
      if (width - left < dp(activity, 110)) left = (int) (width * 0.45f);
    } else {
      int anchor = signals.searchBottom > 0 ? signals.searchBottom : signals.headerBottom;
      top = anchor + dp(activity, 4);
      left = dp(activity, 12);
    }
    FrameLayout.LayoutParams params =
        new FrameLayout.LayoutParams(width - left - dp(activity, 8), stripHeight);
    params.leftMargin = left;
    params.topMargin = Math.max(0, top);
    stripScroll.setLayoutParams(params);
    stripScroll.setVisibility(View.VISIBLE);
    logState(
        "chatTab folder=" + signals.folderFound + " texts=" + texts + " cats="
            + config.categories.size());
  }

  private static TextView categoryChip(
      Activity activity, Categories.Category category, boolean dark) {
    TextView chip = baseChip(activity, category.name, dark);
    boolean selected = category.id.equals(selectedCategoryId);
    if (selected) {
      // Native-like selected state while this category's panel/management is open.
      GradientDrawable bg = new GradientDrawable();
      bg.setCornerRadius(dp(activity, 20));
      bg.setColor(category.color);
      chip.setBackground(bg);
      chip.setTextColor(Color.WHITE);
    } else {
      GradientDrawable dot = new GradientDrawable();
      dot.setShape(GradientDrawable.OVAL);
      dot.setColor(category.color);
      int dotSize = dp(activity, 9);
      dot.setBounds(0, 0, dotSize, dotSize);
      chip.setCompoundDrawables(dot, null, null, null);
      chip.setCompoundDrawablePadding(dp(activity, 6));
    }
    chip.setOnClickListener(view -> showCategoryPanel(activity, category));
    chip.setOnLongClickListener(
        view -> {
          showManagement(activity, category.id);
          return true;
        });
    return chip;
  }

  private static TextView dynamicChip(Activity activity, boolean dark) {
    int count = 0;
    for (Categories.ChatInfo chat : chatCache) {
      if (chat.unread > 0) count++;
    }
    TextView chip = baseChip(activity, "未讀 " + count, dark);
    chip.setOnClickListener(view -> showDynamicPanel(activity));
    return chip;
  }

  private static void showDynamicPanel(Activity activity) {
    try {
      boolean dark = isDarkNow(activity);
      List<Categories.ChatInfo> chats = new ArrayList<>();
      for (Categories.ChatInfo chat : chatCache) {
        if (chat.unread > 0) chats.add(chat);
      }
      chats.sort(Comparator.comparingLong((Categories.ChatInfo c) -> c.lastTime).reversed());
      LinearLayout column = sheetColumn(activity, dark);
      LinearLayout header = new LinearLayout(activity);
      header.setOrientation(LinearLayout.HORIZONTAL);
      header.setGravity(Gravity.CENTER_VERTICAL);
      TextView title = sheetTextView(activity,
          "未讀（" + chats.size() + "）", 18, sheetText(dark), true);
      header.addView(title,
          new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
      header.addView(sheetButton(activity, "✕", dark, view -> dismissCurrentDialog()));
      column.addView(header);
      if (chats.isEmpty()) {
        TextView empty = sheetTextView(activity,
            "目前沒有未讀聊天。",
            15, sheetSubText(dark), false);
        empty.setPadding(0, dp(activity, 16), 0, dp(activity, 16));
        column.addView(empty);
      } else {
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        for (Categories.ChatInfo chat : chats) {
          list.addView(panelRow(activity, chat, dark, () -> {
            dialogTransition = true;
            dismissCurrentDialog();
            dialogTransition = false;
            openChat(activity, chat);
          }));
        }
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(list);
        column.addView(scroll, sheetScrollParams(activity));
      }
      showSheet(activity, column);
      refreshChatCacheAsync(activity, null);
    } catch (Throwable t) {
      Log.e(TAG, "dynamic panel failed", t);
    }
  }

  private static TextView editChip(Activity activity, boolean dark) {
    TextView chip = baseChip(activity, "✎ 編輯", dark);
    chip.setOnClickListener(view -> showManagement(activity, null));
    return chip;
  }

  private static TextView hintChip(Activity activity, boolean dark) {
    TextView chip = baseChip(activity, "開啟 Labs 分類", dark);
    chip.setOnClickListener(
        view -> {
          try {
            new AlertDialog.Builder(activity)
                .setTitle("LINE Labs 聊天室分類")
                .setMessage(
                    "到 LINE「主頁 → 設定（齒輪）→ LINE Labs」，開啟「聊天室分類」，"
                        + "自訂分類就會接在原生分類列（全部／好友／官方帳號）後面。"
                        + "\n\n分類與聊天指派可以直接在 LINE 裡編輯（點「編輯」chip 或長按分類），"
                        + "也可以在 Sakura App 裡設定，兩邊會自動同步。")
                .setPositiveButton("知道了", null)
                .show();
          } catch (Throwable t) {
            Log.w(TAG, "hint dialog failed", t);
          }
        });
    return chip;
  }

  private static TextView baseChip(Activity activity, String label, boolean dark) {
    TextView chip = new TextView(activity);
    chip.setText(label);
    chip.setTextSize(14);
    chip.setSingleLine(true);
    chip.setGravity(Gravity.CENTER);
    chip.setPadding(dp(activity, 14), dp(activity, 7), dp(activity, 14), dp(activity, 7));
    GradientDrawable bg = new GradientDrawable();
    bg.setCornerRadius(dp(activity, 20));
    bg.setColor(dark ? Color.rgb(44, 44, 46) : Color.rgb(242, 242, 242));
    bg.setStroke(dp(activity, 1), dark ? Color.rgb(70, 70, 74) : Color.rgb(220, 220, 220));
    chip.setBackground(bg);
    chip.setTextColor(dark ? Color.WHITE : Color.rgb(30, 30, 30));
    LinearLayout.LayoutParams params =
        new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    params.setMargins(dp(activity, 4), 0, dp(activity, 4), 0);
    params.gravity = Gravity.CENTER_VERTICAL;
    chip.setLayoutParams(params);
    chip.setClickable(true);
    return chip;
  }

  private static boolean isDark(Activity activity, ViewGroup root) {
    try {
      Drawable bg = activity.getWindow().getDecorView().getBackground();
      if (bg instanceof ColorDrawable) {
        int color = ((ColorDrawable) bg).getColor();
        double luminance =
            (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color))
                / 255.0;
        if (Color.alpha(color) > 200) return luminance < 0.5;
      }
    } catch (Throwable ignored) {
      // fall through to uiMode
    }
    int night =
        activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
    return night == Configuration.UI_MODE_NIGHT_YES;
  }

  // ---- dialogs: category panel + in-LINE management (0.4.1) --------------

  private static boolean isDarkNow(Activity activity) {
    View decor = activity.getWindow().getDecorView();
    return decor instanceof ViewGroup && isDark(activity, (ViewGroup) decor);
  }

  // Material3 sakura palette for in-LINE sheets (0.8.3), matching the settings app.
  // 0.8.4: Material You dynamic color when enabled, else sakura palette.
  private static volatile boolean materialYou;
  private static volatile int accentColor;
  private static volatile boolean amoled;
  private static volatile android.content.Context sheetContext;

  private static ThemeColors sheetTheme(boolean dark) {
    android.content.Context ctx = sheetContext;
    if (ctx == null) return null;
    return ThemeColors.resolve(ctx, materialYou, dark, accentColor, amoled);
  }

  private static int sheetBg(boolean dark) {
    ThemeColors t = sheetTheme(dark);
    return t != null ? ThemeColors.withAlpha(t.surface, t.amoled ? 255 : dark ? 238 : 246)
        : dark ? Color.rgb(38, 29, 35) : Color.WHITE;
  }

  private static int sheetCardBg(boolean dark) {
    ThemeColors t = sheetTheme(dark);
    return t != null ? ThemeColors.withAlpha(t.surfaceVariant, dark ? 215 : 225)
        : dark ? Color.rgb(54, 42, 50) : Color.rgb(252, 235, 241);
  }

  private static int sheetOutline(boolean dark) {
    ThemeColors t = sheetTheme(dark);
    return t != null ? t.glassEdge()
        : dark ? Color.rgb(84, 64, 76) : Color.rgb(236, 208, 219);
  }

  private static int sheetAccent(boolean dark) {
    ThemeColors t = sheetTheme(dark);
    return t != null ? t.accent
        : dark ? Color.rgb(255, 177, 205) : Color.rgb(194, 52, 106);
  }

  private static int sheetText(boolean dark) {
    ThemeColors t = sheetTheme(dark);
    return t != null ? t.text
        : dark ? Color.rgb(240, 225, 232) : Color.rgb(66, 42, 52);
  }

  private static int sheetSubText(boolean dark) {
    ThemeColors t = sheetTheme(dark);
    return t != null ? t.muted
        : dark ? Color.rgb(196, 172, 185) : Color.rgb(125, 96, 108);
  }

  /** Rounded card background for sheet list rows. */
  private static GradientDrawable sheetRowBg(Activity activity, boolean dark, boolean highlighted) {
    GradientDrawable bg = new GradientDrawable();
    bg.setCornerRadius(dp(activity, 18));
    ThemeColors theme = sheetTheme(dark);
    bg.setColor(highlighted
        ? (theme != null ? ThemeColors.withAlpha(theme.primaryContainer, 225)
            : dark ? Color.rgb(122, 47, 83) : Color.rgb(255, 217, 231))
        : sheetCardBg(dark));
    bg.setStroke(dp(activity, 1), highlighted ? sheetAccent(dark) : sheetOutline(dark));
    return bg;
  }

  private static LinearLayout.LayoutParams sheetRowParams(Activity activity) {
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    params.topMargin = dp(activity, 8);
    return params;
  }

  /** Press scale animation for sheet rows/buttons; observe-only. */
  private static void addSheetPressAnimation(View view, float pressedScale) {
    view.setOnTouchListener((v, event) -> {
      switch (event.getActionMasked()) {
        case android.view.MotionEvent.ACTION_DOWN:
          v.animate().scaleX(pressedScale).scaleY(pressedScale).setDuration(90).start();
          break;
        case android.view.MotionEvent.ACTION_UP:
        case android.view.MotionEvent.ACTION_CANCEL:
          v.animate().scaleX(1f).scaleY(1f).setDuration(220)
              .setInterpolator(Motion.press()).start();
          break;
        default:
          break;
      }
      return false;
    });
  }

  private static LinearLayout sheetColumn(Activity activity, boolean dark) {
    LinearLayout column = new LinearLayout(activity);
    column.setOrientation(LinearLayout.VERTICAL);
    column.setPadding(dp(activity, 18), dp(activity, 16), dp(activity, 18), dp(activity, 16));
    GradientDrawable bg = new GradientDrawable();
    bg.setCornerRadius(dp(activity, 28));
    bg.setColor(sheetBg(dark));
    bg.setStroke(dp(activity, 1), sheetOutline(dark));
    column.setBackground(bg);
    return column;
  }

  private static TextView sheetTextView(
      Activity activity, String text, int sizeSp, int color, boolean bold) {
    TextView view = new TextView(activity);
    view.setText(text);
    view.setTextSize(sizeSp);
    view.setTextColor(color);
    if (bold) view.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
    return view;
  }

  private static TextView sheetButton(
      Activity activity, String label, boolean dark, View.OnClickListener listener) {
    TextView button = new TextView(activity);
    button.setText(label);
    button.setTextSize(14);
    button.setGravity(Gravity.CENTER);
    button.setPadding(dp(activity, 16), dp(activity, 10), dp(activity, 16), dp(activity, 10));
    GradientDrawable bg = new GradientDrawable();
    bg.setCornerRadius(dp(activity, 999));
    bg.setColor(sheetCardBg(dark));
    bg.setStroke(dp(activity, 1), sheetOutline(dark));
    button.setBackground(bg);
    button.setTextColor(sheetAccent(dark));
    button.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
    button.setClickable(true);
    button.setOnClickListener(listener);
    addSheetPressAnimation(button, 0.94f);
    LinearLayout.LayoutParams params =
        new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    params.setMargins(dp(activity, 4), 0, dp(activity, 4), 0);
    button.setLayoutParams(params);
    return button;
  }

  private static View colorDot(Activity activity, int color, int sizeDp) {
    View dot = new View(activity);
    GradientDrawable bg = new GradientDrawable();
    bg.setShape(GradientDrawable.OVAL);
    bg.setColor(color);
    bg.setStroke(dp(activity, 1), Color.argb(160, 255, 255, 255));
    dot.setBackground(bg);
    LinearLayout.LayoutParams params =
        new LinearLayout.LayoutParams(dp(activity, sizeDp), dp(activity, sizeDp));
    params.setMargins(0, 0, dp(activity, 10), 0);
    params.gravity = Gravity.CENTER_VERTICAL;
    dot.setLayoutParams(params);
    return dot;
  }

  /**
   * Shows content in the one tracked sheet dialog, replacing any current panel/management
   * dialog. Dismissing it (back, outside tap, tab switch, activity pause) clears the selected
   * chip state; swapping content inside the same dialog does not.
   */
  private static Dialog showSheet(Activity activity, View content) {
    Dialog existing = currentDialog.get();
    if (existing != null && existing.isShowing()) {
      existing.setContentView(content);
      return existing;
    }
    Dialog dialog = new Dialog(activity);
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
    dialog.setContentView(content);
    Window window = dialog.getWindow();
    if (window != null) {
      window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
      int width = (int) (activity.getResources().getDisplayMetrics().widthPixels * 0.92f);
      window.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
    }
    dialog.setOnDismissListener(
        d -> {
          if (currentDialog.get() == dialog) currentDialog = new WeakReference<>(null);
          pendingChatRefresh = null;
          if (!dialogTransition) {
            selectedCategoryId = null;
            Activity current = activityRef.get();
            if (current != null && !current.isFinishing()) refreshStrip(current);
          }
        });
    currentDialog = new WeakReference<>(dialog);
    dialog.show();
    return dialog;
  }

  private static void dismissCurrentDialog() {
    try {
      Dialog dialog = currentDialog.get();
      if (dialog != null && dialog.isShowing()) dialog.dismiss();
    } catch (Throwable t) {
      Log.w(TAG, "dismiss dialog failed", t);
    }
  }

  private static void showCategoryPanel(Activity activity, Categories.Category category) {
    try {
      selectedCategoryId = category.id;
      refreshStrip(activity);
      boolean dark = isDarkNow(activity);
      List<String> ids = config.chatIdsIn(category.id);
      Map<String, Categories.ChatInfo> byId = new HashMap<>();
      for (Categories.ChatInfo chat : chatCache) byId.put(chat.id, chat);
      List<Categories.ChatInfo> chats = new ArrayList<>();
      for (String id : ids) {
        Categories.ChatInfo info = byId.get(id);
        chats.add(info != null ? info : new Categories.ChatInfo(id, id, "", 0, 0));
      }
      chats.sort(
          Comparator.comparingLong((Categories.ChatInfo c) -> c.lastTime)
              .reversed()
              .thenComparing(c -> c.name));

      LinearLayout column = sheetColumn(activity, dark);
      LinearLayout header = new LinearLayout(activity);
      header.setOrientation(LinearLayout.HORIZONTAL);
      header.setGravity(Gravity.CENTER_VERTICAL);
      header.addView(colorDot(activity, category.color, 12));
      TextView title =
          sheetTextView(
              activity, category.name + "（" + chats.size() + "）", 18, sheetText(dark), true);
      header.addView(
          title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
      header.addView(
          sheetButton(activity, "編輯分類", dark, view -> showAssign(activity, category)));
      header.addView(
          sheetButton(activity, "✕", dark, view -> dismissCurrentDialog()));
      column.addView(header);

      if (chats.isEmpty()) {
        TextView empty =
            sheetTextView(
                activity, "這個分類還沒有聊天，點「編輯分類」勾選要放進來的聊天。", 15, sheetSubText(dark), false);
        empty.setPadding(0, dp(activity, 16), 0, dp(activity, 16));
        column.addView(empty);
        LinearLayout actions = new LinearLayout(activity);
        actions.setGravity(Gravity.END);
        actions.addView(
            sheetButton(activity, "編輯分類", dark, view -> showAssign(activity, category)));
        column.addView(actions);
      } else {
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        for (Categories.ChatInfo chat : chats) {
          list.addView(
              panelRow(
                  activity,
                  chat,
                  dark,
                  () -> {
                    dialogTransition = true;
                    dismissCurrentDialog();
                    dialogTransition = false;
                    selectedCategoryId = null;
                    openChat(activity, chat);
                  }));
        }
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(list);
        column.addView(scroll, sheetScrollParams(activity));
      }
      showSheet(activity, column);
      refreshChatCacheAsync(activity, null);
    } catch (Throwable t) {
      Log.e(TAG, "category panel failed", t);
    }
  }

  private static LinearLayout.LayoutParams sheetScrollParams(Activity activity) {
    int maxHeight = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.62f);
    LinearLayout.LayoutParams params =
        new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxHeight);
    params.topMargin = dp(activity, 8);
    return params;
  }

  private static View panelRow(
      Activity activity, Categories.ChatInfo chat, boolean dark, Runnable onClick) {
    LinearLayout row = new LinearLayout(activity);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 12));
    row.setMinimumHeight(dp(activity, 60));
    row.setBackground(sheetRowBg(activity, dark, false));
    row.setLayoutParams(sheetRowParams(activity));
    row.setClickable(true);
    row.setOnClickListener(view -> onClick.run());
    addSheetPressAnimation(row, 0.98f);

    LinearLayout texts = new LinearLayout(activity);
    texts.setOrientation(LinearLayout.VERTICAL);
    texts.addView(sheetTextView(activity, chat.name, 16, sheetText(dark), false));
    if (chat.type != null && !chat.type.isEmpty()) {
      texts.addView(sheetTextView(activity, chat.type, 12, sheetSubText(dark), false));
    }
    row.addView(
        texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    if (chat.unread > 0) {
      TextView badge = new TextView(activity);
      badge.setText(String.valueOf(chat.unread));
      badge.setTextSize(12);
      badge.setTextColor(Color.WHITE);
      badge.setGravity(Gravity.CENTER);
      badge.setPadding(dp(activity, 8), dp(activity, 2), dp(activity, 8), dp(activity, 2));
      GradientDrawable bg = new GradientDrawable();
      bg.setCornerRadius(dp(activity, 12));
      bg.setColor(Color.rgb(6, 199, 85));
      badge.setBackground(bg);
      row.addView(badge);
    }
    return row;
  }

  /** Native "✎ 編輯" folder selected in LINE's own folder row (0.5.1 native merge). */
  static void openManagementFromNative() {
    Activity activity = activityRef.get();
    if (activity == null || activity.isFinishing()) return;
    activity.runOnUiThread(() -> showManagement(activity, null));
  }

  /**
   * Opens a chat by id through the proven 0.4.1 launch path. Used by NativeFolders'
   * click interception (0.5.3): taps inside custom native folders bypass LINE's own
   * click handler entirely, because that path (or its async consumers) crashes on
   * unknown custom folder ids.
   */
  static void openChatById(String chatId) {
    Activity activity = activityRef.get();
    if (activity == null || activity.isFinishing() || chatId == null) return;
    activity.runOnUiThread(() -> {
      if (openViaChatHistoryRequest(activity, chatId)) return;
      try {
        Intent intent = new Intent();
        intent.setClassName(
            EffectSettings.LINE_PACKAGE, "jp.naver.line.android.activity.main.MainActivity");
        intent.putExtra("chatId", chatId);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        activity.startActivity(intent);
      } catch (Throwable t) {
        Log.w(TAG, "openChatById failed", t);
        try {
          Toast.makeText(activity, "無法開啟聊天室，請從「全部」分類點開", Toast.LENGTH_SHORT)
              .show();
        } catch (Throwable ignored) {
          // toast is best-effort
        }
      }
    });
  }

  /** Minimal replacement for LINE's long-press menu inside custom native folders (0.5.3). */
  static void showCustomChatMenu(String chatId) {
    Activity activity = activityRef.get();
    if (activity == null || activity.isFinishing()) return;
    activity.runOnUiThread(() -> {
      try {
        CharSequence[] items = {"開啟聊天室", "編輯分類"};
        new AlertDialog.Builder(activity)
            .setItems(items, (dialog, which) -> {
              if (which == 0) {
                if (chatId != null) openChatById(chatId);
              } else {
                showManagement(activity, null);
              }
            })
            .show();
      } catch (Throwable t) {
        Log.w(TAG, "showCustomChatMenu failed", t);
      }
    });
  }

  // ---- in-LINE category management ---------------------------------------

  /** Category list: tap a category to assign chats, or add/rename/delete right here. */
  private static void showManagement(Activity activity, String focusCategoryId) {
    try {
      if (focusCategoryId != null) selectedCategoryId = focusCategoryId;
      refreshStrip(activity);
      boolean dark = isDarkNow(activity);
      LinearLayout column = sheetColumn(activity, dark);

      LinearLayout header = new LinearLayout(activity);
      header.setOrientation(LinearLayout.HORIZONTAL);
      header.setGravity(Gravity.CENTER_VERTICAL);
      TextView title = sheetTextView(activity, "自訂分類", 18, sheetText(dark), true);
      header.addView(
          title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
      header.addView(
          sheetButton(
              activity, "＋ 新增分類", dark, view -> promptCategoryName(activity, null, dark)));
      header.addView(sheetButton(activity, "✕", dark, view -> dismissCurrentDialog()));
      column.addView(header);

      TextView hint =
          sheetTextView(
              activity, "點分類勾選聊天；改動會即時生效並同步到 Sakura App。", 13, sheetSubText(dark), false);
      hint.setPadding(0, dp(activity, 6), 0, dp(activity, 6));
      column.addView(hint);

      LinearLayout list = new LinearLayout(activity);
      list.setOrientation(LinearLayout.VERTICAL);
      for (Categories.Category category : config.categories) {
        list.addView(managementRow(activity, category, dark));
      }
      ScrollView scroll = new ScrollView(activity);
      scroll.addView(list);
      column.addView(scroll, sheetScrollParams(activity));
      showSheet(activity, column);
      refreshChatCacheAsync(activity, null);
    } catch (Throwable t) {
      Log.e(TAG, "management failed", t);
    }
  }

  private static View managementRow(
      Activity activity, Categories.Category category, boolean dark) {
    LinearLayout row = new LinearLayout(activity);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 10), dp(activity, 12));
    row.setMinimumHeight(dp(activity, 64));
    row.setBackground(sheetRowBg(activity, dark, category.id.equals(selectedCategoryId)));
    row.setLayoutParams(sheetRowParams(activity));
    row.setClickable(true);
    row.setOnClickListener(view -> showAssign(activity, category));
    addSheetPressAnimation(row, 0.98f);
    row.addView(colorDot(activity, category.color, 16));
    LinearLayout texts = new LinearLayout(activity);
    texts.setOrientation(LinearLayout.VERTICAL);
    texts.addView(sheetTextView(activity, category.name, 16, sheetText(dark), false));
    texts.addView(
        sheetTextView(
            activity,
            config.chatIdsIn(category.id).size() + " 個聊天",
            12,
            sheetSubText(dark),
            false));
    row.addView(
        texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    row.addView(
        sheetButton(
            activity, "✎ 改名", dark, view -> promptCategoryName(activity, category, dark)));
    row.addView(
        sheetButton(
            activity, "🗑 刪除", dark, view -> confirmDeleteCategory(activity, category, dark)));
    return row;
  }

  /** Searchable checklist of all chats for one category; check = assign/move here. */
  private static void showAssign(Activity activity, Categories.Category category) {
    try {
      selectedCategoryId = category.id;
      refreshStrip(activity);
      boolean dark = isDarkNow(activity);
      LinearLayout column = sheetColumn(activity, dark);

      LinearLayout header = new LinearLayout(activity);
      header.setOrientation(LinearLayout.HORIZONTAL);
      header.setGravity(Gravity.CENTER_VERTICAL);
      header.addView(
          sheetButton(activity, "‹", dark, view -> showManagement(activity, category.id)));
      header.addView(colorDot(activity, category.color, 12));
      TextView title = sheetTextView(activity, category.name, 18, sheetText(dark), true);
      header.addView(
          title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
      TextView count =
          sheetTextView(
              activity,
              config.chatIdsIn(category.id).size() + " 個聊天",
              13,
              sheetSubText(dark),
              false);
      header.addView(count);
      header.addView(sheetButton(activity, "✕", dark, view -> dismissCurrentDialog()));
      column.addView(header);

      EditText search = new EditText(activity);
      search.setHint("🔍 搜尋聊天名稱，勾選加入「" + category.name + "」");
      search.setSingleLine(true);
      search.setTextSize(15);
      search.setTextColor(sheetText(dark));
      search.setHintTextColor(sheetSubText(dark));
      search.setPadding(dp(activity, 18), dp(activity, 12), dp(activity, 18), dp(activity, 12));
      search.setMinimumHeight(dp(activity, 52));
      GradientDrawable searchBg = new GradientDrawable();
      searchBg.setCornerRadius(dp(activity, 999));
      searchBg.setColor(sheetCardBg(dark));
      searchBg.setStroke(dp(activity, 1), sheetOutline(dark));
      search.setBackground(searchBg);
      LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
          LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
      searchParams.topMargin = dp(activity, 10);
      search.setLayoutParams(searchParams);
      column.addView(search);

      LinearLayout list = new LinearLayout(activity);
      list.setOrientation(LinearLayout.VERTICAL);
      ScrollView scroll = new ScrollView(activity);
      scroll.addView(list);
      column.addView(scroll, sheetScrollParams(activity));

      Runnable rebuild =
          () -> {
            list.removeAllViews();
            String query = search.getText().toString().trim().toLowerCase();
            List<Categories.ChatInfo> chats = chatCache;
            int shown = 0;
            for (Categories.ChatInfo chat : chats) {
              if (!query.isEmpty() && !chat.name.toLowerCase().contains(query)) continue;
              if (++shown > 300) break;
              list.addView(assignRow(activity, category, chat, dark, count));
            }
            if (shown == 0) {
              TextView empty =
                  sheetTextView(
                      activity,
                      chats.isEmpty() ? "正在讀取聊天清單…" : "沒有符合搜尋的聊天。",
                      14,
                      sheetSubText(dark),
                      false);
              empty.setPadding(dp(activity, 8), dp(activity, 16), dp(activity, 8), dp(activity, 16));
              list.addView(empty);
            }
          };
      search.addTextChangedListener(
          new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
              rebuild.run();
            }

            @Override
            public void afterTextChanged(Editable s) {}
          });
      rebuild.run();
      showSheet(activity, column);
      // Refresh from DB in background; rebuild in place when it lands if still open.
      pendingChatRefresh = rebuild;
      refreshChatCacheAsync(
          activity,
          () -> {
            if (pendingChatRefresh == rebuild) rebuild.run();
          });
    } catch (Throwable t) {
      Log.e(TAG, "assign failed", t);
    }
  }

  private static View assignRow(
      Activity activity,
      Categories.Category category,
      Categories.ChatInfo chat,
      boolean dark,
      TextView countView) {
    LinearLayout row = new LinearLayout(activity);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10));
    row.setMinimumHeight(dp(activity, 60));
    row.setBackground(sheetRowBg(activity, dark, config.isAssigned(chat.id, category.id)));
    row.setLayoutParams(sheetRowParams(activity));

    LinearLayout texts = new LinearLayout(activity);
    texts.setOrientation(LinearLayout.VERTICAL);
    texts.addView(sheetTextView(activity, chat.name, 16, sheetText(dark), false));
    TextView detail = sheetTextView(activity, "", 12, sheetSubText(dark), false);
    texts.addView(detail);
    Runnable refreshDetail =
        () -> {
          String text = chat.type == null ? "" : chat.type;
          int color = sheetSubText(dark);
          java.util.List<Categories.Category> memberships = config.categoriesOf(chat.id);
          if (!memberships.isEmpty()) {
            StringBuilder names = new StringBuilder();
            for (Categories.Category member : memberships) {
              if (names.length() > 0) names.append("、");
              names.append(member.name);
            }
            text += (text.isEmpty() ? "" : "・") + "在「" + names + "」";
            color = memberships.get(0).color;
          }
          detail.setText(text);
          detail.setTextColor(color);
          detail.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        };
    refreshDetail.run();

    CheckBox check = new CheckBox(activity);
    check.setButtonTintList(ColorStateList.valueOf(category.color));
    check.setChecked(config.isAssigned(chat.id, category.id));
    check.setOnCheckedChangeListener(
        (button, checked) -> {
          // Multi-category: only this membership changes.
          if (checked) config.addAssignment(chat.id, category.id);
          else config.removeAssignment(chat.id, category.id);
          persistConfigFromLine(activity);
          countView.setText(config.chatIdsIn(category.id).size() + " 個聊天");
          row.setBackground(sheetRowBg(activity, dark, checked));
          refreshDetail.run();
        });
    row.addView(check);
    row.addView(
        texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    row.setClickable(true);
    row.setOnClickListener(view -> check.setChecked(!check.isChecked()));
    addSheetPressAnimation(row, 0.985f);
    return row;
  }

  private static void promptCategoryName(
      Activity activity, Categories.Category existing, boolean dark) {
    try {
      EditText input = new EditText(activity);
      input.setSingleLine(true);
      input.setHint("分類名稱（最多 8 字）");
      input.setTextColor(sheetText(dark));
      input.setHintTextColor(sheetSubText(dark));
      input.setPadding(dp(activity, 18), dp(activity, 12), dp(activity, 18), dp(activity, 12));
      GradientDrawable inputBg = new GradientDrawable();
      inputBg.setCornerRadius(dp(activity, 999));
      inputBg.setColor(sheetCardBg(dark));
      inputBg.setStroke(dp(activity, 1), sheetOutline(dark));
      input.setBackground(inputBg);
      if (existing != null) {
        input.setText(existing.name);
        input.setSelection(existing.name.length());
      }
      new AlertDialog.Builder(activity)
          .setTitle(existing == null ? "新增分類" : "改名")
          .setView(input)
          .setNegativeButton("取消", null)
          .setPositiveButton(
              "確定",
              (dialog, which) -> {
                String name = input.getText().toString().trim();
                if (name.isEmpty()) return;
                if (name.length() > 8) name = name.substring(0, 8);
                if (existing == null) {
                  String id = "cat" + System.currentTimeMillis();
                  config.categories.add(
                      new Categories.Category(
                          id, name, Categories.customColor(config.categories.size())));
                  selectedCategoryId = id;
                } else {
                  existing.name = name;
                }
                persistConfigFromLine(activity);
                showManagement(activity, selectedCategoryId);
              })
          .show();
    } catch (Throwable t) {
      Log.w(TAG, "prompt category name failed", t);
    }
  }

  private static void confirmDeleteCategory(
      Activity activity, Categories.Category category, boolean dark) {
    try {
      if (config.categories.size() <= 1) {
        Toast.makeText(activity, "至少保留一個分類", Toast.LENGTH_SHORT).show();
        return;
      }
      new AlertDialog.Builder(activity)
          .setTitle("刪除「" + category.name + "」？")
          .setMessage("裡面的聊天指派會一併移除，聊天本身不受影響。")
          .setNegativeButton("取消", null)
          .setPositiveButton(
              "刪除",
              (dialog, which) -> {
                config.categories.remove(category);
                config.removeCategoryAssignments(category.id);
                if (category.id.equals(selectedCategoryId)) {
                  selectedCategoryId = config.categories.get(0).id;
                }
                persistConfigFromLine(activity);
                showManagement(activity, selectedCategoryId);
              })
          .show();
    } catch (Throwable t) {
      Log.w(TAG, "delete category failed", t);
    }
  }

  /**
   * Best-effort chain: LINE's own ChatHistoryRequest launch, then MainActivity+chatId extra,
   * then accessibility click on a visible row title, then a toast so failure is visible.
   */
  private static void openChat(Activity activity, Categories.ChatInfo chat) {
    if (openViaChatHistoryRequest(activity, chat.id)) return;
    try {
      Intent intent = new Intent();
      intent.setClassName(
          EffectSettings.LINE_PACKAGE, "jp.naver.line.android.activity.main.MainActivity");
      intent.putExtra("chatId", chat.id);
      intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
      activity.startActivity(intent);
      Log.i(TAG, "openChat fallback MainActivity chatId extra");
      return;
    } catch (Throwable t) {
      Log.w(TAG, "openChat MainActivity fallback failed", t);
    }
    if (clickVisibleRowTitle(activity, chat.name)) return;
    try {
      Toast.makeText(activity, "無法開啟「" + chat.name + "」，請從聊天列表點開", Toast.LENGTH_SHORT)
          .show();
    } catch (Throwable ignored) {
      // toast is best-effort
    }
  }

  private static boolean openViaChatHistoryRequest(Activity activity, String chatId) {
    try {
      ClassLoader cl = activity.getClassLoader();
      Class<?> requestCls = cl.loadClass("com.linecorp.line.chat.request.ChatHistoryRequest");
      boolean isGroup = !chatId.startsWith("u");
      Object request = null;
      // Preferred (String, boolean); some versions may only expose the 3-arg form.
      try {
        Constructor<?> ctor = requestCls.getDeclaredConstructor(String.class, boolean.class);
        ctor.setAccessible(true);
        request = ctor.newInstance(chatId, isGroup);
      } catch (Throwable ignored) {
        for (Constructor<?> ctor : requestCls.getDeclaredConstructors()) {
          Class<?>[] p = ctor.getParameterTypes();
          if (p.length == 3 && p[0] == String.class
              && (p[1] == boolean.class || p[1] == Boolean.class)) {
            ctor.setAccessible(true);
            request = ctor.newInstance(chatId, isGroup, null);
            break;
          }
        }
      }
      if (!(request instanceof Parcelable)) return false;
      Intent intent = new Intent();
      intent.setClassName(
          EffectSettings.LINE_PACKAGE,
          "jp.naver.line.android.activity.chathistory.ChatHistoryActivityLaunchActivity");
      intent.putExtra("chatHistoryRequest", (Parcelable) request);
      activity.startActivity(intent);
      Log.i(TAG, "openChat via ChatHistoryRequest");
      return true;
    } catch (Throwable t) {
      Log.w(TAG, "openChat ChatHistoryRequest failed: " + t.getMessage());
      return false;
    }
  }

  private static boolean clickVisibleRowTitle(Activity activity, String title) {
    try {
      View decor = activity.getWindow().getDecorView();
      if (!(decor instanceof ViewGroup)) return false;
      scanDeadlineNanos = System.nanoTime() + SCAN_BUDGET_NANOS;
      return clickTitleInTree((ViewGroup) decor, title, new int[1]);
    } catch (Throwable t) {
      Log.w(TAG, "openChat semantics click failed", t);
      return false;
    }
  }

  private static boolean clickTitleInTree(View view, String title, int[] visited) {
    if (view == container || ++visited[0] > 700) return false;
    if (System.nanoTime() > scanDeadlineNanos) return false;
    try {
      AccessibilityNodeProvider provider = view.getAccessibilityNodeProvider();
      if (provider != null) {
        List<AccessibilityNodeInfo> found =
            provider.findAccessibilityNodeInfosByText(
                title, AccessibilityNodeProvider.HOST_VIEW_ID);
        if (found != null) {
          for (AccessibilityNodeInfo node : found) {
            if (node == null) continue;
            boolean clicked = false;
            AccessibilityNodeInfo current = node;
            for (int depth = 0; current != null && depth < 5 && !clicked; depth++) {
              if (current.isClickable()) {
                clicked =
                    current.performAction(AccessibilityNodeInfo.ACTION_CLICK);
              }
              if (!clicked) current = current.getParent();
            }
            recycleQuietly(node);
            if (clicked) {
              Log.i(TAG, "openChat via semantics click");
              return true;
            }
          }
        }
      }
    } catch (Throwable ignored) {
      // keep searching other providers
    }
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) {
        if (clickTitleInTree(group.getChildAt(i), title, visited)) return true;
      }
    }
    return false;
  }

  // ---- chat list export (LINE DB -> settings app) ------------------------

  static void requestExport(Context context) {
    exportChatListAsync(context, true, null);
  }

  private static void exportChatListAsync(Context context, boolean force) {
    exportChatListAsync(context, force, null);
  }

  /**
   * Refreshes the in-process chat cache from LINE's DB on a background thread (management UI
   * opens with the cache, then rebuilds when fresh data lands). Also re-exports to the
   * settings app so its checklist stays in sync. {@code onDone} runs on the main thread.
   */
  private static void refreshChatCacheAsync(Activity activity, Runnable onDone) {
    exportChatListAsync(activity, true, onDone);
  }

  private static void exportChatListAsync(Context context, boolean force, Runnable onDone) {
    long defer = Animations.returnWorkDeferDelayMs();
    if (defer > 0) {
      handler.postDelayed(() -> exportChatListAsync(context, force, onDone), defer + 50);
      return;
    }
    long now = System.currentTimeMillis();
    if (exporting) {
      if (onDone != null) {
        handler.postDelayed(() -> exportChatListAsync(context, force, onDone), 800);
      }
      return;
    }
    if (!force && now - lastExportAt < 60_000) {
      if (onDone != null) handler.post(onDone);
      return;
    }
    exporting = true;
    Context appContext = context.getApplicationContext();
    new Thread(
            () -> {
              try {
                List<Categories.ChatInfo> chats = readChatsFromDb(appContext);
                if (!chats.isEmpty()) {
                  chatCache = chats;
                  lastExportAt = System.currentTimeMillis();
                  lastSignature = null;
                  NativeFolders.refresh();
                  broadcastChatList(appContext, chats);
                  Log.i(TAG, "ChatFolders exported " + chats.size() + " chats");
                }
              } catch (Throwable t) {
                Log.w(TAG, "chat list export failed", t);
              } finally {
                exporting = false;
                if (onDone != null) handler.post(onDone);
              }
            },
            "sakura-chatfolders-db")
        .start();
  }

  private static void broadcastChatList(Context context, List<Categories.ChatInfo> chats) {
    String json = Categories.chatListToJson(chats);
    int chunkSize = 40_000;
    int total = Math.max(1, (json.length() + chunkSize - 1) / chunkSize);
    String session = String.valueOf(System.currentTimeMillis());
    for (int i = 0; i < total; i++) {
      Intent intent = new Intent(Categories.ACTION_CHAT_LIST);
      intent.setClassName(
          EffectSettings.MODULE_PACKAGE, EffectSettings.MODULE_PACKAGE + ".ChatListReceiver");
      intent.putExtra("session", session);
      intent.putExtra("index", i);
      intent.putExtra("total", total);
      intent.putExtra(
          "chunk", json.substring(i * chunkSize, Math.min(json.length(), (i + 1) * chunkSize)));
      context.sendBroadcast(intent);
    }
  }

  /**
   * Reads LINE's chat table read-only, discovering optional columns (type/unread/last time) via
   * PRAGMA so schema differences degrade gracefully. 1:1 names come from the contact DB when the
   * chat row has no name. Any failure yields whatever was collected so far.
   */
  private static List<Categories.ChatInfo> readChatsFromDb(Context context) {
    Map<String, String> contactNames = readContactNames(context);
    List<Categories.ChatInfo> chats = new ArrayList<>();
    SQLiteDatabase db = null;
    Cursor cursor = null;
    try {
      File dbFile = context.getDatabasePath("naver_line");
      if (dbFile == null || !dbFile.exists()) return chats;
      db = SQLiteDatabase.openDatabase(
          dbFile.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
      Set<String> columns = tableColumns(db, "chat");
      if (!columns.contains("chat_id")) return chats;
      String unreadCol = firstPresent(columns, "unread_count", "unread_message_count",
          "badge_count", "unread");
      String lastCol = firstPresent(columns, "last_updated_time", "last_message_time",
          "updated_time", "last_created_time", "last_message_created_time");
      String nameCol = firstPresent(columns, "chat_name", "name", "title",
          "display_name", "group_name", "room_name");
      Map<String, String> groupNames = readGroupNames(db);
      StringBuilder sql = new StringBuilder("SELECT chat_id");
      sql.append(nameCol != null ? ", " + nameCol : ", NULL");
      sql.append(unreadCol != null ? ", " + unreadCol : ", 0");
      sql.append(lastCol != null ? ", " + lastCol : ", 0");
      sql.append(" FROM chat");
      cursor = db.rawQuery(sql.toString(), null);
      int byFriend = 0, byGroup = 0, byMulti = 0, byOfficial = 0, byOther = 0;
      int nameFromChat = 0, nameFromContact = 0, nameFromGroup = 0, namePlaceholder = 0;
      while (cursor.moveToNext()) {
        String id = cursor.getString(0);
        if (id == null || id.isEmpty()) continue;
        String name = cursor.getString(1);
        if (name != null && !name.trim().isEmpty()) nameFromChat++;
        if (name == null || name.trim().isEmpty()) {
          name = groupNames.get(id);
          if (name != null && !name.trim().isEmpty()) nameFromGroup++;
        }
        if (name == null || name.trim().isEmpty()) {
          name = contactNames.get(id);
          if (name != null && !name.trim().isEmpty()) nameFromContact++;
        }
        String type = typeLabel(id);
        if (name == null || name.trim().isEmpty()) {
          // 0.8.2: never drop a chat for missing name (groups have no contact row);
          // placeholder keeps it assignable, native filtering keys on chat_id anyway.
          name = type + "聊天…" + id.substring(Math.max(0, id.length() - 4));
          namePlaceholder++;
        }
        if ("群組".equals(type)) byGroup++;
        else if ("多人聊天".equals(type)) byMulti++;
        else if ("官方帳號".equals(type)) byOfficial++;
        else if ("好友".equals(type)) byFriend++;
        else byOther++;
        long last = cursor.getLong(3);
        if (last > 0 && last < 100_000_000_000L) last *= 1000;
        chats.add(
            new Categories.ChatInfo(
                id, name.trim(), type, last, Math.max(0, cursor.getInt(2))));
      }
      checklistDiagnostics = "checklist-types: friend=" + byFriend + " group=" + byGroup
          + " multi=" + byMulti + " official=" + byOfficial + " other=" + byOther
          + " name-src: chat=" + nameFromChat + " group=" + nameFromGroup
          + " contact=" + nameFromContact + " placeholder=" + namePlaceholder;
      if (lastCol == null) fillLastTimesFromHistory(db, chats);
    } catch (Throwable t) {
      Log.w(TAG, "readChatsFromDb failed: " + t.getMessage());
    } finally {
      if (cursor != null) cursor.close();
      if (db != null) db.close();
    }
    chats.sort(
        Comparator.comparingLong((Categories.ChatInfo c) -> c.lastTime)
            .reversed()
            .thenComparing(c -> c.name));
    return chats;
  }

  private static void fillLastTimesFromHistory(
      SQLiteDatabase db, List<Categories.ChatInfo> chats) {
    Cursor cursor = null;
    try {
      Map<String, Long> lastByChat = new HashMap<>();
      cursor =
          db.rawQuery(
              "SELECT chat_id, MAX(created_time) FROM chat_history GROUP BY chat_id", null);
      while (cursor.moveToNext()) {
        String id = cursor.getString(0);
        if (id != null) lastByChat.put(id, cursor.getLong(1));
      }
      for (int i = 0; i < chats.size(); i++) {
        Categories.ChatInfo chat = chats.get(i);
        Long last = lastByChat.get(chat.id);
        if (last != null && last > 0) {
          long millis = last < 100_000_000_000L ? last * 1000 : last;
          chats.set(
              i, new Categories.ChatInfo(chat.id, chat.name, chat.type, millis, chat.unread));
        }
      }
    } catch (Throwable t) {
      Log.w(TAG, "last time from history failed: " + t.getMessage());
    } finally {
      if (cursor != null) cursor.close();
    }
  }

  /** Group names live outside contacts; probe likely group tables in naver_line. */
  private static Map<String, String> readGroupNames(SQLiteDatabase db) {
    Map<String, String> names = new HashMap<>();
    String[] tables = {"groups", "group_info", "chat_group", "group_chat", "rooms", "room"};
    for (String table : tables) {
      try {
        Set<String> columns = tableColumns(db, table);
        if (columns.isEmpty()) continue;
        String idCol = firstPresent(columns, "chat_id", "group_id", "id", "mid");
        String nameCol = firstPresent(columns, "name", "group_name", "title",
            "display_name", "chat_name");
        if (idCol == null || nameCol == null) continue;
        Cursor cursor = db.rawQuery(
            "SELECT " + idCol + ", " + nameCol + " FROM " + table, null);
        while (cursor.moveToNext()) {
          String id = cursor.getString(0);
          String name = cursor.getString(1);
          if (id != null && name != null && !name.trim().isEmpty()) {
            names.put(id, name.trim());
          }
        }
        cursor.close();
      } catch (Throwable ignored) {}
    }
    return names;
  }

  private static Map<String, String> readContactNames(Context context) {
    Map<String, String> names = new HashMap<>();
    SQLiteDatabase db = null;
    Cursor cursor = null;
    try {
      File dbFile = context.getDatabasePath("contact");
      if (dbFile == null || !dbFile.exists()) return names;
      db = SQLiteDatabase.openDatabase(
          dbFile.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
      cursor =
          db.rawQuery(
              "SELECT mid, coalesce(overridden_name, address_book_name, profile_name)"
                  + " FROM contacts",
              null);
      while (cursor.moveToNext()) {
        String mid = cursor.getString(0);
        String name = cursor.getString(1);
        if (mid != null && name != null && !name.trim().isEmpty()) {
          names.put(mid, name.trim());
        }
      }
    } catch (Throwable t) {
      Log.w(TAG, "readContactNames failed: " + t.getMessage());
    } finally {
      if (cursor != null) cursor.close();
      if (db != null) db.close();
    }
    return names;
  }

  private static Set<String> tableColumns(SQLiteDatabase db, String table) {
    Set<String> columns = new HashSet<>();
    Cursor cursor = null;
    try {
      cursor = db.rawQuery("PRAGMA table_info(" + table + ")", null);
      while (cursor.moveToNext()) {
        String name = cursor.getString(1);
        if (name != null) columns.add(name);
      }
    } catch (Throwable ignored) {
      // unknown schema: caller degrades
    } finally {
      if (cursor != null) cursor.close();
    }
    return columns;
  }

  private static String firstPresent(Set<String> columns, String... candidates) {
    for (String candidate : candidates) if (columns.contains(candidate)) return candidate;
    return null;
  }

  private static String typeLabel(String chatId) {
    if (chatId.startsWith("u")) return "好友";
    if (chatId.startsWith("c") || chatId.startsWith("g")) return "群組";
    if (chatId.startsWith("r")) return "多人聊天";
    if (chatId.startsWith("s")) return "社群";
    return "";
  }

  // ---- text collection (adapted from 0.3.2, stability-guarded) ----------

  private static void collectTextItems(
      View view, int[] decorLocation, List<TextItem> out, int limit, int[] visited) {
    if (out.size() >= limit || view == container || ++visited[0] > 1500) return;
    if (view instanceof TextView && view.isShown()) {
      TextView textView = (TextView) view;
      CharSequence value = textView.getText();
      if ((value == null || value.toString().trim().isEmpty()) && textView.getHint() != null) {
        value = textView.getHint();
      }
      if (value != null) {
        String trimmed = value.toString().trim();
        if (!trimmed.isEmpty()) {
          out.add(
              new TextItem(
                  view, trimmed, rectInDecor(view, decorLocation),
                  view.isSelected() || view.isActivated()));
        }
      }
    }
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) {
        collectTextItems(group.getChildAt(i), decorLocation, out, limit, visited);
      }
    }
  }

  private static List<TextItem> dedupeTexts(List<TextItem> collected) {
    Map<String, TextItem> byKey = new LinkedHashMap<>();
    for (TextItem item : collected) {
      String key =
          item.text + "@" + item.rect.left + "," + item.rect.top + "," + item.rect.right + ","
              + item.rect.bottom;
      TextItem existing = byKey.get(key);
      if (existing == null || (existing.view == null && item.view != null)) {
        byKey.put(key, item);
      }
    }
    return new ArrayList<>(byKey.values());
  }

  private static final class A11yStats {
    int views;
    int providers;
    int virtualNodes;
    boolean aborted;
  }

  private static boolean scanBudgetExceeded(A11yStats stats) {
    if (System.nanoTime() > scanDeadlineNanos) {
      stats.aborted = true;
      return true;
    }
    return false;
  }

  private static void collectA11yTexts(
      View view, int[] decorLocation, List<TextItem> out, A11yStats stats) {
    if (view == container || out.size() >= 400 || stats.views >= 700) return;
    if (!view.isShown()) return;
    if ((stats.views & 31) == 0 && scanBudgetExceeded(stats)) return;
    stats.views++;
    AccessibilityNodeInfo node = null;
    try {
      node = view.createAccessibilityNodeInfo();
      if (node != null) {
        addA11yNodeText(view, node, decorLocation, out);
        AccessibilityNodeProvider provider = view.getAccessibilityNodeProvider();
        if (provider != null) {
          stats.providers++;
          collectVirtualTexts(view, provider, node, decorLocation, out, stats, 0);
        }
      }
    } catch (Throwable t) {
      Log.w(TAG, "a11y view scan failed: " + t.getMessage());
    } finally {
      recycleQuietly(node);
    }
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) {
        collectA11yTexts(group.getChildAt(i), decorLocation, out, stats);
      }
    }
  }

  private static void collectVirtualTexts(
      View host,
      AccessibilityNodeProvider provider,
      AccessibilityNodeInfo parent,
      int[] decorLocation,
      List<TextItem> out,
      A11yStats stats,
      int depth) {
    if (depth > 24 || out.size() >= 400 || stats.virtualNodes >= 400) return;
    if ((stats.virtualNodes & 31) == 0 && scanBudgetExceeded(stats)) return;
    List<Integer> childIds = childVirtualIds(parent);
    if (childIds == null) {
      if (depth == 0) {
        if (a11yPath == 1) {
          return; // reflection worked before; transient failure, do not escalate
        } else if (a11yPath == 2) {
          collectByProviderTextSearch(host, provider, decorLocation, out, stats);
        } else if (a11yPath == 3) {
          bruteForceVirtualTexts(host, provider, decorLocation, out, stats);
        } else if (collectByProviderTextSearch(host, provider, decorLocation, out, stats)) {
          a11yPath = 2;
        } else {
          a11yPath = 3;
          bruteForceVirtualTexts(host, provider, decorLocation, out, stats);
        }
      }
      return;
    }
    if (depth == 0 && !childIds.isEmpty()) a11yPath = 1;
    for (int virtualId : childIds) {
      AccessibilityNodeInfo child = null;
      try {
        child = provider.createAccessibilityNodeInfo(virtualId);
      } catch (Throwable ignored) {
        // stale virtual id during recomposition
      }
      if (child == null) continue;
      stats.virtualNodes++;
      addA11yNodeText(host, child, decorLocation, out);
      collectVirtualTexts(host, provider, child, decorLocation, out, stats, depth + 1);
      recycleQuietly(child);
    }
  }

  private static List<Integer> childVirtualIds(AccessibilityNodeInfo node) {
    int count;
    try {
      count = node.getChildCount();
    } catch (Throwable t) {
      return null;
    }
    if (count <= 0) return Collections.emptyList();
    if (!childIdReflectionTried) {
      childIdReflectionTried = true;
      try {
        getChildIdMethod = AccessibilityNodeInfo.class.getDeclaredMethod("getChildId", int.class);
        getChildIdMethod.setAccessible(true);
      } catch (Throwable ignored) {
        getChildIdMethod = null;
      }
      if (getChildIdMethod == null) {
        try {
          childNodeIdsField = AccessibilityNodeInfo.class.getDeclaredField("mChildNodeIds");
          childNodeIdsField.setAccessible(true);
        } catch (Throwable ignored) {
          childNodeIdsField = null;
        }
      }
    }
    try {
      List<Integer> ids = new ArrayList<>();
      if (getChildIdMethod != null) {
        for (int i = 0; i < count; i++) {
          long nodeId = (Long) getChildIdMethod.invoke(node, i);
          ids.add((int) (nodeId >> 32));
        }
      } else if (childNodeIdsField != null) {
        Object raw = childNodeIdsField.get(node);
        if (raw instanceof long[]) {
          for (long nodeId : (long[]) raw) ids.add((int) (nodeId >> 32));
        } else if (raw != null) {
          Method size = raw.getClass().getMethod("size");
          Method get = raw.getClass().getMethod("get", int.class);
          int sizeValue = (Integer) size.invoke(raw);
          for (int i = 0; i < sizeValue; i++) {
            long nodeId = (Long) get.invoke(raw, i);
            ids.add((int) (nodeId >> 32));
          }
        } else {
          return null;
        }
      } else {
        return null;
      }
      return ids;
    } catch (Throwable t) {
      return null;
    }
  }

  private static boolean collectByProviderTextSearch(
      View host,
      AccessibilityNodeProvider provider,
      int[] decorLocation,
      List<TextItem> out,
      A11yStats stats) {
    try {
      List<AccessibilityNodeInfo> found =
          provider.findAccessibilityNodeInfosByText("", AccessibilityNodeProvider.HOST_VIEW_ID);
      if (found == null || found.isEmpty()) return false;
      int before = out.size();
      for (AccessibilityNodeInfo node : found) {
        if (node == null) continue;
        if (stats.virtualNodes >= 400 || scanBudgetExceeded(stats)) {
          recycleQuietly(node);
          continue;
        }
        stats.virtualNodes++;
        addA11yNodeText(host, node, decorLocation, out);
        recycleQuietly(node);
      }
      return out.size() - before >= 3;
    } catch (Throwable t) {
      return false;
    }
  }

  private static void bruteForceVirtualTexts(
      View host,
      AccessibilityNodeProvider provider,
      int[] decorLocation,
      List<TextItem> out,
      A11yStats stats) {
    int maxFound = -1;
    int scanned = 0;
    for (int virtualId = 0;
        virtualId <= bruteForceLimit && out.size() < 400 && scanned < 2500;
        virtualId++, scanned++) {
      if ((scanned & 63) == 0 && scanBudgetExceeded(stats)) break;
      AccessibilityNodeInfo node = null;
      try {
        node = provider.createAccessibilityNodeInfo(virtualId);
      } catch (Throwable ignored) {
        // unknown id; keep scanning
      }
      if (node == null) continue;
      maxFound = virtualId;
      stats.virtualNodes++;
      addA11yNodeText(host, node, decorLocation, out);
      recycleQuietly(node);
    }
    if (maxFound >= 0) {
      bruteForceLimit = Math.min(6000, maxFound + 300);
    }
  }

  /**
   * Keeps only texts that can matter for folder-row detection: header/search/folder zone (top
   * 45%) and bottom tab labels (below 80%). Row contents are never needed in 0.4.0.
   */
  private static void addA11yNodeText(
      View host, AccessibilityNodeInfo node, int[] decorLocation, List<TextItem> out) {
    CharSequence value = node.getText();
    if (value == null || value.toString().trim().isEmpty()) value = node.getContentDescription();
    if (value == null) return;
    String trimmed = value.toString().trim();
    if (trimmed.isEmpty() || trimmed.length() > 40) return;
    Rect bounds = new Rect();
    node.getBoundsInScreen(bounds);
    bounds.offset(-decorLocation[0], -decorLocation[1]);
    if (bounds.width() <= 0 || bounds.height() <= 0) return;
    int hostHeight = Math.max(1, host.getRootView().getHeight());
    if (bounds.top > hostHeight * 0.45f && bounds.top < hostHeight * 0.80f) return;
    out.add(new TextItem(null, trimmed, bounds, node.isSelected()));
  }

  private static void recycleQuietly(AccessibilityNodeInfo node) {
    if (node == null) return;
    try {
      node.recycle();
    } catch (Throwable ignored) {
      // recycle() is a no-op/deprecated on newer APIs
    }
  }

  private static Rect rectInDecor(View view, int[] decorLocation) {
    int[] location = new int[2];
    view.getLocationOnScreen(location);
    int left = location[0] - decorLocation[0];
    int top = location[1] - decorLocation[1];
    return new Rect(left, top, left + view.getWidth(), top + view.getHeight());
  }

  private static int dp(Context context, int value) {
    return Math.round(value * context.getResources().getDisplayMetrics().density);
  }
}
