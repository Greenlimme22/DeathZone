package com.example.game.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.game.data.*
import com.example.game.engine.ArenaMatchEngine
import com.example.game.engine.GameCommand
import com.example.game.engine.GameEngine
import com.example.game.engine.HapticController
import com.example.game.engine.SaveManager
import com.example.game.engine.SoundEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class ActiveModal {
    NONE,
    INVENTORY_CRAFT,
    CHARACTER_EQUIPMENT,
    CONTAINER_LOOT,
    STASH_TRANSFER,
    TRADER_SHOP,
    SETTINGS,
    PERK_SELECTION,
    WORLD_MAP,
    QUEST_LOG
}

data class SavedRunPreview(
    val dayNumber: Int,
    val hpPercent: Int
)

class GameViewModel(application: Application) : AndroidViewModel(application) {
    private val soundEngine = SoundEngine()
    private val haptics = HapticController(application)
    private val saveManager = SaveManager(application)

    val engine = GameEngine(soundEngine, haptics)
    val arenaEngine = ArenaMatchEngine(soundEngine, haptics)

    private val _screenState = MutableStateFlow(ScreenState.MAIN_MENU)
    val screenState: StateFlow<ScreenState> = _screenState.asStateFlow()

    private val _hud = MutableStateFlow(engine.buildHudSnapshot())
    val hud: StateFlow<HudSnapshot> = _hud.asStateFlow()

    private val _arenaHud = MutableStateFlow(arenaEngine.buildSnapshot())
    val arenaHud: StateFlow<ArenaHudSnapshot> = _arenaHud.asStateFlow()

    private val _settings = MutableStateFlow(saveManager.loadSettings())
    val settings: StateFlow<GameSettings> = _settings.asStateFlow()

    private val _activeModal = MutableStateFlow(ActiveModal.NONE)
    val activeModal: StateFlow<ActiveModal> = _activeModal.asStateFlow()

    private val _hasSavedGame = MutableStateFlow(saveManager.hasSave())
    val hasSavedGame: StateFlow<Boolean> = _hasSavedGame.asStateFlow()

    private val _savedPreview = MutableStateFlow<SavedRunPreview?>(loadSavedPreview())
    val savedPreview: StateFlow<SavedRunPreview?> = _savedPreview.asStateFlow()

    private val _leaderboard = MutableStateFlow(saveManager.loadLeaderboard())
    val leaderboard: StateFlow<List<LeaderboardEntry>> = _leaderboard.asStateFlow()

    private val _activeContainer = MutableStateFlow<ContainerLootSnapshot?>(null)
    val activeContainer: StateFlow<ContainerLootSnapshot?> = _activeContainer.asStateFlow()

    private val _activeStash = MutableStateFlow<StashSnapshot?>(null)
    val activeStash: StateFlow<StashSnapshot?> = _activeStash.asStateFlow()

    private val _activeTrader = MutableStateFlow<TraderShopSnapshot?>(null)
    val activeTrader: StateFlow<TraderShopSnapshot?> = _activeTrader.asStateFlow()

    private val _perkChoices = MutableStateFlow<List<PerkId>>(emptyList())
    val perkChoices: StateFlow<List<PerkId>> = _perkChoices.asStateFlow()

    private val _deathTransitionProgress = MutableStateFlow(0f)
    val deathTransitionProgress: StateFlow<Float> = _deathTransitionProgress.asStateFlow()

    private val _isNewRecord = MutableStateFlow(false)
    val isNewRecord: StateFlow<Boolean> = _isNewRecord.asStateFlow()

    private val _lastRunStats = MutableStateFlow(RunStats())
    val lastRunStats: StateFlow<RunStats> = _lastRunStats.asStateFlow()

    private val _frameTick = MutableStateFlow(0L)
    val frameTick: StateFlow<Long> = _frameTick.asStateFlow()

    private val _prologueActive = MutableStateFlow(false)
    val prologueActive: StateFlow<Boolean> = _prologueActive.asStateFlow()

    private val _prologueTimeSec = MutableStateFlow(0f)
    val prologueTimeSec: StateFlow<Float> = _prologueTimeSec.asStateFlow()

    private val _appearance = MutableStateFlow(saveManager.getSavedAppearance())
    val appearance: StateFlow<CharacterAppearance> = _appearance.asStateFlow()

    private val _selectedGender = MutableStateFlow(_appearance.value.gender)
    val selectedGender: StateFlow<SurvivorGender> = _selectedGender.asStateFlow()

