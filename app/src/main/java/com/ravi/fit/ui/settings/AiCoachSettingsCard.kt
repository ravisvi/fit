package com.ravi.fit.ui.settings

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ravi.fit.domain.coach.ApiKeySource
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.domain.coach.GeminiModelOption
import com.ravi.fit.ui.theme.FitThemeTokens

private val CardPad = 16.dp
private val InnerGap = 12.dp
private val CompactGap = 4.dp
private val InlineGap = 8.dp
private val HairlineWidth = 1.dp
private val HairlineCornerRadius = 16.dp
private val DropdownCornerRadius = 12.dp
private val DropdownPaddingHorizontal = 14.dp
private val DropdownPaddingVertical = 12.dp
private val TouchTargetMinHeight = 48.dp
private val RefreshSpinnerSize = 16.dp
private val RefreshSpinnerStroke = 2.dp
private const val ROW_FILL_WEIGHT = 1f
private const val PROFILE_MIN_LINES = 2
private const val PROFILE_MAX_LINES = 4
private const val SINGLE_LINE = 1

/**
 * Hairline-bordered Settings card managing the Cloud Gemini AI Performance Coach: Google Sign-In
 * status, hardware-encrypted on-device API key vault, dynamic backend model dropdown, and
 * persistent Athlete Profile & Goal Context.
 *
 * @param vaultStatus Non-sensitive [ApiKeyVaultStatus] describing key availability and masked tail.
 * @param activeModel Legacy [GeminiCoachModel] preset kept for backwards-compatible callers.
 * @param athleteProfileSummary Persisted athlete context sent with every Run and Strength coach prompt.
 * @param onSelectCoachModel Legacy fallback callback invoked only when [onSelectCoachModelId] is `null`.
 * @param onSaveApiKey Callback invoked to encrypt and store a new Gemini API key on device.
 * @param onClearApiKey Callback invoked to remove a stored on-device API key.
 * @param onSaveAthleteProfile Callback invoked to persist updated athlete profile context.
 * @param modifier Optional [Modifier] applied to the card container.
 * @param cloudSync Optional [CloudSyncUiState] showing Google Sign-In readiness alongside key storage.
 * @param availableModels Dynamic [AvailableModelsUiState] driving the live model dropdown.
 * @param onSelectCoachModelId Optional callback invoked with the chosen dynamic model ID (`"auto"` or slug).
 * @param onRefreshAvailableModels Callback refreshing models via `GET /v1beta/models`.
 */
@Composable
fun AiCoachSettingsCard(
    vaultStatus: ApiKeyVaultStatus,
    activeModel: GeminiCoachModel,
    athleteProfileSummary: String,
    onSelectCoachModel: (GeminiCoachModel) -> Unit = {},
    onSaveApiKey: (String) -> Unit,
    onClearApiKey: () -> Unit,
    onSaveAthleteProfile: (String) -> Unit,
    modifier: Modifier = Modifier,
    cloudSync: CloudSyncUiState = CloudSyncUiState(),
    availableModels: AvailableModelsUiState = AvailableModelsUiState(
        selectedModelId = activeModel.modelId,
    ),
    onSelectCoachModelId: ((String) -> Unit)? = null,
    onRefreshAvailableModels: () -> Unit = {},
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("ai_coach_settings_card"),
        shape = RoundedCornerShape(HairlineCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(HairlineWidth, MaterialTheme.colorScheme.outlineVariant),
    ) {
        AiCoachSettingsSheetContent(
            vaultStatus = vaultStatus,
            cloudSync = cloudSync,
            availableModels = availableModels,
            athleteProfileSummary = athleteProfileSummary,
            onSelectCoachModel = onSelectCoachModel,
            onSelectCoachModelId = onSelectCoachModelId,
            onRefreshAvailableModels = onRefreshAvailableModels,
            onSaveApiKey = onSaveApiKey,
            onClearApiKey = onClearApiKey,
            onSaveAthleteProfile = onSaveAthleteProfile,
            modifier = Modifier.padding(CardPad),
        )
    }
}

