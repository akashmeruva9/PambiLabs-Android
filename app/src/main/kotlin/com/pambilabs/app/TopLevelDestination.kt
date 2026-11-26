package com.pambilabs.app

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.pambilabs.feature.chat.ChatDestination
import com.pambilabs.feature.explore.ExploreDestination
import com.pambilabs.feature.settings.SettingsDestination
import com.pambilabs.feature.vault.VaultDestination
import kotlin.reflect.KClass
import com.pambilabs.core.designsystem.R as DesignR

/** The four bottom-bar tabs. The chat is home: Back from any other tab returns to it. Its route is never navigated to as is; the chat tab reopens the chat the user was in. */
enum class TopLevelDestination(
    val route: Any,
    val routeClass: KClass<*>,
    @StringRes val label: Int,
    /** Outline icon, shown when the tab is not selected. */
    @DrawableRes val icon: Int,
    /** The filled version, shown when it is. */
    @DrawableRes val selectedIcon: Int,
) {
    Chat(
        ChatDestination(chatId = ""),
        ChatDestination::class,
        R.string.nav_chat,
        DesignR.drawable.ic_nav_chat,
        DesignR.drawable.ic_nav_chat_filled,
    ),
    Explore(
        ExploreDestination,
        ExploreDestination::class,
        R.string.nav_explore,
        DesignR.drawable.ic_nav_explore,
        DesignR.drawable.ic_nav_explore_filled,
    ),

    // Named Vault in code (its route and module); the user sees it as "Connections".
    Vault(
        VaultDestination,
        VaultDestination::class,
        R.string.nav_vault,
        DesignR.drawable.ic_nav_connections,
        DesignR.drawable.ic_nav_connections_filled,
    ),
    Settings(
        SettingsDestination,
        SettingsDestination::class,
        R.string.nav_settings,
        DesignR.drawable.ic_nav_settings,
        DesignR.drawable.ic_nav_settings_filled,
    ),
}
