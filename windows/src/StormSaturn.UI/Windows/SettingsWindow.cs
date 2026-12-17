// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Storm.AuroraFluid.Kit.Platform;
using Storm.AuroraFluid.Kit.Themes;
using StormSaturn.Core.Localization;
using StormSaturn.UI.Views.Settings;

namespace StormSaturn.UI.Windows;

public sealed class SettingsWindow : Window
{
    public SettingsWindow()
    {
        Title = $"STORM SATURN {LocalizationService.AppVersion} - {LocalizationService.T("MenuSettings")}";
        MinWidth = 980;
        MinHeight = 640;
        Width = 1180;
        Height = 760;
        WindowStartupLocation = WindowStartupLocation.CenterOwner;
        Background = AuroraThemeManager.Instance.CurrentTheme.BackgroundBrush;
        Content = new SettingsView();

        Opened += (_, _) =>
        {
            nint hwnd = TryGetPlatformHandle()?.Handle ?? IntPtr.Zero;
            if (hwnd != IntPtr.Zero)
            {
                AuroraWin32Interop.ApplyDwmDarkMode(hwnd, AuroraThemeManager.Instance.CurrentTheme.IsDark, enableMica: true);
            }
        };
    }
}
