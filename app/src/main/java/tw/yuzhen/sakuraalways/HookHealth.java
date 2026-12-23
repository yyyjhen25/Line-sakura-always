package tw.yuzhen.sakuraalways;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hook health lights (1.6.9): one status row per feature, derived in the
 * settings app from the diagnostics LINE already reports (hook_status +
 * perf report) plus local toggles. No new hooks into LINE, no chat content:
 * the inputs are the same identifier/count-only lines the diagnostics page
 * already shows.
 *
 * <p>Levels: OK (green, verified working), DEGRADED (yellow, a fallback is
 * carrying the feature or a threshold is hit), FAILED (red, installed path
 * broken with no fallback), UNKNOWN (gray, not checked yet or switched off —
 * never shown as a failure).
 */
final class HookHealth {

  enum Level { OK, DEGRADED, FAILED, UNKNOWN }

  static final class Row {
    final String title;
    final Level level;
    final String detail;

    Row(String title, Level level, String detail) {
      this.title = title;
      this.level = level;
      this.detail = detail;
    }

    String levelLabel() {
      switch (level) {
        case OK: return "正常";
        case DEGRADED: return "降級";
        case FAILED: return "失敗";
        default: return "尚未檢查";
      }
    }
  }

  /** Local toggles the diagnostics text alone cannot tell us. */
  static final class Inputs {
    String hookStatus;
    String perfReport;
    boolean categoriesOn;
    boolean nativeMergeOn;
    boolean swipeBackOn;
    boolean effectOff;
    boolean weatherLinkOn;
    boolean perfDiagOn;
    boolean perfGuardOn;
  }

  private HookHealth() {}

  static List<Row> evaluate(Inputs in) {
    List<Row> rows = new ArrayList<>();
    rows.add(nativeCategories(in));
    // 1.6.12: LINE 設定頁注入 row removed at user request (feature kept).
    rows.add(swipeBack(in));
    rows.add(previewHandsOff(in));
    rows.add(fallingWeather(in));
    rows.add(dexKitProbe(in));
    rows.add(perfGuard(in));
    return rows;
  }

  /** One-line counts, e.g. for the card subtitle and copied diagnostics. */
  static String summaryText(List<Row> rows) {
    int ok = 0, degraded = 0, failed = 0, unknown = 0;
    for (Row row : rows) {
      switch (row.level) {
        case OK: ok++; break;
        case DEGRADED: degraded++; break;
        case FAILED: failed++; break;
        default: unknown++; break;
      }
    }
    StringBuilder out = new StringBuilder();
    out.append(ok).append(" 正常");
    if (degraded > 0) out.append("・").append(degraded).append(" 降級");
    if (failed > 0) out.append("・").append(failed).append(" 失敗");
    if (unknown > 0) out.append("・").append(unknown).append(" 尚未檢查");
    return out.toString();
  }

  /** Plain-text health block prepended to copied diagnostics. */
  static String reportText(List<Row> rows, String appVersion) {
    StringBuilder out = new StringBuilder("Hook 健康燈");
    if (appVersion != null && !appVersion.isEmpty()) {
      out.append("（").append(appVersion).append("）");
    }
    out.append(": ");
    out.append(summaryText(rows)).append('\n');
    for (Row row : rows) {
      out.append("  ").append(row.title).append(": ")
          .append(row.levelLabel()).append("（").append(row.detail).append("）\n");
    }
    return out.toString();
  }

  // ---- per-feature derivation ----------------------------------------------

