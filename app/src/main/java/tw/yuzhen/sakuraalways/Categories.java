package tw.yuzhen.sakuraalways;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Custom chat categories (0.4.0), piggybacking LINE Labs' native chat-folder row.
 *
 * <p>Categories + assignments can be edited on both sides (0.4.1): in the Sakura Always
 * settings app and directly inside LINE (edit chip / long-press chip / panel edit button), so
 * the user no longer alternates between apps. Every edit stamps {@code updatedAt} +
 * {@code origin} into the config JSON; sync is last-writer-wins by timestamp. Settings-app
 * edits reach LINE through the existing settings transport (provider + broadcast + cache, see
 * {@link EffectSettings}); LINE-side edits are broadcast back in chunks to {@link
 * CategoriesReceiver}, which stores them without echoing a settings broadcast, so the two
 * directions cannot loop. A stale config (older {@code updatedAt}) never overwrites a newer
 * one on either side. The chat list flows LINE -> settings app: the hooked LINE process reads
 * LINE's local DB and broadcasts id/name/type chunks to {@link ChatListReceiver}.
 *
 * <p>Multi-category membership (0.6.1): a chat may belong to several categories at once
 * (assignment is a chatId -> set of categoryIds map). Checking a chat adds that membership
 * only; unchecking removes only it. Config JSON stores each chat's categoryIds as an array;
 * the old single-string format (<=0.6.0) is still parsed losslessly as a one-element set.
 */
final class Categories {

  static final String ACTION_CHAT_LIST = "tw.yuzhen.sakuraalways.CHAT_LIST";
  static final String ACTION_REQUEST_CHAT_LIST = "tw.yuzhen.sakuraalways.REQUEST_CHAT_LIST";
  static final String ACTION_CATEGORIES_CHANGED =
      "tw.yuzhen.sakuraalways.CATEGORIES_CHANGED";
  static final String ORIGIN_APP = "app";
  static final String ORIGIN_LINE = "line";

  private static final String PREFS_NAME = "sakura_categories";
  private static final String KEY_CONFIG_JSON = "config_json";
  private static final String KEY_CHAT_LIST_JSON = "chat_list_json";
  private static final String KEY_CHAT_LIST_AT = "chat_list_at";
  private static final String KEY_CHUNK_PREFIX = "chunk_";
  private static final String KEY_CHUNK_SESSION = "chunk_session";
  private static final String KEY_CHUNK_TOTAL = "chunk_total";
  private static final String KEY_CFG_CHUNK_PREFIX = "cfg_chunk_";
  private static final String KEY_CFG_CHUNK_SESSION = "cfg_chunk_session";
  private static final String KEY_CFG_CHUNK_TOTAL = "cfg_chunk_total";

  static final class Category {
    String id;
    String name;
    int color;

    Category(String id, String name, int color) {
      this.id = id;
      this.name = name;
      this.color = color;
    }
  }

  static final class ChatInfo {
    String id;
    String name;
    String type;
    long lastTime;
    int unread;

    ChatInfo(String id, String name, String type, long lastTime, int unread) {
      this.id = id;
      this.name = name;
      this.type = type;
      this.lastTime = lastTime;
      this.unread = unread;
    }
  }

  static final class Config {
    final List<Category> categories = new ArrayList<>();
    final Map<String, Set<String>> assignments = new LinkedHashMap<>(); // chatId -> categoryIds
    long updatedAt; // last edit, epoch millis; last-writer-wins across app/LINE
    String origin = ""; // ORIGIN_APP or ORIGIN_LINE, who made the last edit

    /** Stamps a fresh edit, always moving the version forward even within one millisecond. */
    void touch(String origin) {
      updatedAt = Math.max(System.currentTimeMillis(), updatedAt + 1);
      this.origin = origin;
    }

    Category byId(String id) {
      for (Category c : categories) if (c.id.equals(id)) return c;
      return null;
    }

    List<String> chatIdsIn(String categoryId) {
      List<String> out = new ArrayList<>();
      for (Map.Entry<String, Set<String>> e : assignments.entrySet()) {
        if (e.getValue().contains(categoryId)) out.add(e.getKey());
      }
      return out;
    }

    boolean isAssigned(String chatId, String categoryId) {
      Set<String> set = assignments.get(chatId);
      return set != null && categoryId != null && set.contains(categoryId);
    }

    /** Adds one membership; other memberships of the same chat are untouched. */
    void addAssignment(String chatId, String categoryId) {
      assignments.computeIfAbsent(chatId, k -> new LinkedHashSet<>()).add(categoryId);
    }

    /** Removes only this membership; the chat stays in its other categories. */
    void removeAssignment(String chatId, String categoryId) {
      Set<String> set = assignments.get(chatId);
      if (set == null) return;
      set.remove(categoryId);
      if (set.isEmpty()) assignments.remove(chatId);
    }