/**
 * Shared hairline content body used inside both the AI Coach modal drill-down sheet and
 * [AiCoachSettingsCard] so key vault management, dynamic model dropdown, and athlete memory
 * share a single implementation.
 *
 * @param vaultStatus Non-sensitive [ApiKeyVaultStatus] reflecting on-device encrypted key status.
 * @param cloudSync Current [CloudSyncUiState] displaying Google Sign-In status alongside local fallback.
 * @param availableModels Dynamic [AvailableModelsUiState] containing cached/live models and refresh state.
 * @param athleteProfileSummary Persisted personal athlete goal context sent to Gemini Coach.
 * @param onSelectCoachModel Legacy compatibility callback invoked only when [onSelectCoachModelId] is `null`.
 * @param onSelectCoachModelId Primary callback invoked with the selected dynamic model ID (`"auto"` or slug).
 * @param onRefreshAvailableModels Callback triggering `GET /v1beta/models`.
 * @param onSaveApiKey Callback encrypting and storing a new Gemini API key on device.
 * @param onClearApiKey Callback deleting a user-stored encrypted Gemini API key.
 * @param onSaveAthleteProfile Callback persisting updated athlete profile summary.
 * @param modifier Optional [Modifier] applied to the content column.
 */
@Composable
fun AiCoachSettingsSheetContent(
    vaultStatus: ApiKeyVaultStatus,
    cloudSync: CloudSyncUiState,
    availableModels: AvailableModelsUiState,
    athleteProfileSummary: String,
    onSelectCoachModel: (GeminiCoachModel) -> Unit = {},
    onSelectCoachModelId: ((String) -> Unit)? = null,
    onRefreshAvailableModels: () -> Unit,
    onSaveApiKey: (String) -> Unit,
    onClearApiKey: () -> Unit,
    onSaveAthleteProfile: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showKeyEditor by rememberSaveable(vaultStatus.isConfigured) {
        mutableStateOf(!vaultStatus.isConfigured)
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(InnerGap),
    ) {
        AiCoachVaultHeader(vaultStatus = vaultStatus, cloudSync = cloudSync)
        if (vaultStatus.isConfigured && !showKeyEditor) {
            ConfiguredApiKeyActionsRow(
                showClear = vaultStatus.source == ApiKeySource.ENCRYPTED_ON_DEVICE,
                onOpenEditor = { showKeyEditor = true },
                onClearClick = onClearApiKey,
            )
        } else {
            ApiKeyEntrySection(
                vaultStatus = vaultStatus,
                onSaveApiKey = { rawKey ->
                    onSaveApiKey(rawKey)
                    showKeyEditor = false
                },
                onClearApiKey = onClearApiKey,
                onCancelEdit = if (vaultStatus.isConfigured) {
                    { showKeyEditor = false }
                } else {
                    null
                },
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        DynamicCoachModelDropdownSection(
            availableModels = availableModels,
            onSelectModelOption = { option ->
                if (onSelectCoachModelId != null) {
                    onSelectCoachModelId(option.modelId)
                } else {
                    onSelectCoachModel(GeminiCoachModel.fromModelId(option.modelId))
                }
            },
            onRefreshModels = onRefreshAvailableModels,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        AthleteProfileEditorSection(
            initialProfile = athleteProfileSummary,
            onSaveAthleteProfile = onSaveAthleteProfile,
        )
    }
}

/**
 * Compact configured-state action row revealing `"Change Key"` and optional `"Clear"` without
 * cluttering Settings with an empty password field once a Gemini API key is already active.
 *
 * @param showClear Whether an encrypted on-device key is present and can be cleared.
 * @param onOpenEditor Callback expanding [ApiKeyEntrySection].
 * @param onClearClick Callback removing the stored on-device API key.
 */
@Composable
private fun ConfiguredApiKeyActionsRow(
    showClear: Boolean,
    onOpenEditor: () -> Unit,
    onClearClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(InlineGap),
    ) {
        OutlinedButton(
            onClick = onOpenEditor,
            modifier = Modifier
                .weight(ROW_FILL_WEIGHT)
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("toggle_api_key_editor_button"),
        ) {
            Text(text = "Change Key")
        }
        if (showClear) {
            OutlinedButton(
                onClick = onClearClick,
                modifier = Modifier
                    .defaultMinSize(minHeight = TouchTargetMinHeight)
                    .testTag("clear_gemini_key_button"),
            ) {
                Text(text = "Clear")
            }
        }
    }
}

/**
 * Header displaying the AI Coach title, Google Sign-In status, and encrypted key vault readiness.
 *
 * @param vaultStatus Current [ApiKeyVaultStatus] snapshot.
 * @param cloudSync Current [CloudSyncUiState] snapshot indicating Google Sign-In status.
 */
@Composable
private fun AiCoachVaultHeader(
    vaultStatus: ApiKeyVaultStatus,
    cloudSync: CloudSyncUiState,
) {
    val semantics = FitThemeTokens.semanticColors
    val keyStatusText = when (vaultStatus.source) {
        ApiKeySource.ENCRYPTED_ON_DEVICE ->
            "API key active (${vaultStatus.maskedTail}) • Encrypted on device"
        ApiKeySource.LOCAL_BUILD_CONFIG ->
            "API key active (${vaultStatus.maskedTail}) • Local developer key"
        ApiKeySource.NOT_CONFIGURED ->
            "No API key configured • Encrypted on device via AndroidKeyStore"
    }
    val googleStatusText = when {
        cloudSync.isSignedIn -> "Google Sign-In: ${cloudSync.accountLabel ?: "Signed in"} ✓"
        cloudSync.isAvailable -> "Google Sign-In: Not signed in (API key stays device-only)"
        else -> "Google Sign-In: Local-only mode (API key stored on device)"
    }
    Column(verticalArrangement = Arrangement.spacedBy(CompactGap)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InlineGap),
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = semantics.coachAccent,
            )
            Text(text = "Gemini AI Coach", style = MaterialTheme.typography.titleLarge)
        }
        Text(
            text = googleStatusText,
            style = MaterialTheme.typography.bodySmall,
            color = if (cloudSync.isSignedIn) semantics.zoneAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("ai_google_auth_status_label"),
        )
        Text(
            text = keyStatusText,
            style = MaterialTheme.typography.bodySmall,
            color = if (vaultStatus.isConfigured) semantics.coachAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("ai_key_status_label"),
        )
    }
}

