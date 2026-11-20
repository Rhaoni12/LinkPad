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


# 1, 4, 5, 7: app/build.gradle.kts
patch_file(
    "app/build.gradle.kts",
    [
        (
            '    compileSdk = 34\n\n    defaultConfig {\n        applicationId = "com.example.bthidremote"\n        minSdk = 28\n        targetSdk = 34\n        versionCode = 4\n        versionName = "1.3.1"\n\n        resourceConfigurations.addAll(listOf("pt", "en", "es", "de", "ja"))',
            '    compileSdk = 36\n\n    defaultConfig {\n        applicationId = "br.com.rmax9k.linkpad"\n        minSdk = 28\n        targetSdk = 36\n        versionCode = 5\n        versionName = "1.0.0-rc1"\n\n        resourceConfigurations.addAll(listOf("pt", "en", "es"))',
        ),
    ],
)

# 2, 3: app/src/main/AndroidManifest.xml
patch_file(
    "app/src/main/AndroidManifest.xml",
    [
        (
            '        android:allowBackup="true"\n        android:icon="@mipmap/ic_launcher"\n        android:roundIcon="@mipmap/ic_launcher_round"\n        android:label="NEXUS PAD"',
            '        android:allowBackup="false"\n        android:icon="@mipmap/ic_launcher"\n        android:roundIcon="@mipmap/ic_launcher_round"\n        android:label="LinkPad"',
        ),
    ],
)

# 2, 5, 6: app/src/main/java/com/example/bthidremote/hid/GoogleTvClient.kt
patch_file(
    "app/src/main/java/com/example/bthidremote/hid/GoogleTvClient.kt",
    [
        (
            "    private fun showToast(msg: String) {\n        mainHandler.post {\n            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()\n        }\n    }",
            '    private fun tr(pt: String, en: String, es: String): String = when (prefs.getString("language", "pt")) {\n        "en" -> en\n        "es" -> es\n        else -> pt\n    }\n\n    private fun showToast(msg: String) {\n        mainHandler.post {\n            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()\n        }\n    }',
        ),
        (
            """    private fun buildSslContextWithKeyManagers(kmf: KeyManagerFactory): SSLContext {
        val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                if (!chain.isNullOrEmpty()) serverPeerCert = chain[0]
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })""",
            """    private fun buildSslContextWithKeyManagers(kmf: KeyManagerFactory): SSLContext {
        val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                if (chain.isNullOrEmpty()) throw java.security.cert.CertificateException("Empty client certificate chain")
            }
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                if (chain.isNullOrEmpty()) throw java.security.cert.CertificateException("Empty server certificate chain")
                val peer = chain[0]
                if (peer.publicKey == null) throw java.security.cert.CertificateException("Invalid server public key")
                serverPeerCert = peer
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })""",
        ),
        (
            '        showToast("PIN e certificado Google TV resetados!")',
            '        showToast(tr("PIN e certificado Google TV resetados!", "Google TV PIN and certificate reset!", "¡PIN y certificado de Google TV restablecidos!"))',
        ),
        (
            '                    showToast("TV indisponível no momento (${host.name}). Verifique se está ligada.")',
            '                    showToast(tr("TV indisponível no momento (${host.name}). Verifique se está ligada.", "TV unavailable right now (${host.name}). Check if it is turned on.", "TV no disponible ahora (${host.name}). Verifique si está encendida."))',
        ),
        (
            '            showToast("Conectado à ${host.name}!")',
            '            showToast(tr("Conectado à ${host.name}!", "Connected to ${host.name}!", "¡Conectado a ${host.name}!"))',
        ),
        (
            '        val model = Build.MODEL ?: "NEXUS PAD"',
            '        val model = Build.MODEL ?: "LinkPad"',
        ),
        (
            '            showToast("Solicitando PIN na tela da ${host.name}...")',
            '            showToast(tr("Solicitando PIN na tela da ${host.name}...", "Requesting PIN on ${host.name} screen...", "Solicitando PIN en la pantalla de ${host.name}..."))',
        ),
        (
            '                write(pbStringField(2, "NEXUS PAD"))',
            '                write(pbStringField(2, "LinkPad"))',
        ),
        (
            '            showToast("Erro ao pedir PIN na TV: ${e.message ?: "Conexão recusada"}")',
            '            showToast(tr("Erro ao pedir PIN na TV: ${e.message ?: "Conexão recusada"}", "Error requesting TV PIN: ${e.message ?: "Connection refused"}", "Error al pedir PIN en la TV: ${e.message ?: "Conexión rechazada"}"))',
        ),
        (
            '                    showToast("O PIN deve ter 6 caracteres.")',
            '                    showToast(tr("O PIN deve ter 6 caracteres.", "PIN must be 6 characters.", "El PIN debe tener 6 caracteres."))',
        ),
        (
            '                        showToast("Pareado, mas a porta 6466 não respondeu.")',
            '                        showToast(tr("Pareado, mas a porta 6466 não respondeu.", "Paired, but port 6466 did not respond.", "Vinculado, pero el puerto 6466 no respondió."))',
        ),
        (
            '                    showToast("PIN incorreto ou expirado na TV.")',
            '                    showToast(tr("PIN incorreto ou expirado na TV.", "Incorrect or expired PIN on TV.", "PIN incorrecto o expirado en la TV."))',
        ),
        (
            '                showToast("Falha ao validar PIN: ${e.message}")',
            '                showToast(tr("Falha ao validar PIN: ${e.message}", "Failed to validate PIN: ${e.message}", "Error al validar el PIN: ${e.message}"))',
        ),
    ],
)

