param(
    [Parameter(Mandatory = $true)]
    [string]$ProjectPath
)

$ErrorActionPreference = 'Stop'
$ProjectPath = (Resolve-Path $ProjectPath).Path
$Target = Join-Path $ProjectPath 'src\main\java\net\jadedmc\autopickup\utils\InventoryUtils.java'
if (-not (Test-Path $Target)) {
    throw "找不到 AutoPickup InventoryUtils.java：$Target。請確認使用 JadedMC/AutoPickup 原始碼。"
}

$Source = [IO.File]::ReadAllText($Target)
if ($Source.Contains('StackLimit compatibility: preserve leftovers from Inventory#addItem')) {
    Write-Host 'AutoPickup InventoryUtils 已套用 StackLimit 相容修正，略過。' -ForegroundColor Yellow
    exit 0
}

# AutoPickup 1.3 short-circuits when firstEmpty() is -1. That is incorrect:
# Bukkit addItem() can still merge incoming items into partially filled stacks.
# The original implementation also ignored the leftover map returned by addItem().
$Pattern = '(?s)\s*if\s*\(\s*hasFullInventory\s*\(\s*player\s*\)\s*\)\s*\{\s*full\s*=\s*true\s*;\s*remaining\.add\s*\(\s*item\s*\)\s*;\s*continue\s*;\s*\}\s*player\.getInventory\s*\(\s*\)\.addItem\s*\(\s*item\s*\)\s*;'
$Replacement = @'

            // StackLimit compatibility: preserve leftovers from Inventory#addItem.
            // Even when there is no empty slot, addItem may merge into partial stacks.
            final java.util.Map<Integer, ItemStack> leftovers = player.getInventory().addItem(item);
            if (!leftovers.isEmpty()) {
                full = true;
                remaining.addAll(leftovers.values());
            }
'@

$Regex = [regex]::new($Pattern)
$Matches = $Regex.Matches($Source)
if ($Matches.Count -ne 1) {
    throw "預期只找到 1 個 AutoPickup 1.3 舊邏輯區塊，實際找到 $($Matches.Count) 個。沒有修改檔案。請先檢查 upstream 原始碼。"
}

$Backup = "$Target.stacklimit-backup"
if (-not (Test-Path $Backup)) {
    Copy-Item $Target $Backup
}
$Updated = $Regex.Replace($Source, $Replacement, 1)
[IO.File]::WriteAllText($Target, $Updated, [Text.UTF8Encoding]::new($false))

Write-Host '已修正 AutoPickup：滿背包時仍嘗試堆疊，並保留 addItem() 的剩餘物品。' -ForegroundColor Green
Write-Host "原始檔案備份：$Backup"
