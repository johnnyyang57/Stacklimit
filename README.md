# StackLimit

**StackLimit** 是一款面向 PaperMC 伺服器的玩家個別物品堆疊上限擴充插件。管理員可以設定玩家的堆疊容量升級，玩家則能透過遊戲內商店使用伺服器經濟購買升級，讓不同玩家擁有各自的堆疊容量。

> **AI 協作聲明：** 本專案的程式設計、除錯、相容性調整與文件整理過程，均有使用 AI 工具協助完成。專案需求、功能方向、測試回報與最終採用決策由專案維護者負責；AI 協助不代表所有程式碼或環境相容性均已獲得獨立驗證。

<p align="center">
  <strong>PaperMC 玩家個別堆疊升級插件</strong><br>
  <a href="https://github.com/johnnyyang57/Stacklimit/releases">下載正式版本</a> ·
  <a href="https://github.com/johnnyyang57/Stacklimit/issues">回報問題</a> ·
  <a href="https://github.com/johnnyyang57/Stacklimit">原始碼</a>
</p>

---

## 功能特色

- **玩家個別堆疊容量：** 以玩家 UUID 保存升級資料，不同玩家可以有不同的堆疊升級數值。
- **遊戲內升級商店：** 提供 GUI 購買介面，玩家可以選擇不同升級方案。
- **多種升級方案：** 內建 +1、+4、+8、+16、+32 五種升級級距，價格可在設定檔中調整。
- **經濟系統整合：** 透過 Vault 串接伺服器使用的經濟插件。
- **管理員指令：** 可重新載入設定、查看玩家升級數值、指定升級數值或重設玩家升級。
- **自訂訊息：** 可透過 `messages.yml` 修改插件提示文字。
- **容器與物品操作相容性調整：** 針對背包、容器、漏斗及物品拆分等操作進行相容性修正。
- **AutoPickup 相容性：** 已依伺服器實際回報完成 JMC AutoPickup 相容性修正。
- **第三方商店比對：** 已針對第三方商店／回收商店的物品比對問題進行修正。
- **更新檢查：** 可檢查 GitHub Releases；自動下載預設關閉，避免未經管理員確認便替換插件檔案。

## 版本與相容性

| 項目 | 需求／狀態 |
|---|---|
| 插件版本 | 1.0.3 |
| 伺服器平台 | PaperMC |
| 編譯目標 API | Paper 26.3 |
| Java | 25 |
| 經濟整合 | Vault + Vault 相容的經濟插件（使用商店時需要） |
| Paper 26.4 | 尚未完成執行期相容性確認 |

目前專案以 Paper API `26.3.build.277-stable` 編譯。Paper 26.4 尚未列為已驗證版本；正式使用前，請先在測試伺服器確認插件載入與核心功能。

## 安裝方式

