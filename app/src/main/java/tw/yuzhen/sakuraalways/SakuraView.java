package tw.yuzhen.sakuraalways;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.provider.Settings;
import android.view.Choreographer;
import android.view.View;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A touch-through falling-particle overlay: sakura petals, snow, maple leaves or rain.
 *
 * <p>Rain is drawn as thin, fast, slightly slanted streaks rather than big cartoon drops, so it
 * reads as real rain over a chat background. Size, speed and density come from {@link
 * EffectSettings} and can change live without restarting the animation.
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

  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path petalPath = buildPetalPath();
  private final Path maplePath = buildMaplePath();
  private final Random random = new Random(20260401L);
  private final List<Particle> particles = new ArrayList<>();

  private EffectSettings settings = EffectSettings.defaults();
  private boolean running;
  private long lastFrameNanos;
  private float density;

  public SakuraView(Context context) {
    super(context);
    density = context.getResources().getDisplayMetrics().density;
    setWillNotDraw(false);
    setLayerType(LAYER_TYPE_HARDWARE, null);
    paint.setStyle(Paint.Style.FILL);
    strokePaint.setStyle(Paint.Style.STROKE);
    strokePaint.setStrokeCap(Paint.Cap.ROUND);
  }

  /** Applies new settings live: effect switches respawn particles, sliders just rescale them. */
  public void setSettings(EffectSettings newSettings) {
    if (newSettings == null) return;
    boolean effectChanged = !settings.effect.equals(newSettings.effect);
    settings = newSettings;
    if (effectChanged) particles.clear();
    if (settings.isOff()) {
      stop();
      setVisibility(GONE);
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
    if (running || settings.isOff() || !isAttachedToWindow() || getVisibility() != VISIBLE) return;
    if (animationsDisabled()) return;
    running = true;
    lastFrameNanos = 0L;
    Choreographer.getInstance().postFrameCallback(this);
  }

  public void stop() {
    running = false;
    Choreographer.getInstance().removeFrameCallback(this);
  }

  @Override
  protected void onAttachedToWindow() {
    super.onAttachedToWindow();
    adjustParticleCount();
    start();
  }

  @Override
  protected void onDetachedFromWindow() {
    stop();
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
    for (Particle particle : particles) {
      particle.x = clamp(particle.x, -60 * density, width + 60 * density);
      particle.y = clamp(particle.y, -80 * density, height + 80 * density);
    }
  }

  @Override
  public void doFrame(long frameTimeNanos) {
    if (!running) return;
    if (lastFrameNanos != 0L) {
      float dt = Math.min(0.05f, (frameTimeNanos - lastFrameNanos) / 1_000_000_000f);
      updateParticles(dt, frameTimeNanos / 1_000_000_000f);
      invalidate();
    }
    lastFrameNanos = frameTimeNanos;
    Choreographer.getInstance().postFrameCallback(this);
  }

  private void adjustParticleCount() {
    int width = getWidth();
    int height = getHeight();
    if (width <= 0 || height <= 0 || settings.isOff()) return;
    int targetCount = Math.round(baseCount(width) * settings.densityScale());
    targetCount = Math.max(4, Math.min(340, targetCount));
    while (particles.size() < targetCount) particles.add(newParticle(width, height, true));
    while (particles.size() > targetCount) particles.remove(particles.size() - 1);
  }

  private int baseCount(int width) {
    switch (settings.effect) {
      case EffectSettings.EFFECT_SNOW:
        return clampInt(width / Math.max(1, Math.round(14 * density)), 55, 95);
      case EffectSettings.EFFECT_MAPLE:
        return clampInt(width / Math.max(1, Math.round(38 * density)), 18, 34);
      case EffectSettings.EFFECT_RAIN:
        return clampInt(width / Math.max(1, Math.round(9 * density)), 80, 140);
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
    boolean rain = EffectSettings.EFFECT_RAIN.equals(settings.effect);

    for (Particle particle : particles) {
      float fall = particle.fallSpeed * speedScale;
      particle.y += fall * dt;
      if (rain) {
        particle.x += fall * particle.driftRatio * dt;
      } else {
        particle.x +=
            (float) Math.sin(timeSeconds * particle.swaySpeed + particle.phase)
                * particle.sway
                * dt;
        particle.rotation += particle.rotationSpeed * dt;
      }
      float extent = particle.size * settings.sizeScale();
      if (particle.y - extent > height) resetParticle(particle, width, false);
      if (particle.x < -70 * density) particle.x = width + 50 * density;
      if (particle.x > width + 70 * density) particle.x = -50 * density;
    }
  }

  @Override
  protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    if (settings.isOff()) return;
    for (Particle particle : particles) {
      switch (settings.effect) {
        case EffectSettings.EFFECT_SNOW:
          drawSnow(canvas, particle);
          break;
        case EffectSettings.EFFECT_MAPLE:
          drawMaple(canvas, particle);
          break;
        case EffectSettings.EFFECT_RAIN:
          drawRain(canvas, particle);
          break;
        case EffectSettings.EFFECT_SAKURA:
        default:
          drawPetal(canvas, particle);
          break;
      }
    }
  }

  private void drawPetal(Canvas canvas, Particle particle) {
    float s = particle.size * settings.sizeScale();
    paint.setColor(particle.color);
    paint.setAlpha(particle.alpha);
    strokePaint.setColor(0xFFFFFFFF);
    strokePaint.setAlpha(Math.min(90, particle.alpha / 2));
    strokePaint.setStrokeWidth(Math.max(0.06f, density / s));
    canvas.save();
    canvas.translate(particle.x, particle.y);
    canvas.rotate(particle.rotation);
    canvas.scale(s, s);
    canvas.drawPath(petalPath, paint);
    canvas.drawLine(0f, -0.38f, 0f, 0.42f, strokePaint);
    canvas.restore();
  }

  private void drawSnow(Canvas canvas, Particle particle) {
    float radius = particle.size * settings.sizeScale();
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

  private void drawMaple(Canvas canvas, Particle particle) {
    float s = particle.size * settings.sizeScale();
    paint.setColor(particle.color);
    paint.setAlpha(particle.alpha);
    strokePaint.setColor(0xFF7B241C);
    strokePaint.setAlpha(Math.min(110, particle.alpha / 2));
    strokePaint.setStrokeWidth(0.055f);
    canvas.save();
    canvas.translate(particle.x, particle.y);
    canvas.rotate(particle.rotation);
    canvas.scale(s, s);
    canvas.drawPath(maplePath, paint);
    canvas.drawLine(0f, 0.38f, 0f, -0.92f, strokePaint);
    canvas.drawLine(0f, 0.38f, -0.86f, -0.10f, strokePaint);
    canvas.drawLine(0f, 0.38f, 0.86f, -0.10f, strokePaint);
    canvas.drawLine(0f, 0.38f, -0.68f, -0.52f, strokePaint);
    canvas.drawLine(0f, 0.38f, 0.68f, -0.52f, strokePaint);
    canvas.restore();
  }

  private void drawRain(Canvas canvas, Particle particle) {
    float length = particle.size * settings.sizeScale();
    float tailX = particle.x - length * particle.driftRatio;
    float tailY = particle.y - length;
    strokePaint.setColor(particle.color);
    strokePaint.setAlpha(particle.alpha);
    strokePaint.setStrokeWidth(particle.strokeWidth * density * (0.7f + 0.3f * settings.sizeScale()));
    canvas.drawLine(tailX, tailY, particle.x, particle.y, strokePaint);
    float headX = tailX + (particle.x - tailX) * 0.72f;
    float headY = tailY + (particle.y - tailY) * 0.72f;
    strokePaint.setAlpha(Math.min(185, particle.alpha + 55));
    canvas.drawLine(headX, headY, particle.x, particle.y, strokePaint);
  }

  private Particle newParticle(int width, int height, boolean anywhere) {
    Particle particle = new Particle();
    resetParticle(particle, width, anywhere);
    if (anywhere) particle.y = random.nextFloat() * height;
    return particle;
  }

  private void resetParticle(Particle particle, int width, boolean anywhere) {
    particle.x = random.nextFloat() * Math.max(1, width);
    particle.y =
        anywhere ? random.nextFloat() * Math.max(1, getHeight()) : -random.nextFloat() * 80 * density;
    particle.phase = random.nextFloat() * (float) (Math.PI * 2);
    particle.rotation = random.nextFloat() * 360f;
    particle.variant = 0;
    particle.driftRatio = 0f;
    particle.strokeWidth = 1f;

    switch (settings.effect) {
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
        particle.strokeWidth = 0.7f + random.nextFloat() * 0.8f;
        particle.x = -50 * density + random.nextFloat() * (Math.max(1, width) + 100 * density);
        if (!anywhere) particle.y = -random.nextFloat() * 40 * density;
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

  private static Path buildPetalPath() {
    Path path = new Path();
    path.moveTo(0f, -0.55f);
    path.cubicTo(0.42f, -0.92f, 0.88f, -0.28f, 0.36f, 0.24f);
    path.cubicTo(0.16f, 0.58f, -0.16f, 0.58f, -0.36f, 0.24f);
    path.cubicTo(-0.88f, -0.28f, -0.42f, -0.92f, 0f, -0.55f);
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
    int alpha;
    int color;
    int variant;
  }
}
