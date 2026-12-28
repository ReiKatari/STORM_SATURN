package com.stormsaturn.emulator.multiplayer

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsaturn.emulator.NativeCoreLoader
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.extensions.applyImmersiveFullscreen
import com.stormsaturn.emulator.extensions.installImmersiveGuard
import com.stormsaturn.emulator.impl.emulator.SaturnRuntimeBridge
import com.stormsaturn.emulator.ui.common.UnifiedBackButton
import com.stormsaturn.emulator.ui.common.WatermelonRowSeparator
import com.stormsaturn.emulator.ui.theme.AppThemeManager
import com.stormsaturn.emulator.ui.theme.StormTheme
import com.stormsaturn.emulator.ui.theme.watermelon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class DiscoveredRoomUi(
    val title: String,
    val subtitle: String,
    val mode: SaturnNetplayModeOption,
    val roomCode: String = "",
    val hostIp: String = "",
    val port: Int = 54325,
)

class MultiplayerActivity : AppCompatActivity() {

    companion object {
        private val liveSessionRelayClient = StormInternetRelayClient()
    }

    private val ownedRelayClient = StormInternetRelayClient()
    private val relayClient: StormInternetRelayClient
        get() = if (SaturnRuntimeBridge.activeHandle != 0L && ownedHandle == 0L) liveSessionRelayClient else ownedRelayClient

    @Volatile
    private var ownedHandle: Long = 0L

    private fun resolveHandle(): Long {
        val active = SaturnRuntimeBridge.activeHandle
        if (active != 0L) return active
        if (ownedHandle == 0L && NativeCoreLoader.load()) {
            ownedHandle = runCatching { NativeSaturnCore.nativeCreate() }.getOrDefault(0L)
        }
        return ownedHandle
    }

    override fun onDestroy() {
        if (ownedHandle != 0L || SaturnRuntimeBridge.activeHandle == 0L) {
            ownedRelayClient.dispose()
        }
        val handle = ownedHandle
        if (handle != 0L) {
            runCatching { NativeCoreLoader.netplayStop(handle) }
            runCatching { NativeSaturnCore.nativeDestroy(handle) }
            ownedHandle = 0L
        }
        super.onDestroy()
    }

