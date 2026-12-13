package tw.yuzhen.sakuraalways;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * AI translation inside LINE chat (0.8.1), requested for chatting with English speakers.
 *
 * <p>Two entry points, both opt-in via the 🌐 AI 翻譯 settings page:
 *
 * <ul>
 *   <li>Compose: a small floating 🌐 button above the input bar. Tap translates the current
 *       draft (e.g. Chinese) into the target language and replaces the draft, with an undo
 *       bar. Long-press cycles the target language for this session.
 *   <li>Long-press a message: we only <em>observe</em> the touch (LINE's native long-press
 *       menu is untouched) and show a small "🌐 AI翻譯" chip near the finger. Tapping it
 *       extracts the message text under the finger from view/accessibility semantics and
 *       shows the translation inline under the bubble (0.9.1, no dialog). Long-pressing
 *       the draft/input row never shows the chip (0.9.5): the 🌐 button owns outgoing
 *       translation, and LINE's native text-selection menu stays undisturbed there.
 * </ul>
 *
 * <p>Engines: free Google Translate unofficial endpoint (no key; text is sent to Google) or a
 * user-supplied OpenAI-compatible LLM endpoint + key. Network runs on a background thread
 * inside LINE's process. Message text is never logged or put in diagnostics.
 */
final class Translate {

  private static final String TAG = "SakuraAlways";
  private static final String BUTTON_TAG = "tw.yuzhen.sakuraalways.translateButton";
  private static final String CHIP_TAG = "tw.yuzhen.sakuraalways.translateChip";
  private static final String UNDO_TAG = "tw.yuzhen.sakuraalways.translateUndo";
  private static final String INLINE_TAG = "tw.yuzhen.sakuraalways.translateInline";
  private static final long LONG_PRESS_MS = 550;
  private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
  private static final Handler HANDLER = new Handler(Looper.getMainLooper());

  private static WeakReference<Activity> chatActivity = new WeakReference<>(null);
  private static volatile EffectSettings settings = EffectSettings.defaults();
  private static String targetOverride; // session-only, from long-pressing 🌐
  private static volatile String lastStatus = "not used yet";
  private static volatile boolean busy;

  // Long-press observation state.
  private static long downTime;
  private static float downX;
  private static float downY;
  private static boolean downTracking;
  private static Runnable longPressRunnable;

  private Translate() {}

  static String diagnostics(EffectSettings current) {
    EffectSettings s = current != null ? current : settings;
    return "  translate: enabled=" + s.translateEnabled
        + " engine=" + s.translateEngine
        + " incoming=" + s.translateIncomingTarget
        + " outgoing=" + effectiveOutgoingTarget(s)
        + " llmKey=" + (s.llmApiKey.isEmpty() ? "unset" : "set")
        + " last=" + lastStatus;
  }

  /** 我的輸入 target; long-pressing 🌐 overrides it for this chat session. */
  private static String effectiveOutgoingTarget(EffectSettings s) {
    return targetOverride != null ? targetOverride : s.translateOutgoingTarget;
  }

  // ---- lifecycle ---------------------------------------------------------

  static void attach(Activity activity, EffectSettings newSettings) {
    settings = newSettings;
    chatActivity = new WeakReference<>(activity);
    refreshButton(activity);
  }

  static void updateSettings(Activity activity, EffectSettings newSettings) {
    settings = newSettings;
    if (chatActivity.get() == activity) refreshButton(activity);
  }

  static void detach(Activity activity) {
    cancelLongPress();
    removeTagged(activity, BUTTON_TAG);
    removeTagged(activity, CHIP_TAG);
    removeTagged(activity, UNDO_TAG);
    removeTagged(activity, INLINE_TAG);
    targetOverride = null;
    if (chatActivity.get() == activity) chatActivity = new WeakReference<>(null);
  }

  private static void refreshButton(Activity activity) {
    try {
      View decor = activity.getWindow().getDecorView();
      if (!(decor instanceof ViewGroup)) return;
      ViewGroup root = (ViewGroup) decor;
      View existing = root.findViewWithTag(BUTTON_TAG);
      if (!settings.translateEnabled) {
        if (existing != null) root.removeView(existing);
        removeTagged(activity, CHIP_TAG);
        removeTagged(activity, INLINE_TAG);
        return;
      }
      if (existing != null) {
        existing.bringToFront();
        return;
      }
      Button button = new Button(activity);
      button.setTag(BUTTON_TAG);
      button.setText("🌐");
      button.setTextSize(20);
      button.setAllCaps(false);
      GradientDrawable bg = new GradientDrawable();
      bg.setShape(GradientDrawable.OVAL);
      bg.setColor(ThemeColors.withAlpha(
          ThemeColors.resolve(activity, settings.materialYou).accent, 235));
      bg.setStroke(dp(activity, 1), Color.argb(120, 255, 255, 255));
      button.setBackground(bg);
      button.setElevation(dp(activity, 6));
      button.setContentDescription("AI 翻譯輸入內容");
      FrameLayout.LayoutParams params =
          new FrameLayout.LayoutParams(dp(activity, 52), dp(activity, 52));
      params.gravity = Gravity.BOTTOM | Gravity.END;
      params.setMargins(0, 0, dp(activity, 14), dp(activity, 104));
      button.setLayoutParams(params);
      button.setOnClickListener(view -> composeTranslate(activity));
      button.setOnLongClickListener(view -> {
        cycleTarget(activity);
        return true;
      });
      root.addView(button);
      button.bringToFront();
    } catch (Throwable t) {
      Log.w(TAG, "Translate button failed", t);
    }
  }

