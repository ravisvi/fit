package com.ravi.fit

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ravi.fit.ui.theme.FitTheme

private val SCREEN_HORIZONTAL_PADDING = 20.dp
private val SCREEN_VERTICAL_PADDING = 16.dp
private val SECTION_SPACING = 16.dp
private val INTRO_ITEM_SPACING = 8.dp
private val CARD_CONTENT_PADDING = 16.dp
private val CARD_ITEM_SPACING = 10.dp
private val HEADER_ROW_SPACING = 12.dp
private val BADGE_HORIZONTAL_PADDING = 10.dp
private val BADGE_VERTICAL_PADDING = 4.dp
private val ICON_CONTAINER_SIZE = 40.dp
private val ICON_SIZE = 20.dp
private const val HEADER_TITLE_WEIGHT = 1f

/**
 * Displays the Android Health Connect permissions privacy rationale to the user when invoked by
 * the system permission controller or app settings.
 */
class PermissionsRationaleActivity : ComponentActivity() {
    /**
     * Initializes edge-to-edge window insets and mounts [PermissionsRationaleScreen].
     *
     * @param savedInstanceState Previously saved instance bundle, or null on first creation.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FitTheme {
                PermissionsRationaleScreen(onClose = { finish() })
            }
        }
    }
}

/**
 * Describes a single Health Connect data-usage or privacy card shown on the rationale screen.
 *
 * @property title Short heading identifying the permission group or guarantee.
 * @property badgeLabel Compact tag indicating the access scope (`READ`, `WRITE`, or `LOCAL`).
 * @property summary Plain-language explanation of how Fit uses or protects the data.
 * @property icon Leading Material icon paired with the card header.
 */
private data class RationaleSection(
    val title: String,
    val badgeLabel: String,
    val summary: String,
    val icon: ImageVector,
)

/**
 * Full-screen Material 3 Health Connect privacy rationale explaining read, write, and local-only guarantees.
 *
 * @param onClose Callback invoked when the user dismisses the rationale screen.
 * @param modifier Optional layout [Modifier] applied to the root [Scaffold].
 */
@Composable
fun PermissionsRationaleScreen(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sections = remember { buildRationaleSections() }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = { RationaleTopBar(onClose = onClose) },
        bottomBar = { RationaleBottomBar(onClose = onClose) },
    ) { innerPadding ->
        RationaleScrollContent(
            sections = sections,
            contentPadding = innerPadding,
        )
    }
}

/**
 * Builds the ordered list of Health Connect permission and privacy rationale sections.
 */
private fun buildRationaleSections(): List<RationaleSection> {
    return listOf(
        RationaleSection(
            title = "Read Exercise, Heart Rate, Distance & Speed",
            badgeLabel = "READ",
            summary = "Scores Fitbit Pixel Watch 3 runs synced to Health Connect for Zone 2 " +
                "(126–144 BPM) adherence, Efficiency Factor (Speed ÷ HR), and Cardiac Drift (Pa:HR %).",
            icon = Icons.Default.Favorite,
        ),
        RationaleSection(
            title = "Write Strength & Circuit Workouts",
            badgeLabel = "WRITE",
            summary = "Saves logged strength and timed-circuit sessions into Health Connect so " +
                "your running and lifting history stays in one unified workout record.",
            icon = Icons.Default.CheckCircle,
        ),
        RationaleSection(
            title = "Local-Only & Zero Audio Interruption",
            badgeLabel = "LOCAL",
            summary = "All workout and biometric records remain strictly on your Pixel phone with " +
                "zero cloud uploads. Rest and circuit timers use haptics and visual cues only, " +
                "never interrupting Nike Run Club, music, or podcasts.",
            icon = Icons.Default.Lock,
        ),
    )
}

/**
 * Renders the top app bar with the screen title and a close icon button.
 *
 * @param onClose Callback invoked when the close button is tapped.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RationaleTopBar(
    onClose: () -> Unit,
) {
    TopAppBar(
        title = {
            Text(
                text = "Health Connect Privacy",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        navigationIcon = {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close privacy rationale",
                )
            }
        },
    )
}

/**
 * Renders the scrollable body containing the intro summary and all [RationaleSection] cards.
 *
 * @param sections Ordered list of rationale cards to display.
 * @param contentPadding Inset padding supplied by the enclosing [Scaffold].
 */
