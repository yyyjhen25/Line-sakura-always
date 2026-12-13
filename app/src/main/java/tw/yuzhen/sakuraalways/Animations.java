package tw.yuzhen.sakuraalways;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Intent;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.SystemClock;
import android.os.Looper;
import android.util.Log;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.ViewConfiguration;
import android.view.View;
import android.view.ViewGroup;
import android.view.PixelCopy;
import android.view.ViewPropertyAnimator;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.view.animation.Animation;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;
import io.github.libxposed.api.XposedModule;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 0.7.0: swipe-back reveals the LIVE list via translucent chat window
 * (convertToTranslucent); snapshot/return-cover are fallback only, removing
 * the return flash seen vs iOS LINE video.
 *
 * Animation settings inside LINE (0.6.0): global animation speed, iOS-like screen transitions,
 * and best-effort message / sticker / folder-switch / bottom-nav animation.
 *
 * <p>Defaults reproduce stock LINE exactly; nothing here changes behavior until the user opts
 * in on the settings app's 「動畫」 page (or taps a preset). Every hook is independently
 * installed inside try/catch, reads the current {@link EffectSettings} snapshot, and falls
 * back to the original call on any failure — animation settings must never crash LINE, and
 * must never disturb falling effects or native folders.
 *
 * <p>0.6.3: iOS transitions use <em>system</em> window animations
 * ({@code overridePendingTransition} with LINE's own anim resources resolved by name, or
 * framework {@code android.R.anim} fallbacks) so SurfaceFlinger composites the two windows
 * instead of this process redrawing both Compose hierarchies every frame — the programmatic
 * content-view animation (0.6.0-0.6.2) was still visibly janky. System anim durations are
 * fixed by the resource, so global speed does not scale the transition itself. The old
 * programmatic path remains only as a fallback if no system anims resolve. Chat rooms also
 * get Telegram-style swipe-right-to-go-back (interactive drag from anywhere on the chat,
 * snap-back or slide-out finish), gated by its own toggle.
 *
 * <p>0.6.4: swipe-back was ineffective as a 28dp left-edge gesture — that strip overlaps
 * Android's system gesture-navigation back zone, so the system often consumed the swipe
 * before LINE saw a usable drag, and users naturally start the drag mid-screen (as in
 * Telegram). The gesture now starts anywhere on the chat content with direction locking,
 * is observed at both Activity.dispatchTouchEvent and the chat decor's
 * View.dispatchTouchEvent (in case a LINE activity overrides dispatch without calling
 * super), and reveals an in-memory snapshot of the chat list underneath with parallax,
 * matching Telegram. The snapshot is captured with PixelCopy when leaving the list,
 * kept only in memory, and cleared when the list resumes.
 *
 * <p>0.6.5 polish from user video: swipe-back translates the decor's direct child
 * (header included, no garbled double title), snapshot is captured before the enter
 * transition / after the list settles and placed at exact decor bounds (no offset or
 * duplicated edges), falling overlay is hidden (not just paused) during drag+release,
 * MOVE updates coalesce per vsync, release is one physics-timed animator for all
 * layers ending snapshot exactly at 0/alpha 1 before finish (no jump/flash).
 *
 * <p>0.6.6 radical simplification after glitches persisted: no parallax/dim/alpha
 * animation at all — the list snapshot is static at its exact final position and
 * only the chat layer group (every decor child except snapshot/shadow/overlay)
 * translates. Snapshot captures the visible content frame only (status bar
 * excluded) at quarter resolution and is placed at the chat's visible-frame
 * bounds so the bottom nav aligns at finish. Falling overlay instances are
 * tracked in a strong registry and set GONE with layer cleared during drag.
 *
 * <p>0.6.7 release-flash fix: completing swipe-back is atomic. The chat layer
 * animates monotonically to full width and finish() is called while it is still
 * off-screen; translations/snapshot are NOT restored or removed until onDestroy.
 * Restoring them synchronously after finish() (0.6.6) repainted the whole chat
 * for several frames before Android removed the window.
 *
 * <p>0.6.8 sharp snapshot + exit-flash fix: the revealed list was blurry because
 * the snapshot was quarter-resolution upscaled 4x, and the list flashed once
 * after slide-out when the blurry/stale snapshot was swapped for the real list
 * (and when MainActivity resume recycled the bitmap still shown in the dying
 * chat window). The snapshot is now full-resolution (HARDWARE bitmap via
 * PixelCopy, ARGB_8888 fallback), displayed 1:1 at the exact source frame size,
 * force-recaptured fresh right before opening a chat (generation-guarded so a
 * stale settled capture cannot win), texture-uploaded at drag start, and never
 * recycled while visible. Exit waits one vsync after slide-out so the
 * compositor presents the final frame before the window is removed.
 *
 * <p>0.6.9 return cover: the revealed list is sharp now, but after exit LINE
 * visibly reloads it once (rows/chips redraw under the returning window).
 * The same full-res snapshot is handed to MainActivity and overlaid at the
 * identical bounds for ~350-600ms on swipe return only, masking the reload;
 * non-essential module work (folder rebuild, chip scan, chat-list export,
 * folder-switch animation, bottom-nav observer) is deferred/suppressed in
 * that window. Normal back-button returns are untouched.
 *
 * <p>Global speed scales durations at {@code setDuration} on ValueAnimator / ObjectAnimator /
 * AnimatorSet / ViewPropertyAnimator / view Animation. Our own animators are excluded by stack
 * inspection (falling effects use Choreographer and are unaffected anyway; our transition
 * durations already fold the speed in). Compose-internal animations run on Compose's own
 * frame clock and are not scaled — a known limitation, noted in the README.
 *
 * <p>Message bounce, sticker speed and bottom-nav bounce are experimental best-effort: LINE's
 * chat is Compose-rendered (no per-message views to animate reliably) and animated stickers
 * use LINE-internal decoders, so those paths hook what is safely observable (new chat child
 * views, sticker-stack animation durations, Lottie speed, bottom-tab touch observation) and
 * silently do nothing when the shape is not there.
 */
final class Animations {

  private static final String TAG = "SakuraAlways";
  private static final String DIM_TAG = "tw.yuzhen.sakuraalways.anim_dim";
  private static final String RETURN_COVER_TAG = "tw.yuzhen.sakuraalways.return_cover";
  private static final long PUSH_BASE_MS = 300;
  private static final long ZOOM_BASE_MS = 280;
  // Cached interpolators: allocating a PathInterpolator per animation (and per dim /
  // parallax / folder slide) is pure GC churn on the transition hot path.
  private static final PathInterpolator IOS_CURVE = new PathInterpolator(0.32f, 0.72f, 0f, 1f);
  private static final OvershootInterpolator ZOOM_SPRING = new OvershootInterpolator(0.9f);
  private static final OvershootInterpolator MESSAGE_SPRING = new OvershootInterpolator(1.4f);
  private static final OvershootInterpolator NAV_SPRING = new OvershootInterpolator(2.2f);
  private static final long POP_TIMEOUT_MS = 900;

  private static volatile EffectSettings settings = EffectSettings.defaults();
  // 0.9.5: cached "both speeds at 100%" so the setDuration hooks (fired for every
  // animator LINE creates) are a single volatile read + proceed() at defaults --
  // no arg fetch/unbox, no settings field reads, no try/catch on the hot path.
  // Kept in sync by updateSettings(), the only writer of settings.
  private static volatile boolean durationHookPassthrough =
      settings.animSpeedPercent == 100 && settings.stickerSpeedPercent == 100;
  private static volatile boolean installed;
  private static final Map<String, String> hookStatus = new ConcurrentHashMap<>();
  private static final Handler mainHandler = new Handler(Looper.getMainLooper());

  // Activity tracking for transitions / folder slide / bottom nav.
  private static WeakReference<Activity> lastResumed = new WeakReference<>(null);
  private static WeakReference<Activity> previousActivity = new WeakReference<>(null);
  private static final Set<Activity> pendingEnter =
      java.util.Collections.newSetFromMap(new WeakHashMap<>());
  private static final Set<Activity> finishingAnimated =
      java.util.Collections.newSetFromMap(new WeakHashMap<>());
  private static final Set<Activity> finishAllowed =
      java.util.Collections.newSetFromMap(new WeakHashMap<>());
  private static final Map<Activity, Drawable> savedWindowBg = new WeakHashMap<>();
  private static long lastFolderId = -1;
  private static volatile int transitionExcludedCount;
  private static volatile String lastTransition = "none";
  private static volatile String lastTransitionFrames = "n/a";
  // True while an enter/pop transition is animating: falling particles pause, folder
  // slide and message bounce stand down, so the transition owns the frame budget.
  private static volatile boolean transitionRunning;
  // System window-animation resources (0.6.3), resolved once from LINE's package.
  private static volatile boolean systemAnimsResolved;
  private static volatile String transitionMode = "unresolved";
  private static int animPushEnter, animPushExit, animPopEnter, animPopExit;
  private static int animZoomEnter, animZoomExit;
  private static String systemAnimNames = "";
  /** True while WE call overridePendingTransition, so our hook lets it through. */
  private static final ThreadLocal<Boolean> internalOverride = new ThreadLocal<>();
  private static int transitionGeneration;
  private static final Map<View, Integer> savedLayerType = new WeakHashMap<>();

  private Animations() {}

  static boolean isSwipeDragging() {
    return swipeDragging;
  }

  static void updateSettings(EffectSettings newSettings) {
    if (newSettings != null) {
      boolean wasSwipeBack = settings.swipeBack;
      settings = newSettings;
      durationHookPassthrough =
          newSettings.animSpeedPercent == 100 && newSettings.stickerSpeedPercent == 100;
      if (wasSwipeBack && !newSettings.swipeBack) {
        // Swipe-back turned off while a chat window is translucent: convert
        // back and restore the opaque window so the list activity does not
        // stay started underneath (and the chat can never sit transparent)
        // for the rest of the session. Mid-drag/completing is left to
        // cleanupSwipeViews / onDestroy, which apply the same restore.
        Activity chat = lastChatActivity.get();
        if (chat != null) {
          mainHandler.post(() -> {
            if (chat.isDestroyed() || chat.isFinishing()) return;
            if (swipeDragging || swipeCompleting || swipeFinishing.contains(chat)) return;
            if (translucentState.containsKey(chat)) {
              restoreOpaqueChat(chat, "off (restored opaque)");
            }
          });
        }
      }
    }
  }

  private static void status(String hook, String value) {
    hookStatus.put(hook, value);
  }

  static String hookStatusText() {
    String[] order = {
      "anim-global-speed", "anim-transition", "anim-message (experimental)",
      "anim-sticker (experimental)", "anim-folder-switch", "anim-bottom-nav (experimental)",
      "anim-swipe-back"
    };
    StringBuilder out = new StringBuilder();
    for (String hook : order) {
      out.append("  ").append(hook).append(": ")
          .append(hookStatus.getOrDefault(hook, "not attempted")).append('\n');
    }
    EffectSettings s = settings;
    out.append("  anim-settings: speed=").append(s.animSpeedPercent)
        .append(" transition=").append(s.transitionStyle)
        .append(" message=").append(s.messageAnim)
        .append(" sticker=").append(s.stickerSpeedPercent)
        .append(" folderSwitch=").append(s.folderSwitchAnim)
        .append(" bottomNav=").append(s.bottomNavBounce)
        .append(" swipeBack=").append(s.swipeBack)
        .append("\n  anim-transition-mode: ").append(transitionMode)
        .append(systemAnimNames.isEmpty() ? "" : " (" + systemAnimNames + ")")
        .append("\n  anim-swipe-back-last: ").append(lastSwipeBack)
        .append("\n  anim-swipe-snapshot: ").append(listSnapshot != null ? "available" : "none")
        .append(" from=").append(snapshotFrom)
        .append(" chat-decor=").append(swipeDecorClass)
        .append("\n  anim-transition-excluded: ").append(transitionExcludedCount)
        .append(" last-transition: ").append(lastTransition)
        .append("\n  anim-transition-frames: ").append(lastTransitionFrames)
        .append("\n  anim-swipe-frames: ").append(lastSwipeFrames)
        .append("\n  anim-swipe-release: ").append(lastSwipeReleaseSequence)
        .append("\n  anim-swipe-mode: ").append(swipeMode)
        .append("\n  anim-return-cover: ").append(lastReturnCover)
        .append("\n  anim-overlay-hidden: count=").append(SakuraView.lastOverlayHiddenCount())
        .append(" calls=").append(SakuraView.overlayHideCalls())
        .append(" instances=").append(SakuraView.overlayInstanceCount())
        .append("\n  anim-snapshot-size: bmp=")
        .append(listSnapshot != null ? listSnapshot.getWidth() + "x" + listSnapshot.getHeight() : "none")
        .append(" src=").append(snapshotSourceWidth).append("x").append(snapshotSourceHeight)
        .append(" decor=").append(swipeDecorWidth).append("x").append(swipeDecorHeight)
        .append(" cfg=").append(snapshotConfigName).append(" scale=1.0");
    out.append("\n").append(Translate.diagnostics(settings));
    return out.toString();
  }

  // ---- installation ---------------------------------------------------------

  static void install(XposedModule module, ClassLoader classLoader) {
    if (installed) return;
    installed = true;
    installGlobalSpeed(module);
    installTransitions(module);
    installSwipeBack(module);
    installSticker(module, classLoader);
    // Message bounce / folder switch / bottom nav ride the activity tracking below and
    // the NativeFolders selection hook; they need no LINE-internal shapes.
    status("anim-message (experimental)", "installed (hierarchy observer)");
    status("anim-folder-switch", "installed");
    status("anim-bottom-nav (experimental)", "installed (touch observer)");
    Log.i(TAG, "Animations hooks installed");
  }

  /**
   * Scales animation durations. 100% = untouched original call, 0% = instant (duration 0,
   * except infinite-repeat animators such as loading spinners, which keep their duration so
   * they cannot busy-spin), 200% = half duration. Sticker-stack animations use the sticker
   * speed instead. Our own module animators are never scaled.
   */
  private static void installGlobalSpeed(XposedModule module) {
    int ok = 0;
    ok += hookSetDuration(module, ValueAnimator.class, long.class) ? 1 : 0;
    ok += hookSetDuration(module, ObjectAnimator.class, long.class) ? 1 : 0;
    ok += hookSetDuration(module, AnimatorSet.class, long.class) ? 1 : 0;
    ok += hookSetDuration(module, ViewPropertyAnimator.class, long.class) ? 1 : 0;
    ok += hookSetDuration(module, Animation.class, long.class) ? 1 : 0;
    status("anim-global-speed", ok > 0 ? "installed (" + ok + "/5 setDuration hooks)"
        : "FAILED no setDuration hook");
  }

  private static boolean hookSetDuration(XposedModule module, Class<?> type, Class<?> param) {
    try {
      Method setDuration = type.getDeclaredMethod("setDuration", param);
      setDuration.setAccessible(true);
      module.hook(setDuration).intercept(chain -> {
        // Zero-cost default path (0.9.5): speed=100% and sticker=100% means the
        // original duration is always kept, so proceed before touching args.
        if (durationHookPassthrough) return chain.proceed();
        try {
          Object arg = chain.getArg(0);
          if (!(arg instanceof Number)) return chain.proceed();
          long duration = ((Number) arg).longValue();
          long scaled = scaleDuration(duration, chain.getThisObject());
          if (scaled == duration) return chain.proceed();
          return chain.proceed(new Object[] {scaled});
        } catch (Throwable t) {
          return chain.proceed();
        }
      });
      return true;
    } catch (Throwable t) {
      Log.w(TAG, "Animations setDuration hook failed for " + type.getName(), t);
      return false;
    }
  }

  private static long scaleDuration(long duration, Object animator) {
    if (duration <= 0) return duration;
    EffectSettings s = settings;
    int percent = s.animSpeedPercent;
    if (percent == 100 && s.stickerSpeedPercent == 100) return duration;
    // Hot path (sticker speed at default): no stack walk at all. getStackTrace() plus a
    // toLowerCase() per frame was measurable jank when LINE creates many animators.
    // Our own animators get scaled too, which is harmless: transitionDuration() already
    // folds the speed in, so they simply run a touch faster instead of exactly once.
    if (s.stickerSpeedPercent != 100 && stackContainsSticker()) {
      percent = s.stickerSpeedPercent;
    }
    if (percent == 100) return duration;
    if (percent <= 0) {
      // Instant, but never zero an infinite-repeat animator (loading spinners would spin
      // the CPU); those keep their original duration.
      if (animator instanceof ValueAnimator
          && ((ValueAnimator) animator).getRepeatCount() == ValueAnimator.INFINITE) {
        return duration;
      }
      return 0;
    }
    return Math.max(1, Math.round(duration * 100.0 / percent));
  }

