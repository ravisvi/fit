package com.ravi.fit.ui.strength

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.strength.ExerciseDefinition
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.StrengthMetrics
import com.ravi.fit.domain.strength.TemplateExerciseSlot
import com.ravi.fit.domain.strength.TemplateStudioDraft
import com.ravi.fit.ui.theme.FitTheme

/** Outer horizontal and vertical padding inside the scrollable studio body. */
private val ScreenPadding = 16.dp

/** Vertical padding inside the sticky top header bar. */
private val TopBarVerticalPadding = 8.dp

/** Horizontal padding inside the sticky top header bar. */
private val TopBarHorizontalPadding = 8.dp

/** Tonal elevation separating the sticky top bar from scrolling routine fields. */
private val TopBarElevation = 2.dp

/** Vertical spacing between major sections inside [TemplateStudioScreen]. */
private val StudioSectionSpacing = 12.dp

/** Internal padding inside each slot editor card. */
private val SlotCardPadding = 12.dp

/** Vertical spacing between fields inside slot and metadata groups. */
private val SlotItemSpacing = 8.dp

/** Horizontal spacing between adjacent action buttons and mode chips. */
private val InlineSpacing = 8.dp

/** Compact gap inside slot header and stepper controls. */
private val TightSpacing = 6.dp

/** Corner radius for individual [TemplateExerciseSlot] editor surfaces. */
private val SlotCornerRadius = 12.dp

/** Minimum touch-target width and height (`48.dp`) for all studio controls and steppers. */
private val TouchTargetMinSize = 48.dp

/** Horizontal content padding inside compact stepper and reorder buttons. */
private val CompactHorizontalPad = 8.dp

/** Vertical content padding inside compact stepper and reorder buttons. */
private val CompactVerticalPad = 4.dp

/** Minimum width keeping stepper value labels centered and aligned. */
private val ValueLabelWidth = 58.dp

/** Full flexible weight for expanding labels and scrollable regions. */
private const val FULL_WEIGHT = 1f

/** Single-line text cap for header title. */
private const val SINGLE_LINE = 1

/** Rest timer increment/decrement step in seconds. */
private const val REST_STEP_SECONDS = 15

/** Timed-circuit work and transition interval increment/decrement step in seconds. */
private const val INTERVAL_STEP_SECONDS = 5

/** Timed-circuit rounds increment/decrement step. */
private const val ROUND_STEP = 1

/** Target set count increment/decrement step. */
private const val SET_STEP = 1

/** Repetition count increment/decrement step. */
private const val REP_STEP = 1

/** Timed slot duration increment/decrement step in seconds. */
private const val TIMED_SLOT_STEP_SECONDS = 5

/** Default load increment/decrement step in pounds. */
private const val WEIGHT_STEP_LBS = 5.0

/** Slot reorder index step (`±1`). */
private const val REORDER_STEP = 1

/** First 0-based index in `draft.slots`. */
private const val FIRST_SLOT_INDEX = 0

/** Pixel phone viewport width in dp used by Compose Previews. */
private const val PREVIEW_WIDTH_DP = 411

/** Pixel phone viewport height in dp used by Compose Previews. */
private const val PREVIEW_HEIGHT_DP = 891

/**
 * Unidirectional callback bundle for the Phase 6 (`V0-06`) Program & Template Studio and Strength
 * Hub routine management actions.
 *
 * @property onOpenNewTemplate Opens a blank [TemplateStudioDraft] editor.
 * @property onOpenEditTemplate Opens [TemplateStudioDraft] pre-populated from `templateId`.
 * @property onCloseStudio Closes the studio editor without saving.
 * @property onUpdateTitle Updates the draft routine title.
 * @property onUpdateFocusBadge Updates the draft biomechanical focus badge.
 * @property onToggleTimedCircuit Switches between strength sets (`false`) and timed circuit (`true`).
 * @property onAdjustRestSeconds Adjusts default rest timer seconds by a signed delta.
 * @property onAdjustWorkSeconds Adjusts circuit work interval seconds by a signed delta.
 * @property onAdjustTransitionSeconds Adjusts circuit transition seconds by a signed delta.
 * @property onAdjustRoundsCount Adjusts circuit round count by a signed delta.
 * @property onAddSlot Appends an [ExerciseDefinition] to the draft's ordered slots.
 * @property onRemoveSlot Removes the slot at `slotIndex`.
 * @property onMoveSlot Moves the slot at `slotIndex` by signed `deltaOrder` (`-1` or `+1`).
 * @property onAdjustSlotSets Adjusts `targetSets` on `slotIndex`.
 * @property onAdjustSlotRepsOrSeconds Adjusts `targetRepsOrSeconds` on `slotIndex`.
 * @property onAdjustSlotWeight Adjusts `defaultWeightLbs` on `slotIndex`.
 * @property onToggleSlotWarmup Toggles `includeWarmupSet` on `slotIndex`.
 * @property onToggleSlotTopSet Toggles `includeTopSet` on `slotIndex`.
 * @property onSaveTemplate Persists the configured [TemplateStudioDraft] to Room.
 * @property onDuplicateTemplate Clones `templateId` into a new active routine.
 * @property onMoveTemplate Reorders `templateId` among active routines by signed `deltaOrder`.
 * @property onArchiveTemplate Archives `templateId` out of active Strength Hub cards.
 * @property onRestoreTemplate Restores `templateId` from the archive drawer.
 * @property onCreateCustomExercise Creates a custom exercise `(name, pattern, isTimed)` in Room.
 */
