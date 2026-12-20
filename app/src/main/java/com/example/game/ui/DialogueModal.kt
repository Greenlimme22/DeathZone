package com.example.game.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.game.data.CharacterAppearance
import com.example.game.data.DialogueSession
import com.example.game.data.SpeakerId
import com.example.game.data.StoryCatalog
import com.example.ui.theme.*
import kotlinx.coroutines.delay

/**
 * Сюжетное диалоговое окно с крупным пиксельным портретом собеседника,
 * читаемым русским текстом с эффектом печатной машинки и пиксельной озвучкой "бла-бла-бла".
 */
@Composable
fun DialogueModal(
    session: DialogueSession,
    playerAppearance: CharacterAppearance,
    frameTick: Long,
    onPlayBlip: (pitchHz: Float, timbre: Int) -> Unit,
    onAdvance: () -> Unit,
    onSelectChoice: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val line = session.lines.getOrNull(session.currentLineIndex) ?: return
    val profile = remember(line.speaker) { StoryCatalog.speaker(line.speaker) }
    val isLastLine = session.currentLineIndex >= session.lines.lastIndex

    var visibleChars by remember(session.id, session.currentLineIndex) { mutableIntStateOf(0) }
    val fullText = line.text
    val isFinishedTyping = visibleChars >= fullText.length

    LaunchedEffect(session.id, session.currentLineIndex) {
        visibleChars = 0
        for (i in 1..fullText.length) {
            delay(24L)
            visibleChars = i
            val ch = fullText[i - 1]
            if (i % 3 == 1 && !ch.isWhitespace()) {
                onPlayBlip(profile.basePitchHz, profile.timbre)
            }
        }
    }

    val shownText = fullText.take(visibleChars.coerceIn(0, fullText.length))
    val mouthOpen = !isFinishedTyping && (visibleChars % 4 < 2)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AshBlack.copy(alpha = 0.62f))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag("dialogue_modal"),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 780.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(BunkerSlate.copy(alpha = 0.96f))
                .border(
                    width = 1.8.dp,
                    color = if (session.isMainStory) EmberAmberLight else ThirstCyan,
                    shape = RoundedCornerShape(14.dp)
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Заголовок главы / истории и кнопка пропуска
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (session.isMainStory) EmberAmber.copy(alpha = 0.25f) else ThirstCyan.copy(alpha = 0.22f))
                            .border(1.dp, if (session.isMainStory) EmberAmber else ThirstCyan, RoundedCornerShape(5.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (session.isMainStory) "СЮЖЕТ" else "ИСТОРИЯ",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (session.isMainStory) EmberAmberLight else ThirstCyan,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = session.title,
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                        maxLines = 1
                    )
                    Text(
                        text = "${session.currentLineIndex + 1}/${session.lines.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }

                TextButton(
                    onClick = {
                        if (!isFinishedTyping) {
                            visibleChars = fullText.length
                        } else if (!isLastLine && session.choices.isNotEmpty()) {
                            onAdvance()
                        } else {
                            onDismiss()
                        }
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("dialogue_skip_button")
                ) {
                    Text(if (session.choices.isEmpty()) "ПРОПУСТИТЬ" else "ЗАКРЫТЬ", color = TextSecondary)
                }
            }

            // Портрет + реплика
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (!isFinishedTyping) {
                            visibleChars = fullText.length
                        } else if (!isLastLine || session.choices.isEmpty()) {
                            onAdvance()
                        }
                    },
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(104.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(AshBlack)
                            .border(1.5.dp, BorderOlive, RoundedCornerShape(10.dp))
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawDialoguePortraitBust(
                                speaker = line.speaker,
                                playerAppearance = playerAppearance,
                                mouthOpen = mouthOpen,
                                tick = frameTick
                            )
                        }
                        if (line.speaker == SpeakerId.RADIO) {
                            Icon(
                                imageVector = Icons.Default.Radio,
                                contentDescription = "Рация",
                                tint = ThirstCyan,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(5.dp)
                                    .size(16.dp)
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 104.dp, max = 148.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(BunkerSurface)
                        .border(1.dp, BorderOlive.copy(alpha = 0.8f), RoundedCornerShape(10.dp))
                        .padding(10.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (line.speaker == SpeakerId.RADIO) ThirstCyan else EmberAmberLight,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (line.emotion.isNotBlank()) "${profile.role} · ${line.emotion}" else profile.role,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                    Text(
                        text = shownText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextPrimary
                    )
                }
            }

            // Варианты ответа или кнопка «Далее»
            if (isLastLine && isFinishedTyping && session.choices.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    session.choices.forEach { choice ->
                        Button(
                            onClick = { onSelectChoice(choice.id) },
                            colors = ButtonDefaults.buttonColors(containerColor = BunkerSurfaceElevated, contentColor = EmberAmberLight),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("dialogue_choice_${choice.id}")
                        ) {
                            Text(choice.label, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(
                        onClick = {
                            if (!isFinishedTyping) {
                                visibleChars = fullText.length
                            } else {
                                onAdvance()
                            }
                        },
                        modifier = Modifier
                            .defaultMinSize(minWidth = 148.dp, minHeight = 48.dp)
                            .testTag("dialogue_next_button")
                    ) {
                        Text(
                            text = when {
                                !isFinishedTyping -> "ПОКАЗАТЬ ВСЁ"
                                isLastLine -> "ПОНЯТНО"
                                else -> "ДАЛЕЕ"
                            },
                            style = MaterialTheme.typography.labelLarge
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
