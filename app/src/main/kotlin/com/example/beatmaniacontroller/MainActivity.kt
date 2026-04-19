package com.example.beatmaniacontroller

import android.app.Activity
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.widget.TextView
import kotlin.math.abs

class MainActivity : Activity() {

    private lateinit var soundPool: SoundPool
    private lateinit var keyDisplayText: TextView
    private lateinit var controllerView: ControllerView

    // Loaded sound IDs by res ID
    private val loadedSounds = mutableMapOf<Int, Int>()

    // Currently looping music stream (SoundPool stream ID, or -1)
    private var musicStream = -1
    // Currently playing scratch stream
    private var scratchStream = -1

    // Music tracks: touch index (0,2,4,6) → res ID
    private val musicRes = mapOf(
        0 to R.raw.key1,   // KEY 1: House 120 BPM
        2 to R.raw.key3,   // KEY 3: Techno 140 BPM
        4 to R.raw.key5,   // KEY 5: Hip-hop 90 BPM
        6 to R.raw.key7    // KEY 7: Drum & Bass 175 BPM
    )

    // DJ sounds: touch index (1,3,5) → res ID
    private val djRes = mapOf(
        1 to R.raw.key2,   // KEY 2: Air horn
        3 to R.raw.key4,   // KEY 4: Riser
        5 to R.raw.key6    // KEY 6: Cymbal
    )

    private val touchLabels = arrayOf(
        "KEY 1  ♪ House", "KEY 2  📯 Horn", "KEY 3  ♪ Techno",
        "KEY 4  🚀 Riser", "KEY 5  ♪ Hip-hop", "KEY 6  🔔 Cymbal",
        "KEY 7  ♪ DnB", "SCRATCH"
    )

    // Physical key mapping (keyboard / HID)
    private val keyNames = mapOf(
        KeyEvent.KEYCODE_Z             to "KEY 1  [ Z ]",
        KeyEvent.KEYCODE_S             to "KEY 2  [ S ]",
        KeyEvent.KEYCODE_X             to "KEY 3  [ X ]",
        KeyEvent.KEYCODE_D             to "KEY 4  [ D ]",
        KeyEvent.KEYCODE_C             to "KEY 5  [ C ]",
        KeyEvent.KEYCODE_F             to "KEY 6  [ F ]",
        KeyEvent.KEYCODE_V             to "KEY 7  [ V ]",
        KeyEvent.KEYCODE_SPACE         to "SCRATCH [ SPC ]",
        KeyEvent.KEYCODE_BUTTON_A      to "BTN A",
        KeyEvent.KEYCODE_BUTTON_B      to "BTN B",
        KeyEvent.KEYCODE_BUTTON_X      to "BTN X",
        KeyEvent.KEYCODE_BUTTON_Y      to "BTN Y",
        KeyEvent.KEYCODE_BUTTON_L1     to "BTN L1",
        KeyEvent.KEYCODE_BUTTON_R1     to "BTN R1",
        KeyEvent.KEYCODE_BUTTON_L2     to "BTN L2",
        KeyEvent.KEYCODE_BUTTON_R2     to "BTN R2",
        KeyEvent.KEYCODE_BUTTON_SELECT to "SELECT",
        KeyEvent.KEYCODE_BUTTON_START  to "START",
    )
    private val keyToRes = mapOf(
        KeyEvent.KEYCODE_Z             to R.raw.key1,
        KeyEvent.KEYCODE_S             to R.raw.key2,
        KeyEvent.KEYCODE_X             to R.raw.key3,
        KeyEvent.KEYCODE_D             to R.raw.key4,
        KeyEvent.KEYCODE_C             to R.raw.key5,
        KeyEvent.KEYCODE_F             to R.raw.key6,
        KeyEvent.KEYCODE_V             to R.raw.key7,
        KeyEvent.KEYCODE_SPACE         to R.raw.scratch,
        KeyEvent.KEYCODE_BUTTON_A      to R.raw.key1,
        KeyEvent.KEYCODE_BUTTON_B      to R.raw.key2,
        KeyEvent.KEYCODE_BUTTON_X      to R.raw.key3,
        KeyEvent.KEYCODE_BUTTON_Y      to R.raw.key4,
        KeyEvent.KEYCODE_BUTTON_L1     to R.raw.key5,
        KeyEvent.KEYCODE_BUTTON_R1     to R.raw.key6,
        KeyEvent.KEYCODE_BUTTON_L2     to R.raw.key7,
        KeyEvent.KEYCODE_BUTTON_R2     to R.raw.scratch,
        KeyEvent.KEYCODE_BUTTON_SELECT to R.raw.key1,
        KeyEvent.KEYCODE_BUTTON_START  to R.raw.key2,
    )

