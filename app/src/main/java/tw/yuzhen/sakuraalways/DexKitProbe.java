package tw.yuzhen.sakuraalways;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.util.Log;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindClass;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.ClassMatcher;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.FieldData;
import org.luckypray.dexkit.result.MethodData;
import org.luckypray.dexkit.result.FieldUsingType;
import org.luckypray.dexkit.result.UsingFieldData;
import org.luckypray.dexkit.result.UsingNumberData;

/**
 * DexKit anchor resolution (probe 1.6.8, production takeover 1.6.11).
 *
 * <p>Probe evidence on LINE 26.20.0 (2026-12-21): {@code load=ok:library
 * scanMs=305}, friendCtor/build unique and folder class in set, all matching
 * the manual anchors. Since 1.6.11 the structural results are the primary
 * native-category anchors: a cold scan runs async on a low-priority thread
 * (never blocking LINE startup; manual anchors or the overlay carry the
 * process meanwhile), resolved names are cached keyed by the LINE APK
 * fingerprint, and the next process installs from cache after the same
 * shape validation manual profiles get. Manual 26.20/26.19 profiles are the
 * fallback, the overlay strip is last. If neither cache nor manual matched
 * (first run on a new LINE build), a validated resolution installs hooks
 * late in the same process (rescue).
 *
 * <p>Resolution requires uniqueness: friend ctor and build method must each
 * match exactly one candidate, onSelected exactly one {@code (Long)} method
 * on the ViewModel, and the two StateFlow fields must be identifiable
 * (selected = referenced by onSelected; folders = referenced by a build
 * caller, or the only remaining StateFlow field). Anything ambiguous is
 * {@code resolved=partial} and never takes over. Click-guard anchors are
 * not derived; when a manual profile's core names agree with the
 * resolution its guards are merged (known-good for this build), otherwise
 * the profile is core-only and guards report skipped.
 *
 * <p>Structural signatures (no obfuscated names in the queries themselves):
 * <ul>
 *   <li>friend-ctor: {@code <init>(ArrayList, boolean)} using number 9001
 *       (Friend folder id) — declared class should be the manual friend folder,
 *       its superclass the manual sealed folder class.
 *   <li>folder-class: class with fields of type short + int + boolean + List
 *       (folderId/titleResId/green-dot/items) — manual folder class should be in set.
 *   <li>build-folders: method {@code (List) -> ArrayList} using number 9000
 *       (All folder id) — declared class should be the manual ChatListViewModel.
 * </ul>
 *
 * <p>Runs once per process on a low-priority background thread, delayed so LINE cold
 * start is untouched. Results are cached in LINE's files dir keyed by a fingerprint of
 * the LINE APK (versionCode + base/split lengths and mtimes); a warm restart reports
 * {@code cache=hit} and skips the scan. Every failure is caught (including
 * {@link UnsatisfiedLinkError} / {@link NoClassDefFoundError}) and reduced to a
 * diagnostic line with exception class names only — no chat content, no paths.
 */
final class DexKitProbe {

  private static final String TAG = "SakuraAlways";
  private static final String CACHE_FILE = "sakura-dexkit-probe.properties";
  private static final long START_DELAY_MS = 6_000L;
  private static final long RESCUE_DELAY_MS = 1_000L;
  // 1.6.14: resolver v4 (selected/folders flows resolved as a joint pair;
  // onSelected touches two flow fields on device, selFlow:2 tied under
  // sequential scoring). Older caches invalidated.
  private static final int CACHE_SCHEMA = 4;

  private static final AtomicBoolean started = new AtomicBoolean(false);
  private static volatile String diagnostic = "dexkit-probe: pending";

  private DexKitProbe() {}

  static String diagnosticLine() {
    return diagnostic;
  }

  /** Called on every LINE activity resume; only the first call schedules work. */
  static void maybeRun(Context context) {
    if (context == null || !started.compareAndSet(false, true)) return;
    final Context appContext = context.getApplicationContext();
    Thread thread = new Thread(() -> run(appContext), "sakura-dexkit");
    thread.setPriority(Thread.MIN_PRIORITY);
    thread.setDaemon(true);
    try {
      thread.start();
    } catch (Throwable t) {
      diagnostic = "dexkit-probe: load=fail(start:" + t.getClass().getSimpleName() + ")";
    }
  }

  private static void run(Context context) {
    try {
      // No anchors live (overlay carrying categories): resolve sooner so the
      // rescue lands early; otherwise stay out of LINE's cold-start way.
      Thread.sleep(NativeFolders.hooksInstalled() ? START_DELAY_MS : RESCUE_DELAY_MS);
    } catch (Throwable ignored) {
      // Interrupted sleep just means we probe a little earlier; still background.
    }
    try {
      probe(context);
    } catch (Throwable t) {
      // Probe failure must never break LINE or Sakura's production paths.
      diagnostic = "dexkit-probe: load=fail(" + t.getClass().getSimpleName() + ")";
      Log.w(TAG, "DexKitProbe failed", t);
    } finally {
      // Push the finished line to the settings app diagnostics right away.
      try {
        NativeFolders.reportStatus(context);
      } catch (Throwable ignored) {
        // Next resume report will carry it.
      }
    }
  }

