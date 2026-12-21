# Clean Architecture in Nuvio Desktop

The shared Kotlin code has three Gradle modules. Dependencies point toward the business rules.

```text
:composeApp  ──▶  :application  ──▶  :domain
```

| Module | Responsibility | Allowed shared dependencies |
| --- | --- | --- |
| [domain](domain/src/commonMain/kotlin/com/nuvio/app) | Decisions and value types such as episode selection, library reconciliation and profile slots | Kotlin standard library |
| [application](application/src/commonMain/kotlin/com/nuvio/app) | Workflows, their input and output types, and interfaces for the services they need | Domain and Kotlin coroutines |
| [composeApp](composeApp/src/commonMain/kotlin/com/nuvio/app) | Presentation, data mapping, storage, clients, platform integration and dependency wiring | Application, domain through its public API, and platform libraries |

An interface that a workflow needs from the outside world is called a port. The app implements it with an adapter. A clock or a single operation can be passed as a function. New interfaces should express behavior needed by a caller.

## Shared client code

Use `commonMain` in the module that owns the behavior. The app also includes a few shared source directories directly in selected compilations.

| Directory under `composeApp/src` | Builds | Examples |
| --- | --- | --- |
| `commonMain` | All clients | Settings keys, sync formats, player mappings and shared Compose views |
| `jvmSharedMain` | Android and desktop | OkHttp, Java time, speech model file verification and torrent engine adapters |
| `fullCommonMain` | Android Full and iOS Full, plus the plugin and trailer packages on desktop | Plugin encoding and trailer extraction |
| `jvmFullMain` | Android Full and desktop | JVM plugin provider and trailer HTTP client |

Each distribution selects an `AppDistribution`. The domain's `DistributionFeatures` defines its feature flags. Keep the build's source selection in sync with those flags so store builds can compile without the full plugin runtime.

Preference keys and sync payloads live alongside their features. `PlatformPreferences` supplies typed native reads and writes. Preserve existing keys, profile scoping, missing values and platform-specific import and export behavior when adding settings.

For an example of the split, [DownloadResume](domain/src/commonMain/kotlin/com/nuvio/app/features/downloads/DownloadResume.kt) calculates byte ranges and retry limits. [ResumeDownload](application/src/commonMain/kotlin/com/nuvio/app/features/downloads/ResumeDownload.kt) coordinates requests, closes rejected responses through a callback and waits between attempts. The client supplies HTTP and file operations. The inner modules can test partial transfers without a network connection or a filesystem.

## Where a change belongs

1. Put feature-specific code under `features/<feature>` in the module that owns the decision. Reserve `core` for behavior shared by multiple features. Some types retain their original Kotlin package to preserve callers across Android, desktop and iOS. Their source module determines the boundary.
2. Give business rules all required inputs. For example, a release-date decision receives a date and time context from the platform. Return a typed decision so each screen can supply the correct localized label.
3. Put sequencing, concurrency, cancellation and retries in the application workflow. Keep stored and transmitted formats in the app. Map those records when entering or leaving the workflow.
4. Connect the interfaces in the app where the feature is constructed. Keep one owner for long-lived state such as a session or a search job. Screens observe state, send user intent and render the result.
5. When changing older code that still combines these responsibilities in `composeApp`, move the affected decision or workflow into its owning module. Preserve external contracts and migrate the relevant tests with it.

## Examples in the repository

- [SessionManager](application/src/commonMain/kotlin/com/nuvio/app/core/auth/application/SessionManager.kt) decides when to renew or forget a session. [NuvioSession](composeApp/src/commonMain/kotlin/com/nuvio/app/core/auth/NuvioSession.kt) translates the server protocol, saved JSON and platform clock. A rejected token clears the session. A temporary connection failure allows recovery.
- [EditProfiles](application/src/commonMain/kotlin/com/nuvio/app/features/profiles/application/EditProfiles.kt) confirms the current account and uses [profile slot rules](domain/src/commonMain/kotlin/com/nuvio/app/features/profiles/ProfileSlot.kt) to allocate an index. The app maps a slot to the existing profile payload.
- [SearchCatalogs](application/src/commonMain/kotlin/com/nuvio/app/features/search/application/SearchCatalogs.kt) handles cancellation and ordered partial results. [SearchCatalogAdapter](composeApp/src/commonMain/kotlin/com/nuvio/app/features/search/SearchCatalogAdapter.kt) knows how to query installed add-ons.
- [PullLibraryChanges](application/src/commonMain/kotlin/com/nuvio/app/features/library/application/PullLibraryChanges.kt) obtains the cursor before a snapshot and replays subsequent edits. [EditLibraryMembership](application/src/commonMain/kotlin/com/nuvio/app/features/library/EditLibraryMembership.kt) collects all required removal confirmations before changing a local or remote list. The app supplies the selected transport and commits results to the active profile.

