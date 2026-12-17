# LaptopRemoteClient — GitHub Actions APK Build

This workflow builds a **debug APK** on GitHub Actions and attaches it as a downloadable workflow artifact.

## 1. Create a GitHub repository
1. Create a repository on GitHub.
2. Upload/push the contents of this project folder to the repository root (the `.github` folder must be included).
3. Use the default branch named `main`, or change the workflow branch filter in `.github/workflows/android-apk.yml`.

## 2. Add Firebase config as a GitHub secret
The Android project uses the Google Services Gradle plugin, so it requires `app/google-services.json`.

1. Download `google-services.json` for Android package `com.example.laptopremote` from your Firebase project.
2. On Windows PowerShell, encode it to Base64:
   ```powershell
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("app\google-services.json")) | Set-Clipboard
   ```
   This copies the Base64 value to clipboard.
3. In your GitHub repository open **Settings → Secrets and variables → Actions → New repository secret**.
4. Name it exactly:
   `FIREBASE_GOOGLE_SERVICES_JSON_BASE64`
5. Paste the Base64 value and save.

Do not commit `google-services.json` to a public repository. Keep the repository secret private.

## 3. Run the APK build
- Open the repository's **Actions** tab.
- Choose **Build Android APK**.
- Click **Run workflow** and confirm.
- Wait for the workflow to finish successfully.

You can also trigger the build by pushing a commit to `main`.

## 4. Download the APK
Open the completed workflow run. At the bottom under **Artifacts**, download:
`LaptopRemote-debug-apk`
Extract the downloaded ZIP; it contains the debug APK.

## Important limitations
- This creates a **debug/testing APK**, not a signed release APK for Play Store publishing.
- The Android client is a starter implementation and has not been validated end-to-end against a matching laptop host.
- The Windows `LaptopHost.exe` created earlier is only a setup/authentication/Firestore diagnostic starter. It does not yet implement full screen streaming or remote-control input.
