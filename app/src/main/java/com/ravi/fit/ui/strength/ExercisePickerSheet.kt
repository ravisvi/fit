package com.ravi.fit.ui.strength

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.strength.ExerciseDefinition
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.ui.theme.FitTheme

/** Horizontal padding inside the Exercise Picker modal bottom sheet. */
private val SheetHorizontalPadding = 16.dp

/** Bottom padding inside the Exercise Picker modal bottom sheet. */
private val SheetBottomPadding = 24.dp

/** Vertical spacing between major sections inside the picker sheet. */
private val SectionSpacing = 12.dp

/** Compact vertical and horizontal spacing between list items and filter chips. */
private val TightSpacing = 6.dp

/** Standard horizontal spacing inside action rows. */
private val InlineSpacing = 8.dp

/** Internal padding inside the custom exercise creator surface. */
private val CreatorCardPadding = 12.dp

/** Corner radius for the custom exercise creator container. */
private val CreatorCornerRadius = 12.dp

/** Minimum touch-target height (`48.dp`) for interactive buttons inside the picker sheet. */
private val TouchTargetMinHeight = 48.dp

/** Horizontal padding inside exercise picker option buttons. */
private val OptionHorizontalPadding = 12.dp

/** Vertical padding inside exercise picker option buttons. */
private val OptionVerticalPadding = 8.dp

/** Flexible weight assigned to expanding titles and labels. */
private const val FLEX_WEIGHT = 1f

/** Single-line text constraint for compact labels and badges. */
private const val SINGLE_LINE = 1

/** Pixel phone viewport width in dp used by Compose Previews. */
private const val PREVIEW_WIDTH_DP = 411

/**
 * Reusable Material 3 [ModalBottomSheet] for searching, filtering by [MovementPattern],
 * selecting an [ExerciseDefinition], and optionally creating a custom movement-pattern exercise.
 *
 * @param availableExercises Movement-Pattern Exercise Library entries to browse and filter.
 * @param onSelectExercise Callback invoked when an existing [ExerciseDefinition] is tapped.
 * @param onDismiss Callback invoked when the sheet is dismissed or closed.
 * @param onCreateCustomExercise Optional callback `(name, pattern, isTimed)` enabling custom exercise creation.
 * @param title Header title displayed at the top of the sheet.
 * @param customSubmitLabel Action label shown on the custom-exercise submit button.
 * @param modifier Optional [Modifier] applied to the [ModalBottomSheet].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExercisePickerSheet(
    availableExercises: List<ExerciseDefinition>,
    onSelectExercise: (ExerciseDefinition) -> Unit,
    onDismiss: () -> Unit,
    onCreateCustomExercise: ((String, MovementPattern, Boolean) -> Unit)? = null,
    title: String = "Exercise Library",
    customSubmitLabel: String = "Create & Add",
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier.testTag("exercise_picker_sheet"),
    ) {
        ExercisePickerSheetContent(
            availableExercises = availableExercises,
            onSelectExercise = onSelectExercise,
            onDismiss = onDismiss,
            onCreateCustomExercise = onCreateCustomExercise,
            title = title,
            customSubmitLabel = customSubmitLabel,
        )
    }
}

/**
 * Scrollable inner body of [ExercisePickerSheet] containing search input, pattern filter chips,
 * filtered exercise buttons, and the expandable custom exercise creator.
 *
 * @param availableExercises Complete Movement-Pattern Exercise Library entries.
 * @param onSelectExercise Callback invoked when an exercise option is chosen.
 * @param onDismiss Callback invoked when `"Close"` is pressed.
 * @param onCreateCustomExercise Optional callback creating and adding a custom exercise.
 * @param title Sheet header title text.
 * @param customSubmitLabel Label displayed on the custom exercise creation submit button.
 */