## Following a playback update

1. The player adapter supplies a session and a playback snapshot. [PlaybackSession](domain/src/commonMain/kotlin/com/nuvio/app/features/watchprogress/PlaybackSession.kt) decides whether a position qualifies for storage and whether playback has completed. The caller supplies the time and provider identity.
2. [RecordPlaybackProgress](application/src/commonMain/kotlin/com/nuvio/app/features/watchprogress/RecordPlaybackProgress.kt) resolves duplicate writes and chooses the profile to update. A callback from an external player can arrive after the viewer switches profiles. In that case the workflow writes to the original profile and leaves the current timeline alone.
3. [LocalProgress](application/src/commonMain/kotlin/com/nuvio/app/features/watchprogress/LocalProgress.kt) tracks pending writes. A server acknowledgement for an older position cannot clear a more recent local edit. [EditWatchedItems](application/src/commonMain/kotlin/com/nuvio/app/features/watched/EditWatchedItems.kt) distinguishes playback completions from explicit watch-history changes to avoid mirroring the same event twice.
4. The app wires the active profile, storage, platform clock, providers and event listeners. [PlaybackSessionSerializer](composeApp/src/commonMain/kotlin/com/nuvio/app/features/watchprogress/PlaybackSessionSerializer.kt) preserves the saved Infuse callback format. Change the mapping and its compatibility tests when a stored field changes.

## Finding a feature boundary

| Feature | Rules and workflow | App responsibilities |
| --- | --- | --- |
| Profile sync | [ProfileSync](application/src/commonMain/kotlin/com/nuvio/app/core/sync/ProfileSync.kt) orders prerequisites, runs independent pulls concurrently and coalesces overlapping requests. | Choose the active account and supply provider calls. |
| Connectivity and profile startup | [MonitorNetwork](application/src/commonMain/kotlin/com/nuvio/app/core/network/MonitorNetwork.kt) schedules probes and confirms failures. [ProfileStartup](domain/src/commonMain/kotlin/com/nuvio/app/features/profiles/ProfileStartup.kt) decides whether to restore, prompt for a PIN or show the picker. [MaintainProfileSync](application/src/commonMain/kotlin/com/nuvio/app/core/sync/MaintainProfileSync.kt) responds to foreground and network changes. | Implement the probes, observe platform visibility and navigate to the chosen screen. |
| Stream search and playback | [SharedStreamSearch](application/src/commonMain/kotlin/com/nuvio/app/features/streams/SharedStreamSearch.kt) coordinates concurrent searches. [PrepareStreamForAutoPlay](application/src/commonMain/kotlin/com/nuvio/app/features/streams/PrepareStreamForAutoPlay.kt) handles source failures and stale results. | Query providers, read cached links and start the selected player. |
| Subtitles and audio | [SyncSelectedSubtitle](application/src/commonMain/kotlin/com/nuvio/app/features/autosync/SyncSelectedSubtitle.kt) handles fallback and retry. [MonitorAudioSync](application/src/commonMain/kotlin/com/nuvio/app/features/audiosync/MonitorAudioSync.kt) tracks playback while awaiting a match. [ManageSubtitleFonts](application/src/commonMain/kotlin/com/nuvio/app/features/player/ManageSubtitleFonts.kt) coordinates imports. | Access the media engine, subtitle files and platform font APIs. |
| Provider and plugin settings | [AuthorizeDebridDevice](application/src/commonMain/kotlin/com/nuvio/app/features/debrid/AuthorizeDebridDevice.kt) resumes sign-in and polls for authorization. [EditPluginSettings](application/src/commonMain/kotlin/com/nuvio/app/features/plugins/EditPluginSettings.kt) accepts edits for known controls. | Store pending authorizations and preserve plugin JSON fields the editor does not recognize. |
| Catalogs and home | [LoadCatalog](application/src/commonMain/kotlin/com/nuvio/app/features/catalog/LoadCatalog.kt) shares pending requests. [LoadHome](application/src/commonMain/kotlin/com/nuvio/app/features/home/LoadHome.kt) coordinates row loading and applies catalog settings. | Convert add-on responses, supply cached data and render rows. |
| Details and collections | [LoadMetadata](application/src/commonMain/kotlin/com/nuvio/app/features/details/LoadMetadata.kt) coordinates provider lookup and caching. [Collection rules](domain/src/commonMain/kotlin/com/nuvio/app/features/collection/TmdbCollectionRules.kt) define ordering, duplicate handling and pagination. | Map provider payloads and render the selected metadata. |
| Calendar and alerts | [ObserveCalendar](application/src/commonMain/kotlin/com/nuvio/app/features/calendar/ObserveCalendar.kt) follows the active profile and coalesces refreshes. [ManageReleaseNotifications](application/src/commonMain/kotlin/com/nuvio/app/features/notifications/ManageReleaseNotifications.kt) coordinates notification permissions and schedule updates. | Read local dates, persist snapshots and invoke platform notification APIs. |
| Downloads | [DownloadTransfer](domain/src/commonMain/kotlin/com/nuvio/app/features/downloads/DownloadTransfer.kt) defines transfer state. [TransferDownloads](application/src/commonMain/kotlin/com/nuvio/app/features/downloads/TransferDownloads.kt) owns attempts, retries and cancellation. | Map stored items, start platform tasks and resolve local files. |
| Watch parties | [PartySync](domain/src/commonMain/kotlin/com/nuvio/app/features/party/PartySync.kt) resolves drift and elects a coordinator. [CoordinatePartyPlayback](application/src/commonMain/kotlin/com/nuvio/app/features/party/CoordinatePartyPlayback.kt) handles waits and timeouts. | Encode network messages, manage the connection and supply time sources. |
| Media servers | [Title lookup](application/src/commonMain/kotlin/com/nuvio/app/features/servers/FindServerTitles.kt) queries libraries and reads index pages. [PlayServerMedia](application/src/commonMain/kotlin/com/nuvio/app/features/servers/PlayServerMedia.kt) owns active sessions, fallback and playback reporting. | Map provider responses, store credentials and supply player capabilities. |
| Watch history | [EditWatchHistory](application/src/commonMain/kotlin/com/nuvio/app/features/watching/application/EditWatchHistory.kt) coordinates updates. [ProgressSourceTransitions](application/src/commonMain/kotlin/com/nuvio/app/features/watchprogress/ProgressSourceTransitions.kt) cancels superseded refreshes. | Connect storage, catalog metadata and provider adapters. |
| Membership and settings | [VerifyMemberAccess](application/src/commonMain/kotlin/com/nuvio/app/features/membership/VerifyMemberAccess.kt) scopes verification to the active account. [ChangeAppIcon](application/src/commonMain/kotlin/com/nuvio/app/features/settings/ChangeAppIcon.kt) applies the selection and reacts to access changes. | Read cached grants and invoke platform icon APIs. |

