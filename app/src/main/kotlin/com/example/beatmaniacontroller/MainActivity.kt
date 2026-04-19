package com.example.beatmaniacontroller

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var soundPool: SoundPool
    private lateinit var keyDisplayText: TextView

    // KeyCode → SoundPool の soundId テーブル
    private val soundMap = mutableMapOf<Int, Int>()

    // 表示名テーブル（キーボード + HIDコントローラ共通）
    private val keyNames = mapOf(
        KeyEvent.KEYCODE_Z          to "KEY 1  [ Z ]",
        KeyEvent.KEYCODE_S          to "KEY 2  [ S ]",
        KeyEvent.KEYCODE_X          to "KEY 3  [ X ]",
        KeyEvent.KEYCODE_D          to "KEY 4  [ D ]",
        KeyEvent.KEYCODE_C          to "KEY 5  [ C ]",
        KeyEvent.KEYCODE_F          to "KEY 6  [ F ]",
        KeyEvent.KEYCODE_V          to "KEY 7  [ V ]",
        KeyEvent.KEYCODE_SPACE      to "SCRATCH [ SPC ]",
        KeyEvent.KEYCODE_BUTTON_A   to "BTN A",
        KeyEvent.KEYCODE_BUTTON_B   to "BTN B",
        KeyEvent.KEYCODE_BUTTON_X   to "BTN X",
        KeyEvent.KEYCODE_BUTTON_Y   to "BTN Y",
        KeyEvent.KEYCODE_BUTTON_L1  to "BTN L1",
        KeyEvent.KEYCODE_BUTTON_R1  to "BTN R1",
        KeyEvent.KEYCODE_BUTTON_L2  to "BTN L2",
        KeyEvent.KEYCODE_BUTTON_R2  to "BTN R2",
        KeyEvent.KEYCODE_BUTTON_SELECT to "SELECT",
        KeyEvent.KEYCODE_BUTTON_START  to "START",
    )

    // キーコード → res/raw リソース ID
    private val keyToRawRes = mapOf(
        KeyEvent.KEYCODE_Z          to R.raw.key1,
        KeyEvent.KEYCODE_S          to R.raw.key2,
        KeyEvent.KEYCODE_X          to R.raw.key3,
        KeyEvent.KEYCODE_D          to R.raw.key4,
        KeyEvent.KEYCODE_C          to R.raw.key5,
        KeyEvent.KEYCODE_F          to R.raw.key6,
        KeyEvent.KEYCODE_V          to R.raw.key7,
        KeyEvent.KEYCODE_SPACE      to R.raw.scratch,
        KeyEvent.KEYCODE_BUTTON_A   to R.raw.key1,
        KeyEvent.KEYCODE_BUTTON_B   to R.raw.key2,
        KeyEvent.KEYCODE_BUTTON_X   to R.raw.key3,
        KeyEvent.KEYCODE_BUTTON_Y   to R.raw.key4,
        KeyEvent.KEYCODE_BUTTON_L1  to R.raw.key5,
        KeyEvent.KEYCODE_BUTTON_R1  to R.raw.key6,
        KeyEvent.KEYCODE_BUTTON_L2  to R.raw.key7,
        KeyEvent.KEYCODE_BUTTON_R2  to R.raw.scratch,
        KeyEvent.KEYCODE_BUTTON_SELECT to R.raw.key1,
        KeyEvent.KEYCODE_BUTTON_START  to R.raw.key2,
    )

    private val requestBtPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* HID入力はシステムが仲介するため、拒否されても動作に影響なし */ }

    // -----------------------------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        keyDisplayText = findViewById(R.id.keyDisplayText)

        requestBluetoothConnectIfNeeded()
        initSoundPool()
    }

    private fun requestBluetoothConnectIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(
                    this, Manifest.permission.BLUETOOTH_CONNECT
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                requestBtPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
            }
        }
    }

    private fun initSoundPool() {
        val audioAttr = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        soundPool = SoundPool.Builder()
            .setMaxStreams(8)          // 同時発音数
            .setAudioAttributes(audioAttr)
            .build()

        keyToRawRes.forEach { (keyCode, resId) ->
            val soundId = soundPool.load(this, resId, 1)
            soundMap[keyCode] = soundId
        }
    }

    // -----------------------------------------------------------------------
    // HID / キーボード 入力ハンドラ
    // dispatchKeyEvent はシステムの最上位ルーターなので
    // Bluetooth HID コントローラの入力も確実にここに届く
    // -----------------------------------------------------------------------
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val keyCode = event.keyCode
            val label = keyNames[keyCode] ?: KeyEvent.keyCodeToString(keyCode)

            keyDisplayText.text = label

            // SoundPool.play() は内部的にオーディオレイテンシを最小化する
            soundMap[keyCode]?.let { soundId ->
                soundPool.play(
                    soundId,
                    /* leftVolume  */ 1.0f,
                    /* rightVolume */ 1.0f,
                    /* priority    */ 0,
                    /* loop        */ 0,
                    /* rate        */ 1.0f
                )
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        super.onDestroy()
        soundPool.release()
    }
}
