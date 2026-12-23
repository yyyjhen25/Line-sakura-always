package tw.yuzhen.sakuraalways;

import android.content.Context;
import android.content.res.Resources;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import io.github.libxposed.api.XposedModule;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * True native merge of custom categories into LINE Labs chat folders (0.5.1).
 *
 * <p>Reverse-engineered from LINE 26.19.2 (261920183), classes6.dex:
 *
 * <ul>
 *   <li>{@code t72.o1} is ChatListViewModel. Its {@code q7(List)} builds the folder list
 *       ("chatFoldersStateFlow"): sealed {@code w52.a} ChatFolder subclasses All/Friend/Group/
 *       OfficialAccount/OpenChat with folderIds 9000-9004, titleResId, green-dot flag and the
 *       already-filtered chat items. Empty non-All folders are dropped; when the Labs
 *       CHAT_FOLDER feature flag is off only All is returned.
 *   <li>The folders flow is mapped to header tabs (ChatTab/ChatFolderTab: id + titleResId +
 *       green dot) and per-folder pages read the same flow by folderId, so appending our own
 *       ChatFolder objects in {@code q7} makes LINE render the chips and filter the list
 *       natively — no overlay.
 *   <li>{@code x7(Long)} is onSelectedChatFolderIdChanged. We append one extra native folder
 *       "✎ 編輯" (id {@value #EDIT_FOLDER_ID}); selecting it opens the in-LINE management
 *       dialog instead of switching folders, so management also looks native.
 *   <li>Folder titles are string resource ids only, so custom names use fake resIds in a range
 *       LINE does not use, resolved by hooking {@link Resources#getString(int)} /
 *       {@link Resources#getText(int)}.
 * </ul>
 *
 * <p>LINE 26.20.0 (262000117) keeps the same architecture with renamed obfuscated
 * anchors (verified against the official-signed base APK, classes5/6.dex):
 * ChatListViewModel {@code y72.p1} build {@code H6(List)} / select {@code O6(Long)},
 * folders flow field {@code Z}, selected flow field {@code A}; sealed folder
 * {@code b62.a} (fields a/b/c/d unchanged, ids 9000-9004 unchanged), Friend
 * {@code b62.a$b(ArrayList, boolean)}; page ViewModel {@code y72.e1} (folderId field
 * {@code b}, click {@code H6(z52.l, b32.a)}, long-press {@code a4(z52.l)}); analytics
 * label {@code n62.a.a(long)}, click analytics {@code q62.a.a(long, boolean, boolean)};
 * UTS facade {@code c91.h3} with {@code o()} returning enum {@code c91.h3$b} and
 * click/long-click {@code h}/{@code m} taking room type {@code c91.c3}. Chat item
 * unwrap (field {@code a} chain, unread {@code g()}) and the fake-title resId range
 * (no 0x7f0f resource type in 26.20.0) are unchanged.
 *
 * <p>Obfuscated names are version-specific. Every hook is feature-detected and validated
 * (class/field/method shapes, native folder ids present); any mismatch leaves {@link #isActive}
 * false and the 0.4.1 overlay strip in {@link ChatFolders} keeps working as fallback. When the
 * Labs folder feature is off (only the All folder is built) we do not append and the overlay
 * fallback shows instead.
 */
final class NativeFolders {

  private static final String TAG = "SakuraAlways";

  /**
   * One LINE version's obfuscated anchor names. Every name is shape-validated before
   * any hook is installed; a profile that does not match is skipped entirely and the
   * next profile (then the overlay fallback) takes over.
   */
  static final class Anchors {
    final String label;
    final String viewModel; // ChatListViewModel
    final String buildFolders; // (List) -> ArrayList
    final String onSelected; // (Long) -> void
    final String foldersFlowField;
    final String selectedFlowField;
    final String folder; // sealed ChatFolder
    final String friendFolder; // FriendChatFolder(ArrayList, boolean)
    final String labelMapper;
    final String labelMethod; // (long) -> String
    final String clickAnalytics;
    final String clickAnalyticsMethod; // (long, boolean, boolean)
    final String utsFacade;
    final String utsFolderEnum;
    final String utsRoomType;
    final String utsClick; // (boolean, boolean, roomType, boolean)
    final String utsLongClick; // (boolean, boolean, roomType, boolean, int)
    final String pageViewModel;
    final String pageFolderIdField; // long
    final String itemClass;
    final String stateClass;
    final String pageClick; // (item, state)
    final String pageLongPress; // (item)
    // Folder model field names; manual profiles use a/b/c/d/e, DexKit-resolved
    // anchors carry the names it derived by field type (1.6.11).
    String folderIdFieldName = "a";
    String folderTitleFieldName = "b";
    String folderDotFieldName = "c";
    String folderItemsFieldName = "d";
    String friendItemsFieldName = "e";

    Anchors(String... v) {
      label = v[0]; viewModel = v[1]; buildFolders = v[2]; onSelected = v[3];
      foldersFlowField = v[4]; selectedFlowField = v[5]; folder = v[6];
      friendFolder = v[7]; labelMapper = v[8]; labelMethod = v[9];
      clickAnalytics = v[10]; clickAnalyticsMethod = v[11]; utsFacade = v[12];
      utsFolderEnum = v[13]; utsRoomType = v[14]; utsClick = v[15];
      utsLongClick = v[16]; pageViewModel = v[17]; pageFolderIdField = v[18];
      itemClass = v[19]; stateClass = v[20]; pageClick = v[21]; pageLongPress = v[22];
    }
  }

  private static final Anchors[] ANCHOR_PROFILES = {
    // LINE 26.20.0 (262000117), classes5/6.dex.
    new Anchors("26.20.0", "y72.p1", "H6", "O6", "Z", "A", "b62.a", "b62.a$b",
        "n62.a", "a", "q62.a", "a", "c91.h3", "c91.h3$b", "c91.c3", "h", "m",
        "y72.e1", "b", "z52.l", "b32.a", "H6", "a4"),
    // LINE 26.19.2 (261920183), classes5/6.dex.
    new Anchors("26.19.2", "t72.o1", "q7", "x7", "X", "y", "w52.a", "w52.a$b",
        "i62.a", "c", "l62.a", "a", "s81.q2", "s81.q2$b", "s81.m2", "c", "h",
        "t72.c1", "b", "u52.l", "w22.a", "q7", "c5"),
  };

  private static volatile String anchorProfile = "none";
  // 1.6.11: which layer supplied the live anchors: dexkit | manual | overlay.
  private static volatile String anchorSource = "overlay";
  private static volatile XposedModule moduleRef;
  private static volatile ClassLoader classLoaderRef;

  static String anchorSource() {
    return anchorSource;
  }

  static boolean hooksInstalled() {
    return hooksInstalled;
  }

  private static final int UNREAD_FOLDER_ID = 9080;
  private static final int CUSTOM_FOLDER_ID_BASE = 9100;
  private static final int EDIT_FOLDER_ID = 9199;
  private static final int FAKE_RES_ID_BASE = 0x7f0f1000;

  private static volatile boolean hooksInstalled;
  private static volatile boolean nativeActive;

  // Per-hook install status, surfaced in the settings app probe section (0.5.3) so a
  // screenshot shows exactly which hooks are live on the user's LINE build.
  private static final Map<String, String> hookStatus = new ConcurrentHashMap<>();

  private static void status(String hook, String value) {
    hookStatus.put(hook, value);
  }

  static String hookStatusText() {
    String[] order = {
      "folder-list", "folder-select", "analytics-label",
      "click-analytics", "uts-folder", "uts-click",
      "click-intercept", "longpress-intercept", "title-resources", "native-active"
    };
    StringBuilder out = new StringBuilder();
    for (String hook : order) {
      // native-active is a live flag, not an install-time status: the map only held the
      // value from the last reportStatus() call, which made crash reports show a stale
      // false even though native folders were rendering (0.5.3 report).
      String value = "native-active".equals(hook)
          ? String.valueOf(nativeActive)
          : hookStatus.getOrDefault(hook, "not attempted");
      out.append("  ").append(hook).append(": ").append(value).append('\n');
    }
    out.append("  anchor-profile: ").append(anchorProfile).append('\n');
    out.append("  anchor-source: ").append(anchorSource).append('\n');
    out.append("  enabled=").append(enabled).append('\n');
    // 1.6.11: DexKit-resolved anchors (cached by LINE APK fingerprint) are
    // primary and shape-validated before any hook installs; manual profiles
    // are the fallback, the overlay strip is last.
    out.append("  anchor-fallback: dexkit primary (cached, shape-validated); ")
        .append("manual profiles fallback; overlay last\n");
    out.append("  ").append(DexKitProbe.diagnosticLine()).append('\n');
    EffectSettings weatherSettings = SakuraModule.lastKnownSettings();
    out.append("  ").append(weatherSettings == null
        ? "weather-link: state=unknown (no settings yet)"
        : weatherSettings.weatherDiagnosticLine()).append('\n');
    out.append(ChatFolders.dynamicDiagnostics());
    out.append(Animations.hookStatusText());
    out.append(SettingsInject.statusText());
    return out.toString();
  }

  /**
   * Manual anchor name for DexKit comparison (1.6.8): the matched profile's
   * names, or the newest profile's when none matched yet.
   */
  static String manualAnchor(String key) {
    Anchors anchors = ANCHOR_PROFILES[0];
    for (Anchors candidate : ANCHOR_PROFILES) {
      if (candidate.label.equals(anchorProfile)) anchors = candidate;
    }
    switch (key) {
      case "vm": return anchors.viewModel;
      case "build": return anchors.buildFolders;
      case "folder": return anchors.folder;
      case "friend": return anchors.friendFolder;
      default: return null;
    }
  }

  static String manualAnchorSummary() {
    return manualAnchor("vm") + "." + manualAnchor("build")
        + "/" + manualAnchor("folder") + "/" + manualAnchor("friend");
  }

  /** Broadcasts current hook status to the settings app (called on main-activity resume). */
  static void reportStatus(Context context) {
    if (context == null) return;
    status("native-active", String.valueOf(nativeActive));
    CrashCapture.sendDiagnostics(context, "hook_status",
        "Sakura Hook 狀態\n" + hookStatusText());
  }
  private static volatile boolean enabled;
  private static volatile Categories.Config config = Categories.defaults();
  private static final Map<Integer, String> fakeTitles = new ConcurrentHashMap<>();

  private static Constructor<?> friendFolderCtor;
  private static Field folderIdField; // folder.a short
  private static Field folderTitleField; // folder.b int (titleResId)
  private static Field folderDotField; // folder.c boolean
  private static Field folderItemsField; // folder.d List
  private static Field friendItemsField; // friend.e List/ArrayList
  private static Field foldersFlowField; // MutableStateFlow<List<ChatFolder>>
  private static Field selectedFlowField; // MutableStateFlow<Long>
  private static Method buildFoldersMethod; // (List) -> ArrayList

  private static WeakReference<Object> viewModelRef = new WeakReference<>(null);
  private static volatile List<?> lastItems;
  private static volatile boolean refreshing;
  private static volatile String lastConfigSignature;
  private static volatile boolean refreshDeferred;

  private static final Map<Class<?>, Field> itemFieldCache = new ConcurrentHashMap<>();
  private static final Handler mainHandler = new Handler(Looper.getMainLooper());

  private NativeFolders() {}

  static boolean isActive() {
    return hooksInstalled && nativeActive && enabled;
  }

  /** Called by ChatFolders whenever settings/config change (either side). */
  private static volatile boolean showUnreadFolder = true;

  static void setConfig(boolean categoriesEnabled, boolean nativeMergeEnabled,
      Categories.Config newConfig) {
    setConfig(categoriesEnabled, nativeMergeEnabled, newConfig, true);
  }

  static void setConfig(boolean categoriesEnabled, boolean nativeMergeEnabled,
      Categories.Config newConfig, boolean unreadFolder) {
    showUnreadFolder = unreadFolder;
    enabled = categoriesEnabled && nativeMergeEnabled;
    if (newConfig != null) config = newConfig;
    rebuildFakeTitles();
    if (!enabled) nativeActive = false;
    // setConfig runs on every MainActivity resume; rerunning q7 when nothing
    // changed visibly reloads rows/chips after swipe-back (0.6.9).
    String signature = configSignature();
    if (signature.equals(lastConfigSignature)) return;
    lastConfigSignature = signature;
    refresh();
  }

  private static String configSignature() {
    Categories.Config snapshot = config;
    StringBuilder out = new StringBuilder();
    out.append(enabled).append('|').append(showUnreadFolder)
        .append('|').append(snapshot.updatedAt).append('|');
    for (Categories.Category c : snapshot.categories) {
      out.append(c.id).append(':').append(c.name).append(';');
    }
    out.append('|').append(snapshot.assignments.hashCode());
    return out.toString();
  }

  private static void rebuildFakeTitles() {
    // No clear(): concurrent getString must never see a missing fake title.
    Categories.Config snapshot = config;
    for (int i = 0; i < snapshot.categories.size(); i++) {
      fakeTitles.put(FAKE_RES_ID_BASE + i, snapshot.categories.get(i).name);
    }
    fakeTitles.put(FAKE_RES_ID_BASE + snapshot.categories.size(), "✎ 編輯");
    fakeTitles.put(FAKE_RES_ID_BASE + 200, "未讀");
  }

  /** StateFlow shape: named *StateFlow or exposes getValue/setValue (setFlowValue's contract). */
  private static boolean isStateFlowShape(Class<?> type) {
    if (type.getName().contains("StateFlow")) return true;
    boolean getter = false;
    boolean setter = false;
    for (Method m : type.getMethods()) {
      if ("getValue".equals(m.getName()) && m.getParameterCount() == 0) getter = true;
      if ("setValue".equals(m.getName()) && m.getParameterCount() == 1) setter = true;
      // Obfuscated MutableStateFlow impl: k(null, value) is the CAS-style write
      // setFlowValue uses; accept it as the setter proof.
      if ("k".equals(m.getName()) && m.getParameterCount() == 2) setter = true;
    }
    return getter && setter;
  }

  // ---- hook installation ---------------------------------------------------

  static void install(XposedModule module, ClassLoader classLoader) {
    if (hooksInstalled) return;
    moduleRef = module;
    classLoaderRef = classLoader;
    // 1.6.11: cached DexKit anchors first. Reading the cache is a small
    // properties file; tryInstall shape-validates every name before hooking,
    // so a stale cache from another LINE build simply fails validation and
    // the manual profiles below take over. No scan runs here: cold scans are
    // async (DexKitProbe) and never block LINE startup.
    Anchors dexkit = DexKitProbe.cachedAnchors();
    if (dexkit != null) {
      try {
        if (tryInstall(module, classLoader, dexkit)) {
          anchorSource = "dexkit";
          return;
        }
        Log.w(TAG, "NativeFolders: cached DexKit anchors failed shape validation");
      } catch (Throwable t) {
        Log.w(TAG, "NativeFolders: cached DexKit anchors unavailable", t);
      }
    }
    StringBuilder failures = new StringBuilder();
    for (Anchors anchors : ANCHOR_PROFILES) {
      try {
        if (tryInstall(module, classLoader, anchors)) {
          anchorSource = "manual";
          return;
        }
        failures.append(anchors.label).append(":shape ");
      } catch (Throwable t) {
        failures.append(anchors.label).append(':')
            .append(t.getClass().getSimpleName()).append(' ');
        Log.w(TAG, "NativeFolders anchors " + anchors.label + " unavailable", t);
      }
    }
    anchorProfile = "none (" + failures.toString().trim() + ")";
    anchorSource = "overlay";
    status("folder-list", "FAILED no anchor profile matched; overlay fallback"
        + " (DexKit async rescue pending)");
    Log.w(TAG, "NativeFolders: no anchor profile matched, overlay fallback");
  }

  /**
   * 1.6.11 late rescue: the async DexKit scan resolved validated anchors in a
   * process where neither the cache nor a manual profile matched (e.g. first
   * run on a new LINE build). Installs hooks now; until this lands the
   * overlay strip carries categories, so startup is never blocked.
   */
  static boolean installDexKitRescue(Anchors anchors) {
    if (hooksInstalled || anchors == null) return false;
    XposedModule module = moduleRef;
    ClassLoader classLoader = classLoaderRef;
    if (module == null || classLoader == null) return false;
    try {
      if (tryInstall(module, classLoader, anchors)) {
        anchorSource = "dexkit";
        Log.i(TAG, "NativeFolders: DexKit rescue anchors installed");
        return true;
      }
    } catch (Throwable t) {
      Log.w(TAG, "NativeFolders: DexKit rescue install failed", t);
    }
    return false;
  }

  /**
   * Manual profile whose core anchors match a DexKit resolution, or null.
   * Used to merge click-guard anchors DexKit does not derive (1.6.11): when
   * the names agree, the guards are known-good for this exact LINE build.
   */
  static Anchors manualProfileMatching(String viewModel, String folder) {
    for (Anchors anchors : ANCHOR_PROFILES) {
      if (anchors.viewModel.equals(viewModel) && anchors.folder.equals(folder)) {
        return anchors;
      }
    }
    return null;
  }

  /** Validates one profile fully before hooking anything; false = shape mismatch. */
  private static boolean tryInstall(XposedModule module, ClassLoader classLoader,
      Anchors anchors) throws Exception {
      Class<?> viewModel = Class.forName(anchors.viewModel, false, classLoader);
      Class<?> folder = Class.forName(anchors.folder, false, classLoader);
      Class<?> friendFolder = Class.forName(anchors.friendFolder, false, classLoader);

      folderIdField = folder.getDeclaredField(anchors.folderIdFieldName);
      folderTitleField = folder.getDeclaredField(anchors.folderTitleFieldName);
      folderDotField = folder.getDeclaredField(anchors.folderDotFieldName);
      folderItemsField = folder.getDeclaredField(anchors.folderItemsFieldName);
      friendItemsField = friendFolder.getDeclaredField(anchors.friendItemsFieldName);
      if (folderIdField.getType() != short.class
          || folderTitleField.getType() != int.class
          || folderDotField.getType() != boolean.class
          || !List.class.isAssignableFrom(folderItemsField.getType())
          || !List.class.isAssignableFrom(friendItemsField.getType())
          || Modifier.isStatic(folderIdField.getModifiers())
          || Modifier.isStatic(folderTitleField.getModifiers())
          || Modifier.isStatic(folderItemsField.getModifiers())
          || Modifier.isStatic(friendItemsField.getModifiers())
          || !folder.isAssignableFrom(friendFolder)) {
        Log.w(TAG, "NativeFolders " + anchors.label + ": folder model shape mismatch");
        return false;
      }
      for (Field f : new Field[] {
        folderIdField, folderTitleField, folderDotField, folderItemsField, friendItemsField
      }) {
        f.setAccessible(true);
      }
      friendFolderCtor = friendFolder.getDeclaredConstructor(ArrayList.class, boolean.class);
      friendFolderCtor.setAccessible(true);

      buildFoldersMethod = viewModel.getDeclaredMethod(anchors.buildFolders, List.class);
      if (!ArrayList.class.isAssignableFrom(buildFoldersMethod.getReturnType())) {
        Log.w(TAG, "NativeFolders " + anchors.label + ": build-folders shape mismatch");
        return false;
      }
      buildFoldersMethod.setAccessible(true);
      Method onSelected = viewModel.getDeclaredMethod(anchors.onSelected, Long.class);
      String x7Return = onSelected.getReturnType().getName();
      if (!"void".equals(x7Return) && !x7Return.endsWith(".Unit")) {
        Log.w(TAG, "NativeFolders " + anchors.label + ": on-selected shape mismatch return=" + x7Return);
        return false;
      }
      onSelected.setAccessible(true);
      foldersFlowField = viewModel.getDeclaredField(anchors.foldersFlowField);
      selectedFlowField = viewModel.getDeclaredField(anchors.selectedFlowField);
      if (!isStateFlowShape(foldersFlowField.getType())
          || !isStateFlowShape(selectedFlowField.getType())
          || Modifier.isStatic(foldersFlowField.getModifiers())
          || Modifier.isStatic(selectedFlowField.getModifiers())) {
        Log.w(TAG, "NativeFolders " + anchors.label + ": flow field shape mismatch");
        return false;
      }
      foldersFlowField.setAccessible(true);
      selectedFlowField.setAccessible(true);

      module.hook(buildFoldersMethod).intercept(chain -> {
        Object result = chain.proceed();
        try {
          Object items = chain.getArg(0);
          if (result instanceof List && items instanceof List) {
            viewModelRef = new WeakReference<>(chain.getThisObject());
            lastItems = (List<?>) items;
            return appendCustomFolders((List<?>) result, (List<?>) items);
          }
        } catch (Throwable t) {
          Log.w(TAG, "NativeFolders append failed, native list unchanged", t);
        }
        return result;
      });

      status("folder-list", "installed (" + anchors.label + " " + anchors.viewModel + "." + anchors.buildFolders + ")");
      module.hook(onSelected).intercept(chain -> {
        Object arg = chain.getArg(0);
        long folderId = arg instanceof Number ? ((Number) arg).longValue() : -1L;
        if (folderId == EDIT_FOLDER_ID && enabled) {
          // Native-looking edit entry: open management, keep current selection.
          mainHandler.post(ChatFolders::openManagementFromNative);
          return null;
        }
        try {
          Object result = chain.proceed();
          Animations.onFolderSwitch(folderId);
          return result;
        } catch (Throwable t) {
          // Analytics/logging inside LINE may not know our folder ids; selection itself is
          // just a StateFlow write, so do that part ourselves and swallow the rest.
          Log.w(TAG, "NativeFolders onSelected failed for " + folderId + ", setting directly", t);
          try {
            Object flow = selectedFlowField.get(chain.getThisObject());
            setFlowValue(flow, Long.valueOf(folderId));
            Animations.onFolderSwitch(folderId);
          } catch (Throwable ignored) {
            // Nothing else we can do; LINE keeps the previous folder.
          }
          return null;
        }
      });

      status("folder-select", "installed (" + anchors.viewModel + "." + anchors.onSelected + ")");
      installClickGuards(module, classLoader, anchors);

      Method getString = Resources.class.getDeclaredMethod("getString", int.class);
      module.hook(getString).intercept(chain -> {
        String fake = fakeTitles.get((Integer) chain.getArg(0));
        return fake != null ? fake : chain.proceed();
      });
      Method getText = Resources.class.getDeclaredMethod("getText", int.class);
      module.hook(getText).intercept(chain -> {
        String fake = fakeTitles.get((Integer) chain.getArg(0));
        return fake != null ? fake : chain.proceed();
      });
      Method getStringArgs =
          Resources.class.getDeclaredMethod("getString", int.class, Object[].class);
      module.hook(getStringArgs).intercept(chain -> {
        String fake = fakeTitles.get((Integer) chain.getArg(0));
        return fake != null ? fake : chain.proceed();
      });

      status("title-resources", "installed");
      hooksInstalled = true;
      anchorProfile = anchors.label;
      rebuildFakeTitles();
      Log.i(TAG, "NativeFolders hooks installed (LINE " + anchors.label + " anchors matched)");
      return true;
  }

  // ---- click-path guards + interception (0.5.2/0.5.3/0.5.4 crash fix) ---------------------------
  //
  // Tapping a chat in a custom folder crashed LINE in 0.5.1-0.5.3. The 0.5.3 crash capture
  // gave the exact stack (LINE 26.19.2, classes5.dex):
  //   NoSuchElementException at lm8.b0.a <- s81.q2.o <- s81.q2.c <- k43.t1.invoke
  //   <- Compose pointer input (AndroidComposeView.dispatchTouchEvent)
  // s81.q2 is ChatSubTabUtsFacadeImpl (analytics). o() resolves the currently selected
  // folder for analytics: it reads the selected folderId and does
  // entries.first { it.id == selectedId } over the native enum s81.q2$b
  // (INVALID/ALL 9000/FRIENDS 9001/GROUP 9002/OA 9003/OPEN_CHAT 9004). Our custom ids
  // (9100+) match nothing, so first{} throws. Crucially the Compose row onClick lambda
  // (k43.t1) calls the facade's sendClickChat c(...) directly during touch handling,
  // beside/before the page ViewModel click handler t72.c1.q7 — which is why 0.5.3's q7
  // interception never got a chance to bypass it. o() is also called by long-press (h),
  // avatar tap (m), pin/hide (d/i), tooltip close (a/j) and the folder-label getter (e),
  // so guarding o() itself covers every consumer: on NoSuchElementException we return the
  // ALL enum entry, reporting custom folders to analytics as "all". The i62/l62 guards
  // from 0.5.2 and the q7/c5 interception from 0.5.3 stay as extra layers.

  private static boolean isCustomFolderId(long folderId) {
    // Covers dynamic 未讀 (9080), custom (9100+) and edit (9199):
    // every id LINE's native folder enum (9000-9004) does not know.
    return folderId > 9004;
  }

  private static void installClickGuards(XposedModule module, ClassLoader classLoader,
      Anchors anchors) {
    // 1.6.11: DexKit core-only anchors (new LINE build, no manual profile to
    // merge guards from) carry null guard names. Skip cleanly with an honest
    // status instead of FAILED noise; health lights surface the degradation.
    if (anchors.labelMapper == null && anchors.clickAnalytics == null
        && anchors.utsFacade == null && anchors.pageViewModel == null) {
      status("analytics-label", "skipped (dexkit core-only, no guard anchors)");
      status("click-analytics", "skipped (dexkit core-only, no guard anchors)");
      status("uts-folder", "skipped (dexkit core-only, no guard anchors)");
      status("uts-click", "skipped (dexkit core-only, no guard anchors)");
      status("click-intercept", "skipped (dexkit core-only, no guard anchors)");
      status("longpress-intercept", "skipped (dexkit core-only, no guard anchors)");
      Log.w(TAG, "NativeFolders: click guards skipped, DexKit core-only anchors");
      return;
    }
    // Primary: folder-id -> analytics label mapping.
    try {
      Class<?> mapper = Class.forName(anchors.labelMapper, false, classLoader);
      Method label = mapper.getDeclaredMethod(anchors.labelMethod, long.class);
      if (label.getReturnType() == String.class) {
        label.setAccessible(true);
        module.hook(label).intercept(chain -> {
          Object arg = chain.getArg(0);
          long folderId = arg instanceof Number ? ((Number) arg).longValue() : -1L;
          if (isCustomFolderId(folderId)) {
            return chain.proceed(new Object[] {9000L});
          }
          return chain.proceed();
        });
        status("analytics-label", "installed (" + anchors.labelMapper + "." + anchors.labelMethod + ")");
        Log.i(TAG, "NativeFolders analytics folder-label guard installed");
      } else {
        status("analytics-label", "FAILED shape mismatch return="
            + label.getReturnType().getName());
        Log.w(TAG, "NativeFolders label mapper shape mismatch, relying on click intercept");
      }
    } catch (Throwable t) {
      status("analytics-label", "FAILED " + t.getClass().getSimpleName());
      Log.w(TAG, "NativeFolders analytics guard unavailable, relying on click intercept", t);
    }

    // Secondary: click analytics entry point, remap custom id to All before it can throw.
    try {
      Class<?> analytics = Class.forName(anchors.clickAnalytics, false, classLoader);
      Method clickAnalytics =
          analytics.getDeclaredMethod(anchors.clickAnalyticsMethod, long.class, boolean.class, boolean.class);
      clickAnalytics.setAccessible(true);
      module.hook(clickAnalytics).intercept(chain -> {
        Object arg = chain.getArg(0);
        long folderId = arg instanceof Number ? ((Number) arg).longValue() : -1L;
        if (isCustomFolderId(folderId)) {
          return chain.proceed(new Object[] {9000L, chain.getArg(1), chain.getArg(2)});
        }
        return chain.proceed();
      });
      status("click-analytics", "installed (" + anchors.clickAnalytics + "." + anchors.clickAnalyticsMethod + ")");
    } catch (Throwable t) {
      status("click-analytics", "FAILED " + t.getClass().getSimpleName());
      Log.w(TAG, "NativeFolders click-analytics guard unavailable", t);
    }

    installUtsFolderGuard(module, classLoader, anchors);

    // Tertiary (0.5.3): FULL interception of chat tap / long-press in custom folders.
    // 0.5.2's analytics guards did not stop the crash, so the failure is downstream/async
    // of q7 (open-chat event consumer, ChatHistory launch, last-seen/tab-resume analytics)
    // or a guard silently failed to install. Instead of guarding the native path we bypass
    // it: for custom folders we never run LINE's click handler; we extract the chatId and
    // open the chat through the proven 0.4.1 ChatHistoryRequest launch. Native folders
    // keep the untouched original path. Field b is the page folderId (t72.c1, 26.19.2).
    try {
      Class<?> pageViewModel = Class.forName(anchors.pageViewModel, false, classLoader);
      Class<?> itemClass = Class.forName(anchors.itemClass, false, classLoader);
      Class<?> stateClass = Class.forName(anchors.stateClass, false, classLoader);
      Field pageFolderId = pageViewModel.getDeclaredField(anchors.pageFolderIdField);
      if (pageFolderId.getType() != long.class) {
        throw new NoSuchFieldException(anchors.pageViewModel + "." + anchors.pageFolderIdField + " is " + pageFolderId.getType().getName());
      }
      pageFolderId.setAccessible(true);

      Method onItemClick = pageViewModel.getDeclaredMethod(anchors.pageClick, itemClass, stateClass);
      onItemClick.setAccessible(true);
      module.hook(onItemClick).intercept(chain -> {
        long folderId = pageFolderId.getLong(chain.getThisObject());
        if (!isCustomFolderId(folderId) || !enabled) return chain.proceed();
        String chatId = itemChatId(chain.getArg(0));
        Log.i(TAG, "NativeFolders custom-folder chat tap intercepted folderId=" + folderId
            + " chatIdFound=" + (chatId != null));
        if (chatId != null) {
          mainHandler.post(() -> ChatFolders.openChatById(chatId));
        }
        return null; // Skip LINE's click handler entirely for custom folders.
      });
      status("click-intercept", "installed (" + anchors.pageViewModel + "." + anchors.pageClick + ")");

      Method onItemLongPress = pageViewModel.getDeclaredMethod(anchors.pageLongPress, itemClass);
      onItemLongPress.setAccessible(true);
      module.hook(onItemLongPress).intercept(chain -> {
        long folderId = pageFolderId.getLong(chain.getThisObject());
        if (!isCustomFolderId(folderId) || !enabled) return chain.proceed();
        String chatId = itemChatId(chain.getArg(0));
        Log.i(TAG, "NativeFolders custom-folder long-press intercepted folderId=" + folderId
            + " chatIdFound=" + (chatId != null));
        // Native context-menu path also resolves the folder label and posts events keyed
        // by folder; show our own minimal menu instead of risking the same crash.
        mainHandler.post(() -> ChatFolders.showCustomChatMenu(chatId));
        return null;
      });
      status("longpress-intercept", "installed (" + anchors.pageViewModel + "." + anchors.pageLongPress + ")");
      Log.i(TAG, "NativeFolders click/long-press interception installed");
    } catch (Throwable t) {
      status("click-intercept", "FAILED " + t.getClass().getSimpleName());
      status("longpress-intercept", "FAILED " + t.getClass().getSimpleName());
      Log.w(TAG, "NativeFolders click interception unavailable", t);
    }
  }

  /**
   * Exact crash point from the 0.5.3 stack trace: {@code s81.q2.o()} (ChatSubTabUtsFacadeImpl
   * current-folder resolver) does {@code entries.first { it.id == selectedFolderId }} over the
   * native folder enum; custom ids (9100+) throw NoSuchElementException during Compose touch
   * handling, before the page ViewModel click handler runs. Returning the ALL entry keeps
   * every analytics consumer (click c, long-press h, avatar m, pin/hide d/i, label e) alive
   * and reports custom folders as "all". Belt-and-braces wrappers on the click/long-press
   * analytics entry points swallow any residual NoSuchElementException.
   */
  private static void installUtsFolderGuard(XposedModule module, ClassLoader classLoader,
      Anchors anchors) {
    try {
      Class<?> facade = Class.forName(anchors.utsFacade, false, classLoader);
      Method currentFolder = facade.getDeclaredMethod("o");
      Class<?> folderEnum = currentFolder.getReturnType();
      if (!anchors.utsFolderEnum.equals(folderEnum.getName())) {
        throw new NoSuchMethodException(anchors.utsFacade + ".o returns " + folderEnum.getName());
      }
      currentFolder.setAccessible(true);
      Field allField = folderEnum.getDeclaredField("ALL");
      allField.setAccessible(true);
      Object allEntry = allField.get(null);
      module.hook(currentFolder).intercept(chain -> {
        try {
          return chain.proceed();
        } catch (Throwable t) {
          if (isNoSuchElement(t)) {
            Log.i(TAG, "NativeFolders UTS folder lookup remapped custom folder to ALL");
            return allEntry;
          }
          throw t;
        }
      });
      status("uts-folder", "installed (" + anchors.utsFacade + ".o)");
      Log.i(TAG, "NativeFolders UTS folder guard installed");
    } catch (Throwable t) {
      status("uts-folder", "FAILED " + t.getClass().getSimpleName());
      Log.w(TAG, "NativeFolders UTS folder guard unavailable", t);
    }

    // Analytics entry points reached directly from Compose tap/long-press lambdas:
    // c(unread, birthday, roomType, labsOn) = sendClickChat,
    // h(unread, birthday, roomType, labsOn, index) = sendLongClickChat.
    // Analytics only — swallowing NoSuchElementException here cannot affect navigation.
    try {
      Class<?> facade = Class.forName(anchors.utsFacade, false, classLoader);
      Class<?> roomType = Class.forName(anchors.utsRoomType, false, classLoader);
      Method sendClick = facade.getDeclaredMethod(
          anchors.utsClick, boolean.class, boolean.class, roomType, boolean.class);
      sendClick.setAccessible(true);
      module.hook(sendClick).intercept(chain -> {
        try {
          return chain.proceed();
        } catch (Throwable t) {
          if (isNoSuchElement(t)) return null;
          throw t;
        }
      });
      Method sendLongClick = facade.getDeclaredMethod(
          anchors.utsLongClick, boolean.class, boolean.class, roomType, boolean.class, int.class);
      sendLongClick.setAccessible(true);
      module.hook(sendLongClick).intercept(chain -> {
        try {
          return chain.proceed();
        } catch (Throwable t) {
          if (isNoSuchElement(t)) return null;
          throw t;
        }
      });
      status("uts-click", "installed (" + anchors.utsFacade + "." + anchors.utsClick + "/" + anchors.utsLongClick + ")");
    } catch (Throwable t) {
      status("uts-click", "FAILED " + t.getClass().getSimpleName());
      Log.w(TAG, "NativeFolders UTS click analytics guard unavailable", t);
    }
  }

  private static boolean isNoSuchElement(Throwable t) {
    Throwable current = t;
    for (int depth = 0; current != null && depth < 5; depth++) {
      if (current instanceof java.util.NoSuchElementException) return true;
      current = current.getCause();
    }
    return false;
  }

  // ---- folder construction ---------------------------------------------------

  private static List<Object> appendCustomFolders(List<?> nativeFolders, List<?> items)
      throws Exception {
    if (!enabled) {
      nativeActive = false;
      return new ArrayList<>(nativeFolders);
    }
    // Labs folder feature off -> LINE builds only the All folder. Do not append then; the
    // overlay fallback (with its Labs hint chip) is the better UX in that state.
    boolean hasNativeFolders = false;
    for (Object folder : nativeFolders) {
      try {
        short id = folderIdField.getShort(folder);
        if (id >= 9001 && id <= 9004) hasNativeFolders = true;
      } catch (Throwable ignored) {
        // Foreign object in the list: model changed under us, bail to fallback.
        nativeActive = false;
        return new ArrayList<>(nativeFolders);
      }
    }
    if (!hasNativeFolders) {
      nativeActive = false;
      return new ArrayList<>(nativeFolders);
    }

    Categories.Config snapshot = config;
    ArrayList<Object> out = new ArrayList<>(nativeFolders);
    // Dynamic folder (0.8.0): native -> 未讀 -> custom -> edit. (@我 removed in 0.8.3.)
    if (showUnreadFolder) {
      ArrayList<Object> unreadItems = new ArrayList<>();
      for (Object item : items) if (itemHasUnread(item)) unreadItems.add(item);
      out.add(makeFolder(UNREAD_FOLDER_ID, FAKE_RES_ID_BASE + 200,
          unreadItems, !unreadItems.isEmpty()));
    }
    for (int i = 0; i < snapshot.categories.size(); i++) {
      Categories.Category category = snapshot.categories.get(i);
      ArrayList<Object> folderItems = new ArrayList<>();
      boolean greenDot = false;
      for (Object item : items) {
        String chatId = itemChatId(item);
        if (chatId != null && snapshot.isAssigned(chatId, category.id)) {
          folderItems.add(item);
          if (!greenDot && itemHasUnread(item)) greenDot = true;
        }
      }
      out.add(makeFolder(CUSTOM_FOLDER_ID_BASE + i, FAKE_RES_ID_BASE + i, folderItems, greenDot));
    }
    out.add(makeFolder(
        EDIT_FOLDER_ID,
        FAKE_RES_ID_BASE + snapshot.categories.size(),
        new ArrayList<>(),
        false));
    nativeActive = true;
    status("native-active", "true");
    return out;
  }

  /**
   * Instantiates a FriendChatFolder (any concrete subclass works; rendering/filtering only
   * read the base fields) and rewrites its final id/title fields via Unsafe, since the native
   * constructors hard-code 9000-9004 and real string resIds.
   */
  private static Object makeFolder(int folderId, int titleResId, ArrayList<Object> items,
      boolean greenDot) throws Exception {
    Object folder = friendFolderCtor.newInstance(items, greenDot);
    Object unsafe = unsafe();
    if (unsafe != null) {
      putShort(unsafe, folder, folderIdField, (short) folderId);
      putInt(unsafe, folder, folderTitleField, titleResId);
      putBoolean(unsafe, folder, folderDotField, greenDot);
      putObject(unsafe, folder, folderItemsField, items);
      putObject(unsafe, folder, friendItemsField, items);
    } else {
      // Reflection fallback: Android allows setting non-static final fields once accessible.
      folderIdField.setShort(folder, (short) folderId);
      folderTitleField.setInt(folder, titleResId);
      folderDotField.setBoolean(folder, greenDot);
      folderItemsField.set(folder, items);
      friendItemsField.set(folder, items);
    }
    return folder;
  }

  private static volatile Object unsafeInstance;
  private static volatile boolean unsafeTried;

  private static Object unsafe() {
    if (!unsafeTried) {
      unsafeTried = true;
      try {
        Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
        Field theUnsafe = unsafeClass.getDeclaredField("theUnsafe");
        theUnsafe.setAccessible(true);
        unsafeInstance = theUnsafe.get(null);
      } catch (Throwable t) {
        Log.w(TAG, "NativeFolders: Unsafe unavailable, using reflection", t);
      }
    }
    return unsafeInstance;
  }

  private static long fieldOffset(Object unsafe, Field field) throws Exception {
    return (Long) unsafe.getClass()
        .getMethod("objectFieldOffset", Field.class)
        .invoke(unsafe, field);
  }

  private static void putShort(Object unsafe, Object obj, Field field, short value)
      throws Exception {
    unsafe.getClass()
        .getMethod("putShort", Object.class, long.class, short.class)
        .invoke(unsafe, obj, fieldOffset(unsafe, field), value);
  }

  private static void putInt(Object unsafe, Object obj, Field field, int value) throws Exception {
    unsafe.getClass()
        .getMethod("putInt", Object.class, long.class, int.class)
        .invoke(unsafe, obj, fieldOffset(unsafe, field), value);
  }

  private static void putBoolean(Object unsafe, Object obj, Field field, boolean value)
      throws Exception {
    unsafe.getClass()
        .getMethod("putBoolean", Object.class, long.class, boolean.class)
        .invoke(unsafe, obj, fieldOffset(unsafe, field), value);
  }

  private static void putObject(Object unsafe, Object obj, Field field, Object value)
      throws Exception {
    unsafe.getClass()
        .getMethod("putObject", Object.class, long.class, Object.class)
        .invoke(unsafe, obj, fieldOffset(unsafe, field), value);
  }

  // ---- chat item identity ------------------------------------------------------

  /**
   * Chat list items (u52.l subclasses) wrap a ChatCommonItem whose first field is the chatId
   * String — the same id stored in naver_line.chat.chat_id and used for assignments.
   * CheckableChatItem adds one more wrapper level. Walk field "a" until a String appears.
   */
  private static String itemChatId(Object item) {
    Object current = item;
    for (int depth = 0; depth < 4 && current != null; depth++) {
      if (current instanceof String) return (String) current;
      Field field = fieldA(current.getClass());
      if (field == null) return null;
      try {
        current = field.get(current);
      } catch (Throwable t) {
        return null;
      }
    }
    return current instanceof String ? (String) current : null;
  }

  private static boolean itemHasUnread(Object item) {
    Object current = item;
    for (int depth = 0; depth < 4 && current != null; depth++) {
      try {
        Method hasUnread = current.getClass().getMethod("g");
        if (hasUnread.getReturnType() == boolean.class) {
          return (Boolean) hasUnread.invoke(current);
        }
      } catch (Throwable ignored) {
        // Not a chat item level with an unread accessor; keep unwrapping.
      }
      Field field = fieldA(current.getClass());
      if (field == null) return false;
      try {
        current = field.get(current);
      } catch (Throwable t) {
        return false;
      }
    }
    return false;
  }

  private static Field fieldA(Class<?> type) {
    Field cached = itemFieldCache.get(type);
    if (cached != null) return cached;
    Class<?> current = type;
    while (current != null && current != Object.class) {
      try {
        Field field = current.getDeclaredField("a");
        field.setAccessible(true);
        itemFieldCache.put(type, field);
        return field;
      } catch (NoSuchFieldException e) {
        current = current.getSuperclass();
      } catch (Throwable t) {
        return null;
      }
    }
    return null;
  }

  // ---- refresh after config edits ------------------------------------------------

  /**
   * Rebuilds native folders after a category edit so chips/list update without waiting for
   * LINE's next chat-list emission. Runs the same folder builder (our hook appends fresh custom
   * folders) and pushes the result into the folders StateFlow.
   */
  static void refresh() {
    long defer = Animations.returnWorkDeferDelayMs();
    if (defer > 0) {
      if (!refreshDeferred) {
        refreshDeferred = true;
        mainHandler.postDelayed(() -> {
          refreshDeferred = false;
          refresh();
        }, defer + 50);
      }
      return;
    }
    if (!hooksInstalled || refreshing) return;
    Object viewModel = viewModelRef.get();
    List<?> items = lastItems;
    if (viewModel == null || items == null) return;
    refreshing = true;
    new Thread(() -> {
      try {
        Object rebuilt = buildFoldersMethod.invoke(viewModel, items);
        Object flow = foldersFlowField.get(viewModel);
        setFlowValue(flow, rebuilt);
      } catch (Throwable t) {
        Log.w(TAG, "NativeFolders refresh failed", t);
      } finally {
        refreshing = false;
      }
    }, "sakura-native-folders").start();
  }

  /** MutableStateFlow value write, obfuscated: k(null, value) in LINE 26.19.2/26.20.0. */
  private static void setFlowValue(Object flow, Object value) throws Exception {
    if (flow == null) return;
    try {
      Method k = flow.getClass().getMethod("k", Object.class, Object.class);
      k.setAccessible(true);
      k.invoke(flow, null, value);
      return;
    } catch (NoSuchMethodException ignored) {
      // Fall through to standard StateFlow API names.
    }
    try {
      Method setValue = flow.getClass().getMethod("setValue", Object.class);
      setValue.setAccessible(true);
      setValue.invoke(flow, value);
      return;
    } catch (NoSuchMethodException ignored) {
      // Fall through to CAS loop.
    }
    Method getValue = flow.getClass().getMethod("getValue");
    Method cas = flow.getClass().getMethod("d", Object.class, Object.class);
    getValue.setAccessible(true);
    cas.setAccessible(true);
    for (int i = 0; i < 16; i++) {
      Object current = getValue.invoke(flow);
      if (Boolean.TRUE.equals(cas.invoke(flow, current, value))) return;
    }
  }
}
