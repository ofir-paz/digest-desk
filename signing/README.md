# Release signing key (never commit this folder)

This is the key the current Digest Desk wrapper app (`com.ofirpaz.digestdesk`, versionCode 1) was signed with. A release build signed with it installs **over** the wrapper on the phone.

| Item | Value |
|---|---|
| Keystore | `desk-signing.p12` (PKCS12) |
| Alias | `desk` |
| Store and key password | the contents of `desk-signing.pass` (one line) |

**Set-up:**

- Move both files somewhere outside the repo, for example `~/.android-keys/digest-desk/`.
- Point Gradle at them from `~/.gradle/gradle.properties`, using properties like `DESK_STORE_FILE`, `DESK_STORE_PASSWORD`, `DESK_KEY_ALIAS` and `DESK_KEY_PASSWORD`.
- Back the key up. If it's lost, future releases can't update the installed app; you'd have to uninstall and reinstall, and local data would be lost unless it's synced.

**The alternative** is to uninstall the wrapper once (`adb uninstall com.ofirpaz.digestdesk`) and sign with a new key.
