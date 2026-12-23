package tw.yuzhen.sakuraalways;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/**
 * Weather-linked falling effect (1.6.5), settings-app side only.
 *
 * <p>The settings app fetches current weather from Open-Meteo (no API key) for a
 * preset Taiwan city, maps the WMO weather code to an existing falling effect,
 * and transports only the result (code / effect / scales / fetch time / city
 * name) through the normal settings provider+broadcast. The LINE process does
 * no network and never sees coordinates. No precise location is requested,
 * stored, or logged; the only coordinates ever sent are the preset city's
 * coarse centre, and only while the toggle is on.
 */
final class WeatherLink {

  static final String[] CITY_NAMES = {
      "宜蘭市", "羅東", "蘇澳", "平溪", "基隆", "台北", "板橋", "桃園",
      "新竹", "台中", "大肚", "彰化", "台南", "高雄", "花蓮", "台東"
  };
  // Coarse city-centre coordinates (2 decimals, ~1km) for the presets above.
  private static final double[][] CITY_COORDS = {
      {24.76, 121.75}, {24.68, 121.77}, {24.60, 121.85}, {25.03, 121.74},
      {25.13, 121.74}, {25.04, 121.56}, {25.01, 121.46}, {24.99, 121.30},
      {24.81, 120.97}, {24.14, 120.68}, {24.15, 120.55}, {24.08, 120.54},
      {22.99, 120.21}, {22.62, 120.31}, {23.97, 121.60}, {22.76, 121.14}
  };
  static final int DEFAULT_CITY = 0; // 宜蘭市

  static int cityIndex(String name) {
    if (name != null) {
      for (int i = 0; i < CITY_NAMES.length; i++) {
        if (CITY_NAMES[i].equals(name)) return i;
      }
    }
    return DEFAULT_CITY;
  }

  /** Mapping result: which effect, and density/speed multipliers (percent). */
  static final class Mapping {
    final String effect;
    final int densityPercent;
    final int speedPercent;
    final String label;

    Mapping(String effect, int densityPercent, int speedPercent, String label) {
      this.effect = effect;
      this.densityPercent = densityPercent;
      this.speedPercent = speedPercent;
      this.label = label;
    }
  }

  /**
   * WMO weather code + wind -> falling effect. Gusty wind (gusts >= 39 km/h
   * or sustained >= 29 km/h, roughly Beaufort 5-6) overrides dry/cloudy
   * weather with wind-blown leaves; rain/snow/thunder keep their own effect
   * because precipitation reads stronger than wind. Rain density scales
   * with precipitation (mm/h).
   */
  static Mapping map(int code, boolean isDay, float precipMm,
      float windKmh, float gustKmh) {
    float precip = Math.max(0f, Math.min(50f, precipMm));
    boolean gusty = gustKmh >= 39f || windKmh >= 29f;
    boolean wet = precip > 0.05f || (code >= 51 && code <= 99);
    if (gusty && !wet) {
      int density = Math.round(Math.max(80f, Math.min(190f,
          60f + Math.max(windKmh, gustKmh * 0.8f) * 2.2f)));
      int speed = Math.round(Math.max(110f, Math.min(200f,
          80f + Math.max(windKmh, gustKmh) * 1.6f)));
      return new Mapping(EffectSettings.EFFECT_WIND_LEAVES, density, speed,
          isDay ? "刮風" : "夜裡刮風");
    }
    switch (code) {
      case 0: // clear
        return isDay
            ? new Mapping(EffectSettings.EFFECT_SUN, 100, 85, "晴天")
            : new Mapping(EffectSettings.EFFECT_STARFIELD, 100, 70, "晴朗夜空");
      case 1: // mainly clear; daytime sun motes with a few petals feel
        return isDay
            ? new Mapping(EffectSettings.EFFECT_SUN, 80, 80, "晴時多雲")
            : new Mapping(EffectSettings.EFFECT_STARFIELD, 85, 70, "夜空少雲");
      case 2: // partly cloudy: sun + cloud wisps blend reads as cloud wisps sparse
        return isDay
            ? new Mapping(EffectSettings.EFFECT_CLOUD, 70, 75, "多雲")
            : new Mapping(EffectSettings.EFFECT_STARFIELD, 65, 65, "多雲夜空");
      case 3: // overcast
        return isDay
            ? new Mapping(EffectSettings.EFFECT_CLOUD, 110, 65, "陰天")
            : new Mapping(EffectSettings.EFFECT_CLOUD, 70, 55, "陰天夜空");
      case 45:
      case 48: // fog
        return new Mapping(EffectSettings.EFFECT_FOG,
            isDay ? 110 : 90, 55, isDay ? "霧" : "夜霧");
      case 51:
      case 53:
      case 55:
      case 56:
      case 57: // drizzle; sun breaking through light drizzle = rainbow motes
        return isDay && precip <= 0.3f
            ? new Mapping(EffectSettings.EFFECT_RAINBOW, 90, 80, "毛毛雨出太陽")
            : new Mapping(EffectSettings.EFFECT_RAIN,
                rainDensity(55, precip), 95, "毛毛雨");
      case 61:
      case 66:
        return new Mapping(EffectSettings.EFFECT_RAIN,
            rainDensity(80, precip), 105, "小雨");
      case 63:
      case 67:
        return new Mapping(EffectSettings.EFFECT_RAIN,
            rainDensity(115, precip), 115, "雨");
      case 65:
        return new Mapping(EffectSettings.EFFECT_RAIN,
            rainDensity(150, precip), 125, "大雨");
      case 80: // light showers in daytime often end in a rainbow
        return isDay && precip <= 0.5f
            ? new Mapping(EffectSettings.EFFECT_RAINBOW, 110, 85, "陣雨後彩虹")
            : new Mapping(EffectSettings.EFFECT_RAIN,
                rainDensity(85, precip), 110, "陣雨");
      case 81:
        return new Mapping(EffectSettings.EFFECT_RAIN,
            rainDensity(120, precip), 118, "陣雨");
      case 82:
        return new Mapping(EffectSettings.EFFECT_RAIN,
            rainDensity(165, precip), 130, "豪雨");
      case 71:
      case 85:
        return new Mapping(EffectSettings.EFFECT_SNOW, 90, 70, "小雪");
      case 73:
        return new Mapping(EffectSettings.EFFECT_SNOW, 130, 70, "雪");
      case 75:
      case 86:
        return new Mapping(EffectSettings.EFFECT_SNOW, 170, 75, "大雪");
      case 77:
        return new Mapping(EffectSettings.EFFECT_SNOW, 70, 65, "霰");
      case 95: // thunderstorm: rain + occasional subtle lightning glow
        return new Mapping(EffectSettings.EFFECT_THUNDER,
            rainDensity(155, precip), 130, "雷雨");
      case 96:
      case 99:
        return new Mapping(EffectSettings.EFFECT_THUNDER,
            rainDensity(175, precip), 135, "雷雨冰雹");
      default:
        return isDay
            ? new Mapping(EffectSettings.EFFECT_SAKURA, 80, 80, "天氣")
            : new Mapping(EffectSettings.EFFECT_STARFIELD, 70, 65, "夜空");
    }
  }