  private static Row nativeCategories(Inputs in) {
    String title = "原生分類錨點";
    if (!in.categoriesOn || !in.nativeMergeOn) {
      return new Row(title, Level.UNKNOWN, "已關閉（分類／原生合併開關）");
    }
    String folderList = lineValue(in.hookStatus, "folder-list");
    if (folderList == null || folderList.startsWith("not attempted")) {
      return new Row(title, Level.UNKNOWN, "開 LINE 聊天分頁後回來查看");
    }
    String profile = lineValue(in.hookStatus, "anchor-profile");
    String profileNote = profile == null || profile.isEmpty()
        ? "" : "・錨點 " + firstToken(profile);
    String source = lineValue(in.hookStatus, "anchor-source");
    if (source != null && !source.isEmpty()) {
      profileNote += "（" + firstToken(source) + "）";
    }
    if (folderList.contains("FAILED") || folderList.contains("overlay fallback")) {
      return new Row(title, Level.DEGRADED,
          "錨點未命中，懸浮分類列 fallback 中" + profileNote);
    }
    if (!folderList.startsWith("installed")) {
      return new Row(title, Level.UNKNOWN, "狀態不明，展開診斷查看 folder-list");
    }
    String failed = firstFailed(in.hookStatus,
        "folder-select", "click-intercept", "longpress-intercept");
    if (failed != null) {
      return new Row(title, Level.DEGRADED,
          "部分 hook 失敗（" + failed + "），原生列可能不完整" + profileNote);
    }
    if ("true".equals(lineValue(in.hookStatus, "native-active"))) {
      return new Row(title, Level.OK, "原生分類列運作中" + profileNote);
    }
    return new Row(title, Level.DEGRADED,
        "hook 已安裝、原生列尚未啟用（Labs 分類未開或未進聊天分頁）" + profileNote);
  }

  private static Row swipeBack(Inputs in) {
    String title = "右滑返回";
    if (!in.swipeBackOn) {
      return new Row(title, Level.UNKNOWN, "已關閉（動畫頁開關）");
    }
    String installed = lineValue(in.hookStatus, "anim-swipe-back");
    if (installed == null || installed.startsWith("not attempted")) {
      return new Row(title, Level.UNKNOWN, "開 LINE 後回來查看");
    }
    if (installed.contains("FAILED")) {
      return new Row(title, Level.FAILED, "hook 安裝失敗，展開診斷查看 anim-swipe-back");
    }
    int chat = intAfter(in.hookStatus, "anim-swipe-back-counts: chat=");
    int subpage = intAfter(in.hookStatus, "subpage=");
    int done = Math.max(0, chat) + Math.max(0, subpage);
    String mode = lineValue(in.hookStatus, "anim-swipe-mode");
    if (mode != null && mode.contains("snapshot-fallback") && done > 0) {
      return new Row(title, Level.DEGRADED,
          "快照揭示 fallback・已完成 " + done + " 次（聊天 " + Math.max(0, chat)
              + "・子頁 " + Math.max(0, subpage) + "）");
    }
    if (done > 0) {
      return new Row(title, Level.OK,
          "已完成 " + done + " 次（聊天 " + Math.max(0, chat)
              + "・子頁 " + Math.max(0, subpage) + "）");
    }
    return new Row(title, Level.UNKNOWN, "hook 已安裝，尚未實際右滑驗證");
  }

  private static Row previewHandsOff(Inputs in) {
    String title = "長按預覽 hands-off";
    String preview = lineValue(in.hookStatus, "anim-preview");
    if (preview == null) {
      return new Row(title, Level.UNKNOWN, "長按聊天預覽後回來查看");
    }
    int enters = intAfter(preview, "enters=");
    int exits = intAfter(preview, "exits=");
    int resets = intAfter(preview, "resets=");
    boolean exitPending = preview.contains("exitPending=true");
    if (enters <= 0) {
      return new Row(title, Level.UNKNOWN, "尚未檢查，長按聊天預覽開關後回來");
    }
    if (exitPending) {
      return new Row(title, Level.DEGRADED,
          "預覽已排除 " + enters + " 次，退出重置待回到聊天列表（若列表卡住請回報）");
    }
    if (exits > 0) {
      return new Row(title, Level.OK,
          "已排除進出 " + enters + "／" + exits + " 次・重置 " + Math.max(0, resets) + " 次");
    }
    return new Row(title, Level.UNKNOWN, "已記錄進入預覽，尚未記錄退出");
  }

