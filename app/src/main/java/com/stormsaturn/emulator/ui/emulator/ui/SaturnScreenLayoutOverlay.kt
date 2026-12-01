package com.stormsaturn.emulator.ui.emulator.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.VideogameAsset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.SaturnAspectRatio
import com.stormsaturn.emulator.domain.model.layout.LayoutConfiguration
import com.stormsaturn.emulator.ui.common.UnifiedBackButton
import com.stormsaturn.emulator.ui.common.bouncingClickable
import com.stormsaturn.emulator.ui.theme.AppThemeManager
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import com.stormsaturn.emulator.ui.theme.watermelon
import java.util.UUID

@Composable
fun SaturnScreenLayoutOverlay(
    currentAspectRatio: SaturnAspectRatio,
    currentOrientationLock: String,
    availableLayouts: List<LayoutConfiguration>,
    activeLayoutId: UUID,
    onAspectRatioSelected: (SaturnAspectRatio) -> Unit,
    onOrientationLockSelected: (String) -> Unit,
    onLayoutSelected: (UUID) -> Unit,
    onOpenLayoutEditor: () -> Unit,
    onOpenSkinPicker: () -> Unit,
    onOpenButtonThemePicker: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = watermelon
    var selectedAspect by remember(currentAspectRatio) { mutableStateOf(currentAspectRatio) }
    var selectedOrientation by remember(currentOrientationLock) { mutableStateOf(currentOrientationLock) }
    var selectedLayoutId by remember(activeLayoutId) { mutableStateOf(activeLayoutId) }

    BackHandler(onBack = onDismiss)

    val aspectLabel: (SaturnAspectRatio) -> String = { ar ->
        when (ar) {
            SaturnAspectRatio.RATIO_4_3 -> context.getString(R.string.saturn_aspect_4_3)
            SaturnAspectRatio.RATIO_16_9 -> context.getString(R.string.saturn_aspect_16_9)
            SaturnAspectRatio.RATIO_16_10 -> context.getString(R.string.saturn_aspect_16_10)
            SaturnAspectRatio.INTEGER -> context.getString(R.string.saturn_aspect_integer)
            SaturnAspectRatio.STRETCH -> context.getString(R.string.saturn_aspect_stretch)
            SaturnAspectRatio.CUSTOM -> context.getString(R.string.saturn_aspect_custom)
        }
    }

    val orientationChoices = listOf(
        AppThemeManager.ORIENTATION_AUTO to stringResource(R.string.saturn_orientation_auto),
        AppThemeManager.ORIENTATION_PORTRAIT to stringResource(R.string.saturn_orientation_portrait),
        AppThemeManager.ORIENTATION_LANDSCAPE to stringResource(R.string.saturn_orientation_landscape),
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.80f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.line, RoundedCornerShape(20.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Filled.AspectRatio, contentDescription = null, tint = colors.green, modifier = Modifier.size(22.dp))
                    Text(
                        text = stringResource(R.string.screen_layout),
                        fontFamily = SpaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = colors.text,
                    )
                }

                // 1. Aspect Ratio Section
                OverlaySectionLabel(stringResource(R.string.saturn_aspect_ratio_title))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SaturnAspectRatio.entries.forEach { ratio ->
                        val active = ratio == selectedAspect
                        OverlayChoiceRow(
                            label = aspectLabel(ratio),
                            selected = active,
                        ) {
                            selectedAspect = ratio
                            onAspectRatioSelected(ratio)
                        }
                    }
                }

                // 2. Orientation Lock Section
                OverlaySectionLabel(stringResource(R.string.saturn_screen_orientation_lock))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    orientationChoices.forEach { (key, title) ->
                        val active = key == selectedOrientation
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) colors.green.copy(alpha = 0.16f) else colors.surface2)
                                .border(1.dp, if (active) colors.green else colors.line, RoundedCornerShape(10.dp))
                                .bouncingClickable {
                                    selectedOrientation = key
                                    onOrientationLockSelected(key)
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = title,
                                fontFamily = SpaceGrotesk,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) colors.green else colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // 3. Available Layouts Section
                if (availableLayouts.isNotEmpty()) {
                    OverlaySectionLabel(stringResource(R.string.saturn_choose_layout))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        availableLayouts.forEach { layout ->
                            val lid = layout.id ?: LayoutConfiguration.DEFAULT_ID
                            val active = lid == selectedLayoutId
                            OverlayChoiceRow(
                                label = layout.name?.ifBlank { stringResource(R.string.default_layout_name) }
                                    ?: stringResource(R.string.default_layout_name),
                                selected = active,
                            ) {
                                selectedLayoutId = lid
                                onLayoutSelected(lid)
                            }
                        }
                    }
                }

                // 4. Visual Customizers (Editor / 3D Skin / Button Theme)
                Spacer(modifier = Modifier.height(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OverlayActionButton(
                        icon = Icons.Filled.Edit,
                        label = stringResource(R.string.saturn_edit_layout),
                        accent = colors.green,
                        onClick = onOpenLayoutEditor,
                    )
                    OverlayActionButton(
                        icon = Icons.Filled.Palette,
                        label = stringResource(R.string.saturn_skin_picker_title),
                        accent = colors.text,
                        onClick = onOpenSkinPicker,
                    )
                    OverlayActionButton(
                        icon = Icons.Filled.VideogameAsset,
                        label = stringResource(R.string.button_color_theme_title),
                        accent = colors.text,
                        onClick = onOpenButtonThemePicker,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            UnifiedBackButton(onClick = onDismiss)
        }
    }
}

@Composable
private fun OverlaySectionLabel(text: String) {
    val colors = watermelon
    Text(
        text = text.uppercase(),
        fontFamily = WatermelonMono,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        color = colors.text3,
        modifier = Modifier.padding(top = 14.dp, bottom = 7.dp, start = 2.dp),
    )
}

@Composable
private fun OverlayChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = watermelon
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.green.copy(alpha = 0.14f) else colors.surface2)
            .border(1.dp, if (selected) colors.green else colors.line, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            fontFamily = SpaceGrotesk,
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) colors.green else colors.text,
        )
        if (selected) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = colors.green, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun OverlayActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
) {
    val colors = watermelon
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface2)
            .border(1.dp, colors.line, RoundedCornerShape(12.dp))
            .bouncingClickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(19.dp))
        Text(
            text = label,
            fontFamily = SpaceGrotesk,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.text,
        )
    }
}
