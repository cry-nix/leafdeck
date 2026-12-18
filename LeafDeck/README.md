# Leaf Deck

Native Android Kaggle companion built with Kotlin, Jetpack Compose, Material 3, Retrofit/OkHttp, DataStore, and AndroidX Security Crypto.

## Build

- Android Studio Ladybug or newer
- JDK 17
- Android SDK Platform 35 and Build Tools installed
- Gradle 8.9+ (Android Gradle Plugin 8.7.3)

Open this folder in Android Studio, allow Gradle sync, then choose **Build > Build Bundle(s) / APK(s) > Build APK(s)**. The debug APK will be written to `app/build/outputs/apk/debug/app-debug.apk`.

Command line (after installing the Android SDK and Gradle):

```bash
gradle assembleDebug
```

## Kaggle credentials

Open the profile icon in the app. Choose one of:

- **Legacy API key:** enter your Kaggle username and legacy API key.
- **API token:** enter a Kaggle personal access token (KGAT token).

Credentials are stored with AndroidX EncryptedSharedPreferences backed by an Android Keystore master key. The app disables Android backup, uses HTTPS only, and does not log authorization headers or tokens. Use **Test connection** after saving credentials. Do not paste credentials into chat, source files, screenshots, or issue reports.

Kaggle's current authentication documentation describes personal API tokens and OAuth 2.0 with PKCE. OAuth requires an application client ID provisioned by Kaggle; this project does not invent one. The initial UI supports personal token and legacy API-key authentication.

## API verification

Base URL: `https://www.kaggle.com/api/v1/`

The client currently calls the public API routes `GET kernels/list` and `GET datasets/list`. Check the live Kaggle API documentation before relying on any additional route, because Kaggle can change endpoint contracts and rate limits:

- https://www.kaggle.com/docs/api
- https://github.com/Kaggle/kaggle-cli

No `/api/v1/quota` endpoint is used or assumed. The quota screen is explicitly labelled **Estimated (Local Ledger)**. `QuotaLedger` persists run records, accelerator labels, timestamps, and a configurable weekly cap (default 30 hours). It does not represent Kaggle's authoritative server-side quota. Use the embedded Kaggle settings page for manual server-side checks.

## Current implementation scope

Included: native Material 3 shell, five navigation tabs, encrypted credential entry, connection test, Retrofit API client, kernel and dataset list requests, local command routing, destructive-action confirmation UI, and persistent local quota ledger primitives.

Not yet implemented: OAuth callback/PKCE onboarding, notebook upload/push, remote deletion, artifact downloads, parsed kernel status/log streaming, automatic run detection, and an interactive run-entry workflow for the quota ledger. The push command intentionally reports this limitation instead of pretending that a run was launched. The command router is local deterministic routing, not an LLM agent. Kernel/dataset responses are currently shown as raw API JSON pending typed response models and pagination UI.

## Security notes

- Never log or display tokens.
- Keep API scopes and permissions minimal.
- Treat downloaded notebook code and dataset files as untrusted.
- Destructive remote actions must remain behind explicit confirmation and should be implemented only after endpoint verification.
