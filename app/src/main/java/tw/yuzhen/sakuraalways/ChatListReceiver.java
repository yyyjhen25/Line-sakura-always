package tw.yuzhen.sakuraalways;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Receives the chat list (id/name/type) exported by the hooked LINE process, in chunks, so the
 * settings app can show an assignment checklist. Explicit-component broadcasts only; the sender
 * is our own module code running inside LINE.
 */
public final class ChatListReceiver extends BroadcastReceiver {

  /** Set by MainActivity while visible so the checklist refreshes when a sync lands. */
  static Runnable onChatListStored;

  @Override
  public void onReceive(Context context, Intent intent) {
    try {
      // Exported (LINE is another package/signer): validate action +
      // structure/size/session timestamp; see CategoriesReceiver.
      if (!Categories.ACTION_CHAT_LIST.equals(intent.getAction())) return;
      String session = intent.getStringExtra("session");
      int index = intent.getIntExtra("index", -1);
      int total = intent.getIntExtra("total", 0);
      String chunk = intent.getStringExtra("chunk");
      if (!EffectSettings.isPlausibleChunk(session, index, total, chunk)) return;
      long before = Categories.chatListReceivedAt(context);
      Categories.storeChatListChunk(context, session, index, total, chunk);
      if (Categories.chatListReceivedAt(context) != before && onChatListStored != null) {
        onChatListStored.run();
      }
    } catch (Throwable ignored) {
      // A malformed chunk must never crash the settings app; next sync replaces it.
    }
  }
}
