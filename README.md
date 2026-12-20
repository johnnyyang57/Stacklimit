# StackLimit 1.0.2 (Release preparation)

PaperMC player-specific stack upgrades. Repository: https://github.com/johnnyyang57/Stacklimit

## Current confirmed features in the repository source

- Vault-backed purchase GUI with +1, +4, +8, +16 and +32 upgrade packages.
- Player upgrade values stored by UUID in `plugins/StackLimit/data.yml`.
- Configurable player messages in `plugins/StackLimit/messages.yml`.
- `/stackadmin reload` reloads `config.yml` and `messages.yml` while preserving in-memory player upgrade data.
- Paper `ItemMeta#setMaxStackSize` is used to express the increased stack limit.
- Storage inventory maximum is adjusted for supported storage inventory types.
- Normal inventory click/drag events are not globally cancelled.

## Build requirements

- Java 25
- Maven 3.9+
- Paper API `26.3.build.277-stable`
- Vault and a Vault-compatible economy provider at runtime

Build from the project root:

```powershell
mvn -B clean verify
```

The POM currently uses `<finalName>StackLimit</finalName>`, so the expected output is:

```text
target/StackLimit.jar
```

## Commands

- `/stackshop`
- `/stackadmin reload`
- `/stackadmin view <player>`
- `/stackadmin set <player> <0-32>`
- `/stackadmin reset <player>`

## Important compatibility status — do not overstate this release

The current main-branch Java source has **not yet implemented a dedicated JMC AutoPickup integration** for the plugin's direct-inventory insertion paths. It currently handles normal `EntityPickupItemEvent` pickup and performs a periodic safety refresh, but there are no explicit `BlockDropItemEvent`, `EntityDeathEvent`, or `PlayerFishEvent` handlers in the current source.

The source also uses `ItemMeta#setMaxStackSize`, which stores the stack-size component on the item. Plugins that compare complete `ItemStack` metadata may therefore treat otherwise identical items as different. A comparison helper alone does not automatically fix a third-party shop: the shop plugin must call the helper or expose a supported item-comparison hook. The name/version of the server's buyback shop plugin is not yet recorded in this repository.

A GitHub update checker is **not present** in the current main-branch Java source. Do not advertise automatic in-game update detection until it is implemented and tested.

The AutoPickup integration, buyback-shop integration, update checker, and Paper 26.3/26.4 runtime testing remain release blockers for a release claiming those fixes.

## GitHub Actions

`.github/workflows/build.yml` builds on pushes to `main`, pull requests, tags beginning with `v`, and manual `workflow_dispatch` runs. It checks the exact JAR path `target/StackLimit.jar`, uploads it as an Actions artifact, and attaches it to a GitHub Release when a version tag is pushed.

## Release process for the existing repository

This is an update to the existing repository. Do not run `git init` and do not add another `origin` remote.

```powershell
git pull --ff-only origin main
git add .
git diff --cached --check
git commit -m "Prepare StackLimit 1.0.2 build and release workflow"
git push origin main
```

Only create and push `v1.0.2` after the Java compatibility work and server tests are complete:

```powershell
git tag -a v1.0.2 -m "StackLimit 1.0.2"
git push origin v1.0.2
```

## Data safety

Back up `plugins/StackLimit/` before upgrading. Do not use Bukkit `/reload` to replace plugin code; use a full server restart. `/stackadmin reload` reloads settings only.
