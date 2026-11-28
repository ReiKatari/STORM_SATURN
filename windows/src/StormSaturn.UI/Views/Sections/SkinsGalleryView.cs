// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Threading;
using Storm.AuroraFluid.Kit.Services;
using StormSaturn.Core.Configuration;
using StormSaturn.Core.Localization;
using StormSaturn.UI.Common;
using StormSaturn.UI.Views.Emulation;

namespace StormSaturn.UI.Views.Sections;

/// <summary>
/// Interactive visual gallery for all 30 Sega Saturn 3D Console Skins and 34 Button Themes.
/// </summary>
public sealed class SkinsGalleryView : Grid
{
    private readonly WrapPanel _skinsWrap = new() { Orientation = Orientation.Horizontal };
    private readonly WrapPanel _buttonsWrap = new() { Orientation = Orientation.Horizontal };
    private readonly TextBlock _headerTitle;
    private readonly TextBlock _skinsTitle;
    private readonly TextBlock _buttonsTitle;

    public SkinsGalleryView()
    {
        Margin = new Thickness(16, 8, 16, 12);
        RowDefinitions = new RowDefinitions("Auto,*");

        _headerTitle = new TextBlock
        {
            Text = LocalizationService.T("SkinsGalleryTitle"),
            FontSize = 18,
            FontWeight = FontWeight.Black,
            Foreground = StormThemeBrushes.PrimaryText,
            Margin = new Thickness(0, 0, 0, 10)
        };
        Children.Add(_headerTitle);

        _skinsTitle = new TextBlock { Text = LocalizationService.T("SkinsGalleryShells"), FontSize = 14, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.Accent };
        _buttonsTitle = new TextBlock { Text = LocalizationService.T("SkinsGalleryButtons"), FontSize = 14, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.Accent, Margin = new Thickness(0, 10, 0, 0) };

        var stack = new StackPanel { Spacing = 14 };
        stack.Children.Add(_skinsTitle);
        stack.Children.Add(_skinsWrap);
        stack.Children.Add(_buttonsTitle);
        stack.Children.Add(_buttonsWrap);

        var scroll = new ScrollViewer { Content = stack, Padding = new Thickness(0, 0, 10, 14) };
        Children.Add(scroll);
        Grid.SetRow(scroll, 1);

        LocalizationService.LanguageChanged += _ => Dispatcher.UIThread.Post(ApplyLocalization);
        StormThemeBrushes.BindTheme(this, () =>
        {
            _headerTitle.Foreground = StormThemeBrushes.PrimaryText;
            _skinsTitle.Foreground = StormThemeBrushes.Accent;
            _buttonsTitle.Foreground = StormThemeBrushes.Accent;
            RefreshBody();
        });
        RefreshBody();
    }

    private void ApplyLocalization()
    {
        _headerTitle.Text = LocalizationService.T("SkinsGalleryTitle");
        _skinsTitle.Text = LocalizationService.T("SkinsGalleryShells");
        _buttonsTitle.Text = LocalizationService.T("SkinsGalleryButtons");
        RefreshBody();
    }

    public void RefreshBody()
    {
        var s = StormSaturnUiState.Instance.Settings;
        _skinsWrap.Children.Clear();
        _buttonsWrap.Children.Clear();

        // None option
        _skinsWrap.Children.Add(BuildSkinCard(SaturnSkinCanvasControl.GetPalette(SaturnConsoleSkin.None), s.ConsoleSkin == SaturnConsoleSkin.None, () =>
        {
            s.ConsoleSkin = SaturnConsoleSkin.None;
            StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
            RefreshBody();
        }));

        foreach (var skin in SaturnSkinCanvasControl.AllSkins)
        {
            bool sel = s.ConsoleSkin == skin.Skin;
            var captured = skin;
            _skinsWrap.Children.Add(BuildSkinCard(captured, sel, () =>
            {
                s.ConsoleSkin = captured.Skin;
                StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
                RefreshBody();
            }));
        }

        foreach (var bt in SaturnTouchOverlayControl.AllButtonThemes)
        {
            bool sel = s.ButtonTheme == bt.Theme;
            var captured = bt;
            _buttonsWrap.Children.Add(BuildButtonCard(captured, sel, () =>
            {
                s.ButtonTheme = captured.Theme;
                StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
                RefreshBody();
            }));
        }
    }

    private static Control BuildSkinCard(SaturnSkinPalette pal, bool selected, Action onSelect)
    {
        string displayName = pal.Skin == SaturnConsoleSkin.None ? LocalizationService.T("ShellNone") : pal.DisplayName;
        var preview = pal.Skin == SaturnConsoleSkin.None
            ? (Control)new Border
            {
                Height = 96,
                CornerRadius = new CornerRadius(8),
                Background = new SolidColorBrush(Color.Parse("#0B0D16")),
                Child = new TextBlock { Text = LocalizationService.T("SkinsNoShell"), FontSize = 12, FontWeight = FontWeight.Bold, Foreground = Brushes.White, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center }
            }
            : new Image { Source = SaturnSkinCanvasControl.RenderPreviewBitmap(180, 100, pal), Height = 96, Stretch = Stretch.Uniform };

        var card = new Border
        {
            Width = 196,
            Margin = new Thickness(0, 0, 10, 10),
            Padding = new Thickness(10),
            CornerRadius = new CornerRadius(12),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = selected ? StormThemeBrushes.Accent : StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(selected ? 2 : 1),
            Cursor = new Cursor(StandardCursorType.Hand),
            Child = new StackPanel
            {
                Spacing = 6,
                Children =
                {
                    preview,
                    new TextBlock { Text = displayName, FontSize = 11.5, FontWeight = FontWeight.SemiBold, Foreground = StormThemeBrushes.PrimaryText, TextTrimming = TextTrimming.CharacterEllipsis }
                }
            }
        };
        card.PointerPressed += (_, _) => { AuroraTactileFeedbackService.Instance.PlayClick(); onSelect(); };
        return card;
    }

    private static Control BuildButtonCard(SaturnButtonThemePalette pal, bool selected, Action onSelect)
    {
        var bmp = SaturnTouchOverlayControl.RenderPreviewBitmap(180, 96, pal.Theme);
        var card = new Border
        {
            Width = 196,
            Margin = new Thickness(0, 0, 10, 10),
            Padding = new Thickness(10),
            CornerRadius = new CornerRadius(12),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = selected ? StormThemeBrushes.Accent : StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(selected ? 2 : 1),
            Cursor = new Cursor(StandardCursorType.Hand),
            Child = new StackPanel
            {
                Spacing = 6,
                Children =
                {
                    new Image { Source = bmp, Height = 90, Stretch = Stretch.Uniform },
                    new TextBlock { Text = pal.DisplayName, FontSize = 11.5, FontWeight = FontWeight.SemiBold, Foreground = StormThemeBrushes.PrimaryText, TextTrimming = TextTrimming.CharacterEllipsis }
                }
            }
        };
        card.PointerPressed += (_, _) => { AuroraTactileFeedbackService.Instance.PlayClick(); onSelect(); };
        return card;
    }
}
