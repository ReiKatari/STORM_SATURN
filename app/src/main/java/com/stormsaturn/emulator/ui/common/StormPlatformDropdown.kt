package com.stormsaturn.emulator.ui.common

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.stormsaturn.emulator.ui.theme.AppThemeManager
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import com.stormsaturn.emulator.ui.theme.watermelon

data class StormDropdownOption<T>(
    val value: T,
    val label: String,
    @DrawableRes val iconRes: Int? = null,
    val vectorIcon: ImageVector? = null,
    val count: Int? = null,
)

@Composable
fun StormDropdownPopupImmersiveEffect() {
    val view = LocalView.current
    SideEffect {
        val w = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(w, view).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}

@Composable
fun <T> StormIconDropdown(
    selectedValue: T,
    options: List<StormDropdownOption<T>>,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    isActive: Boolean = false,
    accentColor: Color = Color(AppThemeManager.getAccentColor()),
    iconOnlyTrigger: Boolean = false,
) = StormPlatformDropdown(
    selectedValue = selectedValue,
    options = options,
    onSelected = onSelected,
    modifier = modifier,
    isActive = isActive,
    accentColor = accentColor,
    iconOnlyTrigger = iconOnlyTrigger,
)

@Composable
fun <T> StormPlatformDropdown(
    selectedValue: T,
    options: List<StormDropdownOption<T>>,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    isActive: Boolean = false,
    accentColor: Color = Color(AppThemeManager.getAccentColor()),
    iconOnlyTrigger: Boolean = false,
) {
    if (options.isEmpty()) return
    val colors = watermelon
    var expanded by remember { mutableStateOf(false) }
    val activeOption = options.firstOrNull { it.value == selectedValue } ?: options.first()
    val shape = RoundedCornerShape(12.dp)

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (iconOnlyTrigger) 40.dp else 42.dp)
                .clip(shape)
                .background(if (isActive) accentColor.copy(alpha = 0.16f) else colors.surface2)
                .border(1.dp, if (isActive) accentColor else colors.line, shape)
                .clickable { expanded = true }
                .padding(horizontal = if (iconOnlyTrigger) 8.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (iconOnlyTrigger) {
                Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
            } else {
                Arrangement.spacedBy(8.dp)
            },
        ) {
            StormOptionLeadingIcon(
                iconRes = activeOption.iconRes,
                vectorIcon = activeOption.vectorIcon,
                tint = if (isActive) accentColor else colors.text2,
                iconSize = if (iconOnlyTrigger) 24.dp else 20.dp,
                contentDescription = if (iconOnlyTrigger) activeOption.label else null,
            )
            if (!iconOnlyTrigger) {
                Text(
                    text = activeOption.label,
                    color = if (isActive) accentColor else colors.text,
                    fontFamily = SpaceGrotesk,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (activeOption.count != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isActive) accentColor.copy(alpha = 0.20f) else colors.bg)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = activeOption.count.toString(),
                            color = if (isActive) accentColor else colors.text3,
                            fontFamily = WatermelonMono,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            Icon(
                imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = colors.text3,
                modifier = Modifier.size(if (iconOnlyTrigger) 16.dp else 18.dp),
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .background(colors.surface)
                .border(1.dp, colors.line, RoundedCornerShape(12.dp)),
        ) {
            StormDropdownPopupImmersiveEffect()
            options.forEach { opt ->
                val isSelected = opt.value == selectedValue
                DropdownMenuItem(
                    onClick = {
                        expanded = false
                        onSelected(opt.value)
                    },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        StormOptionLeadingIcon(
                            iconRes = opt.iconRes,
                            vectorIcon = opt.vectorIcon,
                            tint = if (isSelected) accentColor else colors.text2,
                        )
                        Text(
                            text = opt.label,
                            color = if (isSelected) accentColor else colors.text,
                            fontFamily = SpaceGrotesk,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (opt.count != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (isSelected) accentColor.copy(alpha = 0.18f) else colors.surface2)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = opt.count.toString(),
                                    color = if (isSelected) accentColor else colors.text3,
                                    fontFamily = WatermelonMono,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StormOptionLeadingIcon(
    @DrawableRes iconRes: Int?,
    vectorIcon: ImageVector?,
    tint: Color,
    iconSize: Dp = 20.dp,
    contentDescription: String? = null,
) {
    when {
        iconRes != null -> {
            Image(
                painter = painterResource(id = iconRes),
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(iconSize)
                    .clip(RoundedCornerShape(5.dp)),
            )
        }
        vectorIcon != null -> {
            Icon(
                imageVector = vectorIcon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}
