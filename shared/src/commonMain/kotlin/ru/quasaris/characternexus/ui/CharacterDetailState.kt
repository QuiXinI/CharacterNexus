package ru.quasaris.characternexus.ui

import androidx.compose.runtime.*
import ru.quasaris.characternexus.backend.*
import ru.quasaris.characternexus.backend.glossary.Statblock
import ru.quasaris.characternexus.tabs.*
import ru.quasaris.characternexus.tabs.attacks.*
import ru.quasaris.characternexus.HeaderCode.*
import ru.quasaris.characternexus.*
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.model.Character
import ru.quasaris.characternexus.tabs.resources.ResourceManager
import ru.quasaris.characternexus.tabs.resources.ResourceMigration
import ru.quasaris.characternexus.tabs.infoblocks.InfoBlockManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import ru.quasaris.characternexus.util.generateUuid
import characternexus.shared.generated.resources.Res
import characternexus.shared.generated.resources.*

object CharacterDetailStateCache {
    private val cache = mutableMapOf<String, CharacterDetailState>()

    fun getOrCreate(
        character: Character?,
        settingsViewModel: SettingsViewModel?,
        magicItemManager: MagicItemManager?,
        spellbookManager: SpellbookManager?
    ): CharacterDetailState? {
        if (character == null) return null
        val existing = cache[character.uuid]
        if (existing != null) {
            return existing
        }
        val newState = CharacterDetailState(character, settingsViewModel, magicItemManager, spellbookManager)
        cache[character.uuid] = newState
        return newState
    }

    fun remove(uuid: String) {
        cache.remove(uuid)
    }

    fun clear() {
        cache.clear()
    }
}

@Composable
fun rememberCharacterDetailState(
    character: Character?,
    settingsViewModel: SettingsViewModel?,
    magicItemManager: MagicItemManager? = null,
    spellbookManager: SpellbookManager? = null,
    reloadKey: Long = 0L
): CharacterDetailState {
    return remember(character?.uuid, reloadKey) {
        CharacterDetailStateCache.getOrCreate(character, settingsViewModel, magicItemManager, spellbookManager)
            ?: CharacterDetailState(character, settingsViewModel, magicItemManager, spellbookManager)
    }
}