    private val _activeDialogue = MutableStateFlow<DialogueSession?>(null)
    val activeDialogue: StateFlow<DialogueSession?> = _activeDialogue.asStateFlow()

    private val _musicMotifName = MutableStateFlow(soundEngine.currentMotifName())
    val musicMotifName: StateFlow<String> = _musicMotifName.asStateFlow()

    private var frameAccumulator = 0f
    private var deathSequenceRunning = false
    private var prologueExplosionPlayed = false

    init {
        applyAudioSettings(_settings.value)
        soundEngine.setMusicContext(inMenu = true, intense = false)
        soundEngine.playHorrorSplashSting()
        engine.onContainerOpened = { snapshot ->
            clearAllEngineInputs()
            _activeContainer.value = snapshot
            _activeModal.value = ActiveModal.CONTAINER_LOOT
            _hud.value = engine.buildHudSnapshot()
        }
        engine.onContainerUpdated = { snapshot ->
            if (snapshot.items.isEmpty()) {
                _activeContainer.value = null
                if (_activeModal.value == ActiveModal.CONTAINER_LOOT) {
                    _activeModal.value = ActiveModal.NONE
                    saveProgressNow()
                }
            } else {
                _activeContainer.value = snapshot
            }
            _hud.value = engine.buildHudSnapshot()
        }
        engine.onStashOpened = { snapshot ->
            clearAllEngineInputs()
            _activeStash.value = snapshot
            _activeModal.value = ActiveModal.STASH_TRANSFER
            _hud.value = engine.buildHudSnapshot()
        }
        engine.onStashUpdated = { snapshot ->
            _activeStash.value = snapshot
            _hud.value = engine.buildHudSnapshot()
        }
        engine.onTraderOpened = { snapshot ->
            clearAllEngineInputs()
            _activeTrader.value = snapshot
            _activeModal.value = ActiveModal.TRADER_SHOP
            _hud.value = engine.buildHudSnapshot()
        }
        engine.onTraderUpdated = { snapshot ->
            _activeTrader.value = snapshot
            _hud.value = engine.buildHudSnapshot()
        }
        engine.onRequestAutoSave = {
            if (_screenState.value == ScreenState.PLAYING && engine.survivor.hp > 0f) {
                saveProgressNow()
            }
        }
        engine.onTutorialCompleted = {
            saveManager.setTutorialCompleted(true)
        }
        engine.onDialogueUpdated = { session ->
            if (session != null) clearAllEngineInputs()
            _activeDialogue.value = session
            _hud.value = engine.buildHudSnapshot()
        }
        engine.progression.onLevelUpCallback = { choices ->
            clearAllEngineInputs()
            soundEngine.playLevelUp()
            _perkChoices.value = choices.toList()
            _activeModal.value = ActiveModal.PERK_SELECTION
        }
        engine.onEvacuationVictory = {
            handleEvacuationVictory()
        }
    }

    private fun clearAllEngineInputs() {
        engine.moveInputX = 0f
        engine.moveInputY = 0f
        engine.aimInputX = 0f
        engine.aimInputY = 0f
        engine.isFiring = false
        engine.isSprintingInput = false
        engine.isInteractHeld = false
        arenaEngine.clearInputs()
    }

    private fun loadSavedPreview(): SavedRunPreview? {
        val data = saveManager.loadGame() ?: return null
        return SavedRunPreview(data.dayNumber, data.survivor.hp.toInt().coerceIn(1, 100))
    }

