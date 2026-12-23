# 專案結構

StackLimit 採用 Maven 標準目錄配置。

```text
Stacklimit/
├── .github/
│   ├── ISSUE_TEMPLATE/       # 問題回報與功能建議表單
│   ├── workflows/            # CI 與正式發布流程
│   └── PULL_REQUEST_TEMPLATE.md
├── docs/                     # 專案設計、相容性與維護文件
├── src/
│   └── main/
│       ├── java/
│       │   └── tw/xingluo/stacklimit/
│       │       ├── StackLimitPlugin.java
│       │       ├── UpdateChecker.java
│       │       └── api/
│       │           └── StackLimitItemMatcher.java
│       └── resources/
│           ├── config.yml
│           ├── messages.yml
│           └── plugin.yml
├── tools/                    # AutoPickup 相容性建置／修補工具
├── CHANGELOG.md
├── CONTRIBUTING.md
├── README.md
├── SECURITY.md
├── TESTING.md
└── pom.xml
```

## 目錄責任

- `src/main/java`：插件執行邏輯與公開 API。
- `src/main/resources`：預設設定、訊息與 Paper 插件描述。
- `tools`：開發／建置輔助工具，不會在伺服器執行時自動執行。
- `.github/workflows`：自動建置、測試與 Release 發布。
- `docs`：不適合放在使用者首頁的維護與設計文件。

## 重要原則

不要只為了目錄看起來整齊而搬動 Java package、修改設定鍵或改寫玩家資料格式。任何結構調整都必須維持 Maven 建置、插件載入及既有資料相容性。
