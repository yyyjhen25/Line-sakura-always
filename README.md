# Sakura

讓 Android 版 LINE 整年飄櫻花的獨立 Xposed 模組，1.0 起不只是櫻花：
自訂聊天室分類、iOS 風格動畫與右滑返回、Material You 取色，
都裝在一個約 263KB 的小模組裡（1.6.4）。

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
- 畫面轉場只有 iOS 滑入（1.6.9）：其他十種樣式（系統預設／淡入／
  縮放淡入／立方體／翻頁／門開／堆疊／底部彈出／縮放／無動畫）與
  隱藏的 ios_zoom／click_zoom 已刪除，動畫頁只剩一列 iOS 滑入（點按
  預覽）；全域動畫速度 0–200% 縮放 decor 轉場時長，0% 立即切換。
  舊設定／備份裡的轉場值自動遷移為 iOS 滑入。
- 1.5.8：聊天室進出的 iOS 滑入改用系統視窗轉場（LINE slide 資源，
  SurfaceFlinger 移動整個視窗 surface），不再 decor 平移、不再等冷載入，
  第一次點沒點過的聊天室也順；代價是這條路徑沒有底下列表視差，
  全域速度滑桿不影響它。非聊天室畫面維持 decor 滑入路徑；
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
  探測與診斷（頂部 Hook 健康燈：原生分類／設定注入／右滑／預覽／
  飄落天氣／DexKit／效能守護六列狀態燈；崩潰報告只含堆疊，不含聊天內容）。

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

- 原生分類合併依賴 LINE 內部結構（已適配 26.20.0 與 26.19.2 兩組錨點）；LINE 更新後若形狀驗證不符，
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
DexKit 探測（1.6.8）使用 LuckyPray/DexKit 2.3.1（Apache-2.0，核心 LGPL-3.0）。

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

## 1.6.4 LINE 26.20.0 適配

- **背景**：LINE 更新到 26.20.0（262000117）後，混淆錨點全數改名，
  1.6.3 的原生分類合併會因形狀驗證不符自動退回 overlay 分類列
  （不會崩潰，但分類不再原生渲染）。
- **查證**：取得官方簽章的 26.20.0 base APK（classes5/6.dex）逐一
  對照：ChatListViewModel `y72.p1`（build `H6`／select `O6`、folders
  flow 欄位 `Z`、selected flow 欄位 `A`）、sealed folder `b62.a`
  （欄位 a/b/c/d 與 folderId 9000–9004 不變）、Friend `b62.a$b`、
  頁面 ViewModel `y72.e1`（folderId 欄位 `b`、click `H6`／
  long-press `a4`）、analytics label `n62.a.a`、click analytics
  `q62.a.a`、UTS facade `c91.h3`（`o()` 回傳 enum `c91.h3$b`、
  click／long-click `h`／`m`）。ChatHistoryActivity／
  ChatHistoryPreviewActivity／MainActivity、設定頁
  LineUserMainSettingsFragment 與 `setting_list`、ChatHistoryRequest、
  假標題 resId 區段（26.20.0 無 0x7f0f 資源型別）皆不變。
- **做法**：錨點改為版本 profile 列表（26.20.0 優先、26.19.2 相容），
  每組先完整形狀驗證才安裝 hook；全不符時維持 overlay fallback。
  右滑返回、預覽 hands-off、系統視窗轉場完全不動。
- **診斷**：hook 狀態新增 `anchor-profile:` 行，顯示命中的 LINE
  版本錨點（或 none 與各 profile 失敗原因）；各 hook 行改為通用名稱
  並附實際錨點。

## 1.6.5 天氣連動飄落＋新天氣效果

- **新效果**（效果列表可手動選）：晴天太陽（暖色光點＋斜射光束，無卡通太陽臉）、
  刮風落葉（葉子橫向被風吹、陣風忽強忽弱、方向依風向）、陰天雲絮（柔軟雲團橫移）、
  雷雨微光（雨絲＋偶爾微弱閃電光暈）、霧氣（緩慢霧帶）、彩虹光點（淡彩虹弧＋粉彩光點）。
  粒子數有上限、維持約 30fps、轉場 loadshed 不變。
