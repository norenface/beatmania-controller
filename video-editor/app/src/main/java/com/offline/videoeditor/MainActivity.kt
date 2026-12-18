package com.offline.videoeditor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.offline.videoeditor.ui.EditorScreen
import com.offline.videoeditor.ui.EditorTheme

class MainActivity : ComponentActivity() {

    private val viewModel: EditorViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            EditorTheme {
                EditorScreen(viewModel)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        viewModel.preview.pause()
    }
}
