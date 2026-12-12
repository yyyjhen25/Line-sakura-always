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
 * Effect, size, speed and density are chosen in the Sakura Always settings app and fetched here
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
  private WeakReference<SakuraView> currentOverlay = new WeakReference<>(null);

  private final BroadcastReceiver settingsReceiver =
      new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
          EffectSettings settings = EffectSettings.fromBundle(intent.getExtras());
          if (settings == null) return;
          settings.saveCached(context);
          Log.i(TAG, "Settings received: " + settings.effect);
          Activity activity = currentChatActivity.get();
          if (activity != null && !activity.isFinishing()) {
            activity.runOnUiThread(() -> attachOverlay(activity, settings));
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
                Object target = chain.getThisObject();
                if (target instanceof Activity) {
                  Activity activity = (Activity) target;
                  log(Log.INFO, TAG, "Resume " + activity.getClass().getName());
                  if (isChatActivity(activity)) {
                    currentChatActivity = new WeakReference<>(activity);
                    registerSettingsReceiver(activity);
                    attachOverlay(activity, loadSettings(activity));
                  }
                }
                return result;
              });

      hook(onPause)
          .intercept(
              chain -> {
                Object target = chain.getThisObject();
                if (target instanceof Activity && isChatActivity((Activity) target)) {
                  detachOverlay((Activity) target);
                  if (currentChatActivity.get() == target) {
                    currentChatActivity = new WeakReference<>(null);
                  }
                }
                return chain.proceed();
              });

      installed = true;
      log(Log.INFO, TAG, "Hooks installed");
    } catch (Throwable t) {
      log(Log.ERROR, TAG, "Failed to install hooks", t);
    }
  }

  private static boolean isChatActivity(Activity activity) {
    String name = activity.getClass().getName();
    return CHAT_ACTIVITY.equals(name)
        || name.endsWith(".ChatHistoryActivity")
        || name.contains(".chathistory.");
  }

  /**
   * Provider first, then the cache from the last broadcast. When the provider is unreachable we
   * also ask the settings app to broadcast the current values, which updates the overlay live.
   */
  private EffectSettings loadSettings(Activity activity) {
    EffectSettings fromProvider = EffectSettings.queryProvider(activity);
    if (fromProvider != null) {
      fromProvider.saveCached(activity);
      return fromProvider;
    }
    requestSettingsBroadcast(activity);
    return EffectSettings.loadCached(activity);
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
      View existing = root.findViewWithTag(OVERLAY_TAG);

      if (settings.isOff()) {
        if (existing instanceof SakuraView) {
          ((SakuraView) existing).stop();
          root.removeView(existing);
        }
        currentOverlay = new WeakReference<>(null);
        return;
      }

      if (existing instanceof SakuraView) {
        SakuraView overlay = (SakuraView) existing;
        overlay.setSettings(settings);
        overlay.bringToFront();
        overlay.start();
        currentOverlay = new WeakReference<>(overlay);
        return;
      }

      SakuraView overlay = new SakuraView(activity);
      overlay.setTag(OVERLAY_TAG);
      overlay.setClickable(false);
      overlay.setFocusable(false);
      overlay.setFocusableInTouchMode(false);
      overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
      overlay.setSettings(settings);
      root.addView(
          overlay,
          new ViewGroup.LayoutParams(
              ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
      overlay.bringToFront();
      overlay.start();
      currentOverlay = new WeakReference<>(overlay);
      Log.i(TAG, "Overlay attached: " + settings.effect);
    } catch (Throwable t) {
      Log.e(TAG, "Failed to attach overlay", t);
    }
  }

  private void detachOverlay(Activity activity) {
    try {
      View decor = activity.getWindow().getDecorView();
      if (!(decor instanceof ViewGroup)) return;
      ViewGroup root = (ViewGroup) decor;
      View existing = root.findViewWithTag(OVERLAY_TAG);
      if (existing instanceof SakuraView) {
        ((SakuraView) existing).stop();
        root.removeView(existing);
        if (currentOverlay.get() == existing) currentOverlay = new WeakReference<>(null);
      }
    } catch (Throwable t) {
      Log.e(TAG, "Failed to detach overlay", t);
    }
  }
}
