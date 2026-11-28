package com.pambilabs.feature.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pambilabs.core.designsystem.PambiIcons
import com.pambilabs.core.designsystem.mirrorInRtl
import com.pambilabs.core.i18n.SupportedLanguage
import java.util.Locale

@Composable
fun SettingsRoute(
    onOpenAddresses: () -> Unit,
    onOpenBubble: () -> Unit,
    onOpenFamily: () -> Unit,
    modifier: Modifier = Modifier,
    /** In simple mode Settings has a plain Back button (there is no tab bar). */
    onBack: (() -> Unit)? = null,
    /** Shortcuts to helpers that otherwise live only in Explore or a tab. A row shows only when it is given. */
    onOpenScam: (() -> Unit)? = null,
    onOpenHealth: (() -> Unit)? = null,
    onOpenConnections: (() -> Unit)? = null,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    // The location permission can be changed in the phone's settings, so look again whenever the user comes back.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    val openPhoneSettings = {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
        )
    }
    val askForLocation =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
            viewModel.refresh()
            // Refused for good, the system shows no dialog any more: the phone's own settings are the only way.
            if (granted.values.none { it }) openPhoneSettings()
        }
    SettingsScreen(
        state = state,
        onNameClick = viewModel::onNameRowClicked,
        onAddressesClick = onOpenAddresses,
        onBubbleClick = onOpenBubble,
        onLocationClick = {
            if (state.locationOn) {
                openPhoneSettings()
            } else {
                askForLocation.launch(
                    arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION),
                )
            }
        },
        onSpeakRepliesChange = viewModel::onSpeakRepliesChanged,
        onLanguageClick = viewModel::onLanguageRowClicked,
        onOpenLink = uriHandler::openUri,
        onOpenFamily = onOpenFamily,
        onSimpleModeChange = viewModel::onSimpleModeChanged,
        onTextSizeClick = viewModel::onTextSizeRowClicked,
        onBack = onBack,
        onOpenScam = onOpenScam,
        onOpenHealth = onOpenHealth,
        onOpenConnections = onOpenConnections,
        modifier = modifier,
    )
    if (state.isTextSizeDialogOpen) {
        TextSizeDialog(
            selected = state.textScale,
            onSelected = viewModel::onTextSizeSelected,
            onDismiss = viewModel::onTextSizeDismissed,
        )
    }
    if (state.isNameDialogOpen) {
        NameDialog(
            state = state,
            onChanged = viewModel::onNameDraftChanged,
            onSave = viewModel::onNameSaved,
            onDismiss = viewModel::onNameDialogDismissed,
        )
    }
    if (state.isLanguageDialogOpen) {
        LanguageDialog(
            languages = state.languages,
            selected = state.language,
            onSelected = viewModel::onLanguageSelected,
            onDismiss = viewModel::onLanguageDialogDismissed,
        )
    }
}