/**
 * Masked password input and paste/save/clear actions for the user's Gemini API key.
 *
 * @param vaultStatus Current [ApiKeyVaultStatus] controlling whether `"Clear"` is shown.
 * @param onSaveApiKey Callback invoked with the trimmed key string.
 * @param onClearApiKey Callback invoked to delete the encrypted on-device key.
 * @param onCancelEdit Optional callback collapsing the editor when a key is already configured.
 */
@Composable
private fun ApiKeyEntrySection(
    vaultStatus: ApiKeyVaultStatus,
    onSaveApiKey: (String) -> Unit,
    onClearApiKey: () -> Unit,
    onCancelEdit: (() -> Unit)? = null,
) {
    var keyDraft by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(InlineGap)) {
        OutlinedTextField(
            value = keyDraft,
            onValueChange = { updated -> keyDraft = updated },
            label = { Text(text = "Google Gemini API Key") },
            placeholder = { Text(text = "Paste key from aistudio.google.com") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().testTag("gemini_api_key_input"),
        )
        ApiKeyActionButtonsRow(
            canSave = keyDraft.trim().isNotEmpty(),
            showClear = vaultStatus.source == ApiKeySource.ENCRYPTED_ON_DEVICE,
            onPasteClick = {
                val pasted = readClipboardPlainText(context)
                if (pasted.isNotEmpty()) {
                    keyDraft = pasted
                }
            },
            onSaveClick = {
                val trimmed = keyDraft.trim()
                if (trimmed.isNotEmpty()) {
                    focusManager.clearFocus()
                    onSaveApiKey(trimmed)
                    keyDraft = ""
                }
            },
            onClearClick = onClearApiKey,
            onCancelClick = onCancelEdit?.let { cancel ->
                {
                    focusManager.clearFocus()
                    keyDraft = ""
                    cancel()
                }
            },
        )
    }
}