    @OptIn(ExperimentalLayoutApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        AppThemeManager.applyEdgeToEdgeTheme(this)
        super.onCreate(savedInstanceState)
        window.installImmersiveGuard()
        val prefs = getSharedPreferences("storm_saturn_multiplayer", Context.MODE_PRIVATE)
        val gameTitle = intent?.getStringExtra("game_title")?.takeIf { it.isNotBlank() } ?: "Sega Saturn"

        setContent {
            StormTheme {
                val colors = watermelon
                val accent = Color(AppThemeManager.getAccentColor())
                val scope = rememberCoroutineScope()

                var modeIdx by remember {
                    mutableIntStateOf(prefs.getInt("mp_mode", 0).coerceIn(0, 3))
                }
                var isHost by remember { mutableStateOf(prefs.getBoolean("mp_is_host", true)) }
                var roomCode by remember {
                    mutableStateOf(
                        prefs.getString("mp_room", null)?.takeIf { it.isNotBlank() }
                            ?: StormInternetRelayClient.generateRoomCode("SAT")
                    )
                }
                var hostIp by remember { mutableStateOf(prefs.getString("mp_ip", "127.0.0.1") ?: "127.0.0.1") }
                var portStr by remember { mutableStateOf(prefs.getString("mp_port", "54325") ?: "54325") }
                var activeSession by remember { mutableStateOf(false) }
                var statusNote by remember { mutableStateOf("") }
                var errorNote by remember { mutableStateOf("") }
                var discoveredRooms by remember { mutableStateOf<List<DiscoveredRoomUi>>(emptyList()) }
                var scanning by remember { mutableStateOf(false) }

                val currentMode = SaturnNetplayModeOption.fromIndex(modeIdx)

                DisposableEffect(Unit) {
                    onDispose {
                        if (ownedHandle != 0L || SaturnRuntimeBridge.activeHandle == 0L) {
                            relayClient.stopPump(closeIfHost = true)
                        }
                    }
                }

                fun refreshRooms() {
                    if (scanning) return
                    scanning = true
                    scope.launch {
                        val results = withContext(Dispatchers.IO) {
                            val list = mutableListOf<DiscoveredRoomUi>()
                            if (currentMode == SaturnNetplayModeOption.LAN) {
                                val lanRooms = NativeCoreLoader.netplayDiscoverLan(600)
                                lanRooms.forEach { raw ->
                                    val parts = raw.split("|")
                                    if (parts.size >= 6) {
                                        val ip = parts[0].trim()
                                        val port = parts[1].trim().toIntOrNull() ?: 54325
                                        val name = parts[2].trim().ifEmpty { ip }
                                        val game = parts[4].trim().ifEmpty { "Sega Saturn" }
                                        val players = parts[5].trim()
                                        list.add(
                                            DiscoveredRoomUi(
                                                title = name,
                                                subtitle = "LAN $ip:$port | $game ($players)",
                                                mode = SaturnNetplayModeOption.LAN,
                                                hostIp = ip,
                                                port = port,
                                            )
                                        )
                                    }
                                }
                            } else if (currentMode.usesSgwRelay) {
                                val sgwRooms = relayClient.listRooms(currentMode)
                                sgwRooms.forEach { room ->
                                    list.add(
                                        DiscoveredRoomUi(
                                            title = room.roomCode,
                                            subtitle = "${room.mode} | ${room.gameTitle} (${room.playerCount}/${room.maxPlayers})",
                                            mode = currentMode,
                                            roomCode = room.roomCode,
                                        )
                                    )
                                }
                            }
                            list
                        }
                        discoveredRooms = results
                        scanning = false
                    }
                }

                fun disconnectSession() {
                    scope.launch(Dispatchers.IO) {
                        relayClient.stopPump(closeIfHost = true)
                        val handle = ownedHandle.takeIf { it != 0L } ?: SaturnRuntimeBridge.activeHandle
                        if (handle != 0L) {
                            NativeCoreLoader.netplayStop(handle)
                        }
                        withContext(Dispatchers.Main) {
                            activeSession = false
                            statusNote = ""
                        }
                    }
                }

                fun startOrConnect(
                    targetMode: SaturnNetplayModeOption = currentMode,
                    hostRole: Boolean = isHost,
                    targetRoomCode: String = roomCode,
                    targetIp: String = hostIp,
                    targetPort: Int = portStr.toIntOrNull()?.coerceIn(1024, 65535) ?: 54325,
                ) {
                    errorNote = ""
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            val handle = resolveHandle()
                            relayClient.stopPump(closeIfHost = true)
                            if (handle != 0L) {
                                NativeCoreLoader.netplayStop(handle)
                            }
                            when (targetMode) {
                                SaturnNetplayModeOption.LOCAL -> {
                                    val rc = if (handle != 0L) NativeCoreLoader.netplayStartLocal(handle, gameTitle) else 0
                                    (rc == 0) to "LOCAL"
                                }
                                SaturnNetplayModeOption.LAN -> {
                                    val rc = if (handle == 0L) {
                                        0
                                    } else if (hostRole) {
                                        NativeCoreLoader.netplayStartLanHost(handle, gameTitle, targetRoomCode.ifBlank { "STORM-SATURN-01" }, targetPort)
                                    } else {
                                        NativeCoreLoader.netplayStartLanClient(handle, targetIp.ifBlank { "127.0.0.1" }, targetPort)
                                    }
                                    (rc == 0) to "$targetIp:$targetPort"
                                }
                                SaturnNetplayModeOption.INTERNET,
                                SaturnNetplayModeOption.LOCAL_OVER_INTERNET -> {
                                    val cleanCode = targetRoomCode.trim().uppercase().ifBlank {
                                        StormInternetRelayClient.generateRoomCode("SAT")
                                    }
                                    val peerId = StormInternetRelayClient.generatePeerId("sat")
                                    val okRelay = if (hostRole) {
                                        relayClient.createRoom(targetMode, cleanCode, gameTitle, 2, peerId)
                                    } else {
                                        relayClient.joinRoom(cleanCode, peerId, targetMode)
                                    }
                                    if (!okRelay) {
                                        false to cleanCode
                                    } else {
                                        val nativeMode = targetMode.toNativeMode(hostRole)
                                        val slot = if (hostRole) 0 else 1
                                        if (handle != 0L) {
                                            NativeCoreLoader.netplayStartInternet(handle, nativeMode, cleanCode, slot, gameTitle)
                                            if (ownedHandle == 0L && SaturnRuntimeBridge.activeHandle == handle) {
                                                SaturnRuntimeBridge.onSessionDetachStop = {
                                                    liveSessionRelayClient.stopPump(closeIfHost = true)
                                                    runCatching { NativeCoreLoader.netplayStop(handle) }
                                                }
                                            }
                                        }
                                        relayClient.startNativePump(handle)
                                        true to cleanCode
                                    }
                                }
                            }
                        }
                        if (result.first) {
                            activeSession = true
                            roomCode = result.second
                            statusNote = result.second
                        } else {
                            activeSession = false
                            errorNote = getString(R.string.mp_error_connect)
                        }
                    }
                }

                Surface(color = colors.bg, modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .systemBarsPadding(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.multiplayer),
                                color = colors.text,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { runCatching { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) } }) {
                                Icon(Icons.Filled.Wifi, contentDescription = stringResource(R.string.settings), tint = accent)
                            }
                        }
                        WatermelonRowSeparator()

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.line, RoundedCornerShape(16.dp))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.Groups, contentDescription = null, tint = accent)
                                Text(
                                    text = stringResource(R.string.mp_hub_title),
                                    color = colors.text,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }

                            val modeLabels = listOf(
                                stringResource(R.string.mp_mode_local_multi),
                                stringResource(R.string.mp_mode_lan_net),
                                stringResource(R.string.mp_mode_internet_relay),
                                stringResource(R.string.mp_mode_local_over_internet),
                            )
                            Text(
                                text = if (activeSession) {
                                    stringResource(R.string.mp_status_active_fmt, modeLabels[modeIdx], statusNote.ifBlank { roomCode })
                                } else {
                                    stringResource(R.string.mp_status_idle)
                                },
                                color = if (activeSession) colors.green else colors.text2,
                                fontSize = 13.sp,
                            )
                            if (errorNote.isNotEmpty()) {
                                Text(
                                    text = errorNote,
                                    color = colors.red,
                                    fontSize = 12.5.sp,
                                )
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                modeLabels.forEachIndexed { idx, lbl ->
                                    val sel = idx == modeIdx
                                    Text(
                                        text = lbl,
                                        color = if (sel) Color.White else colors.text2,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (sel) accent else colors.bg)
                                            .border(1.dp, if (sel) accent else colors.line, RoundedCornerShape(10.dp))
                                            .clickable {
                                                modeIdx = idx
                                                prefs.edit().putInt("mp_mode", idx).apply()
                                            }
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                    )
                                }
                            }

                            if (currentMode != SaturnNetplayModeOption.LOCAL) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    listOf(true to R.string.mp_role_host, false to R.string.mp_role_join).forEach { (roleHost, strRes) ->
                                        val sel = isHost == roleHost
                                        Text(
                                            text = stringResource(strRes),
                                            color = if (sel) Color.White else colors.text2,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (sel) accent else colors.bg)
                                                .clickable {
                                                    isHost = roleHost
                                                    prefs.edit().putBoolean("mp_is_host", roleHost).apply()
                                                }
                                                .padding(horizontal = 10.dp, vertical = 9.dp),
                                        )
                                    }
                                }
                            }

                            if (currentMode == SaturnNetplayModeOption.LAN || currentMode.usesSgwRelay) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    OutlinedTextField(
                                        value = roomCode,
                                        onValueChange = {
                                            roomCode = it.uppercase()
                                            prefs.edit().putString("mp_room", roomCode).apply()
                                        },
                                        label = {
                                            Text(
                                                stringResource(
                                                    if (currentMode.usesSgwRelay) R.string.mp_room_code_label else R.string.mp_room_label
                                                )
                                            )
                                        },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (currentMode.usesSgwRelay) {
                                        Text(
                                            text = stringResource(R.string.mp_btn_generate_code),
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(accent)
                                                .clickable {
                                                    roomCode = StormInternetRelayClient.generateRoomCode("SAT")
                                                    prefs.edit().putString("mp_room", roomCode).apply()
                                                }
                                                .padding(horizontal = 12.dp, vertical = 14.dp),
                                        )
                                    }
                                }
                            }

                            if (currentMode == SaturnNetplayModeOption.LAN) {
                                if (!isHost) {
                                    OutlinedTextField(
                                        value = hostIp,
                                        onValueChange = { hostIp = it; prefs.edit().putString("mp_ip", it).apply() },
                                        label = { Text(stringResource(R.string.mp_host_ip_label)) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                OutlinedTextField(
                                    value = portStr,
                                    onValueChange = { portStr = it.filter(Char::isDigit).take(5); prefs.edit().putString("mp_port", portStr).apply() },
                                    label = { Text(stringResource(R.string.mp_port_label)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = stringResource(if (activeSession) R.string.mp_btn_disconnect else R.string.mp_btn_connect),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(accent)
                                        .clickable {
                                            if (activeSession) disconnectSession() else startOrConnect()
                                        }
                                        .padding(vertical = 12.dp, horizontal = 14.dp),
                                )
                                if (currentMode != SaturnNetplayModeOption.LOCAL) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(colors.bg)
                                            .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                                            .clickable { refreshRooms() }
                                            .padding(vertical = 12.dp, horizontal = 14.dp),
                                    ) {
                                        Icon(Icons.Filled.Refresh, contentDescription = null, tint = accent)
                                        Text(
                                            text = stringResource(R.string.mp_btn_scan_rooms),
                                            color = colors.text,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                        )
                                    }
                                }
                            }
                        }

                        if (currentMode != SaturnNetplayModeOption.LOCAL) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(colors.surface)
                                    .border(1.dp, colors.line, RoundedCornerShape(16.dp))
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.mp_rooms_list_title),
                                    color = colors.text,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (discoveredRooms.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.mp_rooms_empty),
                                        color = colors.text2,
                                        fontSize = 12.5.sp,
                                    )
                                } else {
                                    discoveredRooms.forEach { room ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(colors.bg)
                                                .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                                                .clickable {
                                                    isHost = false
                                                    if (room.roomCode.isNotBlank()) roomCode = room.roomCode
                                                    if (room.hostIp.isNotBlank()) hostIp = room.hostIp
                                                    portStr = room.port.toString()
                                                    startOrConnect(
                                                        targetMode = room.mode,
                                                        hostRole = false,
                                                        targetRoomCode = room.roomCode.ifBlank { room.title },
                                                        targetIp = room.hostIp,
                                                        targetPort = room.port,
                                                    )
                                                }
                                                .padding(12.dp),
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(room.title, color = colors.text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                                Text(room.subtitle, color = colors.text2, fontSize = 11.5.sp)
                                            }
                                            Text(
                                                text = stringResource(R.string.mp_role_join),
                                                color = accent,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        }
                        WatermelonRowSeparator()
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.bg)
                                .padding(vertical = if (androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }) 4.dp else 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            UnifiedBackButton(onClick = { finish() })
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        window.applyImmersiveFullscreen()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) window.applyImmersiveFullscreen()
    }
}
