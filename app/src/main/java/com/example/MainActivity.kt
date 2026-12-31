package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.appcheck.configureAppCheck
import com.example.appcheck.isFirebaseConfigured
import com.example.auth.signOutUser
import com.example.data.ai.FirebaseAxiomAiService
import com.example.data.local.SharedPrefsAxiomPreferences
import com.example.data.remote.FirestoreChatRepository
import com.example.ui.AuthScreen
import com.example.ui.AxiomScreen
import com.example.ui.AxiomViewModel
import com.example.ui.CallScreen
import com.example.ui.UiNotice
import com.example.ui.components.CoreVisualState
import com.example.ui.components.HexagonCore
import com.example.ui.theme.AxiomTheme
import com.example.ui.theme.LocalAxiomColors
import com.example.ui.theme.ThemeMode
import com.example.util.AndroidNetworkMonitor
import com.example.voice.SpeechInputController
import com.example.voice.TtsSpeaker
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.collectLatest

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI, ViewModel, or Firebase calls.
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            val context = LocalContext.current
            val prefs = remember(context) { SharedPrefsAxiomPreferences(context.applicationContext) }
            val firebaseReady = remember(context) { isFirebaseConfigured(context.applicationContext) }
            val initialTheme = remember { prefs.getThemeMode() }
            val initialIsDark = when (initialTheme) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            if (!firebaseReady) {
                ApplySystemBarColors(initialIsDark)
                AxiomTheme(themeMode = initialTheme) {
                    FirebaseConfigMissingScreen()
                }
            } else {
                var currentUser by remember {
                    mutableStateOf(runCatching { Firebase.auth.currentUser }.getOrNull())
                }

                DisposableEffect(Unit) {
                    val listener = FirebaseAuth.AuthStateListener { auth ->
                        currentUser = auth.currentUser
                    }
                    runCatching { Firebase.auth.addAuthStateListener(listener) }
                    onDispose {
                        runCatching { Firebase.auth.removeAuthStateListener(listener) }
                    }
                }

                val user = currentUser
                if (user == null) {
                    ApplySystemBarColors(initialIsDark)
                    AxiomTheme(themeMode = initialTheme) {
                        AuthScreen(
                            onAuthSuccess = {
                                currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
                            }
                        )
                    }
                } else {
                    key(user.uid) {
                        AuthenticatedAxiomHost(
                            userId = user.uid,
                            prefs = prefs,
                            onSignedOut = { currentUser = null }
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun FirebaseConfigMissingScreen() {
        val colors = MaterialTheme.colorScheme
        val extended = LocalAxiomColors.current
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            extended.atmosphereGlow.copy(alpha = if (extended.isDark) 0.65f else 0.78f),
                            colors.background,
                            colors.background
                        )
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp)
                .testTag("firebase_config_missing_screen"),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                HexagonCore(
                    state = CoreVisualState.ERROR,
                    modifier = Modifier.size(124.dp),
                    showOrbitTicks = false
                )
                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    text = stringResource(R.string.config_missing_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.onBackground,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.config_missing_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(18.dp))
                Surface(
                    color = colors.surfaceContainerHigh,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.config_missing_steps),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurface,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
    }

    @Composable
    private fun ApplySystemBarColors(isDark: Boolean) {
        LaunchedEffect(isDark) {
            val transparent = androidx.compose.ui.graphics.Color.Transparent.toArgb()
            enableEdgeToEdge(
                statusBarStyle = if (isDark) {
                    SystemBarStyle.dark(transparent)
                } else {
                    SystemBarStyle.light(transparent, transparent)
                },
                navigationBarStyle = if (isDark) {
                    SystemBarStyle.dark(transparent)
                } else {
                    SystemBarStyle.light(transparent, transparent)
                }
            )
        }
    }

    @Composable
    private fun AuthenticatedAxiomHost(
        userId: String,
        prefs: SharedPrefsAxiomPreferences,
        onSignedOut: () -> Unit
    ) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val credentialManager = remember(context) { CredentialManager.create(context) }

        val repository = remember(userId) {
            val db = FirebaseFirestore.getInstance(
                context.applicationContext.getString(R.string.firestore_database_id)
            )
            FirestoreChatRepository(db = db, scopedUserId = userId)
        }

        val viewModel: AxiomViewModel = viewModel(
            key = userId,
            factory = AxiomViewModel.factory(
                repository = repository,
                aiService = FirebaseAxiomAiService(),
                preferences = prefs,
                networkMonitor = AndroidNetworkMonitor(context.applicationContext),
                speechOutput = TtsSpeaker(context.applicationContext),
                remoteSettings = repository.observeSettings(),
                onPersistSettings = { ttsEnabled, themeMode ->
                    repository.saveSettings(ttsEnabled, themeMode)
                }
            )
        )

        val mainHandler = remember { Handler(Looper.getMainLooper()) }
        var isForeground by remember { mutableStateOf(true) }
        var hasMicPermission by remember(context) {
            mutableStateOf(
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
            )
        }

        val speechControllerHolder = remember(context, viewModel) {
            arrayOfNulls<SpeechInputController>(1)
        }
        val speechController = remember(context, viewModel) {
            SpeechInputController(
                context = context.applicationContext,
                onPartialResult = { partial ->
                    if (!viewModel.uiState.value.isInCall) {
                        viewModel.onSpeechPartialResult(partial)
                    }
                },
                onFinalResult = { final ->
                    if (viewModel.uiState.value.isInCall) {
                        viewModel.sendCallUtterance(final) {
                            mainHandler.post {
                                val current = viewModel.uiState.value
                                val micGranted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                hasMicPermission = micGranted
                                if (current.isInCall && !current.isCallMuted && micGranted && isForeground) {
                                    speechControllerHolder[0]?.startListening()
                                }
                            }
                        }
                    } else {
                        viewModel.onSpeechFinalResult(final)
                    }
                },
                onError = { message -> viewModel.onSpeechError(message) }
            ).also { controller ->
                speechControllerHolder[0] = controller
            }
        }

        DisposableEffect(speechController) {
            onDispose {
                speechControllerHolder[0] = null
                mainHandler.removeCallbacksAndMessages(null)
                speechController.release()
            }
        }

        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
        val systemDark = isSystemInDarkTheme()
        val isDark = if (uiState.isInCall) {
            true
        } else {
            when (uiState.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> systemDark
            }
        }
        ApplySystemBarColors(isDark)

        val isListening by speechController.isListening.collectAsStateWithLifecycle()
        val micAmplitude by speechController.micAmplitude.collectAsStateWithLifecycle()

        LaunchedEffect(isListening, micAmplitude) {
            viewModel.onSpeechListeningChanged(isListening, micAmplitude)
        }

        val snackbarHostState = remember { SnackbarHostState() }

        val micPermissionLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission()
        ) { granted ->
            hasMicPermission = granted
            if (granted) {
                viewModel.onMicPermissionGranted()
                if (!viewModel.uiState.value.isInCall || !viewModel.uiState.value.isCallMuted) {
                    speechController.startListening()
                }
            } else {
                viewModel.onMicPermissionDenied()
            }
        }

        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner, speechController) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> {
                        isForeground = true
                        hasMicPermission = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                    }
                    Lifecycle.Event.ON_STOP -> {
                        isForeground = false
                        mainHandler.removeCallbacksAndMessages(null)
                        speechController.cancel()
                    }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
        }

        LaunchedEffect(viewModel) {
            viewModel.notices.collectLatest { notice ->
                val resId = when (notice) {
                    UiNotice.TTS_ENABLED -> R.string.tts_enabled_notice
                    UiNotice.TTS_DISABLED -> R.string.tts_disabled_notice
                    UiNotice.TTS_UNAVAILABLE -> R.string.tts_unavailable
                    UiNotice.THEME_DARK -> R.string.theme_dark_notice
                    UiNotice.THEME_LIGHT -> R.string.theme_light_notice
                    UiNotice.CHAT_CLEARED -> R.string.chat_cleared_notice
                    UiNotice.COPIED -> R.string.copied_notice
                }
                snackbarHostState.showSnackbar(context.getString(resId))
            }
        }

        LaunchedEffect(viewModel) {
            viewModel.errorNotices.collectLatest { message ->
                snackbarHostState.showSnackbar(message)
            }
        }

        AxiomTheme(themeMode = uiState.themeMode) {
            if (uiState.isInCall) {
                CallScreen(
                    uiState = uiState,
                    isMuted = uiState.isCallMuted,
                    hasMicPermission = hasMicPermission,
                    lastUserUtterance = uiState.lastCallUserUtterance,
                    lastAxiomCaption = uiState.lastCallAxiomCaption,
                    onToggleMute = {
                        val nextMuted = !uiState.isCallMuted
                        viewModel.setCallMuted(nextMuted)
                        if (nextMuted) {
                            speechController.cancel()
                        } else if (hasMicPermission && !uiState.isBusy && !uiState.isSpeaking) {
                            speechController.startListening()
                        }
                    },
                    onInterruptAndSpeak = {
                        if (!hasMicPermission) {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            viewModel.stopSpeaking()
                            viewModel.stopGeneration()
                            viewModel.setCallMuted(false)
                            speechController.startListening()
                        }
                    },
                    onEndCall = {
                        mainHandler.removeCallbacksAndMessages(null)
                        speechController.cancel()
                        viewModel.exitCall()
                    }
                )
            } else {
                AxiomScreen(
                    uiState = uiState,
                    snackbarHostState = snackbarHostState,
                    onInputChanged = viewModel::onInputChanged,
                    onSend = viewModel::sendMessage,
                    onStopGeneration = viewModel::stopGeneration,
                    onMicClick = {
                        if (speechController.isListening.value) {
                            speechController.stopListening()
                        } else {
                            val hasPermission = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            hasMicPermission = hasPermission
                            if (hasPermission) {
                                viewModel.onMicPermissionGranted()
                                speechController.startListening()
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                    onToggleTts = viewModel::toggleTts,
                    onStopSpeaking = viewModel::stopSpeaking,
                    onSpeakMessage = viewModel::speakMessage,
                    onToggleTheme = viewModel::toggleTheme,
                    onRequestClearChat = viewModel::requestClearChat,
                    onDismissClearChat = viewModel::dismissClearChatDialog,
                    onConfirmClearChat = viewModel::confirmClearChat,
                    onRetryMessage = viewModel::retryMessage,
                    onDismissMicBanner = viewModel::dismissMicPermissionBanner,
                    onOpenAppSettings = {
                        val intent = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null)
                        )
                        context.startActivity(intent)
                    },
                    onCopied = viewModel::notifyCopied,
                    onSignOut = {
                        mainHandler.removeCallbacksAndMessages(null)
                        speechController.cancel()
                        viewModel.exitCall()
                        viewModel.stopSpeaking()
                        signOutUser(
                            credentialManager = credentialManager,
                            scope = scope,
                            onComplete = onSignedOut
                        )
                    },
                    onStartCall = {
                        viewModel.enterCall()
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        hasMicPermission = granted
                        if (granted) {
                            viewModel.onMicPermissionGranted()
                            speechController.startListening()
                        } else {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                )
            }
        }
    }
}
