package com.example.beatmaniacontroller

import android.app.Activity
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var soundPool: SoundPool
    private lateinit var keyDisplayText: TextView
    private lateinit var controllerView: ControllerView

    private val soundMap = mutableMapOf<Int, Int>()

    // タッチ用: index 0-6 → KEY 1-7, 7 → SCRATCH
    private val touchRawRes = arrayOf(
        R.raw.key1, R.raw.key2, R.raw.key3, R.raw.key4,
        R.raw.key5, R.raw.key6, R.raw.key7, R.raw.scratch
    )
    private val touchLabels = arrayOf(
        "KEY 1", "KEY 2", "KEY 3", "KEY 4",
        "KEY 5", "KEY 6", "KEY 7", "SCRATCH"
    )

    // 物理キー用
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
    private val keyToRawRes = mapOf(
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

    // res ID → soundPool sound ID（重複ロード防止）
    private val resSoundMap = mutableMapOf<Int, Int>()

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
        if (Build.VERSION.SDK_INT >= 31) {
            if (checkSelfPermission("android.permission.BLUETOOTH_CONNECT")
                != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf("android.permission.BLUETOOTH_CONNECT"), 1)
            }
        }
    }

    private fun initSoundPool() {
        val audioAttr = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        soundPool = SoundPool.Builder()
            .setMaxStreams(8)
            .setAudioAttributes(audioAttr)
            .build()

        // 全 res ID を重複なくロード
        val allResIds = (touchRawRes.toList() + keyToRawRes.values).toSet()
        allResIds.forEach { resId ->
            resSoundMap[resId] = soundPool.load(this, resId, 1)
        }

        // 物理キー用マップ
        keyToRawRes.forEach { (keyCode, resId) ->
            soundMap[keyCode] = resSoundMap[resId]!!
        }
    }

    private fun wireControllerView() {
        controllerView.onAreaPressed = { index ->
            keyDisplayText.text = touchLabels[index]
            resSoundMap[touchRawRes[index]]?.let { soundId ->
                soundPool.play(soundId, 1.0f, 1.0f, 0, 0, 1.0f)
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val keyCode = event.keyCode
            val label = keyNames[keyCode] ?: KeyEvent.keyCodeToString(keyCode)
            keyDisplayText.text = label
            soundMap[keyCode]?.let { soundId ->
                soundPool.play(soundId, 1.0f, 1.0f, 0, 0, 1.0f)
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        super.onDestroy()
        soundPool.release()
    }
}
