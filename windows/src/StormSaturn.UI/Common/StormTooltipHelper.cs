// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia.Controls;

namespace StormSaturn.UI.Common;

/// <summary>
/// Standardized Avalonia ToolTip wiring for STORM SATURN desktop controls.
/// Applies consistent show delay (350 ms) and top placement across settings, modals, and pause overlays.
/// </summary>
public static class StormTooltipHelper
{
    public const int DefaultShowDelayMs = 350;

    public static void SetTip(
        Control? control,
        string? text,
        PlacementMode placement = PlacementMode.Top,
        int showDelayMs = DefaultShowDelayMs)
    {
        if (control == null) return;
        string? clean = string.IsNullOrWhiteSpace(text) ? null : text.Trim();
        if (clean == null)
        {
            ToolTip.SetTip(control, null);
            return;
        }
        ToolTip.SetTip(control, clean);
        ToolTip.SetShowDelay(control, Math.Max(0, showDelayMs));
        ToolTip.SetPlacement(control, placement);
    }

    public static T WithTip<T>(
        this T control,
        string? text,
        PlacementMode placement = PlacementMode.Top,
        int showDelayMs = DefaultShowDelayMs) where T : Control
    {
        SetTip(control, text, placement, showDelayMs);
        return control;
    }
}
