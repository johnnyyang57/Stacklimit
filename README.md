# StackLimit 1.0.0

PaperMC 插件：玩家可購買額外堆疊額度，支援物品堆疊元件與實體容器超額儲存。

## 需求

- Java 25
- Paper 26.3（26.4 請以實際伺服器建置測試）
- Vault
- 任一透過 Vault 提供 Economy 服務的經濟插件（例如 EssentialsX Economy）

## 編譯

在包含 `pom.xml` 的專案根目錄執行：

```powershell
mvn clean package
```

輸出檔案：

```text
target/StackLimit-1.0.0.jar
```

## 安裝

1. 確認伺服器已安裝 Vault 及 Vault 經濟提供者。
2. 將 `StackLimit-1.0.0.jar` 放入伺服器的 `plugins` 資料夾。
3. 啟動伺服器一次，插件會建立設定檔。
4. 編輯 `plugins/StackLimit/config.yml` 與 `plugins/StackLimit/messages.yml`。
5. 執行 `/stackadmin reload` 套用設定。

## 訊息自訂：messages.yml

插件第一次啟動時會在 `plugins/StackLimit/messages.yml` 建立訊息檔。所有玩家／管理員聊天訊息、商店 GUI 標題、物品名稱、Lore，以及插件啟動／錯誤日誌都可以在此編輯。

訊息支援 Minecraft `&` 顏色代碼，例如 `&a`、`&c`、`&l`。

可用佔位符：

| 訊息鍵 | 佔位符 |
|---|---|
| `shop.item-name` | `%amount%` |
| `shop.lore-current` | `%current%`, `%max%` |
| `shop.lore-old-price` | `%old_price%`, `%price%` |
| `shop.lore-price` | `%price%` |
| `shop.lore-click` | `%amount%` |
| `shop.error-over-cap` | `%max%` |
| `shop.error-withdraw` | `%error%` |
| `shop.purchase-success` | `%next%` |
| `admin.view` | `%player%`, `%value%` |
| `admin.value-out-of-range` | `%max%` |
| `admin.set-success` | `%player%`, `%value%` |
| `admin.reset-success` | `%player%` |
| `reload.details` | `%max_bonus%`, `%container_max%`, `%online%` |
| `log.enabled` | `%max_bonus%` |
| `log.command-missing` | `%command%` |
| `log.messages-folder-failed` | 無 |
| `log.invalid-uuid` | `%uuid%` |
| `log.save-data-failed` | `%error%` |
| `log.configuration-reloaded` | `%max_bonus%`, `%container_max%`, `%online%` |

`%prefix%` 可以放在任何聊天訊息中，並可透過檔案最上方的 `prefix` 自訂。

修改後執行：

```text
/stackadmin reload
```

這會重新載入 `config.yml` 及 `messages.yml`，並重新套用在線玩家設定；不會清除 `data.yml` 中的升級資料。

## 指令

- `/stackshop`：開啟堆疊升級商店。
- `/stackadmin reload`：重新載入設定與訊息。
- `/stackadmin view <玩家>`：查看玩家升級額度。
- `/stackadmin set <玩家> <0-32>`：設定玩家額度。
- `/stackadmin reset <玩家>`：重置玩家額度。

## 玩家資料與設定檔

```text
plugins/StackLimit/
├── config.yml
├── messages.yml
└── data.yml
```

`data.yml` 以 UUID 儲存玩家升級資料。請定期備份 `plugins/StackLimit`。

## GitHub：將專案推送到自己的 Repository

### 1. 建立 GitHub Repository

1. 登入 GitHub，前往 https://github.com/new
2. Repository name 可填 `StackLimit`。
3. 選擇 Public 或 Private。
4. 建立時先不要勾選自動建立 README、`.gitignore` 或 License，避免第一次 push 出現遠端歷史衝突。
5. 建立後複製 GitHub 顯示的 HTTPS Repository URL，例如 `https://github.com/YOUR-USERNAME/StackLimit.git`。

### 2. 在 Windows PowerShell 推送

先將 ZIP 解壓縮，確認目前資料夾內直接看得到 `pom.xml`、`README.md`、`src` 和 `.gitignore`。在該資料夾開啟 PowerShell，執行：

```powershell
git init
git add .
git status
git commit -m "Initial release: StackLimit 1.0.0"
git branch -M main
git remote add origin https://github.com/YOUR-USERNAME/StackLimit.git
git push -u origin main
```

將最後的 Repository URL 換成你自己剛建立的網址。`git status` 可先檢查準備上傳的檔案；確認沒有密碼、Token、伺服器私密設定或不應公開的資料，再執行 commit/push。

若 Git 尚未設定作者資訊，可先設定：

```powershell
git config --global user.name "YOUR-NAME"
git config --global user.email "YOUR-EMAIL"
```

GitHub 需要透過瀏覽器登入或 Git Credential Manager 完成 HTTPS 驗證；不要把 Personal Access Token 寫進指令或提交到 Repository。

### 3. 後續更新

修改程式後，在專案根目錄執行：

```powershell
git add .
git commit -m "Describe your changes"
git push
```

### 4. 建立 1.0.0 Release（可選）

推送完成後，到 GitHub Repository 的 **Releases → Create a new release**，建立 Tag `v1.0.0`，Release title 填 `StackLimit 1.0.0`，並可附上編譯產生的 `target/StackLimit-1.0.0.jar`。

## 重要注意事項

- 不要使用 Bukkit `/reload` 更新插件程式碼；修改 Java 程式後請正常重啟伺服器。
- `/stackadmin reload` 只重新載入 `config.yml` 和 `messages.yml`，不會替代插件程式重載。
- 容器超過原版堆疊上限的行為受 Paper 容器實作與客戶端顯示影響，正式部署前請在測試伺服器驗證箱子、雙箱、木桶、界伏盒、漏斗及終界箱。
- 本專案目前尚未在此環境完成 Java 25/Maven 編譯或 Paper 26.3／26.4 實機測試。