  private static void cycleTarget(Activity activity) {
    String current = effectiveOutgoingTarget(settings);
    String next = EffectSettings.TARGET_EN.equals(current)
        ? EffectSettings.TARGET_ZH_TW
        : EffectSettings.TARGET_ZH_TW.equals(current)
            ? EffectSettings.TARGET_JA
            : EffectSettings.TARGET_EN;
    targetOverride = next;
    toast(activity, "我的輸入翻譯成：" + EffectSettings.targetLabel(next) + "（本次聊天）");
  }

  private static void removeTagged(Activity activity, String tag) {
    try {
      View decor = activity.getWindow().peekDecorView();
      if (decor instanceof ViewGroup) {
        View view = ((ViewGroup) decor).findViewWithTag(tag);
        if (view != null) ((ViewGroup) decor).removeView(view);
      }
    } catch (Throwable ignored) {
      // window already gone
    }
  }

  // ---- compose translation ------------------------------------------------

  private static void composeTranslate(Activity activity) {
    if (busy) {
      toast(activity, "翻譯中，請稍候…");
      return;
    }
    EditText input = findInput(activity);
    if (input == null) {
      toast(activity, "找不到輸入框");
      return;
    }
    String draft = input.getText() == null ? "" : input.getText().toString();
    if (draft.trim().isEmpty()) {
      toast(activity, "先輸入要翻譯的文字，再點 🌐");
      return;
    }
    if (draft.length() > 4000) { toast(activity, "文字太長，先分段翻譯"); return; }
    String target = effectiveOutgoingTarget(settings);
    toast(activity, "翻譯成" + EffectSettings.targetLabel(target) + "中…");
    translate(activity, draft, target, translated -> {
      try {
        if (activity.isFinishing() || input.getText() == null
            || !draft.equals(input.getText().toString())) {
          toast(activity, "草稿已變更，未覆蓋翻譯結果"); return;
        }
        input.setText(translated);
        input.setSelection(translated.length());
        showUndoBar(activity, input, draft);
      } catch (Throwable t) {
        Log.w(TAG, "Translate replace draft failed", t);
      }
    });
  }

  /** The chat input: focused EditText, else the widest EditText in the bottom half. */
  private static EditText findInput(Activity activity) {
    View decor = activity.getWindow().peekDecorView();
    if (!(decor instanceof ViewGroup)) return null;
    List<EditText> inputs = new ArrayList<>();
    collectInputs((ViewGroup) decor, inputs, new int[1]);
    EditText best = null;
    int height = decor.getHeight();
    for (EditText input : inputs) {
      if (!input.isShown()) continue;
      if (input.isFocused()) return input;
      int[] location = new int[2];
      input.getLocationOnScreen(location);
      if (location[1] > height / 2
          && (best == null || input.getWidth() > best.getWidth())) {
        best = input;
      }
    }
    return best;
  }

  private static void collectInputs(ViewGroup group, List<EditText> out, int[] visited) {
    if (++visited[0] > 1200) return;
    for (int i = 0; i < group.getChildCount(); i++) {
      View child = group.getChildAt(i);
      if (child instanceof EditText) out.add((EditText) child);
      else if (child instanceof ViewGroup) collectInputs((ViewGroup) child, out, visited);
    }
  }

  /**
   * 0.9.5: chat input bounds in decor coordinates (the space touch events, the chip
   * and candidate rects already use). {@code expanded} widens it to the whole input
   * row — full decor width, so the ＋/mic/send buttons beside the field count too —
   * plus 12dp above/below, so a long-press anywhere on the draft row is excluded.
   * Returns null when no input is found (callers then apply no exclusion).
   */
  private static Rect inputRowBounds(Activity activity, boolean expanded) {
    try {
      EditText input = findInput(activity);
      View decor = activity.getWindow().peekDecorView();
      if (input == null || decor == null) return null;
      int[] inputLocation = new int[2];
      int[] decorLocation = new int[2];
      input.getLocationOnScreen(inputLocation);
      decor.getLocationOnScreen(decorLocation);
      int left = inputLocation[0] - decorLocation[0];
      int top = inputLocation[1] - decorLocation[1];
      Rect bounds = new Rect(left, top, left + input.getWidth(), top + input.getHeight());
      if (expanded) {
        bounds.left = 0;
        bounds.right = decor.getWidth();
        bounds.top -= dp(activity, 12);
        bounds.bottom += dp(activity, 12);
      }
      return bounds;
    } catch (Throwable ignored) {
      return null;
    }
  }

  private static boolean isInInputRow(Activity activity, float x, float y) {
    Rect bounds = inputRowBounds(activity, true);
    return bounds != null && bounds.contains((int) x, (int) y);
  }

