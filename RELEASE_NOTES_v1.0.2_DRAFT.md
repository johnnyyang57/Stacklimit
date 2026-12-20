# StackLimit 1.0.2 — Draft only

This release is not ready to publish until the listed blockers are resolved.

## Build and packaging
- Corrected GitHub Actions artifact path to `target/StackLimit.jar`, matching the POM's `<finalName>StackLimit</finalName>`.
- Added manual Actions workflow trigger and an explicit JAR output validation step.
- Aligned plugin metadata and message/documentation version labels to 1.0.2.

## Existing functionality
- Vault purchase GUI and five upgrade packages.
- UUID-based player upgrade storage.
- Customizable `messages.yml` and `/stackadmin reload`.
- Paper stack-size component and supported storage inventory handling.

## Known limitations
- Dedicated JMC AutoPickup direct-inventory insertion integration is not yet included.
- Third-party buyback/shop matching is not integrated. The server's shop plugin and version must be identified and its comparison path adapted to ignore only `max_stack_size` while preserving all other item metadata.
- Automatic GitHub update checking/downloading is not yet implemented.
- Paper 26.3/26.4 runtime compatibility has not been verified.

Do not use this draft as a claim that the above limitations have been fixed.
