// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Threading;
using Storm.AuroraFluid.Kit.Icons;
using Storm.AuroraFluid.Kit.Services;
using Storm.AuroraFluid.Kit.Themes;
using StormSaturn.Core.Localization;
using StormSaturn.UI.Common;

namespace StormSaturn.UI.Views.Navigation;

public sealed class NavRailView : Border
{
    private readonly List<(NavSectionKind Kind, Border Container, TextBlock Label)> _items = [];
    private Border? _storeBadge;
    private TextBlock? _storeBadgeText;

    public NavRailView()
    {
        Width = 84;
        HorizontalAlignment = HorizontalAlignment.Left;
        VerticalAlignment = VerticalAlignment.Stretch;
        BorderThickness = new Thickness(0, 0, 1, 0);

        var rootGrid = new Grid { RowDefinitions = new RowDefinitions("*,Auto") };
        var topStack = new StackPanel { Spacing = 6, Margin = new Thickness(0, 12, 0, 0) };

        AddItem(topStack, NavSectionKind.Library, AuroraIconKind.LibraryGrid, LocalizationService.T("NavLibrary"));
        AddItem(topStack, NavSectionKind.Favorites, AuroraIconKind.StarFavorite, LocalizationService.T("NavFavorites"));
        AddItem(topStack, NavSectionKind.Recent, AuroraIconKind.RecentClock, LocalizationService.T("NavRecent"));
        AddItem(topStack, NavSectionKind.Store, AuroraIconKind.WifiGlobe, LocalizationService.T("NavStore"));
        AddItem(topStack, NavSectionKind.Skins, AuroraIconKind.ShaderPrism, LocalizationService.T("NavSkins"));
        AddItem(topStack, NavSectionKind.Achievements, AuroraIconKind.TrophyCrown, LocalizationService.T("NavAchievements"));
        AddItem(topStack, NavSectionKind.Netplay, AuroraIconKind.WifiGlobe, LocalizationService.T("NavNetplay"));
        AddItem(topStack, NavSectionKind.Stats, AuroraIconKind.SpeedGauge, LocalizationService.T("NavStats"));
        rootGrid.Children.Add(topStack);

        var bottomStack = new StackPanel { Margin = new Thickness(0, 0, 0, 14) };
        AddItem(bottomStack, NavSectionKind.Settings, AuroraIconKind.SettingsCore, LocalizationService.T("NavSettings"));
        rootGrid.Children.Add(bottomStack);
        Grid.SetRow(bottomStack, 1);

        Child = rootGrid;

        StormSaturnUiState.Instance.NavSectionChanged += _ => UpdateActiveStyles();
        StormSaturnUiState.Instance.GameUpdatesChanged += () => Dispatcher.UIThread.Post(UpdateStoreBadge);
        LocalizationService.LanguageChanged += _ => Dispatcher.UIThread.Post(ApplyLocalization);
        StormThemeBrushes.BindTheme(this, () =>
        {
            Background = StormThemeBrushes.GlassPanel;
            BorderBrush = StormThemeBrushes.SubtleBorder;
            UpdateActiveStyles();
        });
        UpdateActiveStyles();
        UpdateStoreBadge();
    }

    private void AddItem(StackPanel panel, NavSectionKind kind, AuroraIconKind icon, string label)
    {
        var container = new Border
        {
            Width = 70,
            Height = 58,
            CornerRadius = new CornerRadius(12),
            Background = Brushes.Transparent,
            Cursor = new Cursor(StandardCursorType.Hand),
            HorizontalAlignment = HorizontalAlignment.Center
        };

        var stack = new StackPanel { HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center, Spacing = 3 };
        stack.Children.Add(new AuroraVectorIcon { Kind = icon, Size = 22, HorizontalAlignment = HorizontalAlignment.Center });
        var tb = new TextBlock { Text = label, FontSize = 9.5, FontWeight = FontWeight.Medium, Foreground = StormThemeBrushes.SecondaryText, HorizontalAlignment = HorizontalAlignment.Center, TextTrimming = TextTrimming.CharacterEllipsis };
        stack.Children.Add(tb);

        if (kind == NavSectionKind.Store)
        {
            var wrapper = new Grid();
            wrapper.Children.Add(stack);
            _storeBadgeText = new TextBlock { Text = "0", FontSize = 9, FontWeight = FontWeight.Bold, Foreground = Brushes.White, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
            _storeBadge = new Border { IsVisible = false, MinWidth = 17, Height = 17, Padding = new Thickness(4, 0), CornerRadius = new CornerRadius(9), Background = new SolidColorBrush(Color.Parse("#10B981")), HorizontalAlignment = HorizontalAlignment.Right, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(0, 4, 4, 0), Child = _storeBadgeText };
            wrapper.Children.Add(_storeBadge);
            container.Child = wrapper;
        }
        else
        {
            container.Child = stack;
        }

        container.PointerEntered += (_, _) =>
        {
            if (StormSaturnUiState.Instance.ActiveNavSection != kind)
            {
                container.Background = StormThemeBrushes.RowSurface;
                AuroraTactileFeedbackService.Instance.PlayHoverTick();
            }
        };
        container.PointerExited += (_, _) =>
        {
            if (StormSaturnUiState.Instance.ActiveNavSection != kind) container.Background = Brushes.Transparent;
        };
        container.PointerPressed += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            StormSaturnUiState.Instance.SetNavSection(kind);
        };

        panel.Children.Add(container);
        _items.Add((kind, container, tb));
    }