@Composable
private fun ExercisePickerSheetContent(
    availableExercises: List<ExerciseDefinition>,
    onSelectExercise: (ExerciseDefinition) -> Unit,
    onDismiss: () -> Unit,
    onCreateCustomExercise: ((String, MovementPattern, Boolean) -> Unit)?,
    title: String = "Exercise Library",
    customSubmitLabel: String = "Create & Add",
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedPattern by rememberSaveable { mutableStateOf<MovementPattern?>(null) }
    var showCustomCreator by rememberSaveable { mutableStateOf(false) }
    val filteredExercises = filterExercises(
        exercises = availableExercises,
        searchQuery = searchQuery,
        selectedPattern = selectedPattern,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(start = SheetHorizontalPadding, end = SheetHorizontalPadding, bottom = SheetBottomPadding),
        verticalArrangement = Arrangement.spacedBy(SectionSpacing),
    ) {
        PickerSheetHeader(title = title, onDismiss = onDismiss)
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            label = { Text("Search exercises or pattern") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("exercise_picker_search_input"),
        )
        PickerPatternFilterStrip(
            selectedPattern = selectedPattern,
            onSelectPattern = { selectedPattern = it },
        )
        PickerExerciseOptionsList(
            exercises = filteredExercises,
            hasCustomCreator = onCreateCustomExercise != null,
            onSelectExercise = onSelectExercise,
        )
        if (onCreateCustomExercise != null) {
            HorizontalDivider()
            CustomExerciseExpandableSection(
                showCreator = showCustomCreator,
                initialPattern = selectedPattern ?: MovementPattern.HORIZONTAL_PUSH,
                onToggleCreator = { showCustomCreator = !showCustomCreator },
                onCreateCustomExercise = onCreateCustomExercise,
                submitLabel = customSubmitLabel,
            )
        }
    }
}

/**
 * Top header row of [ExercisePickerSheetContent] pairing [title] with a `"Close"` button.
 *
 * @param title Header title displayed on the left side of the row.
 * @param onDismiss Callback invoked when `"Close"` is clicked.
 */
@Composable
private fun PickerSheetHeader(
    title: String,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(FLEX_WEIGHT),
        )
        TextButton(
            onClick = onDismiss,
            modifier = Modifier.defaultMinSize(minHeight = TouchTargetMinHeight).testTag("exercise_picker_close_button"),
        ) {
            Text(text = "Close")
        }
    }
}

/**
 * Horizontally scrollable [MovementPattern] filter chip strip (`"All"` plus all 8 patterns).
 *
 * @param selectedPattern Currently selected [MovementPattern] filter, or `null` for all.
 * @param onSelectPattern Callback invoked when a filter chip is tapped.
 */
@Composable
private fun PickerPatternFilterStrip(
    selectedPattern: MovementPattern?,
    onSelectPattern: (MovementPattern?) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(TightSpacing),
    ) {
        FilterChip(
            selected = selectedPattern == null,
            onClick = { onSelectPattern(null) },
            label = { Text("All") },
            modifier = Modifier.testTag("exercise_picker_filter_ALL"),
        )
        MovementPattern.entries.forEach { pattern ->
            FilterChip(
                selected = selectedPattern == pattern,
                onClick = { onSelectPattern(pattern) },
                label = { Text(pattern.displayLabel) },
                modifier = Modifier.testTag("exercise_picker_filter_${pattern.name}"),
            )
        }
    }
}

/**
 * Renders the filtered [ExerciseDefinition] list or an empty-search guidance message.
 *
 * @param exercises Filtered exercises matching query and movement pattern.
 * @param hasCustomCreator Whether custom exercise creation is available below the list.
 * @param onSelectExercise Callback invoked when an exercise button is tapped.
 */