  private static void showUndoBar(Activity activity, EditText input, String original) {
    try {
      View decor = activity.getWindow().getDecorView();
      if (!(decor instanceof ViewGroup)) return;
      ViewGroup root = (ViewGroup) decor;
      removeTagged(activity, UNDO_TAG);
      LinearLayout bar = new LinearLayout(activity);
      bar.setTag(UNDO_TAG);
      bar.setOrientation(LinearLayout.HORIZONTAL);
      bar.setGravity(Gravity.CENTER_VERTICAL);
      bar.setPadding(dp(activity, 16), dp(activity, 8), dp(activity, 8), dp(activity, 8));
      GradientDrawable bg = new GradientDrawable();
      bg.setCornerRadius(dp(activity, 999));
      bg.setColor(Color.argb(240, 40, 28, 36));
      bar.setBackground(bg);
      bar.setElevation(dp(activity, 8));
      TextView label = new TextView(activity);
      label.setText("已翻譯成" + EffectSettings.targetLabel(effectiveOutgoingTarget(settings)));
      label.setTextColor(Color.WHITE);
      label.setTextSize(14);
      bar.addView(label,
          new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
      Button undo = new Button(activity);
      undo.setText("復原原文");
      undo.setAllCaps(false);
      undo.setTextColor(Color.rgb(255, 183, 213));
      undo.setBackgroundColor(Color.TRANSPARENT);
      undo.setOnClickListener(view -> {
        input.setText(original);
        input.setSelection(original.length());
        removeTagged(activity, UNDO_TAG);
      });
      bar.addView(undo);
      FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
          FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
      params.gravity = Gravity.BOTTOM;
      params.setMargins(dp(activity, 16), 0, dp(activity, 16), dp(activity, 170));
      root.addView(bar, params);
      bar.bringToFront();
      HANDLER.postDelayed(() -> removeTagged(activity, UNDO_TAG), 6000);
    } catch (Throwable t) {
      Log.w(TAG, "Translate undo bar failed", t);
    }
  }

  // ---- long-press message translation -------------------------------------

  /** Observe-only: never consumes, so LINE's native long-press menu still appears. */
  static void onTouch(Activity activity, MotionEvent event, EffectSettings current) {
    if (current != null) settings = current;
    if (!settings.translateEnabled) return;
    switch (event.getActionMasked()) {
      case MotionEvent.ACTION_DOWN: {
        dismissInlineIfOutside(activity, event.getX(), event.getY());
        cancelLongPress();
        // 0.9.5: never chip on the draft/input row. No routing to composeTranslate
        // either — the 🌐 button already translates the draft, and a chip here would
        // fight LINE's native text-selection menu. Simply do not track this press.
        if (isInInputRow(activity, event.getX(), event.getY())) {
          downTracking = false;
          break;
        }
        downTime = event.getDownTime();
        downX = event.getX();
        downY = event.getY();
        downTracking = true;
        float x = downX;
        float y = downY;
        longPressRunnable = () -> {
          // Re-check the input row at fire time: the keyboard/layout may have moved
          // the input under the finger during the press.
          if (downTracking && !Animations.isSwipeDragging()
              && !isInInputRow(activity, x, y)
              && chatActivity.get() == activity && !activity.isFinishing()) {
            showTranslateChip(activity, x, y);
          }
        };
        HANDLER.postDelayed(longPressRunnable, LONG_PRESS_MS);
        break;
      }
      case MotionEvent.ACTION_MOVE: {
        int slop = ViewConfiguration.get(activity).getScaledTouchSlop();
        if (Math.abs(event.getX() - downX) > slop * 2
            || Math.abs(event.getY() - downY) > slop * 2) {
          downTracking = false;
          cancelLongPress();
          removeTagged(activity, INLINE_TAG); // scrolling dismisses inline translation
        }
        break;
      }
      case MotionEvent.ACTION_UP:
      case MotionEvent.ACTION_CANCEL:
      case MotionEvent.ACTION_POINTER_DOWN: {
        downTracking = false;
        cancelLongPress();
        break;
      }
      default:
        break;
    }
  }

  private static void cancelLongPress() {
    if (longPressRunnable != null) {
      HANDLER.removeCallbacks(longPressRunnable);
      longPressRunnable = null;
    }
  }

  private static void showTranslateChip(Activity activity, float x, float y) {
    if (isInInputRow(activity, x, y)) return; // 0.9.5: draft row, 🌐 handles it
    try {
      View decor = activity.getWindow().getDecorView();
      if (!(decor instanceof ViewGroup)) return;
      ViewGroup root = (ViewGroup) decor;
      removeTagged(activity, CHIP_TAG);
      removeTagged(activity, INLINE_TAG);
      Button chip = new Button(activity);
      chip.setTag(CHIP_TAG);
      chip.setText("🌐 AI翻譯");
      chip.setAllCaps(false);
      chip.setTextSize(15);
      chip.setTextColor(Color.WHITE);
      GradientDrawable bg = new GradientDrawable();
      bg.setCornerRadius(dp(activity, 999));
      bg.setColor(ThemeColors.withAlpha(
          ThemeColors.resolve(activity, settings.materialYou).accent, 245));
      chip.setBackground(bg);
      chip.setElevation(dp(activity, 8));
      int width = dp(activity, 132);
      int height = dp(activity, 48);
      FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width, height);
      params.leftMargin = clamp((int) x - width / 2, dp(activity, 8),
          Math.max(dp(activity, 8), root.getWidth() - width - dp(activity, 8)));
      params.topMargin = clamp((int) y - height - dp(activity, 64), dp(activity, 48),
          Math.max(dp(activity, 48), root.getHeight() - height - dp(activity, 120)));
      chip.setLayoutParams(params);
      chip.setOnClickListener(view -> {
        removeTagged(activity, CHIP_TAG);
        Candidate candidate = extractCandidateAt(activity, x, y);
        if (candidate == null || candidate.text.trim().isEmpty()) {
          lastStatus = "extract-failed";
          toast(activity, "抓不到這則訊息的文字（可能是貼圖／圖片）");
          return;
        }
        translateMessage(activity, candidate.text.trim(), new Rect(candidate.rect));
      });
      root.addView(chip);
      chip.bringToFront();
      HANDLER.postDelayed(() -> removeTagged(activity, CHIP_TAG), 5000);
    } catch (Throwable t) {
      Log.w(TAG, "Translate chip failed", t);
    }
  }

