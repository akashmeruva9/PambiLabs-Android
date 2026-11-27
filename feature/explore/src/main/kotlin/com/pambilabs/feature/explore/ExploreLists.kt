package com.pambilabs.feature.explore

import com.pambilabs.core.data.routines.Routine
import com.pambilabs.core.data.routines.RoutineSchedule
import com.pambilabs.core.data.routines.RoutineStatus
import java.time.LocalDate

/** The sections the routines list is grouped into, in the order shown. */
internal enum class RoutineGroup { NeedsYou, Scheduled, Manual, Paused }

/** Where a routine is listed: waiting for the user first, then by how it runs. */
internal val Routine.group: RoutineGroup
    get() =
        when {
            lastStatus == RoutineStatus.NeedsYou -> RoutineGroup.NeedsYou
            !enabled -> RoutineGroup.Paused
            schedule == RoutineSchedule.Manual -> RoutineGroup.Manual
            else -> RoutineGroup.Scheduled
        }

internal val RoutineFilter.group: RoutineGroup?
    get() =
        when (this) {
            RoutineFilter.All -> null
            RoutineFilter.NeedsYou -> RoutineGroup.NeedsYou
            RoutineFilter.Scheduled -> RoutineGroup.Scheduled
            RoutineFilter.Manual -> RoutineGroup.Manual
            RoutineFilter.Paused -> RoutineGroup.Paused
        }

/** The search field shows only when there are more routines than fit on a screen. */
internal const val ROUTINE_SEARCH_MIN = 5

internal fun ExploreUiState.showsRoutineSearch(): Boolean = routines.size >= ROUTINE_SEARCH_MIN

/** How many routines each filter pill would show. */
internal fun ExploreUiState.routineCounts(): Map<RoutineFilter, Int> =
    RoutineFilter.entries.associateWith { f -> f.group?.let { g -> routines.count { it.group == g } } ?: routines.size }

/**
 * The routines on screen, grouped, after the filter and the search (by name or request, any case). The search
 * counts only while its field is shown, so a word typed before routines were deleted does not hide the rest.
 */
internal fun ExploreUiState.visibleRoutines(): List<Pair<RoutineGroup, List<Routine>>> {
    val q = if (showsRoutineSearch()) routineQuery.trim().lowercase() else ""
    val only = routineFilter.group
    val shown =
        routines.filter { r ->
            (only == null || r.group == only) &&
                (q.isEmpty() || q in r.title.lowercase() || q in r.prompt.lowercase())
        }
    return RoutineGroup.entries.mapNotNull { g ->
        shown.filter { it.group == g }.takeIf { it.isNotEmpty() }?.let {
            g to
                it
        }
    }
}

/** A section of the Discover tab: the new ones, or one category. */
internal sealed interface DiscoverSection {
    data object New : DiscoverSection

    data class Category(
        val category: WorkflowCategory,
    ) : DiscoverSection
}

/**
 * The Discover tab's sections. With no search and no category it starts with what is new, which is then not
 * repeated under its category. A search looks in each workflow's title, summary and category in the user's
 * language ([text] reads a string resource). Within a section, the ones Pambi can't do yet come last.
 */
internal fun discoverSections(
    today: LocalDate,
    category: WorkflowCategory?,
    query: String,
    text: (Int) -> String,
    catalogue: List<Workflow> = CATALOGUE,
): List<Pair<DiscoverSection, List<Workflow>>> {
    val q = query.trim().lowercase()
    val matches =
        catalogue.filter { w ->
            (category == null || w.category == category) &&
                (
                    q.isEmpty() ||
                        listOf(w.title, w.summary, w.category.label).any { q in text(it).lowercase() }
                )
        }
    val fresh =
        if (category == null && q.isEmpty()) {
            matches.filter { it.available && it.isNew(today) }.sortedByDescending { it.addedOn }
        } else {
            emptyList()
        }
    val rest = matches - fresh.toSet()
    val sections = mutableListOf<Pair<DiscoverSection, List<Workflow>>>()
    if (fresh.isNotEmpty()) sections += DiscoverSection.New to fresh
    WorkflowCategory.entries.forEach { c ->
        val inCategory = rest.filter { it.category == c }.sortedBy { !it.available }
        if (inCategory.isNotEmpty()) sections += DiscoverSection.Category(c) to inCategory
    }
    return sections
}