class CharacterDetailState(
    val initialCharacter: Character?,
    val settingsViewModel: SettingsViewModel?,
    val magicItemManager: MagicItemManager? = null,
    val spellbookManager: SpellbookManager? = null
) {
    val characterUuid = initialCharacter?.uuid ?: ""
    val migratedInitial = initialCharacter?.migrated()
    var name by mutableStateOf(initialCharacter?.name ?: "")
    var characterClass by mutableStateOf(initialCharacter?.characterClass ?: "")
    var race by mutableStateOf(initialCharacter?.race ?: "")
    var classes by mutableStateOf(initialCharacter?.classes ?: emptyList<ClassEntry>())
    var order by mutableStateOf(initialCharacter?.order ?: "")
    var level by mutableStateOf(initialCharacter?.level ?: "1")
    var experience by mutableStateOf(initialCharacter?.experience ?: "50")
    var proficiencyBonus by mutableStateOf(initialCharacter?.proficiencyBonus ?: "[НАСТ БМ]")
    var nextLevelExp by mutableStateOf(getNextLevelThreshold(initialCharacter?.level ?: "1"))

    var selectedConditions by mutableStateOf(initialCharacter?.selectedConditions ?: emptyList())
    var exhaustion by mutableIntStateOf(initialCharacter?.exhaustion ?: 0)
    var hasInspiration by mutableStateOf(initialCharacter?.hasInspiration ?: false)

    var attacks by mutableStateOf(initialCharacter?.attacks ?: emptyList())
    var attacksTabIds by mutableStateOf<List<String>?>(initialCharacter?.attacksTabIds)

    val displayedTabAttacks: List<AttackEntry>
        get() = (attacksTabIds ?: attacks.map { it.id }).mapNotNull { id -> attacks.find { it.id == id }?.resolve(attacks) }

    var statsState by mutableStateOf(
        StatsState(
            strength = initialCharacter?.strength ?: "10",
            dexterity = initialCharacter?.dexterity ?: "10",
            constitution = initialCharacter?.constitution ?: "10",
            intelligence = initialCharacter?.intelligence ?: "10",
            wisdom = initialCharacter?.wisdom ?: "10",
            charisma = initialCharacter?.charisma ?: "10",
            strProf = initialCharacter?.strengthProficient ?: false,
            dexProf = initialCharacter?.dexterityProficient ?: false,
            conProf = initialCharacter?.constitutionProficient ?: false,
            intProf = initialCharacter?.intelligenceProficient ?: false,
            wisProf = initialCharacter?.wisdomProficient ?: false,
            chaProf = initialCharacter?.charismaProficient ?: false,
            skilledProficiencies = initialCharacter?.skilledProficiencies ?: emptyList(),
            skilledExpertise = initialCharacter?.skilledExpertise ?: emptyList(),
            statBonuses = initialCharacter?.statBonuses ?: emptyList(),
            skillBonuses = initialCharacter?.skillBonuses ?: emptyList()
        )
    )

    var maxHp by mutableStateOf(initialCharacter?.maxHp ?: "10")
    var currentHp by mutableStateOf(initialCharacter?.currentHp ?: "10")
    var tempHp by mutableStateOf(initialCharacter?.tempHp ?: "0")
    var deathSaveSuccesses by mutableIntStateOf(initialCharacter?.deathSaveSuccesses ?: 0)
    var deathSaveFailures by mutableIntStateOf(initialCharacter?.deathSaveFailures ?: 0)

    var armorClassEntries by mutableStateOf(initialCharacter?.armorClassEntries ?: listOf(ArmorClassEntry(name = "Базовый КД", formula = "10 + [ЛОВ]")))
    var activeArmorClassId by mutableStateOf(initialCharacter?.activeArmorClassId ?: armorClassEntries.firstOrNull()?.id)
    var acDeleteConfirmId by mutableStateOf<String?>(null)

    var initiativeEntries by mutableStateOf(initialCharacter?.initiativeEntries ?: listOf(InitiativeEntry(name = "Базовая Инициатива", formula = "[ЛОВ]")))
    var activeInitiativeId by mutableStateOf(initialCharacter?.activeInitiativeId ?: initiativeEntries.firstOrNull()?.id)
    var initDeleteConfirmId by mutableStateOf<String?>(null)

    var speedEntries by mutableStateOf(initialCharacter?.speedEntries ?: listOf(SpeedEntry(name = "Базовая Скорость", formula = "30")))
    var activeSpeedId by mutableStateOf(initialCharacter?.activeSpeedId ?: speedEntries.firstOrNull()?.id)
    var speedDeleteConfirmId by mutableStateOf<String?>(null)

    var hitDiceEntries by mutableStateOf(initialCharacter?.hitDiceEntries ?: emptyList())
    var hitDiceMap by mutableStateOf(initialCharacter?.hitDiceMap ?: emptyMap<Int, Int>())
    var defaultHitDie by mutableIntStateOf(initialCharacter?.defaultHitDie ?: 8)
    var hpLevelData by mutableStateOf(initialCharacter?.hpLevelData ?: emptyList<HPLevelEntry>())
    var manualHPLevelData by mutableStateOf(initialCharacter?.manualHPLevelData ?: emptyList<HPLevelEntry>())
    var isMulticlassHP by mutableStateOf(initialCharacter?.isMulticlassHP ?: false)
    var isManualHP by mutableStateOf(initialCharacter?.isManualHP ?: false)
    var isJackOfAllTrades by mutableStateOf(initialCharacter?.isJackOfAllTrades ?: false)
    var manualMaxHp by mutableIntStateOf(initialCharacter?.manualMaxHp ?: 0)
    var manualMaxHitDice by mutableIntStateOf(initialCharacter?.manualMaxHitDice ?: 0)
    var hpBonusesAtLevel by mutableStateOf(initialCharacter?.hpBonusesAtLevel ?: emptyList<AttackBonus>())
    var hpBonusesTotal by mutableStateOf(initialCharacter?.hpBonusesTotal ?: emptyList<AttackBonus>())

    var isShieldActive by mutableStateOf(initialCharacter?.isShieldActive ?: false)
    var shieldEntries by mutableStateOf(initialCharacter?.shieldEntries ?: listOf(ShieldEntry(name = "Базовый Щит", formula = "2")))
    var activeShieldId by mutableStateOf(initialCharacter?.activeShieldId ?: shieldEntries.firstOrNull()?.id)
    var shieldDeleteConfirmId by mutableStateOf<String?>(null)

    var bioShortFields by mutableStateOf(
        if (initialCharacter?.bioShortFields.isNullOrEmpty()) {
            listOf(
                BioShortField(title = "Предыстория", widthRatio = 0.5f),
                BioShortField(title = "Мировоззрение", widthRatio = 0.5f),
                BioShortField(title = "Рост", widthRatio = 0.33f),
                BioShortField(title = "Вес", widthRatio = 0.33f),
                BioShortField(title = "Возраст", widthRatio = 0.33f),
                BioShortField(title = "Кожа", widthRatio = 0.33f),
                BioShortField(title = "Глаза", widthRatio = 0.33f),
                BioShortField(title = "Волосы", widthRatio = 0.33f)
            )
        } else initialCharacter?.bioShortFields!!
    )
    var bioLongSections by mutableStateOf(
        if (migratedInitial?.bioLongSections.isNullOrEmpty()) {
            listOf(
                DynamicNoteState(title = "Предыстория персонажа"),
                DynamicNoteState(title = "Союзники и организации"),
                DynamicNoteState(title = "Враги и организации"),
                DynamicNoteState(title = "Черты характера"),
                DynamicNoteState(title = "Идеалы"),
                DynamicNoteState(title = "Привязанности"),
                DynamicNoteState(title = "Слабости")
            )
        } else migratedInitial?.bioLongSections!!
    )
    var skillsAndTraits by mutableStateOf(
        if (initialCharacter?.skillsAndTraits.isNullOrEmpty()) {
            listOf(
                DynamicNoteState(title = "Умения"),
                DynamicNoteState(title = "Черты", content = "**_Черты происхождения:_**\n\n\n**_Общие черты_**\n")
            )
        } else initialCharacter?.skillsAndTraits!!
    )
    var inventory by mutableStateOf(
        if (initialCharacter?.inventory.isNullOrEmpty()) {
            listOf(
                DynamicNoteState(title = "Снаряжение"),
                DynamicNoteState(title = "Сокровища"),
                DynamicNoteState(title = "Зелья", tag = "potions"),
                DynamicNoteState(title = "Экипировано", content = "\n\n**_Настройки_**\n1. \n2. \n3. ")
            )
        } else {
            val list = initialCharacter?.inventory!!.map { 
                if (it.title == "Зелья" && it.tag == null) it.copy(tag = "potions") else it
            }.toMutableList()
            list
        }
    )
    var spells by mutableStateOf(
        if (initialCharacter?.spells.isNullOrEmpty()) {
            listOf(DynamicNoteState(title = "Заговоры")) + (1..9).map {
                DynamicNoteState(title = "$it уровень")
            }
        } else initialCharacter?.spells!!
    )
    private val _potions = mutableStateOf(
        if (initialCharacter == null || initialCharacter.potions.isEmpty()) {
            val srdModuleId = "srd_potions_5.2"
            val description = "Вы восстанавливаете себе Хиты, когда выпиваете это зелье. Количетсво хитов указано в формуле."
            listOf(
                PotionState(
                    name = "Зелье лечения",
                    formula = "2d4+2",
                    description = description,
                    type = PotionType.HEALING,
                    rarity = PotionRarity.COMMON,
                    damageTypes = listOf(DamageType.HEALING),
                    quantity = DynamicContentBlock.Resource(name = "Зелье лечения", current = "0", max = "0", id = generateUuid()),
                    iconIndex = 1,
                    colorHex = "FF0000",
                    sourceModuleId = srdModuleId
                ),
                PotionState(
                    name = "Большое зелье лечения",
                    formula = "4d4+4",
                    description = description,
                    type = PotionType.HEALING,
                    rarity = PotionRarity.UNCOMMON,
                    damageTypes = listOf(DamageType.HEALING),
                    quantity = DynamicContentBlock.Resource(name = "Большое зелье лечения", current = "0", max = "0", id = generateUuid()),
                    iconIndex = 2,
                    colorHex = "FF0000",
                    sourceModuleId = srdModuleId
                ),
                PotionState(
                    name = "Отличное зелье лечения",
                    formula = "8d4+8",
                    description = description,
                    type = PotionType.HEALING,
                    rarity = PotionRarity.RARE,
                    damageTypes = listOf(DamageType.HEALING),
                    quantity = DynamicContentBlock.Resource(name = "Отличное зелье лечения", current = "0", max = "0", id = generateUuid()),
                    iconIndex = 3,
                    colorHex = "FF0000",
                    sourceModuleId = srdModuleId
                ),
                PotionState(
                    name = "Превосходное зелье лечения",
                    formula = "10d4+20",
                    description = description,
                    type = PotionType.HEALING,
                    rarity = PotionRarity.VERY_RARE,
                    damageTypes = listOf(DamageType.HEALING),
                    quantity = DynamicContentBlock.Resource(name = "Превосходное зелье лечения", current = "0", max = "0", id = generateUuid()),
                    iconIndex = 4,
                    colorHex = "FF0000",
                    sourceModuleId = srdModuleId
                )
            )
        } else {
            // Sync custom potions definitions to local manager on load
            magicItemManager?.syncCustomItems(initialCharacter.potions)
            initialCharacter.potions
        }
    )

    var potions: List<PotionState>
        get() = _potions.value
        set(value) {
            _potions.value = value
            value.forEach { potion ->
                if (potion.quantity.id.isNotEmpty()) {
                    resourceManager.upsert(potion.quantity)
                }
            }
        }
    var customTabs by mutableStateOf(migratedInitial?.customTabs ?: emptyList())
    var statblocks by mutableStateOf(migratedInitial?.statblocks ?: emptyList())
    var tabOrder by mutableStateOf(migratedInitial?.tabOrder ?: emptyList())
    var disabledTabs by mutableStateOf(migratedInitial?.disabledTabs ?: emptyList())
    var customTabTitles by mutableStateOf(migratedInitial?.customTabTitles ?: emptyMap())
    var customTabIcons by mutableStateOf(migratedInitial?.customTabIcons ?: emptyMap())
    var isTabManagementOpen by mutableStateOf(false)

    var spellSettings by mutableStateOf(initialCharacter?.spellSettings ?: SpellSettings())
    var wallet by mutableStateOf(initialCharacter?.wallet ?: Wallet())
    var Cargo by mutableStateOf(initialCharacter?.Cargo ?: CargoState())
    var proficiencies by mutableStateOf(initialCharacter?.proficiencies ?: ProficienciesState())
    var notes by mutableStateOf(migratedInitial?.notes ?: listOf(DynamicNoteState()))

    val resourceManager = ResourceManager(this, initialCharacter?.resources ?: emptyList())
    val infoBlockManager = InfoBlockManager(this, initialCharacter?.infoBlocks ?: emptyList())
    val folderManager = ru.quasaris.characternexus.tabs.folders.FolderManager(this, initialCharacter?.folders ?: emptyList())

    init {
        // Migration and Sync
        resourceManager.normalize()
        infoBlockManager.normalize()
        folderManager.normalize()

        // Ensure default proficiencies for existing characters with empty sections
        val currentSections = proficiencies.sections.toMutableList()
        var changed = false

        val weaponIdx = currentSections.indexOfFirst { it.title == "Оружие" }
        if (weaponIdx != -1 && currentSections[weaponIdx].items.isEmpty()) {
            currentSections[weaponIdx] = currentSections[weaponIdx].copy(
                items = listOf(
                    ProficiencyItem(name = "Простое", isActive = false),
                    ProficiencyItem(name = "Воинское", isActive = false)
                )
            )
            changed = true
        }

        val armorIdx = currentSections.indexOfFirst { it.title == "Доспехи" }
        if (armorIdx != -1 && currentSections[armorIdx].items.isEmpty()) {
            currentSections[armorIdx] = currentSections[armorIdx].copy(
                items = listOf(
                    ProficiencyItem(name = "Лёгкие", isActive = false),
                    ProficiencyItem(name = "Средние", isActive = false),
                    ProficiencyItem(name = "Тяжёлые", isActive = false),
                    ProficiencyItem(name = "Щиты", isActive = false)
                )
            )
            changed = true
        }

        if (changed) {
            proficiencies = proficiencies.copy(sections = currentSections)
        }
    }

    var characterImageData by mutableStateOf(initialCharacter?.imageData)
    var themeSeedColorArgb by mutableStateOf(initialCharacter?.themeSeedColorArgb)
    var isThemeSeedManual by mutableStateOf(initialCharacter?.isThemeSeedManual ?: false)
    var bytesToCrop by mutableStateOf<ByteArray?>(null)
    var imageToCrop by mutableStateOf<ImageBitmap?>(null)

    // Panels visibility
    var isLevelPanelVisible by mutableStateOf(false)
    var isArmorClassPanelVisible by mutableStateOf(false)
    var isInitiativePanelVisible by mutableStateOf(false)
    var isSpeedPanelVisible by mutableStateOf(false)
    var isConditionsPanelVisible by mutableStateOf(false)
    var isHealthPanelVisible by mutableStateOf(false)
    var isRestPanelVisible by mutableStateOf(false)
    var showRestPopup by mutableStateOf(false)

    // Fullscreen Dialogs visibility
    var showEnhancedAC by mutableStateOf(false)
    var showEnhancedInit by mutableStateOf(false)
    var showEnhancedSpeed by mutableStateOf(false)
    var showEnhancedCond by mutableStateOf(false)
    var showCharacterSettings by mutableStateOf(false)
    var showHealthSettings by mutableStateOf(false)
    var showSpellSettings by mutableStateOf(false)
    var showAvatarMenu by mutableStateOf(false)

    var isBonusConfigOpen by mutableStateOf(false)
    var isAttackConfigOpen by mutableStateOf(false)
    var isSpellEditorOpen by mutableStateOf(false)
    var isMagicBonusSettingsOpen by mutableStateOf(false)
    var isFullscreenDynamicFieldOpen by mutableStateOf(false)
    var isWalletDialogOpen by mutableStateOf(false)
    var isSpellbookSelectionOpen by mutableStateOf(false)
    var activeSpellFieldIdForSelection by mutableStateOf<String?>(null)

    var activeSpellBlockRef by mutableStateOf<DynamicContentBlock.SpellRef?>(null)
    var isSingleSpellDialogOpen by mutableStateOf(false)
    var activeSpellTab by mutableStateOf(0)

    fun openSingleSpellDialog(block: DynamicContentBlock.SpellRef, initialTab: Int = 0) {
        closeFullscreenDialogs()
        activeSpellBlockRef = block
        activeSpellTab = initialTab
        if (block.spellId != null) {
            editingSpell = spellSettings.spellOverrides[block.spellId]
                ?: spellbookManager?.loadSpells()?.find { it.matchesId(block.spellId) }
                ?: SpellCard(id = block.spellId, level = "1")
        } else {
            editingSpell = SpellCard(level = "1")
        }
        isSingleSpellDialogOpen = true
    }

    fun mutateAllNotes(transform: (String) -> String) {
        fun List<DynamicNoteState>.mutated() = map { note ->
            val updated = transform(note.content)
            if (updated != note.content) note.copy(content = updated) else note
        }
        notes = notes.mutated()
        skillsAndTraits = skillsAndTraits.mutated()
        inventory = inventory.mutated()
        spells = spells.mutated()
        bioLongSections = bioLongSections.mutated()
        customTabs = customTabs.map { tab ->
            tab.copy(content = tab.content.mutated())
        }
    }

    fun updateSpellBlockRef(newSpellId: String?) {
        val targetBlock = activeSpellBlockRef ?: return
        val targetId = targetBlock.id
        val updatedBlock = targetBlock.copy(spellId = newSpellId)

        mutateAllNotes { text ->
            val blocks = BlockContentParser.toBlocks(text).toMutableList()
            var found = false
            for (i in blocks.indices) {
                val b = blocks[i]
                if (b is DynamicContentBlock.SpellRef && b.id == targetId) {
                    blocks[i] = updatedBlock
                    found = true
                }
            }
            if (found) BlockContentParser.toText(blocks) else text
        }
        activeSpellBlockRef = updatedBlock
    }

    var activeAttackConfigId by mutableStateOf<String?>(null)
    var editingAttack by mutableStateOf<AttackEntry?>(null)
    var editingSpell by mutableStateOf<SpellCard?>(null)
    var activeDynamicField by mutableStateOf<DynamicNoteState?>(null)
    var activeDynamicFieldExtraContent by mutableStateOf<(@Composable (DynamicNoteState) -> Unit)?>(null)
    var activeDynamicFieldExtraHeaderActions by mutableStateOf<(@Composable (DynamicNoteState) -> Unit)?>(null)
    var activeDynamicFieldReorderMode by mutableStateOf(false)
    var activeDynamicFieldContentVisible by mutableStateOf(true)
    var selectedCurrency by mutableStateOf<Currency?>(null)
    var isResourceConfigOpen by mutableStateOf(false)
    var activeResourceConfig by mutableStateOf<DynamicContentBlock.Resource?>(null)
    var isInfoBlockConfigOpen by mutableStateOf(false)
    var activeInfoBlockConfig by mutableStateOf<DynamicContentBlock.InfoBlock?>(null)
    var isPotionConfigOpen by mutableStateOf(false)
    var isPotionSelectionOpen by mutableStateOf(false)
    var isCargoConfigOpen by mutableStateOf(false)
    var activePotionConfig by mutableStateOf<PotionState?>(null)
    var activeResourceIndex by mutableStateOf(-1)
    var activeNoteId by mutableStateOf("")
    var activeBonusConfigAttribute by mutableStateOf<Attribute?>(null)
    var activeBonusConfigSkill by mutableStateOf<String?>(null)

    var isArmorClassSubDialogOpen by mutableStateOf(false)
    var isInitiativeSubDialogOpen by mutableStateOf(false)
    var isSpeedSubDialogOpen by mutableStateOf(false)

    var refreshTrigger by mutableIntStateOf(0)

    // Desktop/Hover State
    var activeSection by mutableStateOf("left") // "left" or "right"
    var hoveredSection by mutableStateOf<String?>(null) // "left" or "right"
    var windowWidth by mutableStateOf(0.dp)

    // Settings (moved from Composable to State for simplification)
    @Composable
    fun CollectSettings() {
        if (settingsViewModel == null) return

        val useNewACVal by settingsViewModel.useNewACInterface.collectAsState()
        val useNewInitVal by settingsViewModel.useNewInitInterface.collectAsState()
        val useNewCondVal by settingsViewModel.useNewCondInterface.collectAsState()
        val useNewSpeedVal by settingsViewModel.useNewSpeedInterface.collectAsState()

        val diceFabOffsetXVal by settingsViewModel.diceFabOffsetX.collectAsState()
        val diceFabOffsetYVal by settingsViewModel.diceFabOffsetY.collectAsState()
        val diceFabAlphaSettingVal by settingsViewModel.diceFabAlpha.collectAsState()
        val diceFabBlurEnabledVal by settingsViewModel.diceFabBlurEnabled.collectAsState()
        val masterBlurEnabledVal by settingsViewModel.masterBlurEnabled.collectAsState()
        val diceFabEnabledVal by settingsViewModel.diceFabEnabled.collectAsState()
        val diceFabPlacementVal by settingsViewModel.diceFabPlacement.collectAsState()
        val advantageLogicVal by settingsViewModel.advantageLogic.collectAsState()
        val interfaceModeVal by settingsViewModel.interfaceMode.collectAsState()
        val desktopLeftColumnWidthVal by settingsViewModel.desktopLeftColumnWidth.collectAsState()

        LaunchedEffect(
            useNewACVal, useNewInitVal, useNewCondVal, useNewSpeedVal,
            diceFabOffsetXVal, diceFabOffsetYVal, diceFabAlphaSettingVal,
            diceFabBlurEnabledVal, masterBlurEnabledVal, diceFabEnabledVal, diceFabPlacementVal, advantageLogicVal,
            interfaceModeVal, desktopLeftColumnWidthVal
        ) {
            if (useNewAC != useNewACVal) useNewAC = useNewACVal
            if (useNewInit != useNewInitVal) useNewInit = useNewInitVal
            if (useNewCond != useNewCondVal) useNewCond = useNewCondVal
            if (useNewSpeed != useNewSpeedVal) useNewSpeed = useNewSpeedVal
            if (diceFabOffsetX != diceFabOffsetXVal) diceFabOffsetX = diceFabOffsetXVal
            if (diceFabOffsetY != diceFabOffsetYVal) diceFabOffsetY = diceFabOffsetYVal
            if (diceFabAlphaSetting != diceFabAlphaSettingVal) diceFabAlphaSetting = diceFabAlphaSettingVal
            if (diceFabBlurEnabled != diceFabBlurEnabledVal) diceFabBlurEnabled = diceFabBlurEnabledVal
            if (masterBlurEnabled != masterBlurEnabledVal) masterBlurEnabled = masterBlurEnabledVal
            if (diceFabEnabled != diceFabEnabledVal) diceFabEnabled = diceFabEnabledVal
            if (diceFabPlacement != diceFabPlacementVal) diceFabPlacement = diceFabPlacementVal
            if (advantageLogic != advantageLogicVal) advantageLogic = advantageLogicVal
            if (interfaceMode != interfaceModeVal) interfaceMode = interfaceModeVal
            if (desktopLeftColumnWidthDp.value != desktopLeftColumnWidthVal) desktopLeftColumnWidthDp = desktopLeftColumnWidthVal.dp
        }
    }

    var useNewAC by mutableStateOf(true)
    var useNewInit by mutableStateOf(true)
    var useNewCond by mutableStateOf(true)
    var useNewSpeed by mutableStateOf(true)
    var interfaceMode by mutableStateOf(AppInterfaceMode.AUTO)
    var desktopLeftColumnWidthDp by mutableStateOf(Dimensions.DesktopLeftColumnWidth)

    fun updateDesktopLeftColumnWidth(newWidthDp: Dp) {
        desktopLeftColumnWidthDp = newWidthDp
        settingsViewModel?.updateDesktopLeftColumnWidth(newWidthDp.value)
    }

    var diceFabOffsetX by mutableStateOf(-40f)
    var diceFabOffsetY by mutableStateOf(-40f)
    var diceFabAlphaSetting by mutableStateOf(1.0f)
    var diceFabBlurEnabled by mutableStateOf(true)
    var masterBlurEnabled by mutableStateOf(true)
    var diceFabEnabled by mutableStateOf(true)
    var diceFabPlacement by mutableStateOf(DiceFabPlacement.PINNED)
    var advantageLogic by mutableStateOf(AdvantageLogic.TOTAL)

    val effectiveDiceFabBlur by derivedStateOf { masterBlurEnabled && diceFabBlurEnabled }
    val effectiveDiceFabAlpha by derivedStateOf { diceFabAlphaSetting }

    // Derived State
    val boostedStatsMap by derivedStateOf {
        val baseStats = statsState.toStatsMap(level, proficiencyBonus)
        val mutableStats = baseStats.toMutableMap()

        Attribute.validAttributes.forEach { attr ->
            val key = attr.name.lowercase()
            val baseScore = baseStats[key] ?: ""
            
            val characteristicBonuses = statsState.statBonuses.filter { bonus -> 
                bonus.attribute == attr && bonus.type == StatBonusType.CHARACTERISTIC_VALUE && bonus.isActive 
            }
            
            if (characteristicBonuses.isNotEmpty()) {
                val effScore = ru.quasaris.characternexus.tabs.attacks.calculateTotalBonus(
                    bonuses = characteristicBonuses,
                    stats = baseStats,
                    initialValue = baseScore.toIntOrNull() ?: 10
                ).toString()
                mutableStats[key] = effScore
                mutableStats["base_$key"] = baseScore
            }
        }
        mutableStats.toMap()
    }

    val baseStatsMapForHP by derivedStateOf {
        val totalMaxHD = hitDiceMap.values.sum()
        val totalCurrentHD = totalMaxHD - hitDiceEntries.sumOf { it.spent }
        boostedStatsMap + mapOf(
            "manualMaxHitDice" to manualMaxHitDice.toString(),
            "totalMaxHD" to totalMaxHD.toString(),
            "totalCurrentHD" to totalCurrentHD.toString()
        )
    }

    val calculatedMaxHp by derivedStateOf {
        val conMod = evaluateFormula("[CON]", baseStatsMapForHP)
        val levelInt = level.toIntOrNull() ?: 1
        val perLevelBonus = applyBonuses(0, hpBonusesAtLevel, baseStatsMapForHP)
        val fixedBonus = applyBonuses(0, hpBonusesTotal, baseStatsMapForHP)

        if (isManualHP) {
            manualMaxHp + (perLevelBonus * levelInt) + fixedBonus
        } else {
            val dataToUse = hpLevelData.take(levelInt)
            val totalRolls = dataToUse.sumOf { it.rollResult ?: 0 }
            totalRolls + (conMod * levelInt) + (perLevelBonus * levelInt) + fixedBonus
        }
    }

    val statsMap by derivedStateOf {
        val pbVal = (proficiencyBonus.replace("+", "").toIntOrNull() ?: getProficiencyBonus(level))

        val baseStats = statsState.toStatsMap(level, pbVal.toString()) + ("manualMaxHitDice" to manualMaxHitDice.toString())
        val mutableStats = baseStats.toMutableMap()

        Attribute.validAttributes.forEach { attr ->
            val key = attr.name.lowercase()
            val baseScore = baseStats[key] ?: ""
            
            val characteristicBonuses = statsState.statBonuses.filter { bonus -> 
                bonus.attribute == attr && bonus.type == StatBonusType.CHARACTERISTIC_VALUE && bonus.isActive 
            }
            
            val effScore = if (characteristicBonuses.isEmpty()) {
                baseScore
            } else {
                ru.quasaris.characternexus.tabs.attacks.calculateTotalBonus(
                    bonuses = characteristicBonuses,
                    stats = baseStats,
                    initialValue = baseScore.toIntOrNull() ?: 10
                ).toString()
            }

            mutableStats[key] = effScore
            mutableStats["base_$key"] = baseScore
        }

        mutableStats.apply {
            put("[MAG ATC BON]", spellSettings.spellAttackBonus.ifBlank { "0" })
            put("[МАГ АТК БОН]", spellSettings.spellAttackBonus.ifBlank { "0" })
            put("[MAG SAVE BON]", spellSettings.spellSaveDcBonus.ifBlank { "0" })
            put("[МАГ СПАС БОН]", spellSettings.spellSaveDcBonus.ifBlank { "0" })

            if (spellSettings.spellcastingAbility != Attribute.NONE) {
                val score = get(spellSettings.spellcastingAbility.name.lowercase()) ?: "10"
                val mod = calculateModifier(score)
                put("[mdmg]", mod.toString())
            } else {
                put("[mdmg]", "0")
            }

            put("hp", currentHp)
            put("max_hp", maxHp)
            put("temp_hp", tempHp)
            put("xp", experience)
            put("exhaustion", exhaustion.toString())
            put("conditions", selectedConditions.size.toString())
            put("isJackOfAllTrades", isJackOfAllTrades.toString())

            if (spellSettings.spellcastingAbility != Attribute.NONE) {
                val score = get(spellSettings.spellcastingAbility.name.lowercase()) ?: "10"
                val mod = calculateModifier(score)
                put("[MAG MOD]", mod.toString())
                put("[МАГ МОД]", mod.toString())
            } else {
                put("[MAG MOD]", "0")
                put("[МАГ МОД]", "0")
            }

            val ac = ru.quasaris.characternexus.backend.CombatCalculations.calculateAC(
                activeArmorClassId, armorClassEntries, this, isShieldActive, activeShieldId, shieldEntries
            )
            put("ac", ac)
        }
    }

    val attributeModifiers by derivedStateOf {
        Attribute.validAttributes.associateWith { attr ->
            calculateModifier(statsMap[attr.name.lowercase()] ?: "10")
        }
    }

    val acValue by derivedStateOf {
        statsMap["ac"] ?: "10"
    }

    val initValue by derivedStateOf {
        ru.quasaris.characternexus.backend.CombatCalculations.calculateInitiative(activeInitiativeId, initiativeEntries, statsMap, exhaustion, isJackOfAllTrades)
    }

    val isAnyPanelVisible by derivedStateOf {
        isLevelPanelVisible || isHealthPanelVisible || 
        isRestPanelVisible || isArmorClassPanelVisible || 
        isInitiativePanelVisible || isConditionsPanelVisible || 
        isSpeedPanelVisible
    }

    val speedValue by derivedStateOf {
        ru.quasaris.characternexus.backend.CombatCalculations.calculateSpeed(activeSpeedId, speedEntries, statsMap, exhaustion)
    }

    val healthStatus by derivedStateOf {
        val c = currentHp.toIntOrNull() ?: 0
        val m = maxHp.toIntOrNull() ?: 0
        when {
            c <= 0 && deathSaveSuccesses >= 3 -> "stabilized"
            c <= 0 -> "dead"
            m > 0 && (c <= m / 2) -> "bloodied"
            else -> "healthy"
        }
    }

    val healthColor by derivedStateOf {
        when(healthStatus) {
            "stabilized" -> Color(0xFFFFD54F)
            "dead" -> Color(0xFF454545)
            "bloodied" -> Color(0xFFE57373)
            else -> Color(0xFF00C46F)
        }
    }

    val healthIcon by derivedStateOf {
        when(healthStatus) {
            "dead" -> Res.drawable.ic_health_death
            "bloodied" -> Res.drawable.ic_health_bloodied
            else -> Res.drawable.ic_health
        }
    }

    // HP Dialog
    var hpDialogType by mutableStateOf("")
    var hpDialogValue by mutableStateOf("")
    var showHpDialog by mutableStateOf(false)

    // Modes
    var isEditMode by mutableStateOf(false)
    var isTabEditMode by mutableStateOf(false)
    var isAdvancedMode by mutableStateOf(false)

    fun syncHPAndHitDice() {
        // Sync Max HP
        val calcMax = calculatedMaxHp.toString()
        if (maxHp != calcMax) {
            maxHp = calcMax
        }

        val targetLevel = level.toIntOrNull() ?: 1
        
        // Sync hit dice counters for short rest
        val dataToSync = if (isManualHP) manualHPLevelData else hpLevelData.take(targetLevel)
        val groups = dataToSync.groupBy { it.hitDie }
        
        // Update hitDiceMap
        val newHitDiceMap = groups.mapValues { it.value.size }
        if (newHitDiceMap != hitDiceMap) {
            hitDiceMap = newHitDiceMap
        }

        val newHitDiceEntries = groups.map { (die, list) ->
            val existing = hitDiceEntries.find { it.formula.endsWith("d$die") }
            HitDiceEntry(
                id = existing?.id ?: generateUuid(),
                name = existing?.name ?: "Кости Хитов d$die",
                formula = "${list.size}d$die",
                spent = existing?.spent?.coerceAtMost(list.size) ?: 0
            )
        }.sortedByDescending { 
            it.formula.split('d').lastOrNull()?.toIntOrNull() ?: 0 
        }

        if (newHitDiceEntries != hitDiceEntries) {
            hitDiceEntries = newHitDiceEntries
        }

        if (hpLevelData.size < targetLevel) {
            val newList = hpLevelData.toMutableList()
            for (i in newList.size + 1..targetLevel) {
                val die = if (isMulticlassHP) defaultHitDie else (newList.lastOrNull()?.hitDie ?: defaultHitDie)
                newList.add(HPLevelEntry(level = i, hitDie = die))
            }
            hpLevelData = newList
        }
    }

    fun toCharacter(character: Character): Character {
        return character.copy(
            name = name, characterClass = characterClass, race = race, classes = classes, order = order, level = level, experience = experience,
            imageData = characterImageData, strength = statsState.strength, dexterity = statsState.dexterity,
            constitution = statsState.constitution, intelligence = statsState.intelligence, wisdom = statsState.wisdom,
            charisma = statsState.charisma, strengthProficient = statsState.strProf, dexterityProficient = statsState.dexProf,
            constitutionProficient = statsState.conProf, intelligenceProficient = statsState.intProf,
            wisdomProficient = statsState.wisProf, charismaProficient = statsState.chaProf,
            maxHp = maxHp, currentHp = currentHp, tempHp = tempHp, proficiencyBonus = proficiencyBonus,
            selectedConditions = selectedConditions, exhaustion = exhaustion, attacks = attacks,
            attacksTabIds = attacksTabIds,
            armorClassEntries = armorClassEntries, activeArmorClassId = activeArmorClassId,
            initiativeEntries = initiativeEntries, activeInitiativeId = activeInitiativeId,
            speedEntries = speedEntries, activeSpeedId = activeSpeedId, isShieldActive = isShieldActive,
            shieldEntries = shieldEntries, activeShieldId = activeShieldId,
            skilledProficiencies = statsState.skilledProficiencies, skilledExpertise = statsState.skilledExpertise,
            statBonuses = statsState.statBonuses, skillBonuses = statsState.skillBonuses,
            Cargo = Cargo,
            proficiencies = proficiencies,
            themeSeedColorArgb = themeSeedColorArgb, notes = notes, skillsAndTraits = skillsAndTraits,
            inventory = inventory, spells = spells, spellSettings = spellSettings, wallet = wallet,
            bioShortFields = bioShortFields, bioLongSections = bioLongSections, hitDiceEntries = hitDiceEntries,
            hitDiceMap = hitDiceMap,
            potions = potions,
            defaultHitDie = defaultHitDie, hpLevelData = hpLevelData, manualHPLevelData = manualHPLevelData,
            isMulticlassHP = isMulticlassHP,
            isManualHP = isManualHP, manualMaxHp = manualMaxHp,
            manualMaxHitDice = manualMaxHitDice,
            hpBonusesAtLevel = hpBonusesAtLevel, hpBonusesTotal = hpBonusesTotal,
            hasInspiration = hasInspiration,
            isJackOfAllTrades = isJackOfAllTrades,
            isThemeSeedManual = isThemeSeedManual,
            deathSaveSuccesses = deathSaveSuccesses,
            deathSaveFailures = deathSaveFailures,
            resources = resourceManager.items,
            infoBlocks = infoBlockManager.items,
            folders = folderManager.items,
            customTabs = customTabs,
            statblocks = statblocks,
            tabOrder = tabOrder,
            disabledTabs = disabledTabs,
            customTabTitles = customTabTitles,
            customTabIcons = customTabIcons
        )
    }

    fun handleRestoration(restType: String, statsMap: Map<String, String>) {
        resourceManager.applyRest(restType, statsMap)

        when (restType) {
            "long" -> {
                spellSettings = spellSettings.copy(
                    usedSlots = emptyMap(),
                    usedSlotsShortRest = emptyMap(),
                    specialSlots = spellSettings.specialSlots.map { it.copy() }
                )
            }
            "short" -> {
                spellSettings = spellSettings.copy(
                    usedSlotsShortRest = emptyMap(),
                    specialSlots = spellSettings.specialSlots.map {
                        if (it.restoreOnShortRest) it.copy() else it
                    }
                )
            }
            "dawn" -> {
                spellSettings = spellSettings.copy(
                    usedSlotsDawn = emptyMap(),
                    specialSlots = spellSettings.specialSlots.map {
                        if (it.restoreOnDawn) it.copy() else it
                    }
                )
            }
        }

        if (restType == "long") {
            currentHp = maxHp
            tempHp = "0"
            deathSaveSuccesses = 0
            deathSaveFailures = 0
            hitDiceEntries = hitDiceEntries.map { it.copy(spent = 0) }
            if (exhaustion > 0) exhaustion--
        }
    }

    fun updateDynamicField(updated: DynamicNoteState) {
        notes = notes.map { if (it.id == updated.id) updated else it }
        skillsAndTraits = skillsAndTraits.map { if (it.id == updated.id) updated else it }
        inventory = inventory.map { if (it.id == updated.id) updated else it }
        spells = spells.map { if (it.id == updated.id) updated else it }
        statblocks = statblocks.map { sb -> sb.mapAllFields { if (it.id == updated.id) updated else it } }
    }

    fun updateTabTitle(tab: DisplayTab, newTitle: String) {
        when (tab) {
            is DisplayTab.BuiltIn -> {
                val map = customTabTitles.toMutableMap()
                map[tab.tab.name] = newTitle
                customTabTitles = map
            }
            is DisplayTab.Custom -> {
                customTabs = customTabs.map {
                    if (it.id == tab.customTab.id) it.copy(title = newTitle) else it
                }
            }
        }
    }

    fun updateTabIcon(tab: DisplayTab, newIcon: String) {
        when (tab) {
            is DisplayTab.BuiltIn -> {
                val map = customTabIcons.toMutableMap()
                map[tab.tab.name] = newIcon
                customTabIcons = map
            }
            is DisplayTab.Custom -> {
                customTabs = customTabs.map {
                    if (it.id == tab.customTab.id) it.copy(iconName = newIcon) else it
                }
            }
        }
    }

    fun addCustomTab(title: String): CustomTab? {
        if (title.isNotBlank()) {
            val newCustom = CustomTab(title = title, content = listOf(DynamicNoteState()))
            customTabs = customTabs + newCustom
            tabOrder = tabOrder + newCustom.id
            return newCustom
        }
        return null
    }

    fun deleteCustomTab(tab: DisplayTab) {
        if (tab is DisplayTab.Custom) {
            customTabs = customTabs.filter { it.id != tab.customTab.id }
            tabOrder = tabOrder.filter { it != tab.customTab.id }
            disabledTabs = disabledTabs.filter { it != tab.customTab.id }
        }
    }

    fun toggleTabDisabled(tab: DisplayTab) {
        val key = tab.key
        disabledTabs = if (disabledTabs.contains(key)) {
            disabledTabs.filter { it != key }
        } else {
            disabledTabs + key
        }
    }

    fun reorderTabs(newTabs: List<DisplayTab>) {
        tabOrder = newTabs.map { it.key }
    }

    fun upsertCharacterStatblock(updated: ru.quasaris.characternexus.backend.glossary.Statblock) {
        if (statblocks.any { it.instanceId == updated.instanceId }) {
            statblocks = statblocks.map { if (it.instanceId == updated.instanceId) updated else it }
        } else {
            statblocks = statblocks + updated
        }
    }

    fun removeCharacterStatblock(instanceId: String) {
        val target = statblocks.find { it.instanceId == instanceId } ?: return
        statblocks = statblocks.filterNot { it.instanceId == instanceId }
        val attackIds = target.attacks.map { it.id }
        if (attackIds.isNotEmpty()) {
            fun clean(list: List<DynamicNoteState>): List<DynamicNoteState> = list.map { note ->
                var text = note.content
                attackIds.forEach { atkId -> text = DynamicContentParser.removeAttackById(text, atkId) }
                note.copy(content = text)
            }
            notes = clean(notes)
            skillsAndTraits = clean(skillsAndTraits)
            inventory = clean(inventory)
            spells = clean(spells)
            bioLongSections = clean(bioLongSections)
            customTabs = customTabs.map { it.copy(content = clean(it.content)) }
        }
    }

    var activeDynamicFieldScope by mutableStateOf<DynamicFieldScope?>(null)
    var activeDynamicFieldStatsMap by mutableStateOf<Map<String, String>?>(null)
    var statblockOnAddItem by mutableStateOf<(() -> Unit)?>(null)
    var statblockOnToggleExpansion by mutableStateOf<(() -> Unit)?>(null)

    var externalStatblockAttackEdit by mutableStateOf<StatblockAttackEditRequest?>(null)
    var externalStatblockResourceEdit by mutableStateOf<DynamicContentBlock.Resource?>(null)
    var statblockSpellPickRequest by mutableStateOf<StatblockSpellPickRequest?>(null)

    private val ownerSpellMetrics: Pair<Int, Int> by derivedStateOf {
        val pb = statsMap["proficiencyBonus"]?.toIntOrNull() ?: getProficiencyBonus(level)
        StatblockContextFactory.spellAttackAndDc(spellSettings, statsMap, pb)
    }

    val statblockAttackContexts: Map<String, StatblockAttackContext> by derivedStateOf {
        StatblockContextFactory.buildAttackContexts(statblocks, statsMap, classes, ownerSpellMetrics.first, ownerSpellMetrics.second)
    }

    val statblockSpellContexts: Map<String, StatblockSpellContext> by derivedStateOf {
        StatblockContextFactory.buildSpellContexts(statblocks, statsMap, classes, ownerSpellMetrics.first, ownerSpellMetrics.second)
    }

    val statblockResourceContexts: Map<String, StatblockResourceContext> by derivedStateOf {
        StatblockContextFactory.buildResourceContexts(statblocks, statsMap, classes, ownerSpellMetrics.first, ownerSpellMetrics.second)
    }

    val allAccessibleResources: List<DynamicContentBlock.Resource> by derivedStateOf {
        resourceManager.items + statblocks.flatMap { it.resources }
    }

    fun upsertStatblockAttackInInstance(instanceId: String, attack: AttackEntry) {
        statblocks = statblocks.map { sb ->
            if (sb.instanceId != instanceId) sb
            else {
                val updated = if (sb.attacks.any { it.id == attack.id }) {
                    sb.attacks.map { if (it.id == attack.id) attack else it }
                } else sb.attacks + attack
                sb.copy(attacks = updated)
            }
        }
    }

    fun deleteStatblockAttackFromInstance(instanceId: String, attackId: String) {
        statblocks = statblocks.map { sb ->
            if (sb.instanceId != instanceId) sb else {
                val cleaned = sb.mapAllFields { note ->
                    note.copy(content = DynamicContentParser.removeAttackById(note.content, attackId))
                }
                cleaned.copy(attacks = sb.attacks.filterNot { it.id == attackId })
            }
        }
        fun cleanChar(list: List<DynamicNoteState>) = list.map { note ->
            note.copy(content = DynamicContentParser.removeAttackById(note.content, attackId))
        }
        notes = cleanChar(notes)
        skillsAndTraits = cleanChar(skillsAndTraits)
        inventory = cleanChar(inventory)
        spells = cleanChar(spells)
        bioLongSections = cleanChar(bioLongSections)
        customTabs = customTabs.map { it.copy(content = cleanChar(it.content)) }
    }

    fun upsertStatblockResource(resource: DynamicContentBlock.Resource) {
        val owner = statblocks.find { sb -> sb.resources.any { it.id == resource.id } }
        if (owner != null) {
            statblocks = statblocks.map { sb ->
                if (sb.instanceId != owner.instanceId) sb
                else sb.copy(resources = sb.resources.map { if (it.id == resource.id) resource else it })
            }
        } else {
            resourceManager.upsert(resource)
        }
    }

    fun removeStatblockResourceById(resourceId: String) {
        val owner = statblocks.find { sb -> sb.resources.any { it.id == resourceId } } ?: return
        statblocks = statblocks.map { sb ->
            if (sb.instanceId != owner.instanceId) sb else {
                sb.copy(
                    resources = sb.resources.filterNot { it.id == resourceId }
                ).mapAllFields { note ->
                    note.copy(content = DynamicContentParser.removeResourceById(note.content, resourceId))
                }
            }
        }
    }

    fun upsertStatblockSpell(instanceId: String, spell: SpellCard) {
        statblocks = statblocks.map { sb ->
            if (sb.instanceId != instanceId) sb else {
                val newSpells = if (sb.spells.any { it.id == spell.id }) {
                    sb.spells.map { if (it.id == spell.id) spell else it }
                } else sb.spells + spell
                sb.copy(
                    spells = newSpells,
                    spellSettings = sb.spellSettings.copy(
                        spellOverrides = sb.spellSettings.spellOverrides + (spell.id to spell)
                    )
                )
            }
        }
    }

    fun upsertStatblockResourceInInstanceOrCreate(instanceId: String, resource: DynamicContentBlock.Resource) {
        val existingOwner = statblocks.find { sb -> sb.resources.any { it.id == resource.id } }
        val targetId = existingOwner?.instanceId ?: instanceId
        statblocks = statblocks.map { sb ->
            if (sb.instanceId != targetId) sb
            else if (sb.resources.any { it.id == resource.id }) sb.copy(resources = sb.resources.map { if (it.id == resource.id) resource else it })
            else sb.copy(resources = sb.resources + resource)
        }
    }

    fun upsertSpellInOwnerStatblockOrCharacter(instanceId: String?, spell: SpellCard) {
        if (instanceId != null) upsertStatblockSpell(instanceId, spell) else {
            val newOverrides = spellSettings.spellOverrides + (spell.id to spell)
            spellSettings = spellSettings.copy(spellOverrides = newOverrides)
        }
    }

    fun buildScopeForStatblock(
        statblock: Statblock,
        onUpdateStatblock: (Statblock) -> Unit,
        onOpenAttackEdit: (AttackEntry) -> Unit,
        onDeleteAttack: (String) -> Unit,
        onOpenResourceEdit: (DynamicContentBlock.Resource) -> Unit,
        onPickSpell: (DynamicContentBlock.SpellRef, Int, (String?) -> Unit) -> Unit
    ): DynamicFieldScope {
        val smap = StatblockContextFactory.buildStatblockStatsMap(statblock, statsMap, classes, ownerSpellMetrics.first, ownerSpellMetrics.second)
        val pb = statblock.resolvedProficiencyBonus(smap)
        return DynamicFieldScope(
            attacks = statblock.attacks,
            onAttacksChange = { newAttacks ->
                val latest = statblocks.find { it.instanceId == statblock.instanceId } ?: statblock
                onUpdateStatblock(latest.copy(attacks = newAttacks))
            },
            onEditAttack = onOpenAttackEdit,
            onDeleteAttack = onDeleteAttack,
            resources = statblock.resources,
            onResourceUpsert = { res ->
                val latest = statblocks.find { it.instanceId == statblock.instanceId } ?: statblock
                val newList = if (latest.resources.any { it.id == res.id }) {
                    latest.resources.map { if (it.id == res.id) res else it }
                } else latest.resources + res
                onUpdateStatblock(latest.copy(resources = newList))
            },
            onEditResource = onOpenResourceEdit,
            onPickSpell = { block, initialTab, onResult -> onPickSpell(block, initialTab, onResult) },
            spellSettings = StatblockContextFactory.effectiveSpellSettingsOf(statblock),
            proficiencyBonus = pb,
            attributeModifiers = StatblockContextFactory.attributeModifiersOf(statblock),
            characterLevel = StatblockContextFactory.characterLevelOf(statblock)
        )
    }

    fun updatePotion(updated: PotionState) {
        val fixedQuantity = if (updated.name.isNotBlank() && updated.quantity.name != updated.name) {
            updated.quantity.copy(name = updated.name)
        } else updated.quantity
        val updatedWithFixedQty = updated.copy(quantity = fixedQuantity)

        val finalPotion = if (updatedWithFixedQty.sourceModuleId == null) {
            updatedWithFixedQty.copy(sourceModuleId = "custom_potions")
        } else updatedWithFixedQty

        if (finalPotion.quantity.id.isNotEmpty()) {
            resourceManager.upsert(finalPotion.quantity)
        }

        potions = if (potions.any { it.id == finalPotion.id }) {
            potions.map { if (it.id == finalPotion.id) finalPotion else it }
        } else {
            potions + finalPotion
        }

        if (activePotionConfig?.id == finalPotion.id) {
            activePotionConfig = finalPotion
        }
        
        if (finalPotion.sourceModuleId == "custom_potions") {
            magicItemManager?.syncCustomItems(listOf(finalPotion))
        }
    }

    fun deletePotion(potion: PotionState) {
        potions = potions.filter { it.id != potion.id }
        // Note: we don't necessarily remove from custom sync here as it might be needed for other characters, 
        // but it's removed from this character's list.
    }

    fun deleteDynamicField(field: DynamicNoteState) {
        notes = notes.filter { it.id != field.id }
        skillsAndTraits = skillsAndTraits.filter { it.id != field.id }
        inventory = inventory.filter { it.id != field.id }
        spells = spells.filter { it.id != field.id }
        statblocks = statblocks.map { sb ->
            sb.copy(
                traits = sb.traits.filterNot { it.id == field.id },
                actions = sb.actions.filterNot { it.id == field.id },
                bonusActions = sb.bonusActions.filterNot { it.id == field.id },
                reactions = sb.reactions.filterNot { it.id == field.id },
                legendaryActions = sb.legendaryActions.filterNot { it.id == field.id },
                loreFields = sb.loreFields.filterNot { it.id == field.id },
                lairFields = sb.lairFields.filterNot { it.id == field.id },
                customSections = sb.customSections.map { sec -> sec.copy(fields = sec.fields.filterNot { it.id == field.id }) }
            )
        }
    }

    fun linkAttacks(secondaryId: String, primaryId: String) {
        attacks = attacks.linkAttacks(secondaryId, primaryId)
    }

    fun unlinkAttack(targetId: String) {
        attacks = attacks.unlinkAttack(targetId)
    }

    fun deleteAttackCompletely(attackId: String) {
        if (attackId.isEmpty()) return
        val target = attacks.find { it.id == attackId } ?: run {
            attacksTabIds = (attacksTabIds ?: attacks.map { it.id }).filter { it != attackId }
            return
        }

        val newAttacks = attacks.toMutableList()

        if (target.linkedTo != null) {
            val primaryId = target.linkedTo
            val primaryIdx = newAttacks.indexOfFirst { it.id == primaryId }
            if (primaryIdx != -1) {
                val primary = newAttacks[primaryIdx]
                newAttacks[primaryIdx] = primary.copy(linkedIds = primary.linkedIds.filter { it != attackId })
            }
            newAttacks.removeAll { it.id == attackId }
        } else if (target.linkedIds.isNotEmpty()) {
            val newPrimaryId = target.linkedIds.first()
            val remainingLinkedIds = target.linkedIds.drop(1)

            val newPrimaryIdx = newAttacks.indexOfFirst { it.id == newPrimaryId }
            if (newPrimaryIdx != -1) {
                val updatedNewPrimary = target.copy(
                    id = newPrimaryId,
                    linkedTo = null,
                    linkedIds = remainingLinkedIds
                )
                newAttacks[newPrimaryIdx] = updatedNewPrimary

                remainingLinkedIds.forEach { secId ->
                    val secIdx = newAttacks.indexOfFirst { it.id == secId }
                    if (secIdx != -1) {
                        newAttacks[secIdx] = newAttacks[secIdx].copy(linkedTo = newPrimaryId)
                    }
                }
            }
            newAttacks.removeAll { it.id == attackId }
        } else {
            newAttacks.removeAll { it.id == attackId }
        }

        attacks = newAttacks
        attacksTabIds = (attacksTabIds ?: attacks.map { it.id }).filter { it != attackId }

        fun List<DynamicNoteState>.cleaned() = map { note ->
            if (note.content.contains(attackId)) {
                note.copy(content = DynamicContentParser.removeAttackById(note.content, attackId))
            } else note
        }

        notes = notes.cleaned()
        skillsAndTraits = skillsAndTraits.cleaned()
        inventory = inventory.cleaned()
        spells = spells.cleaned()
        bioLongSections = bioLongSections.cleaned()
        customTabs = customTabs.map { tab -> tab.copy(content = tab.content.cleaned()) }
    }

    fun updateResource(updated: DynamicContentBlock.Resource) {
        resourceManager.upsert(updated)
    }

    fun deleteResource(resource: DynamicContentBlock.Resource) {
        // Implementation for deleting resource tag from text is usually handled 
        // by the UI calling resourceManager.removePlacement(noteId, blockIndex)
    }

    fun syncIdentity() {
        if (!isMulticlassHP) {
            // In single class mode, ensure the 'classes' list has exactly one entry for toSummary()
            val currentLvl = level.toIntOrNull() ?: 1
            if (classes.isEmpty() || classes.size > 1) {
                 classes = listOf(ClassEntry(className = characterClass, level = currentLvl))
            } else {
                 val first = classes[0]
                 if (first.className != characterClass || first.level != currentLvl) {
                     classes = listOf(first.copy(className = characterClass, level = currentLvl))
                 }
            }
        }
        
        // characterClass and level are managed independently in the UI now.
        // We just ensure the summary field matches the classes list format for card rendering.
        if (isMulticlassHP) {
            characterClass = classes.joinToString(" / ") { "${it.className} ${it.level}" }
        } else {
            val first = classes.firstOrNull()
            characterClass = first?.className ?: ""
        }
    }

    fun syncHPDataExpansion() {
        val targetLevel = level.toIntOrNull() ?: 1
        
        // Expand hpLevelData if needed
        if (hpLevelData.size < targetLevel) {
            val newList = hpLevelData.toMutableList()
            for (i in newList.size + 1..targetLevel) {
                newList.add(HPLevelEntry(level = i, hitDie = defaultHitDie))
            }
            hpLevelData = newList
        }
        
        // Expand manualHPLevelData if needed
        if (manualHPLevelData.size < targetLevel) {
            val newList = manualHPLevelData.toMutableList()
            for (i in newList.size + 1..targetLevel) {
                newList.add(HPLevelEntry(level = i, hitDie = defaultHitDie))
            }
            manualHPLevelData = newList
        }
    }

    fun closeFullscreenDialogs() {
        showEnhancedAC = false
        showEnhancedInit = false
        showEnhancedSpeed = false
        showEnhancedCond = false
        showCharacterSettings = false
        showHealthSettings = false
        showSpellSettings = false
        isBonusConfigOpen = false
        isAttackConfigOpen = false
        isSpellEditorOpen = false
        isMagicBonusSettingsOpen = false
        isFullscreenDynamicFieldOpen = false
        isWalletDialogOpen = false
        isSpellbookSelectionOpen = false
        activeSpellFieldIdForSelection = null
        isResourceConfigOpen = false
        isPotionConfigOpen = false
        isPotionSelectionOpen = false
        isCargoConfigOpen = false
        isSingleSpellDialogOpen = false
        activeSpellBlockRef = null
        showHpDialog = false
        activeBonusConfigAttribute = null
        activeBonusConfigSkill = null
    }

    fun closeWidgets() {
        isLevelPanelVisible = false
        isArmorClassPanelVisible = false
        isInitiativePanelVisible = false
        isSpeedPanelVisible = false
        isConditionsPanelVisible = false
        isHealthPanelVisible = false
        isRestPanelVisible = false
    }
}
