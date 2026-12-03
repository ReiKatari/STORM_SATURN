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
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.ui.theme.AppThemeManager
import com.stormsaturn.emulator.ui.theme.StormTheme
import com.stormsaturn.emulator.ui.theme.watermelon

class MultiplayerActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        AppThemeManager.applyEdgeToEdgeTheme(this)
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("storm_saturn_multiplayer", Context.MODE_PRIVATE)
        setContent {
            StormTheme {
                val colors = watermelon
                val accent = Color(AppThemeManager.getAccentColor())
                var modeIdx by remember { mutableIntStateOf(prefs.getInt("mp_mode", 0)) }
                var roomCode by remember { mutableStateOf(prefs.getString("mp_room", "STORM-SATURN-01") ?: "STORM-SATURN-01") }
                var hostIp by remember { mutableStateOf(prefs.getString("mp_ip", "127.0.0.1") ?: "127.0.0.1") }
                var portStr by remember { mutableStateOf(prefs.getString("mp_port", "55435") ?: "55435") }
                var activeSession by remember { mutableStateOf(false) }

                Surface(color = colors.bg, modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .systemBarsPadding()
                            .padding(16.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            IconButton(onClick = { finish() }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = colors.text)
                            }
                            Text(
                                text = stringResource(R.string.multiplayer),
                                color = colors.text,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { runCatching { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) } }) {
                                Icon(Icons.Filled.Wifi, contentDescription = null, tint = accent)
                            }
                        }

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
                            Text(
                                text = if (activeSession) "${stringResource(R.string.mp_status_ready)} ($roomCode @ $hostIp:$portStr)" else stringResource(R.string.mp_status_idle),
                                color = if (activeSession) colors.green else colors.text2,
                                fontSize = 13.sp,
                            )

                            val modes = listOf(
                                stringResource(R.string.mp_mode_host),
                                stringResource(R.string.mp_mode_join),
                                stringResource(R.string.mp_mode_netlink),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                modes.forEachIndexed { idx, lbl ->
                                    val sel = idx == modeIdx
                                    Text(
                                        text = lbl,
                                        color = if (sel) Color.White else colors.text2,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (sel) accent else colors.bg)
                                            .clickable {
                                                modeIdx = idx
                                                prefs.edit().putInt("mp_mode", idx).apply()
                                            }
                                            .padding(horizontal = 10.dp, vertical = 9.dp),
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = roomCode,
                                onValueChange = { roomCode = it; prefs.edit().putString("mp_room", it).apply() },
                                label = { Text(stringResource(R.string.mp_room_label)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = hostIp,
                                onValueChange = { hostIp = it; prefs.edit().putString("mp_ip", it).apply() },
                                label = { Text(stringResource(R.string.mp_host_ip_label)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = portStr,
                                onValueChange = { portStr = it; prefs.edit().putString("mp_port", it).apply() },
                                label = { Text(stringResource(R.string.mp_port_label)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )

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
                                        .clickable { activeSession = !activeSession }
                                        .padding(vertical = 12.dp, horizontal = 14.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