    fun onGameFrame(dtSec: Float) {
        if (_screenState.value == ScreenState.ARENA_5V5) {
            val targetInterval = 1f / _settings.value.targetFps.toFloat()
            frameAccumulator += dtSec
            if (frameAccumulator >= targetInterval) {
                val stepDt = frameAccumulator.coerceAtMost(0.05f)
                frameAccumulator = 0f
                arenaEngine.step(stepDt)
                _arenaHud.value = arenaEngine.buildSnapshot()
                _frameTick.value = _frameTick.value + 1L
            }
            return
        }
        if (_screenState.value != ScreenState.PLAYING) {
            _frameTick.value = _frameTick.value + 1L
            return
        }
        if (engine.survivor.hp <= 0f && !deathSequenceRunning) {
            triggerDeathSequence(engine.buildHudSnapshot().runStats)
            return
        }
        if (_activeModal.value != ActiveModal.NONE || _activeDialogue.value != null || deathSequenceRunning) {
            clearAllEngineInputs()
            engine.processCommandsSynchronized()
            _frameTick.value = _frameTick.value + 1L
            return
        }

        if (_prologueActive.value) {
            val step = dtSec.coerceIn(0.001f, 0.05f)
            val t = _prologueTimeSec.value + step
            _prologueTimeSec.value = t
            _frameTick.value = _frameTick.value + 1L

            synchronized(engine.stateLock) {
                when {
                    t < 2.5f -> {
                        val p = (t / 2.5f).coerceIn(0f, 1f)
                        val startX = engine.zone.helicopterWreckX - 580f
                        val startY = engine.zone.helicopterWreckY - 120f
                        val hx = startX + (engine.zone.helicopterWreckX - startX) * p
                        val hy = startY + (engine.zone.helicopterWreckY - startY) * p
                        engine.cameraX = hx
                        engine.cameraY = hy
                        engine.screenShake = p * 5f
                        soundEngine.playHelicopterRotor(0.95f)
                        if (t > 0.7f) soundEngine.playCarAlarmPulse()
                    }
                    t < 3.5f -> {
                        if (!prologueExplosionPlayed) {
                            prologueExplosionPlayed = true
                            soundEngine.playExplosion()
                            haptics.pulseExplosion()
                            engine.screenShake = 20f
                        }
                        engine.cameraX = engine.zone.helicopterWreckX
                        engine.cameraY = engine.zone.helicopterWreckY
                        engine.screenShake = (engine.screenShake - 16f * step).coerceAtLeast(0f)
                    }
                    else -> {
                        val blend = ((t - 3.5f) / 1.5f).coerceIn(0f, 1f)
                        engine.cameraX = engine.zone.helicopterWreckX + (engine.survivor.x - engine.zone.helicopterWreckX) * blend
                        engine.cameraY = engine.zone.helicopterWreckY + (engine.survivor.y - engine.zone.helicopterWreckY) * blend
                        engine.screenShake = 0f
                    }
                }
            }

            if (t >= 5.0f) {
                finishPrologue(autoOpenBriefing = true)
            }
            return
        }

        val targetInterval = 1f / _settings.value.targetFps.toFloat()
        frameAccumulator += dtSec
        if (frameAccumulator >= targetInterval) {
            val stepDt = frameAccumulator.coerceAtMost(0.05f)
            frameAccumulator = 0f
            engine.step(stepDt)
            val snap = engine.buildHudSnapshot()
            _hud.value = snap
            _frameTick.value = _frameTick.value + 1L

            if (snap.isDead && !deathSequenceRunning) {
                triggerDeathSequence(snap.runStats)
            }
        }
    }

    fun skipPrologue() {
        if (!_prologueActive.value) return
        soundEngine.playUiClick()
        finishPrologue(autoOpenBriefing = false)
    }

    private fun finishPrologue(autoOpenBriefing: Boolean = false) {
        _prologueActive.value = false
        _prologueTimeSec.value = 0f
        prologueExplosionPlayed = false
        saveManager.setPrologueCompleted(true)
        synchronized(engine.stateLock) {
            engine.cameraX = engine.survivor.x
            engine.cameraY = engine.survivor.y
            engine.screenShake = 0f
            if (autoOpenBriefing) {
                engine.openStoryDialogueLocked("main_crash", force = false)
            } else {
                engine.showBanner("Связь потеряна. Доберись до радиовышки и вызови эвакуацию")
            }
        }
        _hud.value = engine.buildHudSnapshot()
    }

    private fun triggerDeathSequence(stats: RunStats) {
        deathSequenceRunning = true
        clearAllEngineInputs()
        synchronized(engine.stateLock) {
            engine.activeDialogue = null
        }
        _activeDialogue.value = null
        _activeModal.value = ActiveModal.NONE

        val prevBest = _leaderboard.value.firstOrNull()
        val beatRecord = prevBest == null ||
            stats.daysSurvived > prevBest.daysSurvived ||
            (stats.daysSurvived == prevBest.daysSurvived && stats.zombiesKilled > prevBest.zombiesKilled)
        _isNewRecord.value = beatRecord
        _lastRunStats.value = stats

        saveManager.deleteSave()
        _hasSavedGame.value = false
        _savedPreview.value = null
        recordRunToLeaderboard(stats, evacuated = false)

        viewModelScope.launch {
            val steps = 12
            for (i in 1..steps) {
                _deathTransitionProgress.value = i.toFloat() / steps
                delay(50L)
            }
            _deathTransitionProgress.value = 0f
            deathSequenceRunning = false
            soundEngine.setMusicContext(inMenu = true, intense = false)
            _screenState.value = ScreenState.GAME_OVER
        }
    }