data class TemplateStudioCallbacks(
    val onOpenNewTemplate: () -> Unit = {},
    val onOpenEditTemplate: (String) -> Unit = {},
    val onCloseStudio: () -> Unit = {},
    val onUpdateTitle: (String) -> Unit = {},
    val onUpdateFocusBadge: (String) -> Unit = {},
    val onToggleTimedCircuit: (Boolean) -> Unit = {},
    val onAdjustRestSeconds: (Int) -> Unit = {},
    val onAdjustWorkSeconds: (Int) -> Unit = {},
    val onAdjustTransitionSeconds: (Int) -> Unit = {},
    val onAdjustRoundsCount: (Int) -> Unit = {},
    val onAddSlot: (ExerciseDefinition) -> Unit = {},
    val onRemoveSlot: (Int) -> Unit = {},
    val onMoveSlot: (Int, Int) -> Unit = { _, _ -> },
    val onAdjustSlotSets: (Int, Int) -> Unit = { _, _ -> },
    val onAdjustSlotRepsOrSeconds: (Int, Int) -> Unit = { _, _ -> },
    val onAdjustSlotWeight: (Int, Double) -> Unit = { _, _ -> },
    val onToggleSlotWarmup: (Int) -> Unit = {},
    val onToggleSlotTopSet: (Int) -> Unit = {},
    val onSaveTemplate: () -> Unit = {},
    val onDuplicateTemplate: (String) -> Unit = {},
    val onMoveTemplate: (String, Int) -> Unit = { _, _ -> },
    val onArchiveTemplate: (String) -> Unit = {},
    val onRestoreTemplate: (String) -> Unit = {},
    val onCreateCustomExercise: (String, MovementPattern, Boolean) -> Unit = { _, _, _ -> },
)

/**
 * Full-screen Phase 6 (`V0-06`) Program & Template Studio screen supporting routine creation,
 * editing, timed-circuit vs. strength mode configuration, ordered exercise slot steppers,
 * and modal [ExercisePickerSheet] selection with custom movement-pattern exercise creation.
 *
 * @param draft Active [TemplateStudioDraft] state rendered in the editor.
 * @param availableExercises Movement-Pattern Exercise Library entries available to add.
 * @param callbacks [TemplateStudioCallbacks] dispatching draft, navigation, and library mutations.
 * @param onOpenFeedback Optional callback opening the global in-app Feedback & Bug Reporter sheet.
 * @param modifier Optional [Modifier] applied to the full-screen root container.
 */
@Composable
fun TemplateStudioScreen(
    draft: TemplateStudioDraft,
    availableExercises: List<ExerciseDefinition>,
    callbacks: TemplateStudioCallbacks,
    onOpenFeedback: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var showExercisePicker by rememberSaveable(draft.editingTemplateId) { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .testTag("template_studio_screen"),
    ) {
        StudioStickyTopHeader(
            isEditing = draft.editingTemplateId != null,
            canSave = draft.canSave,
            onBack = callbacks.onCloseStudio,
            onOpenFeedback = onOpenFeedback,
            onSave = callbacks.onSaveTemplate,
        )
        HorizontalDivider()
        StudioScrollableBody(
            draft = draft,
            callbacks = callbacks,
            onOpenPicker = { showExercisePicker = true },
            modifier = Modifier.weight(FULL_WEIGHT).fillMaxWidth(),
        )
    }

    if (showExercisePicker) {
        ExercisePickerSheet(
            availableExercises = availableExercises,
            onSelectExercise = { exercise ->
                callbacks.onAddSlot(exercise)
                showExercisePicker = false
            },
            onDismiss = { showExercisePicker = false },
            onCreateCustomExercise = { name, pattern, isTimed ->
                callbacks.onCreateCustomExercise(name, pattern, isTimed)
                showExercisePicker = false
            },
        )
    }
}

