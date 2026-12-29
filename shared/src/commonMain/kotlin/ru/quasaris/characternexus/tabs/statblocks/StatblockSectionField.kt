package ru.quasaris.characternexus.tabs.statblocks

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.model.DynamicFieldScope
import ru.quasaris.characternexus.model.DynamicNoteState
import ru.quasaris.characternexus.model.RollResult
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import ru.quasaris.characternexus.tabs.notion.InfoBlockEditRequest
import ru.quasaris.characternexus.tabs.notion.NotionBlockEditor
import ru.quasaris.characternexus.ui.CharacterDetailState
import ru.quasaris.characternexus.ui.outerShadow

@Composable
fun StatblockSectionField(
    field: DynamicNoteState,
    onFieldChange: (DynamicNoteState) -> Unit,
    statsMap: Map<String, String>,
    scope: DynamicFieldScope?,
    state: CharacterDetailState?,
    settingsViewModel: SettingsViewModel?,
    hazeState: HazeState?,
    popupHazeState: HazeState?,
    forceBlurEnabled: Boolean,
    onRoll: (RollResult) -> Unit,
    isDesktop: Boolean,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    placeholder: String = "Текст раздела...",
    fillHeight: Boolean = false,
    onEditInfoBlock: ((InfoBlockEditRequest) -> Unit)? = null,
    title: String? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    var isReorderMode by remember(field.id) { mutableStateOf(false) }
    var isPlainTextMode by remember(field.id) { mutableStateOf(false) }
    var appendLineCounter by remember(field.id) { mutableIntStateOf(0) }

    LaunchedEffect(isReorderMode) {
        state?.activeDynamicFieldReorderMode = isReorderMode
    }
    DisposableEffect(Unit) {
        onDispose {
            state?.activeDynamicFieldReorderMode = false
        }
    }

    val shape = RoundedCornerShape(12.dp)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier)
            .outerShadow(shape = shape, blur = 4.dp, offsetY = 2.dp),
        shape = shape,
        color = containerColor,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .then(if (fillHeight) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                .padding(12.dp)
        ) {
            if (!title.isNullOrBlank()) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.primary,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (fillHeight) Modifier.weight(1f).verticalScroll(rememberScrollState()) else Modifier)
            ) {
                NotionBlockEditor(
                    field = field,
                    onFieldChange = onFieldChange,
                    canEdit = true,
                    isReorderMode = isReorderMode,
                    contentPlaceholder = placeholder,
                    statsMap = statsMap,
                    hazeState = hazeState,
                    forceBlurEnabled = forceBlurEnabled,
                    settingsViewModel = settingsViewModel,
                    state = state,
                    onRoll = onRoll,
                    isDesktop = isDesktop,
                    scope = scope,
                    isPlainTextMode = isPlainTextMode,
                    onIsPlainTextModeChange = { plain -> isPlainTextMode = plain },
                    clickBelowAddsLine = false,
                    appendLineTrigger = appendLineCounter,
                    useInlineInfoBlocks = true,
                    onEditInfoBlock = onEditInfoBlock,
                    bottomActionRow = null
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().height(28.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(8.dp))
                        .testTag("statblock-field-add-line")
                        .clickable(enabled = !isReorderMode) { appendLineCounter++ }
                )
                IconToggleButton(
                    checked = isReorderMode,
                    onCheckedChange = { isReorderMode = it },
                    modifier = Modifier.requiredSize(44.dp).testTag("statblock-field-reorder-button")
                ) {
                    Icon(
                        imageVector = Icons.Default.SwapVert,
                        contentDescription = "Изменить порядок строк",
                        modifier = Modifier.size(16.dp),
                        tint = if (isReorderMode) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }
}