  private static void probe(Context context) throws Exception {
    ApplicationInfo lineInfo = context.getApplicationInfo();
    String apkPath = lineInfo.sourceDir;
    String fingerprint = fingerprint(context, lineInfo);

    // 1) Native load: library path first (does NPatch expose module libs?),
    //    then extraction from the Sakura APK, then from the LINE APK itself
    //    (Integrated mode may merge module libs into the repacked LINE).
    String loadHow = loadNative(context, apkPath);
    if (loadHow == null) {
      diagnostic = "dexkit-probe: load=fail(UnsatisfiedLinkError) cache=skip"
          + " resolved=none takeover=none anchor-source=" + NativeFolders.anchorSource()
          + " fp=" + fingerprint;
      return;
    }

    // 2) Warm path: same LINE APK fingerprint -> reuse the stored resolution.
    //    A pre-1.6.11 probe cache (no "resolved" key) is treated as a miss so
    //    the first takeover build actually scans and resolves anchors.
    Properties cache = readCache(context);
    if (fingerprint.equals(cache.getProperty("fp"))
        && String.valueOf(CACHE_SCHEMA).equals(cache.getProperty("schema"))
        && cache.getProperty("resolved") != null) {
      String takeover = maybeRescue(anchorsFromCache(cache));
      diagnostic = "dexkit-probe: load=ok:" + loadHow + " cache=hit scanMs=0"
          + " dex=" + cache.getProperty("dex", "?")
          + " matches=" + cache.getProperty("matches", "?")
          + " manual=" + cache.getProperty("manual", "?")
          + " resolved=" + cache.getProperty("resolved", "none")
          + " gates=" + cache.getProperty("gates", "?")
          + " guards=" + cache.getProperty("guards", "none")
          + " takeover=" + takeover
          + " anchor-source=" + NativeFolders.anchorSource()
          + " fp=" + fingerprint;
      Log.i(TAG, diagnostic);
      return;
    }

    // 3) Cold scan of the LINE base APK (classes5/6.dex live there on 26.20.0).
    //    Background thread only; manual anchors / overlay already carry this
    //    process, so LINE startup never waits on this.
    long startedAt = System.currentTimeMillis();
    ScanResult result;
    int dexNum;
    try (DexKitBridge bridge = DexKitBridge.create(apkPath)) {
      bridge.setThreadNum(2);
      dexNum = bridge.getDexNum();
      result = scan(bridge, context.getClassLoader());
    }
    long scanMs = System.currentTimeMillis() - startedAt;

    String manual = NativeFolders.manualAnchorSummary();
    String takeover = maybeRescue(result.anchors);
    diagnostic = "dexkit-probe: load=ok:" + loadHow + " cache=miss scanMs=" + scanMs
        + " dex=" + dexNum + " matches=" + result.matches + " manual=" + manual
        + " resolved=" + result.resolved + " gates=" + result.gates
        + " guards=" + result.guards
        + " takeover=" + takeover
        + " anchor-source=" + NativeFolders.anchorSource()
        + " fp=" + fingerprint;
    Log.i(TAG, diagnostic);

    Properties out = new Properties();
    out.setProperty("fp", fingerprint);
    out.setProperty("dex", String.valueOf(dexNum));
    out.setProperty("matches", result.matches);
    out.setProperty("manual", manual);
    out.setProperty("schema", String.valueOf(CACHE_SCHEMA));
    out.setProperty("resolved", result.resolved);
    out.setProperty("gates", result.gates);
    out.setProperty("guards", result.guards);
    if (result.anchors != null) storeAnchors(out, result.anchors);
    writeCache(context, out);
  }

  /**
   * Takeover state for diagnostics: active (this process already runs on
   * DexKit anchors), rescue (just installed late), next-process (validated
   * and cached; manual anchors carry this process), none (no resolution).
   */
  private static String maybeRescue(NativeFolders.Anchors anchors) {
    if ("dexkit".equals(NativeFolders.anchorSource())) return "active";
    if (anchors == null) return "none";
    if (!NativeFolders.hooksInstalled()) {
      return NativeFolders.installDexKitRescue(anchors) ? "rescue" : "none";
    }
    return "next-process";
  }

  private static final class ScanResult {
    String matches;
    String resolved = "none";
    String gates = "?";
    String guards = "none";
    NativeFolders.Anchors anchors;
  }