  private static void translateMessage(Activity activity, String original, Rect bubbleRect) {
    if (busy) {
      toast(activity, "翻譯中，請稍候…");
      return;
    }
    String target = settings.translateIncomingTarget;
    TextView body = showInlineTranslation(activity, bubbleRect, original, "翻譯中…", false);
    translate(activity, original, target,
        translated -> {
          if (body != null && body.isAttachedToWindow()) {
            body.setText(translated);
            View card = (View) body.getParent();
            card.setOnClickListener(view -> copy(activity, translated));
            card.setOnLongClickListener(view -> { copy(activity, original); return true; });
            repositionInline(activity, card, bubbleRect);
          }
        },
        () -> removeTagged(activity, INLINE_TAG));
  }

  /**
   * 0.9.1: translation merged under the message bubble instead of a dialog.
   * Overlay card aligned to the bubble bounds (same side/width), bubble-toned,
   * tap copies the translation, long-press copies the original, tap elsewhere
   * or scroll dismisses (see onTouch).
   */
  private static TextView showInlineTranslation(
      Activity activity, Rect bubbleRect, String original, String text, boolean ready) {
    try {
      View decor = activity.getWindow().getDecorView();
      if (!(decor instanceof ViewGroup)) return null;
      ViewGroup root = (ViewGroup) decor;
      removeTagged(activity, INLINE_TAG);
      ThemeColors theme = ThemeColors.resolve(activity, settings.materialYou);
      boolean own = bubbleRect.centerX() > root.getWidth() / 2;
      int fill = own
          ? ThemeColors.mix(theme.surface, theme.success, theme.dark ? 0.32f : 0.22f)
          : ThemeColors.mix(theme.surface, theme.surfaceVariant, 0.65f);
      LinearLayout card = new LinearLayout(activity);
      card.setTag(INLINE_TAG);
      card.setOrientation(LinearLayout.VERTICAL);
      card.setPadding(dp(activity, 14), dp(activity, 8), dp(activity, 14), dp(activity, 10));
      GradientDrawable bg = new GradientDrawable();
      bg.setColor(ThemeColors.withAlpha(fill, 248));
      // Squared top corners toward the bubble, rounded bottom: visually merged.
      float r = dp(activity, 18);
      bg.setCornerRadii(new float[] {dp(activity, 6), dp(activity, 6), dp(activity, 6),
          dp(activity, 6), r, r, r, r});
      bg.setStroke(Math.max(1, dp(activity, 1)), theme.glassEdge());
      card.setBackground(bg);
      card.setElevation(dp(activity, 6));
      LinearLayout header = new LinearLayout(activity);
      header.setOrientation(LinearLayout.HORIZONTAL);
      header.setGravity(Gravity.CENTER_VERTICAL);
      TextView label = new TextView(activity);
      label.setText("🌐 譯文");
      label.setTextSize(12);
      label.setTextColor(theme.accent);
      label.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
      header.addView(label,
          new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
      TextView hint = new TextView(activity);
      hint.setText("點按複製");
      hint.setTextSize(11);
      hint.setTextColor(theme.muted);
      header.addView(hint);
      TextView close = new TextView(activity);
      close.setText(" ✕");
      close.setTextSize(14);
      close.setTextColor(theme.muted);
      close.setPadding(dp(activity, 10), 0, 0, 0);
      close.setOnClickListener(view -> removeTagged(activity, INLINE_TAG));
      header.addView(close);
      card.addView(header);
      TextView body = new TextView(activity);
      body.setText(text);
      body.setTextSize(16);
      body.setTextColor(theme.title);
      body.setPadding(0, dp(activity, 3), 0, 0);
      card.addView(body);
      int width = clamp(bubbleRect.width() + dp(activity, 28),
          dp(activity, 150), Math.max(dp(activity, 150), root.getWidth() - dp(activity, 32)));
      FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
          width, FrameLayout.LayoutParams.WRAP_CONTENT);
      params.leftMargin = own
          ? clamp(bubbleRect.right + dp(activity, 14) - width, dp(activity, 8),
              Math.max(dp(activity, 8), root.getWidth() - width - dp(activity, 8)))
          : clamp(bubbleRect.left - dp(activity, 14), dp(activity, 8),
              Math.max(dp(activity, 8), root.getWidth() - width - dp(activity, 8)));
      // Measure first so the initial position already respects the keyboard/input
      // limit (no flash under the IME before the post-layout reposition runs).
      card.measure(
          View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
          View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
      params.topMargin =
          computeInlineTop(activity, root, bubbleRect, card.getMeasuredHeight());
      card.setLayoutParams(params);
      card.setAlpha(0f);
      card.setTranslationY(-dp(activity, 6));
      root.addView(card);
      card.bringToFront();
      card.animate().alpha(1f).translationY(0f).setDuration(200).start();
      card.post(() -> repositionInline(activity, card, bubbleRect));
      // Re-check once the IME show/hide animation has settled, in case the keyboard
      // was still moving when the card was placed.
      card.postDelayed(() -> {
        if (card.isAttachedToWindow()) repositionInline(activity, card, bubbleRect);
      }, 350);
      return body;
    } catch (Throwable t) {
      Log.w(TAG, "Translate inline failed", t);
      return null;
    }
  }

  /**
   * 0.9.5: lowest decor Y the inline card's bottom may reach — never under the
   * keyboard or the input row. Combines the IME inset (API 30+), the visible
   * display frame, and the input's top edge (minus an 8dp gap), taking the
   * highest (smallest) of them.
   */
  private static int visibleBottomLimit(Activity activity, View decor) {
    int limit = decor.getHeight();
    try {
      Rect visible = new Rect();
      decor.getWindowVisibleDisplayFrame(visible);
      int[] decorLocation = new int[2];
      decor.getLocationOnScreen(decorLocation);
      int visibleBottom = visible.bottom - decorLocation[1];
      if (visibleBottom <= 0 || visibleBottom > limit) visibleBottom = limit;
      limit = Math.min(limit, visibleBottom);
      if (Build.VERSION.SDK_INT >= 30) {
        WindowInsets insets = decor.getRootWindowInsets();
        if (insets != null) {
          int imeBottom = insets.getInsets(WindowInsets.Type.ime()).bottom;
          int keyboardTop = decor.getHeight() - imeBottom;
          // Apply the IME limit only when the decor actually spans behind the
          // keyboard (keyboard top at/below the visible bottom). If the window was
          // already resized above the IME, keyboardTop lands inside the visible
          // area and subtracting it again would double-count the keyboard.
          if (imeBottom > 0 && keyboardTop >= visibleBottom - dp(activity, 24)) {
            limit = Math.min(limit, keyboardTop);
          }
        }
      }
      Rect input = inputRowBounds(activity, false);
      if (input != null) limit = Math.min(limit, input.top - dp(activity, 8));
    } catch (Throwable ignored) {
      // fall back to the decor height computed so far
    }
    return limit;
  }

  /**
   * Card top for a bubble: directly under it when that fits above the
   * keyboard/input limit, flipped above the bubble when it does not. If neither
   * side fits the whole card, use the roomier side clamped so the bottom still
   * never crosses the limit (whenever the card fits the visible area at all).
   */
  private static int computeInlineTop(
      Activity activity, View decor, Rect bubbleRect, int cardHeight) {
    int minTop = dp(activity, 48);
    int limit = visibleBottomLimit(activity, decor);
    int below = bubbleRect.bottom + dp(activity, 3);
    if (cardHeight <= 0 || below + cardHeight <= limit) return below;
    int above = bubbleRect.top - cardHeight - dp(activity, 3);
    if (above >= minTop) return above;
    int spaceBelow = limit - below;
    int spaceAbove = bubbleRect.top - dp(activity, 3) - minTop;
    int top = spaceAbove > spaceBelow ? above : below;
    return clamp(top, minTop, Math.max(minTop, limit - cardHeight));
  }

  /** Keep the card under the bubble; flip above it if the keyboard/input is in the way. */
  private static void repositionInline(Activity activity, View card, Rect bubbleRect) {
    try {
      View decor = activity.getWindow().peekDecorView();
      if (!(decor instanceof ViewGroup) || card.getHeight() == 0) return;
      FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) card.getLayoutParams();
      int top = computeInlineTop(activity, decor, bubbleRect, card.getHeight());
      if (params.topMargin != top) {
        params.topMargin = top;
        card.setLayoutParams(params);
      }
    } catch (Throwable ignored) {
      // card already gone
    }
  }