/**
 * Sticky top header inside [TemplateStudioScreen] pairing the back icon button, the
 * `"New Routine"` / `"Edit Routine"` title, an optional feedback icon button, and the `"Save"` button.
 *
 * @param isEditing `true` when editing an existing template; `false` for a new routine.
 * @param canSave Whether [TemplateStudioDraft.canSave] allows saving.
 * @param onBack Callback closing the studio screen.
 * @param onOpenFeedback Optional callback opening the global in-app Feedback & Bug Reporter sheet.
 * @param onSave Callback persisting the configured template draft.
 */
@Composable
private fun StudioStickyTopHeader(
    isEditing: Boolean,
    canSave: Boolean,
    onBack: () -> Unit,
    onOpenFeedback: (() -> Unit)?,
    onSave: () -> Unit,
) {
    Surface(
        tonalElevation = TopBarElevation,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = TopBarHorizontalPadding, vertical = TopBarVerticalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .defaultMinSize(TouchTargetMinSize, TouchTargetMinSize)
                    .testTag("studio_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to Strength",
                )
            }
            Text(
                text = if (isEditing) "Edit Routine" else "New Routine",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = SINGLE_LINE,
                modifier = Modifier.weight(FULL_WEIGHT),
            )
            if (onOpenFeedback != null) {
                TopBarFeedbackIconButton(onOpenFeedback = onOpenFeedback)
            }
            Button(
                onClick = onSave,
                enabled = canSave,
                colors = ButtonDefaults.buttonColors(
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                modifier = Modifier.defaultMinSize(minHeight = TouchTargetMinSize).testTag("save_template_studio_button"),
            ) {
                Text(text = "Save")
            }
        }
    }
}

/**
 * Vertically scrollable editor body inside [TemplateStudioScreen] so inputs stay reachable.
 *
 * @param draft Active [TemplateStudioDraft] snapshot.
 * @param callbacks [TemplateStudioCallbacks] handling field, timer, and slot edits.
 * @param onOpenPicker Callback opening [ExercisePickerSheet].
 * @param modifier [Modifier] sizing the scrollable column inside the parent layout.
 */
@Composable
private fun StudioScrollableBody(
    draft: TemplateStudioDraft,
    callbacks: TemplateStudioCallbacks,
    onOpenPicker: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(StudioSectionSpacing),
    ) {
        StudioMetadataFields(draft = draft, callbacks = callbacks)
        StudioFormatAndTimerControls(draft = draft, callbacks = callbacks)
        HorizontalDivider()
        StudioSlotsListSection(draft = draft, callbacks = callbacks)
        OutlinedButton(
            onClick = onOpenPicker,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = TouchTargetMinSize)
                .testTag("studio_open_picker_button"),
        ) {
            Text(text = "+ Add Exercise")
        }
    }
}

/**
 * Renders editable Routine Title and Movement Focus Badge text fields.
 *
 * @param draft Active [TemplateStudioDraft] snapshot.
 * @param callbacks [TemplateStudioCallbacks] handling text updates.
 */
