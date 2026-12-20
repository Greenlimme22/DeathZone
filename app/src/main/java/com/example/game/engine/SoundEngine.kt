package com.example.game.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.game.data.ZombieArchetype
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Надёжный оффлайн software-микшер звука на одном AudioTrack в режиме MODE_STREAM (44100 Hz).
 * Выделенный фоновый поток смешивает фоновую процедурную музыку (меню/выживание/ночь и тревога)
 * и до 8 одновременных SFX-голосов в единый PCM-буфер без лишних аллокаций.
 */
class SoundEngine {
    private enum class VoiceKind {
        GUNSHOT_PISTOL,
        GUNSHOT_HEAVY,
        FOOTSTEP,
        MELEE_SWING,
        HIT_FLESH,
        HIT_METAL,
        EXPLOSION,
        CAR_ALARM,
        SCREAMER_SHRIEK,
        ZOMBIE_GROWL,
        RADIO_SOS,
        HELI_ROTOR,
        LEVEL_UP,
        LOOT_PICKUP,
        UI_CLICK,
        AMBIENT_WIND,
        HORROR_STING,
        DIALOGUE_BLIP,
        VACCINE_DART,
        CONVERSION_CHIME
    }

    private class VoiceSlot {
        @Volatile var active: Boolean = false
        var kind: VoiceKind = VoiceKind.UI_CLICK
        var elapsedSec: Float = 0f
        var durationSec: Float = 0.1f
        var volume: Float = 0.5f
        var lowPassAlpha: Float = 0.35f
        var prevFiltered: Float = 0f
        var paramFlag: Boolean = false
        var paramInt: Int = 0
        var paramFloat: Float = 220f
        var rngState: Int = 123456789
    }

    private val sampleRate = 44100
    private val chunkSamples = 512
    private val maxVoices = 8
    private val voices = Array(maxVoices) { VoiceSlot() }
    private val voiceLock = Any()

    @Volatile var sfxVolume: Float = 0.8f
    @Volatile var musicVolume: Float = 0.55f
    @Volatile private var musicInMenu: Boolean = true
    @Volatile private var musicIntense: Boolean = false
    @Volatile private var musicMotifIndex: Int = 0
    @Volatile private var isPaused: Boolean = false
    @Volatile private var released: Boolean = false

    private var audioTrack: AudioTrack? = null
    private var lastAmbientTime = 0L
    private var lastRotorTime = 0L
    private var lastAlarmTime = 0L
    private var lastGrowlTime = 0L
    private var lastBlipTime = 0L
    private var musicTimeSec = 0.0
    private var musicNoiseLp = 0f
    private var musicRng = 2463534242.toInt()

    private val mixerThread: Thread

    init {
        initAudioTrackSafely()
        mixerThread = Thread({ runMixerLoop() }, "DeadZone-AudioMixer").apply {
            isDaemon = true
            start()
        }
    }

    private fun initAudioTrackSafely() {
        try {
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val bufBytes = max(minBuf, chunkSamples * 4)
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            if (track.state == AudioTrack.STATE_INITIALIZED) {
                if (!isPaused) {
                    track.play()
                }
                audioTrack = track
            } else {
                track.release()
            }
        } catch (_: Throwable) {
            audioTrack = null
        }
    }

