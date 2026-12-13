package tw.yuzhen.sakuraalways;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Build;
import android.util.Log;
import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Probe for a future "true native merge" of custom chat categories with LINE Labs chat folders.
 *
 * <p>Runs inside LINE on a background thread with a strict time budget. It only collects
 * structural identifiers — candidate class/enum/method names, dex string anchors, preference
 * KEY names and DB table/column names. It never reads chat names, chat ids or message content.
 * Results are broadcast to the settings app for display/copying.
 *
 * <p>DexKit (org.luckypray:dexkit, Apache-2.0) was considered: its AAR is ~1.5 MB with a
 * native lib that must be staged by path inside LINE (as Knot does), versus this module's
 * ~61 KB. For a probe, parsing dex string/type tables directly is enough; DexKit can be
 * adopted later for precise string-usage -> class mapping once we know the anchors exist.
 */
final class NativeProbe {

  static final String ACTION_REQUEST_PROBE = "tw.yuzhen.sakuraalways.REQUEST_PROBE";
  static final String ACTION_PROBE_RESULT = "tw.yuzhen.sakuraalways.PROBE_RESULT";

  private static final String TAG = "SakuraAlways";
  private static final long BUDGET_MS = 25_000L;
  private static final int MAX_CLASS_NAMES = 220;
  private static final int MAX_STRINGS = 220;
  private static final int MAX_ENUM_LOADS = 30;

  private static final Pattern CLASS_FILTER =
      Pattern.compile("(?i)folder|subtab|chattab|chatlist|chat_folder");
  private static final Pattern STRING_ANCHOR =
      Pattern.compile(
          "(?i)chat_?folder|chatfolder|subtab|folder_?type|popup_chat_folder|chat folders"
              + "|フォルダ|聊天室分類|分類夾|聊天資料夾");
  private static final Pattern KEY_FILTER = Pattern.compile("(?i)folder|subtab|lab");

  /** Known/likely non-obfuscated anchors (package names survive in Kotlin metadata strings). */
  private static final String[] KNOWN_CLASSES = {
    "com.linecorp.line.chat.tab.ui.header.ChatTabSubTabType",
    "com.linecorp.line.chat.tab.ui.subtab.chat.ChatListKt",
    "com.linecorp.line.chat.tab.ui.header.ChatTabHeaderIcon",
  };

  private static volatile boolean running;

  private NativeProbe() {}

  /** Auto-run once per LINE version; manual requests always run. */
  static synchronized void maybeAutoRun(Context context, ClassLoader classLoader) {
    try {
      String version = lineVersion(context);
      SharedPreferences prefs =
          context.getSharedPreferences("sakura_probe", Context.MODE_PRIVATE);
      if (version.equals(prefs.getString("autoProbedVersion", ""))) return;
      prefs.edit().putString("autoProbedVersion", version).apply();
      runAsync(context, classLoader);
    } catch (Throwable t) {
      Log.w(TAG, "probe auto-run check failed", t);
    }
  }

  static synchronized void runAsync(Context context, ClassLoader classLoader) {
    if (running) return;
    running = true;
    Context app = context.getApplicationContext();
    Thread thread =
        new Thread(
            () -> {
              try {
                String report = collect(app, classLoader);
                sendResult(app, report);
              } catch (Throwable t) {
                Log.w(TAG, "probe failed", t);
                try {
                  sendResult(app, "探測失敗: " + t + "\n");
                } catch (Throwable ignored) {
                }
              } finally {
                running = false;
              }
            },
            "SakuraProbe");
    thread.setDaemon(true);
    thread.start();
  }

  private static String lineVersion(Context context) {
    try {
      PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
      return info.versionName + " (" + info.getLongVersionCode() + ")";
    } catch (Throwable t) {
      return "unknown";
    }
  }

