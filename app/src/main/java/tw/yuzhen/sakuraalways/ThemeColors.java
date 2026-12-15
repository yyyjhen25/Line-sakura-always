package tw.yuzhen.sakuraalways;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;

/**
 * Shared palette for settings app + in-LINE dialogs.
 * Material You on: dynamic system accent/neutral tones (Android 12+).
 * Off (or pre-12): sakura moonlight — deep plum night, petal pink, and a
 * moon-gold accent spent sparingly (selected-tab dot, version marks, the
 * crescent over the live preview). Glass tokens serve the control layer only
 * (floating tab bar, segmented tracks, circular action button); content sits
 * on opaque plum/petal surfaces. Existing field names and {@link #resolve} /
 * {@link #withAlpha} / {@link #glassEdge} are unchanged so in-LINE dialogs
 * keep working untouched.
 */
final class ThemeColors {
  final boolean dark;
  final boolean materialYou;
  /** AMOLED pure-black mode (1.4.0): forces dark, true-black neutrals. */
  final boolean amoled;
  final int bg, surface, surfaceVariant, title, text, muted;
  final int accent, onAccent, primaryContainer, onPrimaryContainer, outline;

  // ---- design tokens (derived, no extra constructor plumbing) ----
  /** Opaque card tier just above {@link #surface} (sub-cards, fields). */
  final int surfaceContainerLow;
  /** Opaque card tier for raised/selected content. */
  final int surfaceContainerHigh;
  /** Softer sibling of {@link #primaryContainer} for chips and tiles. */
  final int secondaryContainer;
  final int onSecondaryContainer;
  /** Moon gold. Sparing by design: tab dot, version, preview crescent. */
  final int moonGold;
  /** Deep plum night behind the live falling preview, in both modes. */
  final int nightPlum;
  /** Softer plum for the top of the preview gradient. */
  final int nightPlumSoft;
  /** Warm third accent, kept for existing callers; now moon-gold based. */
  final int tertiary;
  final int tertiaryContainer;
  /** Translucent fill for glass controls (tab bar, back button). */
  final int glassFill;
  /** Lighter glass for the selected bubble inside a glass control. */
  final int glassBubble;
  /** Bright specular line along the top edge of glass controls. */
  final int specular;
  /** Hairline stroke for opaque cards (softer than {@link #outline}). */
  final int cardStroke;
  final int success;
  final int error;
  /** NPatch-style blue section label (accent under Material You). */
  final int section;
  final int warningBg;
  final int warningText;

  private ThemeColors(boolean dark, boolean materialYou, int bg, int surface,
      int surfaceVariant, int title, int text, int muted, int accent, int onAccent,
      int primaryContainer, int onPrimaryContainer, int outline) {
    this(dark, materialYou, bg, surface, surfaceVariant, title, text, muted, accent,
        onAccent, primaryContainer, onPrimaryContainer, outline, false);
  }

