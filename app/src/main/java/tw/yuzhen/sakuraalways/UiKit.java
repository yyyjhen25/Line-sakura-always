package tw.yuzhen.sakuraalways;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Sakura moonlight design system in code: glass on the control layer only
 * (floating capsule tab bar, segmented controls, circular action button),
 * quiet opaque content underneath, and one hero per screen — the live
 * falling preview against deep plum night. Moon gold appears in exactly one
 * place here: the dot under the selected tab. No emoji anywhere: every icon
 * is vector-drawn on Canvas.
 *
 * <p>Type scale (sp): 30 display / 21 title / 16 headline / 15 body /
 * 13 label / 12 caption. Radii step down with hierarchy (hero 32, card 26,
 * sub-card 20, tile 18) instead of one radius on everything.
 */
final class UiKit {

  private UiKit() {}

  // ---- type scale ----
  static final int TEXT_DISPLAY = 24;
  static final int TEXT_TITLE = 22;
  static final int TEXT_HEADLINE = 17;
  static final int TEXT_BODY = 17;
  static final int TEXT_LABEL = 14;
  static final int TEXT_CAPTION = 12;

  // ---- shape (radius follows hierarchy, not one size for all) ----
  static final int RADIUS_HERO = 16;
  static final int RADIUS_CARD = 12;
  static final int RADIUS_SUBCARD = 12;
  static final int RADIUS_TILE = 10;

  static int dp(Context context, float value) {
    return Math.round(value * context.getResources().getDisplayMetrics().density);
  }

  /**
   * Press feedback (1.4.0 Motion tokens): quick scale-down, spring back on
   * the press token (response 0.22 / damping 0.62). Observe-only so clicks
   * and scrolling keep working.
   */
  static void pressable(View view, float pressedScale) {
    if ("press-anim".equals(view.getTag())) return;
    view.setTag("press-anim");
    view.setOnTouchListener((v, event) -> {
      switch (event.getActionMasked()) {
        case MotionEvent.ACTION_DOWN:
          float ps = Motion.pressScale(pressedScale);
          v.animate().scaleX(ps).scaleY(ps)
              .setDuration(Motion.PRESS_DOWN_MS).setInterpolator(Motion.snappy()).start();
          break;
        case MotionEvent.ACTION_UP:
        case MotionEvent.ACTION_CANCEL:
          v.animate().scaleX(1f).scaleY(1f)
              .setDuration(Motion.PRESS_UP_MS).setInterpolator(Motion.press()).start();
          break;
        default:
          break;
      }
      return false;
    });
  }

  /** Opaque rounded fill with an optional hairline stroke. */
  static GradientDrawable rounded(int fill, float radiusPx, int stroke, int strokePx) {
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(fill);
    bg.setCornerRadius(radiusPx);
    if (strokePx > 0) bg.setStroke(strokePx, stroke);
    return bg;
  }

  /** Two-stop diagonal gradient (hero cards, accent buttons). */
  static GradientDrawable gradient(int topLeft, int bottomRight, float radiusPx,
      int stroke, int strokePx) {
    GradientDrawable bg = new GradientDrawable(
        GradientDrawable.Orientation.TL_BR, new int[] {topLeft, bottomRight});
    bg.setCornerRadius(radiusPx);
    if (strokePx > 0) bg.setStroke(strokePx, stroke);
    return bg;
  }