@Composable
internal fun SettingsScreen(
    state: SettingsUiState,
    onNameClick: () -> Unit,
    onAddressesClick: () -> Unit,
    onBubbleClick: () -> Unit,
    onLocationClick: () -> Unit,
    onSpeakRepliesChange: (Boolean) -> Unit,
    onLanguageClick: () -> Unit,
    onOpenLink: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenFamily: () -> Unit = {},
    onSimpleModeChange: (Boolean) -> Unit = {},
    onTextSizeClick: () -> Unit = {},
    onBack: (() -> Unit)? = null,
    onOpenScam: (() -> Unit)? = null,
    onOpenHealth: (() -> Unit)? = null,
    onOpenConnections: (() -> Unit)? = null,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 32.dp),
    ) {
        if (onBack != null) {
            TextButton(
                onClick = onBack,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                modifier = Modifier.heightIn(min = 56.dp).padding(horizontal = 8.dp),
            ) {
                Icon(PambiIcons.Back, contentDescription = null, modifier = Modifier.size(24.dp).mirrorInRtl())
                Text(
                    stringResource(R.string.settings_back),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        Text(
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.headlineMedium,
            modifier =
                Modifier
                    .padding(start = 20.dp, end = 20.dp, top = if (onBack != null) 4.dp else 20.dp, bottom = 8.dp)
                    .semantics { heading() },
        )
        ProfileHeader(name = state.name, onClick = onNameClick)

        SettingsGroup(R.string.settings_section_you) {
            SettingRow(
                icon = SettingsIcons.Language,
                title = stringResource(R.string.settings_language),
                subtitle =
                    state.language?.let { languageLabel(it) }
                        ?: AnnotatedString(stringResource(R.string.settings_language_system)),
                onClick = onLanguageClick,
            )
            SwitchRow(
                icon = SettingsIcons.Speaker,
                title = stringResource(R.string.settings_speak_replies),
                subtitle = stringResource(R.string.settings_speak_replies_hint),
                checked = state.speakReplies,
                onCheckedChange = onSpeakRepliesChange,
            )
            SettingRow(
                icon = SettingsIcons.Home,
                title = stringResource(R.string.settings_addresses),
                subtitle = AnnotatedString(stringResource(R.string.settings_addresses_hint)),
                onClick = onAddressesClick,
                last = true,
            )
        }

        SettingsGroup(R.string.settings_section_helpers) {
            SettingRow(
                icon = SettingsIcons.Touch,
                title = stringResource(R.string.settings_bubble),
                subtitle =
                    AnnotatedString(
                        stringResource(
                            if (state.bubbleOn) R.string.settings_bubble_on else R.string.settings_bubble_off,
                        ),
                    ),
                onClick = onBubbleClick,
                on = state.bubbleOn,
            )
            if (onOpenScam != null) {
                SettingRow(
                    icon = PambiIcons.Shield,
                    title = stringResource(R.string.settings_scam),
                    subtitle = AnnotatedString(stringResource(R.string.settings_scam_hint)),
                    onClick = onOpenScam,
                )
            }
            if (onOpenHealth != null) {
                SettingRow(
                    icon = SettingsIcons.Heart,
                    title = stringResource(R.string.settings_health),
                    subtitle = AnnotatedString(stringResource(R.string.settings_health_hint)),
                    onClick = onOpenHealth,
                )
            }
            SettingRow(
                icon = PambiIcons.Family,
                title = stringResource(R.string.settings_family),
                subtitle = AnnotatedString(stringResource(R.string.settings_family_hint)),
                onClick = onOpenFamily,
                last = true,
            )
        }

        SettingsGroup(R.string.settings_section_easier) {
            SwitchRow(
                icon = SettingsIcons.Simple,
                title = stringResource(R.string.settings_simple_mode),
                subtitle = stringResource(R.string.settings_simple_mode_hint),
                checked = state.simpleMode,
                onCheckedChange = onSimpleModeChange,
                last = !state.simpleMode && !state.uiError,
            )
            AnimatedVisibility(
                visible = state.simpleMode,
                enter = expandVertically(tween(MOTION_MS)) + fadeIn(tween(MOTION_MS)),
                exit = shrinkVertically(tween(MOTION_MS)) + fadeOut(tween(MOTION_MS)),
            ) {
                SettingRow(
                    icon = SettingsIcons.TextSize,
                    title = stringResource(R.string.settings_text_size),
                    subtitle = AnnotatedString(stringResource(textSizeLabel(state.textScale))),
                    onClick = onTextSizeClick,
                    last = !state.uiError,
                )
            }
            if (state.uiError) InlineError(stringResource(R.string.settings_error_network))
        }

        SettingsGroup(R.string.settings_section_privacy) {
            if (onOpenConnections != null) {
                SettingRow(
                    icon = SettingsIcons.Key,
                    title = stringResource(R.string.settings_connections),
                    subtitle = AnnotatedString(stringResource(R.string.settings_connections_hint)),
                    onClick = onOpenConnections,
                )
            }
            SettingRow(
                icon = PambiIcons.Place,
                title = stringResource(R.string.settings_location),
                subtitle =
                    AnnotatedString(
                        stringResource(
                            if (state.locationOn) R.string.settings_location_on else R.string.settings_location_off,
                        ),
                    ),
                onClick = onLocationClick,
                on = state.locationOn,
            )
            SettingRow(
                icon = PambiIcons.Lock,
                title = stringResource(R.string.settings_privacy),
                subtitle = AnnotatedString(stringResource(R.string.settings_privacy_hint)),
                onClick = { onOpenLink(state.privacyUrl) },
                external = true,
                last = true,
            )
        }

        SettingsGroup(R.string.settings_section_help) {
            SettingRow(
                icon = SettingsIcons.Mail,
                title = stringResource(R.string.settings_support),
                subtitle = AnnotatedString(stringResource(R.string.settings_support_hint)),
                onClick = { onOpenLink(state.supportMailto) },
                external = true,
            )
            SettingRow(
                icon = SettingsIcons.Doc,
                title = stringResource(R.string.settings_terms),
                onClick = { onOpenLink(state.termsUrl) },
                external = true,
            )
            SettingRow(
                icon = PambiIcons.Info,
                title = stringResource(R.string.settings_version),
                subtitle = AnnotatedString(state.versionName),
                onClick = null,
                last = true,
            )
        }

        Text(
            text = stringResource(R.string.settings_byline),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 28.dp, start = 20.dp, end = 20.dp),
        )
    }
}

/** The person at the top: their initial in a soft circle and their name. The whole row opens the name dialog. */
@Composable
private fun ProfileHeader(
    name: String?,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val known = name?.trim().orEmpty()
    val editLabel = stringResource(R.string.settings_profile_edit)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(20.dp))
                .clickable(role = Role.Button, onClickLabel = editLabel, onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 12.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(56.dp).clip(CircleShape).background(colors.primary.copy(alpha = TINT)),
        ) {
            if (known.isNotEmpty()) {
                Text(
                    text = known.take(1).uppercase(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary,
                )
            } else if (name != null) {
                Icon(PambiIcons.Edit, contentDescription = null, tint = colors.primary, modifier = Modifier.size(24.dp))
            }
        }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 16.dp)) {
            when {
                // Still being read: a quiet placeholder, never a spinner.
                name == null -> {
                    Box(
                        Modifier
                            .width(140.dp)
                            .height(20.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.onSurface.copy(alpha = TINT_SOFT)),
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier
                            .width(90.dp)
                            .height(14.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.onSurface.copy(alpha = TINT_SOFT)),
                    )
                }

                known.isEmpty() -> {
                    Text(stringResource(R.string.settings_profile_add), style = MaterialTheme.typography.titleLarge)
                    Text(
                        stringResource(R.string.settings_profile_add_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }

                else -> {
                    Text(
                        known,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        stringResource(R.string.settings_profile_edit_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
        Icon(
            PambiIcons.Chevron,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(20.dp).mirrorInRtl(),
        )
    }
}

/** A sentence-case label and one rounded group of rows. Groups are told apart by space, not borders. */
@Composable
private fun SettingsGroup(
    @StringRes title: Int,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp)) {
        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp).semantics { heading() },
        )
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = groupColor(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(content = content)
        }
    }
}

@Composable
private fun groupColor() = MaterialTheme.colorScheme.surfaceContainerHighest

/**
 * One row: an icon in a soft circle, a title, the current value as a muted line, and a chevron (or an
 * open-in-browser mark for [external] links). A row with no [onClick] only shows a value. With [on], the icon
 * circle takes a soft accent tint, so what is switched on is visible at a glance.
 */
@Composable
private fun SettingRow(
    icon: ImageVector,
    title: String,
    onClick: (() -> Unit)?,
    subtitle: AnnotatedString? = null,
    external: Boolean = false,
    on: Boolean = false,
    last: Boolean = false,
) {
    val interaction =
        if (onClick != null) {
            Modifier.clickable(role = Role.Button, onClick = onClick)
        } else {
            Modifier.semantics(mergeDescendants = true) {}
        }
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .then(interaction)
                    .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        ) {
            RowIcon(icon, on)
            RowText(title, subtitle, Modifier.weight(1f))
            if (onClick != null) {
                if (external) {
                    Icon(
                        SettingsIcons.OpenInNew,
                        contentDescription = stringResource(R.string.settings_opens_outside),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                } else {
                    Icon(
                        PambiIcons.Chevron,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp).mirrorInRtl(),
                    )
                }
            }
        }
        if (!last) RowDivider()
    }
}

