# Changelog

## 1.0.2 — release preparation (not yet published)

### Included in this preparation
- Correct GitHub Actions artifact path to match the current POM output: `target/StackLimit.jar`.
- Add manual `workflow_dispatch` builds.
- Add an explicit non-empty JAR output check before artifact upload.
- Align plugin metadata, messages and documentation to version 1.0.2 when the apply script runs.
- Document verified features and compatibility limitations honestly.

### Not yet implemented / not verified
- Dedicated JMC AutoPickup integration for direct inventory insertion paths.
- Integration with the server's third-party buyback/shop item matcher.
- In-game GitHub update checker and safe update download.
- Runtime tests on Paper 26.3 and 26.4.

Do not publish this as a release claiming those fixes are complete.
