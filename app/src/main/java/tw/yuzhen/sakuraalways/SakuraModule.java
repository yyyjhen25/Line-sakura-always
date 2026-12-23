package tw.yuzhen.sakuraalways;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import io.github.libxposed.api.XposedModule;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;

/**
 * Draws falling sakura, snow, maple leaves or rain over LINE chat rooms, all year.
 *
 * <p>This intentionally does not try to unlock LINE's seasonal event. A local overlay is less
 * fragile than chasing a remote-config/date gate that LINE can change or remove at any time.
 * Effect, size, speed and density are chosen in the Sakura settings app and fetched here
 * on every chat resume, with a broadcast channel for live updates and as a fallback when the
 * settings content provider cannot be resolved from inside LINE.
 */
public final class SakuraModule extends XposedModule {

  private static final String TAG = "SakuraAlways";
  private static final String CHAT_ACTIVITY =
      "jp.naver.line.android.activity.chathistory.ChatHistoryActivity";
  private static final String OVERLAY_TAG = "tw.yuzhen.sakuraalways.overlay";

  private String processName;
  private boolean installed;
  private boolean receiverRegistered;
  private long lastSettingsRequestAt;
  private WeakReference<Activity> currentChatActivity = new WeakReference<>(null);
  private WeakReference<Activity> currentMainActivity = new WeakReference<>(null);
  private WeakReference<SakuraView> currentOverlay = new WeakReference<>(null);
  private volatile EffectSettings currentSettings;
  private static volatile EffectSettings lastKnownSettings;

  static EffectSettings lastKnownSettings() {
    return lastKnownSettings;
  }
  // Rate limits for unauthenticated request broadcasts (see below).
  private long lastChatListRequestAt;
  private long lastProbeRequestAt;