  /**
   * Runs the three structural queries, formats the matches diagnostic, and
   * resolves a full core anchor set when every step is unique (1.6.11).
   */
  private static ScanResult scan(DexKitBridge bridge, ClassLoader classLoader) {
    ScanResult result = new ScanResult();
    String manualVm = NativeFolders.manualAnchor("vm");
    String manualBuild = NativeFolders.manualAnchor("build");
    String manualFolder = NativeFolders.manualAnchor("folder");
    String manualFriend = NativeFolders.manualAnchor("friend");

    // friend-ctor: <init>(ArrayList, boolean) using folder id 9001.
    List<MethodData> friendCtors = bridge.findMethod(FindMethod.create()
        .matcher(MethodMatcher.create()
            .name("<init>", StringMatchType.Equals, false)
            .paramTypes("java.util.ArrayList", "boolean")
            .usingNumbers(9001)));
    boolean friendHit = false;
    for (MethodData m : friendCtors) {
      if (manualFriend != null && manualFriend.equals(m.getDeclaredClassName())) {
        friendHit = true;
      }
    }

    // folder-class: fields short + int + boolean + List.
    List<ClassData> folderClasses = bridge.findClass(FindClass.create()
        .matcher(ClassMatcher.create()
            .addFieldForType(short.class)
            .addFieldForType(int.class)
            .addFieldForType(boolean.class)
            .addFieldForType(List.class)));
    boolean folderHit = false;
    Set<String> folderClassNames = new HashSet<>();
    for (ClassData c : folderClasses) {
      folderClassNames.add(c.getName());
      if (manualFolder != null && manualFolder.equals(c.getName())) folderHit = true;
    }

    // build-folders: (List) -> ArrayList using folder id 9000.
    List<MethodData> builds = bridge.findMethod(FindMethod.create()
        .matcher(MethodMatcher.create()
            .paramTypes("java.util.List")
            .returnType("java.util.ArrayList", StringMatchType.Equals, false)
            .usingNumbers(9000)));
    boolean buildHit = false;
    for (MethodData m : builds) {
      if (manualVm != null && manualVm.equals(m.getDeclaredClassName())
          && (manualBuild == null || manualBuild.equals(m.getMethodName()))) {
        buildHit = true;
      }
    }

    result.matches = "friendCtor:" + friendCtors.size() + "/" + yesNo(friendHit)
        + ",folderClass:" + folderClasses.size() + "/" + yesNo(folderHit)
        + ",build:" + builds.size() + "/" + yesNo(buildHit);

    // ---- resolution v2 (1.6.12): cross-reference scoring -------------------
    // 1.6.11 required literal uniqueness at every gate and failed on device
    // (friend/build unique, folder in set, yet resolved=partial). Each gate
    // now scores candidates by structural cross-references (ctor/build
    // linkage, field writers, flow writes, 9000-9004 constants) and accepts
    // a unique top score; ties stay partial. No obfuscated name is a
    // criterion; manual names remain validation/fallback only. Gate counts
    // are reported so a partial names the exact failing gate.
    StringBuilder gates = new StringBuilder();
    gates.append("friend:").append(friendCtors.size())
        .append(",build:").append(builds.size())
        .append(",folderSet:").append(folderClasses.size());
    if (friendCtors.size() != 1 || builds.size() != 1) {
      result.resolved = "partial";
      result.gates = gates.toString();
      return result;
    }
    String friend = friendCtors.get(0).getDeclaredClassName();
    String viewModel = builds.get(0).getDeclaredClassName();
    String buildName = builds.get(0).getMethodName();
    ClassData friendData = findClassByName(bridge, friend);
    if (friendData == null || friendData.getSuperClass() == null) {
      result.resolved = "partial";
      result.gates = gates.append(",friendSuper:none").toString();
      return result;
    }
    String folder = friendData.getSuperClass().getName();
    gates.append(",folderSuper:").append(folderClassNames.contains(folder) ? "in" : "out");
    if (!folderClassNames.contains(folder)) {
      result.resolved = "partial";
      result.gates = gates.toString();
      return result;
    }
    ClassData folderData = findClassByName(bridge, folder);
    ClassData vmData = findClassByName(bridge, viewModel);
    if (folderData == null || vmData == null) {
      result.resolved = "partial";
      result.gates = gates.append(",classData:none").toString();
      return result;
    }

    // Folder subclasses (All/Friend/Group/...) for field-writer scoring.
    Set<String> folderFamily = new HashSet<>();
    folderFamily.add(folder);
    try {
      for (ClassData sub : bridge.findClass(FindClass.create()
          .matcher(ClassMatcher.create()
              .superClass(folder, StringMatchType.Equals, false)))) {
        folderFamily.add(sub.getName());
      }
    } catch (Throwable ignored) {
      // Scoring degrades to folder+friend writers only.
    }
    gates.append(",family:").append(folderFamily.size());

    // Folder model fields by type, disambiguated by who writes them.
    String fid = scoredFieldOfType(folderData, "short", folderFamily);
    String ftitle = scoredFieldOfType(folderData, "int", folderFamily);
    String fdot = scoredFieldOfType(folderData, "boolean", folderFamily);
    // Items fields may be declared List (folder) or ArrayList (friend
    // subclass, device fields:.../0 on 1.6.12): accept both, scored.
    String fitems = scoredFieldOfTypes(folderData, folderFamily,
        "java.util.List", "java.util.ArrayList");
    String friendItems = scoredFieldOfTypes(friendData, folderFamily,
        "java.util.List", "java.util.ArrayList");
    gates.append(",fields:").append(countOfType(folderData, "short"))
        .append('/').append(countOfType(folderData, "int"))
        .append('/').append(countOfType(folderData, "boolean"))
        .append('/').append(countOfTypes(folderData,
            "java.util.List", "java.util.ArrayList"))
        .append('/').append(countOfTypes(friendData,
            "java.util.List", "java.util.ArrayList"))
        .append(",friendList:").append(countOfType(friendData, "java.util.List"))
        .append("+arrayList:").append(countOfType(friendData, "java.util.ArrayList"));
    if (fid == null || ftitle == null || fdot == null || fitems == null
        || friendItems == null) {
      result.resolved = "partial";
      result.gates = gates.toString();
      return result;
    }

    // StateFlow fields: DexKit type-graph (interfaces/superclass/methods)
    // union reflection shape, so obfuscated flow impls still register.
    List<String> flowFields = flowFieldNames(bridge, vmData, viewModel, classLoader);
    gates.append(",flows:").append(flowFields.size());

    // onSelected: (Long) -> void/Unit candidates scored by flow write,
    // folder-id constants, and external callers.
    List<MethodData> selCandidates = new ArrayList<>();
    for (MethodData m : vmData.getMethods()) {
      List<String> params = m.getParamTypeNames();
      String ret = m.getReturnTypeName();
      if (params.size() == 1 && "java.lang.Long".equals(params.get(0))
          && ("void".equals(ret) || ret.endsWith(".Unit"))
          && !Modifier.isStatic(m.getModifiers())
          && (m.getAccessFlags() & 0x1000) == 0
          && (m.getAccessFlags() & 0x0040) == 0) {
        selCandidates.add(m);
      }
    }
    gates.append(",selCand:").append(selCandidates.size());
    MethodData onSelected = null;
    int selBest = -1;
    boolean selTie = false;
    for (MethodData m : selCandidates) {
      int score = 0;
      for (UsingFieldData used : m.getUsingFields()) {
        FieldData f = used.getField();
        if (viewModel.equals(f.getDeclaredClassName())
            && flowFields.contains(f.getFieldName())) {
          score += used.getUsingType() == FieldUsingType.Write ? 4 : 2;
        }
      }
      for (UsingNumberData n : m.getUsingNumbers()) {
        long v = n.longValue();
        if (v >= 9000 && v <= 9004) score += 2;
      }
      for (MethodData caller : m.getCallers()) {
        if (!viewModel.equals(caller.getDeclaredClassName())) { score += 1; break; }
      }
      if (score > selBest) { selBest = score; onSelected = m; selTie = false; }
      else if (score == selBest) { selTie = true; }
    }
    gates.append(",selScore:").append(selBest).append(selTie ? "tie" : "");
    if (onSelected == null || selTie || selBest <= 0) {
      result.resolved = "partial";
      result.gates = gates.toString();
      return result;
    }

    // Selected/folders flows as a JOINT pair (1.6.14). Device gates on
    // 1.6.13: flows:8, selCand:1, selScore:5, selFlow:2, resolved=partial.
    // onSelected touches TWO flow fields (it writes the selected id and
    // reads/writes another flow, plausibly folders for validation), and
    // sequential unique-top on its touches alone tied. The folders flow is
    // independently identifiable from build-caller linkage, so score both
    // roles over all flow fields and accept only a unique best ordered
    // pair (selected != folders). Generic signatures, when R8 kept them
    // (MutableStateFlow<Long> vs MutableStateFlow<List<...>>), are decisive
    // and scored into both roles with opposite signs.
    Map<String, Integer> selFlowScores = new HashMap<>();
    Map<String, Integer> foldScores = new HashMap<>();
    for (String name : flowFields) {
      selFlowScores.put(name, 0);
      foldScores.put(name, 0);
    }
    Set<String> selTouched = new HashSet<>();
    for (UsingFieldData used : onSelected.getUsingFields()) {
      FieldData f = used.getField();
      if (viewModel.equals(f.getDeclaredClassName())
          && flowFields.contains(f.getFieldName())) {
        selTouched.add(f.getFieldName());
        int add = used.getUsingType() == FieldUsingType.Write ? 6 : 1;
        selFlowScores.merge(f.getFieldName(), add, Integer::sum);
      }
    }
    int genericLong = 0;
    int genericList = 0;
    try {
      Class<?> vmClass = Class.forName(viewModel, false, classLoader);
      for (String name : flowFields) {
        String generic = vmClass.getDeclaredField(name).getGenericType().toString();
        if (generic.contains("java.lang.Long")) {
          genericLong++;
          selFlowScores.merge(name, 8, Integer::sum);
          foldScores.merge(name, -8, Integer::sum);
        } else if (generic.contains("java.util.List")
            || generic.contains("java.util.ArrayList")
            || generic.contains(folder)) {
          genericList++;
          foldScores.merge(name, 8, Integer::sum);
          selFlowScores.merge(name, -8, Integer::sum);
        }
      }
    } catch (Throwable ignored) {
      // Joint cross-reference scoring below still applies.
    }
    // Folders flow: build callers writing/touching a flow field, plus any
    // ViewModel method that invokes build and writes a flow (build result
    // is an ArrayList of folders; that write target is the folders flow).
    for (MethodData caller : builds.get(0).getCallers()) {
      for (UsingFieldData used : caller.getUsingFields()) {
        FieldData f = used.getField();
        if (viewModel.equals(f.getDeclaredClassName())
            && foldScores.containsKey(f.getFieldName())) {
          int add = used.getUsingType() == FieldUsingType.Write ? 4 : 2;
          foldScores.merge(f.getFieldName(), add, Integer::sum);
        }
      }
    }
    for (MethodData m : vmData.getMethods()) {
      boolean invokesBuild = false;
      for (MethodData inv : m.getInvokes()) {
        if (viewModel.equals(inv.getDeclaredClassName())
            && buildName.equals(inv.getMethodName())) { invokesBuild = true; break; }
      }
      if (!invokesBuild) continue;
      for (UsingFieldData used : m.getUsingFields()) {
        FieldData f = used.getField();
        if (viewModel.equals(f.getDeclaredClassName())
            && foldScores.containsKey(f.getFieldName())
            && used.getUsingType() == FieldUsingType.Write) {
          foldScores.merge(f.getFieldName(), 3, Integer::sum);
        }
      }
    }
    // Selected-flow readers elsewhere: methods reading a flow while using
    // folder-id constants 9000-9004 are comparing the selected id.
    for (MethodData m : vmData.getMethods()) {
      if (m.getMethodName().equals(onSelected.getMethodName())) continue;
      boolean usesFolderId = false;
      for (UsingNumberData n : m.getUsingNumbers()) {
        long v = n.longValue();
        if (v >= 9000 && v <= 9004) { usesFolderId = true; break; }
      }
      if (!usesFolderId) continue;
      for (UsingFieldData used : m.getUsingFields()) {
        FieldData f = used.getField();
        if (viewModel.equals(f.getDeclaredClassName())
            && selTouched.contains(f.getFieldName())
            && used.getUsingType() != FieldUsingType.Write) {
          selFlowScores.merge(f.getFieldName(), 2, Integer::sum);
        }
      }
    }
    gates.append(",selFlow:").append(selTouched.size())
        .append(':').append(sortedScores(selFlowScores, selTouched))
        .append(",foldFlow:").append(foldScores.size())
        .append(':').append(sortedScores(foldScores, foldScores.keySet()))
        .append(",generic:").append(genericLong).append('/').append(genericList);
    String selectedFlow = null;
    String foldersFlow = null;
    int pairBest = Integer.MIN_VALUE;
    boolean pairTie = false;
    for (String sel : selTouched) {
      int selScore = selFlowScores.getOrDefault(sel, 0);
      if (selScore <= 0) continue;
      for (String fold : flowFields) {
        if (fold.equals(sel)) continue;
        int foldScore = foldScores.getOrDefault(fold, 0);
        if (foldScore <= 0) continue;
        int total = selScore + foldScore;
        if (total > pairBest) {
          pairBest = total; selectedFlow = sel; foldersFlow = fold; pairTie = false;
        } else if (total == pairBest) {
          pairTie = true;
        }
      }
    }
    gates.append(",pair:").append(pairTie ? "tie"
        : (selectedFlow == null ? "none" : String.valueOf(pairBest)));
    if (selectedFlow == null || pairTie) {
      result.resolved = "partial";
      result.gates = gates.toString();
      return result;
    }
    result.gates = gates.toString();

    // Guards: merge from a manual profile only when its core names agree.
    NativeFolders.Anchors manualProfile =
        NativeFolders.manualProfileMatching(viewModel, folder);
    NativeFolders.Anchors anchors;
    if (manualProfile != null) {
      anchors = new NativeFolders.Anchors("dexkit", viewModel, buildName,
          onSelected.getMethodName(), foldersFlow, selectedFlow, folder, friend,
          manualProfile.labelMapper, manualProfile.labelMethod,
          manualProfile.clickAnalytics, manualProfile.clickAnalyticsMethod,
          manualProfile.utsFacade, manualProfile.utsFolderEnum,
          manualProfile.utsRoomType, manualProfile.utsClick,
          manualProfile.utsLongClick, manualProfile.pageViewModel,
          manualProfile.pageFolderIdField, manualProfile.itemClass,
          manualProfile.stateClass, manualProfile.pageClick,
          manualProfile.pageLongPress);
      result.guards = "manual-merge";
    } else {
      anchors = new NativeFolders.Anchors("dexkit", viewModel, buildName,
          onSelected.getMethodName(), foldersFlow, selectedFlow, folder, friend,
          null, null, null, null, null, null, null, null, null, null, null,
          null, null, null, null);
      result.guards = "none";
    }
    anchors.folderIdFieldName = fid;
    anchors.folderTitleFieldName = ftitle;
    anchors.folderDotFieldName = fdot;
    anchors.folderItemsFieldName = fitems;
    anchors.friendItemsFieldName = friendItems;

    // Reflection shape validation before this may ever take over; the same
    // checks run again inside tryInstall at hook time.
    if (!validateCore(anchors, classLoader)) {
      result.resolved = "partial";
      result.guards = "none";
      return result;
    }
    result.anchors = anchors;
    result.resolved = "ok";
    return result;
  }

