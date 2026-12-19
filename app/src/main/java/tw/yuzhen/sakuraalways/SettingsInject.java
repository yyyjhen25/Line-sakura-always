package tw.yuzhen.sakuraalways;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.ColorFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import io.github.libxposed.api.XposedModule;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Injects a "Sakura 模組設定" row into LINE's own Settings page (1.2.0), the same place
 * Knot puts its 模組設定 row, so settings live inside LINE instead of only in the module app.
 *
 * <p>LINE's main settings page is a RecyclerView ({@code setting_list}) whose adapter is fed a
 * list of item models (section headers + icon/text rows) through a {@code setItems(Collection)}
 * style method; each model carries its row layout id, a tag string and handler functions, and a
 * bind method renders a model into a recycled ViewHolder. Knot locates the obfuscated classes
 * with DexKit string anchors. We instead discover the shapes from the live objects at runtime:
 *
 * <ul>
 *   <li>Non-obfuscated anchors only: the fragment class name, layout/id/string resource names
 *       (resolved with {@code getIdentifier}), and the kept RecyclerView method names
 *       {@code getAdapter}/{@code notifyDataSetChanged}.
 *   <li>From the live adapter we find, by signature shape, the set-items method, the bind
 *       method(s) and the items list field; from the live items we find the wrapper→model field,
 *       the layout-id field and the tag field (the one Knot stamps "Knot" into, when present).
 *   <li>Our header/row are clones of existing template items (allocated uninitialised, fields
 *       copied, string fields nulled except our tag), inserted right under Knot's row when Knot
 *       is present, otherwise as our own "Sakura" section above 個人資訊. Identity sets
 *       remember which models are ours, so bind interception never depends on the tag field.
 *   <li>Bind for our items is rendered by us into LINE's native row layout (sakura icon, title,
 *       chevron) and tapping opens the Sakura settings app; native binds proceed
 *       untouched, with icon state restored when a holder is recycled away from our row.
 * </ul>
 *
 * <p>Every step is shape-validated and guarded: any mismatch leaves LINE's settings exactly as
 * stock, and after bounded retries a fallback overlay row anchored under Knot's row (or near the
 * top) is shown instead. Injection state is reported in the diagnostics hook status. No chat
 * content, names or ids are read; only settings item shapes and resource ids.
 */
final class SettingsInject {

  private static final String TAG = "SakuraAlways";
  private static final String BRAND_TAG = "Sakura";
  private static final String KNOT_TAG = "Knot";
  private static final String ROW_TITLE = "Sakura 模組設定";
  private static final String MAIN_FRAGMENT =
      "com.linecorp.line.settings.main.LineUserMainSettingsFragment";
  private static final String OVERLAY_TAG = "tw.yuzhen.sakuraalways.settings_fallback";

  private static final int KIND_HEADER = 1;
  private static final int KIND_ROW = 2;

  private static final Handler mainHandler = new Handler(Looper.getMainLooper());
  private static final Map<String, String> statusMap = new ConcurrentHashMap<>();

  private static XposedModule module;
  private static boolean installed;

  // Resource ids in LINE's package, resolved lazily from a live context.
  private static int idSettingList;
  private static int layoutHeader;
  private static int layoutRow;
  private static int idPersonalInfo;
  private static int idIcon;
  private static int idTitle;
  private static int idDesc;
  private static int idArrow;
  private static int idSeparator;
  private static int idMark;
  private static int idNewMark;
  private static int idNoticeDot;

  // Live adapter discovery (per adapter class; hooks installed once per method).
  private static WeakReference<Object> adapterRef = new WeakReference<>(null);
  private static WeakReference<View> listViewRef = new WeakReference<>(null);
  private static WeakReference<Activity> settingsActivityRef = new WeakReference<>(null);
  private static Class<?> adapterClass;
  private static final List<Method> setItemsCandidates = new ArrayList<>();
  private static final Set<Method> hookedMethods =
      Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
  private static boolean fragmentSeen;

  // Our inserted items, by identity (models and wrappers). Weak so LINE can drop them freely.
  private static final Map<Object, Integer> ourItems =
      Collections.synchronizedMap(new WeakHashMap<>());

  private static volatile boolean nativeConfirmed;
  private static volatile String injectionMode = "pending";
  private static int retryGeneration;
  private static long lastReportAt;

  // Recycled-holder icon state, restored when a holder leaves our row.
  private static final Map<ImageView, IconState> savedIcons =
      Collections.synchronizedMap(new WeakHashMap<>());
  private static final Set<View> ourBoundViews =
      Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
  private static Integer nativeTitleColor;
  private static Integer nativeHeaderColor;
  private static Drawable cachedIcon;

  private static final class IconState {
    final int width;
    final int height;
    final ImageView.ScaleType scaleType;
    final ColorStateList tintList;
    final ColorFilter colorFilter;
    final Drawable background;

    IconState(ImageView view) {
      ViewGroup.LayoutParams lp = view.getLayoutParams();
      width = lp != null ? lp.width : ViewGroup.LayoutParams.WRAP_CONTENT;
      height = lp != null ? lp.height : ViewGroup.LayoutParams.WRAP_CONTENT;
      scaleType = view.getScaleType();
      tintList = view.getImageTintList();
      colorFilter = view.getColorFilter();
      background = view.getBackground();
    }
  }

  private SettingsInject() {}

  private static void status(String key, String value) {
    statusMap.put(key, value);
  }

  static String statusText() {
    StringBuilder out = new StringBuilder();
    out.append("  settings-inject mode: ").append(injectionMode).append('\n');
    String[] order = {
      "settings-fragment", "settings-adapter", "settings-setitems", "settings-bind",
      "settings-shape", "settings-fallback"
    };
    for (String key : order) {
      out.append("  ").append(key).append(": ")
          .append(statusMap.getOrDefault(key, "not attempted")).append('\n');
    }
    return out.toString();
  }

