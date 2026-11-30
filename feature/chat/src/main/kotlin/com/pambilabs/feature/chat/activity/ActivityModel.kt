package com.pambilabs.feature.chat.activity

import androidx.compose.runtime.Immutable
import com.pambilabs.core.data.chat.ChatAttachment
import com.pambilabs.core.data.chat.ChatMessage
import com.pambilabs.core.data.chat.GovForm
import com.pambilabs.core.data.chat.GovReceipt
import com.pambilabs.core.data.chat.MessageLink
import com.pambilabs.core.data.chat.PickRule
import com.pambilabs.core.data.chat.SendState
import com.pambilabs.core.data.chat.Sender
import com.pambilabs.core.data.chat.SkipReason
import com.pambilabs.core.data.chat.StepKind
import com.pambilabs.core.data.chat.StepStatus
import com.pambilabs.core.data.chat.TaskCard
import com.pambilabs.core.data.chat.TaskStatus
import com.pambilabs.core.data.chat.TaskStep
import com.pambilabs.core.data.chat.WaitingFor

/** Where a task is, as the chat shows it. */
enum class ActivityPhase {
    Working,
    NeedsYou,
    Done,
    Failed,
    Stopped,
    ;

    val isOver: Boolean get() = this == Done || this == Failed || this == Stopped
}

/** One place in a comparison: its price and time, or why it was skipped. */
@Immutable
data class OptionRow(
    val site: String,
    val price: String?,
    val etaMinutes: Int?,
    val picked: Boolean,
    /** Why it was picked; set on the picked row only. */
    val rule: PickRule? = null,
    /** Set when the place could not be used. */
    val skipped: SkipReason? = null,
)

/** A line of the timeline: one step, or a run of Pambi's notes folded into one line. */
@Immutable
sealed interface TimelineEntry {
    val key: Int

    @Immutable
    data class Step(
        val step: TaskStep,
    ) : TimelineEntry {
        override val key: Int get() = step.seq
    }

    /** Notes Pambi wrote one after another, oldest first. Shown as the latest, with the rest a tap away. */
    @Immutable
    data class Thoughts(
        val notes: List<String>,
        override val key: Int,
    ) : TimelineEntry
}

/** Everything the chat shows about one task's work, built from its steps. */
@Immutable
data class TaskActivity(
    val taskId: String,
    val phase: ActivityPhase,
    /**
     * The steps worth a line, oldest first, without [current] and the notes after it. A step from a newer backend
     * with nothing to show is left out.
     */
    val timeline: List<TimelineEntry>,
    /** The step happening now, shown large while Pambi works. */
    val current: TaskStep?,
    /** Pambi's latest note, when it came after [current]. */
    val currentThought: String?,
    val startedAtMillis: Long,
    /** When the last step happened, once the task is over. */
    val endedAtMillis: Long?,
    /** Steps, not counting Pambi's notes to itself. */
    val stepCount: Int,
    /** How many different places Pambi looked at. */
    val places: Int,
    /** Places side by side, when Pambi found at least two options; empty otherwise. */
    val comparison: List<OptionRow>,
    val waiting: WaitingFor?,
    /** A government form Pambi is filling by voice, as it stands now. */
    val form: GovForm? = null,
    /** The form's acknowledgement number, once checked on the portal. */
    val receipt: GovReceipt? = null,
)

/** A row of the conversation. [key] is stable, so the list keeps its place as things change. */
@Immutable
sealed interface ChatItem {
    val key: String

    @Immutable
    data class User(
        val id: String,
        val text: String,
        val spoken: Boolean,
        val sendState: SendState,
        val atMillis: Long,
        /** Documents sent with the message, shown on its bubble by name. */
        val attachments: List<ChatAttachment> = emptyList(),
    ) : ChatItem {
        override val key: String get() = id
    }

    @Immutable
    data class Pambi(
        val id: String,
        val text: String,
        val atMillis: Long,
        /** The mark is shown at the start of a run of Pambi's words, not on every one. */
        val showMark: Boolean,
        val link: MessageLink? = null,
        /** One-tap answers are offered only on the newest message: an old card must not answer a newer question. */
        val offerReplies: Boolean = false,
        /** How the task ended (or that it needs the user), on the task's last message. */
        val outcome: Outcome? = null,
        /** A task card from before tasks had steps: shown compact, tap for its screen. */
        val legacyTask: TaskCard? = null,
    ) : ChatItem {
        override val key: String get() = id
    }

    /** A family helper's reply to the user's request for help: their words, labelled with their name. */
    @Immutable
    data class Helper(
        val id: String,
        val name: String,
        val text: String,
        val atMillis: Long,
    ) : ChatItem {
        override val key: String get() = id
    }

