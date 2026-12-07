package ru.quasaris.characternexus.util

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet

/**
 * ВРЕМЕННЫЙ отладочный модуль: экранные логи определения режима энергосбережения.
 * Чтобы отключить: ENABLED = false (логи и оверлей станут no-op).
 * Чтобы убрать совсем: удалить файл, вызов PowerSavingDebugOverlay() в App.kt и все PowerSavingDebug.* вызовы.
 */
object PowerSavingDebug {
    const val ENABLED = true
    private const val MAX_LINES = 14

    private val seq = MutableStateFlow(0)
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines.asStateFlow()

    private val _heartbeat = MutableStateFlow("")
    val heartbeat: StateFlow<String> = _heartbeat.asStateFlow()

    /** Событие в журнал (внизу оверлея, последние MAX_LINES). */
    fun log(msg: String) {
        if (!ENABLED) return
        val n = seq.updateAndGet { it + 1 }
            // println("[PowerSaving] #$n $msg")
        _lines.update { (it + "#$n $msg").takeLast(MAX_LINES) }
    }

    /** Строка «пульса» опроса: перезаписывается, не засоряет журнал. */
    fun heartbeat(msg: String) {
        if (!ENABLED) return
        _heartbeat.value = msg
    }
}

/**
 * Рисуется ПОСЛЕДНИМ ребёнком корневого контейнера App, чтобы быть поверх контента.
 * Касания не перехватывает. Диалоги/попапы (отдельные окна) могут перекрывать оверлей.
 */
@Composable
fun PowerSavingDebugOverlay() {
    if (!PowerSavingDebug.ENABLED) return
    val lines by PowerSavingDebug.lines.collectAsState()
    val hb by PowerSavingDebug.heartbeat.collectAsState()

    val header = TextStyle(color = Color.Yellow, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
    val body = TextStyle(color = Color(0xFF7CFC00), fontSize = 10.sp, fontFamily = FontFamily.Monospace)

    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 36.dp, start = 4.dp, end = 4.dp)
            .background(Color(0xCC000000))
            .padding(6.dp)
    ) {
        BasicText("PowerSaving DEBUG", style = header)
        BasicText(hb, style = header)
        lines.forEach { BasicText(it, style = body) }
    }
}
