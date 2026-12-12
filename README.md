# Sakura Always

讓 Android 版 LINE 聊天室整年飄櫻花、雪花、楓葉或雨滴的獨立 Xposed 模組。0.1.1 已在 NPatch 非 Root 環境實機測試成功。

<img src="docs/screenshot.jpg" alt="LINE 聊天室飄櫻花實機效果" width="320">

*實機效果（截圖已裁切並去除個人資訊）*

## 設定

打開 **Sakura Always** App 即可調整，附即時預覽：

- **飄落效果**：櫻花 🌸、雪花 ❄️、楓葉 🍁、雨滴 🌧️，或關閉。
- **大小**：50%–200%。
- **速度**：30%–250%。
- **密度**：20%–250%。

雨滴刻意畫成細長、快速、微微傾斜的雨絲，不是大顆 Q 版水滴。設定會自動儲存，回到 LINE 聊天室就套用；LINE 正在執行時也會即時更新。

設定傳遞方式：設定 App 把值存在自己的 SharedPreferences，透過唯讀 ContentProvider 提供給 LINE 程序內的覆蓋層，每次進入聊天室時讀取；同時用廣播即時推送，並在 Provider 無法被 LINE 解析時（Android 套件可見性限制）改走廣播請求／回覆，LINE 端會把最後一次收到的設定快取起來。

## 為什麼不直接改 Knot？

先做成獨立小模組，原因很簡單：

- 不動 Knot 既有功能，測試失敗也只影響飄落效果。
- 不依賴 LINE 櫻花季的遠端設定或日期判斷。
- 確認效果、效能與相容性後，再把 `SakuraView` 與 Hook 移植進 Knot，變成正式設定項目。

## 實作方式

- 使用 libxposed API 102。
- 只作用於 LINE 主程序 `jp.naver.line.android`。
- Hook `Activity.onResume()` / `onPause()`，辨識 `ChatHistoryActivity`。
- 在聊天室視窗加入透明、不可觸控的覆蓋層（`SakuraView`）。
- 離開聊天室、切到背景或 View 被移除時停止動畫。

## 安裝測試

### NPatch 非 Root（Local 模式）

1. 安裝 Sakura Always APK（新版可直接覆蓋舊版，簽章相同）。
2. 在 NPatch 管理器啟用 **Sakura Always**，並把 **LINE** 加入作用域。
3. 強制停止 LINE，再重新開啟。
4. 進入任一聊天室，應該會看到選定的效果持續飄落。

Local 模式更換或新增模組通常不需要重新修補 LINE。

### NPatch 非 Root（Integrated／Knot 打包模式）

1. **先備份 LINE 聊天記錄。**
2. 先安裝 Sakura Always APK，讓 NPatch 能選到這個模組。
3. 重新打包 LINE 時，同時嵌入 **Knot** 與 **Sakura Always**。
4. 保持「強制啟用 MicroG 支援」開啟，再完成打包與安裝。
5. 登入並還原聊天記錄後，進入任一聊天室測試。

Integrated 模式的模組在打包時就固定，新增或更新模組需要重新打包；只改設定（效果／大小／速度／密度）不用。

### Root 環境

在 Vector / LSPosed 啟用 Sakura Always，作用域只勾選 LINE，強制停止並重開 LINE。

## 建置

`./build-manual.sh` 會用本機 JDK 17 與 Android SDK 手工建置並簽章，產出 `SakuraAlways-<version>-npatch.apk`。簽章 keystore 放在本機 `signing/` 目錄、不進版控，確保新版能覆蓋安裝舊版；第一次建置時若不存在會自動產生，之後請保留同一把，換簽章就無法覆蓋安裝。

## 已知限制

- 效果覆蓋在聊天內容上方，但不攔截觸控。
- 若 LINE 未來更換聊天室 Activity 名稱，需要更新辨識規則；Logcat 會以 `SakuraAlways` 標籤印出目前 Activity 名稱，方便除錯。
- 需要支援 libxposed API 101/102 的框架；舊版 Xposed API 82/93 模組環境不能直接使用。

## 免責聲明

本專案為個人學習與自用工具，與 LINE Corporation 無關，也未經其背書。使用 Xposed／NPatch 修改 App 可能違反服務條款或造成帳號風險，請自行評估並備份聊天記錄。