    @Immutable
    data class Activity(
        val activity: TaskActivity,
        val expanded: Boolean,
        /** The message that carries the task's card: the task screen is opened by it. */
        val ownerId: String?,
    ) : ChatItem {
        override val key: String get() = "activity-${activity.taskId}"
    }

    /** A time shown between messages far apart. */
    @Immutable
    data class Time(
        val atMillis: Long,
    ) : ChatItem {
        override val key: String get() = "time-$atMillis"
    }

    /** Pambi has been asked and nothing is showing work yet. */
    @Immutable
    data object Typing : ChatItem {
        override val key: String get() = "typing"
    }
}

@Immutable
data class Outcome(
    val phase: ActivityPhase,
    /** Pambi is waiting for the user to approve a quote: the card opens the approval screen. */
    val needsApproval: Boolean,
    val ownerId: String?,
    /** What the user asked, to try again after a failure; null when unknown. */
    val retryText: String?,
)

/** The user tapped a block open or shut while the task was in [phase]: it holds until the phase changes. */
data class Toggle(
    val phase: ActivityPhase,
    val expanded: Boolean,
)

private const val VOICE_MARK = "🎤"
private const val TIME_GAP_MILLIS = 30 * 60 * 1000L

/** The backend shows back what it heard of a spoken message as "🎤 what was said". It is the user's own words. */
internal fun ChatMessage.isVoiceEcho(): Boolean = sender == Sender.Pambi && text.startsWith(VOICE_MARK)

internal fun ChatMessage.spokenText(): String = text.removePrefix(VOICE_MARK).trim()

/**
 * True when Pambi has been told and has not answered yet. A message still waiting to be sent (or failed) is not "being
 * worked on", so the dots would be a lie: it shows its own "waiting" or "retry" label instead.
 */
internal fun List<ChatMessage>.isAwaitingReply(): Boolean {
    // A family helper's words do not answer what the user asked Pambi.
    val last = lastOrNull { it.sender != Sender.Helper } ?: return false
    return last.isVoiceEcho() || (last.sender == Sender.User && last.sendState == SendState.Sent)
}

/**
 * Shut by default (owner's decision, 30 Nov 2026): the header already says the current step in one line. It opens
 * only when the user taps it, and that choice holds for the current phase.
 */
internal fun TaskActivity.isExpanded(toggle: Toggle?): Boolean =
    if (toggle != null && toggle.phase == phase) toggle.expanded else false

/**
 * Builds each task's activity from its steps. [cards] is what the task cards say about each backend task: a final
 * state there wins over steps that stopped arriving (the stream was closed when the task ended).
 */
internal fun buildActivities(
    steps: List<TaskStep>,
    cards: Map<String, TaskStatus> = emptyMap(),
): List<TaskActivity> =
    steps
        .groupBy { it.taskId }
        .map { (taskId, all) -> activityOf(taskId, latestBySeq(all), cards[taskId]) }
        .sortedBy { it.startedAtMillis }

/** One step per position: a step sent again replaces the earlier one (the later in the list wins). */
internal fun latestBySeq(steps: List<TaskStep>): List<TaskStep> =
    steps
        .associateBy { it.seq }
        .values
        .sortedBy { it.seq }

private fun activityOf(
    taskId: String,
    ordered: List<TaskStep>,
    card: TaskStatus?,
): TaskActivity {
    val visible = ordered.filter { it.isShown() }
    val work = ordered.filter { it.kind != StepKind.Thinking }
    val last = work.lastOrNull()
    val phase = phaseOf(last, card)
    val ended = if (phase.isOver) ordered.maxOfOrNull { it.atMillis } else null
    val currentIndex = if (phase.isOver) -1 else visible.indexOfLast { it.kind != StepKind.Thinking }
    val past = if (currentIndex >= 0) visible.subList(0, currentIndex) else visible
    val after = if (currentIndex >= 0) visible.subList(currentIndex + 1, visible.size) else emptyList()
    return TaskActivity(
        taskId = taskId,
        phase = phase,
        timeline = timelineOf(past),
        current = visible.getOrNull(currentIndex),
        currentThought = after.lastOrNull { it.kind == StepKind.Thinking }?.text,
        startedAtMillis = ordered.minOfOrNull { it.atMillis } ?: 0L,
        endedAtMillis = ended,
        stepCount = visible.count { it.kind != StepKind.Thinking && it.kind != StepKind.Done },
        places =
            ordered
                .filter { it.kind in SITE_KINDS }
                .mapNotNull { it.site }
                .distinct()
                .size,
        comparison = comparisonOf(ordered),
        waiting = if (phase == ActivityPhase.NeedsYou) last?.waiting else null,
        form = ordered.lastOrNull { it.kind == StepKind.Form }?.form,
        receipt = ordered.lastOrNull { it.kind == StepKind.Receipt }?.receipt,
    )
}

