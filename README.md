# StackLimit

<p align="center">
  <strong>PaperMC 玩家個別堆疊升級插件</strong><br>
  讓玩家透過伺服器經濟購買個人化物品堆疊容量。
</p>

<p align="center">
  <a href="https://github.com/johnnyyang57/Stacklimit/releases">Releases</a> ·
  <a href="https://github.com/johnnyyang57/Stacklimit/issues">Issues</a> ·
  <a href="CONTRIBUTING.md">Contributing</a> ·
  <a href="SECURITY.md">Security</a>
</p>

StackLimit 是一款 PaperMC 插件，提供玩家個別的物品堆疊容量升級。玩家可透過遊戲內商店購買額外堆疊容量；升級資料以玩家 UUID 保存，並透過 Vault 串接伺服器經濟系統。

> **AI 協作聲明：** 本專案的程式撰寫、除錯、相容性分析及文件整理有使用 AI 工具協助。需求方向、測試回報與最終採用決策由專案維護者負責。AI 協作不代表所有程式碼及相容性均已獲得獨立驗證。

## 功能

- 玩家個別堆疊容量，升級資料依 UUID 保存。
- GUI 商店提供 +1、+4、+8、+16、+32 升級方案。
- 透過 Vault 使用伺服器經濟服務購買升級。
- 管理員可查詢、設定及重設玩家升級。
- messages.yml 支援自訂插件訊息。
- 對玩家背包、容器、漏斗及物品搬運流程進行相容性處理。
- 更新檢查可讀取 GitHub Releases；自動下載預設關閉。
- GitHub Actions 提供自動建置、SHA-256 校驗及建置來源驗證。

## 相容性

| 項目 | 目前設定 |
|---|---|
| 伺服器 | Paper |
| Paper API 編譯目標 | 26.3.build.277-stable |
| Java | 25 |
| Vault API | 1.7.1 |
| 插件版本 | 1.0.3 |
| Paper 26.4 | 尚未完成執行期相容性確認 |

使用商店功能需要 Vault 與正常提供 Economy 服務的經濟插件。AutoPickup 與其他物品插件的相容性，請參閱 docs/COMPATIBILITY.md 及各版本 Release Notes。

## 安裝

1. 確認伺服器使用符合需求的 Paper 與 Java 版本。
2. 安裝 Vault，以及一個 Vault 相容的經濟插件。
3. 前往 GitHub Releases 下載正式版 StackLimit.jar。
4. 將 JAR 放入伺服器的 plugins/ 資料夾。
5. 完整重啟伺服器。
6. 首次啟動後，檢查 plugins/StackLimit/ 內產生的設定檔。

更新插件前請先備份 plugins/StackLimit/。不建議使用 Bukkit／Paper 熱重載工具替換正式伺服器中的插件程式碼。

## 指令與權限

### 玩家

| 指令 | 說明 | 權限 |
|---|---|---|
| /stackshop | 開啟堆疊升級商店 | stackshop.use |

stackshop.use 預設對所有玩家開放。

### 管理員

| 指令 | 說明 |
|---|---|
| /stackadmin reload | 重新載入設定與訊息 |
| /stackadmin update | 執行 GitHub 更新檢查／更新操作 |
| /stackadmin view <玩家> | 查看玩家升級數值 |
| /stackadmin set <玩家> <數值> | 設定玩家升級數值 |
| /stackadmin reset <玩家> | 重設玩家升級數值 |

管理員權限：stacklimit.admin，預設僅 OP 擁有。

## 設定

主要設定位於 config.yml：

| 設定鍵 | 用途 |
|---|---|
| max-bonus-stack | 玩家可取得的最大額外堆疊值 |
| packages | 商店升級方案、額外堆疊數及價格 |
| refresh-interval-ticks | 定期重新套用玩家堆疊設定的週期；20 ticks 約為 1 秒 |
| updates.enabled | 是否啟用更新檢查 |
| updates.github-repository | GitHub Repository |
| updates.check-interval-hours | 更新檢查間隔 |
| updates.auto-download | 是否允許自動下載；預設 false |
| updates.notify-ops | 是否通知線上管理員 |

目前預設升級方案為 +1、+4、+8、+16、+32，實際價格以隨附的 config.yml 為準。既有設定檔不會因更新插件而自動覆寫。

messages.yml 可自訂商店、購買結果、管理員操作與更新提示。修改後執行 /stackadmin reload 套用。

## 資料與物品處理

- 玩家升級資料存放於 plugins/StackLimit/data.yml，以 UUID 識別玩家。
- StackLimit 管理玩家物品的堆疊上限元件，不應任意移除其他插件的名稱、Lore、附魔、PDC 或自訂物品資料。
- 共享容器維持原版堆疊上限；容器與漏斗相容性處理不代表容器本身可無限制堆疊。
- 物品搬運與溢出處理以不遺失物品為優先。

## 建置

需求：JDK 25、Maven 3.9+。

```bash
mvn -B clean verify
```

建置完成後，插件 JAR 位於 target/StackLimit.jar。

## 測試與支援狀態

專案維護者已回報以下情境在其伺服器環境修復：背包與箱子操作封包異常、JMC AutoPickup 相容性、第三方商店物品比對、容器存放與漏斗搬運，以及 Chrome Safe Browsing 下載警告。

這些回報不代表所有伺服器版本與插件組合均已獨立驗證。Paper 26.4 尚未完成執行期確認。請參閱 TESTING.md 與 docs/COMPATIBILITY.md。

## 專案文件

- CHANGELOG.md：版本變更紀錄
- TESTING.md：測試狀態與測試案例
- docs/COMPATIBILITY.md：相容性說明
- docs/PROJECT_STRUCTURE.md：專案目錄結構
- CONTRIBUTING.md：貢獻指南
- SECURITY.md：安全性政策

## 授權

目前 Repository 尚未宣告開源授權。未正式加入 LICENSE 前，請勿假設本專案可依特定開源授權自由再散布或修改。授權方式應由維護者明確決定後再公告。
