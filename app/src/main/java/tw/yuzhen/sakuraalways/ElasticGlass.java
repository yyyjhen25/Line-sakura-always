package tw.yuzhen.sakuraalways;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/**
 * 1.6.10 elastic message bubbles + Liquid Glass bars (both default OFF).
 *
 * <p>Elastic bubbles: touch is only OBSERVED from the existing dispatch
 * hook (never consumed), so swipe-back, long-press preview/menu and
 * right-swipe reply keep their exact stock behaviour. On press we look
 * for a real bubble-sized child view under the finger; LINE's chat is
 * Compose-rendered, so on current builds there is usually no per-bubble
 * View and we fall back to a whole-page micro-elastic (scale 0.996
 * around the touch point). Diagnostics count per-view vs fallback so
 * device evidence shows which path actually ran. Any real gesture
 * (vertical scroll, horizontal reply/swipe, long-press hold, second
 * finger) cancels and springs back immediately; transforms are always
 * restored to identity.
 *
 * <p>Liquid Glass: touch-through translucent capsule overlays placed
 * only over containers we can actually find (main bottom tab bar, chat
 * header, chat input bar). No realtime blur in this version
 * (semi-transparent gradient + rim + elevation shadow), so frame cost
 * is one static layer per bar. If Knot has hidden the tab bar there is
 * no container to find and we skip (diagnostics say so) instead of
 * floating a bar over content. A spring indicator pill follows bottom
 * tab taps. Turning the toggle off removes every glass layer.
 */
final class ElasticGlass {

  private static final String TAG = "SakuraAlways";
  static final String GLASS_BAR_TAG = "tw.yuzhen.sakuraalways.glass_bar";
  static final String GLASS_HEADER_TAG = "tw.yuzhen.sakuraalways.glass_header";
  static final String GLASS_INPUT_TAG = "tw.yuzhen.sakuraalways.glass_input";
  private static final String[] TAB_LABELS = {
    "主頁", "聊天", "逛逛", "TODAY", "錢包", "通話", "貼文", "新聞", "購物",
    "Home", "Chats", "Wallet"
  };

  private static final Handler mainHandler = new Handler(Looper.getMainLooper());

  // Diagnostics (counts/state only, never content or names).
  private static volatile int elasticPerView;
  private static volatile int elasticFallback;
  private static volatile int elasticCancels;
  private static volatile String glassBarState = "not-checked";
  private static volatile String glassHeaderState = "not-checked";
  private static volatile String glassInputState = "not-checked";
  private static volatile int glassTapCount;
  private static volatile int glassTabSegments = 5;

  // Elastic press state (main thread only, like the swipe state).
  private static WeakReference<View> pressTarget = new WeakReference<>(null);
  private static boolean pressFallback;
  private static float pressDownX, pressDownY;
  private static long pressDownAt;
  private static long lastElasticEventKey = -1;
  private static int pressGeneration;

  // Glass layers we own, for removal on toggle-off.
  private static WeakReference<Activity> glassMainActivity = new WeakReference<>(null);
  private static WeakReference<Activity> glassChatActivity = new WeakReference<>(null);
  private static WeakReference<FrameLayout> glassBar = new WeakReference<>(null);
  private static WeakReference<View> glassIndicator = new WeakReference<>(null);

  private ElasticGlass() {}

  static String diagnosticLine(EffectSettings s) {
    return "elastic-glass: elastic=" + (s.elasticBubblesEnabled ? "on" : "off")
        + " perView=" + elasticPerView + " fallback=" + elasticFallback
        + " cancels=" + elasticCancels
        + " glass=" + (s.liquidGlassEnabled ? "on" : "off")
        + " bar=" + glassBarState + " header=" + glassHeaderState
        + " input=" + glassInputState + " taps=" + glassTapCount;
  }

  /** Settings changed: turning glass off removes layers immediately. */
  static void onSettingsChanged(EffectSettings s) {
    if (s == null) return;
    if (!s.liquidGlassEnabled) {
      mainHandler.post(() -> {
        removeGlass(glassMainActivity.get());
        removeGlass(glassChatActivity.get());
        glassBarState = "off-removed";
        glassHeaderState = "off-removed";
        glassInputState = "off-removed";
      });
    }
    if (!s.elasticBubblesEnabled) {
      mainHandler.post(() -> cancelPress("toggle-off"));
    }
  }

