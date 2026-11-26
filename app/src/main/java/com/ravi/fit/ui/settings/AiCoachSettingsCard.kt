package com.ravi.fit.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.ravi.fit.domain.coach.ApiKeySource
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.coach.GeminiCoachModel

private val CardPad = 16.dp
private val InnerGap = 12.dp
private val CompactGap = 4.dp
private val InlineGap = 8.dp
private const val ROW_FILL_WEIGHT = 1f
private const val PROFILE_MIN_LINES = 2
private const val PROFILE_MAX_LINES = 4

/**
 * Settings card managing the Cloud Gemini AI Performance Coach: hardware-encrypted `AndroidKeyStore`
 * API key vault (never uploaded to Git), model selector (`Gemini 2.5 Pro` vs. `Gemini 2.5 Flash`),
 * and persistent Athlete Profile & Goal Context.
 *
 * @param vaultStatus Non-sensitive [ApiKeyVaultStatus] describing key availability and masked tail.
 * @param activeModel Currently selected [GeminiCoachModel].
 * @param athleteProfileSummary Persisted athlete context sent with every Run and Strength coach prompt.
 * @param onSelectCoachModel Callback invoked when the user switches [GeminiCoachModel].
 * @param onSaveApiKey Callback invoked to encrypt and store a new Gemini API key on device.
 * @param onClearApiKey Callback invoked to remove a stored on-device API key.
 * @param onSaveAthleteProfile Callback invoked to persist updated athlete profile context.
 * @param modifier Optional [Modifier] applied to the card container.
 */
@Composable
fun AiCoachSettingsCard(
    vaultStatus: ApiKeyVaultStatus,
    activeModel: GeminiCoachModel,
    athleteProfileSummary: String,
    onSelectCoachModel: (GeminiCoachModel) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onClearApiKey: () -> Unit,
    onSaveAthleteProfile: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth().testTag("ai_coach_settings_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier.padding(CardPad),
            verticalArrangement = Arrangement.spacedBy(InnerGap),
        ) {
            AiCoachVaultHeader(vaultStatus = vaultStatus)
            ApiKeyEntrySection(
                vaultStatus = vaultStatus,
                onSaveApiKey = onSaveApiKey,
                onClearApiKey = onClearApiKey,
            )
            HorizontalDivider()
            CoachModelSelectorSection(
                activeModel = activeModel,
                onSelectCoachModel = onSelectCoachModel,
            )
            HorizontalDivider()
            AthleteProfileEditorSection(
                initialProfile = athleteProfileSummary,
                onSaveAthleteProfile = onSaveAthleteProfile,
            )
        }
    }
}

/**
 * Header displaying the AI Coach title and hardware-encrypted `AndroidKeyStore` security status.
 *
 * @param vaultStatus Current [ApiKeyVaultStatus] snapshot.
 */
@Composable
private fun AiCoachVaultHeader(vaultStatus: ApiKeyVaultStatus) {
    val statusText = when (vaultStatus.source) {
        ApiKeySource.ENCRYPTED_ON_DEVICE ->
            "Key active (${vaultStatus.maskedTail}) • Encrypted in AndroidKeyStore (noBackupFilesDir)"
        ApiKeySource.LOCAL_BUILD_CONFIG ->
            "Key active (${vaultStatus.maskedTail}) • Loaded from gitignored local.properties"
        ApiKeySource.NOT_CONFIGURED ->
            "No API key configured yet • Stored strictly on-device, never committed to Git"
    }
    Column(verticalArrangement = Arrangement.spacedBy(CompactGap)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InlineGap),
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(text = "Gemini AI Performance Coach", style = MaterialTheme.typography.titleLarge)
        }
        Text(
            text = statusText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.testTag("ai_key_status_label"),
        )
    }
}

/**
 * Masked password input and save/clear actions for the user's Google AI Studio / Gemini API key.
 *
 * @param vaultStatus Current [ApiKeyVaultStatus] controlling whether `"Clear Key"` is shown.
 * @param onSaveApiKey Callback invoked with the trimmed key string.
 * @param onClearApiKey Callback invoked to delete the encrypted on-device key.
 */
@Composable
private fun ApiKeyEntrySection(
    vaultStatus: ApiKeyVaultStatus,
    onSaveApiKey: (String) -> Unit,
    onClearApiKey: () -> Unit,
) {
    var keyDraft by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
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
            onSaveClick = {
                val trimmed = keyDraft.trim()
                if (trimmed.isNotEmpty()) {
                    focusManager.clearFocus()
                    onSaveApiKey(trimmed)
                    keyDraft = ""
                }
            },
            onClearClick = onClearApiKey,
        )
    }
}

/**
 * Horizontal action button row saving or clearing the encrypted on-device Gemini API key.
 *
 * @param canSave Whether `"Save Encrypted Key"` is enabled.
 * @param showClear Whether an encrypted on-device key is present and can be cleared.
 * @param onSaveClick Callback invoked when `"Save Encrypted Key"` is pressed.
 * @param onClearClick Callback invoked when `"Clear"` is pressed.
 */
@Composable
private fun ApiKeyActionButtonsRow(
    canSave: Boolean,
    showClear: Boolean,
    onSaveClick: () -> Unit,
    onClearClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(InlineGap),
    ) {
        Button(
            onClick = onSaveClick,
            enabled = canSave,
            modifier = Modifier.weight(ROW_FILL_WEIGHT).testTag("save_gemini_key_button"),
        ) {
            Text(text = "Save Encrypted Key")
        }
        if (showClear) {
            OutlinedButton(
                onClick = onClearClick,
                modifier = Modifier.testTag("clear_gemini_key_button"),
            ) {
                Text(text = "Clear")
            }
        }
    }
}

/**
 * Model selector letting the athlete choose between `Gemini 2.5 Pro` and `Gemini 2.5 Flash`.
 *
 * @param activeModel Currently persisted [GeminiCoachModel].
 * @param onSelectCoachModel Callback invoked when a model option button is clicked.
 */
@Composable
private fun CoachModelSelectorSection(
    activeModel: GeminiCoachModel,
    onSelectCoachModel: (GeminiCoachModel) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(InlineGap)) {
        Text(text = "Cloud Reasoning Model", style = MaterialTheme.typography.titleMedium)
        GeminiCoachModel.entries.forEach { model ->
            val selected = model == activeModel
            val buttonTag = "coach_model_${model.name}"
            if (selected) {
                Button(
                    onClick = { onSelectCoachModel(model) },
                    modifier = Modifier.fillMaxWidth().testTag(buttonTag),
                ) {
                    Icon(imageVector = Icons.Default.Check, contentDescription = null)
                    Spacer(modifier = Modifier.width(InlineGap))
                    Text(text = model.displayLabel)
                }
            } else {
                OutlinedButton(
                    onClick = { onSelectCoachModel(model) },
                    modifier = Modifier.fillMaxWidth().testTag(buttonTag),
                ) {
                    Text(text = model.displayLabel)
                }
            }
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
            modifier = Modifier.fillMaxWidth().testTag("save_athlete_profile_button"),
        ) {
            Text(text = if (isSaved) "Athlete Profile Saved ✓" else "Save Athlete Profile")
        }
    }
}
