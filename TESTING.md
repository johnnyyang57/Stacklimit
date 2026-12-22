# StackLimit — 待測試與未確認問題

更新基準：分支 `fix/1.0.3-container-compatibility`  
目前程式版本：`1.0.3`  
本文件依使用者回報更新；標示「使用者確認」的項目已由使用者實際確認，不代表由 CI 自動驗證。

## 本次已修改

- [x] 更新器的自動下載預設值改為關閉（程式預設值與新安裝的 config.yml 一致）。
- [x] GitHub Actions 建置產物加入 SHA-256 校驗檔。
- [x] GitHub Actions 使用 build provenance attestation，提供建置來源驗證資訊。
- [x] Chrome「已封鎖危險下載內容」：使用者已確認問題修復。SHA-256 / build provenance 僅供來源驗證，不將其視為解除封鎖的唯一原因。

## 已由使用者確認修復

- [x] 背包與箱子操作封包異常。
- [x] StackLimit 與 JMC AutoPickup 相容性。
- [x] 第三方商店／回收商店物品比對。
- [x] 容器存放、漏斗搬運與超量堆疊拆分。
- [x] Chrome Safe Browsing 危險下載封鎖。

## 待測試／尚未確認修復

| 項目 | 目前狀態 | 需要的驗證 |
|---|---|---|
| 開啟箱子／玩家背包、移動物品時出現封包限制或封包量異常 | **已修復（使用者確認）** | 已由使用者確認修復；不再列為待測項目 |
| StackLimit 與 JMC AutoPickup 相容性 | **已修復（使用者確認）** | 已由使用者確認修復；不再列為待測項目 |
| 容器存放、漏斗搬運與超量堆疊拆分 | **已修復（使用者確認）** | 已由使用者確認修復；不再列為待測項目 |
| 第三方商店／回收商店的物品比對 | **已修復（使用者確認）** | 已由使用者確認修復；不再列為待測項目 |
| Paper 26.4 相容性 | 目前 POM 以 Paper API 26.3 build 277 編譯；未確認 26.4 執行期相容性 | 在獨立測試伺服器以完整重啟測試載入、購買、背包、容器、漏斗及 AutoPickup |
| Chrome Safe Browsing 封鎖 | **已修復（使用者確認）** | 已由使用者確認新版本下載不再被封鎖；不再列為待測項目 |

## 更新器目前行為

- 新安裝的設定預設 `updates.auto-download: false`。
- 更新檢查功能仍保留；管理員仍可檢查 GitHub Release。
- 若既有伺服器的 `plugins/StackLimit/config.yml` 已存在，插件不會自動覆寫舊設定。請手動將 `updates.auto-download` 設為 `false`。
- 不要把 CI 的 ZIP 當成正式插件檔案；正式測試應使用 Release 中的 `StackLimit.jar`，並以對應 SHA-256 檔驗證。

## 測試回報格式

請記錄 Paper 完整版本、Java 版本、StackLimit 版本、相關插件版本、操作步驟、預期結果、實際結果，以及伺服器 log。沒有實際測試結果前，不將項目標記為「已修復」。
