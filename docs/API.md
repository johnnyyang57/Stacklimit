# StackLimit API

StackLimit 目前提供一個可供其他插件整合的 Java helper：

`tw.xingluo.stacklimit.api.StackLimitItemMatcher`

此 helper 適用於商店、回收、買賣或物品比對功能，避免 StackLimit 加上的 `max_stack_size` 元件造成物品相似性判斷不一致。

## Maven／依賴方式

目前 StackLimit 尚未發布獨立 Maven API artifact。整合插件可選擇：

1. 在自己的專案中複製 `StackLimitItemMatcher.java`，遵守其原始碼註解及專案授權狀態。
2. 將 StackLimit JAR 設為編譯期依賴，並在伺服器安裝 StackLimit；不要 shade 或 relocate StackLimit 本身。

StackLimit 尚未宣告 LICENSE，因此在授權確認前，不應把複製／再散布此 helper 視為已獲得開源授權。

## API 方法

### `isSimilarIgnoringMaxStackSize(ItemStack first, ItemStack second)`

比較兩個物品是否相似，但忽略 StackLimit 擴大堆疊上限所使用的元件。

- 不修改傳入的原始 ItemStack。
- 只在複製品上移除大於物品原版上限的 max_stack_size。
- 物品名稱、Lore、附魔、耐久度、CustomModelData、PDC 及其他元件仍會參與比較。
- 明確小於原版上限的自訂堆疊限制會保留。
- 兩個參數皆為 null 時回傳 true；只有一個為 null 時回傳 false。

範例：

```java
import tw.xingluo.stacklimit.api.StackLimitItemMatcher;
import org.bukkit.inventory.ItemStack;

public boolean isSameShopItem(ItemStack configured, ItemStack offered) {
    return StackLimitItemMatcher.isSimilarIgnoringMaxStackSize(configured, offered);
}
```

## `withoutMaxStackSize(ItemStack source)`

回傳一份複製品，並只移除大於該物品原版上限的 max_stack_size 元件。

- 原始物品不會被修改。
- null 輸入回傳 null。
- 其他物品元件與 metadata 保留。

## 執行緒與相容性

此 API 會使用 Bukkit ItemStack／ItemMeta。呼叫端應在 Paper 主執行緒使用，不應將 Bukkit 物品物件交給非同步工作執行。

本 API 目前屬於輔助工具，尚未承諾跨主版本的二進位相容性。正式整合前，請以伺服器實際安裝的 StackLimit 版本編譯並測試。
