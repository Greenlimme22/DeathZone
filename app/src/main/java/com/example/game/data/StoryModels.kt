package com.example.game.data

import androidx.compose.runtime.Immutable

enum class SpeakerId {
    HERO,
    ELENA,
    VIKTOR,
    MARKUS,
    VOLKOV,
    MAX,
    RADIO
}

@Immutable
data class SpeakerProfile(
    val id: SpeakerId,
    val name: String,
    val role: String,
    val basePitchHz: Float,
    val timbre: Int, // 0 = square/retro, 1 = soft triangle/radio, 2 = gritty saw
    val jacketColorHex: Long,
    val hairColorHex: Long,
    val hasBeard: Boolean = false,
    val isFemale: Boolean = false,
    val isHelmeted: Boolean = false
)

sealed interface DialogueAction {
    data object None : DialogueAction
    data object Close : DialogueAction
    data class SetWaypoint(val name: String, val x: Float, val y: Float) : DialogueAction
    data class GiveReward(val item: ItemId?, val count: Int = 1, val caps: Int = 0) : DialogueAction
    data class AcceptSideMission(
        val storyId: String,
        val rewardItem: ItemId? = null,
        val rewardCount: Int = 1,
        val rewardCaps: Int = 0,
        val waypointName: String? = null,
        val waypointX: Float = 0f,
        val waypointY: Float = 0f
    ) : DialogueAction
    data object OpenTrader : DialogueAction
    data class RecruitAlly(val npcId: String) : DialogueAction
}

@Immutable
data class DialogueLine(
    val speaker: SpeakerId,
    val text: String,
    val emotion: String = ""
)

@Immutable
data class DialogueChoice(
    val id: String,
    val label: String,
    val action: DialogueAction
)

@Immutable
data class DialogueSession(
    val id: String,
    val title: String,
    val isMainStory: Boolean,
    val lines: List<DialogueLine>,
    val choices: List<DialogueChoice>,
    val currentLineIndex: Int = 0
)

@Immutable
data class StoryChapterInfo(
    val id: String,
    val chapterNumber: Int,
    val title: String,
    val isMainStory: Boolean,
    val summary: String,
    val isUnlocked: Boolean,
    val isCompleted: Boolean,
    val targetName: String,
    val targetX: Float,
    val targetY: Float,
    val npcId: String? = null
)

object StoryCatalog {
    val speakers: Map<SpeakerId, SpeakerProfile> = mapOf(
        SpeakerId.HERO to SpeakerProfile(
            id = SpeakerId.HERO,
            name = "Вы",
            role = "Выживший • Оперативник",
            basePitchHz = 215f,
            timbre = 0,
            jacketColorHex = 0xFF3E5641L,
            hairColorHex = 0xFF3E2723L
        ),
        SpeakerId.ELENA to SpeakerProfile(
            id = SpeakerId.ELENA,
            name = "Елена Воронова",
            role = "Следопыт • Сектор «Парк»",
            basePitchHz = 365f,
            timbre = 1,
            jacketColorHex = 0xFF2D6A4FL,
            hairColorHex = 0xFF8D4E2AL,
            isFemale = true
        ),
        SpeakerId.VIKTOR to SpeakerProfile(
            id = SpeakerId.VIKTOR,
            name = "Механик Виктор",
            role = "Инженер • Гараж №1",
            basePitchHz = 175f,
            timbre = 2,
            jacketColorHex = 0xFF6B4C35L,
            hairColorHex = 0xFF2B2D42L,
            hasBeard = true
        ),
        SpeakerId.MARKUS to SpeakerProfile(
            id = SpeakerId.MARKUS,
            name = "Док Маркус",
            role = "Хирург • Городская клиника",
            basePitchHz = 240f,
            timbre = 1,
            jacketColorHex = 0xFFCFD8DCL,
            hairColorHex = 0xFF607D8BL,
            hasBeard = true
        ),
        SpeakerId.VOLKOV to SpeakerProfile(
            id = SpeakerId.VOLKOV,
            name = "Сержант Волков",
            role = "Ветеран блокпоста • ТРЦ «Горизонт»",
            basePitchHz = 152f,
            timbre = 2,
            jacketColorHex = 0xFF4B5320L,
            hairColorHex = 0xFF212121L,
            isHelmeted = true
        ),
        SpeakerId.MAX to SpeakerProfile(
            id = SpeakerId.MAX,
            name = "Торговец Макс",
            role = "Хранитель бункера",
            basePitchHz = 205f,
            timbre = 0,
            jacketColorHex = 0xFF7F5539L,
            hairColorHex = 0xFF4A3728L,
            hasBeard = true
        ),
        SpeakerId.RADIO to SpeakerProfile(
            id = SpeakerId.RADIO,
            name = "Волна 104.5 МГц",
            role = "Аварийный ретранслятор",
            basePitchHz = 440f,
            timbre = 1,
            jacketColorHex = 0xFF263238L,
            hairColorHex = 0xFF37474FL,
            isHelmeted = true
        )
    )

