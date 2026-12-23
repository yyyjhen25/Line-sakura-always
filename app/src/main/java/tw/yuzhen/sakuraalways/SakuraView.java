package tw.yuzhen.sakuraalways;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LightingColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.provider.Settings;
import android.view.Choreographer;
import android.view.View;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A touch-through particle overlay. Each effect moves by its own physics, not one shared
 * fall: sakura/snow/maple drift down, rain streaks fast, hearts (5) sink slowly while
 * rocking and pulsing, stars (6) twinkle on a slow descent, bubbles (7) rise with a wobble
 * and vanish at the top, fireflies (8) wander freely in every direction while blinking,
 * ginkgo leaves (9) flip as they flutter down, confetti (10) tumbles down fast,
 * meteors (11) streak diagonally with a glowing tail, and the starfield (12)
 * twinkles on a near-still slow drift (both made for AMOLED black).
 *
 * <p>Rain is drawn as thin, fast, slightly slanted streaks rather than big cartoon drops, so it
 * reads as real rain over a chat background. Size, speed (movement speed) and density come
 * from {@link EffectSettings} and can change live without restarting the animation. Paints,
 * shared paths, pooled particles and the scratch rect are reused; the frame loop
 * allocates nothing and renders at ~30fps (0.9.5).
 */
public final class SakuraView extends View implements Choreographer.FrameCallback {

  private static final int[] SAKURA_COLORS = {
    0xFFFFC7D6, 0xFFFFB7C5, 0xFFFFD1DC, 0xFFF8BBD0, 0xFFFFE3EC
  };
  private static final int[] SNOW_COLORS = {0xFFFFFFFF, 0xFFEAF6FF, 0xFFDCEEFF};
  private static final int[] MAPLE_COLORS = {
    0xFFD64541, 0xFFE67E22, 0xFFC0392B, 0xFFE9A13B, 0xFFB03A2E, 0xFFD35400
  };
  private static final int[] RAIN_COLORS = {0xFFC7DCEA, 0xFFAFC9D8, 0xFFE6F2F8};
  private static final int[] HEART_COLORS = {
    0xFFFF8FAB, 0xFFFFB3C6, 0xFFFF6B8A, 0xFFFFD6E0, 0xFFF2789F
  };
  private static final int[] STAR_COLORS = {
    0xFFFFF3B0, 0xFFFFE08A, 0xFFFFFFFF, 0xFFFFD166, 0xFFFFE9A8
  };
  // Iridescent bubble tints; the rim cycles through these as the bubble rises.
  private static final int[] BUBBLE_COLORS = {
    0xFFBFE9FF, 0xFFFFC7E3, 0xFFC9F7E3, 0xFFE3D7FF, 0xFFFFF0C2
  };
  private static final int[] FIREFLY_COLORS = {0xFFFFE98A, 0xFFFFD94D, 0xFFE8FF9A, 0xFFFFCE54};
  private static final int[] GINKGO_COLORS = {
    0xFFF2D16B, 0xFFE9C44A, 0xFFC9D66B, 0xFFF5DE7A, 0xFFA8C256, 0xFFEBCB5A
  };
  private static final int[] METEOR_COLORS = {
    0xFFFFFFFF, 0xFFDCEEFF, 0xFFFFE9C9, 0xFFC9F7E3, 0xFFFFD1DC
  };
  private static final int[] STARFIELD_COLORS = {
    0xFFFFFFFF, 0xFFDCEEFF, 0xFFFFF3B0, 0xFFC9D6FF, 0xFFFFE3EC
  };
  private static final int[] SUN_COLORS = {
    0xFFFFE3A3, 0xFFFFD166, 0xFFFFF3D6, 0xFFFFC98A
  };
  private static final int[] LEAF_COLORS = {
    0xFF8FA85C, 0xFFC4A454, 0xFFB27442, 0xFF7A9654, 0xFFCD9650
  };
  // 1.6.6: blue-gray tints, never pure white (white on AMOLED read as solid UFOs).
  private static final int[] CLOUD_COLORS = {0xFFA8BCD4, 0xFF9FB4CC, 0xFFB4C6DA};
  private static final int[] FOG_COLORS = {0xFFB2C4D2, 0xFFA6BACB, 0xFFBCCBD8};
  private static final int[] RAINBOW_COLORS = {
    0xFFFF8FA3, 0xFFFFC46B, 0xFFFFF3B0, 0xFF9BE3B0, 0xFF8FC7FF, 0xFFC9A7FF
  };
  private static final int[] CONFETTI_COLORS = {
    0xFFFF6B8A, 0xFF4ECDC4, 0xFFFFD166, 0xFF6C8CFF, 0xFF95D66B, 0xFFC77DFF, 0xFFFF9F45
  };

  // Unit-shape paths are immutable and drawn under a canvas transform, so one
  // shared set serves every overlay instance (0.9.5 Path reuse): previously each
  // SakuraView (one per activity) rebuilt all five paths. drawPath never mutates
  // the path, so sharing across instances/threads of the UI is safe.
  private static final Path PETAL_PATH = buildPetalPath();
  private static final Path MAPLE_PATH = buildMaplePath();
  private static final Path HEART_PATH = buildHeartPath();
  private static final Path SPARKLE_PATH = buildSparklePath();
  private static final Path GINKGO_PATH = buildGinkgoPath();
  // ~30fps cap for falling effects (0.9.5): particles move slowly, so rendering
  // at display rate (60-120Hz) mostly redraws near-identical frames full-screen.
  // 30ms (not 33.3ms) is the threshold so 60/90/120Hz vsyncs all land on a clean
  // ~33ms cadence instead of occasionally slipping to a 44ms frame on 90Hz.
  // dt is measured from the last *rendered* frame, so motion speed is unchanged.
  private static final long MIN_FRAME_INTERVAL_NANOS = 30_000_000L;
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  // 1.3.0 petal gradient (reference: pale top -> deeper pink base), drawn in
  // unit space under the particle transform; one shared shader, no per-frame
  // allocation. Overlay over the particle's base tint keeps color variety.
  private static final LinearGradient PETAL_GRADIENT = new LinearGradient(
      0f, -0.95f, 0f, 0.98f,
      new int[] {0xE6FFFFFF, 0x66FFC7D6, 0x00E75480},
      new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
  private final Paint petalGradientPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF scratchRect = new RectF();
  // 1.6.6 soft sprites: pre-rendered radial-gradient alpha bitmaps (built once),
  // tinted per particle. Hard-edged ovals/lines read as cartoon geometry on
  // AMOLED black; sprites fade to zero alpha at every edge.
  private static Bitmap softDotSprite;
  private static Bitmap cloudSprite;
  private static Bitmap fogSprite;
  private final Paint spritePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
  private final java.util.Map<Integer, LightingColorFilter> tintCache =
      new java.util.HashMap<>();

  private static Bitmap buildSprite(int w, int h, float[][] puffs) {
    int[] pixels = new int[w * h];
    for (int y = 0; y < h; y++) {
      for (int x = 0; x < w; x++) {
        float a = 0f;
        for (float[] puff : puffs) {
          float dx = (x / (float) w - puff[0]) / puff[2];
          float dy = (y / (float) h - puff[1]) / puff[3];
          float d = dx * dx + dy * dy;
          if (d < 1f) a = Math.max(a, puff[4] * (1f - d) * (1f - d));
        }
        pixels[y * w + x] = (Math.min(255, (int) (a * 255f)) << 24) | 0x00FFFFFF;
      }
    }
    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888);
  }

  private static synchronized void ensureSprites() {
    if (softDotSprite != null) return;
    softDotSprite = buildSprite(64, 64, new float[][] {{0.5f, 0.5f, 0.5f, 0.5f, 1f}});
    cloudSprite = buildSprite(256, 128, new float[][] {
        {0.30f, 0.62f, 0.30f, 0.34f, 0.75f}, {0.48f, 0.48f, 0.30f, 0.42f, 1f},
        {0.66f, 0.58f, 0.28f, 0.36f, 0.85f}, {0.80f, 0.66f, 0.20f, 0.26f, 0.6f},
        {0.18f, 0.68f, 0.18f, 0.24f, 0.55f}});
    fogSprite = buildSprite(256, 64, new float[][] {{0.5f, 0.5f, 0.5f, 0.5f, 1f}});
  }

  private void drawSprite(Canvas canvas, Bitmap sprite, float cx, float cy,
      float w, float h, int color, float alpha) {
    LightingColorFilter tint = tintCache.get(color);
    if (tint == null) {
      tint = new LightingColorFilter(color, 0);
      tintCache.put(color, tint);
    }
    spritePaint.setColorFilter(tint);
    spritePaint.setAlpha(clampAlpha(alpha));
    scratchRect.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
    canvas.drawBitmap(sprite, null, scratchRect, spritePaint);
  }
  // Seconds of effect time, advanced by dt * speedScale so pulse/twinkle/blink/flip
  // rhythms follow the speed setting without phase jumps when the slider moves.
  private float effectTimeSeconds;
  private final Random random = new Random(20260401L);
  private final List<Particle> particles = new ArrayList<>();
  // Recycled particles (density shrink / effect switch) reused by newParticle()
  // instead of allocating; resetParticle() overwrites every field (0.9.5).
  private final List<Particle> particlePool = new ArrayList<>();