  private static Row fallingWeather(Inputs in) {
    String title = "飄落／天氣連動";
    if (in.effectOff) {
      return new Row(title, Level.UNKNOWN, "已關閉（手動效果為關閉）");
    }
    int registered = intAfter(in.hookStatus, "registered=");
    boolean overlaySeen = registered > 0;
    String weather = lineValue(in.hookStatus, "weather-link");
    String state = weather == null ? null : tokenAfter(weather, "state=");
    if ("active".equals(state)) {
      String effect = tokenAfter(weather, "effect=");
      String detail = "天氣連動中" + (effect == null ? "" : "・效果 " + effect);
      return overlaySeen
          ? new Row(title, Level.OK, detail)
          : new Row(title, Level.DEGRADED, detail + "，但 LINE 尚未註冊 overlay");
    }
    if ("stale-fallback".equals(state)) {
      return new Row(title, Level.DEGRADED, "天氣資料過期，退回手動效果");
    }
    if ("no-data".equals(state)) {
      return new Row(title, Level.DEGRADED, "天氣連動開啟但尚無資料，使用手動效果");
    }
    if ("off".equals(state) || (weather == null && !in.weatherLinkOn)) {
      if (in.hookStatus == null) {
        return new Row(title, Level.UNKNOWN, "開 LINE 後回來查看");
      }
      return overlaySeen
          ? new Row(title, Level.OK, "手動效果運作中（overlay 已註冊 " + registered + "）")
          : new Row(title, Level.DEGRADED,
              "效果開啟但 LINE 尚未註冊 overlay（檢查每頁效果開關）");
    }
    // weather-link unknown / missing while the link is on locally.
    return new Row(title, Level.UNKNOWN, "開 LINE 後回來查看天氣連動狀態");
  }

  private static Row dexKitProbe(Inputs in) {
    String title = "DexKit 錨點";
    String probe = lineValue(in.hookStatus, "dexkit-probe");
    String source = lineValue(in.hookStatus, "anchor-source");
    if (probe == null) {
      return new Row(title, Level.UNKNOWN, "冷啟動 LINE 約 15 秒後回來查看");
    }
    if (probe.contains("pending")) {
      return new Row(title, Level.UNKNOWN, "解析等待中（冷啟動 LINE 約 15 秒）");
    }
    String cache = tokenAfter(probe, "cache=");
    String cacheNote = cache == null ? "" : "・cache=" + cache;
    String resolved = tokenAfter(probe, "resolved=");
    String takeover = tokenAfter(probe, "takeover=");
    // 1.6.11: DexKit anchors are primary. 接管中 = live anchors came from
    // DexKit; 備援 = manual anchors carry this process while a validated
    // DexKit resolution waits in cache for the next process.
    if ("dexkit".equals(source)) {
      String guards = tokenAfter(probe, "guards=");
      if ("none".equals(guards)) {
        return new Row(title, Level.DEGRADED,
            "接管中（core-only，點擊守衛缺）" + cacheNote);
      }
      return new Row(title, Level.OK, "接管中・原生分類錨點由 DexKit 解析" + cacheNote);
    }
    if (probe.contains("load=fail")) {
      if ("manual".equals(source)) {
        return new Row(title, Level.DEGRADED,
            "載入失敗・手動錨點備援中" + cacheNote);
      }
      return new Row(title, Level.FAILED,
          "載入失敗且無手動錨點（懸浮分類列 fallback）・" + firstToken(probe));
    }
    if (probe.contains("load=ok")) {
      if ("ok".equals(resolved)) {
        if ("next-process".equals(takeover)) {
          return new Row(title, Level.OK,
              "備援・已解析驗證，下次啟動接管（本程序手動錨點）" + cacheNote);
        }
        return new Row(title, Level.OK, "備援・已解析驗證" + cacheNote);
      }
      if ("partial".equals(resolved)) {
        String gates = tokenAfter(probe, "gates=");
        return new Row(title, Level.DEGRADED,
            "簽名不唯一未接管・手動錨點備援中" + cacheNote
                + (gates == null ? "" : "・gates=" + gates));
      }
      int yes = countOccurrences(probe, "/yes");
      int no = countOccurrences(probe, "/no");
      if (yes > 0 && no == 0) {
        return new Row(title, Level.OK,
            "備援・結構簽名全命中手動錨點" + cacheNote);
      }
      if (yes > 0 || no > 0) {
        return new Row(title, Level.DEGRADED,
            "簽名命中 " + yes + "／未命中 " + no + "・手動錨點備援中" + cacheNote);
      }
      return new Row(title, Level.DEGRADED, "載入成功但 resolved 無法解析" + cacheNote);
    }
    return new Row(title, Level.UNKNOWN, "狀態不明，展開診斷查看 dexkit-probe");
  }

