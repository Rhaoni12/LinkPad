package com.example.bthidremote.hid

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.widget.Toast
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.text.Normalizer
import java.util.Date
import java.util.concurrent.Executors
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import javax.security.auth.x500.X500Principal

data class GoogleTvHost(
    val name: String,
    val ip: String,
    val port: Int = 6466
)

class GoogleTvClient(
    private val context: Context,
    private val onHostsUpdated: (List<GoogleTvHost>) -> Unit,
    private val onPinRequired: (GoogleTvHost) -> Unit,
    private val onConnected: (GoogleTvHost) -> Unit,
    private val onDisconnected: (String?) -> Unit
) {
    companion object {
        private const val KEYSTORE_FILE = "gtv_cert_v2.p12"
        private const val KEYSTORE_PASS = "nexuspad_secret"
        private const val KEY_ALIAS = "nexuspad_gtv_alias"

        const val KEYCODE_HOME = 3
        const val KEYCODE_BACK = 4
        const val KEYCODE_0 = 7
        const val KEYCODE_DPAD_UP = 19
        const val KEYCODE_DPAD_DOWN = 20
        const val KEYCODE_DPAD_LEFT = 21
        const val KEYCODE_DPAD_RIGHT = 22
        const val KEYCODE_DPAD_CENTER = 23
        const val KEYCODE_VOLUME_UP = 24
        const val KEYCODE_VOLUME_DOWN = 25
        const val KEYCODE_POWER = 26
        const val KEYCODE_A = 29
        const val KEYCODE_COMMA = 55
        const val KEYCODE_PERIOD = 56
        const val KEYCODE_SPACE = 62
        const val KEYCODE_ENTER = 66
        const val KEYCODE_DEL = 67
        const val KEYCODE_GRAVE = 68
        const val KEYCODE_MINUS = 69
        const val KEYCODE_EQUALS = 70
        const val KEYCODE_LEFT_BRACKET = 71
        const val KEYCODE_RIGHT_BRACKET = 72
        const val KEYCODE_BACKSLASH = 73
        const val KEYCODE_SEMICOLON = 74
        const val KEYCODE_APOSTROPHE = 75
        const val KEYCODE_SLASH = 76
        const val KEYCODE_AT = 77
        const val KEYCODE_PLUS = 81
        const val KEYCODE_MENU = 82
        const val KEYCODE_SEARCH = 84
        const val KEYCODE_MEDIA_PLAY_PAUSE = 85
        const val KEYCODE_MEDIA_NEXT = 87
        const val KEYCODE_MEDIA_PREVIOUS = 88
        const val KEYCODE_MEDIA_REWIND = 89
        const val KEYCODE_MEDIA_FAST_FORWARD = 90
        const val KEYCODE_VOLUME_MUTE = 164
        const val KEYCODE_APP_SWITCH = 187
        const val KEYCODE_SLEEP = 223
    }

    private val prefs = context.getSharedPreferences("bt_hid_prefs", Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sendExecutor = Executors.newSingleThreadExecutor()
    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private val discoveredMap = mutableMapOf<String, GoogleTvHost>()

    private var pairingSocket: SSLSocket? = null
    private var pairingOut: OutputStream? = null
    private var pairingIn: InputStream? = null
    private var serverPeerCert: X509Certificate? = null
    private var pendingPairHost: GoogleTvHost? = null

    private var remoteSocket: SSLSocket? = null
    private var remoteOut: OutputStream? = null
    private var remoteIn: InputStream? = null
    @Volatile
    var isConnected: Boolean = false
        private set

    private var sslContextCache: SSLContext? = null
    private var clientCert: X509Certificate? = null

    private fun tr(pt: String, en: String, es: String): String = when (prefs.getString("language", "pt")) {
        "en" -> en
        "es" -> es
        else -> pt
    }

    private fun showToast(msg: String) {
        mainHandler.post {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    @Synchronized
    private fun getOrCreateSslContext(): SSLContext {
        sslContextCache?.let { return it }

        val file = context.getFileStreamPath(KEYSTORE_FILE)
        if (file.exists()) {
            try {
                val ks = KeyStore.getInstance("PKCS12")
                file.inputStream().use { ks.load(it, KEYSTORE_PASS.toCharArray()) }
                clientCert = ks.getCertificate(KEY_ALIAS) as? X509Certificate
                if (clientCert != null) {
                    val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
                    kmf.init(ks, KEYSTORE_PASS.toCharArray())
                    val ctx = buildSslContextWithKeyManagers(kmf)
                    sslContextCache = ctx
                    return ctx
                }
            } catch (_: Exception) {}
        }

        try {
            val aks = KeyStore.getInstance("AndroidKeyStore")
            aks.load(null)
            if (!aks.containsAlias(KEY_ALIAS)) {
                val kpg = KeyPairGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_RSA,
                    "AndroidKeyStore"
                )
                val now = System.currentTimeMillis()
                val spec = KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY or KeyProperties.PURPOSE_DECRYPT or KeyProperties.PURPOSE_ENCRYPT
                )
                    .setKeySize(2048)
                    .setCertificateSubject(X500Principal("CN=androidtvremote, O=Google, C=US"))
                    .setCertificateSerialNumber(BigInteger.valueOf(now))
                    .setCertificateNotBefore(Date(now - 86400000L))
                    .setCertificateNotAfter(Date(now + 10L * 365 * 86400000L))
                    .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA1, KeyProperties.DIGEST_NONE)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1, KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
                kpg.initialize(spec)
                kpg.generateKeyPair()
            }
            clientCert = aks.getCertificate(KEY_ALIAS) as? X509Certificate
            if (clientCert != null) {
                val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
                kmf.init(aks, null)
                val ctx = buildSslContextWithKeyManagers(kmf)
                sslContextCache = ctx
                return ctx
            }
        } catch (_: Exception) {}

        val ks = KeyStore.getInstance("PKCS12")
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048, SecureRandom())
        val keyPair = kpg.generateKeyPair()
        val now = System.currentTimeMillis()
        val subject = X500Name("CN=androidtvremote, O=Google, C=US")
        val certBuilder = JcaX509v3CertificateBuilder(
            subject,
            BigInteger.valueOf(now),
            Date(now - 86400000L),
            Date(now + 10L * 365 * 86400000L),
            subject,
            keyPair.public
        )
        val signer = JcaContentSignerBuilder("SHA256WithRSAEncryption")
            .setProvider(BouncyCastleProvider())
            .build(keyPair.private)
        val cert = JcaX509CertificateConverter()
            .setProvider(BouncyCastleProvider())
            .getCertificate(certBuilder.build(signer))

        ks.load(null, null)
        ks.setKeyEntry(KEY_ALIAS, keyPair.private, KEYSTORE_PASS.toCharArray(), arrayOf<Certificate>(cert))
        context.openFileOutput(KEYSTORE_FILE, Context.MODE_PRIVATE).use {
            ks.store(it, KEYSTORE_PASS.toCharArray())
        }
        clientCert = ks.getCertificate(KEY_ALIAS) as? X509Certificate
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(ks, KEYSTORE_PASS.toCharArray())
        val ctx = buildSslContextWithKeyManagers(kmf)
        sslContextCache = ctx
        return ctx
    }

    private fun buildSslContextWithKeyManagers(kmf: KeyManagerFactory): SSLContext {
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
        })
        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(kmf.keyManagers, trustAll, SecureRandom())
        return sslContext
    }

    fun isHostAlreadyPaired(ip: String, name: String? = null): Boolean {
        val set = prefs.getStringSet("paired_gtv_ips", emptySet()) ?: emptySet()
        if (set.contains(ip)) return true
        if (!name.isNullOrBlank() && set.contains("NAME:$name")) return true
        return false
    }

    fun markHostPaired(host: GoogleTvHost, paired: Boolean) {
        val current = (prefs.getStringSet("paired_gtv_ips", emptySet()) ?: emptySet()).toMutableSet()
        if (paired) {
            current.add(host.ip)
            current.add("NAME:${host.name}")
        } else {
            current.remove(host.ip)
            current.remove("NAME:${host.name}")
        }
        prefs.edit().putStringSet("paired_gtv_ips", current).apply()
    }

    @Synchronized
    fun resetPairingCredentials() {
        disconnect()
        prefs.edit().remove("paired_gtv_ips").apply()
        try {
            val aks = KeyStore.getInstance("AndroidKeyStore")
            aks.load(null)
            if (aks.containsAlias(KEY_ALIAS)) {
                aks.deleteEntry(KEY_ALIAS)
            }
        } catch (_: Exception) {}
        try {
            val file = context.getFileStreamPath(KEYSTORE_FILE)
            if (file.exists()) file.delete()
        } catch (_: Exception) {}
        sslContextCache = null
        clientCert = null
        showToast(tr("PIN e certificado Google TV resetados!", "Google TV PIN and certificate reset!", "¡PIN y certificado de Google TV restablecidos!"))
    }

    fun startDiscovery() {
        stopDiscovery()
        val mgr = nsdManager ?: return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String?) {}
            override fun onServiceFound(service: NsdServiceInfo?) {
                if (service == null) return
                try {
                    mgr.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {}
                        override fun onServiceResolved(resolved: NsdServiceInfo?) {
                            val hostAddr = resolved?.host?.hostAddress ?: return
                            val rawName = resolved.serviceName ?: "Smart TV"
                            val cleanName = rawName.replace("\\032", " ").trim()
                            val host = GoogleTvHost(cleanName, hostAddr, 6466)
                            synchronized(discoveredMap) {
                                discoveredMap[hostAddr] = host
                                onHostsUpdated(discoveredMap.values.toList())
                            }
                        }
                    })
                } catch (_: Exception) {}
            }
            override fun onServiceLost(service: NsdServiceInfo?) {}
            override fun onDiscoveryStopped(serviceType: String?) {}
            override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {}
        }
        discoveryListener = listener
        try {
            mgr.discoverServices("_androidtvremote2._tcp.", NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {}
    }

    fun stopDiscovery() {
        val listener = discoveryListener ?: return
        discoveryListener = null
        try {
            nsdManager?.stopServiceDiscovery(listener)
        } catch (_: Exception) {}
    }

    fun connectOrPair(host: GoogleTvHost, forcePair: Boolean = false) {
        Thread {
            disconnect()
            if (!forcePair && isHostAlreadyPaired(host.ip, host.name)) {
                var authRejected = false
                for (attempt in 1..3) {
                    val result = tryConnectRemotePort(host)
                    if (result == ConnectResult.SUCCESS) return@Thread
                    if (result == ConnectResult.AUTH_REJECTED) {
                        authRejected = true
                        break
                    }
                    try { Thread.sleep(750) } catch (_: Exception) {}
                }
                if (!authRejected) {
                    showToast(tr("TV indisponível no momento (${host.name}). Verifique se está ligada.", "TV unavailable right now (${host.name}). Check if it is turned on.", "TV no disponible ahora (${host.name}). Verifique si está encendida."))
                    onDisconnected("TV offline ou reiniciando")
                    return@Thread
                }
            }
            startPairingSession(host)
        }.start()
    }

    private enum class ConnectResult {
        SUCCESS,
        AUTH_REJECTED,
        NETWORK_ERROR
    }

    private fun createTlsSocket(ip: String, port: Int, timeoutMs: Int): SSLSocket {
        val sslContext = getOrCreateSslContext()
        val sock = sslContext.socketFactory.createSocket() as SSLSocket
        sock.connect(InetSocketAddress(ip, port), timeoutMs)
        sock.soTimeout = timeoutMs
        sock.enabledProtocols = sock.supportedProtocols.filter {
            it == "TLSv1.2" || it == "TLSv1.3"
        }.toTypedArray()
        sock.startHandshake()
        return sock
    }

    private fun tryConnectRemotePort(host: GoogleTvHost): ConnectResult {
        var sock: SSLSocket? = null
        return try {
            sock = createTlsSocket(host.ip, 6466, 3800)
            val input = sock.inputStream
            val output = sock.outputStream

            val firstMsg = readFramedMessage(input) ?: run {
                sock.close()
                return ConnectResult.AUTH_REJECTED
            }
            handleIncomingRemoteMessage(firstMsg, output)

            sock.soTimeout = 0
            remoteSocket = sock
            remoteIn = input
            remoteOut = output
            isConnected = true
            markHostPaired(host, true)
            onConnected(host)
            showToast(tr("Conectado à ${host.name}!", "Connected to ${host.name}!", "¡Conectado a ${host.name}!"))

            Thread { listenRemoteLoop(input, output) }.start()
            ConnectResult.SUCCESS
        } catch (e: SSLHandshakeException) {
            try { sock?.close() } catch (_: Exception) {}
            ConnectResult.AUTH_REJECTED
        } catch (e: Exception) {
            try { sock?.close() } catch (_: Exception) {}
            val msg = e.message?.lowercase() ?: ""
            if (msg.contains("cert") || msg.contains("handshake") || msg.contains("alert")) {
                ConnectResult.AUTH_REJECTED
            } else {
                ConnectResult.NETWORK_ERROR
            }
        }
    }

    private fun listenRemoteLoop(input: InputStream, output: OutputStream) {
        try {
            while (isConnected) {
                val msg = readFramedMessage(input) ?: break
                handleIncomingRemoteMessage(msg, output)
            }
        } catch (_: Exception) {
        } finally {
            if (isConnected) {
                isConnected = false
                onDisconnected(null)
            }
        }
    }

    private fun handleIncomingRemoteMessage(msg: ByteArray, output: OutputStream) {
        if (msg.isEmpty()) return
        when (msg[0].toInt() and 0xFF) {
            0x0A -> {
                sendRemoteConfigureResponse(output)
            }
            0x12 -> {
                val setActiveSub = pbVarintField(1, 622)
                writeFramedMessage(output, pbBytesField(2, setActiveSub))
            }
            0x42 -> {
                val subLen = msg.getOrNull(1)?.toInt()?.and(0xFF) ?: 0
                if (subLen > 0 && msg.size >= 2 + subLen) {
                    val pingPayload = msg.copyOfRange(2, 2 + subLen)
                    val val1 = extractFirstVarintField(pingPayload)
                    writeFramedMessage(output, pbBytesField(9, pbVarintField(1, val1)))
                } else {
                    writeFramedMessage(output, pbBytesField(9, pbVarintField(1, 0)))
                }
            }
        }
    }

    private fun extractFirstVarintField(bytes: ByteArray): Int {
        if (bytes.size < 2 || bytes[0] != 0x08.toByte()) return 0
        var result = 0
        var shift = 0
        var idx = 1
        while (idx < bytes.size) {
            val b = bytes[idx].toInt() and 0xFF
            result = result or ((b and 0x7F) shl shift)
            if ((b and 0x80) == 0) break
            shift += 7
            idx++
        }
        return result
    }

    private fun sendRemoteConfigureResponse(output: OutputStream) {
        val model = Build.MODEL ?: "LinkPad"
        val vendor = Build.MANUFACTURER ?: "Android"
        val devInfo = ByteArrayOutputStream().apply {
            write(pbStringField(1, model))
            write(pbStringField(2, vendor))
            write(pbVarintField(3, 1))
            write(pbStringField(4, "1"))
            write(pbStringField(5, "com.google.android.tv.remote"))
            write(pbStringField(6, "1.0.0"))
        }.toByteArray()

        val configMsg = ByteArrayOutputStream().apply {
            write(pbVarintField(1, 622))
            write(pbBytesField(2, devInfo))
        }.toByteArray()

        writeFramedMessage(output, pbBytesField(1, configMsg))
    }

    private fun startPairingSession(host: GoogleTvHost) {
        try {
            closePairingSocket()
            pendingPairHost = host
            showToast(tr("Solicitando PIN na tela da ${host.name}...", "Requesting PIN on ${host.name} screen...", "Solicitando PIN en la pantalla de ${host.name}..."))

            val sock = createTlsSocket(host.ip, 6467, 8000)
            val input = sock.inputStream
            val output = sock.outputStream
            pairingSocket = sock
            pairingIn = input
            pairingOut = output

            val pairReqSub = ByteArrayOutputStream().apply {
                write(pbStringField(1, "androidtvremote2"))
                write(pbStringField(2, "LinkPad"))
            }.toByteArray()
            val msg1 = ByteArrayOutputStream().apply {
                write(pbVarintField(1, 2))
                write(pbVarintField(2, 200))
                write(pbBytesField(10, pairReqSub))
            }.toByteArray()
            writeFramedMessage(output, msg1)
            readFramedMessage(input) ?: throw Exception("Sem Ack de PairingRequest")

            val encodingSub = ByteArrayOutputStream().apply {
                write(pbVarintField(1, 3))
                write(pbVarintField(2, 6))
            }.toByteArray()
            val optionSub = ByteArrayOutputStream().apply {
                write(pbBytesField(1, encodingSub))
                write(pbVarintField(3, 1))
            }.toByteArray()
            val msg2 = ByteArrayOutputStream().apply {
                write(pbVarintField(1, 2))
                write(pbVarintField(2, 200))
                write(pbBytesField(20, optionSub))
            }.toByteArray()
            writeFramedMessage(output, msg2)
            readFramedMessage(input) ?: throw Exception("Sem Ack de PairingOption")

            val configSub = ByteArrayOutputStream().apply {
                write(pbBytesField(1, encodingSub))
                write(pbVarintField(2, 1))
            }.toByteArray()
            val msg3 = ByteArrayOutputStream().apply {
                write(pbVarintField(1, 2))
                write(pbVarintField(2, 200))
                write(pbBytesField(30, configSub))
            }.toByteArray()
            writeFramedMessage(output, msg3)
            readFramedMessage(input) ?: throw Exception("Sem Ack de PairingConfig")

            onPinRequired(host)
        } catch (e: Exception) {
            closePairingSocket()
            showToast(tr("Erro ao pedir PIN na TV: ${e.message ?: "Conexão recusada"}", "Error requesting TV PIN: ${e.message ?: "Connection refused"}", "Error al pedir PIN en la TV: ${e.message ?: "Conexión rechazada"}"))
            onDisconnected("Falha ao abrir pareamento na porta 6467.")
        }
    }

    fun submitPairingPin(pinCode: String) {
        val cleanPin = pinCode.trim().uppercase()
        val host = pendingPairHost ?: return
        val output = pairingOut ?: return
        val input = pairingIn ?: return

        Thread {
            try {
                if (cleanPin.length != 6) {
                    showToast(tr("O PIN deve ter 6 caracteres.", "PIN must be 6 characters.", "El PIN debe tener 6 caracteres."))
                    return@Thread
                }
                val clientPublic = (clientCert?.publicKey as? RSAPublicKey) ?: return@Thread
                val serverPublic = (serverPeerCert?.publicKey as? RSAPublicKey) ?: return@Thread

                val pinBytes = hexStringToByteArray(cleanPin)
                val nonce = pinBytes.copyOfRange(1, 3)

                var clientMod = clientPublic.modulus.toByteArray()
                if (clientMod.size > 1 && clientMod[0] == 0.toByte()) {
                    clientMod = clientMod.copyOfRange(1, clientMod.size)
                }
                var clientExp = clientPublic.publicExponent.toByteArray()
                if (clientExp.size > 1 && clientExp[0] == 0.toByte()) {
                    clientExp = clientExp.copyOfRange(1, clientExp.size)
                }

                var serverMod = serverPublic.modulus.toByteArray()
                if (serverMod.size > 1 && serverMod[0] == 0.toByte()) {
                    serverMod = serverMod.copyOfRange(1, serverMod.size)
                }
                var serverExp = serverPublic.publicExponent.toByteArray()
                if (serverExp.size > 1 && serverExp[0] == 0.toByte()) {
                    serverExp = serverExp.copyOfRange(1, serverExp.size)
                }

                val digest = MessageDigest.getInstance("SHA-256")
                digest.update(clientMod)
                digest.update(clientExp)
                digest.update(serverMod)
                digest.update(serverExp)
                digest.update(nonce)
                val hash = digest.digest()

                val secretSub = pbBytesField(1, hash)
                val msg4 = ByteArrayOutputStream().apply {
                    write(pbVarintField(1, 2))
                    write(pbVarintField(2, 200))
                    write(pbBytesField(40, secretSub))
                }.toByteArray()

                writeFramedMessage(output, msg4)
                val ack = readFramedMessage(input)
                closePairingSocket()

                if (ack != null) {
                    markHostPaired(host, true)
                    Thread.sleep(400)
                    if (tryConnectRemotePort(host) != ConnectResult.SUCCESS) {
                        showToast(tr("Pareado, mas a porta 6466 não respondeu.", "Paired, but port 6466 did not respond.", "Vinculado, pero el puerto 6466 no respondió."))
                        onDisconnected("Erro na porta 6466.")
                    }
                } else {
                    showToast(tr("PIN incorreto ou expirado na TV.", "Incorrect or expired PIN on TV.", "PIN incorrecto o expirado en la TV."))
                    onDisconnected("PIN incorreto.")
                }
            } catch (e: Exception) {
                closePairingSocket()
                showToast(tr("Falha ao validar PIN: ${e.message}", "Failed to validate PIN: ${e.message}", "Error al validar el PIN: ${e.message}"))
                onDisconnected("Erro ao validar PIN.")
            }
        }.start()
    }

    fun sendKeyPress(keyCode: Int, longPress: Boolean = false) {
        val out = remoteOut ?: return
        if (!isConnected) return
        sendExecutor.execute {
            try {
                if (longPress) {
                    sendKeyInjectPacket(out, keyCode, direction = 1)
                    Thread.sleep(550)
                    sendKeyInjectPacket(out, keyCode, direction = 2)
                } else {
                    sendKeyInjectPacket(out, keyCode, direction = 1)
                    Thread.sleep(22)
                    sendKeyInjectPacket(out, keyCode, direction = 2)
                }
            } catch (_: Exception) {}
        }
    }

    fun sendTextSequential(text: String) {
        val out = remoteOut ?: return
        if (!isConnected || text.isEmpty()) return
        sendExecutor.execute {
            try {
                val normalized = Normalizer.normalize(text, Normalizer.Form.NFD)
                    .replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
                for (ch in normalized) {
                    val code = mapCharToAndroidKeyCode(ch.lowercaseChar())
                    if (code != null) {
                        sendKeyInjectPacket(out, code, direction = 1)
                        Thread.sleep(20)
                        sendKeyInjectPacket(out, code, direction = 2)
                        Thread.sleep(32)
                    }
                }
            } catch (_: Exception) {}
        }
    }

    private fun mapCharToAndroidKeyCode(ch: Char): Int? {
        return when (ch) {
            in 'a'..'z' -> KEYCODE_A + (ch - 'a')
            in '0'..'9' -> KEYCODE_0 + (ch - '0')
            ' ' -> KEYCODE_SPACE
            '\n' -> KEYCODE_ENTER
            '.' -> KEYCODE_PERIOD
            ',' -> KEYCODE_COMMA
            '-', '_' -> KEYCODE_MINUS
            '=' -> KEYCODE_EQUALS
            '+' -> KEYCODE_PLUS
            '/' -> KEYCODE_SLASH
            '\\' -> KEYCODE_BACKSLASH
            '@' -> KEYCODE_AT
            ';', ':' -> KEYCODE_SEMICOLON
            '\'', '"' -> KEYCODE_APOSTROPHE
            '[' -> KEYCODE_LEFT_BRACKET
            ']' -> KEYCODE_RIGHT_BRACKET
            '`' -> KEYCODE_GRAVE
            else -> null
        }
    }

    private fun sendKeyInjectPacket(output: OutputStream, keyCode: Int, direction: Int) {
        val keyInjectSub = ByteArrayOutputStream().apply {
            write(pbVarintField(1, keyCode))
            write(pbVarintField(2, direction))
        }.toByteArray()
        writeFramedMessage(output, pbBytesField(10, keyInjectSub))
    }

    fun disconnect() {
        isConnected = false
        closePairingSocket()
        try { remoteSocket?.close() } catch (_: Exception) {}
        remoteSocket = null
        remoteIn = null
        remoteOut = null
    }

    private fun closePairingSocket() {
        try { pairingSocket?.close() } catch (_: Exception) {}
        pairingSocket = null
        pairingIn = null
        pairingOut = null
    }

    @Synchronized
    private fun writeFramedMessage(output: OutputStream, payload: ByteArray) {
        output.write(encodeVarint(payload.size))
        output.write(payload)
        output.flush()
    }

    private fun readFramedMessage(input: InputStream): ByteArray? {
        var length = 0
        var shift = 0
        while (true) {
            val b = input.read()
            if (b == -1) return null
            length = length or ((b and 0x7F) shl shift)
            if ((b and 0x80) == 0) break
            shift += 7
            if (shift > 28) return null
        }
        if (length <= 0 || length > 65536) return ByteArray(0)
        val buf = ByteArray(length)
        var readTotal = 0
        while (readTotal < length) {
            val r = input.read(buf, readTotal, length - readTotal)
            if (r == -1) return null
            readTotal += r
        }
        return buf
    }

    private fun encodeVarint(value: Int): ByteArray {
        val out = ByteArrayOutputStream()
        var v = value
        while ((v and 0x7F.inv()) != 0) {
            out.write((v and 0x7F) or 0x80)
            v = v ushr 7
        }
        out.write(v and 0x7F)
        return out.toByteArray()
    }

    private fun pbVarintField(fieldNumber: Int, value: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(encodeVarint((fieldNumber shl 3) or 0))
        out.write(encodeVarint(value))
        return out.toByteArray()
    }

    private fun pbBytesField(fieldNumber: Int, bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(encodeVarint((fieldNumber shl 3) or 2))
        out.write(encodeVarint(bytes.size))
        out.write(bytes)
        return out.toByteArray()
    }

    private fun pbStringField(fieldNumber: Int, text: String): ByteArray {
        return pbBytesField(fieldNumber, text.toByteArray(Charsets.UTF_8))
    }

    private fun hexStringToByteArray(hex: String): ByteArray {
        val len = hex.length
        val data = ByteArray(len / 2)
        var i = 0
        while (i < len) {
            val high = Character.digit(hex[i], 16)
            val low = Character.digit(hex[i + 1], 16)
            data[i / 2] = ((high shl 4) + low).toByte()
            i += 2
        }
        return data
    }
}