    private fun handleEvacuationVictory() {
        engine.moveInputX = 0f
        engine.moveInputY = 0f
        engine.isFiring = false
        _activeModal.value = ActiveModal.NONE
        val stats = engine.runStats.copy(causeOfDeath = "Эвакуирован")
        _lastRunStats.value = stats
        recordRunToLeaderboard(stats, evacuated = true)
        saveProgressNow()
        soundEngine.setMusicContext(inMenu = true, intense = false)
        _screenState.value = ScreenState.VICTORY
    }

    private fun recordRunToLeaderboard(stats: RunStats, evacuated: Boolean) {
        val dateText = SimpleDateFormat("dd.MM.yy", Locale.getDefault()).format(Date())
        val entry = LeaderboardEntry(
            id = UUID.randomUUID().toString(),
            dateText = dateText,
            daysSurvived = stats.daysSurvived,
            zombiesKilled = stats.zombiesKilled,
            distanceMeters = stats.distanceMeters,
            containersLooted = stats.containersLooted,
            itemsCrafted = stats.itemsCrafted,
            causeOfDeath = if (evacuated) "Эвакуирован" else stats.causeOfDeath,
            evacuated = evacuated
        )
        _leaderboard.value = saveManager.recordLeaderboardEntry(entry)
    }

    fun selectGender(gender: SurvivorGender) {
        soundEngine.playUiClick()
        val updated = _appearance.value.copy(gender = gender)
        _appearance.value = updated
        _selectedGender.value = gender
        saveManager.saveAppearance(updated)
        saveManager.setSelectedGender(gender)
    }

    fun openCharacterCreator() {
        soundEngine.playUiClick()
        val saved = saveManager.getSavedAppearance()
        _appearance.value = saved
        _selectedGender.value = saved.gender
        _screenState.value = ScreenState.CHARACTER_CREATOR
    }

    fun updateAppearance(appearance: CharacterAppearance) {
        soundEngine.playUiClick()
        _appearance.value = appearance
        _selectedGender.value = appearance.gender
        saveManager.saveAppearance(appearance)
        saveManager.setSelectedGender(appearance.gender)
    }

    fun startNewGameFromCreator() {
        startNewGame(playPrologue = shouldPlayPrologueOnNewGame())
    }

    fun shouldPlayPrologueOnNewGame(): Boolean = true

    fun startNewGame(playPrologue: Boolean = true) {
        soundEngine.playUiClick()
        soundEngine.setMusicContext(inMenu = false, intense = playPrologue)
        deathSequenceRunning = false
        _deathTransitionProgress.value = 0f
        engine.startNewGame(
            tutorialCompleted = saveManager.isTutorialCompleted(),
            tutorialEnabled = _settings.value.showTutorial,
            gender = _appearance.value.gender,
            appearance = _appearance.value
        )
        _activeContainer.value = null
        _activeStash.value = null
        _activeTrader.value = null
        _activeDialogue.value = null
        _perkChoices.value = emptyList()
        _activeModal.value = ActiveModal.NONE
        _prologueTimeSec.value = 0f
        prologueExplosionPlayed = false
        _prologueActive.value = playPrologue
        if (playPrologue) {
            synchronized(engine.stateLock) {
                engine.cameraX = engine.zone.helicopterWreckX - 580f
                engine.cameraY = engine.zone.helicopterWreckY - 120f
                clearAllEngineInputs()
            }
        }
        _screenState.value = ScreenState.PLAYING
        _hud.value = engine.buildHudSnapshot()
        saveProgressNow()
    }

    fun continueSavedGame() {
        soundEngine.playUiClick()
        soundEngine.setMusicContext(inMenu = false, intense = false)
        _prologueActive.value = false
        _prologueTimeSec.value = 0f
        val data = saveManager.loadGame()
        if (data != null) {
            engine.restoreFromSave(
                data = data,
                tutorialCompleted = saveManager.isTutorialCompleted(),
                tutorialEnabled = _settings.value.showTutorial
            )
        } else {
            engine.startNewGame(
                tutorialCompleted = saveManager.isTutorialCompleted(),
                tutorialEnabled = _settings.value.showTutorial,
                gender = _appearance.value.gender,
                appearance = _appearance.value
            )
        }
        _activeContainer.value = null
        _activeStash.value = null
        _activeDialogue.value = null
        _activeModal.value = ActiveModal.NONE
        _screenState.value = ScreenState.PLAYING
        _hud.value = engine.buildHudSnapshot()
    }