@Composable
private fun PickerExerciseOptionsList(
    exercises: List<ExerciseDefinition>,
    hasCustomCreator: Boolean,
    onSelectExercise: (ExerciseDefinition) -> Unit,
) {
    if (exercises.isEmpty()) {
        val emptyMessage = if (hasCustomCreator) {
            "No matching exercises found. Try clearing filters or create a custom exercise below."
        } else {
            "No matching exercises found. Try clearing filters."
        }
        Text(
            text = emptyMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(TightSpacing)) {
        exercises.forEach { exercise ->
            PickerExerciseOptionButton(exercise = exercise, onSelect = { onSelectExercise(exercise) })
        }
    }
}

/**
 * Single `48.dp` min-height exercise option button inside [PickerExerciseOptionsList].
 *
 * @param exercise [ExerciseDefinition] represented by this button.
 * @param onSelect Click handler selecting [exercise].
 */
@Composable
private fun PickerExerciseOptionButton(
    exercise: ExerciseDefinition,
    onSelect: () -> Unit,
) {
    val patternSuffix = if (exercise.isTimedDefault) {
        "${exercise.movementPattern.displayLabel} • Timed"
    } else {
        exercise.movementPattern.displayLabel
    }
    OutlinedButton(
        onClick = onSelect,
        contentPadding = PaddingValues(horizontal = OptionHorizontalPadding, vertical = OptionVerticalPadding),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = TouchTargetMinHeight)
            .testTag("exercise_picker_option_${exercise.exerciseId}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
        ) {
            Text(
                text = exercise.name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = SINGLE_LINE,
                modifier = Modifier.weight(FLEX_WEIGHT),
            )
            Text(
                text = patternSuffix,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = SINGLE_LINE,
            )
        }
    }
}

/**
 * Expandable `"Create Custom Exercise"` toggle and inline creation form inside [ExercisePickerSheetContent].
 *
 * @param showCreator Whether the custom exercise creator panel is currently expanded.
 * @param initialPattern Default [MovementPattern] category pre-selected from the active filter.
 * @param onToggleCreator Callback toggling [showCreator].
 * @param onCreateCustomExercise Callback invoked with `(name, pattern, isTimed)` on submit.
 * @param submitLabel Label displayed on the custom exercise creation submit button.
 */
@Composable
private fun CustomExerciseExpandableSection(
    showCreator: Boolean,
    initialPattern: MovementPattern,
    onToggleCreator: () -> Unit,
    onCreateCustomExercise: (String, MovementPattern, Boolean) -> Unit,
    submitLabel: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TightSpacing)) {
        OutlinedButton(
            onClick = onToggleCreator,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("studio_toggle_custom_exercise_button"),
        ) {
            Text(text = if (showCreator) "Hide Custom Exercise" else "+ Create Custom Exercise")
        }
        if (showCreator) {
            CustomExerciseCreatorPanel(
                initialPattern = initialPattern,
                submitLabel = submitLabel,
                onCreate = { name, pattern, isTimed ->
                    onCreateCustomExercise(name, pattern, isTimed)
                    onToggleCreator()
                },
            )
        }
    }
}

/**
 * Inline form creating a brand-new [ExerciseDefinition] tagged with a [MovementPattern].
 *
 * @param initialPattern Default [MovementPattern] category pre-selected when opened.
 * @param submitLabel Text shown on the submit button (e.g., `"Create & Add"` or `"Create & Swap"`).
 * @param onCreate Callback invoked with `(name, pattern, isTimedDefault)` on submit.
 */