  private final BroadcastReceiver settingsReceiver =
      new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
          // This receiver is exported inside LINE and broadcasts carry no
          // verifiable sender, so any app can send these actions. Treat them
          // as untrusted pings: whitelist actions, rate-limit the expensive
          // ones, and never take authoritative values from the payload.
          try {
          String action = intent.getAction();
          long now = System.currentTimeMillis();
          if (Categories.ACTION_REQUEST_CHAT_LIST.equals(action)) {
            // Legit sender is a manual tap in the settings app; the export
            // itself only goes to the module app, never to the requester.
            if (now - lastChatListRequestAt < 10_000L) return;
            lastChatListRequestAt = now;
            ChatFolders.requestExport(context);
            return;
          }
          if (PerfDiag.ACTION_REQUEST_PERF.equals(action)) {
            PerfDiag.persistAndReport(true);
            return;
          }
          if (PerfDiag.ACTION_CLEAR_PERF.equals(action)) {
            PerfDiag.clear(context);
            return;
          }
          if (PerfGuard.ACTION_RESTART_LINE.equals(action)) {
            PerfGuard.manualRestart(context);
            return;
          }
          if (NativeProbe.ACTION_REQUEST_PROBE.equals(action)) {
            // Dex scan is expensive (10-30s); manual-only, at most 1/min.
            if (now - lastProbeRequestAt < 60_000L) return;
            lastProbeRequestAt = now;
            Activity activity = currentMainActivity.get();
            ClassLoader cl = activity != null
                ? activity.getClassLoader() : context.getClassLoader();
            NativeProbe.runAsync(context, cl);
            return;
          }
          if (!EffectSettings.ACTION_SETTINGS_CHANGED.equals(action)) return;
          // Audit: broadcast is only a ping; authoritative values come from the
          // caller-checked provider so other apps cannot spoof settings/key.
          EffectSettings settings = EffectSettings.queryProvider(context);
          if (settings == null) {
            // Provider unreachable: size-capped bundle fallback. Legacy
            // translation/LLM keys in old bundles are ignored by EffectSettings.
            settings = EffectSettings.fromBundle(intent.getExtras());
          }
          if (settings == null) return;
          settings = keepNewerCategories(context, settings);
          settings.saveCached(context);
          currentSettings = settings;
          lastKnownSettings = settings;
          Log.i(TAG, "Settings received: " + settings.effectiveEffect());
          EffectSettings applied = settings;
          Activity activity = currentChatActivity.get();
          if (activity != null && !activity.isFinishing()) {
            activity.runOnUiThread(() -> {
              applyChatOverlay(activity, applied);
            });
          }
          Activity main = currentMainActivity.get();
          if (main != null && !main.isFinishing()) {
            main.runOnUiThread(() -> applyMainOverlay(main, applied));
          }
          PerfDiag.setEnabled(context, settings.perfDiagEnabled);
          PerfGuard.setEnabled(context, settings.perfGuardEnabled);
          ChatFolders.updateSettings(settings);
          Animations.updateSettings(settings);
          } catch (Throwable t) {
            // Malformed/spoofed broadcast (e.g. unparcelable extras) must
            // never crash LINE; the next legit ping re-syncs.
            Log.w(TAG, "settings receiver guard", t);
          }
        }
      };

  @Override
  public void onModuleLoaded(ModuleLoadedParam param) {
    processName = param.getProcessName();
    log(Log.INFO, TAG, "Loaded in " + processName);
  }

  @Override
  public void onPackageReady(PackageReadyParam param) {
    if (installed || !EffectSettings.LINE_PACKAGE.equals(param.getPackageName())) return;
    if (!EffectSettings.LINE_PACKAGE.equals(processName)) return;

    try {
      Method onResume = Activity.class.getDeclaredMethod("onResume");
      Method onPause = Activity.class.getDeclaredMethod("onPause");

      hook(onResume)
          .intercept(
              chain -> {
                Object result = chain.proceed();
                try {
                Object target = chain.getThisObject();
                if (target instanceof Activity) {
                  Activity activity = (Activity) target;
                  log(Log.INFO, TAG, "Resume " + activity.getClass().getName());
                  registerSettingsReceiver(activity);
                  CrashCapture.install(activity);
                  CrashCapture.flushStoredReport(activity);
                  PerfDiag.onResume(activity);
                  PerfGuard.onResume(activity);
                  SettingsInject.onActivityResume(activity);
                  NativeFolders.reportStatus(activity);
                  // DexKit anchor resolution (1.6.8 probe, 1.6.11 takeover):
                  // once per process, delayed background thread, catch-all
                  // inside; never blocks startup.
                  DexKitProbe.maybeRun(activity);
                  if (isExcludedPreview(activity)) {
                    // 1.6.2: long-press preview / chat sub-screens are
                    // hands-off: no falling overlay, no category strip,
                    // do not overwrite current chat/main tracking.
                    detachOverlay(activity);
                    ChatFolders.detach(activity);
                  } else if (isChatActivity(activity)) {
                    currentChatActivity = new WeakReference<>(activity);
                    EffectSettings settings = loadSettings(activity);
                    currentSettings = settings;
          lastKnownSettings = settings;
                    applyChatOverlay(activity, settings);
                  } else {
                    // Attach to every non-chat-room activity; ChatFolders itself decides
                    // from on-screen signals whether the chat tab is showing and hides
                    // its category strip otherwise. It also reports the current page
                    // (0.8.1 per-page falling toggles).
                    currentMainActivity = new WeakReference<>(activity);
                    EffectSettings settings = loadSettings(activity);
                    currentSettings = settings;
          lastKnownSettings = settings;
                    ChatFolders.setPageListener((act, page) -> {
                      EffectSettings current = currentSettings;
                      if (current != null && currentMainActivity.get() == act) {
                        applyMainOverlay(act, current);
                      }
                    });
                    ChatFolders.attach(activity, settings);
                    if (isTrampoline(activity)) detachOverlay(activity);
                    else applyMainOverlay(activity, settings);
                    // 0.9.0 audit: probe is manual-only, no auto dex scan in production.
                  }
                }
                } catch (Throwable t) { log(Log.WARN, TAG, "resume hook guard", t); }
                return result;
              });

      hook(onPause)
          .intercept(
              chain -> {
                try {
                Object target = chain.getThisObject();
                if (target instanceof Activity) {
                  Activity activity = (Activity) target;
                  PerfDiag.onPause(activity);
                  PerfGuard.onPause(activity);
                  SettingsInject.onActivityPause(activity);
                  if (isExcludedPreview(activity)) {
                    detachOverlay(activity);
                    ChatFolders.detach(activity);
                  } else if (isChatActivity(activity)) {
                    detachOverlay(activity);
                    if (currentChatActivity.get() == target) {
                      currentChatActivity = new WeakReference<>(null);
                    }
                  } else {
                    detachOverlay(activity);
                    ChatFolders.detach(activity);
                    if (currentMainActivity.get() == target) {
                      currentMainActivity = new WeakReference<>(null);
                    }
                  }
                }
                } catch (Throwable t) { log(Log.WARN, TAG, "pause hook guard", t); }
                return chain.proceed();
              });

      // True native merge into LINE Labs chat folders; feature-detected, overlay fallback
      // in ChatFolders stays in charge whenever this does not match the LINE build.
      CrashCapture.install(null);
      NativeFolders.install(this, param.getClassLoader());
      // 0.6.0 animation settings; defaults are stock LINE, opt-in from the settings app.
      Animations.install(this, param.getClassLoader());
      // 1.2.0: Sakura row inside LINE's own Settings page, like Knot's.
      SettingsInject.install(this, param.getClassLoader());
      // Settings snapshot arrives via loadSettings()/broadcast on first resume.

      installed = true;
      log(Log.INFO, TAG, "Hooks installed");
    } catch (Throwable t) {
      log(Log.ERROR, TAG, "Failed to install hooks", t);
    }
  }

  /** Chat room overlay follows the 聊天室 page toggle (0.8.1). */
  private void applyChatOverlay(Activity activity, EffectSettings settings) {
    if (settings.pageEnabled(EffectSettings.PAGE_CHAT_ROOM)) {
      attachOverlay(activity, settings);
    } else {
      detachOverlay(activity);
    }
  }

  /**
   * Non-chat overlay follows the detected page's toggle. Sub-activities without the
   * bottom tab bar count as 其他頁面; the main activity waits for page detection
   * (last known page is kept across resumes, so returning to LINE is instant).
   */
  private void applyMainOverlay(Activity activity, EffectSettings settings) {
    int page;
    if (activity.getClass().getSimpleName().contains("MainActivity")) {
      page = ChatFolders.currentPage();
      if (page == EffectSettings.PAGE_UNKNOWN) {
        detachOverlay(activity);
        return;
      }
    } else {
      page = EffectSettings.PAGE_OTHER;
    }
    if (settings.pageEnabled(page)) attachOverlay(activity, settings);
    else detachOverlay(activity);
  }

  private static boolean isTrampoline(Activity activity) {
    String name = activity.getClass().getName();
    return name.contains("LaunchActivity") || name.contains("Trampoline")
        || name.contains("ProxyActivity") || name.contains("Redirect");
  }

  private static boolean isChatActivity(Activity activity) {
    String name = activity.getClass().getName();
    // 1.6.2: ONLY the real chat. The old contains(".chathistory.")
    // routed ChatHistoryPreviewActivity through the chat overlay and
    // overwrote currentChatActivity on every long-press preview.
    return CHAT_ACTIVITY.equals(name)
        || name.endsWith(".ChatHistoryActivity");
  }

  private static boolean isExcludedPreview(Activity activity) {
    String name = activity.getClass().getName();
    String simple = activity.getClass().getSimpleName();
    if (simple.contains("Preview") || simple.contains("ChatMenu")) return true;
    return name.contains(".chathistory.")
        && !name.endsWith(".ChatHistoryActivity")
        && !name.endsWith(".ChatHistoryActivityLaunchActivity");
  }

  /**
   * Provider first, then the cache from the last broadcast. When the provider is unreachable we
   * also ask the settings app to broadcast the current values, which updates the overlay live.
   */
  private EffectSettings loadSettings(Activity activity) {
    EffectSettings fromProvider = EffectSettings.queryProvider(activity);
    if (fromProvider != null) {
      fromProvider = keepNewerCategories(activity, fromProvider);
      fromProvider.saveCached(activity);
      Animations.updateSettings(fromProvider);
      PerfDiag.setEnabled(activity, fromProvider.perfDiagEnabled);
      PerfGuard.setEnabled(activity, fromProvider.perfGuardEnabled);
      return fromProvider;
    }
    requestSettingsBroadcast(activity);
    EffectSettings cached = EffectSettings.loadCached(activity);
    Animations.updateSettings(cached);
    PerfDiag.setEnabled(activity, cached.perfDiagEnabled);
    PerfGuard.setEnabled(activity, cached.perfGuardEnabled);
    return cached;
  }

  /**
   * A settings broadcast/provider read can carry a category config older than an edit just
   * made inside LINE (before the settings app received the sync). Keep whichever is newer so
   * the LINE-side cache is never rolled back.
   */
  private EffectSettings keepNewerCategories(Context context, EffectSettings incoming) {
    try {
      String cached = EffectSettings.loadCached(context).categoriesJson;
      String newer = Categories.newerConfigJson(cached, incoming.categoriesJson);
      if (newer != null && !newer.equals(incoming.categoriesJson)) {
        return incoming.withCategoriesJson(newer);
      }
    } catch (Throwable t) {
      Log.w(TAG, "keepNewerCategories failed", t);
    }
    return incoming;
  }

  private void requestSettingsBroadcast(Activity activity) {
    long now = System.currentTimeMillis();
    if (now - lastSettingsRequestAt < 10_000L) return;
    lastSettingsRequestAt = now;
    try {
      Intent request = new Intent(EffectSettings.ACTION_REQUEST_SETTINGS);
      request.setClassName(
          EffectSettings.MODULE_PACKAGE, EffectSettings.MODULE_PACKAGE + ".SettingsRequestReceiver");
      activity.sendBroadcast(request);
    } catch (Throwable t) {
      Log.w(TAG, "Could not request settings broadcast", t);
    }
  }

  private void registerSettingsReceiver(Activity activity) {
    if (receiverRegistered) return;
    try {
      Context appContext = activity.getApplicationContext();
      IntentFilter filter = new IntentFilter(EffectSettings.ACTION_SETTINGS_CHANGED);
      filter.addAction(Categories.ACTION_REQUEST_CHAT_LIST);
      filter.addAction(NativeProbe.ACTION_REQUEST_PROBE);
      filter.addAction(PerfDiag.ACTION_REQUEST_PERF);
      filter.addAction(PerfDiag.ACTION_CLEAR_PERF);
      filter.addAction(PerfGuard.ACTION_RESTART_LINE);
      if (Build.VERSION.SDK_INT >= 33) {
        appContext.registerReceiver(settingsReceiver, filter, Context.RECEIVER_EXPORTED);
      } else {
        appContext.registerReceiver(settingsReceiver, filter);
      }
      receiverRegistered = true;
    } catch (Throwable t) {
      Log.w(TAG, "Could not register settings receiver", t);
    }
  }

  private void attachOverlay(Activity activity, EffectSettings settings) {
    try {
      View decor = activity.getWindow().getDecorView();
      if (!(decor instanceof ViewGroup)) return;
      ViewGroup root = (ViewGroup) decor;
      // 1.6.1: dedupe — a second tagged overlay in the same decor (attach
      // race / missed detach) is a stale full-screen layer; keep only the
      // first, remove the rest, and re-assert touch-through on the keeper.
      View existing = null;
      for (int i = root.getChildCount() - 1; i >= 0; i--) {
        View child = root.getChildAt(i);
        if (!OVERLAY_TAG.equals(child.getTag())) continue;
        if (existing == null) {
          existing = child;
        } else {
          if (child instanceof SakuraView) ((SakuraView) child).stop();
          root.removeView(child);
          SakuraView.countStaleOverlayRemoved();
        }
      }

      if (settings.isOff()) {
        if (existing instanceof SakuraView) {
          ((SakuraView) existing).stop();
          root.removeView(existing);
        } else if (existing != null) {
          root.removeView(existing);
          SakuraView.countStaleOverlayRemoved();
        }
        currentOverlay = new WeakReference<>(null);
        PerfDiag.setOverlayActive(false);
        return;
      }

      if (existing instanceof SakuraView) {
        SakuraView overlay = (SakuraView) existing;
        SakuraView.makeTouchThrough(overlay);
        overlay.setSettings(settings);
        overlay.bringToFront();
        overlay.start();
        currentOverlay = new WeakReference<>(overlay);
        PerfDiag.setOverlayActive(true);
        return;
      }

      if (existing != null) {
        // Tagged but not a SakuraView: stale layer from another shape.
        root.removeView(existing);
        SakuraView.countStaleOverlayRemoved();
      }
      SakuraView overlay = new SakuraView(activity);
      overlay.setTag(OVERLAY_TAG);
      SakuraView.makeTouchThrough(overlay);
      overlay.setSettings(settings);
      root.addView(
          overlay,
          new ViewGroup.LayoutParams(
              ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
      overlay.bringToFront();
      overlay.start();
      currentOverlay = new WeakReference<>(overlay);
      PerfDiag.setOverlayActive(true);
      Log.i(TAG, "Overlay attached: " + settings.effectiveEffect());
    } catch (Throwable t) {
      Log.e(TAG, "Failed to attach overlay", t);
    }
  }

  private void detachOverlay(Activity activity) {
    try {
      View decor = activity.getWindow().getDecorView();
      if (!(decor instanceof ViewGroup)) return;
      ViewGroup root = (ViewGroup) decor;
      // 1.6.1: remove EVERY tagged overlay, not just the first found —
      // duplicates must not survive pause into the next screen.
      boolean removedAny = false;
      for (int i = root.getChildCount() - 1; i >= 0; i--) {
        View child = root.getChildAt(i);
        if (!OVERLAY_TAG.equals(child.getTag())) continue;
        if (child instanceof SakuraView) ((SakuraView) child).stop();
        root.removeView(child);
        if (currentOverlay.get() == child) currentOverlay = new WeakReference<>(null);
        removedAny = true;
      }
      if (removedAny) PerfDiag.setOverlayActive(false);
      SakuraView.pruneOrphans();
    } catch (Throwable t) {
      Log.e(TAG, "Failed to detach overlay", t);
    }
  }
}
