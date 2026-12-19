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
import android.view.ViewTreeObserver;
import android.view.animation.Animation;
import android.view.animation.DecelerateInterpolator;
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
 * <p>1.5.8: ios_push chat enter/exit returns to the 0.6.3 system window
 * transition. 1.5.7 evidence (waits 76-374ms yet worst gaps 8/41/74/50/83/58ms)
 * showed holding the decor off-screen until frame cadence stabilised does not
 * reliably help: cold-load bursts continue during the decor-transform slide,
 * and translating the full-screen Compose decor redraws it. With a system
 * window transition SurfaceFlinger moves the window surface instead, so the
 * load burst no longer competes with a per-frame decor redraw. Only the
 * user-selected ios_push style takes this path for chat rooms; every other
 * style (incl. bottom, and non-chat screens) keeps the decor transform, and
 * swipe-back keeps its own gesture. No off-screen hold / stable wait here.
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
  // 1.6.1: swipe edge shadow gets its own tag so the stale-layer sweep can
  // find it even when the static field was already nulled.
  private static final String SHADOW_TAG = "tw.yuzhen.sakuraalways.swipe_shadow";
  // 1.6.1 stale-layer sweep diagnostics (anim-stale-layers).
  private static volatile int staleLayersRemoved;
  private static volatile String lastStaleLayerSweep = "none";
  private static volatile int loadshedForceResumes;
  private static int transitionLoadshedGeneration;
  private static final long PUSH_BASE_MS = 300;
  private static final long ZOOM_BASE_MS = 280;
  // Cached interpolators: allocating a PathInterpolator per animation (and per dim /
  // parallax / folder slide) is pure GC churn on the transition hot path.
  private static final PathInterpolator IOS_CURVE = new PathInterpolator(0.32f, 0.72f, 0f, 1f);
  // 1.5.6: Telegram-style chat enter curve (DecelerateInterpolator 1.5).
  private static final DecelerateInterpolator CHAT_ENTER_CURVE =
      new DecelerateInterpolator(1.5f);
  // 1.5.7: chat decor waits off-screen until frame cadence is stable
  // (content finished its cold load), capped so a slow chat never reads
  // as a hang. The list underneath stays visible through the transparent
  // window during the wait, so this reads as the list holding for a
  // beat, never as a black/blank screen. Evidence (1.5.6): first frame
  // ready at 27ms and wait only 34-41ms, yet the slide still hit
  // 49/83ms worst gaps -- the first frame existing is not the content
  // being done loading; the load burst ran during the slide. Warm
  // chats (2nd/3rd tap) have no burst, so they pass the stability
  // check at the minimum hold and slide almost immediately.
  private static final long CHAT_ENTER_WAIT_TIMEOUT_MS = 350;
  private static final long CHAT_ENTER_MIN_HOLD_MS = 70;
  // A frame gap at/under this counts as stable cadence (120Hz=8ms,
  // 60Hz=17ms, one missed 120Hz frame=17ms; a cold-load burst is
  // 49-83ms and resets the streak).
  private static final long CHAT_ENTER_STABLE_GAP_MS = 24;
  // Consecutive stable gaps required after the first drawn frame.
  private static final int CHAT_ENTER_STABLE_FRAMES = 4;
  // 1.4.0: shared Motion tokens (Motion.java) — one spring vocabulary for
  // settings UI + LINE. Swipe-back completes on snappy, snaps back on
  // smooth; both preserve release velocity analytically (animateSwipeSpring).
  private static final float MOTION_SMOOTH_RESPONSE = Motion.SMOOTH_RESPONSE;
  private static final float MOTION_SMOOTH_DAMPING = Motion.SMOOTH_DAMPING;
  private static final float MOTION_SNAPPY_RESPONSE = Motion.SNAPPY_RESPONSE;
  private static final float MOTION_SNAPPY_DAMPING = Motion.SNAPPY_DAMPING;
  private static final float MOTION_BOUNCY_RESPONSE = Motion.BOUNCY_RESPONSE;
  private static final float MOTION_BOUNCY_DAMPING = Motion.BOUNCY_DAMPING;
  // Velocity-projection horizon for the complete/snap decision (seconds).
  private static final float SWIPE_PROJECTION_SECONDS = 0.25f;
  private static final android.view.animation.Interpolator ZOOM_SPRING = Motion.snappy();
  private static final android.view.animation.Interpolator MESSAGE_SPRING = Motion.bouncy();
  private static final android.view.animation.Interpolator NAV_SPRING = Motion.press();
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
  // 1.6.2 long-press preview exclusion diagnostics.
  private static volatile String previewLast = "none";
  private static volatile int previewEnterCount;
  private static volatile int previewExitCount;
  private static volatile int previewResetCount;
  private static volatile boolean previewExitPending;
  private static volatile String lastTransition = "none";
  private static volatile String lastTransitionFrames = "n/a";
  // 1.5.6 chat-enter first-frame wait diagnostics.
  private static volatile String lastEnterWait = "n/a";
  private static int enterWaitGeneration;
  // 1.5.7: wait time of the chat enter currently about to slide, keyed
  // by activity so the frame meter can file it into the history ring.
  private static final Map<Activity, Long> enterWaitMsByActivity = new WeakHashMap<>();
  // 1.5.7: ring of the last few completed transitions (enter/exit,
  // activity simple name, enter wait, slide worst gap, frames). A
  // single last-transition line kept being overwritten by the next
  // screen (e.g. opening Settings to read diagnostics erased the chat
  // evidence); the ring keeps chat enters visible after that.
  private static final int TRANSITION_HISTORY_MAX = 6;
  private static final java.util.ArrayDeque<String> transitionHistory =
      new java.util.ArrayDeque<>();
  private static int transitionHistorySeq;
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
  // 1.5.8: timestamps of the in-flight system-window chat enter/exit, so the
  // override hooks can tell LINE's own override calls during that window
  // (replace with our slide pair) from unrelated screens (suppress to 0,0
  // for decor styles as before).
  private static volatile long systemChatEnterAt;
  private static volatile long systemChatExitAt;
  // 1.5.2 click-zoom: last tap origin (window fractions) + per-activity
  // origin so pop shrinks back to the exact row that was tapped.
  private static float tapDownX, tapDownY;
  private static long tapDownTime;
  private static float tapOriginX = 0.5f, tapOriginY = 0.5f;
  private static long tapOriginAt;
  private static final Map<Activity, float[]> clickZoomOrigins = new WeakHashMap<>();
  // 1.5.3: effective style per entering activity. Chat rooms opened from
  // the chat list always use click-zoom (user request), whatever the
  // global style is; the map lets pop shrink back to the tapped row.
  private static final Map<Activity, String> activityTransitionStyle =
      new WeakHashMap<>();
  private static WeakReference<View> mainDecor = new WeakReference<>(null);
  private static long lastObserveEventKey = -1;
  // Set when a swipe-back completes; MainActivity resume inside this
  // window must reset transforms instantly, never animate-restore them
  // (that restore animation was the visible list flash on return).
  private static volatile long swipeReturnPendingAt;
  // Frame-guard degrade for click-zoom/list effects (1 = full effect).
  private static volatile float effectDegrade = 1f;
  private static final Map<View, Integer> savedLayerType = new WeakHashMap<>();

  private Animations() {}

  static boolean isSwipeDragging() {
    return swipeDragging;
  }

  static void updateSettings(EffectSettings newSettings) {
    if (newSettings != null) {
      boolean wasSwipeBack = settings.swipeBack;
      settings = newSettings;
      Motion.configure(newSettings);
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
        .append(" spring=").append(s.springStiffness).append("/")
        .append(s.springDampingPercent)
        .append(" transMs=").append(s.transitionDurationMs)
        .append(" parallax=").append(s.parallaxPercent)
        .append(" listScroll=").append(s.listScrollEffect)
        .append("/").append(s.listScrollStrength)
        .append(" smooth=").append(s.scrollSmoothPercent)
        .append(" friction=").append(s.scrollFrictionPercent)
        .append(" overscroll=").append(s.scrollOverscrollPercent)
        .append(" frameGuard=").append(s.scrollFrameGuard)
        .append(" degrade=").append(Math.round(effectDegrade * 100))
        .append(" clickZoom=").append(s.clickZoomStartPercent)
        .append("/").append(s.clickZoomDimPercent)
        .append("\n  anim-transition-mode: ").append(transitionMode)
        .append(systemAnimNames.isEmpty() ? "" : " (" + systemAnimNames + ")")
        .append("\n  anim-swipe-back-last: ").append(lastSwipeBack)
        .append("\n  anim-swipe-back-counts: chat=").append(swipeCompletedChatCount)
        .append(" subpage=").append(swipeCompletedSubpageCount)
        .append(" stack=").append(swipeStackDepth())
        .append("\n  anim-swipe-snapshot: ").append(listSnapshot != null ? "available" : "none")
        .append(" from=").append(snapshotFrom)
        .append(" chat-decor=").append(swipeDecorClass)
        .append("\n  anim-transition-excluded: ").append(transitionExcludedCount)
        .append(" last-transition: ").append(lastTransition)
        .append("\n  anim-transition-frames: ").append(lastTransitionFrames)
        .append("\n  anim-enter-wait: ").append(lastEnterWait)
        .append("\n  anim-transition-history: ").append(transitionHistoryText())
        .append("\n  anim-swipe-frames: ").append(lastSwipeFrames)
        .append("\n  anim-swipe-release: ").append(lastSwipeReleaseSequence)
        .append("\n  anim-swipe-mode: ").append(swipeMode)
        .append("\n  anim-return-cover: ").append(lastReturnCover)
        .append("\n  anim-overlay-hidden: count=").append(SakuraView.lastOverlayHiddenCount())
        .append(" calls=").append(SakuraView.overlayHideCalls())
        .append("\n  anim-transition-loadshed: overlayStops=")
        .append(SakuraView.transitionStopCalls())
        .append(" resumes=").append(SakuraView.transitionResumeCalls())
        .append(" drawsSuppressed=").append(SakuraView.transitionDrawsSuppressed())
        .append(" instances=").append(SakuraView.overlayInstanceCount())
        .append(" peak=").append(SakuraView.transitionPeakInstances())
        .append(" attached=").append(SakuraView.overlayAttachedCount())
        .append(" registered=").append(SakuraView.overlayRegisteredTotal())
        .append(" viewsStopped=").append(SakuraView.transitionViewsStopped())
        .append("\n  anim-snapshot-size: bmp=")
        .append(listSnapshot != null ? listSnapshot.getWidth() + "x" + listSnapshot.getHeight() : "none")
        .append(" src=").append(snapshotSourceWidth).append("x").append(snapshotSourceHeight)
        .append(" decor=").append(swipeDecorWidth).append("x").append(swipeDecorHeight)
        .append(" cfg=").append(snapshotConfigName).append(" scale=1.0")
        .append("\n  anim-stale-layers: removed=").append(staleLayersRemoved)
        .append(" lastSweep=").append(lastStaleLayerSweep)
        .append(" staleOverlays=").append(SakuraView.staleOverlaysRemoved())
        .append(" loadshedForceResumes=").append(loadshedForceResumes)
        .append("\n  anim-main-stall: ").append(MainStallWatchdog.statusText())
        .append("\n  anim-preview: last=").append(previewLast)
        .append(" enters=").append(previewEnterCount)
        .append(" exits=").append(previewExitCount)
        .append(" resets=").append(previewResetCount)
        .append(" exitPending=").append(previewExitPending)
        .append("\n  anim-snapshot-capture: last=").append(snapshotLastCapture)
        .append(" durationMs=").append(snapshotLastDurationMs)
        .append(" captures=").append(snapshotCaptureCount)
        .append(" deferred=").append(snapshotDeferredCount)
        .append(" hardwareUnsupported=").append(snapshotHardwareUnsupported)
        .append(" ageMs=").append(snapshotCapturedAt == 0 ? -1
            : System.currentTimeMillis() - snapshotCapturedAt);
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
    // 1.6.1: main-thread stall evidence (anim-main-stall), always on.
    MainStallWatchdog.start();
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
  /** 1.5.1: user transition duration replaces the 300ms push base. */
  private static long pushBaseMs() {
    return settings.transitionDurationMs;
  }

  private static long transitionDuration(long baseMs) {
    int percent = settings.animSpeedPercent;
    if (percent <= 0) return 0;
    long scaled = Math.round(baseMs * 100.0 / percent);
    return Math.max(80, Math.min(800, scaled));
  }

  /** Any user-picked transition replacing LINE's (1.5.0 list). */
  private static boolean customTransition() {
    String style = settings.transitionStyle;
    return !EffectSettings.TRANSITION_DEFAULT.equals(style)
        && !EffectSettings.TRANSITION_NONE.equals(style);
  }

  private static String style() {
    return settings.transitionStyle;
  }

  private static String styleFor(Activity activity) {
    if (activity != null) {
      synchronized (activityTransitionStyle) {
        String effective = activityTransitionStyle.get(activity);
        if (effective != null) return effective;
      }
    }
    return settings.transitionStyle;
  }

  /** Chat list -> chat room always click-zooms from the tapped row. */
  private static boolean chatListClickZoom(Activity activity, Activity previous) {
    // Fixed click-zoom stays removed (1.5.0 base).
    return false;
  }

  /**
   * 1.5.2: style actually used for chat-room enter/pop. Only pure-translation
   * styles run on the chat decor: scale/alpha/rotation on the Compose chat
   * content was the black-flash / small-card / avatar-vanish root cause.
   * Default and every scale/rotation style degrade to iOS push in chat
   * (full style still applies to other screens); none stays none.
   */
  private static String chatEffectiveStyle() {
    if (noTransitionActive()) return EffectSettings.TRANSITION_NONE;
    String style = settings.transitionStyle;
    if (EffectSettings.TRANSITION_BOTTOM.equals(style)) {
      return EffectSettings.TRANSITION_BOTTOM;
    }
    return EffectSettings.TRANSITION_IOS_PUSH;
  }

  /**
   * 1.5.8: true when chat enter/exit should run as a system window
   * transition: only when the user actually selected ios_push (other
   * styles keep their decor path unchanged, incl. bottom and the
   * chat-degrades-to-ios-push fallback for scale/rotation styles).
   */
  private static boolean iosPushSystemChat() {
    return EffectSettings.TRANSITION_IOS_PUSH.equals(settings.transitionStyle)
        && settings.animSpeedPercent > 0;
  }

  private static View decorView(Activity activity) {
    try {
      Window window = activity.getWindow();
      return window != null ? window.peekDecorView() : null;
    } catch (Throwable ignored) {
      return null;
    }
  }

  /** Chat enter initial transform on the whole decor, before first frame. */
  private static void applyChatEnterInitial(Activity activity) {
    View decor = decorView(activity);
    if (decor == null) return;
    decor.animate().cancel();
    decor.setScaleX(1f);
    decor.setScaleY(1f);
    decor.setAlpha(1f);
    decor.setRotationY(0f);
    if (EffectSettings.TRANSITION_BOTTOM.equals(styleFor(activity))) {
      decor.setTranslationX(0f);
      decor.setTranslationY(screenHeight(activity));
    } else {
      decor.setTranslationX(screenWidth(activity));
      decor.setTranslationY(0f);
    }
  }

  private static void resetDecorTransform(Activity activity) {
    try {
      View decor = decorView(activity);
      if (decor == null) return;
      decor.animate().cancel();
      decor.setTranslationX(0f);
      decor.setTranslationY(0f);
      decor.setScaleX(1f);
      decor.setScaleY(1f);
      decor.setAlpha(1f);
      decor.setRotationY(0f);
    } catch (Throwable ignored) {
    }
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
        MainStallWatchdog.noteActivity(activity.getClass().getSimpleName());
        try {
          if (isExcludedPreview(activity)) {
            // 1.6.2: long-press preview / chat sub-screens are completely
            // hands-off: no decor transform, no suppress, no loadshed,
            // no layers. LINE presents/dismisses them itself.
            transitionExcludedCount++;
            previewEnterCount++;
            previewLast = "enter-excluded " + activity.getClass().getSimpleName();
            lastTransition = "excluded preview " + activity.getClass().getSimpleName();
            forceResetTouchState(activity, "preview-enter");
          } else if (isTrampoline(activity)) {
            transitionExcludedCount++;
            lastTransition = "excluded trampoline " + activity.getClass().getSimpleName();
          } else if (isChatActivity(activity) && iosPushSystemChat()) {
            // 1.5.8: system window transition (see class doc). Do NOT
            // suppress it and do NOT prepare an off-screen decor transform
            // or stable-frame wait; just track the previous screen, keep
            // the decor at identity, loadshed falling particles, and
            // re-assert the open pair on the destination (the caller-side
            // call in onActivityStarted is the primary one).
            previousActivity = new WeakReference<>(lastResumed.get());
            synchronized (activityTransitionStyle) {
              activityTransitionStyle.put(
                  activity, EffectSettings.TRANSITION_IOS_PUSH);
            }
            resetDecorTransform(activity);
            resetContentTransform(activity);
            SakuraView.registerFound(decorView(activity));
            Activity prevSys = lastResumed.get();
            if (prevSys != null) SakuraView.registerFound(decorView(prevSys));
            resolveSystemAnims(activity);
            applySystemTransition(activity, true);
            systemChatEnterAt = SystemClock.elapsedRealtime();
            lastEnterWait = "waitMs=0 reason=system-window";
            lastTransition = "enter ios_push system-window "
                + activity.getClass().getSimpleName();
            pauseParticlesBriefly(
                "enter", activity.getClass().getSimpleName(), "system-window");
          } else if (shouldAnimateEnter(activity)) {
            // 1.5.0: every picked style runs as a decor transform with the
            // system window transition suppressed via overridePendingTransition
            // (0,0). Module anim resources cannot be loaded by LINE's window
            // transition (they live in the module package), and decor transforms
            // let the speed slider scale duration. Hardware layer + paused
            // falling particles keep the frame budget.
            suppressSystemTransition(activity);
            prepareEnter(activity);
          } else if (noTransitionActive() || customTransition()) {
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
          if (isExcludedPreview(activity)) {
            // 1.6.2: preview dismisses with LINE's own transition, right
            // now -- never delayed by our pop, never suppressed. Clear
            // every touch state so the list underneath takes touches.
            previewExitCount++;
            previewExitPending = true;
            previewLast = "exit-excluded " + activity.getClass().getSimpleName();
            forceResetTouchState(activity, "preview-exit");
            sweepStaleLayers(activity, "preview-exit", false);
            return chain.proceed();
          }
          // 1.5.9: a chat finishing by any path other than swipe-back
          // (back button, system gesture) must not leave tracking/
          // dragging armed for the list underneath.
          if (!swipeFinishing.contains(activity) && !swipeCompleting
              && (swipeTracking || swipeDragging)) {
            // 1.6.0: any finish is a transition; tracking never survives.
            resetSwipeState(activity, "finish");
          }
          if (swipeFinishing.contains(activity)) {
            // Swipe-back already slid the chat fully off-screen: no system pop,
            // no delayed programmatic pop, just finish atomically.
            suppressSystemTransition(activity);
            return chain.proceed();
          }
          // 1.6.1: a finishing screen must not hand stale Sakura layers
          // to whatever is underneath / resumes next.
          if (!swipeCompleting) sweepStaleLayers(activity, "finish", false);
          if (isTrampoline(activity)) return chain.proceed();
          if (isChatActivity(activity) && !noTransitionActive()
              && !iosPushSystemChat()) {
            // System-window exit pauses with a history meter below instead.
            pauseParticlesBriefly();
            Activity prev = previousActivity.get();
            if (prev != null && prev != activity) {
              resetContentTransform(prev);
              resetDecorTransform(prev);
            }
          }
          if (isChatActivity(activity) && iosPushSystemChat()
              && lastResumed.get() == activity
              && !finishAllowed.contains(activity)) {
            // 1.5.8: system window pop. Finish for real (no delayed decor
            // pop), then set the close pair -- the documented point is
            // right after finish(). Swipe-back never reaches here
            // (swipeFinishing handled above).
            systemChatExitAt = SystemClock.elapsedRealtime();
            resolveSystemAnims(activity);
            resetDecorTransform(activity);
            resetContentTransform(activity);
            Activity prevExit = previousActivity.get();
            if (prevExit != null && prevExit != activity) {
              resetContentTransform(prevExit);
              resetDecorTransform(prevExit);
            }
            lastTransition = "exit ios_push system-window "
                + activity.getClass().getSimpleName();
            pauseParticlesBriefly(
                "exit", activity.getClass().getSimpleName(), "system-window");
            Object result = chain.proceed();
            applySystemTransition(activity, false);
            return result;
          }
          if (shouldAnimatePop(activity)) {
            startPop(activity);
            return null; // Real finish runs when the pop animation ends (or times out).
          }
          if (noTransitionActive() || customTransition()) suppressSystemTransition(activity);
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
        if (isExcludedPreview(activity)) return chain.proceed();
        if (swipeFinishing.contains(activity)) return chain.proceed(new Object[] {0, 0});
        if (iosPushSystemChat()) {
          // 1.5.8: LINE's own override during a system-window chat
          // enter/exit must not zero/replace our slide pair; substitute
          // the pair for whichever direction is in flight.
          long now = SystemClock.elapsedRealtime();
          if (isChatActivity(activity) && now - systemChatExitAt < 2000
              && activity.isFinishing()) {
            resolveSystemAnims(activity);
            int[] pair = systemPair(false);
            return chain.proceed(new Object[] {pair[0], pair[1]});
          }
          if (now - systemChatEnterAt < 2000) {
            resolveSystemAnims(activity);
            int[] pair = systemPair(true);
            return chain.proceed(new Object[] {pair[0], pair[1]});
          }
          if (isChatActivity(activity)) {
            // Chat enter via a path that missed onActivityStarted
            // (deeplink/notification): still slide, never hard-cut.
            resolveSystemAnims(activity);
            int[] pair = systemPair(activity.isFinishing() ? false : true);
            return chain.proceed(new Object[] {pair[0], pair[1]});
          }
        }
        if (noTransitionActive() || customTransition()) {
          return chain.proceed(new Object[] {0, 0});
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
          if (isExcludedPreview(activity)) return chain.proceed();
          if (swipeFinishing.contains(activity)) {
            return chain.proceed(new Object[] {chain.getArg(0), 0, 0});
          }
          if (iosPushSystemChat()) {
            long now = SystemClock.elapsedRealtime();
            boolean open = Integer.valueOf(Activity.OVERRIDE_TRANSITION_OPEN)
                .equals(chain.getArg(0));
            if ((open && now - systemChatEnterAt < 2000)
                || (!open && isChatActivity(activity)
                    && now - systemChatExitAt < 2000)
                || isChatActivity(activity)) {
              resolveSystemAnims(activity);
              int[] pair = systemPair(open);
              return chain.proceed(
                  new Object[] {chain.getArg(0), pair[0], pair[1]});
            }
          }
          if (noTransitionActive() || customTransition()) {
            return chain.proceed(new Object[] {chain.getArg(0), 0, 0});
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
          if (isExcludedPreview(paused)) {
            previewExitPending = true;
            previewLast = "pause-excluded " + paused.getClass().getSimpleName();
            forceResetTouchState(paused, "preview-pause");
          }
          // No snapshot capture on pause (0.6.5): by then the enter transition is
          // already sliding the list, which produced the offset snapshot.
          removeReturnCover(paused, "pause");
          onSwipeActivityPaused(paused);
          // 1.6.1: after swipe reset, sweep any layer it could not reach.
          // Completing/finishing swipe-back keeps its layers until destroy
          // (atomic frame preservation).
          sweepStaleLayers(paused, "pause", keepActiveSwipeLayers(paused));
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
          Activity stopped = (Activity) chain.getThisObject();
          onSwipeActivityPaused(stopped);
          sweepStaleLayers(stopped, "stop", keepActiveSwipeLayers(stopped));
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
          boolean wasFinishing = onSwipeActivityDestroyed(activity);
          // 1.6.1: sweep the dying decor too — except the atomic
          // swipe-finish frame, which must die exactly as presented
          // (1.5.3 flash fix); its window is already gone.
          if (!wasFinishing) sweepStaleLayers(activity, "destroy", false);
          SakuraView.pruneOrphans();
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
      // Framework internal slide pair (slide_in_right/slide_out_left are
      // not public android.R.anim ids, but resolve by name) before any
      // fade fallback, so the system path always slides.
      if (animPushEnter == 0) {
        animPushEnter = findAnim(res, "android", "slide_in_right");
      }
      if (animPushExit == 0) {
        animPushExit = findAnim(res, "android", "slide_out_left");
      }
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
      if (Build.VERSION.SDK_INT >= 34) {
        try {
          activity.overrideActivityTransition(
              entering ? Activity.OVERRIDE_TRANSITION_OPEN
                  : Activity.OVERRIDE_TRANSITION_CLOSE,
              pair[0], pair[1]);
        } catch (Throwable ignored) {
        }
      }
    } catch (Throwable ignored) {
    } finally {
      internalOverride.remove();
    }
  }

  /** Falling particles pause while the system transition composites. */
  private static void pauseParticlesBriefly() {
    pauseParticlesBriefly(null, null, null);
  }

  /**
   * As above; when {@code kind} is non-null the frame meter also files a
   * transition-history entry (1.5.8 system-window chat enter/exit,
   * wait=0 -- there is no off-screen hold on that path).
   */
  private static void pauseParticlesBriefly(
      String kind, String activitySimple, String mode) {
    setTransitionRunning(true);
    final int generation = ++transitionGeneration;
    startFrameMeter(350, kind, activitySimple, 0, mode);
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
          // 1.5.5: never capture on the tap/enter frame. The old pre-transition
          // capture allocated a full-res bitmap and issued a PixelCopy (twice:
          // HARDWARE refused, then ARGB) exactly while the chat decor slide
          // needed the GPU, matching the ~50ms worst gap on enter. The swipe
          // fallback snapshot now comes only from the settled/idle capture
          // while the list is at rest (onActivityResumed, 700ms+); if none is
          // fresh, swipe-back uses the dark backdrop instead of janking enter.
          if (arg instanceof Intent && isMainActivity(caller)
              && isChatDestination((Intent) arg)) {
            snapshotDeferredCount++;
            snapshotLastCapture = "deferred-enter (settled snapshot "
                + (listSnapshot != null ? "reused" : "absent, backdrop fallback") + ")";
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
    // 1.6.2: ONLY the real chat (or its launch trampoline). The old
    // contains(".chathistory.") also matched ChatHistoryPreviewActivity,
    // so long-press preview got the chat system-window/suppress path.
    return dest.endsWith(".ChatHistoryActivity")
        || dest.endsWith(".ChatHistoryActivityLaunchActivity");
  }

  private static void onActivityStarted(Activity caller, Intent intent) {
    // 1.6.0: any activity transition kills tracking immediately (chat ->
    // menu/preview included). A maybe-gesture never survives navigation.
    if (swipeTracking && !swipeDragging && !swipeCompleting) {
      resetSwipeState(caller, "activity-transition");
    }
    // 1.6.1: transitions also sweep the caller's stale Sakura layers.
    sweepStaleLayers(caller, "transition", keepActiveSwipeLayers(caller));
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
    if (isExcludedPreviewName(dest)) {
      // 1.6.2: preview/menu sub-screens keep LINE's own transition;
      // do not suppress, loadshed, or transform anything for them.
      transitionExcludedCount++;
      previewLast = "start-excluded " + simple;
      lastTransition = "excluded preview " + simple;
      forceResetTouchState(caller, "preview-start");
      return;
    }
    if (isChatDestination(intent) && iosPushSystemChat()) {
      // 1.5.8: system window slide. Set the open pair on the caller right
      // after startActivity (documented point; caller may be the chat
      // trampoline). No decor transform, no off-screen/stable wait.
      // Snapshot capture stays deferred (hookStartActivity), falling
      // particles loadshed via onPostCreate's pause.
      systemChatEnterAt = SystemClock.elapsedRealtime();
      resolveSystemAnims(caller);
      applySystemTransition(caller, true);
      resetContentTransform(caller);
      resetDecorTransform(caller);
      lastTransition = "enter chat ios_push system-window " + simple;
      return;
    }
    if (isChatDestination(intent)) {
      // 1.5.2: chat enter runs our decor translation (see prepareEnter);
      // suppress LINE's window transition so the two never stack. The old
      // 1.5.1 "system transition" path was in fact suppressed to (0,0) by
      // the override hooks whenever a custom style was picked, which read
      // as a hard cut with no animation at all.
      suppressSystemTransition(caller);
      if (!noTransitionActive()) pauseParticlesBriefly();
      // The list underneath must be at identity when revealed later.
      resetContentTransform(caller);
      resetDecorTransform(caller);
      lastTransition = "enter chat " + chatEffectiveStyle() + " " + simple;
      return;
    }
    if (noTransitionActive() || customTransition()) {
      suppressSystemTransition(caller);
      lastTransition = "enter decor " + settings.transitionStyle + " " + simple;
    }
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
    if (isExcludedPreview(activity)) return false;
    if (settings.animSpeedPercent <= 0) return false;
    if (isSplashOrLauncher(activity) || isTrampoline(activity)) return false;
    Activity previous = lastResumed.get();
    if (isChatActivity(activity)) {
      // Chat always animates (default degrades to iOS push) unless none.
      if (EffectSettings.TRANSITION_NONE.equals(chatEffectiveStyle())) return false;
    } else if (!customTransition() && !chatListClickZoom(activity, previous)) {
      return false;
    }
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
    // 1.5.4: re-register overlays still in decors (onPause detach removed
    // them from the registry) before pausing, incl. previous screen.
    SakuraView.registerFound(decorView(activity));
    Activity prev0 = lastResumed.get();
    if (prev0 != null) SakuraView.registerFound(decorView(prev0));
    setTransitionRunning(true);
    final int prepareGeneration = transitionGeneration;
    mainHandler.postDelayed(() -> {
      if (transitionGeneration == prepareGeneration && !pendingEnter.contains(activity)) {
        setTransitionRunning(false);
      }
    }, 1500);
    Activity previous = lastResumed.get();
    previousActivity = new WeakReference<>(previous);
    String effective = isChatActivity(activity) ? chatEffectiveStyle()
        : chatListClickZoom(activity, previous)
            ? EffectSettings.TRANSITION_CLICK_ZOOM : settings.transitionStyle;
    synchronized (activityTransitionStyle) {
      activityTransitionStyle.put(activity, effective);
    }
    makeWindowTransparent(activity);
    if (isChatActivity(activity)) {
      // Whole-decor translation set in onPostCreate, before the first
      // drawn frame, even when Compose content does not exist yet:
      // children inherit it, header included, nothing scales or fades.
      applyChatEnterInitial(activity);
      pendingEnter.add(activity);
      return;
    }
    View content = contentView(activity);
    if (content != null) {
      applyEnterInitial(content, activity);
      beginLayer(content);
    } else {
      // 1.5.3: Compose chat rooms often have no content child yet at
      // onPostCreate; the old code skipped the enter entirely, which is
      // why click-zoom never fired from the chat list. Stay pending and
      // apply the initial transform on resume, before the first frame.
      lastTransition = "enter deferred (no content yet) "
          + activity.getClass().getSimpleName();
    }
    pendingEnter.add(activity);
    // Previous-screen parallax starts together with the enter animation on resume;
    // starting it here (onPostCreate) desynced the two and read as jank.
  }


  // ---- 1.5.0 transition list transforms -------------------------------------
  // Styles inspired by AwesomeNavigation, LightNavigation (13 styles),
  // glide_transitions and FragmentAnimations (cube/flip). All run as decor
  // transforms; rotation styles set cameraDistance so the 3D turn has depth.

  private static float parallaxFrac() { return settings.parallaxPercent / 100f; }
  private static float depthFrac() { return settings.transitionDepthPercent / 50f; }

  private static int screenHeight(Activity activity) {
    return activity.getResources().getDisplayMetrics().heightPixels;
  }

  private static void setPivot(View v, float px, float py) {
    int w = v.getWidth() > 0 ? v.getWidth()
        : v.getResources().getDisplayMetrics().widthPixels;
    int h = v.getHeight() > 0 ? v.getHeight()
        : v.getResources().getDisplayMetrics().heightPixels;
    v.setPivotX(w * px);
    v.setPivotY(h * py);
    v.setCameraDistance(Math.max(w, h) * 4f);
  }

  /** Entering screen's starting transform for the picked style. */
  private static void applyEnterInitial(View content, Activity activity) {
    int w = screenWidth(activity);
    int h = screenHeight(activity);
    content.setTranslationX(0f);
    content.setTranslationY(0f);
    content.setScaleX(1f);
    content.setScaleY(1f);
    content.setAlpha(1f);
    content.setRotationY(0f);
    switch (styleFor(activity)) {
      case EffectSettings.TRANSITION_IOS_PUSH:
        content.setTranslationX(w);
        break;
      case EffectSettings.TRANSITION_FADE:
        content.setAlpha(0f);
        break;
      case EffectSettings.TRANSITION_SCALE_FADE: {
        // Hero morph: start scale deepens with the morph strength.
        float start = settings.heroMorphEnabled
            ? 1f - 0.30f * (settings.heroMorphPercent / 100f) : 0.92f;
        content.setScaleX(start); content.setScaleY(start); content.setAlpha(0f);
        break;
      }
      case EffectSettings.TRANSITION_ZOOM: {
        float start = settings.heroMorphEnabled
            ? 1f - 0.55f * (settings.heroMorphPercent / 100f) : 0.6f;
        content.setScaleX(start); content.setScaleY(start);
        break;
      }
      case EffectSettings.TRANSITION_CUBE:
        setPivot(content, 0f, 0.5f);
        content.setRotationY(70f * depthFrac());
        content.setTranslationX(w * 0.55f);
        break;
      case EffectSettings.TRANSITION_FLIP:
        setPivot(content, 0.5f, 0.5f);
        content.setRotationY(90f * depthFrac());
        content.setAlpha(0f);
        break;
      case EffectSettings.TRANSITION_DOOR:
        setPivot(content, 0f, 0.5f);
        content.setRotationY(-70f * depthFrac());
        break;
      case EffectSettings.TRANSITION_STACK: {
        float start = 1f - 0.05f * depthFrac();
        content.setTranslationY(h * 0.12f);
        content.setScaleX(start); content.setScaleY(start); content.setAlpha(0f);
        break;
      }
      case EffectSettings.TRANSITION_BOTTOM:
        content.setTranslationY(h);
        break;
      case EffectSettings.TRANSITION_CLICK_ZOOM: {
        float[] origin = clickZoomOriginFor(activity);
        setPivot(content, origin[0], origin[1]);
        float start = clickZoomStart();
        content.setScaleX(start); content.setScaleY(start);
        content.setAlpha(0f);
        break;
      }
      default:
        break;
    }
  }

  private static float[] clickZoomOriginFor(Activity activity) {
    synchronized (clickZoomOrigins) {
      float[] origin = clickZoomOrigins.get(activity);
      if (origin == null) {
        // Fresh tap (within 2s) wins; otherwise centre.
        origin = SystemClock.elapsedRealtime() - tapOriginAt < 2000
            ? new float[] {tapOriginX, tapOriginY}
            : new float[] {0.5f, 0.5f};
        clickZoomOrigins.put(activity, origin);
      }
      return origin;
    }
  }

  private static float clickZoomStart() {
    float start = settings.clickZoomStartPercent / 100f;
    // Degraded frames: start closer to full size (less area to composite).
    return start + (1f - start) * (1f - effectDegrade) * 0.6f;
  }

  /** Previous screen's target while the new one enters (parallax / recede). */
  private static void animatePreviousForEnter(Activity previous, String enterStyle) {
    // New 1.5.1 flash fix: never transform the screen underneath. Parallax/
    // scale/dim on the chat list forced its Compose rows (avatars) through
    // a hardware layer, so avatars vanished and reappeared, and any leftover
    // transform flashed when swipe-back revealed the list live. The entering
    // screen animates over a still, identity-transformed list instead.
    resetContentTransform(previous);
    View content = contentView(previous);
    if (content != null) endLayer(content);
  }

  /** Previous screen's starting transform when a pop reveals it again. */
  private static void applyPreviousPopInitial(
      View prevContent, Activity previous, String popStyle) {
    // Revealed screen starts at identity (see animatePreviousForEnter):
    // no parallax/dim to restore, so no resume-time flash or jump.
    prevContent.animate().cancel();
    prevContent.setTranslationX(0f);
    prevContent.setTranslationY(0f);
    prevContent.setScaleX(1f);
    prevContent.setScaleY(1f);
    prevContent.setAlpha(1f);
    prevContent.setRotationY(0f);
  }

  /** Departing screen's pop target (reverse of enter). */
  private static void applyPopTarget(ViewPropertyAnimator anim, Activity activity) {
    int w = screenWidth(activity);
    int h = screenHeight(activity);
    View content = contentView(activity);
    switch (styleFor(activity)) {
      case EffectSettings.TRANSITION_IOS_PUSH:
        anim.translationX(w);
        break;
      case EffectSettings.TRANSITION_FADE:
        anim.alpha(0f);
        break;
      case EffectSettings.TRANSITION_SCALE_FADE:
        anim.scaleX(0.92f).scaleY(0.92f).alpha(0f);
        break;
      case EffectSettings.TRANSITION_ZOOM:
        anim.scaleX(0.6f).scaleY(0.6f);
        break;
      case EffectSettings.TRANSITION_CUBE:
        if (content != null) setPivot(content, 1f, 0.5f);
        anim.rotationY(-70f * depthFrac()).translationX(w * 0.55f);
        break;
      case EffectSettings.TRANSITION_FLIP:
        if (content != null) setPivot(content, 0.5f, 0.5f);
        anim.rotationY(-90f * depthFrac()).alpha(0f);
        break;
      case EffectSettings.TRANSITION_DOOR:
        if (content != null) setPivot(content, 1f, 0.5f);
        anim.rotationY(70f * depthFrac());
        break;
      case EffectSettings.TRANSITION_STACK:
        anim.translationY(h * 0.12f).scaleX(0.95f).scaleY(0.95f).alpha(0f);
        break;
      case EffectSettings.TRANSITION_BOTTOM:
        anim.translationY(h);
        break;
      case EffectSettings.TRANSITION_CLICK_ZOOM: {
        if (content != null) {
          float[] origin = clickZoomOriginFor(activity);
          setPivot(content, origin[0], origin[1]);
        }
        float start = clickZoomStart();
        anim.scaleX(start).scaleY(start).alpha(0f);
        break;
      }
      default:
        anim.alpha(0f);
        break;
    }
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
    if (running) {
      // 1.6.1 loadshed cap: no legit transition runs anywhere near 3s
      // (enter wait cap 350ms + slide ~250ms, pop timeout 900ms). If the
      // end/cancel/safety path that should resume loadshed never fires
      // (interrupted animator, generation superseded, pause mid-enter),
      // force-resume so GONE overlays / deferred work cannot linger and
      // read as a stuck screen. Swipe drag/completing owns its own
      // restore and is exempt.
      final int generation = ++transitionLoadshedGeneration;
      mainHandler.postDelayed(() -> {
        if (generation != transitionLoadshedGeneration || !transitionRunning) return;
        if (swipeDragging || swipeCompleting || !swipeFinishing.isEmpty()) return;
        loadshedForceResumes++;
        transitionRunning = false;
        SakuraView.setTransitionPaused(false);
        SakuraView.setOverlayHidden(false);
        Activity resumed = lastResumed.get();
        if (resumed != null && !resumed.isFinishing() && !resumed.isDestroyed()) {
          sweepStaleLayers(resumed, "loadshed-cap", false);
        }
      }, 3000);
    } else {
      transitionLoadshedGeneration++; // disarm the cap
    }
  }

  private static void recordTransitionHistory(
      String kind, String activitySimple, long waitMs, long worstGapMs, int frames) {
    recordTransitionHistory(kind, activitySimple, waitMs, worstGapMs, frames, "decor");
  }

  private static void recordTransitionHistory(
      String kind, String activitySimple, long waitMs, long worstGapMs, int frames,
      String mode) {
    synchronized (transitionHistory) {
      transitionHistorySeq++;
      transitionHistory.addLast("#" + transitionHistorySeq + " " + kind + " "
          + activitySimple + " wait=" + waitMs + "ms worst=" + worstGapMs
          + "ms frames=" + frames + " mode=" + mode);
      while (transitionHistory.size() > TRANSITION_HISTORY_MAX) {
        transitionHistory.removeFirst();
      }
    }
  }

  private static String transitionHistoryText() {
    synchronized (transitionHistory) {
      if (transitionHistory.isEmpty()) return "none";
      return String.join(" | ", transitionHistory);
    }
  }

  /** Counts frames + worst frame gap during a transition for the diagnostics page. */
  private static void startFrameMeter(final long durationMs) {
    startFrameMeter(durationMs, null, null, 0);
  }

  /**
   * As above; when {@code kind} is non-null the completed meter also
   * files one entry into the transition-history ring. The generic
   * particle-pause meter passes null so it cannot pollute the ring.
   */
  private static void startFrameMeter(
      final long durationMs, final String kind, final String activitySimple,
      final long waitMs) {
    startFrameMeter(durationMs, kind, activitySimple, waitMs, "decor");
  }

  private static void startFrameMeter(
      final long durationMs, final String kind, final String activitySimple,
      final long waitMs, final String mode) {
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
          if (kind != null) {
            recordTransitionHistory(
                kind, activitySimple, waitMs, worstGapMs[0], frames[0], mode);
          }
          // Frame guard: a janky transition shrinks the next effect;
          // clean ones restore it gradually. Smoothness first.
          if (settings.scrollFrameGuard) {
            if (worstGapMs[0] > 34) {
              effectDegrade = Math.max(0.2f, effectDegrade * 0.6f);
            } else if (worstGapMs[0] < 20) {
              effectDegrade = Math.min(1f, effectDegrade + 0.1f);
            }
          } else {
            effectDegrade = 1f;
          }
        }
      }
    });
  }

  /** Removes any dim overlay left by older versions; we no longer create one. */
  private static void removeDim(Activity activity) {
    sweepStaleLayers(activity, "dim", keepActiveSwipeLayers(activity));
  }

  /** True while this activity's swipe layers are legitimately on screen. */
  private static boolean keepActiveSwipeLayers(Activity activity) {
    return activity != null
        && swipeActivity.get() == activity
        && (swipeDragging || swipeCompleting || swipeFinishing.contains(activity));
  }

  /**
   * 1.6.1 stale-layer sweep: removes every Sakura-added non-interactive
   * layer (swipe snapshot/backdrop = DIM_TAG, edge shadow, return cover)
   * from this activity's decor, including duplicates and orphans whose
   * static field was already nulled — the exact shape that can leave a
   * transparent full-screen view over LINE eating touches. Falling
   * overlays are re-asserted touch-through but kept (SakuraModule owns
   * their lifecycle); interactive layers (category strip, settings
   * fallback row, dialogs) are not touched here. Runs on resume / pause /
   * stop / destroy / finish / transition start / cleanup, so cleanup no
   * longer depends on one animator end-action firing. Returns removals.
   */
  private static int sweepStaleLayers(
      Activity activity, String reason, boolean keepActiveSwipe) {
    int removed = 0;
    try {
      if (activity == null || activity.getWindow() == null) return 0;
      View decor = activity.getWindow().peekDecorView();
      if (!(decor instanceof ViewGroup)) return 0;
      ViewGroup decorGroup = (ViewGroup) decor;
      for (int i = decorGroup.getChildCount() - 1; i >= 0; i--) {
        View child = decorGroup.getChildAt(i);
        if (child instanceof SakuraView) {
          SakuraView.makeTouchThrough(child);
          continue;
        }
        Object tag = child.getTag();
        boolean ours = DIM_TAG.equals(tag) || SHADOW_TAG.equals(tag)
            || RETURN_COVER_TAG.equals(tag);
        if (!ours) continue;
        if (keepActiveSwipe
            && (child == swipeSnapshotView || child == swipeBackdrop
                || child == swipeShadow)) {
          SakuraView.makeTouchThrough(child);
          continue;
        }
        if (!keepActiveSwipe && child == returnCoverView) {
          // Let removeReturnCover do bitmap bookkeeping when it owns it;
          // fall through to direct removal if it declines (owner mismatch).
          removeReturnCover(activity, "sweep-" + reason);
          if (child.getParent() == null) {
            removed++;
            continue;
          }
        }
        endLayer(child);
        decorGroup.removeView(child);
        if (child instanceof ImageView) ((ImageView) child).setImageBitmap(null);
        if (child == swipeSnapshotView) swipeSnapshotView = null;
        if (child == swipeBackdrop) swipeBackdrop = null;
        if (child == swipeShadow) swipeShadow = null;
        if (child == returnCoverView) {
          returnCoverView = null;
          if (returnCoverShownBitmap != null
              && returnCoverShownBitmap == returnCoverBitmap) {
            returnCoverBitmap = null;
            pendingReturnCoverAt = 0;
          }
          returnCoverShownBitmap = null;
        }
        removed++;
      }
    } catch (Throwable ignored) {
    }
    if (removed > 0) {
      staleLayersRemoved += removed;
      lastStaleLayerSweep = reason + " x" + removed + " @"
          + activity.getClass().getSimpleName();
    }
    return removed;
  }

  private static void runEnterAnimation(Activity activity) {
    if (isChatActivity(activity)) {
      waitForChatFirstFrame(activity);
      return;
    }
    // Wait one vsync so the entering screen's first composition/layout does
    // not compete with the first transition frames. The content is already
    // transformed off-screen, so the previous screen simply holds a frame.
    Choreographer.getInstance().postFrameCallback(frameTime -> startEnterNow(activity));
  }

  /**
   * 1.5.7: chat enter timing. 1.5.6 waited only for the first drawn
   * frame; device evidence then showed firstFrameMs=27 and waitMs=
   * 34-41 with timeout=false, yet the slide still hit 49/83ms worst
   * gaps, and the user reports the first tap on each chat lags while
   * the 2nd/3rd are smooth. So the first frame existing is not the
   * content being loaded: the cold-load burst (messages/images) runs
   * AFTER it, during the slide. The decor now stays off-screen (list
   * visible underneath, no black frame) until content exists, is laid
   * out, first pre-draw fired, AND frame cadence is stable -- several
   * consecutive frame gaps at/under CHAT_ENTER_STABLE_GAP_MS counted
   * only after that first frame, plus a short minimum hold so the
   * burst has a chance to manifest and reset the streak. A burst gap
   * resets the streak, so a cold chat slides only once the burst has
   * passed; a warm chat has no burst and passes at the minimum hold.
   * Cap ~350ms so a slow chat never reads as a hang; loadshed
   * (starfield/overlay paused), opaque root and deferred snapshot
   * capture all hold during the wait, exactly as in 1.5.6.
   */
  private static void waitForChatFirstFrame(Activity activity) {
    final int generation = ++enterWaitGeneration;
    final long waitStart = SystemClock.elapsedRealtime();
    final long[] firstFrameAt = {0};
    final boolean[] preDrawSeen = {false};
    final boolean[] listenerArmed = {false};
    // 1.5.7 cadence-stability state (see method doc).
    final long[] lastFrameNanos = {0};
    final int[] stableStreak = {0};
    final long[] worstWaitGapMs = {0};
    final int[] waitFrames = {0};
    View decor = decorView(activity);
    SakuraView.registerFound(decor);
    Activity prev = previousActivity.get();
    if (prev != null) SakuraView.registerFound(decorView(prev));
    ensureOpaqueContentRoot(activity);
    setTransitionRunning(true);
    if (decor != null) beginLayer(decor);
    Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback() {
      @Override
      public void doFrame(long frameTimeNanos) {
        if (generation != enterWaitGeneration) return;
        waitFrames[0]++;
        if (lastFrameNanos[0] != 0) {
          long gapMs = (frameTimeNanos - lastFrameNanos[0]) / 1_000_000L;
          if (gapMs > worstWaitGapMs[0]) worstWaitGapMs[0] = gapMs;
          // Only gaps after the first drawn frame count toward
          // stability: smooth frames before it say nothing about the
          // cold-load burst that follows it, and the gap spanning the
          // first draw itself must not count as stable either.
          if (preDrawSeen[0] && gapMs <= CHAT_ENTER_STABLE_GAP_MS) {
            stableStreak[0]++;
          } else {
            stableStreak[0] = 0;
          }
        }
        lastFrameNanos[0] = frameTimeNanos;
        if (activity.isFinishing() || activity.isDestroyed()) {
          lastEnterWait = "aborted (finishing)";
          setTransitionRunning(false);
          return;
        }
        View d = decorView(activity);
        if (d != null && !listenerArmed[0]) {
          ViewTreeObserver observer = d.getViewTreeObserver();
          if (observer.isAlive()) {
            listenerArmed[0] = true;
            observer.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
              @Override
              public boolean onPreDraw() {
                if (!preDrawSeen[0]) {
                  preDrawSeen[0] = true;
                  firstFrameAt[0] = SystemClock.elapsedRealtime();
                }
                ViewTreeObserver o = d.getViewTreeObserver();
                if (o.isAlive()) o.removeOnPreDrawListener(this);
                return true;
              }
            });
            d.invalidate();
          }
        }
        View content = contentView(activity);
        boolean contentReady = content != null
            && content.getWidth() > 0 && content.getHeight() > 0;
        long waitedMs = SystemClock.elapsedRealtime() - waitStart;
        boolean ready = preDrawSeen[0] && contentReady
            && waitedMs >= CHAT_ENTER_MIN_HOLD_MS
            && stableStreak[0] >= CHAT_ENTER_STABLE_FRAMES;
        if (ready || waitedMs >= CHAT_ENTER_WAIT_TIMEOUT_MS) {
          lastEnterWait = "waitMs=" + waitedMs
              + " firstFrameMs=" + (firstFrameAt[0] == 0 ? -1
                  : firstFrameAt[0] - waitStart)
              + " timeout=" + !ready
              + " reason=" + (ready ? "stable" : "cap")
              + " stable=" + stableStreak[0] + "/" + CHAT_ENTER_STABLE_FRAMES
              + " worstWaitGap=" + worstWaitGapMs[0] + "ms"
              + " waitFrames=" + waitFrames[0]
              + " contentReady=" + contentReady
              + " preDraw=" + preDrawSeen[0];
          synchronized (enterWaitMsByActivity) {
            enterWaitMsByActivity.put(activity, waitedMs);
          }
          // Slide on the next vsync so the first drawn frame is presented
          // before translation starts (frame meter starts in
          // startChatEnterNow, so worst gap measures the slide only).
          Choreographer.getInstance().postFrameCallback(
              t -> {
                if (generation == enterWaitGeneration
                    && !activity.isFinishing() && !activity.isDestroyed()) {
                  startChatEnterNow(activity);
                }
              });
          return;
        }
        Choreographer.getInstance().postFrameCallback(this);
      }
    });
  }

  /** Chat enter duration: Telegram 200-250ms band after global speed. */
  private static long chatEnterDuration() {
    long scaled = transitionDuration(pushBaseMs());
    if (scaled <= 0) return 0;
    return Math.max(180, Math.min(250, scaled));
  }

  private static void startEnterNow(Activity activity) {
    if (isChatActivity(activity)) {
      startChatEnterNow(activity);
      return;
    }
    View content = contentView(activity);
    if (content == null) {
      setTransitionRunning(false);
      resetContentTransform(activity);
      return;
    }
    long duration = transitionDuration(pushBaseMs());
    final int generation = ++transitionGeneration;
    setTransitionRunning(true);
    startFrameMeter(duration, "enter", activity.getClass().getSimpleName(), 0);
    Activity previous = previousActivity.get();
    if (previous != null && previous != activity && !previous.isFinishing()) {
      animatePreviousForEnter(previous, styleFor(activity));
    }
    beginLayer(content);
    content.animate().cancel();
    Runnable end = () -> {
      if (generation != transitionGeneration) return;
      setTransitionRunning(false);
      resetContentTransform(activity);
      endLayer(content);
      if (previous != null) {
        // 1.5.3: never leave the screen underneath parallaxed/dimmed.
        // Swipe-back reveals it live; a leftover transform was restored
        // with an animation on resume and read as a list flash/jump.
        // Pop re-applies its initial transform, so resetting is safe.
        resetContentTransform(previous);
        View prevContent = contentView(previous);
        if (prevContent != null) endLayer(prevContent);
      }
      restoreWindowBg(activity);
    };
    boolean springy = EffectSettings.TRANSITION_SCALE_FADE.equals(styleFor(activity))
        || EffectSettings.TRANSITION_ZOOM.equals(styleFor(activity))
        || EffectSettings.TRANSITION_CLICK_ZOOM.equals(styleFor(activity))
        || EffectSettings.TRANSITION_STACK.equals(styleFor(activity));
    content.animate()
        .translationX(0f).translationY(0f)
        .scaleX(1f).scaleY(1f).alpha(1f).rotationY(0f)
        .setDuration(duration)
        .setInterpolator(springy ? Motion.snappy() : IOS_CURVE)
        .withEndAction(end)
        .start();
    // Safety: never leave a screen transformed or particles paused if interrupted.
    mainHandler.postDelayed(() -> {
      if (generation == transitionGeneration) {
        setTransitionRunning(false);
        if (!activity.isFinishing() && !swipeDragging && !swipeCompleting
            && !swipeFinishing.contains(activity)) {
          resetContentTransform(activity);
          endLayer(content);
          restoreWindowBg(activity);
        }
      }
    }, duration + 400);
  }

  /** Chat enter: decor slides in over the still, identity list. */
  private static void startChatEnterNow(Activity activity) {
    View decor = decorView(activity);
    // 1.5.5: the snapshot layer belongs to swipe-back only. A leftover
    // snapshot view in this decor (interrupted swipe/cleanup race) would
    // sit under the sliding chat and read as list/chat overlap on enter.
    if (!swipeDragging && !swipeCompleting
        && sweepStaleLayers(activity, "enter", false) > 0) {
      snapshotLastCapture = "leftover swipe layer removed on enter";
    }
    SakuraView.registerFound(decor);
    Activity prev1 = previousActivity.get();
    if (prev1 != null) SakuraView.registerFound(decorView(prev1));
    ensureOpaqueContentRoot(activity);
    if (decor == null) {
      resetDecorTransform(activity);
      return;
    }
    // Re-assert the initial transform synchronously if resume raced us;
    // it is already off-screen, so this cannot flash.
    if (decor.getTranslationX() == 0f && decor.getTranslationY() == 0f
        && !activity.isFinishing()) {
      applyChatEnterInitial(activity);
    }
    // 1.5.6: Telegram band 200-250ms after global speed (300ms base at
    // 120% = 250ms), Decelerate(1.5) instead of the iOS bezier.
    long duration = chatEnterDuration();
    final int generation = ++transitionGeneration;
    setTransitionRunning(true);
    long enterWaitMs;
    synchronized (enterWaitMsByActivity) {
      Long waited = enterWaitMsByActivity.remove(activity);
      enterWaitMs = waited != null ? waited : 0;
    }
    startFrameMeter(
        duration, "enter", activity.getClass().getSimpleName(), enterWaitMs);
    Activity previous = previousActivity.get();
    if (previous != null && previous != activity && !previous.isFinishing()) {
      resetContentTransform(previous);
      resetDecorTransform(previous);
      View prevContent = contentView(previous);
      if (prevContent != null) endLayer(prevContent);
    }
    // 1.5.3: decor translation on a hardware layer = GPU render-node
    // transform; without it every frame could redraw the Compose tree.
    beginLayer(decor);
    decor.animate().cancel();
    Runnable end = () -> {
      if (generation != transitionGeneration) return;
      setTransitionRunning(false);
      endLayer(decor);
      resetDecorTransform(activity);
      resetContentTransform(activity);
      if (!"translucent".equals(translucentState.get(activity))) {
        restoreWindowBg(activity);
      }
      if (previous != null && previous != activity) {
        resetContentTransform(previous);
        resetDecorTransform(previous);
      }
    };
    decor.animate()
        .translationX(0f).translationY(0f)
        .setDuration(duration)
        .setInterpolator(CHAT_ENTER_CURVE)
        .withEndAction(end)
        .start();
    mainHandler.postDelayed(() -> {
      if (generation == transitionGeneration) {
        setTransitionRunning(false);
        if (!activity.isFinishing() && !swipeDragging && !swipeCompleting
            && !swipeFinishing.contains(activity)) {
          endLayer(decor);
          resetDecorTransform(activity);
          resetContentTransform(activity);
          if (!"translucent".equals(translucentState.get(activity))) {
            restoreWindowBg(activity);
          }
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
      content.setRotationY(0f);
    } catch (Throwable ignored) {
    }
  }

  /** Undoes parallax/dim on a screen that becomes visible again (pop reveal / abort). */
  private static void restorePrevious(Activity activity, boolean animate) {
    // Always instant: animating the revealed screen back from a leftover
    // transform was itself the visible list flash/jump on return.
    resetContentTransform(activity);
    View content = contentView(activity);
    if (content != null) endLayer(content);
    removeDim(activity);
  }

  private static boolean shouldAnimatePop(Activity activity) {
    if (isExcludedPreview(activity)) return false;
    if (settings.animSpeedPercent <= 0) return false;
    if (isChatActivity(activity)) {
      // Chat pop: decor slides back out (translation only, no shrink).
      // Swipe-back keeps its own gesture and atomic finish.
      if (EffectSettings.TRANSITION_NONE.equals(chatEffectiveStyle())) return false;
      synchronized (activityTransitionStyle) {
        activityTransitionStyle.put(activity, chatEffectiveStyle());
      }
    } else if (!customTransition()
        && !EffectSettings.TRANSITION_CLICK_ZOOM.equals(styleFor(activity))) {
      return false;
    }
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
    lastTransition = "pop " + styleFor(activity) + " "
        + activity.getClass().getSimpleName();
    finishingAnimated.add(activity);
    Activity previous = previousActivity.get();
    long duration = transitionDuration(pushBaseMs());
    makeWindowTransparent(activity);
    suppressSystemTransition(activity);
    if (previous != null) {
      // Previous screen starts where the push left it and settles back.
      try {
        View prevContent = contentView(previous);
        if (prevContent != null) {
          applyPreviousPopInitial(prevContent, previous, styleFor(activity));
          beginLayer(prevContent);
        }
      } catch (Throwable ignored) {
      }
      restorePrevious(previous, true);
    }
    Runnable complete = () -> completePop(activity);
    if (isChatActivity(activity)) {
      View decor = decorView(activity);
      if (decor == null) {
        complete.run();
        return;
      }
      SakuraView.registerFound(decor);
      if (previous != null) SakuraView.registerFound(decorView(previous));
      ensureOpaqueContentRoot(activity);
      setTransitionRunning(true);
      startFrameMeter(duration, "exit", activity.getClass().getSimpleName(), 0);
      beginLayer(decor);
      decor.animate().cancel();
      ViewPropertyAnimator animator = decor.animate()
          .setDuration(duration)
          .setInterpolator(IOS_CURVE)
          .withEndAction(complete);
      if (EffectSettings.TRANSITION_BOTTOM.equals(styleFor(activity))) {
        animator.translationY(screenHeight(activity));
      } else {
        animator.translationX(screenWidth(activity));
      }
      animator.start();
      mainHandler.postDelayed(complete, Math.min(POP_TIMEOUT_MS, duration + 400));
      return;
    }
    View content = contentView(activity);
    if (content == null) {
      complete.run();
      return;
    }
    setTransitionRunning(true);
    startFrameMeter(duration, "exit", activity.getClass().getSimpleName(), 0);
    beginLayer(content);
    content.animate().cancel();
    ViewPropertyAnimator animator = content.animate()
        .setDuration(duration)
        .setInterpolator(IOS_CURVE)
        .withEndAction(complete);
    applyPopTarget(animator, activity);
    animator.start();
    mainHandler.postDelayed(complete, Math.min(POP_TIMEOUT_MS, duration + 400));
  }

  private static void completePop(Activity activity) {
    if (!finishingAnimated.remove(activity)) return; // Already completed.
    setTransitionRunning(false);
    View decor = decorView(activity);
    if (decor != null) endLayer(decor);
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
    MainStallWatchdog.noteActivity(activity.getClass().getSimpleName());
    if (isExcludedPreview(activity)) {
      // 1.6.2: hands-off. Do not become lastResumed (the list/chat
      // underneath stays the tracked screen), add no layers, arm
      // nothing; just make sure no touch state survives into preview.
      previewLast = "resume-excluded " + activity.getClass().getSimpleName();
      forceResetTouchState(activity, "preview-resume");
      sweepStaleLayers(activity, "preview-resume", false);
      return;
    }
    if (isTrampoline(activity)) return; // Forwards and finishes; not a real screen.
    if (isMainActivity(activity) && previewExitPending) {
      // 1.6.2: first list resume after a preview dismiss: reset ALL
      // touch/swipe state and sweep the list decor before it takes
      // touches, whatever state the preview round-trip left behind.
      previewExitPending = false;
      previewLast = "main-resume-after-preview reset";
      forceResetTouchState(activity, "main-after-preview");
      sweepStaleLayers(activity, "main-after-preview", false);
      resetContentTransform(activity);
      resetDecorTransform(activity);
    }
    // 1.6.1: the resumed screen starts clean — no snapshot/backdrop/
    // shadow/cover from an earlier gesture or transition may sit over it.
    // An in-flight swipe owned by this same activity keeps its layers.
    sweepStaleLayers(activity, "resume", keepActiveSwipeLayers(activity));
    // 1.5.9: returning to the chat list (or any non-chat screen) with
    // tracking/dragging still armed means the chat gesture ended
    // without UP/CANCEL reaching us. Clear it before the list takes
    // touches. Completing swipe-back is exempt (atomic, own watchdog).
    // 1.6.0 hard rule: tracking/dragging is valid ONLY while its owner
    // chat is the resumed top activity. ANY other activity resuming
    // (list, menu, preview, another chat) clears it immediately,
    // regardless of touches. Completing swipe-back stays exempt inside
    // resetSwipeState.
    if ((swipeTracking || swipeDragging)
        && swipeActivity.get() != activity) {
      resetSwipeState(activity, isMainActivity(activity)
          ? "main-resume" : "resume-other-activity");
    }
    Activity previousResumed = lastResumed.get();
    boolean swipeReturn = isMainActivity(activity)
        && (hasPendingReturnCover() || swipeCompleting
            || !swipeFinishing.isEmpty()
            || (swipeReturnPendingAt != 0
                && SystemClock.elapsedRealtime() - swipeReturnPendingAt < 2500));
    if (isMainActivity(activity)) {
      View decor = activity.getWindow() != null
          ? activity.getWindow().peekDecorView() : null;
      if (decor != null) mainDecor = new WeakReference<>(decor);
      if (swipeReturn) swipeReturnPendingAt = 0;
    }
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
    noteSwipeStackResume(activity);
    if (isSwipeEligible(activity)) {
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
        scheduleSettledSnapshot(activity, coverShown ? 950 : 700, 0);
      }
    }
    if (pendingEnter.remove(activity)) {
      lastTransition = "enter " + styleFor(activity) + " "
          + activity.getClass().getSimpleName();
      if (isChatActivity(activity)) {
        // Decor initial transform synchronously on resume, before the
        // first drawn frame (already set in onPostCreate; re-assert).
        applyChatEnterInitial(activity);
      } else {
        // Content may only exist now (Compose): apply the initial
        // transform synchronously on resume, before the first drawn frame.
        View enterContent = contentView(activity);
        if (enterContent != null) {
          applyEnterInitial(enterContent, activity);
          beginLayer(enterContent);
        }
      }
      runEnterAnimation(activity);
    }
    if (EffectSettings.MESSAGE_IOS_BOUNCE.equals(settings.messageAnim)
        && isChatActivity(activity)) {
      attachMessageObserver(activity);
    }
    // List-scroll effects removed in new 1.5.1 (1.5.0 base): no observer,
    // no per-scroll transforms, scrolling stays stock-smooth.
    if (settings.bottomNavBounce && !isChatActivity(activity)) {
      View decor = activity.getWindow() != null ? activity.getWindow().peekDecorView() : null;
      long navDelay = 600 + returnWorkDeferDelayMs();
      if (decor != null) decor.postDelayed(() -> attachBottomNavBounce(activity), navDelay);
    }
  }

  private static boolean isChatActivity(Activity activity) {
    // 1.6.0: ONLY the real chat screen. ChatHistoryPreviewActivity and
    // other .chathistory. sub-screens used to count as "chat", so swipe
    // tracking could arm/refresh there and survive chat->preview->back
    // with the list touch-blocked (1.5.9 recurrence).
    return activity.getClass().getName().endsWith(".ChatHistoryActivity");
  }

  /**
   * 1.6.2: long-press message preview and chat sub-screens (preview,
   * chat menu, any other .chathistory. activity that is not the real
   * chat or its launch trampoline) are excluded COMPLETELY: no swipe
   * arming/consuming, no transition decor/suppress, no loadshed, no
   * Sakura layers. User repro: long-press chat -> preview -> dismiss
   * left the list frozen/untouchable with main-stall none (touch
   * blocked, not a freeze); preview had been routed through the chat
   * destination/overlay paths by ".chathistory." contains checks.
   */
  private static boolean isExcludedPreview(Activity activity) {
    return activity != null && isExcludedPreviewName(activity.getClass().getName());
  }

  private static boolean isExcludedPreviewName(String name) {
    if (name == null) return false;
    String simple = name.substring(name.lastIndexOf('.') + 1);
    if (simple.contains("Preview") || simple.contains("ChatMenu")) return true;
    return name.contains(".chathistory.")
        && !name.endsWith(".ChatHistoryActivity")
        && !name.endsWith(".ChatHistoryActivityLaunchActivity");
  }

  // 1.6.3: swipe-back on every subpage, main tabs excluded (user choice).
  // Chat keeps its exact 1.6.2 behaviour; subpages additionally require a
  // live activity underneath in our resume stack, so a deep-linked root
  // page can never be swiped into exiting LINE.
  private static final java.util.List<WeakReference<Activity>> swipeBackStack =
      new ArrayList<>();
  private static volatile int swipeCompletedChatCount;
  private static volatile int swipeCompletedSubpageCount;

  private static void noteSwipeStackResume(Activity activity) {
    try {
      // Prune dead entries, then: already in stack = returning to it
      // (pop everything above); otherwise push as the new top.
      for (int i = swipeBackStack.size() - 1; i >= 0; i--) {
        Activity a = swipeBackStack.get(i).get();
        if (a == null || a.isDestroyed()) swipeBackStack.remove(i);
      }
      for (int i = swipeBackStack.size() - 1; i >= 0; i--) {
        if (swipeBackStack.get(i).get() == activity) {
          while (swipeBackStack.size() > i + 1) {
            swipeBackStack.remove(swipeBackStack.size() - 1);
          }
          return;
        }
      }
      swipeBackStack.add(new WeakReference<>(activity));
      while (swipeBackStack.size() > 16) swipeBackStack.remove(0);
    } catch (Throwable ignored) {
    }
  }

  private static int swipeStackDepth() {
    return swipeBackStack.size();
  }

  /** Activity directly underneath {@code activity} in the resume stack. */
  private static Activity swipePrevious(Activity activity) {
    for (int i = swipeBackStack.size() - 1; i >= 0; i--) {
      if (swipeBackStack.get(i).get() == activity) {
        for (int j = i - 1; j >= 0; j--) {
          Activity below = swipeBackStack.get(j).get();
          if (below != null && !below.isDestroyed() && !below.isFinishing()) {
            return below;
          }
        }
        return null;
      }
    }
    Activity previous = previousActivity.get();
    return previous != null && previous != activity && !previous.isDestroyed()
        && !previous.isFinishing() ? previous : null;
  }

  /**
   * Subpages whose own horizontal gestures / capture flows must win:
   * calls, camera/QR, media viewers & players (horizontal paging),
   * maps (pan), drawing editors, dialogs/popups, auth flows, splash.
   * Preview/chat-menu stay excluded via isExcludedPreview (1.6.2).
   */
  private static boolean isSwipeExcludedSubpage(Activity activity) {
    String name = activity.getClass().getName().toLowerCase();
    String[] blocked = {
        "voip", "callactivity", "videocall", "voicecall", "camera",
        "qrcode", "qr_code", "scanner", "barcode", "dialog", "popup",
        "permission", "login", "registration", "verification", "captcha",
        "photoview", "imageview", "mediaview", "gallery", "album",
        "videoplayer", "movieplayer", "mapactivity", "drawing",
        "imageedit", "photoedit", "webview", "browseractivity"};
    for (String token : blocked) {
      if (name.contains(token)) return true;
    }
    // Dialog-like (wrap-content) windows keep LINE's own presentation.
    try {
      Window window = activity.getWindow();
      if (window == null) return true;
      android.view.WindowManager.LayoutParams attrs = window.getAttributes();
      if (attrs.width != android.view.WindowManager.LayoutParams.MATCH_PARENT
          && attrs.width != 0) {
        return true;
      }
    } catch (Throwable ignored) {
      return true;
    }
    return false;
  }

  private static boolean isSwipeEligible(Activity activity) {
    if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
      return false;
    }
    if (isChatActivity(activity)) return true;
    if (isMainActivity(activity) || isExcludedPreview(activity)
        || isTrampoline(activity) || isSplashOrLauncher(activity)) {
      return false;
    }
    if (isSwipeExcludedSubpage(activity)) return false;
    return swipePrevious(activity) != null;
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
  // Release-animator watchdog generation (see animateSwipeSpring).
  private static int swipeReleaseGeneration;
  private static boolean swipeCleanupInProgress;
  private static WeakReference<Activity> swipeActivity = new WeakReference<>(null);
  private static boolean swipeTracking;
  private static boolean swipeDragging;
  private static boolean swipeCompleting;
  // 1.5.9 touch watchdog: a DOWN that arms tracking (or a drag) whose
  // MOVE/UP never reaches the hooks -- system gesture, activity finished
  // by another path, stale decor dispatch -- used to leave the state
  // stuck forever ("tracking mid-screen" in diagnostics) and could keep
  // swallowing touches on the chat list. Tracking is only a maybe-gesture
  // (long-press holds included), so it expires quickly; a real drag gets
  // longer so a finger held still mid-drag is not cut off early.
  // 1.6.0: ABSOLUTE tracking lifetime. Tracking is a maybe-gesture; if it
  // has not become a drag within this window it is cancelled outright.
  // MOVE never refreshes it (1.5.9 idle watchdog was kept alive forever
  // by the user swiping the stuck list).
  private static final long SWIPE_TRACKING_TIMEOUT_MS = 700L;
  private static long swipeTrackingStartedAtMs;
  private static final long SWIPE_DRAGGING_TIMEOUT_MS = 4000L;
  private static long swipeLastTouchAtMs;
  private static int swipeWatchdogGeneration;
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
  // Primitive array: no Float unboxing on the per-frame drag path (1.5.2).
  private static float[] swipeMovingOrigTx = new float[16];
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
  // 1.5.5 snapshot-capture diagnostics: when/why the last capture ran, how
  // long request->callback took, and how many enter-time captures were
  // deferred off the transition. PixelCopy into HARDWARE is refused on the
  // test device (cfg stayed ARGB_8888), so remember that and copy once.
  private static volatile String snapshotLastCapture = "none";
  private static volatile long snapshotLastDurationMs = -1;
  private static volatile int snapshotDeferredCount;
  private static volatile int snapshotCaptureCount;
  private static volatile boolean snapshotHardwareUnsupported;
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
  // Live spring state for interruptible snap-back (1.3.0): grabbing the chat
  // mid-spring continues from this position/velocity with no jump.
  private static float swipeSpringTx;
  private static float swipeSpringVelocity;
  private static float swipePreservedVelocity;
  private static long swipeInterruptAtElapsed;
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
      if (root == null) return;
      if (root.getBackground() instanceof ColorDrawable
          && ((ColorDrawable) root.getBackground()).getColor() == Color.TRANSPARENT) {
        root.setBackground(null);
      }
      if (root.getBackground() != null) return;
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
  private static boolean touchClassIsExcludedPreview;
  private static boolean touchClassIsSwipeEligible;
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
    touchClassIsExcludedPreview = isExcludedPreview(activity);
    touchClassIsSwipeEligible = isSwipeEligible(activity);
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
          // Page re-detection after a bottom-tab tap on the main activity.
          int action = event.getActionMasked();
          if (action == MotionEvent.ACTION_UP) {
            classifyTouchActivity(activity);
            if (!touchClassIsChat && touchClassIsMainName) {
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
          // 1.6.2: preview touches are never observed/armed; a list
          // long-press must not arm anything either (observe only
          // records tap origin, swipe arming is chat-only below).
          if (!isExcludedPreview(activity)) observeTapAndScroll(activity, event);
        } catch (Throwable ignored) {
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
        if (self == mainDecor.get() && self instanceof View) {
          // Chat-list taps: record the tapped-row origin even if
          // MainActivity overrides dispatchTouchEvent without super.
          Activity main = lastResumed.get();
          if (main != null && isMainActivity(main)) {
            try {
              observeTapAndScroll(main, (MotionEvent) chain.getArg(0));
            } catch (Throwable ignored) {
            }
          }
        }
        if (self == swipeDecor.get() && self instanceof View) {
          Activity activity = swipeActivity.get();
          if (activity == null) activity = lastResumed.get();
          if (activity != null) {
            classifyTouchActivity(activity);
          }
          // 1.5.9: a stale chat decor must never route another screen's
          // touches (e.g. the chat list after returning) into swipe-back
          // as if they happened in the chat. Only the currently resumed,
          // live chat activity may consume through this path.
          boolean liveChat = activity != null && touchClassIsSwipeEligible
              && activity == lastResumed.get()
              && !activity.isFinishing() && !activity.isDestroyed();
          if (activity != null && touchClassIsSwipeEligible && !liveChat
              && (swipeTracking || swipeDragging)) {
            resetSwipeState(activity, "stale-decor-touch");
          }
          if (liveChat) {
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

  /** Arm the watchdog. Tracking: absolute cap from DOWN, never refreshed. */
  private static void armSwipeWatchdog(Activity activity) {
    swipeLastTouchAtMs = SystemClock.elapsedRealtime();
    if (!swipeDragging) swipeTrackingStartedAtMs = swipeLastTouchAtMs;
    final int generation = ++swipeWatchdogGeneration;
    scheduleSwipeWatchdog(activity, generation, swipeDragging
        ? SWIPE_DRAGGING_TIMEOUT_MS : SWIPE_TRACKING_TIMEOUT_MS);
  }

  private static void scheduleSwipeWatchdog(
      Activity activity, int generation, long delayMs) {
    mainHandler.postDelayed(() -> {
      if (generation != swipeWatchdogGeneration) return;
      if (!swipeTracking && !swipeDragging) return;
      if (swipeCompleting || swipeFinishing.contains(activity)) return;
      if (!swipeDragging) {
        // Absolute cap: age measured from the DOWN that armed tracking.
        // Touches/MOVEs since then do not extend it, period.
        long ageMs = SystemClock.elapsedRealtime() - swipeTrackingStartedAtMs;
        if (ageMs < SWIPE_TRACKING_TIMEOUT_MS) {
          scheduleSwipeWatchdog(activity, generation,
              SWIPE_TRACKING_TIMEOUT_MS - ageMs);
          return;
        }
        resetSwipeState(activity, "tracking-absolute-cap");
        return;
      }
      long idleMs = SystemClock.elapsedRealtime() - swipeLastTouchAtMs;
      if (idleMs < SWIPE_DRAGGING_TIMEOUT_MS) {
        scheduleSwipeWatchdog(activity, generation,
            SWIPE_DRAGGING_TIMEOUT_MS - idleMs);
        return;
      }
      resetSwipeState(activity, "watchdog-dragging-timeout");
    }, delayMs);
  }

  private static void disarmSwipeWatchdog() {
    swipeWatchdogGeneration++;
  }

  /**
   * Clear stuck tracking/dragging state and record why, so diagnostics
   * (anim-swipe-back-last) show the reset reason instead of a stale
   * "tracking ..." line. Completing/finishing swipe-back is atomic and
   * owned by its own release/finish watchdogs; never touched here.
   * Returns true if any state was cleared.
   */
  /**
   * 1.6.2: unconditional touch-state reset for the preview round-trip.
   * Unlike resetSwipeState this also clears completing/finishing (a
   * preview dismiss must never inherit a stuck completing consumer),
   * ends loadshed, and sweeps the current screen's stale layers.
   */
  private static void forceResetTouchState(Activity activity, String reason) {
    previewResetCount++;
    boolean had = swipeTracking || swipeDragging || swipeCompleting
        || !swipeFinishing.isEmpty() || swipeContent != null;
    try {
      disarmSwipeWatchdog();
      swipeReleaseGeneration++;
      cancelSwipeReleaseAnimator();
      Activity owner = swipeActivity.get();
      swipeTracking = false;
      swipeDragging = false;
      swipeCompleting = false;
      swipeFinishing.clear();
      finishingAnimated.clear();
      pendingEnter.remove(activity);
      recycleSwipeVelocity();
      if (owner != null && owner != activity && !owner.isDestroyed()) {
        cleanupSwipeViews(owner, true);
      }
      if (activity != null) cleanupSwipeViews(activity, true);
      swipeActivity = new WeakReference<>(null);
      transitionRunning = false;
      transitionLoadshedGeneration++;
      SakuraView.setTransitionPaused(false);
      SakuraView.setOverlayHidden(false);
      lastSwipeBack = "reset (" + reason + ") had=" + had;
    } catch (Throwable t) {
      Log.w(TAG, "forceResetTouchState failed", t);
      swipeTracking = false;
      swipeDragging = false;
      swipeCompleting = false;
    }
  }

  private static boolean resetSwipeState(Activity activity, String reason) {
    if (swipeCompleting) return false;
    Activity owner = swipeActivity.get();
    if (owner != null && swipeFinishing.contains(owner)) return false;
    if (!swipeTracking && !swipeDragging && swipeContent == null) return false;
    disarmSwipeWatchdog();
    long trackAgeMs = swipeTrackingStartedAtMs == 0 ? -1
        : SystemClock.elapsedRealtime() - swipeTrackingStartedAtMs;
    lastSwipeBack = "reset (" + reason + ") owner="
        + (owner != null ? owner.getClass().getSimpleName() : "none")
        + " trackAgeMs=" + trackAgeMs
        + " dragging=" + swipeDragging;
    if (swipeDragging || swipeContent != null) {
      resetSwipe(owner != null ? owner : activity, true);
    } else {
      swipeTracking = false;
      recycleSwipeVelocity();
    }
    swipeTracking = false;
    swipeDragging = false;
    if (owner == null || owner == activity || owner.isDestroyed()
        || owner.isFinishing()) {
      swipeActivity = new WeakReference<>(null);
    }
    return true;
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
    // 1.6.2: preview/sub-screens and the chat list itself are NEVER
    // consumed by Sakura. Any leftover state is cleared and the event
    // passes through untouched (long-press preview repro).
    if (isExcludedPreview(activity) || isMainActivity(activity)) {
      if (swipeTracking || swipeDragging || swipeCompleting) {
        forceResetTouchState(activity, isMainActivity(activity)
            ? "main-touch" : "preview-touch");
      }
      return null;
    }
    // 1.5.9 stale-state nets (watchdog is primary; these cover a busy
    // main thread delaying it): a fresh DOWN long after the last touch
    // of a tracked/dragged gesture means that gesture ended without us
    // seeing UP/CANCEL -- clear it before arming the new one. An UP/
    // CANCEL landing on a different activity than the gesture owner
    // likewise ends the gesture; never leave it armed.
    if ((swipeTracking || swipeDragging) && !swipeCompleting) {
      Activity owner = swipeActivity.get();
      // 1.6.0: a touch on ANY activity other than the owner chat clears
      // the state and passes through; it never refreshes any timer.
      // (Exempt: the DOWN that interrupts a snap-back on the owner.)
      if (owner != null && owner != activity) {
        resetSwipeState(activity, "touch-other-activity");
        return null;
      }
      if (owner != null && owner != lastResumed.get()) {
        resetSwipeState(activity, "owner-not-resumed");
        return null;
      }
      // Absolute tracking cap, checked on every event too (busy main
      // thread may delay the watchdog runnable).
      if (swipeTracking && !swipeDragging
          && SystemClock.elapsedRealtime() - swipeTrackingStartedAtMs
              > SWIPE_TRACKING_TIMEOUT_MS) {
        resetSwipeState(activity, "tracking-absolute-cap");
        if (action != MotionEvent.ACTION_DOWN) return null;
        // A fresh DOWN falls through and may arm a new gesture below.
      }
    }
    // Fast filter before any logic (0.9.5): once a gesture is neither tracked
    // (vertical scroll / bottom-strip start already ruled swipe out) nor
    // dragging, its MOVE flood can never start a swipe -- tracking is only
    // armed on ACTION_DOWN -- so reject without dedupe/classification/metrics.
    if (action == MotionEvent.ACTION_MOVE && !swipeTracking && !swipeDragging) {
      return null;
    }
    if (!settings.swipeBack) {
      if (swipeTracking || swipeDragging) {
        resetSwipeState(activity, "swipe-back-off");
      }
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
      // 1.5.9: completing state may only consume touches on the chat
      // being swiped away. If the user is already touching another
      // screen (chat list), let it through; recover the stuck state
      // once it is clearly overdue.
      classifyTouchActivity(activity);
      if (swipeActivity.get() != activity) {
        if (elapsedMs > 1500) {
          Activity stuckOther = swipeActivity.get() != null
              ? swipeActivity.get() : activity;
          markSwipeRelease("touch-recover-other-screen");
          swipeFinishing.remove(stuckOther);
          swipeCompleting = false;
          lastSwipeBack = "reset (completing-other-screen)";
          cleanupSwipeViews(stuckOther, true);
        }
        return null;
      }
      if (elapsedMs <= 3000) return Boolean.TRUE;
      Activity stuck = swipeActivity.get() != null ? swipeActivity.get() : activity;
      markSwipeRelease("touch-recover");
      swipeFinishing.remove(stuck);
      swipeCompleting = false;
      cleanupSwipeViews(stuck, true);
      if (stuck != activity) return null;
    }
    classifyTouchActivity(activity);
    if (!touchClassIsSwipeEligible || touchClassIsTrampoline
        || activity.isFinishing()) {
      // 1.5.9: any touch outside a live chat ends leftover tracking/
      // dragging instead of letting it linger and interfere with the
      // list; the touch itself always passes through untouched.
      if (swipeTracking || swipeDragging) {
        resetSwipeState(activity, activity.isFinishing()
            ? "finishing-touch" : "non-eligible-touch");
      }
      return null;
    }
    // Cached metrics; refreshed on DOWN so rotation between gestures is seen,
    // while MOVE/UP reuse them instead of re-reading DisplayMetrics per event.
    ensureTouchMetrics(activity, action == MotionEvent.ACTION_DOWN);
    float density = touchDensity;
    switch (action) {
      case MotionEvent.ACTION_DOWN: {
        // 1.3.0 interruptible snap-back: grab during the spring and keep
        // going from its exact position/velocity; layers stay in place.
        if (swipeReleaseAnimator != null && !swipeCompleting
            && swipeActivity.get() == activity && swipeContent != null) {
          float tx = swipeSpringTx;
          swipePreservedVelocity = swipeSpringVelocity;
          swipeInterruptAtElapsed = SystemClock.elapsedRealtime();
          swipeReleaseGeneration++; // disarm end action + watchdog
          ValueAnimator animator = swipeReleaseAnimator;
          swipeReleaseAnimator = null;
          try { animator.cancel(); } catch (Throwable ignored) {}
          swipeDragging = true;
          swipeTracking = true;
          swipeStartX = event.getX() - tx;
          swipeStartY = event.getY();
          swipePointerId = event.getPointerId(0);
          if (swipeVelocity == null) swipeVelocity = VelocityTracker.obtain();
          else swipeVelocity.clear();
          swipeVelocity.addMovement(event);
          armSwipeWatchdog(activity);
          lastSwipeBack = "interrupt tx=" + Math.round(tx)
              + " vx=" + Math.round(swipePreservedVelocity);
          return Boolean.TRUE;
        }
        // Telegram-style: drag may start anywhere on the chat content. The old
        // 28dp edge-only zone overlaps Android gesture-nav back and was ineffective.
        // Protect the bottom input/keyboard/sticker strip for non-edge starts.
        float edgePx = 32f * density;
        float downX = event.getX();
        float downY = event.getY();
        // Coordinate filter: bottom input/keyboard strip starts (non-edge)
        // never arm swipe tracking, so their MOVEs hit the fast filter above.
        // Chat protects its input/keyboard strip; subpages only their
        // bottom button bar, so list drags near the bottom still work.
        float bottomGuardDp = touchClassIsChat ? 150f : 72f;
        boolean bottomStrip = downY > touchHeightPx - bottomGuardDp * density;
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
          armSwipeWatchdog(activity);
          lastSwipeBack = "tracking " + (swipeEdgeStart ? "edge" : "mid-screen")
              + " " + (touchClassIsChat ? "chat" : "subpage")
              + " on " + activity.getClass().getSimpleName()
              + " capMs=" + SWIPE_TRACKING_TIMEOUT_MS;
        } else {
          swipeTracking = false;
          if (!swipeDragging) disarmSwipeWatchdog();
        }
        return null; // Never consume the down: taps/long-press still work.
      }
      case MotionEvent.ACTION_MOVE: {
        if (swipeActivity.get() != activity || (!swipeTracking && !swipeDragging)) {
          return null;
        }
        int index = event.findPointerIndex(swipePointerId);
        if (index < 0) return swipeDragging ? Boolean.TRUE : null;
        // Only a real drag refreshes its idle watchdog; tracking age is
        // absolute and MOVE must never extend it.
        if (swipeDragging) {
          swipeLastTouchAtMs = SystemClock.elapsedRealtime();
        }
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
          float threshold = swipeEdgeStart ? slop
              : Math.max(slop * 2f, (touchClassIsChat ? 28f : 36f) * density);
          float dominance = touchClassIsChat ? 1.6f : 2.0f;
          if (dx > threshold && dx > Math.abs(dy) * dominance) {
            if (!beginSwipeDrag(activity)) {
              swipeTracking = false;
              disarmSwipeWatchdog();
              return null;
            }
            armSwipeWatchdog(activity); // dragging now: idle watchdog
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
            if (Math.abs(dy) > dx && Math.abs(dy) > slop) {
              swipeTracking = false;
              disarmSwipeWatchdog();
            }
            return null;
          }
        }
        scheduleSwipeDragUpdate(activity, dx);
        return Boolean.TRUE;
      }
      case MotionEvent.ACTION_POINTER_DOWN: {
        if (swipeDragging && swipeActivity.get() == activity) {
          disarmSwipeWatchdog();
          snapBackSwipe(activity);
          return Boolean.TRUE;
        }
        swipeTracking = false;
        disarmSwipeWatchdog();
        return null;
      }
      case MotionEvent.ACTION_POINTER_UP: {
        // Tracked finger lifted while other fingers remain: the gesture
        // is over for swipe-back purposes. Dragging snaps back instead
        // of waiting for a final UP that may target another pointer.
        int upIndex = event.getActionIndex();
        if (event.getPointerId(upIndex) == swipePointerId
            && swipeActivity.get() == activity) {
          disarmSwipeWatchdog();
          if (swipeDragging) {
            snapBackSwipe(activity);
            return Boolean.TRUE;
          }
          swipeTracking = false;
          recycleSwipeVelocity();
        }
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
            // Grabbed mid-spring and released quickly: keep spring momentum.
            if (swipePreservedVelocity != 0f
                && SystemClock.elapsedRealtime() - swipeInterruptAtElapsed < 300L
                && Math.abs(velocityX) < Math.abs(swipePreservedVelocity)) {
              velocityX = swipePreservedVelocity;
            }
          }
          swipePreservedVelocity = 0f;
          disarmSwipeWatchdog();
          finishSwipeDrag(activity, velocityX, action == MotionEvent.ACTION_CANCEL);
          return Boolean.TRUE;
        }
        // UP/CANCEL always clears tracking, whoever owned it.
        swipeTracking = false;
        disarmSwipeWatchdog();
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
    // 1.6.1: no layer from a previous gesture may stack under this drag.
    sweepStaleLayers(activity, "drag-start", false);
    // 1.5.3 flash fix: swipe-back owns the screen from here. Kill any
    // enter/pop transition still running (its end/safety actions reset
    // transforms mid-drag = overlap flash), and reset the screen
    // underneath + its list-row scroll transforms to identity BEFORE
    // the first revealed frame, so the live list is never revealed
    // parallaxed/dimmed/scaled and never animate-restores on resume.
    transitionGeneration++;
    pendingEnter.remove(activity);
    composeScrollAmount = 0f;
    composeScrollVelocity = 0f;
    Activity previous = swipePrevious(activity);
    if (previous != null && previous != activity) {
      resetContentTransform(previous);
      View prevContent = contentView(previous);
      if (prevContent != null) endLayer(prevContent);
      if (isMainActivity(previous)) resetListRowTransforms(previous);
    }
    resetDecorTransform(activity);
    if (previous != null && previous != activity) resetDecorTransform(previous);
    View enterContent = contentView(activity);
    if (enterContent != null) {
      enterContent.animate().cancel();
      enterContent.setScaleX(1f);
      enterContent.setScaleY(1f);
      enterContent.setAlpha(1f);
      enterContent.setRotationY(0f);
      enterContent.setTranslationY(0f);
    }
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
      // The snapshot is the chat list: only valid when Main is underneath.
      // Subpage-over-subpage without translucency degrades to the dark
      // backdrop instead of revealing the wrong screen.
      Bitmap snapshot = swipeTranslucentActive ? null
          : (previous != null && isMainActivity(previous) ? listSnapshot : null);
      if (snapshot != null && !snapshot.isRecycled()) {
        ImageView image = new ImageView(activity);
        image.setImageBitmap(snapshot);
        image.setScaleType(ImageView.ScaleType.FIT_XY);
        // Opaque backing so no window background can bleed through at the edges.
        image.setBackgroundColor(Color.rgb(16, 16, 18));
        image.setTag(DIM_TAG);
        // 1.6.1: snapshot is purely visual; touches fall through to LINE
        // (the gesture itself is observed at dispatch, not on this view).
        SakuraView.makeTouchThrough(image);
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
        SakuraView.makeTouchThrough(swipeBackdrop);
        decorGroup.addView(swipeBackdrop, 0, fullDecorParams(decor, decor.getWidth()));
      }
      swipeShadow = new View(activity);
      GradientDrawable shadow = new GradientDrawable(
          GradientDrawable.Orientation.LEFT_RIGHT,
          new int[] {Color.TRANSPARENT,
              Color.argb(Math.round(220f * settings.edgeShadowPercent / 100f), 0, 0, 0)});
      swipeShadow.setBackground(shadow);
      swipeShadow.setTag(SHADOW_TAG);
      SakuraView.makeTouchThrough(swipeShadow);
      int shadowWidth = Math.round(28f * density);
      swipeShadow.setTranslationX(-shadowWidth);
      decorGroup.addView(swipeShadow, 1, fullDecorParams(decor, shadowWidth));
    } catch (Throwable t) {
      Log.w(TAG, "Animations swipe backdrop failed", t);
      // 1.6.1: partial layer stack from a failed setup is removed now;
      // the drag itself continues over the translucent/dark window.
      sweepStaleLayers(activity, "drag-setup-failed", false);
    }
    // Moving group: every decor child except snapshot/shadow/backdrop and the
    // falling overlay (GONE). Header/input/floating siblings move with content.
    swipeMovingViews.clear();
    refreshSwipeMovingViews(activity, content);
    swipeDecorChildCount = decorGroup.getChildCount();
    // Hardware layer on the chat content; snapshot texture was uploaded above.
    beginLayer(content);
    try {
      content.buildLayer();
    } catch (Throwable ignored) {
    }
    startSwipeMeter();
    lastSwipeBack = "dragging " + (isChatActivity(activity) ? "chat" : "subpage")
        + " on " + activity.getClass().getSimpleName()
        + " (" + (swipeTranslucentActive ? "translucent live previous"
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

  /** Resets list-row scroll-effect transforms on a screen (1.5.3). */
  private static void resetListRowTransforms(Activity activity) {
    try {
      View decor = activity.getWindow() != null
          ? activity.getWindow().peekDecorView() : null;
      if (decor == null) return;
      java.util.List<ViewGroup> lists = new ArrayList<>();
      collectLists(decor, 0, new int[] {0}, lists);
      for (ViewGroup list : lists) {
        for (int i = 0; i < list.getChildCount(); i++) {
          View child = list.getChildAt(i);
          child.setScaleX(1f);
          child.setScaleY(1f);
          child.setAlpha(1f);
          child.setRotationX(0f);
          child.setTranslationY(0f);
        }
      }
    } catch (Throwable ignored) {
    }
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
        if (DIM_TAG.equals(child.getTag()) || SHADOW_TAG.equals(child.getTag())
            || RETURN_COVER_TAG.equals(child.getTag())) continue;
        if (!swipeMovingViews.contains(child)) {
          // If it appeared mid-drag it has not been translated yet; its
          // original TX is its current TX minus current drag offset is unknown,
          // so record current TX and let apply add the full drag TX. Views
          // present from the start were recorded before any translation.
          float orig = swipeDragging && swipeContent != null
              ? child.getTranslationX() : child.getTranslationX();
          addSwipeMoving(child, orig);
        }
      }
      if (content != null && !swipeMovingViews.contains(content)) {
        addSwipeMoving(content, content.getTranslationX());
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

  private static void addSwipeMoving(View view, float origTx) {
    int index = swipeMovingViews.size();
    if (index >= swipeMovingOrigTx.length) {
      float[] grown = new float[swipeMovingOrigTx.length * 2];
      System.arraycopy(swipeMovingOrigTx, 0, grown, 0, index);
      swipeMovingOrigTx = grown;
    }
    swipeMovingViews.add(view);
    swipeMovingOrigTx[index] = origTx;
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
    applySwipeTransforms(width, rubberBandDx(dx, width));
  }

  /** iOS rubber-banding beyond both edges: resistance grows with distance. */
  private static float rubberBandDx(float dx, int width) {
    if (width <= 0) return dx;
    if (dx < 0f) return -rubberBand(-dx, width);
    if (dx > width) return width + rubberBand(dx - width, width);
    return dx;
  }

  private static float rubberBand(float distance, int dimension) {
    // Default 55 == 1.5.0's hardcoded iOS constant 0.55.
    float c = settings.rubberBandPercent * 0.01f;
    return dimension * c * distance / (dimension + c * distance);
  }

  /** Only the chat layer group + edge shadow move; snapshot stays static. */
  private static void applySwipeTransforms(int width, float tx) {
    for (int i = 0; i < swipeMovingViews.size(); i++) {
      swipeMovingViews.get(i).setTranslationX(swipeMovingOrigTx[i] + tx);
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
    // 1.3.0 velocity projection (iOS fluid interface): decide by where the
    // gesture would land, not only where the finger lifted. A strong
    // leftward flick snaps back even past the old 35% threshold.
    float projected = tx + velocityX * (settings.swipeProjectionMs / 1000f);
    boolean fling = velocityX > settings.swipeFlingDp * density && tx > width * 0.05f;
    lastSwipeBack = "released dx=" + Math.round(tx) + "/" + width
        + " vx=" + Math.round(velocityX) + " projected=" + Math.round(projected);
    if (!cancelled && (projected > width * 0.5f || fling
        || (tx > width * (settings.swipeThresholdPercent / 100f)
            && velocityX > -400f * density))) {
      completeSwipeBack(activity, velocityX);
    } else {
      snapBackSwipe(activity, velocityX);
    }
  }

  /**
   * One ValueAnimator drives every layer (0.6.5) so content/snapshot/shadow/
   * backdrop can never desync. 1.3.0: the release is an analytic damped
   * spring (iOS motion tokens) seeded with the finger's release velocity, so
   * motion continues seamlessly instead of restarting from a fixed curve.
   * Position/velocity are tracked per frame for interruptible snap-back.
   * Global-speed scaling of setDuration is compensated as before.
   */
  private static void animateSwipeSpring(
      Activity activity, float targetTx, float velocityX,
      float response, float damping, Runnable endAction, boolean completeOnCancel) {
    cancelSwipeReleaseAnimator();
    final int width = screenWidth(activity);
    final float startTx = swipeContent != null ? swipeContent.getTranslationX() : 0f;
    float speedFactor = settings.animSpeedPercent > 0
        ? settings.animSpeedPercent / 100f : 1f;
    final double omega = 2.0 * Math.PI / Math.max(0.05f, response / speedFactor);
    final double zeta = damping;
    final double a = startTx - targetTx;
    final double v0 = velocityX;
    final double omegaD = zeta < 1.0 ? omega * Math.sqrt(1.0 - zeta * zeta) : 0.0;
    final double b = zeta < 1.0 ? (v0 + zeta * omega * a) / omegaD : 0.0;
    // Settle estimate: envelope below ~1px, capped so watchdog stays sane.
    double envelope = Math.max(1.0, Math.abs(a) + Math.abs(v0) / omega);
    double settle = Math.log(envelope) / Math.max(0.5, zeta * omega);
    final long durationMs = Math.max(220L, Math.min(900L, Math.round(settle * 1000.0)));
    swipeSpringTx = startTx;
    swipeSpringVelocity = velocityX;
    ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
    int percent = settings.animSpeedPercent;
    long setDuration = percent > 0
        ? Math.round(durationMs * percent / 100.0) : durationMs;
    animator.setDuration(Math.max(1, setDuration));
    animator.setInterpolator(new android.view.animation.LinearInterpolator());
    // Watchdog (1.0 audit): swipe state must always reset. The end action
    // runs exactly once — onAnimationEnd, cancel, or watchdog.
    final int generation = ++swipeReleaseGeneration;
    final boolean[] ended = {false};
    Runnable runEndOnce = () -> {
      if (ended[0]) return;
      ended[0] = true;
      if (generation != swipeReleaseGeneration) return;
      if (endAction != null) endAction.run();
    };
    final View springDecor = activity.getWindow() != null
        ? activity.getWindow().peekDecorView() : null;
    animator.addUpdateListener(anim -> {
      if (ended[0]) return;
      // Cached decor: no getWindow/peekDecorView per frame (1.5.2).
      if (springDecor instanceof ViewGroup
          && ((ViewGroup) springDecor).getChildCount() != swipeDecorChildCount) {
        refreshSwipeMovingViews(activity, swipeContent);
      }
      double t = (Float) anim.getAnimatedValue() * durationMs / 1000.0;
      double x;
      double v;
      if (zeta < 1.0) {
        double decay = Math.exp(-zeta * omega * t);
        double cos = Math.cos(omegaD * t);
        double sin = Math.sin(omegaD * t);
        x = targetTx + decay * (a * cos + b * sin);
        v = decay * ((b * omegaD - zeta * omega * a) * cos
            - (a * omegaD + zeta * omega * b) * sin);
      } else {
        double decay = Math.exp(-omega * t);
        double c = v0 + omega * a;
        x = targetTx + decay * (a + c * t);
        v = decay * (c - omega * (a + c * t));
      }
      swipeSpringTx = (float) x;
      swipeSpringVelocity = (float) v;
      applySwipeTransforms(width, (float) x);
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
        if (cancelled && completeOnCancel) {
          markSwipeRelease("anim-cancel->end");
          applySwipeTransforms(width, targetTx);
        }
        runEndOnce.run();
      }
    });
    swipeReleaseAnimator = animator;
    animator.start();
    mainHandler.postDelayed(() -> {
      if (ended[0] || generation != swipeReleaseGeneration
          || swipeReleaseAnimator != animator) {
        return;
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
    swipeReturnPendingAt = SystemClock.elapsedRealtime();
    // Defer folder rebuild/chip scans etc. past the return even on the
    // translucent path (no return cover there): module work recomposing
    // the list right at resume was part of the return flash.
    deferReturnWorkUntil = swipeReturnPendingAt + 800;
    // Suppress from release start (0.6.8), not only at anim end, so no system
    // pop can be armed by LINE during the slide-out.
    suppressSystemTransition(activity);
    swipeReleaseStartNanos = System.nanoTime();
    markSwipeRelease("release");
    if (isChatActivity(activity)) swipeCompletedChatCount++;
    else swipeCompletedSubpageCount++;
    lastSwipeBack = "completed (swipe back) "
        + (isChatActivity(activity) ? "chat" : "subpage")
        + " on " + activity.getClass().getSimpleName();
    refreshSwipeMovingViews(activity, swipeContent);
    int width = screenWidth(activity);
    animateSwipeSpring(activity, width, velocityX,
        settings.springResponse(), settings.springDamping(), () -> {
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
    animateSwipeSpring(activity, 0f, velocityX,
        settings.springResponse() * (MOTION_SMOOTH_RESPONSE / MOTION_SNAPPY_RESPONSE),
        Math.min(1.5f, settings.springDamping() + 0.15f), () -> {
      applySwipeTransforms(width, 0f);
      stopSwipeMeter();
      cleanupSwipeViews(activity, true);
    }, false);
  }

  private static void cleanupSwipeViews(Activity activity) {
    cleanupSwipeViews(activity, true);
  }

  private static void cleanupSwipeViews(Activity activity, boolean restoreOverlay) {
    cleanupSwipeViews(activity, restoreOverlay, false);
  }

  /**
   * @param preserveFinishingFrame 1.5.3: completing swipe-back cleanup
   *     from onDestroy must not restore translations, remove layers, or
   *     restore window backgrounds — the dying window can still present
   *     one more frame, and restoring repainted the chat / flashed black
   *     over the list. State is cleared; the surface dies as-is.
   */
  private static void cleanupSwipeViews(
      Activity activity, boolean restoreOverlay, boolean preserveFinishingFrame) {
    // Cancelling the release animator runs its cleanup end-action, which
    // re-enters here; the outer call owns the work.
    if (swipeCleanupInProgress) return;
    swipeCleanupInProgress = true;
    try {
    disarmSwipeWatchdog(); // 1.5.9: no touch gesture survives cleanup
    swipeReleaseGeneration++; // disarm release end action + watchdog
    cancelSwipeReleaseAnimator();
    if (preserveFinishingFrame) {
      swipeBackdrop = null;
      swipeShadow = null;
      swipeSnapshotView = null;
      swipeMovingViews.clear();
      swipeContent = null;
      swipeDragging = false;
      swipeTracking = false;
      swipeCompleting = false;
      swipeFrameScheduled = false;
      swipeTranslucentActive = false;
      recycleSwipeVelocity();
      // Overlay/particles return after the list has presented a few
      // frames, not in the same frame the chat window disappears.
      mainHandler.postDelayed(() -> {
        transitionRunning = false;
        transitionLoadshedGeneration++;
        SakuraView.setTransitionPaused(false);
        if (restoreOverlay) SakuraView.setOverlayHidden(false);
      }, 160);
      return;
    }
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
    // 1.6.1: duplicates/orphans the fields no longer reference go too.
    // (Also covers animator-cancel cleanup: cancel -> onAnimationEnd ->
    // end action -> here; and the watchdog path when no end ever fires.)
    sweepStaleLayers(activity, "cleanup", false);
    if (swipeContent != null) endLayer(swipeContent);
    for (int i = 0; i < swipeMovingViews.size(); i++) {
      try {
        swipeMovingViews.get(i).setTranslationX(swipeMovingOrigTx[i]);
      } catch (Throwable ignored) {
      }
    }
    swipeMovingViews.clear();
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
    // 1.6.1: see preserve branch — never leave transitionRunning stuck.
    transitionRunning = false;
    transitionLoadshedGeneration++;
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
      // 1.5.9: record the reason; a paused chat can no longer receive
      // the gesture's UP, so tracking must not outlive the pause.
      if (swipeTracking || swipeDragging) {
        resetSwipeState(activity, "pause");
      } else {
        resetSwipe(activity, true);
      }
    } else if (swipeTracking || swipeDragging) {
      // 1.6.0: ANY pause (owner or not) ends tracking/dragging; the
      // gesture's screen is no longer the resumed top.
      resetSwipeState(activity, "pause-other-activity");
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
  private static boolean onSwipeActivityDestroyed(Activity activity) {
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
    // 1.5.9: tracking/dragging owned by a destroyed chat (or stale
    // tracking while any chat dies) can never complete; say so in
    // diagnostics instead of leaving "tracking ..." behind.
    if (!wasFinishing && (swipeTracking || swipeDragging)
        && (swipeActivity.get() == activity || isSwipeEligible(activity))) {
      lastSwipeBack = "reset (destroy)";
      disarmSwipeWatchdog();
    }
    if (swipeActivity.get() == activity || wasFinishing) {
      // Bypass resetSwipe's finishing guard by clearing the set first (above).
      swipeCompleting = false;
      // Preserve the finishing frame: no transform/layer/window restore
      // on the dying window (1.5.3 flash fix); overlay returns delayed.
      cleanupSwipeViews(activity, true, wasFinishing);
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
    } else if (swipeTracking && !swipeDragging && isSwipeEligible(activity)) {
      // Stale tracking from an earlier chat; this destroy proves the
      // gesture's screen is gone.
      swipeTracking = false;
      recycleSwipeVelocity();
    }
    return wasFinishing;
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
  /** Settled/idle capture only: retries while a transition/swipe owns frames. */
  private static void scheduleSettledSnapshot(Activity activity, long delayMs, int attempt) {
    mainHandler.postDelayed(() -> {
      try {
        if (lastResumed.get() != activity || activity.isFinishing()
            || activity.isDestroyed()) return;
        if (transitionRunning || !pendingEnter.isEmpty() || swipeDragging
            || swipeCompleting || !swipeFinishing.isEmpty()) {
          snapshotDeferredCount++;
          if (attempt < 6) scheduleSettledSnapshot(activity, 500, attempt + 1);
          return;
        }
        captureListSnapshot(activity, false);
      } catch (Throwable ignored) {
      }
    }, delayMs);
  }

  private static void captureListSnapshot(Activity activity, boolean force) {
    try {
      if (!settings.swipeBack) return;
      // 1.5.5: a capture must never compete with an enter/pop/swipe.
      if (transitionRunning || !pendingEnter.isEmpty() || swipeDragging
          || swipeCompleting || !swipeFinishing.isEmpty()) {
        snapshotDeferredCount++;
        snapshotLastCapture = "deferred (transition running)";
        return;
      }
      // Translucent reveal proven (0.9.5): snapshot would never be displayed,
      // so skip the PixelCopy + full-res bitmap allocation altogether.
      if (translucentSwipeProven) {
        snapshotFrom = "skipped (translucent proven)";
        return;
      }
      if (returnCoverView != null) return; // Never replace/recycle under the cover.
      long now = System.currentTimeMillis();
      // Even forced captures throttle: a full-screen PixelCopy on the tap
      // frame competed with the enter transition (tap jank). A snapshot
      // under 1.5s old is fresh enough for the swipe fallback.
      if (snapshotCapturing || now - snapshotCapturedAt < 1500) return;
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
      snapshotCaptureCount++;
      snapshotLastCapture = "settled-idle";
      final long captureStartMs = SystemClock.elapsedRealtime();
      requestSnapshotCopy(activity, window, srcLeft, srcTop, srcWidth, srcHeight,
          frame, decor, generation, !snapshotHardwareUnsupported, captureStartMs);
    } catch (Throwable t) {
      snapshotCapturing = false;
      Log.w(TAG, "Animations list snapshot failed", t);
    }
  }

  private static void requestSnapshotCopy(Activity activity, Window window,
      int srcLeft, int srcTop, int srcWidth, int srcHeight,
      android.graphics.Rect frame, View decor, int generation, boolean tryHardware,
      long captureStartMs) {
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
            frame, decor, generation, false, captureStartMs);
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
            snapshotLastDurationMs = SystemClock.elapsedRealtime() - captureStartMs;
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
            snapshotHardwareUnsupported = true; // copy once next time
            bitmap.recycle();
            requestSnapshotCopy(activity, window, srcLeft, srcTop, srcWidth,
                srcHeight, frame, decor, generation, false, captureStartMs);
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
        snapshotHardwareUnsupported = true;
        try { bitmap.recycle(); } catch (Throwable ignored) {}
        requestSnapshotCopy(activity, window, srcLeft, srcTop, srcWidth,
            srcHeight, frame, decor, generation, false, captureStartMs);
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
    // New 1.5.1: return cover disabled. Swapping a snapshot bitmap over the
    // live list and removing it frames later made avatars disappear and
    // reappear; the live list underneath is already correct. Module work
    // is still deferred past the return (deferReturnWorkUntil).
    deferReturnWorkUntil = SystemClock.elapsedRealtime() + 800;
    lastReturnCover = "disabled (live list, 1.5.1)";
    if (true) return;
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
    // New 1.5.1: folder scans / category rebuilds / chat-list export never
    // run during a transition, swipe drag, or the return window. That work
    // recomposes the list mid-animation: a direct flash + jank source.
    return returnCoverView != null
        || transitionRunning || swipeDragging || swipeCompleting
        || !swipeFinishing.isEmpty() || !pendingEnter.isEmpty()
        || SystemClock.elapsedRealtime() < deferReturnWorkUntil;
  }

  static long returnWorkDeferDelayMs() {
    long remaining = deferReturnWorkUntil - SystemClock.elapsedRealtime();
    if (transitionRunning || swipeDragging || swipeCompleting
        || !swipeFinishing.isEmpty() || !pendingEnter.isEmpty()) {
      remaining = Math.max(remaining, 400);
    }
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
      SakuraView.makeTouchThrough(cover);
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
      if (cover == null) {
        // 1.6.1: field lost but a tagged cover may still sit in the decor.
        if (activity != null && activity.getWindow() != null) {
          View decor = activity.getWindow().peekDecorView();
          if (decor instanceof ViewGroup) {
            ViewGroup decorGroup = (ViewGroup) decor;
            for (int i = decorGroup.getChildCount() - 1; i >= 0; i--) {
              View child = decorGroup.getChildAt(i);
              if (RETURN_COVER_TAG.equals(child.getTag())) {
                endLayer(child);
                decorGroup.removeView(child);
                if (child instanceof ImageView) {
                  ((ImageView) child).setImageBitmap(null);
                }
                staleLayersRemoved++;
                lastStaleLayerSweep = "cover-" + reason + " @"
                    + activity.getClass().getSimpleName();
              }
            }
          }
        }
        return;
      }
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
          long duration = transitionDuration(Math.max(80, settings.transitionDurationMs / 2));
          beginLayer(content);
          content.animate().cancel();
          content.setTranslationX(direction * settings.folderSlideDp * density);
          content.setAlpha(1f - settings.folderFadePercent / 100f);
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
          float start = 1f - 0.30f * (settings.messageBouncePercent / 100f);
          child.setScaleX(start);
          child.setScaleY(start);
          child.setAlpha(0f);
          child.animate()
              .scaleX(1f).scaleY(1f).alpha(1f)
              .setDuration(duration)
              .setInterpolator(Motion.bouncy())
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
      float start = 1f - 0.36f * (settings.navBouncePercent / 100f);
      view.setScaleX(start);
      view.setScaleY(start);
      view.animate()
          .scaleX(1f).scaleY(1f)
          .setDuration(duration)
          .setInterpolator(Motion.press())
          .start();
    } catch (Throwable ignored) {
    }
  }

  // ---- list scroll effect + tap capture (1.5.2 silky engine) -------------------
  // Smoothness first: the scroll path allocates nothing per frame (state is
  // pooled per list, transforms lerp on Choreographer frames, rows get a
  // hardware layer only while scrolling), scanning is throttled to resume,
  // and the frame guard degrades effect strength when frames run long.
  // Coverage, honestly: native RecyclerView/ListView rows transform per row;
  // Compose lists (LINE chat list / chat room) have no per-row Views, so the
  // whole content gets a subtle velocity-driven transform instead — same
  // settings, gentler amplitude, never fighting swipe-back (vertical only).

  private static final Set<View> listScrollObserved =
      java.util.Collections.newSetFromMap(new WeakHashMap<>());
  private static final Map<View, ScrollState> scrollStates = new WeakHashMap<>();

  private static final class ScrollState {
    float[] smoothed = new float[0];
    boolean frameScheduled;
    long lastFrameNanos;
    float degrade = 1f;
  }

  private static boolean scrollEffectOn() {
    return !EffectSettings.LIST_SCROLL_NONE.equals(settings.listScrollEffect)
        && settings.listScrollStrength > 0;
  }

  private static void attachListScrollEffect(Activity activity) {
    try {
      if (!scrollEffectOn()) return;
      View decor = activity.getWindow() != null ? activity.getWindow().peekDecorView() : null;
      if (decor == null) return;
      decor.post(() -> {
        List<ViewGroup> lists = new ArrayList<>();
        collectLists(decor, 0, new int[] {0}, lists);
        for (ViewGroup list : lists) {
          synchronized (listScrollObserved) {
            if (!listScrollObserved.add(list)) continue;
          }
          list.setOverScrollMode(settings.scrollOverscrollPercent <= 0
              ? View.OVER_SCROLL_NEVER : View.OVER_SCROLL_ALWAYS);
          list.getViewTreeObserver().addOnScrollChangedListener(
              () -> scheduleScrollFrame(list));
          scheduleScrollFrame(list);
        }
      });
    } catch (Throwable ignored) {
    }
  }

  private static void collectLists(View view, int depth, int[] budget, List<ViewGroup> out) {
    if (view == null || depth > 8 || budget[0] > 400 || out.size() >= 4) return;
    budget[0]++;
    String name = view.getClass().getName();
    if (view instanceof ViewGroup
        && (name.endsWith("RecyclerView") || view instanceof android.widget.ListView)) {
      out.add((ViewGroup) view);
      return;
    }
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) {
        collectLists(group.getChildAt(i), depth + 1, budget, out);
      }
    }
  }

  private static ScrollState scrollStateFor(View list) {
    synchronized (scrollStates) {
      ScrollState state = scrollStates.get(list);
      if (state == null) {
        state = new ScrollState();
        scrollStates.put(list, state);
      }
      return state;
    }
  }

  private static void scheduleScrollFrame(ViewGroup list) {
    ScrollState state = scrollStateFor(list);
    if (state.frameScheduled) return;
    state.frameScheduled = true;
    Choreographer.getInstance().postFrameCallback(
        frameNanos -> applyListScrollTransforms(list, state, frameNanos));
  }

  private static void applyListScrollTransforms(
      ViewGroup list, ScrollState state, long frameNanos) {
    state.frameScheduled = false;
    try {
      if (state.lastFrameNanos != 0 && settings.scrollFrameGuard) {
        long gapMs = (frameNanos - state.lastFrameNanos) / 1_000_000L;
        if (gapMs > 34) state.degrade = Math.max(0.15f, state.degrade * 0.6f);
        else if (gapMs < 20) state.degrade = Math.min(1f, state.degrade + 0.03f);
      }
      if (!settings.scrollFrameGuard) state.degrade = 1f;
      state.lastFrameNanos = frameNanos;
      String effect = settings.listScrollEffect;
      float strength = settings.listScrollStrength / 100f * state.degrade
          * effectDegrade;
      int height = list.getHeight();
      int count = list.getChildCount();
      if (height <= 0 || count == 0) return;
      if (state.smoothed.length < count) state.smoothed = new float[count];
      float alpha = Math.max(0.03f, Math.min(1f,
          (1f - settings.scrollSmoothPercent / 100f) * 100f
              / Math.max(30, settings.scrollFrictionPercent) * 1.6f));
      float density = list.getResources().getDisplayMetrics().density;
      boolean unsettled = false;
      for (int i = 0; i < count; i++) {
        View child = list.getChildAt(i);
        float centre = child.getTop() + child.getHeight() / 2f;
        float target = Math.max(-1f, Math.min(1f,
            (centre - height / 2f) / (height / 2f)));
        float cur = state.smoothed[i] + (target - state.smoothed[i]) * alpha;
        state.smoothed[i] = cur;
        if (Math.abs(target - cur) > 0.002f) unsettled = true;
        float distance = Math.abs(cur);
        if (child.getLayerType() != View.LAYER_TYPE_HARDWARE) {
          child.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        }
        child.setScaleX(1f); child.setScaleY(1f);
        child.setAlpha(1f); child.setRotationX(0f); child.setTranslationY(0f);
        if (!scrollEffectOn() || strength <= 0) continue;
        switch (effect) {
          case EffectSettings.LIST_SCROLL_SCALE: {
            float scale = 1f - 0.18f * strength * distance;
            child.setScaleX(scale); child.setScaleY(scale);
            break;
          }
          case EffectSettings.LIST_SCROLL_FADE:
            child.setAlpha(1f - 0.65f * strength * distance);
            break;
          case EffectSettings.LIST_SCROLL_TILT:
            child.setCameraDistance(height * 4f);
            child.setRotationX(14f * strength * cur);
            break;
          case EffectSettings.LIST_SCROLL_PARALLAX:
            child.setTranslationY(-cur * 26f * density * strength);
            break;
          default:
            break;
        }
      }
      if (unsettled && scrollEffectOn()) {
        scheduleScrollFrame(list);
      } else {
        for (int i = 0; i < count; i++) {
          list.getChildAt(i).setLayerType(View.LAYER_TYPE_NONE, null);
        }
        state.lastFrameNanos = 0;
      }
    } catch (Throwable ignored) {
    }
  }

  // Compose whole-content scroll transform: velocity-driven, decays with
  // friction after release. State is plain fields — zero allocation.
  private static float composeScrollVelocity;
  private static float composeScrollAmount;
  private static float composeLastY;
  private static long composeLastTime;
  private static boolean composeFrameScheduled;
  private static WeakReference<Activity> composeScrollActivity = new WeakReference<>(null);

  /**
   * Tap-origin capture for click-zoom + vertical scroll velocity for the
   * Compose transform. Cheap by design: DOWN/UP bookkeeping always, MOVE
   * math only when a scroll effect is on and swipe-back is not dragging —
   * the swipe gesture path itself gains no allocation or scanning.
   */
  private static void observeTapAndScroll(Activity activity, MotionEvent event) {
    int action = event.getActionMasked();
    long observeKey = event.getDownTime() * 1000003L
        + event.getEventTime() * 31L + action;
    if (observeKey == lastObserveEventKey) return; // activity+decor hooks
    lastObserveEventKey = observeKey;
    if (action == MotionEvent.ACTION_DOWN) {
      tapDownX = event.getX();
      tapDownY = event.getY();
      tapDownTime = event.getEventTime();
      // Provisional click-zoom origin from DOWN on the chat list, so the
      // tapped row is recorded even if UP/startActivity races the hooks.
      if (isMainActivity(activity)) {
        View decor = activity.getWindow() != null
            ? activity.getWindow().peekDecorView() : null;
        int w = decor != null && decor.getWidth() > 0 ? decor.getWidth()
            : screenWidth(activity);
        int h = decor != null && decor.getHeight() > 0 ? decor.getHeight()
            : screenHeight(activity);
        if (w > 0 && h > 0) {
          tapOriginX = Math.max(0f, Math.min(1f, event.getX() / w));
          tapOriginY = Math.max(0f, Math.min(1f, event.getY() / h));
          tapOriginAt = SystemClock.elapsedRealtime();
        }
      }
      composeLastY = event.getY();
      composeLastTime = event.getEventTime();
      composeScrollVelocity = 0f;
      return;
    }
    if (action == MotionEvent.ACTION_UP) {
      float dx = event.getX() - tapDownX;
      float dy = event.getY() - tapDownY;
      float slop = 24f * activity.getResources().getDisplayMetrics().density;
      if (dx * dx + dy * dy < slop * slop
          && event.getEventTime() - tapDownTime < 600) {
        View decor = activity.getWindow() != null
            ? activity.getWindow().peekDecorView() : null;
        int w = decor != null && decor.getWidth() > 0 ? decor.getWidth()
            : screenWidth(activity);
        int h = decor != null && decor.getHeight() > 0 ? decor.getHeight()
            : screenHeight(activity);
        if (w > 0 && h > 0) {
          tapOriginX = Math.max(0f, Math.min(1f, event.getX() / w));
          tapOriginY = Math.max(0f, Math.min(1f, event.getY() / h));
          tapOriginAt = SystemClock.elapsedRealtime();
        }
      }
      if (scrollEffectOn()) scheduleComposeFrame(activity);
      return;
    }
    if (action != MotionEvent.ACTION_MOVE || !scrollEffectOn()
        || swipeDragging || swipeTracking) {
      return;
    }
    long now = event.getEventTime();
    long dt = now - composeLastTime;
    if (dt <= 0) return;
    float dy = event.getY() - composeLastY;
    float dx = event.getX() - tapDownX;
    composeLastY = event.getY();
    composeLastTime = now;
    if (Math.abs(dy) < Math.abs(dx) * 0.5f) return; // horizontal: not ours
    float velocity = dy / dt * 16.7f; // px per frame
    composeScrollVelocity = composeScrollVelocity * 0.7f + velocity * 0.3f;
    composeScrollActivity = new WeakReference<>(activity);
    scheduleComposeFrame(activity);
  }

  private static void scheduleComposeFrame(Activity activity) {
    if (composeFrameScheduled) return;
    composeFrameScheduled = true;
    Choreographer.getInstance().postFrameCallback(frameNanos -> {
      composeFrameScheduled = false;
      applyComposeScrollTransform(activity);
    });
  }

  private static void applyComposeScrollTransform(Activity activity) {
    try {
      if (swipeDragging || swipeCompleting || !swipeFinishing.isEmpty()
          || transitionRunning || activity.isFinishing()) {
        composeScrollAmount = 0f;
        composeScrollVelocity = 0f;
        return;
      }
      // Friction stretches the decay: higher inertia, longer settle.
      float decay = Math.max(0.80f, Math.min(0.985f,
          1f - 0.14f * 100f / Math.max(30, settings.scrollFrictionPercent)));
      float smooth = 1f - settings.scrollSmoothPercent / 100f;
      float target = Math.max(-1f, Math.min(1f, composeScrollVelocity / 60f));
      composeScrollAmount += (target - composeScrollAmount)
          * Math.max(0.05f, smooth);
      composeScrollVelocity *= decay;
      View content = contentView(activity);
      if (content == null) return;
      float strength = settings.listScrollStrength / 100f * effectDegrade;
      float amount = composeScrollAmount * strength;
      if (!scrollEffectOn() || Math.abs(amount) < 0.001f) {
        if (content.getScaleX() != 1f || content.getAlpha() != 1f
            || content.getRotationX() != 0f) {
          content.setScaleX(1f); content.setScaleY(1f);
          content.setAlpha(1f); content.setRotationX(0f);
          content.setTranslationY(0f);
        }
        composeScrollAmount = 0f;
        return;
      }
      if (content.getLayerType() != View.LAYER_TYPE_HARDWARE) {
        content.setLayerType(View.LAYER_TYPE_HARDWARE, null);
      }
      content.setScaleX(1f); content.setScaleY(1f);
      content.setAlpha(1f); content.setRotationX(0f); content.setTranslationY(0f);
      switch (settings.listScrollEffect) {
        case EffectSettings.LIST_SCROLL_SCALE: {
          float scale = 1f - 0.012f * Math.abs(amount);
          content.setScaleX(scale); content.setScaleY(scale);
          break;
        }
        case EffectSettings.LIST_SCROLL_FADE:
          content.setAlpha(1f - 0.08f * Math.abs(amount));
          break;
        case EffectSettings.LIST_SCROLL_TILT:
          content.setCameraDistance(content.getHeight() * 4f);
          content.setRotationX(1.6f * amount);
          break;
        case EffectSettings.LIST_SCROLL_PARALLAX:
          content.setTranslationY(amount * 10f
              * activity.getResources().getDisplayMetrics().density);
          break;
        default:
          break;
      }
      if (Math.abs(composeScrollVelocity) > 0.4f
          || Math.abs(composeScrollAmount) > 0.01f) {
        scheduleComposeFrame(activity);
      } else {
        content.setScaleX(1f); content.setScaleY(1f);
        content.setAlpha(1f); content.setRotationX(0f);
        content.setTranslationY(0f);
        content.setLayerType(View.LAYER_TYPE_NONE, null);
        composeScrollAmount = 0f;
        composeScrollVelocity = 0f;
      }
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
