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
- [PullLibraryChanges](application/src/commonMain/kotlin/com/nuvio/app/features/library/application/PullLibraryChanges.kt) obtains the cursor before a snapshot and replays subsequent edits. The app supplies the selected transport and commits results to the active profile.

## Finding a feature boundary

| Feature | Rules and workflow | App responsibilities |
| --- | --- | --- |
| Profile sync | [ProfileSync](application/src/commonMain/kotlin/com/nuvio/app/core/sync/ProfileSync.kt) orders prerequisites, runs independent pulls concurrently and coalesces overlapping requests. | Choose the active account and supply provider calls. |
| Catalogs and home | [LoadCatalog](application/src/commonMain/kotlin/com/nuvio/app/features/catalog/LoadCatalog.kt) shares pending requests. [Home row loading](application/src/commonMain/kotlin/com/nuvio/app/features/home/CompleteHomeRows.kt) fills remaining results. | Convert add-on responses, manage caches and render rows. |
| Downloads | [DownloadTransfer](domain/src/commonMain/kotlin/com/nuvio/app/features/downloads/DownloadTransfer.kt) defines transfer state. [TransferDownloads](application/src/commonMain/kotlin/com/nuvio/app/features/downloads/TransferDownloads.kt) owns attempts, retries and cancellation. | Map stored items, start platform tasks and resolve local files. |
| Watch parties | [PartySync](domain/src/commonMain/kotlin/com/nuvio/app/features/party/PartySync.kt) resolves drift and elects a coordinator. [CoordinatePartyPlayback](application/src/commonMain/kotlin/com/nuvio/app/features/party/CoordinatePartyPlayback.kt) handles waits and timeouts. | Encode network messages, manage the connection and supply time sources. |
| Media servers | [LibraryIndex](domain/src/commonMain/kotlin/com/nuvio/app/features/servers/LibraryIndex.kt) checks identifiers and dates. [Title lookup](application/src/commonMain/kotlin/com/nuvio/app/features/servers/FindServerTitles.kt) queries libraries and reads index pages. | Map provider responses, store credentials and cache results. |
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

Compiling the app runs `:checkArchitecture`. It checks imports in the shared domain and application modules and flags direct HTTP, Supabase and database imports in screen, dialog, content, banner, page and view model files. Gradle's module classpaths prevent the inner modules from linking to app code. [ModuleClassesTest](composeApp/src/desktopTest/kotlin/com/nuvio/app/architecture/ModuleClassesTest.kt) checks the compiled desktop modules for duplicate JVM classes. During review, also check that callers pass domain values across the boundary and keep platform-specific decisions in adapters.
