// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Controls.Primitives;
using Avalonia.Input;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Platform.Storage;
using Avalonia.Threading;
using Storm.AuroraFluid.Kit.Controls;
using Storm.AuroraFluid.Kit.Icons;
using Storm.AuroraFluid.Kit.Services;
using StormSaturn.Core.Configuration;
using StormSaturn.Core.Localization;
using StormSaturn.Core.Native;
using StormSaturn.Core.Subsystems;
using StormSaturn.UI.Common;

namespace StormSaturn.UI.Views.Emulation;

/// <summary>
/// Shared Image Bezels selector (Saturn / V-Saturn / ST-V system tabs, Off/Auto toggles,
/// Brightness slider, PNG/WebP/CFG import, and thumbnail gallery) reused across
/// SkinsGalleryView and SettingsView.
/// </summary>
public static class ImageBezelSelectorPanel
{
    public static Control Build(
        SaturnPlatformKind initialPlatform,
        Control pickerHost,
        bool compactMode,
        Action<SaturnPlatformKind>? onPlatformTabChanged,
        Action onChanged)
    {
        var activePlat = initialPlatform;
        var host = new StackPanel { Spacing = 10 };

        void Rebuild()
        {
            host.Children.Clear();
            var s = StormSaturnUiState.Instance.Settings;
            var bezels = BezelCatalogService.Instance.GetBezelsForPlatform(activePlat);
            string activeKey = s.GetEffectiveImageBezelForPlatform(activePlat);

            // Header + System Tabs + Import PNG/WebP/CFG button
            var hdrGrid = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto"), ColumnSpacing = 10 };
            hdrGrid.Children.Add(new TextBlock
            {
                Text = LocalizationService.T("SecImageBezelsTitle"),
                FontSize = 12,
                FontWeight = FontWeight.Bold,
                Foreground = StormThemeBrushes.Accent,
                VerticalAlignment = VerticalAlignment.Center,
                TextWrapping = TextWrapping.Wrap
            });

            var importBtn = new AuroraVolumetricButton
            {
                Height = 30,
                Padding = new Thickness(12, 0),
                Cursor = new Cursor(StandardCursorType.Hand)
            };
            var impStack = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 6, VerticalAlignment = VerticalAlignment.Center };
            impStack.Children.Add(new AuroraVectorIcon { Kind = AuroraIconKind.ImportBox, Size = 13, VerticalAlignment = VerticalAlignment.Center });
            impStack.Children.Add(new TextBlock
            {
                Text = LocalizationService.T("BtnImportBezel"),
                FontSize = 11,
                FontWeight = FontWeight.SemiBold,
                Foreground = StormThemeBrushes.PrimaryText,
                VerticalAlignment = VerticalAlignment.Center
            });
            importBtn.Content = impStack;
            importBtn.Click += async (_, _) =>
            {
                var top = TopLevel.GetTopLevel(pickerHost);
                if (top?.StorageProvider == null) return;
                var files = await top.StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions
                {
                    Title = LocalizationService.T("BezelImportPickerTitle"),
                    AllowMultiple = false,
                    FileTypeFilter =
                    [
                        new FilePickerFileType("Bezels (.png, .webp, .cfg)") { Patterns = ["*.png", "*.webp", "*.cfg"] }
                    ]
                });
                string? path = files.Count > 0 ? files[0].TryGetLocalPath() : null;
                if (string.IsNullOrWhiteSpace(path)) return;

                var imported = BezelCatalogService.Instance.ImportCustomBezel(path);
                if (imported != null)
                {
                    s.SetImageBezelForPlatform(activePlat, imported.Id);
                    StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
                    StormSaturnUiState.Instance.SaveSettings();
                    StormSaturnUiState.Instance.NotifyStatus(LocalizationService.F("BezelImportSuccessFmt", imported.Title));
                    Dispatcher.UIThread.Post(() =>
                    {
                        Rebuild();
                        onChanged();
                    });
                }
                else
                {
                    StormSaturnUiState.Instance.NotifyStatus(LocalizationService.T("BezelImportFailed"));
                }
            };
            hdrGrid.Children.Add(importBtn);
            Grid.SetColumn(importBtn, 1);
            host.Children.Add(hdrGrid);

