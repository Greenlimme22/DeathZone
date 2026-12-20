package com.example.game.engine

import android.content.Context
import android.util.Base64
import com.example.game.data.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

data class SavedNpcState(
    val id: String,
    val x: Float,
    val y: Float,
    val layer: Int,
    val hp: Float,
    val helped: Boolean,
    val followTimerSec: Float,
    val ridingVehicleId: String? = null
)

data class SavedWildlifeState(
    val id: String,
    val kind: WildlifeKind,
    val x: Float,
    val y: Float
)

data class SavedWorldData(
    val dayNumber: Int,
    val timeOfDay: Float,
    val weather: WeatherType,
    val survivor: SurvivorState,
    val runStats: RunStats,
    val perks: List<PerkId>,
    val questStage: Int,
    val inventory: List<InventorySlot>,
    val quickSlots: List<String?>,
    val structures: List<BaseStructure>,
    val searchedContainerIds: Set<String>,
    val explodedBarrelIds: Set<String>,
    val triggeredCarAlarmIds: Set<String>,
    val towerState: RadioTowerState,
    val airdropState: AirdropState,
    val vehicles: List<DrivableVehicle> = emptyList(),
    val npcStates: List<SavedNpcState> = emptyList(),
    val wildlifeStates: List<SavedWildlifeState> = emptyList(),
    val activeContract: TraderContract? = null,
    val completedContracts: Int = 0,
    val navWaypoint: NavWaypoint? = null,
    val seenStoryIds: Set<String> = emptySet()
)

/**
 * Шифрованное локальное хранилище (AES-128-CBC + SHA-256) для:
 * 1. Текущего забега (deadzone_save.dat) — удаляется при смерти (permadeath).
 * 2. Таблицы рекордов Топ-10 (deadzone_leaderboard.dat) — сохраняется навсегда.
 * 3. Настроек и глобального флага обучения (deadzone_settings.json).
 */
class SaveManager(private val context: Context) {
    private val saveFile = File(context.filesDir, "deadzone_save.dat")
    private val leaderboardFile = File(context.filesDir, "deadzone_leaderboard.dat")
    private val settingsFile = File(context.filesDir, "deadzone_settings.json")

