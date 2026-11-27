package com.pambilabs.core.data.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * INTERIM hand-written client for the bills Pambi found in the user's mail or shared files (GET/PUT
 * /v1/me/bills). Same pattern as [ConnectionsApi] until the generated client covers it.
 */
internal interface BillsApi {
    /** [status] is "open" or "all". Soonest due first. */
    suspend fun bills(status: String): ApiResult<List<BillDto>>

    /** [status] is "paid", "dismissed" or "open" (undo). */
    suspend fun setBillStatus(
        idempotencyKey: String,
        id: String,
        status: String,
    ): ApiResult<BillDto>
}

// As with connections: everything but the id is optional, and enum-like values stay strings.

@Serializable
internal data class BillsDto(
    val bills: List<BillDto> = emptyList(),
)

@Serializable
internal data class BillDto(
    val id: String,
    val biller: String? = null,
    @SerialName("account_hint") val accountHint: String? = null,
    val amount: BillAmountDto? = null,
    @SerialName("due_date") val dueDate: String? = null,
    val period: String? = null,
    val source: String? = null,
    val status: String? = null,
    @SerialName("found_at") val foundAt: String? = null,
)

@Serializable
internal data class BillAmountDto(
    val paise: Long? = null,
    val display: String? = null,
)

@Serializable
internal data class BillStatusBody(
    val status: String,
)