    /** Drops a deleted category from every chat; other memberships survive. */
    void removeCategoryAssignments(String categoryId) {
      java.util.Iterator<Map.Entry<String, Set<String>>> it = assignments.entrySet().iterator();
      while (it.hasNext()) {
        Map.Entry<String, Set<String>> e = it.next();
        e.getValue().remove(categoryId);
        if (e.getValue().isEmpty()) it.remove();
      }
    }

    /** All categories a chat belongs to, in category-list order (for detail display). */
    List<Category> categoriesOf(String chatId) {
      List<Category> out = new ArrayList<>();
      Set<String> set = assignments.get(chatId);
      if (set == null) return out;
      for (Category c : categories) if (set.contains(c.id)) out.add(c);
      return out;
    }
  }

  private Categories() {}

  static Config defaults() {
    Config config = new Config();
    config.categories.add(new Category("family", "家人", Color.rgb(233, 30, 99)));
    config.categories.add(new Category("work", "工作", Color.rgb(30, 136, 229)));
    config.categories.add(new Category("friends", "朋友", Color.rgb(67, 160, 71)));
    config.categories.add(new Category("important", "重要", Color.rgb(211, 47, 47)));
    return config;
  }

  private static final int[] CUSTOM_COLORS = {
    Color.rgb(142, 36, 170),
    Color.rgb(0, 137, 123),
    Color.rgb(251, 140, 0),
    Color.rgb(94, 53, 177),
    Color.rgb(84, 110, 122),
    Color.rgb(173, 20, 87),
  };

  static int customColor(int index) {
    return CUSTOM_COLORS[Math.abs(index) % CUSTOM_COLORS.length];
  }

  // ---- config persistence (settings app side) ----------------------------