/** A row with a switch. The whole row toggles it, and TalkBack reads it as a switch with its state. */
@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    last: Boolean = false,
) {
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
                    .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        ) {
            RowIcon(icon, checked)
            RowText(title, AnnotatedString(subtitle), Modifier.weight(1f))
            Switch(checked = checked, onCheckedChange = null)
        }
        if (!last) RowDivider()
    }
}

@Composable
private fun RowIcon(
    icon: ImageVector,
    on: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (on) colors.primary.copy(alpha = TINT) else colors.onSurface.copy(alpha = TINT_SOFT)),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (on) colors.primary else colors.onSurface,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun RowText(
    title: String,
    subtitle: AnnotatedString?,
    modifier: Modifier,
) {
    Column(modifier = modifier.padding(horizontal = 14.dp)) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RowDivider() {
    // Starts after the icon, like a grouped list.
    HorizontalDivider(
        modifier = Modifier.padding(start = 70.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = DIVIDER_ALPHA),
    )
}

@Composable
private fun InlineError(text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Icon(
            PambiIcons.Warning,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(18.dp),
        )
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    }
}

/** A language's own name, tagged with its locale so TalkBack reads it with the right voice. */
private fun languageLabel(language: SupportedLanguage): AnnotatedString =
    AnnotatedString(language.nativeName, SpanStyle(localeList = LocaleList(language.tag)))