    private fun runMixerLoop() {
        val mixFloat = FloatArray(chunkSamples)
        val pcmOut = ShortArray(chunkSamples)
        val dt = 1f / sampleRate

        while (!released) {
            val track = audioTrack
            if (isPaused || track == null || track.state != AudioTrack.STATE_INITIALIZED) {
                try {
                    Thread.sleep(24L)
                } catch (_: InterruptedException) {
                    break
                }
                continue
            }

            mixFloat.fill(0f)
            var anyActive = false

            synchronized(voiceLock) {
                for (v in voices) {
                    if (!v.active) continue
                    anyActive = true
                    for (i in 0 until chunkSamples) {
                        val t = v.elapsedSec
                        if (t >= v.durationSec) {
                            v.active = false
                            break
                        }
                        val raw = sampleVoice(v, t, dt) * v.volume
                        v.prevFiltered += v.lowPassAlpha * (raw - v.prevFiltered)
                        mixFloat[i] += v.prevFiltered
                        v.elapsedSec += dt
                    }
                }
            }

            val dtMusic = 1.0 / sampleRate
            val mVol = musicVolume.coerceIn(0f, 1f)
            val musicActive = mVol > 0.015f
            if (musicActive) {
                anyActive = true
                val inMenu = musicInMenu
                val intense = musicIntense
                val masterScale = mVol * (if (inMenu) 0.34f else 0.27f)
                for (i in 0 until chunkSamples) {
                    mixFloat[i] += sampleBackgroundMusic(musicTimeSec, inMenu, intense) * masterScale
                    musicTimeSec += dtMusic
                }
            }

            if (!anyActive) {
                pcmOut.fill(0)
                try {
                    Thread.sleep(10L)
                } catch (_: InterruptedException) {
                    break
                }
                continue
            }

            for (i in 0 until chunkSamples) {
                val soft = tanh((mixFloat[i] * 1.25f).toDouble()).toFloat()
                val clamped = soft.coerceIn(-0.98f, 0.98f)
                pcmOut[i] = (clamped * Short.MAX_VALUE).toInt().toShort()
            }

            try {
                if (track.playState != AudioTrack.PLAYSTATE_PLAYING && !isPaused) {
                    track.play()
                }
                val written = track.write(pcmOut, 0, chunkSamples, AudioTrack.WRITE_BLOCKING)
                if (written < 0) {
                    Thread.sleep(12L)
                }
            } catch (_: IllegalStateException) {
                try {
                    Thread.sleep(20L)
                } catch (_: InterruptedException) {
                    break
                }
            } catch (_: Throwable) {
                try {
                    Thread.sleep(20L)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }
    }

    private fun nextNoise(v: VoiceSlot): Float {
        var x = v.rngState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        v.rngState = x
        return ((x and 0xFFFF) / 32768f) - 1f
    }

    private fun sampleVoice(v: VoiceSlot, t: Float, @Suppress("UNUSED_PARAMETER") dt: Float): Float {
        val dur = v.durationSec
        val norm = (t / dur).coerceIn(0f, 1f)
        return when (v.kind) {
            VoiceKind.GUNSHOT_PISTOL -> {
                val decay = exp(-t * 24f)
                val punch = sin(2.0 * PI * 165.0 * t * exp(-t * 8.0)).toFloat()
                (nextNoise(v) * 0.65f + punch * 0.60f) * decay
            }
            VoiceKind.GUNSHOT_HEAVY -> {
                val decay = exp(-t * 13f)
                val punch = sin(2.0 * PI * 92.0 * t * exp(-t * 6.0)).toFloat()
                (nextNoise(v) * 0.72f + punch * 0.68f) * decay
            }
            VoiceKind.FOOTSTEP -> {
                val env = sin(PI * norm).toFloat()
                val thump = sin(2.0 * PI * 82.0 * t).toFloat() * 0.6f
                (thump + nextNoise(v) * 0.42f) * env
            }
            VoiceKind.MELEE_SWING -> {
                val env = sin(PI * norm).toFloat()
                val tone = sin(2.0 * PI * (410.0 - 220.0 * norm) * t).toFloat() * 0.42f
                (nextNoise(v) * 0.48f + tone) * env
            }
            VoiceKind.HIT_FLESH -> {
                val decay = exp(-t * 32f)
                val thud = sin(2.0 * PI * 95.0 * t).toFloat()
                (thud * 0.72f + nextNoise(v) * 0.35f) * decay
            }
            VoiceKind.HIT_METAL -> {
                val decay = exp(-t * 17f)
                val clang = sin(2.0 * PI * 365.0 * t).toFloat() * 0.45f +
                    sin(2.0 * PI * 142.0 * t).toFloat() * 0.55f
                val impact = nextNoise(v) * exp(-t * 42f) * 0.65f
                (clang + impact) * decay
            }
            VoiceKind.EXPLOSION -> {
                val decay = exp(-t * 5.8f)
                val sub = sin(2.0 * PI * 54.0 * t).toFloat() * 0.75f
                (sub + nextNoise(v) * 0.8f) * decay
            }
            VoiceKind.CAR_ALARM -> {
                // Автомобильный гудок-сирена с двумя гармониками и прерывистым реле (~4.6 Гц)
                val pulseGate = if (((t * 4.6f).toInt() % 2) == 0) 1.0f else 0.14f
                val freqBase = if (((t * 2.3f).toInt() % 2) == 0) 545.0 else 685.0
                val hornCore = sin(2.0 * PI * freqBase * t).toFloat() * 0.56f +
                    sin(2.0 * PI * (freqBase * 2.0) * t).toFloat() * 0.28f +
                    sin(2.0 * PI * (freqBase * 3.0) * t).toFloat() * 0.14f
                val metallicOverdrive = tanh((hornCore * 1.75f).toDouble()).toFloat()
                val env = sin(PI * norm).toFloat()
                metallicOverdrive * 0.62f * pulseGate * env
            }
            VoiceKind.SCREAMER_SHRIEK -> {
                // Зловещий крик банши зомби: резкий формантный всплеск + диссонантный тритон + горловой хрип
                val attack = (norm * 8f).coerceIn(0f, 1f)
                val env = attack * exp(-norm * 2.2f)
                val vibrato = 36.0 * sin(2.0 * PI * 23.0 * t)
                val fMain = if (norm < 0.22f) {
                    520.0 + (norm / 0.22) * 1020.0 + vibrato
                } else {
                    1540.0 - ((norm - 0.22) / 0.78) * 860.0 + vibrato
                }
                val fFormant = fMain * 1.414 // тритоновый диссонанс банши
                val throat = sin(2.0 * PI * (fMain * 0.24) * t).toFloat() * 0.42f
                val shriek = sin(2.0 * PI * fMain * t).toFloat() * 0.58f +
                    sin(2.0 * PI * fFormant * t).toFloat() * 0.36f +
                    throat
                val rasp = nextNoise(v) * (0.28f + 0.16f * sin(2.0 * PI * 19.0 * t).toFloat())
                tanh(((shriek + rasp) * 1.85f).toDouble()).toFloat() * 0.72f * env
            }
            VoiceKind.ZOMBIE_GROWL -> {
                val env = sin(PI * norm).toFloat()
                when (v.paramInt) {
                    ZombieArchetype.BRUTE.ordinal -> {
                        // Толстяк: низкий утробный рёв
                        val f = 54.0 - 12.0 * norm + 8.0 * sin(2.0 * PI * 11.0 * t)
                        val chest = sin(2.0 * PI * f * t).toFloat() * 0.62f +
                            sin(2.0 * PI * (f * 1.95) * t).toFloat() * 0.34f +
                            sin(2.0 * PI * (f * 0.5) * t).toFloat() * 0.45f
                        val throat = (chest + nextNoise(v) * 0.30f)
                        tanh((throat * 1.55f).toDouble()).toFloat() * 0.72f * env
                    }
                    ZombieArchetype.RUNNER.ordinal -> {
                        // Бегун: резкий высокий хриплый оскал
                        val f = 172.0 - 48.0 * norm + 26.0 * sin(2.0 * PI * 29.0 * t)
                        val snarl = sin(2.0 * PI * f * t).toFloat() * 0.55f +
                            sin(2.0 * PI * (f * 1.5) * t).toFloat() * 0.32f
                        val throat = (snarl + nextNoise(v) * 0.36f)
                        tanh((throat * 1.5f).toDouble()).toFloat() * 0.62f * env
                    }
                    ZombieArchetype.SCREAMER.ordinal -> {
                        // Крикун: леденящий хрипло-свистящий вдох банши
                        val f = 380.0 + 180.0 * norm + 24.0 * sin(2.0 * PI * 21.0 * t)
                        val screech = sin(2.0 * PI * f * t).toFloat() * 0.48f +
                            sin(2.0 * PI * (f * 1.414) * t).toFloat() * 0.32f
                        tanh(((screech + nextNoise(v) * 0.34f) * 1.45f).toDouble()).toFloat() * 0.58f * env
                    }
                    else -> {
                        // Обычный зомби: тяжёлое сиплое рычание
                        val f = 88.0 - 22.0 * norm + 14.0 * sin(2.0 * PI * 19.0 * t)
                        val growl = sin(2.0 * PI * f * t).toFloat() * 0.58f +
                            sin(2.0 * PI * (f * 0.5) * t).toFloat() * 0.40f +
                            sin(2.0 * PI * (f * 2.02) * t).toFloat() * 0.24f
                        tanh(((growl + nextNoise(v) * 0.30f) * 1.4f).toDouble()).toFloat() * 0.64f * env
                    }
                }
            }
            VoiceKind.RADIO_SOS -> {
                val env = sin(PI * norm).toFloat()
                val beep = if ((t * 8f).toInt() % 2 == 0) sin(2.0 * PI * 980.0 * t).toFloat() * 0.45f else 0f
                (nextNoise(v) * 0.22f + beep) * env
            }
            VoiceKind.HELI_ROTOR -> {
                val env = sin(PI * norm).toFloat()
                val chop = 0.5f + 0.5f * sin(2.0 * PI * 15.0 * t).toFloat()
                val blade = nextNoise(v) * 0.62f + sin(2.0 * PI * 68.0 * t).toFloat() * 0.48f
                blade * chop * env
            }
            VoiceKind.LEVEL_UP -> {
                val env = sin(PI * norm).toFloat()
                val f = when {
                    t < 0.10f -> 440.0
                    t < 0.20f -> 554.37
                    else -> 659.25
                }
                sin(2.0 * PI * f * t).toFloat() * 0.55f * env
            }
            VoiceKind.LOOT_PICKUP -> {
                val env = exp(-t * 14f)
                val f = if (t < 0.055f) 587.33 else 880.0
                sin(2.0 * PI * f * t).toFloat() * 0.52f * env
            }
            VoiceKind.UI_CLICK -> {
                val env = exp(-t * 55f)
                val click = sin(2.0 * PI * 860.0 * t).toFloat() * 0.65f +
                    sin(2.0 * PI * 420.0 * t).toFloat() * 0.35f
                click * env
            }
            VoiceKind.AMBIENT_WIND -> {
                val env = sin(PI * norm).toFloat()
                val baseHz = if (v.paramFlag) 62.0 else 86.0
                val drone = sin(2.0 * PI * baseHz * t).toFloat() * 0.38f
                val wind = nextNoise(v) * (if (v.paramFlag) 0.35f else 0.16f)
                (drone + wind) * env
            }
            VoiceKind.HORROR_STING -> {
                // Мрачная заставка зомби-хоррора: глубинный суб-басовый удар + скрежет металла + минорный трезвучный гул
                val impact = sin(2.0 * PI * (48.0 * exp(-t * 1.8)) * t).toFloat() * exp(-t * 2.1f) * 0.78f
                val dissonance = (
                    sin(2.0 * PI * 146.83 * t) * 0.34 + // D3
                        sin(2.0 * PI * 155.56 * t) * 0.28 + // Eb3 (фригийский полутон ужаса)
                        sin(2.0 * PI * 220.0 * t) * 0.20 + // A3
                        sin(2.0 * PI * 415.30 * t) * 0.14 * exp(-t * 1.9) // тритоновый отзвук
                    ).toFloat() * sin(PI * norm).toFloat()
                val coldWind = nextNoise(v) * exp(-t * 3.2f) * 0.26f
                tanh(((impact + dissonance + coldWind) * 1.45f).toDouble()).toFloat() * 0.84f
            }
            VoiceKind.DIALOGUE_BLIP -> {
                // Ретро-пиксельная озвучка «бла-бла-бла»
                val env = (1f - norm) * sin(PI * norm).toFloat().coerceAtLeast(0.25f)
                val pitch = v.paramFloat.toDouble().coerceIn(90.0, 720.0)
                val wave = when (v.paramInt) {
                    0 -> {
                        val s = sin(2.0 * PI * pitch * t).toFloat()
                        if (s >= 0f) 0.55f else -0.55f
                    }
                    2 -> {
                        val saw = ((t * pitch) % 1.0).toFloat() * 2f - 1f
                        saw * 0.62f
                    }
                    else -> {
                        (sin(2.0 * PI * pitch * t) * 0.7 + sin(2.0 * PI * (pitch * 2.0) * t) * 0.25).toFloat()
                    }
                }
                wave * env * 0.68f
            }
            VoiceKind.VACCINE_DART -> {
                val env = exp(-t * 28f)
                val hiss = nextNoise(v) * 0.48f * exp(-t * 20f)
                val pop = sin(2.0 * PI * (680.0 - 240.0 * norm) * t).toFloat() * 0.56f
                (hiss + pop) * env
            }
            VoiceKind.CONVERSION_CHIME -> {
                val env = sin(PI * norm).toFloat() * exp(-t * 2.4f)
                if (v.paramFlag) {
                    // Заражение: тревожный нисходящий диссонанс + рык
                    val f1 = 220.0 - 80.0 * norm
                    val tone = sin(2.0 * PI * f1 * t).toFloat() * 0.52f +
                        sin(2.0 * PI * (f1 * 1.414) * t).toFloat() * 0.34f
                    tanh(((tone + nextNoise(v) * 0.22f) * 1.35f).toDouble()).toFloat() * env * 0.85f
                } else {
                    // Вакцинация: чистый восходящий медицинский аккорд
                    val f = when {
                        t < 0.08f -> 523.25
                        t < 0.16f -> 659.25
                        else -> 783.99
                    }
                    (sin(2.0 * PI * f * t).toFloat() * 0.60f + sin(2.0 * PI * (f * 0.5) * t).toFloat() * 0.25f) * env
                }
            }
        }
    }

    private fun nextMusicNoise(): Float {
        var x = musicRng
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        musicRng = x
        return ((x and 0xFFFF) / 32768f) - 1f
    }

    private fun sampleBackgroundMusic(t: Double, inMenu: Boolean, intense: Boolean): Float {
        // 4 процедурных тёмных саундтрека хоррора (без аллокаций в аудио-потоке)
        val motif = musicMotifIndex and 3
        val chordStepSec = when (motif) {
            1 -> 3.2
            2 -> 2.8
            3 -> 4.5
            else -> 4.0
        }
        val barIdx = ((t / chordStepSec).toInt() and 3)
        val rootHz = when (motif) {
            1 -> when (barIdx) { // C#m - D - A - G# (мрачный сталкерский эмбиент)
                0 -> 69.30
                1 -> 73.42
                2 -> 55.00
                else -> 51.91
            }
            2 -> when (barIdx) { // Em - F - Dm - E (динамика трассы)
                0 -> 82.41
                1 -> 87.31
                2 -> 73.42
                else -> 82.41
            }
            3 -> when (barIdx) { // Bm - C - G - F# (глухой бункерный гул)
                0 -> 61.74
                1 -> 65.41
                2 -> 49.00
                else -> 46.25
            }
            else -> when (barIdx) { // Dm - Eb - Cm - A (фригийский реквием зомби)
                0 -> 73.42
                1 -> 77.78
                2 -> 65.41
                else -> 55.00
            }
        }
        val fifthHz = rootHz * 1.498
        val dissonanceHz = rootHz * 1.059 // малая секунда для саспенса
        val minorThirdHz = rootHz * 1.189
        val barFrac = (t % chordStepSec) / chordStepSec
        val padEnv = (sin(PI * barFrac) * 0.5 + 0.5).toFloat()

        // Густой тёмный пэд + суб-октава + тревожная фригийская нота в меню
        val pad = (
            sin(2.0 * PI * (rootHz * 0.5) * t) * 0.34 +
                sin(2.0 * PI * rootHz * t) * 0.42 +
                sin(2.0 * PI * fifthHz * t) * 0.24 +
                sin(2.0 * PI * minorThirdHz * 2.0 * t) * 0.16 +
                (if (inMenu) sin(2.0 * PI * dissonanceHz * 4.0 * t) * 0.08 else 0.0)
            ).toFloat() * (0.58f + 0.42f * padEnv)

        // Холодный перебор «сломанной музыкальной шкатулки» + имитация эха
        val beatPeriod = if (intense) 0.42 else if (inMenu) 0.72 else 0.92
        val beatPos = t % beatPeriod
        val stepIdx = ((t / beatPeriod).toInt() % 5)
        val arpNote = when (stepIdx) {
            0 -> rootHz * 4.0
            1 -> minorThirdHz * 4.0
            2 -> fifthHz * 4.0
            3 -> dissonanceHz * 4.0
            else -> rootHz * 6.0
        }
        val arpEnv = exp(-beatPos * (if (intense) 6.2 else 4.0)).toFloat()
        val echoEnv = exp(-((t + beatPeriod * 0.45) % beatPeriod) * 5.0).toFloat() * 0.32f
        val bell = (
            sin(2.0 * PI * arpNote * t) +
                sin(2.0 * PI * (arpNote * 2.0) * t) * 0.28 +
                sin(2.0 * PI * (arpNote * 3.0) * t) * 0.10
            ).toFloat() * (arpEnv + echoEnv) * (if (inMenu) 0.32f else 0.22f)

        // Глухой тревожный пульс в меню (сердцебиение) и индустриальный бой на орде/ночью
        val pulse = if (intense) {
            val pFrac = t % 0.44
            val thumpEnv = exp(-pFrac * 9.5).toFloat()
            sin(2.0 * PI * (rootHz * 0.75) * t).toFloat() * thumpEnv * 0.52f
        } else if (inMenu) {
            val hFrac = t % 1.4
            val thump1 = exp(-hFrac * 12.0).toFloat()
            val thump2 = if (hFrac > 0.26) exp(-(hFrac - 0.26) * 14.0).toFloat() * 0.65f else 0f
            sin(2.0 * PI * 48.0 * t).toFloat() * (thump1 + thump2) * 0.36f
        } else {
            0f
        }

        musicNoiseLp += 0.025f * (nextMusicNoise() - musicNoiseLp)
        return pad * 0.44f + bell + pulse + musicNoiseLp * (if (inMenu) 0.09f else 0.06f)
    }

    private fun triggerVoice(
        kind: VoiceKind,
        durationSec: Float,
        volume: Float,
        lowPassAlpha: Float,
        paramFlag: Boolean = false,
        paramInt: Int = 0,
        paramFloat: Float = 220f
    ) {
        if (isPaused || released || volume <= 0.005f) return
        synchronized(voiceLock) {
            var slot = voices.firstOrNull { !it.active }
            if (slot == null) {
                // Заменяем самый старый/тихий голос при достижении лимита 8 голосов
                slot = voices.maxByOrNull { it.elapsedSec / it.durationSec.coerceAtLeast(0.01f) }
            }
            slot?.apply {
                this.kind = kind
                this.elapsedSec = 0f
                this.durationSec = durationSec
                this.volume = volume.coerceIn(0f, 1f)
                this.lowPassAlpha = lowPassAlpha.coerceIn(0.08f, 0.95f)
                this.prevFiltered = 0f
                this.paramFlag = paramFlag
                this.paramInt = paramInt
                this.paramFloat = paramFloat
                this.rngState = (System.nanoTime().toInt() xor Random.nextInt()).let { if (it == 0) 987654321 else it }
                this.active = true
            }
        }
    }

    fun setMusicContext(inMenu: Boolean, intense: Boolean) {
        musicInMenu = inMenu
        musicIntense = intense
    }

    fun currentMotifName(): String = when (musicMotifIndex and 3) {
        0 -> "Пепельный реквием"
        1 -> "Зона отчуждения"
        2 -> "Мёртвая трасса"
        else -> "Ночной бункер"
    }

    fun regenerateMusicMotif(): String {
        musicMotifIndex = (musicMotifIndex + 1) and 3
        musicTimeSec = 0.0
        return currentMotifName()
    }

    fun onPause() {
        isPaused = true
        try {
            audioTrack?.let {
                if (it.state == AudioTrack.STATE_INITIALIZED && it.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    it.pause()
                }
            }
        } catch (_: Throwable) {
        }
    }

    fun onResume() {
        isPaused = false
        try {
            audioTrack?.let {
                if (it.state == AudioTrack.STATE_INITIALIZED && it.playState != AudioTrack.PLAYSTATE_PLAYING) {
                    it.play()
                }
            }
        } catch (_: Throwable) {
        }
    }

    fun release() {
        released = true
        try {
            audioTrack?.let {
                if (it.state == AudioTrack.STATE_INITIALIZED) {
                    if (it.playState == AudioTrack.PLAYSTATE_PLAYING) it.stop()
                    it.release()
                }
            }
        } catch (_: Throwable) {
        }
        audioTrack = null
    }

    fun playGunshot(heavy: Boolean = false) {
        if (sfxVolume <= 0.01f) return
        if (heavy) {
            triggerVoice(VoiceKind.GUNSHOT_HEAVY, 0.26f, sfxVolume * 0.92f, 0.25f)
        } else {
            triggerVoice(VoiceKind.GUNSHOT_PISTOL, 0.15f, sfxVolume * 0.85f, 0.34f)
        }
    }

    fun playFootstep(crouching: Boolean, isRain: Boolean) {
        if (sfxVolume <= 0.01f) return
        val vol = sfxVolume * (if (crouching) 0.16f else 0.30f)
        val lp = if (isRain) 0.18f else 0.24f
        triggerVoice(VoiceKind.FOOTSTEP, 0.06f, vol, lp)
    }

    fun playMeleeSwing() {
        if (sfxVolume <= 0.01f) return
        triggerVoice(VoiceKind.MELEE_SWING, 0.12f, sfxVolume * 0.72f, 0.36f)
    }

    fun playHit() {
        if (sfxVolume <= 0.01f) return
        triggerVoice(VoiceKind.HIT_FLESH, 0.09f, sfxVolume * 0.78f, 0.30f)
    }

    fun playMetalHit() {
        if (sfxVolume <= 0.01f) return
        triggerVoice(VoiceKind.HIT_METAL, 0.16f, sfxVolume * 0.85f, 0.48f)
    }

    fun playExplosion() {
        if (sfxVolume <= 0.01f) return
        triggerVoice(VoiceKind.EXPLOSION, 0.48f, sfxVolume * 0.95f, 0.18f)
    }

    fun playCarAlarmPulse() {
        if (sfxVolume <= 0.01f) return
        val now = System.currentTimeMillis()
        if (now - lastAlarmTime < 520L) return
        lastAlarmTime = now
        triggerVoice(VoiceKind.CAR_ALARM, 0.48f, sfxVolume * 0.58f, 0.56f)
    }

    fun playScreamerShriek() {
        if (sfxVolume <= 0.01f) return
        triggerVoice(VoiceKind.SCREAMER_SHRIEK, 0.85f, sfxVolume * 0.88f, 0.68f)
    }

    fun playHorrorSplashSting() {
        val vol = max(sfxVolume, musicVolume)
        if (vol <= 0.01f) return
        triggerVoice(VoiceKind.HORROR_STING, 1.85f, vol * 0.72f, 0.40f)
    }

    fun playDialogueBlip(pitchHz: Float, timbre: Int = 0) {
        if (sfxVolume <= 0.01f) return
        val now = System.currentTimeMillis()
        if (now - lastBlipTime < 45L) return
        lastBlipTime = now
        val jitter = Random.nextFloat() * 34f - 17f
        triggerVoice(
            kind = VoiceKind.DIALOGUE_BLIP,
            durationSec = 0.044f,
            volume = sfxVolume * 0.36f,
            lowPassAlpha = 0.56f,
            paramInt = timbre,
            paramFloat = pitchHz + jitter
        )
    }

    fun playZombieGrowl(archetype: ZombieArchetype = ZombieArchetype.WALKER) {
        if (sfxVolume <= 0.01f) return
        val now = System.currentTimeMillis()
        if (now - lastGrowlTime < 1050L) return
        lastGrowlTime = now
        if (archetype == ZombieArchetype.SCREAMER) {
            playScreamerShriek()
            return
        }
        val dur = when (archetype) {
            ZombieArchetype.BRUTE -> 0.56f
            ZombieArchetype.RUNNER -> 0.34f
            else -> 0.44f
        }
        val vol = when (archetype) {
            ZombieArchetype.BRUTE -> sfxVolume * 0.72f
            ZombieArchetype.RUNNER -> sfxVolume * 0.60f
            else -> sfxVolume * 0.62f
        }
        triggerVoice(VoiceKind.ZOMBIE_GROWL, dur, vol, 0.34f, paramInt = archetype.ordinal)
    }

    fun playRadioSos() {
        if (sfxVolume <= 0.01f) return
        triggerVoice(VoiceKind.RADIO_SOS, 0.48f, sfxVolume * 0.65f, 0.42f)
    }

    fun playHelicopterRotor(intensity: Float) {
        if (sfxVolume <= 0.01f) return
        val now = System.currentTimeMillis()
        if (now - lastRotorTime < 180L) return
        lastRotorTime = now
        triggerVoice(VoiceKind.HELI_ROTOR, 0.22f, sfxVolume * 0.55f * intensity.coerceIn(0.1f, 1f), 0.22f)
    }

    fun playLevelUp() {
        if (sfxVolume <= 0.01f) return
        triggerVoice(VoiceKind.LEVEL_UP, 0.34f, sfxVolume * 0.60f, 0.62f)
    }

    fun playLootPickup() {
        if (sfxVolume <= 0.01f) return
        triggerVoice(VoiceKind.LOOT_PICKUP, 0.14f, sfxVolume * 0.62f, 0.58f)
    }

    fun playUiClick() {
        if (sfxVolume <= 0.01f) return
        triggerVoice(VoiceKind.UI_CLICK, 0.045f, sfxVolume * 0.52f, 0.65f)
    }

    fun playVaccineShot() {
        if (sfxVolume <= 0.01f) return
        triggerVoice(VoiceKind.VACCINE_DART, 0.11f, sfxVolume * 0.72f, 0.52f)
    }

    fun playConversionChime(toZombie: Boolean) {
        if (sfxVolume <= 0.01f) return
        triggerVoice(
            kind = VoiceKind.CONVERSION_CHIME,
            durationSec = 0.42f,
            volume = sfxVolume * 0.85f,
            lowPassAlpha = 0.48f,
            paramFlag = toZombie
        )
    }

    fun tickAmbientWind(isNight: Boolean, isRain: Boolean) {
        if (musicVolume <= 0.02f) return
        val now = System.currentTimeMillis()
        if (now - lastAmbientTime < 3000L) return
        lastAmbientTime = now
        val vol = musicVolume * if (isRain) 0.22f else 0.12f
        triggerVoice(VoiceKind.AMBIENT_WIND, 1.15f, vol, 0.18f, paramFlag = isNight || isRain)
    }
}
