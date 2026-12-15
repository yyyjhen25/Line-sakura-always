package tw.yuzhen.sakuraalways;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Optional root helpers for the 1.0.4 dashboard. Root is NEVER requested
 * automatically: {@link #suBinaryPresent()} only stats well-known paths,
 * and the single entry point that spawns {@code su} is {@link #requestRoot()}
 * behind an explicit user tap. Commands are fixed strings; the only
 * interpolated value is a package name validated against a strict pattern
 * and a denylist. Read-only first (dumpsys), cache trim and force-stop
 * only behind confirmation dialogs in the UI.
 */
final class RootTools {
  private RootTools() {}

  private static final String[] SU_PATHS = {
      "/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su",
      "/data/adb/magisk/su", "/system/bin/.ext/.su", "/vendor/bin/su"
  };
  private static final Pattern PACKAGE_PATTERN =
      Pattern.compile("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$");
  /** Never force-stop these from the dashboard, root or not. */
  private static final String[] FORCE_STOP_DENY = {
      "android", "com.android.systemui", "com.android.phone",
      "com.android.settings", "tw.yuzhen.sakuraalways"
  };
  private static final int MAX_OUTPUT_CHARS = 256 * 1024;

  /** Passive check only: does an su binary exist? Spawns nothing. */
  static boolean suBinaryPresent() {
    for (String path : SU_PATHS) {
      try {
        if (new File(path).exists()) return true;
      } catch (Throwable ignored) {
      }
    }
    return false;
  }

  static final class Result {
    final boolean ok;
    final String output;
    Result(boolean ok, String output) {
      this.ok = ok;
      this.output = output == null ? "" : output;
    }
  }

  /** Runs one fixed command through su. Call ONLY from a user tap. */
  private static Result runSu(String command, long timeoutSeconds) {
    Process process = null;
    try {
      process = new ProcessBuilder("su", "-c", command)
          .redirectErrorStream(true)
          .start();
      StringBuilder out = new StringBuilder();
      try (BufferedReader reader = new BufferedReader(new InputStreamReader(
          process.getInputStream(), StandardCharsets.UTF_8))) {
        char[] buffer = new char[4096];
        int read;
        while ((read = reader.read(buffer)) > 0) {
          if (out.length() < MAX_OUTPUT_CHARS) out.append(buffer, 0, read);
        }
      }
      boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
      if (!finished) {
        process.destroyForcibly();
        return new Result(false, "指令逾時");
      }
      return new Result(process.exitValue() == 0, out.toString().trim());
    } catch (Throwable error) {
      return new Result(false, error.getClass().getSimpleName());
    } finally {
      if (process != null) process.destroy();
    }
  }

  /** User-tapped root request: verifies uid=0. Returns summary or error. */
  static Result requestRoot() {
    Result result = runSu("id", 20);
    if (result.ok && result.output.contains("uid=0")) {
      return new Result(true, result.output);
    }
    return new Result(false, result.output.isEmpty() ? "未取得 Root 授權" : result.output);
  }

  /** Read-only: dumpsys battery (key lines only, capped). */
  static Result batteryDump() {
    Result result = runSu("dumpsys battery", 15);
    if (!result.ok) return result;
    StringBuilder kept = new StringBuilder();
    for (String line : result.output.split("\n")) {
      String trimmed = line.trim();
      if (trimmed.startsWith("level:") || trimmed.startsWith("status:")
          || trimmed.startsWith("health:") || trimmed.startsWith("temperature:")
          || trimmed.startsWith("voltage:") || trimmed.startsWith("AC powered")
          || trimmed.startsWith("USB powered") || trimmed.startsWith("Wireless powered")
          || trimmed.startsWith("Max charging")) {
        kept.append(trimmed).append('\n');
      }
    }
    return new Result(true, kept.toString().trim());
  }

  /** One process row from dumpsys meminfo. */
  static final class ProcRow {
    final String process;
    final long pssKb;
    ProcRow(String process, long pssKb) {
      this.process = process;
      this.pssKb = pssKb;
    }
  }

  static final class MemInfo {
    final String summary;
    final List<ProcRow> top;
    MemInfo(String summary, List<ProcRow> top) {
      this.summary = summary;
      this.top = top;
    }
  }

  private static final Pattern PSS_LINE =
      Pattern.compile("^\\s*([\\d,]+)K:\\s+(\\S+)\\s+\\(pid\\s+\\d+.*$");

  /** Read-only: dumpsys meminfo summary + top processes by PSS. */
  static MemInfo memInfo(int topLimit) {
    Result result = runSu("dumpsys meminfo", 25);
    if (!result.ok) return new MemInfo("讀取失敗：" + result.output, new ArrayList<>());
    StringBuilder summary = new StringBuilder();
    List<ProcRow> rows = new ArrayList<>();
    boolean inPssSection = false;
    for (String line : result.output.split("\n")) {
      String trimmed = line.trim();
      if (trimmed.startsWith("Total PSS by process")) {
        inPssSection = true;
        continue;
      }
      if (inPssSection) {
        if (trimmed.startsWith("Total PSS by OOM") || trimmed.startsWith("Total RAM")) {
          inPssSection = false;
        } else {
          Matcher m = PSS_LINE.matcher(line);
          if (m.matches()) {
            try {
              long kb = Long.parseLong(m.group(1).replace(",", ""));
              rows.add(new ProcRow(m.group(2), kb));
            } catch (NumberFormatException ignored) {
            }
            continue;
          }
        }
      }
      if (trimmed.startsWith("Total RAM:") || trimmed.startsWith("Free RAM:")
          || trimmed.startsWith("Used RAM:") || trimmed.startsWith("Lost RAM:")
          || trimmed.startsWith("ZRAM:") || trimmed.startsWith("KSM:")
          || trimmed.startsWith("GPU:") || trimmed.startsWith("Graphics:")) {
        summary.append(trimmed).append('\n');
      }
    }
    rows.sort((a, b) -> Long.compare(b.pssKb, a.pssKb));
    if (rows.size() > topLimit) rows = new ArrayList<>(rows.subList(0, topLimit));
    return new MemInfo(summary.toString().trim(), rows);
  }

  /**
   * Trims app caches system-wide (pm trim-caches asks the system to free
   * cache space; it only deletes cache dirs, never app data). Confirm in UI
   * before calling.
   */
  static Result trimCaches() {
    return runSu("pm trim-caches 999999999999", 30);
  }

  static boolean canForceStop(String packageName) {
    if (packageName == null || !PACKAGE_PATTERN.matcher(packageName).matches()) return false;
    for (String denied : FORCE_STOP_DENY) {
      if (denied.equals(packageName)) return false;
    }
    return true;
  }

  /** Force-stop one validated package. Confirm in UI before calling. */
  static Result forceStop(String packageName) {
    if (!canForceStop(packageName)) {
      return new Result(false, "此程序不在可停止清單");
    }
    return runSu("am force-stop " + packageName, 15);
  }
}
