package com.pambilabs.core.data.bills

import com.pambilabs.core.data.connections.BackendConnectionsRepository
import com.pambilabs.core.data.connections.ConnectionsError
import com.pambilabs.core.data.connections.ConnectionsResult
import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.BillDto
import com.pambilabs.core.data.network.BillsApi
import java.time.LocalDate
import java.time.format.DateTimeParseException
import javax.inject.Inject

internal class BackendBillsRepository
    @Inject
    constructor(
        private val api: BillsApi,
    ) : BillsRepository {
        override suspend fun bills(includeClosed: Boolean): ConnectionsResult<List<Bill>> =
            api.bills(if (includeClosed) "all" else "open").toResult { list -> list.map { it.toBill() } }

        override suspend fun setStatus(
            idempotencyKey: String,
            id: String,
            status: BillStatus,
        ): ConnectionsResult<Bill> {
            val value = statusValue(status) ?: return ConnectionsResult.Failure(ConnectionsError.Invalid)
            return api.setBillStatus(idempotencyKey, id, value).toResult { it.toBill() }
        }

        private fun <T, R> ApiResult<T>.toResult(transform: (T) -> R): ConnectionsResult<R> =
            when (this) {
                is ApiResult.Ok -> ConnectionsResult.Success(transform(value))
                is ApiResult.Failure -> ConnectionsResult.Failure(BackendConnectionsRepository.errorFor(status))
                ApiResult.Offline -> ConnectionsResult.Failure(ConnectionsError.Network)
                ApiResult.SignedOut -> ConnectionsResult.Failure(ConnectionsError.SignedOut)
            }

        internal companion object {
            fun statusOf(value: String?): BillStatus =
                when (value) {
                    "open" -> BillStatus.Open
                    "paid" -> BillStatus.Paid
                    "dismissed" -> BillStatus.Dismissed
                    else -> BillStatus.Unknown
                }

            fun statusValue(status: BillStatus): String? =
                when (status) {
                    BillStatus.Open -> "open"
                    BillStatus.Paid -> "paid"
                    BillStatus.Dismissed -> "dismissed"
                    BillStatus.Unknown -> null
                }

            fun sourceOf(value: String?): BillSource =
                when (value) {
                    "gmail" -> BillSource.Gmail
                    "shared" -> BillSource.Shared
                    else -> BillSource.Other
                }

            /** "2026-12-05"; a full timestamp is cut to its date. Anything else is no date. */
            fun parseDate(text: String?): LocalDate? {
                if (text.isNullOrBlank()) return null
                return try {
                    LocalDate.parse(text.take(ISO_DATE_LENGTH))
                } catch (_: DateTimeParseException) {
                    null
                }
            }

            private const val ISO_DATE_LENGTH = 10
        }
    }

private fun BillDto.toBill(): Bill =
    Bill(
        id = id,
        biller = biller.orEmpty().trim(),
        accountHint = accountHint?.takeIf { it.isNotBlank() },
        amountPaise = amount?.paise,
        amountDisplay = amount?.display?.takeIf { it.isNotBlank() },
        dueDate = BackendBillsRepository.parseDate(dueDate),
        period = period?.takeIf { it.isNotBlank() },
        source = BackendBillsRepository.sourceOf(source),
        status = BackendBillsRepository.statusOf(status),
        foundAt = BackendConnectionsRepository.parseTime(foundAt),
    )
