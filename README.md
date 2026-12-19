# Sakura

讓 Android 版 LINE 整年飄櫻花的獨立 Xposed 模組，1.0 起不只是櫻花：
自訂聊天室分類、iOS 風格動畫與右滑返回、Material You 取色，
都裝在一個約 263KB 的小模組裡（1.6.3）。

<img src="docs/screenshot.jpg" alt="LINE 聊天室飄櫻花實機效果" width="320">

*實機效果（截圖已裁切並去除個人資訊）*

## 回饋：Bug 回報與功能建議

用起來有問題，或希望加入什麼功能，都非常歡迎回饋！請到
[GitHub Issues](https://github.com/yyyjhen25/Line-sakura-always/issues) 開新議題：

- 🐛 **Bug 回報**：選「Bug 回報」模板，附上重現步驟
- 💡 **功能建議**：選「功能建議」模板，說明想要的效果與使用情境

回報 Bug 時請盡量附上：Sakura 版本、LINE 版本、Android 版本／機型、
NPatch／Knot 版本與打包模式（Integrated／Local／Root）、重現步驟、
預期與實際結果、去個人資訊後的截圖或錄影，以及設定 App「探測與診斷」
裡的診斷資訊（複製貼上即可）。

> ⚠️ **隱私提醒**：Issues 是公開的。請勿貼上聊天內容、對方姓名／頭像、
> 電話、API key 或任何私人資訊；截圖請先裁切或遮蔽個人資訊。
> 診斷資訊只含 hook 狀態與崩潰堆疊，不含聊天內容，可放心貼上。

## 功能

### 飄落效果
- 十二種效果，各有自己的物理：櫻花、雪花、楓葉、雨絲（細長快速，不是 Q 版大水滴）、
  愛心（緩降旋轉）、星星（閃爍緩降）、泡泡（上浮搖擺）、螢火蟲（自由飛舞忽明忽暗）、
  銀杏（翻轉飄落）、紙片（快速翻散）、流星（斜向光尾劃過）、
  星空（閃爍星點緩慢漂移），或關閉。流星／星空為 AMOLED 純黑而生。
- 大小 50–200%、速度 30–250%、密度 20–250%，設定 App 即時預覽。
- 每個頁面單獨開關：聊天室／聊天列表／主頁／逛逛・VOOM／TODAY／錢包／其他頁面。
- 季節預設一鍵套用（春櫻／夏夜螢火／秋楓／冬雪）。

### 聊天室自訂分類
- 真正併入 LINE Labs 原生聊天室分類列：自訂分類（家人／工作／朋友／重要，
  可新增／改名／刪除，上限 50 個）由 LINE 原生渲染與篩選，不是懸浮按鈕。
- 同一個聊天可同時屬於多個分類；群組、多人聊天、官方帳號都能指派。
- 「未讀」動態分類自動收集所有未讀聊天（含群組），可開關。
- 分類管理在 LINE 內就能做（分類列「✎ 編輯」），與設定 App 雙向同步，
  以最後編輯者為準。
- 需開啟 LINE Labs「聊天室分類」；未開啟或 LINE 更新導致內部結構不符時，
  自動退回懸浮分類列，功能照常可用。

### 動畫
- 轉場動畫列表（1.5.0）：系統預設／iOS 滑入視差／淡入／縮放淡入／
  立方體／翻頁／門開／堆疊／底部彈出／縮放／無動畫，動畫頁點選即
  預覽並套用到 LINE 其他畫面；全域動畫速度 0–200% 縮放轉場時長。
- 1.5.8：聊天室進出的 iOS 滑入改用系統視窗轉場（LINE slide 資源，
  SurfaceFlinger 移動整個視窗 surface），不再 decor 平移、不再等冷載入，
  第一次點沒點過的聊天室也順；代價是這條路徑沒有底下列表視差，
  全域速度滑桿不影響它。其他樣式與非聊天室畫面維持 decor 路徑；
  飄落 overlay 在轉場與右滑期間暫停重繪（平常照飄）。
- Telegram 式右滑返回：聊天室任意位置往右拖，底下揭示真實聊天列表
  （透明視窗，iOS 同款手感），拖不夠彈回；失敗時自動退回快照揭示。
  手感維持 1.5.0（完成 0.30/0.85、彈回 0.50/1.00、橡皮筋 0.55、
  門檻 35%、甩動 800dp/s、投影 250ms）。
- 訊息彈跳、貼圖速度、底部導航彈跳為實驗性盡力而為。

### 設定 App
- Knot 式簡潔介面（1.2.2）：白底（深色等值）、搜尋膠囊「搜尋設定...」、
  小灰分區標籤、標題＋灰副標＋箭頭／櫻花粉開關列、極少卡片；
  首頁為分類清單（效果／分類／動畫／效能／外觀／備份／其他／關於），
  效能子頁保留儀表板圖表。外觀頁可切回 Liquid Glass 懸浮分頁底欄，
  櫻花 accent 與 Material You 保留。
- Material You 取色＋accent 選擇（櫻花粉／月光金／夜空藍／新芽綠／HSV 自訂）：
  設定 App 與 LINE 內對話框同步換色。
- 設定匯出／匯入備份（分類＋設定 JSON）、檢查更新、
  探測與診斷（崩潰報告只含堆疊，不含聊天內容）。

## 安裝

需要支援 libxposed API 101/102 的環境。只作用於 LINE 主程序
`jp.naver.line.android`。

### NPatch 非 Root（Integrated／Knot 打包模式，作者使用方式）
1. **先備份 LINE 聊天記錄。**
2. 安裝 Sakura APK。
3. NPatch 重新打包 LINE 時同時嵌入 **Knot** 與 **Sakura**，
   保持「強制啟用 MicroG 支援」開啟。
4. **每次打包的 keystore 選項保持相同**，簽名一致才能覆蓋安裝保留資料；
   換 keystore 或裝回原廠 LINE 會因簽名不同被拒，需先移除舊版（資料會消失）。
5. 登入還原後，開啟 LINE Labs「聊天室分類」啟用原生分類。

### NPatch Local 模式
安裝模組後在 NPatch 管理器啟用、LINE 加入作用域，強制停止並重開 LINE。
更換模組通常不需要重新修補 LINE。

### Root（Vector / LSPosed）
啟用 Sakura，作用域只勾 LINE，強制停止並重開 LINE。

更新模組：新版 APK 簽章相同可直接覆蓋安裝設定 App；
Integrated 模式下 LINE 內嵌的模組需重新打包才會更新，只改設定不用。

## 隱私

- 分類與設定存在本機；聊天清單（id／名稱／類型）只在本機模組與設定 App 間傳遞。
- 探測與診斷只收集類別名、欄位名與崩潰堆疊，不讀訊息內容；
  設定 provider 只允許 LINE 與本 App 查詢。
- 檢查更新只查詢 GitHub Releases，不送出任何資料。

## 已知限制

- 原生分類合併依賴 LINE 26.19.2 內部結構；LINE 更新後若形狀驗證不符，
  自動退回懸浮分類列（飄落與其他功能不受影響）。
- 全域動畫速度不影響 Compose 內部動畫；訊息／貼圖／導航動畫為實驗性。
- Android 無公開 backdrop blur，Liquid Glass 為半透明＋高光近似，不會真折射。
- 與 Knot 共存時，兩邊動畫功能同時開啟可能疊加，建議只開一邊。

## 建置

`./build-manual.sh` 以本機 JDK 17 與 Android SDK 建置簽章，
產出 `SakuraAlways-<version>-npatch.apk`。簽章 keystore 在本機 `signing/`
目錄、不進版控；請保留同一把，換簽章就無法覆蓋安裝。

## 致謝

分類與動畫的 hook 思路受 Knot 啟發，程式碼為獨立實作，未複製 Knot 原始碼。
介面光學原則參考 deepika-builds/liquid-glass（MIT）。

## 免責聲明

本專案為個人學習與自用工具，與 LINE Corporation 無關，也未經其背書。
使用 Xposed／NPatch 修改 App 可能違反服務條款或造成帳號風險，
請自行評估並備份聊天記錄。

## 1.0.1 效能診斷

針對「LINE 用一段時間變卡、需強制停止」的回報，先診斷再修復：
幀時間統計（>16/50/100/500ms 與最差幀）、主執行緒阻塞 >500ms 事件、
每分鐘記憶體趨勢（24 小時 ring buffer，含成長率）、process 運行時間與
活動／掃描／分類計數。只記數字與頁面類別名，不含聊天內容。
報告在設定 App「更多 → 探測與診斷 → 效能診斷」複製或分享，
可在該頁關閉記錄或清除資料。

## 1.0.2 效能守護

依 1.0.1 診斷（運行 113 分鐘 heap 504/512MB 頂上限、PSS 1484MB、
GC 852 次、主執行緒阻塞 1452 次）加入記憶體守護，設定 App
「更多 → 探測與診斷 → 效能診斷」可開關（預設開）：

- heap ≥85%：清快取（onTrimMemory＋圖片快取）、暫停飄落、分類掃描降至 10 秒；<80% 恢復。
- heap ≥88%：節流的 System.gc() 提示（至少間隔 5 分鐘）。
- heap ≥92% 且 LINE 在背景滿 60 秒：自動重啟 LINE process（取代手動強制停止）；
  前景與通話中永不重啟，冷卻 30 分鐘、每日上限 4 次。
- 幀／主執行緒阻塞 >500ms：暫停飄落 30 秒自我節流。
- 「一鍵重啟 LINE」按鈕與記憶體狀態顯示；守護事件寫入效能報告。

## 1.0.3 手機效能報告

設定 App「更多 → 探測與診斷 → 手機效能報告」產生整支手機的效能/電力報告：
機型、Android/One UI、RAM 與記憶體壓力、儲存空間、電池電量/健康/溫度/電壓/
瞬時電流、螢幕解析度與更新率、熱狀態、網路類型、開機運行時間。
開啟本頁時記錄電池取樣（保留 7 天），相隔 30 分鐘以上未充電取樣可估算
耗電 %/小時。App 前景使用時間（24 小時/7 天 Top 10）為可選功能，
需使用者在系統設定授權「使用情形存取權」，可關閉包含；報告只含裝置數字，
不含聊天內容、帳號或裝置序號，一鍵複製或分享給 Lunette 分析。

## 1.0.4 效能儀表板＋可選 Root

設定 App 新增「效能」分頁（首頁／效果／分類／翻譯／效能／更多六格玻璃標籤列），
把 1.0.1–1.0.3 的文字報告做成可視化儀表板：電池電量環形儀表與健康/溫度/電流、
RAM 與儲存使用量條、LINE heap 條與卡頓統計（幀、>50ms 比例、最差幀、主執行緒阻塞）、
LINE heap 趨勢線、電池耗電趨勢線、App 前景時間長條圖（需授權使用情形存取權）。
圖表以 Canvas 繪製、重新整理時動畫進場，深色/淺色與 Material You 取色同步；
文字版手機報告與 LINE 效能報告仍可一鍵複製。

Root 為可選進階工具：不請求就不會碰 su，全部非 Root 功能照常。按下「取得 Root 授權」
並在系統彈窗允許後，可讀取 dumpsys 電池資訊、記憶體程序 PSS 排行（長條圖），
以及經確認後清理 App 快取（pm trim-caches，只刪快取不刪資料）與停止指定程序
（系統關鍵程序與 Sakura 本身不在可停止清單，停止前跳確認）。

## 1.0.5 效能守護不暫停飄落

依使用者要求，效能守護不再因記憶體壓力或卡頓暫停飄落特效。heap ≥85%
仍清快取並把分類掃描降至 10 秒，heap ≥88% 仍有節流的 GC 提示，
heap ≥92% 且 LINE 在背景滿 60 秒仍自動重啟；幀／主執行緒阻塞 >500ms
改為只讓分類掃描降頻 30 秒。飄落只會依使用者效果／頁面開關停止，
或在右滑返回拖曳時依原有機制暫時隱藏。

## 1.1.1 NPatch 式介面

對照 NPatch Manager 截圖重排設定 App：淺色乾淨背景（深色模式等值）、
每頁大標題、藍色分區標籤、淺灰分組圓角卡，設定列統一為
圖示＋標題＋副標＋開關／值／箭頭，滑桿改粗藥丸軌道與白色圓鈕。
首頁加入桃色效能守護狀態橫幅、飄落效果／分類數統計大數字卡，
以及 Sakura／LINE／系統／裝置／架構的版本資訊清單。
底欄預設為 NPatch 式平面導航（選中項深色粗體），
「更多 → 外觀 → 懸浮分頁底欄」可切回 Liquid Glass 懸浮膠囊；
櫻花 accent、Material You 取色與全部功能保留。

## 1.2.0 LINE 設定頁注入

比照 Knot，把「Sakura 模組設定」列直接注入 LINE 自己的設定頁：
有 Knot 時排在 Knot「模組設定」列正下方（同一個 Knot 區塊），沒有 Knot 時
自成「Sakura」區塊排在「個人資訊」上方。列是 LINE 原生列版型
（櫻花圖示＋標題＋箭頭），點按開啟 Sakura 設定 App，返回鍵回 LINE。

機制不靠寫死混淆類別名：以未混淆的 fragment 類別名與資源名稱為錨點，
從活的 adapter／項目物件即時探索 setItems、bind 與欄位形狀，複製既有列
模板插入；形狀驗證不符時不動 LINE 設定，改在 Knot 列下方顯示備援懸浮列。
注入狀態（native-under-knot／native-own-section／fallback-overlay）會出現在
設定 App「探測與診斷」的 hook 狀態裡。LINE 更新後若設定頁結構改變，
最差只是退回備援列或不顯示，飄落與其他功能不受影響。

## 1.2.1 效能儀表板修復＋改名 Sakura

修復效能頁完全沒有數值：manifest 缺 `ACCESS_NETWORK_STATE`，
`ConnectivityManager` 讀網路類型時拋 `SecurityException`，
整段 snapshot 被 catch 吞掉，電池／RAM／儲存明明讀得到也一起空白。
1.2.1 補上權限、網路讀取失敗改為顯示原因、各卡失敗互不影響，
頁首加狀態列（更新時間／失敗原因），效能頁每 2 秒自動更新
（切換分頁或離開即停止），手動重新整理保留。
名稱統一改為 **Sakura**（App 名稱、LINE 設定列、報告標題），
package 與 provider authority 不變，覆蓋安裝與設定保留。

## 1.2.2 Knot 式簡潔設定介面

依使用者提供的 Knot 設定錄影重排 Sakura 設定 App 內部介面：首頁改為
「模組設定」分類清單（效果／分類／翻譯／動畫／效能／外觀／備份／其他／關於），
頂部搜尋膠囊可篩選並跳到對應設定；各子頁統一白底（深色模式等值）、
小灰分區標籤、標題＋灰色副標＋箭頭或櫻花粉開關的簡潔列，移除卡片堆疊與
預設底欄（外觀頁仍可開啟 Liquid Glass 懸浮底欄）。效能子頁保留電池環、
RAM／儲存條、LINE heap／卡頓、趨勢線與 Top App 圖表，周邊改簡潔列。
名稱統一為 **Sakura**；全部功能與設定儲存格式不變，覆蓋安裝保留設定。

## 1.3.0 花瓣重畫＋iOS spring＋移除翻譯

- 櫻花花瓣依參考圖重畫：單片花瓣、頂端 V 形缺口、粉紅漸層，
  飄落效果、App 圖示與 LINE 設定列一致；不再像愛心。
- App 圖示改為櫻花為主、白底；LINE 設定列櫻花去背（透明底），
  不再出現白色方塊。設定清單箭頭與開關靠最右。
- 右滑返回改 iOS spring（motion tokens：smooth 0.5/1.0、snappy 0.3/0.85、
  bouncy 0.5/0.7）：放手速度投影決定完成或彈回、邊界 rubber-band 阻力、
  彈回途中可抓住接續拖曳並保留速度。
- Watchdog 心跳改 250ms，連續阻塞合併為單一 episode（記錄峰值），
  不再每秒誤報。效能守護新增 PSS >900MB 清快取（heap 低也觸發，
  <850MB 且 heap <80% 解除掃描降頻）；飄落仍永不被守護暫停。
- 原生分類加強 shape 驗證（欄位非 static、x7 回傳型別、StateFlow 形狀），
  診斷標明 anchor-fallback；DexKit 未打包（AAR＋native lib 需在 NPatch
  LINE 內 staging，風險高），形狀不符仍退回懸浮分類列。
- **移除翻譯功能**：設定頁、輸入按鈕、長按小按鈕與相關設定傳輸全部刪除；
  舊設定／舊備份中的翻譯欄位會被忽略，匯入不受影響。

## 1.4.0 AMOLED＋流星／星空＋Motion 動畫

- **AMOLED 純黑背景開關**（外觀頁）：背景與卡片改為純黑（#000000），
  強制深色；設定 App、預覽與 LINE 內編輯分類對話框同步，
  accent／Material You accent 保留、僅中性色去黑。設定經
  provider／廣播／快取／備份完整傳輸，舊備份缺欄位預設關閉。
- **新飄落效果**：流星（斜向快速劃過、亮頭＋漸層光尾、呼吸閃爍，
  稀疏出現）與星空（大量小星點＋少數四角星、各自相位閃爍、
  近乎靜止的緩慢漂移）。大小／速度／密度滑桿照常套用，
  效果選單與圖示同步新增。
- **整體動畫改進**（Motion／anime.js／Lottie 原則，不引入 Web 庫）：
  新增 `Motion.java` motion tokens（smooth／snappy／bouncy／press，
  response＋damping 解析 spring 曲線），設定 App 頁面轉場、列表
  stagger 交錯進場、按壓回饋、開關 pop＋觸覺、滑桿數值放大、
  分頁／分段泡泡旅行、效果磚選取，以及 LINE 內右滑返回／訊息／
  導航 spring 全部改用同一套 tokens；平滑插值 helper（damp／lerp）
  供連續值動畫使用。介面維持 Knot 式簡潔清單。

## 1.5.0 轉場動畫列表

- **動畫頁轉場列表**：系統預設／iOS 滑入視差／淡入／縮放淡入／立方體／
  翻頁／門開／堆疊／底部彈出／縮放／無動畫，簡潔清單列（標題＋說明＋
  勾選靠右），點選即在上方預覽並即時同步到 LINE。樣式靈感來自
  AwesomeNavigation、LightNavigation、glide_transitions 與
  FragmentAnimations（cube/flip），獨立實作、未引入外部庫。
- **LINE 套用方式**：選定樣式時以 `overridePendingTransition(0,0)` 抑制
  系統視窗動畫，改由 decor transform（位移／縮放／透明／rotationY＋
  cameraDistance）執行進場與返回；模組自己的 anim 資源無法被 LINE 的
  視窗轉場載入（資源在模組 package），decor 方式同時讓全域速度滑桿
  能縮放轉場時長。Trampoline／splash／對話框式視窗排除，右滑返回
  維持自己的手勢動畫、不受轉場樣式影響，轉場期間暫停飄落粒子。
- 舊版 `ios_zoom` 設定自動讀作「縮放淡入」；轉場樣式經
  provider／廣播／快取／備份傳輸，舊備份匯入不受影響。

## 1.5.7 聊天室冷載入進場

- **證據**：1.5.6 實機診斷 `anim-enter-wait waitMs=34-41
  firstFrameMs=27 timeout=false`，第一幀很快就好，但滑入途中仍有
  49/83ms 的最差幀間隔；使用者回報每個聊天室第一次點會卡、
  第二三次順。結論是第一幀存在不等於內容載入完成，冷載入
  （訊息／圖片）是在滑動途中才跑。
- **改法（只改一個機制）**：聊天室 decor 先停在螢幕外（底下列表
  可見、無黑畫面），等內容存在、排版完成、第一幀畫出，且幀率
  穩定——第一幀之後連續 4 個幀間隔 ≤24ms、且至少等 70ms——
  才以約 250ms 減速曲線滑入；冷載入的大間隔會重置連續計數，
  所以冷聊天室等載入爆發過去才滑，熱聊天室沒有爆發、在最低
  等待就通過。上限 350ms，逾時照樣滑入，不會卡住不動。
  星空／飄落 loadshed、快照延後擷取、右滑返回 1.5.0 手感、
  動畫不關閉，全部維持；不新增複雜微調選項。
- **診斷**：`anim-enter-wait` 新增 `reason=stable/cap`、
  `stable=n/4`、`worstWaitGap`、`waitFrames`；新增
  `anim-transition-history`，保留最近 6 次轉場（enter/exit、
  畫面名稱、等待 ms、滑動最差間隔、幀數），進設定頁看診斷
  不會再把聊天室進場證據覆蓋掉。

## 1.5.8 iOS 滑入改系統視窗轉場

- **證據**：1.5.7 實機 `anim-transition-history` 等待 76–374ms，
  最差幀間隔仍有 8/41/74/50/83/58ms——等幀率穩定再滑 decor
  並不可靠，冷載入爆發會在滑動途中繼續，全螢幕 Compose decor
  平移也要重繪。
- **改法**：使用者選定的「iOS 滑入視差」聊天室進出改回 0.6.3 的
  系統視窗轉場（`overridePendingTransition`／API 34
  `overrideActivityTransition`，LINE 自身 `slide_in_right`／
  `slide_out_left` 進場、`slide_in_left`／`slide_out_right` 返回，
  解析不到時退 framework 內部 slide 資源），由 SurfaceFlinger
  移動視窗 surface，不再 decor transform、不再螢幕外等待。
  其他樣式（含底部彈出、非聊天室畫面）維持原 decor 路徑；
  右滑返回手勢不變；轉場期間飄落 loadshed、快照延後擷取維持。
- **診斷**：`anim-transition-history` 新增 `mode=` 欄位，系統路徑
  記 `wait=0ms ... mode=system-window`；`anim-enter-wait` 記
  `waitMs=0 reason=system-window`；`anim-transition-mode` 會顯示
  實際解析到的 slide 資源名。

## 1.5.9 右滑返回狀態 watchdog

- **證據**：實機錄影聊天列表上下滑完全沒反應，LINE 在前景活著；
  診斷 `anim-swipe-back-last: tracking mid-screen on
  ChatHistoryActivity` 卡住不動，轉場與右滑幀況本身正常。
  右滑手勢的 tracking 狀態在 UP/CANCEL 沒送達 hook 時（系統手勢、
  其他路徑 finish、舊 decor 分派）會永久殘留，干擾列表觸控。
- **改法**：tracking 閒置 1.5 秒、dragging 閒置 4 秒無 MOVE/UP
  由 watchdog 自動重置；回到聊天列表／非聊天室畫面 resume、
  pause/stop、destroy、finish、非聊天室觸控、舊 decor 觸控、
  UP 落在其他 Activity，都會清掉殘留狀態。非聊天室畫面的觸控
  永遠不被右滑機制吞掉（completing 狀態亦然）；UP/CANCEL/
  POINTER_UP 必清 tracking。右滑手感、系統視窗轉場進場、
  其他功能全部維持。
- **診斷**：watchdog 或生命週期重置觸發時，
  `anim-swipe-back-last` 顯示 `reset (原因)`，例如
  `reset (watchdog-tracking-timeout)`、`reset (main-resume)`。

## 1.6.0 右滑 tracking 硬性失效

- **證據**：1.5.9 實機畫面又卡住，診斷仍是
  `anim-swipe-back-last: tracking mid-screen on ChatHistoryActivity`，
  歷史含聊天室 exit、ChatHistoryPreview 進出。1.5.9 的閒置 watchdog
  被使用者滑動卡住的列表不斷刷新，永遠不觸發；且
  ChatHistoryPreview 等 `.chathistory.` 子畫面被誤判為聊天室，
  tracking 能在子畫面續命。
- **改法**：聊天室身分收緊為只有真正的 `ChatHistoryActivity`；
  tracking 絕對時限 700ms（自 DOWN 起算，MOVE／觸控永不刷新），
  未轉成拖曳即取消並放行觸控；任何 Activity 轉場（startActivity／
  finish／pause／其他畫面 resume，含選單／預覽／另一個聊天室）
  立刻清掉 tracking；觸控落在 owner 以外畫面只清狀態、永不刷新
  計時；dragging 綁定 owner 且 owner 必須是 resumed top。
  合法聊天室內右滑手感不變。
- **診斷**：`anim-swipe-back-last` 重置時顯示
  `reset (原因) owner=… trackAgeMs=… dragging=…`。

## 1.6.1 透明層觸控穿透＋主執行緒卡死證據

- **證據**：1.6.0 實機畫面又卡住，但診斷
  `anim-swipe-back-last: completed`（tracking 已正常結束）、
  preview exit 正常、snapshot ageMs=197990、
  loadshed `registered=68 viewsStopped=60 instances=1 attached=0`、
  settings-inject pending。剩下兩個嫌疑：透明的 Sakura 層
  （snapshot／backdrop／shadow／return cover／飄落 overlay／
  分類 strip 容器）殘留吃觸控，或主執行緒真的凍結。
- **觸控穿透**：所有非互動 Sakura 層一律 touch-through——
  飄落 overlay（`SakuraView` 建構即設定，`dispatchTouchEvent`／
  `onTouchEvent` 永遠回 false）、右滑 snapshot／backdrop／
  edge shadow（shadow 新增 tag）、return cover、舊 dim；
  分類 strip 全螢幕容器與 chip 列本身不吃觸控（只有 chip 與
  strip 捲動區互動）；設定 fallback 列只有列本身可點，
  子 view 不取觸控。全部 `clickable=false`、`focusable=false`、
  touch listener 回 false，attach／loadshed stop／resume 時
  重複斷言。
- **殘留層清掃**：新增 stale-layer sweep，依 tag 掃 decor
  直接子 view，移除重複／孤兒的 snapshot／backdrop／shadow／
  cover（靜態欄位已清空也找得到）；在 resume／pause／stop／
  destroy／finish／Activity 轉場／拖曳開始／cleanup／enter 時
  執行，不再只靠某個 animator end-action。completing／
  finishing 右滑的原子畫面維持到 destroy，不提前拆。
  飄落 overlay 去重（同 decor 只留一個）、detach 全移除、
  孤兒 registry 修剪；loadshed 有 3 秒上限強制恢復，
  cleanup 同步清 `transitionRunning`，GONE 的 overlay
  不會無限期殘留。右滑手感、系統視窗轉場、其他功能不變。
- **主執行緒 watchdog**：背景執行緒＋主執行緒 500ms heartbeat，
  卡住超過 2 秒時擷取主執行緒 stack（只有 class/method＋行號，
  無參數、無內容），含時間、Activity 簡名、卡住毫秒數；
  同一 episode 只擷取一次、持續卡住每 10 秒才更新，
  程序被凍結／doze 時不誤報。永遠開啟（不受效能診斷開關影響），
  不阻塞主執行緒。
- **診斷**：hook 狀態新增
  `anim-stale-layers: removed=… lastSweep=… staleOverlays=…
  loadshedForceResumes=…` 與
  `anim-main-stall: count=… last=… act=… stallMs=… stack: …`
  （效能診斷報告也有 `anim-main-stall`）。畫面再卡住時，
  先等 3 秒再複製診斷：有 `anim-main-stall` 就是主執行緒
  真的卡在 stack 顯示的位置；沒有 stall 但
  `anim-stale-layers removed` 增加，就是殘留層被掃掉。

## 1.6.2 長按預覽完全排除

- **證據**：使用者確認重現路徑——列表長按聊天室跳出訊息預覽
  （ChatHistoryPreviewActivity），預覽後畫面卡死動彈不得，1.6.1
  依然如此；效能診斷 `anim-main-stall: none`、幀正常、heap
  147/512MB、PSS 555MB——主執行緒沒凍結，是觸控被擋。
- **根源**：預覽仍被兩處 `.chathistory.` contains 判斷誤判成
  聊天室：`isChatDestination` 把預覽送進聊天室系統視窗轉場／
  suppress 路徑，`SakuraModule.isChatActivity` 把預覽當聊天室掛
  飄落 overlay 並覆寫 currentChatActivity；轉場 decor 路徑
  （prepareEnter／startPop 延遲 finish）也沒有排除預覽。
- **改法**：預覽與聊天子畫面（名稱含 Preview／ChatMenu，或
  `.chathistory.` 下非真聊天室／非 Launch 的 Activity）完全
  hands-off——不 arm／不吃觸控、不做轉場 decor、不 suppress
  LINE 自己的轉場、不 loadshed、不加任何 Sakura 層、不掛 overlay
  與分類 strip、不覆寫 current chat/main 追蹤、不成為
  lastResumed。預覽 finish 立即放行（不延遲），預覽進出／
  pause 與回到列表的第一次 resume 都強制重置全部觸控／右滑
  狀態（含 completing／finishing）、結束 loadshed、清掃列表
  decor 殘留層並還原 transform。列表本身的觸控永遠不被
  Sakura 吃掉，列表長按不 arm 任何手勢。
- **診斷**：hook 狀態新增
  `anim-preview: last=… enters=… exits=… resets=… exitPending=…`。

## 1.6.3 右滑返回延伸到所有子頁面

- **範圍**：右滑返回從聊天室延伸到所有子頁面（設定子頁、個人
  檔案、貼圖頁等），主頁五個分頁不生效（使用者選定）。聊天室
  手感、系統視窗進出轉場、1.6.2 預覽 hands-off 完全不變。
- **排除**：MainActivity、長按預覽／聊天選單子畫面（1.6.2）、
  trampoline／launch、splash、通話（VoIP）、相機／QR 掃描、
  照片／影片檢視與播放（水平翻頁）、地圖、繪圖／圖片編輯、
  dialog／popup 式小視窗、登入／驗證流程、WebView／瀏覽器頁。
- **防誤觸**：子頁面中段起拖門檻比聊天室更嚴（36dp、水平
  主導比 2.0），垂直捲動與長按不受影響；tracking 700ms 絕對
  上限、owner 綁定、watchdog、轉場重置全部沿用並一般化到
  子頁面 owner。子頁面必須在 resume stack 下方有活著的上一頁
  才生效，深連結的根頁面不會被滑出 LINE。
- **揭示**：子頁面 resume 時同聊天室做 translucent 轉換，拖曳
  露出真實上一頁；轉換未完成／失敗時，聊天列表 snapshot 只在
  下方是 Main 時使用，子頁疊子頁降級為深色 backdrop，不露錯頁。
- **診斷**：`anim-swipe-back-last` 顯示 chat／subpage 與 owner
  class；新增 `anim-swipe-back-counts: chat=… subpage=… stack=…`。
- **開關**：沿用既有「右滑返回」開關控制全部範圍，無新微調選項。