  /** Rounded-rect outline so elevation casts a capsule/card shaped shadow. */
  static void capsuleOutline(View view, float radiusPx) {
    view.setOutlineProvider(new ViewOutlineProvider() {
      @Override public void getOutline(View v, Outline outline) {
        outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radiusPx);
      }
    });
    view.setClipToOutline(false);
  }

  /**
   * Liquid Glass, approximated optically in Canvas. Real liquid glass bends
   * light with an SVG displacement map, which Android cannot run; what
   * transfers is the optics, layered back to front:
   *
   * <ol>
   *   <li>a neutral, readable interior (three-stop vertical gradient, most
   *       opaque through the middle where labels sit);</li>
   *   <li>an inset glow along the bottom edge, as if light pooled there;</li>
   *   <li>a specular highlight hugging the top edge, brightest at centre;</li>
   *   <li>a rim whose brightness falls from top to bottom (edge highlight
   *       gradient instead of a flat hairline);</li>
   *   <li>a 1px prism fringe just inside the rim, dispersing petal pink at
   *       the top-left into moon gold at the bottom-right.</li>
   * </ol>
   *
   * Used only on floating controls, never on content cards.
   */
  static final class GlassDrawable extends Drawable {
    private final int topColor;
    private final int midColor;
    private final int bottomColor;
    private final int specularColor;
    private final int glowColor;
    private final int rimTopColor;
    private final int rimBottomColor;
    private final int prismPink;
    private final int prismGold;
    private final float radiusPx;
    private final float px;
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint prismPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint specularPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int alpha = 255;

    GlassDrawable(ThemeColors theme, float radiusPx, Context context) {
      this.radiusPx = radiusPx;
      this.px = Math.max(1f, dp(context, 1));
      int base = theme.glassFill;
      int baseAlpha = Color.alpha(base);
      // Neutral interior: light catches the top, the middle stays plain and
      // readable, the bottom deepens slightly toward the plum backdrop.
      this.topColor = ThemeColors.withAlpha(
          ThemeColors.mix(base, Color.WHITE, theme.dark ? 0.18f : 0.38f),
          Math.min(255, baseAlpha + 30));
      this.midColor = ThemeColors.withAlpha(base, Math.min(255, baseAlpha + 14));
      this.bottomColor = ThemeColors.withAlpha(
          ThemeColors.mix(base, theme.nightPlum, theme.dark ? 0.22f : 0.06f),
          Math.max(0, baseAlpha - 26));
      this.specularColor = theme.specular;
      this.glowColor = ThemeColors.withAlpha(
          ThemeColors.mix(Color.WHITE, theme.accent, 0.3f), theme.dark ? 64 : 88);
      this.rimTopColor = theme.dark
          ? Color.argb(150, 255, 255, 255) : Color.argb(235, 255, 255, 255);
      this.rimBottomColor = theme.dark
          ? Color.argb(52, 255, 255, 255) : Color.argb(110, 255, 255, 255);
      this.prismPink = ThemeColors.withAlpha(theme.accent, theme.dark ? 96 : 72);
      this.prismGold = ThemeColors.withAlpha(theme.moonGold, theme.dark ? 96 : 80);
      initPaints(context);
    }

    /** Accent-tinted glass (the circular 開啟 LINE button). */
    GlassDrawable(int accent, ThemeColors theme, float radiusPx, Context context) {
      this.radiusPx = radiusPx;
      this.px = Math.max(1f, dp(context, 1));
      this.topColor = ThemeColors.withAlpha(
          ThemeColors.mix(accent, Color.WHITE, 0.3f), 240);
      this.midColor = ThemeColors.withAlpha(accent, 234);
      this.bottomColor = ThemeColors.withAlpha(
          ThemeColors.mix(accent, theme.nightPlum, 0.18f), 228);
      this.specularColor = Color.argb(205, 255, 255, 255);
      this.glowColor = Color.argb(70, 255, 255, 255);
      this.rimTopColor = Color.argb(190, 255, 255, 255);
      this.rimBottomColor = Color.argb(80, 255, 255, 255);
      this.prismPink = ThemeColors.withAlpha(
          ThemeColors.mix(accent, Color.WHITE, 0.45f), 110);
      this.prismGold = ThemeColors.withAlpha(theme.moonGold, 100);
      initPaints(context);
    }

    private void initPaints(Context context) {
      rimPaint.setStyle(Paint.Style.STROKE);
      rimPaint.setStrokeWidth(px);
      prismPaint.setStyle(Paint.Style.STROKE);
      prismPaint.setStrokeWidth(px);
      specularPaint.setStyle(Paint.Style.STROKE);
      specularPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override public void draw(Canvas canvas) {
      Rect bounds = getBounds();
      if (bounds.width() <= 0 || bounds.height() <= 0) return;
      float inset = px / 2f;
      RectF rect = new RectF(bounds.left + inset, bounds.top + inset,
          bounds.right - inset, bounds.bottom - inset);

      // 1. Neutral interior.
      fillPaint.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
          new int[] {topColor, midColor, bottomColor},
          new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
      fillPaint.setAlpha(alpha);
      canvas.drawRoundRect(rect, radiusPx, radiusPx, fillPaint);

      // Shared arc geometry: highlights hug the edges, fading to the sides.
      float arcInsetX = Math.min(radiusPx * 0.55f, rect.width() * 0.16f) * 0.35f;

      // 2. Inset bottom glow: soft light pooled along the lower edge.
      float glowInset = px * 2.2f;
      RectF glowRect = new RectF(rect.left + arcInsetX, rect.top + glowInset,
          rect.right - arcInsetX, rect.bottom - glowInset);
      specularPaint.setStrokeWidth(px * 2.6f);
      specularPaint.setShader(new LinearGradient(glowRect.left, 0, glowRect.right, 0,
          new int[] {Color.TRANSPARENT, glowColor, Color.TRANSPARENT},
          new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
      specularPaint.setAlpha(alpha);
      canvas.drawArc(glowRect, 0f, 180f, false, specularPaint);

      // 3. Specular top highlight, brightest at the top-centre.
      RectF specRect = new RectF(rect.left + arcInsetX, rect.top + inset,
          rect.right - arcInsetX, rect.bottom - inset);
      specularPaint.setStrokeWidth(px * 1.4f);
      specularPaint.setShader(new LinearGradient(specRect.left, 0, specRect.right, 0,
          new int[] {Color.TRANSPARENT, specularColor, Color.TRANSPARENT},
          new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
      specularPaint.setAlpha(alpha);
      canvas.drawArc(specRect, 180f, 180f, false, specularPaint);

      // 4. Prism fringe: 1px inside the rim, pink dispersing into gold
      // along the diagonal, clear through the middle.
      RectF prismRect = new RectF(rect.left + px, rect.top + px,
          rect.right - px, rect.bottom - px);
      prismPaint.setShader(new LinearGradient(
          prismRect.left, prismRect.top, prismRect.right, prismRect.bottom,
          new int[] {prismPink, Color.TRANSPARENT, prismGold},
          new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
      prismPaint.setAlpha(alpha);
      canvas.drawRoundRect(prismRect, Math.max(0f, radiusPx - px),
          Math.max(0f, radiusPx - px), prismPaint);

      // 5. Rim: edge highlight gradient, bright at top, quiet at bottom.
      rimPaint.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
          rimTopColor, rimBottomColor, Shader.TileMode.CLAMP));
      rimPaint.setAlpha(alpha);
      canvas.drawRoundRect(rect, radiusPx, radiusPx, rimPaint);
    }

    @Override public void setAlpha(int alpha) {
      this.alpha = alpha;
      invalidateSelf();
    }

    @Override public void setColorFilter(ColorFilter colorFilter) {
      fillPaint.setColorFilter(colorFilter);
      invalidateSelf();
    }

    @Override public int getOpacity() {
      return PixelFormat.TRANSLUCENT;
    }

    @Override public void getOutline(Outline outline) {
      Rect bounds = getBounds();
      outline.setRoundRect(bounds, radiusPx);
    }
  }

  // ---- vector icons (Canvas-drawn, no emoji) --------------------------------

  static final int ICON_HOME = 1;
  static final int ICON_EFFECT = 2;
  static final int ICON_FOLDER = 3;
  static final int ICON_MORE = 5;
  static final int ICON_CHAT = 6;
  static final int ICON_ANIMATION = 7;
  static final int ICON_PALETTE = 8;
  static final int ICON_PULSE = 9;
  static final int ICON_BOOK = 10;
  static final int ICON_RESET = 11;
  static final int ICON_CHEVRON_LEFT = 12;
  static final int ICON_CHEVRON_RIGHT = 13;
  static final int ICON_CHECK = 14;
  static final int ICON_LOCK = 15;
  static final int ICON_SPARKLE = 16;
  static final int ICON_MOON = 17;
  /** Effect picker icons: ICON_EFFECT_BASE + effect id (0..18). */
  static final int ICON_EFFECT_BASE = 100;

  /** A single vector icon, stroked/filled in one tint colour. */
  static final class IconView extends View {
    private final int kind;
    private int color;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

    IconView(Context context, int kind, int color) {
      super(context);
      this.kind = kind;
      this.color = color;
      stroke.setStyle(Paint.Style.STROKE);
      stroke.setStrokeCap(Paint.Cap.ROUND);
      stroke.setStrokeJoin(Paint.Join.ROUND);
      fill.setStyle(Paint.Style.FILL);
      setClickable(false);
      setFocusable(false);
    }

    void setColor(int color) {
      this.color = color;
      invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
      super.onDraw(canvas);
      float w = getWidth();
      float h = getHeight();
      if (w <= 0 || h <= 0) return;
      float cx = w / 2f;
      float cy = h / 2f;
      float r = Math.min(w, h) / 2f * 0.84f;
      stroke.setColor(color);
      stroke.setStrokeWidth(Math.max(1.3f, r * 0.125f));
      fill.setColor(color);
      if (kind >= ICON_EFFECT_BASE) {
        drawEffect(canvas, kind - ICON_EFFECT_BASE, cx, cy, r);
        return;
      }
      switch (kind) {
        case ICON_HOME: {
          Path p = new Path();
          p.moveTo(cx - r, cy - r * 0.08f);
          p.lineTo(cx, cy - r);
          p.lineTo(cx + r, cy - r * 0.08f);
          p.moveTo(cx - r * 0.72f, cy - r * 0.34f);
          p.lineTo(cx - r * 0.72f, cy + r * 0.92f);
          p.lineTo(cx + r * 0.72f, cy + r * 0.92f);
          p.lineTo(cx + r * 0.72f, cy - r * 0.34f);
          canvas.drawPath(p, stroke);
          canvas.drawRoundRect(cx - r * 0.22f, cy + r * 0.28f,
              cx + r * 0.22f, cy + r * 0.92f, r * 0.16f, r * 0.16f, stroke);
          break;
        }
        case ICON_EFFECT:
          drawPetals(canvas, cx, cy, r, 210);
          fill.setAlpha(255);
          canvas.drawCircle(cx, cy, r * 0.16f, fill);
          break;
        case ICON_FOLDER: {
          Path p = new Path();
          p.moveTo(cx - r, cy + r * 0.78f);
          p.lineTo(cx - r, cy - r * 0.62f);
          p.lineTo(cx - r * 0.28f, cy - r * 0.62f);
          p.lineTo(cx - r * 0.05f, cy - r * 0.3f);
          p.lineTo(cx + r, cy - r * 0.3f);
          p.lineTo(cx + r, cy + r * 0.78f);
          p.close();
          canvas.drawPath(p, stroke);
          break;
        }
        case ICON_MORE: {
          float s = r * 0.78f;
          float gap = r * 0.24f;
          float rad = r * 0.26f;
          canvas.drawRoundRect(cx - s - gap / 2, cy - s - gap / 2,
              cx - gap / 2, cy - gap / 2, rad, rad, fill);
          canvas.drawRoundRect(cx + gap / 2, cy - s - gap / 2,
              cx + s + gap / 2, cy - gap / 2, rad, rad, fill);
          canvas.drawRoundRect(cx - s - gap / 2, cy + gap / 2,
              cx - gap / 2, cy + s + gap / 2, rad, rad, fill);
          canvas.drawRoundRect(cx + gap / 2, cy + gap / 2,
              cx + s + gap / 2, cy + s + gap / 2, rad, rad, fill);
          break;
        }
        case ICON_CHAT: {
          RectF bubble = new RectF(cx - r, cy - r * 0.82f, cx + r, cy + r * 0.55f);
          canvas.drawRoundRect(bubble, r * 0.5f, r * 0.5f, stroke);
          Path tail = new Path();
          tail.moveTo(cx - r * 0.45f, cy + r * 0.55f);
          tail.lineTo(cx - r * 0.5f, cy + r);
          tail.lineTo(cx - r * 0.02f, cy + r * 0.55f);
          canvas.drawPath(tail, stroke);
          fill.setAlpha(255);
          canvas.drawCircle(cx - r * 0.42f, cy - r * 0.14f, r * 0.11f, fill);
          canvas.drawCircle(cx, cy - r * 0.14f, r * 0.11f, fill);
          canvas.drawCircle(cx + r * 0.42f, cy - r * 0.14f, r * 0.11f, fill);
          break;
        }
        case ICON_ANIMATION: {
          canvas.drawRoundRect(cx - r, cy - r * 0.8f, cx + r, cy + r * 0.8f,
              r * 0.42f, r * 0.42f, stroke);
          Path play = new Path();
          play.moveTo(cx - r * 0.28f, cy - r * 0.42f);
          play.lineTo(cx + r * 0.48f, cy);
          play.lineTo(cx - r * 0.28f, cy + r * 0.42f);
          play.close();
          canvas.drawPath(play, fill);
          break;
        }
        case ICON_PALETTE:
          canvas.drawCircle(cx, cy, r * 0.94f, stroke);
          canvas.drawCircle(cx - r * 0.42f, cy - r * 0.34f, r * 0.16f, fill);
          canvas.drawCircle(cx + r * 0.1f, cy - r * 0.52f, r * 0.16f, fill);
          canvas.drawCircle(cx + r * 0.5f, cy - r * 0.05f, r * 0.16f, fill);
          canvas.drawCircle(cx - r * 0.3f, cy + r * 0.38f, r * 0.16f, fill);
          break;
        case ICON_PULSE: {
          Path p = new Path();
          p.moveTo(cx - r, cy);
          p.lineTo(cx - r * 0.42f, cy);
          p.lineTo(cx - r * 0.18f, cy - r * 0.66f);
          p.lineTo(cx + r * 0.14f, cy + r * 0.66f);
          p.lineTo(cx + r * 0.34f, cy);
          p.lineTo(cx + r, cy);
          canvas.drawPath(p, stroke);
          break;
        }
        case ICON_BOOK: {
          Path p = new Path();
          p.moveTo(cx, cy - r * 0.72f);
          p.cubicTo(cx - r * 0.4f, cy - r, cx - r * 0.8f, cy - r * 0.92f,
              cx - r, cy - r * 0.8f);
          p.lineTo(cx - r, cy + r * 0.8f);
          p.cubicTo(cx - r * 0.7f, cy + r * 0.6f, cx - r * 0.35f, cy + r * 0.62f,
              cx, cy + r * 0.86f);
          p.cubicTo(cx + r * 0.35f, cy + r * 0.62f, cx + r * 0.7f, cy + r * 0.6f,
              cx + r, cy + r * 0.8f);
          p.lineTo(cx + r, cy - r * 0.8f);
          p.cubicTo(cx + r * 0.8f, cy - r * 0.92f, cx + r * 0.4f, cy - r,
              cx, cy - r * 0.72f);
          canvas.drawPath(p, stroke);
          canvas.drawLine(cx, cy - r * 0.72f, cx, cy + r * 0.86f, stroke);
          break;
        }
        case ICON_RESET: {
          RectF arc = new RectF(cx - r * 0.86f, cy - r * 0.86f,
              cx + r * 0.86f, cy + r * 0.86f);
          canvas.drawArc(arc, -40f, 300f, false, stroke);
          Path head = new Path();
          head.moveTo(cx + r * 0.86f, cy - r * 0.95f);
          head.lineTo(cx + r * 0.98f, cy - r * 0.38f);
          head.lineTo(cx + r * 0.42f, cy - r * 0.5f);
          head.close();
          canvas.drawPath(head, fill);
          break;
        }
        case ICON_CHEVRON_LEFT: {
          Path p = new Path();
          p.moveTo(cx + r * 0.38f, cy - r * 0.72f);
          p.lineTo(cx - r * 0.38f, cy);
          p.lineTo(cx + r * 0.38f, cy + r * 0.72f);
          canvas.drawPath(p, stroke);
          break;
        }
        case ICON_CHEVRON_RIGHT: {
          Path p = new Path();
          p.moveTo(cx - r * 0.38f, cy - r * 0.72f);
          p.lineTo(cx + r * 0.38f, cy);
          p.lineTo(cx - r * 0.38f, cy + r * 0.72f);
          canvas.drawPath(p, stroke);
          break;
        }
        case ICON_CHECK: {
          Path p = new Path();
          p.moveTo(cx - r * 0.78f, cy + r * 0.05f);
          p.lineTo(cx - r * 0.24f, cy + r * 0.62f);
          p.lineTo(cx + r * 0.82f, cy - r * 0.62f);
          canvas.drawPath(p, stroke);
          break;
        }
        case ICON_LOCK:
          canvas.drawRoundRect(cx - r * 0.72f, cy - r * 0.12f,
              cx + r * 0.72f, cy + r * 0.88f, r * 0.28f, r * 0.28f, stroke);
          canvas.drawArc(cx - r * 0.46f, cy - r * 0.92f,
              cx + r * 0.46f, cy + r * 0.24f, 180f, 180f, false, stroke);
          canvas.drawCircle(cx, cy + r * 0.38f, r * 0.13f, fill);
          break;
        case ICON_MOON: {
          // Crescent: outer disc minus an offset disc (even-odd fill).
          Path crescent = new Path();
          crescent.setFillType(Path.FillType.EVEN_ODD);
          crescent.addCircle(cx, cy, r * 0.94f, Path.Direction.CW);
          crescent.addCircle(cx + r * 0.42f, cy - r * 0.3f, r * 0.8f, Path.Direction.CW);
          canvas.drawPath(crescent, fill);
          break;
        }
        case ICON_SPARKLE:
        default: {
          Path p = new Path();
          p.moveTo(cx, cy - r);
          p.quadTo(cx + r * 0.16f, cy - r * 0.16f, cx + r, cy);
          p.quadTo(cx + r * 0.16f, cy + r * 0.16f, cx, cy + r);
          p.quadTo(cx - r * 0.16f, cy + r * 0.16f, cx - r, cy);
          p.quadTo(cx - r * 0.16f, cy - r * 0.16f, cx, cy - r);
          canvas.drawPath(p, fill);
          break;
        }
      }
    }

    private void drawPetals(Canvas canvas, float cx, float cy, float r, int alpha) {
      // 1.3.0: five V-notch petals (same shape as the falling effect), not ovals.
      fill.setAlpha(alpha);
      for (int i = 0; i < 5; i++) {
        canvas.save();
        canvas.rotate(i * 72f, cx, cy);
        canvas.translate(cx, cy);
        canvas.scale(r * 0.52f, r * 0.52f);
        canvas.translate(0f, -0.98f);
        canvas.drawPath(PETAL_GLYPH, fill);
        canvas.restore();
      }
      fill.setAlpha(255);
    }

    private static final android.graphics.Path PETAL_GLYPH = buildPetalGlyph();

    private static android.graphics.Path buildPetalGlyph() {
      android.graphics.Path path = new android.graphics.Path();
      path.moveTo(0f, -0.60f);
      path.cubicTo(-0.16f, -0.92f, -0.58f, -0.90f, -0.68f, -0.46f);
      path.cubicTo(-0.78f, 0.02f, -0.46f, 0.60f, 0f, 0.98f);
      path.cubicTo(0.46f, 0.60f, 0.78f, 0.02f, 0.68f, -0.46f);
      path.cubicTo(0.58f, -0.90f, 0.16f, -0.92f, 0f, -0.60f);
      path.close();
      return path;
    }

    /** Picker glyphs for effect ids 0..18 (see MainActivity.EFFECT_LABELS). */
    private void drawEffect(Canvas canvas, int id, float cx, float cy, float r) {
      switch (id) {
        case 0: // sakura
          drawPetals(canvas, cx, cy, r, 225);
          fill.setAlpha(255);
          canvas.drawCircle(cx, cy, r * 0.15f, fill);
          break;
        case 1: // snow
          for (int i = 0; i < 6; i++) {
            canvas.save();
            canvas.rotate(i * 60f, cx, cy);
            canvas.drawLine(cx, cy, cx, cy - r, stroke);
            canvas.drawLine(cx, cy - r * 0.62f, cx - r * 0.3f, cy - r * 0.9f, stroke);
            canvas.drawLine(cx, cy - r * 0.62f, cx + r * 0.3f, cy - r * 0.9f, stroke);
            canvas.restore();
          }
          break;
        case 2: { // maple: stylised pointed leaf
          Path p = new Path();
          float[][] pts = {
              {0f, -1f}, {0.2f, -0.52f}, {0.66f, -0.78f}, {0.5f, -0.3f},
              {0.98f, -0.18f}, {0.58f, 0.08f}, {0.78f, 0.52f}, {0.3f, 0.36f},
              {0.14f, 0.78f}, {0.05f, 0.42f}, {-0.05f, 0.42f}, {-0.14f, 0.78f},
              {-0.3f, 0.36f}, {-0.78f, 0.52f}, {-0.58f, 0.08f}, {-0.98f, -0.18f},
              {-0.5f, -0.3f}, {-0.66f, -0.78f}, {-0.2f, -0.52f}};
          p.moveTo(cx + pts[0][0] * r, cy + pts[0][1] * r);
          for (int i = 1; i < pts.length; i++) {
            p.lineTo(cx + pts[i][0] * r, cy + pts[i][1] * r);
          }
          p.close();
          canvas.drawPath(p, fill);
          canvas.drawLine(cx, cy + r * 0.42f, cx, cy + r, stroke);
          break;
        }
        case 3: // rain: cloud + slanted streaks
          canvas.drawArc(cx - r * 0.92f, cy - r * 0.98f,
              cx + r * 0.28f, cy + r * 0.22f, 180f, 180f, false, stroke);
          canvas.drawArc(cx - r * 0.18f, cy - r * 0.78f,
              cx + r * 0.92f, cy + r * 0.22f, 270f, 180f, false, stroke);
          canvas.drawLine(cx - r * 0.92f, cy - r * 0.38f, cx - r * 0.92f, cy - r * 0.1f, stroke);
          for (int i = -1; i <= 1; i++) {
            float x = cx + i * r * 0.55f;
            canvas.drawLine(x + r * 0.14f, cy + r * 0.34f, x - r * 0.14f, cy + r * 0.92f, stroke);
          }
          break;
        case 4: // off
          canvas.drawCircle(cx, cy, r * 0.92f, stroke);
          canvas.drawLine(cx - r * 0.65f, cy + r * 0.65f, cx + r * 0.65f, cy - r * 0.65f, stroke);
          break;
        case 5: { // heart
          Path p = new Path();
          p.moveTo(cx, cy + r * 0.88f);
          p.cubicTo(cx - r * 1.15f, cy + r * 0.05f, cx - r * 0.72f, cy - r * 0.92f,
              cx, cy - r * 0.34f);
          p.cubicTo(cx + r * 0.72f, cy - r * 0.92f, cx + r * 1.15f, cy + r * 0.05f,
              cx, cy + r * 0.88f);
          canvas.drawPath(p, fill);
          break;
        }
        case 6: { // star
          Path p = new Path();
          for (int i = 0; i < 10; i++) {
            double angle = -Math.PI / 2 + i * Math.PI / 5;
            float rad = (i % 2 == 0) ? r : r * 0.46f;
            float x = cx + (float) Math.cos(angle) * rad;
            float y = cy + (float) Math.sin(angle) * rad;
            if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
          }
          p.close();
          canvas.drawPath(p, fill);
          break;
        }
        case 7: // bubbles
          canvas.drawCircle(cx - r * 0.34f, cy + r * 0.3f, r * 0.58f, stroke);
          canvas.drawCircle(cx + r * 0.48f, cy - r * 0.42f, r * 0.42f, stroke);
          canvas.drawCircle(cx + r * 0.62f, cy + r * 0.62f, r * 0.26f, stroke);
          canvas.drawCircle(cx - r * 0.54f, cy + r * 0.1f, r * 0.09f, fill);
          break;
        case 8: // firefly: glow, body, wings
          fill.setAlpha(70);
          canvas.drawCircle(cx, cy + r * 0.28f, r * 0.72f, fill);
          fill.setAlpha(255);
          canvas.drawOval(cx - r * 0.3f, cy - r * 0.18f,
              cx + r * 0.3f, cy + r * 0.82f, fill);
          canvas.drawCircle(cx, cy - r * 0.42f, r * 0.26f, fill);
          canvas.drawArc(cx - r, cy - r * 0.72f, cx - r * 0.08f, cy + r * 0.3f,
              150f, 160f, false, stroke);
          canvas.drawArc(cx + r * 0.08f, cy - r * 0.72f, cx + r, cy + r * 0.3f,
              230f, 160f, false, stroke);
          break;
        case 9: { // ginkgo fan with centre notch
          Path p = new Path();
          p.moveTo(cx, cy + r * 0.55f);
          p.cubicTo(cx - r * 1.05f, cy + r * 0.1f, cx - r * 0.95f, cy - r * 0.95f,
              cx - r * 0.12f, cy - r * 0.72f);
          p.lineTo(cx, cy - r * 0.3f);
          p.lineTo(cx + r * 0.12f, cy - r * 0.72f);
          p.cubicTo(cx + r * 0.95f, cy - r * 0.95f, cx + r * 1.05f, cy + r * 0.1f,
              cx, cy + r * 0.55f);
          canvas.drawPath(p, fill);
          canvas.drawLine(cx, cy + r * 0.55f, cx, cy + r, stroke);
          break;
        }
        case 11: // meteor: head + diagonal tail
          stroke.setStrokeWidth(Math.max(1.3f, r * 0.14f));
          canvas.drawLine(cx + r * 0.95f, cy - r * 0.95f, cx - r * 0.42f, cy + r * 0.42f, stroke);
          fill.setAlpha(90);
          canvas.drawCircle(cx - r * 0.52f, cy + r * 0.52f, r * 0.34f, fill);
          fill.setAlpha(255);
          canvas.drawCircle(cx - r * 0.52f, cy + r * 0.52f, r * 0.2f, fill);
          break;
        case 12: { // starfield: scattered dots + one sparkle
          float[][] dots = {
              {-0.72f, -0.55f, 0.1f}, {-0.2f, -0.82f, 0.08f}, {0.55f, -0.68f, 0.11f},
              {-0.82f, 0.28f, 0.08f}, {0.78f, 0.05f, 0.09f}, {-0.35f, 0.72f, 0.1f},
              {0.42f, 0.78f, 0.08f}, {0.05f, 0.32f, 0.07f}};
          for (float[] d : dots) {
            canvas.drawCircle(cx + d[0] * r, cy + d[1] * r, d[2] * r, fill);
          }
          Path sp = new Path();
          float sx = cx + r * 0.18f, sy = cy - r * 0.18f, sr = r * 0.42f;
          sp.moveTo(sx, sy - sr);
          sp.quadTo(sx + sr * 0.16f, sy - sr * 0.16f, sx + sr, sy);
          sp.quadTo(sx + sr * 0.16f, sy + sr * 0.16f, sx, sy + sr);
          sp.quadTo(sx - sr * 0.16f, sy + sr * 0.16f, sx - sr, sy);
          sp.quadTo(sx - sr * 0.16f, sy - sr * 0.16f, sx, sy - sr);
          canvas.drawPath(sp, fill);
          break;
        }
        case 13: // sun: rays + warm core (no face)
          for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            canvas.drawLine(cx + (float) Math.cos(a) * r * 0.58f,
                cy + (float) Math.sin(a) * r * 0.58f,
                cx + (float) Math.cos(a) * r * 0.95f,
                cy + (float) Math.sin(a) * r * 0.95f, stroke);
          }
          canvas.drawCircle(cx, cy, r * 0.42f, fill);
          break;
        case 14: { // wind leaves: gust lines + leaf
          canvas.drawLine(cx - r, cy - r * 0.45f, cx + r * 0.35f, cy - r * 0.45f, stroke);
          canvas.drawArc(cx + r * 0.05f, cy - r * 0.75f, cx + r * 0.65f, cy - r * 0.15f,
              270f, 180f, false, stroke);
          canvas.drawLine(cx - r, cy + r * 0.05f, cx + r * 0.1f, cy + r * 0.05f, stroke);
          Path leaf = new Path();
          leaf.moveTo(cx + r * 0.25f, cy + r * 0.85f);
          leaf.cubicTo(cx - r * 0.15f, cy + r * 0.45f, cx + r * 0.35f, cy + r * 0.1f,
              cx + r * 0.85f, cy + r * 0.25f);
          leaf.cubicTo(cx + r * 0.8f, cy + r * 0.75f, cx + r * 0.55f, cy + r * 0.9f,
              cx + r * 0.25f, cy + r * 0.85f);
          canvas.drawPath(leaf, fill);
          break;
        }
        case 15: // cloud wisps
          canvas.drawArc(cx - r * 0.95f, cy - r * 0.55f, cx + r * 0.15f, cy + r * 0.45f,
              180f, 180f, false, stroke);
          canvas.drawArc(cx - r * 0.25f, cy - r * 0.85f, cx + r * 0.95f, cy + r * 0.45f,
              270f, 180f, false, stroke);
          canvas.drawLine(cx - r * 0.95f, cy - r * 0.05f, cx - r * 0.95f, cy + r * 0.3f, stroke);
          canvas.drawLine(cx - r * 0.7f, cy + r * 0.62f, cx + r * 0.75f, cy + r * 0.62f, stroke);
          canvas.drawLine(cx - r * 0.35f, cy + r * 0.92f, cx + r * 0.45f, cy + r * 0.92f, stroke);
          break;
        case 16: { // thunder: cloud + bolt
          canvas.drawArc(cx - r * 0.92f, cy - r * 0.95f, cx + r * 0.28f, cy + r * 0.2f,
              180f, 180f, false, stroke);
          canvas.drawArc(cx - r * 0.18f, cy - r * 0.75f, cx + r * 0.92f, cy + r * 0.2f,
              270f, 180f, false, stroke);
          Path bolt = new Path();
          bolt.moveTo(cx + r * 0.18f, cy + r * 0.05f);
          bolt.lineTo(cx - r * 0.28f, cy + r * 0.62f);
          bolt.lineTo(cx + r * 0.02f, cy + r * 0.62f);
          bolt.lineTo(cx - r * 0.18f, cy + r);
          bolt.lineTo(cx + r * 0.42f, cy + r * 0.42f);
          bolt.lineTo(cx + r * 0.1f, cy + r * 0.42f);
          bolt.close();
          canvas.drawPath(bolt, fill);
          break;
        }
        case 17: // fog bands
          canvas.drawLine(cx - r * 0.85f, cy - r * 0.55f, cx + r * 0.85f, cy - r * 0.55f, stroke);
          canvas.drawLine(cx - r, cy - r * 0.12f, cx + r * 0.65f, cy - r * 0.12f, stroke);
          canvas.drawLine(cx - r * 0.6f, cy + r * 0.3f, cx + r, cy + r * 0.3f, stroke);
          canvas.drawLine(cx - r * 0.85f, cy + r * 0.72f, cx + r * 0.55f, cy + r * 0.72f, stroke);
          break;
        case 18: // rainbow arcs
          for (int i = 0; i < 3; i++) {
            float rr = r * (0.95f - i * 0.26f);
            canvas.drawArc(cx - rr, cy - rr * 0.72f, cx + rr, cy + rr * 0.72f,
                180f, 180f, false, stroke);
          }
          canvas.drawCircle(cx - r * 0.72f, cy + r * 0.42f, r * 0.1f, fill);
          canvas.drawCircle(cx + r * 0.72f, cy + r * 0.42f, r * 0.1f, fill);
          break;
        case 10: // confetti
        default: {
          float[][] pieces = {
              {-0.62f, -0.62f, 28f}, {0.05f, -0.78f, -18f}, {0.68f, -0.45f, 42f},
              {-0.45f, 0.05f, -32f}, {0.35f, 0.28f, 16f}, {-0.7f, 0.68f, 12f},
              {0.72f, 0.72f, -26f}};
          for (int i = 0; i < pieces.length; i++) {
            canvas.save();
            canvas.translate(cx + pieces[i][0] * r, cy + pieces[i][1] * r);
            canvas.rotate(pieces[i][2]);
            fill.setAlpha(150 + (i % 3) * 50);
            if (i % 3 == 2) {
              canvas.drawCircle(0, 0, r * 0.13f, fill);
            } else {
              canvas.drawRoundRect(-r * 0.2f, -r * 0.1f, r * 0.2f, r * 0.1f,
                  r * 0.06f, r * 0.06f, fill);
            }
            canvas.restore();
          }
          fill.setAlpha(255);
          break;
        }
      }
    }
  }

  // ---- floating glass capsule tab bar ----------------------------------------

  interface TabListener {
    void onTabSelected(int index);
  }

  /**
   * iOS Liquid Glass tab bar: translucent capsule with a specular top edge
   * and soft shadow; the selected tab sits in a lighter glass bubble that
   * slides between tabs with a spring overshoot. Content scrolls underneath.
   */
  static final class GlassTabBar extends FrameLayout {
    private final ThemeColors theme;
    private final View bubble;
    private final LinearLayout row;
    private final IconView[] icons;
    private final TextView[] labels;
    private final View[] dots;
    private int selected;
    private TabListener listener;
    private ValueAnimator bubbleAnimator;
    private final boolean floating;

    GlassTabBar(Context context, ThemeColors theme, String[] tabLabels, int[] tabIcons) {
      this(context, theme, tabLabels, tabIcons, true);
    }

    GlassTabBar(Context context, ThemeColors theme, String[] tabLabels, int[] tabIcons,
        boolean floating) {
      super(context);
      this.theme = theme;
      this.floating = floating;
      int height = dp(context, 64);
      if (floating) {
        setBackground(new GlassDrawable(theme, height / 2f, context));
        setElevation(dp(context, 14));
        capsuleOutline(this, height / 2f);
      } else {
        // NPatch plain nav: flat bar, selected item simply dark/bold.
        setBackgroundColor(theme.bg);
        setElevation(0);
      }

      bubble = new View(context);
      bubble.setBackground(rounded(theme.glassBubble, dp(context, 26),
          theme.glassEdge(), Math.max(1, dp(context, 1))));
      bubble.setElevation(dp(context, 3));
      bubble.setVisibility(floating ? View.VISIBLE : View.GONE);
      addView(bubble, new LayoutParams(0, dp(context, 52), Gravity.CENTER_VERTICAL));

      row = new LinearLayout(context);
      row.setElevation(dp(context, 2));
      row.setOrientation(LinearLayout.HORIZONTAL);
      row.setPadding(dp(context, 6), dp(context, 6), dp(context, 6), dp(context, 6));
      addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

      icons = new IconView[tabLabels.length];
      labels = new TextView[tabLabels.length];
      dots = new View[tabLabels.length];
      for (int i = 0; i < tabLabels.length; i++) {
        final int index = i;
        LinearLayout item = new LinearLayout(context);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setClickable(true);
        item.setContentDescription(tabLabels[i]);
        // Six tabs beside the LINE circle: shrink glyph/label so 2-char
        // labels never ellipsize on narrow screens.
        boolean compact = tabLabels.length > 5;
        icons[i] = new IconView(context, tabIcons[i], theme.muted);
        int iconSize = dp(context, compact ? 22 : 25);
        item.addView(icons[i], new LinearLayout.LayoutParams(iconSize, iconSize));
        labels[i] = new TextView(context);
        labels[i].setText(tabLabels[i]);
        labels[i].setTextSize(compact ? 11 : TEXT_CAPTION);
        labels[i].setSingleLine(true);
        labels[i].setTextColor(theme.muted);
        labels[i].setGravity(Gravity.CENTER);
        labels[i].setIncludeFontPadding(false);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        labelParams.topMargin = dp(context, 2);
        item.addView(labels[i], labelParams);
        // Moon-gold dot: the one gold mark on the control layer.
        dots[i] = new View(context);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(theme.moonGold);
        dots[i].setBackground(dotBg);
        LinearLayout.LayoutParams dotParams =
            new LinearLayout.LayoutParams(dp(context, 5), dp(context, 5));
        dotParams.topMargin = dp(context, 3);
        item.addView(dots[i], dotParams);
        item.setOnClickListener(v -> {
          if (listener != null) listener.onTabSelected(index);
        });
        pressable(item, 0.9f);
        row.addView(item, new LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.MATCH_PARENT, 1f));
      }
      applySelectionColors();
    }

    void setListener(TabListener listener) {
      this.listener = listener;
    }

    int selected() {
      return selected;
    }

    void setSelected(int index, boolean animate) {
      selected = index;
      applySelectionColors();
      positionBubble(animate);
    }

    private void applySelectionColors() {
      for (int i = 0; i < icons.length; i++) {
        boolean on = i == selected;
        icons[i].setColor(on ? (floating ? theme.accent : theme.title) : theme.muted);
        labels[i].setTextColor(on ? theme.title : theme.muted);
        labels[i].setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        // Keep the dot's space reserved so tabs never shift on selection.
        dots[i].setAlpha(floating && on ? 1f : 0f);
      }
    }

    private float bubbleTargetX() {
      int inner = getWidth() - row.getPaddingLeft() - row.getPaddingRight();
      if (inner <= 0) return 0f;
      float itemWidth = inner / (float) icons.length;
      return row.getPaddingLeft() + itemWidth * selected + dp(getContext(), 3);
    }

    private void positionBubble(boolean animate) {
      int inner = getWidth() - row.getPaddingLeft() - row.getPaddingRight();
      if (inner <= 0) return;
      int bubbleWidth = Math.round(inner / (float) icons.length) - dp(getContext(), 6);
      LayoutParams params = (LayoutParams) bubble.getLayoutParams();
      if (params.width != bubbleWidth) {
        params.width = bubbleWidth;
        bubble.setLayoutParams(params);
      }
      float target = bubbleTargetX();
      if (bubbleAnimator != null) bubbleAnimator.cancel();
      if (!animate) {
        bubble.setTranslationX(target);
        bubble.setScaleX(1f);
        bubble.setScaleY(1f);
        return;
      }
      float from = bubble.getTranslationX();
      bubbleAnimator = Motion.springAnimator(from, target, Motion.BUBBLE_MS,
          Motion.tuned().springResponse(), Motion.tuned().springDamping());
      bubbleAnimator.addUpdateListener(anim -> {
        bubble.setTranslationX((Float) anim.getAnimatedValue());
        // Slight stretch while travelling, settling back at rest (spring feel).
        float fraction = anim.getAnimatedFraction();
        float stretch = 1f + 0.14f * (Motion.tuned().indicatorRubberPercent / 100f)
            * (float) Math.sin(fraction * Math.PI);
        bubble.setScaleX(stretch);
        bubble.setScaleY(2f - stretch > 1f ? 1f : 2f - stretch);
      });
      bubbleAnimator.start();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
      super.onSizeChanged(w, h, oldw, oldh);
      post(() -> positionBubble(false));
    }
  }

  // ---- segmented control ------------------------------------------------------

  interface SegmentListener {
    void onSegmentSelected(int index);
  }

  /**
   * Material 3 Expressive segmented control with an iOS-style sliding glass
   * bubble: translucent track, selected segment in a raised bubble.
   */
  static final class Segmented extends FrameLayout {
    private final ThemeColors theme;
    private final View bubble;
    private final LinearLayout row;
    private final TextView[] labels;
    private int selected;
    private SegmentListener listener;
    private ValueAnimator bubbleAnimator;

    Segmented(Context context, ThemeColors theme, String[] options, int textSizeSp) {
      super(context);
      this.theme = theme;
      int height = dp(context, 48);
      setBackground(rounded(
          ThemeColors.withAlpha(theme.surfaceVariant, theme.dark ? 150 : 175),
          height / 2f, theme.cardStroke, Math.max(1, dp(context, 1))));
      setMinimumHeight(height);

      bubble = new View(context);
      // 0.9.1: accent bubble + onAccent text. No elevation: in 0.9.0 the
      // bubble's elevation lifted it above the labels and hid selected text.
      bubble.setBackground(rounded(theme.accent, dp(context, 20),
          theme.glassEdge(), Math.max(1, dp(context, 1))));
      bubble.setElevation(0);
      addView(bubble, new LayoutParams(0, dp(context, 40), Gravity.CENTER_VERTICAL));

      row = new LinearLayout(context);
      row.setElevation(dp(context, 2));
      row.setOrientation(LinearLayout.HORIZONTAL);
      row.setPadding(dp(context, 4), dp(context, 4), dp(context, 4), dp(context, 4));
      addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

      labels = new TextView[options.length];
      for (int i = 0; i < options.length; i++) {
        final int index = i;
        labels[i] = new TextView(context);
        labels[i].setText(options[i]);
        labels[i].setTextSize(textSizeSp);
        labels[i].setGravity(Gravity.CENTER);
        labels[i].setSingleLine(true);
        labels[i].setEllipsize(android.text.TextUtils.TruncateAt.END);
        labels[i].setClickable(true);
        labels[i].setContentDescription(options[i]);
        labels[i].setOnClickListener(v -> {
          if (index == selected) return;
          setSelected(index, true);
          if (listener != null) listener.onSegmentSelected(index);
        });
        pressable(labels[i], 0.94f);
        row.addView(labels[i], new LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.MATCH_PARENT, 1f));
      }
      applySelectionColors();
    }

    void setListener(SegmentListener listener) {
      this.listener = listener;
    }

    int selected() {
      return selected;
    }

    /** Moves the bubble without firing the listener (state restore / presets). */
    void setSelected(int index, boolean animate) {
      selected = Math.max(0, Math.min(labels.length - 1, index));
      applySelectionColors();
      positionBubble(animate);
    }

    private void applySelectionColors() {
      for (int i = 0; i < labels.length; i++) {
        boolean on = i == selected;
        labels[i].setTextColor(on ? theme.onAccent : theme.muted);
        labels[i].setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
      }
    }

    private void positionBubble(boolean animate) {
      int inner = getWidth() - row.getPaddingLeft() - row.getPaddingRight();
      if (inner <= 0) return;
      float itemWidth = inner / (float) labels.length;
      LayoutParams params = (LayoutParams) bubble.getLayoutParams();
      int bubbleWidth = Math.round(itemWidth) - dp(getContext(), 2);
      if (params.width != bubbleWidth) {
        params.width = bubbleWidth;
        bubble.setLayoutParams(params);
      }
      float target = row.getPaddingLeft() + itemWidth * selected + dp(getContext(), 1);
      if (bubbleAnimator != null) bubbleAnimator.cancel();
      if (!animate) {
        bubble.setTranslationX(target);
        return;
      }
      bubbleAnimator = Motion.springAnimator(bubble.getTranslationX(), target,
          Motion.SEGMENT_MS, Motion.tuned().springResponse(),
          Motion.tuned().springDamping());
      bubbleAnimator.addUpdateListener(anim -> {
        bubble.setTranslationX((Float) anim.getAnimatedValue());
        float fraction = anim.getAnimatedFraction();
        float stretch = 1f + 0.16f * (Motion.tuned().segmentElasticPercent / 100f)
            * (float) Math.sin(fraction * Math.PI);
        bubble.setScaleX(stretch);
        bubble.setScaleY(Math.min(1f, 2f - stretch));
      });
      bubbleAnimator.start();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
      super.onSizeChanged(w, h, oldw, oldh);
      post(() -> positionBubble(false));
    }
  }
}