  /** Duration for our own transitions, folding the global speed in exactly once. */
  private static long transitionDuration(long baseMs) {
    int percent = settings.animSpeedPercent;
    if (percent <= 0) return 0;
    long scaled = Math.round(baseMs * 100.0 / percent);
    return Math.max(80, Math.min(800, scaled));
  }

  private static boolean iosTransition() {
    String style = settings.transitionStyle;
    return EffectSettings.TRANSITION_IOS_PUSH.equals(style)
        || EffectSettings.TRANSITION_IOS_ZOOM.equals(style);
  }

  private static boolean noTransition() {
    return EffectSettings.TRANSITION_NONE.equals(settings.transitionStyle)
        || settings.animSpeedPercent <= 0;
  }

  // ---- iOS-like transitions ---------------------------------------------------

  private static void installTransitions(XposedModule module) {
    int ok = 0;
    // Transition setup runs after onPostCreate, never during onCreate: the Activity
    // base-class onCreate hook fires before subclass onCreate bodies finish, and touching
    // window/decor/content there (findViewById installs the decor) makes LINE's later
    // requestWindowFeature() throw "requestFeature() must be called before adding
    // content" — the 0.6.0 ChatHistoryActivityLaunchActivity crash. onPostCreate is
    // called after the whole onCreate chain, when window features are settled.
    try {
      Method onPostCreate =
          Activity.class.getDeclaredMethod("onPostCreate", android.os.Bundle.class);
      onPostCreate.setAccessible(true);
      module.hook(onPostCreate).intercept(chain -> {
        Object result = chain.proceed();
        Activity activity = (Activity) chain.getThisObject();
        try {
          if (isTrampoline(activity)) {
            transitionExcludedCount++;
            lastTransition = "excluded trampoline " + activity.getClass().getSimpleName();
          } else if (iosTransition() && settings.animSpeedPercent > 0
              && !isSplashOrLauncher(activity) && resolveSystemAnims(activity)) {
            // System window animation (set by the caller's startActivity hook or by
            // LINE's own override call, which we rewrite). Calling it here too covers
            // launches with no in-process caller (notification, deep link); if the
            // window transition was already decided this is a harmless no-op.
            if (lastResumed.get() != null && lastResumed.get() != activity) {
              applySystemTransition(activity, true);
              lastTransition = "enter system " + settings.transitionStyle + " "
                  + activity.getClass().getSimpleName();
            }
          } else if (shouldAnimateEnter(activity)) {
            // Fallback only: no system anim resources resolved.
            suppressSystemTransition(activity);
            prepareEnter(activity);
          } else if (noTransitionActive()) {
            suppressSystemTransition(activity);
          }
        } catch (Throwable t) {
          Log.w(TAG, "Animations enter prepare failed", t);
          lastTransition = "enter failed: " + t.getClass().getSimpleName();
          resetContentTransform(activity);
        }
        return result;
      });
      ok++;
    } catch (Throwable t) {
      Log.w(TAG, "Animations onPostCreate hook failed", t);
    }
    try {
      Method onResume = Activity.class.getDeclaredMethod("onResume");
      onResume.setAccessible(true);
      module.hook(onResume).intercept(chain -> {
        Object result = chain.proceed();
        try {
          onActivityResumed((Activity) chain.getThisObject());
        } catch (Throwable t) {
          Log.w(TAG, "Animations resume handling failed", t);
        }
        return result;
      });
      ok++;
    } catch (Throwable t) {
      Log.w(TAG, "Animations onResume hook failed", t);
    }
    try {
      Method finish = Activity.class.getDeclaredMethod("finish");
      finish.setAccessible(true);
      module.hook(finish).intercept(chain -> {
        Activity activity = (Activity) chain.getThisObject();
        try {
          if (swipeFinishing.contains(activity)) {
            // Swipe-back already slid the chat fully off-screen: no system pop,
            // no delayed programmatic pop, just finish atomically.
            suppressSystemTransition(activity);
            return chain.proceed();
          }
          if (isTrampoline(activity)) return chain.proceed();
          if (iosTransition() && settings.animSpeedPercent > 0
              && !isSplashOrLauncher(activity) && resolveSystemAnims(activity)
              && !finishAllowed.contains(activity)) {
            // System pop: no delayed finish, SurfaceFlinger slides the windows.
            applySystemTransition(activity, false);
            pauseParticlesBriefly();
            lastTransition = "pop system " + settings.transitionStyle + " "
                + activity.getClass().getSimpleName();
            return chain.proceed();
          }
          if (shouldAnimatePop(activity)) {
            startPop(activity);
            return null; // Real finish runs when the pop animation ends (or times out).
          }
          if (noTransitionActive() || iosTransition()) suppressSystemTransition(activity);
        } catch (Throwable t) {
          Log.w(TAG, "Animations pop handling failed, finishing normally", t);
          finishingAnimated.remove(activity);
        }
        return chain.proceed();
      });
      ok++;
    } catch (Throwable t) {
      Log.w(TAG, "Animations finish hook failed", t);
    }
    // Whatever LINE asks for, our style wins while a custom transition is selected.
    try {
      Method override = Activity.class.getDeclaredMethod(
          "overridePendingTransition", int.class, int.class);
      override.setAccessible(true);
      module.hook(override).intercept(chain -> {
        if (Boolean.TRUE.equals(internalOverride.get())) return chain.proceed();
        Activity activity = (Activity) chain.getThisObject();
        if (swipeFinishing.contains(activity)) return chain.proceed(new Object[] {0, 0});
        if (noTransitionActive()) return chain.proceed(new Object[] {0, 0});
        if (iosTransition() && settings.animSpeedPercent > 0
            && !isTrampoline(activity) && resolveSystemAnims(activity)) {
          // LINE asked for its own transition; substitute the iOS system pair.
          // Finishing => pop pair, otherwise enter pair.
          int[] pair = systemPair(!activity.isFinishing());
          return chain.proceed(new Object[] {pair[0], pair[1]});
        }
        return chain.proceed();
      });
      ok++;
    } catch (Throwable t) {
      Log.w(TAG, "Animations overridePendingTransition hook failed", t);
    }
    if (Build.VERSION.SDK_INT >= 34) {
      try {
        Method override = Activity.class.getDeclaredMethod(
            "overrideActivityTransition", int.class, int.class, int.class);
        override.setAccessible(true);
        module.hook(override).intercept(chain -> {
          if (Boolean.TRUE.equals(internalOverride.get())) return chain.proceed();
          Activity activity = (Activity) chain.getThisObject();
          if (swipeFinishing.contains(activity)) {
            return chain.proceed(new Object[] {chain.getArg(0), 0, 0});
          }
          if (noTransitionActive()) {
            return chain.proceed(new Object[] {chain.getArg(0), 0, 0});
          }
          if (iosTransition() && settings.animSpeedPercent > 0
              && !isTrampoline(activity) && resolveSystemAnims(activity)) {
            int type = ((Number) chain.getArg(0)).intValue();
            // OVERRIDE_TRANSITION_OPEN=0, OVERRIDE_TRANSITION_CLOSE=1.
            int[] pair = systemPair(type == 0);
            return chain.proceed(new Object[] {chain.getArg(0), pair[0], pair[1]});
          }
          return chain.proceed();
        });
        ok++;
      } catch (Throwable t) {
        Log.w(TAG, "Animations overrideActivityTransition hook failed", t);
      }
    }
    ok += installStartActivityHooks(module);
    try {
      Method onPause = Activity.class.getDeclaredMethod("onPause");
      onPause.setAccessible(true);
      module.hook(onPause).intercept(chain -> {
        try {
          Activity paused = (Activity) chain.getThisObject();
          // No snapshot capture on pause (0.6.5): by then the enter transition is
          // already sliding the list, which produced the offset snapshot.
          removeReturnCover(paused, "pause");
          onSwipeActivityPaused(paused);
        } catch (Throwable ignored) {
        }
        return chain.proceed();
      });
      ok++;
    } catch (Throwable t) {
      Log.w(TAG, "Animations onPause hook failed", t);
    }
    try {
      Method onStop = Activity.class.getDeclaredMethod("onStop");
      onStop.setAccessible(true);
      module.hook(onStop).intercept(chain -> {
        try {
          onSwipeActivityPaused((Activity) chain.getThisObject());
        } catch (Throwable ignored) {
        }
        return chain.proceed();
      });
      ok++;
    } catch (Throwable t) {
      Log.w(TAG, "Animations onStop hook failed", t);
    }
    try {
      Method onDestroy = Activity.class.getDeclaredMethod("onDestroy");
      onDestroy.setAccessible(true);
      module.hook(onDestroy).intercept(chain -> {
        Activity activity = (Activity) chain.getThisObject();
        Object result = chain.proceed();
        try {
          onSwipeActivityDestroyed(activity);
        } catch (Throwable ignored) {
        }
        return result;
      });
      ok++;
    } catch (Throwable t) {
      Log.w(TAG, "Animations onDestroy hook failed", t);
    }
    status("anim-transition", ok >= 3 ? "installed (" + ok + " hooks)"
        : "FAILED only " + ok + " hooks");
  }

  private static boolean noTransitionActive() {
    // 0% global speed means instant everywhere, including the system window transition
    // (whose animation resources load outside this process and cannot be duration-scaled).
    return EffectSettings.TRANSITION_NONE.equals(settings.transitionStyle)
        || settings.animSpeedPercent <= 0;
  }

  private static void suppressSystemTransition(Activity activity) {
    try {
      internalOverride.set(Boolean.TRUE);
      try {
        activity.overridePendingTransition(0, 0);
        if (Build.VERSION.SDK_INT >= 34) {
          try {
            activity.overrideActivityTransition(
                Activity.OVERRIDE_TRANSITION_OPEN, 0, 0);
            activity.overrideActivityTransition(
                Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0);
          } catch (Throwable ignored) {
          }
        }
      } finally {
        internalOverride.remove();
      }
    } catch (Throwable ignored) {
      // Too early in the lifecycle on some builds; retried after onCreate.
    }
  }

  // ---- system window animations (0.6.3) ---------------------------------------

  /**
   * Resolves LINE's own slide anim resources by name (they load from LINE's package, so
   * the system can use them for window transitions), falling back to framework anims.
   * Returns true when a usable system pair exists — which is effectively always, since
   * android.R.anim fade/slide are guaranteed; the mode string records which tier won.
   */
  private static boolean resolveSystemAnims(Activity activity) {
    if (systemAnimsResolved) return true;
    try {
      Resources res = activity.getResources();
      String pkg = EffectSettings.LINE_PACKAGE;
      animPushEnter = findAnim(res, pkg, "slide_in_right", "activity_slide_in_right",
          "anim_slide_in_right", "push_right_in", "slide_right_in", "enter_from_right",
          "fragment_slide_in_right", "slide_in_from_right");
      animPushExit = findAnim(res, pkg, "slide_out_left", "activity_slide_out_left",
          "anim_slide_out_left", "push_left_out", "slide_left_out", "exit_to_left",
          "fragment_slide_out_left", "slide_out_to_left");
      animPopEnter = findAnim(res, pkg, "slide_in_left", "activity_slide_in_left",
          "anim_slide_in_left", "push_left_in", "slide_left_in", "enter_from_left",
          "fragment_slide_in_left", "slide_in_from_left");
      animPopExit = findAnim(res, pkg, "slide_out_right", "activity_slide_out_right",
          "anim_slide_out_right", "push_right_out", "slide_right_out", "exit_to_right",
          "fragment_slide_out_right", "slide_out_to_right");
      animZoomEnter = findAnim(res, pkg, "zoom_in", "scale_in", "fade_in_zoom",
          "popup_enter", "zoom_enter");
      animZoomExit = findAnim(res, pkg, "zoom_out", "scale_out", "fade_out_zoom",
          "popup_exit", "zoom_exit");
      boolean linePush = animPushEnter != 0 && animPushExit != 0;
      if (animPushEnter == 0) animPushEnter = android.R.anim.fade_in;
      if (animPushExit == 0) animPushExit = android.R.anim.fade_out;
      if (animPopEnter == 0) animPopEnter = android.R.anim.slide_in_left;
      if (animPopExit == 0) animPopExit = android.R.anim.slide_out_right;
      if (animZoomEnter == 0) animZoomEnter = android.R.anim.fade_in;
      if (animZoomExit == 0) animZoomExit = android.R.anim.fade_out;
      transitionMode = linePush ? "system (LINE anim)" : "system (android anim fallback)";
      systemAnimNames = "push=" + resName(res, animPushEnter) + "/" + resName(res, animPushExit)
          + " pop=" + resName(res, animPopEnter) + "/" + resName(res, animPopExit)
          + " zoom=" + resName(res, animZoomEnter) + "/" + resName(res, animZoomExit);
      systemAnimsResolved = true;
      Log.i(TAG, "Animations system transition: " + transitionMode + " " + systemAnimNames);
      return true;
    } catch (Throwable t) {
      transitionMode = "programmatic (system resolve failed)";
      Log.w(TAG, "Animations system anim resolve failed, programmatic fallback", t);
      return false;
    }
  }

  private static int findAnim(Resources res, String pkg, String... names) {
    for (String name : names) {
      try {
        int id = res.getIdentifier(name, "anim", pkg);
        if (id != 0) return id;
      } catch (Throwable ignored) {
      }
    }
    return 0;
  }

  private static String resName(Resources res, int id) {
    try {
      return res.getResourceEntryName(id);
    } catch (Throwable ignored) {
      return String.valueOf(id);
    }
  }

  private static int[] systemPair(boolean entering) {
    boolean zoom = EffectSettings.TRANSITION_IOS_ZOOM.equals(settings.transitionStyle);
    if (zoom) {
      return entering
          ? new int[] {animZoomEnter, animZoomExit}
          : new int[] {animZoomEnter, animZoomExit};
    }
    return entering
        ? new int[] {animPushEnter, animPushExit}
        : new int[] {animPopEnter, animPopExit};
  }

  private static void applySystemTransition(Activity activity, boolean entering) {
    int[] pair = systemPair(entering);
    internalOverride.set(Boolean.TRUE);
    try {
      activity.overridePendingTransition(pair[0], pair[1]);
    } catch (Throwable ignored) {
    } finally {
      internalOverride.remove();
    }
  }

  /** Falling particles pause while the system transition composites. */
  private static void pauseParticlesBriefly() {
    setTransitionRunning(true);
    final int generation = ++transitionGeneration;
    startFrameMeter(350);
    mainHandler.postDelayed(() -> {
      if (generation == transitionGeneration) setTransitionRunning(false);
    }, 500);
  }

  /**
   * Sets the system enter transition on the calling activity right after startActivity —
   * the documented point for overridePendingTransition. Destination must be an explicit
   * LINE activity that is not a trampoline/splash (trampoline callers are fine: they are
   * how chat rooms open).
   */
  private static int installStartActivityHooks(XposedModule module) {
    int ok = 0;
    ok += hookStartActivity(module, "startActivity", new Class<?>[] {Intent.class}) ? 1 : 0;
    ok += hookStartActivity(module, "startActivity",
        new Class<?>[] {Intent.class, android.os.Bundle.class}) ? 1 : 0;
    ok += hookStartActivity(module, "startActivityForResult",
        new Class<?>[] {Intent.class, int.class}) ? 1 : 0;
    ok += hookStartActivity(module, "startActivityForResult",
        new Class<?>[] {Intent.class, int.class, android.os.Bundle.class}) ? 1 : 0;
    return ok;
  }

