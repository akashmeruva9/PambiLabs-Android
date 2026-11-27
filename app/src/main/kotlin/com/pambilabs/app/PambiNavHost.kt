package com.pambilabs.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.pambilabs.core.designsystem.PambiNavItem
import com.pambilabs.core.designsystem.PambiNavigationBar
import com.pambilabs.core.emergency.EmergencyHost
import com.pambilabs.feature.approval.ApprovalDestination
import com.pambilabs.feature.approval.ApprovalRoute
import com.pambilabs.feature.bubble.settings.BubbleSettingsDestination
import com.pambilabs.feature.bubble.settings.BubbleSettingsRoute
import com.pambilabs.feature.chat.ChatDestination
import com.pambilabs.feature.chat.ChatHistoryDrawer
import com.pambilabs.feature.chat.ChatRoute
import com.pambilabs.feature.chat.ReviewDestination
import com.pambilabs.feature.chat.ReviewRoute
import com.pambilabs.feature.chat.SecretBoxHost
import com.pambilabs.feature.explore.ExploreDestination
import com.pambilabs.feature.explore.ExploreRoute
import com.pambilabs.feature.health.HealthDestination
import com.pambilabs.feature.health.HealthEntry
import com.pambilabs.feature.health.HealthHomeRoute
import com.pambilabs.feature.health.MedicineScheduleDestination
import com.pambilabs.feature.health.MedicineScheduleRoute
import com.pambilabs.feature.health.PrescriptionDestination
import com.pambilabs.feature.health.PrescriptionRoute
import com.pambilabs.feature.onboarding.ConsentDestination
import com.pambilabs.feature.onboarding.ConsentRoute
import com.pambilabs.feature.onboarding.LanguageDestination
import com.pambilabs.feature.onboarding.LanguageRoute
import com.pambilabs.feature.onboarding.NameDestination
import com.pambilabs.feature.onboarding.NameRoute
import com.pambilabs.feature.onboarding.OtpDestination
import com.pambilabs.feature.onboarding.OtpRoute
import com.pambilabs.feature.onboarding.PhoneDestination
import com.pambilabs.feature.onboarding.PhoneRoute
import com.pambilabs.feature.scam.ScamDestination
import com.pambilabs.feature.scam.ScamRoute
import com.pambilabs.feature.settings.SavedAddressesDestination
import com.pambilabs.feature.settings.SavedAddressesRoute
import com.pambilabs.feature.settings.SettingsDestination
import com.pambilabs.feature.settings.SettingsRoute
import com.pambilabs.feature.task.TaskDestination
import com.pambilabs.feature.task.TaskRoute
import com.pambilabs.feature.vault.BillsDestination
import com.pambilabs.feature.vault.BillsRoute
import com.pambilabs.feature.vault.VaultDestination
import com.pambilabs.feature.vault.VaultRoute
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PambiNavHost(
    startsOnboarded: Boolean,
    link: AppLink? = null,
    onLinkHandled: () -> Unit = {},
    requestedChatId: String? = null,
    onChatOpened: () -> Unit = {},
    navBarViewModel: NavBarViewModel = hiltViewModel(),
    shareViewModel: ShareViewModel = hiltViewModel(),
) {
    val navController = rememberNavController()
    val navBar by navBarViewModel.state.collectAsStateWithLifecycle()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isOnTopLevel =
        TopLevelDestination.entries.any { tab ->
            currentDestination?.hierarchy?.any { it.hasRoute(tab.routeClass) } == true
        }
    // Bottom bar only in the main app, and out of the way while the keyboard is open (the chat needs the room).
    val showBottomBar = isOnTopLevel && !WindowInsets.isImeVisible

    // Opening the app starts a fresh chat, as ChatGPT does; nothing is saved until the first message is sent.
    val firstChatId = rememberSaveable { newChatId() }
    val openChatId =
        backStackEntry?.takeIf { it.destination.hasRoute<ChatDestination>() }?.toRoute<ChatDestination>()?.chatId
    var lastChatId by rememberSaveable { mutableStateOf(firstChatId) }
    LaunchedEffect(openChatId) { if (openChatId != null) lastChatId = openChatId }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    // Back closes the menu first; without this it left the app while the menu was open.
    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }
    val openChat: (String, String?) -> Unit = { id, prompt ->
        navController.navigate(ChatDestination(id, prompt)) {
            // One chat on screen at a time, always at the bottom of the stack: the other tabs sit on top of it.
            popUpTo<ChatDestination> { inclusive = true }
            launchSingleTop = true
        }
    }

    // Links and shares wait until the user is past sign-up; then they open the right place.
    val inMainApp = backStackEntry?.destination?.let { d -> ONBOARDING.none { d.hasRoute(it) } } == true
    val shareLabel = stringResource(R.string.share_file_label)
    LaunchedEffect(link, inMainApp) {
        val pending = link ?: return@LaunchedEffect
        if (!inMainApp) return@LaunchedEffect
        when (pending) {
            is AppLink.Connections -> navController.navigateToTab(TopLevelDestination.Vault)
            is AppLink.SharedText -> shareViewModel.onTextShared(pending.text)
            is AppLink.SharedFile -> shareViewModel.onFileShared(pending.uri, shareLabel)
            AppLink.SharedUnsupported -> shareViewModel.onUnsupportedShared()
        }
        onLinkHandled()
    }
    // A share opens a new chat with the question typed in: the user reads it and sends it with one tap.
    val share by shareViewModel.uiState.collectAsStateWithLifecycle()
    val sharePrompt =
        when (val p = share.prompt) {
            is SharePrompt.Text -> stringResource(R.string.share_ask_text, p.text)
            is SharePrompt.File -> stringResource(R.string.share_ask_file, p.label)
            null -> null
        }
    LaunchedEffect(sharePrompt) {
        if (sharePrompt != null) {
            openChat(newChatId(), sharePrompt)
            shareViewModel.onPromptOpened()
        }
    }
    // A chat opened from outside the main screen: the bubble's "Do this for me" started work there.
    LaunchedEffect(requestedChatId, startsOnboarded) {
        if (requestedChatId != null && startsOnboarded && valid(requestedChatId)) {
            openChat(requestedChatId, null)
            onChatOpened()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        // The menu belongs to the main app; it is not reachable while signing up.
        gesturesEnabled = isOnTopLevel,
        drawerContent = {
            ModalDrawerSheet {
                ChatHistoryDrawer(
                    selectedChatId = openChatId,
                    onNewChat = {
                        scope.launch { drawerState.close() }
                        openChat(newChatId(), null)
                    },
                    onOpenChat = {
                        scope.launch { drawerState.close() }
                        openChat(it, null)
                    },
                    onOpenHealth = {
                        scope.launch { drawerState.close() }
                        navController.navigate(HealthDestination()) { launchSingleTop = true }
                    },
                )
            }
        },
    ) {
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (showBottomBar) {
                    val tabs = TopLevelDestination.entries
                    val needsYou = stringResource(R.string.nav_needs_you)
                    PambiNavigationBar(
                        items =
                            tabs.map { tab ->
                                PambiNavItem(
                                    label = stringResource(tab.label),
                                    icon = tab.icon,
                                    selectedIcon = tab.selectedIcon,
                                    needsYou =
                                        needsYou.takeIf {
                                            tab == TopLevelDestination.Chat && navBar.chatNeedsYou
                                        },
                                )
                            },
                        selectedIndex =
                            tabs.indexOfFirst { tab ->
                                currentDestination?.hierarchy?.any { it.hasRoute(tab.routeClass) } == true
                            },
                        onSelect = { index ->
                            val tab = tabs[index]
                            if (tab == TopLevelDestination.Chat) {
                                openChat(lastChatId, null)
                            } else {
                                navController.navigateToTab(tab)
                            }
                        },
                    )
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = if (startsOnboarded) ChatDestination(firstChatId) else LanguageDestination,
                modifier = Modifier.padding(innerPadding),
            ) {
                onboardingGraph(navController)
                composable<ChatDestination> {
                    ChatRoute(
                        onMenu = { scope.launch { drawerState.open() } },
                        onNewChat = { openChat(newChatId(), null) },
                        onOpenTask = { navController.navigate(TaskDestination(it)) },
                        onOpenReview = { navController.navigate(ReviewDestination(it)) },
                    )
                }
                composable<ReviewDestination> {
                    ReviewRoute(onClose = { navController.popBackStack() })
                }
                composable<TaskDestination> {
                    TaskRoute(
                        onBack = { navController.popBackStack() },
                        onReviewApproval = { navController.navigate(ApprovalDestination(it)) },
                    )
                }
                composable<ApprovalDestination> {
                    ApprovalRoute(
                        onApproved = { navController.popBackStack() },
                        onBack = { navController.popBackStack() },
                    )
                }
                composable<ExploreDestination> {
                    ExploreRoute(
                        // Open a new chat with the prompt typed in; the user decides whether to send it.
                        onTry = { prompt -> openChat(newChatId(), prompt) },
                        // A routine's runs and replies live in its own chat.
                        onOpenChat = { chatId -> openChat(chatId, null) },
                        onCheckScam = { navController.navigate(ScamDestination) },
                        onOpenHealth = { entry -> navController.navigate(HealthDestination(entry)) },
                    )
                }
                healthGraph(navController, openChat)
                composable<ScamDestination> {
                    ScamRoute(
                        onBack = { navController.popBackStack() },
                        // A call is described in a new chat, by voice or text; the agent checks it there.
                        onOpenChat = { openChat(newChatId(), null) },
                    )
                }
                composable<VaultDestination> {
                    VaultRoute(onOpenBills = { navController.navigate(BillsDestination) })
                }
                composable<BillsDestination> {
                    BillsRoute(onBack = { navController.popBackStack() })
                }
                composable<SettingsDestination> {
                    SettingsRoute(
                        onOpenAddresses = { navController.navigate(SavedAddressesDestination) },
                        onOpenBubble = { navController.navigate(BubbleSettingsDestination) },
                    )
                }
                composable<BubbleSettingsDestination> {
                    BubbleSettingsRoute(onBack = { navController.popBackStack() })
                }
                composable<SavedAddressesDestination> {
                    SavedAddressesRoute(onBack = { navController.popBackStack() })
                }
            }
        }
    }
    // A code or login a task waits for is entered in a secure box over whatever screen is open.
    SecretBoxHost()
    ShareStatus(share, onCancel = shareViewModel::onCancel, onErrorShown = shareViewModel::onErrorShown)
    // The emergency card shows over everything, raised on the phone (typed words, the Health page) or by a reply.
    EmergencyHost()
}

