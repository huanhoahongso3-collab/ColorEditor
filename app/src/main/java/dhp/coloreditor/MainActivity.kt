package dhp.coloreditor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import dhp.coloreditor.ui.screens.EditorScreen
import dhp.coloreditor.ui.screens.HomeScreen
import dhp.coloreditor.ui.theme.ColorEditorTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ColorEditorTheme {
                val editorViewModel: EditorViewModel = viewModel()
                val uiState by editorViewModel.uiState.collectAsState()

                val photoPicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.PickVisualMedia()
                ) { uri ->
                    if (uri != null) {
                        editorViewModel.loadImage(uri)
                    }
                }

                AnimatedContent(
                    targetState = uiState.previewBitmap != null,
                    label = "screenTransition"
                ) { hasPhoto ->
                    if (hasPhoto) {
                        EditorScreen(
                            viewModel = editorViewModel,
                            onBack = { editorViewModel.resetAll(); photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            ) }
                        )
                    } else {
                        HomeScreen(
                            onPickPhoto = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}
