package ru.quasaris.characternexus.ui

import androidx.compose.ui.input.key.Key
import ru.quasaris.characternexus.backend.KeybindAction

object GlobalActionRegistry {
    var onToggleDrawer: (() -> Unit)? = null
    var onOpenDrawer: (() -> Unit)? = null
    var isCharacterScreenActive: (() -> Boolean)? = { false }
    var getKeybinds: (() -> Map<KeybindAction, Key>)? = { emptyMap() }

    var onToggleAc: (() -> Unit)? = null
    var onToggleInit: (() -> Unit)? = null
    var onToggleHealth: (() -> Unit)? = null
    var onToggleCond: (() -> Unit)? = null
    var onToggleSpeed: (() -> Unit)? = null
    var onToggleLevel: (() -> Unit)? = null
    var onToggleRest: (() -> Unit)? = null
    var onToggleEditMode: (() -> Unit)? = null
    var onToggleExpansion: (() -> Unit)? = null
    var onAddItem: (() -> Unit)? = null
    var onSwitchFocus: (() -> Unit)? = null
    var onPrevTab: (() -> Unit)? = null
    var onNextTab: (() -> Unit)? = null
    var onBack: (() -> Unit)? = null

    fun toggleDrawer() {
        onToggleDrawer?.invoke() ?: onOpenDrawer?.invoke()
    }
}