@Composable
private fun StudioMetadataFields(
    draft: TemplateStudioDraft,
    callbacks: TemplateStudioCallbacks,
) {
    Column(verticalArrangement = Arrangement.spacedBy(SlotItemSpacing)) {
        OutlinedTextField(
            value = draft.title,
            onValueChange = callbacks.onUpdateTitle,
            label = { Text("Routine Title") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("studio_title_input"),
        )
        OutlinedTextField(
            value = draft.focusBadge,
            onValueChange = callbacks.onUpdateFocusBadge,
            label = { Text("Movement Focus Badge") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("studio_focus_badge_input"),
        )
    }
}

/**
 * Renders the Strength vs. Timed Circuit mode chips and corresponding haptics-only timer steppers.
 *
 * @param draft Active [TemplateStudioDraft] snapshot.
 * @param callbacks [TemplateStudioCallbacks] handling mode and duration adjustments.
 */
@Composable
private fun StudioFormatAndTimerControls(
    draft: TemplateStudioDraft,
    callbacks: TemplateStudioCallbacks,
) {
    Column(verticalArrangement = Arrangement.spacedBy(SlotItemSpacing)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(InlineSpacing)) {
            FilterChip(
                selected = !draft.isTimedCircuit,
                onClick = { callbacks.onToggleTimedCircuit(false) },
                label = { Text("Strength (Sets × Reps)") },
                modifier = Modifier.testTag("studio_mode_strength_chip"),
            )
            FilterChip(
                selected = draft.isTimedCircuit,
                onClick = { callbacks.onToggleTimedCircuit(true) },
                label = { Text("Timed Circuit") },
                modifier = Modifier.testTag("studio_mode_circuit_chip"),
            )
        }
        StudioStepperLine(
            caption = "Default Rest",
            valueLabel = "${draft.restSeconds}s",
            minusTag = "studio_rest_minus",
            plusTag = "studio_rest_plus",
            onMinus = { callbacks.onAdjustRestSeconds(-REST_STEP_SECONDS) },
            onPlus = { callbacks.onAdjustRestSeconds(REST_STEP_SECONDS) },
        )
        if (draft.isTimedCircuit) {
            StudioCircuitIntervalSteppers(draft = draft, callbacks = callbacks)
        }
    }
}

/**
 * Renders Work, Transition, and Rounds steppers when `draft.isTimedCircuit` is enabled.
 *
 * @param draft Active [TemplateStudioDraft] snapshot.
 * @param callbacks [TemplateStudioCallbacks] handling circuit interval updates.
 */
@Composable
private fun StudioCircuitIntervalSteppers(
    draft: TemplateStudioDraft,
    callbacks: TemplateStudioCallbacks,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TightSpacing)) {
        StudioStepperLine(
            caption = "Work Station",
            valueLabel = "${draft.workSeconds}s",
            minusTag = "studio_work_minus",
            plusTag = "studio_work_plus",
            onMinus = { callbacks.onAdjustWorkSeconds(-INTERVAL_STEP_SECONDS) },
            onPlus = { callbacks.onAdjustWorkSeconds(INTERVAL_STEP_SECONDS) },
        )
        StudioStepperLine(
            caption = "Jump Rope / Transition",
            valueLabel = "${draft.transitionSeconds}s",
            minusTag = "studio_transition_minus",
            plusTag = "studio_transition_plus",
            onMinus = { callbacks.onAdjustTransitionSeconds(-INTERVAL_STEP_SECONDS) },
            onPlus = { callbacks.onAdjustTransitionSeconds(INTERVAL_STEP_SECONDS) },
        )
        StudioStepperLine(
            caption = "Circuit Rounds",
            valueLabel = "${draft.roundsCount}×",
            minusTag = "studio_rounds_minus",
            plusTag = "studio_rounds_plus",
            onMinus = { callbacks.onAdjustRoundsCount(-ROUND_STEP) },
            onPlus = { callbacks.onAdjustRoundsCount(ROUND_STEP) },
        )
    }
}

/**
 * Renders the ordered [TemplateExerciseSlot] list inside the studio editor.
 *
 * @param draft Active [TemplateStudioDraft] containing ordered slots.
 * @param callbacks [TemplateStudioCallbacks] handling slot edits, reordering, and deletion.
 */
