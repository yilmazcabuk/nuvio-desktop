<div align="center">

  <img src="https://nuvio.tv/assets/nuvio-app-logo-wordmark.webp" alt="Nuvio" width="320" />

  <p>
    A free, open-source media app for Windows, macOS, and Linux.
    <br />
    Bring your own sources. Nuvio turns them into a library with artwork, ratings, subtitles, and your place saved on every screen.
  </p>

  [Website](https://nuvio.tv) · [GitHub releases](https://github.com/NuvioMedia/NuvioDesktop/releases/latest) · [Support Nuvio](https://nuvio.tv/support)

</div>

## Get Nuvio Desktop

Download the latest build from [GitHub Releases](https://github.com/NuvioMedia/NuvioDesktop/releases/latest).

- Windows: MSI installer
- macOS: DMG installer
- Linux: DEB, RPM, Flatpak, or AppImage

## Build from source

See [Clean Architecture in Nuvio Desktop](ARCHITECTURE.md) for the module layout, feature examples and test commands.

```bash
git clone https://github.com/NuvioMedia/NuvioDesktop.git
cd NuvioDesktop
```

### Run the app

```bash
./gradlew :composeApp:run
```

On Windows PowerShell:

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

Build a release package for the current host:

```bash
./gradlew :composeApp:packageReleaseDistributionForCurrentOS
```

For platform-specific packaging:

Windows PowerShell:

```powershell
.\gradlew.bat :composeApp:packageReleaseMsi --rerun-tasks
```

macOS:

```bash
./scripts/build-macos-release-dmgs.sh --package-only
```

Linux:

```bash
./gradlew :composeApp:packageReleaseDeb
```

The shared app is built with Kotlin Multiplatform and Compose Multiplatform.

## License

[GNU General Public License v3.0](./LICENSE)