@Composable
private fun RationaleScrollContent(
    sections: List<RationaleSection>,
    contentPadding: PaddingValues,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = SCREEN_HORIZONTAL_PADDING,
                vertical = SCREEN_VERTICAL_PADDING,
            ),
        verticalArrangement = Arrangement.spacedBy(SECTION_SPACING),
    ) {
        RationaleIntroHeader()
        sections.forEach { section ->
            RationaleSectionCard(section = section)
        }
    }
}

/**
 * Displays the introductory headline explaining why Fit connects to Android Health Connect.
 */
@Composable
private fun RationaleIntroHeader() {
    Column(
        verticalArrangement = Arrangement.spacedBy(INTRO_ITEM_SPACING),
    ) {
        Text(
            text = "How Fit Uses Health Connect",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "Fit pairs with Android Health Connect on your Pixel phone to analyze " +
                "aerobic runs and keep your hybrid training log unified on-device.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Renders an outlined Material 3 card detailing a single [RationaleSection].
 *
 * @param section Data model describing the card's icon, badge, title, and body copy.
 */
@Composable
private fun RationaleSectionCard(
    section: RationaleSection,
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(
            modifier = Modifier.padding(CARD_CONTENT_PADDING),
            verticalArrangement = Arrangement.spacedBy(CARD_ITEM_SPACING),
        ) {
            RationaleCardHeader(section = section)
            Text(
                text = section.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Renders the leading icon badge, section title, and scope pill inside a [RationaleSectionCard].
 *
 * @param section Section metadata providing the icon, title, and scope badge text.
 */
@Composable
private fun RationaleCardHeader(
    section: RationaleSection,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(HEADER_ROW_SPACING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RationaleIconBadge(icon = section.icon)
        Text(
            text = section.title,
            modifier = Modifier.weight(HEADER_TITLE_WEIGHT),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        RationaleScopePill(label = section.badgeLabel)
    }
}

/**
 * Displays a circular primary-container badge housing a section [Icon].
 *
 * @param icon Vector icon representing the permission category or privacy guarantee.
 */
@Composable
private fun RationaleIconBadge(
    icon: ImageVector,
) {
    Surface(
        modifier = Modifier.size(ICON_CONTAINER_SIZE),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(ICON_SIZE),
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

/**
 * Displays a compact tonal pill label indicating the data scope (`READ`, `WRITE`, or `LOCAL`).
 *
 * @param label Short uppercase badge text rendered inside the pill.
 */
@Composable
private fun RationaleScopePill(
    label: String,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(
                horizontal = BADGE_HORIZONTAL_PADDING,
                vertical = BADGE_VERTICAL_PADDING,
            ),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

/**
 * Renders the bottom action bar with a full-width confirmation button to close the rationale screen.
 *
 * @param onClose Callback invoked when the user taps the confirmation button.
 */
@Composable
private fun RationaleBottomBar(
    onClose: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(
                    horizontal = SCREEN_HORIZONTAL_PADDING,
                    vertical = SCREEN_VERTICAL_PADDING,
                ),
        ) {
            Button(
                onClick = onClose,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = "Got It")
            }
        }
    }
}

/**
 * Light-mode Compose preview for [PermissionsRationaleScreen].
 */
@Preview(name = "Permissions Rationale — Light", showBackground = true)
@Composable
private fun PermissionsRationaleScreenLightPreview() {
    FitTheme(darkTheme = false) {
        PermissionsRationaleScreen(onClose = {})
    }
}

/**
 * Dark-mode Compose preview for [PermissionsRationaleScreen].
 */
@Preview(
    name = "Permissions Rationale — Dark",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true,
)
@Composable
private fun PermissionsRationaleScreenDarkPreview() {
    FitTheme(darkTheme = true) {
        PermissionsRationaleScreen(onClose = {})
    }
}