  private static void report(Context context) {
    if (context == null) return;
    long now = System.currentTimeMillis();
    if (now - lastReportAt < 5_000L) return;
    lastReportAt = now;
    CrashCapture.sendDiagnostics(context, "hook_status",
        "Sakura Hook 狀態\n" + NativeFolders.hookStatusText());
  }

  // ---------------------------------------------------------------- install

  static void install(XposedModule xposedModule, ClassLoader classLoader) {
    if (installed) return;
    installed = true;
    module = xposedModule;
    try {
      Class<?> fragment = Class.forName(MAIN_FRAGMENT, false, classLoader);
      Method onViewCreated = findMethodInHierarchy(
          fragment, "onViewCreated", View.class, Bundle.class);
      if (onViewCreated == null) {
        status("settings-fragment", "onViewCreated not found");
        return;
      }
      module.hook(onViewCreated).intercept(chain -> {
        Object result = chain.proceed();
        try {
          fragmentSeen = true;
          status("settings-fragment", "hooked " + MAIN_FRAGMENT);
          View root = (View) chain.getArg(0);
          if (root != null) {
            mainHandler.post(() -> onSettingsRoot(root));
            scheduleRetries(root.getContext());
          }
        } catch (Throwable t) {
          Log.w(TAG, "settings fragment hook guard", t);
        }
        return result;
      });
      status("settings-fragment", "hooked " + MAIN_FRAGMENT);
    } catch (Throwable t) {
      // Fragment renamed/removed in a future LINE: activity-resume scan + fallback still apply.
      status("settings-fragment", "unavailable: " + t.getClass().getSimpleName());
      Log.w(TAG, "SettingsInject fragment hook unavailable", t);
    }
  }

  /** Called on every activity resume; cheap unless the settings list is on screen. */
  static void onActivityResume(Activity activity) {
    try {
      if (activity == null || activity.isFinishing()) return;
      resolveIds(activity);
      if (idSettingList == 0) return;
      View decor = activity.getWindow().getDecorView();
      if (decor == null) return;
      mainHandler.post(() -> {
        try {
          View list = decor.findViewById(idSettingList);
          if (list != null && list.isShown()) {
            settingsActivityRef = new WeakReference<>(activity);
            onSettingsRoot(decor);
            scheduleRetries(activity);
          }
        } catch (Throwable t) {
          Log.w(TAG, "settings resume scan guard", t);
        }
      });
    } catch (Throwable t) {
      Log.w(TAG, "SettingsInject.onActivityResume guard", t);
    }
  }

  static void onActivityPause(Activity activity) {
    try {
      // 1.6.1: remove the fallback row from THIS activity's decor on any
      // pause, even if settingsActivityRef was overwritten since — a stale
      // interactive row must never linger over another screen.
      removeFallback(activity);
    } catch (Throwable ignored) {
    }
  }

  // 1.6.1: fallback row + its scroll listener, so removal can unregister
  // the listener instead of leaking it on the decor's ViewTreeObserver.
  private static WeakReference<View> fallbackRowRef = new WeakReference<>(null);
  private static android.view.ViewTreeObserver.OnScrollChangedListener fallbackScrollListener;

  private static void resolveIds(Context context) {
    if (idSettingList != 0 || context == null) return;
    try {
      Resources res = context.getResources();
      String pkg = EffectSettings.LINE_PACKAGE;
      idSettingList = res.getIdentifier("setting_list", "id", pkg);
      layoutHeader = res.getIdentifier("line_user_settings_group_header_item", "layout", pkg);
      layoutRow = res.getIdentifier("line_user_settings_icon_and_text_item", "layout", pkg);
      idPersonalInfo = res.getIdentifier("settings_main_index_personalinfo", "string", pkg);
      idIcon = res.getIdentifier("setting_icon", "id", pkg);
      idTitle = res.getIdentifier("setting_title", "id", pkg);
      idDesc = res.getIdentifier("setting_description", "id", pkg);
      idArrow = res.getIdentifier("setting_arrow", "id", pkg);
      idSeparator = res.getIdentifier("setting_separator", "id", pkg);
      idMark = res.getIdentifier("setting_mark", "id", pkg);
      idNewMark = res.getIdentifier("new_mark", "id", pkg);
      idNoticeDot = res.getIdentifier("notice_dot", "id", pkg);
    } catch (Throwable t) {
      Log.w(TAG, "resolveIds failed", t);
    }
  }

  // ------------------------------------------------------- adapter discovery

  private static void onSettingsRoot(View root) {
    try {
      resolveIds(root.getContext());
      if (idSettingList == 0) return;
      View list = root.findViewById(idSettingList);
      if (list == null) return;
      listViewRef = new WeakReference<>(list);
      Object adapter = callNoArg(list, "getAdapter");
      if (adapter == null) {
        status("settings-adapter", "list found, adapter null");
        return;
      }
      adapterRef = new WeakReference<>(adapter);
      if (adapter.getClass() != adapterClass) {
        adapterClass = adapter.getClass();
        discoverAndHook(adapterClass);
      }
      status("settings-adapter", adapterClass.getName());
      tryDirectInject(root.getContext());
    } catch (Throwable t) {
      Log.w(TAG, "onSettingsRoot guard", t);
      status("settings-adapter", "error: " + t.getClass().getSimpleName());
    }
  }

