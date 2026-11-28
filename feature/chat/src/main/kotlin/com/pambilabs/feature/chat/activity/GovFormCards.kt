package com.pambilabs.feature.chat.activity

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pambilabs.core.data.chat.GovForm
import com.pambilabs.core.data.chat.GovFormField
import com.pambilabs.core.data.chat.GovPortal
import com.pambilabs.core.data.chat.GovReceipt
import com.pambilabs.feature.chat.R

/** Where the weekly status check stands for one receipt. */
enum class StatusCheck { Saving, Set, Failed }

/** Amber for "Pambi will ask for this": readable on both themes. */
@Composable
private fun askColor(): Color =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFFF2C36B) else Color(0xFF8A5A00)

/**
 * The government form as Pambi has it so far: what goes where, read as rows, with the fields still to come marked
 * "Pambi will ask". It fills in as the user answers. Nothing here edits the form: the user corrects it by saying so.
 */
@Composable
internal fun GovFormCard(
    form: GovForm,
    modifier: Modifier = Modifier,
) {
    val shown = form.fields.filter { it.filled || it.required }
    Column(modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
        Text(
            text = stringResource(portalFormTitle(form.portal)),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text =
                stringResource(
                    if (form.complete) R.string.gov_form_ready else R.string.gov_form_filling,
                ),
            style = MaterialTheme.typography.bodyMedium,
            color = if (form.complete) successColor() else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
        )
        shown.forEach { FieldRow(it) }
    }
}

@Composable
private fun FieldRow(field: GovFormField) {
    val label = fieldLabel(field.key)
    val value = field.value?.let { choiceText(field.key, it) }
    var open by rememberSaveable(field.key) { mutableStateOf(false) }
    val long = field.key == "description"
    val ask = stringResource(R.string.gov_form_will_ask)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .then(
                    if (long && value != null) {
                        Modifier.clickable(role = Role.Button) { open = !open }
                    } else {
                        Modifier
                    },
                ).animateContentSize()
                .padding(vertical = 6.dp)
                .semantics(mergeDescendants = true) {
                    if (value == null) stateDescription = ask
                },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (value != null) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = if (long && !open) DESCRIPTION_LINES else Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 1.dp),
            )
        } else {
            Text(
                text = ask,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = askColor(),
                modifier = Modifier.padding(top = 1.dp),
            )
        }
    }
}

