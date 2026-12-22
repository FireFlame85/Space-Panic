package com.spacepanic.game

import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

private const val ROOM_PORT = 39124

/** Small host-authoritative TCP room. Each newline-delimited JSON packet is a complete message. */
class HostRoom(
    private val engine: GameEngine,
    private val onSnapshot: (GameSnapshot) -> Unit,
    private val onError: (String) -> Unit
) : AutoCloseable {
    private val workers = Executors.newCachedThreadPool()
    private val ticker: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()
    private val peers = ConcurrentHashMap<String, Peer>()
    @Volatile private var server: ServerSocket? = null
    @Volatile private var closed = false

    fun start() {
        workers.execute {
            try {
                val socket = ServerSocket(ROOM_PORT)
                socket.reuseAddress = true
                server = socket
                if (closed) {
                    socket.close()
                    return@execute
                }
                ticker.scheduleAtFixedRate({
                    if (!closed) {
                        val snapshot = engine.tick()
                        onSnapshot(snapshot)
                        for ((id, peer) in peers) {
                            val packet = JSONObject().put("type", "snapshot")
                                .put("state", snapshot.forPlayer(id).toJson()).toString()
                            runCatching { peer.send(packet) }.onFailure { peer.close() }
                        }
                    }
                }, 0, 250, TimeUnit.MILLISECONDS)
                while (!closed) {
                    val client = socket.accept()
                    client.tcpNoDelay = true
                    workers.execute { handle(client) }
                }
            } catch (_: Exception) {
                if (!closed) onError("Nie można uruchomić pokoju. Sprawdź, czy port $ROOM_PORT jest dostępny.")
            }
        }
    }

    private fun handle(socket: Socket) {
        var id: String? = null
        try {
            val peer = Peer(socket)
            val hello = JSONObject(peer.reader.readLine() ?: throw SocketException("Brak odpowiedzi klienta"))
            if (hello.optString("type") != "hello") throw SocketException("Nieprawidłowe zgłoszenie")
            if (closed) return
            val peerId = UUID.randomUUID().toString()
            id = peerId
            engine.addPlayer(peerId, hello.optString("name", "Załogant"))
            peer.send(JSONObject().put("type", "welcome").put("id", peerId).toString())
            peer.send(JSONObject().put("type", "snapshot")
                .put("state", engine.snapshot().forPlayer(peerId).toJson()).toString())
            if (closed) return
            peers[peerId] = peer
            while (!closed && !socket.isClosed) {
                val line = peer.reader.readLine() ?: break
                val packet = JSONObject(line)
                when (packet.optString("type")) {
                    "action" -> engine.submit(peerId, packet.optString("taskId"), packet.optString("choice"))
                }
            }
        } catch (_: Exception) {
            // A dropped Wi-Fi connection is handled by removing the player below.
        } finally {
            id?.let {
                peers.remove(it)?.close()
                engine.removePlayer(it)
            }
            runCatching { socket.close() }
        }
    }

    override fun close() {
        closed = true
        runCatching { server?.close() }
        peers.values.forEach(Peer::close)
        peers.clear()
        ticker.shutdownNow()
        workers.shutdownNow()
    }

    private class Peer(private val socket: Socket) {
        val reader: BufferedReader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
        private val writer: BufferedWriter = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
        @Synchronized fun send(message: String) {
            writer.write(message)
            writer.newLine()
            writer.flush()
        }
        fun close() {
            runCatching { socket.close() }
        }
    }
}

class LanClient(
    private val onConnected: (String) -> Unit,
    private val onSnapshot: (GameSnapshot) -> Unit,
    private val onError: (String) -> Unit
) : AutoCloseable {
    private val executor = Executors.newSingleThreadExecutor()
    @Volatile private var socket: Socket? = null
    @Volatile private var writer: BufferedWriter? = null
    @Volatile private var closed = false

    fun connect(address: String, name: String) {
        executor.execute {
            try {
                val connection = Socket()
                socket = connection
                connection.connect(java.net.InetSocketAddress(address.trim(), ROOM_PORT), 5_000)
                connection.tcpNoDelay = true
                writer = BufferedWriter(OutputStreamWriter(connection.getOutputStream(), Charsets.UTF_8))
                send(JSONObject().put("type", "hello").put("name", name).toString())
                val reader = BufferedReader(InputStreamReader(connection.getInputStream(), Charsets.UTF_8))
                while (!closed) {
                    val line = reader.readLine() ?: break
                    val packet = JSONObject(line)
                    when (packet.optString("type")) {
                        "welcome" -> onConnected(packet.getString("id"))
                        "snapshot" -> onSnapshot(GameSnapshot.fromJson(packet.getJSONObject("state")))
                        "error" -> onError(packet.optString("message", "Błąd połączenia."))
                    }
                }
                if (!closed) onError("Połączenie z hostem zostało przerwane.")
            } catch (_: Exception) {
                if (!closed) onError("Nie udało się połączyć. Sprawdź adres IP, Wi-Fi i czy kapitan uruchomił pokój.")
            } finally {
                runCatching { socket?.close() }
            }
        }
    }

    @Synchronized fun send(packet: JSONObject) {
        if (closed || writer == null) return
        try {
            writer?.write(packet.toString())
            writer?.newLine()
            writer?.flush()
        } catch (_: Exception) {
            if (!closed) onError("Utracono połączenie z kapitanem.")
        }
    }

    override fun close() {
        closed = true
        runCatching { socket?.close() }
        executor.shutdownNow()
    }
}

fun localWifiAddress(): String? {
    return try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
            ?.hostAddress
    } catch (_: Exception) {
        null
    }
}
