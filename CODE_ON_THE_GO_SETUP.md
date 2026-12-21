# RADHA AI — Code On The Go Setup & Build Guide

This project is pre-configured for **Code On The Go** (the actively maintained AndroidIDE successor by AppDevForAll) as well as AI Studio and GitHub Actions.

## Key Compatibility Fixes Included
1. **Repository Mode (`settings.gradle.kts`)**: Uses `RepositoriesMode.PREFER_SETTINGS` instead of `FAIL_ON_PROJECT_REPOS` so Code On The Go's injected `localMvnRepository` / init-script repositories do not conflict with `google()` and `mavenCentral()`.
2. **Mobile-Safe Gradle Memory (`gradle.properties`)**: Configured with `org.gradle.jvmargs=-Xmx1536m -XX:MaxMetaspaceSize=512m -Dfile.encoding=UTF-8`, `org.gradle.workers.max=2`, and `kotlin.compiler.execution.strategy=in-process` to prevent OutOfMemory/daemon crashes on Android phones.
3. **Complete Gradle Wrapper**: Includes `gradlew` (LF, executable), `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, and `gradle/wrapper/gradle-wrapper.properties` pinned to **Gradle 9.3.1** (matching **AGP 9.1.1**, **Kotlin 2.4.21**, **KSP 2.3.5**).
4. **Google Services & Secrets**: `app/google-services.json` is included for `com.aistudio.radhaai.vxkqpm`, and `.env.example` provides the template for `secrets-gradle-plugin`.

## Why Previous Errors Happened (and How to Avoid Them)
- **`com.google.guava:guava:33.x-jre` unresolved from `localMvnRepository`**:
  - `androidx.room:room-compiler` (`ksp`) and `robolectric` (`testImplementation`) pull `-jre` Guava transitively, which is not bundled inside minimal offline `localMvnRepository`.
  - **Fix**: Keep **Offline Mode OFF** in Code On The Go for your **first** Gradle Sync so Gradle downloads & caches Guava/Room/Compose/Firebase from `mavenCentral()` and `google()`. Afterward, Offline Mode can be turned back on.
- **`AAPT2: Syntax error: word unexpected (expecting ")")`**:
  - Happens when an `x86_64` desktop `aapt2` binary runs on an `arm64` Android device.
  - **Fix**: Run builds via Code On The Go's built-in **Run / Build** button (which automatically injects its ARM64 `-Pandroid.aapt2FromMavenOverride=...` binary). Do not hardcode x86 paths in `gradle.properties`.
- **Missing `debug.keystore` for `debugConfig` signing**:
  - `.gitignore` excludes binary `debug.keystore` while keeping `debug.keystore.base64` tracked.

## Exact Steps in Code On The Go (Android)
1. **Install SDK & Build Tools** in Code On The Go's SDK / Terminal setup:
   - Android SDK Platform **36.1** (`platforms;android-36.1`)
   - Android SDK Build Tools **36.x**
   - JDK **17** or **21**
2. **Prepare `debug.keystore` (once after extracting ZIP / cloning repo)**:
   Open Code On The Go **Terminal** inside the project root and run:
   ```sh
   chmod +x gradlew
   [ -f debug.keystore ] || base64 -d debug.keystore.base64 > debug.keystore
   ```
3. **Import & Sync**:
   - Open Code On The Go -> **Open Existing Project** -> select the `RADHA AI` root folder.
   - Ensure **Offline Mode is OFF** for the initial sync so `google()` and `mavenCentral()` resolve KSP/Room/Compose/Firebase artifacts.
   - Tap **Sync Project**.
4. **Build Debug APK**:
   - Tap the **Run / Build** icon in Code On The Go (recommended — uses Code On The Go's ARM64 `aapt2` automatically), OR in Code On The Go Terminal run:
     ```sh
     ./gradlew --stop
     ./gradlew :app:assembleDebug -Pandroid.aapt2FromMavenOverride="$(which aapt2)"
     ```
   - Output APK location:
     `app/build/outputs/apk/debug/app-debug.apk`