            // System tabs: Saturn / V-Saturn / ST-V
            var sysRow = new WrapPanel { Orientation = Orientation.Horizontal };
            (SaturnPlatformKind Plat, string Label, Color Accent)[] tabs =
            [
                (SaturnPlatformKind.SegaSaturn, "Saturn", Color.Parse("#3B82F6")),
                (SaturnPlatformKind.VictorVSaturn, "V-Saturn", Color.Parse("#0D9488")),
                (SaturnPlatformKind.SegaStv, "ST-V", Color.Parse("#EC4899")),
            ];
            foreach (var tab in tabs)
            {
                bool sel = activePlat == tab.Plat;
                var pill = new Border
                {
                    Height = 28,
                    Margin = new Thickness(0, 0, 8, 4),
                    Padding = new Thickness(12, 2),
                    CornerRadius = new CornerRadius(8),
                    Background = sel ? new SolidColorBrush(Color.FromArgb(190, tab.Accent.R, tab.Accent.G, tab.Accent.B)) : StormThemeBrushes.RowSurface,
                    BorderBrush = new SolidColorBrush(sel ? tab.Accent : Color.FromArgb(80, tab.Accent.R, tab.Accent.G, tab.Accent.B)),
                    BorderThickness = new Thickness(1),
                    Cursor = new Cursor(StandardCursorType.Hand),
                    Child = new TextBlock
                    {
                        Text = tab.Label,
                        FontSize = 11.5,
                        FontWeight = FontWeight.Bold,
                        Foreground = sel ? Brushes.White : StormThemeBrushes.BodyText,
                        VerticalAlignment = VerticalAlignment.Center
                    }
                };
                var capturedPlat = tab.Plat;
                pill.PointerPressed += (_, _) =>
                {
                    AuroraTactileFeedbackService.Instance.PlayClick();
                    activePlat = capturedPlat;
                    onPlatformTabChanged?.Invoke(capturedPlat);
                    Rebuild();
                };
                sysRow.Children.Add(pill);
            }
            host.Children.Add(sysRow);

            // Off / Enable toggle + Auto per system toggle
            var enableToggle = new AuroraNeonCheckBox
            {
                Label = LocalizationService.T("ChkEnableImageBezel"),
                IsChecked = s.EnableImageBezel
            };
            enableToggle.IsCheckedChanged += (_, v) =>
            {
                s.SetImageBezelEnabled(v, activePlat);
                StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
                StormSaturnUiState.Instance.SaveSettings();
                Dispatcher.UIThread.Post(() =>
                {
                    Rebuild();
                    onChanged();
                });
            };
            host.Children.Add(enableToggle);

            var autoToggle = new AuroraNeonCheckBox
            {
                Label = LocalizationService.T("ChkBezelAutoPerSystem"),
                IsChecked = s.BezelAutoPerSystem
            };
            autoToggle.IsCheckedChanged += (_, v) =>
            {
                s.BezelAutoPerSystem = v;
                StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
                StormSaturnUiState.Instance.SaveSettings();
                Dispatcher.UIThread.Post(() =>
                {
                    Rebuild();
                    onChanged();
                });
            };
            host.Children.Add(autoToggle);

            // Brightness slider (30..100%)
            var brightLabel = new TextBlock
            {
                Text = $"{LocalizationService.T("LblBezelBrightness")}: {s.BezelBrightness}%",
                FontSize = 11.5,
                Foreground = StormThemeBrushes.BodyText,
                VerticalAlignment = VerticalAlignment.Center
            };
            var brightSlider = new AuroraVolumetricSlider
            {
                Minimum = 30,
                Maximum = 100,
                Value = Math.Clamp(s.BezelBrightness, 30, 100),
                Height = 22
            };
            brightSlider.ValueChanged += (_, v) =>
            {
                int val = Math.Clamp((int)Math.Round(v), 30, 100);
                s.BezelBrightness = val;
                brightLabel.Text = $"{LocalizationService.T("LblBezelBrightness")}: {val}%";
                StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
                StormSaturnUiState.Instance.SaveSettings();
            };
            var brightGrid = new Grid { RowDefinitions = new RowDefinitions("Auto,Auto"), Margin = new Thickness(0, 2) };
            brightGrid.Children.Add(brightLabel);
            brightGrid.Children.Add(brightSlider);
            Grid.SetRow(brightSlider, 1);
            host.Children.Add(brightGrid);