/** Runs of notes are folded into one line each; everything else is a line of its own. */
private fun timelineOf(steps: List<TaskStep>): List<TimelineEntry> {
    val entries = mutableListOf<TimelineEntry>()
    for (step in steps) {
        val previous = entries.lastOrNull()
        val note = step.text
        if (step.kind == StepKind.Thinking && note != null) {
            entries +=
                if (previous is TimelineEntry.Thoughts) {
                    entries.removeAt(entries.lastIndex)
                    previous.copy(notes = previous.notes + note)
                } else {
                    TimelineEntry.Thoughts(listOf(note), key = step.seq)
                }
        } else {
            entries += TimelineEntry.Step(step)
        }
    }
    return entries
}

private val SITE_KINDS = setOf(StepKind.Open, StepKind.Option, StepKind.Skip, StepKind.Decision)

/** A kind the app does not know is shown only when it at least names a place. The final "done" is in the header. */
private fun TaskStep.isShown(): Boolean =
    when (kind) {
        StepKind.Unknown -> site != null

        StepKind.Done -> false

        // Shown as cards of their own under the steps.
        StepKind.Form, StepKind.Receipt -> false

        StepKind.Thinking -> text != null

        else -> true
    }

private fun phaseOf(
    last: TaskStep?,
    card: TaskStatus?,
): ActivityPhase {
    val fromSteps =
        when {
            last == null -> ActivityPhase.Working

            last.kind == StepKind.Done -> ActivityPhase.Done

            // A step that failed on its own (a click that missed) is not the end: only a `failed` step is.
            last.kind == StepKind.Failed && last.reason == SkipReason.Cancelled -> ActivityPhase.Stopped

            last.kind == StepKind.Failed -> ActivityPhase.Failed

            last.kind == StepKind.Wait && last.status == StepStatus.Running -> ActivityPhase.NeedsYou

            else -> ActivityPhase.Working
        }
    val fromCard =
        when (card) {
            TaskStatus.Done -> ActivityPhase.Done
            TaskStatus.Failed -> ActivityPhase.Failed
            TaskStatus.Cancelled -> ActivityPhase.Stopped
            TaskStatus.NeedsYou -> ActivityPhase.NeedsYou
            else -> null
        }
    return when {
        fromSteps.isOver -> fromSteps
        fromCard != null && fromCard.isOver -> fromCard
        fromSteps == ActivityPhase.NeedsYou || fromCard == ActivityPhase.NeedsYou -> ActivityPhase.NeedsYou
        else -> fromSteps
    }
}

/**
 * The places side by side: each place's latest option, then the places that were skipped. The picked one comes first;
 * the rest go from the lowest price up. Shown when Pambi looked at two places or more and at least one gave a price, so
 * "one price, the others could not be opened" is still shown side by side instead of hiding the places it tried.
 */
private fun comparisonOf(ordered: List<TaskStep>): List<OptionRow> {
    val options = ordered.filter { it.kind == StepKind.Option && it.site != null }.associateBy { it.site!! }
    if (options.isEmpty()) return emptyList()
    val decision = ordered.lastOrNull { it.kind == StepKind.Decision && it.site != null }
    val rows =
        options.values
            .map {
                val picked = it.site == decision?.site
                OptionRow(
                    site = it.site!!,
                    price = it.price,
                    etaMinutes = it.etaMinutes,
                    picked = picked,
                    rule = if (picked) decision?.rule else null,
                )
            }.sortedWith(compareBy<OptionRow>({ !it.picked }, { priceValue(it.price) ?: Double.MAX_VALUE }))
    val skipped =
        ordered
            .filter { it.kind == StepKind.Skip && it.site != null && it.site !in options }
            .associateBy { it.site!! }
            .values
            .map { OptionRow(it.site!!, price = null, etaMinutes = null, picked = false, skipped = it.reason) }
    if (rows.size + skipped.size < 2) return emptyList()
    return rows + skipped
}

private val NUMBER = Regex("""\d[\d,]*(\.\d+)?""")

/** "₹1,299.50" is 1299.5; null when the text has no number. */
internal fun priceValue(price: String?): Double? =
    price
        ?.let { NUMBER.find(it)?.value }
        ?.replace(",", "")
        ?.toDoubleOrNull()

/**
 * The conversation as rows: each message, and each task's activity under what the user asked. The backend's
 * messages do not say which task they belong to, so a task's activity goes just before the first reply that was
 * matched to it, or else before the first reply from Pambi sent after the task started (replies and steps carry the
 * server's times, so they compare safely; the user's own messages carry the phone's). A task with no reply yet is
 * live: its activity goes at the end.
 */