    companion object {
        private const val SCRATCH_THRESHOLD = 0.4f  // rad/s minimum
        private const val SCRATCH_MAX_VEL   = 10f   // rad/s → rate 2.0
    }

    // -------------------------------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        keyDisplayText = findViewById(R.id.keyDisplayText) as TextView
        controllerView = findViewById(R.id.controllerView) as ControllerView

        requestBluetoothConnectIfNeeded()
        initSoundPool()
        wireControllerView()
    }

    private fun requestBluetoothConnectIfNeeded() {
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission("android.permission.BLUETOOTH_CONNECT")
                != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf("android.permission.BLUETOOTH_CONNECT"), 1)
        }
    }

    private fun initSoundPool() {
        val attr = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        soundPool = SoundPool.Builder()
            .setMaxStreams(10)
            .setAudioAttributes(attr)
            .build()

        val allRes = (musicRes.values + djRes.values + keyToRes.values +
                listOf(R.raw.scratch)).toSet()
        allRes.forEach { resId ->
            loadedSounds[resId] = soundPool.load(this, resId, 1)
        }
    }

    private fun wireControllerView() {
        controllerView.onAreaPressed = { index ->
            when {
                index in musicRes -> {
                    // Switch music track instantly
                    if (musicStream != -1) soundPool.stop(musicStream)
                    musicStream = soundPool.play(
                        loadedSounds[musicRes[index]]!!, 1f, 1f, 0, -1, 1.0f
                    )
                    keyDisplayText.text = touchLabels[index]
                }
                index in djRes -> {
                    // One-shot DJ sound
                    soundPool.play(loadedSounds[djRes[index]]!!, 1f, 1f, 0, 0, 1.0f)
                    keyDisplayText.text = touchLabels[index]
                }
                // index == 7 (scratch disc): audio handled by onScratchUpdate
            }
        }

        controllerView.onScratchUpdate = { velocity ->
            val absVel = abs(velocity)
            if (absVel < SCRATCH_THRESHOLD) {
                stopScratch()
            } else {
                val scratchId = loadedSounds[R.raw.scratch]
                if (scratchId != null) {
                    // Map velocity to playback rate 0.5–2.0
                    val rate = (0.5f + (absVel / SCRATCH_MAX_VEL) * 1.5f).coerceIn(0.5f, 2.0f)
                    if (scratchStream == -1) {
                        scratchStream = soundPool.play(scratchId, 0.85f, 0.85f, 1, -1, rate)
                    } else {
                        soundPool.setRate(scratchStream, rate)
                    }
                }
            }
        }

        controllerView.onScratchEnd = { stopScratch() }
    }

    private fun stopScratch() {
        if (scratchStream != -1) {
            soundPool.stop(scratchStream)
            scratchStream = -1
        }
    }

    // Physical key / HID input
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val keyCode = event.keyCode
            keyDisplayText.text = keyNames[keyCode] ?: KeyEvent.keyCodeToString(keyCode)
            keyToRes[keyCode]?.let { resId ->
                loadedSounds[resId]?.let { soundId ->
                    soundPool.play(soundId, 1f, 1f, 0, 0, 1.0f)
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        super.onDestroy()
        soundPool.release()
    }
}