    private void UpdateActiveStyles()
    {
        var active = StormSaturnUiState.Instance.ActiveNavSection;
        var theme = AuroraThemeManager.Instance.CurrentTheme;
        var (primary, sec) = AuroraThemeManager.ResolveAccentColors(theme, AuroraThemeManager.Instance.CurrentAccentOverride);

        foreach (var item in _items)
        {
            bool sel = item.Kind == active;
            if (sel)
            {
                item.Container.Background = new LinearGradientBrush
                {
                    StartPoint = new RelativePoint(0, 0, RelativeUnit.Relative),
                    EndPoint = new RelativePoint(1, 1, RelativeUnit.Relative),
                    GradientStops = { new GradientStop(Color.FromArgb(70, primary.R, primary.G, primary.B), 0.0), new GradientStop(Color.FromArgb(30, sec.R, sec.G, sec.B), 1.0) }
                };
                item.Container.BorderBrush = new SolidColorBrush(Color.FromArgb(140, primary.R, primary.G, primary.B));
                item.Container.BorderThickness = new Thickness(1);
                item.Label.Foreground = StormThemeBrushes.PrimaryText;
            }
            else
            {
                item.Container.Background = Brushes.Transparent;
                item.Container.BorderBrush = Brushes.Transparent;
                item.Container.BorderThickness = new Thickness(0);
                item.Label.Foreground = StormThemeBrushes.SecondaryText;
            }
        }
    }

    private void ApplyLocalization()
    {
        foreach (var item in _items)
        {
            item.Label.Text = item.Kind switch
            {
                NavSectionKind.Library => LocalizationService.T("NavLibrary"),
                NavSectionKind.Favorites => LocalizationService.T("NavFavorites"),
                NavSectionKind.Recent => LocalizationService.T("NavRecent"),
                NavSectionKind.Store => LocalizationService.T("NavStore"),
                NavSectionKind.Skins => LocalizationService.T("NavSkins"),
                NavSectionKind.Achievements => LocalizationService.T("NavAchievements"),
                NavSectionKind.Netplay => LocalizationService.T("NavNetplay"),
                NavSectionKind.Stats => LocalizationService.T("NavStats"),
                NavSectionKind.Settings => LocalizationService.T("NavSettings"),
                _ => item.Label.Text
            };
        }
    }

    private void UpdateStoreBadge()
    {
        if (_storeBadge == null || _storeBadgeText == null) return;
        int count = StormSaturnUiState.Instance.AvailableGameUpdates.Count;
        _storeBadge.IsVisible = count > 0;
        _storeBadgeText.Text = count > 99 ? "99+" : count.ToString();
    }
}

public sealed class NavDockView : Border
{
    private readonly List<(NavSectionKind Kind, Border Container)> _items = [];

    public NavDockView()
    {
        HorizontalAlignment = HorizontalAlignment.Center;
        VerticalAlignment = VerticalAlignment.Bottom;
        Margin = new Thickness(0, 0, 0, 14);
        Padding = new Thickness(10, 6);
        CornerRadius = new CornerRadius(18);
        BorderThickness = new Thickness(1);

        var row = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8 };
        AddBtn(row, NavSectionKind.Library, AuroraIconKind.LibraryGrid, LocalizationService.T("NavLibrary"));
        AddBtn(row, NavSectionKind.Favorites, AuroraIconKind.StarFavorite, LocalizationService.T("NavFavorites"));
        AddBtn(row, NavSectionKind.Store, AuroraIconKind.WifiGlobe, LocalizationService.T("NavStore"));
        AddBtn(row, NavSectionKind.Skins, AuroraIconKind.ShaderPrism, LocalizationService.T("NavSkins"));
        AddBtn(row, NavSectionKind.Achievements, AuroraIconKind.TrophyCrown, LocalizationService.T("NavAchievements"));
        AddBtn(row, NavSectionKind.Netplay, AuroraIconKind.WifiGlobe, LocalizationService.T("NavNetplay"));
        AddBtn(row, NavSectionKind.Stats, AuroraIconKind.SpeedGauge, LocalizationService.T("NavStats"));
        AddBtn(row, NavSectionKind.Settings, AuroraIconKind.SettingsCore, LocalizationService.T("NavSettings"));
        Child = row;

        StormSaturnUiState.Instance.NavSectionChanged += _ => UpdateActive();
        StormThemeBrushes.BindTheme(this, () => { Background = StormThemeBrushes.GlassPanel; BorderBrush = StormThemeBrushes.StrongBorder; UpdateActive(); });
        UpdateActive();
    }

    private void AddBtn(StackPanel row, NavSectionKind kind, AuroraIconKind icon, string tip)
    {
        var btn = new Border
        {
            Width = 42,
            Height = 42,
            CornerRadius = new CornerRadius(12),
            Background = Brushes.Transparent,
            Cursor = new Cursor(StandardCursorType.Hand),
            Child = new AuroraVectorIcon { Kind = icon, Size = 20, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center }
        };
        ToolTip.SetTip(btn, tip);
        btn.PointerPressed += (_, _) => { AuroraTactileFeedbackService.Instance.PlayClick(); StormSaturnUiState.Instance.SetNavSection(kind); };
        row.Children.Add(btn);
        _items.Add((kind, btn));
    }

    private void UpdateActive()
    {
        var active = StormSaturnUiState.Instance.ActiveNavSection;
        var (primary, _) = AuroraThemeManager.ResolveAccentColors(AuroraThemeManager.Instance.CurrentTheme, AuroraThemeManager.Instance.CurrentAccentOverride);
        foreach (var (kind, c) in _items)
        {
            bool sel = kind == active;
            c.Background = sel ? new SolidColorBrush(Color.FromArgb(65, primary.R, primary.G, primary.B)) : Brushes.Transparent;
            c.BorderBrush = sel ? new SolidColorBrush(primary) : Brushes.Transparent;
            c.BorderThickness = new Thickness(sel ? 1 : 0);
        }
    }
}