- **天氣連動開關**（效果頁）：開啟後依 Open-Meteo 目前天氣自動選效果，關閉恢復手動選擇；
  手動選「關閉」仍是總開關。資料快取 30 分鐘，超過 3 小時或離線退回手動效果。
- **位置方式**：自行設定城市（預設宜蘭市，含羅東／蘇澳／平溪／台北／台中／大肚等 16 城）
  或跟隨定位（粗略定位權限，座標先四捨五入到 0.1 度約 11 公里才送 Open-Meteo，
  精確座標不儲存、不記錄；移動超過約 10 公里或快取過期才更新；拒絕授權自動退回手動城市）。
- **對照**：晴天→晴天太陽、晴夜→星空、多雲→雲絮（夜→星空）、陰天→雲絮、霧→霧氣、
  毛毛雨出太陽／白天輕陣雨→彩虹光點、雨→雨絲（密度依降雨量）、雷雨→雷雨微光、
  雪→雪花；乾冷天氣陣風 ≥39km/h 或持續風 ≥29km/h 時覆蓋為刮風落葉（雨雪雷不覆蓋）。
- **隱私**：天氣只在設定 App 抓取，LINE 程序不連網，只收到天氣代碼／效果／密度速度／
  城市標籤；診斷 `weather-link:` 行不含座標。設定頁顯示目前天氣、選定效果與更新時間，
  點狀態行可立即更新。

## 1.6.6 天氣效果重繪

- 六種新天氣效果（晴天太陽／刮風落葉／陰天雲絮／雷雨微光／霧氣／彩虹光點）
  全面重繪：改用預先渲染的柔邊漸層 sprite（雲團、霧帶、光點），不再用
  硬邊橢圓與直線光束；AMOLED 純黑上 alpha 大幅降低（雲 19–34、霧 14–26、
  彩虹弧三層柔邊、雷雨閃光上限降低），顏色改藍灰／低彩度秋色。
- 雲絮更小更少更慢、霧帶更寬更淡；太陽改暖色光暈＋柔光束＋光塵；
  落葉縮小、顏色柔和。粒子上限維持或降低，約 30fps 不變。

## 1.6.7 右滑返回 scrim＋邊緣陰影

- 右滑拖曳時，被露出的上一頁加一層 iOS 式暗幕（scrim）：拖曳開始
  alpha 0.32，隨進度線性淡到 0，完成返回時無閃爍；取消回彈時暗幕
  回到最深但被頁面蓋住，移除不可見。暗幕在上一頁之上、拖曳頁之下，
  只暗露出的區域，不暗拖曳頁本身。
- 拖曳頁左緣維持既有 28dp 漸層陰影（濃度沿用邊緣陰影設定）。
- 不做上一頁視差 transform（閃爍前科）；觸控狀態機、預覽 hands-off、
  系統視窗轉場、天氣效果皆不動。scrim 與陰影同為 touch-through，
  並納入 stale-layer sweep 與 cleanup。

## 1.6.8 DexKit 探測版

- **目的**：只驗證 DexKit 能否在 NPatch 的 LINE 程序內運作，**不切換正式錨點**；
  原生分類仍以人工版本 profile（26.20.0／26.19.2，形狀驗證）為準，
  probe 結果不餵回任何正式路徑，失敗也不影響分類／右滑／預覽。
- **做法**：LINE 冷啟動後延遲 6 秒、最低優先權背景執行緒跑一次：
  先試 `System.loadLibrary("dexkit")`，不行就從 Sakura APK（再不行從 LINE APK）
  解出 `lib/<abi>/libdexkit.so` 到 LINE cache 目錄載入；接著以結構簽名掃描
  LINE base APK——Friend 資料夾建構子 `<init>(ArrayList, boolean)`＋數字 9001、
  資料夾類別欄位型別 short＋int＋boolean＋List、build 方法
  `(List) -> ArrayList`＋數字 9000——與手動 26.20.0 錨點比對是否命中。