/** The sign-up screens: links and shares wait until the user is past them. */
private val ONBOARDING =
    listOf(
        LanguageDestination::class,
        PhoneDestination::class,
        OtpDestination::class,
        NameDestination::class,
        ConsentDestination::class,
    )

private fun NavHostController.navigateToTab(tab: TopLevelDestination) {
    navigate(tab.route) {
        // The chat is home. Tabs never pile up, and each tab keeps its own state when you come back.
        popUpTo<ChatDestination> { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** Prescriptions, medicine reminders and the emergency card. Reached from Explore and the chat menu. */
private fun androidx.navigation.NavGraphBuilder.healthGraph(
    navController: NavHostController,
    openChat: (String, String?) -> Unit,
) {
    composable<HealthDestination> {
        HealthHomeRoute(
            onBack = { navController.popBackStack() },
            onOpenPrescription = { navController.navigate(PrescriptionDestination(it)) },
            onOpenSchedule = { navController.navigate(MedicineScheduleDestination()) },
        )
    }
    composable<PrescriptionDestination> {
        PrescriptionRoute(
            onBack = { navController.popBackStack() },
            onRetake = {
                navController.navigate(HealthDestination(HealthEntry.CAMERA)) {
                    popUpTo<HealthDestination> { inclusive = true }
                }
            },
            onSetReminders = { navController.navigate(MedicineScheduleDestination(it)) },
            // The reorder request was sent in a new chat: show it there.
            onOpenChat = { chatId -> openChat(chatId, null) },
        )
    }
    composable<MedicineScheduleDestination> {
        MedicineScheduleRoute(onBack = { navController.popBackStack() })
    }
}

private fun androidx.navigation.NavGraphBuilder.onboardingGraph(navController: NavHostController) {
    composable<LanguageDestination> {
        LanguageRoute(onContinue = { navController.navigate(PhoneDestination) })
    }
    composable<PhoneDestination> {
        PhoneRoute(onCodeSent = { navController.navigate(it) })
    }
    composable<OtpDestination> {
        OtpRoute(
            onVerified = {
                // Verified: the code and phone screens must not be reachable with Back.
                navController.navigate(NameDestination) {
                    popUpTo<PhoneDestination> { inclusive = true }
                }
            },
        )
    }
    composable<NameDestination> {
        NameRoute(onSaved = { navController.navigate(ConsentDestination) })
    }
    composable<ConsentDestination> {
        ConsentRoute(
            onCompleted = {
                // Onboarding is finished for good: Back from the chat must leave the app, not re-enter sign-up.
                navController.navigate(ChatDestination(newChatId())) {
                    popUpTo<LanguageDestination> { inclusive = true }
                }
            },
        )
    }
}

/** A new chat's id: chosen here, so a chat starts at once, offline too. Letters, digits and dashes only. */
private fun newChatId(): String =
    java.util.UUID
        .randomUUID()
        .toString()

/** A chat id from outside is used only if it has the shape the app gives its own ids. */
private fun valid(chatId: String): Boolean = chatId.length in 1..40 && chatId.all { it.isLetterOrDigit() || it == '-' }