# 2, 5: app/src/main/java/com/example/bthidremote/hid/HidController.kt
patch_file(
    "app/src/main/java/com/example/bthidremote/hid/HidController.kt",
    [
        (
            """    private fun syncKeepAliveService() {
        val isConn = _status.value == ConnectionStatus.CONNECTED
        val timerSec = _sleepTimerRemainingSec.value
        if (isConn || timerSec > 0) {
            val dev = _connectedDeviceName.value ?: "Dispositivo"
            val title = if (isConn) "Conectado a $dev" else "Sleep Timer ativo"
            val text = if (timerSec > 0) {
                val m = timerSec / 60
                val s = timerSec % 60
                "Desligamento programado em %02d:%02d".format(m, s)
            } else {
                "Conexão mantida em segundo plano"
            }
            KeepAliveService.startOrUpdate(appContext, title, text)
        } else {
            KeepAliveService.stop(appContext)
        }
    }""",
            """    private fun syncKeepAliveService() {
        val isConn = _status.value == ConnectionStatus.CONNECTED
        val timerSec = _sleepTimerRemainingSec.value
        if (isConn || timerSec > 0) {
            val lang = prefs.getString("language", "pt") ?: "pt"
            val dev = _connectedDeviceName.value ?: when (lang) {
                "en" -> "Device"
                "es" -> "Dispositivo"
                else -> "Dispositivo"
            }
            val title = if (isConn) {
                when (lang) {
                    "en" -> "Connected to $dev"
                    "es" -> "Conectado a $dev"
                    else -> "Conectado a $dev"
                }
            } else {
                when (lang) {
                    "en" -> "Sleep Timer active"
                    "es" -> "Temporizador activo"
                    else -> "Sleep Timer ativo"
                }
            }
            val text = if (timerSec > 0) {
                val m = timerSec / 60
                val s = timerSec % 60
                when (lang) {
                    "en" -> "Scheduled power-off in %02d:%02d".format(m, s)
                    "es" -> "Apagado programado en %02d:%02d".format(m, s)
                    else -> "Desligamento programado em %02d:%02d".format(m, s)
                }
            } else {
                when (lang) {
                    "en" -> "Connection kept active in background"
                    "es" -> "Conexión mantenida en segundo plano"
                    else -> "Conexão mantida em segundo plano"
                }
            }
            KeepAliveService.startOrUpdate(appContext, title, text)
        } else {
            KeepAliveService.stop(appContext)
        }
    }""",
        ),
        (
            """    private val sdpSettings = BluetoothHidDeviceAppSdpSettings(
        "NEXUS PAD Remote",
        "Bluetooth HID Remote Control, Trackpad & Keyboard",
        "NexusLabs",""",
            """    private val sdpSettings = BluetoothHidDeviceAppSdpSettings(
        "LinkPad Remote",
        "Bluetooth HID Remote Control, Trackpad & Keyboard",
        "LinkPad",""",
        ),
    ],
)

