package tw.yuzhen.sakuraalways;

import android.animation.ValueAnimator;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Interpolator;

/**
 * 1.4.0 motion tokens (Motion / anime.js / Lottie principles, no web libs):
 * one spring vocabulary for the whole UI instead of scattered durations.
 * Tokens are iOS-style response (seconds) + damping ratio; the interpolator
 * is the analytic damped-spring step response normalised to the animator
 * duration, so overshoot/settling match the token. Stagger + smooth
 * interpolation helpers cover list entrances and micro-interactions.
 */
final class Motion {

  private Motion() {}

  // ---- tokens: response seconds / damping ratio ----
  static final float SMOOTH_RESPONSE = 0.50f;
  static final float SMOOTH_DAMPING = 1.00f;
  static final float SNAPPY_RESPONSE = 0.30f;
  static final float SNAPPY_DAMPING = 0.85f;
  static final float BOUNCY_RESPONSE = 0.50f;
  static final float BOUNCY_DAMPING = 0.70f;
  static final float PRESS_RESPONSE = 0.22f;
  static final float PRESS_DAMPING = 0.62f;

  // ---- durations derived from tokens (ms) ----
  static final long PAGE_MS = 420;
  static final long PRESS_DOWN_MS = 90;
  static final long PRESS_UP_MS = 340;
  static final long BUBBLE_MS = 460;
  static final long SEGMENT_MS = 400;
  static final long STAGGER_STEP_MS = 26;
  static final long STAGGER_MAX_DELAY_MS = 260;

  /**
   * Damped-spring step response as a TimeInterpolator. Input fraction is
   * mapped to {@code settle} response periods so the curve ends at ~1 with
   * the token's overshoot character (none for smooth, slight for snappy,
   * playful for bouncy/press).
   */
  static Interpolator spring(float response, float damping) {
    final double zeta = Math.max(0.05, Math.min(1.5, damping));
    final double omega = 2.0 * Math.PI / Math.max(0.05, response);
    // Horizon: envelope e^(-zeta*omega*t) below ~0.4% at t = horizon.
    final double horizon = Math.min(2.5, 5.5 / (zeta * omega));
    return fraction -> {
      if (fraction <= 0f) return 0f;
      if (fraction >= 1f) return 1f;
      double t = fraction * horizon;
      double x;
      if (zeta < 1.0) {
        double omegaD = omega * Math.sqrt(1.0 - zeta * zeta);
        double decay = Math.exp(-zeta * omega * t);
        x = 1.0 - decay * (Math.cos(omegaD * t)
            + (zeta * omega / omegaD) * Math.sin(omegaD * t));
      } else {
        double decay = Math.exp(-omega * t);
        x = 1.0 - decay * (1.0 + omega * t);
      }
      return (float) x;
    };
  }

  // 1.5.1 user tuning; 1.5.2 ratios are exact token ratios so defaults
  // (stiffness 440 -> response 0.30, damping 85) reproduce 1.5.0 exactly:
  // complete 0.30/0.85, snap-back 0.50/1.00. (1.5.1 used 1.45x for smooth,
  // making snap-back ~13% faster than 1.5.0 — the reported regression.) configure() is
  // called from the settings app on apply and from LINE on settings update.
  private static volatile EffectSettings tuned = EffectSettings.defaults();

  static void configure(EffectSettings settings) {
    if (settings != null) tuned = settings;
  }

  static EffectSettings tuned() { return tuned; }

  static Interpolator smooth() {
    return spring(tuned.springResponse() * (SMOOTH_RESPONSE / SNAPPY_RESPONSE),
        Math.min(1.5f, tuned.springDamping() + 0.15f));
  }
  static Interpolator snappy() {
    return spring(tuned.springResponse(), tuned.springDamping());
  }
  static Interpolator bouncy() {
    return spring(tuned.springResponse() * (BOUNCY_RESPONSE / SNAPPY_RESPONSE),
        Math.max(0.3f, tuned.springDamping() - 0.15f));
  }
  static Interpolator press() {
    return spring(tuned.springResponse() * (PRESS_RESPONSE / SNAPPY_RESPONSE),
        Math.max(0.3f, tuned.springDamping() - 0.23f));
  }

  /** Press scale for a base pressed scale, scaled by the depth setting. */
  static float pressScale(float base) {
    float depth = (1f - base) * (tuned.pressDepthPercent / 50f);
    return Math.max(0.8f, 1f - depth);
  }

  /** Frame-rate independent exponential smoothing (Ola-style interpolation). */
  static float damp(float current, float target, float lambda, float dtSeconds) {
    return current + (target - current) * (1f - (float) Math.exp(-lambda * dtSeconds));
  }

  static float lerp(float a, float b, float t) {
    return a + (b - a) * t;
  }

  /**
   * Staggered list entrance (anime.js stagger): direct children of the
   * first LinearLayout-like container fade/rise in sequence with the
   * snappy spring. Capped delay so long pages never feel slow; children
   * beyond the cap animate together. No-op for non-group pages.
   */
  static void staggerIn(View page, float risePx) {
    ViewGroup group = firstGroup(page, 0);
    if (group == null) return;
    int count = group.getChildCount();
    for (int i = 0; i < count; i++) {
      View child = group.getChildAt(i);
      if (child.getVisibility() != View.VISIBLE) continue;
      child.animate().cancel();
      child.setAlpha(0f);
      child.setTranslationY(risePx);
      long delay = Math.min(STAGGER_MAX_DELAY_MS, (long) i * tuned.staggerMs);
      child.animate().alpha(1f).translationY(0f)
          .setStartDelay(delay)
          .setDuration(PAGE_MS)
          .setInterpolator(snappy())
          .start();
    }
  }

  private static ViewGroup firstGroup(View view, int depth) {
    if (view instanceof android.widget.LinearLayout) return (ViewGroup) view;
    if (depth >= 3 || !(view instanceof ViewGroup)) return null;
    ViewGroup group = (ViewGroup) view;
    for (int i = 0; i < group.getChildCount(); i++) {
      ViewGroup found = firstGroup(group.getChildAt(i), depth + 1);
      if (found != null) return found;
    }
    return null;
  }

  /** Spring pop for switch/slider feedback: quick squash, spring back. */
  static void pop(View view) {
    view.animate().cancel();
    float dip = 1f - 0.28f * (tuned.switchPopPercent / 100f);
    view.setScaleX(dip);
    view.setScaleY(dip);
    view.animate().scaleX(1f).scaleY(1f)
        .setDuration(PRESS_UP_MS)
        .setInterpolator(press())
        .start();
  }

  /** ValueAnimator on the snappy token (bubble travel etc.). */
  static ValueAnimator springAnimator(float from, float to, long durationMs,
      float response, float damping) {
    ValueAnimator animator = ValueAnimator.ofFloat(from, to);
    animator.setDuration(durationMs);
    animator.setInterpolator(spring(response, damping));
    return animator;
  }
}
