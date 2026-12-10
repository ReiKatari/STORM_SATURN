package com.stormsaturn.emulator.multiplayer

import com.stormsaturn.emulator.NativeCoreLoader
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.common.network.SharedOkHttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

enum class SaturnNetplayModeOption(val index: Int, val apiMode: String?) {
    LOCAL(0, null),
    LAN(1, null),
    INTERNET(2, "internet"),
    LOCAL_OVER_INTERNET(3, "local_over_internet");

    fun toNativeMode(isHost: Boolean): Int = when (this) {
        LOCAL -> NativeSaturnCore.NETPLAY_MODE_LOCAL
        LAN -> if (isHost) NativeSaturnCore.NETPLAY_MODE_LAN_HOST else NativeSaturnCore.NETPLAY_MODE_LAN_CLIENT
        INTERNET -> if (isHost) NativeSaturnCore.NETPLAY_MODE_INTERNET_HOST else NativeSaturnCore.NETPLAY_MODE_INTERNET_CLIENT
        LOCAL_OVER_INTERNET -> if (isHost) NativeSaturnCore.NETPLAY_MODE_LOCAL_NET_HOST else NativeSaturnCore.NETPLAY_MODE_LOCAL_NET_CLIENT
    }

    val usesSgwRelay: Boolean
        get() = apiMode != null

    companion object {
        fun fromIndex(index: Int): SaturnNetplayModeOption =
            entries.firstOrNull { it.index == index } ?: LOCAL
    }
}

data class RelayPacket(
    val frame: Long,
    val channel: Int,
    val playerSlot: Int,
    val flags: Int,
    val payload: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RelayPacket) return false
        return frame == other.frame &&
            channel == other.channel &&
            playerSlot == other.playerSlot &&
            flags == other.flags &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = frame.hashCode()
        result = 31 * result + channel
        result = 31 * result + playerSlot
        result = 31 * result + flags
        result = 31 * result + payload.contentHashCode()
        return result
    }
}

data class SgwNetplayRoomInfo(
    val roomCode: String,
    val emulator: String,
    val mode: String,
    val gameTitle: String,
    val hostPeerId: String,
    val playerCount: Int,
    val maxPlayers: Int,
)

data class SgwPulledPacket(
    val seq: Long,
    val senderPeerId: String,
    val packet: RelayPacket,
    val timestampMs: Long,
)

fun interface SgwNetplayHttpTransport {
    fun postJson(url: String, jsonBody: String): String
}