    fun speaker(id: SpeakerId): SpeakerProfile =
        speakers[id] ?: speakers.getValue(SpeakerId.HERO)

    fun buildSession(storyId: String, playerName: String): DialogueSession? {
        val heroName = playerName.ifBlank { "Рейнджер" }
        return when (storyId) {
            "main_crash" -> DialogueSession(
                id = "main_crash",
                title = "Глава I • Пепел на взлётке",
                isMainStory = true,
                lines = listOf(
                    DialogueLine(
                        SpeakerId.RADIO,
                        "«...Приём! Если кто-то из группы «Кедр» пережил падение борта — северный бункер ещё держит герметику!»"
                    ),
                    DialogueLine(
                        SpeakerId.HERO,
                        "Чёрт... Голова раскалывается. Я ($heroName) один уцелел у костра. В ящике рядом должны быть бинты и обломки для крафта."
                    ),
                    DialogueLine(
                        SpeakerId.RADIO,
                        "«В рюкзаке тесно — собери тряпки и доски в разделе КРАФТ, сшей походный рюкзак и пробьёшься в Бункер!»"
                    )
                ),
                choices = listOf(
                    DialogueChoice(
                        id = "crash_wp_bunker",
                        label = "Проложить курс к Бункеру",
                        action = DialogueAction.SetWaypoint("Бункер выживших", 1220f, 1520f)
                    ),
                    DialogueChoice(
                        id = "crash_close",
                        label = "Осмотреть лагерь и собрать вещи",
                        action = DialogueAction.Close
                    )
                )
            )

            "main_bunker" -> DialogueSession(
                id = "main_bunker",
                title = "Глава II • Холодный приём",
                isMainStory = true,
                lines = listOf(
                    DialogueLine(
                        SpeakerId.MAX,
                        "Стоять! Руки на виду... Живой? Нечасто к нам доходят пешком через этот туман."
                    ),
                    DialogueLine(
                        SpeakerId.HERO,
                        "Рация поймала ваш сигнал. Что случилось со станцией «Север-4»? Заражённые лезут со всех сторон."
                    ),
                    DialogueLine(
                        SpeakerId.MAX,
                        "Эпицентр за больницей. Вышка связи на востоке заглохла три дня назад — без чипа военного связиста не вызвать эвакуацию."
                    ),
                    DialogueLine(
                        SpeakerId.MAX,
                        "Но сперва зайди в Городскую клинику за антибиотиками. Инфекция в этом секторе сжирает запас здоровья за минуты."
                    )
                ),
                choices = listOf(
                    DialogueChoice(
                        id = "bunker_trade",
                        label = "Открыть обмен и припасы",
                        action = DialogueAction.OpenTrader
                    ),
                    DialogueChoice(
                        id = "bunker_wp_clinic",
                        label = "Отметить Клинику на карте",
                        action = DialogueAction.SetWaypoint("Городская клиника", 2790f, 1665f)
                    )
                )
            )

            "main_clinic" -> DialogueSession(
                id = "main_clinic",
                title = "Глава III • Белый халат в крови",
                isMainStory = true,
                lines = listOf(
                    DialogueLine(
                        SpeakerId.MARKUS,
                        "Тише, не топай! Крикуны патрулируют двор. Их вопль срывает всю стаю с квартала."
                    ),
                    DialogueLine(
                        SpeakerId.HERO,
                        "Док? Макс из бункера сказал, у вас оставались антибиотики и карты эвакуации."
                    ),
                    DialogueLine(
                        SpeakerId.MARKUS,
                        "Я собрал образцы, но конвой на АЗС и восточный КПП забрали остатки топлива и армейские рации. Без дизеля генератор вышки не заведётся."
                    )
                ),
                choices = listOf(
                    DialogueChoice(
                        id = "clinic_wp_gas",
                        label = "Поставить метку на АЗС (Топливо)",
                        action = DialogueAction.SetWaypoint("АЗС «Трасса-7»", 2900f, 3440f)
                    ),
                    DialogueChoice(
                        id = "clinic_ally",
                        label = "Позвать Дока в напарники",
                        action = DialogueAction.RecruitAlly("npc_ally_clinic")
                    )
                )
            )

            "main_gas" -> DialogueSession(
                id = "main_gas",
                title = "Глава IV • Запах бензина",
                isMainStory = true,
                lines = listOf(
                    DialogueLine(
                        SpeakerId.HERO,
                        "Канистры на месте, а следы шин уходят к Военному блокпосту. Армейцы пытались прорваться на восток..."
                    ),
                    DialogueLine(
                        SpeakerId.RADIO,
                        "«...Внимание! Автоматический маяк КПП активен. Требуется ручная перезагрузка радиовышки в секторе Восток!»"
                    )
                ),
                choices = listOf(
                    DialogueChoice(
                        id = "gas_wp_mil",
                        label = "Курс на Военный блокпост",
                        action = DialogueAction.SetWaypoint("Военный блокпост", 5640f, 3550f)
                    ),
                    DialogueChoice(
                        id = "gas_close",
                        label = "Дальше на свой страх",
                        action = DialogueAction.Close
                    )
                )
            )

            "main_tower" -> DialogueSession(
                id = "main_tower",
                title = "Глава V • Сигнал сквозь шторм",
                isMainStory = true,
                lines = listOf(
                    DialogueLine(
                        SpeakerId.RADIO,
                        "«Питание на вышку подано! Калибровка антенны... Готовьтесь к прорыву орды!»"
                    ),
                    DialogueLine(
                        SpeakerId.HERO,
                        "Все стволы к бою! Надо удержать периметр, пока маяк не пробьёт облака!"
                    )
                ),
                choices = listOf(
                    DialogueChoice(
                        id = "tower_close",
                        label = "Встать в оборону!",
                        action = DialogueAction.Close
                    )
                )
            )

            "side_elena" -> DialogueSession(
                id = "side_elena",
                title = "Побочная история • Следы в парке",
                isMainStory = false,
                lines = listOf(
                    DialogueLine(
                        SpeakerId.ELENA,
                        "Слава небу, нормальный человек! Я уже думала, осталась одна среди этих тварей."
                    ),
                    DialogueLine(
                        SpeakerId.HERO,
                        "Что ты здесь делаешь, в самом парке? Ночью здесь не выжить без света."
                    ),
                    DialogueLine(
                        SpeakerId.ELENA,
                        "Я потеряла отряд у пруда. Если возьмёшь меня с собой или подбросишь на машине — я отлично бью с дальней дистанции и знаю тайники с болтами!"
                    )
                ),
                choices = listOf(
                    DialogueChoice(
                        id = "elena_recruit",
                        label = "Идём со мной! (Напарница)",
                        action = DialogueAction.RecruitAlly("npc_ally_park")
                    ),
                    DialogueChoice(
                        id = "elena_reward",
                        label = "Поделись наводкой на тайник",
                        action = DialogueAction.AcceptSideMission(
                            storyId = "side_elena",
                            rewardItem = ItemId.AMMO_BOLT,
                            rewardCount = 10,
                            rewardCaps = 25,
                            waypointName = "Охотничий тайник (Арбалет)",
                            waypointX = 2780f,
                            waypointY = 2360f
                        )
                    )
                )
            )

            "side_viktor" -> DialogueSession(
                id = "side_viktor",
                title = "Побочная история • Мастерская Виктора",
                isMainStory = false,
                lines = listOf(
                    DialogueLine(
                        SpeakerId.VIKTOR,
                        "Эй, путник! Замок на моём гараже заклинило ещё до эвакуации, а во дворе бродят толстяки."
                    ),
                    DialogueLine(
                        SpeakerId.HERO,
                        "Могу прикрыть. У тебя остались запчасти для машин и нормальное снаряжение?"
                    ),
                    DialogueLine(
                        SpeakerId.VIKTOR,
                        "У меня припрятана тяжёлая монтировка и крепкий походный рюкзак — забери, пригодится! А в гараже ещё найдёшь ремкомплект для тачки."
                    )
                ),
                choices = listOf(
                    DialogueChoice(
                        id = "viktor_gift",
                        label = "Забрать рюкзак и лом",
                        action = DialogueAction.AcceptSideMission(
                            storyId = "side_viktor",
                            rewardItem = ItemId.CROWBAR,
                            rewardCount = 1,
                            rewardCaps = 30
                        )
                    ),
                    DialogueChoice(
                        id = "viktor_backpack",
                        label = "Сразу взять Походный рюкзак (18 сл.)",
                        action = DialogueAction.AcceptSideMission(
                            storyId = "side_viktor",
                            rewardItem = ItemId.BACKPACK_TRAVEL,
                            rewardCount = 1,
                            rewardCaps = 20
                        )
                    )
                )
            )

            "side_markus" -> DialogueSession(
                id = "side_markus",
                title = "Побочная история • Рецепт выживания",
                isMainStory = false,
                lines = listOf(
                    DialogueLine(
                        SpeakerId.MARKUS,
                        "Слушай внимательно: если зараза опустит твой потолок здоровья, обычные бинты не вернут максимум!"
                    ),
                    DialogueLine(
                        SpeakerId.HERO,
                        "Как тогда восстановить утраченный лимит HP?"
                    ),
                    DialogueLine(
                        SpeakerId.MARKUS,
                        "Только антибиотиками или травяным сбором. Держи одну упаковку от меня — и береги шею!"
                    )
                ),
                choices = listOf(
                    DialogueChoice(
                        id = "markus_take",
                        label = "Принять антибиотики (+25 крышек)",
                        action = DialogueAction.AcceptSideMission(
                            storyId = "side_markus",
                            rewardItem = ItemId.ANTIBIOTICS,
                            rewardCount = 1,
                            rewardCaps = 25
                        )
                    ),
                    DialogueChoice(
                        id = "markus_join",
                        label = "Идти вместе к центру",
                        action = DialogueAction.RecruitAlly("npc_ally_clinic")
                    )
                )
            )

            "side_volkov" -> DialogueSession(
                id = "side_volkov",
                title = "Побочная история • Забытый арсенал",
                isMainStory = false,
                lines = listOf(
                    DialogueLine(
                        SpeakerId.VOLKOV,
                        "Здравия! Я Волков. Слышал, ты нацелился на восточный сектор? Туда с одной битой не суйся."
                    ),
                    DialogueLine(
                        SpeakerId.HERO,
                        "Оружия мало. Есть наводка на что-то посерьёзнее пистолета?"
                    ),
                    DialogueLine(
                        SpeakerId.VOLKOV,
                        "В особняке на севере коллекционер хранил настоящую катану, а в оружейной ТРЦ лежал ПП «Витязь». Я прикрою спину, если пойдёшь туда!"
                    )
                ),
                choices = listOf(
                    DialogueChoice(
                        id = "volkov_katana_wp",
                        label = "Метка на Особняк (Катана)",
                        action = DialogueAction.AcceptSideMission(
                            storyId = "side_volkov",
                            rewardItem = ItemId.AMMO_9MM,
                            rewardCount = 16,
                            rewardCaps = 35,
                            waypointName = "Особняк коллекционера (Катана)",
                            waypointX = 4150f,
                            waypointY = 1220f
                        )
                    ),
                    DialogueChoice(
                        id = "volkov_recruit",
                        label = "Сержант, в строй! (Напарник)",
                        action = DialogueAction.RecruitAlly("npc_ally_east")
                    )
                )
            )

            else -> null
        }
    }
}