  // ---- elastic bubbles ---------------------------------------------------

  /**
   * Observe-only: called from Animations' dispatch hook before swipe
   * handling. Never consumes; any failure leaves the touch untouched.
   */
  static void observeTouch(Activity activity, MotionEvent event, EffectSettings s,
      boolean isChat, boolean isMain, boolean excludedPreview) {
    try {
      int action = event.getActionMasked();
      // Glass indicator follows main bottom-tab taps (observe only).
      if (s.liquidGlassEnabled && isMain && action == MotionEvent.ACTION_UP) {
        maybeGlassTap(activity, event);
      }
      if (!s.elasticBubblesEnabled || !isChat || excludedPreview) return;
      if (Animations.isSwipeDragging() || Animations.isTransitionRunning()) {
        if (pressTarget.get() != null) cancelPress("swipe-or-transition");
        return;
      }
      long key = event.getDownTime() * 1000003L + event.getEventTime() * 31L + action;
      if (key == lastElasticEventKey) return;
      lastElasticEventKey = key;
      float density = activity.getResources().getDisplayMetrics().density;
      switch (action) {
        case MotionEvent.ACTION_DOWN:
          startPress(activity, event, density);
          break;
        case MotionEvent.ACTION_MOVE: {
          View target = pressTarget.get();
          if (target == null) return;
          float dx = event.getRawX() - pressDownX;
          float dy = event.getRawY() - pressDownY;
          // Real gestures win instantly: vertical scroll, horizontal
          // reply/swipe-back, or a long-press hold (preview/menu).
          if (Math.abs(dy) > 18 * density || Math.abs(dx) > 24 * density
              || event.getEventTime() - pressDownAt > 350) {
            cancelPress("gesture");
            return;
          }
          if (!pressFallback) {
            // Rubber follow: a few px toward the finger, capped.
            target.setTranslationX(clamp(dx * 0.08f, -6 * density, 6 * density));
            target.setTranslationY(clamp(dy * 0.08f, -6 * density, 6 * density));
          }
          break;
        }
        case MotionEvent.ACTION_POINTER_DOWN:
          cancelPress("second-finger");
          break;
        case MotionEvent.ACTION_UP:
        case MotionEvent.ACTION_CANCEL:
          releasePress();
          break;
        default:
          break;
      }
    } catch (Throwable ignored) {
      // Observer must never break dispatch.
    }
  }

  private static void startPress(Activity activity, MotionEvent event, float density) {
    cancelPress("new-down");
    View decor = activity.getWindow() != null
        ? activity.getWindow().peekDecorView() : null;
    if (!(decor instanceof ViewGroup)) return;
    int height = decor.getHeight();
    float y = event.getRawY();
    // Header (top) and input/keyboard zone (bottom) are not bubbles.
    if (height > 0 && (y < height * 0.12f || y > height * 0.82f)) return;
    pressDownX = event.getRawX();
    pressDownY = event.getRawY();
    pressDownAt = event.getEventTime();
    View bubble = findBubble((ViewGroup) decor, event.getRawX(), event.getRawY(),
        density, 0, new int[] {0});
    int generation = ++pressGeneration;
    if (bubble != null) {
      pressTarget = new WeakReference<>(bubble);
      pressFallback = false;
      elasticPerView++;
      bubble.setPivotX(bubble.getWidth() / 2f);
      bubble.setPivotY(bubble.getHeight() / 2f);
      bubble.animate().cancel();
      bubble.animate().scaleX(0.97f).scaleY(0.97f)
          .setDuration(Motion.PRESS_DOWN_MS).start();
    } else {
      // Compose chat: no per-bubble View exists. Whole-page
      // micro-elastic around the touch point (content view only;
      // cancelled/restored before any swipe drag can start).
      View content = contentView(activity);
      if (content == null) return;
      pressTarget = new WeakReference<>(content);
      pressFallback = true;
      elasticFallback++;
      int[] loc = new int[2];
      content.getLocationOnScreen(loc);
      content.setPivotX(event.getRawX() - loc[0]);
      content.setPivotY(event.getRawY() - loc[1]);
      content.animate().cancel();
      content.animate().scaleX(0.996f).scaleY(0.996f)
          .setDuration(Motion.PRESS_DOWN_MS).start();
    }
    // Long-press safety: if still held with no move, spring back so the
    // preview/menu opens on an untransformed page.
    mainHandler.postDelayed(() -> {
      if (generation == pressGeneration && pressTarget.get() != null) {
        cancelPress("hold");
      }
    }, 360);
  }

