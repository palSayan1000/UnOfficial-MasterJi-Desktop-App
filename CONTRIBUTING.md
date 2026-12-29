# Contributing to MasterJi Desktop

For installation and everyday use, see the [Windows guide](README.md#install-with-powershell). To build from source, extract the project into a writable directory and open PowerShell in the folder containing `pom.xml`.

## Set up Windows x64

- Install [Eclipse Temurin JDK 25](https://adoptium.net/temurin/releases/?version=25) and [Apache Maven](https://maven.apache.org/download.cgi). Set `JAVA_HOME` to the JDK directory and add its `bin` directory to `PATH`. Check `mvn -version` for Java 25. The packaging script uses `jpackage` from the JDK to bundle the Java runtime.
- Install the [Evergreen WebView2 Runtime](https://developer.microsoft.com/en-us/microsoft-edge/webview2/#download-section) to render pages. The separate x64 loader DLL connects the Java host to that runtime.
- Download the [Microsoft.Web.WebView2 SDK](https://www.nuget.org/packages/Microsoft.Web.WebView2) using **Download package**. Open the `.nupkg` as a ZIP file and extract it. Use the Microsoft-signed `build\native\x64\WebView2Loader.dll`. Set the path below to your extracted copy.
- Install [Node.js](https://nodejs.org/) 22 or newer to run the page integration tests. They use the built-in test runner and need no npm install.

```powershell
$loader = 'C:\SDK\build\native\x64\WebView2Loader.dll'
mvn -version
& "$env:JAVA_HOME\bin\jpackage.exe" --version
Get-AuthenticodeSignature -LiteralPath $loader | Select-Object Status, SignerCertificate
```

For IntelliJ IDEA, open `pom.xml` as a Maven project. Set the project SDK and Maven runner to JDK 25. Reload Maven after changing dependencies. To create a local executable immediately, skip to [Build a Windows package](#build-a-windows-package).

## Run from source

```powershell
mvn -B -ntp package
New-Item -ItemType Directory -Force target\native | Out-Null
Copy-Item -LiteralPath $loader -Destination target\native\WebView2Loader.dll
& "$env:JAVA_HOME\bin\java.exe" --enable-native-access=ALL-UNNAMED -jar target\quarkus-app\quarkus-run.jar
```

Keep the entire Quarkus fast-jar directory together. Maven's `clean` removes `target\native` along with the build outputs. Repeat the copy step after cleaning. The interactive app uses your normal desktop profile. Use the diagnostics below for offline checks.

## Find the code

Start with [MasterJi](src/main/java/dev/masterji/desktop/MasterJi.java). Quarkus reads [application.yml](src/main/resources/application.yml) and passes control to `WindowsRuntime`. The Windows message loop connects the session to WebView2. A connection failure retries navigation, while an engine failure requires a new controller.

| If you are changing… | Start here |
| --- | --- |
| Typed settings and startup timeout | [config](src/main/java/dev/masterji/desktop/config/package-info.java) |
| Link validation and sign-in routing | [navigation](src/main/java/dev/masterji/desktop/navigation/package-info.java) |
| Loading, retry and browser handoff | [session](src/main/java/dev/masterji/desktop/session/package-info.java) |
| Local startup and error screens | [ui](src/main/java/dev/masterji/desktop/ui/package-info.java) |
| Alert categories, cooldowns and mute settings | [notifications](src/main/java/dev/masterji/desktop/notifications/package-info.java) |
| GitHub release checks, version comparison and notification history | [updates](src/main/java/dev/masterji/desktop/updates/package-info.java) and [WindowUpdates](src/main/java/dev/masterji/desktop/windows/WindowUpdates.java) |
| WebView2 events, native callbacks or the page bridge | [webview](src/main/java/dev/masterji/desktop/webview/package-info.java) and [page scripts](src/main/resources/webview) |
| Launch mode, profiles and DLL lookup | [WindowsRuntime](src/main/java/dev/masterji/desktop/windows/WindowsRuntime.java) and [LaunchMode](src/main/java/dev/masterji/desktop/windows/LaunchMode.java) |
| Native handles, window lifetime and message routing | [NativeWindow](src/main/java/dev/masterji/desktop/windows/NativeWindow.java) and [DesktopWindow](src/main/java/dev/masterji/desktop/windows/DesktopWindow.java) |
| Browser startup, recovery input and deferred links | [BrowserHost](src/main/java/dev/masterji/desktop/windows/BrowserHost.java), [RecoveryScreen](src/main/java/dev/masterji/desktop/windows/RecoveryScreen.java) and [PageActions](src/main/java/dev/masterji/desktop/windows/PageActions.java) |
| System menu, notification toggle and tray | [WindowMenu](src/main/java/dev/masterji/desktop/windows/WindowMenu.java) and [TrayIcon](src/main/java/dev/masterji/desktop/windows/TrayIcon.java) |

The live dashboard, courses and Town Halls come from MasterJi. The Java code owns the desktop behavior. For page adjustments, look in `layout.js` for sidebar outlines and scrolling, `desktop.js` for alert detection and `spaces.js` for opening Spaces.

## Browse the Java documentation

In IntelliJ IDEA, use **Quick Documentation** on a class or method. For a searchable local copy, run the following after `mvn package`. This assumes the default Maven repository under your Windows account. If you configured a custom repository, adjust `$repo`.

```powershell
$repo = "$HOME\.m2\repository"
$version = ([xml](Get-Content -Raw pom.xml)).project.properties.'annotations.version'
$annotations = "$repo\org\jetbrains\annotations\$version\annotations-$version.jar"
$cp = "target/quarkus-app/lib/main/*;target/quarkus-app/lib/boot/*;$annotations"
& "$env:JAVA_HOME\bin\javadoc.exe" -quiet -private '-Xdoclint:all,-missing' -Werror -encoding UTF-8 -classpath $cp -sourcepath src/main/java -subpackages dev.masterji.desktop -d target/site/apidocs
```

Open `target\site\apidocs\index.html` in a browser. The package summaries link to the classes that own each responsibility.

## Test a change

```powershell
mvn -B -ntp verify spotbugs:check
node --test src/test/js/desktop.test.cjs
```

The [Java tests](src/test/java/dev/masterji/desktop) mirror the production packages. [ArchitectureTest](src/test/java/dev/masterji/desktop/architecture/ArchitectureTest.java) checks package cycles, the entry point and the boundaries around JNA, navigation and session state. Run a single suite with `mvn test "-Dtest=DesktopSessionTest"`. For Java coverage, run `mvn verify -Pcoverage` and open `target\site\jacoco\index.html`. SpotBugs checks the compiled application with maximum effort and the low reporting threshold. The Node tests run separately.

After packaging the fast-jar, run these checks from an interactive Windows desktop.

```powershell
$java = "$env:JAVA_HOME\bin\java.exe"
$jar = 'target\quarkus-app\quarkus-run.jar'
& $java --enable-native-access=ALL-UNNAMED -jar $jar --check-window
& $java --enable-native-access=ALL-UNNAMED -jar $jar --check
```

`--check-window` creates a Windows window and checks the icons without loading WebView2. `--check` requires the loader and runtime and opens a local HTML page using a temporary profile. Neither check exercises live sign-in, chat or microphone permissions. Verify affected features manually with your own account.

## Build a Windows package

Complete [setup](#set-up-windows-x64) first, including the `$loader` assignment. Choose a fresh destination for each build. The script runs Maven, creates the icon, bundles the Java runtime and verifies the launcher icon and window. Maven compiles [WindowsIcon](src/test/java/dev/masterji/desktop/packaging/WindowsIcon.java) with the tests so the generator stays out of the shipped app. Keep test compilation enabled when building a package.

```powershell
.\package.ps1 -Destination dist\portable -Loader $loader
.\dist\portable\MasterJi\MasterJi.exe
```

Close the app before zipping the complete folder. Keep the signed loader in `MasterJi\app` so the build can run on machines without the development fallback.

```powershell
Compress-Archive -LiteralPath .\dist\portable\MasterJi -DestinationPath .\dist\portable\MasterJi-windows-x64.zip
```

For a per-user installer with a Start menu entry and desktop shortcut, install a WiX Toolset supported by your JDK's `jpackage`, then run the following command.

```powershell
.\package.ps1 -Destination dist\installer -Loader $loader -Installer
```

After installing `MasterJi-Setup.exe` on a Windows test machine, confirm that the MasterJi shortcut appears on the desktop with the logo and opens the app. The portable ZIP does not create shortcuts.

## Build the release installer on GitHub

The [Windows workflow](.github/workflows/windows-installer.yml) runs on demand with read-only repository access. It uses Temurin 25, checks Java and JavaScript, downloads the pinned Microsoft WebView2 SDK from NuGet and runs `package.ps1` with the signed x64 loader. The workflow creates a test artifact. Publishing stays manual.

1. Push the intended code to `main`. Under **Actions → Build Windows installer → Run workflow**, select `main` and start the build.
2. Open the successful run. Record the version, commit and SHA-256 from the summary. Download **MasterJi-Windows-x64** from **Artifacts** and extract `MasterJi-Setup.exe`.
3. Compare `(Get-FileHash .\MasterJi-Setup.exe -Algorithm SHA256).Hash` with the summary. Test that installer on a Windows x64 machine with the Evergreen WebView2 Runtime. Confirm the shortcut, icon, sign-in, restart, Town Halls, update check and uninstall.
4. In **Releases → Draft a new release**, target the exact commit from the run, create a matching tag such as `v0.1.0` and attach the tested `MasterJi-Setup.exe`. Keep the filename unchanged. Publish as a stable latest release after testing. The README downloads this asset directly.

The local development build can load WebView2 from WSL settings. Do not distribute that build or the standalone launcher. The installer contains the desktop runtime and SDK loader. It still needs the WebView2 Runtime on the user's computer. The Microsoft signature covers the loader only. The generated installer is unsigned.

## Prepare a GitHub release

1. Set the project version in `pom.xml` to a stable numeric version such as `0.2.0`. Quarkus supplies the installed version to the checker and `package.ps1` reads the same value for the Windows packages. Rebuild after changing it.
2. Run both test suites, build the Windows packages and check them on a separate Windows x64 machine. Attach `dist\installer\MasterJi-Setup.exe` to the release so the PowerShell installation command in the README works. You can also attach `MasterJi-windows-x64.zip` for portable use.
3. On [GitHub Releases](https://github.com/palSayan1000/UnOfficial-MasterJi-Desktop-App/releases), use the matching tag, for example `v0.2.0`. The [latest release API](https://docs.github.com/en/rest/releases/releases#get-the-latest-release) supplies the public release metadata. Ordinary pushes, drafts and prereleases do not trigger update notifications.
4. Verify from an older build with **Alt+Space → Check for updates…**. Confirm that the prompt displays both versions and opens the expected tag on GitHub only after approval. Launching the same older build again should suppress a second automatic notification. A manual check should still offer the release.

Automatic checks use a five-day interval. The app saves the last attempt in `last-update-check` beside the browser profile. Manual checks work immediately and leave the schedule unchanged.

The GitHub repository and background checks are configured in `application.yml`. For a fork, change `masterji.update-repository` to the public `owner/repo`. Set `masterji.automatic-updates` to `false` to keep manual checks only. The checker runs separately from WebView2. Its automated tests use local responses, and diagnostic launches skip network checks.

Test extraction, startup, sign-in and uninstall on a clean Windows x64 machine with the Evergreen Runtime. Check [Microsoft's WebView2 distribution guidance](https://learn.microsoft.com/microsoft-edge/webview2/concepts/distribution) and the redistribution terms for bundled components.

## Submit a change

- Keep the change focused. Place new classes and tests in the matching packages. Describe new package responsibilities in `package-info.java`.
- Document behavior, ownership and failure cases in Javadoc. Use JetBrains `@NotNull` and `@Nullable` for reference contracts. These help IDE inspections. Validate untrusted input and native return values at runtime.
- Keep native code in `windows` and `webview`. Preserve origin checks and avoid putting credentials, cookies, personal messages or full callback URLs in logs, screenshots or fixtures.
- Add a regression test for each bug fix. In your pull request, describe the user-visible change, checks run and any Windows behavior you could not verify. Include redacted screenshots for UI changes.
