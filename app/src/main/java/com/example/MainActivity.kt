package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.game.data.ArenaMatchPhase
import com.example.game.data.ScreenState
import com.example.game.ui.*
import com.example.ui.theme.DeadZoneTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            DeadZoneTheme {
                DeadZoneApp()
            }
        }
        window.decorView.post { hideSystemBars() }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}

@Composable
fun DeadZoneApp(viewModel: GameViewModel = viewModel()) {
    val screenState by viewModel.screenState.collectAsStateWithLifecycle()
    val hud by viewModel.hud.collectAsStateWithLifecycle()
    val arenaHud by viewModel.arenaHud.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val activeModal by viewModel.activeModal.collectAsStateWithLifecycle()
    val hasSavedGame by viewModel.hasSavedGame.collectAsStateWithLifecycle()
    val savedPreview by viewModel.savedPreview.collectAsStateWithLifecycle()
    val leaderboard by viewModel.leaderboard.collectAsStateWithLifecycle()
    val activeContainer by viewModel.activeContainer.collectAsStateWithLifecycle()
    val activeStash by viewModel.activeStash.collectAsStateWithLifecycle()
    val activeTrader by viewModel.activeTrader.collectAsStateWithLifecycle()
    val perkChoices by viewModel.perkChoices.collectAsStateWithLifecycle()
    val deathTransition by viewModel.deathTransitionProgress.collectAsStateWithLifecycle()
    val isNewRecord by viewModel.isNewRecord.collectAsStateWithLifecycle()
    val lastRunStats by viewModel.lastRunStats.collectAsStateWithLifecycle()
    val frameTick by viewModel.frameTick.collectAsStateWithLifecycle()
    val prologueActive by viewModel.prologueActive.collectAsStateWithLifecycle()
    val prologueTimeSec by viewModel.prologueTimeSec.collectAsStateWithLifecycle()
    val selectedGender by viewModel.selectedGender.collectAsStateWithLifecycle()
    val appearance by viewModel.appearance.collectAsStateWithLifecycle()
    val activeDialogue by viewModel.activeDialogue.collectAsStateWithLifecycle()
    val musicMotifName by viewModel.musicMotifName.collectAsStateWithLifecycle()

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) viewModel.onAppPause()
            if (event == Lifecycle.Event.ON_RESUME) viewModel.onAppResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                if (lastNanos != 0L) {
                    val dt = (nanos - lastNanos) / 1_000_000_000f
                    viewModel.onGameFrame(dt)
                }
                lastNanos = nanos
            }
        }
    }

    BackHandler(
        enabled = activeModal != ActiveModal.NONE ||
            activeDialogue != null ||
            screenState == ScreenState.LEADERBOARD ||
            screenState == ScreenState.CHARACTER_CREATOR ||
            screenState == ScreenState.ARENA_5V5
    ) {
        when {
            activeModal != ActiveModal.NONE && activeModal != ActiveModal.PERK_SELECTION -> viewModel.closeModal()
            activeDialogue != null -> viewModel.dismissDialogue()
            screenState == ScreenState.LEADERBOARD ||
                screenState == ScreenState.CHARACTER_CREATOR ||
                screenState == ScreenState.ARENA_5V5 -> viewModel.openMainMenu()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (screenState) {
            ScreenState.MAIN_MENU -> {
                MainMenuScreen(
                    frameTick = frameTick,
                    hasSave = hasSavedGame,
                    savedPreview = savedPreview,
                    bestRun = leaderboard.firstOrNull(),
                    selectedGender = selectedGender,
                    appearance = appearance,
                    musicMotifName = musicMotifName,
                    onRegenerateMusic = { viewModel.regenerateMusicMotif() },
                    onSelectGender = { viewModel.selectGender(it) },
                    onContinue = { viewModel.continueSavedGame() },
                    onNewGame = { viewModel.openCharacterCreator() },
                    onArena5v5 = { viewModel.startArenaMatch() },
                    onLeaderboard = { viewModel.openLeaderboard() },
                    onSettings = { viewModel.openModal(ActiveModal.SETTINGS) }
                )
            }

            ScreenState.CHARACTER_CREATOR -> {
                CharacterCreatorScreen(
                    frameTick = frameTick,
                    appearance = appearance,
                    onUpdateAppearance = { viewModel.updateAppearance(it) },
                    onBack = { viewModel.openMainMenu() },
                    onStartSurvival = { viewModel.startNewGameFromCreator() }
                )
            }

            ScreenState.PLAYING -> {
                GameCanvas(
                    engine = viewModel.engine,
                    frameTick = frameTick,
                    highQualityLighting = settings.highQualityLighting,
                    prologueActive = prologueActive,
                    prologueTimeSec = prologueTimeSec
                )
                if (prologueActive) {
                    PrologueOverlay(
                        prologueTimeSec = prologueTimeSec,
                        onSkip = { viewModel.skipPrologue() }
                    )
                } else if (activeModal == ActiveModal.NONE && activeDialogue == null && deathTransition <= 0f) {
                    TwinStickControls(engine = viewModel.engine, hud = hud)
                    GameHud(
                        hud = hud,
                        onSelectQuickSlot = { viewModel.selectQuickSlot(it) },
                        onOpenCharacter = { viewModel.openModal(ActiveModal.CHARACTER_EQUIPMENT) },
                        onOpenInventory = { viewModel.openModal(ActiveModal.INVENTORY_CRAFT) },
                        onOpenSettings = { viewModel.openModal(ActiveModal.SETTINGS) },
                        onOpenMap = { viewModel.openModal(ActiveModal.WORLD_MAP) },
                        onOpenQuests = { viewModel.openModal(ActiveModal.QUEST_LOG) },
                        onClearNav = { viewModel.clearNavWaypoint() },
                        onSkipTutorial = { viewModel.skipTutorial() }
                    )
                }
                if (deathTransition > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        Color(0x00000000),
                                        Color(0xFF7D0D0D).copy(alpha = deathTransition * 0.85f)
                                    )
                                )
                            )
                    )
                }
            }

            ScreenState.ARENA_5V5 -> {
                ArenaCanvas(
                    engine = viewModel.arenaEngine,
                    frameTick = frameTick
                )
                if (arenaHud.phase == ArenaMatchPhase.ACTIVE) {
                    ArenaTwinStickControls(
                        engine = viewModel.arenaEngine,
                        hud = arenaHud
                    )
                }
                ArenaHud(
                    hud = arenaHud,
                    onPlayAgain = { viewModel.startArenaMatch() },
                    onExitToMenu = { viewModel.openMainMenu() }
                )
            }

            ScreenState.GAME_OVER -> {
                GameOverScreen(
                    stats = lastRunStats,
                    isNewRecord = isNewRecord,
                    onRestart = { viewModel.startNewGame(playPrologue = viewModel.shouldPlayPrologueOnNewGame()) },
                    onMainMenu = { viewModel.openMainMenu() }
                )
            }

            ScreenState.VICTORY -> {
                VictoryScreen(
                    stats = lastRunStats,
                    onContinueEndless = { viewModel.continueEndlessAfterVictory() },
                    onMainMenu = { viewModel.openMainMenu() }
                )
            }

            ScreenState.LEADERBOARD -> {
                LeaderboardScreen(
                    entries = leaderboard,
                    onBack = { viewModel.openMainMenu() }
                )
            }
        }

        // Модальные окна поверх активного экрана
        when (activeModal) {
            ActiveModal.INVENTORY_CRAFT -> InventoryCraftModal(
                hud = hud,
                onUse = { viewModel.useItem(it) },
                onDrop = { viewModel.dropItem(it) },
                onAssignQuickSlot = { slotId, idx -> viewModel.assignQuickSlot(slotId, idx) },
                onCraft = { viewModel.craft(it) },
                onCraftTabOpened = { viewModel.onCraftTabOpened() },
                onOpenCharacter = { viewModel.openModal(ActiveModal.CHARACTER_EQUIPMENT) },
                onClose = { viewModel.closeModal() }
            )

            ActiveModal.CHARACTER_EQUIPMENT -> CharacterEquipmentModal(
                hud = hud,
                frameTick = frameTick,
                onEquipItem = { viewModel.useItem(it) },
                onEquipWeaponToHand = { viewModel.equipWeaponToHand(it) },
                onUnequipSlot = { viewModel.unequipSlot(it) },
                onOpenInventory = { viewModel.openModal(ActiveModal.INVENTORY_CRAFT) },
                onClose = { viewModel.closeModal() }
            )

            ActiveModal.CONTAINER_LOOT -> activeContainer?.let { container ->
                ContainerLootModal(
                    title = container.title,
                    items = container.items,
                    usedSlots = hud.inventory.size,
                    maxSlots = hud.maxSlots,
                    usedWeight = hud.usedWeight,
                    maxWeight = hud.maxWeight,
                    onTake = { viewModel.takeItemFromContainer(it) },
                    onTakeAll = { viewModel.takeAllFromContainer() },
                    onClose = { viewModel.closeModal() }
                )
            }

            ActiveModal.STASH_TRANSFER -> activeStash?.let { stash ->
                StashTransferModal(
                    stash = stash,
                    onTakeFromStash = { viewModel.takeItemFromStash(it) },
                    onPutInStash = { viewModel.moveItemToStash(it) },
                    onClose = { viewModel.closeModal() }
                )
            }

            ActiveModal.TRADER_SHOP -> activeTrader?.let { shop ->
                TraderShopModal(
                    shop = shop,
                    usedSlots = hud.inventory.size,
                    maxSlots = hud.maxSlots,
                    onBuy = { viewModel.buyFromTrader(it) },
                    onSell = { viewModel.sellToTrader(it) },
                    onAcceptContract = { viewModel.acceptTraderContract() },
                    onClaimContract = { viewModel.claimTraderContract() },
                    onClose = { viewModel.closeModal() }
                )
            }

            ActiveModal.PERK_SELECTION -> PerkSelectionModal(
                level = hud.level,
                choices = perkChoices,
                onSelect = { viewModel.selectPerk(it) }
            )

            ActiveModal.SETTINGS -> SettingsModal(
                settings = settings,
                showExitToMenu = screenState == ScreenState.PLAYING,
                musicMotifName = musicMotifName,
                onRegenerateMusic = { viewModel.regenerateMusicMotif() },
                onUpdate = { viewModel.updateSettings(it) },
                onMainMenu = { viewModel.openMainMenu() },
                onClose = { viewModel.closeModal() }
            )

            ActiveModal.WORLD_MAP -> WorldMapModal(
                miniMap = hud.miniMap,
                onSetWaypoint = { name, x, y, custom -> viewModel.setNavWaypoint(name, x, y, custom) },
                onClearWaypoint = { viewModel.clearNavWaypoint() },
                onClose = { viewModel.closeModal() }
            )

            ActiveModal.QUEST_LOG -> QuestLogModal(
                quests = hud.questEntries,
                storyChapters = hud.storyChapters,
                activeWaypoint = hud.miniMap.navWaypoint,
                onSelectQuestWaypoint = { q ->
                    viewModel.setNavWaypoint(q.targetName, q.targetX, q.targetY, false)
                    viewModel.closeModal()
                },
                onOpenStory = { storyId -> viewModel.openStoryChapter(storyId) },
                onSelectStoryWaypoint = { ch ->
                    viewModel.setNavWaypoint(ch.targetName, ch.targetX, ch.targetY, false)
                    viewModel.closeModal()
                },
                onClearWaypoint = { viewModel.clearNavWaypoint() },
                onClose = { viewModel.closeModal() }
            )

            ActiveModal.NONE -> Unit
        }

        if (activeModal == ActiveModal.NONE && screenState == ScreenState.PLAYING && !prologueActive) {
            activeDialogue?.let { session ->
                DialogueModal(
                    session = session,
                    playerAppearance = appearance,
                    frameTick = frameTick,
                    onPlayBlip = { pitch, timbre -> viewModel.playDialogueBlip(pitch, timbre) },
                    onAdvance = { viewModel.advanceDialogue() },
                    onSelectChoice = { viewModel.selectDialogueChoice(it) },
                    onDismiss = { viewModel.dismissDialogue() }
                )
            }
        }
    }
}
