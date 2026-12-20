#!/usr/bin/env python3
"""Patch JadedMC AutoPickup 1.3 InventoryUtils to preserve addItem leftovers.

The upstream plugin's firstEmpty() check incorrectly treats an inventory as full
when no empty slot exists, even though addItem() may still merge incoming items
into partial stacks. The original code also discards addItem()'s leftover map.
"""
from pathlib import Path
import re
import sys

if len(sys.argv) != 2:
    raise SystemExit("Usage: python patch_autopickup.py <AutoPickup-project-root>")

project = Path(sys.argv[1]).resolve()
target = project / "src/main/java/net/jadedmc/autopickup/utils/InventoryUtils.java"
if not target.is_file():
    raise SystemExit(f"AutoPickup InventoryUtils.java not found: {target}")

source = target.read_text(encoding="utf-8")
marker = "StackLimit compatibility: use Inventory#addItem leftovers"
if marker in source:
    print("AutoPickup compatibility patch is already present.")
    raise SystemExit(0)

pattern = re.compile(
    r"(?s)\s*if\s*\(\s*hasFullInventory\s*\(\s*player\s*\)\s*\)\s*"
    r"\{\s*full\s*=\s*true\s*;\s*remaining\.add\s*\(\s*item\s*\)\s*;"
    r"\s*continue\s*;\s*\}\s*player\.getInventory\s*\(\s*\)\.addItem\s*\(\s*item\s*\)\s*;"
)
replacement = """
            // StackLimit compatibility: use Inventory#addItem leftovers.
            // firstEmpty() can be -1 while addItem() can still merge into partial stacks.
            final java.util.Map<Integer, ItemStack> leftovers = player.getInventory().addItem(item);
            if (!leftovers.isEmpty()) {
                full = true;
                remaining.addAll(leftovers.values());
            }
"""
updated, count = pattern.subn(replacement, source, count=1)
if count != 1:
    raise SystemExit(
        f"Expected exactly one upstream AutoPickup 1.3 code block; found {count}. "
        "No file was changed. Check the upstream source before adapting the patch."
    )

backup = target.with_suffix(target.suffix + ".stacklimit-backup")
if not backup.exists():
    backup.write_bytes(target.read_bytes())
target.write_text(updated, encoding="utf-8", newline="\n")
print(f"Patched: {target}")
print(f"Backup:  {backup}")
