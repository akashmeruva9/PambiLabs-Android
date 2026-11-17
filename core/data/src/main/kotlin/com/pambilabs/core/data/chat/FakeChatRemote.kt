package com.pambilabs.core.data.chat

import com.pambilabs.core.data.di.ApplicationScope
import com.pambilabs.core.data.task.ApprovalItem
import com.pambilabs.core.data.task.ApprovalRequest
import com.pambilabs.core.data.task.ChoiceOption
import com.pambilabs.core.data.task.PaymentRequest
import com.pambilabs.core.data.task.TaskPrompt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.net.URLEncoder
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stand-in for the backend until the OpenAPI contract and SSE stream exist. It plays a full task:
 * search, options, approval request, payment, done. Its text is English because the real server will send
 * text in the user's language; none of this is app UI.
 *
 * The payment link points at an address that cannot receive money, so a UPI app will refuse it.
 */
@Singleton
internal class FakeChatRemote
    @Inject
    constructor(
        @ApplicationScope private val scope: CoroutineScope,
    ) : ChatRemote {
        private val _events = MutableSharedFlow<RemoteEvent>(extraBufferCapacity = EVENT_BUFFER)
        override val events: Flow<RemoteEvent> = _events.asSharedFlow()

        private val seen = mutableSetOf<String>()
        private val scripts = mutableMapOf<String, Script>()
        private val chosen = mutableMapOf<String, ChoiceOption>()
        private val cancelled = mutableSetOf<String>()

        override suspend fun send(
            messageId: String,
            text: String,
        ): SendResult {
            delay(LATENCY_MS)
            // Idempotent: a retried id must not trigger a second reply.
            if (!seen.add("send:$messageId")) return SendResult.Delivered
            scope.launch { respond(text) }
            return SendResult.Delivered
        }

        override suspend fun chooseOption(
            taskId: String,
            optionId: String,
        ): SendResult {
            delay(LATENCY_MS)
            val script = scripts[taskId] ?: return SendResult.Rejected
            val option = script.options.firstOrNull { it.id == optionId } ?: return SendResult.Rejected
            if (!seen.add("choose:$taskId")) return SendResult.Delivered
            chosen[taskId] = option
            scope.launch { requestApproval(taskId, script, option) }
            return SendResult.Delivered
        }

        override suspend fun approve(
            taskId: String,
            approvalId: String,
            signatureBase64: String,
        ): SendResult {
            delay(LATENCY_MS)
            val option = chosen[taskId] ?: return SendResult.Rejected
            // The real backend verifies the signature against the device's registered public key.
            if (signatureBase64.isBlank() || approvalId != approvalIdFor(taskId)) return SendResult.Rejected
            if (!seen.add("approve:$taskId:$approvalId")) return SendResult.Delivered
            scope.launch { requestPayment(taskId, scripts.getValue(taskId), option) }
            return SendResult.Delivered
        }

        override suspend fun cancelTask(taskId: String): SendResult {
            delay(LATENCY_MS)
            if (taskId !in scripts) return SendResult.Rejected
            if (cancelled.add(taskId)) {
                val note = "Cancelled by you. Nothing was charged."
                _events.emit(RemoteEvent.TaskProgress(taskId, TaskStatus.Cancelled, note))
            }
            return SendResult.Delivered
        }

        private suspend fun respond(text: String) {
            delay(REPLY_DELAY_MS)
            val lower = text.lowercase()
            val script = SCRIPTS.firstOrNull { s -> s.keywords.any { it in lower } }
            if (script == null) {
                val reply = "I can help with food, buses and cabs. Try \"Order food\" or \"Book a bus\"."
                _events.emit(RemoteEvent.NewMessage(newId(), reply, null, System.currentTimeMillis()))
                return
            }
            val taskId = newId()
            scripts[taskId] = script
            val card = TaskCard(script.title, TaskStatus.Working, script.searchSteps.first())
            val intro = "On it. I'll show you each step."
            _events.emit(RemoteEvent.NewMessage(taskId, intro, card, System.currentTimeMillis()))
            for (step in script.searchSteps.drop(1)) {
                delay(STEP_DELAY_MS)
                if (!progress(taskId, TaskStatus.Working, step)) return
            }
            delay(STEP_DELAY_MS)
            progress(
                taskId,
                TaskStatus.NeedsYou,
                "Pick one to continue",
                TaskPrompt.Choice(script.question, script.options),
            )
        }

        private suspend fun requestApproval(
            taskId: String,
            script: Script,
            option: ChoiceOption,
        ) {
            for (step in listOf("Adding ${option.title} to your cart…", "Checking the cart total…")) {
                delay(STEP_DELAY_MS)
                if (!progress(taskId, TaskStatus.Working, step)) return
            }
            delay(STEP_DELAY_MS)
            val price = option.priceMinor ?: 0L
            val request =
                ApprovalRequest(
                    approvalId = approvalIdFor(taskId),
                    taskId = taskId,
                    merchant = script.merchant,
                    items =
                        listOf(ApprovalItem(option.title, 1, price)) +
                            listOfNotNull(
                                script.feeMinor.takeIf { it > 0 }?.let { ApprovalItem(script.feeLabel, 1, it) },
                            ),
                    totalMinor = price + script.feeMinor,
                    address = script.address,
                    etaMinutes = option.etaMinutes,
                    cancellationNote = script.cancellationNote,
                )
            progress(taskId, TaskStatus.NeedsYou, "Waiting for your approval", TaskPrompt.Approval(request))
        }

        private suspend fun requestPayment(
            taskId: String,
            script: Script,
            option: ChoiceOption,
        ) {
            delay(STEP_DELAY_MS)
            if (!progress(taskId, TaskStatus.Working, "Approved. Preparing your payment…")) return
            delay(STEP_DELAY_MS)
            val total = (option.priceMinor ?: 0L) + script.feeMinor
            val uri = demoUpiUri(total, script.merchant)
            val payment = PaymentRequest(upiUri = uri, amountMinor = total, payeeName = script.merchant)
            if (!progress(taskId, TaskStatus.NeedsYou, "Pay in your UPI app", TaskPrompt.Payment(payment))) return
            // The real backend confirms payment with the merchant. Here we just pretend it did.
            delay(PAYMENT_CONFIRM_MS)
            progress(taskId, TaskStatus.Done, "Payment confirmed. Order placed.")
        }

        /** Emits progress unless the user cancelled; returns false when the script should stop. */
        private suspend fun progress(
            taskId: String,
            status: TaskStatus,
            step: String,
            prompt: TaskPrompt? = null,
        ): Boolean {
            if (taskId in cancelled) return false
            _events.emit(RemoteEvent.TaskProgress(taskId, status, step, prompt))
            return true
        }

        private fun approvalIdFor(taskId: String) = "approval-$taskId"

        private fun newId() = "pambi-${UUID.randomUUID()}"

        private fun demoUpiUri(
            amountMinor: Long,
            payee: String,
        ): String {
            val amount = "%d.%02d".format(amountMinor / MINOR_PER_RUPEE, amountMinor % MINOR_PER_RUPEE)

            fun enc(value: String) = URLEncoder.encode(value, "UTF-8")
            val payeeAddress = enc("pambi.demo@invalid")
            return "upi://pay?pa=$payeeAddress&pn=${enc(payee)}&am=$amount&cu=INR&tn=${enc("Pambi demo order")}"
        }

        private class Script(
            val keywords: List<String>,
            val title: String,
            val searchSteps: List<String>,
            val question: String,
            val options: List<ChoiceOption>,
            val merchant: String,
            val feeLabel: String,
            val feeMinor: Long,
            val address: String?,
            val cancellationNote: String,
        )

        private companion object {
            const val LATENCY_MS = 300L
            const val REPLY_DELAY_MS = 700L
            const val STEP_DELAY_MS = 1_200L
            const val PAYMENT_CONFIRM_MS = 12_000L
            const val EVENT_BUFFER = 16
            const val MINOR_PER_RUPEE = 100L

            val SCRIPTS =
                listOf(
                    Script(
                        keywords = listOf("food", "biryani", "order", "hungry"),
                        title = "Order food",
                        searchSteps =
                            listOf(
                                "Opening Swiggy…",
                                "Searching for biryani near you…",
                                "Comparing prices…",
                            ),
                        question = "Which one would you like?",
                        options =
                            listOf(
                                ChoiceOption("o1", "Chicken Dum Biryani", "Meghana Foods · 4.5★", 34_900, 32),
                                ChoiceOption("o2", "Hyderabadi Veg Biryani", "Paradise · 4.3★", 27_900, 40),
                                ChoiceOption("o3", "Egg Biryani", "Behrouz · 4.2★", 31_900, 35),
                            ),
                        merchant = "Swiggy",
                        feeLabel = "Delivery",
                        feeMinor = 4_000,
                        address = "Home: 12, 4th Cross, Indiranagar, Bengaluru 560038",
                        cancellationNote = "You can cancel free within 60 seconds of paying.",
                    ),
                    Script(
                        keywords = listOf("bus", "ticket"),
                        title = "Book a bus",
                        searchSteps = listOf("Searching for buses…", "Comparing fares…"),
                        question = "Which bus?",
                        options =
                            listOf(
                                ChoiceOption("o1", "Bengaluru to Chennai, 9:30 PM", "VRL Sleeper · 4.1★", 95_000, null),
                                ChoiceOption(
                                    "o2",
                                    "Bengaluru to Chennai, 10:45 PM",
                                    "SRS Semi-sleeper · 4.0★",
                                    68_000,
                                    null,
                                ),
                            ),
                        merchant = "redBus",
                        feeLabel = "Booking fee",
                        feeMinor = 3_000,
                        address = null,
                        cancellationNote = "Free cancellation until 6 hours before departure.",
                    ),
                    Script(
                        keywords = listOf("cab", "ride", "taxi"),
                        title = "Book a cab",
                        searchSteps = listOf("Looking for nearby cabs…", "Checking fares…"),
                        question = "Which ride?",
                        options =
                            listOf(
                                ChoiceOption("o1", "Auto", "Rapido · 4 min away", 14_000, 4),
                                ChoiceOption("o2", "Cab Economy", "Rapido · 6 min away", 21_000, 6),
                            ),
                        merchant = "Rapido",
                        feeLabel = "Booking fee",
                        feeMinor = 0,
                        address = "Pickup: Indiranagar Metro Station",
                        cancellationNote = "Free to cancel before the driver arrives.",
                    ),
                )
        }
    }
