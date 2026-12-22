# StackLimit — 待測試與未確認問題

更新基準：分支 `fix/1.0.3-container-compatibility`  
目前程式版本：`1.0.3`  
本文件只記錄目前對話與程式碼能支持的狀態；CI 建置成功不等於伺服器實際功能已修復。

## 本次已修改

- [x] 更新器的自動下載預設值改為關閉（程式預設值與新安裝的 config.yml 一致）。
- [x] GitHub Actions 建置產物加入 SHA-256 校驗檔。
- [x] GitHub Actions 使用 build provenance attestation，提供建置來源驗證資訊。
- [ ] Chrome「已封鎖危險下載內容」尚未確認解除。Checksum / attestation 只能協助驗證來源，不能保證 Safe Browsing 放行。

## 待測試／尚未確認修復

| 項目 | 目前狀態 | 需要的驗證 |
|---|---|---|
| 開啟箱子／玩家背包、移動物品時出現封包限制或封包量異常 | 程式已移除點擊事件中舊版元件反覆剝除／重套的處理；尚無實際伺服器測試結果 | 完整重啟後測試單箱、雙箱、背包、Shift-click、拖曳、快捷欄交換及大量物品操作，確認不再觸發封包限制 |
| StackLimit 與 JMC AutoPickup 相容性 | CI 有建置修補版 AutoPickup 產物；尚未確認實際伺服器行為 | 安裝同一輪 CI 產生的 StackLimit 與 AutoPickup 相容版，測試方塊掉落、怪物掉落、釣魚／拾取路徑及堆疊上限 |
| 容器存放、漏斗搬運與超量堆疊拆分 | 程式有容器正規化及搬運事件處理；尚未完整驗證 | 測試箱子、雙箱、漏斗輸入／輸出、滿容器、不同物品上限與既有超量物品，確認不丟失、不複製 |
| 第三方商店／回收商店的物品比對 | `max_stack_size` 元件可能影響第三方插件的完整 ItemStack 比對；尚未確認目標商店插件與修正方式 | 提供商店插件名稱與版本，測試購買、出售、回收及相同物品比對 |
| Paper 26.4 相容性 | 目前 POM 以 Paper API 26.3 build 277 編譯；未確認 26.4 執行期相容性 | 在獨立測試伺服器以完整重啟測試載入、購買、背包、容器、漏斗及 AutoPickup |
| Chrome Safe Browsing 封鎖 | Run 50971536314 的 Actions ZIP 被 Chrome 顯示「已封鎖危險下載內容」；原因未確認 | 使用新建置的 JAR 與 SHA-256 驗證檔測試；若仍封鎖，依 Chrome 顯示的詳細原因向 Google 提交檢查 |

## 更新器目前行為

- 新安裝的設定預設 `updates.auto-download: false`。
- 更新檢查功能仍保留；管理員仍可檢查 GitHub Release。
- 若既有伺服器的 `plugins/StackLimit/config.yml` 已存在，插件不會自動覆寫舊設定。請手動將 `updates.auto-download` 設為 `false`。
- 不要把 CI 的 ZIP 當成正式插件檔案；正式測試應使用 Release 中的 `StackLimit.jar`，並以對應 SHA-256 檔驗證。

## 測試回報格式

請記錄 Paper 完整版本、Java 版本、StackLimit 版本、相關插件版本、操作步驟、預期結果、實際結果，以及伺服器 log。沒有實際測試結果前，不將項目標記為「已修復」。
