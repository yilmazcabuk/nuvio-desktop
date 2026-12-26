# Windows Usenet engine

The [app build](../../composeApp/build.gradle.kts) pins the Windows x64 executable from
[NuvioMedia/nuvio-usenet-engine](https://github.com/NuvioMedia/nuvio-usenet-engine).
Gradle verifies the SHA-256 checksum before packaging `native/windows/nuvio-usenet.exe`
and the notices under `licenses/usenet-engine` in the application JAR.

The Windows client extracts the executable to its versioned cache and starts it as a child process.
The engine host test uses the same executable. When updating the release, update the pinned
checksum and review the dependency notices in [licenses](licenses/).