- **快取**：結果依 LINE APK 指紋（versionCode＋base/split 長度與 mtime 的
  SHA-256 前綴）存在 LINE files 目錄；同版本暖重啟直接 `cache=hit` 不重掃，
  LINE 更新自動失效重掃。載入失敗不快取，下次冷啟動重試。
- **診斷**：hook 狀態新增一行
  `dexkit-probe: load=ok:library|extract-module|extract-line|fail(例外類別)
  cache=hit|miss|skip scanMs=… dex=… matches=friendCtor:<n>/<yes|no>,
  folderClass:<n>/<yes|no>,build:<n>/<yes|no> manual=… fp=…`
  （只含類別名與數字，不含聊天內容與路徑）。
- **代價**：APK 由約 283KB 增至約 1.9MB（DexKit classes＋kotlin-stdlib＋
  flatbuffers 進單一 dex，arm64-v8a／armeabi-v7a 兩份 .so 未壓縮存放）；
  `libdexkit.so` 只依賴系統庫，不需 libc++_shared。
- **授權**：DexKit（org.luckypray:dexkit 2.3.1）為 Apache-2.0，核心
  （Core/）為 LGPL-3.0；flatbuffers-java 為 Apache-2.0，kotlin-stdlib 為
  Apache-2.0。本專案以未修改的函式庫形式連結使用。

## 1.6.9 Hook 健康燈＋轉場只留 iOS 滑入

- **健康燈**：設定 App「探測與診斷」頂部新增七列狀態燈（Knot 式清單，
  一功能一列、燈與狀態字在右）：原生分類錨點、LINE 設定頁注入、右滑
  返回、長按預覽 hands-off、飄落／天氣連動、DexKit 探測、效能守護。
  綠＝正常（已驗證運作）、黃＝降級（fallback 中或達門檻，如懸浮分類列、
  快照揭示、天氣過期退手動、heap ≥85%）、紅＝失敗（無 fallback，如
  DexKit 載入失敗、右滑 hook 安裝失敗）、灰＝尚未檢查或已關閉（不當
  失敗）。LINE 更新後哪個 hook 死了，一眼看得到，不用等回報。
- **來源**：只解析 LINE 已回報的既有診斷（hook_status＋效能報告）與
  本機開關，**不新增任何 LINE hook**，不含聊天內容；複製診斷結果時
  頂部附健康燈摘要。DexKit 探測（1.6.8）保留不變。
- **轉場只留 iOS 滑入**（個人使用）：刪除設定列表其他十種樣式
  （系統預設／淡入／縮放淡入／立方體／翻頁／門開／堆疊／底部彈出／
  縮放／無動畫，11→1）與隱藏 legacy ios_zoom／click_zoom，共 12 個
  style 值；對應 decor transform、zoom 系統動畫、點擊縮放 tap-origin
  等代碼路徑一併移除。聊天室進出維持 1.5.8 系統視窗滑入、右滑返回
  維持手勢＋1.6.7 scrim／邊緣陰影、預覽 hands-off 不動；非聊天室
  畫面 decor 滑入。行為等同舊版選 iOS 滑入；舊設定／備份的轉場值
  自動遷移為 ios_push，全域速度 0% 仍為立即切換。轉場深度／Hero／
  點擊縮放的微調控制一併移除（數值欄位保留供備份相容，不再驅動
  LINE 轉場）。

## 1.6.10 彈性訊息氣泡＋Liquid Glass

兩項皆為實驗性、**預設關閉**，健康燈／iOS 滑入／DexKit 探測保留不變。