  private static ClassData findClassByName(DexKitBridge bridge, String name) {
    List<ClassData> found = bridge.findClass(FindClass.create()
        .matcher(ClassMatcher.create().className(name, StringMatchType.Equals, false)));
    return found.size() == 1 ? found.get(0) : null;
  }

  private static int countOfType(ClassData owner, String typeName) {
    int n = 0;
    for (FieldData f : owner.getFields()) {
      if (typeName.equals(f.getTypeName())
          && !Modifier.isStatic(f.getModifiers())) n++;
    }
    return n;
  }

  private static int countOfTypes(ClassData owner, String... typeNames) {
    int n = 0;
    for (String t : typeNames) n += countOfType(owner, t);
    return n;
  }

  /** scoredFieldOfType across several acceptable declared types. */
  private static String scoredFieldOfTypes(ClassData owner,
      Set<String> folderFamily, String... typeNames) {
    Map<String, Integer> scores = new HashMap<>();
    for (FieldData f : owner.getFields()) {
      boolean match = false;
      for (String t : typeNames) if (t.equals(f.getTypeName())) match = true;
      if (!match || Modifier.isStatic(f.getModifiers())) continue;
      int score = 0;
      try {
        for (MethodData writer : f.getWriters()) {
          if (folderFamily.contains(writer.getDeclaredClassName())
              && "<init>".equals(writer.getMethodName())) score += 3;
          else if (folderFamily.contains(writer.getDeclaredClassName())) score += 1;
        }
        for (MethodData reader : f.getReaders()) {
          if (!folderFamily.contains(reader.getDeclaredClassName())) score += 1;
        }
      } catch (Throwable ignored) {
        // Uniqueness only.
      }
      scores.put(f.getFieldName(), score);
    }
    if (scores.size() == 1) return scores.keySet().iterator().next();
    return uniqueTop(scores);
  }

