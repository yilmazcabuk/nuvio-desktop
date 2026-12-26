package com.nuvio.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.controller.ControllerFocusEngine
import com.nuvio.app.controller.ControllerManager
import com.nuvio.app.controller.ControllerScreenContext
import com.nuvio.app.controller.ControllerScreenType
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.auth.DeviceSessionRegistration
import com.nuvio.app.core.network.NetworkStatusRepository
import com.nuvio.app.core.ui.LocalVerticalBarPadding
import com.nuvio.app.core.ui.LocalWindowsMotion
import com.nuvio.app.core.ui.NuvioTokens
import com.nuvio.app.core.ui.PlatformBackHandler
import com.nuvio.app.core.ui.nuvio
import com.nuvio.app.features.auth.AuthScreen
import com.nuvio.app.features.membership.MemberAccessRepository
import com.nuvio.app.features.profiles.AvatarRepository
import com.nuvio.app.features.profiles.ProfileAccess
import com.nuvio.app.features.profiles.ProfileStartup
import com.nuvio.app.features.profiles.StartupProfile
import com.nuvio.app.features.profiles.profileStartup
import com.nuvio.app.features.profiles.NuvioProfile
import com.nuvio.app.features.profiles.ProfileEditScreen
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.profiles.ProfileSelectionScreen
import com.nuvio.app.features.settings.ThemeSettingsRepository
import com.nuvio.app.features.settings.rememberPreloadedWordmark
import com.nuvio.app.features.settings.wordmarkResource
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private enum class AppGateScreen {
    Loading,
    Auth,
    ProfileSelection,
    ProfileEdit,
    Main,
}