@Composable
private fun LanguageDialog(
    languages: List<SupportedLanguage>,
    selected: SupportedLanguage?,
    onSelected: (SupportedLanguage) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_language_dialog_title)) },
        text = {
            // The app's own language right now, read so that a change redraws the names.
            val uiLocale = LocalConfiguration.current.locales[0]
            Column(modifier = Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                languages.forEach { language ->
                    // The name in the language the app shows now, under the language's own name, when they differ.
                    val inApp =
                        Locale
                            .forLanguageTag(language.tag)
                            .getDisplayLanguage(uiLocale)
                            .replaceFirstChar { it.titlecase(uiLocale) }
                    ChoiceRow(
                        label = languageLabel(language),
                        detail = inApp.takeIf { it.isNotBlank() && it != language.nativeName },
                        selected = language == selected,
                        onClick = { onSelected(language) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.settings_close))
            }
        },
    )
}

/** One choice in a picker: a check mark marks the chosen one; TalkBack reads it as a radio button. */
@Composable
private fun ChoiceRow(
    label: AnnotatedString,
    selected: Boolean,
    onClick: () -> Unit,
    detail: String? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = TINT) else Color.Transparent,
                ).selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
            if (detail != null) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (selected) {
            Icon(
                PambiIcons.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@StringRes
private fun textSizeLabel(scale: Float): Int =
    when {
        scale >= 1.9f -> R.string.settings_text_size_largest
        scale >= 1.5f -> R.string.settings_text_size_larger
        scale >= 1.2f -> R.string.settings_text_size_large
        else -> R.string.settings_text_size_normal
    }

@Composable
private fun TextSizeDialog(
    selected: Float,
    onSelected: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_text_size)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                SettingsViewModel.TEXT_SCALES.forEach { scale ->
                    ChoiceRow(
                        label = AnnotatedString(stringResource(textSizeLabel(scale))),
                        selected = textSizeLabel(scale) == textSizeLabel(selected),
                        onClick = { onSelected(scale) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.settings_close))
            }
        },
    )
}

@Composable
private fun NameDialog(
    state: SettingsUiState,
    onChanged: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_name_dialog_title)) },
        text = {
            OutlinedTextField(
                value = state.nameDraft,
                onValueChange = onChanged,
                label = { Text(stringResource(R.string.settings_name)) },
                singleLine = true,
                isError = state.nameError != null,
                supportingText = state.nameError?.let { e -> { Text(stringResource(e.messageRes())) } },
                keyboardOptions =
                    KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSave() }),
                modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.PersonFullName },
            )
        },
        confirmButton = {
            TextButton(
                onClick = onSave,
                enabled = state.nameDraft.trim().length >= SettingsViewModel.MIN_NAME && !state.isSavingName,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.settings_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.settings_cancel))
            }
        },
    )
}

/** Material 3 "medium" motion: ≤300 ms. Compose skips it when the phone's "Remove animations" is on. */
private const val MOTION_MS = 250

/** Soft tinted surfaces, per the design brief (8–12%). */
private const val TINT = 0.12f
private const val TINT_SOFT = 0.07f
private const val DIVIDER_ALPHA = 0.6f
