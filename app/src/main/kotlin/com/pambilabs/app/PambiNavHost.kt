package com.pambilabs.app

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.pambilabs.feature.approval.ApprovalDestination
import com.pambilabs.feature.approval.ApprovalRoute
import com.pambilabs.feature.chat.ChatDestination
import com.pambilabs.feature.chat.ChatRoute
import com.pambilabs.feature.explore.ExploreDestination
import com.pambilabs.feature.explore.ExploreRoute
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
import com.pambilabs.feature.settings.SettingsDestination
import com.pambilabs.feature.settings.SettingsRoute
import com.pambilabs.feature.task.TaskDestination
import com.pambilabs.feature.task.TaskRoute
import com.pambilabs.feature.vault.VaultDestination
import com.pambilabs.feature.vault.VaultRoute

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PambiNavHost(startsOnboarded: Boolean) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isOnTopLevel =
        TopLevelDestination.entries.any { tab ->
            currentDestination?.hierarchy?.any { it.hasRoute(tab.routeClass) } == true
        }
    // Bottom bar only in the main app, and out of the way while the keyboard is open (the chat needs the room).
    val showBottomBar = isOnTopLevel && !WindowInsets.isImeVisible

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    TopLevelDestination.entries.forEach { tab ->
                        val selected = currentDestination?.hierarchy?.any { it.hasRoute(tab.routeClass) } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navController.navigateToTab(tab) },
                            icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                            label = { Text(stringResource(tab.label)) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = if (startsOnboarded) ChatDestination() else LanguageDestination,
            modifier = Modifier.padding(innerPadding),
        ) {
            onboardingGraph(navController)
            composable<ChatDestination> {
                ChatRoute(onOpenTask = { navController.navigate(TaskDestination(it)) })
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
                    onTry = { prompt ->
                        // Open the chat with the prompt typed in; the user decides whether to send it.
                        navController.navigate(ChatDestination(initialPrompt = prompt)) {
                            popUpTo<ChatDestination> { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                )
            }
            composable<VaultDestination> { VaultRoute() }
            composable<SettingsDestination> { SettingsRoute() }
        }
    }
}

private fun NavHostController.navigateToTab(tab: TopLevelDestination) {
    navigate(tab.route) {
        // Chat is home. Tabs never pile up, and each tab keeps its own state when you come back.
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
                navController.navigate(ChatDestination()) {
                    popUpTo<LanguageDestination> { inclusive = true }
                }
            },
        )
    }
}
