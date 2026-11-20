package com.example.bthidremote.ui

import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.bthidremote.hid.ConnectionStatus
import com.example.bthidremote.hid.GoogleTvHost
import com.example.bthidremote.hid.HidController
import com.example.bthidremote.hid.HidDescriptor
import com.example.bthidremote.hid.PcServerHost
import kotlinx.coroutines.delay
import kotlin.math.hypot
import kotlin.math.roundToInt

data class AppSettings(
    val themeMode: String = "light",
    val colorStyle: String = "solaris",
    val vibrationLevel: Int = 2,
    val showOnLockScreen: Boolean = true,
    val mouseEnabled: Boolean = true,
    val pointerSpeed: Float = 1.4f,
    val scrollSpeed: Float = 1.2f,
    val pointerAcceleration: Boolean = true,
    val antiJitter: Boolean = true,
    val invertScroll: Boolean = false,
    val language: String = "pt",
    val topRightAction: String = "menu",
    val extraButtonAction: String = "search",
    val volumeButtonsControlTv: Boolean = false,
    val confirmPowerOff: Boolean = false
) {
    companion object {
        private const val DEFAULTS_MIGRATION_V2 = "defaults_v2_light_solaris"

        private fun sanitizeAction(act: String?, fallback: String): String {
            val allowed = setOf("menu", "app_switch", "search", "right_click")
            return if (act != null && allowed.contains(act)) act else fallback
        }

        fun load(context: Context): AppSettings {
            val prefs = context.getSharedPreferences("bt_hid_prefs", Context.MODE_PRIVATE)
            if (!prefs.getBoolean(DEFAULTS_MIGRATION_V2, false)) {
                prefs.edit()
                    .putString("themeMode", "light")
                    .putString("colorStyle", "solaris")
                    .putInt("vibrationLevel", 2)
                    .putBoolean(DEFAULTS_MIGRATION_V2, true)
                    .apply()
            }
            val topAct = sanitizeAction(prefs.getString("topRightAction", "menu"), "menu")
            val botAct = sanitizeAction(prefs.getString("extraButtonAction", "search"), "search")
            return AppSettings(
                themeMode = prefs.getString("themeMode", "light") ?: "light",
                colorStyle = prefs.getString("colorStyle", "solaris") ?: "solaris",
                vibrationLevel = prefs.getInt("vibrationLevel", 2),
                showOnLockScreen = prefs.getBoolean("showOnLockScreen", true),
                mouseEnabled = prefs.getBoolean("mouseEnabled", true),
                pointerSpeed = prefs.getFloat("pointerSpeed", 1.4f),
                scrollSpeed = prefs.getFloat("scrollSpeed", 1.2f),
                pointerAcceleration = prefs.getBoolean("pointerAcceleration", true),
                antiJitter = prefs.getBoolean("antiJitter", true),
                invertScroll = prefs.getBoolean("invertScroll", false),
                language = prefs.getString("language", "pt") ?: "pt",
                topRightAction = topAct,
                extraButtonAction = botAct,
                volumeButtonsControlTv = prefs.getBoolean("volumeButtonsControlTv", false),
                confirmPowerOff = prefs.getBoolean("confirmPowerOff", false)
            )
        }

        fun save(context: Context, settings: AppSettings) {
            context.getSharedPreferences("bt_hid_prefs", Context.MODE_PRIVATE).edit().apply {
                putString("themeMode", settings.themeMode)
                putString("colorStyle", settings.colorStyle)
                putInt("vibrationLevel", settings.vibrationLevel)
                putBoolean("showOnLockScreen", settings.showOnLockScreen)
                putBoolean("mouseEnabled", settings.mouseEnabled)
                putFloat("pointerSpeed", settings.pointerSpeed)
                putFloat("scrollSpeed", settings.scrollSpeed)
                putBoolean("pointerAcceleration", settings.pointerAcceleration)
                putBoolean("antiJitter", settings.antiJitter)
                putBoolean("invertScroll", settings.invertScroll)
                putString("language", settings.language)
                putString("topRightAction", sanitizeAction(settings.topRightAction, "menu"))
                putString("extraButtonAction", sanitizeAction(settings.extraButtonAction, "search"))
                putBoolean("volumeButtonsControlTv", settings.volumeButtonsControlTv)
                putBoolean("confirmPowerOff", settings.confirmPowerOff)
                apply()
            }
        }
    }
}

private enum class SettingsPage {
    MAIN, BLUETOOTH, MOUSE, KEYBOARD, DISPLAY, LANGUAGE, GUIDE
}

data class ThemePalette(
    val bg: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val text: Color,
    val accent: Color,
    val border: Color,
    val powerAccent: Color,
    val playAccent: Color
)

fun resolvePalette(themeMode: String, colorStyle: String): ThemePalette {
    val accent = when (colorStyle) {
        "hardware" -> if (themeMode == "light") Color(0xFFEA580C) else Color(0xFFFB923C)
        "amber" -> Color(0xFFF59E0B)
        "emerald" -> Color(0xFF10B981)
        "titanium" -> if (themeMode == "light") Color(0xFF475569) else Color(0xFF94A3B8)
        "solaris" -> Color(0xFF6366F1)
        else -> Color(0xFF38BDF8)
    }
    val playAccent = when (colorStyle) {
        "hardware" -> if (themeMode == "light") Color(0xFF16A34A) else Color(0xFF4ADE80)
        "amber" -> Color(0xFFFBBF24)
        "emerald" -> Color(0xFF34D399)
        "titanium" -> if (themeMode == "light") Color(0xFF334155) else Color(0xFFCBD5E1)
        "solaris" -> Color(0xFF4F46E5)
        else -> Color(0xFF4ADE80)
    }
    return when (themeMode) {
        "light" -> ThemePalette(
            bg = when (colorStyle) {
                "hardware" -> Color(0xFFF0EDE5)
                "titanium" -> Color(0xFFE2E8F0)
                else -> Color(0xFFF1F5F9)
            },
            surface = when (colorStyle) {
                "hardware" -> Color(0xFFFAF8F5)
                "titanium" -> Color(0xFFF8FAFC)
                else -> Color(0xFFFFFFFF)
            },
            surfaceAlt = when (colorStyle) {
                "hardware" -> Color(0xFFE3DFD7)
                "titanium" -> Color(0xFFCBD5E1)
                else -> Color(0xFFE2E8F0)
            },
            text = if (colorStyle == "hardware") Color(0xFF1A1A18) else Color(0xFF0F172A),
            accent = accent,
            border = if (colorStyle == "hardware") Color(0xFF8A8A87).copy(alpha = 0.45f) else accent.copy(alpha = 0.45f),
            powerAccent = Color(0xFFD93829),
            playAccent = playAccent
        )
        "amoled" -> ThemePalette(
            bg = Color(0xFF000000),
            surface = if (colorStyle == "titanium") Color(0xFF0E1116) else Color(0xFF0A0D12),
            surfaceAlt = if (colorStyle == "titanium") Color(0xFF181C23) else Color(0xFF121721),
            text = if (colorStyle == "amber") Color(0xFFFDE68A) else Color(0xFFE2E8F0),
            accent = accent,
            border = accent.copy(alpha = 0.55f),
            powerAccent = Color(0xFFEF4444),
            playAccent = playAccent
        )
        else -> ThemePalette(
            bg = if (colorStyle == "titanium") Color(0xFF11141A) else Color(0xFF0B0F17),
            surface = if (colorStyle == "titanium") Color(0xFF1B2028) else Color(0xFF151C28),
            surfaceAlt = if (colorStyle == "titanium") Color(0xFF262D38) else Color(0xFF1E293B),
            text = if (colorStyle == "amber") Color(0xFFFEF3C7) else Color(0xFFE2E8F0),
            accent = accent,
            border = accent.copy(alpha = 0.5f),
            powerAccent = Color(0xFFF87171),
            playAccent = playAccent
        )
    }
}

