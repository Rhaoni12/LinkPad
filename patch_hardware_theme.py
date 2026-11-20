from pathlib import Path

BASE = Path("/home/rhaoni/BtHidRemote")


def patch_file(rel_path: str, replacements: list[tuple[str, str]]):
    path = BASE / rel_path
    assert path.exists(), f"Arquivo não encontrado: {path}"
    content = path.read_text(encoding="utf-8")
    for old, new in replacements:
        assert old in content, f"Trecho não encontrado em {rel_path}:\n{old}"
        assert content.count(old) == 1, f"Trecho ambíguo em {rel_path}:\n{old}"
        content = content.replace(old, new, 1)
    path.write_text(content, encoding="utf-8")
    print(f"OK: {rel_path}")


# 1. AppTranslations.kt: adicionar nome e descrição do novo perfil
patch_file(
    "app/src/main/java/com/example/bthidremote/ui/AppTranslations.kt",
    [
        (
            "    val styleAmber: String,\n    val styleAmberSub: String,",
            "    val styleAmber: String,\n    val styleAmberSub: String,\n    val styleHardware: String,\n    val styleHardwareSub: String,",
        ),
        (
            '            styleAmberSub = "Reduziertes Blaulichtspektrum für dunkle Räume",',
            '            styleAmberSub = "Reduziertes Blaulichtspektrum für dunkle Räume",\n            styleHardware = "Hardware Color (Funktional)",\n            styleHardwareSub = "Farbige Tasten im Hellmodus, farbige Symbole im Dunkelmodus",',
        ),
        (
            '            styleAmberSub = "Zero-blue-light warm amber spectrum for dark rooms",',
            '            styleAmberSub = "Zero-blue-light warm amber spectrum for dark rooms",\n            styleHardware = "Hardware Color (Functional)",\n            styleHardwareSub = "Filled color-coded buttons in Light mode; colored icon outlines in Dark mode",',
        ),
        (
            '            styleAmberSub = "Espectro ámbar sin luz azul para habitaciones oscuras",',
            '            styleAmberSub = "Espectro ámbar sin luz azul para habitaciones oscuras",\n            styleHardware = "Hardware Color (Funcional)",\n            styleHardwareSub = "Botones rellenos por función en modo Claro; solo trazos en modo Oscuro",',
        ),
        (
            '            styleAmberSub = "ブルーライトを抑えた目に優しいアンバー配色",',
            '            styleAmberSub = "ブルーライトを抑えた目に優しいアンバー配色",\n            styleHardware = "Hardware Color",\n            styleHardwareSub = "ライトでは塗りつぶし、ダークではアイコン線色",',
        ),
        (
            '            styleAmberSub = "Espectro âmbar aquecido sem emissão de luz azul para ambientes escuros",',
            '            styleAmberSub = "Espectro âmbar aquecido sem emissão de luz azul para ambientes escuros",\n            styleHardware = "Hardware Color (Controles Reais)",\n            styleHardwareSub = "Botões preenchidos por função no modo Claro; apenas traços coloridos no Escuro",',
        ),
    ],
)