@Composable
private fun StudioSlotsListSection(
    draft: TemplateStudioDraft,
    callbacks: TemplateStudioCallbacks,
) {
    Column(verticalArrangement = Arrangement.spacedBy(SlotItemSpacing)) {
        Text(
            text = "Blueprint Movements (${draft.slots.size})",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (draft.slots.isEmpty()) {
            Text(
                text = "Tap + Add Exercise below to choose from the Movement-Pattern Library or create a custom exercise.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val lastIndex = draft.slots.lastIndex
        draft.slots.forEachIndexed { index, slot ->
            StudioSlotEditorCard(slot = slot, slotIndex = index, lastIndex = lastIndex, callbacks = callbacks)
        }
    }
}

/**
 * Editable card for a single [TemplateExerciseSlot] inside [TemplateStudioScreen].
 *
 * @param slot [TemplateExerciseSlot] configuration at [slotIndex].
 * @param slotIndex 0-based index of the slot in the draft.
 * @param lastIndex Last 0-based index in `draft.slots`.
 * @param callbacks [TemplateStudioCallbacks] dispatching slot updates.
 */
@Composable
private fun StudioSlotEditorCard(
    slot: TemplateExerciseSlot,
    slotIndex: Int,
    lastIndex: Int,
    callbacks: TemplateStudioCallbacks,
) {
    Surface(
        shape = RoundedCornerShape(SlotCornerRadius),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().testTag("studio_slot_$slotIndex"),
    ) {
        Column(modifier = Modifier.padding(SlotCardPadding), verticalArrangement = Arrangement.spacedBy(TightSpacing)) {
            StudioSlotHeaderRow(slot = slot, slotIndex = slotIndex, lastIndex = lastIndex, callbacks = callbacks)
            StudioSlotVolumeSteppers(slot = slot, slotIndex = slotIndex, callbacks = callbacks)
            if (!slot.isTimed) {
                StudioSlotRampingChipsRow(slot = slot, slotIndex = slotIndex, callbacks = callbacks)
            }
        }
    }
}

/**
 * Top header row inside [StudioSlotEditorCard] pairing title + pattern with `↑`, `↓`, and `✕` remove.
 *
 * @param slot [TemplateExerciseSlot] metadata.
 * @param slotIndex 0-based index of the slot.
 * @param lastIndex Last 0-based index in `draft.slots`.
 * @param callbacks [TemplateStudioCallbacks] dispatching move and remove events.
 */
@Composable
private fun StudioSlotHeaderRow(
    slot: TemplateExerciseSlot,
    slotIndex: Int,
    lastIndex: Int,
    callbacks: TemplateStudioCallbacks,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TightSpacing),
    ) {
        Column(modifier = Modifier.weight(FULL_WEIGHT)) {
            Text(text = "${slotIndex + 1}. ${slot.exerciseName}", style = MaterialTheme.typography.titleSmall)
            Text(
                text = slot.movementPattern.displayLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        StudioTouchButton("↑", "studio_slot_up_$slotIndex", enabled = slotIndex > FIRST_SLOT_INDEX) {
            callbacks.onMoveSlot(slotIndex, -REORDER_STEP)
        }
        StudioTouchButton("↓", "studio_slot_down_$slotIndex", enabled = slotIndex < lastIndex) {
            callbacks.onMoveSlot(slotIndex, REORDER_STEP)
        }
        StudioTouchButton("✕", "studio_slot_remove_$slotIndex") {
            callbacks.onRemoveSlot(slotIndex)
        }
    }
}

/**
 * Renders Sets, Reps/Seconds, and Default Load steppers for [slot].
 *
 * @param slot [TemplateExerciseSlot] values.
 * @param slotIndex 0-based index of the slot.
 * @param callbacks [TemplateStudioCallbacks] dispatching stepper changes.
 */
@Composable
private fun StudioSlotVolumeSteppers(
    slot: TemplateExerciseSlot,
    slotIndex: Int,
    callbacks: TemplateStudioCallbacks,
) {
    val repStep = if (slot.isTimed) TIMED_SLOT_STEP_SECONDS else REP_STEP
    val repLabel = if (slot.isTimed) "${slot.targetRepsOrSeconds}s" else "${slot.targetRepsOrSeconds} reps"
    val loadLabel = "${StrengthMetrics.formatWeightLabel(slot.defaultWeightLbs)} lb"
    Column(verticalArrangement = Arrangement.spacedBy(TightSpacing)) {
        StudioStepperLine(
            caption = "Sets",
            valueLabel = "${slot.targetSets} sets",
            minusTag = "studio_slot_sets_minus_$slotIndex",
            plusTag = "studio_slot_sets_plus_$slotIndex",
            onMinus = { callbacks.onAdjustSlotSets(slotIndex, -SET_STEP) },
            onPlus = { callbacks.onAdjustSlotSets(slotIndex, SET_STEP) },
        )
        StudioStepperLine(
            caption = if (slot.isTimed) "Duration" else "Target Reps",
            valueLabel = repLabel,
            minusTag = "studio_slot_reps_minus_$slotIndex",
            plusTag = "studio_slot_reps_plus_$slotIndex",
            onMinus = { callbacks.onAdjustSlotRepsOrSeconds(slotIndex, -repStep) },
            onPlus = { callbacks.onAdjustSlotRepsOrSeconds(slotIndex, repStep) },
        )
        StudioStepperLine(
            caption = "Default Load",
            valueLabel = loadLabel,
            minusTag = "studio_slot_weight_minus_$slotIndex",
            plusTag = "studio_slot_weight_plus_$slotIndex",
            onMinus = { callbacks.onAdjustSlotWeight(slotIndex, -WEIGHT_STEP_LBS) },
            onPlus = { callbacks.onAdjustSlotWeight(slotIndex, WEIGHT_STEP_LBS) },
        )
    }
}

/**
 * Renders `"Warm-up Set"` and `"Top Set"` toggle chips on non-timed strength slots.
 *
 * @param slot [TemplateExerciseSlot] providing current ramping flags.
 * @param slotIndex 0-based index of the slot.
 * @param callbacks [TemplateStudioCallbacks] dispatching flag toggles.
 */
@Composable
private fun StudioSlotRampingChipsRow(
    slot: TemplateExerciseSlot,
    slotIndex: Int,
    callbacks: TemplateStudioCallbacks,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(InlineSpacing)) {
        FilterChip(
            selected = slot.includeWarmupSet,
            onClick = { callbacks.onToggleSlotWarmup(slotIndex) },
            label = { Text("Warm-up Set") },
            modifier = Modifier.testTag("studio_slot_warmup_$slotIndex"),
        )
        FilterChip(
            selected = slot.includeTopSet,
            onClick = { callbacks.onToggleSlotTopSet(slotIndex) },
            label = { Text("Top Set") },
            modifier = Modifier.testTag("studio_slot_top_$slotIndex"),
        )
    }
}

/**
 * Reusable single-line label + `[−]` value `[+]` stepper row inside [TemplateStudioScreen].
 *
 * @param caption Left-aligned setting or slot parameter label.
 * @param valueLabel Formatted current value string.
 * @param minusTag Deterministic Compose `testTag` for the decrement button.
 * @param plusTag Deterministic Compose `testTag` for the increment button.
 * @param onMinus Callback invoked on decrement.
 * @param onPlus Callback invoked on increment.
 */
@Composable
private fun StudioStepperLine(
    caption: String,
    valueLabel: String,
    minusTag: String,
    plusTag: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TightSpacing),
    ) {
        Text(text = caption, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(FULL_WEIGHT))
        StudioTouchButton("−", minusTag, onClick = onMinus)
        Text(
            text = valueLabel,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.defaultMinSize(minWidth = ValueLabelWidth),
        )
        StudioTouchButton("+", plusTag, onClick = onPlus)
    }
}