private fun formatSeconds(sec: Int): String {
    if (sec <= 0) return ""
    if (sec < 60) return "${sec}s"
    val m = sec / 60
    val s = sec % 60
    return String.format("%02d:%02d", m, s)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteControlScreen(
    hidController: HidController,
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit
) {
    val status by hidController.status.collectAsState()
    val deviceName by hidController.connectedDeviceName.collectAsState()
    val isWifiMode by hidController.isWifiMode.collectAsState()
    val isGoogleTvMode by hidController.isGoogleTvMode.collectAsState()
    val discoveredHosts by hidController.discoveredPcHosts.collectAsState()
    val discoveredGoogleTvs by hidController.discoveredGoogleTvs.collectAsState()
    val pairingPinTarget by hidController.pairingPinTarget.collectAsState()
    val isScanningLan by hidController.isScanningLan.collectAsState()
    val scannedBtDevices by hidController.scannedBtDevices.collectAsState()
    val isScanningBt by hidController.isScanningBt.collectAsState()
    val discoverableRemSec by hidController.discoverableRemainingSec.collectAsState()
    val sleepTimerRemSec by hidController.sleepTimerRemainingSec.collectAsState()
    val knownRevision by hidController.knownRevision.collectAsState()

    val strings = remember(settings.language) { AppTranslations.get(settings.language) }
    val palette = remember(settings.themeMode, settings.colorStyle) {
        resolvePalette(settings.themeMode, settings.colorStyle)
    }

    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val clipboard = LocalClipboardManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val mouseEnabled = settings.mouseEnabled
    var isTouchpadViewActive by remember { mutableStateOf(false) }

    LaunchedEffect(mouseEnabled) {
        if (!mouseEnabled) {
            isTouchpadViewActive = false
        }
    }

    var showKeyboardBar by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var initialSettingsPage by remember { mutableStateOf(SettingsPage.MAIN) }
    var showDevicePicker by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showPowerConfirmDialog by remember { mutableStateOf(false) }

    val isImeVisible = WindowInsets.ime.getBottom(density) > 0

    BackHandler(enabled = showKeyboardBar && !isImeVisible) {
        showKeyboardBar = false
    }

    val activeModeIcon: ImageVector = when {
        status == ConnectionStatus.CONNECTED && isGoogleTvMode -> Icons.Default.Tv
        status == ConnectionStatus.CONNECTED && isWifiMode -> Icons.Default.Computer
        status == ConnectionStatus.CONNECTED -> Icons.Default.Bluetooth
        else -> when (hidController.getLastConnectionMode()) {
            "gtv" -> Icons.Default.Tv
            "wifi" -> Icons.Default.Computer
            else -> Icons.Default.Bluetooth
        }
    }

    val isConnectingOrScanning = status == ConnectionStatus.CONNECTING || isScanningBt || isScanningLan
    val infiniteTransition = rememberInfiniteTransition(label = "animations")

    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isConnectingOrScanning) 0.25f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    // Pulso luminoso do botão Power quando o Sleep Timer está ativo
    val isSleepTimerActive = sleepTimerRemSec > 0
    val powerPulseFraction by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = if (isSleepTimerActive) 1f else 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "powerTimerPulse"
    )

    val statusDotColor = when {
        status == ConnectionStatus.CONNECTED -> palette.accent
        isConnectingOrScanning -> Color(0xFFF59E0B)
        else -> palette.powerAccent
    }

    val compactStatusText = when (status) {
        ConnectionStatus.CONNECTED -> deviceName ?: "Host"
        ConnectionStatus.CONNECTING -> strings.statusConnecting
        ConnectionStatus.BT_OFF -> strings.statusBtOff
        else -> strings.statusDisconnected
    }

    fun triggerVibration(levelOverride: Int? = null) {
        val lvl = levelOverride ?: settings.vibrationLevel
        if (lvl <= 0) return
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vibrator?.hasVibrator() != true) return

        val (durationMs, amplitude) = when (lvl) {
            1 -> 8L to 55
            2 -> 14L to 120
            3 -> 24L to 195
            else -> 40L to 255
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(durationMs)
            }
        } catch (_: Exception) {}
    }

    fun executeCustomAction(actionKey: String) {
        when (actionKey) {
            "search" -> hidController.sendConsumerKey(HidDescriptor.MEDIA_SEARCH)
            "right_click" -> hidController.sendMouseClick(2)
            "menu" -> hidController.sendMenuKey()
            "app_switch" -> hidController.sendAppSwitchKey()
        }
    }

    fun resolveActionLabel(actionKey: String): String = when (actionKey) {
        "search" -> strings.actionSearch
        "right_click" -> strings.actionRightClick
        "menu" -> strings.actionMenu
        "app_switch" -> strings.actionAppSwitch
        else -> strings.actionSearch
    }

    fun resolveActionIcon(actionKey: String): ImageVector = when (actionKey) {
        "search" -> Icons.Default.Search
        "right_click" -> Icons.Default.TouchApp
        "menu" -> Icons.Default.Menu
        "app_switch" -> Icons.Default.Apps
        else -> Icons.Default.Search
    }

    val switchColors = SwitchDefaults.colors(
        checkedThumbColor = palette.surface,
        checkedTrackColor = palette.accent,
        uncheckedThumbColor = palette.text.copy(alpha = 0.6f),
        uncheckedTrackColor = palette.surfaceAlt,
        uncheckedBorderColor = palette.border
    )

    val sliderColors = SliderDefaults.colors(
        thumbColor = palette.accent,
        activeTrackColor = palette.accent,
        inactiveTrackColor = palette.surfaceAlt
    )

    val toggleLabel = when (settings.language) {
        "en" -> "Enable Touchpad / Mouse"
        "es" -> "Activar Touchpad / Ratón"
        "de" -> "Touchpad / Maus aktivieren"
        "ja" -> "タッチパッドを有効にする"
        else -> "Ativar Touchpad / Mouse"
    }

    val resetPinLabel = when (settings.language) {
        "en" -> "Reset TV PIN"
        "es" -> "Resetear PIN TV"
        "de" -> "TV-PIN zurücksetzen"
        "ja" -> "TV PIN リセット"
        else -> "Resetar PIN TV"
    }

    val moreDevicesLabel = when (settings.language) {
        "en" -> "Find or pair new device"
        "es" -> "Buscar o vincular nuevo"
        "de" -> "Neues Gerät suchen / koppeln"
        "ja" -> "新しいデバイスを検索・接続"
        else -> "Procurar ou conectar novo"
    }

    val recognizedSectionLabel = when (settings.language) {
        "en" -> "Recognized Devices"
        "es" -> "Dispositivos Reconocidos"
        "de" -> "Erkannte Geräte"
        "ja" -> "認識済みのデバイス"
        else -> "Dispositivos Reconhecidos"
    }

    // Cores funcionais do perfil Hardware Color (Claro = preenchido | Escuro = traço no ícone)
    val isHardwareStyle = settings.colorStyle == "hardware"
    val isLightMode = settings.themeMode == "light"
    val hwPower = if (isLightMode) Color(0xFFD93829) else Color(0xFFF87171)
    val hwPlay = if (isLightMode) Color(0xFF16A34A) else Color(0xFF4ADE80)
    val hwVol = if (isLightMode) Color(0xFF2563EB) else Color(0xFF60A5FA)
    val hwSeek = if (isLightMode) Color(0xFFD97706) else Color(0xFFFBBF24)
    val hwOk = if (isLightMode) Color(0xFFEA580C) else Color(0xFFFB923C)
    val hwShortcut = if (isLightMode) Color(0xFF0D9488) else Color(0xFF2DD4BF)

    fun hwCard(color: Color, defaultCard: Color): Color =
        if (isHardwareStyle && isLightMode) color else defaultCard

    fun hwBorder(color: Color, defaultBorder: Color): Color =
        if (isHardwareStyle) {
            if (isLightMode) color else color.copy(alpha = 0.35f)
        } else defaultBorder

    fun hwContent(color: Color, defaultContent: Color): Color =
        if (isHardwareStyle) {
            if (isLightMode) Color.White else color
        } else defaultContent

    // Cores dinâmicas do botão Power (Pulsa mais brilhante quando há Sleep Timer ativo)
    val brightPowerColor = Color(0xFFFF3B3B)
    val activePowerContentColor = if (isSleepTimerActive) {
        lerp(hwContent(hwPower, palette.powerAccent), brightPowerColor, powerPulseFraction)
    } else {
        hwContent(hwPower, palette.powerAccent)
    }
    val activePowerCardColor = if (isSleepTimerActive) {
        lerp(
            hwCard(hwPower, palette.surfaceAlt),
            brightPowerColor.copy(alpha = if (isHardwareStyle && isLightMode) 0.85f else 0.28f),
            powerPulseFraction
        )
    } else {
        hwCard(hwPower, palette.surfaceAlt)
    }
    val activePowerBorderColor = if (isSleepTimerActive) {
        lerp(hwBorder(hwPower, palette.powerAccent.copy(alpha = 0.72f)), brightPowerColor, powerPulseFraction)
    } else {
        hwBorder(hwPower, palette.powerAccent.copy(alpha = 0.72f))
    }

    Scaffold(
        containerColor = palette.bg,
        topBar = {
            // Barra Superior Simétrica (Esquerda: Configurações | Centro: NEXUS PAD + Pílula | Direita: Power)
            Surface(
                color = palette.bg,
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Coluna Esquerda: Apenas Botão de Configurações (como nas imagens)
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Start
                    ) {
                        Surface(
                            color = palette.surface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier
                                .size(width = 44.dp, height = 40.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    triggerVibration()
                                    initialSettingsPage = SettingsPage.MAIN
                                    showSettingsSheet = true
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = strings.settingsTitle,
                                    tint = palette.text,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    // Coluna Central: NEXUS PAD + Pílula de Conexão
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Link",
                                color = palette.accent,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.SansSerif,
                                letterSpacing = 0.5.sp
                            )
                            Text(
                                text = "Pad",
                                color = palette.text,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Light,
                                fontFamily = FontFamily.SansSerif,
                                letterSpacing = 0.5.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Surface(
                            color = palette.surfaceAlt.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable {
                                    triggerVibration()
                                    hidController.discoverPcServers()
                                    showDevicePicker = true
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .alpha(if (isConnectingOrScanning) pulseAlpha else 1f)
                                        .background(statusDotColor, CircleShape)
                                )
                                Icon(
                                    imageVector = activeModeIcon,
                                    contentDescription = null,
                                    tint = if (status == ConnectionStatus.CONNECTED) palette.accent else palette.text.copy(alpha = 0.5f),
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = compactStatusText,
                                    color = palette.text.copy(alpha = 0.9f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 130.dp)
                                )
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = palette.text.copy(alpha = 0.65f),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }

                    // Coluna Direita: Botão Power (Toque curto = Power | Segurar = Sleep Timer | Pulsa quando Timer ativo)
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RemoteButton(
                            modifier = Modifier.size(width = 44.dp, height = 40.dp),
                            cardColor = activePowerCardColor,
                            borderColor = activePowerBorderColor,
                            accentColor = brightPowerColor,
                            contentColor = activePowerContentColor,
                            icon = Icons.Default.PowerSettingsNew,
                            iconSize = 21.dp,
                            shapeRadius = 14,
                            minHeight = 40.dp,
                            onPressHaptic = ::triggerVibration,
                            onLongClick = {
                                triggerVibration(3)
                                showSleepTimerDialog = true
                            },
                            onClick = {
                                if (settings.confirmPowerOff) {
                                    showPowerConfirmDialog = true
                                } else {
                                    hidController.sendConsumerKey(HidDescriptor.MEDIA_POWER)
                                }
                            }
                        )
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Barra de Teclado Remoto
            AnimatedVisibility(
                visible = showKeyboardBar,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                val sentinel = "\u200B"
                var tfValue by remember {
                    mutableStateOf(TextFieldValue(text = sentinel, selection = TextRange(1)))
                }
                val focusRequester = remember { FocusRequester() }

                LaunchedEffect(Unit) {
                    delay(50)
                    focusRequester.requestFocus()
                    keyboardController?.show()
                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
                }

                Surface(
                    color = palette.surface,
                    contentColor = palette.text,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.8f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedTextField(
                                value = tfValue,
                                onValueChange = { newVal ->
                                    val oldClean = tfValue.text.replace(sentinel, "")
                                    val newClean = newVal.text.replace(sentinel, "")

                                    if (!newVal.text.startsWith(sentinel)) {
                                        hidController.sendKeyboardKey(HidDescriptor.KEY_BACKSPACE)
                                        tfValue = TextFieldValue(
                                            text = sentinel + newClean,
                                            selection = TextRange((sentinel + newClean).length)
                                        )
                                    } else {
                                        if (newClean.length > oldClean.length) {
                                            val added = newClean.substring(oldClean.length)
                                            if (added == "\n") {
                                                hidController.sendKeyboardKey(HidDescriptor.KEY_ENTER)
                                            } else {
                                                hidController.sendText(added)
                                            }
                                        } else if (newClean.length < oldClean.length) {
                                            val diff = oldClean.length - newClean.length
                                            repeat(diff) {
                                                hidController.sendKeyboardKey(HidDescriptor.KEY_BACKSPACE)
                                            }
                                        }
                                        val sanitized = newClean.replace("\n", "")
                                        tfValue = TextFieldValue(
                                            text = sentinel + sanitized,
                                            selection = TextRange((sentinel + sanitized).length)
                                        )
                                    }
                                },
                                placeholder = {
                                    Text(
                                        strings.kbPlaceholder,
                                        fontSize = 12.5.sp,
                                        color = palette.text.copy(alpha = 0.5f),
                                        maxLines = 1
                                    )
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = palette.text,
                                    unfocusedTextColor = palette.text,
                                    focusedContainerColor = palette.surfaceAlt,
                                    unfocusedContainerColor = palette.surfaceAlt,
                                    cursorColor = palette.accent,
                                    focusedBorderColor = palette.accent,
                                    unfocusedBorderColor = palette.border
                                ),
                                shape = RoundedCornerShape(12.dp),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        triggerVibration()
                                        hidController.sendKeyboardKey(HidDescriptor.KEY_ENTER)
                                        tfValue = TextFieldValue(text = sentinel, selection = TextRange(1))
                                    },
                                    onDone = {
                                        triggerVibration()
                                        hidController.sendKeyboardKey(HidDescriptor.KEY_ENTER)
                                        tfValue = TextFieldValue(text = sentinel, selection = TextRange(1))
                                    }
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(focusRequester)
                            )

                            FilledTonalIconButton(
                                onClick = {
                                    triggerVibration()
                                    hidController.sendKeyboardKey(HidDescriptor.KEY_ENTER)
                                    tfValue = TextFieldValue(text = sentinel, selection = TextRange(1))
                                },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = palette.accent.copy(alpha = 0.18f),
                                    contentColor = palette.accent
                                )
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Enter", modifier = Modifier.size(18.dp))
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    triggerVibration()
                                    clipboard.getText()?.text?.let {
                                        if (it.isNotEmpty()) hidController.sendText(it)
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, palette.border),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = palette.surfaceAlt,
                                    contentColor = palette.accent
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f).height(36.dp)
                            ) {
                                Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.paste, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }

                            OutlinedButton(
                                onClick = {
                                    triggerVibration()
                                    hidController.sendKeyboardKey(HidDescriptor.KEY_BACKSPACE)
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, palette.border),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = palette.surfaceAlt,
                                    contentColor = palette.text
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.height(36.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Backspace", modifier = Modifier.size(15.dp))
                            }

                            TextButton(
                                onClick = {
                                    triggerVibration()
                                    keyboardController?.hide()
                                    showKeyboardBar = false
                                },
                                colors = ButtonDefaults.textButtonColors(contentColor = palette.text.copy(alpha = 0.75f)),
                                modifier = Modifier.height(36.dp)
                            ) {
                                Text(strings.close, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // Card Superior de Mídia e Volume (Play/Pause na esquerda superior + Mute, Vol-, Vol+ e faixa inferior)
            Surface(
                color = palette.surface.copy(alpha = 0.75f),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, palette.border.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RemoteButton(
                            modifier = Modifier.weight(1f),
                            cardColor = hwCard(hwPlay, palette.surfaceAlt),
                            borderColor = hwBorder(hwPlay, palette.playAccent.copy(alpha = 0.75f)),
                            accentColor = if (isHardwareStyle) hwPlay else palette.playAccent,
                            contentColor = hwContent(hwPlay, palette.playAccent),
                            icon = Icons.Default.PlayArrow,
                            iconSize = 27.dp,
                            shapeRadius = 16,
                            onPressHaptic = ::triggerVibration,
                            onClick = { hidController.sendConsumerKey(HidDescriptor.MEDIA_PLAY_PAUSE) }
                        )
                        RemoteButton(
                            modifier = Modifier.weight(1f),
                            cardColor = hwCard(hwVol, palette.surface),
                            borderColor = hwBorder(hwVol, palette.border),
                            accentColor = if (isHardwareStyle) hwVol else palette.accent,
                            contentColor = hwContent(hwVol, palette.text),
                            icon = Icons.AutoMirrored.Filled.VolumeOff,
                            iconSize = 26.dp,
                            shapeRadius = 16,
                            onPressHaptic = ::triggerVibration,
                            onClick = { hidController.sendConsumerKey(HidDescriptor.MEDIA_MUTE) }
                        )
                        RemoteButton(
                            modifier = Modifier.weight(1f),
                            cardColor = hwCard(hwVol, palette.surface),
                            borderColor = hwBorder(hwVol, palette.border),
                            accentColor = if (isHardwareStyle) hwVol else palette.accent,
                            contentColor = hwContent(hwVol, palette.text),
                            icon = Icons.AutoMirrored.Filled.VolumeDown,
                            iconSize = 26.dp,
                            shapeRadius = 16,
                            repeatable = true,
                            onPressHaptic = ::triggerVibration,
                            onClick = { hidController.sendConsumerKey(HidDescriptor.MEDIA_VOL_DOWN) }
                        )
                        RemoteButton(
                            modifier = Modifier.weight(1f),
                            cardColor = hwCard(hwVol, palette.surface),
                            borderColor = hwBorder(hwVol, palette.border),
                            accentColor = if (isHardwareStyle) hwVol else palette.accent,
                            contentColor = hwContent(hwVol, palette.text),
                            icon = Icons.AutoMirrored.Filled.VolumeUp,
                            iconSize = 26.dp,
                            shapeRadius = 16,
                            repeatable = true,
                            onPressHaptic = ::triggerVibration,
                            onClick = { hidController.sendConsumerKey(HidDescriptor.MEDIA_VOL_UP) }
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RemoteButton(
                            modifier = Modifier.weight(1f),
                            cardColor = hwCard(hwSeek, palette.surface),
                            borderColor = hwBorder(hwSeek, palette.border),
                            accentColor = if (isHardwareStyle) hwSeek else palette.accent,
                            contentColor = hwContent(hwSeek, palette.text),
                            icon = Icons.Default.SkipPrevious,
                            iconSize = 26.dp,
                            shapeRadius = 16,
                            onPressHaptic = ::triggerVibration,
                            onClick = { hidController.sendConsumerKey(HidDescriptor.MEDIA_PREV) }
                        )
                        RemoteButton(
                            modifier = Modifier.weight(1f),
                            cardColor = hwCard(hwSeek, palette.surface),
                            borderColor = hwBorder(hwSeek, palette.border),
                            accentColor = if (isHardwareStyle) hwSeek else palette.accent,
                            contentColor = hwContent(hwSeek, palette.text),
                            icon = Icons.Default.FastRewind,
                            iconSize = 26.dp,
                            shapeRadius = 16,
                            repeatable = true,
                            onPressHaptic = ::triggerVibration,
                            onClick = { hidController.sendConsumerKey(HidDescriptor.MEDIA_REWIND) }
                        )
                        RemoteButton(
                            modifier = Modifier.weight(1f),
                            cardColor = hwCard(hwSeek, palette.surface),
                            borderColor = hwBorder(hwSeek, palette.border),
                            accentColor = if (isHardwareStyle) hwSeek else palette.accent,
                            contentColor = hwContent(hwSeek, palette.text),
                            icon = Icons.Default.FastForward,
                            iconSize = 26.dp,
                            shapeRadius = 16,
                            repeatable = true,
                            onPressHaptic = ::triggerVibration,
                            onClick = { hidController.sendConsumerKey(HidDescriptor.MEDIA_FAST_FORWARD) }
                        )
                        RemoteButton(
                            modifier = Modifier.weight(1f),
                            cardColor = hwCard(hwSeek, palette.surface),
                            borderColor = hwBorder(hwSeek, palette.border),
                            accentColor = if (isHardwareStyle) hwSeek else palette.accent,
                            contentColor = hwContent(hwSeek, palette.text),
                            icon = Icons.Default.SkipNext,
                            iconSize = 26.dp,
                            shapeRadius = 16,
                            onPressHaptic = ::triggerVibration,
                            onClick = { hidController.sendConsumerKey(HidDescriptor.MEDIA_NEXT) }
                        )
                    }
                }
            }

            // Área Central Expansível: Alterna entre D-Pad Amplo e Touchpad (com Pílulas Touchpad/D-Pad na esquerda e Teclado na direita)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                if (mouseEnabled && isTouchpadViewActive) {
                    var activeTouchPos by remember { mutableStateOf<Offset?>(null) }
                    var isScrollStripActive by remember { mutableStateOf(false) }
                    var scrollStripRatio by remember { mutableStateOf(0.5f) }
                    var stripSize by remember { mutableStateOf(IntSize.Zero) }

                    val hintAlpha by animateFloatAsState(
                        targetValue = if (activeTouchPos != null || isScrollStripActive) 0.06f else 0.35f,
                        animationSpec = tween(durationMillis = 180),
                        label = "touchHintAlpha"
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(palette.surface.copy(alpha = 0.68f), RoundedCornerShape(24.dp))
                            .border(BorderStroke(1.4.dp, palette.border), RoundedCornerShape(24.dp))
                    ) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .alpha(hintAlpha),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.TouchApp,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = when (settings.language) {
                                    "en" -> "1 finger: Click | 2 fingers: Right / Scroll"
                                    "es" -> "1 dedo: Clic | 2 dedos: Der. / Scroll"
                                    else -> "1 dedo: Clique | 2 dedos: Dir. / Scroll"
                                },
                                color = palette.text,
                                fontSize = 11.5.sp
                            )
                        }

                        // Rastro luminoso suave acompanhando o toque no Touchpad
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            activeTouchPos?.let { pos ->
                                drawCircle(
                                    color = palette.accent.copy(alpha = 0.14f),
                                    radius = 30.dp.toPx(),
                                    center = pos
                                )
                                drawCircle(
                                    color = palette.accent.copy(alpha = 0.38f),
                                    radius = 12.dp.toPx(),
                                    center = pos
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(end = 44.dp)
                                .pointerInput(
                                    settings.pointerSpeed,
                                    settings.scrollSpeed,
                                    settings.pointerAcceleration,
                                    settings.antiJitter,
                                    settings.invertScroll
                                ) {
                                    val touchSlopPx = viewConfiguration.touchSlop
                                    var lastSingleTapUpUptime = 0L
                                    var lastSingleTapPosition = Offset.Zero

                                    awaitEachGesture {
                                        val firstDown = awaitPointerEvent().changes.firstOrNull { it.pressed } ?: return@awaitEachGesture
                                        val downTime = SystemClock.uptimeMillis()
                                        val startPos = firstDown.position
                                        activeTouchPos = startPos

                                        val isDoubleTapCandidate = (downTime - lastSingleTapUpUptime) < 320L &&
                                            (startPos - lastSingleTapPosition).getDistance() < touchSlopPx * 3.5f

                                        triggerVibration(1)
                                        hidController.resetMouseAccumulator()

                                        var maxPointers = 1
                                        var isDragging = false
                                        var isDoubleTapScrollMode = false
                                        var scrollAcc = 0f

                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val pressed = event.changes.filter { it.pressed }
                                            if (pressed.isEmpty()) break

                                            activeTouchPos = pressed.first().position

                                            if (pressed.size > maxPointers) {
                                                maxPointers = pressed.size
                                            }

                                            var sumDx = 0f
                                            var sumDy = 0f
                                            pressed.forEach { ch ->
                                                val delta = ch.positionChange()
                                                sumDx += delta.x
                                                sumDy += delta.y
                                                ch.consume()
                                            }
                                            val avgDx = sumDx / pressed.size
                                            val avgDy = sumDy / pressed.size

                                            if (!isDragging) {
                                                val primaryPos = pressed.first().position
                                                if (hypot(primaryPos.x - startPos.x, primaryPos.y - startPos.y) > touchSlopPx) {
                                                    isDragging = true
                                                    if (isDoubleTapCandidate && maxPointers == 1) {
                                                        isDoubleTapScrollMode = true
                                                    }
                                                }
                                            }

                                            if (isDragging) {
                                                if (isDoubleTapScrollMode || maxPointers >= 2) {
                                                    val factor = if (settings.invertScroll) 1f else -1f
                                                    scrollAcc += (avgDy / 9f) * settings.scrollSpeed * factor
                                                    val steps = scrollAcc.roundToInt()
                                                    if (steps != 0) {
                                                        scrollAcc -= steps
                                                        hidController.sendMouseWheel(steps)
                                                    }
                                                } else {
                                                    hidController.sendMouseDelta(
                                                        rawDxPx = avgDx,
                                                        rawDyPx = avgDy,
                                                        sensitivity = settings.pointerSpeed,
                                                        accelerationEnabled = settings.pointerAcceleration,
                                                        antiJitterEnabled = settings.antiJitter
                                                    )
                                                }
                                            }
                                        }

                                        activeTouchPos = null
                                        val upTime = SystemClock.uptimeMillis()
                                        val gestureDuration = upTime - downTime

                                        if (!isDragging) {
                                            if (maxPointers >= 2 && gestureDuration < 500L) {
                                                triggerVibration()
                                                hidController.sendMouseClick(2)
                                                lastSingleTapUpUptime = 0L
                                            } else if (maxPointers == 1) {
                                                if (gestureDuration >= 520L) {
                                                    triggerVibration()
                                                    hidController.sendMouseClick(2)
                                                    lastSingleTapUpUptime = 0L
                                                } else {
                                                    hidController.sendMouseClick(1)
                                                    lastSingleTapUpUptime = upTime
                                                    lastSingleTapPosition = startPos
                                                }
                                            }
                                        } else {
                                            lastSingleTapUpUptime = 0L
                                        }
                                        hidController.resetMouseAccumulator()
                                    }
                                }
                        )

                        // Barra de Rolagem Lateral Direita (abaixo da pílula Teclado, como na Imagem 1)
                        Column(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .padding(top = 48.dp, bottom = 14.dp)
                                .width(42.dp)
                                .onSizeChanged { stripSize = it }
                                .pointerInput(settings.scrollSpeed, settings.invertScroll) {
                                    var scrollAcc = 0f
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            scrollAcc = 0f
                                            isScrollStripActive = true
                                            if (stripSize.height > 0) {
                                                scrollStripRatio = (offset.y / stripSize.height).coerceIn(0.08f, 0.92f)
                                            }
                                        },
                                        onDragEnd = { isScrollStripActive = false },
                                        onDragCancel = { isScrollStripActive = false },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            if (stripSize.height > 0) {
                                                scrollStripRatio = (change.position.y / stripSize.height).coerceIn(0.08f, 0.92f)
                                            }
                                            val factor = if (settings.invertScroll) 1f else -1f
                                            scrollAcc += (dragAmount.y / 8f) * settings.scrollSpeed * factor
                                            val steps = scrollAcc.roundToInt()
                                            if (steps != 0) {
                                                scrollAcc -= steps
                                                hidController.sendMouseWheel(steps)
                                            }
                                        }
                                    )
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Icon(
                                Icons.Default.KeyboardArrowUp,
                                contentDescription = null,
                                tint = palette.accent.copy(alpha = if (isScrollStripActive) 1f else 0.7f)
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .width(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .width(2.dp)
                                        .background(
                                            if (isScrollStripActive) palette.accent.copy(alpha = 0.8f) else palette.border.copy(alpha = 0.5f),
                                            CircleShape
                                        )
                                )
                                if (isScrollStripActive) {
                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        val yPos = size.height * scrollStripRatio
                                        drawCircle(
                                            color = palette.accent,
                                            radius = 5.dp.toPx(),
                                            center = Offset(size.width / 2f, yPos)
                                        )
                                    }
                                }
                            }
                            Icon(
                                Icons.Default.KeyboardArrowDown,
                                contentDescription = null,
                                tint = palette.accent.copy(alpha = if (isScrollStripActive) 1f else 0.7f)
                            )
                        }
                    }
                } else {
                    // Visão D-Pad Direcional Circular Amplo (como na Imagem 3)
                    Box(
                        modifier = Modifier
                            .size(258.dp)
                            .clip(CircleShape)
                            .background(palette.surfaceAlt.copy(alpha = 0.88f))
                            .border(BorderStroke(2.dp, palette.border), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        RemoteButton(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 8.dp)
                                .size(width = 96.dp, height = 66.dp),
                            cardColor = Color.Transparent,
                            borderColor = Color.Transparent,
                            accentColor = palette.accent,
                            contentColor = palette.text,
                            icon = Icons.Default.KeyboardArrowUp,
                            iconSize = 40.dp,
                            shapeRadius = 30,
                            repeatable = true,
                            onPressHaptic = ::triggerVibration,
                            onClick = { hidController.sendKeyboardKey(HidDescriptor.KEY_UP) }
                        )
                        RemoteButton(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 8.dp)
                                .size(width = 96.dp, height = 66.dp),
                            cardColor = Color.Transparent,
                            borderColor = Color.Transparent,
                            accentColor = palette.accent,
                            contentColor = palette.text,
                            icon = Icons.Default.KeyboardArrowDown,
                            iconSize = 40.dp,
                            shapeRadius = 30,
                            repeatable = true,
                            onPressHaptic = ::triggerVibration,
                            onClick = { hidController.sendKeyboardKey(HidDescriptor.KEY_DOWN) }
                        )
                        RemoteButton(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = 8.dp)
                                .size(width = 66.dp, height = 96.dp),
                            cardColor = Color.Transparent,
                            borderColor = Color.Transparent,
                            accentColor = palette.accent,
                            contentColor = palette.text,
                            icon = Icons.Default.KeyboardArrowLeft,
                            iconSize = 40.dp,
                            shapeRadius = 30,
                            repeatable = true,
                            onPressHaptic = ::triggerVibration,
                            onClick = { hidController.sendKeyboardKey(HidDescriptor.KEY_LEFT) }
                        )
                        RemoteButton(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 8.dp)
                                .size(width = 66.dp, height = 96.dp),
                            cardColor = Color.Transparent,
                            borderColor = Color.Transparent,
                            accentColor = palette.accent,
                            contentColor = palette.text,
                            icon = Icons.Default.KeyboardArrowRight,
                            iconSize = 40.dp,
                            shapeRadius = 30,
                            repeatable = true,
                            onPressHaptic = ::triggerVibration,
                            onClick = { hidController.sendKeyboardKey(HidDescriptor.KEY_RIGHT) }
                        )
                        RemoteButton(
                            modifier = Modifier.size(94.dp),
                            cardColor = hwCard(hwOk, palette.surface),
                            borderColor = hwBorder(hwOk, palette.accent),
                            accentColor = if (isHardwareStyle) hwOk else palette.accent,
                            contentColor = hwContent(hwOk, palette.accent),
                            label = "OK",
                            shapeRadius = 50,
                            onPressHaptic = ::triggerVibration,
                            onLongClick = {
                                triggerVibration()
                                hidController.sendKeyboardKey(HidDescriptor.KEY_ENTER, holdMs = 620L)
                            },
                            onClick = { hidController.sendKeyboardKey(HidDescriptor.KEY_ENTER) }
                        )
                    }
                }

                // Pílula Superior Esquerda: Alternar Touchpad / D-Pad (Idêntica às Imagens 1 e 3)
                if (mouseEnabled) {
                    Surface(
                        color = palette.surfaceAlt.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(50))
                            .clickable {
                                triggerVibration()
                                isTouchpadViewActive = !isTouchpadViewActive
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (isTouchpadViewActive) Icons.Default.Gamepad else Icons.Default.Mouse,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (isTouchpadViewActive) "D-Pad" else "Touchpad",
                                color = palette.text,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // Pílula Superior Direita: Teclado (Idêntica às Imagens 1 e 3)
                Surface(
                    color = if (showKeyboardBar) palette.accent.copy(alpha = 0.18f) else palette.surfaceAlt.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, if (showKeyboardBar) palette.accent else palette.accent.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            triggerVibration()
                            showKeyboardBar = !showKeyboardBar
                            if (!showKeyboardBar) {
                                keyboardController?.hide()
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardAlt,
                            contentDescription = strings.kbTitle,
                            tint = palette.accent,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = strings.keyboardLabel,
                            color = palette.text,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Painel Inferior: 2 Colunas Amplas (Esquerda: Voltar + Home | Direita: Botão 1 Sup. + Botão 2 Inf.)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RemoteButton(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        cardColor = hwCard(hwSeek, palette.surface),
                        borderColor = hwBorder(hwSeek, palette.border),
                        accentColor = if (isHardwareStyle) hwSeek else palette.accent,
                        contentColor = hwContent(hwSeek, palette.text),
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        label = strings.back,
                        shapeRadius = 20,
                        onPressHaptic = ::triggerVibration,
                        onLongClick = {
                            triggerVibration()
                            hidController.sendBackKey(longPress = true)
                        },
                        onClick = { hidController.sendBackKey(longPress = false) }
                    )
                    RemoteButton(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        cardColor = hwCard(hwVol, palette.surface),
                        borderColor = hwBorder(hwVol, palette.border),
                        accentColor = if (isHardwareStyle) hwVol else palette.accent,
                        contentColor = hwContent(hwVol, palette.text),
                        icon = Icons.Default.Home,
                        label = strings.home,
                        shapeRadius = 20,
                        onPressHaptic = ::triggerVibration,
                        onClick = { hidController.sendConsumerKey(HidDescriptor.MEDIA_HOME) }
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RemoteButton(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        cardColor = hwCard(hwShortcut, palette.surface),
                        borderColor = hwBorder(hwShortcut, palette.border),
                        accentColor = if (isHardwareStyle) hwShortcut else palette.accent,
                        contentColor = hwContent(hwShortcut, palette.text),
                        icon = resolveActionIcon(settings.topRightAction),
                        label = resolveActionLabel(settings.topRightAction),
                        shapeRadius = 20,
                        onPressHaptic = ::triggerVibration,
                        onLongClick = {
                            triggerVibration(3)
                            initialSettingsPage = SettingsPage.KEYBOARD
                            showSettingsSheet = true
                        },
                        onClick = { executeCustomAction(settings.topRightAction) }
                    )

                    RemoteButton(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        cardColor = hwCard(hwShortcut, palette.surface),
                        borderColor = hwBorder(hwShortcut, palette.border),
                        accentColor = if (isHardwareStyle) hwShortcut else palette.accent,
                        contentColor = hwContent(hwShortcut, palette.text),
                        icon = resolveActionIcon(settings.extraButtonAction),
                        label = resolveActionLabel(settings.extraButtonAction),
                        shapeRadius = 20,
                        onPressHaptic = ::triggerVibration,
                        onLongClick = {
                            triggerVibration(3)
                            initialSettingsPage = SettingsPage.KEYBOARD
                            showSettingsSheet = true
                        },
                        onClick = { executeCustomAction(settings.extraButtonAction) }
                    )
                }
            }
        }
    }

    // Diálogo de Confirmação do Botão Power (quando ativado nas Configurações)
    if (showPowerConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showPowerConfirmDialog = false },
            containerColor = palette.surface,
            titleContentColor = palette.text,
            textContentColor = palette.text,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.PowerSettingsNew, contentDescription = null, tint = palette.powerAccent)
                    Text(strings.powerConfirmTitle, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Text(
                    text = strings.powerConfirmBody,
                    fontSize = 13.5.sp,
                    color = palette.text.copy(alpha = 0.85f)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        triggerVibration()
                        showPowerConfirmDialog = false
                        hidController.sendConsumerKey(HidDescriptor.MEDIA_POWER)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.powerAccent)
                ) {
                    Text(strings.powerNowButton, color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        triggerVibration()
                        showPowerConfirmDialog = false
                        showSleepTimerDialog = true
                    },
                    border = BorderStroke(1.dp, palette.accent)
                ) {
                    Text(strings.openSleepTimerButton, color = palette.accent, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }

    if (pairingPinTarget != null) {
        var pinInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { hidController.cancelGoogleTvPin() },
            containerColor = palette.surface,
            titleContentColor = palette.text,
            textContentColor = palette.text,
            title = {
                Text(
                    when (settings.language) {
                        "en" -> "Smart TV PIN Code"
                        "es" -> "Código PIN de Smart TV"
                        else -> "Código PIN da Smart TV"
                    },
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = when (settings.language) {
                            "en" -> "Enter the 6-digit code shown on TV (${pairingPinTarget?.name}):"
                            "es" -> "Ingrese el código de 6 dígitos mostrado en la TV (${pairingPinTarget?.name}):"
                            else -> "Digite o código de 6 dígitos exibido na TV (${pairingPinTarget?.name}):"
                        },
                        fontSize = 13.sp,
                        color = palette.text.copy(alpha = 0.85f)
                    )
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 6) pinInput = it.uppercase() },
                        placeholder = { Text("Ex: A1B2C3", color = palette.text.copy(alpha = 0.45f)) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = palette.text,
                            unfocusedTextColor = palette.text,
                            focusedBorderColor = palette.accent,
                            unfocusedBorderColor = palette.border
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (pinInput.trim().length == 6) {
                            triggerVibration()
                            hidController.submitGoogleTvPin(pinInput.trim())
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                ) {
                    Text(
                        when (settings.language) {
                            "en" -> "Pair TV"
                            "es" -> "Vincular TV"
                            else -> "Parear TV"
                        },
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { hidController.cancelGoogleTvPin() }) {
                    Text(strings.close, color = palette.powerAccent)
                }
            }
        )
    }

    // Diálogo do Sleep Timer (Acessado segurando o botão Power; sem o botão de teste de 30s)
    if (showSleepTimerDialog) {
        AlertDialog(
            onDismissRequest = { showSleepTimerDialog = false },
            containerColor = palette.surface,
            titleContentColor = palette.text,
            textContentColor = palette.text,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Bedtime, contentDescription = null, tint = palette.accent)
                    Text(strings.sleepTimerTitle, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = strings.sleepTimerSub,
                        fontSize = 13.sp,
                        color = palette.text.copy(alpha = 0.8f)
                    )

                    if (sleepTimerRemSec > 0) {
                        Surface(
                            color = palette.surfaceAlt,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.2.dp, brightPowerColor),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Default.Timer, contentDescription = null, tint = brightPowerColor, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = formatSeconds(sleepTimerRemSec),
                                        color = brightPowerColor,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        triggerVibration()
                                        hidController.cancelSleepTimer()
                                        showSleepTimerDialog = false
                                    }
                                ) {
                                    Text(strings.sleepTimerCancel, color = palette.powerAccent, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    val presetsMinutes = listOf(
                        listOf(30, 60),
                        listOf(90, 120),
                        listOf(180)
                    )
                    presetsMinutes.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { mins ->
                                OutlinedButton(
                                    onClick = {
                                        triggerVibration()
                                        hidController.startSleepTimer(mins * 60)
                                        showSleepTimerDialog = false
                                    },
                                    border = BorderStroke(1.2.dp, palette.border),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = palette.surfaceAlt,
                                        contentColor = palette.text
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("$mins min", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showSleepTimerDialog = false },
                    colors = ButtonDefaults.textButtonColors(contentColor = palette.accent)
                ) {
                    Text(strings.close)
                }
            }
        )
    }

    // Seletor de Dispositivos em 2 Camadas
    if (showDevicePicker) {
        val knownGtvs = remember(knownRevision, status) { hidController.getKnownGoogleTvs() }
        val knownPcs = remember(knownRevision, status) { hidController.getKnownPcHosts() }
        val knownBts = remember(knownRevision, status) { hidController.getKnownBtDevices() }
        val unrecognizedBondedBts = remember(knownRevision, status) { hidController.getUnrecognizedBondedBtDevices() }
        val activeId = remember(status, deviceName, knownRevision) { hidController.getActiveDeviceId() }

        var showMoreOptions by remember { mutableStateOf(false) }
        var manualIp by remember { mutableStateOf("") }
        var manualTvIp by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showDevicePicker = false },
            containerColor = palette.surface,
            titleContentColor = palette.text,
            textContentColor = palette.text,
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .background(statusDotColor, CircleShape)
                        )
                        Text(
                            text = if (status == ConnectionStatus.CONNECTED) (deviceName ?: "Conectado") else strings.statusDisconnected,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
                            triggerVibration()
                            hidController.discoverPcServers()
                            if (showMoreOptions) hidController.startBtScan()
                        },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (status == ConnectionStatus.CONNECTED) {
                        val modeDesc = when {
                            isGoogleTvMode -> "Google TV • Wi-Fi"
                            isWifiMode -> "PC Server • UDP 9876"
                            else -> "Bluetooth HID"
                        }
                        Surface(
                            color = palette.accent.copy(alpha = 0.14f),
                            contentColor = palette.text,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.3.dp, palette.accent),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(activeModeIcon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(deviceName ?: "Host", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = palette.text)
                                    Text(modeDesc, fontSize = 11.sp, color = palette.text.copy(alpha = 0.72f))
                                }
                                TextButton(
                                    onClick = {
                                        triggerVibration()
                                        hidController.disconnect()
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(strings.disconnect, color = palette.powerAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    val otherKnownGtvs = knownGtvs.filterNot { activeId == "gtv:${it.ip}" }
                    val otherKnownPcs = knownPcs.filterNot { activeId == "pc:${it.ip}" }
                    val otherKnownBts = knownBts.filterNot { activeId == "bt:${it.address}" }

                    if (otherKnownGtvs.isNotEmpty() || otherKnownPcs.isNotEmpty() || otherKnownBts.isNotEmpty()) {
                        Text(
                            text = recognizedSectionLabel,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.text.copy(alpha = 0.65f)
                        )
                    } else if (status != ConnectionStatus.CONNECTED) {
                        Text(
                            text = strings.noPairedDevices,
                            fontSize = 12.sp,
                            color = palette.text.copy(alpha = 0.65f)
                        )
                    }

                    otherKnownGtvs.forEach { tv ->
                        RecognizedDeviceItem(
                            icon = Icons.Default.Tv,
                            iconTint = palette.playAccent,
                            title = tv.name,
                            subtitle = "Google TV • ${tv.ip}",
                            surfaceAlt = palette.surfaceAlt,
                            textColor = palette.text,
                            borderColor = palette.playAccent.copy(alpha = 0.45f),
                            onClick = {
                                triggerVibration()
                                hidController.connectToGoogleTv(tv)
                                showDevicePicker = false
                            },
                            onRemove = {
                                triggerVibration()
                                hidController.removeKnownGoogleTv(tv.ip)
                            }
                        )
                    }

                    otherKnownPcs.forEach { host ->
                        RecognizedDeviceItem(
                            icon = Icons.Default.Computer,
                            iconTint = palette.accent,
                            title = host.name,
                            subtitle = "PC Server • ${host.ip}",
                            surfaceAlt = palette.surfaceAlt,
                            textColor = palette.text,
                            borderColor = palette.accent.copy(alpha = 0.45f),
                            onClick = {
                                triggerVibration()
                                hidController.connectToPcServer(host)
                                showDevicePicker = false
                            },
                            onRemove = {
                                triggerVibration()
                                hidController.removeKnownPcHost(host.ip)
                            }
                        )
                    }

                    otherKnownBts.forEach { dev ->
                        RecognizedDeviceItem(
                            icon = Icons.Default.Bluetooth,
                            iconTint = palette.accent,
                            title = dev.name ?: strings.unnamedDevice,
                            subtitle = "Bluetooth HID • ${dev.address}",
                            surfaceAlt = palette.surfaceAlt,
                            textColor = palette.text,
                            borderColor = palette.border,
                            onClick = {
                                triggerVibration()
                                hidController.connect(dev)
                                showDevicePicker = false
                            },
                            onRemove = {
                                triggerVibration()
                                hidController.removeKnownBtDevice(dev.address)
                            }
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            triggerVibration()
                            showMoreOptions = !showMoreOptions
                            if (showMoreOptions) {
                                hidController.discoverPcServers()
                                hidController.startBtScan()
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = palette.surfaceAlt.copy(alpha = 0.55f),
                            contentColor = palette.accent
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = if (showMoreOptions) Icons.Default.ExpandLess else Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(moreDevicesLabel, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }

                    AnimatedVisibility(visible = showMoreOptions) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HorizontalDivider(color = palette.border.copy(alpha = 0.35f))

                            Text(
                                text = "1. Google TV (Wi-Fi / PIN)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.playAccent
                            )
                            val newDiscoveredGtvs = discoveredGoogleTvs.filterNot { d -> knownGtvs.any { it.ip == d.ip } }
                            newDiscoveredGtvs.forEach { tv ->
                                Surface(
                                    color = palette.surfaceAlt,
                                    contentColor = palette.text,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            triggerVibration()
                                            hidController.connectToGoogleTv(tv)
                                            showDevicePicker = false
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(Icons.Default.Tv, contentDescription = null, tint = palette.playAccent, modifier = Modifier.size(19.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(tv.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = palette.text)
                                            Text("Nova Google TV • ${tv.ip}", fontSize = 11.sp, color = palette.text.copy(alpha = 0.68f))
                                        }
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = manualTvIp,
                                    onValueChange = { manualTvIp = it },
                                    placeholder = { Text("IP da TV (ex: 192.168.1.50)", fontSize = 11.5.sp, color = palette.text.copy(alpha = 0.5f)) },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = palette.text,
                                        unfocusedTextColor = palette.text,
                                        focusedBorderColor = palette.playAccent,
                                        unfocusedBorderColor = palette.border
                                    ),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                FilledTonalButton(
                                    onClick = {
                                        val cleanIp = manualTvIp.trim()
                                        if (cleanIp.isNotEmpty()) {
                                            triggerVibration()
                                            hidController.connectToGoogleTv(GoogleTvHost("Smart TV", cleanIp))
                                            showDevicePicker = false
                                        }
                                    }
                                ) {
                                    Text("TV", fontSize = 12.sp)
                                }
                            }

                            Text(
                                text = "2. ${strings.wifiPcSectionTitle}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.accent
                            )
                            val newDiscoveredPcs = discoveredHosts.filterNot { d -> knownPcs.any { it.ip == d.ip } }
                            newDiscoveredPcs.forEach { host ->
                                PcHostRow(host = host, accent = palette.accent, surfaceAlt = palette.surfaceAlt, textColor = palette.text) {
                                    triggerVibration()
                                    hidController.connectToPcServer(host)
                                    showDevicePicker = false
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = manualIp,
                                    onValueChange = { manualIp = it },
                                    placeholder = { Text(strings.manualIpPlaceholder, fontSize = 11.5.sp, color = palette.text.copy(alpha = 0.5f)) },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = palette.text,
                                        unfocusedTextColor = palette.text,
                                        focusedBorderColor = palette.accent,
                                        unfocusedBorderColor = palette.border
                                    ),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                FilledTonalButton(
                                    onClick = {
                                        val cleanIp = manualIp.trim()
                                        if (cleanIp.isNotEmpty()) {
                                            triggerVibration()
                                            hidController.connectToPcServer(PcServerHost("Windows PC", cleanIp))
                                            showDevicePicker = false
                                        }
                                    }
                                ) {
                                    Text(strings.connectIpButton, fontSize = 12.sp)
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "3. ${strings.nearbyBtSectionTitle}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.accent,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = {
                                        triggerVibration()
                                        hidController.startBtScan()
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    if (isScanningBt) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(12.dp),
                                            strokeWidth = 2.dp,
                                            color = palette.accent
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(strings.scanningBtText, fontSize = 11.sp, color = palette.accent)
                                    } else {
                                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(14.dp), tint = palette.accent)
                                        Spacer(Modifier.width(4.dp))
                                        Text(strings.scanNewBtButton, fontSize = 11.5.sp, color = palette.accent)
                                    }
                                }
                            }

                            scannedBtDevices.forEach { dev ->
                                DeviceRow(
                                    device = dev,
                                    tvLabel = strings.tvOrPcLabel,
                                    unnamedLabel = strings.unnamedDevice,
                                    surfaceAlt = palette.surfaceAlt,
                                    textColor = palette.text
                                ) {
                                    triggerVibration()
                                    hidController.pairAndConnectDevice(dev)
                                    showDevicePicker = false
                                }
                            }

                            unrecognizedBondedBts.forEach { dev ->
                                DeviceRow(
                                    device = dev,
                                    tvLabel = strings.tvOrPcLabel,
                                    unnamedLabel = strings.unnamedDevice,
                                    surfaceAlt = palette.surfaceAlt.copy(alpha = 0.6f),
                                    textColor = palette.text.copy(alpha = 0.8f)
                                ) {
                                    triggerVibration()
                                    hidController.connect(dev)
                                    showDevicePicker = false
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDevicePicker = false }) {
                    Text(strings.close, color = palette.accent, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }

    if (showSettingsSheet) {
        var currentPage by remember(initialSettingsPage) { mutableStateOf(initialSettingsPage) }

        ModalBottomSheet(
            onDismissRequest = { showSettingsSheet = false },
            containerColor = palette.surface,
            contentColor = palette.text
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (currentPage != SettingsPage.MAIN) {
                        IconButton(onClick = { triggerVibration(); currentPage = SettingsPage.MAIN }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back, tint = palette.text)
                        }
                    }
                    val pageTitle = when (currentPage) {
                        SettingsPage.MAIN -> strings.settingsTitle
                        SettingsPage.BLUETOOTH -> strings.catBluetooth
                        SettingsPage.MOUSE -> strings.catMouse
                        SettingsPage.KEYBOARD -> strings.catKeyboard
                        SettingsPage.DISPLAY -> strings.catDisplay
                        SettingsPage.LANGUAGE -> strings.catLanguage
                        SettingsPage.GUIDE -> strings.catGuide
                    }
                    Text(
                        text = pageTitle,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.text,
                        modifier = Modifier.padding(start = if (currentPage == SettingsPage.MAIN) 8.dp else 0.dp)
                    )
                }

                HorizontalDivider(color = palette.border.copy(alpha = 0.4f))

                when (currentPage) {
                    SettingsPage.MAIN -> {
                        SettingsCategoryItem(
                            icon = Icons.Default.BluetoothConnected,
                            accent = palette.accent,
                            surfaceAlt = palette.surfaceAlt,
                            textColor = palette.text,
                            title = strings.catBluetooth,
                            subtitle = strings.catBluetoothSub,
                            onClick = { triggerVibration(); currentPage = SettingsPage.BLUETOOTH }
                        )
                        SettingsCategoryItem(
                            icon = Icons.Default.TouchApp,
                            accent = palette.accent,
                            surfaceAlt = palette.surfaceAlt,
                            textColor = palette.text,
                            title = strings.catMouse,
                            subtitle = strings.catMouseSub,
                            onClick = { triggerVibration(); currentPage = SettingsPage.MOUSE }
                        )
                        SettingsCategoryItem(
                            icon = Icons.Default.KeyboardAlt,
                            accent = palette.accent,
                            surfaceAlt = palette.surfaceAlt,
                            textColor = palette.text,
                            title = strings.catKeyboard,
                            subtitle = strings.catKeyboardSub,
                            onClick = { triggerVibration(); currentPage = SettingsPage.KEYBOARD }
                        )
                        SettingsCategoryItem(
                            icon = Icons.Default.Palette,
                            accent = palette.accent,
                            surfaceAlt = palette.surfaceAlt,
                            textColor = palette.text,
                            title = strings.catDisplay,
                            subtitle = strings.catDisplaySub,
                            onClick = { triggerVibration(); currentPage = SettingsPage.DISPLAY }
                        )
                        SettingsCategoryItem(
                            icon = Icons.Default.Language,
                            accent = palette.accent,
                            surfaceAlt = palette.surfaceAlt,
                            textColor = palette.text,
                            title = strings.catLanguage,
                            subtitle = strings.catLanguageSub,
                            onClick = { triggerVibration(); currentPage = SettingsPage.LANGUAGE }
                        )
                        Surface(
                            color = palette.surfaceAlt,
                            contentColor = palette.text,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.3.dp, palette.accent.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    triggerVibration()
                                    currentPage = SettingsPage.GUIDE
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(26.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(strings.catGuide, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = palette.accent)
                                    Text(
                                        strings.catGuideSub,
                                        fontSize = 12.sp,
                                        color = palette.text.copy(alpha = 0.78f)
                                    )
                                }
                                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = palette.accent)
                            }
                        }
                    }

                    SettingsPage.BLUETOOTH -> {
                        Surface(
                            color = palette.surfaceAlt,
                            contentColor = palette.text,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(strings.btQuickNote, fontSize = 13.sp, lineHeight = 18.sp, color = palette.text.copy(alpha = 0.85f))
                                Button(
                                    onClick = {
                                        triggerVibration()
                                        hidController.requestDiscoverable(context, 120)
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.accent,
                                        contentColor = Color(0xFFFFFFFF)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    val btnText = if (discoverableRemSec > 0) {
                                        "${strings.visibleCountdownPrefix}: ${discoverableRemSec}s"
                                    } else {
                                        strings.makeDiscoverable120
                                    }
                                    Text(btnText, fontWeight = FontWeight.Bold)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            triggerVibration()
                                            hidController.resetHidService()
                                        },
                                        border = BorderStroke(1.dp, palette.border),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = palette.surface,
                                            contentColor = palette.text
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(strings.restartHid, color = palette.text, maxLines = 1, fontSize = 12.5.sp)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            triggerVibration()
                                            hidController.openBluetoothSettings(context)
                                        },
                                        border = BorderStroke(1.dp, palette.border),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = palette.surface,
                                            contentColor = palette.text
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(strings.openBtSettings, color = palette.text, maxLines = 1, fontSize = 12.5.sp)
                                    }
                                }
                                OutlinedButton(
                                    onClick = {
                                        triggerVibration()
                                        hidController.resetGoogleTvPairing()
                                    },
                                    border = BorderStroke(1.dp, palette.powerAccent.copy(alpha = 0.65f)),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = palette.surface,
                                        contentColor = palette.powerAccent
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.LockReset, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(resetPinLabel, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                }
                                OutlinedButton(
                                    onClick = {
                                        triggerVibration()
                                        currentPage = SettingsPage.GUIDE
                                    },
                                    border = BorderStroke(1.2.dp, palette.accent),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = palette.surface,
                                        contentColor = palette.accent
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(strings.openGuideButton, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }

                    SettingsPage.MOUSE -> {
                        Surface(
                            color = palette.surfaceAlt,
                            contentColor = palette.text,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SettingSwitch(
                                    title = toggleLabel,
                                    checked = settings.mouseEnabled,
                                    textColor = palette.text,
                                    switchColors = switchColors
                                ) {
                                    triggerVibration()
                                    onSettingsChange(settings.copy(mouseEnabled = it))
                                }
                                HorizontalDivider(color = palette.border.copy(alpha = 0.4f))
                                Text(
                                    "${strings.pointerSpeed}: ${String.format("%.1f", settings.pointerSpeed)}x",
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.text
                                )
                                Slider(
                                    value = settings.pointerSpeed,
                                    onValueChange = { onSettingsChange(settings.copy(pointerSpeed = it)) },
                                    valueRange = 0.5f..3.0f,
                                    colors = sliderColors
                                )
                                Text(
                                    "${strings.scrollSpeed}: ${String.format("%.1f", settings.scrollSpeed)}x",
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.text
                                )
                                Slider(
                                    value = settings.scrollSpeed,
                                    onValueChange = { onSettingsChange(settings.copy(scrollSpeed = it)) },
                                    valueRange = 0.5f..3.0f,
                                    colors = sliderColors
                                )
                                HorizontalDivider(color = palette.border.copy(alpha = 0.4f))
                                SettingSwitchWithSub(
                                    title = strings.pointerAcceleration,
                                    subtitle = strings.pointerAccelerationSub,
                                    checked = settings.pointerAcceleration,
                                    textColor = palette.text,
                                    switchColors = switchColors
                                ) {
                                    onSettingsChange(settings.copy(pointerAcceleration = it))
                                }
                                SettingSwitchWithSub(
                                    title = strings.antiJitter,
                                    subtitle = strings.antiJitterSub,
                                    checked = settings.antiJitter,
                                    textColor = palette.text,
                                    switchColors = switchColors
                                ) {
                                    onSettingsChange(settings.copy(antiJitter = it))
                                }
                                SettingSwitch(
                                    title = strings.invertScroll,
                                    checked = settings.invertScroll,
                                    textColor = palette.text,
                                    switchColors = switchColors
                                ) {
                                    onSettingsChange(settings.copy(invertScroll = it))
                                }
                            }
                        }
                    }

                    // Seletor Unificado de Botões e Atalhos (Idêntico à Imagem 2, sem o botão Suspender)
                    SettingsPage.KEYBOARD -> {
                        val options = listOf(
                            Triple("menu", strings.actionMenu, Icons.Default.Menu),
                            Triple("app_switch", strings.actionAppSwitch, Icons.Default.Apps),
                            Triple("search", strings.actionSearch, Icons.Default.Search),
                            Triple("right_click", strings.actionRightClick, Icons.Default.TouchApp)
                        )

                        // Card de Resumo Superior (Atalhos da Coluna Direita - Botões 1 e 2)
                        Surface(
                            color = palette.surfaceAlt,
                            contentColor = palette.text,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = strings.rightColumnHeaderTitle,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp,
                                    color = palette.accent
                                )
                                Text(
                                    text = strings.rightColumnHeaderSub,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = palette.text.copy(alpha = 0.75f)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        color = palette.surface,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.7f)),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = resolveActionIcon(settings.topRightAction),
                                                contentDescription = null,
                                                tint = palette.accent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Column {
                                                Text(
                                                    text = strings.button1SupLabel,
                                                    fontSize = 10.5.sp,
                                                    color = palette.text.copy(alpha = 0.65f)
                                                )
                                                Text(
                                                    text = resolveActionLabel(settings.topRightAction),
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = palette.text,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }

                                    Surface(
                                        color = palette.surface,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.7f)),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = resolveActionIcon(settings.extraButtonAction),
                                                contentDescription = null,
                                                tint = palette.accent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Column {
                                                Text(
                                                    text = strings.button2InfLabel,
                                                    fontSize = 10.5.sp,
                                                    color = palette.text.copy(alpha = 0.65f)
                                                )
                                                Text(
                                                    text = resolveActionLabel(settings.extraButtonAction),
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = palette.text,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Lista de Funções com Pílulas 1 (Sup.) e 2 (Inf.)
                        options.forEach { (key, label, ic) ->
                            val isBtn1 = settings.topRightAction == key
                            val isBtn2 = settings.extraButtonAction == key
                            val isAnySelected = isBtn1 || isBtn2

                            Surface(
                                color = palette.surfaceAlt,
                                contentColor = palette.text,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    if (isAnySelected) 1.6.dp else 1.dp,
                                    if (isAnySelected) palette.accent else palette.border
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = ic,
                                        contentDescription = null,
                                        tint = palette.accent,
                                        modifier = Modifier.size(21.dp)
                                    )
                                    Text(
                                        text = label,
                                        modifier = Modifier.weight(1f),
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.5.sp,
                                        color = palette.text
                                    )

                                    // Pílula 1 (Sup.)
                                    Surface(
                                        color = if (isBtn1) palette.accent else palette.surface,
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(1.dp, if (isBtn1) palette.accent else palette.border),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable {
                                                triggerVibration()
                                                onSettingsChange(settings.copy(topRightAction = key))
                                            }
                                    ) {
                                        Text(
                                            text = strings.badge1Sup,
                                            color = if (isBtn1) Color.White else palette.text.copy(alpha = 0.8f),
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                                        )
                                    }

                                    // Pílula 2 (Inf.)
                                    Surface(
                                        color = if (isBtn2) palette.accent else palette.surface,
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(1.dp, if (isBtn2) palette.accent else palette.border),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable {
                                                triggerVibration()
                                                onSettingsChange(settings.copy(extraButtonAction = key))
                                            }
                                    ) {
                                        Text(
                                            text = strings.badge2Inf,
                                            color = if (isBtn2) Color.White else palette.text.copy(alpha = 0.8f),
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Opções Extras de Botões Físicos de Volume e Proteção Power
                        Surface(
                            color = palette.surfaceAlt,
                            contentColor = palette.text,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SettingSwitchWithSub(
                                    title = strings.volumeButtonsTitle,
                                    subtitle = strings.volumeButtonsSub,
                                    checked = settings.volumeButtonsControlTv,
                                    textColor = palette.text,
                                    switchColors = switchColors
                                ) {
                                    triggerVibration()
                                    onSettingsChange(settings.copy(volumeButtonsControlTv = it))
                                }
                                HorizontalDivider(color = palette.border.copy(alpha = 0.4f))
                                SettingSwitchWithSub(
                                    title = strings.confirmPowerTitle,
                                    subtitle = strings.confirmPowerSub,
                                    checked = settings.confirmPowerOff,
                                    textColor = palette.text,
                                    switchColors = switchColors
                                ) {
                                    triggerVibration()
                                    onSettingsChange(settings.copy(confirmPowerOff = it))
                                }
                            }
                        }
                    }

                    SettingsPage.DISPLAY -> {
                        Surface(
                            color = palette.surfaceAlt,
                            contentColor = palette.text,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(strings.themeModeTitle, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    val modes = listOf(
                                        "light" to strings.modeLight,
                                        "dark" to strings.modeDark,
                                        "amoled" to strings.modeAmoled
                                    )
                                    modes.forEach { (code, label) ->
                                        val selected = settings.themeMode == code
                                        OutlinedButton(
                                            onClick = {
                                                triggerVibration()
                                                onSettingsChange(settings.copy(themeMode = code))
                                            },
                                            border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) palette.accent else palette.border),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = if (selected) palette.accent.copy(alpha = 0.14f) else palette.surface,
                                                contentColor = palette.text
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(44.dp),
                                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = label,
                                                fontSize = 12.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = palette.text,
                                                textAlign = TextAlign.Center,
                                                maxLines = 1,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Surface(
                            color = palette.surfaceAlt,
                            contentColor = palette.text,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(strings.colorStyleTitle, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                val styles = listOf(
                                    Triple("hardware", strings.styleHardware, Color(0xFFEA580C)) to strings.styleHardwareSub,
                                    Triple("solaris", strings.styleSolaris, Color(0xFF6366F1)) to strings.styleSolarisSub,
                                    Triple("titanium", strings.styleTitanium, Color(0xFF64748B)) to strings.styleTitaniumSub,
                                    Triple("cyber", strings.styleCyber, Color(0xFF38BDF8)) to strings.styleCyberSub,
                                    Triple("emerald", strings.styleEmerald, Color(0xFF10B981)) to strings.styleEmeraldSub,
                                    Triple("amber", strings.styleAmber, Color(0xFFF59E0B)) to strings.styleAmberSub
                                )
                                styles.forEach { (triple, sub) ->
                                    val (code, title, colorPreview) = triple
                                    val selected = settings.colorStyle == code
                                    Surface(
                                        color = palette.surface,
                                        contentColor = palette.text,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(if (selected) 1.8.dp else 0.8.dp, if (selected) colorPreview else Color.Gray.copy(alpha = 0.3f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                triggerVibration()
                                                onSettingsChange(settings.copy(colorStyle = code))
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .background(colorPreview, CircleShape)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                                Text(sub, fontSize = 11.sp, color = palette.text.copy(alpha = 0.7f))
                                            }
                                            RadioButton(
                                                selected = selected,
                                                colors = RadioButtonDefaults.colors(selectedColor = colorPreview),
                                                onClick = {
                                                    triggerVibration()
                                                    onSettingsChange(settings.copy(colorStyle = code))
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Surface(
                            color = palette.surfaceAlt,
                            contentColor = palette.text,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(strings.vibrationTitle, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                val vibLevels = listOf(
                                    0 to strings.vibOff,
                                    1 to strings.vibWeak,
                                    2 to strings.vibMedium,
                                    3 to strings.vibStrong,
                                    4 to strings.vibVeryStrong
                                )
                                vibLevels.forEach { (lvl, label) ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onSettingsChange(settings.copy(vibrationLevel = lvl))
                                                triggerVibration(lvl)
                                            }
                                            .padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = settings.vibrationLevel == lvl,
                                            colors = RadioButtonDefaults.colors(selectedColor = palette.accent),
                                            onClick = {
                                                onSettingsChange(settings.copy(vibrationLevel = lvl))
                                                triggerVibration(lvl)
                                            }
                                        )
                                        Text(label, modifier = Modifier.padding(start = 6.dp), fontSize = 14.sp)
                                    }
                                }
                            }
                        }

                        Surface(
                            color = palette.surfaceAlt,
                            contentColor = palette.text,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                SettingSwitchWithSub(
                                    title = strings.showOnLockScreen,
                                    subtitle = strings.showOnLockScreenSub,
                                    checked = settings.showOnLockScreen,
                                    textColor = palette.text,
                                    switchColors = switchColors
                                ) {
                                    onSettingsChange(settings.copy(showOnLockScreen = it))
                                }
                            }
                        }
                    }

                    SettingsPage.LANGUAGE -> {
                        val langs = listOf(
                            "en" to "🇺🇸 English",
                            "es" to "🇪🇸 Español",
                            "pt" to "🇧🇷 Português (Brasil)"
                        )

                        langs.forEach { (code, name) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        triggerVibration()
                                        onSettingsChange(settings.copy(language = code))
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = settings.language == code,
                                    colors = RadioButtonDefaults.colors(selectedColor = palette.accent),
                                    onClick = {
                                        triggerVibration()
                                        onSettingsChange(settings.copy(language = code))
                                    }
                                )
                                Text(name, fontSize = 16.sp, modifier = Modifier.padding(start = 8.dp), color = palette.text)
                            }
                        }
                    }

                    SettingsPage.GUIDE -> {
                        val sections = listOf(
                            strings.guideConnTitle to strings.guideConnBody,
                            strings.guideTouchpadTitle to strings.guideTouchpadBody,
                            strings.guideButtonsTitle to strings.guideButtonsBody
                        )
                        sections.forEach { (secTitle, secBody) ->
                            Surface(
                                color = palette.surfaceAlt,
                                contentColor = palette.text,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, palette.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(secTitle, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = palette.accent)
                                    Text(secBody, fontSize = 13.sp, lineHeight = 19.sp, color = palette.text.copy(alpha = 0.9f))
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun RecognizedDeviceItem(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    surfaceAlt: Color,
    textColor: Color,
    borderColor: Color,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        color = surfaceAlt,
        contentColor = textColor,
        shape = RoundedCornerShape(11.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(19.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = textColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, fontSize = 11.sp, color = textColor.copy(alpha = 0.68f), maxLines = 1)
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Remover",
                    tint = textColor.copy(alpha = 0.55f),
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun PcHostRow(
    host: PcServerHost,
    accent: Color,
    surfaceAlt: Color,
    textColor: Color,
    onClick: () -> Unit
) {
    Surface(
        color = surfaceAlt,
        contentColor = textColor,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(imageVector = Icons.Default.Computer, contentDescription = null, tint = accent, modifier = Modifier.size(19.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(host.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = textColor)
                Text("PC Server • ${host.ip}", fontSize = 11.sp, color = textColor.copy(alpha = 0.68f))
            }
        }
    }
}

@Composable
private fun SettingsCategoryItem(
    icon: ImageVector,
    accent: Color,
    surfaceAlt: Color,
    textColor: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        color = surfaceAlt,
        contentColor = textColor,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(26.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = textColor)
                Text(
                    subtitle,
                    fontSize = 12.sp,
                    color = textColor.copy(alpha = 0.72f)
                )
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = textColor.copy(alpha = 0.7f))
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun DeviceRow(
    device: BluetoothDevice,
    tvLabel: String,
    unnamedLabel: String,
    surfaceAlt: Color,
    textColor: Color,
    onClick: () -> Unit
) {
    val major = device.bluetoothClass?.majorDeviceClass
    val isTv = major == BluetoothClass.Device.Major.AUDIO_VIDEO
    val isPc = major == BluetoothClass.Device.Major.COMPUTER
    val icon = when {
        isTv -> Icons.Default.Tv
        isPc -> Icons.Default.Computer
        else -> Icons.Default.Bluetooth
    }
    Surface(
        color = surfaceAlt,
        contentColor = textColor,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = textColor, modifier = Modifier.size(19.dp))
            Column {
                Text(device.name ?: unnamedLabel, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = textColor)
                Text(
                    if (isTv || isPc) "Bluetooth • $tvLabel" else "Bluetooth • ${device.address}",
                    fontSize = 11.sp,
                    color = textColor.copy(alpha = 0.68f)
                )
            }
        }
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    checked: Boolean,
    textColor: Color,
    switchColors: SwitchColors,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, modifier = Modifier.weight(1f), color = textColor, fontWeight = FontWeight.Medium, fontSize = 14.sp)
        Switch(checked = checked, onCheckedChange = onCheckedChange, colors = switchColors)
    }
}

@Composable
private fun SettingSwitchWithSub(
    title: String,
    subtitle: String,
    checked: Boolean,
    textColor: Color,
    switchColors: SwitchColors,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = textColor)
            Text(subtitle, fontSize = 12.sp, color = textColor.copy(alpha = 0.72f))
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, colors = switchColors)
    }
}

@Composable
private fun RemoteButton(
    modifier: Modifier = Modifier,
    cardColor: Color,
    borderColor: Color,
    accentColor: Color,
    contentColor: Color,
    icon: ImageVector? = null,
    iconSize: Dp = 24.dp,
    label: String? = null,
    shapeRadius: Int = 16,
    minHeight: Dp = 50.dp,
    repeatable: Boolean = false,
    onPressHaptic: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    val currentHaptic by rememberUpdatedState(onPressHaptic)
    var repeatTick by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (isPressed) (if (repeatTick) 0.95f else 0.91f) else 1f,
        animationSpec = tween(durationMillis = 55),
        label = "btnScale"
    )
    val activeBgColor = if (isPressed) {
        accentColor.copy(alpha = if (repeatTick) 0.30f else 0.20f)
    } else {
        cardColor
    }
    val activeBorderColor = if (isPressed) accentColor else borderColor
    val activeBorderWidth = if (isPressed) 2.dp else 1.2.dp

    LaunchedEffect(isPressed, repeatable) {
        if (isPressed && repeatable) {
            delay(340)
            while (isPressed) {
                repeatTick = !repeatTick
                currentHaptic()
                currentOnClick()
                delay(95)
            }
        } else {
            repeatTick = false
        }
    }

    Surface(
        modifier = modifier
            .scale(scale)
            .heightIn(min = minHeight)
            .pointerInput(repeatable, onLongClick != null) {
                detectTapGestures(
                    onPress = { offset ->
                        currentHaptic()
                        val press = PressInteraction.Press(offset)
                        interactionSource.emit(press)
                        val released = tryAwaitRelease()
                        if (released) {
                            interactionSource.emit(PressInteraction.Release(press))
                        } else {
                            interactionSource.emit(PressInteraction.Cancel(press))
                        }
                    },
                    onTap = { currentOnClick() },
                    onLongPress = if (currentOnLongClick != null) {
                        { currentOnLongClick?.invoke() }
                    } else null
                )
            },
        color = activeBgColor,
        shape = RoundedCornerShape(shapeRadius.dp),
        border = BorderStroke(activeBorderWidth, activeBorderColor)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(6.dp)
        ) {
            if (icon != null && label != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = contentColor,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = label,
                    color = contentColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = contentColor,
                    modifier = Modifier.size(iconSize)
                )
            } else if (label != null) {
                Text(
                    text = label,
                    color = contentColor,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