  private static boolean hookStartActivity(
      XposedModule module, String name, Class<?>[] params) {
    try {
      Method method = Activity.class.getDeclaredMethod(name, params);
      method.setAccessible(true);
      module.hook(method).intercept(chain -> {
        try {
          Activity caller = (Activity) chain.getThisObject();
          Object arg = chain.getArg(0);
          // Capture the list snapshot BEFORE the transition starts (0.6.5): capturing
          // after startActivity/onPause caught the list mid-slide, so the revealed
          // snapshot was offset/duplicated at the edges during swipe-back.
          if (arg instanceof Intent && isMainActivity(caller)
              && isChatDestination((Intent) arg)) {
            captureListSnapshot(caller, true);
          }
        } catch (Throwable ignored) {
        }
        Object result = chain.proceed();
        try {
          Activity caller = (Activity) chain.getThisObject();
          Object arg = chain.getArg(0);
          if (arg instanceof Intent) onActivityStarted(caller, (Intent) arg);
        } catch (Throwable t) {
          Log.w(TAG, "Animations startActivity handling failed", t);
        }
        return result;
      });
      return true;
    } catch (Throwable t) {
      Log.w(TAG, "Animations " + name + " hook failed", t);
      return false;
    }
  }

  private static boolean isChatDestination(Intent intent) {
    if (intent.getComponent() == null) return false;
    String dest = intent.getComponent().getClassName();
    return dest.contains(".chathistory.") || dest.endsWith("ChatHistoryActivity")
        || dest.endsWith("ChatHistoryActivityLaunchActivity");
  }

  private static void onActivityStarted(Activity caller, Intent intent) {
    if (intent.getComponent() == null) return; // Implicit/external: leave alone.
    if (!EffectSettings.LINE_PACKAGE.equals(intent.getComponent().getPackageName())) return;
    String dest = intent.getComponent().getClassName();
    String simple = dest.substring(dest.lastIndexOf('.') + 1);
    if (simple.endsWith("LaunchActivity") || simple.contains("Trampoline")
        || simple.contains("Redirect") || simple.endsWith("ProxyActivity")
        || simple.contains("NoDisplay")) {
      return; // Trampoline forwards; the real destination gets its own startActivity.
    }
    String lower = dest.toLowerCase();
    if (lower.contains("splash") || lower.contains("launcher")) return;
    if (noTransitionActive()) {
      suppressSystemTransition(caller);
      return;
    }
    if (!iosTransition() || settings.animSpeedPercent <= 0) return;
    if (!resolveSystemAnims(caller)) return; // Programmatic fallback handles enter.
    applySystemTransition(caller, true);
    pauseParticlesBriefly();
    lastTransition = "enter system " + settings.transitionStyle + " " + simple;
  }

  private static boolean isSplashOrLauncher(Activity activity) {
    String name = activity.getClass().getName().toLowerCase();
    return name.contains("splash") || name.contains("launcher") || name.contains("loading");
  }

  /**
   * Trampoline/launch activities (e.g. ChatHistoryActivityLaunchActivity) only forward to
   * the real destination and finish; they must never get a custom transition, never be
   * tracked as the previous screen, and their window must not be touched at all.
   */
  private static boolean isTrampoline(Activity activity) {
    String simple = activity.getClass().getSimpleName();
    return simple.endsWith("LaunchActivity")
        || simple.contains("Trampoline")
        || simple.contains("Redirect")
        || simple.endsWith("ProxyActivity")
        || simple.contains("NoDisplay");
  }

  private static boolean shouldAnimateEnter(Activity activity) {
    if (!iosTransition() || settings.animSpeedPercent <= 0) return false;
    if (isSplashOrLauncher(activity) || isTrampoline(activity)) return false;
    Activity previous = lastResumed.get();
    // Cold start / return from background: no previous screen to push over.
    if (previous == null || previous == activity || previous.isFinishing()) return false;
    // Dialog-like (wrap-content) windows keep LINE's own presentation.
    try {
      Window window = activity.getWindow();
      if (window == null) return false;
      android.view.WindowManager.LayoutParams attrs = window.getAttributes();
      if (attrs.width != android.view.WindowManager.LayoutParams.MATCH_PARENT
          && attrs.width != 0) {
        return false;
      }
    } catch (Throwable ignored) {
      return false;
    }
    return true;
  }

  private static View contentView(Activity activity) {
    try {
      // peekDecorView, never getDecorView/findViewById on a fresh window: forcing decor
      // installation before LINE requests window features is what crashed 0.6.0.
      Window window = activity.getWindow();
      if (window == null || window.peekDecorView() == null) return null;
      View content = activity.findViewById(android.R.id.content);
      if (content instanceof ViewGroup && ((ViewGroup) content).getChildCount() == 0) {
        return null; // No real content yet (trampoline / empty shell): do not animate.
      }
      if (content != null && content.getParent() instanceof View) {
        return (View) content.getParent();
      }
      return content;
    } catch (Throwable ignored) {
      return null;
    }
  }

  private static int screenWidth(Activity activity) {
    return activity.getResources().getDisplayMetrics().widthPixels;
  }

  /**
   * Sets the entering screen's initial transform right after onCreate (before first frame
   * where possible) and starts the previous screen's parallax/dim. The actual enter
   * animation runs on resume, when the window is definitely visible.
   */
  private static void prepareEnter(Activity activity) {
    View content = contentView(activity);
    if (content == null) {
      lastTransition = "skipped (no content) " + activity.getClass().getSimpleName();
      return;
    }
    Activity previous = lastResumed.get();
    previousActivity = new WeakReference<>(previous);
    makeWindowTransparent(activity);
    boolean push = EffectSettings.TRANSITION_IOS_PUSH.equals(settings.transitionStyle);
    if (push) {
      content.setTranslationX(screenWidth(activity));
      content.setAlpha(1f);
    } else {
      content.setScaleX(0.92f);
      content.setScaleY(0.92f);
      content.setAlpha(0f);
    }
    beginLayer(content);
    pendingEnter.add(activity);
    // Previous-screen parallax starts together with the enter animation on resume;
    // starting it here (onPostCreate) desynced the two and read as jank.
  }

  private static void makeWindowTransparent(Activity activity) {
    try {
      Window window = activity.getWindow();
      if (window == null || window.peekDecorView() == null) return;
      synchronized (savedWindowBg) {
        if (!savedWindowBg.containsKey(activity)) {
          savedWindowBg.put(activity, window.peekDecorView().getBackground());
        }
      }
      window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
      window.setFormat(PixelFormat.TRANSLUCENT);
    } catch (Throwable ignored) {
      // Transition still runs; the area behind the sliding content shows the window bg.
    }
  }

  private static void restoreWindowBg(Activity activity) {
    try {
      Drawable saved;
      synchronized (savedWindowBg) {
        saved = savedWindowBg.remove(activity);
      }
      Window window = activity.getWindow();
      if (window != null && saved != null) window.setBackgroundDrawable(saved);
    } catch (Throwable ignored) {
    }
  }

  private static PathInterpolator iosInterpolator() {
    // iOS push curve: cubic-bezier(0.32, 0.72, 0, 1) — fast start, long soft landing,
    // no bounce. This curve is most of the "iOS feel". Cached instance, never allocated
    // per animation.
    return IOS_CURVE;
  }

  // ---- transition performance helpers -------------------------------------------

  /**
   * Promotes a content view to a hardware layer for the duration of a transition so
   * translation/scale/alpha are pure GPU render-node transforms instead of redrawing a
   * full Compose hierarchy every frame. Restored by {@link #endLayer(View)}.
   */
  private static void beginLayer(View view) {
    if (view == null) return;
    try {
      synchronized (savedLayerType) {
        if (!savedLayerType.containsKey(view)) {
          savedLayerType.put(view, view.getLayerType());
        }
      }
      if (view.getLayerType() != View.LAYER_TYPE_HARDWARE) {
        view.setLayerType(View.LAYER_TYPE_HARDWARE, null);
      }
    } catch (Throwable ignored) {
    }
  }

  private static void endLayer(View view) {
    if (view == null) return;
    try {
      Integer saved;
      synchronized (savedLayerType) {
        saved = savedLayerType.remove(view);
      }
      if (saved != null && view.getLayerType() != saved) view.setLayerType(saved, null);
    } catch (Throwable ignored) {
    }
  }

  private static void setTransitionRunning(boolean running) {
    transitionRunning = running;
    // Falling particles are a full-screen redraw every frame; pausing them during the
    // ~300ms transition is the single biggest frame-budget saver.
    SakuraView.setTransitionPaused(running);
  }

