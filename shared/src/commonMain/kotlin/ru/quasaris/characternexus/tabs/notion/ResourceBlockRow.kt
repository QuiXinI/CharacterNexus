package ru.quasaris.characternexus.tabs.notion

import androidx.compose.runtime.Composable
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.model.DynamicContentBlock
import ru.quasaris.characternexus.model.DynamicFieldScope
import ru.quasaris.characternexus.tabs.resources.ResourceBlock
import ru.quasaris.characternexus.ui.CharacterDetailState

@Composable
internal fun ResourceBlockRow(
    resource: DynamicContentBlock.Resource,
    statsMap: Map<String, String>,
    hazeState: HazeState?,
    forceBlurEnabled: Boolean,
    blurDynamicFields: Boolean,
    settingsViewModel: SettingsViewModel?,
    onFullscreenDialogOpenChange: (Boolean) -> Unit,
    state: CharacterDetailState?,
    absoluteIndex: Int,
    fieldId: String,
    isDesktop: Boolean = false,
    onUpdateBlock: (DynamicContentBlock.Resource) -> Unit,
    onDeleteRequest: (Int) -> Unit,
    scope: DynamicFieldScope? = null
) {
    ResourceBlock(
        resource = resource,
        statsMap = statsMap,
        onUpdate = { updated ->
            onUpdateBlock(updated)
            if (scope != null) scope.onResourceUpsert(updated) else state?.upsertStatblockResource(updated)
        },
        hazeState = hazeState,
        forceBlurEnabled = forceBlurEnabled,
        blurDynamicFields = blurDynamicFields,
        settingsViewModel = settingsViewModel,
        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
        onSubDialogOpenChange = { },
        state = state,
        onOpenConfig = when {
            scope != null -> ({ res: DynamicContentBlock.Resource -> scope.onEditResource(res) })
            state != null -> ({ res: DynamicContentBlock.Resource ->
                state.activeResourceConfig = res
                state.activeResourceIndex = absoluteIndex
                state.activeNoteId = fieldId
                state.isResourceConfigOpen = true
            })
            else -> null
        },
        onDeleteRequest = { onDeleteRequest(absoluteIndex) },
        isDesktop = isDesktop
    )
}

@Composable
internal fun ResourceRefBlockRow(
    refBlock: DynamicContentBlock.ResourceRef,
    statsMap: Map<String, String>,
    hazeState: HazeState?,
    forceBlurEnabled: Boolean,
    blurDynamicFields: Boolean,
    settingsViewModel: SettingsViewModel?,
    onFullscreenDialogOpenChange: (Boolean) -> Unit,
    state: CharacterDetailState?,
    absoluteIndex: Int,
    fieldId: String,
    isDesktop: Boolean = false,
    onDeleteRequest: (Int) -> Unit,
    scope: DynamicFieldScope? = null
) {
    val statblockResCtx = if (scope == null) state?.statblockResourceContexts?.get(refBlock.id) else null
    val resource = scope?.resources?.find { it.id == refBlock.id }
        ?: state?.resourceManager?.get(refBlock.id)
        ?: statblockResCtx?.resource
        ?: DynamicContentBlock.Resource(name = "Ресурс", current = "0", max = "0", id = refBlock.id)
    val effectiveStatsMap = if (statblockResCtx != null && scope == null) statblockResCtx.statsMap else statsMap

    ResourceBlock(
        resource = resource,
        statsMap = effectiveStatsMap,
        onUpdate = { updated ->
            if (scope != null) scope.onResourceUpsert(updated) else state?.upsertStatblockResource(updated)
        },
        hazeState = hazeState,
        forceBlurEnabled = forceBlurEnabled,
        blurDynamicFields = blurDynamicFields,
        settingsViewModel = settingsViewModel,
        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
        onSubDialogOpenChange = { },
        state = state,
        onOpenConfig = when {
            scope != null -> ({ res: DynamicContentBlock.Resource -> scope.onEditResource(res) })
            statblockResCtx != null && state != null -> ({ _: DynamicContentBlock.Resource ->
                state.externalStatblockResourceEdit = statblockResCtx.resource
            })
            state != null -> ({ res: DynamicContentBlock.Resource ->
                state.activeResourceConfig = res
                state.activeResourceIndex = absoluteIndex
                state.activeNoteId = fieldId
                state.isResourceConfigOpen = true
            })
            else -> null
        },
        onDeleteRequest = { onDeleteRequest(absoluteIndex) },
        isDesktop = isDesktop
    )
}
