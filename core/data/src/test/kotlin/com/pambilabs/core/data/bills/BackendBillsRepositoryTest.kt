package com.pambilabs.core.data.bills

import com.pambilabs.core.data.connections.ConnectionsError
import com.pambilabs.core.data.connections.ConnectionsResult
import com.pambilabs.core.data.network.ApiResult
import com.pambilabs.core.data.network.BillAmountDto
import com.pambilabs.core.data.network.BillDto
import com.pambilabs.core.data.network.BillsApi
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate

class BackendBillsRepositoryTest {
    private val api = FakeBillsApi()
    private val repo = BackendBillsRepository(api)

    @Test
    fun `bills map to the app's types, unknown values included`() =
        runTest {
            api.bills =
                ApiResult.Ok(
                    listOf(
                        BillDto(
                            id = "b1",
                            biller = " BESCOM ",
                            accountHint = "••1234",
                            amount = BillAmountDto(124_000, "₹1,240"),
                            dueDate = "2026-12-05",
                            period = "Nov 2026",
                            source = "gmail",
                            status = "open",
                            foundAt = "2026-11-27T03:00:00Z",
                        ),
                        BillDto(id = "b2", dueDate = "soon", source = "fax", status = "snoozed", accountHint = " "),
                    ),
                )

            val (first, second) = (repo.bills() as ConnectionsResult.Success).value

            assertEquals(
                Bill(
                    id = "b1",
                    biller = "BESCOM",
                    accountHint = "••1234",
                    amountPaise = 124_000,
                    amountDisplay = "₹1,240",
                    dueDate = LocalDate.of(2026, 12, 5),
                    period = "Nov 2026",
                    source = BillSource.Gmail,
                    status = BillStatus.Open,
                    foundAt = Instant.parse("2026-11-27T03:00:00Z"),
                ),
                first,
            )
            assertNull(second.dueDate)
            assertNull(second.accountHint)
            assertNull(second.amountPaise)
            assertEquals(BillSource.Other, second.source)
            assertEquals(BillStatus.Unknown, second.status)
            assertEquals(listOf("bills:open"), api.calls)
        }

    @Test
    fun `all bills can be asked for, and a full timestamp due date keeps its date`() =
        runTest {
            api.bills = ApiResult.Ok(listOf(BillDto(id = "b1", dueDate = "2026-12-05T00:00:00Z")))

            val bill = (repo.bills(includeClosed = true) as ConnectionsResult.Success).value.single()

            assertEquals(LocalDate.of(2026, 12, 5), bill.dueDate)
            assertEquals(listOf("bills:all"), api.calls)
        }

    @Test
    fun `status changes send the backend's words and failures say why`() =
        runTest {
            repo.setStatus("k1", "b1", BillStatus.Paid)
            repo.setStatus("k2", "b1", BillStatus.Dismissed)
            repo.setStatus("k3", "b1", BillStatus.Open)
            assertEquals(listOf("set:k1|b1|paid", "set:k2|b1|dismissed", "set:k3|b1|open"), api.calls)

            assertEquals(
                ConnectionsResult.Failure(ConnectionsError.Invalid),
                repo.setStatus("k", "b1", BillStatus.Unknown),
            )
            api.set = ApiResult.Failure(404, null)
            assertEquals(
                ConnectionsResult.Failure(ConnectionsError.NotFound),
                repo.setStatus("k", "b1", BillStatus.Paid),
            )
            api.set = ApiResult.Offline
            assertEquals(
                ConnectionsResult.Failure(ConnectionsError.Network),
                repo.setStatus("k", "b1", BillStatus.Paid),
            )
        }
}

private class FakeBillsApi : BillsApi {
    val calls = mutableListOf<String>()
    var bills: ApiResult<List<BillDto>> = ApiResult.Ok(emptyList())
    var set: ApiResult<BillDto>? = null

    override suspend fun bills(status: String): ApiResult<List<BillDto>> {
        calls += "bills:$status"
        return bills
    }

    override suspend fun setBillStatus(
        idempotencyKey: String,
        id: String,
        status: String,
    ): ApiResult<BillDto> {
        calls += "set:$idempotencyKey|$id|$status"
        return set ?: ApiResult.Ok(BillDto(id = id, status = status))
    }
}