@Composable
internal fun AppGate() {
    val wordmark = rememberPreloadedWordmark(icon = null)
    val launchIcon = LocalLaunchIcon.current
    LaunchedEffect(Unit) {
        AuthRepository.initialize()
    }

    LaunchedEffect(Unit) {
        NetworkStatusRepository.ensureStarted()
        MemberAccessRepository.ensureStarted()
        ProfileRepository.loadCachedProfiles()
        AvatarRepository.fetchAvatars()
    }

    val authState by AuthRepository.state.collectAsStateWithLifecycle()
    val profileState by ProfileRepository.state.collectAsStateWithLifecycle()
    val networkStatusUiState by remember {
        NetworkStatusRepository.uiState
    }.collectAsStateWithLifecycle()

    LaunchedEffect(authState) {
        DeviceSessionRegistration.registerIfAuthenticated(force = true)
    }

    var gateScreen by rememberSaveable { mutableStateOf(AppGateScreen.Loading.name) }
    var editingProfile by remember { mutableStateOf<NuvioProfile?>(null) }
    var startupUnlockProfileIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var autoSkipProfileSelection by rememberSaveable { mutableStateOf(false) }
    var profileSelectionLoading by rememberSaveable { mutableStateOf(false) }
    var pendingProfileIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var profilePreload by remember { mutableStateOf<Job?>(null) }
    var hoveredProfileColor by remember { mutableStateOf<Color?>(null) }
    var switchingProfile by remember { mutableStateOf<NuvioProfile?>(null) }
    var mainContentReady by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val profilesWorkflow = remember(scope) { openProfiles(scope) }
    val motionEnabled = LocalWindowsMotion.current.enabled
    var introPending by rememberSaveable {
        mutableStateOf(
            motionEnabled && wordmark == launchIcon.wordmarkResource &&
                scope.coroutineContext[MotionDurationScale]?.scaleFactor != 0f,
        )
    }

    fun startProfileSelection(profileIndex: Int) {
        pendingProfileIndex = profileIndex
        ThemeSettingsRepository.applyProfileTheme(profileIndex)
        profilePreload = scope.launch { ProfileRepository.preload(profileIndex) }
    }

    suspend fun selectProfile(profile: NuvioProfile, sync: Boolean) {
        switchingProfile = profile
        try {
            profilesWorkflow.select(profile.profileIndex, sync)
        } finally {
            switchingProfile = null
        }
    }

    fun completeProfileSelection() {
        val profileIndex = pendingProfileIndex ?: return
        scope.launch {
            profilePreload?.join()
            if (pendingProfileIndex != profileIndex) return@launch
            pendingProfileIndex = null
            profilePreload = null
            val profile = ProfileRepository.state.value.profiles
                .firstOrNull { it.profileIndex == profileIndex }
            if (profile == null) {
                ThemeSettingsRepository.onProfileChanged()
                profileSelectionLoading = false
                return@launch
            }
            selectProfile(profile, sync = authState is AuthState.Authenticated)
            gateScreen = AppGateScreen.Main.name
        }
    }

    suspend fun enterProfileGate(profiles: List<NuvioProfile>, syncOnEnter: Boolean, initial: Boolean = true) {
        if (initial) profileSelectionLoading = false
        val state = ProfileRepository.state.value
        val startup = profileStartup(
            profiles = profiles.map { StartupProfile(it.profileIndex, it.pinEnabled) },
            rememberLast = state.rememberLastProfileEnabled,
            hasSelected = state.hasEverSelectedProfile,
            activeIndex = ProfileRepository.activeProfileId,
        )
        startupUnlockProfileIndex = (startup as? ProfileStartup.Unlock)?.index
        if (startup is ProfileStartup.Enter) {
            selectProfile(profiles.first { it.profileIndex == startup.index }, syncOnEnter)
            gateScreen = AppGateScreen.Main.name
            autoSkipProfileSelection = false
        } else {
            autoSkipProfileSelection = true
            gateScreen = AppGateScreen.ProfileSelection.name
        }
    }

    LaunchedEffect(authState, networkStatusUiState.condition, profileState.profiles) {
        val cachedProfiles = profileState.profiles
        val access = profilesWorkflow.reconcile(
            auth = authState,
            network = networkStatusUiState.condition,
            hasProfiles = cachedProfiles.isNotEmpty(),
            showingSignIn = gateScreen == AppGateScreen.Auth.name,
            enterCached = { enterProfileGate(cachedProfiles, syncOnEnter = false) },
        )
        when (access) {
            ProfileAccess.Loading -> gateScreen = AppGateScreen.Loading.name
            ProfileAccess.SignIn -> {
                profileSelectionLoading = false
                gateScreen = AppGateScreen.Auth.name
            }
            ProfileAccess.Cached -> Unit
            ProfileAccess.Authenticated -> {
                if (gateScreen == AppGateScreen.Loading.name || gateScreen == AppGateScreen.Auth.name) {
                    enterProfileGate(ProfileRepository.state.value.profiles, syncOnEnter = true)
                }
            }
        }
    }

    LaunchedEffect((authState as? AuthState.Authenticated)?.userId) {
        val authenticatedState = authState as? AuthState.Authenticated ?: return@LaunchedEffect
        profilesWorkflow.refresh(authenticatedState.userId)
    }

    LaunchedEffect(
        gateScreen,
        autoSkipProfileSelection,
        profileState.profiles,
        profileState.hasEverSelectedProfile,
        profileState.rememberLastProfileEnabled,
        profileState.activeProfile?.profileIndex,
        profileState.activeProfile?.pinEnabled,
    ) {
        if (
            autoSkipProfileSelection &&
            gateScreen == AppGateScreen.ProfileSelection.name
        ) {
            enterProfileGate(profileState.profiles, syncOnEnter = true, initial = false)
        }
    }

    val launchScreenVisible = introPending || when (gateScreen) {
        AppGateScreen.Loading.name, AppGateScreen.ProfileSelection.name -> true
        AppGateScreen.Main.name -> profileSelectionLoading || !mainContentReady
        else -> false
    }
    val launchScreenState = remember {
        MutableTransitionState(launchScreenVisible)
    }
    launchScreenState.targetState = launchScreenVisible
    var launchScreenShowsProfiles by remember { mutableStateOf(false) }
    if (launchScreenVisible) {
        launchScreenShowsProfiles =
            !introPending && gateScreen == AppGateScreen.ProfileSelection.name && !profileSelectionLoading
    }

    val showAuth = gateScreen == AppGateScreen.Auth.name
    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = if (introPending && showAuth) AppGateScreen.Loading.name else gateScreen,
            label = "app_gate",
            transitionSpec = {
                val enter = if (!motionEnabled || targetState == AppGateScreen.Main.name) {
                    EnterTransition.None
                } else {
                    fadeIn(tween(400)) + scaleIn(tween(400), initialScale = 0.94f)
                }
                enter.togetherWith(fadeOut(tween(if (motionEnabled) 250 else 0)))
            },
        ) { currentGate ->
            when (currentGate) {
                AppGateScreen.Loading.name,
                AppGateScreen.ProfileSelection.name,
                -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.nuvio.colors.background),
                    )
                }
                AppGateScreen.Auth.name -> {
                    AuthScreen(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.nuvio.colors.background)
                            .padding(LocalVerticalBarPadding.current),
                    )
                }
                AppGateScreen.ProfileEdit.name -> {
                    PlatformBackHandler(enabled = gateScreen == AppGateScreen.ProfileEdit.name) {
                        gateScreen = AppGateScreen.ProfileSelection.name
                    }
                    ProfileEditScreen(
                        profile = editingProfile,
                        onBack = { gateScreen = AppGateScreen.ProfileSelection.name },
                        onSaved = { gateScreen = AppGateScreen.ProfileSelection.name },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                AppGateScreen.Main.name -> {
                    DisposableEffect(Unit) {
                        onDispose { mainContentReady = false }
                    }
                    MainAppContent(
                        onRootContentReady = { ready ->
                            mainContentReady = ready
                            if (ready) {
                                profileSelectionLoading = false
                            }
                        },
                        onSwitchProfile = {
                            autoSkipProfileSelection = false
                            profileSelectionLoading = false
                            gateScreen = AppGateScreen.ProfileSelection.name
                        },
                    )
                }
            }
        }

        androidx.compose.animation.AnimatedVisibility(
            visibleState = launchScreenState,
            enter = if (!motionEnabled) {
                EnterTransition.None
            } else {
                fadeIn(tween(400))
            },
            exit = fadeOut(
                tween(if (!motionEnabled) 0 else if (showAuth) NuvioTokens.Motion.fastMillis else NuvioTokens.Motion.slowMillis),
            ),
            modifier = Modifier
                .fillMaxSize()
                .zIndex(NuvioTokens.Z.dialog),
        ) {
            if (gateScreen == AppGateScreen.ProfileSelection.name || profileSelectionLoading) {
                // The picker is a Compose-owned screen: keep the spatial engine out of it so its
                // selection never activates items on the main content hidden underneath the gate.
                DisposableEffect(Unit) {
                    ControllerFocusEngine.deferNavigationToCompose = true
                    ControllerFocusEngine.clearFocus()
                    val previousContext = ControllerManager.screenContext.value
                    ControllerManager.updateScreenContext(
                        ControllerScreenContext(
                            screenType = ControllerScreenType.ProfileSelection,
                            canNavigateBack = !autoSkipProfileSelection,
                            selectLabel = "Select",
                            backLabel = if (!autoSkipProfileSelection) "Back" else "Home",
                        ),
                    )
                    onDispose {
                        ControllerFocusEngine.deferNavigationToCompose = false
                        ControllerManager.updateScreenContext(previousContext)
                    }
                }
            }
            LaunchScreen(
                profile = switchingProfile
                    ?: pendingProfileIndex
                        ?.let { index -> profileState.profiles.firstOrNull { it.profileIndex == index } }
                    ?: profileState.activeProfile
                    ?: profileState.profiles.firstOrNull(),
                backdropVisible = !introPending && !showAuth && gateScreen != AppGateScreen.Loading.name,
                backdropColor = hoveredProfileColor,
                showProfiles = launchScreenShowsProfiles,
                playIntro = introPending,
                onIntroFinished = { introPending = false },
                onLoadingShown = ::completeProfileSelection,
                modifier = Modifier.fillMaxSize(),
            ) {
                val onBack: (() -> Unit)? = if (!autoSkipProfileSelection) {
                    {
                        gateScreen = AppGateScreen.Main.name
                    }
                } else {
                    null
                }
                PlatformBackHandler(
                    enabled = gateScreen == AppGateScreen.ProfileSelection.name && !profileSelectionLoading,
                ) {
                    onBack?.invoke()
                }
                ProfileSelectionScreen(
                    onProfileSelected = { profile ->
                        if (
                            !profileSelectionLoading &&
                            (autoSkipProfileSelection || profile.profileIndex != ProfileRepository.state.value.activeProfile?.profileIndex)
                        ) {
                            profileSelectionLoading = true
                            startupUnlockProfileIndex = null
                            startProfileSelection(profile.profileIndex)
                        }
                    },
                    onEditProfile = { profile ->
                        editingProfile = profile
                        gateScreen = AppGateScreen.ProfileEdit.name
                    },
                    onAddProfile = {
                        editingProfile = null
                        gateScreen = AppGateScreen.ProfileEdit.name
                    },
                    startupUnlockProfileIndex = startupUnlockProfileIndex,
                    interactionEnabled = !profileSelectionLoading,
                    onBack = onBack,
                    activeProfileIndex = if (autoSkipProfileSelection) null else profileState.activeProfile?.profileIndex,
                    onHoverColorChange = { hoveredProfileColor = it },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