  private static int rainDensity(int base, float precipMm) {
    // +35% per mm/h on top of the code's base, capped so the overlay stays
    // readable over chat text even in a downpour.
    return Math.max(40, Math.min(210, Math.round(base + precipMm * 35f)));
  }

  static String effectName(String effect) {
    int id = EffectSettings.idForEffect(effect);
    return EffectSettings.EFFECT_NAMES[id];
  }

  /** One fetched observation, ready to stamp into EffectSettings. */
  static final class Observation {
    final int code;
    final boolean isDay;
    final float precipMm;
    final float windKmh;
    final float gustKmh;
    final int windDirDeg;
    final long fetchedAt;

    Observation(int code, boolean isDay, float precipMm, float windKmh,
        float gustKmh, int windDirDeg, long fetchedAt) {
      this.code = code;
      this.isDay = isDay;
      this.precipMm = precipMm;
      this.windKmh = windKmh;
      this.gustKmh = gustKmh;
      this.windDirDeg = windDirDeg;
      this.fetchedAt = fetchedAt;
    }
  }

  /**
   * Blocking Open-Meteo fetch; call off the main thread. Returns null on any
   * failure (offline, HTTP error, malformed JSON) so the caller keeps the
   * last good observation and the stale-fallback rules decide.
   */
  static Observation fetch(int city) {
    int index = Math.max(0, Math.min(CITY_NAMES.length - 1, city));
    return fetchCoords(CITY_COORDS[index][0], CITY_COORDS[index][1]);
  }

  /** Coordinates must already be coarse (preset centre or rounded to 0.1°). */
  static Observation fetchCoords(double lat, double lon) {
    HttpURLConnection conn = null;
    try {
      String url = "https://api.open-meteo.com/v1/forecast?latitude=" + lat
          + "&longitude=" + lon
          + "&current=weather_code,is_day,precipitation,wind_speed_10m,"
          + "wind_gusts_10m,wind_direction_10m&timezone=Asia%2FTaipei";
      conn = (HttpURLConnection) new URL(url).openConnection();
      conn.setConnectTimeout(6000);
      conn.setReadTimeout(6000);
      conn.setRequestProperty("User-Agent", "Sakura/1.6.5 (weather-linked effect)");
      if (conn.getResponseCode() != 200) return null;
      StringBuilder body = new StringBuilder();
      try (BufferedReader reader = new BufferedReader(
          new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
        char[] buf = new char[2048];
        int n;
        while ((n = reader.read(buf)) > 0) {
          body.append(buf, 0, n);
          if (body.length() > 65536) return null; // absurd payload; bail
        }
      }
      JSONObject current = new JSONObject(body.toString()).optJSONObject("current");
      if (current == null || !current.has("weather_code")) return null;
      int code = current.optInt("weather_code", -1);
      if (code < 0 || code > 99) return null;
      boolean isDay = current.optInt("is_day", 1) != 0;
      float precip = (float) current.optDouble("precipitation", 0.0);
      if (Float.isNaN(precip) || precip < 0f) precip = 0f;
      float wind = (float) current.optDouble("wind_speed_10m", 0.0);
      float gust = (float) current.optDouble("wind_gusts_10m", 0.0);
      if (Float.isNaN(wind) || wind < 0f) wind = 0f;
      if (Float.isNaN(gust) || gust < 0f) gust = 0f;
      int windDir = current.optInt("wind_direction_10m", -1);
      if (windDir < 0 || windDir > 360) windDir = -1;
      return new Observation(code, isDay, Math.min(precip, 50f),
          Math.min(wind, 200f), Math.min(gust, 250f), windDir,
          System.currentTimeMillis());
    } catch (Throwable ignored) {
      return null;
    } finally {
      if (conn != null) conn.disconnect();
    }
  }

  private WeatherLink() {}
}