/**
 * Wrapping action button row pasting, saving, clearing, or cancelling the encrypted Gemini API key editor.
 *
 * @param canSave Whether `"Save Key"` is enabled.
 * @param showClear Whether an encrypted on-device key is present and can be cleared.
 * @param onPasteClick Callback pasting clipboard contents into the key draft.
 * @param onSaveClick Callback invoked when `"Save Key"` is pressed.
 * @param onClearClick Callback invoked when `"Clear"` is pressed.
 * @param onCancelClick Optional callback invoked when `"Cancel"` is pressed.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ApiKeyActionButtonsRow(
    canSave: Boolean,
    showClear: Boolean,
    onPasteClick: () -> Unit,
    onSaveClick: () -> Unit,
    onClearClick: () -> Unit,
    onCancelClick: (() -> Unit)? = null,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(InlineGap),
        verticalArrangement = Arrangement.spacedBy(InlineGap),
    ) {
        OutlinedButton(
            onClick = onPasteClick,
            contentPadding = PaddingValues(horizontal = InnerGap, vertical = CompactGap),
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("paste_gemini_key_button"),
        ) {
            Text(text = "Paste", maxLines = SINGLE_LINE)
        }
        Button(
            onClick = onSaveClick,
            enabled = canSave,
            contentPadding = PaddingValues(horizontal = InnerGap, vertical = CompactGap),
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("save_gemini_key_button"),
        ) {
            Text(text = "Save Key", maxLines = SINGLE_LINE)
        }
        if (showClear) {
            OutlinedButton(
                onClick = onClearClick,
                contentPadding = PaddingValues(horizontal = InnerGap, vertical = CompactGap),
                modifier = Modifier
                    .defaultMinSize(minHeight = TouchTargetMinHeight)
                    .testTag("clear_gemini_key_button"),
            ) {
                Text(text = "Clear", maxLines = SINGLE_LINE)
            }
        }
        if (onCancelClick != null) {
            OutlinedButton(
                onClick = onCancelClick,
                contentPadding = PaddingValues(horizontal = InnerGap, vertical = CompactGap),
                modifier = Modifier
                    .defaultMinSize(minHeight = TouchTargetMinHeight)
                    .testTag("cancel_api_key_editor_button"),
            ) {
                Text(text = "Cancel", maxLines = SINGLE_LINE)
            }
        }
    }
}

/**
 * Dynamic backend Gemini model dropdown paired with a live Refresh button querying
 * `GET /v1beta/models` and persisting discovered options offline in DataStore.
 *
 * @param availableModels Current [AvailableModelsUiState] snapshot.
 * @param onSelectModelOption Callback invoked when the athlete picks a [GeminiModelOption].
 * @param onRefreshModels Callback triggering a live `/v1beta/models` refresh.
 */
