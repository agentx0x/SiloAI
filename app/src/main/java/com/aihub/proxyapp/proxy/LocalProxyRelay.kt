package com.aihub.proxyapp.proxy

import android.util.Base64
import com.aihub.proxyapp.model.ProxyConfig
import com.aihub.proxyapp.model.ProxyProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

class LocalProxyRelay {

    private data class NodeHealth(
        var consecutiveFailures: Int = 0,
        var cooldownUntilMs: Long = 0L,
    )

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var upstreamNodes: List<ProxyConfig> = emptyList()

    /**
     * Optional host-suffix -> upstream node list (empty list means direct connection).
     * Enables dual-proxy routing in Split View when two panes use different AI domains.
     */
    @Volatile
    private var hostRouteTable: Map<String, List<ProxyConfig>> = emptyMap()

    @Volatile
    private var pinnedStartIndex: Int = 0

    @Volatile
    private var activeNodeName: String? = null

    @Volatile
    private var relayScope: CoroutineScope? = null

    private val nodeHealthMap = ConcurrentHashMap<String, NodeHealth>()

    private val activeSockets: MutableSet<Socket> =
        Collections.newSetFromMap(ConcurrentHashMap<Socket, Boolean>())

    val localPort: Int
        get() = serverSocket?.localPort ?: -1

    val isRunning: Boolean
        get() = serverSocket?.let { !it.isClosed } == true

    val currentActiveNodeName: String?
        get() = activeNodeName

    @Synchronized
    fun start(config: ProxyConfig): Int {
        return startPool(listOf(config), accountKey = null)
    }

    @Synchronized
    fun startPool(nodes: List<ProxyConfig>, accountKey: String? = null): Int {
        require(nodes.isNotEmpty()) { "Upstream proxy list cannot be empty." }
        hostRouteTable = emptyMap()
        upstreamNodes = nodes
        pinnedStartIndex = if (!accountKey.isNullOrBlank() && nodes.size > 1) {
            abs(accountKey.hashCode()) % nodes.size
        } else {
            0
        }
        activeNodeName = nodes[pinnedStartIndex].name
        nodeHealthMap.clear()
        return ensureServerStarted()
    }

    @Synchronized
    fun startHostRoutes(
        defaultNodes: List<ProxyConfig>,
        routes: Map<String, List<ProxyConfig>>,
    ): Int {
        upstreamNodes = defaultNodes
        hostRouteTable = routes.mapKeys { it.key.lowercase().trimStart('.') }
        pinnedStartIndex = 0
        activeNodeName = defaultNodes.firstOrNull()?.name
        nodeHealthMap.clear()
        return ensureServerStarted()
    }

    private fun ensureServerStarted(): Int {
        val existing = serverSocket
        if (existing != null && !existing.isClosed) {
            return existing.localPort
        }

        val loopback = InetAddress.getByName("127.0.0.1")
        val server = ServerSocket(0, 128, loopback)
        serverSocket = server

        @OptIn(ExperimentalCoroutinesApi::class)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(256))
        relayScope = scope

        scope.launch {
            while (isActive && !server.isClosed) {
                val clientSocket = try {
                    server.accept()
                } catch (_: Throwable) {
                    break
                }
                activeSockets.add(clientSocket)
                launch {
                    handleClient(clientSocket)
                }
            }
        }