# 2, 5: app/src/main/java/com/example/bthidremote/ui/AppTranslations.kt
patch_file(
    "app/src/main/java/com/example/bthidremote/ui/AppTranslations.kt",
    [
        (
            '            catLanguageSub = "Deutsch, English, Español, 日本語, Português",\n            catGuide = "Operations Manual & Specifications",',
            '            catLanguageSub = "🇺🇸 English, 🇪🇸 Español, 🇧🇷 Português (Brasil)",\n            catGuide = "Operations Manual & Specifications",',
        ),
        (
            '            guideConnBody = "NEXUS PAD operates via official native protocols',
            '            guideConnBody = "LinkPad operates via official native protocols',
        ),
        (
            '            catLanguageSub = "Deutsch, English, Español, 日本語, Português",\n            catGuide = "Manual de Operación y Especificaciones",',
            '            catLanguageSub = "🇺🇸 English, 🇪🇸 Español, 🇧🇷 Português (Brasil)",\n            catGuide = "Manual de Operación y Especificaciones",',
        ),
        (
            '            guideConnBody = "NEXUS PAD opera mediante protocolos nativos estándar',
            '            guideConnBody = "LinkPad opera mediante protocolos nativos estándar',
        ),
        (
            '            catLanguageSub = "Alemão, Espanhol, Inglês, Japonês, Português",',
            '            catLanguageSub = "🇺🇸 English, 🇪🇸 Español, 🇧🇷 Português (Brasil)",',
        ),
        (
            '            guideConnBody = "O NEXUS PAD atua como controle principal ou de emergência',
            '            guideConnBody = "O LinkPad atua como controle principal ou de emergência',
        ),
    ],
)

# 2, 5: app/src/main/java/com/example/bthidremote/ui/RemoteControlScreen.kt
patch_file(
    "app/src/main/java/com/example/bthidremote/ui/RemoteControlScreen.kt",
    [
        (
            """                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "NEXUS",
                                color = palette.accent,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.SansSerif,
                                letterSpacing = 2.sp
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "PAD",
                                color = palette.text,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Light,
                                fontFamily = FontFamily.SansSerif,
                                letterSpacing = 2.sp
                            )
                        }""",
            """                        Row(verticalAlignment = Alignment.CenterVertically) {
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
                        }""",
        ),
        (
            '                            Text(\n                                text = "1 dedo: Clique | 2 dedos: Dir. / Scroll",',
            '                            Text(\n                                text = when (settings.language) {\n                                    "en" -> "1 finger: Click | 2 fingers: Right / Scroll"\n                                    "es" -> "1 dedo: Clic | 2 dedos: Der. / Scroll"\n                                    else -> "1 dedo: Clique | 2 dedos: Dir. / Scroll"\n                                },',
        ),
        (
            """            title = {
                Text("Código PIN da Smart TV", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Digite o código de 6 dígitos exibido na TV (${pairingPinTarget?.name}):",
                        fontSize = 13.sp,
                        color = palette.text.copy(alpha = 0.85f)
                    )""",
            """            title = {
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
                    )""",
        ),
        (
            '                    Text("Parear TV", color = Color.White, fontWeight = FontWeight.Bold)',
            '                    Text(\n                        when (settings.language) {\n                            "en" -> "Pair TV"\n                            "es" -> "Vincular TV"\n                            else -> "Parear TV"\n                        },\n                        color = Color.White,\n                        fontWeight = FontWeight.Bold\n                    )',
        ),
        (
            """                        val langs = listOf(
                            "de" to "Deutsch (Alemão)",
                            "en" to "English (Inglês)",
                            "es" to "Español (Espanhol)",
                            "ja" to "日本語 (Japonês)",
                            "pt" to "Português (Brasil)"
                        ).sortedBy { it.second.lowercase() }""",
            """                        val langs = listOf(
                            "en" to "🇺🇸 English",
                            "es" to "🇪🇸 Español",
                            "pt" to "🇧🇷 Português (Brasil)"
                        )""",
        ),
    ],
)

print("\nPatch aplicado com sucesso!")
