package tw.yuzhen.sakuraalways;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import java.util.ArrayList;
import java.util.List;

/**
 * Canvas chart views for the 1.0.4 效能 dashboard: battery gauge ring,
 * usage bars, trend lines and horizontal app bars. Sakura moonlight palette
 * via ThemeColors (Material You aware); every chart animates in on refresh
 * and degrades to an honest empty state instead of inventing data.
 */
final class PerfDashboard {
  private PerfDashboard() {}

  private static Paint paint(int color, Paint.Style style) {
    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    p.setColor(color);
    p.setStyle(style);
    return p;
  }

  private abstract static class AnimatedView extends View {
    float fraction = 1f;
    private ValueAnimator animator;

    AnimatedView(Context context) {
      super(context);
      setClickable(false);
      setFocusable(false);
    }

    void animateIn() {
      if (animator != null) animator.cancel();
      fraction = 0f;
      animator = ValueAnimator.ofFloat(0f, 1f);
      animator.setDuration(750);
      animator.setInterpolator(new DecelerateInterpolator(1.6f));
      animator.addUpdateListener(a -> {
        fraction = (Float) a.getAnimatedValue();
        invalidate();
      });
      animator.start();
    }

    /** Sets final state without animation (2s auto-refresh must not restart). */
    void showStatic() {
      if (animator != null) animator.cancel();
      fraction = 1f;
      invalidate();
    }

    int dp(float value) {
      return UiKit.dp(getContext(), value);
    }
  }

  /** Battery ring: 270° arc, petal-pink fill, moon-gold tip, % in centre. */
  static final class GaugeView extends AnimatedView {
    private final ThemeColors theme;
    private int level = -1;
    private boolean charging;

    GaugeView(Context context, ThemeColors theme) {
      super(context);
      this.theme = theme;
    }

    void setValue(int level, boolean charging) {
      this.level = level;
      this.charging = charging;
      invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
      super.onDraw(canvas);
      float w = getWidth(), h = getHeight();
      if (w <= 0 || h <= 0) return;
      float cx = w / 2f, cy = h / 2f;
      float radius = Math.min(w, h) / 2f - dp(14);
      float stroke = dp(13);
      RectF arc = new RectF(cx - radius, cy - radius, cx + radius, cy + radius);

      Paint track = paint(ThemeColors.withAlpha(theme.surfaceVariant, 200),
          Paint.Style.STROKE);
      track.setStrokeWidth(stroke);
      track.setStrokeCap(Paint.Cap.ROUND);
      canvas.drawArc(arc, 135f, 270f, false, track);

      if (level >= 0) {
        float sweep = 270f * (level / 100f) * fraction;
        int fillColor = level <= 15 ? theme.error
            : level <= 30 ? theme.moonGold : theme.accent;
        Paint fill = paint(fillColor, Paint.Style.STROKE);
        fill.setStrokeWidth(stroke);
        fill.setStrokeCap(Paint.Cap.ROUND);
        canvas.drawArc(arc, 135f, sweep, false, fill);
        // Moon-gold tip dot at the end of the arc.
        double angle = Math.toRadians(135f + sweep);
        Paint tip = paint(theme.moonGold, Paint.Style.FILL);
        canvas.drawCircle(cx + (float) Math.cos(angle) * radius,
            cy + (float) Math.sin(angle) * radius, stroke * 0.34f, tip);
      }

      Paint big = paint(theme.title, Paint.Style.FILL);
      big.setTextAlign(Paint.Align.CENTER);
      big.setFakeBoldText(true);
      big.setTextSize(dp(34));
      canvas.drawText(level >= 0 ? level + "%" : "—", cx, cy + dp(4), big);
      Paint small = paint(theme.muted, Paint.Style.FILL);
      small.setTextAlign(Paint.Align.CENTER);
      small.setTextSize(dp(12));
      canvas.drawText(charging ? "充電中" : "電量", cx, cy + dp(24), small);
    }
  }

  /** Single usage bar with rounded track; colour escalates with pressure. */
  static final class UsageBarView extends AnimatedView {
    private final ThemeColors theme;
    private double pct;
    private boolean warnHigh = true;

    UsageBarView(Context context, ThemeColors theme) {
      super(context);
      this.theme = theme;
    }