  private ThemeColors(boolean dark, boolean materialYou, int bg, int surface,
      int surfaceVariant, int title, int text, int muted, int accent, int onAccent,
      int primaryContainer, int onPrimaryContainer, int outline, boolean amoled) {
    this.dark = dark; this.materialYou = materialYou; this.amoled = amoled;
    this.bg = bg; this.surface = surface; this.surfaceVariant = surfaceVariant;
    this.title = title; this.text = text; this.muted = muted;
    this.accent = accent; this.onAccent = onAccent;
    this.primaryContainer = primaryContainer;
    this.onPrimaryContainer = onPrimaryContainer; this.outline = outline;

    this.surfaceContainerLow = mix(surface, surfaceVariant, dark ? 0.45f : 0.55f);
    this.surfaceContainerHigh = mix(surfaceVariant, primaryContainer, dark ? 0.35f : 0.45f);
    this.secondaryContainer = mix(primaryContainer, surface, dark ? 0.25f : 0.35f);
    this.onSecondaryContainer = onPrimaryContainer;
    // Moon gold and night plum are identity colours: they hold even under
    // Material You, where everything else follows the wallpaper.
    this.moonGold = dark ? Color.rgb(236, 201, 138) : Color.rgb(166, 120, 40);
    this.nightPlum = Color.rgb(31, 19, 36);
    this.nightPlumSoft = mix(nightPlum, Color.rgb(122, 47, 83), 0.42f);
    this.tertiary = moonGold;
    this.tertiaryContainer = mix(primaryContainer, Color.rgb(255, 226, 170), dark ? 0.2f : 0.38f);
    // Glass stays translucent enough that content visibly scrolls underneath,
    // opaque enough that tab labels stay readable over any card. The fill is
    // plum-tinted at night, petal-white by day.
    this.glassFill = withAlpha(
        amoled ? Color.rgb(10, 10, 12)
            : dark ? mix(surfaceVariant, nightPlum, 0.35f)
                : mix(Color.WHITE, primaryContainer, 0.18f),
        amoled ? 225 : dark ? 172 : 180);
    this.glassBubble = dark
        ? Color.argb(52, 255, 255, 255)
        : Color.argb(222, 255, 255, 255);
    this.specular = dark ? Color.argb(110, 255, 255, 255) : Color.argb(235, 255, 255, 255);
    this.cardStroke = withAlpha(outline, amoled ? 90 : dark ? 120 : 140);
    this.section = dark ? Color.rgb(142, 142, 150) : Color.rgb(128, 128, 136);
    this.warningBg = dark ? Color.rgb(74, 44, 34) : Color.rgb(253, 227, 215);
    this.warningText = dark ? Color.rgb(255, 181, 157) : Color.rgb(217, 79, 4);
    this.success = Color.rgb(6, 199, 85);
    this.error = dark ? Color.rgb(255, 180, 171) : Color.rgb(186, 26, 26);
  }