  /**
   * Field of a type on the folder model: unique type wins directly; when
   * several share the type, the one written by folder-family constructors
   * (sealed subclasses assign id/title/dot/items) wins on score.
   */
  private static String scoredFieldOfType(ClassData owner, String typeName,
      Set<String> folderFamily) {
    Map<String, Integer> scores = new HashMap<>();
    for (FieldData f : owner.getFields()) {
      if (!typeName.equals(f.getTypeName())
          || Modifier.isStatic(f.getModifiers())) continue;
      int score = 0;
      try {
        for (MethodData writer : f.getWriters()) {
          if (folderFamily.contains(writer.getDeclaredClassName())
              && "<init>".equals(writer.getMethodName())) score += 3;
          else if (folderFamily.contains(writer.getDeclaredClassName())) score += 1;
        }
        for (MethodData reader : f.getReaders()) {
          if (!folderFamily.contains(reader.getDeclaredClassName())) score += 1;
        }
      } catch (Throwable ignored) {
        // Writer/reader linkage unavailable: fall back to uniqueness only.
      }
      scores.put(f.getFieldName(), score);
    }
    if (scores.size() == 1) return scores.keySet().iterator().next();
    return uniqueTop(scores);
  }

  /** Descending score list for gates diagnostics (values only, no names). */
  private static String sortedScores(Map<String, Integer> scores, Set<String> keys) {
    List<Integer> values = new ArrayList<>();
    for (String key : keys) values.add(scores.getOrDefault(key, 0));
    values.sort((a, b) -> Integer.compare(b, a));
    return values.toString().replace(" ", "");
  }