@Composable
private fun DynamicCoachModelDropdownSection(
    availableModels: AvailableModelsUiState,
    onSelectModelOption: (GeminiModelOption) -> Unit,
    onRefreshModels: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val selectedOption = availableModels.options.firstOrNull { option ->
        option.modelId.equals(availableModels.selectedModelId, ignoreCase = true)
    } ?: availableModels.options.firstOrNull() ?: GeminiModelOption.AUTO

    Column(verticalArrangement = Arrangement.spacedBy(InlineGap)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InlineGap),
        ) {
            Text(
                text = "Gemini Model",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(ROW_FILL_WEIGHT),
            )
            OutlinedButton(
                onClick = onRefreshModels,
                enabled = !availableModels.isRefreshing,
                contentPadding = PaddingValues(horizontal = InnerGap, vertical = CompactGap),
                modifier = Modifier
                    .defaultMinSize(minHeight = TouchTargetMinHeight)
                    .testTag("refresh_models_button"),
            ) {
                if (availableModels.isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(RefreshSpinnerSize),
                        strokeWidth = RefreshSpinnerStroke,
                    )
                } else {
                    Icon(imageVector = Icons.Default.Refresh, contentDescription = null)
                }
                Spacer(modifier = Modifier.width(CompactGap))
                Text(text = if (availableModels.isRefreshing) "Refreshing…" else "Refresh")
            }
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            Surface(
                shape = RoundedCornerShape(DropdownCornerRadius),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(HairlineWidth, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = TouchTargetMinHeight)
                    .clickable { menuExpanded = true }
                    .testTag("coach_model_dropdown_trigger"),
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = DropdownPaddingHorizontal,
                        vertical = DropdownPaddingVertical,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(InlineGap),
                ) {
                    Column(
                        modifier = Modifier.weight(ROW_FILL_WEIGHT),
                        verticalArrangement = Arrangement.spacedBy(CompactGap),
                    ) {
                        Text(
                            text = selectedOption.displayLabel,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = SINGLE_LINE,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val subtitle = if (selectedOption.isAuto) {
                            selectedOption.description
                        } else {
                            selectedOption.modelId
                        }
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = SINGLE_LINE,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Choose Gemini model",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                modifier = Modifier.testTag("coach_model_dropdown_menu"),
            ) {
                availableModels.options.forEach { option ->
                    val isSelected = option.modelId.equals(availableModels.selectedModelId, ignoreCase = true)
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    text = option.displayLabel,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                if (!option.isAuto) {
                                    Text(
                                        text = option.modelId,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        },
                        trailingIcon = if (isSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        } else {
                            null
                        },
                        onClick = {
                            menuExpanded = false
                            onSelectModelOption(option)
                        },
                        modifier = Modifier.testTag("coach_model_option_${option.modelId}"),
                    )
                }
            }
        }

        if (!availableModels.statusMessage.isNullOrBlank()) {
            Text(
                text = availableModels.statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("models_refresh_status_label"),
            )
        }
    }
}

/**
 * Editable personal Athlete Profile & Training Context sent alongside Run and Strength telemetry.
 *
 * @param initialProfile Current persisted athlete profile string.
 * @param onSaveAthleteProfile Callback invoked to persist edited profile text.
 */
@Composable
private fun AthleteProfileEditorSection(
    initialProfile: String,
    onSaveAthleteProfile: (String) -> Unit,
) {
    var profileDraft by rememberSaveable(initialProfile) { mutableStateOf(initialProfile) }
    val focusManager = LocalFocusManager.current
    val isSaved = profileDraft.trim() == initialProfile.trim()
    Column(verticalArrangement = Arrangement.spacedBy(InlineGap)) {
        Text(text = "Athlete Profile & Goal Memory", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = profileDraft,
            onValueChange = { updated -> profileDraft = updated },
            label = { Text(text = "Personal context shared with AI Coach") },
            minLines = PROFILE_MIN_LINES,
            maxLines = PROFILE_MAX_LINES,
            modifier = Modifier.fillMaxWidth().testTag("athlete_profile_input"),
        )
        OutlinedButton(
            onClick = {
                focusManager.clearFocus()
                onSaveAthleteProfile(profileDraft)
            },
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("save_athlete_profile_button"),
        ) {
            Text(text = if (isSaved) "Athlete Profile Saved ✓" else "Save Athlete Profile")
        }
    }
}

/**
 * Safely reads the current primary plain-text clipboard entry using Android's [ClipboardManager].
 *
 * @param context Android [Context] resolving the system clipboard service.
 */
internal fun readClipboardPlainText(context: Context): String {
    val manager = context.getSystemService(ClipboardManager::class.java) ?: return ""
    val clip = manager.primaryClip ?: return ""
    if (clip.itemCount <= 0) return ""
    return clip.getItemAt(0).coerceToText(context)?.toString()?.trim().orEmpty()
}
