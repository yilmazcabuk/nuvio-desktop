<div align="center">

  <img src="https://nuvio.tv/assets/nuvio-app-logo-wordmark.webp" alt="Nuvio" width="320" />

  <p>
    A free, open-source media app for Windows.
    <br />
    Bring your own sources. Nuvio turns them into a library with artwork, ratings, subtitles, and your place saved on every screen.
  </p>

  [Website](https://nuvio.tv) · [GitHub releases](https://github.com/NuvioMedia/NuvioDesktop/releases/latest) · [Support Nuvio](https://nuvio.tv/support)

</div>

## Get Nuvio Desktop

Download the Windows x64 MSI from [upstream releases](https://github.com/NuvioMedia/NuvioDesktop/releases/latest). To run this Windows-only fork, build it from source.

## Build from source

Use Windows x64 with JDK 25, Git LFS, Visual Studio C++ Build Tools and the WebView2 SDK. Gradle finds the latest `Microsoft.Web.WebView2` package in the user's NuGet cache. For an unpacked SDK elsewhere, pass `-Pnuvio.webview2.dir=C:/path/to/package` to Gradle.

```powershell
git clone https://github.com/yilmazcabuk/nuvio-desktop.git
cd nuvio-desktop
git lfs pull
.\gradlew.bat :checkArchitecture :composeApp:desktopTest
```

See [Clean Architecture in Nuvio Desktop](ARCHITECTURE.md) for the module layout and test commands.

### Run the app

```powershell
.\gradlew.bat :composeApp:run
```

### Connect to a self-hosted server

On the sign-in screen, open the server menu and enter the server URL, including
`http://` for a local development server. Review the backend address before
connecting. Discovery v1 uses Supabase. Discovery v2 selects the native Nuvio
API when the server advertises `api_version` as `v1`. It needs no publishable key.

For local development, start `nuvio-api` and add this line to the ignored
`local.properties` in the repository root.

```properties
NUVIO_DESKTOP_SERVER_URL=http://localhost:8080
```

Run `:composeApp:run` as above. The first run reads `/.well-known/nuvio` and
requires the advertised backend URL to match the configured loopback URL.
Gradle uses a separate profile for this server. Remove the setting to return
to the regular desktop profile. Packaged builds ignore this development setting.

Native servers support email and device login, profiles, add-ons, plugins,
library, watch history, playback progress, settings and watch parties. Collections,
calendar data, media server connections and provider credentials stay on the device.

To test the connection from PowerShell, run the following from the repository
root with local signups enabled. This test creates a temporary local account
and deletes it when finished.

```powershell
$env:NUVIO_LOCAL_API_TEST = "1"
try {
    .\gradlew.bat :composeApp:desktopTest --tests "*LocalNuvioApiTest" --rerun
} finally {
    Remove-Item Env:NUVIO_LOCAL_API_TEST
}
```

### Package the app

Run the following command in PowerShell.

```powershell
.\gradlew.bat :composeApp:packageReleaseMsi "-Pcompose.desktop.packaging.checkJdkVendor=false" --no-configuration-cache
```

The installer is written to `composeApp/build/compose/release-msis/`. The app and MSI use [DesktopVersion.properties](composeApp/Configuration/DesktopVersion.properties).

## License

[GNU General Public License v3.0](./LICENSE)