  private static Row perfGuard(Inputs in) {
    String title = "效能守護";
    if (!in.perfGuardOn) {
      return new Row(title, Level.UNKNOWN, "已關閉（效能診斷卡開關）");
    }
    if (in.perfReport == null) {
      return new Row(title, Level.UNKNOWN, in.perfDiagOn
          ? "開 LINE 使用一段時間後按效能報告重新整理"
          : "效能診斷已關閉，無法判斷守護狀態");
    }
    Matcher heap = Pattern.compile("heap (\\d+)/(\\d+)MB").matcher(in.perfReport);
    if (!heap.find()) {
      return new Row(title, Level.UNKNOWN, "效能報告無 heap 數字，重新整理後再看");
    }
    long used = Long.parseLong(heap.group(1));
    long max = Math.max(1, Long.parseLong(heap.group(2)));
    long percent = used * 100 / max;
    boolean guardEvents = in.perfReport.contains("效能守護事件:")
        && !in.perfReport.contains("效能守護事件:\n  (無)");
    String eventNote = guardEvents ? "・已有守護事件（見效能報告）" : "";
    if (percent >= 92) {
      return new Row(title, Level.DEGRADED,
          "heap " + percent + "% 已達 92% 門檻（背景 60 秒將自動重啟）" + eventNote);
    }
    if (percent >= 85) {
      return new Row(title, Level.DEGRADED,
          "heap " + percent + "% 已達 85% 清快取／掃描降頻門檻" + eventNote);
    }
    return new Row(title, Level.OK, "守護開啟・heap " + percent + "%" + eventNote);
  }

  // ---- parsing helpers (identifier/count lines only) ------------------------

  /** Value after {@code "key:"} on its diagnostics line, trimmed; null if absent. */
  private static String lineValue(String text, String key) {
    if (text == null) return null;
    for (String line : text.split("\n")) {
      String trimmed = line.trim();
      if (trimmed.startsWith(key + ":")) {
        return trimmed.substring(key.length() + 1).trim();
      }
    }
    return null;
  }

  private static String firstFailed(String text, String... keys) {
    for (String key : keys) {
      String value = lineValue(text, key);
      if (value != null && value.contains("FAILED")) return key;
    }
    return null;
  }

  /** Integer right after {@code token}; -1 when absent/unparseable. */
  private static int intAfter(String text, String token) {
    if (text == null) return -1;
    int at = text.indexOf(token);
    if (at < 0) return -1;
    int start = at + token.length();
    int end = start;
    if (end < text.length() && text.charAt(end) == '-') end++;
    while (end < text.length() && Character.isDigit(text.charAt(end))) end++;
    if (end == start) return -1;
    try {
      return Integer.parseInt(text.substring(start, end));
    } catch (NumberFormatException ignored) {
      return -1;
    }
  }

  /** Whitespace-delimited token right after {@code token}; null when absent. */
  private static String tokenAfter(String text, String token) {
    if (text == null) return null;
    int at = text.indexOf(token);
    if (at < 0) return null;
    int start = at + token.length();
    int end = start;
    while (end < text.length() && !Character.isWhitespace(text.charAt(end))) end++;
    return end == start ? null : text.substring(start, end);
  }

  private static String firstToken(String value) {
    String trimmed = value.trim();
    int space = trimmed.indexOf(' ');
    return space < 0 ? trimmed : trimmed.substring(0, space);
  }

  private static int countOccurrences(String text, String needle) {
    int count = 0;
    int at = 0;
    while ((at = text.indexOf(needle, at)) >= 0) {
      count++;
      at += needle.length();
    }
    return count;
  }
}