1. 確認伺服器使用符合需求的 PaperMC 與 Java 版本。
2. 安裝 Vault，以及一個已正常運作的 Vault 相容經濟插件。
3. 從 [GitHub Releases](https://github.com/johnnyyang57/Stacklimit/releases) 下載 `StackLimit.jar`。
4. 將 JAR 放入伺服器的 `plugins` 資料夾。
5. 完整重啟伺服器。
6. 首次啟動後，插件會建立設定檔與資料檔。

插件資料夾：

```text
plugins/
└── StackLimit/
    ├── config.yml
    ├── messages.yml
    └── data.yml
```

請勿使用 Bukkit／Paper 的 `/reload` 代替完整重啟來更新插件程式碼。

## 玩家指令

| 指令 | 說明 | 權限 |
|---|---|---|
| `/stackshop` | 開啟堆疊容量升級商店 | `stackshop.use` |

`stackshop.use` 預設對所有玩家開放。

## 管理員指令

| 指令 | 說明 |
|---|---|
| `/stackadmin reload` | 重新載入 `config.yml` 與 `messages.yml` |
| `/stackadmin update` | 執行更新檢查／更新相關操作 |
| `/stackadmin view <玩家>` | 查看指定玩家的升級數值 |
| `/stackadmin set <玩家> <數值>` | 設定指定玩家的升級數值 |
| `/stackadmin reset <玩家>` | 重設指定玩家的升級數值 |

管理員權限：`stacklimit.admin`，預設僅 OP 擁有。

## 設定檔

### config.yml

主要設定包含：

- `max-bonus-stack`：玩家可取得的最大額外堆疊升級值。
- `packages`：商店升級方案與價格。
- `refresh-interval-ticks`：重新套用玩家堆疊設定的週期；20 ticks 約為 1 秒。
- `updates.enabled`：是否啟用 GitHub 更新檢查。
- `updates.check-interval-hours`：更新檢查間隔。
- `updates.auto-download`：是否允許自動下載更新，預設為 `false`。
- `updates.notify-ops`：是否通知線上管理員。

範例：

```yaml
max-bonus-stack: 32

packages:
  1:
    amount: 1
    price: 5000
  2:
    amount: 4
    price: 15000
  3:
    amount: 8
    price: 30000
  4:
    amount: 16
    price: 65000
  5:
    amount: 32
    price: 140000

refresh-interval-ticks: 100

updates:
  enabled: true
  github-repository: "johnnyyang57/Stacklimit"
  check-interval-hours: 12
  auto-download: false
  notify-ops: true
```

實際可用欄位與預設值請以目前版本隨附的 `config.yml` 為準。既有設定檔不會因為更新插件而自動覆寫；若要停用自動下載，請自行確認 `updates.auto-download: false`。

### messages.yml

可在 `messages.yml` 中自訂商店、購買結果、管理員操作與錯誤提示訊息。修改後可執行：

```
/stackadmin reload
```

此指令只重新載入設定與訊息，不會重新載入插件程式碼。

## 資料與相容性說明

- 玩家升級資料以 UUID 為識別依據，儲存在 `plugins/StackLimit/data.yml`。
- 插件使用 Paper 提供的物品堆疊上限元件處理玩家物品堆疊設定。
- 實體儲存容器的堆疊上限維持原版 64；容器、漏斗與玩家物品操作的相容性修正，不代表容器本身會改成無限制堆疊。
- 對第三方插件的相容性仍可能受到該插件自身物品比較方式與操作流程影響。若遇到問題，請回報相關插件名稱、版本及伺服器日誌。

## 建置方式

### 環境需求

- JDK 25
- Maven 3.9 或更新版本
- 可連線至 PaperMC Maven Repository 與 JitPack

在專案根目錄執行：

```bash
mvn -B clean verify
```

成功後的 JAR 位於：

```text
target/StackLimit.jar
```

## 安全與更新

- 更新檢查可從 GitHub Releases 取得版本資訊。
- 自動下載預設關閉；管理員可自行決定是否啟用。
- Release 建置流程會產生 SHA-256 校驗檔及 Build Provenance 建置來源證明。
- 更新前請先備份整個 `plugins/StackLimit/` 資料夾，並確認下載檔案來自本專案正式 Release。

## 測試狀態

依專案維護者回報，以下項目已在其伺服器環境確認修復：

- 背包與箱子操作封包異常
- JMC AutoPickup 相容性
- 第三方商店／回收商店物品比對
- 容器存放、漏斗搬運與超量堆疊拆分
- Chrome Safe Browsing 危險下載封鎖

上述為維護者回報的實際測試結果，不等同於所有伺服器版本、插件組合與環境均已獨立驗證。Paper 26.4 相容性仍待確認。詳細狀態請參閱 [TESTING.md](TESTING.md)。

## 專案資訊

- 原始碼：[GitHub - johnnyyang57/Stacklimit](https://github.com/johnnyyang57/Stacklimit)
- 正式版本：[Releases](https://github.com/johnnyyang57/Stacklimit/releases)
- 問題回報：[Issues](https://github.com/johnnyyang57/Stacklimit/issues)

## AI 協作與維護聲明

StackLimit 是由專案維護者提出需求並主導方向，開發過程使用 AI 工具協助撰寫與整理程式碼、分析錯誤、除錯、相容性調整及文件撰寫。AI 產生或修改的內容仍須經由維護者審查、建置與實際測試；功能是否完成及相容性狀態，以本專案公開的程式碼、測試紀錄與發布說明為準。