  static boolean isDark(Context context) {
    return (context.getResources().getConfiguration().uiMode
        & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
  }

  static ThemeColors resolve(Context context, boolean materialYou) {
    return resolve(context, materialYou, isDark(context));
  }

  /** Accent override (1.1.0): keeps neutrals (sakura or Material You) and
   *  re-derives accent/container from the chosen hue, lightness-adjusted
   *  per mode so text on accent stays readable. 0 = no override. */
  static ThemeColors resolve(Context context, boolean materialYou, int accentColor) {
    return resolve(context, materialYou, isDark(context), accentColor);
  }

  static ThemeColors resolve(Context context, boolean materialYou, int accentColor,
      boolean amoled) {
    return resolve(context, materialYou, isDark(context), accentColor, amoled);
  }

  static ThemeColors resolve(Context context, boolean materialYou, boolean dark,
      int accentColor) {
    return resolve(context, materialYou, dark, accentColor, false);
  }

  static ThemeColors resolve(Context context, boolean materialYou, boolean dark,
      int accentColor, boolean amoled) {
    // AMOLED forces the dark palette with true-black neutrals (accent and
    // Material You accent survive; only neutrals go pure black).
    ThemeColors base = resolve(context, materialYou, amoled || dark);
    if (amoled) {
      base = new ThemeColors(true, base.materialYou,
          Color.BLACK, Color.BLACK, Color.rgb(16, 16, 20),
          Color.rgb(250, 248, 252), Color.rgb(240, 238, 245), Color.rgb(160, 158, 170),
          base.accent, base.onAccent, base.primaryContainer, base.onPrimaryContainer,
          Color.rgb(46, 45, 54), true);
    }
    if (accentColor == 0) return base;
    float[] hsv = new float[3];
    Color.colorToHSV(accentColor, hsv);
    float sat = Math.max(0.35f, Math.min(0.85f, hsv[1]));
    int accent = Color.HSVToColor(new float[] {hsv[0], sat, dark ? 0.92f : 0.72f});
    int onAccent = dark ? Color.rgb(40, 24, 32) : Color.WHITE;
    int container = Color.HSVToColor(new float[] {hsv[0], sat * 0.45f, dark ? 0.38f : 0.94f});
    int onContainer = Color.HSVToColor(new float[] {hsv[0], sat * 0.7f, dark ? 0.95f : 0.32f});
    return new ThemeColors(base.dark, base.materialYou, base.bg, base.surface,
        base.surfaceVariant, base.title, base.text, base.muted, accent, onAccent,
        container, onContainer, base.outline, base.amoled);
  }

  static ThemeColors resolve(Context context, boolean materialYou, boolean dark) {
    if (materialYou && Build.VERSION.SDK_INT >= 31) {
      try {
        android.content.res.Resources r = context.getResources();
        java.util.function.IntFunction<Integer> c =
            id -> r.getColor(id, context.getTheme());
        if (dark) {
          return new ThemeColors(true, true,
              c.apply(android.R.color.system_neutral1_900),
              c.apply(android.R.color.system_neutral1_800),
              c.apply(android.R.color.system_neutral2_800),
              c.apply(android.R.color.system_accent1_100),
              c.apply(android.R.color.system_neutral1_100),
              c.apply(android.R.color.system_neutral2_200),
              c.apply(android.R.color.system_accent1_200),
              c.apply(android.R.color.system_accent1_800),
              c.apply(android.R.color.system_accent1_700),
              c.apply(android.R.color.system_accent1_100),
              c.apply(android.R.color.system_neutral2_600));
        }
        return new ThemeColors(false, true,
            c.apply(android.R.color.system_neutral1_50),
            c.apply(android.R.color.system_neutral2_100),
            c.apply(android.R.color.system_neutral2_100),
            c.apply(android.R.color.system_accent1_900),
            c.apply(android.R.color.system_neutral1_900),
            c.apply(android.R.color.system_neutral2_700),
            c.apply(android.R.color.system_accent1_600),
            Color.WHITE,
            c.apply(android.R.color.system_accent1_100),
            c.apply(android.R.color.system_accent1_900),
            c.apply(android.R.color.system_neutral2_200));
      } catch (Throwable ignored) {
        // fall through to sakura
      }
    }
    if (dark) {
      return new ThemeColors(true, false,
          Color.rgb(0, 0, 0), Color.rgb(0, 0, 0), Color.rgb(36, 36, 40),
          Color.rgb(245, 243, 247), Color.rgb(236, 234, 240), Color.rgb(169, 167, 180),
          Color.rgb(255, 171, 203), Color.rgb(92, 22, 56),
          Color.rgb(112, 44, 80), Color.rgb(255, 227, 238), Color.rgb(68, 67, 78));
    }
    return new ThemeColors(false, false,
        Color.WHITE, Color.WHITE, Color.rgb(241, 241, 243),
        Color.rgb(27, 27, 31), Color.rgb(36, 36, 42), Color.rgb(110, 111, 120),
        Color.rgb(214, 51, 112), Color.WHITE,
        Color.rgb(255, 217, 231), Color.rgb(96, 36, 68), Color.rgb(201, 202, 210));
  }

  static int withAlpha(int color, int alpha) {
    return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
  }

  /** Linear blend of two opaque colors; {@code t} is the weight of {@code b}. */
  static int mix(int a, int b, float t) {
    float s = 1f - t;
    return Color.rgb(
        Math.round(Color.red(a) * s + Color.red(b) * t),
        Math.round(Color.green(a) * s + Color.green(b) * t),
        Math.round(Color.blue(a) * s + Color.blue(b) * t));
  }

  /** Bright glass edge highlight. */
  int glassEdge() {
    return dark ? Color.argb(90, 255, 255, 255) : Color.argb(190, 255, 255, 255);
  }
}