  private static String collect(Context context, ClassLoader classLoader) {
    long deadline = System.currentTimeMillis() + BUDGET_MS;
    StringBuilder out = new StringBuilder();
    out.append("Sakura Always 原生分類探測 0.5.0-probe\n");
    out.append("時間: ")
        .append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.TAIWAN).format(new Date()))
        .append("\nLINE 版本: ")
        .append(lineVersion(context))
        .append("\nAndroid SDK: ")
        .append(Build.VERSION.SDK_INT)
        .append("  ABI: ")
        .append(Arrays.toString(Build.SUPPORTED_ABIS))
        .append("\n\n");

    sectionKnownClasses(out, classLoader);
    DexScan scan = scanDex(context, deadline);
    out.append("[Dex 掃描] dex=").append(scan.dexCount)
        .append(" strings=").append(scan.stringCount)
        .append(" types=").append(scan.typeCount)
        .append(scan.truncated ? " (逾時截斷)" : "")
        .append("\n\n");

    out.append("[候選類別名 folder/subtab/chattab/chatlist] 共 ")
        .append(scan.classNames.size()).append("\n");
    for (String name : scan.classNames) out.append("  ").append(name).append("\n");
    out.append("\n");

    sectionEnums(out, classLoader, scan.classNames);

    out.append("[字串錨點] 共 ").append(scan.strings.size()).append("\n");
    for (String s : scan.strings) out.append("  ").append(s).append("\n");
    out.append("\n");

    sectionPrefs(out, context);
    sectionDb(out, context);
    out.append("[完成] 僅含類別/方法/鍵名/表名，無聊天名稱或 ID。\n");
    return out.toString();
  }

  // ---- known classes -------------------------------------------------------

  private static void sectionKnownClasses(StringBuilder out, ClassLoader classLoader) {
    out.append("[已知候選類別]\n");
    for (String name : KNOWN_CLASSES) {
      try {
        Class<?> cls = Class.forName(name, false, classLoader);
        out.append("FOUND ").append(name)
            .append(cls.isEnum() ? " (enum)" : "")
            .append(" super=").append(cls.getSuperclass() != null
                ? cls.getSuperclass().getName() : "-")
            .append("\n");
        dumpEnumConstants(out, cls);
        dumpMembers(out, cls);
      } catch (Throwable t) {
        out.append("MISSING ").append(name).append(" (").append(t.getClass().getSimpleName())
            .append(")\n");
      }
    }
    out.append("\n");
  }

  private static void dumpEnumConstants(StringBuilder out, Class<?> cls) {
    try {
      Object[] constants = cls.getEnumConstants();
      if (constants == null) return;
      out.append("  constants:");
      for (Object c : constants) out.append(" ").append(((Enum<?>) c).name());
      out.append("\n");
    } catch (Throwable t) {
      out.append("  constants: <").append(t.getClass().getSimpleName()).append(">\n");
    }
  }

  private static void dumpMembers(StringBuilder out, Class<?> cls) {
    try {
      int shown = 0;
      for (Field f : cls.getDeclaredFields()) {
        if (f.isSynthetic() || shown++ >= 40) continue;
        out.append("  field ").append(f.getName()).append(": ").append(f.getType().getName())
            .append(Modifier.isStatic(f.getModifiers()) ? " static" : "").append("\n");
      }
      shown = 0;
      for (Method m : cls.getDeclaredMethods()) {
        if (m.isSynthetic() || m.isBridge() || shown++ >= 60) continue;
        out.append("  method ").append(m.getName()).append("(");
        Class<?>[] params = m.getParameterTypes();
        for (int i = 0; i < params.length; i++) {
          if (i > 0) out.append(",");
          out.append(params[i].getSimpleName());
        }
        out.append("): ").append(m.getReturnType().getSimpleName())
            .append(Modifier.isStatic(m.getModifiers()) ? " static" : "").append("\n");
      }
    } catch (Throwable t) {
      out.append("  members: <").append(t.getClass().getSimpleName()).append(">\n");
    }
  }

  private static void sectionEnums(StringBuilder out, ClassLoader classLoader, Set<String> names) {
    out.append("[疑似 enum 類別載入]\n");
    int loads = 0;
    for (String name : names) {
      if (loads >= MAX_ENUM_LOADS) break;
      String simple = name.substring(name.lastIndexOf('.') + 1);
      if (!Pattern.compile("(?i)(subtab|folder|chattab).*type|.*folder$|.*subtab$")
              .matcher(simple).matches()) {
        continue;
      }
      loads++;
      try {
        Class<?> cls = Class.forName(name, false, classLoader);
        out.append(cls.isEnum() ? "ENUM " : "CLASS ").append(name).append("\n");
        if (cls.isEnum()) dumpEnumConstants(out, cls);
      } catch (Throwable t) {
        out.append("LOAD-FAIL ").append(name).append(" (")
            .append(t.getClass().getSimpleName()).append(")\n");
      }
    }
    if (loads == 0) out.append("  (無符合命名模式的候選)\n");
    out.append("\n");
  }

  // ---- dex parsing ---------------------------------------------------------

  private static final class DexScan {
    int dexCount;
    int stringCount;
    int typeCount;
    boolean truncated;
    final Set<String> classNames = new TreeSet<>();
    final Set<String> strings = new TreeSet<>();
  }

  private static DexScan scanDex(Context context, long deadline) {
    DexScan scan = new DexScan();
    List<String> apks = new ArrayList<>();
    try {
      ApplicationInfo info = context.getApplicationInfo();
      if (info.sourceDir != null) apks.add(info.sourceDir);
      if (info.splitSourceDirs != null) apks.addAll(Arrays.asList(info.splitSourceDirs));
    } catch (Throwable ignored) {
    }
    for (String apk : apks) {
      if (System.currentTimeMillis() > deadline) {
        scan.truncated = true;
        break;
      }
      try (ZipFile zip = new ZipFile(apk)) {
        java.util.Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements()) {
          ZipEntry entry = entries.nextElement();
          String name = entry.getName();
          if (!name.matches("classes\\d*\\.dex")) continue;
          if (System.currentTimeMillis() > deadline) {
            scan.truncated = true;
            break;
          }
          try (InputStream in = zip.getInputStream(entry)) {
            byte[] dex = readAll(in, 96 * 1024 * 1024);
            if (dex != null) parseDex(dex, scan, deadline);
          } catch (Throwable ignored) {
          }
        }
      } catch (Throwable ignored) {
      }
    }
    return scan;
  }

  private static byte[] readAll(InputStream in, int max) throws Exception {
    java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
    byte[] chunk = new byte[65536];
    int n;
    while ((n = in.read(chunk)) > 0) {
      buffer.write(chunk, 0, n);
      if (buffer.size() > max) return null;
    }
    return buffer.toByteArray();
  }

  private static void parseDex(byte[] dex, DexScan scan, long deadline) {
    if (dex.length < 112 || dex[0] != 'd' || dex[1] != 'e' || dex[2] != 'x') return;
    int stringIdsSize = u32(dex, 56);
    int stringIdsOff = u32(dex, 60);
    int typeIdsSize = u32(dex, 64);
    int typeIdsOff = u32(dex, 68);
    if (stringIdsSize <= 0 || stringIdsOff <= 0 || stringIdsOff + stringIdsSize * 4 > dex.length) {
      return;
    }
    scan.dexCount++;
    scan.stringCount += stringIdsSize;
    scan.typeCount += Math.max(0, typeIdsSize);

    String[] strings = new String[stringIdsSize];
    for (int i = 0; i < stringIdsSize; i++) {
      if ((i & 0x1FFF) == 0 && System.currentTimeMillis() > deadline) {
        scan.truncated = true;
        break;
      }
      int off = u32(dex, stringIdsOff + i * 4);
      String s = readDexString(dex, off);
      strings[i] = s;
      if (s != null && s.length() <= 140 && scan.strings.size() < MAX_STRINGS
          && STRING_ANCHOR.matcher(s).find()) {
        scan.strings.add(s.replace('\n', ' '));
      }
    }
    if (typeIdsSize > 0 && typeIdsOff > 0 && typeIdsOff + typeIdsSize * 4 <= dex.length) {
      for (int i = 0; i < typeIdsSize; i++) {
        if ((i & 0x1FFF) == 0 && System.currentTimeMillis() > deadline) {
          scan.truncated = true;
          break;
        }
        int descriptorIdx = u32(dex, typeIdsOff + i * 4);
        if (descriptorIdx < 0 || descriptorIdx >= strings.length) continue;
        String descriptor = strings[descriptorIdx];
        if (descriptor == null || descriptor.length() < 3
            || descriptor.charAt(0) != 'L'
            || descriptor.charAt(descriptor.length() - 1) != ';') {
          continue;
        }
        String className = descriptor.substring(1, descriptor.length() - 1).replace('/', '.');
        if (scan.classNames.size() < MAX_CLASS_NAMES
            && CLASS_FILTER.matcher(className).find()) {
          scan.classNames.add(className);
        }
      }
    }
  }

  private static int u32(byte[] b, int off) {
    if (off < 0 || off + 4 > b.length) return -1;
    return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8) | ((b[off + 2] & 0xFF) << 16)
        | ((b[off + 3] & 0xFF) << 24);
  }

  private static String readDexString(byte[] dex, int off) {
    if (off < 0 || off >= dex.length) return null;
    int pos = off;
    // Skip uleb128 utf16 length.
    while (pos < dex.length && (dex[pos] & 0x80) != 0) pos++;
    pos++;
    int start = pos;
    while (pos < dex.length && dex[pos] != 0 && pos - start < 512) pos++;
    if (pos >= dex.length) return null;
    // MUTF-8 is close enough to UTF-8 for identifier/anchor matching.
    return new String(dex, start, pos - start, StandardCharsets.UTF_8);
  }

  // ---- prefs keys / DB schema (names only) ---------------------------------

  private static void sectionPrefs(StringBuilder out, Context context) {
    out.append("[SharedPreferences 檔名與 folder/lab/subtab 鍵名]\n");
    try {
      File dir = new File(context.getApplicationInfo().dataDir, "shared_prefs");
      File[] files = dir.listFiles();
      if (files == null) {
        out.append("  (無法列出)\n\n");
        return;
      }
      Set<String> keys = new TreeSet<>();
      for (File file : files) {
        String name = file.getName();
        if (KEY_FILTER.matcher(name).find()) out.append("  file: ").append(name).append("\n");
        if (!name.endsWith(".xml") || file.length() > 2_000_000) continue;
        try {
          String xml = new String(readAll(new java.io.FileInputStream(file), 2_000_000),
              StandardCharsets.UTF_8);
          java.util.regex.Matcher m = Pattern.compile("name=\"([^\"]+)\"").matcher(xml);
          while (m.find() && keys.size() < 120) {
            if (KEY_FILTER.matcher(m.group(1)).find()) keys.add(m.group(1));
          }
        } catch (Throwable ignored) {
        }
      }
      for (String key : keys) out.append("  key: ").append(key).append("\n");
      if (keys.isEmpty()) out.append("  (無符合鍵名)\n");
    } catch (Throwable t) {
      out.append("  <").append(t.getClass().getSimpleName()).append(">\n");
    }
    out.append("\n");
  }

  private static void sectionDb(StringBuilder out, Context context) {
    out.append("[資料庫表名 folder/tab/chat 相關]\n");
    SQLiteDatabase db = null;
    try {
      File dbFile = context.getDatabasePath("naver_line");
      if (!dbFile.exists()) {
        out.append("  naver_line 不存在\n\n");
        return;
      }
      db = SQLiteDatabase.openDatabase(
          dbFile.getPath(), null, SQLiteDatabase.OPEN_READONLY);
      List<String> folderTables = new ArrayList<>();
      try (Cursor c = db.rawQuery(
          "SELECT name FROM sqlite_master WHERE type='table'", null)) {
        while (c.moveToNext()) {
          String table = c.getString(0);
          if (table != null && KEY_FILTER.matcher(table).find()
              || table != null && table.toLowerCase(Locale.ROOT).contains("chat")) {
            out.append("  table: ").append(table).append("\n");
            if (table.toLowerCase(Locale.ROOT).contains("folder")) folderTables.add(table);
          }
        }
      }
      for (String table : folderTables) {
        out.append("  columns of ").append(table).append(":");
        try (Cursor c = db.rawQuery("PRAGMA table_info(" + table + ")", null)) {
          while (c.moveToNext()) out.append(" ").append(c.getString(1));
        }
        out.append("\n");
      }
    } catch (Throwable t) {
      out.append("  <").append(t.getClass().getSimpleName()).append(">\n");
    } finally {
      if (db != null) {
        try {
          db.close();
        } catch (Throwable ignored) {
        }
      }
    }
    out.append("\n");
  }

  // ---- result transport ------------------------------------------------------

  private static void sendResult(Context context, String report) {
    int chunkSize = 40_000;
    int total = Math.max(1, (report.length() + chunkSize - 1) / chunkSize);
    String session = String.valueOf(System.currentTimeMillis());
    for (int i = 0; i < total; i++) {
      Intent intent = new Intent(ACTION_PROBE_RESULT);
      intent.setClassName(EffectSettings.MODULE_PACKAGE,
          EffectSettings.MODULE_PACKAGE + ".ProbeReceiver");
      intent.putExtra("session", session);
      intent.putExtra("index", i);
      intent.putExtra("total", total);
      intent.putExtra("chunk",
          report.substring(i * chunkSize, Math.min(report.length(), (i + 1) * chunkSize)));
      context.sendBroadcast(intent);
    }
    Log.i(TAG, "Probe result sent: " + report.length() + " chars");
  }
}
