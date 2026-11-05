# Release signing key (never commit this folder)

Digest Desk is signed with one permanent key: `CN=Digest Desk`, alias `desk`, PKCS12, made 2026-11-05.
SHA-256 fingerprint `90:10:F8:A0:3D:80:31:8B:C0:F7:2F:9F:CB:6D:D4:A8:CA:09:BB:48:0C:DF:7E:FF:6C:F2:37:EA:78:C9:98:E4`.

Every update must be signed with it, or phones that have the app refuse the update. Ofir keeps the key and its
password (in a password manager, with a backup). Never commit them.

- **On a computer:** point `~/.gradle/gradle.properties` at it: `DESK_STORE_FILE`, `DESK_STORE_PASSWORD`
  (alias and key password default to `desk` and the store password).
- **In a Claude cloud session:** the environment's variables `DESK_KEYSTORE_B64` (the .p12 in base64) and
  `DESK_STORE_PASSWORD`.

The old wrapper app's key (`com.ofirpaz.digestdesk`) is no longer used: the app id is now `app.digestdesk`.