/**
 * Accessible `48.dp` min-height outlined stepper/reorder button inside [TemplateStudioScreen].
 *
 * @param label Short button symbol or text.
 * @param tag Deterministic Compose `testTag`.
 * @param enabled Whether the button accepts clicks.
 * @param onClick Click handler.
 */
@Composable
private fun StudioTouchButton(
    label: String,
    tag: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = CompactHorizontalPad, vertical = CompactVerticalPad),
        modifier = Modifier.defaultMinSize(TouchTargetMinSize, TouchTargetMinSize).testTag(tag),
    ) {
        Text(text = label, style = MaterialTheme.typography.labelMedium)
    }
}

/**
 * Builds a sample [TemplateStudioDraft] from the pre-seeded Heavy Bench template for Previews.
 */
private fun buildPreviewStudioDraft(): TemplateStudioDraft {
    val sampleTemplate = StrengthSeedCatalog.defaultTemplates().first()
    return TemplateStudioDraft(
        editingTemplateId = sampleTemplate.templateId,
        title = sampleTemplate.title,
        focusBadge = sampleTemplate.focusBadge,
        restSeconds = sampleTemplate.restSeconds,
        slots = sampleTemplate.slots.take(2),
    )
}

/**
 * Light-mode Pixel phone Compose Preview for [TemplateStudioScreen].
 */
@Preview(name = "Template Studio - Light", widthDp = PREVIEW_WIDTH_DP, heightDp = PREVIEW_HEIGHT_DP, showBackground = true)
@Composable
private fun TemplateStudioScreenLightPreview() {
    FitTheme(darkTheme = false) {
        Surface {
            TemplateStudioScreen(
                draft = buildPreviewStudioDraft(),
                availableExercises = StrengthSeedCatalog.defaultExercises(),
                callbacks = TemplateStudioCallbacks(),
            )
        }
    }
}

/**
 * Dark-mode Pixel phone Compose Preview for [TemplateStudioScreen].
 */
@Preview(name = "Template Studio - Dark", widthDp = PREVIEW_WIDTH_DP, heightDp = PREVIEW_HEIGHT_DP, showBackground = true)
@Composable
private fun TemplateStudioScreenDarkPreview() {
    FitTheme(darkTheme = true) {
        Surface {
            TemplateStudioScreen(
                draft = buildPreviewStudioDraft(),
                availableExercises = StrengthSeedCatalog.defaultExercises(),
                callbacks = TemplateStudioCallbacks(),
            )
        }
    }
}