  /** Unique maximum key, or null on tie/empty. */
  private static String uniqueTop(Map<String, Integer> scores) {
    String best = null;
    int bestScore = Integer.MIN_VALUE;
    boolean tie = false;
    for (Map.Entry<String, Integer> e : scores.entrySet()) {
      if (e.getValue() > bestScore) {
        bestScore = e.getValue(); best = e.getKey(); tie = false;
      } else if (e.getValue() == bestScore) {
        tie = true;
      }
    }
    return tie ? null : best;
  }

  /**
   * Non-static StateFlow-shaped field names on the ViewModel: DexKit
   * type-graph check (type/interfaces/superclass named *StateFlow*, or
   * getValue + setValue/k(2) methods) union the reflection shape check.
   */
  private static List<String> flowFieldNames(DexKitBridge bridge,
      ClassData vmData, String viewModel, ClassLoader classLoader) {
    Set<String> names = new HashSet<>();
    for (FieldData f : vmData.getFields()) {
      if (Modifier.isStatic(f.getModifiers())) continue;
      try {
        if (isFlowType(bridge, f.getTypeName(), 0)) names.add(f.getFieldName());
      } catch (Throwable ignored) {
        // Reflection union below may still catch it.
      }
    }
    names.addAll(stateFlowFieldNames(viewModel, classLoader));
    return new ArrayList<>(names);
  }

  private static boolean isFlowType(DexKitBridge bridge, String typeName,
      int depth) {
    if (typeName == null || depth > 3) return false;
    if (typeName.contains("StateFlow")) return true;
    ClassData data = findClassByName(bridge, typeName);
    if (data == null) return false;
    boolean getter = false;
    boolean setter = false;
    for (MethodData m : data.getMethods()) {
      if ("getValue".equals(m.getMethodName()) && m.getParamCount() == 0) getter = true;
      if ("setValue".equals(m.getMethodName()) && m.getParamCount() == 1) setter = true;
      if ("k".equals(m.getMethodName()) && m.getParamCount() == 2) setter = true;
    }
    if (getter && setter) return true;
    for (ClassData iface : data.getInterfaces()) {
      if (isFlowType(bridge, iface.getName(), depth + 1)) return true;
    }
    return data.getSuperClass() != null
        && isFlowType(bridge, data.getSuperClass().getName(), depth + 1);
  }

  /** Non-static StateFlow-shaped field names on the ViewModel, via reflection. */
  private static List<String> stateFlowFieldNames(String viewModel,
      ClassLoader classLoader) {
    List<String> names = new ArrayList<>();
    try {
      Class<?> vm = Class.forName(viewModel, false, classLoader);
      for (Field f : vm.getDeclaredFields()) {
        if (Modifier.isStatic(f.getModifiers())) continue;
        if (isStateFlowShape(f.getType())) names.add(f.getName());
      }
    } catch (Throwable t) {
      Log.w(TAG, "DexKit flow field scan failed", t);
    }
    return names;
  }

  private static boolean isStateFlowShape(Class<?> type) {
    if (type.getName().contains("StateFlow")) return true;
    boolean getter = false;
    boolean setter = false;
    for (Method m : type.getMethods()) {
      if ("getValue".equals(m.getName()) && m.getParameterCount() == 0) getter = true;
      if ("setValue".equals(m.getName()) && m.getParameterCount() == 1) setter = true;
      if ("k".equals(m.getName()) && m.getParameterCount() == 2) setter = true;
    }
    return getter && setter;
  }