# 2. RemoteControlScreen.kt: adicionar paleta e lógica de preenchimento (Claro) vs traço (Escuro)
patch_file(
    "app/src/main/java/com/example/bthidremote/ui/RemoteControlScreen.kt",
    [
        (
            """fun resolvePalette(themeMode: String, colorStyle: String): ThemePalette {
    val accent = when (colorStyle) {
        "amber" -> Color(0xFFF59E0B)
        "emerald" -> Color(0xFF10B981)
        "titanium" -> if (themeMode == "light") Color(0xFF475569) else Color(0xFF94A3B8)
        "solaris" -> Color(0xFF6366F1)
        else -> Color(0xFF38BDF8)
    }
    val playAccent = when (colorStyle) {
        "amber" -> Color(0xFFFBBF24)
        "emerald" -> Color(0xFF34D399)
        "titanium" -> if (themeMode == "light") Color(0xFF334155) else Color(0xFFCBD5E1)
        "solaris" -> Color(0xFF4F46E5)
        else -> Color(0xFF4ADE80)
    }
    return when (themeMode) {
        "light" -> ThemePalette(
            bg = if (colorStyle == "titanium") Color(0xFFE2E8F0) else Color(0xFFF1F5F9),
            surface = if (colorStyle == "titanium") Color(0xFFF8FAFC) else Color(0xFFFFFFFF),
            surfaceAlt = if (colorStyle == "titanium") Color(0xFFCBD5E1) else Color(0xFFE2E8F0),
            text = Color(0xFF0F172A),
            accent = accent,
            border = accent.copy(alpha = 0.45f),
            powerAccent = Color(0xFFDC2626),
            playAccent = playAccent
        )""",
            """fun resolvePalette(themeMode: String, colorStyle: String): ThemePalette {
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
        )""",
        ),
        (
            """    // Cores dinâmicas do botão Power (Pulsa mais brilhante quando há Sleep Timer ativo)
    val brightPowerColor = Color(0xFFFF3B3B)
    val activePowerContentColor = if (isSleepTimerActive) {
        lerp(palette.powerAccent, brightPowerColor, powerPulseFraction)
    } else {
        palette.powerAccent
    }
    val activePowerCardColor = if (isSleepTimerActive) {
        lerp(palette.surfaceAlt, brightPowerColor.copy(alpha = 0.28f), powerPulseFraction)
    } else {
        palette.surfaceAlt
    }
    val activePowerBorderColor = if (isSleepTimerActive) {
        lerp(palette.powerAccent.copy(alpha = 0.72f), brightPowerColor, powerPulseFraction)
    } else {
        palette.powerAccent.copy(alpha = 0.72f)
    }""",
            """    // Cores funcionais do perfil Hardware Color (Claro = preenchido | Escuro = traço no ícone)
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
    }""",
        ),
        (
            """                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RemoteButton(
                            modifier = Modifier.weight(1f),
                            cardColor = palette.surfaceAlt,
                            borderColor = palette.playAccent.copy(alpha = 0.75f),
                            accentColor = palette.playAccent,
                            contentColor = palette.playAccent,
                            icon = Icons.Default.PlayArrow,
                            iconSize = 27.dp,
                            shapeRadius = 16,
                            onPressHaptic = ::triggerVibration,
                            onClick = { hidController.sendConsumerKey(HidDescriptor.MEDIA_PLAY_PAUSE) }
                        )
                        RemoteButton(
                            modifier = Modifier.weight(1f),
                            cardColor = palette.surface,
                            borderColor = palette.border,
                            accentColor = palette.accent,
                            contentColor = palette.text,
                            icon = Icons.AutoMirrored.Filled.VolumeOff,
                            iconSize = 26.dp,
                            shapeRadius = 16,
                            onPressHaptic = ::triggerVibration,
                            onClick = { hidController.sendConsumerKey(HidDescriptor.MEDIA_MUTE) }
                        )
                        RemoteButton(
                            modifier = Modifier.weight(1f),
                            cardColor = palette.surface,
                            borderColor = palette.border,
                            accentColor = palette.accent,
                            contentColor = palette.text,
                            icon = Icons.AutoMirrored.Filled.VolumeDown,
                            iconSize = 26.dp,
                            shapeRadius = 16,
                            repeatable = true,
                            onPressHaptic = ::triggerVibration,
                            onClick = { hidController.sendConsumerKey(HidDescriptor.MEDIA_VOL_DOWN) }
                        )
                        RemoteButton(
                            modifier = Modifier.weight(1f),
                            cardColor = palette.surface,
                            borderColor = palette.border,
                            accentColor = palette.accent,
                            contentColor = palette.text,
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
                            cardColor = palette.surface,
                            borderColor = palette.border,
                            accentColor = palette.accent,
                            contentColor = palette.text,
                            icon = Icons.Default.SkipPrevious,
                            iconSize = 26.dp,
                            shapeRadius = 16,
                            onPressHaptic = ::triggerVibration,
                            onClick = { hidController.sendConsumerKey(HidDescriptor.MEDIA_PREV) }
                        )
                        RemoteButton(
                            modifier = Modifier.weight(1f),
                            cardColor = palette.surface,
                            borderColor = palette.border,
                            accentColor = palette.accent,
                            contentColor = palette.text,
                            icon = Icons.Default.FastRewind,
                            iconSize = 26.dp,
                            shapeRadius = 16,
                            repeatable = true,
                            onPressHaptic = ::triggerVibration,
                            onClick = { hidController.sendConsumerKey(HidDescriptor.MEDIA_REWIND) }
                        )
                        RemoteButton(
                            modifier = Modifier.weight(1f),
                            cardColor = palette.surface,
                            borderColor = palette.border,
                            accentColor = palette.accent,
                            contentColor = palette.text,
                            icon = Icons.Default.FastForward,
                            iconSize = 26.dp,
                            shapeRadius = 16,
                            repeatable = true,
                            onPressHaptic = ::triggerVibration,
                            onClick = { hidController.sendConsumerKey(HidDescriptor.MEDIA_FAST_FORWARD) }
                        )
                        RemoteButton(
                            modifier = Modifier.weight(1f),
                            cardColor = palette.surface,
                            borderColor = palette.border,
                            accentColor = palette.accent,
                            contentColor = palette.text,
                            icon = Icons.Default.SkipNext,
                            iconSize = 26.dp,
                            shapeRadius = 16,
                            onPressHaptic = ::triggerVibration,
                            onClick = { hidController.sendConsumerKey(HidDescriptor.MEDIA_NEXT) }
                        )
                    }""",
            """                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    }""",
        ),
        (
            """                        RemoteButton(
                            modifier = Modifier.size(94.dp),
                            cardColor = palette.surface,
                            borderColor = palette.accent,
                            accentColor = palette.accent,
                            contentColor = palette.accent,
                            label = "OK",""",
            """                        RemoteButton(
                            modifier = Modifier.size(94.dp),
                            cardColor = hwCard(hwOk, palette.surface),
                            borderColor = hwBorder(hwOk, palette.accent),
                            accentColor = if (isHardwareStyle) hwOk else palette.accent,
                            contentColor = hwContent(hwOk, palette.accent),
                            label = "OK",""",
        ),
        (
            """                    RemoteButton(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        cardColor = palette.surface,
                        borderColor = palette.border,
                        accentColor = palette.accent,
                        contentColor = palette.text,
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
                        cardColor = palette.surface,
                        borderColor = palette.border,
                        accentColor = palette.accent,
                        contentColor = palette.text,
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
                        cardColor = palette.surface,
                        borderColor = palette.border,
                        accentColor = palette.accent,
                        contentColor = palette.text,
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
                        cardColor = palette.surface,
                        borderColor = palette.border,
                        accentColor = palette.accent,
                        contentColor = palette.text,
                        icon = resolveActionIcon(settings.extraButtonAction),
                        label = resolveActionLabel(settings.extraButtonAction),""",
            """                    RemoteButton(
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
                        label = resolveActionLabel(settings.extraButtonAction),""",
        ),
        (
            """                                val styles = listOf(
                                    Triple("solaris", strings.styleSolaris, Color(0xFF6366F1)) to strings.styleSolarisSub,
                                    Triple("titanium", strings.styleTitanium, Color(0xFF64748B)) to strings.styleTitaniumSub,""",
            """                                val styles = listOf(
                                    Triple("hardware", strings.styleHardware, Color(0xFFEA580C)) to strings.styleHardwareSub,
                                    Triple("solaris", strings.styleSolaris, Color(0xFF6366F1)) to strings.styleSolarisSub,
                                    Triple("titanium", strings.styleTitanium, Color(0xFF64748B)) to strings.styleTitaniumSub,""",
        ),
    ],
)

print("\nTema Hardware Color aplicado com sucesso!")
