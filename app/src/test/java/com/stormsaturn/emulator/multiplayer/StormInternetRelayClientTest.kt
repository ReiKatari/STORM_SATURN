package com.stormsaturn.emulator.multiplayer

import com.stormsaturn.emulator.core.NativeSaturnCore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StormInternetRelayClientTest {

    @Test
    fun packetCodecRoundTripPreservesFieldsAndPayload() {
        val payload = byteArrayOf(0x01, 0x7F, -128, 0x55, 0xAA.toByte(), 0x00, 0x42)
        val original = RelayPacket(
            frame = 0x12345678L,
            channel = StormInternetRelayClient.CHANNEL_LINK_BLOCK,
            playerSlot = 3,
            flags = 0x9A,
            payload = payload,
        )

        val wire = StormInternetRelayClient.encodePacket(original)
        assertEquals(0x53.toByte(), wire[0])
        assertEquals(0x4D.toByte(), wire[1])
        val decoded = StormInternetRelayClient.decodePacket(wire)
        assertNotNull(decoded)
        assertEquals(original, decoded)

        val b64 = StormInternetRelayClient.encodePacketToBase64(original)
        val fromB64 = StormInternetRelayClient.decodePacketFromBase64(b64)
        assertEquals(original, fromB64)
    }

    @Test
    fun packetCodecRejectsInvalidMagicOrTruncatedData() {
        assertNull(StormInternetRelayClient.decodePacket(byteArrayOf(0x53, 0x4D, 0x00)))
        assertNull(StormInternetRelayClient.decodePacket(ByteArray(10) { 0x11 }))
        assertNull(StormInternetRelayClient.decodePacketFromBase64("not!valid!base64"))
        assertNull(StormInternetRelayClient.decodePacketFromBase64(""))
    }

    @Test
    fun modeRoutingMapsAllFourModesToApiAndNativeModes() {
        assertEquals(null, SaturnNetplayModeOption.LOCAL.apiMode)
        assertEquals(null, SaturnNetplayModeOption.LAN.apiMode)
        assertEquals("internet", SaturnNetplayModeOption.INTERNET.apiMode)
        assertEquals("local_over_internet", SaturnNetplayModeOption.LOCAL_OVER_INTERNET.apiMode)

        assertFalse(SaturnNetplayModeOption.LOCAL.usesSgwRelay)
        assertFalse(SaturnNetplayModeOption.LAN.usesSgwRelay)
        assertTrue(SaturnNetplayModeOption.INTERNET.usesSgwRelay)
        assertTrue(SaturnNetplayModeOption.LOCAL_OVER_INTERNET.usesSgwRelay)

        assertEquals(NativeSaturnCore.NETPLAY_MODE_LOCAL, SaturnNetplayModeOption.LOCAL.toNativeMode(true))
        assertEquals(NativeSaturnCore.NETPLAY_MODE_LAN_HOST, SaturnNetplayModeOption.LAN.toNativeMode(true))
        assertEquals(NativeSaturnCore.NETPLAY_MODE_LAN_CLIENT, SaturnNetplayModeOption.LAN.toNativeMode(false))
        assertEquals(NativeSaturnCore.NETPLAY_MODE_INTERNET_HOST, SaturnNetplayModeOption.INTERNET.toNativeMode(true))
        assertEquals(NativeSaturnCore.NETPLAY_MODE_INTERNET_CLIENT, SaturnNetplayModeOption.INTERNET.toNativeMode(false))
        assertEquals(NativeSaturnCore.NETPLAY_MODE_LOCAL_NET_HOST, SaturnNetplayModeOption.LOCAL_OVER_INTERNET.toNativeMode(true))
        assertEquals(NativeSaturnCore.NETPLAY_MODE_LOCAL_NET_CLIENT, SaturnNetplayModeOption.LOCAL_OVER_INTERNET.toNativeMode(false))
    }

    @Test
    fun sgwRelayLifecycleSerializesActionsFiltersSelfEchoAndAdvancesAfterSeq() {
        val capturedActions = mutableListOf<String>()
        val remotePacket = RelayPacket(
            frame = 42L,
            channel = StormInternetRelayClient.CHANNEL_PAD_INPUT,
            playerSlot = 1,
            flags = 0,
            payload = byteArrayOf(0x10, 0x20, 0x30, 0x40),
        )
        val selfEchoPacket = RelayPacket(
            frame = 41L,
            channel = StormInternetRelayClient.CHANNEL_PAD_INPUT,
            playerSlot = 0,
            flags = 0,
            payload = byteArrayOf(1, 2, 3, 4),
        )
        val remoteB64 = StormInternetRelayClient.encodePacketToBase64(remotePacket)
        val echoB64 = StormInternetRelayClient.encodePacketToBase64(selfEchoPacket)

        val client = StormInternetRelayClient(
            transport = SgwNetplayHttpTransport { _, body ->
                val obj = Json.parseToJsonElement(body).jsonObject
                val action = obj["action"]!!.jsonPrimitive.content
                capturedActions.add(action)
                when (action) {
                    "CREATE_ROOM" -> {
                        assertEquals("STORM SATURN", obj["emulator"]?.jsonPrimitive?.content)
                        assertEquals("local_over_internet", obj["mode"]?.jsonPrimitive?.content)
                        assertEquals("SAT-9K2M", obj["roomCode"]?.jsonPrimitive?.content)
                        assertEquals("Panzer Dragoon", obj["gameTitle"]?.jsonPrimitive?.content)
                        assertEquals(2, obj["maxPlayers"]?.jsonPrimitive?.intOrNull)
                        """{"ok":true}"""
                    }
                    "LIST_ROOMS" -> {
                        """{"ok":true,"rooms":[{"roomCode":"SAT-9K2M","emulator":"STORM SATURN","mode":"local_over_internet","gameTitle":"Panzer Dragoon","hostPeerId":"host-1","playerCount":1,"maxPlayers":2}]}"""
                    }
                    "HEARTBEAT" -> """{"ok":true}"""
                    "RELAY_PUSH" -> {
                        assertEquals(1L, obj["seq"]?.jsonPrimitive?.longOrNull)
                        """{"ok":true}"""
                    }
                    "RELAY_PULL" -> {
                        val after = obj["afterSeq"]?.jsonPrimitive?.longOrNull ?: 0L
                        if (after == 0L) {
                            """{"ok":true,"packets":[{"seq":1,"senderPeerId":"host-1","payload":"$echoB64","ts":1000},{"seq":2,"senderPeerId":"guest-2","payload":"$remoteB64","ts":1001}]}"""
                        } else {
                            assertEquals(2L, after)
                            """{"ok":true,"packets":[]}"""
                        }
                    }
                    "CLOSE_ROOM" -> """{"ok":true}"""
                    else -> """{"ok":false}"""
                }
            }
        )

        assertTrue(client.createRoom(SaturnNetplayModeOption.LOCAL_OVER_INTERNET, "SAT-9K2M", "Panzer Dragoon", 2, "host-1"))
        val rooms = client.listRooms(SaturnNetplayModeOption.LOCAL_OVER_INTERNET)
        assertEquals(1, rooms.size)
        assertEquals("SAT-9K2M", rooms[0].roomCode)
        assertEquals("local_over_internet", rooms[0].mode)

        assertTrue(client.heartbeat())
        assertTrue(client.sendInputState(frame = 41L, playerSlot = 0, padMask = 0x04030201))

        val pulledFirst = client.pullPackets()
        assertEquals(1, pulledFirst.size)
        assertEquals(2L, pulledFirst[0].seq)
        assertEquals("guest-2", pulledFirst[0].senderPeerId)
        assertArrayEquals(remotePacket.payload, pulledFirst[0].packet.payload)

        val pulledSecond = client.pullPackets()
        assertTrue(pulledSecond.isEmpty())

        assertTrue(client.closeRoom())
        assertEquals(
            listOf("CREATE_ROOM", "LIST_ROOMS", "HEARTBEAT", "RELAY_PUSH", "RELAY_PULL", "RELAY_PULL", "CLOSE_ROOM"),
            capturedActions,
        )
    }
}
