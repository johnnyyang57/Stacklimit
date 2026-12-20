# StackLimit 1.0.2

Paper 26.3+ plugin：玩家額外堆疊升級、容器儲存、JadedMC AutoPickup 1.3 相容前置處理、GitHub Release 自動更新。

> **這是既有 Repository `johnnyyang57/Stacklimit` 的原地升級包。** 你的 1.0.0 已經推送，且 GitHub 已有 `v1.0.1` Release；本次版本使用 `1.0.2`，不建立新 Repository、不重寫舊 tag、不重新初始化 Git。

## 1. 功能與重要限制

- 玩家套餐：+1 / +4 / +8 / +16 / +32；實際每組上限 = 物品原版上限 + 額外額度，最多 99。
- Vault 經濟商店、`/stackadmin view|set|reset|reload|update`。
- 玩家升級保存於 `plugins/StackLimit/data.yml`；訊息在 `messages.yml`。
- StackLimit 不取消一般背包點擊／拖曳事件，讓 Paper 原生處理左鍵、右鍵、Shift 點擊、快捷欄交換等操作。
- 實體容器會在開啟／搬運時重設 `Inventory#setMaxStackSize`，且物品本身保存 `minecraft:max_stack_size` 元件。

### 必須理解的 max_stack_size 行為

Paper 的 `ItemMeta#setMaxStackSize()` 會把標準 `minecraft:max_stack_size` 資料元件寫入物品。這不是 StackLimit 自訂 PDC，但它確實是物品資料的一部分，且跟隨物品保存。使用 80 個物品的堆疊存入箱子後，該物品會保留 80 上限；其他玩家拿到同一堆疊時也會讀到它的 80 上限。這是為了讓原生堆疊及箱子儲存能持續識別該堆疊所作的取捨，不是嚴格的「只有購買者本人能持有 80 個」權限系統。

Paper 26.3 的 `Inventory#setMaxStackSize()` 文件明確提醒：不是所有容器都遵守設定、設定不保證保存，而且超過該容器原生上限的堆疊可能被客戶端裁切。因此箱子內 80 個物品必須在你的實際 Paper 版本與客戶端測試，不可僅憑 API 呼叫就保證所有容器均支援。參考：https://javadocs.papermc.io/paper/26.3/org/bukkit/inventory/Inventory.html

## 2. JMC AutoPickup 1.3 相容修正

已對照上游 AutoPickup 1.3 原始碼：

- 挖礦：`BlockBreakEvent` 後排程 1 tick，掃描掉落物並直接呼叫 `InventoryUtils.addItems()`。
- 生物掉落：`EntityDeathEvent` 內直接呼叫 `InventoryUtils.addItems()`。
- 釣魚：`PlayerFishEvent` 後排程 1 tick，再直接呼叫 `InventoryUtils.addItems()`。
- `InventoryUtils.addItems()` 原本先用 `firstEmpty() == -1` 當作背包已滿，可能略過仍可合併到未滿堆疊的物品；呼叫 `Inventory#addItem()` 後也沒有處理回傳的 leftovers。

StackLimit 本身加入上述來源的事件前置處理，並以 `loadbefore: AutoPickup` 讓相同優先級的前置處理先註冊。GitHub Actions 另會從上游 `JadedMC/AutoPickup` 的 `1.3` tag 建置一份修補版 `AutoPickup-StackLimit-Compat.jar`：移除錯誤的 `firstEmpty()` 提前返回，改為一律呼叫 `Inventory#addItem()`，並把無法放入的 leftovers 放回 AutoPickup 原本的剩餘物品流程。

**安裝方式：** 1.0.2 Release 會附兩個 JAR。伺服器只保留一份 AutoPickup：用 `AutoPickup-StackLimit-Compat.jar` 取代原本 AutoPickup JAR（檔名可改回 `AutoPickup.jar`），並安裝 `StackLimit.jar`。不要同時放原版與相容版，避免同名插件重複載入。上游 MIT License 一併附在 Release。

上游原始碼與修補目標：
- https://github.com/JadedMC/AutoPickup
- https://github.com/JadedMC/AutoPickup/blob/1.3/src/main/java/net/jadedmc/autopickup/utils/InventoryUtils.java

**版本相容提醒：** JAutoPickup 1.3 公開頁列出的 Paper 遊戲版本為 1.19–1.21.4，沒有列出 Paper 26.3／26.4。相容版只修正上述背包插入行為，不代表上游已正式支援 26.x；請先在測試伺服器驗證挖礦、生物掉落、釣魚、黑名單及背包已滿情境。版本頁：https://hangar.papermc.io/JadedMC/JAutoPickup/versions/1.3

## 3. 收購商店／物品比對

因 `minecraft:max_stack_size` 是物品資料元件，第三方收購商店若直接把設定物品與玩家物品執行完整 `ItemStack#isSimilar()`，可能因為 max-stack 元件不同而判斷不相同。StackLimit 提供一個可供商店插件整合的 API：`StackLimitItemMatcher`。它只在比較用的副本上移除「大於 Material 原版上限」的 max-stack 元件，再做 `isSimilar()`；不會修改玩家實際物品，也不會忽略附魔、Lore、名稱、耐久、模型資料等其他資料。

```java
import tw.xingluo.stacklimit.api.StackLimitItemMatcher;

if (StackLimitItemMatcher.isSimilarIgnoringMaxStackSize(playerItem, configuredShopItem)) {
    // 相同物品；後續仍由收購商店原本邏輯扣除數量與支付款項
}
```

