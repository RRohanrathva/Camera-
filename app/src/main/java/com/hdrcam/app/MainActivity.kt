package com.hdrcam.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hdrcam.app.ui.CameraScreen
import com.hdrcam.app.ui.HdrTheme

class MainActivity : ComponentActivity() {
    private val viewModel: CameraViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Ask for the highest refresh rate (120 Hz on this panel).
        window.attributes = window.attributes.apply {
            preferredDisplayModeId = display?.supportedModes?.maxByOrNull { it.refreshRate }?.modeId ?: 0
        }
        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            HdrTheme(settings.amoled) {
                fun has() = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
                        PackageManager.PERMISSION_GRANTED
                var granted by remember { mutableStateOf(has()) }
                val launcher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()) { granted = has() }
                val permissions = arrayOf(Manifest.permission.CAMERA)
                LaunchedEffect(Unit) { if (!granted) launcher.launch(permissions) }
                if (granted) CameraScreen(viewModel)
                else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Camera permission is required", Modifier.padding(16.dp))
                        Button(onClick = { launcher.launch(permissions) }) { Text("Allow") }
                    }
                }
            }
        }
    }
}