    fun continueEndlessAfterVictory() {
        soundEngine.playUiClick()
        soundEngine.setMusicContext(inMenu = false, intense = false)
        engine.enableEndlessModeAfterVictory()
        _screenState.value = ScreenState.PLAYING
        _hud.value = engine.buildHudSnapshot()
        saveProgressNow()
    }

    fun startArenaMatch() {
        soundEngine.playUiClick()
        clearAllEngineInputs()
        soundEngine.setMusicContext(inMenu = false, intense = true)
        _activeModal.value = ActiveModal.NONE
        _activeDialogue.value = null
        _prologueActive.value = false
        arenaEngine.startNewMatch(playerAppearance = _appearance.value)
        _arenaHud.value = arenaEngine.buildSnapshot()
        _screenState.value = ScreenState.ARENA_5V5
    }

    fun openMainMenu() {
        soundEngine.playUiClick()
        clearAllEngineInputs()
        if (_screenState.value == ScreenState.PLAYING && engine.survivor.hp > 0f) {
            saveProgressNow()
        }
        soundEngine.setMusicContext(inMenu = true, intense = false)
        _activeDialogue.value = null
        _activeModal.value = ActiveModal.NONE
        _screenState.value = ScreenState.MAIN_MENU
        _hasSavedGame.value = saveManager.hasSave()
        _savedPreview.value = loadSavedPreview()
    }

    fun openLeaderboard() {
        soundEngine.playUiClick()
        soundEngine.setMusicContext(inMenu = true, intense = false)
        _leaderboard.value = saveManager.loadLeaderboard()
        _screenState.value = ScreenState.LEADERBOARD
    }

    fun openModal(modal: ActiveModal) {
        soundEngine.playUiClick()
        clearAllEngineInputs()
        _activeModal.value = modal
        _hud.value = engine.buildHudSnapshot()
    }

    fun onCraftTabOpened() {
        soundEngine.playUiClick()
        synchronized(engine.stateLock) {
            engine.tutorial.onCraftTabOrItemCrafted()
        }
        _hud.value = engine.buildHudSnapshot()
    }

    fun closeModal() {
        soundEngine.playUiClick()
        clearAllEngineInputs()
        if (_activeModal.value == ActiveModal.CONTAINER_LOOT ||
            _activeModal.value == ActiveModal.STASH_TRANSFER ||
            _activeModal.value == ActiveModal.TRADER_SHOP
        ) {
            saveProgressNow()
        }
        _activeContainer.value = null
        _activeStash.value = null
        _activeTrader.value = null
        _activeModal.value = ActiveModal.NONE
        _hud.value = engine.buildHudSnapshot()
    }

    private fun dispatchCommand(cmd: GameCommand) {
        engine.enqueueCommand(cmd)
        engine.processCommandsSynchronized()
        _hud.value = engine.buildHudSnapshot()
    }

    fun selectPerk(perk: PerkId) {
        soundEngine.playUiClick()
        dispatchCommand(GameCommand.SelectPerk(perk))
        _perkChoices.value = emptyList()
        _activeModal.value = ActiveModal.NONE
        saveProgressNow()
    }

    fun skipTutorial() {
        soundEngine.playUiClick()
        synchronized(engine.stateLock) {
            engine.tutorial.skipAll()
        }
        saveManager.setTutorialCompleted(true)
        _hud.value = engine.buildHudSnapshot()
    }

    fun selectQuickSlot(index: Int) {
        dispatchCommand(GameCommand.SelectQuickSlot(index))
    }

    fun takeItemFromContainer(slot: InventorySlot) {
        val c = _activeContainer.value ?: return
        dispatchCommand(GameCommand.TakeFromContainer(c.containerId, slot.id))
    }

    fun takeAllFromContainer() {
        val c = _activeContainer.value ?: return
        dispatchCommand(GameCommand.TakeAllFromContainer(c.containerId))
    }

    fun moveItemToStash(slot: InventorySlot) {
        val s = _activeStash.value ?: return
        dispatchCommand(GameCommand.MoveToStash(s.structureId, slot.id))
    }

