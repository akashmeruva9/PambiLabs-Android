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
import com.pambilabs.feature.approval.ApprovalDestination
import com.pambilabs.feature.approval.ApprovalRoute
import com.pambilabs.feature.approval.SimpleApprovalDestination
import com.pambilabs.feature.approval.SimpleApprovalRoute
import com.pambilabs.feature.chat.ChatDestination
import com.pambilabs.feature.chat.ChatHistoryDrawer
import com.pambilabs.feature.chat.ChatRoute
import com.pambilabs.feature.chat.ReviewDestination
import com.pambilabs.feature.chat.ReviewRoute
import com.pambilabs.feature.chat.SecretBoxHost
import com.pambilabs.feature.explore.ExploreDestination
import com.pambilabs.feature.explore.ExploreRoute
import com.pambilabs.feature.family.AddParentDestination
import com.pambilabs.feature.family.FamilyDestination
import com.pambilabs.feature.family.HelpTaskDestination
import com.pambilabs.feature.family.LinkSetupDestination
import com.pambilabs.feature.family.ParentDetailDestination
import com.pambilabs.feature.family.SimpleHomeDestination
import com.pambilabs.feature.family.SuggestionDestination
import com.pambilabs.feature.family.WhoHelpsMeDestination
import com.pambilabs.feature.family.helper.AddParentRoute
import com.pambilabs.feature.family.helper.FamilyHubActions
import com.pambilabs.feature.family.helper.FamilyHubRoute
import com.pambilabs.feature.family.helper.HelpTaskRoute
import com.pambilabs.feature.family.helper.ParentDetailRoute
import com.pambilabs.feature.family.link.LinkSetupRoute
import com.pambilabs.feature.family.owner.SuggestionRoute
import com.pambilabs.feature.family.owner.WhoHelpsMeRoute
import com.pambilabs.feature.family.simple.SimpleHomeActions
import com.pambilabs.feature.family.simple.SimpleHomeRoute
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
import com.pambilabs.feature.settings.SavedAddressesDestination
import com.pambilabs.feature.settings.SavedAddressesRoute
import com.pambilabs.feature.settings.SettingsDestination
import com.pambilabs.feature.settings.SettingsRoute
import com.pambilabs.feature.task.TaskDestination
import com.pambilabs.feature.task.TaskRoute
import com.pambilabs.feature.vault.VaultDestination
import com.pambilabs.feature.vault.VaultRoute
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PambiNavHost(
    startsOnboarded: Boolean,
    startsSimple: Boolean = false,
    simpleMode: Boolean = false,
    navBarViewModel: NavBarViewModel = hiltViewModel(),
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
    // Simple mode has no tabs: one home screen, with plain Back buttons everywhere else.
    val showBottomBar = isOnTopLevel && !WindowInsets.isImeVisible && !simpleMode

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

    ModalNavigationDrawer(
        drawerState = drawerState,
        // The menu belongs to the main app; it is not reachable while signing up.
        gesturesEnabled = isOnTopLevel && !simpleMode,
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
                startDestination =
                    when {
                        !startsOnboarded -> LanguageDestination
                        startsSimple -> SimpleHomeDestination
                        else -> ChatDestination(firstChatId)
                    },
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
                    )
                }
                composable<VaultDestination> { VaultRoute() }
                composable<SettingsDestination> {
                    SettingsRoute(
                        onOpenAddresses = { navController.navigate(SavedAddressesDestination) },
                        onOpenFamily = { navController.navigate(FamilyDestination) },
                        onBack = if (simpleMode) ({ navController.popBackStack() }) else null,
                    )
                }
                familyGraph(navController, openChat = { navController.navigate(ChatDestination(it)) })
                composable<SimpleApprovalDestination> {
                    SimpleApprovalRoute(
                        onApproved = { navController.popBackStack() },
                        onBack = { navController.popBackStack() },
                    )
                }
                composable<SavedAddressesDestination> {
                    SavedAddressesRoute(onBack = { navController.popBackStack() })
                }
            }
        }
    }
    // A code or login a task waits for is entered in a secure box over whatever screen is open.
    SecretBoxHost()

    // Simple mode switched on or off in Settings: move to that home, with nothing behind it.
    var shownSimple by rememberSaveable { mutableStateOf(simpleMode) }
    val onboarding = currentDestination?.let { d -> OnboardingRoutes.any { d.hasRoute(it) } } ?: !startsOnboarded
    LaunchedEffect(simpleMode) {
        if (simpleMode == shownSimple) return@LaunchedEffect
        shownSimple = simpleMode
        if (onboarding) return@LaunchedEffect
        val home: Any = if (simpleMode) SimpleHomeDestination else ChatDestination(newChatId())
        navController.navigate(home) { popUpTo(navController.graph.id) { inclusive = true } }
    }
}

private val OnboardingRoutes =
    listOf(
        LanguageDestination::class,
        PhoneDestination::class,
        OtpDestination::class,
        NameDestination::class,
        ConsentDestination::class,
    )

/** Family mode: the simple home and the screens both sides of a family link use. */
private fun androidx.navigation.NavGraphBuilder.familyGraph(
    navController: NavHostController,
    openChat: (String) -> Unit,
) {
    val back: () -> Unit = { navController.popBackStack() }
    composable<SimpleHomeDestination> {
        SimpleHomeRoute(
            actions =
                SimpleHomeActions(
                    onOpenApproval = { navController.navigate(SimpleApprovalDestination(it)) },
                    onOpenChat = openChat,
                    onOpenSettings = { navController.navigate(SettingsDestination) },
                    onOpenWhoHelpsMe = { navController.navigate(WhoHelpsMeDestination) },
                    onAddHelper = { navController.navigate(LinkSetupDestination()) },
                    onOpenSuggestions = { navController.navigate(SuggestionDestination) },
                ),
        )
    }
    composable<FamilyDestination> {
        FamilyHubRoute(
            actions =
                FamilyHubActions(
                    onOpenParent = { navController.navigate(ParentDetailDestination(it)) },
                    onAddParent = { navController.navigate(AddParentDestination) },
                    onOpenWhoHelpsMe = { navController.navigate(WhoHelpsMeDestination) },
                    onLinkHelper = { navController.navigate(LinkSetupDestination()) },
                    onBack = back,
                ),
        )
    }
    composable<AddParentDestination> {
        AddParentRoute(
            onDone = back,
            onOpenParent = { id ->
                navController.navigate(
                    ParentDetailDestination(id),
                ) { popUpTo<AddParentDestination> { inclusive = true } }
            },
            onBack = back,
        )
    }
    composable<ParentDetailDestination> {
        ParentDetailRoute(
            onOpenTask = { linkId, taskId -> navController.navigate(HelpTaskDestination(linkId, taskId)) },
            onLeft = back,
            onBack = back,
        )
    }
    composable<HelpTaskDestination> { HelpTaskRoute(onBack = back) }
    composable<LinkSetupDestination> { LinkSetupRoute(onFinished = back, onBack = back) }
    composable<WhoHelpsMeDestination> {
        WhoHelpsMeRoute(onAddHelper = { navController.navigate(LinkSetupDestination()) }, onBack = back)
    }
    composable<SuggestionDestination> { SuggestionRoute(onOpenChat = openChat, onBack = back) }
}

private fun NavHostController.navigateToTab(tab: TopLevelDestination) {
    navigate(tab.route) {
        // The chat is home. Tabs never pile up, and each tab keeps its own state when you come back.
        popUpTo<ChatDestination> { saveState = true }
        launchSingleTop = true
        restoreState = true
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