    void setValue(double pct, boolean warnHigh) {
      this.pct = Math.max(0, Math.min(100, pct));
      this.warnHigh = warnHigh;
      invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
      super.onDraw(canvas);
      float w = getWidth(), h = getHeight();
      if (w <= 0 || h <= 0) return;
      float barH = Math.min(h, dp(12));
      float top = (h - barH) / 2f;
      Paint track = paint(ThemeColors.withAlpha(theme.surfaceVariant, 200),
          Paint.Style.FILL);
      canvas.drawRoundRect(0, top, w, top + barH, barH / 2f, barH / 2f, track);
      float fillW = (float) (w * pct / 100.0 * fraction);
      if (fillW > 0) {
        int color = !warnHigh ? theme.accent
            : pct >= 92 ? theme.error
            : pct >= 82 ? theme.moonGold : theme.accent;
        Paint fill = paint(color, Paint.Style.FILL);
        canvas.drawRoundRect(0, top, Math.max(fillW, barH), top + barH,
            barH / 2f, barH / 2f, fill);
      }
    }
  }

  /**
   * Trend line with soft area fill. Points are (x, y) in data units; the
   * view normalises to the data range (padded), draws min/max labels via
   * the caller's caption instead of cluttering the chart.
   */
  static final class TrendView extends AnimatedView {
    private final ThemeColors theme;
    private final List<float[]> points = new ArrayList<>();
    private String emptyText = "取樣不足，之後回來就會有趨勢";

    TrendView(Context context, ThemeColors theme) {
      super(context);
      this.theme = theme;
    }

    void setPoints(List<float[]> newPoints, String emptyText) {
      points.clear();
      if (newPoints != null) points.addAll(newPoints);
      if (emptyText != null) this.emptyText = emptyText;
      invalidate();
    }

    int pointCount() {
      return points.size();
    }

    @Override protected void onDraw(Canvas canvas) {
      super.onDraw(canvas);
      float w = getWidth(), h = getHeight();
      if (w <= 0 || h <= 0) return;
      float padL = dp(6), padR = dp(6), padT = dp(10), padB = dp(8);
      // Hairline grid: 3 rows.
      Paint grid = paint(ThemeColors.withAlpha(theme.outline, 70), Paint.Style.STROKE);
      grid.setStrokeWidth(Math.max(1f, dp(1) * 0.6f));
      for (int i = 0; i < 3; i++) {
        float y = padT + (h - padT - padB) * i / 2f;
        canvas.drawLine(padL, y, w - padR, y, grid);
      }
      if (points.size() < 2) {
        Paint text = paint(theme.muted, Paint.Style.FILL);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(dp(12));
        canvas.drawText(emptyText, w / 2f, h / 2f + dp(4), text);
        if (points.size() == 1) {
          Paint dot = paint(theme.accent, Paint.Style.FILL);
          canvas.drawCircle(w / 2f, h / 2f - dp(16), dp(4), dot);
        }
        return;
      }
      float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
      float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
      for (float[] p : points) {
        minX = Math.min(minX, p[0]); maxX = Math.max(maxX, p[0]);
        minY = Math.min(minY, p[1]); maxY = Math.max(maxY, p[1]);
      }
      if (maxX - minX < 1f) maxX = minX + 1f;
      float yPad = Math.max(1f, (maxY - minY) * 0.18f);
      minY -= yPad; maxY += yPad;
      int visible = Math.max(2, Math.round(points.size() * fraction));
      Path line = new Path();
      Path area = new Path();
      float lastX = 0, lastY = 0;
      for (int i = 0; i < visible; i++) {
        float[] p = points.get(i);
        float x = padL + (w - padL - padR) * (p[0] - minX) / (maxX - minX);
        float y = padT + (h - padT - padB) * (1f - (p[1] - minY) / (maxY - minY));
        if (i == 0) {
          line.moveTo(x, y);
          area.moveTo(x, h - padB);
          area.lineTo(x, y);
        } else {
          line.lineTo(x, y);
          area.lineTo(x, y);
        }
        lastX = x; lastY = y;
      }
      area.lineTo(lastX, h - padB);
      area.close();
      Paint areaPaint = paint(ThemeColors.withAlpha(theme.accent, theme.dark ? 52 : 42),
          Paint.Style.FILL);
      canvas.drawPath(area, areaPaint);
      Paint linePaint = paint(theme.accent, Paint.Style.STROKE);
      linePaint.setStrokeWidth(dp(2.4f));
      linePaint.setStrokeCap(Paint.Cap.ROUND);
      linePaint.setStrokeJoin(Paint.Join.ROUND);
      canvas.drawPath(line, linePaint);
      Paint dot = paint(theme.moonGold, Paint.Style.FILL);
      canvas.drawCircle(lastX, lastY, dp(4), dot);
      Paint dotCore = paint(Color.WHITE, Paint.Style.FILL);
      canvas.drawCircle(lastX, lastY, dp(1.8f), dotCore);
    }
  }