  private static void dismissInlineIfOutside(Activity activity, float x, float y) {
    try {
      View decor = activity.getWindow().peekDecorView();
      if (!(decor instanceof ViewGroup)) return;
      View card = ((ViewGroup) decor).findViewWithTag(INLINE_TAG);
      if (card == null) return;
      int[] location = new int[2];
      card.getLocationOnScreen(location);
      int[] decorLocation = new int[2];
      decor.getLocationOnScreen(decorLocation);
      int left = location[0] - decorLocation[0];
      int top = location[1] - decorLocation[1];
      if (x < left || x > left + card.getWidth() || y < top || y > top + card.getHeight()) {
        removeTagged(activity, INLINE_TAG);
      }
    } catch (Throwable ignored) {
      // window gone
    }
  }

  private static void copy(Activity activity, String text) {
    try {
      ClipboardManager clipboard =
          (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
      if (clipboard != null) {
        clipboard.setPrimaryClip(ClipData.newPlainText("Sakura Always 翻譯", text));
        toast(activity, "已複製");
      }
    } catch (Throwable ignored) {
      // clipboard unavailable
    }
  }

  // ---- text extraction at a point ------------------------------------------
  // Compose chat exposes message text only via accessibility semantics; classic views
  // via TextView. Collect both (budgeted, like ChatFolders) and pick the smallest
  // text bounds containing the finger, else the nearest within 64dp.

  private static final class Candidate {
    final String text;
    final Rect rect;

    Candidate(String text, Rect rect) {
      this.text = text;
      this.rect = rect;
    }
  }

  private static Candidate extractCandidateAt(Activity activity, float x, float y) {
    try {
      View decor = activity.getWindow().getDecorView();
      if (!(decor instanceof ViewGroup)) return null;
      ViewGroup root = (ViewGroup) decor;
      int[] decorLocation = new int[2];
      decor.getLocationOnScreen(decorLocation);
      List<Candidate> candidates = new ArrayList<>();
      collectViewTexts(root, decorLocation, candidates, new int[1]);
      long deadline = System.nanoTime() + 60_000_000L;
      collectA11yTexts(root, decorLocation, candidates, new int[1], deadline);
      // 0.8.3: strictly the message bubble. Meta text (send time, date, 已讀,
      // sender name, counts) is filtered in isChromeText; among what remains we
      // prefer the largest sentence-like block containing/near the finger, not
      // the smallest bounds (that picked the timestamp beside the bubble).
      Candidate best = null;
      double bestScore = Double.NEGATIVE_INFINITY;
      Candidate nearest = null;
      double nearestScore = -1;
      // 0.9.5: anything overlapping the (unexpanded) input is the draft or a merged
      // container containing it, never the pressed bubble — drop it outright. A real
      // bubble above the input does not intersect the input bounds.
      Rect inputBounds = inputRowBounds(activity, false);
      java.util.Set<String> seen = new java.util.HashSet<>();
      for (Candidate candidate : candidates) {
        String text = candidate.text.trim();
        if (!seen.add(text)) continue;
        if (!isMessageText(text)) continue;
        Rect rect = candidate.rect;
        if (inputBounds != null && Rect.intersects(rect, inputBounds)) continue;
        if (rect.height() < dp(activity, 8)) continue;
        boolean contains = rect.contains((int) x, (int) y);
        // 0.8.4: short bubbles (嗨/早安) contain the finger — accept them
        // outright; sentence scoring only ranks competing candidates and
        // must never reject a touch-contained short message.
        double score = messageScore(text, rect)
            + (contains ? 1000.0 - Math.min((long) rect.width() * rect.height(), 200000) / 1000.0 : 0);
        if (contains) {
          if (score > bestScore) { bestScore = score; best = candidate; }
        } else {
          double dx = x < rect.left ? rect.left - x : x > rect.right ? x - rect.right : 0;
          double dy = y < rect.top ? rect.top - y : y > rect.bottom ? y - rect.bottom : 0;
          double distance = Math.hypot(dx, dy);
          if (distance <= dp(activity, 64)) {
            double nearScore = score - distance / Math.max(1, dp(activity, 8));
            if (nearScore > nearestScore) { nearestScore = nearScore; nearest = candidate; }
          }
        }
      }
      if (best != null) return best;
      if (nearest != null) return nearest;
      return null;
    } catch (Throwable t) {
      Log.w(TAG, "Translate extract failed", t);
      return null;
    }
  }

  /**
   * Meta/chrome text that is never the message bubble (0.8.3): send times
   * (上午/下午 HH:MM, HH:MM), dates, read receipts, counts and input hints.
   */
  private static boolean isChromeText(String text) {
    String t = text.trim();
    if (t.equals("🌐") || t.equals("🌐 AI翻譯") || t.startsWith("傳送訊息")) return true;
    if (t.equals("已讀") || t.equals("未讀") || t.equals("今天") || t.equals("昨天")) return true;
    if (t.matches("^(上午|下午|AM|PM)?\\s*\\d{1,2}:\\d{2}(:\\d{2})?$")) return true;
    if (t.matches("^\\d{1,2}:\\d{2}\\s*(AM|PM|上午|下午)?$")) return true;
    if (t.matches("^\\d{4}[/\\-.]\\d{1,2}[/\\-.]\\d{1,2}.*$")) return true;
    if (t.matches("^\\d{1,2}[/\\-.]\\d{1,2}([/\\-.]\\d{2,4})?$")) return true;
    if (t.matches("^\\d{1,2}月\\d{1,2}日.*$")) return true;
    if (t.matches("^(星期|週|周)[一二三四五六日天]$")) return true;
    if (t.matches("^[\\d,\\.\\s%+\\-]+$")) return true; // pure number / count
    if (t.matches("^已讀\\s*\\d*$") || t.matches("^\\d+\\s*已讀$")) return true;
    return false;
  }

  /** Sentence-like message text: enough letters/CJK, not meta, sane length. */
  private static boolean isMessageText(String text) {
    String t = text.trim();
    if (t.isEmpty() || t.length() > 2000) return false;
    if (isChromeText(t)) return false;
    int letters = 0;
    for (int i = 0; i < t.length(); i++) {
      char c = t.charAt(i);
      if (Character.isLetter(c)) letters++;
    }
    return letters >= 1;
  }

  /**
   * Bubble score: longer sentence-like text in a bubble-sized box wins over a
   * short sender name or label. Area is capped so a whole-screen container
   * (merged semantics) does not beat the actual bubble.
   */
  private static double messageScore(String text, Rect rect) {
    String t = text.trim();
    double score = Math.min(t.length(), 160) * 2.0;
    if (t.contains(" ") || t.contains("。") || t.contains("，") || t.contains(".")
        || t.contains("?") || t.contains("!") || t.contains("？") || t.contains("！")) {
      score += 24;
    }
    long area = (long) rect.width() * rect.height();
    score += Math.min(area / 4000.0, 30.0);
    if (t.length() <= 4) score -= 6; // short label; touch containment dominates
    return score;
  }

  private static void collectViewTexts(
      View view, int[] decorLocation, List<Candidate> out, int[] visited) {
    if (out.size() >= 400 || ++visited[0] > 1500) return;
    Object tag = view.getTag();
    if (BUTTON_TAG.equals(tag) || CHIP_TAG.equals(tag) || UNDO_TAG.equals(tag)
        || INLINE_TAG.equals(tag)) return;
    if (view instanceof TextView && !(view instanceof EditText) && view.isShown()) {
      CharSequence value = ((TextView) view).getText();
      if (value != null && !value.toString().trim().isEmpty()) {
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        out.add(new Candidate(value.toString(), new Rect(
            location[0] - decorLocation[0], location[1] - decorLocation[1],
            location[0] - decorLocation[0] + view.getWidth(),
            location[1] - decorLocation[1] + view.getHeight())));
      }
    }
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) {
        collectViewTexts(group.getChildAt(i), decorLocation, out, visited);
      }
    }
  }

  private static void collectA11yTexts(
      View view, int[] decorLocation, List<Candidate> out, int[] visited, long deadline) {
    if (out.size() >= 400 || ++visited[0] > 700 || System.nanoTime() > deadline) return;
    if (!view.isShown()) return;
    Object tag = view.getTag();
    if (BUTTON_TAG.equals(tag) || CHIP_TAG.equals(tag) || UNDO_TAG.equals(tag)
        || INLINE_TAG.equals(tag)) return;
    AccessibilityNodeInfo node = null;
    try {
      node = view.createAccessibilityNodeInfo();
      if (node != null) {
        addNodeCandidate(node, decorLocation, out);
        AccessibilityNodeProvider provider = view.getAccessibilityNodeProvider();
        if (provider != null) {
          collectVirtual(provider, node, decorLocation, out, visited, deadline, 0);
        }
      }
    } catch (Throwable ignored) {
      // semantics unavailable on this view
    } finally {
      recycle(node);
    }
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) {
        collectA11yTexts(group.getChildAt(i), decorLocation, out, visited, deadline);
      }
    }
  }

  private static void collectVirtual(
      AccessibilityNodeProvider provider, AccessibilityNodeInfo parent,
      int[] decorLocation, List<Candidate> out, int[] visited, long deadline, int depth) {
    if (depth > 24 || out.size() >= 400 || ++visited[0] > 1200
        || System.nanoTime() > deadline) {
      return;
    }
    for (int virtualId : childVirtualIds(parent)) {
      AccessibilityNodeInfo child = null;
      try {
        child = provider.createAccessibilityNodeInfo(virtualId);
      } catch (Throwable ignored) {
        // stale id during recomposition
      }
      if (child == null) continue;
      addNodeCandidate(child, decorLocation, out);
      collectVirtual(provider, child, decorLocation, out, visited, deadline, depth + 1);
      recycle(child);
    }
  }

  private static void addNodeCandidate(
      AccessibilityNodeInfo node, int[] decorLocation, List<Candidate> out) {
    // 0.9.5: editable semantics nodes are the draft (Compose text field), never a
    // message bubble. Children are still walked by the caller, so only this node's
    // own text is excluded.
    if (node.isEditable()) return;
    CharSequence value = node.getText();
    if (value == null || value.toString().trim().isEmpty()) return;
    Rect bounds = new Rect();
    node.getBoundsInScreen(bounds);
    bounds.offset(-decorLocation[0], -decorLocation[1]);
    if (bounds.width() <= 0 || bounds.height() <= 0) return;
    out.add(new Candidate(value.toString(), bounds));
  }

  private static Method getChildIdMethod;
  private static Field childNodeIdsField;
  private static boolean childIdTried;

  private static List<Integer> childVirtualIds(AccessibilityNodeInfo node) {
    try {
      int count = node.getChildCount();
      if (count <= 0) return Collections.emptyList();
      if (!childIdTried) {
        childIdTried = true;
        try {
          getChildIdMethod =
              AccessibilityNodeInfo.class.getDeclaredMethod("getChildId", int.class);
          getChildIdMethod.setAccessible(true);
        } catch (Throwable ignored) {
          try {
            childNodeIdsField = AccessibilityNodeInfo.class.getDeclaredField("mChildNodeIds");
            childNodeIdsField.setAccessible(true);
          } catch (Throwable ignored2) {
            // no reflection path; extraction falls back to view texts
          }
        }
      }
      List<Integer> ids = new ArrayList<>();
      if (getChildIdMethod != null) {
        for (int i = 0; i < count; i++) {
          ids.add((int) ((Long) getChildIdMethod.invoke(node, i) >> 32));
        }
      } else if (childNodeIdsField != null) {
        Object raw = childNodeIdsField.get(node);
        if (raw instanceof long[]) {
          for (long nodeId : (long[]) raw) ids.add((int) (nodeId >> 32));
        }
      }
      return ids;
    } catch (Throwable t) {
      return Collections.emptyList();
    }
  }

  private static void recycle(AccessibilityNodeInfo node) {
    if (node == null) return;
    try {
      node.recycle();
    } catch (Throwable ignored) {
      // deprecated no-op on newer APIs
    }
  }

  // ---- translation engines --------------------------------------------------

  private interface ResultCallback {
    void onResult(String translated);
  }

  private static void translate(
      Activity activity, String text, String target, ResultCallback callback) {
    translate(activity, text, target, callback, null);
  }

  /**
   * The ONLY network entry point. Callers are exactly two explicit taps:
   * the 🌐 compose button and the 🌐 AI翻譯 chip (long-press alone only
   * shows the chip; it extracts nothing and sends nothing). The guards here
   * are defense-in-depth so no future caller can auto-send: feature must be
   * enabled, one request at a time, bounded text length.
   */
  private static void translate(Activity activity, String text, String target,
      ResultCallback callback, Runnable onFailure) {
    EffectSettings s = settings;
    if (!s.translateEnabled || busy || text == null || text.trim().isEmpty()
        || text.length() > 4000) {
      if (onFailure != null) onFailure.run();
      if (text != null && text.length() > 4000) toast(activity, "文字太長，先分段翻譯");
      return;
    }
    busy = true;
    EXECUTOR.execute(() -> {
      String result = null;
      String failure = null;
      try {
        result = EffectSettings.ENGINE_LLM.equals(s.translateEngine)
            ? translateWithLlm(s, text, target)
            : translateWithGoogle(text, target);
        if (result == null || result.trim().isEmpty()) failure = "empty-result";
      } catch (Throwable t) {
        failure = t.getClass().getSimpleName();
      }
      String finalResult = result;
      String finalFailure = failure;
      HANDLER.post(() -> {
        busy = false;
        if (finalFailure == null) {
          lastStatus = "ok (" + s.translateEngine + " -> " + target + ")";
          if (!activity.isFinishing()) callback.onResult(finalResult.trim());
        } else {
          lastStatus = "fail " + finalFailure + " (" + s.translateEngine + ")";
          Log.w(TAG, "Translate failed: " + finalFailure);
          if (!activity.isFinishing()) {
            if (onFailure != null) onFailure.run();
            toast(activity, "翻譯失敗（" + finalFailure + "），請檢查網路"
                + (EffectSettings.ENGINE_LLM.equals(s.translateEngine)
                    ? "或 LLM 設定" : ""));
          }
        }
      });
    });
  }

  /** Free unofficial Google Translate endpoint; no key. Text is sent to Google. */
  private static String translateWithGoogle(String text, String target) throws Exception {
    String body = "client=gtx&sl=auto&tl=" + URLEncoder.encode(target, "UTF-8")
        + "&dt=t&q=" + URLEncoder.encode(text, "UTF-8");
    String response = httpPost(
        "https://translate.googleapis.com/translate_a/single",
        body, "application/x-www-form-urlencoded; charset=UTF-8", null);
    JSONArray root = new JSONArray(response);
    JSONArray segments = root.getJSONArray(0);
    StringBuilder out = new StringBuilder();
    for (int i = 0; i < segments.length(); i++) {
      JSONArray segment = segments.optJSONArray(i);
      if (segment != null && !segment.isNull(0)) out.append(segment.getString(0));
    }
    return out.toString();
  }

  /** OpenAI-compatible chat completions; fluent, natural phrasing for conversation. */
  private static String translateWithLlm(EffectSettings s, String text, String target)
      throws Exception {
    if (s.llmApiKey.isEmpty()) throw new IllegalStateException("no-api-key");
    String endpoint = s.llmEndpoint.isEmpty()
        ? "https://api.openai.com/v1/chat/completions" : s.llmEndpoint;
    if (!endpoint.startsWith("https://")) throw new IllegalStateException("endpoint-must-be-https");
    String model = s.llmModel.isEmpty() ? "gpt-4o-mini" : s.llmModel;
    JSONObject payload = new JSONObject();
    payload.put("model", model);
    JSONArray messages = new JSONArray();
    messages.put(new JSONObject()
        .put("role", "system")
        .put("content", "You are a translation engine for casual chat. Translate the user's "
            + "message into fluent, natural " + EffectSettings.targetLabel(target)
            + " as a native speaker would type it in a messaging app. Keep the tone, "
            + "emoji and line breaks. Output only the translation, no explanations."));
    messages.put(new JSONObject().put("role", "user").put("content", text));
    payload.put("messages", messages);
    String response = httpPost(endpoint, payload.toString(), "application/json; charset=UTF-8",
        "Bearer " + s.llmApiKey);
    return new JSONObject(response)
        .getJSONArray("choices").getJSONObject(0)
        .getJSONObject("message").getString("content");
  }

  private static String httpPost(String url, String body, String contentType, String auth)
      throws Exception {
    HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
    try {
      connection.setRequestMethod("POST");
      connection.setConnectTimeout(10_000);
      connection.setReadTimeout(20_000);
      connection.setDoOutput(true);
      connection.setRequestProperty("Content-Type", contentType);
      connection.setRequestProperty("User-Agent", "SakuraAlways/0.9.1");
      if (auth != null) connection.setRequestProperty("Authorization", auth);
      try (OutputStream out = connection.getOutputStream()) {
        out.write(body.getBytes(StandardCharsets.UTF_8));
      }
      int code = connection.getResponseCode();
      java.io.InputStream stream =
          code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
      StringBuilder response = new StringBuilder();
      if (stream != null) {
        try (BufferedReader reader =
            new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
          String line;
          while ((line = reader.readLine()) != null) {
            response.append(line);
            if (response.length() > 262144) throw new IllegalStateException("response-too-large");
          }
        }
      }
      if (code < 200 || code >= 300) {
        throw new IllegalStateException("http-" + code);
      }
      return response.toString();
    } finally {
      connection.disconnect();
    }
  }

  private static void toast(Activity activity, String message) {
    try {
      Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
    } catch (Throwable ignored) {
      // activity gone
    }
  }

  private static int clamp(int value, int min, int max) {
    return Math.max(min, Math.min(max, value));
  }

  private static int dp(Context context, int value) {
    return Math.round(value * context.getResources().getDisplayMetrics().density);
  }
}