            // Thumbnail Gallery (Off + Curated + Custom)
            int tileW = compactMode ? 140 : 168;
            int imgW = compactMode ? 126 : 152;
            int imgH = compactMode ? 72 : 86;

            var wrap = new WrapPanel { Orientation = Orientation.Horizontal };
            wrap.Children.Add(CreateBezelTile(activePlat, null, LocalizationService.T("BezelOffLabel"), string.IsNullOrEmpty(activeKey), tileW, imgW, imgH, () =>
            {
                s.SetImageBezelForPlatform(activePlat, string.Empty);
                s.EnableImageBezel = false;
                StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
                StormSaturnUiState.Instance.SaveSettings();
                Dispatcher.UIThread.Post(() =>
                {
                    Rebuild();
                    onChanged();
                });
            }));

            foreach (var entry in bezels)
            {
                var captured = entry;
                bool sel = string.Equals(captured.Id, activeKey, StringComparison.OrdinalIgnoreCase);
                wrap.Children.Add(CreateBezelTile(activePlat, captured, captured.Title, sel, tileW, imgW, imgH, () =>
                {
                    s.SetImageBezelForPlatform(activePlat, captured.Id);
                    StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
                    StormSaturnUiState.Instance.SaveSettings();
                    Dispatcher.UIThread.Post(() =>
                    {
                        Rebuild();
                        onChanged();
                    });
                }));
            }

            if (compactMode)
            {
                host.Children.Add(new ScrollViewer
                {
                    MaxHeight = 240,
                    HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled,
                    VerticalScrollBarVisibility = ScrollBarVisibility.Auto,
                    Content = wrap
                });
            }
            else
            {
                host.Children.Add(wrap);
            }
        }

        Rebuild();
        return host;
    }

    private static Border CreateBezelTile(
        SaturnPlatformKind platform,
        BezelEntry? entry,
        string title,
        bool isSelected,
        int tileW,
        int imgW,
        int imgH,
        Action onSelect)
    {
        var accent = StormThemeBrushes.AccentPrimaryColor;
        var tile = new Border
        {
            Width = tileW,
            Margin = new Thickness(0, 0, 8, 8),
            Padding = new Thickness(6),
            CornerRadius = new CornerRadius(10),
            Background = isSelected ? StormThemeBrushes.HoverSurface : StormThemeBrushes.RowSurface,
            BorderBrush = isSelected ? new SolidColorBrush(accent) : StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(isSelected ? 2 : 1),
            Cursor = new Cursor(StandardCursorType.Hand)
        };

        var stack = new StackPanel { Spacing = 5 };
        stack.Children.Add(new Border
        {
            Width = imgW,
            Height = imgH,
            CornerRadius = new CornerRadius(6),
            ClipToBounds = true,
            Child = new Image
            {
                Width = imgW,
                Height = imgH,
                Stretch = Stretch.UniformToFill,
                Source = SaturnSkinCanvasControl.RenderBezelPreviewBitmap(imgW, imgH, platform, entry)
            }
        });
        stack.Children.Add(new TextBlock
        {
            Text = title,
            FontSize = 10.5,
            FontWeight = isSelected ? FontWeight.Bold : FontWeight.SemiBold,
            Foreground = StormThemeBrushes.PrimaryText,
            HorizontalAlignment = HorizontalAlignment.Center,
            TextTrimming = TextTrimming.CharacterEllipsis
        });

        tile.Child = stack;
        tile.PointerPressed += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            onSelect();
        };
        return tile;
    }
}