/**
 * The portal's acknowledgement number, checked on the portal's own page: the one thing the user must keep. Copy it,
 * open the portal's status page, or have Pambi check the status every week (a routine the user starts with this tap).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GovReceiptCard(
    receipt: GovReceipt,
    statusCheck: StatusCheck?,
    onWeeklyCheck: (GovReceipt) -> Unit,
    modifier: Modifier = Modifier,
) {
    val success = successColor()
    val clipboard = LocalClipboardManager.current
    val uri = LocalUriHandler.current
    val copy = stringResource(R.string.gov_receipt_copy)
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(success.copy(alpha = RECEIPT_TINT))
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(40.dp).clip(CircleShape).background(success.copy(alpha = ICON_TINT)),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = success,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    text = stringResource(portalReceiptTitle(receipt.portal)),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(R.string.gov_receipt_keep),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 10.dp),
        ) {
            Text(
                text = receipt.reference,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.5.sp,
                color = MaterialTheme.colorScheme.onSurface,
                modifier =
                    Modifier
                        .weight(1f)
                        .semantics {
                            // Read one character at a time, as Pambi says it.
                            contentDescription = receipt.reference.toList().joinToString(" ")
                        },
            )
            IconButton(onClick = { clipboard.setText(AnnotatedString(receipt.reference)) }) {
                Icon(painter = painterResource(R.drawable.ic_copy), contentDescription = copy)
            }
        }
        if (statusCheck == StatusCheck.Set) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_repeat),
                    contentDescription = null,
                    tint = success,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.gov_receipt_weekly_set),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        // Wraps onto two lines at large font sizes instead of squeezing the words.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(top = 8.dp),
        ) {
            if (statusCheck != StatusCheck.Set) {
                FilledTonalButton(
                    onClick = { onWeeklyCheck(receipt) },
                    enabled = statusCheck != StatusCheck.Saving,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    if (statusCheck == StatusCheck.Saving) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_repeat),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Text(text = stringResource(R.string.gov_receipt_weekly), modifier = Modifier.padding(start = 8.dp))
                }
            }
            receipt.statusUrl?.let { url ->
                TextButton(onClick = { runCatching { uri.openUri(url) } }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.gov_receipt_status))
                }
            }
        }
        if (statusCheck == StatusCheck.Failed) {
            Text(
                text = stringResource(R.string.gov_receipt_weekly_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun fieldLabel(key: String): String =
    when (key) {
        "government" -> stringResource(R.string.gov_field_government)

        "organisation" -> stringResource(R.string.gov_field_organisation)

        "subject" -> stringResource(R.string.gov_field_subject)

        "description" -> stringResource(R.string.gov_field_description)

        "place" -> stringResource(R.string.gov_field_place)

        "pincode" -> stringResource(R.string.gov_field_pincode)

        "since" -> stringResource(R.string.gov_field_since)

        "earlier_reference" -> stringResource(R.string.gov_field_earlier_reference)

        "company" -> stringResource(R.string.gov_field_company)

        "sector" -> stringResource(R.string.gov_field_sector)

        "purchase_date" -> stringResource(R.string.gov_field_purchase_date)

        "amount" -> stringResource(R.string.gov_field_amount)

        "order_reference" -> stringResource(R.string.gov_field_order_reference)

        "wants" -> stringResource(R.string.gov_field_wants)

        // A field from a newer backend: its key, readable.
        else -> key.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }

/** A choice the backend sends as a code ("state", "refund"), in the user's language; anything else as given. */
@Composable
private fun choiceText(
    key: String,
    value: String,
): String =
    when (key to value) {
        "government" to "state" -> stringResource(R.string.gov_choice_state)
        "government" to "central" -> stringResource(R.string.gov_choice_central)
        "wants" to "refund" -> stringResource(R.string.gov_choice_refund)
        "wants" to "replacement" -> stringResource(R.string.gov_choice_replacement)
        "wants" to "repair" -> stringResource(R.string.gov_choice_repair)
        "wants" to "service" -> stringResource(R.string.gov_choice_service)
        "wants" to "other" -> stringResource(R.string.gov_choice_other)
        "amount" to value -> "₹" + indianAmount(value)
        else -> value
    }

/** "123456" as "1,23,456": Indian grouping. A value that is not a plain amount is shown as it is. */
internal fun indianAmount(value: String): String {
    val parts = value.split('.')
    val whole = parts[0]
    if (whole.isEmpty() || !whole.all { it.isDigit() }) return value
    val last3 = whole.takeLast(3)
    val rest = whole.dropLast(3)
    val grouped =
        if (rest.isEmpty()) {
            last3
        } else {
            rest
                .reversed()
                .chunked(2)
                .joinToString(",")
                .reversed() + "," + last3
        }
    return if (parts.size > 1) grouped + "." + parts[1] else grouped
}

private fun portalFormTitle(portal: GovPortal): Int =
    when (portal) {
        GovPortal.Cpgrams -> R.string.gov_form_title_cpgrams
        GovPortal.Nch -> R.string.gov_form_title_nch
        GovPortal.Other -> R.string.gov_form_title_other
    }

private fun portalReceiptTitle(portal: GovPortal): Int =
    when (portal) {
        GovPortal.Nch -> R.string.gov_receipt_title_nch
        else -> R.string.gov_receipt_title_cpgrams
    }

private const val DESCRIPTION_LINES = 3
private const val RECEIPT_TINT = 0.10f
private const val ICON_TINT = 0.16f
