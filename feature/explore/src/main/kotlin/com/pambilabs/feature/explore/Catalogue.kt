package com.pambilabs.feature.explore

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import com.pambilabs.core.data.routines.RoutineSchedule
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/** The groups the catalogue is filtered by. */
enum class WorkflowCategory(
    @param:StringRes val label: Int,
) {
    Food(R.string.explore_cat_food),
    Groceries(R.string.explore_cat_groceries),
    Travel(R.string.explore_cat_travel),
    Shopping(R.string.explore_cat_shopping),
    Medicines(R.string.explore_cat_medicines),
    Health(R.string.explore_cat_health),
    Bills(R.string.explore_cat_bills),
    Government(R.string.explore_cat_government),
    Tickets(R.string.explore_cat_tickets),
    Everyday(R.string.explore_cat_everyday),
}

/**
 * Something Pambi can do. Only things Pambi can really attempt today in a browser are [available]; app-only
 * services are listed so the user knows, but can't be tried.
 */
internal data class Workflow(
    val id: String,
    val category: WorkflowCategory,
    val icon: ImageVector,
    @param:StringRes val title: Int,
    /** One line for the card. */
    @param:StringRes val summary: Int,
    /** What it does, for the details sheet. */
    @param:StringRes val details: Int,
    /** A request the user can send as it is. Null for one that is not available. */
    @param:StringRes val example: Int?,
    /** When it was added to the app; it is "New" for [NEW_FOR_DAYS] days. */
    val addedOn: LocalDate,
    val available: Boolean = true,
    /** The schedule a routine made from it starts with. */
    val routineHint: RoutineSchedule? = null,
    /**
     * Opens one of the app's own health screens instead of a chat (the health feature's entry name, passed to the
     * app's navigation). Health is handled on the phone first: consent, checking every line, the emergency card.
     */
    val opens: String? = null,
) {
    fun isNew(today: LocalDate): Boolean = !addedOn.isAfter(today) && addedOn.isAfter(today.minusDays(NEW_FOR_DAYS))

    /** The routines workflow explains routines; its main action is to make one. */
    val isRoutines: Boolean get() = id == ROUTINES_ID

    companion object {
        const val NEW_FOR_DAYS = 45L
        const val ROUTINES_ID = "routines"
    }
}

private val LAUNCH: LocalDate = LocalDate.of(2026, 9, 1)
private val EIGHT_AM: LocalTime = LocalTime.of(8, 0)
private val NINE_AM: LocalTime = LocalTime.of(9, 0)
private val CIVIC: LocalDate = LocalDate.of(2026, 11, 27)
private val HEALTH_ADDED: LocalDate = LocalDate.of(2026, 11, 27)

/** Government complaints by voice (docs/government.md in the backend, "Forms by voice"). */
private val VOICE_FORMS: LocalDate = LocalDate.of(2026, 11, 29)