  /** Horizontal bars for top apps / top processes (label drawn by caller rows
   *  would need layout; this view draws label + bar + value itself). */
  static final class HBarView extends AnimatedView {
    static final class Row {
      final String label;
      final double value;
      final String valueLabel;
      Row(String label, double value, String valueLabel) {
        this.label = label; this.value = value; this.valueLabel = valueLabel;
      }
    }

    private final ThemeColors theme;
    private final List<Row> rows = new ArrayList<>();
    private String emptyText = "尚無資料";

    HBarView(Context context, ThemeColors theme) {
      super(context);
      this.theme = theme;
    }

    void setRows(List<Row> newRows, String emptyText) {
      rows.clear();
      if (newRows != null) rows.addAll(newRows);
      if (emptyText != null) this.emptyText = emptyText;
      requestLayout();
      invalidate();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
      int width = MeasureSpec.getSize(widthSpec);
      int rowH = dp(34);
      int height = rows.isEmpty() ? dp(44) : rows.size() * rowH;
      setMeasuredDimension(width, height);
    }

    @Override protected void onDraw(Canvas canvas) {
      super.onDraw(canvas);
      float w = getWidth();
      if (w <= 0) return;
      if (rows.isEmpty()) {
        Paint text = paint(theme.muted, Paint.Style.FILL);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(dp(12));
        canvas.drawText(emptyText, w / 2f, dp(26), text);
        return;
      }
      double max = 0;
      for (Row row : rows) max = Math.max(max, row.value);
      if (max <= 0) max = 1;
      float labelW = w * 0.34f;
      float valueW = dp(74);
      float barX = labelW + dp(8);
      float barW = w - barX - valueW;
      int rowH = dp(34);
      Paint labelPaint = paint(theme.text, Paint.Style.FILL);
      labelPaint.setTextSize(dp(13));
      Paint valuePaint = paint(theme.muted, Paint.Style.FILL);
      valuePaint.setTextSize(dp(12));
      valuePaint.setTextAlign(Paint.Align.RIGHT);
      Paint track = paint(ThemeColors.withAlpha(theme.surfaceVariant, 170),
          Paint.Style.FILL);
      for (int i = 0; i < rows.size(); i++) {
        Row row = rows.get(i);
        float cy = i * rowH + rowH / 2f;
        String label = row.label == null ? "" : row.label;
        label = ellipsize(labelPaint, label, labelW);
        canvas.drawText(label, 0, cy + dp(4.5f), labelPaint);
        float barH = dp(10);
        canvas.drawRoundRect(barX, cy - barH / 2f, barX + barW, cy + barH / 2f,
            barH / 2f, barH / 2f, track);
        float fillW = (float) (barW * row.value / max * fraction);
        if (fillW > 0) {
          int color = ThemeColors.mix(theme.accent, theme.moonGold,
              rows.size() <= 1 ? 0f : i / (float) (rows.size() - 1) * 0.55f);
          Paint fill = paint(color, Paint.Style.FILL);
          canvas.drawRoundRect(barX, cy - barH / 2f,
              barX + Math.max(fillW, barH), cy + barH / 2f,
              barH / 2f, barH / 2f, fill);
        }
        canvas.drawText(row.valueLabel, w, cy + dp(4.5f), valuePaint);
      }
    }

    private static String ellipsize(Paint paint, String text, float maxWidth) {
      if (paint.measureText(text) <= maxWidth) return text;
      String ellipsis = "…";
      int end = text.length();
      while (end > 1 && paint.measureText(text.substring(0, end) + ellipsis) > maxWidth) {
        end--;
      }
      return text.substring(0, end) + ellipsis;
    }
  }
}
