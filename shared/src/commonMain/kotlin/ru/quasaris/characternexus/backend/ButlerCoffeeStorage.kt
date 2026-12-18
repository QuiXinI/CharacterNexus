package ru.quasaris.characternexus.backend

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.quasaris.characternexus.getAppDataDir
import ru.quasaris.characternexus.platformFileSystem
import ru.quasaris.characternexus.util.log

@Serializable
data class CoffeeState(
    val isCoffeePoured: Boolean = false
)

object ButlerCoffeeStorage {
    private val coffeeFile = getAppDataDir().div("coffee_state.json")
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    var isCoffeePoured: Boolean
        get() = loadState().isCoffeePoured
        set(value) {
            saveState(CoffeeState(isCoffeePoured = value))
        }

    private fun loadState(): CoffeeState {
        return try {
            if (platformFileSystem.exists(coffeeFile)) {
                platformFileSystem.read(coffeeFile) {
                    json.decodeFromString<CoffeeState>(readUtf8())
                }
            } else {
                CoffeeState()
            }
        } catch (e: Exception) {
            e.log()
            CoffeeState()
        }
    }

    private fun saveState(state: CoffeeState) {
        try {
            val parent = coffeeFile.parent
            if (parent != null && !platformFileSystem.exists(parent)) {
                platformFileSystem.createDirectories(parent)
            }
            platformFileSystem.write(coffeeFile) {
                writeUtf8(json.encodeToString(state))
            }
        } catch (e: Exception) {
            e.log()
        }
    }
}