/** Everything Pambi can do, in the order shown. New ones are also shown first, in the "New" strip. */
internal val CATALOGUE: List<Workflow> =
    listOf(
        Workflow(
            "order_food",
            WorkflowCategory.Food,
            ExploreIcons.Food,
            R.string.wf_order_food_title,
            R.string.wf_order_food_summary,
            R.string.wf_order_food_details,
            R.string.wf_order_food_example,
            LAUNCH,
        ),
        Workflow(
            "restaurant_site",
            WorkflowCategory.Food,
            ExploreIcons.Globe,
            R.string.wf_restaurant_site_title,
            R.string.wf_restaurant_site_summary,
            R.string.wf_restaurant_site_details,
            R.string.wf_restaurant_site_example,
            LocalDate.of(2026, 11, 20),
        ),
        Workflow(
            "compare_prices",
            WorkflowCategory.Groceries,
            ExploreIcons.Compare,
            R.string.wf_compare_title,
            R.string.wf_compare_summary,
            R.string.wf_compare_details,
            R.string.wf_compare_example,
            LocalDate.of(2026, 11, 24),
        ),
        Workflow(
            "groceries",
            WorkflowCategory.Groceries,
            ExploreIcons.Cart,
            R.string.wf_groceries_title,
            R.string.wf_groceries_summary,
            R.string.wf_groceries_details,
            R.string.wf_groceries_example,
            LAUNCH,
            routineHint = RoutineSchedule.Weekly(setOf(DayOfWeek.MONDAY), EIGHT_AM),
        ),
        Workflow(
            "bus",
            WorkflowCategory.Travel,
            ExploreIcons.Bus,
            R.string.wf_bus_title,
            R.string.wf_bus_summary,
            R.string.wf_bus_details,
            R.string.wf_bus_example,
            LAUNCH,
        ),
        Workflow(
            "train_check",
            WorkflowCategory.Travel,
            ExploreIcons.Train,
            R.string.wf_train_check_title,
            R.string.wf_train_check_summary,
            R.string.wf_train_check_details,
            R.string.wf_train_check_example,
            LAUNCH,
            routineHint = RoutineSchedule.Daily(NINE_AM),
        ),
        Workflow(
            "flight",
            WorkflowCategory.Travel,
            ExploreIcons.Flight,
            R.string.wf_flight_title,
            R.string.wf_flight_summary,
            R.string.wf_flight_details,
            R.string.wf_flight_example,
            LAUNCH,
        ),
        Workflow(
            "cab",
            WorkflowCategory.Travel,
            ExploreIcons.Car,
            R.string.wf_cab_title,
            R.string.wf_cab_summary,
            R.string.wf_cab_details,
            R.string.wf_cab_example,
            LAUNCH,
        ),
        Workflow(
            "stay",
            WorkflowCategory.Travel,
            ExploreIcons.Hotel,
            R.string.wf_stay_title,
            R.string.wf_stay_summary,
            R.string.wf_stay_details,
            R.string.wf_stay_example,
            LAUNCH,
        ),
        Workflow(
            "shopping",
            WorkflowCategory.Shopping,
            ExploreIcons.Bag,
            R.string.wf_shopping_title,
            R.string.wf_shopping_summary,
            R.string.wf_shopping_details,
            R.string.wf_shopping_example,
            LAUNCH,
        ),
        Workflow(
            "medicines",
            WorkflowCategory.Medicines,
            ExploreIcons.Pharmacy,
            R.string.wf_medicines_title,
            R.string.wf_medicines_summary,
            R.string.wf_medicines_details,
            R.string.wf_medicines_example,
            LAUNCH,
            routineHint = RoutineSchedule.Monthly(1, NINE_AM),
        ),
        Workflow(
            "read_prescription",
            WorkflowCategory.Health,
            ExploreIcons.Document,
            R.string.wf_read_prescription_title,
            R.string.wf_read_prescription_summary,
            R.string.wf_read_prescription_details,
            null,
            HEALTH_ADDED,
            opens = "add",
        ),
        Workflow(
            "medicine_reminders",
            WorkflowCategory.Health,
            ExploreIcons.Repeat,
            R.string.wf_medicine_reminders_title,
            R.string.wf_medicine_reminders_summary,
            R.string.wf_medicine_reminders_details,
            null,
            HEALTH_ADDED,
            opens = "schedule",
        ),
        Workflow(
            "reorder_medicines",
            WorkflowCategory.Health,
            ExploreIcons.Pharmacy,
            R.string.wf_reorder_medicines_title,
            R.string.wf_reorder_medicines_summary,
            R.string.wf_reorder_medicines_details,
            null,
            HEALTH_ADDED,
            opens = "reorder",
        ),
        Workflow(
            "emergency_help",
            WorkflowCategory.Health,
            ExploreIcons.Phone,
            R.string.wf_emergency_title,
            R.string.wf_emergency_summary,
            R.string.wf_emergency_details,
            null,
            HEALTH_ADDED,
            opens = "emergency",
        ),
        Workflow(
            "recharge",
            WorkflowCategory.Bills,
            ExploreIcons.Phone,
            R.string.wf_recharge_title,
            R.string.wf_recharge_summary,
            R.string.wf_recharge_details,
            R.string.wf_recharge_example,
            LAUNCH,
            routineHint = RoutineSchedule.Monthly(1, NINE_AM),
        ),
        Workflow(
            "bill",
            WorkflowCategory.Bills,
            ExploreIcons.Receipt,
            R.string.wf_bill_title,
            R.string.wf_bill_summary,
            R.string.wf_bill_details,
            R.string.wf_bill_example,
            LAUNCH,
            routineHint = RoutineSchedule.Monthly(5, NINE_AM),
        ),
        Workflow(
            "forms",
            WorkflowCategory.Government,
            ExploreIcons.Document,
            R.string.wf_forms_title,
            R.string.wf_forms_summary,
            R.string.wf_forms_details,
            R.string.wf_forms_example,
            LocalDate.of(2026, 11, 22),
        ),
        Workflow(
            "status",
            WorkflowCategory.Government,
            ExploreIcons.Government,
            R.string.wf_status_title,
            R.string.wf_status_summary,
            R.string.wf_status_details,
            R.string.wf_status_example,
            LAUNCH,
            routineHint = RoutineSchedule.Weekly(setOf(DayOfWeek.MONDAY), NINE_AM),
        ),
        // Civic services: Pambi drafts and fills, the user submits, pays or types their own Aadhaar number.
        Workflow(
            "grievance",
            WorkflowCategory.Government,
            ExploreIcons.Feedback,
            R.string.wf_grievance_title,
            R.string.wf_grievance_summary,
            R.string.wf_grievance_details,
            R.string.wf_grievance_example,
            CIVIC,
        ),
        Workflow(
            "consumer_complaint",
            WorkflowCategory.Government,
            ExploreIcons.Bag,
            R.string.wf_consumer_title,
            R.string.wf_consumer_summary,
            R.string.wf_consumer_details,
            R.string.wf_consumer_example,
            VOICE_FORMS,
        ),
        Workflow(
            "pan_aadhaar",
            WorkflowCategory.Government,
            ExploreIcons.Link,
            R.string.wf_pan_aadhaar_title,
            R.string.wf_pan_aadhaar_summary,
            R.string.wf_pan_aadhaar_details,
            R.string.wf_pan_aadhaar_example,
            CIVIC,
        ),
        Workflow(
            "passport",
            WorkflowCategory.Government,
            ExploreIcons.Flight,
            R.string.wf_passport_title,
            R.string.wf_passport_summary,
            R.string.wf_passport_details,
            R.string.wf_passport_example,
            CIVIC,
        ),
        Workflow(
            "movies",
            WorkflowCategory.Tickets,
            ExploreIcons.Ticket,
            R.string.wf_movies_title,
            R.string.wf_movies_summary,
            R.string.wf_movies_details,
            R.string.wf_movies_example,
            LAUNCH,
        ),
        Workflow(
            Workflow.ROUTINES_ID,
            WorkflowCategory.Everyday,
            ExploreIcons.Repeat,
            R.string.wf_routines_title,
            R.string.wf_routines_summary,
            R.string.wf_routines_details,
            R.string.wf_routines_example,
            LocalDate.of(2026, 11, 27),
            routineHint = RoutineSchedule.Weekly(setOf(DayOfWeek.MONDAY), EIGHT_AM),
        ),
        Workflow(
            "look_up",
            WorkflowCategory.Everyday,
            ExploreIcons.Search,
            R.string.wf_look_up_title,
            R.string.wf_look_up_summary,
            R.string.wf_look_up_details,
            R.string.wf_look_up_example,
            LAUNCH,
        ),
        // Not available yet: shown so the user knows, never offered to try.
        Workflow(
            "app_only_food",
            WorkflowCategory.Food,
            ExploreIcons.Food,
            R.string.wf_app_only_food_title,
            R.string.wf_app_only_food_summary,
            R.string.wf_app_only_food_details,
            null,
            LAUNCH,
            available = false,
        ),
        Workflow(
            "train_book",
            WorkflowCategory.Travel,
            ExploreIcons.Train,
            R.string.wf_train_book_title,
            R.string.wf_train_book_summary,
            R.string.wf_train_book_details,
            null,
            LAUNCH,
            available = false,
        ),
        Workflow(
            "bike_taxi",
            WorkflowCategory.Travel,
            ExploreIcons.Car,
            R.string.wf_bike_taxi_title,
            R.string.wf_bike_taxi_summary,
            R.string.wf_bike_taxi_details,
            null,
            LAUNCH,
            available = false,
        ),
    )

/** A ready-made routine offered on the empty state. */
internal data class RoutineExample(
    @param:StringRes val title: Int,
    @param:StringRes val prompt: Int,
    val schedule: RoutineSchedule,
)

internal val ROUTINE_EXAMPLES: List<RoutineExample> =
    listOf(
        RoutineExample(
            R.string.explore_example_milk_title,
            R.string.explore_example_milk_prompt,
            RoutineSchedule.Weekly(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), EIGHT_AM),
        ),
        RoutineExample(
            R.string.explore_example_recharge_title,
            R.string.explore_example_recharge_prompt,
            RoutineSchedule.Monthly(1, NINE_AM),
        ),
        RoutineExample(
            R.string.explore_example_train_title,
            R.string.explore_example_train_prompt,
            RoutineSchedule.Daily(NINE_AM),
        ),
    )