  static Config loadConfig(Context context) {
    String json =
        context
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CONFIG_JSON, null);
    Config config = parseConfig(json);
    return config != null ? config : defaults();
  }

  /** Settings-app edit: stamps origin/time so LINE can tell it apart from its own edits. */
  static void saveConfig(Context context, Config config) {
    config.touch(ORIGIN_APP);
    saveConfigRaw(context, config);
  }

  /** Stores a config exactly as received (LINE-side edit); never restamps, so no echo loop. */
  static void saveConfigRaw(Context context, Config config) {
    context
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_CONFIG_JSON, configToJson(config))
        .apply();
  }

  static String configJson(Context context) {
    return configToJson(loadConfig(context));
  }

  /** Returns whichever config JSON is newer (last-writer-wins); nulls lose to non-nulls. */
  static String newerConfigJson(String a, String b) {
    if (a == null) return b;
    if (b == null) return a;
    Config configA = parseConfig(a);
    Config configB = parseConfig(b);
    if (configA == null) return b;
    if (configB == null) return a;
    return configB.updatedAt > configA.updatedAt ? b : a;
  }

  static String configToJson(Config config) {
    try {
      JSONObject root = new JSONObject();
      JSONArray cats = new JSONArray();
      for (Category c : config.categories) {
        JSONObject obj = new JSONObject();
        obj.put("id", c.id);
        obj.put("name", c.name);
        obj.put("color", c.color);
        cats.put(obj);
      }
      root.put("categories", cats);
      JSONObject assign = new JSONObject();
      for (Map.Entry<String, Set<String>> e : config.assignments.entrySet()) {
        JSONArray ids = new JSONArray();
        for (String categoryId : e.getValue()) ids.put(categoryId);
        assign.put(e.getKey(), ids);
      }
      root.put("assignments", assign);
      root.put("updatedAt", config.updatedAt);
      root.put("origin", config.origin == null ? "" : config.origin);
      return root.toString();
    } catch (Throwable t) {
      return "{}";
    }
  }

  static Config parseConfig(String json) {
    if (json == null || json.isEmpty()) return null;
    try {
      JSONObject root = new JSONObject(json);
      JSONArray cats = root.optJSONArray("categories");
      if (cats == null) return null;
      Config config = new Config();
      for (int i = 0; i < cats.length() && i < 50; i++) { // cap: folder id space
        JSONObject obj = cats.optJSONObject(i);
        if (obj == null) continue;
        String id = obj.optString("id", "");
        String name = obj.optString("name", "");
        if (id.isEmpty() || name.isEmpty()) continue;
        config.categories.add(new Category(id, name, obj.optInt("color", customColor(i))));
      }
      if (config.categories.isEmpty()) return null;
      config.updatedAt = Math.min(root.optLong("updatedAt", 0),
          System.currentTimeMillis() + 300000L);
      config.origin = root.optString("origin", "");
      JSONObject assign = root.optJSONObject("assignments");
      if (assign != null) {
        java.util.Iterator<String> keys = assign.keys();
        while (keys.hasNext()) {
          String chatId = keys.next();
          // New format: array of categoryIds. Old format (<=0.6.0): single string,
          // migrated losslessly to a one-element set.
          JSONArray ids = assign.optJSONArray(chatId);
          if (ids != null) {
            for (int i = 0; i < ids.length(); i++) {
              String categoryId = ids.optString(i, "");
              if (!categoryId.isEmpty() && config.byId(categoryId) != null) {
                config.addAssignment(chatId, categoryId);
              }
            }
          } else {
            String categoryId = assign.optString(chatId, "");
            if (!categoryId.isEmpty() && config.byId(categoryId) != null) {
              config.addAssignment(chatId, categoryId);
            }
          }
        }
      }
      return config;
    } catch (Throwable t) {
      return null;
    }
  }

  // ---- chat list received from LINE --------------------------------------

  static void storeChatListChunk(
      Context context, String session, int index, int total, String chunk) {
    SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    SharedPreferences.Editor editor = prefs.edit();
    if (!session.equals(prefs.getString(KEY_CHUNK_SESSION, ""))) {
      // New export session: drop stale chunks from the previous one.
      for (String key : prefs.getAll().keySet()) {
        if (key.startsWith(KEY_CHUNK_PREFIX)) editor.remove(key);
      }
      editor.putString(KEY_CHUNK_SESSION, session);
      editor.putInt(KEY_CHUNK_TOTAL, total);
    }
    editor.putString(KEY_CHUNK_PREFIX + index, chunk);
    editor.apply();

    int expected = prefs.getInt(KEY_CHUNK_TOTAL, total);
    StringBuilder joined = new StringBuilder();
    for (int i = 0; i < expected; i++) {
      String part = prefs.getString(KEY_CHUNK_PREFIX + i, null);
      if (part == null) return; // still waiting for chunks
      joined.append(part);
    }
    prefs
        .edit()
        .putString(KEY_CHAT_LIST_JSON, joined.toString())
        .putLong(KEY_CHAT_LIST_AT, System.currentTimeMillis())
        .apply();
  }

  /**
   * Assembles a config edited inside LINE, broadcast in chunks like the chat list. Returns the
   * accepted config when the final chunk lands and it is newer than what the settings app has;
   * null while waiting, or when the incoming config is stale (last-writer-wins). Accepted
   * configs are stored raw — the receiver must not broadcast settings back to LINE, or the two
   * sides would echo each other forever.
   */
  static Config storeConfigChunk(
      Context context, String session, int index, int total, String chunk) {
    SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    SharedPreferences.Editor editor = prefs.edit();
    if (!session.equals(prefs.getString(KEY_CFG_CHUNK_SESSION, ""))) {
      for (String key : prefs.getAll().keySet()) {
        if (key.startsWith(KEY_CFG_CHUNK_PREFIX)) editor.remove(key);
      }
      editor.putString(KEY_CFG_CHUNK_SESSION, session);
      editor.putInt(KEY_CFG_CHUNK_TOTAL, total);
    }
    editor.putString(KEY_CFG_CHUNK_PREFIX + index, chunk);
    editor.apply();

    int expected = prefs.getInt(KEY_CFG_CHUNK_TOTAL, total);
    StringBuilder joined = new StringBuilder();
    for (int i = 0; i < expected; i++) {
      String part = prefs.getString(KEY_CFG_CHUNK_PREFIX + i, null);
      if (part == null) return null; // still waiting for chunks
      joined.append(part);
    }
    Config incoming = parseConfig(joined.toString());
    if (incoming == null) return null;
    if (incoming.updatedAt <= loadConfig(context).updatedAt) return null; // stale or duplicate
    saveConfigRaw(context, incoming);
    return incoming;
  }

  static List<ChatInfo> loadChatList(Context context) {
    String json =
        context
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CHAT_LIST_JSON, null);
    return parseChatList(json);
  }

  static long chatListReceivedAt(Context context) {
    return context
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getLong(KEY_CHAT_LIST_AT, 0);
  }

  static String chatListToJson(List<ChatInfo> chats) {
    try {
      JSONArray array = new JSONArray();
      for (ChatInfo chat : chats) {
        JSONObject obj = new JSONObject();
        obj.put("id", chat.id);
        obj.put("name", chat.name);
        obj.put("type", chat.type);
        obj.put("last", chat.lastTime);
        obj.put("unread", chat.unread);
        array.put(obj);
      }
      return array.toString();
    } catch (Throwable t) {
      return "[]";
    }
  }

  static List<ChatInfo> parseChatList(String json) {
    List<ChatInfo> out = new ArrayList<>();
    if (json == null || json.isEmpty()) return out;
    try {
      JSONArray array = new JSONArray(json);
      for (int i = 0; i < array.length(); i++) {
        JSONObject obj = array.optJSONObject(i);
        if (obj == null) continue;
        String id = obj.optString("id", "");
        if (id.isEmpty()) continue;
        out.add(
            new ChatInfo(
                id,
                obj.optString("name", id),
                obj.optString("type", ""),
                obj.optLong("last", 0),
                obj.optInt("unread", 0)));
      }
    } catch (Throwable ignored) {
      // Corrupt cache: assignment UI will show the empty state and ask to re-sync.
    }
    return out;
  }
}