這個工具類**不會自動改寫第三方插件內部的比對程式**。需要知道收購商店的插件名稱、版本及比對方法，才能做真正的 adapter；在未取得該插件資訊前，不宣稱收購商店問題已完全修復。

## 4. GitHub Actions：自動編譯兩個 JAR

既有 Repository： https://github.com/johnnyyang57/Stacklimit

`.github/workflows/release.yml` 包含兩個建置工作：

1. 使用 Java 25 編譯 StackLimit。
2. Checkout JadedMC AutoPickup 1.3，套用精確來源修補，使用 Java 17 編譯相容版 AutoPickup。
3. 當推送 `v*` tag 時，Release 同時附上兩個 JAR、各自的 SHA-256，以及 AutoPickup MIT License。

GitHub Actions 不會替你直接修改 Repository；必須依下方步驟把更新推送到既有 `main`。

## 5. PowerShell：原地套用到已存在的 Repository

先把本修正包解壓縮到暫存資料夾，例如 `C:\Temp\StackLimit-1.0.2-FixPack`。然後執行以下指令（請修改兩個路徑）：

```powershell
# 1. 更新既有 Repository；不需要 git init，也不需要重新設定 origin
$Repo = 'D:\Minecraft\Stacklimit'
$FixPack = 'C:\Temp\StackLimit-1.0.2-FixPack'

git -C $Repo switch main
git -C $Repo pull --ff-only origin main

# 2. 確認工作目錄乾淨；若有自己的修改，先 commit 或 stash
if (git -C $Repo status --porcelain) {
    throw 'Repository 有未提交修改，先 commit 或 stash 後再套用。'
}

# 3. 備份並把修正檔案套用到現有 Repository
& (Join-Path $FixPack 'Apply-StackLimit-1.0.2.ps1') -TargetPath $Repo

# 4. 檢查差異
Set-Location $Repo
git diff --check
git status
git diff
```

確認差異後，提交到既有 main：

```powershell
git add .
git commit -m "Fix AutoPickup integration and add verified updater"
git push origin main
```

等待 GitHub Actions 的兩個 build job 都成功。接著建立新的 1.0.2 tag（不要重用已存在的 v1.0.1）：

```powershell
git tag -a v1.0.2 -m "StackLimit 1.0.2"
git push origin v1.0.2
```

查看編譯：https://github.com/johnnyyang57/Stacklimit/actions
查看 Release：https://github.com/johnnyyang57/Stacklimit/releases

## 6. 伺服器自動更新

`config.yml`：

```yaml
updates:
  enabled: true
  github-repository: "johnnyyang57/Stacklimit"
  check-interval-hours: 12
  auto-download: true
  notify-ops: true
```

- 啟動時及每 12 小時檢查最新 GitHub Release。
- `/stackadmin update` 可手動檢查。
- 下載 `StackLimit.jar` 與 `StackLimit.jar.sha256`，驗證 SHA-256，再檢查 JAR 內 `plugin.yml` 的名稱、主類別與版本是否符合 Release tag。
- 更新檔只寫入 `plugins/update/StackLimit.jar`，不替換正在執行中的 JAR；需要完整停止／重啟伺服器套用。
- 自動更新只更新 StackLimit，不會自動替換 AutoPickup 相容版。若 Release 有新 AutoPickup 相容 JAR，請另行下載並在停服後替換。

## 7. 測試清單（先測試伺服器）

1. 安裝 StackLimit 1.0.2 與 Release 內的 AutoPickup 相容版，確認沒有重複 AutoPickup JAR。
2. 購買 +16，測試挖礦、擊殺生物、釣魚三種自動拾取路徑。
3. 背包沒有空格但有相同物品未滿堆疊時，確認自動拾取會先合併。
4. 背包真的無法容納時，確認剩餘物品會掉落在世界，不會消失。
5. 測試原版背包左鍵、右鍵、Shift、拖曳及快捷欄交換。
6. 將 80 個物品放入箱子、關箱、重新開啟、取出，再重啟伺服器檢查。Paper API 對超過容器預設上限的客戶端顯示有明確限制，需以實際 Paper 版本和客戶端驗收。
7. 使用你的收購商店實際賣出超額堆疊；若辨識失敗，需針對該插件整合 `StackLimitItemMatcher`。
8. 測試 `/stackadmin reload`、`/stackadmin update` 以及 GitHub Release 更新下載。

## 8. 編譯與驗證狀態

- StackLimit：Java 25、Paper API `26.3.build.277-stable`、Maven。
- AutoPickup 相容版：上游 tag 1.3、Java 17 編譯、保留上游 MIT License。
- 已對程式碼、訊息鍵、YAML、AutoPickup 1.3 原始碼修補匹配進行靜態檢查。
- 本工作環境只有 Java 21 且沒有 Maven，故沒有宣稱本機已完成 Java 25 編譯。實際編譯結果以推送後 GitHub Actions 為準。


## Windows PowerShell compatibility

The included `Apply-StackLimit-1.0.2.ps1` validates the existing `origin` URL using plain string normalization (not an inline regular expression), to avoid parser issues in Windows PowerShell 5.1. It checks the repository URL, `main` branch, and clean working tree before making a timestamped backup and copying the fix files. It does not commit or push automatically.

Run it from PowerShell with:

```powershell
Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass -Force
Unblock-File -LiteralPath .\Apply-StackLimit-1.0.2.ps1
.\Apply-StackLimit-1.0.2.ps1 -TargetPath 'D:\StackLimit'
```