        return server.localPort
    }

    @Synchronized
    fun stop() {
        upstreamNodes = emptyList()
        hostRouteTable = emptyMap()
        activeNodeName = null
        nodeHealthMap.clear()
        try {
            serverSocket?.close()
        } catch (_: Throwable) {
        }
        serverSocket = null

        val socketsSnapshot = activeSockets.toList()
        activeSockets.clear()
        socketsSnapshot.forEach { socket ->
            closeQuietly(socket)
        }

        relayScope?.cancel()
        relayScope = null
    }

    private fun resolveNodesForHost(targetHost: String): List<ProxyConfig> {
        val table = hostRouteTable
        if (table.isNotEmpty()) {
            val hostLower = targetHost.lowercase()
            table.entries.firstOrNull { (suffix, _) ->
                hostLower == suffix || hostLower.endsWith(".$suffix")
            }?.let { return it.value }
        }
        return upstreamNodes
    }

    private fun orderedCandidateNodes(nodes: List<ProxyConfig>): List<ProxyConfig> {
        if (nodes.isEmpty()) return emptyList()
        if (nodes.size == 1) return nodes

        val start = pinnedStartIndex % nodes.size
        val rotated = List(nodes.size) { offset ->
            nodes[(start + offset) % nodes.size]
        }
        val now = System.currentTimeMillis()
        val healthy = rotated.filter { node ->
            val health = nodeHealthMap[node.id]
            health == null || health.cooldownUntilMs <= now
        }
        return healthy.ifEmpty { rotated }
    }

    private fun recordSuccess(node: ProxyConfig) {
        activeNodeName = node.name
        nodeHealthMap[node.id] = NodeHealth(consecutiveFailures = 0, cooldownUntilMs = 0L)
    }

    private fun recordFailure(node: ProxyConfig) {
        val health = nodeHealthMap.getOrPut(node.id) { NodeHealth() }
        synchronized(health) {
            health.consecutiveFailures += 1
            if (health.consecutiveFailures >= POOL_FAIL_THRESHOLD) {
                health.cooldownUntilMs = System.currentTimeMillis() + POOL_COOLDOWN_MS
                health.consecutiveFailures = 0
            }
        }
    }

    private suspend fun handleClient(clientSocket: Socket) {
        var upstreamSocket: Socket? = null
        try {
            clientSocket.tcpNoDelay = true
            clientSocket.soTimeout = READ_TIMEOUT_MS
            val clientIn = clientSocket.getInputStream()
            val headerData = readHttpHeaderBlock(clientIn) ?: return
            val parsedRequest = parseRequestLine(headerData.headerBytes) ?: return

            val targetNodes = resolveNodesForHost(parsedRequest.targetHost)

            // Direct connection route (used by host-based Split View when one pane is Direct)
            if (targetNodes.isEmpty()) {
                val directSocket = Socket()
                try {
                    directSocket.tcpNoDelay = true
                    directSocket.connect(
                        InetSocketAddress(parsedRequest.targetHost, parsedRequest.targetPort),
                        CONNECT_TIMEOUT_MS,
                    )
                    directSocket.soTimeout = 0
                    clientSocket.soTimeout = 0
                    upstreamSocket = directSocket
                    activeSockets.add(directSocket)

                    val upstreamOut = directSocket.getOutputStream()
                    val clientOut = clientSocket.getOutputStream()
                    if (parsedRequest.isConnect) {
                        clientOut.write(
                            "HTTP/1.1 200 Connection Established\r\n\r\n"
                                .toByteArray(StandardCharsets.ISO_8859_1)
                        )
                        clientOut.flush()
                        if (headerData.trailingBytes.isNotEmpty()) {
                            upstreamOut.write(headerData.trailingBytes)
                            upstreamOut.flush()
                        }
                    } else {
                        upstreamOut.write(rewriteHttpForDirectOrigin(headerData.headerBytes, parsedRequest))
                        if (headerData.trailingBytes.isNotEmpty()) {
                            upstreamOut.write(headerData.trailingBytes)
                        }
                        upstreamOut.flush()
                    }
                    pipeBidirectional(clientSocket, clientIn, clientOut, directSocket, directSocket.getInputStream(), upstreamOut)
                } catch (t: Throwable) {
                    closeQuietly(directSocket)
                    sendBadGateway(clientSocket, t.message ?: "Direct connection failed")
                }
                return
            }

            val candidates = orderedCandidateNodes(targetNodes)
            var selectedNode: ProxyConfig? = null
            var preReadConnectResponse: HeaderBlock? = null
            var lastError: Throwable? = null

            for (node in candidates) {
                val timeoutMs = if (candidates.size > 1) POOL_FAILOVER_CONNECT_TIMEOUT_MS else CONNECT_TIMEOUT_MS
                val socketAttempt = Socket()
                try {
                    socketAttempt.tcpNoDelay = true
                    socketAttempt.connect(InetSocketAddress(node.host, node.port), timeoutMs)
                    socketAttempt.soTimeout = READ_TIMEOUT_MS

                    if (node.protocol == ProxyProtocol.SOCKS5) {
                        performSocks5Connect(
                            socket = socketAttempt,
                            config = node,
                            targetHost = parsedRequest.targetHost,
                            targetPort = parsedRequest.targetPort,
                        )
                    } else if (parsedRequest.isConnect && candidates.size > 1) {
                        // Validate HTTP CONNECT status so 407/5xx triggers failover to next node
                        val out = socketAttempt.getOutputStream()
                        out.write(rewriteHttpProxyHeaders(headerData.headerBytes, node))
                        out.flush()
                        val respBlock = readHttpHeaderBlock(socketAttempt.getInputStream())
                            ?: throw IOException("Upstream proxy closed connection during CONNECT")
                        val statusCode = parseHttpStatusCode(respBlock.headerBytes)
                        if (statusCode !in 200..299) {
                            throw IOException("Upstream proxy rejected CONNECT (HTTP $statusCode)")
                        }
                        preReadConnectResponse = respBlock
                    }

                    upstreamSocket = socketAttempt
                    activeSockets.add(socketAttempt)
                    selectedNode = node
                    recordSuccess(node)
                    break
                } catch (t: Throwable) {
                    lastError = t
                    closeQuietly(socketAttempt)
                    recordFailure(node)
                }
            }

            val upstream = upstreamSocket ?: run {
                sendBadGateway(clientSocket, lastError?.message ?: "All upstream proxy nodes failed")
                return
            }
            val activeConfig = selectedNode ?: return

            upstream.soTimeout = 0
            clientSocket.soTimeout = 0

            val upstreamOut = upstream.getOutputStream()
            val clientOut = clientSocket.getOutputStream()

            if (activeConfig.protocol == ProxyProtocol.SOCKS5) {
                if (parsedRequest.isConnect) {
                    clientOut.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(StandardCharsets.ISO_8859_1))
                    clientOut.flush()
                    if (headerData.trailingBytes.isNotEmpty()) {
                        upstreamOut.write(headerData.trailingBytes)
                        upstreamOut.flush()
                    }
                } else {
                    val originRequestBytes = rewriteHttpForDirectOrigin(headerData.headerBytes, parsedRequest)
                    upstreamOut.write(originRequestBytes)
                    if (headerData.trailingBytes.isNotEmpty()) {
                        upstreamOut.write(headerData.trailingBytes)
                    }
                    upstreamOut.flush()
                }
            } else if (preReadConnectResponse != null) {
                // Already sent CONNECT and verified 200 response from upstream
                clientOut.write(preReadConnectResponse.headerBytes)
                if (preReadConnectResponse.trailingBytes.isNotEmpty()) {
                    clientOut.write(preReadConnectResponse.trailingBytes)
                }
                clientOut.flush()
                if (headerData.trailingBytes.isNotEmpty()) {
                    upstreamOut.write(headerData.trailingBytes)
                    upstreamOut.flush()
                }
            } else {
                val rewrittenHeader = rewriteHttpProxyHeaders(headerData.headerBytes, activeConfig)
                upstreamOut.write(rewrittenHeader)
                if (headerData.trailingBytes.isNotEmpty()) {
                    upstreamOut.write(headerData.trailingBytes)
                }
                upstreamOut.flush()
            }

            pipeBidirectional(clientSocket, clientIn, clientOut, upstream, upstream.getInputStream(), upstreamOut)
        } catch (_: Throwable) {
            // Connection dropped or interrupted
        } finally {
            activeSockets.remove(clientSocket)
            closeQuietly(clientSocket)
            upstreamSocket?.let {
                activeSockets.remove(it)
                closeQuietly(it)
            }
        }
    }

    private suspend fun pipeBidirectional(
        clientSocket: Socket,
        clientIn: InputStream,
        clientOut: OutputStream,
        upstreamSocket: Socket,
        upstreamIn: InputStream,
        upstreamOut: OutputStream,
    ) {
        val scope = relayScope ?: return
        val clientToUpstream = scope.launch {
            pipeStreams(clientIn, upstreamOut)
            shutdownOutputQuietly(upstreamSocket)
        }
        val upstreamToClient = scope.launch {
            pipeStreams(upstreamIn, clientOut)
            shutdownOutputQuietly(clientSocket)
        }
        clientToUpstream.join()
        upstreamToClient.join()
    }

    private fun parseHttpStatusCode(headerBytes: ByteArray): Int {
        val firstLine = String(headerBytes, StandardCharsets.ISO_8859_1).substringBefore("\r\n").trim()
        val parts = firstLine.split(' ')
        return parts.getOrNull(1)?.toIntOrNull() ?: -1
    }

    private fun performSocks5Connect(
        socket: Socket,
        config: ProxyConfig,
        targetHost: String,
        targetPort: Int,
    ) {
        val out = socket.getOutputStream()
        val input = DataInputStream(socket.getInputStream())

        // 1. Greeting
        if (config.hasAuth) {
            out.write(byteArrayOf(0x05, 0x02, 0x00, 0x02))
        } else {
            out.write(byteArrayOf(0x05, 0x01, 0x00))
        }
        out.flush()

        val ver = input.readUnsignedByte()
        val chosenMethod = input.readUnsignedByte()
        if (ver != 0x05 || chosenMethod == 0xFF) {
            throw IOException("SOCKS5 proxy rejected authentication methods")
        }

        // 2. RFC 1929 Username/Password subnegotiation
        if (chosenMethod == 0x02) {
            val userBytes = config.username.toByteArray(StandardCharsets.UTF_8)
            val passBytes = config.password.toByteArray(StandardCharsets.UTF_8)
            if (userBytes.size > 255 || passBytes.size > 255) {
                throw IOException("SOCKS5 credentials exceed 255 bytes")
            }
            val authPacket = ByteArrayOutputStream(3 + userBytes.size + passBytes.size)
            authPacket.write(0x01)
            authPacket.write(userBytes.size)
            authPacket.write(userBytes)
            authPacket.write(passBytes.size)
            authPacket.write(passBytes)
            out.write(authPacket.toByteArray())
            out.flush()

            val authVer = input.readUnsignedByte()
            val authStatus = input.readUnsignedByte()
            if (authVer != 0x01 || authStatus != 0x00) {
                throw IOException("SOCKS5 authentication failed (status=$authStatus)")
            }
        }

        // 3. RFC 1928 CONNECT request (IPv4=0x01, IPv6=0x04, Domain=0x03)
        val req = ByteArrayOutputStream(32)
        req.write(0x05) // VER
        req.write(0x01) // CMD = CONNECT
        req.write(0x00) // RSV

        val numericAddress = parseNumericIpLiteral(targetHost)
        when (numericAddress) {
            is Inet4Address -> {
                req.write(0x01)
                req.write(numericAddress.address)
            }
            is Inet6Address -> {
                req.write(0x04)
                req.write(numericAddress.address)
            }
            else -> {
                val hostBytes = targetHost.toByteArray(StandardCharsets.UTF_8)
                if (hostBytes.size > 255) {
                    throw IOException("Target host too long for SOCKS5")
                }
                req.write(0x03)
                req.write(hostBytes.size)
                req.write(hostBytes)
            }
        }
        req.write((targetPort ushr 8) and 0xFF)
        req.write(targetPort and 0xFF)
        out.write(req.toByteArray())
        out.flush()

        val respVer = input.readUnsignedByte()
        val rep = input.readUnsignedByte()
        input.readUnsignedByte() // RSV
        val atyp = input.readUnsignedByte()
        if (respVer != 0x05 || rep != 0x00) {
            throw IOException("SOCKS5 CONNECT failed (reply=0x${rep.toString(16)})")
        }

        // Consume BND.ADDR + BND.PORT
        when (atyp) {
            0x01 -> input.readFully(ByteArray(4))
            0x03 -> {
                val len = input.readUnsignedByte()
                input.readFully(ByteArray(len))
            }
            0x04 -> input.readFully(ByteArray(16))
            else -> throw IOException("Unsupported SOCKS5 address type: $atyp")
        }
        input.readFully(ByteArray(2))
    }

    private fun parseNumericIpLiteral(host: String): InetAddress? {
        val clean = host.trim().trim('[', ']')
        val isIpv4 = clean.matches(Regex("^\\d{1,3}(\\.\\d{1,3}){3}$"))
        val isIpv6 = clean.contains(':') && clean.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
        if (!isIpv4 && !isIpv6) return null
        return runCatching { InetAddress.getByName(clean) }.getOrNull()
    }

    private data class ParsedHttpRequest(
        val method: String,
        val rawTarget: String,
        val httpVersion: String,
        val isConnect: Boolean,
        val targetHost: String,
        val targetPort: Int,
        val relativePath: String,
    )

    private fun parseRequestLine(headerBytes: ByteArray): ParsedHttpRequest? {
        val text = String(headerBytes, StandardCharsets.ISO_8859_1)
        val firstLine = text.substringBefore("\r\n").trim()
        val parts = firstLine.split(' ')
        if (parts.size < 3) return null

        val method = parts[0]
        val rawTarget = parts[1]
        val version = parts[2]
        val isConnect = method.equals("CONNECT", ignoreCase = true)

        if (isConnect) {
            val hostPort = rawTarget.trim()
            val lastColon = hostPort.lastIndexOf(':')
            val host = if (lastColon > 0) hostPort.substring(0, lastColon).trim('[', ']') else hostPort
            val port = if (lastColon > 0) hostPort.substring(lastColon + 1).toIntOrNull() ?: 443 else 443
            return ParsedHttpRequest(
                method = method,
                rawTarget = rawTarget,
                httpVersion = version,
                isConnect = true,
                targetHost = host,
                targetPort = port,
                relativePath = "/",
            )
        }

        return try {
            val uri = URI(rawTarget)
            val host = uri.host ?: extractHostHeader(text) ?: return null
            val defaultPort = if (uri.scheme.equals("https", ignoreCase = true)) 443 else 80
            val port = if (uri.port > 0) uri.port else defaultPort
            val path = buildString {
                append(uri.rawPath?.ifEmpty { "/" } ?: "/")
                if (!uri.rawQuery.isNullOrEmpty()) {
                    append('?').append(uri.rawQuery)
                }
            }
            ParsedHttpRequest(
                method = method,
                rawTarget = rawTarget,
                httpVersion = version,
                isConnect = false,
                targetHost = host,
                targetPort = port,
                relativePath = path,
            )
        } catch (_: Throwable) {
            val hostHeader = extractHostHeader(text) ?: return null
            val sep = hostHeader.lastIndexOf(':')
            val host = if (sep > 0) hostHeader.substring(0, sep) else hostHeader
            val port = if (sep > 0) hostHeader.substring(sep + 1).toIntOrNull() ?: 80 else 80
            ParsedHttpRequest(
                method = method,
                rawTarget = rawTarget,
                httpVersion = version,
                isConnect = false,
                targetHost = host,
                targetPort = port,
                relativePath = if (rawTarget.startsWith("/")) rawTarget else "/",
            )
        }
    }

    private fun extractHostHeader(headerText: String): String? {
        return headerText.split("\r\n")
            .firstOrNull { it.startsWith("Host:", ignoreCase = true) }
            ?.substringAfter(':')
            ?.trim()
    }

    private data class HeaderBlock(
        val headerBytes: ByteArray,
        val trailingBytes: ByteArray,
    )

    private fun readHttpHeaderBlock(input: InputStream): HeaderBlock? {
        val accumulator = ByteArrayOutputStream(1024)
        val buffer = ByteArray(4096)

        while (accumulator.size() < MAX_HEADER_BYTES) {
            val read = input.read(buffer)
            if (read == -1) return null
            accumulator.write(buffer, 0, read)

            val bytes = accumulator.toByteArray()
            val delimiterIndex = findHeaderDelimiter(bytes)
            if (delimiterIndex != -1) {
                val headerEnd = delimiterIndex + 4
                val headerBytes = bytes.copyOfRange(0, headerEnd)
                val trailingBytes = if (headerEnd < bytes.size) {
                    bytes.copyOfRange(headerEnd, bytes.size)
                } else {
                    ByteArray(0)
                }
                return HeaderBlock(headerBytes, trailingBytes)
            }
        }
        return null
    }

    private fun findHeaderDelimiter(data: ByteArray): Int {
        for (i in 0..data.size - 4) {
            if (
                data[i] == 13.toByte() &&
                data[i + 1] == 10.toByte() &&
                data[i + 2] == 13.toByte() &&
                data[i + 3] == 10.toByte()
            ) {
                return i
            }
        }
        return -1
    }

    private fun rewriteHttpProxyHeaders(headerBytes: ByteArray, config: ProxyConfig): ByteArray {
        val rawText = String(headerBytes, StandardCharsets.ISO_8859_1)
        val lines = rawText.split("\r\n")
        val requestLine = lines.firstOrNull().orEmpty()
        val isConnect = requestLine.startsWith("CONNECT ", ignoreCase = true)

        val rebuilt = StringBuilder(headerBytes.size + 128)
        rebuilt.append(requestLine).append("\r\n")

        for (index in 1 until lines.size) {
            val line = lines[index]
            if (line.isEmpty()) continue
            val lower = line.lowercase()
            if (lower.startsWith("proxy-authorization:")) {
                continue
            }
            if (!isConnect && (lower.startsWith("proxy-connection:") || lower.startsWith("connection:"))) {
                continue
            }
            rebuilt.append(line).append("\r\n")
        }

        if (config.hasAuth) {
            val credentials = "${config.username}:${config.password}"
            val encodedAuth = Base64.encodeToString(
                credentials.toByteArray(StandardCharsets.UTF_8),
                Base64.NO_WRAP,
            )
            rebuilt.append("Proxy-Authorization: Basic ").append(encodedAuth).append("\r\n")
        }

        if (!isConnect) {
            rebuilt.append("Proxy-Connection: close\r\n")
            rebuilt.append("Connection: close\r\n")
        }
        rebuilt.append("\r\n")

        return rebuilt.toString().toByteArray(StandardCharsets.ISO_8859_1)
    }

    private fun rewriteHttpForDirectOrigin(headerBytes: ByteArray, req: ParsedHttpRequest): ByteArray {
        val rawText = String(headerBytes, StandardCharsets.ISO_8859_1)
        val lines = rawText.split("\r\n")
        val rebuilt = StringBuilder(headerBytes.size + 64)
        rebuilt.append("${req.method} ${req.relativePath} ${req.httpVersion}\r\n")

        for (index in 1 until lines.size) {
            val line = lines[index]
            if (line.isEmpty()) continue
            val lower = line.lowercase()
            if (lower.startsWith("proxy-authorization:") ||
                lower.startsWith("proxy-connection:") ||
                lower.startsWith("connection:")
            ) {
                continue
            }
            rebuilt.append(line).append("\r\n")
        }
        rebuilt.append("Connection: close\r\n\r\n")
        return rebuilt.toString().toByteArray(StandardCharsets.ISO_8859_1)
    }

    private fun sendBadGateway(clientSocket: Socket, reason: String) {
        try {
            val response = "HTTP/1.1 502 Bad Gateway\r\nContent-Type: text/plain\r\nConnection: close\r\n\r\nSiloAI Proxy Relay Error: $reason"
            clientSocket.getOutputStream().write(response.toByteArray(StandardCharsets.ISO_8859_1))
            clientSocket.getOutputStream().flush()
        } catch (_: Throwable) {
        }
    }

    private fun pipeStreams(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(32 * 1024)
        try {
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                output.write(buffer, 0, read)
                if (input.available() == 0) {
                    output.flush()
                }
            }
        } catch (_: Throwable) {
            // Stream closed
        }
    }

    private fun shutdownOutputQuietly(socket: Socket) {
        try {
            if (!socket.isClosed && !socket.isOutputShutdown) {
                socket.shutdownOutput()
            }
        } catch (_: Throwable) {
        }
    }

    private fun closeQuietly(socket: Socket) {
        try {
            if (!socket.isClosed) {
                socket.close()
            }
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val MAX_HEADER_BYTES = 64 * 1024
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val POOL_FAILOVER_CONNECT_TIMEOUT_MS = 6_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val POOL_FAIL_THRESHOLD = 2
        private const val POOL_COOLDOWN_MS = 60_000L
    }
}