  private static void releasePress() {
    View target = pressTarget.get();
    pressTarget = new WeakReference<>(null);
    pressGeneration++;
    if (target == null) return;
    try {
      target.animate().cancel();
      target.animate().scaleX(1f).scaleY(1f).translationX(0f).translationY(0f)
          .setDuration(Motion.PRESS_UP_MS)
          .setInterpolator(Motion.press())
          .withEndAction(() -> resetTransform(target))
          .start();
    } catch (Throwable ignored) {
      resetTransform(target);
    }
  }

  private static void cancelPress(String reason) {
    View target = pressTarget.get();
    if (target == null) return;
    pressTarget = new WeakReference<>(null);
    pressGeneration++;
    elasticCancels++;
    try {
      target.animate().cancel();
      target.animate().scaleX(1f).scaleY(1f).translationX(0f).translationY(0f)
          .setDuration(180)
          .setInterpolator(Motion.snappy())
          .withEndAction(() -> resetTransform(target))
          .start();
    } catch (Throwable ignored) {
      resetTransform(target);
    }
  }

  private static void resetTransform(View view) {
    try {
      view.setScaleX(1f);
      view.setScaleY(1f);
      view.setTranslationX(0f);
      view.setTranslationY(0f);
    } catch (Throwable ignored) {
    }
  }

  /**
   * Deepest bubble-sized view under the point. Full-screen/Compose
   * containers, our own layers and full-width rows are rejected, so on
   * a Compose chat this returns null and the fallback runs.
   */
  private static View findBubble(ViewGroup group, float rawX, float rawY,
      float density, int depth, int[] budget) {
    if (depth > 10 || budget[0] > 600) return null;
    View best = null;
    long bestArea = Long.MAX_VALUE;
    for (int i = 0; i < group.getChildCount(); i++) {
      View child = group.getChildAt(i);
      budget[0]++;
      if (child.getVisibility() != View.VISIBLE || child.getWidth() == 0) continue;
      Object tag = child.getTag();
      if (tag != null && String.valueOf(tag).contains("sakuraalways")) continue;
      if (child instanceof SakuraView) continue;
      int[] loc = new int[2];
      child.getLocationOnScreen(loc);
      boolean inside = rawX >= loc[0] && rawX <= loc[0] + child.getWidth()
          && rawY >= loc[1] && rawY <= loc[1] + child.getHeight();
      if (!inside) continue;
      if (child instanceof ViewGroup) {
        View deeper = findBubble((ViewGroup) child, rawX, rawY, density,
            depth + 1, budget);
        if (deeper != null) {
          long area = (long) deeper.getWidth() * deeper.getHeight();
          if (area < bestArea) {
            best = deeper;
            bestArea = area;
          }
          continue;
        }
      }
      int screenW = child.getResources().getDisplayMetrics().widthPixels;
      int screenH = child.getResources().getDisplayMetrics().heightPixels;
      boolean bubbleSized = child.getWidth() >= 48 * density
          && child.getWidth() <= screenW * 0.92f
          && child.getHeight() >= 28 * density
          && child.getHeight() <= screenH * 0.45f
          && !child.getClass().getName().contains("ComposeView");
      if (bubbleSized) {
        long area = (long) child.getWidth() * child.getHeight();
        if (area < bestArea) {
          best = child;
          bestArea = area;
        }
      }
    }
    return best;
  }

  private static View contentView(Activity activity) {
    try {
      if (activity.getWindow() == null
          || activity.getWindow().peekDecorView() == null) return null;
      View content = activity.findViewById(android.R.id.content);
      if (content instanceof ViewGroup
          && ((ViewGroup) content).getChildCount() == 0) return null;
      return content;
    } catch (Throwable ignored) {
      return null;
    }
  }

  // ---- Liquid Glass -------------------------------------------------------

  /** Called on resume; attaches after the enter transition settles. */
  static void scheduleGlass(Activity activity, EffectSettings s,
      boolean isMain, boolean isChat) {
    if (!s.liquidGlassEnabled || (!isMain && !isChat)) return;
    View decor = activity.getWindow() != null
        ? activity.getWindow().peekDecorView() : null;
    if (decor == null) return;
    decor.postDelayed(() -> {
      try {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        if (!Animations.currentSettings().liquidGlassEnabled) {
          removeGlass(activity);
          return;
        }
        if (isMain) attachMainGlass(activity);
        else attachChatGlass(activity);
      } catch (Throwable t) {
        Log.w(TAG, "Liquid Glass attach failed", t);
      }
    }, 750);
  }