When splitting a Kotlin file across modules, give files with top-level functions or properties distinct names within the same package. On the JVM, two files named `Example.kt` can both produce `ExampleKt.class`, hiding one module's methods at runtime.

## Verification

Use the Gradle wrapper from the repository root. On Windows use `.\gradlew.bat` in place of `./gradlew`.

```sh
./gradlew :checkArchitecture :domain:desktopTest :application:desktopTest
./gradlew :composeApp:desktopTest
```

The first command exercises the inner modules with fakes and deterministic inputs. The second includes their tests and the desktop UI and adapter tests. To filter a test by name, select the Gradle module containing its source. See the [local API instructions](README.md#connect-to-a-self-hosted-server) for the opt-in live test.

When moving code into shared source sets, compile the common metadata to catch JVM-only APIs that both Android and desktop can resolve. With the Android SDK installed, also exercise the Full host tests and compile the Play Store variant separately.

```sh
./gradlew :composeApp:compileCommonMainKotlinMetadata
./gradlew :composeApp:testAndroidHostTest "-Pnuvio.android.distribution=full"
./gradlew :composeApp:compileAndroidMain "-Pnuvio.android.distribution=playstore"
```

The metadata check covers shared Kotlin declarations. Native iOS implementations still need a build on macOS.

Compiling the app runs `:checkArchitecture`. It scans production Kotlin sources across platforms. The inner modules have an import allowlist and checks for framework references, global clocks, default randomness and concrete dispatchers. Inject a time source when elapsed time matters. A test can supply a virtual clock.

The task also scans composable files and named presentation entry points for direct HTTP, storage, database and serialization access. Keep platform renderers and their persistence or network adapters in separate files. [ModuleClassesTest](composeApp/src/desktopTest/kotlin/com/nuvio/app/architecture/ModuleClassesTest.kt) checks the compiled desktop modules for duplicate JVM classes.

These source checks use names and patterns. During review, follow each user action to its implementation. Check that the UI sends intent, that retries and cancellation belong to the workflow, and that a fake port can exercise the behavior without opening a file, contacting a server or initializing Compose.