  /** Counts frames + worst frame gap during a transition for the diagnostics page. */
  private static void startFrameMeter(final long durationMs) {
    final long start = System.nanoTime();
    final long[] last = {start};
    final int[] frames = {0};
    final long[] worstGapMs = {0};
    Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback() {
      @Override
      public void doFrame(long frameTimeNanos) {
        frames[0]++;
        long gapMs = (frameTimeNanos - last[0]) / 1_000_000L;
        if (frames[0] > 1 && gapMs > worstGapMs[0]) worstGapMs[0] = gapMs;
        last[0] = frameTimeNanos;
        long elapsedMs = (frameTimeNanos - start) / 1_000_000L;
        if (elapsedMs < durationMs + 50) {
          Choreographer.getInstance().postFrameCallback(this);
        } else {
          lastTransitionFrames = frames[0] + " frames / " + elapsedMs
              + "ms, worst gap " + worstGapMs[0] + "ms";
        }
      }
    });
  }

  private static void animatePreviousForEnter(Activity previous, boolean push) {
    try {
      View content = contentView(previous);
      if (content == null) return;
      long duration = transitionDuration(push ? PUSH_BASE_MS : ZOOM_BASE_MS);
      beginLayer(content);
      content.animate().cancel();
      if (push) {
        // 20% parallax, no full-screen dim overlay: the dim view was a second
        // full-screen alpha-blended layer redrawn every frame (pure overdraw).
        content.animate()
            .translationX(-screenWidth(previous) * 0.20f)
            .setDuration(duration)
            .setInterpolator(IOS_CURVE)
            .start();
      } else {
        content.animate()
            .scaleX(0.97f).scaleY(0.97f)
            .setDuration(duration)
            .setInterpolator(IOS_CURVE)
            .start();
      }
    } catch (Throwable t) {
      Log.w(TAG, "Animations previous-screen parallax failed", t);
    }
  }

  /** Removes any dim overlay left by older versions; we no longer create one. */
  private static void removeDim(Activity activity) {
    try {
      View decor = activity.getWindow() != null ? activity.getWindow().peekDecorView() : null;
      if (!(decor instanceof ViewGroup)) return;
      View dim = ((ViewGroup) decor).findViewWithTag(DIM_TAG);
      if (dim != null && dim.getParent() instanceof ViewGroup) {
        ((ViewGroup) dim.getParent()).removeView(dim);
      }
    } catch (Throwable ignored) {
    }
  }

  private static void runEnterAnimation(Activity activity) {
    // Wait one vsync so the entering screen's first composition/layout (chat history
    // load is heavy) does not compete with the first transition frames. The content is
    // already transformed off-screen, so the previous screen simply holds for a frame.
    Choreographer.getInstance().postFrameCallback(frameTime -> startEnterNow(activity));
  }

  private static void startEnterNow(Activity activity) {
    View content = contentView(activity);
    if (content == null) {
      resetContentTransform(activity);
      return;
    }
    boolean push = EffectSettings.TRANSITION_IOS_PUSH.equals(settings.transitionStyle);
    long duration = transitionDuration(push ? PUSH_BASE_MS : ZOOM_BASE_MS);
    final int generation = ++transitionGeneration;
    setTransitionRunning(true);
    startFrameMeter(duration);
    Activity previous = previousActivity.get();
    if (previous != null && previous != activity && !previous.isFinishing()) {
      animatePreviousForEnter(previous, push);
    }
    beginLayer(content);
    content.animate().cancel();
    Runnable end = () -> {
      if (generation != transitionGeneration) return;
      setTransitionRunning(false);
      resetContentTransform(activity);
      endLayer(content);
      if (previous != null) {
        View prevContent = contentView(previous);
        if (prevContent != null) endLayer(prevContent);
      }
      restoreWindowBg(activity);
    };
    if (push) {
      if (content.getTranslationX() == 0f) content.setTranslationX(screenWidth(activity));
      content.animate()
          .translationX(0f)
          .setDuration(duration)
          .setInterpolator(IOS_CURVE)
          .withEndAction(end)
          .start();
    } else {
      content.animate()
          .scaleX(1f).scaleY(1f).alpha(1f)
          .setDuration(duration)
          .setInterpolator(ZOOM_SPRING)
          .withEndAction(end)
          .start();
    }
    // Safety: never leave a screen transformed or particles paused if interrupted.
    mainHandler.postDelayed(() -> {
      if (generation == transitionGeneration) {
        setTransitionRunning(false);
        if (!activity.isFinishing()) {
          resetContentTransform(activity);
          endLayer(content);
          restoreWindowBg(activity);
        }
      }
    }, duration + 400);
  }

  private static void resetContentTransform(Activity activity) {
    try {
      View content = contentView(activity);
      if (content == null) return;
      content.animate().cancel();
      content.setTranslationX(0f);
      content.setTranslationY(0f);
      content.setScaleX(1f);
      content.setScaleY(1f);
      content.setAlpha(1f);
    } catch (Throwable ignored) {
    }
  }

  /** Undoes parallax/dim on a screen that becomes visible again (pop reveal / abort). */
  private static void restorePrevious(Activity activity, boolean animate) {
    try {
      View content = contentView(activity);
      if (content != null) {
        boolean transformed = content.getTranslationX() != 0f
            || content.getScaleX() != 1f || content.getAlpha() != 1f;
        if (!transformed) {
          removeDim(activity);
          return;
        }
        if (animate && iosTransition() && settings.animSpeedPercent > 0) {
          long duration = transitionDuration(PUSH_BASE_MS);
          content.animate().cancel();
          content.animate()
              .translationX(0f).scaleX(1f).scaleY(1f).alpha(1f)
              .setDuration(duration)
              .setInterpolator(IOS_CURVE)
              .withEndAction(() -> endLayer(content))
              .start();
          removeDim(activity);
        } else {
          resetContentTransform(activity);
          endLayer(content);
          removeDim(activity);
        }
      }
    } catch (Throwable ignored) {
    }
  }

  private static boolean shouldAnimatePop(Activity activity) {
    if (!iosTransition() || settings.animSpeedPercent <= 0) return false;
    if (finishAllowed.contains(activity) || finishingAnimated.contains(activity)) return false;
    if (isSplashOrLauncher(activity) || isTrampoline(activity)) return false;
    Activity previous = previousActivity.get();
    if (previous == null || previous == activity || previous.isFinishing()) return false;
    if (lastResumed.get() != activity) return false;
    return true;
  }

  /**
   * Delays the real finish by one pop animation: departing screen slides right (push) or
   * scales/fades down (zoom) over the previous screen, which parallaxes back. A timeout
   * guarantees the finish always happens even if the animator never ends.
   */
  private static void startPop(Activity activity) {
    lastTransition = "pop " + settings.transitionStyle + " "
        + activity.getClass().getSimpleName();
    finishingAnimated.add(activity);
    Activity previous = previousActivity.get();
    boolean push = EffectSettings.TRANSITION_IOS_PUSH.equals(settings.transitionStyle);
    long duration = transitionDuration(push ? PUSH_BASE_MS : ZOOM_BASE_MS);
    makeWindowTransparent(activity);
    suppressSystemTransition(activity);
    if (previous != null) {
      // Previous screen starts where the push left it and settles back.
      try {
        View prevContent = contentView(previous);
        if (prevContent != null) {
          if (push) prevContent.setTranslationX(-screenWidth(previous) * 0.20f);
          else {
            prevContent.setScaleX(0.97f);
            prevContent.setScaleY(0.97f);
          }
          beginLayer(prevContent);
        }
      } catch (Throwable ignored) {
      }
      restorePrevious(previous, true);
    }
    View content = contentView(activity);
    Runnable complete = () -> completePop(activity);
    if (content == null) {
      complete.run();
      return;
    }
    setTransitionRunning(true);
    startFrameMeter(duration);
    beginLayer(content);
    content.animate().cancel();
    ViewPropertyAnimator animator = content.animate()
        .setDuration(duration)
        .setInterpolator(IOS_CURVE)
        .withEndAction(complete);
    if (push) animator.translationX(screenWidth(activity));
    else animator.scaleX(0.92f).scaleY(0.92f).alpha(0f);
    animator.start();
    mainHandler.postDelayed(complete, Math.min(POP_TIMEOUT_MS, duration + 400));
  }

  private static void completePop(Activity activity) {
    if (!finishingAnimated.remove(activity)) return; // Already completed.
    setTransitionRunning(false);
    finishAllowed.add(activity);
    try {
      suppressSystemTransition(activity);
      activity.finish();
    } catch (Throwable t) {
      Log.w(TAG, "Animations delayed finish failed", t);
    } finally {
      mainHandler.postDelayed(() -> finishAllowed.remove(activity), 1000);
    }
  }

  // ---- resume-time wiring -----------------------------------------------------

  private static void onActivityResumed(Activity activity) {
    if (isTrampoline(activity)) return; // Forwards and finishes; not a real screen.
    Activity previousResumed = lastResumed.get();
    boolean swipeReturn = isMainActivity(activity) && hasPendingReturnCover();
    if (previousResumed != null && previousResumed != activity
        && !pendingEnter.contains(activity)) {
      // Returning to an existing screen (pop reveal or tab/task switch): make sure no
      // parallax/dim from an earlier push is left behind. On swipe return the cover
      // masks the list, so reset instantly underneath it instead of animating.
      if (swipeReturn) resetContentTransform(activity);
      else restorePrevious(activity, true);
    }
    if (previousResumed != null && previousResumed != activity) {
      previousActivity = new WeakReference<>(previousResumed);
    }
    lastResumed = new WeakReference<>(activity);
    if (isChatActivity(activity)) {
      try {
        View decor = activity.getWindow() != null ? activity.getWindow().peekDecorView() : null;
        swipeDecor = new WeakReference<>(decor);
        swipeDecorClass = activity.getClass().getName();
        lastChatActivity = new WeakReference<>(activity);
        recoverStuckSwipeOnResume(activity);
        if (settings.swipeBack) {
          ensureTranslucentChat(activity);
          // At rest the content root must stay opaque over the translucent
          // window; LINE may have rebuilt it (theme/recompose) since the
          // conversion, which would leave the chat see-through.
          if ("translucent".equals(translucentState.get(activity))) {
            ensureOpaqueContentRoot(activity);
          }
        } else if (translucentState.containsKey(activity)
            && !swipeDragging && !swipeCompleting && !swipeFinishing.contains(activity)) {
          // Toggled off while this chat was paused: restore opaque now.
          restoreOpaqueChat(activity, "off (restored opaque)");
        }
      } catch (Throwable ignored) {
      }
    } else if (isMainActivity(activity)) {
      boolean coverShown = showReturnCover(activity);
      if (!coverShown) clearListSnapshot();
      // Pre-capture once the list has settled (0.6.5) so a settled, aligned snapshot
      // exists even if the pre-transition capture races the tap. Async PixelCopy
      // full resolution; skipped if the user already left the list.
      if (settings.swipeBack && !translucentSwipeProven) {
        mainHandler.postDelayed(() -> {
          try {
            if (lastResumed.get() == activity && !activity.isFinishing()) {
              captureListSnapshot(activity, false);
            }
          } catch (Throwable ignored) {
          }
        }, coverShown ? 950 : 700);
      }
    }
    if (pendingEnter.remove(activity)) {
      lastTransition = "enter " + settings.transitionStyle + " "
          + activity.getClass().getSimpleName();
      runEnterAnimation(activity);
    }
    if (EffectSettings.MESSAGE_IOS_BOUNCE.equals(settings.messageAnim)
        && isChatActivity(activity)) {
      attachMessageObserver(activity);
    }
    if (settings.bottomNavBounce && !isChatActivity(activity)) {
      View decor = activity.getWindow() != null ? activity.getWindow().peekDecorView() : null;
      long navDelay = 600 + returnWorkDeferDelayMs();
      if (decor != null) decor.postDelayed(() -> attachBottomNavBounce(activity), navDelay);
    }
  }

  private static boolean isChatActivity(Activity activity) {
    String name = activity.getClass().getName();
    return name.endsWith(".ChatHistoryActivity") || name.contains(".chathistory.");
  }


  // ---- Telegram-style swipe-right-to-go-back (0.6.3) ---------------------------

  private static volatile String lastSwipeBack = "none";
  // 0.7.0 translucent-window reveal: convertToTranslucent keeps the real list
  // started underneath the chat, so drag reveals the LIVE list (iOS behavior)
  // with no snapshot swap / return-cover flash. Snapshot path is fallback only.
  private static volatile String swipeMode = "not attempted";
  private static final java.util.Map<Activity, String> translucentState =
      java.util.Collections.synchronizedMap(new WeakHashMap<>());
  // 0.9.5: once convertToTranslucent has succeeded on this device/build, the
  // live list is revealed on swipe-back and the full-resolution PixelCopy
  // snapshot (GPU copy + ~screen-sized bitmap per chat entry) is never shown,
  // so captureListSnapshot() skips it entirely. Cleared again if a later
  // conversion fails/times out, so the snapshot fallback resumes capturing
  // for subsequent chats (that one chat falls back to the dark backdrop).
  private static volatile boolean translucentSwipeProven;
  private static boolean swipeTranslucentActive;
  // Last resumed chat, so a swipe-back toggle-off can restore its window.
  private static WeakReference<Activity> lastChatActivity = new WeakReference<>(null);
  // Decor background saved before translucent conversion, for opaque restore.
  private static final Map<Activity, Drawable> savedDecorBg = new WeakHashMap<>();
  // Release-animator watchdog generation (see animateSwipeRelease).
  private static int swipeReleaseGeneration;
  private static boolean swipeCleanupInProgress;
  private static WeakReference<Activity> swipeActivity = new WeakReference<>(null);
  private static boolean swipeTracking;
  private static boolean swipeDragging;
  private static boolean swipeCompleting;
  // Activities whose swipe-back release is finishing: no reset/restore/transition
  // may touch them until onDestroy (0.6.7 atomic release).
  private static final Set<Activity> swipeFinishing =
      java.util.Collections.newSetFromMap(new WeakHashMap<>());
  private static volatile String lastSwipeReleaseSequence = "none";
  private static long swipeReleaseStartNanos;
  private static int swipeDecorChildCount = -1;
  private static boolean swipeSyntheticCancel;
  private static float swipeStartX;
  private static float swipeStartY;
  private static int swipePointerId = -1;
  private static VelocityTracker swipeVelocity;
  private static View swipeContent;
  // 0.6.6: every decor child except snapshot/shadow/overlay moves as one group
  // (header may be a separate decor child from the content root).
  private static final java.util.List<View> swipeMovingViews = new ArrayList<>();
  private static final java.util.List<Float> swipeMovingOrigTx = new ArrayList<>();
  private static volatile int swipeDecorWidth;
  private static volatile int swipeDecorHeight;
  private static View swipeBackdrop;
  private static View swipeShadow;
  private static View swipeSnapshotView;
  private static boolean swipeEdgeStart;
  private static long swipeLastEventKey = -1;
  private static WeakReference<View> swipeDecor = new WeakReference<>(null);
  private static volatile String swipeDecorClass = "none";
  // Chat-list snapshot for Telegram-style reveal. Memory only, never persisted/logged.
  private static volatile Bitmap listSnapshot;
  private static volatile String snapshotFrom = "none";
  private static volatile boolean snapshotCapturing;
  private static volatile int snapshotGeneration;
  private static volatile String snapshotConfigName = "none";
  private static volatile long snapshotCapturedAt;
  private static volatile int snapshotSourceWidth;
  private static volatile int snapshotSourceHeight;
  // Visible-frame (content, status bar excluded) rect of the snapshot source.
  private static volatile int snapshotFrameLeft;
  private static volatile int snapshotFrameTop;
  private static volatile int snapshotFrameWidth;
  private static volatile int snapshotFrameHeight;
  // Drag smoothness (0.6.5): coalesce MOVE updates to one per vsync, frame-meter the
  // drag+release, and drive release with a single animator for all layers.
  private static volatile String lastSwipeFrames = "n/a";
  // Return cover (0.6.9): snapshot handed from swipe finish to MainActivity resume.
  private static volatile Bitmap returnCoverBitmap;
  private static volatile long pendingReturnCoverAt;
  private static volatile long deferReturnWorkUntil;
  private static View returnCoverView;
  private static Bitmap returnCoverShownBitmap;
  private static WeakReference<Activity> returnCoverActivity = new WeakReference<>(null);
  private static long returnCoverShownAt;
  private static int returnCoverGeneration;
  private static volatile String lastReturnCover = "none";
  private static float swipePendingDx;
  private static boolean swipeFrameScheduled;
  private static ValueAnimator swipeReleaseAnimator;
  private static long swipeMeterStartNanos;
  private static long swipeMeterLastNanos;
  private static int swipeMeterFrames;
  private static long swipeMeterWorstGapMs;
  private static boolean swipeMeterRunning;

  /**
   * 0.7.0: convert the chat activity to translucent (hidden API via reflection,
   * the mechanism swipe-back libraries use) so the previous activity — the real
   * chat list — stays started and visible underneath during drag. This removes
   * the snapshot->real-list swap that flashed once on return in 0.6.9 (user
   * video vs iOS LINE: iOS reveals the live list, no flash). Any failure
   * (hidden-API block, no callback) leaves the snapshot fallback untouched.
   * Conversion stays for the whole chat session: converting back on snap-back
   * would make the next drag wait on async reconversion.
   */
  private static void ensureTranslucentChat(Activity activity) {
    try {
      String state = translucentState.get(activity);
      if (state != null) return; // pending / translucent / failed: once per chat
      translucentState.put(activity, "pending");
      swipeMode = "pending conversion";
      // Save the decor background before anything makes it transparent, so
      // an opaque restore (conversion failure/timeout, toggle off) can put
      // the exact original back.
      Window window = activity.getWindow();
      View decor = window != null ? window.peekDecorView() : null;
      if (decor != null) {
        synchronized (savedDecorBg) {
          if (!savedDecorBg.containsKey(activity)) {
            savedDecorBg.put(activity, decor.getBackground());
          }
        }
      }
      // Opaque content root first: window goes transparent, chat must not
      // show the list through message-area gaps at rest.
      ensureOpaqueContentRoot(activity);
      Class<?> listenerClass = Class.forName(
          "android.app.Activity$TranslucentConversionListener");
      Object listener = java.lang.reflect.Proxy.newProxyInstance(
          Animations.class.getClassLoader(), new Class<?>[] {listenerClass},
          (proxy, method, args) -> {
            if ("onTranslucentConversionComplete".equals(method.getName())) {
              boolean ok = args != null && args.length > 0
                  && Boolean.TRUE.equals(args[0]);
              if (ok && !settings.swipeBack) {
                // Converted after the user turned swipe-back off (or after a
                // timeout already engaged the fallback): do not leave the
                // chat translucent/transparent — convert straight back.
                translucentSwipeProven = true;
                if (!activity.isDestroyed() && !activity.isFinishing()
                    && !swipeDragging && !swipeCompleting
                    && !swipeFinishing.contains(activity)) {
                  restoreOpaqueChat(activity, "off (restored opaque)");
                } else {
                  translucentState.put(activity, "translucent");
                }
                return null;
              }
              // A late success after the 1.5s timeout also lands here and
              // self-heals state/mode from "failed" to translucent.
              translucentState.put(activity, ok ? "translucent" : "failed");
              translucentSwipeProven = ok;
              swipeMode = ok ? "translucent (live list)"
                  : "snapshot-fallback (conversion refused)";
              if (ok) clearListSnapshot(); // free the now-unneeded snapshot
              if (ok) {
                ensureOpaqueContentRoot(activity);
                try {
                  Window w = activity.getWindow();
                  if (w != null) {
                    w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                    w.setFormat(PixelFormat.TRANSLUCENT);
                    w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                    View d = w.peekDecorView();
                    if (d != null) d.setBackgroundColor(Color.TRANSPARENT);
                  }
                } catch (Throwable ignored) {
                }
              } else {
                scheduleOpaqueRestoreIfFailed(activity);
              }
            }
            return null;
          });
      java.lang.reflect.Method convert = Activity.class.getDeclaredMethod(
          "convertToTranslucent", listenerClass,
          android.app.ActivityOptions.class);
      convert.setAccessible(true);
      convert.invoke(activity, listener, null);
      // No callback within 1.5s = treat as failed, snapshot fallback engages.
      mainHandler.postDelayed(() -> {
        if ("pending".equals(translucentState.get(activity))) {
          translucentState.put(activity, "failed");
          translucentSwipeProven = false;
          swipeMode = "snapshot-fallback (conversion timeout)";
          scheduleOpaqueRestoreIfFailed(activity);
        }
      }, 1500);
    } catch (Throwable t) {
      translucentState.put(activity, "failed");
      translucentSwipeProven = false;
      swipeMode = "snapshot-fallback (" + t.getClass().getSimpleName() + ")";
      Log.w(TAG, "Animations translucent conversion failed", t);
      scheduleOpaqueRestoreIfFailed(activity);
    }
  }

  /** Content root gets an opaque background if it has none (see above). */
  private static void ensureOpaqueContentRoot(Activity activity) {
    try {
      View root = swipeRootView(activity);
      if (root == null || root.getBackground() != null) return;
      Window window = activity.getWindow();
      View decor = window != null ? window.peekDecorView() : null;
      Drawable bg = decor != null ? decor.getBackground() : null;
      // A transparent decor background must not be copied onto the root.
      if (bg instanceof ColorDrawable
          && ((ColorDrawable) bg).getColor() == Color.TRANSPARENT) {
        bg = null;
      }
      if (bg != null && bg.getConstantState() != null) {
        root.setBackground(bg.getConstantState().newDrawable());
      } else {
        android.util.TypedValue tv = new android.util.TypedValue();
        if (activity.getTheme().resolveAttribute(
                android.R.attr.windowBackground, tv, true) && tv.resourceId != 0) {
          root.setBackgroundResource(tv.resourceId);
        } else {
          root.setBackgroundColor(Color.rgb(16, 16, 18));
        }
      }
    } catch (Throwable ignored) {
    }
  }

  private static Drawable themeWindowBackground(Activity activity) {
    try {
      android.util.TypedValue tv = new android.util.TypedValue();
      if (activity.getTheme().resolveAttribute(
              android.R.attr.windowBackground, tv, true) && tv.resourceId != 0) {
        return activity.getResources().getDrawable(tv.resourceId, activity.getTheme());
      }
    } catch (Throwable ignored) {
    }
    return new ColorDrawable(Color.rgb(16, 16, 18));
  }

  /**
   * Restores an opaque window/decor (saved backgrounds, OPAQUE format) so a
   * failed/timed-out conversion or a swipe-back toggle-off can never leave
   * a permanently transparent chat. Does not touch conversion state.
   */
  private static void restoreOpaqueWindow(Activity activity) {
    try {
      if (activity.isDestroyed()) return;
      Window window = activity.getWindow();
      if (window == null) return;
      Drawable saved;
      synchronized (savedWindowBg) {
        saved = savedWindowBg.remove(activity);
      }
      Drawable decorSaved;
      synchronized (savedDecorBg) {
        decorSaved = savedDecorBg.remove(activity);
      }
      window.setBackgroundDrawable(saved != null ? saved : themeWindowBackground(activity));
      window.setFormat(PixelFormat.OPAQUE);
      View decor = window.peekDecorView();
      if (decor != null) {
        decor.setBackground(decorSaved != null ? decorSaved : themeWindowBackground(activity));
      }
    } catch (Throwable ignored) {
    }
  }

  /** Full opaque restore: convert back from translucent, then restore bg. */
  private static void restoreOpaqueChat(Activity activity, String mode) {
    translucentState.remove(activity);
    try {
      Method convertFrom = Activity.class.getDeclaredMethod("convertFromTranslucent");
      convertFrom.setAccessible(true);
      convertFrom.invoke(activity);
    } catch (Throwable ignored) {
      // Hidden API unavailable: opaque backgrounds below still guarantee the
      // chat is not see-through; the list merely stays started underneath.
    }
    restoreOpaqueWindow(activity);
    swipeMode = mode;
  }

  /**
   * After a refused/timed-out/failed conversion, restore the opaque window
   * (snapshot fallback needs no transparency). Delayed so it cannot fight
   * an enter transition that legitimately made the window transparent, and
   * re-checked so a late conversion success keeps its translucent window.
   */
  private static void scheduleOpaqueRestoreIfFailed(Activity activity) {
    scheduleOpaqueRestoreIfFailed(activity, 0);
  }

  private static void scheduleOpaqueRestoreIfFailed(Activity activity, int attempt) {
    mainHandler.postDelayed(() -> {
      if (activity.isDestroyed() || activity.isFinishing()) return;
      if (!"failed".equals(translucentState.get(activity))) return;
      if (swipeDragging || swipeCompleting || swipeFinishing.contains(activity)) return;
      if ((transitionRunning || pendingEnter.contains(activity)) && attempt < 10) {
        scheduleOpaqueRestoreIfFailed(activity, attempt + 1);
        return;
      }
      restoreOpaqueWindow(activity);
    }, 700);
  }

  // Touch fast-path caches (0.9.5). dispatchTouchEvent fires for every MOVE of
  // every scroll; classifying the activity by class-name string scans and
  // re-reading DisplayMetrics/ViewConfiguration per event was pure overhead.
  // Identity-keyed to the last touched activity (main thread only, like the
  // rest of the swipe state); recomputed only when the activity changes.
  private static WeakReference<Activity> touchClassActivity = new WeakReference<>(null);
  private static boolean touchClassIsChat;
  private static boolean touchClassIsMainName;
  private static boolean touchClassIsTrampoline;
  private static WeakReference<Activity> touchMetricsActivity = new WeakReference<>(null);
  private static float touchDensity;
  private static int touchHeightPx;
  private static int touchSlopPx;

  private static void classifyTouchActivity(Activity activity) {
    if (touchClassActivity.get() == activity) return;
    touchClassActivity = new WeakReference<>(activity);
    touchClassIsChat = isChatActivity(activity);
    touchClassIsMainName = activity.getClass().getSimpleName().contains("MainActivity");
    touchClassIsTrampoline = isTrampoline(activity);
  }

  /** Cached density/height/touch-slop; forceRefresh on DOWN picks up rotation. */
  private static void ensureTouchMetrics(Activity activity, boolean forceRefresh) {
    if (!forceRefresh && touchMetricsActivity.get() == activity && touchDensity > 0f) return;
    android.util.DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
    touchDensity = metrics.density;
    // Event Y is in window coordinates: prefer the decor height (correct in
    // multi-window) and fall back to the display height before layout.
    View decor = activity.getWindow() != null ? activity.getWindow().peekDecorView() : null;
    touchHeightPx =
        decor != null && decor.getHeight() > 0 ? decor.getHeight() : metrics.heightPixels;
    touchSlopPx = ViewConfiguration.get(activity).getScaledTouchSlop();
    touchMetricsActivity = new WeakReference<>(activity);
  }

  private static void installSwipeBack(XposedModule module) {
    try {
      Method dispatch = Activity.class.getDeclaredMethod(
          "dispatchTouchEvent", MotionEvent.class);
      dispatch.setAccessible(true);
      module.hook(dispatch).intercept(chain -> {
        Activity activity = (Activity) chain.getThisObject();
        MotionEvent event = (MotionEvent) chain.getArg(0);
        try {
          // 0.8.1 observers (never consume): AI-translate long-press in chat,
          // page re-detection after a bottom-tab tap on the main activity.
          // Fast filter first (0.9.5): MOVE floods only matter to the translate
          // observer, and only when it is enabled; everything else is decided
          // by action + touch coordinates before any classification/scan work.
          int action = event.getActionMasked();
          if (action != MotionEvent.ACTION_MOVE || settings.translateEnabled) {
            classifyTouchActivity(activity);
            if (touchClassIsChat) {
              if (settings.translateEnabled) Translate.onTouch(activity, event, settings);
            } else if (action == MotionEvent.ACTION_UP && touchClassIsMainName) {
              // Coordinate filter: only a touch-up in the bottom tab strip
              // (same 0.82-height zone ChatFolders uses for tab labels) can be
              // a tab tap; list taps/scroll releases no longer trigger a scan.
              ensureTouchMetrics(activity, true); // UP is infrequent; stay rotation-fresh
              if (event.getY() >= touchHeightPx * 0.82f) {
                ChatFolders.requestScanSoon();
              }
            }
          }
        } catch (Throwable ignored) {
          // observers must never break dispatch
        }
        try {
          Boolean consumed = handleSwipeTouch(activity, event, chain);
          if (consumed != null) return consumed;
        } catch (Throwable t) {
          Log.w(TAG, "Animations swipe-back failed, resetting", t);
          resetSwipe(activity, true);
        }
        return chain.proceed();
      });
      // Second observation point: the chat decor's View.dispatchTouchEvent. If a LINE
      // activity overrides Activity.dispatchTouchEvent without calling super, the
      // activity hook never fires; the decor dispatch always runs before Compose.
      // Identity-filtered to the tracked chat decor; duplicate events (both hooks
      // firing for one touch) are deduplicated in handleSwipeTouch.
      Method viewDispatch = View.class.getDeclaredMethod(
          "dispatchTouchEvent", MotionEvent.class);
      viewDispatch.setAccessible(true);
      module.hook(viewDispatch).intercept(chain -> {
        Object self = chain.getThisObject();
        if (self == swipeDecor.get() && self instanceof View) {
          Activity activity = swipeActivity.get();
          if (activity == null) activity = lastResumed.get();
          if (activity != null) {
            classifyTouchActivity(activity);
          }
          if (activity != null && touchClassIsChat) {
            try {
              Boolean consumed = handleSwipeTouch(
                  activity, (MotionEvent) chain.getArg(0), chain);
              if (consumed != null) return consumed;
            } catch (Throwable t) {
              Log.w(TAG, "Animations swipe-back decor failed, resetting", t);
              resetSwipe(activity, true);
            }
          }
        }
        return chain.proceed();
      });
      status("anim-swipe-back", "installed (activity+decor dispatch, anywhere drag)");
    } catch (Throwable t) {
      status("anim-swipe-back", "FAILED " + t.getClass().getSimpleName());
      Log.w(TAG, "Animations swipe-back hook failed", t);
    }
  }

  /**
   * Returns TRUE/FALSE when the gesture machinery consumed the event, or null to let
   * LINE dispatch it normally. Only left-edge, horizontal-dominant drags in a chat room
   * are ever consumed; everything else (vertical scroll, taps, message long-press,
   * swipe-to-reply starting on a bubble, keyboard) flows through untouched. Until the
   * drag actually starts we consume nothing; when it starts we send the children a
   * synthetic ACTION_CANCEL so no pressed/scrolling state is left behind.
   */
  private static Boolean handleSwipeTouch(
      Activity activity, MotionEvent event, io.github.libxposed.api.XposedInterface.Chain chain)
      throws Throwable {
    if (swipeSyntheticCancel) return null;
    int action = event.getActionMasked();
    // Fast filter before any logic (0.9.5): once a gesture is neither tracked
    // (vertical scroll / bottom-strip start already ruled swipe out) nor
    // dragging, its MOVE flood can never start a swipe -- tracking is only
    // armed on ACTION_DOWN -- so reject without dedupe/classification/metrics.
    if (action == MotionEvent.ACTION_MOVE && !swipeTracking && !swipeDragging) {
      return null;
    }
    if (!settings.swipeBack) {
      if (swipeDragging && swipeActivity.get() == activity) resetSwipe(activity, true);
      return null;
    }
    // Dedupe: activity + decor hooks can both see the same MotionEvent.
    long eventKey = event.getDownTime() * 1000003L + event.getEventTime() * 31L + action;
    if (eventKey == swipeLastEventKey) {
      return swipeDragging ? Boolean.TRUE : null;
    }
    swipeLastEventKey = eventKey;
    if (swipeFinishing.contains(activity) || swipeCompleting) {
      // Watchdog-bounded (release/finish timers); this is the final net so
      // a stuck completing state can never consume touches indefinitely,
      // including in a different chat than the one that got stuck.
      long elapsedMs = swipeReleaseStartNanos == 0 ? 0
          : (System.nanoTime() - swipeReleaseStartNanos) / 1_000_000L;
      if (elapsedMs <= 3000) return Boolean.TRUE;
      Activity stuck = swipeActivity.get() != null ? swipeActivity.get() : activity;
      markSwipeRelease("touch-recover");
      swipeFinishing.remove(stuck);
      swipeCompleting = false;
      cleanupSwipeViews(stuck, true);
      if (stuck != activity) return null;
    }
    classifyTouchActivity(activity);
    if (!touchClassIsChat || touchClassIsTrampoline || activity.isFinishing()) {
      if (swipeDragging && swipeActivity.get() == activity) resetSwipe(activity, true);
      return null;
    }
    // Cached metrics; refreshed on DOWN so rotation between gestures is seen,
    // while MOVE/UP reuse them instead of re-reading DisplayMetrics per event.
    ensureTouchMetrics(activity, action == MotionEvent.ACTION_DOWN);
    float density = touchDensity;
    switch (action) {
      case MotionEvent.ACTION_DOWN: {
        // Telegram-style: drag may start anywhere on the chat content. The old
        // 28dp edge-only zone overlaps Android gesture-nav back and was ineffective.
        // Protect the bottom input/keyboard/sticker strip for non-edge starts.
        float edgePx = 32f * density;
        float downX = event.getX();
        float downY = event.getY();
        // Coordinate filter: bottom input/keyboard strip starts (non-edge)
        // never arm swipe tracking, so their MOVEs hit the fast filter above.
        boolean bottomStrip = downY > touchHeightPx - 150f * density;
        swipeEdgeStart = downX <= edgePx;
        if (!swipeDragging && (swipeEdgeStart || !bottomStrip)) {
          swipeActivity = new WeakReference<>(activity);
          swipeTracking = true;
          swipeStartX = downX;
          swipeStartY = downY;
          swipePointerId = event.getPointerId(0);
          if (swipeVelocity == null) swipeVelocity = VelocityTracker.obtain();
          else swipeVelocity.clear(); // Pooled tracker, no per-gesture allocation.
          swipeVelocity.addMovement(event);
          lastSwipeBack = "tracking " + (swipeEdgeStart ? "edge" : "mid-screen")
              + " on " + activity.getClass().getSimpleName();
        } else {
          swipeTracking = false;
        }
        return null; // Never consume the down: taps/long-press still work.
      }
      case MotionEvent.ACTION_MOVE: {
        if (swipeActivity.get() != activity || (!swipeTracking && !swipeDragging)) {
          return null;
        }
        int index = event.findPointerIndex(swipePointerId);
        if (index < 0) return swipeDragging ? Boolean.TRUE : null;
        float x = event.getX(index);
        float y = event.getY(index);
        if (swipeVelocity != null) swipeVelocity.addMovement(event);
        float dx = x - swipeStartX;
        float dy = y - swipeStartY;
        if (!swipeDragging) {
          int slop = touchSlopPx; // cached in ensureTouchMetrics (0.9.5)
          // Edge starts take over early; mid-screen starts need a clearer
          // horizontal-dominant drag so vertical scroll and short bubble
          // swipe-reply nudges are not hijacked. A committed rightward drag
          // wins over swipe-reply, matching Telegram.
          float threshold = swipeEdgeStart ? slop : Math.max(slop * 2f, 28f * density);
          if (dx > threshold && dx > Math.abs(dy) * 1.6f) {
            if (!beginSwipeDrag(activity)) {
              swipeTracking = false;
              return null;
            }
            // Children already saw DOWN/MOVE; cancel them cleanly, then own the gesture.
            MotionEvent cancel = MotionEvent.obtain(
                event.getDownTime(), event.getEventTime(),
                MotionEvent.ACTION_CANCEL, x, y, 0);
            swipeSyntheticCancel = true;
            try {
              chain.proceed(new Object[] {cancel});
            } finally {
              swipeSyntheticCancel = false;
              cancel.recycle();
            }
          } else {
            if (Math.abs(dy) > dx && Math.abs(dy) > slop) swipeTracking = false;
            return null;
          }
        }
        scheduleSwipeDragUpdate(activity, dx);
        return Boolean.TRUE;
      }
      case MotionEvent.ACTION_POINTER_DOWN: {
        if (swipeDragging && swipeActivity.get() == activity) {
          snapBackSwipe(activity);
          return Boolean.TRUE;
        }
        swipeTracking = false;
        return null;
      }
      case MotionEvent.ACTION_UP:
      case MotionEvent.ACTION_CANCEL: {
        if (swipeDragging && swipeActivity.get() == activity) {
          float velocityX = 0f;
          if (swipeVelocity != null && action == MotionEvent.ACTION_UP) {
            swipeVelocity.addMovement(event);
            swipeVelocity.computeCurrentVelocity(1000);
            velocityX = swipeVelocity.getXVelocity(swipePointerId);
          }
          finishSwipeDrag(activity, velocityX, action == MotionEvent.ACTION_CANCEL);
          return Boolean.TRUE;
        }
        swipeTracking = false;
        recycleSwipeVelocity();
        return null;
      }
      default:
        return swipeDragging && swipeActivity.get() == activity ? Boolean.TRUE : null;
    }
  }

  /**
   * The view that must move as ONE layer during swipe-back (0.6.5): the decor's direct
   * child containing android.R.id.content. Translating only the content parent left
   * LINE's chat header (a sibling outside that parent) behind, garbling both headers
   * over the revealed snapshot.
   */
  private static View swipeRootView(Activity activity) {
    try {
      Window window = activity.getWindow();
      View decor = window != null ? window.peekDecorView() : null;
      if (!(decor instanceof ViewGroup)) return null;
      View content = activity.findViewById(android.R.id.content);
      if (content == null) return null;
      View view = content;
      while (view.getParent() instanceof View && view.getParent() != decor) {
        view = (View) view.getParent();
      }
      return view.getParent() == decor ? view : null;
    } catch (Throwable ignored) {
      return null;
    }
  }

  /** Exact decor bounds, compensating decor padding (status/nav insets). */
  private static android.widget.FrameLayout.LayoutParams fullDecorParams(
      View decor, int width) {
    android.widget.FrameLayout.LayoutParams params =
        new android.widget.FrameLayout.LayoutParams(width, decor.getHeight());
    params.leftMargin = -decor.getPaddingLeft();
    params.topMargin = -decor.getPaddingTop();
    params.gravity = android.view.Gravity.TOP | android.view.Gravity.LEFT;
    return params;
  }

  private static boolean beginSwipeDrag(Activity activity) {
    View content = swipeRootView(activity);
    Window window = activity.getWindow();
    View decor = window != null ? window.peekDecorView() : null;
    if (content == null || !(decor instanceof ViewGroup)) return false;
    // Cancel any previous release animator first: cancelling now runs its
    // cleanup end-action (removing stale backdrop/shadow/snapshot and
    // restoring transforms/overlay), which must not undo the overlay hide
    // below or wipe this drag's state.
    cancelSwipeReleaseAnimator();
    // Hide falling overlay FIRST (0.6.6), before inserting any layer, and count it.
    SakuraView.setTransitionPaused(true);
    int hiddenCount = SakuraView.setOverlayHidden(true);
    swipeContent = content;
    content.animate().cancel();
    swipeDragging = true;
    swipeCompleting = false;
    swipeDecorWidth = decor.getWidth();
    swipeDecorHeight = decor.getHeight();
    float density = activity.getResources().getDisplayMetrics().density;
    ViewGroup decorGroup = (ViewGroup) decor;
    try {
      synchronized (savedWindowBg) {
        if (!savedWindowBg.containsKey(activity)) {
          savedWindowBg.put(activity, decor.getBackground());
        }
      }
      swipeTranslucentActive = "translucent".equals(translucentState.get(activity));
      if (swipeTranslucentActive) ensureOpaqueContentRoot(activity);
      if (swipeTranslucentActive) {
        // Real list is live underneath: window/decor fully transparent, no
        // snapshot, no backdrop. Content root got an opaque background in
        // ensureTranslucentChat so the chat looks normal at rest.
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setFormat(PixelFormat.TRANSLUCENT);
        decor.setBackgroundColor(Color.TRANSPARENT);
      } else {
        window.setBackgroundDrawable(new ColorDrawable(Color.rgb(16, 16, 18)));
      }
      // Static snapshot at exact final position (0.6.6): no parallax, no alpha,
      // no backdrop animation. Only the chat layer group translates.
      Bitmap snapshot = swipeTranslucentActive ? null : listSnapshot;
      if (snapshot != null && !snapshot.isRecycled()) {
        ImageView image = new ImageView(activity);
        image.setImageBitmap(snapshot);
        image.setScaleType(ImageView.ScaleType.FIT_XY);
        // Opaque backing so no window background can bleed through at the edges.
        image.setBackgroundColor(Color.rgb(16, 16, 18));
        image.setTag(DIM_TAG);
        swipeSnapshotView = image;
        decorGroup.addView(image, 0, snapshotParams(activity, decor));
        // Upload the full-res texture now (drag start) so the first revealed
        // frame does not pay the GPU upload mid-drag.
        beginLayer(image);
        try {
          image.buildLayer();
        } catch (Throwable ignored) {
        }
      } else if (!swipeTranslucentActive) {
        swipeBackdrop = new View(activity);
        swipeBackdrop.setBackgroundColor(Color.rgb(16, 16, 18));
        swipeBackdrop.setTag(DIM_TAG);
        decorGroup.addView(swipeBackdrop, 0, fullDecorParams(decor, decor.getWidth()));
      }
      swipeShadow = new View(activity);
      GradientDrawable shadow = new GradientDrawable(
          GradientDrawable.Orientation.LEFT_RIGHT,
          new int[] {Color.TRANSPARENT, Color.argb(110, 0, 0, 0)});
      swipeShadow.setBackground(shadow);
      int shadowWidth = Math.round(28f * density);
      swipeShadow.setTranslationX(-shadowWidth);
      decorGroup.addView(swipeShadow, 1, fullDecorParams(decor, shadowWidth));
    } catch (Throwable t) {
      Log.w(TAG, "Animations swipe backdrop failed", t);
    }
    // Moving group: every decor child except snapshot/shadow/backdrop and the
    // falling overlay (GONE). Header/input/floating siblings move with content.
    swipeMovingViews.clear();
    swipeMovingOrigTx.clear();
    refreshSwipeMovingViews(activity, content);
    swipeDecorChildCount = decorGroup.getChildCount();
    // Hardware layer on the chat content; snapshot texture was uploaded above.
    beginLayer(content);
    try {
      content.buildLayer();
    } catch (Throwable ignored) {
    }
    startSwipeMeter();
    lastSwipeBack = "dragging (" + (swipeTranslucentActive ? "translucent live list"
        : swipeSnapshotView != null ? "static list snapshot" : "dark backdrop")
        + ", " + (swipeEdgeStart ? "edge" : "mid-screen")
        + ", overlayHidden=" + hiddenCount + ", moving=" + swipeMovingViews.size() + ")";
    return true;
  }

  /**
   * Snapshot placement (0.6.6): match the chat window's visible display frame
   * (content area, status bar excluded) exactly, compensating decor position and
   * padding, so the snapshot bottom nav aligns with the real list at finish.
   */
  private static android.widget.FrameLayout.LayoutParams snapshotParams(
      Activity activity, View decor) {
    android.graphics.Rect frame = new android.graphics.Rect();
    decor.getWindowVisibleDisplayFrame(frame);
    int[] decorLoc = new int[2];
    decor.getLocationOnScreen(decorLoc);
    // Exact source frame size (0.6.8): the full-res bitmap displays 1:1 with
    // no scaling/filter blur, pixel-identical to the real list at finish.
    int width = snapshotFrameWidth > 0 ? snapshotFrameWidth
        : (frame.width() > 0 ? frame.width() : decor.getWidth());
    int height = snapshotFrameHeight > 0 ? snapshotFrameHeight
        : (frame.height() > 0 ? frame.height() : decor.getHeight());
    android.widget.FrameLayout.LayoutParams params =
        new android.widget.FrameLayout.LayoutParams(width, height);
    params.leftMargin = (frame.left - decorLoc[0]) - decor.getPaddingLeft();
    params.topMargin = (frame.top - decorLoc[1]) - decor.getPaddingTop();
    params.gravity = android.view.Gravity.TOP | android.view.Gravity.LEFT;
    return params;
  }

  /**
   * Adds any decor child that appeared after drag start (floating buttons,
   * late header/icon layers) to the moving group, preserving original TX for
   * views already tracked. New views get the current drag TX on next apply.
   */
  private static void refreshSwipeMovingViews(Activity activity, View content) {
    try {
      Window window = activity.getWindow();
      View decor = window != null ? window.peekDecorView() : null;
      if (!(decor instanceof ViewGroup)) return;
      ViewGroup decorGroup = (ViewGroup) decor;
      for (int i = 0; i < decorGroup.getChildCount(); i++) {
        View child = decorGroup.getChildAt(i);
        if (child == swipeSnapshotView || child == swipeShadow
            || child == swipeBackdrop) continue;
        if (child instanceof SakuraView) continue;
        if (DIM_TAG.equals(child.getTag())) continue;
        if (!swipeMovingViews.contains(child)) {
          // If it appeared mid-drag it has not been translated yet; its
          // original TX is its current TX minus current drag offset is unknown,
          // so record current TX and let apply add the full drag TX. Views
          // present from the start were recorded before any translation.
          float orig = swipeDragging && swipeContent != null
              ? child.getTranslationX() : child.getTranslationX();
          swipeMovingViews.add(child);
          swipeMovingOrigTx.add(orig);
        }
      }
      if (content != null && !swipeMovingViews.contains(content)) {
        swipeMovingViews.add(content);
        swipeMovingOrigTx.add(content.getTranslationX());
      }
      swipeDecorChildCount = decorGroup.getChildCount();
    } catch (Throwable ignored) {
    }
  }

  private static void markSwipeRelease(String step) {
    long elapsedMs = swipeReleaseStartNanos == 0 ? 0
        : (System.nanoTime() - swipeReleaseStartNanos) / 1_000_000L;
    String entry = step + "@" + elapsedMs + "ms";
    lastSwipeReleaseSequence = "release".equals(step)
        ? entry : lastSwipeReleaseSequence + " -> " + entry;
  }

  /** Coalesces MOVE updates to the latest X once per vsync (0.6.5). */
  private static void scheduleSwipeDragUpdate(Activity activity, float dx) {
    swipePendingDx = dx;
    if (swipeFrameScheduled) return;
    swipeFrameScheduled = true;
    Choreographer.getInstance().postFrameCallback(frameTime -> {
      swipeFrameScheduled = false;
      if (swipeDragging && swipeActivity.get() == activity) {
        updateSwipeDrag(activity, swipePendingDx);
      }
    });
  }

  private static void updateSwipeDrag(Activity activity, float dx) {
    if (swipeContent == null) return;
    try {
      Window window = activity.getWindow();
      View decor = window != null ? window.peekDecorView() : null;
      if (decor instanceof ViewGroup
          && ((ViewGroup) decor).getChildCount() != swipeDecorChildCount) {
        refreshSwipeMovingViews(activity, swipeContent);
      }
    } catch (Throwable ignored) {
    }
    int width = screenWidth(activity);
    float tx = Math.max(0f, Math.min(width, dx));
    applySwipeTransforms(width, tx);
  }

  /** Only the chat layer group + edge shadow move; snapshot stays static. */
  private static void applySwipeTransforms(int width, float tx) {
    for (int i = 0; i < swipeMovingViews.size(); i++) {
      swipeMovingViews.get(i).setTranslationX(swipeMovingOrigTx.get(i) + tx);
    }
    if (swipeShadow != null) {
      swipeShadow.setTranslationX(tx - swipeShadow.getWidth());
    }
  }

  private static void finishSwipeDrag(Activity activity, float velocityX, boolean cancelled) {
    float density = activity.getResources().getDisplayMetrics().density;
    int width = screenWidth(activity);
    // Apply the latest coalesced position before deciding, so release physics
    // start from where the finger actually is.
    if (swipeFrameScheduled) updateSwipeDrag(activity, swipePendingDx);
    float tx = swipeContent != null ? swipeContent.getTranslationX() : 0f;
    boolean fling = velocityX > 800f * density;
    lastSwipeBack = "released dx=" + Math.round(tx) + "/" + width
        + " vx=" + Math.round(velocityX);
    if (!cancelled && (tx > width * 0.35f || fling)) {
      completeSwipeBack(activity, velocityX);
    } else {
      snapBackSwipe(activity, velocityX);
    }
  }

  /**
   * One ValueAnimator drives every layer (0.6.5) so content/snapshot/shadow/backdrop
   * can never desync; duration is physics-consistent with remaining distance and
   * release velocity. Global-speed scaling of setDuration is compensated so the
   * computed duration is the real duration.
   */
  private static void animateSwipeRelease(
      Activity activity, float targetTx, long durationMs,
      android.view.animation.Interpolator interpolator, Runnable endAction) {
    animateSwipeRelease(activity, targetTx, durationMs, interpolator, endAction, false);
  }

  private static void animateSwipeRelease(
      Activity activity, float targetTx, long durationMs,
      android.view.animation.Interpolator interpolator, Runnable endAction,
      boolean completeOnCancel) {
    cancelSwipeReleaseAnimator();
    final int width = screenWidth(activity);
    final float startTx = swipeContent != null ? swipeContent.getTranslationX() : 0f;
    ValueAnimator animator = ValueAnimator.ofFloat(startTx, targetTx);
    int percent = settings.animSpeedPercent;
    long setDuration = percent > 0
        ? Math.round(durationMs * percent / 100.0) : durationMs;
    animator.setDuration(Math.max(1, setDuration));
    animator.setInterpolator(interpolator);
    // Watchdog (1.0 audit): swipe state must always reset. If this animator
    // never ends (window detached/paused mid-release, vsync stall), the
    // completing state would consume every touch forever and snap-back
    // would leave transforms/backdrop/overlay-hidden behind. The end
    // action therefore runs exactly once — from onAnimationEnd, from a
    // cancel, or from the watchdog below, whichever comes first.
    final int generation = ++swipeReleaseGeneration;
    final boolean[] ended = {false};
    Runnable runEndOnce = () -> {
      if (ended[0]) return;
      ended[0] = true;
      // cleanupSwipeViews bumps the generation before cancelling, disarming
      // this end action: a recovery cleanup must not let a cancelled
      // completing animator re-run its finish path afterwards.
      if (generation != swipeReleaseGeneration) return;
      if (endAction != null) endAction.run();
    };
    animator.addUpdateListener(a -> {
      if (ended[0]) return; // watchdog already forced the end state
      try {
        Window window = activity.getWindow();
        View decor = window != null ? window.peekDecorView() : null;
        if (decor instanceof ViewGroup
            && ((ViewGroup) decor).getChildCount() != swipeDecorChildCount) {
          refreshSwipeMovingViews(activity, swipeContent);
        }
      } catch (Throwable ignored) {
      }
      applySwipeTransforms(width, (Float) a.getAnimatedValue());
    });
    animator.addListener(new android.animation.AnimatorListenerAdapter() {
      private boolean cancelled;

      @Override
      public void onAnimationCancel(android.animation.Animator animation) {
        cancelled = true;
      }

      @Override
      public void onAnimationEnd(android.animation.Animator animation) {
        if (swipeReleaseAnimator == animator) swipeReleaseAnimator = null;
        // Completing swipe-back: even if the system cancels the animator,
        // jump to the end state and finish — never snap back to tx=0 (0.6.7).
        if (cancelled && completeOnCancel) {
          markSwipeRelease("anim-cancel->end");
          applySwipeTransforms(width, targetTx);
        }
        // Snap-back cancel also runs the end action: it is the cleanup, and
        // skipping it leaked backdrop/shadow/transforms/overlay-hidden.
        // Callers that cancel in order to take over (beginSwipeDrag,
        // cleanupSwipeViews) do so before installing their own state, and
        // cleanup is reentrancy-guarded.
        runEndOnce.run();
      }
    });
    swipeReleaseAnimator = animator;
    animator.start();
    mainHandler.postDelayed(() -> {
      if (ended[0] || generation != swipeReleaseGeneration
          || swipeReleaseAnimator != animator) {
        return; // ended/cancelled/superseded normally
      }
      swipeReleaseAnimator = null;
      if (activity.isDestroyed()) {
        ended[0] = true;
        swipeFinishing.remove(activity);
        swipeCompleting = false;
        cleanupSwipeViews(activity, true);
        return;
      }
      markSwipeRelease("watchdog-anim-end");
      applySwipeTransforms(width, targetTx);
      runEndOnce.run();
    }, Math.max(setDuration, durationMs) + 1500);
  }

  private static void cancelSwipeReleaseAnimator() {
    if (swipeReleaseAnimator != null) {
      try {
        swipeReleaseAnimator.cancel();
      } catch (Throwable ignored) {
      }
      swipeReleaseAnimator = null;
    }
  }

  private static void completeSwipeBack(Activity activity, float velocityX) {
    if (swipeContent == null) {
      resetSwipe(activity, true);
      return;
    }
    swipeCompleting = true;
    swipeFinishing.add(activity);
    // Suppress from release start (0.6.8), not only at anim end, so no system
    // pop can be armed by LINE during the slide-out.
    suppressSystemTransition(activity);
    swipeReleaseStartNanos = System.nanoTime();
    markSwipeRelease("release");
    lastSwipeBack = "completed (swipe back)";
    refreshSwipeMovingViews(activity, swipeContent);
    int width = screenWidth(activity);
    float tx = swipeContent.getTranslationX();
    float remaining = Math.max(0f, width - tx);
    // Faster release / shorter remaining distance = shorter slide-out (140-280ms).
    float speed = Math.max(Math.abs(velocityX), width / 0.28f);
    long duration = Math.round(1000f * remaining / speed);
    duration = Math.max(140, Math.min(280, duration));
    animateSwipeRelease(activity, width, duration, IOS_CURVE, () -> {
      // Atomic finish (0.6.7): chat is fully off-screen, snapshot/shadow still
      // in place, overlay still hidden. Suppress every system transition and
      // finish WITHOUT restoring translations or removing snapshot views.
      // Cleanup happens only in onDestroy, after the window is gone; doing it
      // here repainted the whole chat page before Android removed the window.
      applySwipeTransforms(width, width);
      markSwipeRelease("anim-end");
      finishAllowed.add(activity);
      suppressSystemTransition(activity);
      stopSwipeMeter();
      // Wait one vsync (0.6.8): let the compositor present the final
      // fully-slid-out frame before the window is removed, so snapshot->real
      // list swap cannot flash a half-composited frame. Two frame callbacks:
      // the first begins the final frame, the second begins after it was
      // presented. Nothing is restored/removed meanwhile (0.6.7 atomicity).
      Choreographer.getInstance().postFrameCallback(frameTime1 ->
          Choreographer.getInstance().postFrameCallback(frameTime2 -> {
            if (activity.isDestroyed()) return;
            suppressSystemTransition(activity);
            try {
              armReturnCover();
              activity.finish();
              markSwipeRelease("finish");
            } catch (Throwable t) {
              Log.w(TAG, "Animations swipe-back finish failed", t);
              markSwipeRelease("finish-failed");
              if (!activity.isFinishing()) {
                // Finish truly failed: only then recover the screen.
                swipeFinishing.remove(activity);
                swipeCompleting = false;
                cleanupSwipeViews(activity, true);
              }
            }
          }));
      // Finish watchdog (1.0 audit): if the frame callbacks never fire
      // (paused/detached window) finish() would never run and the chat
      // would stay off-screen with every touch consumed. Retry finish
      // once; if the activity is still alive and in swipeFinishing ~3s
      // after release, recover a usable chat instead of staying stuck.
      // Normal path destroys within milliseconds and both checks no-op
      // (onDestroy removes the activity from swipeFinishing).
      mainHandler.postDelayed(() -> {
        if (activity.isDestroyed() || !swipeFinishing.contains(activity)) return;
        if (!activity.isFinishing()) {
          markSwipeRelease("watchdog-finish-retry");
          try {
            suppressSystemTransition(activity);
            armReturnCover();
            activity.finish();
          } catch (Throwable t) {
            Log.w(TAG, "Animations swipe-back watchdog finish failed", t);
          }
        }
        mainHandler.postDelayed(() -> {
          if (activity.isDestroyed() || !swipeFinishing.contains(activity)) return;
          markSwipeRelease("watchdog-recover");
          swipeFinishing.remove(activity);
          swipeCompleting = false;
          cleanupSwipeViews(activity, true);
        }, 1500);
      }, 1500);
      // No cleanupSwipeViews here. onSwipeActivityDestroyed owns it.
    }, true);
  }

  private static void snapBackSwipe(Activity activity) {
    snapBackSwipe(activity, 0f);
  }

  private static void snapBackSwipe(Activity activity, float velocityX) {
    lastSwipeBack = "snapped back";
    if (swipeContent == null) {
      resetSwipe(activity, true);
      return;
    }
    swipeDragging = false;
    swipeTracking = false;
    recycleSwipeVelocity();
    int width = screenWidth(activity);
    float tx = swipeContent.getTranslationX();
    long duration = Math.round(260f * (width > 0 ? tx / width : 0f)) + 120;
    duration = Math.max(180, Math.min(300, duration));
    animateSwipeRelease(activity, 0f, duration, new OvershootInterpolator(0.55f), () -> {
      applySwipeTransforms(width, 0f);
      stopSwipeMeter();
      cleanupSwipeViews(activity, true);
    });
  }

  private static void cleanupSwipeViews(Activity activity) {
    cleanupSwipeViews(activity, true);
  }

  private static void cleanupSwipeViews(Activity activity, boolean restoreOverlay) {
    // Cancelling the release animator runs its cleanup end-action, which
    // re-enters here; the outer call owns the work.
    if (swipeCleanupInProgress) return;
    swipeCleanupInProgress = true;
    try {
    swipeReleaseGeneration++; // disarm release end action + watchdog
    cancelSwipeReleaseAnimator();
    try {
      if (swipeBackdrop != null && swipeBackdrop.getParent() instanceof ViewGroup) {
        ((ViewGroup) swipeBackdrop.getParent()).removeView(swipeBackdrop);
      }
      if (swipeShadow != null && swipeShadow.getParent() instanceof ViewGroup) {
        ((ViewGroup) swipeShadow.getParent()).removeView(swipeShadow);
      }
      if (swipeSnapshotView != null && swipeSnapshotView.getParent() instanceof ViewGroup) {
        ((ViewGroup) swipeSnapshotView.getParent()).removeView(swipeSnapshotView);
      }
    } catch (Throwable ignored) {
    }
    endLayer(swipeShadow);
    endLayer(swipeSnapshotView);
    swipeBackdrop = null;
    swipeShadow = null;
    swipeSnapshotView = null;
    if (swipeContent != null) endLayer(swipeContent);
    for (int i = 0; i < swipeMovingViews.size(); i++) {
      try {
        swipeMovingViews.get(i).setTranslationX(swipeMovingOrigTx.get(i));
      } catch (Throwable ignored) {
      }
    }
    swipeMovingViews.clear();
    swipeMovingOrigTx.clear();
    swipeContent = null;
    swipeDragging = false;
    swipeTracking = false;
    swipeCompleting = false;
    swipeFrameScheduled = false;
    recycleSwipeVelocity();
    String tState = translucentState.get(activity);
    if ("translucent".equals(tState) && settings.swipeBack && !activity.isDestroyed()) {
      // Stay translucent for the next drag; content root is opaque at rest.
      ensureOpaqueContentRoot(activity);
      try {
        Window w = activity.getWindow();
        if (w != null) {
          w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
          w.setFormat(PixelFormat.TRANSLUCENT);
          View d = w.peekDecorView();
          if (d != null) d.setBackgroundColor(Color.TRANSPARENT);
        }
      } catch (Throwable ignored) {
      }
    } else if (!settings.swipeBack && tState != null && !activity.isDestroyed()) {
      // Swipe-back off: never leave the chat translucent/transparent.
      restoreOpaqueChat(activity, "off (restored opaque)");
    } else {
      restoreWindowBg(activity);
    }
    swipeTranslucentActive = false;
    SakuraView.setTransitionPaused(false);
    if (restoreOverlay) SakuraView.setOverlayHidden(false);
    } finally {
      swipeCleanupInProgress = false;
    }
  }

  /** Hard reset (pause, error, toggle off): no animation, no leftover transform. */
  private static void resetSwipe(Activity activity, boolean restoreTransform) {
    if (swipeFinishing.contains(activity)) return; // Atomic release owns it.
    stopSwipeMeter();
    try {
      for (View v : swipeMovingViews) {
        try {
          v.animate().cancel();
        } catch (Throwable ignored) {
        }
      }
      if (swipeContent != null) swipeContent.animate().cancel();
    } catch (Throwable ignored) {
    }
    cleanupSwipeViews(activity, !activity.isFinishing());
  }

  private static void onSwipeActivityPaused(Activity activity) {
    // Completing/finishing is atomic and watchdog-bounded; everything else
    // (tracking, dragging, snap-back release with swipeContent still set)
    // resets immediately so no transform/backdrop survives a pause.
    if (swipeFinishing.contains(activity) || swipeCompleting) return;
    if (swipeActivity.get() == activity
        && (swipeDragging || swipeTracking || swipeContent != null)) {
      resetSwipe(activity, true);
    }
  }

  /**
   * Belt-and-braces recovery when a chat resumes: a completing swipe-back
   * whose finish never took effect (activity resumed again, not finishing,
   * release started >1.5s ago) or a snap-back whose animator died without
   * cleanup must not leave the chat touch-blocked or transformed. The
   * release/finish watchdogs normally beat this; resume is the last net.
   */
  private static void recoverStuckSwipeOnResume(Activity activity) {
    try {
      if (activity.isFinishing()) return;
      if (swipeFinishing.contains(activity) || swipeCompleting) {
        long elapsedMs = swipeReleaseStartNanos == 0 ? Long.MAX_VALUE
            : (System.nanoTime() - swipeReleaseStartNanos) / 1_000_000L;
        if (elapsedMs > 1500) {
          markSwipeRelease("resume-recover");
          swipeFinishing.remove(activity);
          swipeCompleting = false;
          cleanupSwipeViews(activity, true);
        }
        return;
      }
      if (swipeActivity.get() == activity && swipeContent != null
          && !swipeDragging && swipeReleaseAnimator == null) {
        cleanupSwipeViews(activity, true);
      }
    } catch (Throwable ignored) {
    }
  }

  /** Only place completing swipe-back state is torn down (window already gone). */
  private static void onSwipeActivityDestroyed(Activity activity) {
    boolean wasFinishing = swipeFinishing.remove(activity);
    translucentState.remove(activity);
    finishAllowed.remove(activity);
    synchronized (savedDecorBg) {
      savedDecorBg.remove(activity);
    }
    if (lastChatActivity.get() == activity) {
      lastChatActivity = new WeakReference<>(null);
    }
    if (wasFinishing) markSwipeRelease("destroy-cleanup");
    if (swipeActivity.get() == activity || wasFinishing) {
      // Bypass resetSwipe's finishing guard by clearing the set first (above).
      swipeCompleting = false;
      cleanupSwipeViews(activity, true); // Window gone: clear hidden flag for next chat.
      if (wasFinishing) {
        // Safe to recycle now: the snapshot view's window no longer exists.
        // Recycling earlier (MainActivity resume) blanked the still-visible
        // snapshot in the dying chat window — an exit-flash contributor.
        Bitmap old = listSnapshot;
        if (old != null && old == returnCoverBitmap) {
          // Ownership transferred to the return cover (0.6.9); it recycles
          // after the cover is removed on MainActivity.
          listSnapshot = null;
        } else {
          listSnapshot = null;
          if (old != null && !old.isRecycled()) old.recycle();
        }
      }
      swipeActivity = new WeakReference<>(null);
    }
  }

  // Drag frame meter: frames + worst gap across drag and release (diagnostics).
  private static void startSwipeMeter() {
    swipeMeterStartNanos = System.nanoTime();
    swipeMeterLastNanos = swipeMeterStartNanos;
    swipeMeterFrames = 0;
    swipeMeterWorstGapMs = 0;
    if (swipeMeterRunning) return;
    swipeMeterRunning = true;
    Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback() {
      @Override
      public void doFrame(long frameTimeNanos) {
        if (!swipeMeterRunning) return;
        swipeMeterFrames++;
        long gapMs = (frameTimeNanos - swipeMeterLastNanos) / 1_000_000L;
        if (swipeMeterFrames > 1 && gapMs > swipeMeterWorstGapMs) {
          swipeMeterWorstGapMs = gapMs;
        }
        swipeMeterLastNanos = frameTimeNanos;
        Choreographer.getInstance().postFrameCallback(this);
      }
    });
  }

  private static void stopSwipeMeter() {
    if (!swipeMeterRunning) return;
    swipeMeterRunning = false;
    long elapsedMs = (System.nanoTime() - swipeMeterStartNanos) / 1_000_000L;
    lastSwipeFrames = swipeMeterFrames + " frames / " + elapsedMs
        + "ms, worst gap " + swipeMeterWorstGapMs + "ms";
  }
  private static void recycleSwipeVelocity() {
    // Pooled (0.6.5): clear and keep for the next gesture instead of recycle/obtain.
    if (swipeVelocity != null) {
      try {
        swipeVelocity.clear();
      } catch (Throwable ignored) {
        swipeVelocity = null;
      }
    }
  }

  // ---- chat-list snapshot (Telegram reveal, memory only) ------------------------

  private static boolean isMainActivity(Activity activity) {
    return activity.getClass().getName().endsWith(".main.MainActivity")
        || activity.getClass().getSimpleName().equals("MainActivity")
        && activity.getClass().getName().contains("jp.naver.line");
  }

  /**
   * Captures the chat list content frame as a full-resolution bitmap via PixelCopy (async GPU copy,
   * no main-thread redraw) when leaving the main screen toward a chat. Kept only in
   * memory for the swipe-back reveal; cleared when the main screen resumes. Never
   * written to disk or logged.
   */
  private static void captureListSnapshot(Activity activity, boolean force) {
    try {
      if (!settings.swipeBack) return;
      // Translucent reveal proven (0.9.5): snapshot would never be displayed,
      // so skip the PixelCopy + full-res bitmap allocation altogether.
      if (translucentSwipeProven) {
        snapshotFrom = "skipped (translucent proven)";
        return;
      }
      if (returnCoverView != null) return; // Never replace/recycle under the cover.
      long now = System.currentTimeMillis();
      if (!force && (snapshotCapturing || now - snapshotCapturedAt < 400)) return;
      Window window = activity.getWindow();
      View decor = window != null ? window.peekDecorView() : null;
      if (decor == null || decor.getWidth() <= 0 || decor.getHeight() <= 0) return;
      // Content frame only (0.6.6): visible display frame excludes the status bar.
      // Capturing the full decor and stretching it into the chat decor (different
      // insets/bottom nav) caused the offset/duplicated-nav glitch.
      android.graphics.Rect frame = new android.graphics.Rect();
      decor.getWindowVisibleDisplayFrame(frame);
      int[] decorLoc = new int[2];
      decor.getLocationOnScreen(decorLoc);
      int srcLeft = Math.max(0, frame.left - decorLoc[0]);
      int srcTop = Math.max(0, frame.top - decorLoc[1]);
      int srcWidth = Math.min(frame.width(), decor.getWidth() - srcLeft);
      int srcHeight = Math.min(frame.height(), decor.getHeight() - srcTop);
      if (srcWidth <= 0 || srcHeight <= 0) return;
      // Full resolution (0.6.8): quarter-res upscaled 4x was visibly blurry.
      // HARDWARE bitmap keeps the pixels GPU-resident (no CPU upload at drag
      // start); PixelCopy into HARDWARE is not accepted on every build, so a
      // failed copy retries once into full-res ARGB_8888. A forced capture
      // (right before opening a chat) always runs and wins via generation
      // guard, so a stale settled snapshot (old rows/toasts/banners) can
      // never be the one revealed — that mismatch flashed at exit.
      final int generation = ++snapshotGeneration;
      snapshotCapturing = true;
      requestSnapshotCopy(activity, window, srcLeft, srcTop, srcWidth, srcHeight,
          frame, decor, generation, true);
    } catch (Throwable t) {
      snapshotCapturing = false;
      Log.w(TAG, "Animations list snapshot failed", t);
    }
  }

  private static void requestSnapshotCopy(Activity activity, Window window,
      int srcLeft, int srcTop, int srcWidth, int srcHeight,
      android.graphics.Rect frame, View decor, int generation, boolean tryHardware) {
    Bitmap bitmap;
    String configName;
    try {
      if (tryHardware && Build.VERSION.SDK_INT >= 26) {
        bitmap = Bitmap.createBitmap(srcWidth, srcHeight, Bitmap.Config.HARDWARE);
        configName = "HARDWARE";
      } else {
        bitmap = Bitmap.createBitmap(srcWidth, srcHeight, Bitmap.Config.ARGB_8888);
        configName = "ARGB_8888";
      }
    } catch (Throwable t) {
      if (tryHardware) {
        requestSnapshotCopy(activity, window, srcLeft, srcTop, srcWidth, srcHeight,
            frame, decor, generation, false);
      } else {
        snapshotCapturing = false;
      }
      return;
    }
    android.graphics.Rect srcRect =
        new android.graphics.Rect(srcLeft, srcTop, srcLeft + srcWidth, srcTop + srcHeight);
    try {
      PixelCopy.request(window, srcRect, bitmap, result -> {
        try {
          if (generation != snapshotGeneration) {
            bitmap.recycle(); // A fresher capture superseded this one.
            return;
          }
          if (result == PixelCopy.SUCCESS) {
            snapshotCapturing = false;
            Bitmap old = listSnapshot;
            listSnapshot = bitmap;
            snapshotFrom = activity.getClass().getSimpleName();
            snapshotConfigName = configName;
            snapshotCapturedAt = System.currentTimeMillis();
            snapshotSourceWidth = decor.getWidth();
            snapshotSourceHeight = decor.getHeight();
            snapshotFrameLeft = frame.left;
            snapshotFrameTop = frame.top;
            snapshotFrameWidth = srcWidth;
            snapshotFrameHeight = srcHeight;
            if (old != null && old != bitmap && old != returnCoverBitmap
                && !old.isRecycled() && swipeSnapshotView == null) {
              old.recycle();
            }
          } else if (tryHardware) {
            bitmap.recycle();
            requestSnapshotCopy(activity, window, srcLeft, srcTop, srcWidth,
                srcHeight, frame, decor, generation, false);
          } else {
            snapshotCapturing = false;
            bitmap.recycle();
            snapshotFrom = "capture failed " + result;
          }
        } catch (Throwable ignored) {
        }
      }, mainHandler);
    } catch (Throwable t) {
      if (tryHardware) {
        try { bitmap.recycle(); } catch (Throwable ignored) {}
        requestSnapshotCopy(activity, window, srcLeft, srcTop, srcWidth,
            srcHeight, frame, decor, generation, false);
      } else {
        snapshotCapturing = false;
        Log.w(TAG, "Animations list snapshot failed", t);
      }
    }
  }

  private static void clearListSnapshot() {
    try {
      Bitmap old = listSnapshot;
      listSnapshot = null;
      snapshotFrom = "none";
      snapshotConfigName = "none";
      // Never recycle here (0.6.8): this runs on MainActivity resume, while
      // the dying chat window may still be presenting this bitmap in its
      // snapshot view — recycling blanked it for a frame (exit flash).
      // onSwipeActivityDestroyed recycles after the window is gone; if no
      // swipe happened, GC reclaims it.
      if (old != null && old != returnCoverBitmap && !old.isRecycled()
          && swipeSnapshotView == null && swipeFinishing.isEmpty()) {
        old.recycle();
      }
    } catch (Throwable ignored) {
    }
  }


  // ---- return cover (0.6.9) ---------------------------------------------------

  private static void armReturnCover() {
    if (swipeTranslucentActive) {
      // Live list already underneath: no snapshot swap, no cover, no flash.
      lastReturnCover = "disabled (translucent live list)";
      return;
    }
    Bitmap snapshot = listSnapshot;
    if (snapshot == null || snapshot.isRecycled()) {
      lastReturnCover = "not armed (no snapshot)";
      return;
    }
    returnCoverBitmap = snapshot;
    pendingReturnCoverAt = SystemClock.elapsedRealtime();
    // Defer module work from finish until cover shown + 500ms (set on show);
    // this initial window covers resume hooks that run before ours.
    deferReturnWorkUntil = pendingReturnCoverAt + 800;
    lastReturnCover = "armed";
  }

  private static boolean hasPendingReturnCover() {
    return returnCoverBitmap != null && pendingReturnCoverAt != 0
        && SystemClock.elapsedRealtime() - pendingReturnCoverAt < 2500;
  }

  /** True during swipe-return cover window: defer non-essential module work. */
  static boolean shouldDeferReturnWork() {
    return returnCoverView != null
        || SystemClock.elapsedRealtime() < deferReturnWorkUntil;
  }

  static long returnWorkDeferDelayMs() {
    long remaining = deferReturnWorkUntil - SystemClock.elapsedRealtime();
    return Math.max(0, Math.min(1200, remaining));
  }

  private static boolean showReturnCover(Activity activity) {
    try {
      if (!hasPendingReturnCover()) {
        if (returnCoverBitmap != null) { // Stale pending: drop it.
          Bitmap stale = returnCoverBitmap;
          returnCoverBitmap = null;
          pendingReturnCoverAt = 0;
          deferReturnWorkUntil = 0;
          if (stale != null && !stale.isRecycled() && stale != listSnapshot) stale.recycle();
        }
        return false;
      }
      Window window = activity.getWindow();
      View decor = window != null ? window.peekDecorView() : null;
      if (!(decor instanceof ViewGroup)) return false;
      removeReturnCover(activity, "replace");
      Bitmap bitmap = returnCoverBitmap;
      ImageView cover = new ImageView(activity);
      cover.setImageBitmap(bitmap);
      cover.setScaleType(ImageView.ScaleType.FIT_XY);
      cover.setBackgroundColor(Color.rgb(16, 16, 18));
      cover.setTag(RETURN_COVER_TAG);
      cover.setClickable(false);
      cover.setFocusable(false);
      cover.setFocusableInTouchMode(false);
      cover.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
      ViewGroup decorGroup = (ViewGroup) decor;
      // Identical bounds to the revealed snapshot in the chat window.
      decorGroup.addView(cover, snapshotParams(activity, decor));
      cover.bringToFront();
      beginLayer(cover);
      try { cover.buildLayer(); } catch (Throwable ignored) {}
      returnCoverView = cover;
      returnCoverShownBitmap = bitmap;
      returnCoverActivity = new WeakReference<>(activity);
      returnCoverShownAt = SystemClock.elapsedRealtime();
      pendingReturnCoverAt = 0;
      deferReturnWorkUntil = returnCoverShownAt + 500;
      lastReturnCover = "shown";
      final int generation = ++returnCoverGeneration;
      // Hold until list stable: at least 350ms and 3 vsyncs post-resume,
      // capped at 600ms. Instant removal (pixel-identical) avoids ghosting.
      final int[] frames = {0};
      Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback() {
        @Override public void doFrame(long frameTimeNanos) {
          if (generation != returnCoverGeneration || returnCoverView != cover) return;
          frames[0]++;
          long elapsed = SystemClock.elapsedRealtime() - returnCoverShownAt;
          if (frames[0] >= 3 && elapsed >= 350) {
            removeReturnCover(activity, "stable " + frames[0] + " frames");
          } else if (elapsed < 600) {
            Choreographer.getInstance().postFrameCallback(this);
          } else {
            removeReturnCover(activity, "cap");
          }
        }
      });
      mainHandler.postDelayed(() -> {
        if (generation == returnCoverGeneration) removeReturnCover(activity, "cap-handler");
      }, 620);
      return true;
    } catch (Throwable t) {
      Log.w(TAG, "Animations return cover failed", t);
      lastReturnCover = "failed " + t.getClass().getSimpleName();
      return false;
    }
  }

  private static void removeReturnCover(Activity activity, String reason) {
    try {
      View cover = returnCoverView;
      if (cover == null) return;
      Activity owner = returnCoverActivity.get();
      if (activity != null && owner != null && owner != activity
          && !"replace".equals(reason)) return;
      returnCoverGeneration++;
      returnCoverView = null;
      returnCoverActivity = new WeakReference<>(null);
      long duration = returnCoverShownAt == 0 ? 0
          : SystemClock.elapsedRealtime() - returnCoverShownAt;
      endLayer(cover);
      if (cover.getParent() instanceof ViewGroup) {
        ((ViewGroup) cover.getParent()).removeView(cover);
      }
      if (cover instanceof ImageView) ((ImageView) cover).setImageBitmap(null);
      Bitmap bitmap = returnCoverShownBitmap;
      returnCoverShownBitmap = null;
      if (bitmap != null && bitmap == returnCoverBitmap) returnCoverBitmap = null;
      if (bitmap != null && bitmap == listSnapshot) listSnapshot = null;
      if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
      lastReturnCover = "shown " + duration + "ms (" + reason + ")";
    } catch (Throwable ignored) {
    }
  }

  // ---- folder-switch slide ------------------------------------------------------

  /** Called by NativeFolders when the selected folder changes (native or custom). */
  static void onFolderSwitch(long folderId) {
    try {
      long previousId = lastFolderId;
      lastFolderId = folderId;
      if (!settings.folderSwitchAnim || settings.animSpeedPercent <= 0) return;
      if (transitionRunning) return; // Never fight a screen transition for frames.
      if (shouldDeferReturnWork()) return; // No folder slide on swipe return (0.6.9).
      if (previousId < 0 || previousId == folderId) return;
      Activity activity = lastResumed.get();
      if (activity == null || activity.isFinishing()) return;
      float direction = folderId > previousId ? 1f : -1f;
      float density = activity.getResources().getDisplayMetrics().density;
      activity.runOnUiThread(() -> {
        try {
          View content = contentView(activity);
          if (content == null) return;
          // Short + subtle + hardware layer: the Compose list is recomposing at the
          // same time, so a long full-screen alpha slide just doubles the work.
          long duration = transitionDuration(160);
          beginLayer(content);
          content.animate().cancel();
          content.setTranslationX(direction * 16f * density);
          content.setAlpha(0.85f);
          content.animate()
              .translationX(0f).alpha(1f)
              .setDuration(duration)
              .setInterpolator(IOS_CURVE)
              .withEndAction(() -> {
                resetContentTransform(activity);
                endLayer(content);
              })
              .start();
        } catch (Throwable ignored) {
        }
      });
    } catch (Throwable ignored) {
    }
  }

  // ---- message bounce (experimental) ---------------------------------------------

  private static final Set<Activity> messageObserverAttached =
      java.util.Collections.newSetFromMap(new WeakHashMap<>());
  private static volatile long messageObserverSettledAt;

  /**
   * LINE's chat is Compose-rendered, so there is no reliable per-message view. Best effort:
   * watch the chat window hierarchy and spring-animate sizable child views that appear after
   * the screen settles (new message rows / panels on builds that still use views). On pure
   * Compose builds nothing matches and this silently does nothing.
   */
  private static void attachMessageObserver(Activity activity) {
    synchronized (messageObserverAttached) {
      if (!messageObserverAttached.add(activity)) return;
    }
    messageObserverSettledAt = System.currentTimeMillis() + 2000;
    try {
      View decor = activity.getWindow() != null ? activity.getWindow().peekDecorView() : null;
      if (decor == null) return;
      decor.post(() -> attachHierarchyListener(decor, 0, new int[] {0}));
    } catch (Throwable t) {
      Log.w(TAG, "Animations message observer failed", t);
    }
  }

  private static void attachHierarchyListener(View view, int depth, int[] budget) {
    if (!(view instanceof ViewGroup) || depth > 5 || budget[0] > 60) return;
    budget[0]++;
    ViewGroup group = (ViewGroup) view;
    try {
      if (!hasHierarchyListener(group)) {
        group.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
          @Override
          public void onChildViewAdded(View parent, View child) {
            maybeBounceMessage(child);
            attachHierarchyListener(child, depth + 1, budget);
          }

          @Override
          public void onChildViewRemoved(View parent, View child) {}
        });
      }
    } catch (Throwable ignored) {
    }
    for (int i = 0; i < group.getChildCount(); i++) {
      attachHierarchyListener(group.getChildAt(i), depth + 1, budget);
    }
  }

  private static boolean hasHierarchyListener(ViewGroup group) {
    try {
      Field field = ViewGroup.class.getDeclaredField("mOnHierarchyChangeListener");
      field.setAccessible(true);
      return field.get(group) != null;
    } catch (Throwable ignored) {
      return true; // Unknown: never replace a listener we cannot see.
    }
  }

  private static volatile long lastMessageBounceAt;

  private static void maybeBounceMessage(View child) {
    try {
      if (!EffectSettings.MESSAGE_IOS_BOUNCE.equals(settings.messageAnim)) return;
      if (transitionRunning) return;
      long now = System.currentTimeMillis();
      if (now < messageObserverSettledAt) return;
      if (now - lastMessageBounceAt < 300) return; // At most one bounce per 300ms.
      lastMessageBounceAt = now;
      if (child.getTag() != null && String.valueOf(child.getTag()).contains("sakuraalways")) {
        return; // Our own overlays (falling effects, category strip, dim).
      }
      child.post(() -> {
        try {
          float density = child.getResources().getDisplayMetrics().density;
          if (child.getHeight() < 24 * density || child.getWidth() < 60 * density) return;
          if (child.getHeight() > child.getResources().getDisplayMetrics().heightPixels * 0.6f) {
            return; // Full-screen container, not a message row.
          }
          long duration = transitionDuration(320);
          child.setPivotX(child.getWidth() / 2f);
          child.setPivotY(child.getHeight());
          child.setScaleX(0.85f);
          child.setScaleY(0.85f);
          child.setAlpha(0f);
          child.animate()
              .scaleX(1f).scaleY(1f).alpha(1f)
              .setDuration(duration)
              .setInterpolator(MESSAGE_SPRING)
              .start();
        } catch (Throwable ignored) {
        }
      });
    } catch (Throwable ignored) {
    }
  }

  // ---- bottom-nav bounce (experimental) -------------------------------------------

  private static final Set<View> bottomNavObserved =
      java.util.Collections.newSetFromMap(new WeakHashMap<>());
  private static final Set<Activity> bottomNavScanned =
      java.util.Collections.newSetFromMap(new WeakHashMap<>());
  private static final String[] BOTTOM_TAB_LABELS = {
    "主頁", "聊天", "逛逛", "TODAY", "錢包", "新聞", "購物", "Home", "Chats", "Wallet"
  };

  /**
   * Observes touches on bottom-tab-like views (bottom strip, tab label in text or content
   * description) without consuming them, and plays a small iOS-style scale bounce. Views that
   * already have a touch listener are left alone.
   */
  private static void attachBottomNavBounce(Activity activity) {
    try {
      if (!settings.bottomNavBounce || activity.isFinishing()) return;
      // Tree traversal + getLocationOnScreen per view is expensive; scan each activity
      // once, not on every resume.
      synchronized (bottomNavScanned) {
        if (!bottomNavScanned.add(activity)) return;
      }
      View decor = activity.getWindow() != null ? activity.getWindow().peekDecorView() : null;
      if (decor == null) return;
      int screenHeight = activity.getResources().getDisplayMetrics().heightPixels;
      float density = activity.getResources().getDisplayMetrics().density;
      List<View> candidates = new ArrayList<>();
      collectBottomNavCandidates(decor, screenHeight, density, 0, new int[] {0}, candidates);
      for (View view : candidates) {
        synchronized (bottomNavObserved) {
          if (!bottomNavObserved.add(view)) continue;
        }
        if (hasTouchListener(view)) continue;
        view.setOnTouchListener((v, event) -> {
          if (event.getAction() == MotionEvent.ACTION_UP && settings.bottomNavBounce) {
            bounceView(v);
          }
          return false; // Observe only; LINE's own click handling is untouched.
        });
      }
    } catch (Throwable t) {
      Log.w(TAG, "Animations bottom-nav observer failed", t);
    }
  }

  private static void collectBottomNavCandidates(
      View view, int screenHeight, float density, int depth, int[] budget, List<View> out) {
    if (view == null || depth > 8 || budget[0] > 400 || out.size() >= 12) return;
    budget[0]++;
    try {
      int[] location = new int[2];
      view.getLocationOnScreen(location);
      int screenWidth = view.getResources().getDisplayMetrics().widthPixels;
      boolean nearBottom = location[1] > screenHeight - 110 * density
          && view.getHeight() > 24 * density && view.getHeight() < 110 * density
          && view.getWidth() > 36 * density
          // Tab items are narrow; full-width rows near the bottom are chat rows, not tabs.
          && view.getWidth() < screenWidth * 0.32f;
      if (nearBottom && (view.isClickable() || hasTabLabel(view))) {
        out.add(view);
        return;
      }
    } catch (Throwable ignored) {
    }
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) {
        collectBottomNavCandidates(
            group.getChildAt(i), screenHeight, density, depth + 1, budget, out);
      }
    }
  }

  private static boolean hasTabLabel(View view) {
    try {
      CharSequence description = view.getContentDescription();
      if (description != null) {
        for (String label : BOTTOM_TAB_LABELS) {
          if (description.toString().contains(label)) return true;
        }
      }
      if (view instanceof android.widget.TextView) {
        CharSequence text = ((android.widget.TextView) view).getText();
        if (text != null) {
          for (String label : BOTTOM_TAB_LABELS) {
            if (label.contentEquals(text)) return true;
          }
        }
      }
    } catch (Throwable ignored) {
    }
    return false;
  }

  private static boolean hasTouchListener(View view) {
    try {
      Method getListenerInfo = View.class.getDeclaredMethod("getListenerInfo");
      getListenerInfo.setAccessible(true);
      Object info = getListenerInfo.invoke(view);
      if (info == null) return false;
      Field field = info.getClass().getDeclaredField("mOnTouchListener");
      field.setAccessible(true);
      return field.get(info) != null;
    } catch (Throwable ignored) {
      return true; // Unknown: do not replace a listener we cannot see.
    }
  }

  private static void bounceView(View view) {
    try {
      long duration = transitionDuration(280);
      view.animate().cancel();
      view.setScaleX(0.82f);
      view.setScaleY(0.82f);
      view.animate()
          .scaleX(1f).scaleY(1f)
          .setDuration(duration)
          .setInterpolator(NAV_SPRING)
          .start();
    } catch (Throwable ignored) {
    }
  }

  // ---- sticker speed (experimental) ------------------------------------------------

  /**
   * Animated stickers use LINE-internal decoders (APNG/Lottie-like) with no public speed API.
   * Best effort: sticker-stack {@code setDuration} calls already route to the sticker speed
   * in {@link #scaleDuration}; additionally, if LINE bundles Lottie, multiply its speed when
   * the caller is sticker code. Anything else silently keeps LINE's speed.
   */
  private static void installSticker(XposedModule module, ClassLoader classLoader) {
    boolean lottie = false;
    try {
      Class<?> lottieView = Class.forName(
          "com.airbnb.lottie.LottieAnimationView", false, classLoader);
      Method setSpeed = lottieView.getMethod("setSpeed", float.class);
      module.hook(setSpeed).intercept(chain -> {
        try {
          int percent = settings.stickerSpeedPercent;
          Object arg = chain.getArg(0);
          if (percent != 100 && arg instanceof Number && stackContainsSticker()) {
            float scaled = ((Number) arg).floatValue() * percent / 100f;
            return chain.proceed(new Object[] {scaled});
          }
        } catch (Throwable ignored) {
        }
        return chain.proceed();
      });
      lottie = true;
    } catch (Throwable t) {
      Log.i(TAG, "Animations: no Lottie sticker path (" + t.getClass().getSimpleName() + ")");
    }
    status("anim-sticker (experimental)",
        "installed (sticker-stack durations" + (lottie ? " + Lottie speed" : "") + ")");
  }

  private static boolean stackContainsSticker() {
    StackTraceElement[] stack = Thread.currentThread().getStackTrace();
    int limit = Math.min(stack.length, 24);
    for (int i = 2; i < limit; i++) {
      String name = stack[i].getClassName();
      if (name.contains("sticker") || name.contains("Sticker")) return true;
    }
    return false;
  }
}