  /** Core shape checks mirroring NativeFolders.tryInstall, without hooking. */
  private static boolean validateCore(NativeFolders.Anchors a,
      ClassLoader classLoader) {
    try {
      Class<?> vm = Class.forName(a.viewModel, false, classLoader);
      Class<?> folder = Class.forName(a.folder, false, classLoader);
      Class<?> friend = Class.forName(a.friendFolder, false, classLoader);
      if (!folder.isAssignableFrom(friend)) return false;
      if (folder.getDeclaredField(a.folderIdFieldName).getType() != short.class) return false;
      if (folder.getDeclaredField(a.folderTitleFieldName).getType() != int.class) return false;
      if (folder.getDeclaredField(a.folderDotFieldName).getType() != boolean.class) return false;
      if (!List.class.isAssignableFrom(
          folder.getDeclaredField(a.folderItemsFieldName).getType())) return false;
      if (!List.class.isAssignableFrom(
          friend.getDeclaredField(a.friendItemsFieldName).getType())) return false;
      friend.getDeclaredConstructor(ArrayList.class, boolean.class);
      Method build = vm.getDeclaredMethod(a.buildFolders, List.class);
      if (!ArrayList.class.isAssignableFrom(build.getReturnType())) return false;
      Method selected = vm.getDeclaredMethod(a.onSelected, Long.class);
      String ret = selected.getReturnType().getName();
      if (!"void".equals(ret) && !ret.endsWith(".Unit")) return false;
      if (!isStateFlowShape(vm.getDeclaredField(a.foldersFlowField).getType())) return false;
      if (!isStateFlowShape(vm.getDeclaredField(a.selectedFlowField).getType())) return false;
      return true;
    } catch (Throwable t) {
      Log.w(TAG, "DexKit resolved anchors failed shape validation", t);
      return false;
    }
  }

  // ---- resolved-anchor cache ---------------------------------------------------

  private static void storeAnchors(Properties out, NativeFolders.Anchors a) {
    out.setProperty("a.vm", a.viewModel);
    out.setProperty("a.build", a.buildFolders);
    out.setProperty("a.onSelected", a.onSelected);
    out.setProperty("a.foldersFlow", a.foldersFlowField);
    out.setProperty("a.selectedFlow", a.selectedFlowField);
    out.setProperty("a.folder", a.folder);
    out.setProperty("a.friend", a.friendFolder);
    out.setProperty("a.fid", a.folderIdFieldName);
    out.setProperty("a.ftitle", a.folderTitleFieldName);
    out.setProperty("a.fdot", a.folderDotFieldName);
    out.setProperty("a.fitems", a.folderItemsFieldName);
    out.setProperty("a.friendItems", a.friendItemsFieldName);
    storeNullable(out, "a.labelMapper", a.labelMapper);
    storeNullable(out, "a.labelMethod", a.labelMethod);
    storeNullable(out, "a.clickAnalytics", a.clickAnalytics);
    storeNullable(out, "a.clickAnalyticsMethod", a.clickAnalyticsMethod);
    storeNullable(out, "a.utsFacade", a.utsFacade);
    storeNullable(out, "a.utsFolderEnum", a.utsFolderEnum);
    storeNullable(out, "a.utsRoomType", a.utsRoomType);
    storeNullable(out, "a.utsClick", a.utsClick);
    storeNullable(out, "a.utsLongClick", a.utsLongClick);
    storeNullable(out, "a.pageViewModel", a.pageViewModel);
    storeNullable(out, "a.pageFolderIdField", a.pageFolderIdField);
    storeNullable(out, "a.itemClass", a.itemClass);
    storeNullable(out, "a.stateClass", a.stateClass);
    storeNullable(out, "a.pageClick", a.pageClick);
    storeNullable(out, "a.pageLongPress", a.pageLongPress);
  }

  private static void storeNullable(Properties out, String key, String value) {
    if (value != null) out.setProperty(key, value);
  }

  private static NativeFolders.Anchors anchorsFromCache(Properties cache) {
    if (!"ok".equals(cache.getProperty("resolved"))) return null;
    if (!String.valueOf(CACHE_SCHEMA).equals(cache.getProperty("schema"))) return null;
    String vm = cache.getProperty("a.vm");
    String build = cache.getProperty("a.build");
    String onSelected = cache.getProperty("a.onSelected");
    String foldersFlow = cache.getProperty("a.foldersFlow");
    String selectedFlow = cache.getProperty("a.selectedFlow");
    String folder = cache.getProperty("a.folder");
    String friend = cache.getProperty("a.friend");
    if (vm == null || build == null || onSelected == null || foldersFlow == null
        || selectedFlow == null || folder == null || friend == null) {
      return null;
    }
    NativeFolders.Anchors anchors = new NativeFolders.Anchors("dexkit", vm, build,
        onSelected, foldersFlow, selectedFlow, folder, friend,
        cache.getProperty("a.labelMapper"), cache.getProperty("a.labelMethod"),
        cache.getProperty("a.clickAnalytics"),
        cache.getProperty("a.clickAnalyticsMethod"),
        cache.getProperty("a.utsFacade"), cache.getProperty("a.utsFolderEnum"),
        cache.getProperty("a.utsRoomType"), cache.getProperty("a.utsClick"),
        cache.getProperty("a.utsLongClick"), cache.getProperty("a.pageViewModel"),
        cache.getProperty("a.pageFolderIdField"), cache.getProperty("a.itemClass"),
        cache.getProperty("a.stateClass"), cache.getProperty("a.pageClick"),
        cache.getProperty("a.pageLongPress"));
    anchors.folderIdFieldName = cache.getProperty("a.fid", "a");
    anchors.folderTitleFieldName = cache.getProperty("a.ftitle", "b");
    anchors.folderDotFieldName = cache.getProperty("a.fdot", "c");
    anchors.folderItemsFieldName = cache.getProperty("a.fitems", "d");
    anchors.friendItemsFieldName = cache.getProperty("a.friendItems", "e");
    return anchors;
  }

