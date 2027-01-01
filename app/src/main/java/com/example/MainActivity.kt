package com.example

import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.navigation.NavType
import androidx.work.WorkManager
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import coil.Coil
import coil.ImageLoader
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.ai.ThermalAndMemoryMonitor
import com.example.camera.CameraScreen
import com.example.camera.CameraViewModel
import com.example.core.VolumeKeyAction
import com.example.documents.DocumentScannerScreen
import com.example.documents.DocumentScannerViewModel
import com.example.editor.EditorScreen
import com.example.editor.EditorViewModel
import com.example.gallery.GalleryScreen
import com.example.gallery.GalleryTab
import com.example.gallery.GalleryViewModel
import com.example.gallery.MediaViewerScreen
import com.example.settings.SettingsScreen
import com.example.settings.SettingsViewModel
import com.example.ui.theme.MiraTheme

object MiraRoutes {
    const val CAMERA = "camera"
    const val GALLERY = "gallery"
    const val VIEWER = "viewer/{index}"
    const val EDITOR = "editor?uri={uri}"
    const val SCANNER = "scanner"
    const val SETTINGS = "settings"

    fun viewer(index: Int): String = "viewer/$index"
    fun editor(uri: Uri): String = "editor?uri=${Uri.encode(uri.toString())}"
}

class MainActivity : ComponentActivity() {

    private val cameraViewModel: CameraViewModel by viewModels()
    private val galleryViewModel: GalleryViewModel by viewModels()
    private val editorViewModel: EditorViewModel by viewModels()
    private val scannerViewModel: DocumentScannerViewModel by viewModels()
    private val settingsViewModel: SettingsViewModel by viewModels()

    private var isCameraRouteActive = true

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        // Cancel legacy cloud-upload jobs left by pre-offline versions; no upload worker remains.
        WorkManager.getInstance(this).cancelUniqueWork("mira_google_photos_direct_upload")
        enableEdgeToEdge()

        // Initialize thermal, battery-saver, and memory pressure monitoring
        ThermalAndMemoryMonitor.initialize(this)

        // Configure bounded Coil ImageLoader (18% heap memory cache, 64 MB disk cache)
        Coil.setImageLoader(
            ImageLoader.Builder(this)
                .memoryCache {
                    MemoryCache.Builder(this)
                        .maxSizePercent(0.18)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(cacheDir.resolve("coil_media_cache"))
                        .maxSizeBytes(64L * 1024L * 1024L)
                        .build()
                }
                .components { add(VideoFrameDecoder.Factory()) }
                .crossfade(true)
                .build()
        )

        setContent {
            MiraTheme {
                val navController = rememberNavController()

                NavHost(
                    navController = navController,
                    startDestination = MiraRoutes.CAMERA,
                ) {
                    composable(MiraRoutes.CAMERA) {
                        isCameraRouteActive = true
                        CameraScreen(
                            viewModel = cameraViewModel,
                            onOpenGallery = {
                                isCameraRouteActive = false
                                navController.navigate(MiraRoutes.GALLERY)
                            },
                            onOpenSettings = {
                                isCameraRouteActive = false
                                navController.navigate(MiraRoutes.SETTINGS)
                            },
                            onOpenScanner = {
                                isCameraRouteActive = false
                                navController.navigate(MiraRoutes.SCANNER)
                            },
                        )
                    }

                    composable(MiraRoutes.GALLERY) {
                        isCameraRouteActive = false
                        GalleryScreen(
                            viewModel = galleryViewModel,
                            onBack = { navController.popBackStack() },
                            onOpenViewer = { index ->
                                navController.navigate(MiraRoutes.viewer(index))
                            },
                            onOpenScanner = {
                                navController.navigate(MiraRoutes.SCANNER)
                            },
                        )
                    }

                    composable(MiraRoutes.SCANNER) {
                        isCameraRouteActive = false
                        DocumentScannerScreen(
                            viewModel = scannerViewModel,
                            onBack = { navController.popBackStack() },
                            onOpenDocumentsGallery = {
                                galleryViewModel.selectTab(GalleryTab.DOCUMENTS)
                                navController.navigate(MiraRoutes.GALLERY) {
                                    popUpTo(MiraRoutes.CAMERA)
                                }
                            },
                        )
                    }

                    composable(
                        route = MiraRoutes.VIEWER,
                        arguments = listOf(navArgument("index") { type = NavType.IntType }),
                    ) { backStack ->
                        isCameraRouteActive = false
                        val idx = backStack.arguments?.getInt("index") ?: 0
                        MediaViewerScreen(
                            viewModel = galleryViewModel,
                            initialIndex = idx,
                            onBack = { navController.popBackStack() },
                            onEditPhoto = { uri ->
                                navController.navigate(MiraRoutes.editor(uri))
                            },
                        )
                    }

                    composable(
                        route = MiraRoutes.EDITOR,
                        arguments = listOf(navArgument("uri") { type = NavType.StringType }),
                    ) { backStack ->
                        isCameraRouteActive = false
                        val rawUri = backStack.arguments?.getString("uri")
                        val uri = rawUri?.let { Uri.parse(Uri.decode(it)) }
                        if (uri != null) {
                            EditorScreen(
                                viewModel = editorViewModel,
                                photoUri = uri,
                                onBack = { navController.popBackStack() },
                            )
                        }
                    }

                    composable(MiraRoutes.SETTINGS) {
                        isCameraRouteActive = false
                        SettingsScreen(
                            viewModel = settingsViewModel,
                            onBack = { navController.popBackStack() },
                        )
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        ThermalAndMemoryMonitor.onAppForeground()
    }

    @Suppress("DEPRECATION")
    @Deprecated("Overrides ComponentCallbacks2.onTrimMemory for proactive cache trimming")
    override fun onTrimMemory(level: Int) {
        @Suppress("DEPRECATION")
        super.onTrimMemory(level)
        ThermalAndMemoryMonitor.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            runCatching { Coil.imageLoader(this).memoryCache?.clear() }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (isCameraRouteActive && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            val action = cameraViewModel.uiState.value.settings.volumeKeyAction
            when (action) {
                VolumeKeyAction.SHUTTER -> {
                    if (event?.repeatCount == 0) {
                        cameraViewModel.onPrimaryShutterClick()
                    }
                    return true
                }
                VolumeKeyAction.ZOOM -> {
                    val current = cameraViewModel.uiState.value.zoomRatio
                    val factor = if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) 1.15f else 0.87f
                    cameraViewModel.setZoom(current * factor)
                    return true
                }
                VolumeKeyAction.VOLUME -> Unit
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}
