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

  private ThemeColors(boolean dark, boolean materialYou, int bg, int surface,
      int surfaceVariant, int title, int text, int muted, int accent, int onAccent,
      int primaryContainer, int onPrimaryContainer, int outline) {
    this.dark = dark; this.materialYou = materialYou;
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
        dark ? mix(surfaceVariant, nightPlum, 0.35f) : mix(Color.WHITE, primaryContainer, 0.18f),
        dark ? 172 : 180);
    this.glassBubble = dark
        ? Color.argb(52, 255, 255, 255)
        : Color.argb(222, 255, 255, 255);
    this.specular = dark ? Color.argb(110, 255, 255, 255) : Color.argb(235, 255, 255, 255);
    this.cardStroke = withAlpha(outline, dark ? 120 : 140);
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
            Color.WHITE,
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
          Color.rgb(27, 17, 31), Color.rgb(41, 28, 44), Color.rgb(59, 41, 60),
          Color.rgb(255, 227, 238), Color.rgb(243, 229, 238), Color.rgb(199, 174, 192),
          Color.rgb(255, 171, 203), Color.rgb(92, 22, 56),
          Color.rgb(112, 44, 80), Color.rgb(255, 227, 238), Color.rgb(92, 68, 90));
    }
    return new ThemeColors(false, false,
        Color.rgb(253, 245, 248), Color.WHITE, Color.rgb(250, 232, 240),
        Color.rgb(79, 34, 62), Color.rgb(64, 40, 56), Color.rgb(128, 98, 114),
        Color.rgb(190, 48, 104), Color.WHITE,
        Color.rgb(255, 217, 231), Color.rgb(96, 36, 68), Color.rgb(234, 203, 217));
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