class StormInternetRelayClient(
    private val endpointUrl: String = DEFAULT_ENDPOINT,
    private val emulatorName: String = DEFAULT_EMULATOR,
    private val transport: SgwNetplayHttpTransport = DefaultOkHttpTransport,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val seqCounter = AtomicLong(0L)
    private val lastPulledSeq = AtomicLong(0L)
    private val pumpActive = AtomicBoolean(false)
    private var pumpJob: Job? = null

    @Volatile
    var activeRoomCode: String = ""
        private set

    @Volatile
    var activePeerId: String = ""
        private set

    @Volatile
    var isHostSession: Boolean = false
        private set

    @Volatile
    var activeMode: SaturnNetplayModeOption = SaturnNetplayModeOption.LOCAL
        private set

    fun createRoom(
        mode: SaturnNetplayModeOption,
        roomCode: String,
        gameTitle: String,
        maxPlayers: Int,
        hostPeerId: String,
    ): Boolean {
        val apiMode = mode.apiMode ?: return false
        val body = buildJsonObject {
            put("action", "CREATE_ROOM")
            put("emulator", emulatorName)
            put("mode", apiMode)
            put("roomCode", roomCode)
            put("gameTitle", gameTitle)
            put("maxPlayers", maxPlayers.coerceIn(2, 8))
            put("hostPeerId", hostPeerId)
        }.toString()
        val resp = runCatching { parseObject(transport.postJson(endpointUrl, body)) }.getOrNull() ?: return false
        val ok = resp["ok"]?.jsonPrimitive?.booleanOrNull == true
        if (ok) {
            activeRoomCode = roomCode
            activePeerId = hostPeerId
            isHostSession = true
            activeMode = mode
            seqCounter.set(0L)
            lastPulledSeq.set(0L)
        }
        return ok
    }

    fun listRooms(modeFilter: SaturnNetplayModeOption? = null): List<SgwNetplayRoomInfo> {
        val body = buildJsonObject {
            put("action", "LIST_ROOMS")
            put("emulator", emulatorName)
            modeFilter?.apiMode?.let { put("mode", it) }
        }.toString()
        val resp = runCatching { parseObject(transport.postJson(endpointUrl, body)) }.getOrNull() ?: return emptyList()
        val rooms = resp["rooms"]?.jsonArray ?: return emptyList()
        return rooms.mapNotNull { el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val code = obj.str("roomCode").ifBlank { obj.str("room_code") }
            if (code.isBlank()) return@mapNotNull null
            SgwNetplayRoomInfo(
                roomCode = code,
                emulator = obj.str("emulator").ifBlank { emulatorName },
                mode = obj.str("mode").ifBlank { "internet" },
                gameTitle = obj.str("gameTitle").ifBlank { obj.str("game_title") },
                hostPeerId = obj.str("hostPeerId").ifBlank { obj.str("host_peer_id") },
                playerCount = obj.int("playerCount") ?: obj.int("player_count") ?: 1,
                maxPlayers = obj.int("maxPlayers") ?: obj.int("max_players") ?: 2,
            )
        }
    }

    fun joinRoom(roomCode: String, guestPeerId: String, mode: SaturnNetplayModeOption = SaturnNetplayModeOption.INTERNET): Boolean {
        val body = buildJsonObject {
            put("action", "JOIN_ROOM")
            put("roomCode", roomCode)
            put("guestPeerId", guestPeerId)
        }.toString()
        val resp = runCatching { parseObject(transport.postJson(endpointUrl, body)) }.getOrNull() ?: return false
        val ok = resp["ok"]?.jsonPrimitive?.booleanOrNull == true
        if (ok) {
            activeRoomCode = roomCode
            activePeerId = guestPeerId
            isHostSession = false
            activeMode = mode
            seqCounter.set(0L)
            lastPulledSeq.set(0L)
        }
        return ok
    }

    fun heartbeat(roomCode: String = activeRoomCode, peerId: String = activePeerId): Boolean {
        if (roomCode.isBlank() || peerId.isBlank()) return false
        val body = buildJsonObject {
            put("action", "HEARTBEAT")
            put("roomCode", roomCode)
            put("peerId", peerId)
        }.toString()
        val resp = runCatching { parseObject(transport.postJson(endpointUrl, body)) }.getOrNull() ?: return false
        return resp["ok"]?.jsonPrimitive?.booleanOrNull == true
    }

    fun pushPacket(
        packet: RelayPacket,
        roomCode: String = activeRoomCode,
        senderPeerId: String = activePeerId,
        targetPeerId: String? = null,
    ): Boolean {
        if (roomCode.isBlank() || senderPeerId.isBlank()) return false
        val seq = seqCounter.incrementAndGet()
        val payloadB64 = encodePacketToBase64(packet)
        val body = buildJsonObject {
            put("action", "RELAY_PUSH")
            put("roomCode", roomCode)
            put("senderPeerId", senderPeerId)
            if (!targetPeerId.isNullOrBlank()) {
                put("targetPeerId", targetPeerId)
            }
            put("seq", seq)
            put("payload", payloadB64)
        }.toString()
        val resp = runCatching { parseObject(transport.postJson(endpointUrl, body)) }.getOrNull() ?: return false
        return resp["ok"]?.jsonPrimitive?.booleanOrNull == true
    }

    fun sendInputState(frame: Long, playerSlot: Int, padMask: Int): Boolean {
        val payload = byteArrayOf(
            (padMask and 0xFF).toByte(),
            ((padMask ushr 8) and 0xFF).toByte(),
            ((padMask ushr 16) and 0xFF).toByte(),
            ((padMask ushr 24) and 0xFF).toByte(),
        )
        return pushPacket(
            RelayPacket(
                frame = frame,
                channel = CHANNEL_PAD_INPUT,
                playerSlot = playerSlot,
                flags = 0,
                payload = payload,
            )
        )
    }

    fun pullPackets(
        roomCode: String = activeRoomCode,
        peerId: String = activePeerId,
    ): List<SgwPulledPacket> {
        if (roomCode.isBlank() || peerId.isBlank()) return emptyList()
        val after = lastPulledSeq.get()
        val body = buildJsonObject {
            put("action", "RELAY_PULL")
            put("roomCode", roomCode)
            put("peerId", peerId)
            put("afterSeq", after)
        }.toString()
        val resp = runCatching { parseObject(transport.postJson(endpointUrl, body)) }.getOrNull() ?: return emptyList()
        if (resp["ok"]?.jsonPrimitive?.booleanOrNull == false) return emptyList()
        val arr = resp["packets"]?.jsonArray ?: return emptyList()
        val out = ArrayList<SgwPulledPacket>(arr.size)
        var maxSeq = after
        for (el in arr) {
            val obj = runCatching { el.jsonObject }.getOrNull() ?: continue
            val seq = obj["seq"]?.jsonPrimitive?.longOrNull ?: continue
            if (seq > maxSeq) maxSeq = seq
            val sender = obj.str("senderPeerId").ifBlank { obj.str("sender_peer_id") }
            if (sender == peerId) continue
            val rawB64 = obj.str("payload")
            val decoded = decodePacketFromBase64(rawB64) ?: continue
            val ts = obj["ts"]?.jsonPrimitive?.longOrNull ?: 0L
            out.add(SgwPulledPacket(seq = seq, senderPeerId = sender, packet = decoded, timestampMs = ts))
        }
        if (maxSeq > after) {
            lastPulledSeq.set(maxSeq)
        }
        return out
    }

    fun closeRoom(roomCode: String = activeRoomCode, hostPeerId: String = activePeerId): Boolean {
        if (roomCode.isBlank() || hostPeerId.isBlank()) return false
        val body = buildJsonObject {
            put("action", "CLOSE_ROOM")
            put("roomCode", roomCode)
            put("hostPeerId", hostPeerId)
        }.toString()
        val resp = runCatching { parseObject(transport.postJson(endpointUrl, body)) }.getOrNull() ?: return false
        return resp["ok"]?.jsonPrimitive?.booleanOrNull == true
    }

    fun startNativePump(
        nativeHandle: Long,
        onRemotePacket: ((SgwPulledPacket) -> Unit)? = null,
    ) {
        stopPump(closeIfHost = false)
        pumpActive.set(true)
        pumpJob = scope.launch {
            var lastHeartbeatMs = 0L
            var knownPeers = mutableSetOf<String>()
            while (isActive && pumpActive.get()) {
                val now = System.currentTimeMillis()
                if (now - lastHeartbeatMs >= HEARTBEAT_INTERVAL_MS) {
                    heartbeat()
                    lastHeartbeatMs = now
                }
                val packets = pullPackets()
                if (packets.isNotEmpty()) {
                    for (pkt in packets) {
                        knownPeers.add(pkt.senderPeerId)
                        if (nativeHandle != 0L) {
                            NativeCoreLoader.netplayPushRelayPacket(
                                handle = nativeHandle,
                                frame = pkt.packet.frame.toInt(),
                                channel = pkt.packet.channel,
                                playerSlot = pkt.packet.playerSlot,
                                flags = pkt.packet.flags,
                                payload = pkt.packet.payload,
                            )
                        }
                        onRemotePacket?.invoke(pkt)
                    }
                    if (nativeHandle != 0L) {
                        NativeCoreLoader.netplaySetRelayInfo(nativeHandle, (knownPeers.size + 1).coerceAtLeast(2), 25)
                    }
                }
                delay(if (packets.isNotEmpty()) 25L else 60L)
            }
        }
    }

    fun stopPump(closeIfHost: Boolean = true) {
        pumpActive.set(false)
        pumpJob?.cancel()
        pumpJob = null
        if (closeIfHost && isHostSession && activeRoomCode.isNotBlank() && activePeerId.isNotBlank()) {
            val code = activeRoomCode
            val host = activePeerId
            scope.launch { runCatching { closeRoom(code, host) } }
        }
        activeRoomCode = ""
        isHostSession = false
    }

    fun dispose() {
        stopPump(closeIfHost = true)
        scope.cancel()
    }

    companion object {
        const val DEFAULT_ENDPOINT = "https://stormgamesworld.ru/api/emulator/netplay"
        const val DEFAULT_EMULATOR = "STORM SATURN"
        const val CHANNEL_PAD_INPUT = 0
        const val CHANNEL_LINK_BYTE = 1
        const val CHANNEL_LINK_BLOCK = 2
        const val CHANNEL_PING = 3
        const val CHANNEL_PONG = 4
        const val CHANNEL_STATE_SYNC = 5

        private const val WIRE_MAGIC_0: Byte = 0x53 // 'S'
        private const val WIRE_MAGIC_1: Byte = 0x4D // 'M'
        private const val HEADER_SIZE = 10
        private const val HEARTBEAT_INTERVAL_MS = 4_000L
        private const val ROOM_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"
        private val jsonParser = Json { ignoreUnknownKeys = true; isLenient = true }

        private object DefaultOkHttpTransport : SgwNetplayHttpTransport {
            private val mediaType = "application/json; charset=utf-8".toMediaType()
            override fun postJson(url: String, jsonBody: String): String {
                val request = Request.Builder()
                    .url(url)
                    .post(jsonBody.toRequestBody(mediaType))
                    .header("Accept", "application/json")
                    .build()
                SharedOkHttpClient.instance.newCall(request).execute().use { resp ->
                    return resp.body?.string().orEmpty()
                }
            }
        }

        fun generateRoomCode(prefix: String = "SAT"): String {
            val rnd = SecureRandom()
            val suffix = (1..4).map { ROOM_ALPHABET[rnd.nextInt(ROOM_ALPHABET.length)] }.joinToString("")
            return "$prefix-$suffix"
        }

        fun generatePeerId(prefix: String = "sat"): String {
            val rnd = SecureRandom()
            val suffix = (1..8).map { ROOM_ALPHABET[rnd.nextInt(ROOM_ALPHABET.length)] }.joinToString("")
            return "$prefix-$suffix"
        }

        fun encodePacket(packet: RelayPacket): ByteArray {
            val payloadLen = packet.payload.size.coerceAtMost(60000)
            val out = ByteArray(HEADER_SIZE + payloadLen)
            out[0] = WIRE_MAGIC_0
            out[1] = WIRE_MAGIC_1
            out[2] = (packet.playerSlot and 0xFF).toByte()
            out[3] = (packet.flags and 0xFF).toByte()
            out[4] = (packet.channel and 0xFF).toByte()
            out[5] = ((packet.channel ushr 8) and 0xFF).toByte()
            val frame = packet.frame
            out[6] = (frame and 0xFFL).toByte()
            out[7] = ((frame ushr 8) and 0xFFL).toByte()
            out[8] = ((frame ushr 16) and 0xFFL).toByte()
            out[9] = ((frame ushr 24) and 0xFFL).toByte()
            if (payloadLen > 0) {
                System.arraycopy(packet.payload, 0, out, HEADER_SIZE, payloadLen)
            }
            return out
        }

        fun decodePacket(bytes: ByteArray): RelayPacket? {
            if (bytes.size < HEADER_SIZE) return null
            if (bytes[0] != WIRE_MAGIC_0 || bytes[1] != WIRE_MAGIC_1) return null
            val playerSlot = bytes[2].toInt() and 0xFF
            val flags = bytes[3].toInt() and 0xFF
            val channel = (bytes[4].toInt() and 0xFF) or ((bytes[5].toInt() and 0xFF) shl 8)
            val frame = (bytes[6].toLong() and 0xFFL) or
                ((bytes[7].toLong() and 0xFFL) shl 8) or
                ((bytes[8].toLong() and 0xFFL) shl 16) or
                ((bytes[9].toLong() and 0xFFL) shl 24)
            val payload = bytes.copyOfRange(HEADER_SIZE, bytes.size)
            return RelayPacket(frame = frame, channel = channel, playerSlot = playerSlot, flags = flags, payload = payload)
        }

        fun encodePacketToBase64(packet: RelayPacket): String =
            base64Encode(encodePacket(packet))

        fun decodePacketFromBase64(base64Text: String): RelayPacket? {
            if (base64Text.isBlank()) return null
            val raw = base64Decode(base64Text) ?: return null
            return decodePacket(raw)
        }

        private const val B64_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

        internal fun base64Encode(data: ByteArray): String {
            if (data.isEmpty()) return ""
            val sb = StringBuilder(((data.size + 2) / 3) * 4)
            var i = 0
            while (i < data.size) {
                val b0 = data[i].toInt() and 0xFF
                val has1 = i + 1 < data.size
                val has2 = i + 2 < data.size
                val b1 = if (has1) data[i + 1].toInt() and 0xFF else 0
                val b2 = if (has2) data[i + 2].toInt() and 0xFF else 0
                val triple = (b0 shl 16) or (b1 shl 8) or b2
                sb.append(B64_CHARS[(triple ushr 18) and 0x3F])
                sb.append(B64_CHARS[(triple ushr 12) and 0x3F])
                sb.append(if (has1) B64_CHARS[(triple ushr 6) and 0x3F] else '=')
                sb.append(if (has2) B64_CHARS[triple and 0x3F] else '=')
                i += 3
            }
            return sb.toString()
        }

        internal fun base64Decode(text: String): ByteArray? {
            val clean = text.trim().filter { !it.isWhitespace() }
            if (clean.isEmpty()) return ByteArray(0)
            if (clean.length % 4 != 0) return null
            val out = ArrayList<Byte>((clean.length / 4) * 3)
            var i = 0
            while (i < clean.length) {
                val c0 = decodeB64Char(clean[i])
                val c1 = decodeB64Char(clean[i + 1])
                if (c0 < 0 || c1 < 0) return null
                val ch2 = clean[i + 2]
                val ch3 = clean[i + 3]
                val c2 = if (ch2 == '=') 0 else decodeB64Char(ch2)
                val c3 = if (ch3 == '=') 0 else decodeB64Char(ch3)
                if (c2 < 0 || c3 < 0) return null
                val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
                out.add(((triple ushr 16) and 0xFF).toByte())
                if (ch2 != '=') out.add(((triple ushr 8) and 0xFF).toByte())
                if (ch3 != '=') out.add((triple and 0xFF).toByte())
                i += 4
            }
            return out.toByteArray()
        }

        private fun decodeB64Char(ch: Char): Int = when (ch) {
            in 'A'..'Z' -> ch - 'A'
            in 'a'..'z' -> ch - 'a' + 26
            in '0'..'9' -> ch - '0' + 52
            '+' -> 62
            '/' -> 63
            else -> -1
        }

        private fun parseObject(raw: String): JsonObject? {
            if (raw.isBlank()) return null
            val el: JsonElement = runCatching { jsonParser.parseToJsonElement(raw) }.getOrNull() ?: return null
            return runCatching { el.jsonObject }.getOrNull()
        }

        private fun JsonObject.str(key: String): String =
            runCatching { this[key]?.jsonPrimitive?.content }.getOrNull().orEmpty()

        private fun JsonObject.int(key: String): Int? =
            runCatching { this[key]?.jsonPrimitive?.intOrNull }.getOrNull()
    }
}
