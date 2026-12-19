# Leaf Deck

Leaf Deck is an Android-first companion for Kaggle notebooks and remote training.

## Current capabilities

- Kaggle API-token authentication with Android encrypted shared preferences.
- Scrollable native Compose interface.
- Local notebook drafts with code and Markdown cells.
- Local autosave, notebook switching, and `.ipynb` import/export.
- Submit a complete notebook to Kaggle and run it remotely.
- Submit a cell prefix (all cells up to the selected code cell) as a Kaggle run.
- Select CPU, NvidiaTeslaT4, or TpuV5E8 when submitting.
- Browse the signed-in user's notebooks and datasets.
- WorkManager-based background status checks and completion notifications.
- Pull remote notebook source into a separate local copy through Kaggle MCP.
- Fetch saved run logs and enumerate notebook output artifacts through Kaggle MCP.
- Queue output artifact downloads into Android Downloads.
- Embedded Kaggle notebook editor for persistent Jupyter sessions and cell-by-cell execution.

## Important execution behavior

Kaggle's documented public notebook API runs a submitted notebook version from top to bottom. Leaf Deck's **Run through this cell** action therefore submits the notebook prefix through the selected cell. Kaggle starts that version in a fresh run; it is not the same as executing one cell in a persistent interactive Jupyter kernel. Earlier cells are rerun to reconstruct their variables. Remote cell output is currently viewed through Kaggle's notebook page rather than rendered inline in Leaf Deck.

For a persistent interactive session, use the **Open Kaggle interactive notebook** action. The app does not claim to expose undocumented Jupyter session endpoints.

Accelerator availability and quotas are controlled by Kaggle. Selecting a machine shape is a request, not a guarantee that Kaggle will allocate it.

## Build

GitHub Actions builds a debug APK from the project archive in the repository root and applies the maintained patches in `.github/patches/`.

1. Open the repository's **Actions** tab.
2. Select **Build Leaf Deck APK**.
3. Open the latest successful run.
4. Download the **LeafDeck-debug-apk** artifact.
5. Extract the APK and install it on your Android device.

## Authentication and privacy

Paste your Kaggle personal API token into the app. It is stored using AndroidX EncryptedSharedPreferences. Do not commit API tokens, passwords, or private credentials to this repository.

Local notebooks are stored in the app's private internal files directory. Export a notebook if you want a separate backup or to move it to another device.

## Known limitations before production release

- Interactive persistent Jupyter cell execution is delegated to Kaggle's official notebook editor; Leaf Deck's custom editor uses remote top-to-bottom notebook runs.
- Inline notebook outputs, live streaming logs, remote notebook editing/pulling, output-file downloads, and full accelerator quota reporting are not yet implemented.
- Background monitoring is periodic and subject to Android WorkManager scheduling and notification permission.
- The current workflow produces a debug APK. A signed release build, device-level testing, and live Kaggle integration tests are still required before calling this production-ready.