package tw.yuzhen.sakuraalways;

import android.app.ActivityManager;
import android.app.AppOpsManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Environment;
import android.os.PowerManager;
import android.os.StatFs;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;
import java.io.File;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Whole-device performance report generated locally in the settings app.
 * No identifiers, no content: hardware/OS numbers, battery/storage/memory
 * state, and — only with the user's Usage Access grant and only when the
 * user copies/shares the report — top foreground app names/times.
 */
final class DeviceReport {
  private DeviceReport() {}

  private static final String PREFS = "sakura_device_samples";
  private static final String KEY_SAMPLES = "samples";
  private static final long SAMPLE_MIN_GAP_MS = 5L * 60L * 1000L;
  private static final long SAMPLE_KEEP_MS = 7L * 24L * 3600L * 1000L;

  static boolean hasUsageAccess(Context context) {
    try {
      AppOpsManager ops = (AppOpsManager) context.getSystemService(Context.APP_OPS_SERVICE);
      int mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
          android.os.Process.myUid(), context.getPackageName());
      return mode == AppOpsManager.MODE_ALLOWED;
    } catch (Throwable ignored) {
      return false;
    }
  }

  static Intent usageAccessIntent() {
    return new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
  }

  static void clearSamples(Context context) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply();
  }

  /** Records a battery sample (throttled) and returns the full report text. */
  static String build(Context context, boolean includeUsage) {
    Battery battery = readBattery(context);
    recordSample(context, battery);
    StringBuilder out = new StringBuilder();
    out.append("Sakura 手機效能報告\n");
    out.append("產生時間: ").append(time(System.currentTimeMillis())).append('\n');
    out.append("Sakura: ").append(appVersion(context)).append("\n\n");

    out.append("[裝置]\n");
    out.append("機型: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
        .append(" (").append(Build.DEVICE).append(")\n");
    out.append("Android: ").append(Build.VERSION.RELEASE)
        .append(" (API ").append(Build.VERSION.SDK_INT).append(")")
        .append(", 安全修補 ").append(Build.VERSION.SECURITY_PATCH).append('\n');
    String oneUi = oneUiVersion();
    if (oneUi != null) out.append("One UI: ").append(oneUi).append('\n');
    out.append("Build: ").append(Build.DISPLAY).append('\n');
    if (Build.VERSION.SDK_INT >= 31) {
      out.append("SoC: ").append(Build.SOC_MANUFACTURER).append(' ')
          .append(Build.SOC_MODEL).append('\n');
    }
    out.append("CPU 核心: ").append(Runtime.getRuntime().availableProcessors())
        .append(", ABI: ").append(join(Build.SUPPORTED_ABIS)).append('\n');
    out.append("開機運行時間: ").append(duration(SystemClock.elapsedRealtime())).append('\n');

    ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
    ActivityManager.MemoryInfo mem = new ActivityManager.MemoryInfo();
    am.getMemoryInfo(mem);
    double ramUsedPct = mem.totalMem > 0
        ? (mem.totalMem - mem.availMem) * 100.0 / mem.totalMem : 0;
    out.append("\n[記憶體]\n");
    out.append("RAM: 總 ").append(gb(mem.totalMem))
        .append(", 可用 ").append(gb(mem.availMem))
        .append(" (使用 ").append(String.format(Locale.US, "%.0f", ramUsedPct)).append("%)\n");
    out.append("低記憶體狀態: ").append(mem.lowMemory ? "是" : "否")
        .append(", 門檻 ").append(mb(mem.threshold)).append('\n');
    out.append("記憶體壓力: ").append(pressureLabel(ramUsedPct, mem.lowMemory)).append('\n');

    out.append("\n[儲存空間]\n");
    appendStorage(out, "內部儲存", Environment.getDataDirectory());
    File external = Environment.getExternalStorageDirectory();
    if (external != null && !external.equals(Environment.getDataDirectory())) {
      appendStorage(out, "外部儲存", external);
    }

    out.append("\n[電池]\n");
    if (battery.level >= 0) {
      out.append("電量: ").append(battery.level).append("%")
          .append(battery.charging ? " (充電中" + battery.pluggedLabel + ")" : " (未充電)")
          .append('\n');
    }
    out.append("健康: ").append(battery.healthLabel);
    if (battery.tempC > 0) {
      out.append(", 溫度 ").append(String.format(Locale.US, "%.1f", battery.tempC)).append("°C");
    }
    if (battery.voltageMv > 0) out.append(", 電壓 ").append(battery.voltageMv).append("mV");
    out.append('\n');
    BatteryManager bm = (BatteryManager) context.getSystemService(Context.BATTERY_SERVICE);
    if (bm != null) {
      int capacity = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
      long chargeCounter = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
      long currentNow = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
      long energy = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER);
      if (capacity > 0) out.append("系統容量讀數: ").append(capacity).append("%\n");
      if (chargeCounter > 0) {
        out.append("剩餘電量: ").append(chargeCounter / 1000).append(" mAh\n");
      }
      if (currentNow != Long.MIN_VALUE && currentNow != 0) {
        out.append("瞬時電流: ").append(currentNow / 1000).append(" mA\n");
      }
      if (energy > 0) out.append("剩餘能量: ").append(energy / 1000000).append(" mWh\n");
    }
    out.append(drainEstimate(context, battery));

    out.append("\n[顯示與熱狀態]\n");
    try {
      WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
      Display display = wm.getDefaultDisplay();
      DisplayMetrics metrics = new DisplayMetrics();
      display.getRealMetrics(metrics);
      out.append("螢幕: ").append(metrics.widthPixels).append('x').append(metrics.heightPixels)
          .append(", ").append(metrics.densityDpi).append("dpi")
          .append(", 更新率 ").append(String.format(Locale.US, "%.0f", display.getRefreshRate()))
          .append("Hz\n");
      Display.Mode mode = display.getMode();
      if (mode != null) {
        out.append("目前模式: ").append(mode.getPhysicalWidth()).append('x')
            .append(mode.getPhysicalHeight()).append(" @ ")
            .append(String.format(Locale.US, "%.0f", mode.getRefreshRate())).append("Hz\n");
      }
    } catch (Throwable ignored) {
    }
    PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
    if (pm != null) {
      out.append("省電模式: ").append(pm.isPowerSaveMode() ? "開" : "關")
          .append(", 螢幕互動: ").append(pm.isInteractive() ? "是" : "否").append('\n');
      if (Build.VERSION.SDK_INT >= 29) {
        out.append("熱狀態: ").append(thermalLabel(pm.getCurrentThermalStatus())).append('\n');
      }
      if (Build.VERSION.SDK_INT >= 30) {
        try {
          float headroom = pm.getThermalHeadroom(10);
          if (!Float.isNaN(headroom)) {
            out.append("熱餘裕(10秒預測): ")
                .append(String.format(Locale.US, "%.2f", headroom)).append('\n');
          }
        } catch (Throwable ignored) {
        }
      }
    }

    out.append("\n[網路]\n");
    out.append(networkLabel(context)).append('\n');

    out.append("\n[App 前景使用時間]\n");
    if (!includeUsage) {
      out.append("未包含（報告開關已關閉 App 用量）。\n");
    } else if (!hasUsageAccess(context)) {
      out.append("尚未授權「使用情形存取權」，無法列出各 App 前景時間。\n")
          .append("在 Sakura 效能報告卡按「授權 App 用量」開啟後再重新整理。\n");
    } else {
      appendUsage(out, context, 24L * 3600L * 1000L, "最近 24 小時");
      appendUsage(out, context, 7L * 24L * 3600L * 1000L, "最近 7 天");
    }

    out.append("\n備註: 本報告只含裝置數字與（授權後）App 名稱/前景時間，")
        .append("不含聊天內容、帳號或裝置序號。");
    return out.toString();
  }


  // ---- structured snapshot for the 1.0.4 visual dashboard -------------------

  /** One app's foreground time, for the dashboard bar chart. */
  static final class AppUsage {
    final String label;
    final String packageName;
    final long foregroundMs;
    AppUsage(String label, String packageName, long foregroundMs) {
      this.label = label; this.packageName = packageName; this.foregroundMs = foregroundMs;
    }
  }

  /** Numeric device state for charts; mirrors what {@link #build} prints. */
  static final class Snapshot {
    int batteryLevel = -1;
    boolean charging;
    String pluggedLabel = "";
    String healthLabel = "未知";
    float tempC;
    int voltageMv;
    long currentMa;
    boolean hasCurrent;
    double drainPerHour = -1;
    long ramTotal, ramAvail;
    double ramUsedPct;
    boolean lowMemory;
    String pressureLabel = "";
    long storageTotal, storageFree;
    double storageUsedPct;
    float refreshRate;
    int thermalStatus = -1;
    String thermalLabel = "未知";
    boolean powerSave;
    String networkLabel = "";
    String deviceLabel = "";
    String androidLabel = "";
    long uptimeMs;
    /** Battery samples {epochMs, level, charging, tempDeciC}, oldest first. */
    List<long[]> batterySamples = new ArrayList<>();
    List<AppUsage> topApps24h = new ArrayList<>();
    boolean usageGranted;
    /** Per-section failures, shown on the dashboard instead of blanking it. */
    String error = "";
  }

  /** Reads current device state (records a throttled battery sample too). */
  static Snapshot snapshot(Context context, boolean includeUsage) {
    Snapshot snap = new Snapshot();
    Battery battery = readBattery(context);
    recordSample(context, battery);
    snap.batteryLevel = battery.level;
    snap.charging = battery.charging;
    snap.pluggedLabel = battery.pluggedLabel;
    snap.healthLabel = battery.healthLabel;
    snap.tempC = battery.tempC;
    snap.voltageMv = battery.voltageMv;
    BatteryManager bm = (BatteryManager) context.getSystemService(Context.BATTERY_SERVICE);
    if (bm != null) {
      long currentNow = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
      if (currentNow != Long.MIN_VALUE && currentNow != 0) {
        snap.currentMa = currentNow / 1000;
        snap.hasCurrent = true;
      }
    }
    snap.batterySamples = readSamples(
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE));
    snap.drainPerHour = drainPerHour(snap.batterySamples, battery);

    ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
    ActivityManager.MemoryInfo mem = new ActivityManager.MemoryInfo();
    am.getMemoryInfo(mem);
    snap.ramTotal = mem.totalMem;
    snap.ramAvail = mem.availMem;
    snap.ramUsedPct = mem.totalMem > 0
        ? (mem.totalMem - mem.availMem) * 100.0 / mem.totalMem : 0;
    snap.lowMemory = mem.lowMemory;
    snap.pressureLabel = pressureLabel(snap.ramUsedPct, mem.lowMemory);

    try {
      StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
      snap.storageTotal = stat.getTotalBytes();
      snap.storageFree = stat.getAvailableBytes();
      snap.storageUsedPct = snap.storageTotal > 0
          ? (snap.storageTotal - snap.storageFree) * 100.0 / snap.storageTotal : 0;
    } catch (Throwable ignored) {
    }

    try {
      WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
      snap.refreshRate = wm.getDefaultDisplay().getRefreshRate();
    } catch (Throwable ignored) {
    }
    PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
    if (pm != null) {
      snap.powerSave = pm.isPowerSaveMode();
      if (Build.VERSION.SDK_INT >= 29) {
        snap.thermalStatus = pm.getCurrentThermalStatus();
        snap.thermalLabel = thermalLabel(snap.thermalStatus);
      }
    }
    snap.networkLabel = networkLabel(context);
    snap.deviceLabel = Build.MANUFACTURER + " " + Build.MODEL;
    String oneUi = oneUiVersion();
    snap.androidLabel = "Android " + Build.VERSION.RELEASE
        + (oneUi != null ? " · One UI " + oneUi : "");
    snap.uptimeMs = SystemClock.elapsedRealtime();
    snap.usageGranted = hasUsageAccess(context);
    if (includeUsage && snap.usageGranted) {
      try {
        snap.topApps24h = topApps(context, 24L * 3600L * 1000L, 8);
      } catch (Throwable error) {
        snap.error = "App 用量讀取失敗：" + error.getClass().getSimpleName();
      }
    }
    if (snap.batteryLevel < 0) snap.error = joinError(snap.error, "電池讀數無法取得");
    if (snap.ramTotal <= 0) snap.error = joinError(snap.error, "記憶體讀數無法取得");
    if (snap.storageTotal <= 0) snap.error = joinError(snap.error, "儲存讀數無法取得");
    return snap;
  }

  private static String joinError(String existing, String add) {
    return existing == null || existing.isEmpty() ? add : existing + "；" + add;
  }

  private static double drainPerHour(List<long[]> samples, Battery battery) {
    if (battery.charging || battery.level < 0) return -1;
    long now = System.currentTimeMillis();
    for (long[] s : samples) {
      long age = now - s[0];
      if (s[2] == 0 && age >= 30L * 60L * 1000L && age <= 24L * 3600L * 1000L
          && s[1] > battery.level) {
        return (s[1] - battery.level) / (age / 3600000.0);
      }
    }
    return -1;
  }

  static List<AppUsage> topApps(Context context, long windowMs, int limit) {
    List<AppUsage> result = new ArrayList<>();
    UsageStatsManager manager =
        (UsageStatsManager) context.getSystemService(Context.USAGE_STATS_SERVICE);
    if (manager == null) return result;
    long end = System.currentTimeMillis();
    List<UsageStats> stats = manager.queryUsageStats(
        UsageStatsManager.INTERVAL_DAILY, end - windowMs, end);
    Map<String, Long> totals = new HashMap<>();
    if (stats != null) {
      for (UsageStats stat : stats) {
        long foreground = stat.getTotalTimeInForeground();
        if (foreground > 0) totals.merge(stat.getPackageName(), foreground, Long::sum);
      }
    }
    List<Map.Entry<String, Long>> sorted = new ArrayList<>(totals.entrySet());
    sorted.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
    PackageManager pm = context.getPackageManager();
    for (Map.Entry<String, Long> entry : sorted) {
      if (result.size() >= limit) break;
      result.add(new AppUsage(appLabel(pm, entry.getKey()), entry.getKey(), entry.getValue()));
    }
    return result;
  }

  static String formatGb(long bytes) { return gb(bytes); }
  static String formatDuration(long ms) { return duration(ms); }

  // ---- battery -------------------------------------------------------------

  private static final class Battery {
    int level = -1;
    boolean charging;
    String pluggedLabel = "";
    String healthLabel = "未知";
    float tempC;
    int voltageMv;
  }

  private static Battery readBattery(Context context) {
    Battery battery = new Battery();
    Intent intent = context.registerReceiver(null,
        new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    if (intent == null) return battery;
    int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
    int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
    if (level >= 0 && scale > 0) battery.level = Math.round(level * 100f / scale);
    int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
    battery.charging = status == BatteryManager.BATTERY_STATUS_CHARGING
        || status == BatteryManager.BATTERY_STATUS_FULL;
    int plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
    battery.pluggedLabel = plugged == BatteryManager.BATTERY_PLUGGED_AC ? ", AC"
        : plugged == BatteryManager.BATTERY_PLUGGED_USB ? ", USB"
        : plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS ? ", 無線" : "";
    int health = intent.getIntExtra(BatteryManager.EXTRA_HEALTH, -1);
    battery.healthLabel = health == BatteryManager.BATTERY_HEALTH_GOOD ? "良好"
        : health == BatteryManager.BATTERY_HEALTH_OVERHEAT ? "過熱"
        : health == BatteryManager.BATTERY_HEALTH_DEAD ? "損壞"
        : health == BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE ? "電壓過高"
        : health == BatteryManager.BATTERY_HEALTH_COLD ? "過冷" : "未知";
    int temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
    if (temp > 0) battery.tempC = temp / 10f;
    battery.voltageMv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
    return battery;
  }

  private static void recordSample(Context context, Battery battery) {
    if (battery.level < 0) return;
    long now = System.currentTimeMillis();
    SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    List<long[]> samples = readSamples(prefs);
    if (!samples.isEmpty() && now - samples.get(samples.size() - 1)[0] < SAMPLE_MIN_GAP_MS) {
      return;
    }
    samples.add(new long[] {now, battery.level, battery.charging ? 1 : 0,
        Math.round(battery.tempC * 10)});
    samples.removeIf(s -> now - s[0] > SAMPLE_KEEP_MS);
    while (samples.size() > 500) samples.remove(0);
    StringBuilder stored = new StringBuilder();
    for (long[] s : samples) {
      if (stored.length() > 0) stored.append(';');
      stored.append(s[0]).append(',').append(s[1]).append(',')
          .append(s[2]).append(',').append(s[3]);
    }
    prefs.edit().putString(KEY_SAMPLES, stored.toString()).apply();
  }

  private static List<long[]> readSamples(SharedPreferences prefs) {
    List<long[]> samples = new ArrayList<>();
    String stored = prefs.getString(KEY_SAMPLES, "");
    if (stored == null || stored.isEmpty()) return samples;
    for (String part : stored.split(";")) {
      String[] fields = part.split(",");
      if (fields.length < 3) continue;
      try {
        samples.add(new long[] {Long.parseLong(fields[0]), Long.parseLong(fields[1]),
            Long.parseLong(fields[2]),
            fields.length > 3 ? Long.parseLong(fields[3]) : 0});
      } catch (NumberFormatException ignored) {
      }
    }
    return samples;
  }

  private static String drainEstimate(Context context, Battery battery) {
    SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    List<long[]> samples = readSamples(prefs);
    StringBuilder out = new StringBuilder();
    out.append("電池取樣: ").append(samples.size()).append(" 筆（開啟本頁時記錄，保留 7 天）\n");
    if (battery.charging) {
      out.append("耗電估算: 目前充電中，拔掉充電並隔一段時間再開本頁可估算放電速率。\n");
      return out.toString();
    }
    long now = System.currentTimeMillis();
    long[] best = null;
    for (long[] s : samples) {
      long age = now - s[0];
      // Prefer the oldest non-charging sample 30min..24h ago with higher level.
      if (s[2] == 0 && age >= 30L * 60L * 1000L && age <= 24L * 3600L * 1000L
          && s[1] > battery.level) {
        best = s;
        break;
      }
    }
    if (best == null) {
      out.append("耗電估算: 取樣不足（需相隔 30 分鐘以上、未充電的兩次開啟），")
          .append("之後再回來重新整理。\n");
      return out.toString();
    }
    double hours = (now - best[0]) / 3600000.0;
    double drainPerHour = (best[1] - battery.level) / hours;
    out.append("耗電估算: 約 ").append(String.format(Locale.US, "%.1f", drainPerHour))
        .append("%/小時（").append(best[1]).append("% → ").append(battery.level)
        .append("%，").append(String.format(Locale.US, "%.1f", hours)).append(" 小時）");
    if (drainPerHour > 0) {
      out.append("，以此速率約可再用 ")
          .append(String.format(Locale.US, "%.1f", battery.level / drainPerHour))
          .append(" 小時");
    }
    out.append("。此為開啟本頁取樣的粗估，含待機與使用混合。\n");
    return out.toString();
  }

  // ---- usage stats -----------------------------------------------------------

  private static void appendUsage(StringBuilder out, Context context, long windowMs,
      String label) {
    UsageStatsManager manager =
        (UsageStatsManager) context.getSystemService(Context.USAGE_STATS_SERVICE);
    if (manager == null) return;
    long end = System.currentTimeMillis();
    List<UsageStats> stats = manager.queryUsageStats(
        UsageStatsManager.INTERVAL_DAILY, end - windowMs, end);
    Map<String, Long> totals = new HashMap<>();
    if (stats != null) {
      for (UsageStats stat : stats) {
        long foreground = stat.getTotalTimeInForeground();
        if (foreground > 0) {
          totals.merge(stat.getPackageName(), foreground, Long::sum);
        }
      }
    }
    List<Map.Entry<String, Long>> sorted = new ArrayList<>(totals.entrySet());
    sorted.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
    out.append(label).append(" Top App（前景時間）:\n");
    if (sorted.isEmpty()) {
      out.append("  無資料\n");
      return;
    }
    PackageManager pm = context.getPackageManager();
    int shown = 0;
    for (Map.Entry<String, Long> entry : sorted) {
      if (shown++ >= 10) break;
      out.append("  ").append(appLabel(pm, entry.getKey()))
          .append(": ").append(duration(entry.getValue())).append('\n');
    }
  }

  private static String appLabel(PackageManager pm, String packageName) {
    try {
      ApplicationInfo info = pm.getApplicationInfo(packageName, 0);
      CharSequence label = pm.getApplicationLabel(info);
      if (label != null && label.length() > 0) return label.toString();
    } catch (Throwable ignored) {
    }
    return packageName;
  }

  // ---- helpers ---------------------------------------------------------------

  private static String oneUiVersion() {
    String raw = systemProperty("ro.build.version.oneui");
    if (raw != null && !raw.isEmpty()) {
      try {
        int value = Integer.parseInt(raw);
        return (value / 10000) + "." + ((value / 100) % 100);
      } catch (NumberFormatException ignored) {
        return raw;
      }
    }
    String sem = systemProperty("ro.build.version.sem");
    return sem == null || sem.isEmpty() ? null : sem;
  }

  private static String systemProperty(String key) {
    try {
      Class<?> clazz = Class.forName("android.os.SystemProperties");
      Method get = clazz.getMethod("get", String.class);
      Object value = get.invoke(null, key);
      return value == null ? null : value.toString();
    } catch (Throwable ignored) {
      return null;
    }
  }

  private static String networkLabel(Context context) {
   try {
    ConnectivityManager cm =
        (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
    if (cm == null) return "未知";
    Network network = cm.getActiveNetwork();
    if (network == null) return "無連線";
    NetworkCapabilities caps = cm.getNetworkCapabilities(network);
    if (caps == null) return "已連線（類型未知）";
    String type = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi"
        : caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? "行動網路"
        : caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ? "乙太網路"
        : caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ? "VPN" : "其他";
    StringBuilder label = new StringBuilder(type);
    label.append(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        ? "，可上網" : "，無網際網路能力");
    if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) {
      label.append("，計量連線");
    }
    if (caps.getLinkDownstreamBandwidthKbps() > 0) {
      label.append("，下行估計 ").append(caps.getLinkDownstreamBandwidthKbps() / 1000)
          .append(" Mbps");
    }
    return label.toString();
   } catch (Throwable error) {
    // 1.2.1: missing ACCESS_NETWORK_STATE used to throw here and blank the
    // whole dashboard; degrade to a visible reason instead.
    return "網路狀態無法讀取（" + error.getClass().getSimpleName() + "）";
   }
  }

  private static void appendStorage(StringBuilder out, String label, File path) {
    try {
      StatFs stat = new StatFs(path.getPath());
      long total = stat.getTotalBytes();
      long free = stat.getAvailableBytes();
      out.append(label).append(": 總 ").append(gb(total))
          .append(", 可用 ").append(gb(free))
          .append(" (使用 ").append(total > 0
              ? String.format(Locale.US, "%.0f", (total - free) * 100.0 / total) : "?")
          .append("%)\n");
    } catch (Throwable ignored) {
      out.append(label).append(": 無法讀取\n");
    }
  }

  private static String pressureLabel(double usedPct, boolean lowMemory) {
    if (lowMemory || usedPct >= 92) return "高";
    if (usedPct >= 82) return "中高";
    if (usedPct >= 65) return "中";
    return "低";
  }

  private static String thermalLabel(int status) {
    switch (status) {
      case PowerManager.THERMAL_STATUS_NONE: return "正常 (NONE)";
      case PowerManager.THERMAL_STATUS_LIGHT: return "輕微 (LIGHT)";
      case PowerManager.THERMAL_STATUS_MODERATE: return "中度 (MODERATE)";
      case PowerManager.THERMAL_STATUS_SEVERE: return "嚴重 (SEVERE)";
      case PowerManager.THERMAL_STATUS_CRITICAL: return "危急 (CRITICAL)";
      case PowerManager.THERMAL_STATUS_EMERGENCY: return "緊急 (EMERGENCY)";
      case PowerManager.THERMAL_STATUS_SHUTDOWN: return "即將關機 (SHUTDOWN)";
      default: return "未知 (" + status + ")";
    }
  }

  private static String appVersion(Context context) {
    try {
      return context.getPackageManager()
          .getPackageInfo(context.getPackageName(), 0).versionName;
    } catch (Throwable ignored) {
      return "?";
    }
  }

  private static String join(String[] values) {
    return values == null ? "" : String.join(", ", values);
  }

  private static String gb(long bytes) {
    return String.format(Locale.US, "%.1fGB", bytes / 1073741824.0);
  }

  private static String mb(long bytes) {
    return (bytes / 1048576) + "MB";
  }

  private static String duration(long ms) {
    long minutes = ms / 60000;
    if (minutes < 60) return minutes + " 分鐘";
    long hours = minutes / 60;
    if (hours < 48) return hours + " 小時 " + (minutes % 60) + " 分鐘";
    return (hours / 24) + " 天 " + (hours % 24) + " 小時";
  }

  private static String time(long epochMs) {
    return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.TAIWAN)
        .format(new Date(epochMs));
  }
}