  private EffectSettings settings = EffectSettings.defaults();
  private boolean running;
  // Paused by Animations during screen transitions (0.6.2): particles are a full-screen
  // redraw every frame and compete with the transition for the frame budget.
  private static volatile boolean transitionPaused;
  // 0.6.6: strong registry (not WeakHashMap). The weak set could expunge / miss the
  // live chat overlay, and INVISIBLE kept its hardware layer composited in AndVM, so
  // rain kept falling over both swipe-back layers. Instances unregister on detach.
  private static final java.util.Set<SakuraView> INSTANCES =
      java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());
  private static volatile boolean overlayHidden;
  private static volatile int lastOverlayHiddenCount;
  private static volatile int overlayHideCalls;
  // 1.5.3 transition render load-shed proof counters.
  private static volatile int transitionStopCalls;
  private static volatile int transitionResumeCalls;
  private static volatile int transitionDrawsSuppressed;
  private static volatile int transitionViewsStopped;
  private static volatile int transitionPeakInstances;
  private static volatile int overlayRegisteredTotal;
  // 1.6.1: stale/duplicate overlays removed + orphan registry entries pruned.
  private static volatile int staleOverlaysRemoved;
  static int staleOverlaysRemoved() { return staleOverlaysRemoved; }
  static void countStaleOverlayRemoved() { staleOverlaysRemoved++; }

  /**
   * 1.6.1 touch-through guarantee for every non-interactive Sakura layer:
   * never clickable/focusable, never a touch target. Re-asserted on attach,
   * loadshed stop and resume sweeps so no state change can resurrect a
   * full-screen touch eater over LINE.
   */
  static void makeTouchThrough(android.view.View view) {
    makeTouchThrough(view, true);
  }

  /**
   * @param hideDescendants false for containers with interactive children
   *     (category strip): the container itself stays out of accessibility,
   *     its chips remain reachable.
   */
  static void makeTouchThrough(android.view.View view, boolean hideDescendants) {
    if (view == null) return;
    try {
      view.setClickable(false);
      view.setLongClickable(false);
      view.setFocusable(false);
      view.setFocusableInTouchMode(false);
      view.setImportantForAccessibility(hideDescendants
          ? android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
          : android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
      // Returning false never consumes; dispatch then falls through to the
      // LINE views underneath. (A touch listener does not set clickable.)
      view.setOnTouchListener((v, event) -> false);
    } catch (Throwable ignored) {
    }
  }

  /**
   * Drops registry entries whose view has no parent (orphans left by a
   * removed/duplicated overlay). Attached or decor-parented instances stay
   * registered so loadshed restore can still find them.
   */
  static int pruneOrphans() {
    int pruned = 0;
    for (SakuraView view : INSTANCES) {
      try {
        if (view.getParent() == null && !view.isAttachedToWindow()) {
          if (INSTANCES.remove(view)) {
            view.stop();
            pruned++;
          }
        }
      } catch (Throwable ignored) {
      }
    }
    if (pruned > 0) staleOverlaysRemoved += pruned;
    return pruned;
  }
  static int transitionStopCalls() { return transitionStopCalls; }
  static int transitionResumeCalls() { return transitionResumeCalls; }
  static int transitionDrawsSuppressed() { return transitionDrawsSuppressed; }

  static int lastOverlayHiddenCount() { return lastOverlayHiddenCount; }
  static int overlayHideCalls() { return overlayHideCalls; }
  static int overlayInstanceCount() { return INSTANCES.size(); }
  static int transitionViewsStopped() { return transitionViewsStopped; }
  static int transitionPeakInstances() { return transitionPeakInstances; }
  static int overlayRegisteredTotal() { return overlayRegisteredTotal; }
  static int overlayAttachedCount() {
    int n = 0;
    for (SakuraView v : INSTANCES) if (v.isAttachedToWindow()) n++;
    return n;
  }
  /** Re-register an overlay found in a decor tree (1.5.4): onPause detach
   * removes it from INSTANCES, so a transition starting after pause found
   * instances=0 even though the view was still in the window. */
  static void registerFound(android.view.View root) {
    if (root == null) return;
    if (root instanceof SakuraView) {
      if (INSTANCES.add((SakuraView) root)) overlayRegisteredTotal++;
      return;
    }
    if (root instanceof android.view.ViewGroup) {
      android.view.ViewGroup g = (android.view.ViewGroup) root;
      for (int i = 0; i < g.getChildCount(); i++) registerFound(g.getChildAt(i));
    }
  }

  static void setTransitionPaused(boolean paused) {
    // 1.5.4: do NOT early-return when already paused. The chat overlay
    // attaches onResume mid-transition, after prepareEnter already paused;
    // the old early return meant repeat pause calls never stopped the
    // newly attached instance, so stars stayed visible during the slide.
    boolean changed = transitionPaused != paused;
    transitionPaused = paused;
    if (paused) { if (changed) transitionStopCalls++; }
    else if (changed) transitionResumeCalls++;
    if (paused) transitionPeakInstances =
        Math.max(transitionPeakInstances, INSTANCES.size());
    pruneOrphans();
    for (SakuraView view : INSTANCES) {
      try {
        // 1.6.1: a loadshed-stopped overlay stays attached (GONE) during
        // the transition; it must be touch-through in every state so a
        // stuck loadshed can never read as a frozen screen.
        makeTouchThrough(view);
        if (paused) {
          // 1.5.3: truly stop redraw, not just the frame callback. GONE +
          // no layer removes the full-screen star layer from compositing
          // for the ~300ms transition; restored below when it ends.
          // (Short transition-only pause, not a perf-guard shutdown.)
          if (view.getVisibility() == VISIBLE || view.running) transitionViewsStopped++;
          view.stop();
          view.setVisibility(GONE);
          view.setLayerType(LAYER_TYPE_NONE, null);
        } else if (!overlayHidden && !view.settings.isOff()) {
          view.setLayerType(LAYER_TYPE_HARDWARE, null);
          view.setVisibility(VISIBLE);
          view.start();
        }
      } catch (Throwable ignored) {
      }
    }
  }

  /**
   * Hides the overlay entirely (0.6.5 swipe-back): pausing alone left the last drawn
   * particles frozen in the hardware layer, visible over both the sliding chat and the
   * revealed list snapshot. Restore only re-shows instances whose effect is on.
   */
  static int setOverlayHidden(boolean hidden) {
    overlayHidden = hidden;
    if (hidden) overlayHideCalls++;
    int count = 0;
    pruneOrphans();
    for (SakuraView view : INSTANCES) {
      try {
        makeTouchThrough(view);
        if (hidden) {
          view.stop();
          view.setVisibility(GONE);
          view.setLayerType(LAYER_TYPE_NONE, null);
          view.invalidate();
          count++;
        } else if (!transitionPaused && !view.settings.isOff()) {
          view.setLayerType(LAYER_TYPE_HARDWARE, null);
          view.setVisibility(VISIBLE);
          view.start();
          count++;
        }
      } catch (Throwable ignored) {
      }
    }
    if (hidden) lastOverlayHiddenCount = count;
    return count;
  }
  private long lastFrameNanos;
  private float density;

  public SakuraView(Context context) {
    super(context);
    if (INSTANCES.add(this)) overlayRegisteredTotal++;
    density = context.getResources().getDisplayMetrics().density;
    // 1.6.1: touch-through from birth, not only at the attach call site.
    makeTouchThrough(this);
    setWillNotDraw(false);
    setLayerType(LAYER_TYPE_HARDWARE, null);
    paint.setStyle(Paint.Style.FILL);
    strokePaint.setStyle(Paint.Style.STROKE);
    strokePaint.setStrokeCap(Paint.Cap.ROUND);
  }

  /** Applies new settings live: effect switches respawn particles, sliders just rescale them. */
  public void setSettings(EffectSettings newSettings) {
    if (newSettings == null) return;
    boolean effectChanged = !settings.effectiveEffect().equals(newSettings.effectiveEffect());
    settings = newSettings;
    if (effectChanged) {
      particlePool.addAll(particles);
      particles.clear();
    }
    if (settings.isOff()) {
      stop();
      setVisibility(GONE);
      return;
    }
    if (overlayHidden || transitionPaused) {
      // No invalidate/start mid-transition (1.5.3): a settings broadcast
      // landing during the slide used to force a full-screen redraw.
      stop();
      setVisibility(GONE);
      setLayerType(LAYER_TYPE_NONE, null);
      return;
    }
    setVisibility(VISIBLE);
    adjustParticleCount();
    invalidate();
    start();
  }

  public EffectSettings getSettings() {
    return settings;
  }

  public void start() {
    if (running || transitionPaused || overlayHidden || settings.isOff() || !isAttachedToWindow()
        || getVisibility() != VISIBLE) return;
    if (animationsDisabled()) return;
    running = true;
    lastFrameNanos = 0L;
    Choreographer.getInstance().postFrameCallback(this);
  }

  public void stop() {
    running = false;
    Choreographer.getInstance().removeFrameCallback(this);
  }

  // 1.6.1: the falling overlay is purely visual. Even if some path flips
  // clickable/focusable back on, touches always fall through to LINE.
  @Override
  public boolean dispatchTouchEvent(android.view.MotionEvent event) {
    return false;
  }

  @Override
  public boolean onTouchEvent(android.view.MotionEvent event) {
    return false;
  }

  @Override
  protected void onAttachedToWindow() {
    makeTouchThrough(this);
    super.onAttachedToWindow();
    if (INSTANCES.add(this)) overlayRegisteredTotal++;
    if (overlayHidden || transitionPaused) {
      stop();
      setVisibility(GONE);
      setLayerType(LAYER_TYPE_NONE, null);
      return;
    }
    adjustParticleCount();
    start();
  }

  @Override
  protected void onDetachedFromWindow() {
    stop();
    INSTANCES.remove(this);
    super.onDetachedFromWindow();
  }

  @Override
  protected void onVisibilityChanged(View changedView, int visibility) {
    super.onVisibilityChanged(changedView, visibility);
    if (visibility == VISIBLE) start();
    else stop();
  }

  @Override
  protected void onWindowVisibilityChanged(int visibility) {
    super.onWindowVisibilityChanged(visibility);
    if (visibility == VISIBLE) start();
    else stop();
  }

  @Override
  protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
    super.onSizeChanged(width, height, oldWidth, oldHeight);
    if (width <= 0 || height <= 0) return;
    adjustParticleCount();
    for (int i = 0, n = particles.size(); i < n; i++) {
      Particle particle = particles.get(i);
      particle.x = clamp(particle.x, -60 * density, width + 60 * density);
      particle.y = clamp(particle.y, -80 * density, height + 80 * density);
    }
  }

  @Override
  public void invalidate() {
    if (transitionPaused || overlayHidden) { transitionDrawsSuppressed++; return; }
    super.invalidate();
  }

  @Override
  public void doFrame(long frameTimeNanos) {
    if (!running || transitionPaused || overlayHidden) {
      if (transitionPaused || overlayHidden) transitionDrawsSuppressed++;
      running = false; return;
    }
    // Frame cap (~30fps, see MIN_FRAME_INTERVAL_NANOS): skip vsyncs that arrive
    // too soon after the last rendered frame without updating lastFrameNanos,
    // so the next rendered frame's dt covers the whole interval and particle
    // speed/sway phase are identical to uncapped rendering, just sampled less.
    if (lastFrameNanos == 0L) {
      lastFrameNanos = frameTimeNanos;
    } else if (frameTimeNanos - lastFrameNanos >= MIN_FRAME_INTERVAL_NANOS) {
      float dt = Math.min(0.05f, (frameTimeNanos - lastFrameNanos) / 1_000_000_000f);
      lastFrameNanos = frameTimeNanos;
      updateParticles(dt, frameTimeNanos / 1_000_000_000f);
      invalidate();
    }
    Choreographer.getInstance().postFrameCallback(this);
  }

  private void adjustParticleCount() {
    int width = getWidth();
    int height = getHeight();
    if (width <= 0 || height <= 0 || settings.isOff()) return;
    int targetCount = Math.round(baseCount(width) * settings.densityScale());
    targetCount = Math.max(4, Math.min(340, targetCount));
    while (particles.size() < targetCount) particles.add(newParticle(width, height, true));
    while (particles.size() > targetCount) {
      particlePool.add(particles.remove(particles.size() - 1));
    }
  }

  private int baseCount(int width) {
    switch (settings.effectiveEffect()) {
      case EffectSettings.EFFECT_SNOW:
        return clampInt(width / Math.max(1, Math.round(14 * density)), 55, 95);
      case EffectSettings.EFFECT_MAPLE:
        return clampInt(width / Math.max(1, Math.round(38 * density)), 18, 34);
      case EffectSettings.EFFECT_RAIN:
        return clampInt(width / Math.max(1, Math.round(11 * density)), 64, 110);
      case EffectSettings.EFFECT_HEART:
      case EffectSettings.EFFECT_GINKGO:
        return clampInt(width / Math.max(1, Math.round(34 * density)), 16, 32);
      case EffectSettings.EFFECT_STAR:
        return clampInt(width / Math.max(1, Math.round(22 * density)), 24, 48);
      case EffectSettings.EFFECT_BUBBLE:
        return clampInt(width / Math.max(1, Math.round(36 * density)), 14, 30);
      case EffectSettings.EFFECT_FIREFLY:
        return clampInt(width / Math.max(1, Math.round(44 * density)), 12, 24);
      case EffectSettings.EFFECT_CONFETTI:
        return clampInt(width / Math.max(1, Math.round(20 * density)), 30, 60);
      case EffectSettings.EFFECT_METEOR:
        // Sparse: a meteor shower reads by rarity, not density of streaks.
        return clampInt(width / Math.max(1, Math.round(90 * density)), 5, 12);
      case EffectSettings.EFFECT_STARFIELD:
        return clampInt(width / Math.max(1, Math.round(7 * density)), 90, 170);
      case EffectSettings.EFFECT_SUN:
        return clampInt(width / Math.max(1, Math.round(20 * density)), 34, 64);
      case EffectSettings.EFFECT_WIND_LEAVES:
        return clampInt(width / Math.max(1, Math.round(40 * density)), 16, 32);
      case EffectSettings.EFFECT_CLOUD:
        return clampInt(width / Math.max(1, Math.round(150 * density)), 4, 7);
      case EffectSettings.EFFECT_THUNDER:
        return clampInt(width / Math.max(1, Math.round(9 * density)), 80, 140);
      case EffectSettings.EFFECT_FOG:
        return clampInt(width / Math.max(1, Math.round(210 * density)), 3, 5);
      case EffectSettings.EFFECT_RAINBOW:
        return clampInt(width / Math.max(1, Math.round(18 * density)), 38, 72);
      case EffectSettings.EFFECT_SAKURA:
      default:
        return clampInt(width / Math.max(1, Math.round(28 * density)), 28, 56);
    }
  }

  private void updateParticles(float dt, float timeSeconds) {
    int width = getWidth();
    int height = getHeight();
    if (width <= 0 || height <= 0) return;
    float speedScale = settings.speedScale();
    effectTimeSeconds += dt * speedScale;
    boolean rain = EffectSettings.EFFECT_RAIN.equals(settings.effectiveEffect());
    boolean meteor = EffectSettings.EFFECT_METEOR.equals(settings.effectiveEffect());
    boolean starfield = EffectSettings.EFFECT_STARFIELD.equals(settings.effectiveEffect());
    boolean bubble = EffectSettings.EFFECT_BUBBLE.equals(settings.effectiveEffect());
    boolean firefly = EffectSettings.EFFECT_FIREFLY.equals(settings.effectiveEffect());
    boolean windLeaves = EffectSettings.EFFECT_WIND_LEAVES.equals(settings.effectiveEffect());
    boolean cloud = EffectSettings.EFFECT_CLOUD.equals(settings.effectiveEffect());
    boolean fog = EffectSettings.EFFECT_FOG.equals(settings.effectiveEffect());
    boolean thunder = EffectSettings.EFFECT_THUNDER.equals(settings.effectiveEffect());
    // Wind blows toward dir+180: x component sign drives leaf travel.
    float windTowardX = 1f;
    if (settings.weatherFresh() && settings.weatherWindDirDeg >= 0) {
      double toward = Math.toRadians(settings.weatherWindDirDeg + 180.0);
      windTowardX = (float) Math.sin(toward);
      if (Math.abs(windTowardX) < 0.25f) windTowardX = windTowardX < 0 ? -0.25f : 0.25f;
    }
    // Gust envelope: slow swell + faster flutter, shared by all leaves.
    float gust = 0.65f + 0.35f * (float) Math.sin(effectTimeSeconds * 0.7f)
        + 0.18f * (float) Math.sin(effectTimeSeconds * 2.3f + 1.7f);
    float sizeScale = settings.sizeScale();
    // 1.5.1 particle tuning (100/100/0 = 1.5.0 physics).
    float swayScale = settings.particleSwayPercent / 100f;
    float spinScale = settings.particleSpinPercent / 100f;
    float windPx = settings.particleWindPercent * 0.6f * density;

    // Index loop: for-each over ArrayList allocates an Iterator per frame.
    for (int i = 0, n = particles.size(); i < n; i++) {
      Particle particle = particles.get(i);
      float fall = particle.fallSpeed * speedScale;
      if (windLeaves) {
        // Blown sideways: horizontal gust speed dominates, gentle bobbing,
        // fast tumble. fallSpeed stores the leaf's base wind speed.
        particle.x += windTowardX * fall * particle.driftRatio * gust * dt;
        particle.y += ((float) Math.sin(effectTimeSeconds * particle.swaySpeed
            + particle.phase) * particle.sway + fall * 0.12f) * dt;
        particle.rotation += particle.rotationSpeed * spinScale * gust * dt;
      } else if (cloud || fog) {
        // Slow horizontal drift; fog bands barely move, cloud wisps crawl.
        particle.x += fall * particle.driftRatio * dt;
        particle.y += (float) Math.sin(effectTimeSeconds * particle.swaySpeed
            + particle.phase) * particle.sway * dt;
      } else if (firefly) {
        // Free wander: independent smooth noise on each axis (different frequencies and
        // phases), so fireflies drift up, down, left and right instead of falling.
        // fallSpeed is only a faint downward bias so they eventually recycle.
        particle.x +=
            (float) Math.sin(effectTimeSeconds * particle.swaySpeed + particle.phase)
                * particle.sway * swayScale
                * speedScale
                * dt;
        particle.y +=
            ((float) Math.cos(effectTimeSeconds * particle.aux + particle.auxPhase)
                    * particle.sway * swayScale
                    * 0.75f
                    * speedScale
                + fall)
                * dt;
      } else {
        // Bubbles carry a negative fallSpeed, so this same step floats them upward.
        particle.y += fall * dt;
        particle.x += windPx * dt;
        if (meteor) {
          // Diagonal streak: horizontal velocity is a fixed ratio of the
          // vertical (driftRatio < 0 = down-left), no sway, no rotation.
          particle.x += fall * particle.driftRatio * dt;
        } else if (starfield) {
          // Near-still drift: tiny parallax sway, stars barely move.
          particle.x += (float) Math.sin(effectTimeSeconds * particle.swaySpeed
              + particle.phase) * particle.sway * swayScale * dt;
        } else if (rain || thunder) {
          particle.x += fall * particle.driftRatio * dt;
        } else {
          particle.x +=
              (float) Math.sin(timeSeconds * particle.swaySpeed + particle.phase)
                  * particle.sway * swayScale
                  * dt;
          particle.rotation += particle.rotationSpeed * spinScale * dt;
        }
      }
      // Firefly extent covers the glow halo, not just the core dot.
      float extent = particle.size * sizeScale
          * (firefly ? 4f : meteor ? 2.2f : (cloud || fog) ? 3.2f : 1f);
      if (bubble) {
        // Reached the top: vanish and respawn below the bottom edge.
        if (particle.y + extent < 0) resetParticle(particle, width, false);
      } else if (particle.y - extent > height || (firefly && particle.y + extent < 0)) {
        resetParticle(particle, width, false);
      }
      if (meteor) {
        // Fully past the left/bottom edge (tail included): respawn top-right.
        if (particle.x + extent < 0 || particle.y - extent > height) {
          resetParticle(particle, width, false);
        }
      } else if (particle.x < -extent - 70 * density) {
        particle.x = width + extent + 50 * density;
        if (windLeaves) particle.y = random.nextFloat() * Math.max(1, height);
      } else if (particle.x > width + extent + 70 * density) {
        particle.x = -extent - 50 * density;
        if (windLeaves) particle.y = random.nextFloat() * Math.max(1, height);
      }
    }
  }

  @Override
  protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    if (transitionPaused || overlayHidden) {
      transitionDrawsSuppressed++;
      return;
    }
    if (settings.isOff()) return;
    // Hoisted out of the particle loop (0.9.5): effect/sizeScale are frame-constant,
    // and the index loop avoids the Iterator allocation of for-each over ArrayList.
    // Together with the reused paints/paths/scratchRect, onDraw allocates nothing.
    String effect = settings.effectiveEffect();
    float sizeScale = settings.sizeScale();
    ensureSprites();
    if (EffectSettings.EFFECT_SUN.equals(effect)) drawSunAmbience(canvas);
    if (EffectSettings.EFFECT_THUNDER.equals(effect)) drawLightningGlow(canvas);
    if (EffectSettings.EFFECT_RAINBOW.equals(effect)) drawRainbowArc(canvas);
    for (int i = 0, n = particles.size(); i < n; i++) {
      Particle particle = particles.get(i);
      switch (effect) {
        case EffectSettings.EFFECT_SNOW:
          drawSnow(canvas, particle, sizeScale);
          break;
        case EffectSettings.EFFECT_MAPLE:
          drawMaple(canvas, particle, sizeScale);
          break;
        case EffectSettings.EFFECT_RAIN:
          drawRain(canvas, particle, sizeScale);
          break;
        case EffectSettings.EFFECT_HEART:
          drawHeart(canvas, particle, sizeScale);
          break;
        case EffectSettings.EFFECT_STAR:
          drawStar(canvas, particle, sizeScale);
          break;
        case EffectSettings.EFFECT_BUBBLE:
          drawBubble(canvas, particle, sizeScale);
          break;
        case EffectSettings.EFFECT_FIREFLY:
          drawFirefly(canvas, particle, sizeScale);
          break;
        case EffectSettings.EFFECT_GINKGO:
          drawGinkgo(canvas, particle, sizeScale);
          break;
        case EffectSettings.EFFECT_CONFETTI:
          drawConfetti(canvas, particle, sizeScale);
          break;
        case EffectSettings.EFFECT_METEOR:
          drawMeteor(canvas, particle, sizeScale);
          break;
        case EffectSettings.EFFECT_STARFIELD:
          drawStarfield(canvas, particle, sizeScale);
          break;
        case EffectSettings.EFFECT_SUN:
          drawSunMote(canvas, particle, sizeScale);
          break;
        case EffectSettings.EFFECT_WIND_LEAVES:
          drawWindLeaf(canvas, particle, sizeScale);
          break;
        case EffectSettings.EFFECT_CLOUD:
          drawCloudWisp(canvas, particle, sizeScale);
          break;
        case EffectSettings.EFFECT_THUNDER:
          drawRain(canvas, particle, sizeScale);
          break;
        case EffectSettings.EFFECT_FOG:
          drawFogBand(canvas, particle, sizeScale);
          break;
        case EffectSettings.EFFECT_RAINBOW:
          drawRainbowMote(canvas, particle, sizeScale);
          break;
        case EffectSettings.EFFECT_SAKURA:
        default:
          drawPetal(canvas, particle, sizeScale);
          break;
      }
    }
  }

  private void drawPetal(Canvas canvas, Particle particle, float sizeScale) {
    float s = particle.size * sizeScale;
    paint.setColor(particle.color);
    paint.setAlpha(particle.alpha);
    strokePaint.setColor(0xFFFFFFFF);
    strokePaint.setAlpha(Math.min(90, particle.alpha / 2));
    strokePaint.setStrokeWidth(Math.max(0.06f, density / s));
    canvas.save();
    canvas.translate(particle.x, particle.y);
    canvas.rotate(particle.rotation);
    canvas.scale(s, s);
    canvas.drawPath(PETAL_PATH, paint);
    petalGradientPaint.setShader(PETAL_GRADIENT);
    petalGradientPaint.setAlpha(Math.min(190, particle.alpha));
    canvas.drawPath(PETAL_PATH, petalGradientPaint);
    canvas.drawLine(0f, -0.34f, 0f, 0.55f, strokePaint);
    canvas.restore();
  }

  private void drawSnow(Canvas canvas, Particle particle, float sizeScale) {
    float radius = particle.size * sizeScale;
    paint.setColor(particle.color);
    if (particle.variant == 1 && radius > 2.6f * density) {
      strokePaint.setColor(particle.color);
      strokePaint.setAlpha(Math.min(200, particle.alpha));
      strokePaint.setStrokeWidth(Math.max(1f, 0.7f * density));
      float arm = radius * 1.7f;
      for (int i = 0; i < 3; i++) {
        double angle = Math.toRadians(particle.rotation + i * 60);
        float dx = (float) Math.cos(angle) * arm;
        float dy = (float) Math.sin(angle) * arm;
        canvas.drawLine(
            particle.x - dx, particle.y - dy, particle.x + dx, particle.y + dy, strokePaint);
      }
      paint.setAlpha(Math.min(220, particle.alpha + 30));
      canvas.drawCircle(particle.x, particle.y, radius * 0.45f, paint);
    } else {
      paint.setAlpha(particle.alpha / 3);
      canvas.drawCircle(particle.x, particle.y, radius * 1.9f, paint);
      paint.setAlpha(particle.alpha);
      canvas.drawCircle(particle.x, particle.y, radius, paint);
    }
  }

  private void drawMaple(Canvas canvas, Particle particle, float sizeScale) {
    float s = particle.size * sizeScale;
    paint.setColor(particle.color);
    paint.setAlpha(particle.alpha);
    strokePaint.setColor(0xFF7B241C);
    strokePaint.setAlpha(Math.min(110, particle.alpha / 2));
    strokePaint.setStrokeWidth(0.055f);
    canvas.save();
    canvas.translate(particle.x, particle.y);
    canvas.rotate(particle.rotation);
    canvas.scale(s, s);
    canvas.drawPath(MAPLE_PATH, paint);
    canvas.drawLine(0f, 0.38f, 0f, -0.92f, strokePaint);
    canvas.drawLine(0f, 0.38f, -0.86f, -0.10f, strokePaint);
    canvas.drawLine(0f, 0.38f, 0.86f, -0.10f, strokePaint);
    canvas.drawLine(0f, 0.38f, -0.68f, -0.52f, strokePaint);
    canvas.drawLine(0f, 0.38f, 0.68f, -0.52f, strokePaint);
    canvas.restore();
  }

  private void drawRain(Canvas canvas, Particle particle, float sizeScale) {
    float length = particle.size * sizeScale;
    float tailX = particle.x - length * particle.driftRatio;
    float tailY = particle.y - length;
    strokePaint.setColor(particle.color);
    strokePaint.setAlpha(particle.alpha);
    strokePaint.setStrokeWidth(particle.strokeWidth * density * (0.7f + 0.3f * sizeScale));
    canvas.drawLine(tailX, tailY, particle.x, particle.y, strokePaint);
    float headX = tailX + (particle.x - tailX) * 0.72f;
    float headY = tailY + (particle.y - tailY) * 0.72f;
    boolean thunderRain =
        EffectSettings.EFFECT_THUNDER.equals(settings.effectiveEffect());
    strokePaint.setAlpha(thunderRain
        ? Math.min(105, particle.alpha + 22)
        : Math.min(185, particle.alpha + 55));
    canvas.drawLine(headX, headY, particle.x, particle.y, strokePaint);
  }

  private void drawHeart(Canvas canvas, Particle particle, float sizeScale) {
    // Gentle pulse on top of the slow sink; rotation rocks side to side (aux = pulse
    // frequency, swaySpeed drives both the sideways sway and the rocking).
    float pulse = 1f + 0.09f * (float) Math.sin(effectTimeSeconds * particle.aux + particle.phase);
    float s = particle.size * sizeScale * pulse;
    float rock =
        particle.rotation
            + 24f * (float) Math.sin(effectTimeSeconds * particle.swaySpeed + particle.auxPhase);
    paint.setColor(particle.color);
    paint.setAlpha(particle.alpha);
    canvas.save();
    canvas.translate(particle.x, particle.y);
    canvas.rotate(rock);
    canvas.scale(s, s);
    canvas.drawPath(HEART_PATH, paint);
    paint.setColor(0xFFFFFFFF);
    paint.setAlpha(Math.min(80, particle.alpha / 3));
    canvas.drawCircle(-0.34f, -0.38f, 0.16f, paint);
    canvas.restore();
  }

  private void drawStar(Canvas canvas, Particle particle, float sizeScale) {
    // Twinkle: alpha (and a little scale) breathe while the star descends slowly.
    float twinkle =
        0.5f + 0.5f * (float) Math.sin(effectTimeSeconds * particle.aux + particle.phase);
    float alpha = particle.alpha * (0.25f + 0.75f * twinkle);
    float s = particle.size * sizeScale * (0.8f + 0.35f * twinkle);
    paint.setColor(particle.color);
    if (particle.variant == 1) {
      // Small round dot with a soft halo.
      paint.setAlpha(clampAlpha(alpha * 0.3f));
      canvas.drawCircle(particle.x, particle.y, s * 2.4f, paint);
      paint.setAlpha(clampAlpha(alpha));
      canvas.drawCircle(particle.x, particle.y, s, paint);
    } else {
      // Four-point sparkle with a bright core.
      paint.setAlpha(clampAlpha(alpha * 0.35f));
      canvas.drawCircle(particle.x, particle.y, s * 0.55f, paint);
      paint.setAlpha(clampAlpha(alpha));
      canvas.save();
      canvas.translate(particle.x, particle.y);
      canvas.rotate(particle.rotation);
      canvas.scale(s, s);
      canvas.drawPath(SPARKLE_PATH, paint);
      canvas.restore();
      paint.setColor(0xFFFFFFFF);
      paint.setAlpha(clampAlpha(alpha));
      canvas.drawCircle(particle.x, particle.y, s * 0.16f, paint);
    }
  }

  private void drawBubble(Canvas canvas, Particle particle, float sizeScale) {
    // Translucent iridescent sphere rising with a slight wobble squash. The rim tint
    // cycles through pastel hues; two highlight arcs sell the soap-film look.
    float r = particle.size * sizeScale;
    float wobble = (float) Math.sin(effectTimeSeconds * particle.aux + particle.phase);
    int tintIndex =
        Math.abs((int) (effectTimeSeconds * 0.6f + particle.phase)) % BUBBLE_COLORS.length;
    int tint = BUBBLE_COLORS[tintIndex];
    canvas.save();
    canvas.translate(particle.x, particle.y);
    canvas.scale(1f + 0.05f * wobble, 1f - 0.05f * wobble);
    paint.setColor(tint);
    paint.setAlpha(26);
    canvas.drawCircle(0f, 0f, r, paint);
    strokePaint.setColor(tint);
    strokePaint.setAlpha(particle.alpha);
    strokePaint.setStrokeWidth(Math.max(1f, 0.09f * r));
    canvas.drawCircle(0f, 0f, r, strokePaint);
    float inset = r * 0.74f;
    scratchRect.set(-inset, -inset, inset, inset);
    strokePaint.setColor(0xFFFFFFFF);
    strokePaint.setAlpha(Math.min(200, particle.alpha + 60));
    strokePaint.setStrokeWidth(Math.max(1.2f, 0.13f * r));
    canvas.drawArc(scratchRect, 195f, 75f, false, strokePaint);
    strokePaint.setColor(BUBBLE_COLORS[(tintIndex + 2) % BUBBLE_COLORS.length]);
    strokePaint.setAlpha(Math.min(150, particle.alpha));
    canvas.drawArc(scratchRect, 25f, 55f, false, strokePaint);
    paint.setColor(0xFFFFFFFF);
    paint.setAlpha(Math.min(210, particle.alpha + 70));
    canvas.drawCircle(-r * 0.38f, -r * 0.44f, r * 0.11f, paint);
    canvas.restore();
  }

  private void drawFirefly(Canvas canvas, Particle particle, float sizeScale) {
    // Warm glow that blinks: mostly dim, swelling bright, then fading (driftRatio =
    // blink frequency; aux is the y-wander frequency). Layered translucent circles
    // instead of a blur filter for perf.
    float blink =
        0.5f + 0.5f * (float) Math.sin(effectTimeSeconds * particle.driftRatio + particle.phase);
    blink = 0.12f + 0.88f * blink * blink;
    float r = particle.size * sizeScale * (0.85f + 0.3f * blink);
    paint.setColor(particle.color);
    paint.setAlpha(clampAlpha(34f * blink));
    canvas.drawCircle(particle.x, particle.y, r * 3.4f, paint);
    paint.setAlpha(clampAlpha(70f * blink));
    canvas.drawCircle(particle.x, particle.y, r * 2f, paint);
    paint.setAlpha(clampAlpha(particle.alpha * blink));
    canvas.drawCircle(particle.x, particle.y, r, paint);
    paint.setColor(0xFFFFFBEA);
    paint.setAlpha(clampAlpha(255f * blink));
    canvas.drawCircle(particle.x, particle.y, r * 0.45f, paint);
  }

  private void drawGinkgo(Canvas canvas, Particle particle, float sizeScale) {
    // Fan leaf flipping as it flutters down: rotation oscillates while scaleX folds
    // toward edge-on and back (aux = flutter frequency).
    float s = particle.size * sizeScale;
    float flutter = (float) Math.sin(effectTimeSeconds * particle.aux + particle.phase);
    float fold =
        0.45f
            + 0.55f
                * Math.abs(
                    (float) Math.cos(effectTimeSeconds * particle.aux * 0.7f + particle.auxPhase));
    paint.setColor(particle.color);
    paint.setAlpha(particle.alpha);
    strokePaint.setColor(0xFF8A7A2E);
    strokePaint.setAlpha(Math.min(110, particle.alpha / 2));
    strokePaint.setStrokeWidth(0.045f);
    canvas.save();
    canvas.translate(particle.x, particle.y);
    canvas.rotate(particle.rotation + 38f * flutter);
    canvas.scale(s * fold, s);
    canvas.drawPath(GINKGO_PATH, paint);
    canvas.drawLine(0f, 0.9f, 0f, 0.12f, strokePaint);
    canvas.drawLine(0f, 0.12f, -0.62f, -0.68f, strokePaint);
    canvas.drawLine(0f, 0.12f, -0.3f, -0.84f, strokePaint);
    canvas.drawLine(0f, 0.12f, 0f, -0.6f, strokePaint);
    canvas.drawLine(0f, 0.12f, 0.3f, -0.84f, strokePaint);
    canvas.drawLine(0f, 0.12f, 0.62f, -0.68f, strokePaint);
    canvas.restore();
  }

  private void drawConfetti(Canvas canvas, Particle particle, float sizeScale) {
    // Colorful paper tumbling fast: continuous spin plus a flip fold (aux = flip
    // frequency); alpha dips when the piece turns edge-on.
    float s = particle.size * sizeScale;
    float flip = (float) Math.cos(effectTimeSeconds * particle.aux + particle.phase);
    paint.setColor(particle.color);
    paint.setAlpha(clampAlpha(particle.alpha * (0.45f + 0.55f * Math.abs(flip))));
    canvas.save();
    canvas.translate(particle.x, particle.y);
    canvas.rotate(particle.rotation);
    canvas.scale(Math.max(0.12f, Math.abs(flip)), 1f);
    if (particle.variant == 1) {
      canvas.drawCircle(0f, 0f, s * 0.42f, paint);
    } else {
      canvas.drawRect(-s * 0.5f, -s * 0.28f, s * 0.5f, s * 0.28f, paint);
    }
    canvas.restore();
  }

  private void drawMeteor(Canvas canvas, Particle particle, float sizeScale) {
    // Bright head + tapered glowing tail opposite the velocity vector.
    // Layered strokes (wide faint -> narrow bright) fake the glow without
    // a blur filter; alpha breathes so streaks flare and fade (aux = rate).
    float tail = particle.size * sizeScale;
    float vx = particle.driftRatio;
    float vy = 1f;
    float len = (float) Math.sqrt(vx * vx + vy * vy);
    float ux = vx / len;
    float uy = vy / len;
    float tailX = particle.x - ux * tail;
    float tailY = particle.y - uy * tail;
    float flare = 0.72f + 0.28f
        * (float) Math.sin(effectTimeSeconds * particle.aux + particle.phase);
    strokePaint.setColor(particle.color);
    strokePaint.setStrokeCap(Paint.Cap.ROUND);
    // Outer glow.
    strokePaint.setAlpha(clampAlpha(particle.alpha * 0.16f * flare));
    strokePaint.setStrokeWidth(particle.strokeWidth * density * 3.4f * sizeScale);
    canvas.drawLine(tailX, tailY, particle.x, particle.y, strokePaint);
    // Mid tail (shorter, brighter).
    strokePaint.setAlpha(clampAlpha(particle.alpha * 0.45f * flare));
    strokePaint.setStrokeWidth(particle.strokeWidth * density * 1.8f * sizeScale);
    canvas.drawLine(particle.x - ux * tail * 0.72f, particle.y - uy * tail * 0.72f,
        particle.x, particle.y, strokePaint);
    // Core streak.
    strokePaint.setAlpha(clampAlpha(particle.alpha * flare));
    strokePaint.setStrokeWidth(particle.strokeWidth * density * sizeScale);
    canvas.drawLine(particle.x - ux * tail * 0.45f, particle.y - uy * tail * 0.45f,
        particle.x, particle.y, strokePaint);
    // Head: halo + white core.
    paint.setColor(particle.color);
    paint.setAlpha(clampAlpha(particle.alpha * 0.35f * flare));
    canvas.drawCircle(particle.x, particle.y,
        particle.strokeWidth * density * 2.6f * sizeScale, paint);
    paint.setColor(0xFFFFFFFF);
    paint.setAlpha(clampAlpha(255f * flare));
    canvas.drawCircle(particle.x, particle.y,
        particle.strokeWidth * density * 1.15f * sizeScale, paint);
  }

  private void drawStarfield(Canvas canvas, Particle particle, float sizeScale) {
    // Twinkling field stars: mostly tiny dots, a few four-point sparkles
    // (variant 1). Twinkle is per-star phase/frequency (aux), alpha and a
    // touch of scale breathe together; made to sit on AMOLED black.
    float twinkle = 0.5f + 0.5f
        * (float) Math.sin(effectTimeSeconds * particle.aux + particle.phase);
    twinkle = twinkle * twinkle;
    float alpha = particle.alpha * (0.18f + 0.82f * twinkle);
    float s = particle.size * sizeScale * (0.8f + 0.4f * twinkle);
    paint.setColor(particle.color);
    if (particle.variant == 1) {
      paint.setAlpha(clampAlpha(alpha * 0.28f));
      canvas.drawCircle(particle.x, particle.y, s * 2.6f, paint);
      paint.setAlpha(clampAlpha(alpha));
      canvas.save();
      canvas.translate(particle.x, particle.y);
      canvas.rotate(particle.rotation);
      canvas.scale(s, s);
      canvas.drawPath(SPARKLE_PATH, paint);
      canvas.restore();
      paint.setColor(0xFFFFFFFF);
      paint.setAlpha(clampAlpha(alpha));
      canvas.drawCircle(particle.x, particle.y, s * 0.14f, paint);
    } else {
      paint.setAlpha(clampAlpha(alpha * 0.22f));
      canvas.drawCircle(particle.x, particle.y, s * 2.8f, paint);
      paint.setAlpha(clampAlpha(alpha));
      canvas.drawCircle(particle.x, particle.y, s, paint);
    }
  }


  /** Faint warm glow + soft diagonal god-ray bands (sprites, no hard lines). */
  private void drawSunAmbience(Canvas canvas) {
    float w = getWidth();
    float h = getHeight();
    float breathe = 0.85f + 0.15f * (float) Math.sin(effectTimeSeconds * 0.23f);
    drawSprite(canvas, softDotSprite, w * 0.08f, -h * 0.04f,
        w * 0.95f, w * 0.95f, 0xFFFFBE69, 20f * breathe);
    for (int i = 0; i < 4; i++) {
      float cx = w * (0.12f + i * 0.26f);
      canvas.save();
      canvas.translate(cx, h * 0.5f);
      canvas.rotate(11f);
      drawSprite(canvas, fogSprite, 0f, 0f,
          w * (0.16f + i * 0.02f), h * 1.25f, 0xFFFFC46E,
          (9f + i * 1.5f) * breathe);
      canvas.restore();
    }
  }

  /** Warm light motes: soft sprite halo + small core, gentle twinkle. */
  private void drawSunMote(Canvas canvas, Particle particle, float sizeScale) {
    float twinkle = 0.5f + 0.5f
        * (float) Math.sin(effectTimeSeconds * particle.aux + particle.phase);
    float r = particle.size * sizeScale * (0.85f + 0.3f * twinkle);
    drawSprite(canvas, softDotSprite, particle.x, particle.y,
        r * 5f, r * 5f, particle.color, particle.alpha * 0.33f * twinkle);
    drawSprite(canvas, softDotSprite, particle.x, particle.y,
        r * 1.7f, r * 1.7f, 0xFFFFE8BE, particle.alpha * (0.35f + 0.65f * twinkle));
  }

  /** Leaf tumbling sideways in the wind (petal path, muted autumn colours). */
  private void drawWindLeaf(Canvas canvas, Particle particle, float sizeScale) {
    float s = particle.size * sizeScale;
    float fold = 0.4f + 0.6f * Math.abs(
        (float) Math.cos(effectTimeSeconds * particle.aux + particle.auxPhase));
    paint.setColor(particle.color);
    paint.setAlpha(particle.alpha);
    canvas.save();
    canvas.translate(particle.x, particle.y);
    canvas.rotate(particle.rotation);
    canvas.scale(s * fold, s);
    canvas.drawPath(PETAL_PATH, paint);
    strokePaint.setColor(0xFF46502C);
    strokePaint.setAlpha(Math.min(80, particle.alpha / 2));
    strokePaint.setStrokeWidth(0.05f);
    canvas.drawLine(0f, -0.5f, 0f, 0.85f, strokePaint);
    canvas.restore();
  }

  /** Cloud wisp: irregular soft sprite, alpha 19-34, blue-gray. Subtle on black. */
  private void drawCloudWisp(Canvas canvas, Particle particle, float sizeScale) {
    float w = particle.size * sizeScale;
    float breathe = 0.85f + 0.15f
        * (float) Math.sin(effectTimeSeconds * particle.aux + particle.phase);
    drawSprite(canvas, cloudSprite, particle.x, particle.y,
        w, w * 0.5f, particle.color, particle.alpha * breathe);
  }

  /** Fog band: very wide soft sprite strata, alpha 14-26. */
  private void drawFogBand(Canvas canvas, Particle particle, float sizeScale) {
    float w = particle.size * sizeScale;
    float breathe = 0.8f + 0.2f
        * (float) Math.sin(effectTimeSeconds * particle.aux + particle.phase);
    drawSprite(canvas, fogSprite, particle.x, particle.y,
        w, w * 0.16f, particle.color, particle.alpha * breathe);
  }

  /** Occasional subtle lightning glow: hashed flash schedule, capped alpha. */
  private void drawLightningGlow(Canvas canvas) {
    float period = 7f; // a flash window every ~7s of effect time
    float slot = effectTimeSeconds / period;
    int slotIndex = (int) Math.floor(slot);
    float inSlot = (slot - slotIndex) * period;
    // Deterministic hash: only some slots flash, at a hashed offset.
    int hash = (slotIndex * 2654435761L == 0) ? 1 : (int) (slotIndex * 2654435761L >>> 16);
    if ((hash & 3) == 0) return; // ~1 in 4 slots stays dark
    float offset = ((hash >>> 4) % 100) / 100f * (period - 0.6f);
    float t = inSlot - offset;
    if (t < 0f || t > 0.55f) return;
    // Double-flash envelope: sharp first pulse, weaker echo.
    float env = (float) Math.exp(-t * 22f) + 0.55f * (float) Math.exp(-Math.abs(t - 0.18f) * 26f);
    paint.setColor(0xFFDCE8FF);
    paint.setAlpha(clampAlpha(16f * env));
    canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
    // Distant flash glow near the top, not a full-screen strobe.
    drawSprite(canvas, softDotSprite, getWidth() * 0.7f, -getHeight() * 0.06f,
        getWidth() * 1.2f, getHeight() * 0.45f, 0xFF96AFDC, 26f * env);
  }

  /** Faint rainbow arc anchored top-right: three soft passes, no hard bands. */
  private void drawRainbowArc(Canvas canvas) {
    float w = getWidth();
    float h = getHeight();
    float cx = w * 0.95f;
    float cy = h * 0.66f;
    float baseR = Math.max(w, h) * 0.74f;
    float band = 9f * density;
    float[][] passes = {{3f, 7f}, {2f, 10f}, {1f, 16f}};
    for (float[] pass : passes) {
      strokePaint.setStrokeWidth(band * pass[0]);
      for (int i = 0; i < RAINBOW_COLORS.length; i++) {
        float r = baseR - i * band;
        scratchRect.set(cx - r, cy - r, cx + r, cy + r);
        strokePaint.setColor(RAINBOW_COLORS[i]);
        strokePaint.setAlpha((int) pass[1]);
        canvas.drawArc(scratchRect, 180f, 95f, false, strokePaint);
      }
    }
  }

  private void drawRainbowMote(Canvas canvas, Particle particle, float sizeScale) {
    float twinkle = 0.5f + 0.5f
        * (float) Math.sin(effectTimeSeconds * particle.aux + particle.phase);
    float r = particle.size * sizeScale * (0.8f + 0.4f * twinkle);
    drawSprite(canvas, softDotSprite, particle.x, particle.y,
        r * 5f, r * 5f, particle.color, particle.alpha * 0.33f * twinkle);
    drawSprite(canvas, softDotSprite, particle.x, particle.y,
        r * 1.7f, r * 1.7f, particle.color, particle.alpha * (0.35f + 0.65f * twinkle));
  }

  private Particle newParticle(int width, int height, boolean anywhere) {
    Particle particle =
        particlePool.isEmpty() ? new Particle() : particlePool.remove(particlePool.size() - 1);
    resetParticle(particle, width, anywhere);
    if (anywhere) particle.y = random.nextFloat() * height;
    return particle;
  }

  private void resetParticle(Particle particle, int width, boolean anywhere) {
    particle.x = random.nextFloat() * Math.max(1, width);
    particle.y =
        anywhere ? random.nextFloat() * Math.max(1, getHeight()) : -random.nextFloat() * 80 * density;
    particle.phase = random.nextFloat() * (float) (Math.PI * 2);
    particle.auxPhase = random.nextFloat() * (float) (Math.PI * 2);
    particle.aux = 0f;
    particle.rotation = random.nextFloat() * 360f;
    particle.variant = 0;
    particle.driftRatio = 0f;
    particle.strokeWidth = 1f;

    switch (settings.effectiveEffect()) {
      case EffectSettings.EFFECT_SNOW:
        particle.size = (1.2f + random.nextFloat() * 3.2f) * density;
        if (random.nextFloat() < 0.12f) {
          particle.size = (4.2f + random.nextFloat() * 1.4f) * density;
        }
        particle.fallSpeed =
            (20f + particle.size / density * 9f + random.nextFloat() * 22f) * density;
        particle.sway = (8f + random.nextFloat() * 18f) * density;
        particle.swaySpeed = 0.5f + random.nextFloat() * 1.1f;
        particle.rotationSpeed = -20f + random.nextFloat() * 40f;
        particle.alpha = 80 + random.nextInt(140);
        particle.color = SNOW_COLORS[random.nextInt(SNOW_COLORS.length)];
        particle.variant = random.nextFloat() < 0.3f ? 1 : 0;
        break;
      case EffectSettings.EFFECT_MAPLE:
        particle.size = (8f + random.nextFloat() * 6.5f) * density;
        particle.fallSpeed = (32f + random.nextFloat() * 46f) * density;
        particle.sway = (16f + random.nextFloat() * 26f) * density;
        particle.swaySpeed = 0.6f + random.nextFloat() * 1.2f;
        particle.rotationSpeed = -70f + random.nextFloat() * 140f;
        particle.alpha = 145 + random.nextInt(85);
        particle.color = MAPLE_COLORS[random.nextInt(MAPLE_COLORS.length)];
        break;
      case EffectSettings.EFFECT_RAIN:
        particle.size = (12f + random.nextFloat() * 18f) * density;
        particle.fallSpeed = (560f + random.nextFloat() * 420f) * density;
        particle.sway = 0f;
        particle.swaySpeed = 0f;
        particle.rotationSpeed = 0f;
        particle.alpha = 42 + random.nextInt(80);
        particle.color = RAIN_COLORS[random.nextInt(RAIN_COLORS.length)];
        particle.driftRatio = 0.10f + random.nextFloat() * 0.12f;
        particle.strokeWidth = 0.55f + random.nextFloat() * 0.55f;
        particle.x = -50 * density + random.nextFloat() * (Math.max(1, width) + 100 * density);
        if (!anywhere) particle.y = -random.nextFloat() * 40 * density;
        break;
      case EffectSettings.EFFECT_HEART:
        // Slow sink, gentle sway; rotation is a base tilt rocked in drawHeart.
        particle.size = (7f + random.nextFloat() * 6f) * density;
        particle.fallSpeed = (24f + random.nextFloat() * 28f) * density;
        particle.sway = (8f + random.nextFloat() * 12f) * density;
        particle.swaySpeed = 0.6f + random.nextFloat() * 0.8f;
        particle.rotation = -18f + random.nextFloat() * 36f;
        particle.rotationSpeed = 0f;
        particle.aux = 1.6f + random.nextFloat() * 1.0f;
        particle.alpha = 130 + random.nextInt(90);
        particle.color = HEART_COLORS[random.nextInt(HEART_COLORS.length)];
        break;
      case EffectSettings.EFFECT_STAR:
        // Slow descent; variant 1 is a small dot, variant 0 a four-point sparkle.
        particle.size = (4f + random.nextFloat() * 5f) * density;
        particle.variant = random.nextFloat() < 0.35f ? 1 : 0;
        if (particle.variant == 1) particle.size *= 0.35f;
        particle.fallSpeed = (14f + random.nextFloat() * 20f) * density;
        particle.sway = (6f + random.nextFloat() * 10f) * density;
        particle.swaySpeed = 0.5f + random.nextFloat() * 0.7f;
        particle.rotationSpeed = -25f + random.nextFloat() * 50f;
        particle.aux = 1.8f + random.nextFloat() * 1.8f;
        particle.alpha = 150 + random.nextInt(105);
        particle.color = STAR_COLORS[random.nextInt(STAR_COLORS.length)];
        break;
      case EffectSettings.EFFECT_BUBBLE:
        // Negative fallSpeed: bubbles float up, wobbling side to side, and respawn
        // below the bottom edge after vanishing at the top.
        particle.size = (6f + random.nextFloat() * 12f) * density;
        if (random.nextFloat() < 0.15f) {
          particle.size = (19f + random.nextFloat() * 7f) * density;
        }
        particle.fallSpeed = -(18f + random.nextFloat() * 24f) * density;
        particle.sway = (10f + random.nextFloat() * 16f) * density;
        particle.swaySpeed = 0.8f + random.nextFloat() * 1.0f;
        particle.rotationSpeed = 0f;
        particle.aux = 1.5f + random.nextFloat() * 1.5f;
        particle.alpha = 90 + random.nextInt(70);
        particle.color = BUBBLE_COLORS[random.nextInt(BUBBLE_COLORS.length)];
        if (!anywhere) particle.y = getHeight() + random.nextFloat() * 80 * density;
        break;
      case EffectSettings.EFFECT_FIREFLY:
        // Free wander (see updateParticles): sway = wander speed, swaySpeed/aux are
        // the x/y noise frequencies, fallSpeed only a faint downward bias.
        particle.size = (1.6f + random.nextFloat() * 1.2f) * density;
        particle.fallSpeed = (3f + random.nextFloat() * 6f) * density;
        particle.sway = (22f + random.nextFloat() * 22f) * density;
        particle.swaySpeed = 0.35f + random.nextFloat() * 0.45f;
        particle.aux = 0.3f + random.nextFloat() * 0.5f;
        particle.driftRatio = 1.2f + random.nextFloat() * 1.6f;
        particle.rotationSpeed = 0f;
        particle.alpha = 200 + random.nextInt(55);
        particle.color = FIREFLY_COLORS[random.nextInt(FIREFLY_COLORS.length)];
        break;
      case EffectSettings.EFFECT_GINKGO:
        // Flutter down flipping; rotation is a base tilt oscillated in drawGinkgo.
        particle.size = (8f + random.nextFloat() * 6f) * density;
        particle.fallSpeed = (30f + random.nextFloat() * 34f) * density;
        particle.sway = (14f + random.nextFloat() * 16f) * density;
        particle.swaySpeed = 0.7f + random.nextFloat() * 0.8f;
        particle.rotation = -30f + random.nextFloat() * 60f;
        particle.rotationSpeed = 0f;
        particle.aux = 1.4f + random.nextFloat() * 1.2f;
        particle.alpha = 150 + random.nextInt(80);
        particle.color = GINKGO_COLORS[random.nextInt(GINKGO_COLORS.length)];
        break;
      case EffectSettings.EFFECT_CONFETTI:
        // Fast tumble: quicker fall, wide scatter sway, fast spin and flip.
        particle.size = (5f + random.nextFloat() * 5f) * density;
        particle.variant = random.nextFloat() < 0.35f ? 1 : 0;
        particle.fallSpeed = (70f + random.nextFloat() * 70f) * density;
        particle.sway = (12f + random.nextFloat() * 18f) * density;
        particle.swaySpeed = 1.0f + random.nextFloat() * 1.2f;
        particle.rotationSpeed = -180f + random.nextFloat() * 360f;
        particle.aux = 3.0f + random.nextFloat() * 3.5f;
        particle.alpha = 170 + random.nextInt(85);
        particle.color = CONFETTI_COLORS[random.nextInt(CONFETTI_COLORS.length)];
        break;
      case EffectSettings.EFFECT_METEOR:
        // Fast diagonal streak down-left; size = tail length. Spawn along
        // the top and right edges so the shower crosses the whole screen.
        particle.size = (90f + random.nextFloat() * 130f) * density;
        particle.fallSpeed = (420f + random.nextFloat() * 380f) * density;
        particle.driftRatio = -(0.55f + random.nextFloat() * 0.5f);
        particle.sway = 0f;
        particle.swaySpeed = 0f;
        particle.rotationSpeed = 0f;
        particle.aux = 2.2f + random.nextFloat() * 2.4f;
        particle.strokeWidth = 1.1f + random.nextFloat() * 1.1f;
        particle.alpha = 170 + random.nextInt(85);
        particle.color = METEOR_COLORS[random.nextInt(METEOR_COLORS.length)];
        if (!anywhere) {
          particle.x = width * (0.25f + random.nextFloat() * 0.95f);
          particle.y = -random.nextFloat() * 160 * density;
        }
        break;
      case EffectSettings.EFFECT_STARFIELD:
        // Tiny field stars, near-still: fallSpeed is a whisper of downward
        // drift (parallax by size), twinkle carries the motion.
        particle.variant = random.nextFloat() < 0.12f ? 1 : 0;
        particle.size = particle.variant == 1
            ? (3.4f + random.nextFloat() * 3.2f) * density
            : (0.7f + random.nextFloat() * 1.5f) * density;
        particle.fallSpeed = (1.5f + particle.size / density * 2.2f
            + random.nextFloat() * 2.5f) * density;
        particle.sway = (1.2f + random.nextFloat() * 2.4f) * density;
        particle.swaySpeed = 0.12f + random.nextFloat() * 0.3f;
        particle.rotationSpeed = -6f + random.nextFloat() * 12f;
        particle.aux = 0.7f + random.nextFloat() * 2.1f;
        particle.alpha = 140 + random.nextInt(115);
        particle.color = STARFIELD_COLORS[random.nextInt(STARFIELD_COLORS.length)];
        break;
      case EffectSettings.EFFECT_SUN:
        particle.variant = 0;
        particle.size = (1.6f + random.nextFloat() * 2.6f) * density;
        particle.fallSpeed = (10f + random.nextFloat() * 18f) * density;
        particle.sway = (8f + random.nextFloat() * 14f) * density;
        particle.swaySpeed = 0.4f + random.nextFloat() * 0.6f;
        particle.rotationSpeed = 0f;
        particle.aux = 0.8f + random.nextFloat() * 1.2f;
        particle.strokeWidth = 1.4f + random.nextFloat() * 2.2f;
        particle.alpha = 36 + random.nextInt(85);
        particle.color = SUN_COLORS[random.nextInt(SUN_COLORS.length)];
        break;
      case EffectSettings.EFFECT_WIND_LEAVES:
        particle.size = (6f + random.nextFloat() * 6f) * density;
        particle.fallSpeed = (150f + random.nextFloat() * 170f) * density;
        particle.driftRatio = 0.65f + random.nextFloat() * 0.7f;
        particle.sway = (16f + random.nextFloat() * 26f) * density;
        particle.swaySpeed = 1.2f + random.nextFloat() * 1.6f;
        particle.rotationSpeed = -260f + random.nextFloat() * 520f;
        particle.aux = 2.4f + random.nextFloat() * 2.6f;
        particle.alpha = 110 + random.nextInt(76);
        particle.color = LEAF_COLORS[random.nextInt(LEAF_COLORS.length)];
        if (!anywhere) {
          particle.x = -60 * density + random.nextFloat() * (Math.max(1, width) + 120 * density);
          particle.y = random.nextFloat() * Math.max(1, getHeight());
        }
        break;
      case EffectSettings.EFFECT_CLOUD:
        particle.size = (95f + random.nextFloat() * 70f) * density;
        particle.fallSpeed = (4f + random.nextFloat() * 5f) * density;
        particle.driftRatio = 0.7f + random.nextFloat() * 0.6f;
        particle.sway = (2f + random.nextFloat() * 4f) * density;
        particle.swaySpeed = 0.1f + random.nextFloat() * 0.18f;
        particle.rotationSpeed = 0f;
        particle.aux = 0.15f + random.nextFloat() * 0.25f;
        particle.alpha = 19 + random.nextInt(16);
        particle.color = CLOUD_COLORS[random.nextInt(CLOUD_COLORS.length)];
        if (!anywhere) particle.y = random.nextFloat() * Math.max(1, getHeight());
        break;
      case EffectSettings.EFFECT_THUNDER:
        particle.size = (12f + random.nextFloat() * 18f) * density;
        particle.fallSpeed = (580f + random.nextFloat() * 440f) * density;
        particle.sway = 0f;
        particle.swaySpeed = 0f;
        particle.rotationSpeed = 0f;
        particle.alpha = 28 + random.nextInt(61);
        particle.color = RAIN_COLORS[random.nextInt(RAIN_COLORS.length)];
        particle.driftRatio = 0.12f + random.nextFloat() * 0.14f;
        particle.strokeWidth = 0.7f + random.nextFloat() * 0.8f;
        particle.x = -50 * density + random.nextFloat() * (Math.max(1, width) + 100 * density);
        if (!anywhere) particle.y = -random.nextFloat() * 40 * density;
        break;
      case EffectSettings.EFFECT_FOG:
        particle.size = (260f + random.nextFloat() * 150f) * density;
        particle.fallSpeed = (2.5f + random.nextFloat() * 3.5f) * density;
        particle.driftRatio = 0.6f + random.nextFloat() * 0.7f;
        particle.sway = (1.5f + random.nextFloat() * 3f) * density;
        particle.swaySpeed = 0.07f + random.nextFloat() * 0.12f;
        particle.rotationSpeed = 0f;
        particle.aux = 0.1f + random.nextFloat() * 0.18f;
        particle.alpha = 14 + random.nextInt(13);
        particle.color = FOG_COLORS[random.nextInt(FOG_COLORS.length)];
        if (!anywhere) particle.y = random.nextFloat() * Math.max(1, getHeight());
        break;
      case EffectSettings.EFFECT_RAINBOW:
        particle.size = (1.5f + random.nextFloat() * 2.4f) * density;
        particle.fallSpeed = (8f + random.nextFloat() * 16f) * density;
        particle.sway = (8f + random.nextFloat() * 14f) * density;
        particle.swaySpeed = 0.4f + random.nextFloat() * 0.7f;
        particle.rotationSpeed = 0f;
        particle.aux = 1.0f + random.nextFloat() * 1.6f;
        particle.alpha = 30 + random.nextInt(71);
        particle.color = RAINBOW_COLORS[random.nextInt(RAINBOW_COLORS.length)];
        break;
      case EffectSettings.EFFECT_SAKURA:
      default:
        particle.size = (7f + random.nextFloat() * 9f) * density;
        particle.fallSpeed = (28f + random.nextFloat() * 42f) * density;
        particle.sway = (10f + random.nextFloat() * 24f) * density;
        particle.swaySpeed = 0.7f + random.nextFloat() * 1.4f;
        particle.rotationSpeed = -55f + random.nextFloat() * 110f;
        particle.alpha = 105 + random.nextInt(105);
        particle.color = SAKURA_COLORS[random.nextInt(SAKURA_COLORS.length)];
        break;
    }
  }

  /**
   * Single sakura petal (1.3.0, from the user's reference): elongated oval
   * body tapering to a soft point at the base, with the characteristic
   * V-shaped notch between two rounded lobes at the tip. Not heart-shaped.
   */
  private static Path buildPetalPath() {
    Path path = new Path();
    path.moveTo(0f, -0.60f); // notch valley
    path.cubicTo(-0.16f, -0.92f, -0.58f, -0.90f, -0.68f, -0.46f); // left lobe
    path.cubicTo(-0.78f, 0.02f, -0.46f, 0.60f, 0f, 0.98f); // left side to base point
    path.cubicTo(0.46f, 0.60f, 0.78f, 0.02f, 0.68f, -0.46f); // right side
    path.cubicTo(0.58f, -0.90f, 0.16f, -0.92f, 0f, -0.60f); // right lobe to notch
    path.close();
    return path;
  }

  private static Path buildMaplePath() {
    float[][] points = {
      {0f, -1.0f}, {0.14f, -0.62f}, {0.42f, -0.86f}, {0.40f, -0.48f}, {0.78f, -0.58f},
      {0.62f, -0.22f}, {0.95f, -0.12f}, {0.58f, 0.10f}, {0.72f, 0.42f}, {0.34f, 0.30f},
      {0.30f, 0.68f}, {0.08f, 0.42f}, {0.05f, 0.95f}, {-0.05f, 0.95f}, {-0.08f, 0.42f},
      {-0.30f, 0.68f}, {-0.34f, 0.30f}, {-0.72f, 0.42f}, {-0.58f, 0.10f}, {-0.95f, -0.12f},
      {-0.62f, -0.22f}, {-0.78f, -0.58f}, {-0.40f, -0.48f}, {-0.42f, -0.86f}, {-0.14f, -0.62f}
    };
    Path path = new Path();
    path.moveTo(points[0][0], points[0][1]);
    for (int i = 1; i < points.length; i++) path.lineTo(points[i][0], points[i][1]);
    path.close();
    return path;
  }

  private static Path buildHeartPath() {
    Path path = new Path();
    path.moveTo(0f, 0.78f);
    path.cubicTo(-1.05f, 0.05f, -0.85f, -0.78f, -0.42f, -0.8f);
    path.cubicTo(-0.15f, -0.82f, 0f, -0.56f, 0f, -0.38f);
    path.cubicTo(0f, -0.56f, 0.15f, -0.82f, 0.42f, -0.8f);
    path.cubicTo(0.85f, -0.78f, 1.05f, 0.05f, 0f, 0.78f);
    path.close();
    return path;
  }

  private static Path buildSparklePath() {
    // Four-point sparkle: concave sides between N/E/S/W tips.
    Path path = new Path();
    path.moveTo(0f, -1f);
    path.quadTo(0.13f, -0.13f, 1f, 0f);
    path.quadTo(0.13f, 0.13f, 0f, 1f);
    path.quadTo(-0.13f, 0.13f, -1f, 0f);
    path.quadTo(-0.13f, -0.13f, 0f, -1f);
    path.close();
    return path;
  }

  private static Path buildGinkgoPath() {
    // Fan leaf: narrow stem at the bottom, wide fan with a center notch at the top.
    Path path = new Path();
    path.moveTo(0f, 0.92f);
    path.lineTo(-0.045f, 0.18f);
    path.cubicTo(-0.75f, 0.05f, -1.0f, -0.35f, -0.82f, -0.72f);
    path.cubicTo(-0.62f, -1.02f, -0.18f, -0.95f, 0f, -0.62f);
    path.cubicTo(0.18f, -0.95f, 0.62f, -1.02f, 0.82f, -0.72f);
    path.cubicTo(1.0f, -0.35f, 0.75f, 0.05f, 0.045f, 0.18f);
    path.close();
    return path;
  }

  private boolean animationsDisabled() {
    try {
      float scale =
          Settings.Global.getFloat(
              getContext().getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
      return scale == 0f;
    } catch (Throwable ignored) {
      return false;
    }
  }

  private static float clamp(float value, float min, float max) {
    return Math.max(min, Math.min(max, value));
  }

  private static int clampInt(int value, int min, int max) {
    return Math.max(min, Math.min(max, value));
  }

  private static int clampAlpha(float alpha) {
    return Math.max(0, Math.min(255, Math.round(alpha)));
  }

  private static final class Particle {
    float x;
    float y;
    float size;
    float fallSpeed;
    float sway;
    float swaySpeed;
    float phase;
    float rotation;
    float rotationSpeed;
    float driftRatio;
    float strokeWidth;
    /** Per-effect rhythm frequency: pulse / twinkle / wobble / flutter / flip / wander-y. */
    float aux;
    float auxPhase;
    int alpha;
    int color;
    int variant;
  }
}