    private val aesKey: SecretKeySpec by lazy {
        val raw = ("DeadZone_Offline_Salt_${context.packageName}_v2").toByteArray(Charsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-256").digest(raw)
        SecretKeySpec(digest.copyOf(16), "AES")
    }

    fun hasSave(): Boolean = saveFile.exists() && saveFile.length() > 16

    fun deleteSave() {
        if (saveFile.exists()) saveFile.delete()
    }

    fun saveGame(data: SavedWorldData) {
        try {
            val root = JSONObject().apply {
                put("dayNumber", data.dayNumber)
                put("timeOfDay", data.timeOfDay.toDouble())
                put("weather", data.weather.name)
                put("survivor", serializeSurvivor(data.survivor))
                put("runStats", serializeRunStats(data.runStats))
                put("perks", JSONArray().apply { data.perks.forEach { put(it.name) } })
                put("questStage", data.questStage)
                put("inventory", serializeSlots(data.inventory))
                put("quickSlots", JSONArray().apply { data.quickSlots.forEach { put(it ?: JSONObject.NULL) } })
                put("structures", JSONArray().apply {
                    data.structures.forEach { s ->
                        put(JSONObject().apply {
                            put("id", s.id)
                            put("x", s.x.toDouble())
                            put("y", s.y.toDouble())
                            put("kind", s.kind.name)
                            put("hp", s.hp.toDouble())
                            put("layer", s.layer)
                            put("stored", serializeSlots(s.storedItems))
                        })
                    }
                })
                put("searchedIds", JSONArray().apply { data.searchedContainerIds.forEach { put(it) } })
                put("explodedBarrels", JSONArray().apply { data.explodedBarrelIds.forEach { put(it) } })
                put("triggeredCars", JSONArray().apply { data.triggeredCarAlarmIds.forEach { put(it) } })
                put("tower", JSONObject().apply {
                    put("phase", data.towerState.phase.name)
                    put("holdout", data.towerState.holdoutRemainingSec.toDouble())
                    put("endless", data.towerState.endlessMode)
                })
                put("airdrop", JSONObject().apply {
                    put("active", data.airdropState.active)
                    put("x", data.airdropState.x.toDouble())
                    put("y", data.airdropState.y.toDouble())
                    put("cid", data.airdropState.containerId)
                })
                put("vehicles", JSONArray().apply {
                    data.vehicles.forEach { v ->
                        put(JSONObject().apply {
                            put("id", v.id)
                            put("name", v.name)
                            put("type", v.vehicleType.name)
                            put("x", v.x.toDouble())
                            put("y", v.y.toDouble())
                            put("angle", v.angle.toDouble())
                            put("hp", v.hp.toDouble())
                            put("maxHp", v.maxHp.toDouble())
                            put("fuel", v.fuel.toDouble())
                            put("headlightsOn", v.headlightsOn)
                            put("colorHex", v.bodyColorHex)
                            put("burnTimerSec", v.burnTimerSec.toDouble())
                            put("isDestroyed", v.isDestroyed)
                        })
                    }
                })
                put("npcStates", JSONArray().apply {
                    data.npcStates.forEach { n ->
                        put(JSONObject().apply {
                            put("id", n.id)
                            put("x", n.x.toDouble())
                            put("y", n.y.toDouble())
                            put("layer", n.layer)
                            put("hp", n.hp.toDouble())
                            put("helped", n.helped)
                            put("followTimer", n.followTimerSec.toDouble())
                            put("ridingVehicleId", n.ridingVehicleId ?: JSONObject.NULL)
                        })
                    }
                })
                put("wildlifeStates", JSONArray().apply {
                    data.wildlifeStates.forEach { w ->
                        put(JSONObject().apply {
                            put("id", w.id)
                            put("kind", w.kind.name)
                            put("x", w.x.toDouble())
                            put("y", w.y.toDouble())
                        })
                    }
                })
                put("completedContracts", data.completedContracts)
                data.activeContract?.let { c ->
                    put("activeContract", JSONObject().apply {
                        put("id", c.id)
                        put("kind", c.kind.name)
                        put("title", c.title)
                        put("target", c.targetCount)
                        put("current", c.currentCount)
                        put("rewardCaps", c.rewardCaps)
                        put("rewardItem", c.rewardItem?.name ?: JSONObject.NULL)
                        put("rewardItemCount", c.rewardItemCount)
                    })
                }
                data.navWaypoint?.let { wp ->
                    put("navWaypoint", JSONObject().apply {
                        put("name", wp.name)
                        put("x", wp.x.toDouble())
                        put("y", wp.y.toDouble())
                        put("custom", wp.isCustomPin)
                    })
                }
                put("seenStories", JSONArray().apply { data.seenStoryIds.forEach { put(it) } })
            }
            writeEncryptedWrapper(saveFile, root.toString())
        } catch (_: Throwable) {
        }
    }

    fun loadGame(): SavedWorldData? {
        if (!hasSave()) return null
        return try {
            val jsonStr = readEncryptedWrapper(saveFile) ?: return null
            val root = JSONObject(jsonStr)

            val perks = mutableListOf<PerkId>()
            val pArr = root.optJSONArray("perks")
            if (pArr != null) {
                for (i in 0 until pArr.length()) {
                    runCatching { PerkId.valueOf(pArr.getString(i)) }.getOrNull()?.let { perks.add(it) }
                }
            }

            val qArr = root.getJSONArray("quickSlots")
            val quickSlots = (0 until 4).map { idx ->
                if (idx < qArr.length() && !qArr.isNull(idx)) qArr.getString(idx) else null
            }

            val sArr = root.getJSONArray("structures")
            val structures = mutableListOf<BaseStructure>()
            for (i in 0 until sArr.length()) {
                val obj = sArr.getJSONObject(i)
                val kind = StructureKind.valueOf(obj.getString("kind"))
                structures.add(
                    BaseStructure(
                        id = obj.getString("id"),
                        x = obj.getDouble("x").toFloat(),
                        y = obj.getDouble("y").toFloat(),
                        kind = kind,
                        hp = obj.getDouble("hp").toFloat(),
                        storedItems = deserializeSlots(obj.getJSONArray("stored")).toMutableList(),
                        layer = obj.optInt("layer", 0)
                    )
                )
            }

            val towerObj = root.optJSONObject("tower")
            val towerState = RadioTowerState(
                phase = runCatching {
                    TowerPhase.valueOf(towerObj?.optString("phase") ?: "INACTIVE")
                }.getOrDefault(TowerPhase.INACTIVE),
                holdoutRemainingSec = (towerObj?.optDouble("holdout", 90.0) ?: 90.0).toFloat(),
                endlessMode = towerObj?.optBoolean("endless", false) ?: false
            )

            val dropObj = root.optJSONObject("airdrop")
            val airdropState = AirdropState(
                active = dropObj?.optBoolean("active", false) ?: false,
                x = (dropObj?.optDouble("x", 0.0) ?: 0.0).toFloat(),
                y = (dropObj?.optDouble("y", 0.0) ?: 0.0).toFloat(),
                containerId = dropObj?.optString("cid", "") ?: ""
            )

            val vehicles = mutableListOf<DrivableVehicle>()
            root.optJSONArray("vehicles")?.let { vArr ->
                for (i in 0 until vArr.length()) {
                    val v = vArr.getJSONObject(i)
                    val vType = runCatching { VehicleType.valueOf(v.optString("type", "SEDAN")) }.getOrDefault(VehicleType.SEDAN)
                    vehicles.add(
                        DrivableVehicle(
                            id = v.getString("id"),
                            name = v.optString("name", "Автомобиль"),
                            vehicleType = vType,
                            x = v.getDouble("x").toFloat(),
                            y = v.getDouble("y").toFloat(),
                            angle = v.optDouble("angle", 0.0).toFloat(),
                            hp = v.optDouble("hp", vType.maxHp.toDouble()).toFloat(),
                            maxHp = v.optDouble("maxHp", vType.maxHp.toDouble()).toFloat(),
                            fuel = v.optDouble("fuel", 50.0).toFloat(),
                            headlightsOn = v.optBoolean("headlightsOn", true),
                            bodyColorHex = v.optLong("colorHex", 0xFF476359),
                            burnTimerSec = v.optDouble("burnTimerSec", -1.0).toFloat(),
                            isDestroyed = v.optBoolean("isDestroyed", false)
                        )
                    )
                }
            }

            val npcStates = mutableListOf<SavedNpcState>()
            root.optJSONArray("npcStates")?.let { nArr ->
                for (i in 0 until nArr.length()) {
                    val n = nArr.getJSONObject(i)
                    npcStates.add(
                        SavedNpcState(
                            id = n.getString("id"),
                            x = n.getDouble("x").toFloat(),
                            y = n.getDouble("y").toFloat(),
                            layer = n.optInt("layer", 0),
                            hp = n.optDouble("hp", 100.0).toFloat(),
                            helped = n.optBoolean("helped", false),
                            followTimerSec = n.optDouble("followTimer", 0.0).toFloat(),
                            ridingVehicleId = if (n.isNull("ridingVehicleId")) null else n.optString("ridingVehicleId", "").takeIf { it.isNotEmpty() }
                        )
                    )
                }
            }

            val wildlifeStates = mutableListOf<SavedWildlifeState>()
            root.optJSONArray("wildlifeStates")?.let { wArr ->
                for (i in 0 until wArr.length()) {
                    val w = wArr.getJSONObject(i)
                    val wKind = runCatching { WildlifeKind.valueOf(w.optString("kind", "PIGEON")) }.getOrDefault(WildlifeKind.PIGEON)
                    wildlifeStates.add(
                        SavedWildlifeState(
                            id = w.getString("id"),
                            kind = wKind,
                            x = w.getDouble("x").toFloat(),
                            y = w.getDouble("y").toFloat()
                        )
                    )
                }
            }

            val contractObj = root.optJSONObject("activeContract")
            val activeContract = if (contractObj != null) {
                val kind = runCatching { TraderContractKind.valueOf(contractObj.getString("kind")) }.getOrNull()
                if (kind != null) {
                    val rewardItemName = if (contractObj.isNull("rewardItem")) null else contractObj.optString("rewardItem", "")
                    val rewardItem = rewardItemName?.let { runCatching { ItemId.valueOf(it) }.getOrNull() }
                    TraderContract(
                        id = contractObj.getString("id"),
                        kind = kind,
                        title = contractObj.getString("title"),
                        targetCount = contractObj.getInt("target"),
                        currentCount = contractObj.optInt("current", 0),
                        rewardCaps = contractObj.optInt("rewardCaps", 100),
                        rewardItem = rewardItem,
                        rewardItemCount = contractObj.optInt("rewardItemCount", 1)
                    )
                } else null
            } else null

            val navWpObj = root.optJSONObject("navWaypoint")
            val navWaypoint = if (navWpObj != null) {
                NavWaypoint(
                    name = navWpObj.optString("name", "Метка"),
                    x = navWpObj.getDouble("x").toFloat(),
                    y = navWpObj.getDouble("y").toFloat(),
                    isCustomPin = navWpObj.optBoolean("custom", false)
                )
            } else null

            SavedWorldData(
                dayNumber = root.getInt("dayNumber"),
                timeOfDay = root.getDouble("timeOfDay").toFloat(),
                weather = WeatherType.valueOf(root.getString("weather")),
                survivor = deserializeSurvivor(root.getJSONObject("survivor")),
                runStats = deserializeRunStats(root.optJSONObject("runStats")),
                perks = perks,
                questStage = root.optInt("questStage", 0),
                inventory = deserializeSlots(root.getJSONArray("inventory")),
                quickSlots = quickSlots,
                structures = structures,
                searchedContainerIds = jsonArrayToSet(root.optJSONArray("searchedIds")),
                explodedBarrelIds = jsonArrayToSet(root.optJSONArray("explodedBarrels")),
                triggeredCarAlarmIds = jsonArrayToSet(root.optJSONArray("triggeredCars")),
                towerState = towerState,
                airdropState = airdropState,
                vehicles = vehicles,
                npcStates = npcStates,
                wildlifeStates = wildlifeStates,
                activeContract = activeContract,
                completedContracts = root.optInt("completedContracts", 0),
                navWaypoint = navWaypoint,
                seenStoryIds = jsonArrayToSet(root.optJSONArray("seenStories"))
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun recordLeaderboardEntry(entry: LeaderboardEntry): List<LeaderboardEntry> {
        val list = loadLeaderboard().toMutableList()
        list.add(entry)
        val sorted = sortLeaderboard(list).take(10)
        saveLeaderboard(sorted)
        return sorted
    }

    fun sortLeaderboard(entries: List<LeaderboardEntry>): List<LeaderboardEntry> =
        entries.sortedWith(
            compareByDescending<LeaderboardEntry> { it.daysSurvived }
                .thenByDescending { it.zombiesKilled }
                .thenByDescending { it.distanceMeters }
        )

    fun loadLeaderboard(): List<LeaderboardEntry> {
        if (!leaderboardFile.exists()) return emptyList()
        return try {
            val jsonStr = readEncryptedWrapper(leaderboardFile) ?: return emptyList()
            val arr = JSONArray(jsonStr)
            val result = mutableListOf<LeaderboardEntry>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                result.add(
                    LeaderboardEntry(
                        id = o.getString("id"),
                        dateText = o.getString("dateText"),
                        daysSurvived = o.getInt("daysSurvived"),
                        zombiesKilled = o.getInt("zombiesKilled"),
                        distanceMeters = o.getDouble("distanceMeters").toFloat(),
                        containersLooted = o.getInt("containersLooted"),
                        itemsCrafted = o.getInt("itemsCrafted"),
                        causeOfDeath = o.getString("causeOfDeath"),
                        evacuated = o.optBoolean("evacuated", false)
                    )
                )
            }
            sortLeaderboard(result).take(10)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun saveLeaderboard(entries: List<LeaderboardEntry>) {
        try {
            val arr = JSONArray().apply {
                entries.forEach { e ->
                    put(JSONObject().apply {
                        put("id", e.id)
                        put("dateText", e.dateText)
                        put("daysSurvived", e.daysSurvived)
                        put("zombiesKilled", e.zombiesKilled)
                        put("distanceMeters", e.distanceMeters.toDouble())
                        put("containersLooted", e.containersLooted)
                        put("itemsCrafted", e.itemsCrafted)
                        put("causeOfDeath", e.causeOfDeath)
                        put("evacuated", e.evacuated)
                    })
                }
            }
            writeEncryptedWrapper(leaderboardFile, arr.toString())
        } catch (_: Throwable) {
        }
    }

    fun saveSettings(settings: GameSettings) {
        try {
            val existing = loadSettingsJson() ?: JSONObject()
            existing.apply {
                put("targetFps", settings.targetFps)
                put("highQualityLighting", settings.highQualityLighting)
                put("musicVolume", settings.musicVolume.toDouble())
                put("sfxVolume", settings.sfxVolume.toDouble())
                put("showTutorial", settings.showTutorial)
            }
            settingsFile.writeText(existing.toString(), Charsets.UTF_8)
        } catch (_: Throwable) {
        }
    }

    fun loadSettings(): GameSettings {
        val json = loadSettingsJson() ?: return GameSettings()
        return GameSettings(
            targetFps = json.optInt("targetFps", 60),
            highQualityLighting = json.optBoolean("highQualityLighting", true),
            musicVolume = json.optDouble("musicVolume", 0.55).toFloat(),
            sfxVolume = json.optDouble("sfxVolume", 0.8).toFloat(),
            showTutorial = json.optBoolean("showTutorial", true)
        )
    }

    fun isTutorialCompleted(): Boolean = loadSettingsJson()?.optBoolean("tutorialDone", false) ?: false

    fun setTutorialCompleted(done: Boolean) {
        try {
            val existing = loadSettingsJson() ?: JSONObject()
            existing.put("tutorialDone", done)
            settingsFile.writeText(existing.toString(), Charsets.UTF_8)
        } catch (_: Throwable) {
        }
    }

    fun getSelectedGender(): SurvivorGender = getSavedAppearance().gender

    fun setSelectedGender(gender: SurvivorGender) {
        val current = getSavedAppearance()
        saveAppearance(current.copy(gender = gender))
    }

    fun getSavedAppearance(): CharacterAppearance {
        val json = loadSettingsJson() ?: return CharacterAppearance()
        val rawGender = json.optString("selectedGender", "BOY")
        val gender = runCatching { SurvivorGender.valueOf(rawGender) }.getOrDefault(SurvivorGender.BOY)
        val rawHair = json.optString("hairStyle", HairStyle.SHORT.name)
        val hairStyle = runCatching { HairStyle.valueOf(rawHair) }.getOrDefault(HairStyle.SHORT)
        val rawBeard = json.optString("beardStyle", BeardStyle.NONE.name)
        val beardStyle = runCatching { BeardStyle.valueOf(rawBeard) }.getOrDefault(BeardStyle.NONE)
        return CharacterAppearance(
            gender = gender,
            skinToneIndex = json.optInt("skinToneIndex", 1).coerceIn(0, AppearancePalette.skinToneHex.lastIndex),
            hairStyle = hairStyle,
            hairColorIndex = json.optInt("hairColorIndex", 0).coerceIn(0, AppearancePalette.hairColorHex.lastIndex),
            beardStyle = beardStyle,
            eyeColorIndex = json.optInt("eyeColorIndex", 0).coerceIn(0, AppearancePalette.eyeColorHex.lastIndex),
            jacketColorIndex = json.optInt("jacketColorIndex", 0).coerceIn(0, AppearancePalette.jacketColorHex.lastIndex)
        )
    }

    fun saveAppearance(app: CharacterAppearance) {
        try {
            val existing = loadSettingsJson() ?: JSONObject()
            existing.put("selectedGender", app.gender.name)
            existing.put("skinToneIndex", app.skinToneIndex)
            existing.put("hairStyle", app.hairStyle.name)
            existing.put("hairColorIndex", app.hairColorIndex)
            existing.put("beardStyle", app.beardStyle.name)
            existing.put("eyeColorIndex", app.eyeColorIndex)
            existing.put("jacketColorIndex", app.jacketColorIndex)
            settingsFile.writeText(existing.toString(), Charsets.UTF_8)
        } catch (_: Throwable) {
        }
    }

    fun isPrologueCompleted(): Boolean = loadSettingsJson()?.optBoolean("prologueDone", false) ?: false

    fun setPrologueCompleted(done: Boolean) {
        try {
            val existing = loadSettingsJson() ?: JSONObject()
            existing.put("prologueDone", done)
            settingsFile.writeText(existing.toString(), Charsets.UTF_8)
        } catch (_: Throwable) {
        }
    }

    private fun loadSettingsJson(): JSONObject? {
        if (!settingsFile.exists()) return null
        return runCatching { JSONObject(settingsFile.readText(Charsets.UTF_8)) }.getOrNull()
    }

    private fun jsonArrayToSet(arr: JSONArray?): Set<String> {
        val set = mutableSetOf<String>()
        if (arr != null) {
            for (i in 0 until arr.length()) set.add(arr.getString(i))
        }
        return set
    }

    private fun writeEncryptedWrapper(file: File, plainJson: String) {
        val jsonBytes = plainJson.toByteArray(Charsets.UTF_8)
        val encrypted = encrypt(jsonBytes)
        val hash = sha256Hex(jsonBytes)
        val wrapper = JSONObject().apply {
            put("v", 2)
            put("sig", hash)
            put("payload", encrypted)
        }
        file.writeText(wrapper.toString(), Charsets.UTF_8)
    }

    private fun readEncryptedWrapper(file: File): String? {
        val wrapper = JSONObject(file.readText(Charsets.UTF_8))
        val sig = wrapper.getString("sig")
        val payload = wrapper.getString("payload")
        val decrypted = decrypt(payload)
        if (sha256Hex(decrypted) != sig) return null
        return String(decrypted, Charsets.UTF_8)
    }

    private fun serializeSurvivor(s: SurvivorState) = JSONObject().apply {
        put("x", s.x.toDouble())
        put("y", s.y.toDouble())
        put("aimAngle", s.aimAngle.toDouble())
        put("facingLeft", s.facingLeft)
        put("hp", s.hp.toDouble())
        put("maxHpCap", s.maxHpCap.toDouble())
        put("bonusMaxHp", s.bonusMaxHp.toDouble())
        put("hasArmor", s.hasArmor)
        put("armorTier", s.armorTier.name)
        put("helmetTier", s.helmetTier.name)
        put("equippedArmorItem", s.equippedArmorItem?.name ?: JSONObject.NULL)
        put("equippedHelmetItem", s.equippedHelmetItem?.name ?: JSONObject.NULL)
        put("equippedBackpackItem", s.equippedBackpackItem?.name ?: JSONObject.NULL)
        put("gender", s.gender.name)
        put("appearance", JSONObject().apply {
            put("gender", s.appearance.gender.name)
            put("skinToneIndex", s.appearance.skinToneIndex)
            put("hairStyle", s.appearance.hairStyle.name)
            put("hairColorIndex", s.appearance.hairColorIndex)
            put("beardStyle", s.appearance.beardStyle.name)
            put("eyeColorIndex", s.appearance.eyeColorIndex)
            put("jacketColorIndex", s.appearance.jacketColorIndex)
        })
        put("stamina", s.stamina.toDouble())
        put("hunger", s.hunger.toDouble())
        put("thirst", s.thirst.toDouble())
        put("battery", s.battery.toDouble())
        put("isBleeding", s.isBleeding)
        put("isInfected", s.isInfected)
        put("isCrouching", s.isCrouching)
        put("isFlashlightOn", s.isFlashlightOn)
        put("backpackLevel", s.backpackLevel)
        put("activeQuickSlot", s.activeQuickSlot)
        put("kills", s.kills)
        put("level", s.level)
        put("xp", s.xp)
        put("currentLayer", s.currentLayer)
        put("caps", s.caps)
        put("drivingVehicleId", s.drivingVehicleId ?: JSONObject.NULL)
    }

    private fun deserializeSurvivor(o: JSONObject): SurvivorState {
        val legacyArmor = o.optBoolean("hasArmor", false)
        val armorTier = runCatching {
            ArmorTier.valueOf(o.optString("armorTier", if (legacyArmor) "LIGHT" else "NONE"))
        }.getOrDefault(if (legacyArmor) ArmorTier.LIGHT else ArmorTier.NONE)
        val helmetTier = runCatching {
            HelmetTier.valueOf(o.optString("helmetTier", "NONE"))
        }.getOrDefault(HelmetTier.NONE)
        val backpackLvl = o.optInt("backpackLevel", 1).coerceIn(1, 4)
        val eqArmorItem = o.optString("equippedArmorItem", "").takeIf { it.isNotEmpty() && it != "null" }
            ?.let { runCatching { ItemId.valueOf(it) }.getOrNull() }
            ?: when (armorTier) {
                ArmorTier.LIGHT -> ItemId.BODY_ARMOR
                ArmorTier.MILITARY -> ItemId.MILITARY_ARMOR
                ArmorTier.NONE -> null
            }
        val eqHelmetItem = o.optString("equippedHelmetItem", "").takeIf { it.isNotEmpty() && it != "null" }
            ?.let { runCatching { ItemId.valueOf(it) }.getOrNull() }
            ?: when (helmetTier) {
                HelmetTier.BEANIE -> ItemId.HAT_BEANIE
                HelmetTier.CAP -> ItemId.HAT_CAP
                HelmetTier.MOTO_HELMET -> ItemId.HELMET_MOTO
                HelmetTier.MILITARY_HELMET -> ItemId.HELMET_MILITARY
                HelmetTier.NONE -> null
            }
        val eqBackpackItem = o.optString("equippedBackpackItem", "").takeIf { it.isNotEmpty() && it != "null" }
            ?.let { runCatching { ItemId.valueOf(it) }.getOrNull() }
            ?: when (backpackLvl) {
                2 -> ItemId.BACKPACK_TRAVEL
                3 -> ItemId.BACKPACK_TACTICAL
                4 -> ItemId.BACKPACK_MILITARY
                else -> null
            }
        val gender = runCatching {
            SurvivorGender.valueOf(o.optString("gender", "BOY"))
        }.getOrDefault(SurvivorGender.BOY)
        val appObj = o.optJSONObject("appearance")
        val appearance = if (appObj != null) {
            val ag = runCatching { SurvivorGender.valueOf(appObj.optString("gender", gender.name)) }.getOrDefault(gender)
            val hs = runCatching { HairStyle.valueOf(appObj.optString("hairStyle", HairStyle.SHORT.name)) }.getOrDefault(HairStyle.SHORT)
            val bs = runCatching { BeardStyle.valueOf(appObj.optString("beardStyle", BeardStyle.NONE.name)) }.getOrDefault(BeardStyle.NONE)
            CharacterAppearance(
                gender = ag,
                skinToneIndex = appObj.optInt("skinToneIndex", 1).coerceIn(0, AppearancePalette.skinToneHex.lastIndex),
                hairStyle = hs,
                hairColorIndex = appObj.optInt("hairColorIndex", 0).coerceIn(0, AppearancePalette.hairColorHex.lastIndex),
                beardStyle = bs,
                eyeColorIndex = appObj.optInt("eyeColorIndex", 0).coerceIn(0, AppearancePalette.eyeColorHex.lastIndex),
                jacketColorIndex = appObj.optInt("jacketColorIndex", 0).coerceIn(0, AppearancePalette.jacketColorHex.lastIndex)
            )
        } else {
            CharacterAppearance(gender = gender)
        }
        return SurvivorState(
            x = o.getDouble("x").toFloat(),
            y = o.getDouble("y").toFloat(),
            aimAngle = o.optDouble("aimAngle", 0.0).toFloat(),
            facingLeft = o.optBoolean("facingLeft", false),
            hp = o.getDouble("hp").toFloat(),
            maxHpCap = o.getDouble("maxHpCap").toFloat(),
            bonusMaxHp = o.optDouble("bonusMaxHp", 0.0).toFloat(),
            hasArmor = legacyArmor || armorTier != ArmorTier.NONE,
            armorTier = armorTier,
            helmetTier = helmetTier,
            equippedArmorItem = eqArmorItem,
            equippedHelmetItem = eqHelmetItem,
            equippedBackpackItem = eqBackpackItem,
            gender = gender,
            appearance = appearance,
            stamina = o.getDouble("stamina").toFloat(),
            hunger = o.getDouble("hunger").toFloat(),
            thirst = o.getDouble("thirst").toFloat(),
            battery = o.getDouble("battery").toFloat(),
            isBleeding = o.getBoolean("isBleeding"),
            isInfected = o.getBoolean("isInfected"),
            isCrouching = o.getBoolean("isCrouching"),
            isFlashlightOn = o.getBoolean("isFlashlightOn"),
            backpackLevel = backpackLvl,
            activeQuickSlot = o.getInt("activeQuickSlot"),
            kills = o.getInt("kills"),
            level = o.optInt("level", 1),
            xp = o.optInt("xp", 0),
            currentLayer = o.optInt("currentLayer", 0),
            caps = o.optInt("caps", 55),
            drivingVehicleId = if (o.isNull("drivingVehicleId")) null else o.optString("drivingVehicleId", "").takeIf { it.isNotEmpty() }
        )
    }

    private fun serializeRunStats(r: RunStats) = JSONObject().apply {
        put("days", r.daysSurvived)
        put("kills", r.zombiesKilled)
        put("dist", r.distanceMeters.toDouble())
        put("loot", r.containersLooted)
        put("craft", r.itemsCrafted)
        put("cause", r.causeOfDeath)
    }

    private fun deserializeRunStats(o: JSONObject?): RunStats = if (o == null) RunStats() else RunStats(
        daysSurvived = o.optInt("days", 1),
        zombiesKilled = o.optInt("kills", 0),
        distanceMeters = o.optDouble("dist", 0.0).toFloat(),
        containersLooted = o.optInt("loot", 0),
        itemsCrafted = o.optInt("craft", 0),
        causeOfDeath = o.optString("cause", "Выжил")
    )

    private fun serializeSlots(slots: List<InventorySlot>) = JSONArray().apply {
        slots.forEach { slot ->
            put(JSONObject().apply {
                put("id", slot.id)
                put("item", slot.item.name)
                put("count", slot.count)
                put("durability", slot.durability)
                put("magAmmo", slot.magAmmo)
            })
        }
    }

    private fun deserializeSlots(arr: JSONArray): List<InventorySlot> {
        val list = mutableListOf<InventorySlot>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val item = runCatching { ItemId.valueOf(o.getString("item")) }.getOrNull() ?: continue
            list.add(
                InventorySlot(
                    id = o.getString("id"),
                    item = item,
                    count = o.getInt("count"),
                    durability = o.optInt("durability", item.maxDurability),
                    magAmmo = o.optInt("magAmmo", item.magSize)
                )
            )
        }
        return list
    }

    private fun encrypt(plain: ByteArray): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        val iv = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        cipher.init(Cipher.ENCRYPT_MODE, aesKey, IvParameterSpec(iv))
        val encrypted = cipher.doFinal(plain)
        return Base64.encodeToString(iv + encrypted, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): ByteArray {
        val raw = Base64.decode(encoded, Base64.NO_WRAP)
        val iv = raw.copyOfRange(0, 16)
        val cipherBytes = raw.copyOfRange(16, raw.size)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, aesKey, IvParameterSpec(iv))
        return cipher.doFinal(cipherBytes)
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
}