internal fun buildChatItems(
    messages: List<ChatMessage>,
    steps: List<TaskStep>,
    toggles: Map<String, Toggle> = emptyMap(),
): List<ChatItem> {
    val owners = messages.filter { it.task != null && it.taskRef != null }.associateBy { it.taskRef!! }
    val cards = owners.mapValues { (_, m) -> m.task!!.status }
    val activities = buildActivities(steps, cards)
    val byId = activities.associateBy { it.taskId }

    // First pass: which activity goes before which message, and which task each of Pambi's replies belongs to.
    val before = HashMap<Int, MutableList<TaskActivity>>()
    val taskOf = arrayOfNulls<String>(messages.size)
    val placed = mutableSetOf<String>()
    var open: String? = null
    messages.forEachIndexed { index, message ->
        if (message.sender == Sender.User) {
            open = null
            return@forEachIndexed
        }
        // A helper's reply belongs to no task of Pambi's.
        if (message.sender == Sender.Helper) return@forEachIndexed
        val ref = message.taskRef?.takeIf { it in byId }
        activities
            .filter { it.taskId !in placed && (it.taskId == ref || it.startedAtMillis <= message.createdAtMillis) }
            .forEach {
                placed += it.taskId
                before.getOrPut(index) { mutableListOf() } += it
                open = it.taskId
            }
        if (!message.isVoiceEcho()) taskOf[index] = ref ?: open
    }
    val lastOfTask = HashMap<String, Int>()
    taskOf.forEachIndexed { index, task -> if (task != null) lastOfTask[task] = index }

    fun activityItem(activity: TaskActivity) =
        ChatItem.Activity(activity, activity.isExpanded(toggles[activity.taskId]), owners[activity.taskId]?.id)

    val items = ArrayList<ChatItem>(messages.size + activities.size + 2)
    var previousAt: Long? = null
    messages.forEachIndexed { index, message ->
        val gap = previousAt?.let { message.createdAtMillis - it }
        if (gap == null || gap > TIME_GAP_MILLIS) items += ChatItem.Time(message.createdAtMillis)
        previousAt = message.createdAtMillis
        before[index]?.forEach { items += activityItem(it) }
        val task = taskOf[index]
        val activity = task?.let { byId[it] }?.takeIf { lastOfTask[task] == index }
        items +=
            itemOf(
                message,
                index == messages.lastIndex,
                items.lastOrNull(),
                activity,
                task?.let(owners::get),
                task != null,
            )
    }
    activities.filter { it.taskId !in placed }.forEach { items += activityItem(it) }
    // The activity already shows that Pambi is at work: no dots as well.
    val working = activities.any { it.phase == ActivityPhase.Working }
    if (messages.isAwaitingReply() && !working) items += ChatItem.Typing
    return items
}

/** [activity] is set on the last of Pambi's replies for a task, which carries how the task ended. */
@Suppress("LongParameterList")
private fun itemOf(
    message: ChatMessage,
    newest: Boolean,
    previous: ChatItem?,
    activity: TaskActivity?,
    owner: ChatMessage?,
    inTask: Boolean,
): ChatItem {
    if (message.sender == Sender.Helper) {
        return ChatItem.Helper(message.id, message.senderName.orEmpty(), message.text, message.createdAtMillis)
    }
    if (message.sender == Sender.User || message.isVoiceEcho()) {
        val spoken = message.isVoiceEcho()
        return ChatItem.User(
            message.id,
            if (spoken) message.spokenText() else message.text,
            spoken,
            message.sendState,
            message.createdAtMillis,
            message.attachments,
        )
    }
    val outcome =
        activity?.takeIf { it.phase.isOver || it.phase == ActivityPhase.NeedsYou }?.let {
            Outcome(
                phase = it.phase,
                needsApproval = it.phase == ActivityPhase.NeedsYou && it.waiting == WaitingFor.Approval,
                ownerId = owner?.id,
                retryText = owner?.task?.title?.takeIf { t -> t.isNotBlank() },
            )
        }
    return ChatItem.Pambi(
        id = message.id,
        text = message.text,
        atMillis = message.createdAtMillis,
        showMark = previous !is ChatItem.Pambi && previous !is ChatItem.Activity,
        link = message.link,
        offerReplies = newest,
        outcome = outcome,
        // A card from before tasks had steps (or from a backend that sends none) stays as a compact row.
        legacyTask = if (inTask) null else message.task,
    )
}

/**
 * The tasks whose steps are worth fetching again when the chat opens: the most recent few that have no steps on the
 * phone, or whose steps stopped before the task was over (the app was closed while it ran).
 */
internal fun tasksToRefresh(
    messages: List<ChatMessage>,
    steps: List<TaskStep>,
    limit: Int = 5,
): List<String> {
    val byTask = steps.groupBy { it.taskId }
    return messages
        .mapNotNull { it.taskRef }
        .distinct()
        .takeLast(limit)
        .filter { task ->
            val known = byTask[task]
            known.isNullOrEmpty() || !activityOf(task, latestBySeq(known), card = null).phase.isOver
        }
}