    fun takeItemFromStash(slot: InventorySlot) {
        val s = _activeStash.value ?: return
        dispatchCommand(GameCommand.TakeFromStash(s.structureId, slot.id))
    }

    fun useItem(slotId: String) {
        dispatchCommand(GameCommand.UseItem(slotId))
    }

    fun dropItem(slotId: String) {
        dispatchCommand(GameCommand.DropItem(slotId))
    }

    fun assignQuickSlot(slotId: String, index: Int) {
        dispatchCommand(GameCommand.AssignQuickSlot(slotId, index))
    }

    fun craft(recipe: CraftRecipe) {
        dispatchCommand(GameCommand.Craft(recipe))
    }

    fun unequipSlot(slotKind: EquipSlotKind) {
        dispatchCommand(GameCommand.UnequipSlot(slotKind))
    }

    fun equipWeaponToHand(slotId: String) {
        val targetQuick = engine.survivor.activeQuickSlot.coerceIn(0, 3)
        dispatchCommand(GameCommand.AssignQuickSlot(slotId, targetQuick))
        dispatchCommand(GameCommand.SelectQuickSlot(targetQuick))
    }

    fun openStoryChapter(storyId: String) {
        soundEngine.playUiClick()
        clearAllEngineInputs()
        _activeModal.value = ActiveModal.NONE
        dispatchCommand(GameCommand.OpenStoryChapter(storyId))
    }

    fun advanceDialogue() {
        dispatchCommand(GameCommand.AdvanceDialogue)
    }

    fun selectDialogueChoice(choiceId: String) {
        soundEngine.playUiClick()
        dispatchCommand(GameCommand.SelectDialogueChoice(choiceId))
    }

    fun dismissDialogue() {
        soundEngine.playUiClick()
        clearAllEngineInputs()
        synchronized(engine.stateLock) {
            engine.activeDialogue = null
        }
        _activeDialogue.value = null
        _hud.value = engine.buildHudSnapshot()
    }

    fun playDialogueBlip(pitchHz: Float, timbre: Int) {
        soundEngine.playDialogueBlip(pitchHz, timbre)
    }

    fun regenerateMusicMotif() {
        soundEngine.playUiClick()
        _musicMotifName.value = soundEngine.regenerateMusicMotif()
        _hud.value = engine.buildHudSnapshot()
    }

    fun buyFromTrader(offer: TraderOffer) {
        dispatchCommand(GameCommand.BuyFromTrader(offer.item, offer.count, offer.priceCaps))
    }

    fun sellToTrader(slot: InventorySlot) {
        dispatchCommand(GameCommand.SellToTrader(slot.id))
    }

    fun acceptTraderContract() {
        dispatchCommand(GameCommand.AcceptTraderContract)
    }

    fun claimTraderContract() {
        dispatchCommand(GameCommand.ClaimTraderContract)
    }

    fun setNavWaypoint(name: String, x: Float, y: Float, isCustomPin: Boolean = false) {
        soundEngine.playUiClick()
        dispatchCommand(GameCommand.SetNavWaypoint(name, x, y, isCustomPin))
    }

    fun clearNavWaypoint() {
        soundEngine.playUiClick()
        dispatchCommand(GameCommand.ClearNavWaypoint)
    }

    fun updateSettings(newSettings: GameSettings) {
        _settings.value = newSettings
        applyAudioSettings(newSettings)
        synchronized(engine.stateLock) {
            engine.tutorial.enabled = newSettings.showTutorial
        }
        saveManager.saveSettings(newSettings)
        _hud.value = engine.buildHudSnapshot()
    }

    private fun applyAudioSettings(s: GameSettings) {
        soundEngine.musicVolume = s.musicVolume
        soundEngine.sfxVolume = s.sfxVolume
    }

    fun onAppPause() {
        soundEngine.onPause()
        clearAllEngineInputs()
        if (_screenState.value == ScreenState.PLAYING && engine.survivor.hp > 0f) {
            saveProgressNow()
        }
    }

    fun onAppResume() {
        soundEngine.onResume()
    }

    private fun saveProgressNow() {
        try {
            saveManager.saveGame(engine.exportSaveData())
            _hasSavedGame.value = saveManager.hasSave()
            _savedPreview.value = loadSavedPreview()
        } catch (_: Throwable) {
        }
    }

    override fun onCleared() {
        super.onCleared()
        soundEngine.release()
    }
}
