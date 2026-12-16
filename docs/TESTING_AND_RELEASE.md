# Testing and release

The machine used so far is Windows 11 with Android Studio's JDK, commands run in Git Bash from the
repository root. Set this first in every shell:

```bash
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"
```

## 1. On the PC (every change)

```bash
./gradlew testDebugUnitTest lintDebug        # must end with 0 failures and 0 lint errors
```

Count the results (Gradle stays quiet on success):

```bash
python -c "import re,glob;t=f=0
for x in glob.glob('app/build/test-results/testDebugUnitTest/*.xml'):
  s=open(x,encoding='utf-8').read();a,b,e=re.search(r'tests=\"(\d+)\" skipped=\"\d+\" failures=\"(\d+)\" errors=\"(\d+)\"',s).groups();t+=int(a);f+=int(b)+int(e)
print('unit',t,'failed',f)"
grep -oE 'severity="(Error|Fatal)"' app/build/reports/lint-results-debug.xml | sort | uniq -c
```

Look at the screens after a UI change (renders every route, light and dark, other palettes, Lite mode,
150% text, the intro):

```bash
./gradlew testDebugUnitTest --tests "*ScreenshotTest" --tests "*IntroScreenshotTest" -Pscreenshots --rerun
# images: app/build/screenshots/*.png
```

## 2. On a phone (before every release)

Device tests **erase Zeus Vault's data on the phone** (each test wipes and sets up its own vault).
They touch only Zeus Vault; never drive a person's phone with `adb shell input`.

```bash
export ANDROID_SERIAL=<device>      # the owner's Pixel: 192.168.1.3:<port> over wireless adb
"$ADB" connect $ANDROID_SERIAL
"$ADB" uninstall com.zeusvault                           # a release-signed install blocks the debug one
./gradlew connectedDebugAndroidTest                      # ~10 min
"$ADB" uninstall com.zeusvault
./gradlew connectedStagingAndroidTest -PtestBuildType=staging   # same suite on the R8 build, ~12 min
```

Results: `app/build/outputs/androidTest-results/connected/{debug,staging}/*.xml`. Two tests are always
skipped: `PersistenceTest.seed/verify`, which run on their own to prove data survives a force stop:

```bash
./gradlew installDebug installDebugAndroidTest
R=com.zeusvault.test/androidx.test.runner.AndroidJUnitRunner
"$ADB" shell am instrument -w -e zv.persist seed -e class com.zeusvault.PersistenceTest#seed $R
"$ADB" shell am force-stop com.zeusvault
"$ADB" shell am instrument -w -e zv.persist verify -e class com.zeusvault.PersistenceTest#verify $R
```

One test at a time: `"$ADB" shell am instrument -w -e class com.zeusvault.CameraPhotoTest $R`.

Known traps:
- Wireless adb ports change after a phone restart: `"$ADB" mdns services` lists the current one.
- `CameraPhotoTest` needs the camera permission not granted (a fresh install).
- A test run killed half-way can leave `com.zeusvault.test` installed; uninstall it before installing
  a release build.

## 3. Releasing a version

1. Bump `versionCode` (+1) and `versionName` in `app/build.gradle.kts`. Add a CHANGELOG.md entry.
2. Run §1 and §2. All green, no exceptions.
3. Build and check the signed APK:
   ```bash
   ./gradlew assembleRelease
   BT=$(ls -d "$LOCALAPPDATA"/Android/Sdk/build-tools/* | tail -1)
   "$BT/apksigner.bat" verify --print-certs app/build/outputs/apk/release/app-release.apk | grep SHA-256
   # must be 03:49:36:a3…:64:3a:22 → 034936a37a0c7980dea1b8d6afc95378d0cfcac3ff6ec074158ffbdaf0643a22
   "$BT/aapt2.exe" dump permissions app/build/outputs/apk/release/app-release.apk
   ```
   The release key is `C:\ZeusVault\keys\zeusvault-release.jks` with its passwords in
   `keystore.properties` (git-ignored; a backup copy sits next to the key). Never regenerate it.
4. Commit, push `main`, and publish the same APK to **both** repositories:
   ```bash
   cp app/build/outputs/apk/release/app-release.apk "$TEMP/ZeusVault-X.Y.Z.apk"
   gh release create vX.Y.Z "$TEMP/ZeusVault-X.Y.Z.apk" --repo solerunner26/ZeusVault --title "Zeus Vault X.Y.Z" --notes-file notes.md
   gh release create vX.Y.Z "$TEMP/ZeusVault-X.Y.Z.apk" --repo solerunner26/ZeusVault-releases --title "Zeus Vault X.Y.Z" --notes-file notes.md
   ```
   The public `ZeusVault-releases` release is what installed apps update from: the tag must be
   `v` + versionName, the APK must be the only `.apk` asset, and it must not be a draft or pre-release.
   GitHub adds a SHA-256 digest to each asset, which the app checks.
5. Install on the owner's phone with `"$ADB" install -r` (keeps data) or let the app update itself:
   Me › Updates › Check now.

## 4. How in-app updates behave

- Daily `UpdateWorker` (network required) and Me › Updates ask
  `api.github.com/repos/solerunner26/ZeusVault-releases/releases/latest`.
- A newer `tag_name` → download → checks (package, higher versionCode, same signing certificate,
  SHA-256) → `PackageInstaller` session. Android asks once to allow "Install unknown apps" for Zeus
  Vault, and shows its own Update prompt until Zeus Vault is the installer of record; after that,
  Android 12+ updates without a tap. "Install updates by themselves" installs while the app isn't
  on screen.
- Data stays: it's an in-place update, never an uninstall.
