package com.pambilabs.feature.explore

import androidx.annotation.StringRes

/** Something Pambi can do. [prompt] is what gets prefilled in the chat when the user taps it. */
data class Capability(
    @StringRes val title: Int,
    @StringRes val description: Int,
    @StringRes val prompt: Int,
    val isAvailable: Boolean,
)

data class CapabilityGroup(
    @StringRes val title: Int,
    val items: List<Capability>,
)

internal val CAPABILITY_GROUPS =
    listOf(
        CapabilityGroup(
            title = R.string.explore_group_food,
            items =
                listOf(
                    Capability(
                        R.string.explore_food_title,
                        R.string.explore_food_description,
                        R.string.explore_food_prompt,
                        isAvailable = true,
                    ),
                    Capability(
                        R.string.explore_groceries_title,
                        R.string.explore_groceries_description,
                        R.string.explore_groceries_prompt,
                        isAvailable = false,
                    ),
                ),
        ),
        CapabilityGroup(
            title = R.string.explore_group_travel,
            items =
                listOf(
                    Capability(
                        R.string.explore_bus_title,
                        R.string.explore_bus_description,
                        R.string.explore_bus_prompt,
                        isAvailable = true,
                    ),
                    Capability(
                        R.string.explore_cab_title,
                        R.string.explore_cab_description,
                        R.string.explore_cab_prompt,
                        isAvailable = true,
                    ),
                    Capability(
                        R.string.explore_train_title,
                        R.string.explore_train_description,
                        R.string.explore_train_prompt,
                        isAvailable = false,
                    ),
                ),
        ),
    )
