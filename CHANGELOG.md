# Changelog

## 1.0.2
- Add StackLimit pre-processing for JMC AutoPickup 1.3 block, mob and fishing pickup paths.
- Add reproducible AutoPickup 1.3 source patch that keeps Inventory#addItem leftovers and no longer treats firstEmpty() as the only capacity test.
- Build StackLimit and the patched AutoPickup compatibility JAR in GitHub Actions.
- Publish SHA-256 checksums and the upstream AutoPickup MIT license with GitHub Releases.
- Retain GitHub Release update checking and stage verified StackLimit updates in Paper's plugins/update directory.
- Add StackLimitItemMatcher API helper for shop plugins that need to ignore only an expanded max_stack_size component while comparing items.
- Keep the existing 1.0.1 tag/release; this version is 1.0.2.

## 1.0.0
- Initial public version.