@Composable
private fun CustomExerciseCreatorPanel(
    initialPattern: MovementPattern,
    submitLabel: String,
    onCreate: (String, MovementPattern, Boolean) -> Unit,
) {
    var customName by rememberSaveable { mutableStateOf("") }
    var customPattern by rememberSaveable(initialPattern) { mutableStateOf(initialPattern) }
    var isTimed by rememberSaveable { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(CreatorCornerRadius),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = Modifier.fillMaxWidth().testTag("custom_exercise_creator_panel"),
    ) {
        Column(modifier = Modifier.padding(CreatorCardPadding), verticalArrangement = Arrangement.spacedBy(InlineSpacing)) {
            Text(text = "Create Custom Movement-Pattern Exercise", style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(
                value = customName,
                onValueChange = { customName = it },
                label = { Text("Exercise Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("custom_exercise_name_input"),
            )
            CustomPatternSelectionStrip(selected = customPattern, onSelect = { customPattern = it })
            CustomTimedModeAndSubmitRow(
                customName = customName,
                isTimed = isTimed,
                submitLabel = submitLabel,
                onToggleTimed = { isTimed = !isTimed },
                onSubmit = {
                    onCreate(customName, customPattern, isTimed)
                    customName = ""
                },
            )
        }
    }
}

/**
 * Horizontally scrollable [MovementPattern] selector strip inside [CustomExerciseCreatorPanel].
 *
 * @param selected Currently chosen [MovementPattern].
 * @param onSelect Callback updating the chosen [MovementPattern].
 */
@Composable
private fun CustomPatternSelectionStrip(
    selected: MovementPattern,
    onSelect: (MovementPattern) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(TightSpacing),
    ) {
        MovementPattern.entries.forEach { pattern ->
            FilterChip(
                selected = selected == pattern,
                onClick = { onSelect(pattern) },
                label = { Text(pattern.displayLabel) },
                modifier = Modifier.testTag("custom_exercise_pattern_${pattern.name}"),
            )
        }
    }
}

/**
 * Bottom row inside [CustomExerciseCreatorPanel] pairing the Timed Hold toggle with `"Create & Add"`.
 *
 * @param customName Current text entered for the custom exercise name.
 * @param isTimed Whether the custom exercise defaults to timed seconds.
 * @param submitLabel Label displayed on the primary submit button.
 * @param onToggleTimed Toggles [isTimed].
 * @param onSubmit Invoked when [submitLabel] is clicked.
 */
@Composable
private fun CustomTimedModeAndSubmitRow(
    customName: String,
    isTimed: Boolean,
    submitLabel: String,
    onToggleTimed: () -> Unit,
    onSubmit: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
    ) {
        FilterChip(
            selected = isTimed,
            onClick = onToggleTimed,
            label = { Text(if (isTimed) "Timed (sec)" else "Reps") },
            modifier = Modifier.testTag("custom_exercise_timed_chip"),
        )
        Spacer(modifier = Modifier.weight(FLEX_WEIGHT))
        Button(
            onClick = onSubmit,
            enabled = customName.isNotBlank(),
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("create_custom_exercise_submit_button"),
        ) {
            Text(submitLabel)
        }
    }
}

/**
 * Filters [exercises] by case-insensitive [searchQuery] (matching name or movement pattern label)
 * and optional [selectedPattern].
 *
 * @param exercises Full exercise catalog to filter.
 * @param searchQuery User-entered search string.
 * @param selectedPattern Optional [MovementPattern] filter, or `null` for all patterns.
 */
private fun filterExercises(
    exercises: List<ExerciseDefinition>,
    searchQuery: String,
    selectedPattern: MovementPattern?,
): List<ExerciseDefinition> {
    val trimmedQuery = searchQuery.trim()
    return exercises.filter { exercise ->
        val matchesPattern = selectedPattern == null || exercise.movementPattern == selectedPattern
        val matchesQuery = trimmedQuery.isEmpty() ||
            exercise.name.contains(trimmedQuery, ignoreCase = true) ||
            exercise.movementPattern.displayLabel.contains(trimmedQuery, ignoreCase = true)
        matchesPattern && matchesQuery
    }
}

/**
 * Light-mode Compose Preview of [ExercisePickerSheetContent].
 */
@Preview(name = "Exercise Picker Content - Light", widthDp = PREVIEW_WIDTH_DP, showBackground = true)
@Composable
private fun ExercisePickerContentLightPreview() {
    FitTheme(darkTheme = false) {
        Surface {
            ExercisePickerSheetContent(
                availableExercises = StrengthSeedCatalog.defaultExercises().take(6),
                onSelectExercise = {},
                onDismiss = {},
                onCreateCustomExercise = { _, _, _ -> },
            )
        }
    }
}