- **彈性訊息氣泡**（動畫設定 → 手勢與細節）：按壓聊天室訊息時 spring
  彈性回饋（按壓縮小、放手彈回，拖曳時橡皮筋微跟隨）。只觀察觸控、
  永不攔截：上下捲動、右滑回覆、右滑返回、長按預覽／選單一出現立刻
  取消並彈回原狀，預覽頁完全 hands-off。LINE 聊天室為 Compose 繪製、
  沒有逐則氣泡的 View，多數情況走整頁微彈性 fallback（以觸點為中心
  scale 0.996）；診斷 `elastic-glass:` 行的 perView／fallback 計數會
  顯示實機實際走哪條路。
- **LINE Liquid Glass**（外觀）：主頁底欄加上半透明玻璃膠囊（漸層＋
  亮邊＋陰影，**無即時模糊**，一層靜態 overlay 的幀成本）與 spring
  指示膠囊跟隨分頁點按；聊天室頂欄與輸入列同款玻璃條。只在找得到
  真實容器時才疊加：Knot 隱藏分頁時底欄不存在，自動跳過不浮空
  （診斷 `bar=skipped-no-tabbar`），頂欄／輸入列找不到同樣跳過。
  玻璃層全部 touch-through，關閉開關立即移除。
- **診斷**：`elastic-glass: elastic=on/off perView=… fallback=…
  cancels=… glass=on/off bar=… header=… input=… taps=…`
  （只含計數與狀態，不含聊天內容）。

## 1.6.11 DexKit 正式接管原生分類錨點

探測證據（2026-12-21，LINE 26.20.0）：`load=ok:library scanMs=305`，
friendCtor／build 唯一命中、folder class 在集合內，全與手動錨點一致。
本版讓 DexKit 結構解析正式成為原生分類錨點的第一來源：

- **優先序**：DexKit 快取錨點（依 LINE APK 指紋快取）→ 手動 profile
  （26.20.0／26.19.2）→ 懸浮分類列。每一層安裝前都做完整形狀驗證，
  快取來自舊版 LINE 也只會驗證失敗、自動退手動，不會裝錯 hook。
- **不擋啟動**：冷掃描在低優先權背景執行緒非同步跑（約 0.3 秒量級），
  本程序先由手動錨點（或懸浮列）承載；解析驗證通過後寫入快取，
  下次啟動直接由 DexKit 接管。若快取與手動都未命中（新版 LINE 首跑），
  解析完成後在同一程序晚裝 hook（rescue），不用等重啟。
- **唯一性門檻**：friend ctor 與 build 方法必須各唯一命中，onSelected
  必須是 ViewModel 上唯一的 `(Long)` 方法，兩個 StateFlow 欄位必須能
  辨識（selected 被 onSelected 引用；folders 被 build 呼叫端引用或為
  唯一剩餘候選），folder 模型欄位以型別唯一辨識。任一不唯一即
  `resolved=partial`，不接管、維持手動／懸浮。
- **點擊守衛**：DexKit 不推導守衛錨點；手動 profile 的核心名稱與解析
  結果一致時合併其守衛（`guards=manual-merge`，該版已知可用），否則
  core-only 並在診斷／健康燈明示守衛缺（`guards=none`）。
- **診斷**：新增 `anchor-source: dexkit|manual|overlay`；`dexkit-probe:`
  行尾加 `resolved=ok|partial|none guards=… takeover=active|rescue|
  next-process|none anchor-source=…`（只含類別名與狀態）。
- **健康燈**：DexKit 列改「DexKit 錨點」，顯示接管中／備援（已解析、
  下次啟動接管）／core-only 守衛缺降級；原生分類列附錨點來源。
- 彈性氣泡（幅度不變）、Liquid Glass、健康燈、iOS-only 轉場保留不變。

## 1.6.12 DexKit 解析 v2＋健康燈六列

實機回報（2026-12-21）：1.6.11 健康燈 DexKit 列黃燈「簽名不唯一未接管・
手動錨點備援中・cache=hit」，原生分類仍由手動 26.20.0 錨點承載。
friendCtor／build 唯一、folder class 在集合內（11 個候選）都成立，
卡在後段某個「必須唯一」門檻。本版修解析、不動正式錨點優先序：