  /**
   * Cached DexKit anchors for NativeFolders.install (1.6.11), read before any
   * Activity exists: via the current Application when available, else the
   * LINE data dir directly (this code runs inside the LINE process). The
   * fingerprint cannot be recomputed this early on every path, so callers
   * must shape-validate (tryInstall does) and fall back on any mismatch;
   * the async scan re-verifies the fingerprint and refreshes the cache.
   */
  static NativeFolders.Anchors cachedAnchors() {
    try {
      Properties cache = null;
      Context app = currentApplication();
      if (app != null) cache = readCache(app);
      if (cache == null || cache.isEmpty()) {
        for (String base : new String[] {
            "/data/user/0/" + EffectSettings.LINE_PACKAGE + "/files/",
            "/data/data/" + EffectSettings.LINE_PACKAGE + "/files/"}) {
          File file = new File(base + CACHE_FILE);
          if (!file.exists()) continue;
          Properties props = new Properties();
          try (FileInputStream in = new FileInputStream(file)) {
            props.load(in);
          }
          cache = props;
          break;
        }
      }
      return cache == null ? null : anchorsFromCache(cache);
    } catch (Throwable t) {
      Log.w(TAG, "DexKit cached anchors unreadable, manual fallback", t);
      return null;
    }
  }

  private static Context currentApplication() {
    try {
      Class<?> activityThread = Class.forName("android.app.ActivityThread");
      Method current = activityThread.getMethod("currentApplication");
      Object app = current.invoke(null);
      return app instanceof Context ? (Context) app : null;
    } catch (Throwable ignored) {
      return null;
    }
  }

  private static String yesNo(boolean value) {
    return value ? "yes" : "no";
  }

  // ---- native library loading ------------------------------------------------

  /** Returns how libdexkit.so was loaded, or null if every route failed. */
  private static String loadNative(Context context, String lineApkPath) {
    try {
      System.loadLibrary("dexkit");
      return "library";
    } catch (Throwable ignored) {
      // Expected in NPatch if module libs are not on LINE's library path.
    }
    String moduleApk = null;
    try {
      ApplicationInfo moduleInfo = context.getPackageManager()
          .getApplicationInfo(EffectSettings.MODULE_PACKAGE, 0);
      moduleApk = moduleInfo.sourceDir;
    } catch (Throwable ignored) {
      // Module app not installed standalone; Integrated merge is the fallback.
    }
    if (moduleApk != null && extractAndLoad(context, moduleApk)) return "extract-module";
    if (extractAndLoad(context, lineApkPath)) return "extract-line";
    return null;
  }

  private static boolean extractAndLoad(Context context, String apkPath) {
    try {
      String abi = preferredAbi();
      if (abi == null) return false;
      File dir = new File(context.getCacheDir(), "sakura-dexkit/" + abi);
      if (!dir.exists() && !dir.mkdirs()) return false;
      File so = new File(dir, "libdexkit.so");
      try (ZipFile zip = new ZipFile(apkPath)) {
        ZipEntry entry = zip.getEntry("lib/" + abi + "/libdexkit.so");
        if (entry == null) return false;
        if (!so.exists() || so.length() != entry.getSize()) {
          try (InputStream in = zip.getInputStream(entry);
              FileOutputStream out = new FileOutputStream(so)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
          }
        }
      }
      System.load(so.getAbsolutePath());
      return true;
    } catch (Throwable t) {
      Log.w(TAG, "DexKitProbe extract/load failed", t);
      return false;
    }
  }

  private static String preferredAbi() {
    for (String abi : Build.SUPPORTED_ABIS) {
      if ("arm64-v8a".equals(abi) || "armeabi-v7a".equals(abi)) return abi;
    }
    return null;
  }

  // ---- fingerprint + cache -----------------------------------------------------

  /** Short fingerprint of the installed LINE APK set; any LINE update invalidates. */
  private static String fingerprint(Context context, ApplicationInfo info) {
    try {
      StringBuilder raw = new StringBuilder();
      PackageInfo pkg = context.getPackageManager()
          .getPackageInfo(context.getPackageName(), 0);
      raw.append(pkg.getLongVersionCode()).append('|');
      appendFileStamp(raw, info.sourceDir);
      if (info.splitSourceDirs != null) {
        for (String split : info.splitSourceDirs) appendFileStamp(raw, split);
      }
      byte[] digest = MessageDigest.getInstance("SHA-256")
          .digest(raw.toString().getBytes("UTF-8"));
      StringBuilder hex = new StringBuilder();
      for (int i = 0; i < 6; i++) hex.append(String.format("%02x", digest[i]));
      return hex.toString();
    } catch (Throwable t) {
      return "unknown";
    }
  }

  private static void appendFileStamp(StringBuilder raw, String path) {
    File file = new File(path);
    raw.append(file.getName()).append(':').append(file.length())
        .append(':').append(file.lastModified()).append('|');
  }

  private static Properties readCache(Context context) {
    Properties props = new Properties();
    File file = new File(context.getFilesDir(), CACHE_FILE);
    if (!file.exists()) return props;
    try (FileInputStream in = new FileInputStream(file)) {
      props.load(in);
    } catch (Throwable ignored) {
      // Corrupt cache = cold scan, never a failure.
    }
    return props;
  }

  private static void writeCache(Context context, Properties props) {
    File file = new File(context.getFilesDir(), CACHE_FILE);
    try (FileOutputStream out = new FileOutputStream(file)) {
      props.store(out, "Sakura DexKit probe cache (LINE APK fingerprint keyed)");
    } catch (Throwable ignored) {
      // Cache write failure only costs a rescan next cold start.
    }
  }
}