  private static void attachMainGlass(Activity activity) {
    glassMainActivity = new WeakReference<>(activity);
    ViewGroup decor = decorGroup(activity);
    if (decor == null) return;
    removeGlass(activity);
    float density = activity.getResources().getDisplayMetrics().density;
    int screenH = activity.getResources().getDisplayMetrics().heightPixels;
    View bar = findBar(decor, density, screenH, true, 0, new int[] {0});
    if (bar == null) {
      // Knot hidden tabs (or unknown layout): no container, no overlay.
      glassBarState = "skipped-no-tabbar";
      return;
    }
    int[] loc = new int[2];
    bar.getLocationOnScreen(loc);
    int[] decorLoc = new int[2];
    decor.getLocationOnScreen(decorLoc);
    int left = loc[0] - decorLoc[0];
    int top = loc[1] - decorLoc[1];
    int width = bar.getWidth();
    int height = bar.getHeight();
    glassTabSegments = Math.max(3, Math.min(6, countClickableChildren(bar, 0)));
    FrameLayout capsule = new FrameLayout(activity);
    capsule.setTag(GLASS_BAR_TAG);
    SakuraView.makeTouchThrough(capsule);
    capsule.setBackground(glassDrawable(activity, height / 2f));
    capsule.setElevation(10 * density);
    // Spring indicator pill (accent, translucent), starts centered.
    View indicator = new View(activity);
    GradientDrawable pill = new GradientDrawable();
    pill.setShape(GradientDrawable.RECTANGLE);
    pill.setCornerRadius(height / 2f);
    pill.setColor(Color.argb(isDark(activity) ? 70 : 55, 255, 140, 175));
    indicator.setBackground(pill);
    int pillW = Math.max(1, (width - Math.round(24 * density)) / glassTabSegments);
    FrameLayout.LayoutParams pillParams = new FrameLayout.LayoutParams(
        pillW, Math.max(1, height - Math.round(12 * density)));
    pillParams.topMargin = Math.round(6 * density);
    pillParams.leftMargin = Math.round(12 * density)
        + pillW * (glassTabSegments / 2);
    capsule.addView(indicator, pillParams);
    FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
        Math.max(1, width - Math.round(20 * density)),
        Math.max(1, height - Math.round(8 * density)));
    params.leftMargin = left + Math.round(10 * density);
    params.topMargin = top + Math.round(4 * density);
    decor.addView(capsule, params);
    capsule.bringToFront();
    glassBar = new WeakReference<>(capsule);
    glassIndicator = new WeakReference<>(indicator);
    glassBarState = "found h=" + Math.round(height / density) + "dp seg="
        + glassTabSegments;
  }

  private static void attachChatGlass(Activity activity) {
    glassChatActivity = new WeakReference<>(activity);
    ViewGroup decor = decorGroup(activity);
    if (decor == null) return;
    removeGlass(activity);
    float density = activity.getResources().getDisplayMetrics().density;
    int screenH = activity.getResources().getDisplayMetrics().heightPixels;
    View header = findBar(decor, density, screenH, false, 0, new int[] {0});
    glassHeaderState = header == null ? "skipped-no-header"
        : addGlassStrip(activity, decor, header, GLASS_HEADER_TAG, density);
    View input = findInputBar(decor, density, screenH, 0, new int[] {0});
    glassInputState = input == null ? "skipped-no-input"
        : addGlassStrip(activity, decor, input, GLASS_INPUT_TAG, density);
  }

  private static String addGlassStrip(Activity activity, ViewGroup decor,
      View bar, String tag, float density) {
    int[] loc = new int[2];
    bar.getLocationOnScreen(loc);
    int[] decorLoc = new int[2];
    decor.getLocationOnScreen(decorLoc);
    View strip = new View(activity);
    strip.setTag(tag);
    SakuraView.makeTouchThrough(strip);
    strip.setBackground(glassDrawable(activity, 18 * density));
    strip.setElevation(8 * density);
    FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
        Math.max(1, bar.getWidth() - Math.round(16 * density)),
        Math.max(1, bar.getHeight() - Math.round(6 * density)));
    params.leftMargin = loc[0] - decorLoc[0] + Math.round(8 * density);
    params.topMargin = loc[1] - decorLoc[1] + Math.round(3 * density);
    decor.addView(strip, params);
    strip.bringToFront();
    return "found h=" + Math.round(bar.getHeight() / density) + "dp";
  }

  /**
   * Bottom tab bar (bottom=true) or chat header (bottom=false): a
   * full-width container of bar height at the screen edge. The tab bar
   * must also carry tab labels or several clickable children, so a
   * Knot-hidden tab strip or a chat row never qualifies.
   */
  private static View findBar(View view, float density, int screenH,
      boolean bottom, int depth, int[] budget) {
    if (view == null || depth > 8 || budget[0] > 500) return null;
    budget[0]++;
    if (view.getVisibility() == View.VISIBLE && view.getWidth() > 0) {
      int screenW = view.getResources().getDisplayMetrics().widthPixels;
      int[] loc = new int[2];
      view.getLocationOnScreen(loc);
      boolean fullWidth = view.getWidth() >= screenW * 0.85f;
      boolean barHeight = view.getHeight() >= 40 * density
          && view.getHeight() <= 115 * density;
      boolean atEdge = bottom
          ? loc[1] + view.getHeight() >= screenH - 40 * density
              && loc[1] >= screenH - 170 * density
          : loc[1] <= 130 * density && loc[1] >= 0;
      Object tag = view.getTag();
      boolean ours = tag != null && String.valueOf(tag).contains("sakuraalways");
      if (fullWidth && barHeight && atEdge && !ours
          && !(view instanceof SakuraView)
          && !view.getClass().getName().contains("ComposeView")) {
        if (!bottom) return view;
        if (hasTabLabelDeep(view, 0) || countClickableChildren(view, 0) >= 3) {
          return view;
        }
      }
    }
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      // Prefer deeper (more specific) containers.
      View found = null;
      for (int i = 0; i < group.getChildCount(); i++) {
        View child = findBar(group.getChildAt(i), density, screenH, bottom,
            depth + 1, budget);
        if (child != null) found = child;
      }
      return found;
    }
    return null;
  }

  /** Chat input bar: full-width container at the very bottom. */
  private static View findInputBar(View view, float density, int screenH,
      int depth, int[] budget) {
    if (view == null || depth > 8 || budget[0] > 500) return null;
    budget[0]++;
    if (view.getVisibility() == View.VISIBLE && view.getWidth() > 0) {
      int screenW = view.getResources().getDisplayMetrics().widthPixels;
      int[] loc = new int[2];
      view.getLocationOnScreen(loc);
      Object tag = view.getTag();
      boolean ours = tag != null && String.valueOf(tag).contains("sakuraalways");
      if (view.getWidth() >= screenW * 0.85f
          && view.getHeight() >= 40 * density
          && view.getHeight() <= 130 * density
          && loc[1] + view.getHeight() >= screenH - 40 * density
          && loc[1] >= screenH - 200 * density
          && !ours && !(view instanceof SakuraView)
          && !view.getClass().getName().contains("ComposeView")
          && hasEditTextDeep(view, 0)) {
        return view;
      }
    }
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      View found = null;
      for (int i = 0; i < group.getChildCount(); i++) {
        View child = findInputBar(group.getChildAt(i), density, screenH,
            depth + 1, budget);
        if (child != null) found = child;
      }
      return found;
    }
    return null;
  }

  private static boolean hasEditTextDeep(View view, int depth) {
    if (view instanceof android.widget.EditText) return true;
    if (depth > 4 || !(view instanceof ViewGroup)) return false;
    ViewGroup group = (ViewGroup) view;
    for (int i = 0; i < group.getChildCount(); i++) {
      if (hasEditTextDeep(group.getChildAt(i), depth + 1)) return true;
    }
    return false;
  }

  private static boolean hasTabLabelDeep(View view, int depth) {
    try {
      CharSequence desc = view.getContentDescription();
      if (desc != null) {
        for (String label : TAB_LABELS) {
          if (desc.toString().contains(label)) return true;
        }
      }
      if (view instanceof android.widget.TextView) {
        CharSequence text = ((android.widget.TextView) view).getText();
        if (text != null) {
          for (String label : TAB_LABELS) {
            if (label.contentEquals(text)) return true;
          }
        }
      }
    } catch (Throwable ignored) {
    }
    if (depth > 4 || !(view instanceof ViewGroup)) return false;
    ViewGroup group = (ViewGroup) view;
    for (int i = 0; i < group.getChildCount(); i++) {
      if (hasTabLabelDeep(group.getChildAt(i), depth + 1)) return true;
    }
    return false;
  }

  private static int countClickableChildren(View view, int depth) {
    if (depth > 3 || !(view instanceof ViewGroup)) return 0;
    int count = 0;
    ViewGroup group = (ViewGroup) view;
    for (int i = 0; i < group.getChildCount(); i++) {
      View child = group.getChildAt(i);
      if (child.isClickable() && child.getWidth() > 0) count++;
      else count += countClickableChildren(child, depth + 1);
    }
    return count;
  }

  private static void maybeGlassTap(Activity activity, MotionEvent event) {
    FrameLayout capsule = glassBar.get();
    View indicator = glassIndicator.get();
    if (capsule == null || indicator == null || capsule.getParent() == null) return;
    int[] loc = new int[2];
    capsule.getLocationOnScreen(loc);
    float x = event.getRawX();
    float y = event.getRawY();
    if (x < loc[0] || x > loc[0] + capsule.getWidth()
        || y < loc[1] - 20 || y > loc[1] + capsule.getHeight() + 20) return;
    glassTapCount++;
    float density = activity.getResources().getDisplayMetrics().density;
    int segment = (int) ((x - loc[0]) / Math.max(1f,
        (float) capsule.getWidth() / glassTabSegments));
    segment = Math.max(0, Math.min(glassTabSegments - 1, segment));
    int pillW = indicator.getWidth();
    float targetX = Math.round(12 * density) + segment * pillW
        - ((FrameLayout.LayoutParams) indicator.getLayoutParams()).leftMargin;
    indicator.animate().cancel();
    indicator.animate().translationX(targetX)
        .setDuration(420)
        .setInterpolator(Motion.spring(Motion.SNAPPY_RESPONSE, 0.72f))
        .start();
    capsule.animate().cancel();
    capsule.setScaleX(0.985f);
    capsule.setScaleY(0.985f);
    capsule.animate().scaleX(1f).scaleY(1f)
        .setDuration(Motion.PRESS_UP_MS)
        .setInterpolator(Motion.press())
        .start();
  }

  static void removeGlass(Activity activity) {
    if (activity == null) return;
    try {
      ViewGroup decor = decorGroup(activity);
      if (decor == null) return;
      List<View> remove = new ArrayList<>();
      for (int i = 0; i < decor.getChildCount(); i++) {
        View child = decor.getChildAt(i);
        Object tag = child.getTag();
        if (GLASS_BAR_TAG.equals(tag) || GLASS_HEADER_TAG.equals(tag)
            || GLASS_INPUT_TAG.equals(tag)) {
          remove.add(child);
        }
      }
      for (View child : remove) decor.removeView(child);
    } catch (Throwable ignored) {
    }
  }

  private static ViewGroup decorGroup(Activity activity) {
    try {
      View decor = activity.getWindow() != null
          ? activity.getWindow().peekDecorView() : null;
      return decor instanceof ViewGroup ? (ViewGroup) decor : null;
    } catch (Throwable ignored) {
      return null;
    }
  }

  private static boolean isDark(Activity activity) {
    return (activity.getResources().getConfiguration().uiMode
        & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
  }

  /** Semi-transparent glass: vertical gradient + bright rim, no blur. */
  private static GradientDrawable glassDrawable(Activity activity, float radiusPx) {
    boolean dark = isDark(activity);
    GradientDrawable drawable = new GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        dark
            ? new int[] {Color.argb(150, 70, 70, 82), Color.argb(165, 28, 28, 34)}
            : new int[] {Color.argb(150, 255, 255, 255), Color.argb(165, 240, 240, 246)});
    drawable.setShape(GradientDrawable.RECTANGLE);
    drawable.setCornerRadius(radiusPx);
    drawable.setStroke(1, dark
        ? Color.argb(90, 255, 255, 255) : Color.argb(120, 255, 255, 255));
    return drawable;
  }

  private static float clamp(float v, float min, float max) {
    return Math.max(min, Math.min(max, v));
  }
}