- **交叉引用評分消歧**：folder 欄位以「被 folder 家族（sealed 子類）
  建構子寫入」評分；onSelected 候選以寫入 StateFlow 欄位、9000–9004
  常數、外部呼叫者評分；StateFlow 欄位改 DexKit 型別圖（介面／父類
  *StateFlow* 或 getValue＋setValue/k）∪ 反射形狀辨識；selected flow
  以 onSelected 寫入為準、folders flow 以 build 呼叫端寫入／呼叫 build
  的方法寫入評分。唯一最高分才接管，同分仍 `resolved=partial`。
  混淆名稱不作判準，手動 profile 仍只作驗證／備援與守衛合併。
- **快取 schema v2**：舊快取（含 1.6.11 的 partial）一律失效重掃，
  不會再 cache=hit 卡在未接管狀態。
- **診斷 gates**：`dexkit-probe:` 新增 `gates=friend:…,build:…,
  folderSet:…,family:…,fields:…,flows:…,selCand:…,selScore:…,
  selFlow:…,foldFlow:…`，partial 時直接指出卡在哪個門檻與候選數；
  健康燈黃燈列同步顯示 gates。
- **健康燈六列**：依使用者要求移除「LINE 設定頁注入」列（注入功能
  本身保留），摘要計數改為六列。

## 1.6.13 DexKit 解析 v3：friend items 型別

實機回報（2026-12-21，1.6.12）：健康燈 5 綠 1 黃，DexKit
`gates=friend:1,build:1,folderSet:11,folderSuper:in,family:6,fields:1/1/1/1/0`。
folder 四個欄位都唯一，唯 friend 子類的 List 欄位數為 0——該欄位
宣告型別是 `ArrayList` 而非 `List`，exact-type 比對漏掉，解析在此
partial、手動錨點備援（分類功能不受影響；右滑與長按預覽 hands-off
同批回報綠燈）。

- **items 欄位接受 List／ArrayList**：folder 與 friend 的 items 欄位
  改多型別評分（仍以 folder 家族建構子寫入消歧，唯一最高分才接管，
  同分仍 partial），不再要求宣告型別恰為 `List`。
- **gates 展開**：`fields:` 尾項改計 List＋ArrayList，並新增
  `friendList:<n>+arrayList:<n>` 明示兩種型別各自數量。
- **快取 schema v3**：舊快取失效重掃。正式錨點優先序不變
  （DexKit 快取 → 手動 profile → 懸浮列），混淆名稱不作判準。
- **健康燈標題版本動態化**：複製診斷的「Hook 健康燈（x.y.z）」改讀
  設定 App 實際 versionName，不再寫死 1.6.9。

## 1.6.14 DexKit 解析 v4：flow 聯合配對

實機回報（2026-12-21，1.6.13）：fields 已修好
（`fields:1/1/1/1/1,friendList:0+arrayList:1`），但仍 partial：
`flows:8,selCand:1,selScore:5,selFlow:2`。onSelected 同時碰兩個
StateFlow 欄位（寫 selected id、又碰另一個 flow），依序唯一最高分
在此同分卡住。

- **selected／folders 聯合配對**：兩種角色同時對全部 flow 欄位評分，
  只接受唯一最佳有序配對（selected ≠ folders）。selected 分數來自
  onSelected 寫入（權重提高）與其他方法讀 flow＋9000–9004 常數
  （比較 selected id）；folders 分數來自 build 呼叫端寫入／呼叫
  build 的方法寫入（build 結果是 folder ArrayList，寫入目標即
  folders flow）。
- **泛型簽名**：反射讀欄位 generic type，若 R8 保留
  `MutableStateFlow<Long>`／`MutableStateFlow<List<…>>` 則決定性
  加減分；被剝除則不貢獻、靠交叉引用。
- **gates 展開**：`selFlow:<n>:[分數…],foldFlow:<n>:[分數…],
  generic:<Long數>/<List數>,pair:<總分|tie|none>`。
- **快取 schema v4**：舊快取失效重掃。優先序與唯一性原則不變，
  同分仍 partial、手動備援。