  /**
   * Finds set-items / bind methods by signature shape in the adapter hierarchy (stopping before
   * AndroidX classes, so we never hook every RecyclerView in LINE) and hooks them once.
   */
  private static void discoverAndHook(Class<?> cls) {
    int setItemsHooked = 0;
    int bindHooked = 0;
    for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
      if (c.getName().startsWith("androidx.")) break;
      for (Method m : c.getDeclaredMethods()) {
        if (Modifier.isStatic(m.getModifiers()) || Modifier.isAbstract(m.getModifiers())) continue;
        if (m.getReturnType() != void.class) continue;
        Class<?>[] params = m.getParameterTypes();
        boolean isSetItems = params.length == 1
            && Collection.class.isAssignableFrom(params[0])
            && params[0] != Object.class;
        boolean isBind = (params.length == 2 && params[1] == int.class
                && !params[0].isPrimitive() && hasViewField(params[0]))
            || (params.length == 3 && params[1] == int.class
                && List.class.isAssignableFrom(params[2])
                && !params[0].isPrimitive() && hasViewField(params[0]));
        if (!isSetItems && !isBind) continue;
        m.setAccessible(true);
        if (isSetItems && !setItemsCandidates.contains(m)) setItemsCandidates.add(m);
        if (!hookedMethods.add(m)) continue;
        try {
          if (isSetItems) {
            module.hook(m).intercept(chain -> onSetItems(chain));
            setItemsHooked++;
            status("settings-setitems", "hooked " + c.getSimpleName() + "." + m.getName());
          } else {
            module.hook(m).intercept(chain -> onBind(chain));
            bindHooked++;
            status("settings-bind", "hooked " + c.getSimpleName() + "." + m.getName()
                + "/" + params.length);
          }
        } catch (Throwable t) {
          Log.w(TAG, "hook settings method failed: " + m, t);
        }
      }
    }
    if (setItemsHooked == 0 && setItemsCandidates.isEmpty()) {
      status("settings-setitems", "no Collection method found in " + cls.getName());
    }
    if (bindHooked == 0) status("settings-bind", "no bind-shaped method found");
  }

  private static boolean hasViewField(Class<?> cls) {
    for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
      for (Field f : c.getDeclaredFields()) {
        if (View.class.isAssignableFrom(f.getType())) return true;
      }
      if (c.getName().startsWith("androidx.")) break;
    }
    return false;
  }

  private static Method findMethodInHierarchy(Class<?> cls, String name, Class<?>... params) {
    for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
      try {
        Method m = c.getDeclaredMethod(name, params);
        m.setAccessible(true);
        return m;
      } catch (NoSuchMethodException ignored) {
      }
    }
    return null;
  }

  private static Object callNoArg(Object target, String name) {
    try {
      Method m = findMethodInHierarchy(target.getClass(), name);
      return m == null ? null : m.invoke(target);
    } catch (Throwable t) {
      return null;
    }
  }

  // ------------------------------------------------------------ shape analysis

  /** What the live items list looks like; null fields mean "shape not recognised". */
  private static final class Shape {
    Field modelField;   // wrapper -> model, null when items are models directly
    Field layoutField;  // model int field holding the row layout id
    Field tagField;     // model String field Knot stamps, when identifiable
    Object headerTemplate;
    Object rowTemplate;
    int personalPos = -1;
    int knotRowPos = -1;
    boolean hasOurs;

    boolean isMainSettings() {
      return headerTemplate != null && rowTemplate != null
          && (personalPos >= 0 || knotRowPos >= 0);
    }
  }

  private static Object unwrap(Object item, Shape shape) {
    if (item == null) return null;
    if (shape != null && shape.modelField != null) {
      try {
        return shape.modelField.get(item);
      } catch (Throwable t) {
        return null;
      }
    }
    return item;
  }

  /** Int field of {@code model} whose value is a known settings layout, or null. */
  private static Field layoutFieldOf(Object model) {
    for (Class<?> c = model.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
      for (Field f : c.getDeclaredFields()) {
        if (f.getType() != int.class || Modifier.isStatic(f.getModifiers())) continue;
        try {
          f.setAccessible(true);
          int value = f.getInt(model);
          if (value == layoutHeader || value == layoutRow) return f;
        } catch (Throwable ignored) {
        }
      }
    }
    return null;
  }

  // Shape cache: bind runs per row while scrolling, so never rescan the whole list there.
  private static WeakReference<List<?>> shapeCacheList = new WeakReference<>(null);
  private static int shapeCacheSize = -1;
  private static Object shapeCacheFirst;
  private static Object shapeCacheLast;
  private static Shape shapeCache;

  private static Shape analyze(List<?> items) {
    if (items != null && !items.isEmpty() && shapeCache != null
        && shapeCacheList.get() == items && shapeCacheSize == items.size()
        && shapeCacheFirst == items.get(0)
        && shapeCacheLast == items.get(items.size() - 1)) {
      return shapeCache;
    }
    Shape shape = analyzeUncached(items);
    if (items != null && !items.isEmpty() && shape.layoutField != null) {
      shapeCacheList = new WeakReference<>(items);
      shapeCacheSize = items.size();
      shapeCacheFirst = items.get(0);
      shapeCacheLast = items.get(items.size() - 1);
      shapeCache = shape;
    }
    return shape;
  }

  private static Shape analyzeUncached(List<?> items) {
    Shape shape = new Shape();
    if (items == null || items.size() < 5 || layoutHeader == 0 || layoutRow == 0) return shape;
    // First pass: locate wrapper->model and layout fields from any recognisable item.
    for (Object item : items) {
      if (item == null) continue;
      if (layoutFieldOf(item) != null) {
        shape.modelField = null;
        shape.layoutField = layoutFieldOf(item);
        break;
      }
      boolean found = false;
      for (Class<?> c = item.getClass(); c != null && c != Object.class && !found;
          c = c.getSuperclass()) {
        for (Field f : c.getDeclaredFields()) {
          if (f.getType().isPrimitive() || Modifier.isStatic(f.getModifiers())) continue;
          try {
            f.setAccessible(true);
            Object value = f.get(item);
            if (value == null || value instanceof String || value instanceof Collection) continue;
            Field layout = layoutFieldOf(value);
            if (layout != null) {
              shape.modelField = f;
              shape.layoutField = layout;
              found = true;
              break;
            }
          } catch (Throwable ignored) {
          }
        }
      }
      if (found) break;
    }
    if (shape.layoutField == null) return shape;

    for (int i = 0; i < items.size(); i++) {
      Object item = items.get(i);
      Object model = unwrap(item, shape);
      if (model == null) continue;
      if (ourItems.containsKey(item) || ourItems.containsKey(model)) shape.hasOurs = true;
      int layout;
      try {
        layout = shape.layoutField.getInt(model);
      } catch (Throwable t) {
        continue;
      }
      String tag = tagOf(model, shape);
      if (BRAND_TAG.equals(tag)) shape.hasOurs = true;
      if (layout == layoutHeader && shape.headerTemplate == null && !KNOT_TAG.equals(tag)) {
        shape.headerTemplate = item;
      }
      if (layout == layoutRow && shape.rowTemplate == null && !KNOT_TAG.equals(tag)) {
        shape.rowTemplate = item;
      }
      if (KNOT_TAG.equals(tag) && layout == layoutRow) shape.knotRowPos = i;
      if (idPersonalInfo != 0 && shape.personalPos < 0 && hasIntValue(model, idPersonalInfo)) {
        shape.personalPos = i;
      }
    }
    return shape;
  }

  /** Tag string of a model; also records which field holds it when Knot's stamp is seen. */
  private static String tagOf(Object model, Shape shape) {
    if (shape.tagField != null) {
      try {
        Object value = shape.tagField.get(model);
        return value instanceof String ? (String) value : null;
      } catch (Throwable t) {
        return null;
      }
    }
    for (Class<?> c = model.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
      for (Field f : c.getDeclaredFields()) {
        if (f.getType() != String.class || Modifier.isStatic(f.getModifiers())) continue;
        try {
          f.setAccessible(true);
          Object value = f.get(model);
          if (KNOT_TAG.equals(value) || BRAND_TAG.equals(value)) {
            shape.tagField = f;
            return (String) value;
          }
        } catch (Throwable ignored) {
        }
      }
    }
    return null;
  }

  private static boolean hasIntValue(Object model, int wanted) {
    for (Class<?> c = model.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
      for (Field f : c.getDeclaredFields()) {
        if (f.getType() != int.class || Modifier.isStatic(f.getModifiers())) continue;
        try {
          f.setAccessible(true);
          if (f.getInt(model) == wanted) return true;
        } catch (Throwable ignored) {
        }
      }
    }
    return false;
  }

  // ---------------------------------------------------------------- injection

  /**
   * Returns a new list with our row (and header, when Knot is absent) inserted, or null when the
   * list is not the main settings list, already contains us, or cloning failed.
   */
  private static List<Object> injectedCopy(List<?> items, Shape shape) {
    if (!shape.isMainSettings() || shape.hasOurs) return null;
    Object row = cloneItem(shape.rowTemplate, shape, KIND_ROW);
    if (row == null) return null;
    List<Object> copy = new ArrayList<>(items);
    if (shape.knotRowPos >= 0) {
      copy.add(shape.knotRowPos + 1, row);
      injectionMode = "native-under-knot";
    } else {
      Object header = cloneItem(shape.headerTemplate, shape, KIND_HEADER);
      if (header == null) return null;
      copy.add(shape.personalPos, header);
      copy.add(shape.personalPos + 1, row);
      injectionMode = "native-own-section";
    }
    return copy;
  }

  /**
   * Clones a template item without running any constructor: allocate uninitialised wrapper/model,
   * copy fields, null the strings (except our tag) so diff/id logic never confuses us with the
   * template. Handlers and visibility are copied from the template, so they stay valid; our bind
   * interception replaces rendering and click handling anyway.
   */
  private static Object cloneItem(Object template, Shape shape, int kind) {
    try {
      Object templateModel = unwrap(template, shape);
      if (templateModel == null) return null;
      Object model = allocate(templateModel.getClass());
      if (model == null) return null;
      copyFields(templateModel, model);
      for (Class<?> c = model.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
        for (Field f : c.getDeclaredFields()) {
          if (f.getType() != String.class || Modifier.isStatic(f.getModifiers())) continue;
          try {
            f.setAccessible(true);
            f.set(model, f.equals(shape.tagField) ? BRAND_TAG : null);
          } catch (Throwable ignored) {
          }
        }
      }
      if (shape.tagField != null) {
        try {
          shape.tagField.set(model, BRAND_TAG);
        } catch (Throwable ignored) {
        }
      }
      Object item = model;
      if (shape.modelField != null) {
        item = allocate(template.getClass());
        if (item == null) return null;
        copyFields(template, item);
        shape.modelField.setAccessible(true);
        shape.modelField.set(item, model);
      }
      ourItems.put(model, kind);
      ourItems.put(item, kind);
      return item;
    } catch (Throwable t) {
      Log.w(TAG, "clone settings item failed", t);
      status("settings-shape", "clone failed: " + t.getClass().getSimpleName());
      return null;
    }
  }

  private static Object allocate(Class<?> cls) {
    try {
      Class<?> unsafeCls = Class.forName("sun.misc.Unsafe");
      Field theUnsafe = unsafeCls.getDeclaredField("theUnsafe");
      theUnsafe.setAccessible(true);
      Object unsafe = theUnsafe.get(null);
      Method allocateInstance = unsafeCls.getMethod("allocateInstance", Class.class);
      return allocateInstance.invoke(unsafe, cls);
    } catch (Throwable t) {
      Log.w(TAG, "Unsafe.allocateInstance unavailable", t);
      return null;
    }
  }

  private static void copyFields(Object from, Object to) {
    for (Class<?> c = from.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
      for (Field f : c.getDeclaredFields()) {
        if (Modifier.isStatic(f.getModifiers())) continue;
        try {
          f.setAccessible(true);
          f.set(to, f.get(from));
        } catch (Throwable ignored) {
          // Final/synthetic fields that refuse reflection keep their default; shape
          // validation on the next analyze() decides whether the clone is usable.
        }
      }
    }
  }

  /**
   * Current items list held by the adapter, found by field shape each time. Adapters can hold
   * several lists (full/filtered), so prefer the one containing our items, then a main-settings
   * shaped one, then the largest.
   */
  private static List<?> currentItems(Object adapter) {
    if (adapter == null) return null;
    List<List<?>> candidates = new ArrayList<>();
    for (Class<?> c = adapter.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
      if (c.getName().startsWith("androidx.")) break;
      for (Field f : c.getDeclaredFields()) {
        if (!List.class.isAssignableFrom(f.getType()) || Modifier.isStatic(f.getModifiers())) {
          continue;
        }
        try {
          f.setAccessible(true);
          Object value = f.get(adapter);
          if (value instanceof List && ((List<?>) value).size() >= 5) {
            candidates.add((List<?>) value);
          }
        } catch (Throwable ignored) {
        }
      }
    }
    if (candidates.isEmpty()) return null;
    for (List<?> candidate : candidates) {
      for (Object item : candidate) {
        if (ourItems.containsKey(item)) return candidate;
      }
    }
    for (List<?> candidate : candidates) {
      if (analyze(candidate).isMainSettings()) return candidate;
    }
    List<?> largest = candidates.get(0);
    for (List<?> candidate : candidates) {
      if (candidate.size() > largest.size()) largest = candidate;
    }
    return largest;
  }

  private static Object onSetItems(io.github.libxposed.api.XposedInterface.Chain chain)
      throws Throwable {
    try {
      Object self = chain.getThisObject();
      Object arg = chain.getArg(0);
      if (self != null && adapterClass != null && adapterClass.isInstance(self)
          && arg instanceof Collection) {
        List<Object> items = new ArrayList<>((Collection<?>) arg);
        Shape shape = analyze(items);
        List<Object> injected = injectedCopy(items, shape);
        if (injected != null) {
          status("settings-shape", shapeText(shape));
          Object result = chain.proceed(new Object[] {injected});
          confirmNative(self);
          return result;
        }
      }
    } catch (Throwable t) {
      Log.w(TAG, "settings setItems guard", t);
    }
    return chain.proceed();
  }

  /** Initial items may already be set before our hooks exist; inject directly then. */
  private static void tryDirectInject(Context context) {
    try {
      Object adapter = adapterRef.get();
      if (adapter == null || setItemsCandidates.isEmpty() || nativeConfirmed) return;
      List<?> items = currentItems(adapter);
      if (items == null) return;
      Shape shape = analyze(items);
      status("settings-shape", shapeText(shape));
      if (shape.hasOurs) {
        confirmNative(adapter);
        return;
      }
      List<Object> injected = injectedCopy(items, shape);
      if (injected == null) return;
      // Several Collection methods can exist; try each until the adapter's list
      // actually contains our row.
      boolean applied = false;
      List<Method> ordered = new ArrayList<>(setItemsCandidates);
      // Never lead with a remove/clear-shaped method if names survived obfuscation.
      ordered.sort((a, b) -> Boolean.compare(
          a.getName().toLowerCase().matches(".*(remove|clear|delete).*"),
          b.getName().toLowerCase().matches(".*(remove|clear|delete).*")));
      for (Method candidate : ordered) {
        try {
          candidate.setAccessible(true);
          candidate.invoke(adapter, injected);
          List<?> now = currentItems(adapter);
          if (now != null && analyze(now).hasOurs) { applied = true; break; }
        } catch (Throwable t) {
          Log.w(TAG, "setItems candidate failed: " + candidate.getName(), t);
        }
      }
      if (!applied) {
        status("settings-shape", "direct inject not applied by any candidate");
        return;
      }
      View list = listViewRef.get();
      if (list != null) {
        Object currentAdapter = callNoArg(list, "getAdapter");
        if (currentAdapter != null) callNoArg(currentAdapter, "notifyDataSetChanged");
      }
      List<?> after = currentItems(adapter);
      if (after != null && analyze(after).hasOurs) confirmNative(adapter);
      report(context);
    } catch (Throwable t) {
      Log.w(TAG, "tryDirectInject guard", t);
      status("settings-shape", "direct inject error: " + t.getClass().getSimpleName());
    }
  }

  private static String shapeText(Shape shape) {
    return "header=" + (shape.headerTemplate != null)
        + " row=" + (shape.rowTemplate != null)
        + " personalPos=" + shape.personalPos
        + " knotRowPos=" + shape.knotRowPos
        + " tagField=" + (shape.tagField != null)
        + " ours=" + shape.hasOurs;
  }

  private static void confirmNative(Object adapter) {
    if (!nativeConfirmed) {
      nativeConfirmed = true;
      status("settings-fallback", "not needed (native row)");
      Log.i(TAG, "SettingsInject native row confirmed: " + injectionMode);
      Activity activity = settingsActivityRef.get();
      if (activity != null) {
        removeFallback(activity);
        report(activity);
      }
    }
  }

  /**
   * Items can load asynchronously after the fragment view exists. Retry direct injection a few
   * times; if the main settings shape was seen but native injection never confirmed, show the
   * fallback overlay row instead.
   */
  private static void scheduleRetries(Context context) {
    final int generation = ++retryGeneration;
    long[] delays = {300L, 900L, 2000L, 3500L};
    for (int i = 0; i < delays.length; i++) {
      final boolean last = i == delays.length - 1;
      mainHandler.postDelayed(() -> {
        if (generation != retryGeneration || nativeConfirmed) return;
        try {
          View list = listViewRef.get();
          if (list == null || !list.isShown()) return;
          tryDirectInject(context);
          if (nativeConfirmed) return;
          if (last) {
            Object adapter = adapterRef.get();
            List<?> items = adapter == null ? null : currentItems(adapter);
            Shape shape = items == null ? null : analyze(items);
            boolean mainSettings = fragmentSeen || (shape != null && shape.isMainSettings());
            Activity activity = settingsActivityRef.get();
            if (mainSettings && activity != null && !activity.isFinishing()) {
              injectionMode = "fallback-overlay";
              showFallback(activity);
              report(activity);
            } else {
              status("settings-fallback", "not shown (main settings shape not seen)");
            }
          }
        } catch (Throwable t) {
          Log.w(TAG, "settings retry guard", t);
        }
      }, delays[i]);
    }
  }

  // --------------------------------------------------------------------- bind

  private static Object onBind(io.github.libxposed.api.XposedInterface.Chain chain)
      throws Throwable {
    try {
      Object self = chain.getThisObject();
      if (self == null || adapterClass == null || !adapterClass.isInstance(self)) {
        return chain.proceed();
      }
      int position = (Integer) chain.getArg(1);
      List<?> items = currentItems(self);
      if (items == null || position < 0 || position >= items.size()) return chain.proceed();
      Object item = items.get(position);
      Integer kind = ourItems.get(item);
      if (kind == null && ourItems.isEmpty()) {
        // Identity normally decides; only fall back to tag scanning when we have no
        // registered items (e.g. LINE rebuilt the list from ours after a restart).
        Shape shape = analyze(items);
        Object model = unwrap(item, shape);
        if (model != null) kind = ourItems.get(model);
        if (kind == null && model != null && BRAND_TAG.equals(tagOf(model, shape))) {
          // Rebuilt by LINE from our list without identity (rare): trust the tag + layout.
          try {
            int layout = shape.layoutField.getInt(model);
            kind = layout == layoutHeader ? KIND_HEADER : KIND_ROW;
          } catch (Throwable ignored) {
          }
        }
      }
      View itemView = itemViewOf(chain.getArg(0));
      if (kind == null) {
        // Native row: remember its title colour for our row, restore any icon we resized.
        Object result = chain.proceed();
        if (itemView != null) {
          rememberNativeColors(itemView);
          if (ourBoundViews.remove(itemView)) restoreIcon(itemView);
        }
        return result;
      }
      if (itemView == null) return chain.proceed();
      // Guard against other (holder, int)-shaped methods: only render into a view that
      // actually looks like a settings row/header.
      boolean rowShaped = idTitle != 0 && itemView.findViewById(idTitle) != null;
      boolean headerShaped = itemView instanceof TextView || firstTextView(itemView) != null;
      if ((kind == KIND_ROW && !rowShaped) || (kind == KIND_HEADER && !headerShaped)) {
        return chain.proceed();
      }
      bindOurs(itemView, kind);
      return null;
    } catch (Throwable t) {
      Log.w(TAG, "settings bind guard", t);
      return chain.proceed();
    }
  }

  /** Root view of a ViewHolder: the View field whose value looks like a settings row/header. */
  private static View itemViewOf(Object holder) {
    if (holder == null) return null;
    View fallback = null;
    for (Class<?> c = holder.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
      for (Field f : c.getDeclaredFields()) {
        if (!View.class.isAssignableFrom(f.getType()) || Modifier.isStatic(f.getModifiers())) {
          continue;
        }
        try {
          f.setAccessible(true);
          Object value = f.get(holder);
          if (!(value instanceof View)) continue;
          View view = (View) value;
          if ("itemView".equals(f.getName())) return view;
          if (view instanceof TextView) return view;
          if (idTitle != 0 && view.findViewById(idTitle) != null) return view;
          if (fallback == null) fallback = view;
        } catch (Throwable ignored) {
        }
      }
      if (c.getName().startsWith("androidx.")) break;
    }
    return fallback;
  }

  private static void rememberNativeColors(View itemView) {
    try {
      if (itemView instanceof TextView) {
        nativeHeaderColor = ((TextView) itemView).getCurrentTextColor();
        return;
      }
      View title = idTitle == 0 ? null : itemView.findViewById(idTitle);
      if (title instanceof TextView) {
        nativeTitleColor = ((TextView) title).getCurrentTextColor();
      }
    } catch (Throwable ignored) {
    }
  }

  private static void bindOurs(View itemView, int kind) {
    ourBoundViews.add(itemView);
    if (kind == KIND_HEADER) {
      TextView header = itemView instanceof TextView
          ? (TextView) itemView : firstTextView(itemView);
      if (header != null) {
        header.setText(BRAND_TAG);
        if (nativeHeaderColor != null) header.setTextColor(nativeHeaderColor);
      }
      itemView.setOnClickListener(null);
      itemView.setClickable(false);
      itemView.setContentDescription(BRAND_TAG);
      return;
    }
    setVisibility(itemView, idIcon, View.VISIBLE);
    setVisibility(itemView, idTitle, View.VISIBLE);
    setVisibility(itemView, idDesc, View.GONE);
    setVisibility(itemView, idMark, View.GONE);
    setVisibility(itemView, idNewMark, View.GONE);
    setVisibility(itemView, idNoticeDot, View.GONE);
    setVisibility(itemView, idSeparator, View.GONE);
    setVisibility(itemView, idArrow, View.VISIBLE);

    View title = idTitle == 0 ? null : itemView.findViewById(idTitle);
    if (title instanceof TextView) {
      ((TextView) title).setText(ROW_TITLE);
      if (nativeTitleColor != null) ((TextView) title).setTextColor(nativeTitleColor);
    }
    View icon = idIcon == 0 ? null : itemView.findViewById(idIcon);
    if (icon instanceof ImageView) applySakuraIcon((ImageView) icon);
    itemView.setContentDescription(ROW_TITLE);
    itemView.setLongClickable(false);
    itemView.setOnClickListener(v -> openSakura(v.getContext()));
  }

  private static TextView firstTextView(View view) {
    if (view instanceof TextView) return (TextView) view;
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) {
        TextView found = firstTextView(group.getChildAt(i));
        if (found != null) return found;
      }
    }
    return null;
  }

  private static void setVisibility(View root, int id, int visibility) {
    if (id == 0) return;
    View view = root.findViewById(id);
    if (view != null) view.setVisibility(visibility);
  }

  private static void applySakuraIcon(ImageView iconView) {
    try {
      Drawable icon = sakuraIcon(iconView.getContext());
      if (icon == null) return;
      if (!savedIcons.containsKey(iconView)) {
        savedIcons.put(iconView, new IconState(iconView));
      }
      iconView.setImageTintList(null);
      iconView.clearColorFilter();
      iconView.setBackground(null); // transparent: no launcher white square in LINE
      iconView.setImageDrawable(icon);
      iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
      ViewGroup.LayoutParams lp = iconView.getLayoutParams();
      if (lp != null) {
        int size = dp(iconView.getContext(), 24);
        lp.width = size;
        lp.height = size;
        iconView.setLayoutParams(lp);
      }
      iconView.setVisibility(View.VISIBLE);
    } catch (Throwable t) {
      Log.w(TAG, "applySakuraIcon failed", t);
    }
  }

  private static void restoreIcon(View itemView) {
    try {
      View icon = idIcon == 0 ? null : itemView.findViewById(idIcon);
      if (!(icon instanceof ImageView)) return;
      ImageView iconView = (ImageView) icon;
      IconState saved = savedIcons.remove(iconView);
      if (saved == null) return;
      iconView.setImageTintList(saved.tintList);
      iconView.setColorFilter(saved.colorFilter);
      iconView.setBackground(saved.background);
      iconView.setScaleType(saved.scaleType);
      ViewGroup.LayoutParams lp = iconView.getLayoutParams();
      if (lp != null) {
        lp.width = saved.width;
        lp.height = saved.height;
        iconView.setLayoutParams(lp);
      }
    } catch (Throwable ignored) {
    }
  }

  /**
   * Transparent-background sakura for the LINE Settings row (1.3.0): drawn in
   * code (five V-notch petals, pink gradient) instead of the launcher icon,
   * whose white background would show as a square inside LINE.
   */
  private static Drawable sakuraIcon(Context context) {
    if (cachedIcon == null) cachedIcon = new SakuraIconDrawable();
    return cachedIcon;
  }

  private static final class SakuraIconDrawable extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path petal = buildPetal();
    private LinearGradient gradient;
    private int gradientSize = -1;

    private static Path buildPetal() {
      Path path = new Path();
      path.moveTo(0f, -0.60f);
      path.cubicTo(-0.16f, -0.92f, -0.58f, -0.90f, -0.68f, -0.46f);
      path.cubicTo(-0.78f, 0.02f, -0.46f, 0.60f, 0f, 0.98f);
      path.cubicTo(0.46f, 0.60f, 0.78f, 0.02f, 0.68f, -0.46f);
      path.cubicTo(0.58f, -0.90f, 0.16f, -0.92f, 0f, -0.60f);
      path.close();
      return path;
    }

    @Override public void draw(Canvas canvas) {
      Rect bounds = getBounds();
      float cx = bounds.exactCenterX();
      float cy = bounds.exactCenterY();
      float r = Math.min(bounds.width(), bounds.height()) / 2f;
      if (r <= 0f) return;
      int size = Math.round(r * 2f);
      if (gradient == null || gradientSize != size) {
        gradientSize = size;
        gradient = new LinearGradient(0f, -0.95f, 0f, 0.98f,
            new int[] {0xFFFFD9E7, 0xFFFF8FB8, 0xFFE75480},
            new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
      }
      paint.setShader(gradient);
      paint.setAlpha(getAlpha());
      for (int i = 0; i < 5; i++) {
        canvas.save();
        canvas.rotate(i * 72f, cx, cy);
        canvas.translate(cx, cy);
        canvas.scale(r * 0.52f, r * 0.52f);
        canvas.translate(0f, -0.98f);
        canvas.drawPath(petal, paint);
        canvas.restore();
      }
      centerPaint.setColor(0xFFFFF3B0);
      centerPaint.setAlpha(getAlpha());
      canvas.drawCircle(cx, cy, r * 0.16f, centerPaint);
      centerPaint.setColor(0xFFE75480);
      canvas.drawCircle(cx, cy, r * 0.07f, centerPaint);
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
    @Override public int getAlpha() { return paint.getAlpha(); }
    @Override public void setColorFilter(ColorFilter colorFilter) {
      paint.setColorFilter(colorFilter);
      centerPaint.setColorFilter(colorFilter);
      invalidateSelf();
    }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getIntrinsicWidth() { return 72; }
    @Override public int getIntrinsicHeight() { return 72; }
  }

  static void openSakura(Context context) {
    try {
      Intent intent = new Intent();
      intent.setClassName(EffectSettings.MODULE_PACKAGE,
          EffectSettings.MODULE_PACKAGE + ".MainActivity");
      if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      context.startActivity(intent);
    } catch (Throwable t) {
      Log.w(TAG, "open Sakura settings failed", t);
      try {
        Intent launch = context.getPackageManager()
            .getLaunchIntentForPackage(EffectSettings.MODULE_PACKAGE);
        if (launch != null) {
          launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
          context.startActivity(launch);
        }
      } catch (Throwable ignored) {
      }
    }
  }

  // ---------------------------------------------------------- fallback overlay

  /**
   * Only when native injection could not be confirmed on the main settings page: a compact row
   * anchored under Knot's row when it is on screen, otherwise near the top. Follows scrolling,
   * hides when its anchor leaves the screen, and is removed on pause or native confirmation.
   */
  private static void showFallback(Activity activity) {
    try {
      View decor = activity.getWindow().getDecorView();
      if (!(decor instanceof ViewGroup)) return;
      ViewGroup root = (ViewGroup) decor;
      if (root.findViewWithTag(OVERLAY_TAG) != null) return;
      boolean night = (activity.getResources().getConfiguration().uiMode
          & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;

      LinearLayout row = new LinearLayout(activity);
      row.setTag(OVERLAY_TAG);
      row.setOrientation(LinearLayout.HORIZONTAL);
      row.setGravity(Gravity.CENTER_VERTICAL);
      int pad = dp(activity, 16);
      row.setPadding(pad, dp(activity, 12), pad, dp(activity, 12));
      GradientDrawable bg = new GradientDrawable();
      bg.setCornerRadius(dp(activity, 14));
      bg.setColor(night ? Color.rgb(38, 34, 40) : Color.WHITE);
      bg.setStroke(dp(activity, 1), night ? Color.rgb(90, 70, 85) : Color.rgb(240, 200, 215));
      row.setBackground(bg);
      row.setElevation(dp(activity, 6));

      ImageView icon = new ImageView(activity);
      Drawable drawable = sakuraIcon(activity);
      if (drawable != null) icon.setImageDrawable(drawable);
      int iconSize = dp(activity, 26);
      row.addView(icon, new LinearLayout.LayoutParams(iconSize, iconSize));

      TextView title = new TextView(activity);
      title.setText(ROW_TITLE);
      title.setTextSize(16);
      title.setTextColor(night ? Color.WHITE : Color.rgb(30, 30, 30));
      LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
          0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
      titleLp.leftMargin = dp(activity, 12);
      row.addView(title, titleLp);

      TextView chevron = new TextView(activity);
      chevron.setText("›");
      chevron.setTextSize(22);
      chevron.setTextColor(night ? Color.rgb(180, 180, 180) : Color.rgb(150, 150, 150));
      row.addView(chevron, new LinearLayout.LayoutParams(
          ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

      // 1.6.1: only the row itself is interactive (tap opens Sakura);
      // its children never take touches/focus separately.
      SakuraView.makeTouchThrough(icon);
      SakuraView.makeTouchThrough(title);
      SakuraView.makeTouchThrough(chevron);
      row.setFocusable(false);
      row.setFocusableInTouchMode(false);
      row.setContentDescription(ROW_TITLE);
      row.setOnClickListener(v -> openSakura(v.getContext()));

      FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
      lp.leftMargin = dp(activity, 16);
      lp.rightMargin = dp(activity, 16);
      lp.topMargin = dp(activity, 140);
      root.addView(row, lp);
      row.bringToFront();
      status("settings-fallback", "overlay shown");
      positionFallback(activity, row);
      fallbackRowRef = new WeakReference<>(row);
      fallbackScrollListener = () -> {
        if (row.getParent() != null) positionFallback(activity, row);
      };
      decor.getViewTreeObserver().addOnScrollChangedListener(fallbackScrollListener);
    } catch (Throwable t) {
      Log.w(TAG, "showFallback failed", t);
      status("settings-fallback", "overlay error: " + t.getClass().getSimpleName());
    }
  }

  private static void positionFallback(Activity activity, View row) {
    try {
      View decor = activity.getWindow().getDecorView();
      View anchor = findKnotRow(decor);
      FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) row.getLayoutParams();
      if (anchor != null && anchor.isShown()) {
        int[] decorLoc = new int[2];
        int[] anchorLoc = new int[2];
        decor.getLocationOnScreen(decorLoc);
        anchor.getLocationOnScreen(anchorLoc);
        int top = anchorLoc[1] - decorLoc[1] + anchor.getHeight() + dp(activity, 8);
        boolean onScreen = top > dp(activity, 60) && top < decor.getHeight() - dp(activity, 80);
        row.setVisibility(onScreen ? View.VISIBLE : View.GONE);
        if (onScreen && lp.topMargin != top) {
          lp.topMargin = top;
          row.setLayoutParams(lp);
        }
      } else {
        row.setVisibility(View.VISIBLE);
        int top = dp(activity, 140);
        if (lp.topMargin != top) {
          lp.topMargin = top;
          row.setLayoutParams(lp);
        }
      }
    } catch (Throwable ignored) {
    }
  }

  /** Knot's settings row view (title 模組設定), widened to its full-width row container. */
  private static View findKnotRow(View root) {
    TextView title = findText(root, "模組設定");
    if (title == null) return null;
    View view = title;
    int decorWidth = root.getWidth();
    while (view.getParent() instanceof View) {
      View parent = (View) view.getParent();
      if (parent.getWidth() >= decorWidth * 0.8f && parent.getHeight() <= dp(root.getContext(), 90)) {
        return parent;
      }
      view = parent;
      if (view == root) break;
    }
    return title;
  }

  private static TextView findText(View view, String text) {
    if (view instanceof TextView && text.contentEquals(((TextView) view).getText())) {
      return (TextView) view;
    }
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) {
        View child = group.getChildAt(i);
        if (OVERLAY_TAG.equals(child.getTag())) continue;
        TextView found = findText(child, text);
        if (found != null) return found;
      }
    }
    return null;
  }

  private static void removeFallback(Activity activity) {
    try {
      View decor = activity.getWindow() != null
          ? activity.getWindow().peekDecorView() : null;
      if (decor instanceof ViewGroup) {
        // 1.6.1: remove every tagged fallback row, not just the first.
        ViewGroup root = (ViewGroup) decor;
        for (int i = root.getChildCount() - 1; i >= 0; i--) {
          View child = root.getChildAt(i);
          if (OVERLAY_TAG.equals(child.getTag())) root.removeView(child);
        }
        if (fallbackScrollListener != null
            && decor.getViewTreeObserver().isAlive()) {
          decor.getViewTreeObserver()
              .removeOnScrollChangedListener(fallbackScrollListener);
        }
      }
      if (fallbackRowRef.get() != null
          && fallbackRowRef.get().getParent() == null) {
        fallbackRowRef = new WeakReference<>(null);
        fallbackScrollListener = null;
      }
    } catch (Throwable ignored) {
    }
  }

  private static int dp(Context context, int value) {
    return Math.round(value * context.getResources().getDisplayMetrics().density);
  }
}
