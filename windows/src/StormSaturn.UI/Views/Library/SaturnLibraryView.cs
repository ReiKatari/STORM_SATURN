// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Diagnostics;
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
using StormSaturn.Core.Engine;
using StormSaturn.Core.Library;
using StormSaturn.Core.Localization;
using StormSaturn.Core.Native;
using StormSaturn.UI.Common;

namespace StormSaturn.UI.Views.Library;

/// <summary>
/// Main Sega Saturn Library View featuring Continue Playing bar, Filters (All, Favorites, Recent, Multi-Disc, RA, RUS),
/// 3D Saturn Jewel Case / Glassmorphism / Flat Minimal / List modes, and full Saturn Badges.
/// </summary>
public sealed class SaturnLibraryView : Grid
{
    private readonly WrapPanel _chipsPanel;
    private readonly WrapPanel _modChipsPanel;
    private readonly WrapPanel _cardsWrap;
    private readonly StackPanel _listPanel;
    private readonly ScrollViewer _scroll;
    private readonly Border _continueBar;
    private readonly TextBlock _continueTitle;
    private readonly TextBlock _continueSub;
    private readonly TextBlock _playHeroLabel;
    private readonly TextBlock _addFolderLabel;
    private readonly List<(SaturnLibraryFilter Filter, string LocKey, Color Accent, Border Chip, TextBlock Label)> _chips = [];
    private readonly List<(string ModFilter, Border Chip, TextBlock Label)> _modChips = [];
    private string _lastModChipsKey = string.Empty;
    private readonly List<(SaturnLibraryViewMode Mode, string LocKey, Border Btn, TextBlock Label)> _viewBtns = [];

    public SaturnLibraryView()
    {
        Margin = new Thickness(16, 0, 16, 0);
        RowDefinitions = new RowDefinitions("Auto,Auto,Auto,*");

        // Continue Playing Hero Bar
        _continueTitle = new TextBlock { Text = LocalizationService.T("ContinuePlaying"), FontSize = 16, FontWeight = FontWeight.Black, Foreground = StormThemeBrushes.PrimaryText };
        _continueSub = new TextBlock { Text = LocalizationService.T("LibraryHeroEmpty"), FontSize = 11.5, Foreground = StormThemeBrushes.SecondaryText };
        _playHeroLabel = new TextBlock { Text = LocalizationService.T("LaunchGame"), FontWeight = FontWeight.Bold, VerticalAlignment = VerticalAlignment.Center };
        var playBtn = new AuroraVolumetricButton { Height = 36, Padding = new Thickness(16, 0), VerticalAlignment = VerticalAlignment.Center, Content = _playHeroLabel };
        playBtn.Click += (_, _) => StormSaturnUiState.Instance.StartEmulation();

        var heroGrid = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto"), ColumnSpacing = 12 };
        heroGrid.Children.Add(new StackPanel { Spacing = 2, Children = { _continueTitle, _continueSub } });
        heroGrid.Children.Add(playBtn);
        Grid.SetColumn(playBtn, 1);

        _continueBar = new Border
        {
            Margin = new Thickness(0, 8, 0, 6),
            Padding = new Thickness(16, 12),
            CornerRadius = new CornerRadius(14),
            BorderThickness = new Thickness(1),
            Child = heroGrid
        };
        Children.Add(_continueBar);

        // Filter & View Mode Toolbar
        var barGrid = new Grid { Margin = new Thickness(0, 4, 0, 8), ColumnDefinitions = new ColumnDefinitions("*,Auto"), ColumnSpacing = 10 };
        _chipsPanel = new WrapPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center };
        AddFilterChip(SaturnLibraryFilter.All, AuroraIconKind.FilterFunnel, "FilterAll", Color.Parse("#38BDF8"));
        AddFilterChip(SaturnLibraryFilter.Favorites, AuroraIconKind.StarFavorite, "FilterFavorites", Color.Parse("#EF4444"));
        AddFilterChip(SaturnLibraryFilter.Recent, AuroraIconKind.RecentClock, "FilterRecent", Color.Parse("#8B5CF6"));
        AddFilterChip(SaturnLibraryFilter.MultiDisc, AuroraIconKind.ResetCycle, "FilterMultiDisc", Color.Parse("#06B6D4"));
        AddFilterChip(SaturnLibraryFilter.RetroAchievements, AuroraIconKind.TrophyCrown, "FilterRA", Color.Parse("#FACC15"));
        AddFilterChip(SaturnLibraryFilter.RussianTranslations, AuroraIconKind.LanguageWorld, "FilterRus", Color.Parse("#10B981"));
        barGrid.Children.Add(_chipsPanel);

        var rightWrap = new WrapPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center };
        AddViewBtn(rightWrap, SaturnLibraryViewMode.Grid3DBoxart, "ViewGrid3D");
        AddViewBtn(rightWrap, SaturnLibraryViewMode.Glassmorphism, "ViewGlass");
        AddViewBtn(rightWrap, SaturnLibraryViewMode.FlatMinimal, "ViewFlat");
        AddViewBtn(rightWrap, SaturnLibraryViewMode.ListTable, "ViewList");

        _addFolderLabel = new TextBlock { Text = LocalizationService.T("AddFolderBtn"), FontSize = 11, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center };
        var addFolderBtn = new AuroraVolumetricButton { Height = 30, Padding = new Thickness(10, 0), Margin = new Thickness(6, 0, 0, 4), Content = _addFolderLabel };
        addFolderBtn.Click += async (_, _) => await PickAndAddFolderAsync();
        rightWrap.Children.Add(addFolderBtn);

        barGrid.Children.Add(rightWrap);
        Grid.SetColumn(rightWrap, 1);
        Children.Add(barGrid);
        Grid.SetRow(barGrid, 1);

        _modChipsPanel = new WrapPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(0, 0, 0, 6), IsVisible = false };
        Children.Add(_modChipsPanel);
        Grid.SetRow(_modChipsPanel, 2);

        // Library Content
        _cardsWrap = new WrapPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Left };
        _listPanel = new StackPanel { Spacing = 6, IsVisible = false };
        var hostStack = new StackPanel { Spacing = 8, Children = { _cardsWrap, _listPanel } };
        _scroll = new ScrollViewer
        {
            Padding = new Thickness(0, 0, 10, 14),
            HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled,
            VerticalScrollBarVisibility = ScrollBarVisibility.Auto,
            Content = hostStack
        };
        Children.Add(_scroll);
        Grid.SetRow(_scroll, 3);

        StormSaturnUiState.Instance.Library.LibraryChanged += () => Dispatcher.UIThread.Post(RefreshGames);
        StormSaturnUiState.Instance.FilterChanged += RefreshGames;
        StormSaturnUiState.Instance.SettingsSaved += RefreshGames;
        StormSaturnUiState.Instance.GameUpdatesChanged += RefreshGames;
        StormSaturnUiState.Instance.StateChanged += RefreshContinueBar;
        StormSaturnUiState.Instance.GameSelected += _ => RefreshContinueBar();
        LocalizationService.LanguageChanged += _ => Dispatcher.UIThread.Post(ApplyLocalization);
        StormThemeBrushes.BindTheme(this, () =>
        {
            _continueBar.Background = StormThemeBrushes.GlassPanel;
            _continueBar.BorderBrush = StormThemeBrushes.SubtleBorder;
            _continueTitle.Foreground = StormThemeBrushes.PrimaryText;
            _continueSub.Foreground = StormThemeBrushes.SecondaryText;
            UpdateChipStyles();
            UpdateViewBtnStyles();
            RefreshGames();
        });

        UpdateChipStyles();
        UpdateViewBtnStyles();
        RefreshContinueBar();
        RefreshGames();
    }

    private void ApplyLocalization()
    {
        _playHeroLabel.Text = LocalizationService.T("LaunchGame");
        _addFolderLabel.Text = LocalizationService.T("AddFolderBtn");
        foreach (var (_, key, _, _, lbl) in _chips) lbl.Text = LocalizationService.T(key);
        foreach (var (_, key, _, lbl) in _viewBtns) lbl.Text = LocalizationService.T(key);
        _lastModChipsKey = string.Empty;
        RefreshContinueBar();
        RefreshGames();
    }

    private void AddFilterChip(SaturnLibraryFilter filter, AuroraIconKind icon, string locKey, Color accent)
    {
        var tb = new TextBlock { Text = LocalizationService.T(locKey), FontSize = 11, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center };
        var st = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 5, VerticalAlignment = VerticalAlignment.Center };
        st.Children.Add(new AuroraVectorIcon { Kind = icon, Size = 13, VerticalAlignment = VerticalAlignment.Center });
        st.Children.Add(tb);

        var chip = new Border
        {
            Height = 30,
            Padding = new Thickness(11, 0),
            Margin = new Thickness(0, 0, 6, 4),
            CornerRadius = new CornerRadius(15),
            BorderThickness = new Thickness(1),
            Cursor = new Cursor(StandardCursorType.Hand),
            Child = st
        };
        chip.PointerPressed += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            StormSaturnUiState.Instance.SetFilter(filter);
            UpdateChipStyles();
        };
        _chipsPanel.Children.Add(chip);
        _chips.Add((filter, locKey, accent, chip, tb));
    }

    private void AddViewBtn(WrapPanel wrap, SaturnLibraryViewMode mode, string locKey)
    {
        var tb = new TextBlock { Text = LocalizationService.T(locKey), FontSize = 10.5, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center };
        var btn = new Border
        {
            Height = 30,
            Padding = new Thickness(10, 0),
            Margin = new Thickness(0, 0, 4, 4),
            CornerRadius = new CornerRadius(8),
            BorderThickness = new Thickness(1),
            Cursor = new Cursor(StandardCursorType.Hand),
            Child = tb
        };
        btn.PointerPressed += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            StormSaturnUiState.Instance.Settings.LibraryViewMode = mode;
            StormSaturnUiState.Instance.SaveSettings();
            UpdateViewBtnStyles();
            RefreshGames();
        };
        wrap.Children.Add(btn);
        _viewBtns.Add((mode, locKey, btn, tb));
    }

    private void UpdateChipStyles()
    {
        var active = StormSaturnUiState.Instance.ActiveFilter;
        string? activeMod = StormSaturnUiState.Instance.ActiveModFilter;
        foreach (var (f, _, acc, chip, lbl) in _chips)
        {
            bool sel = f == active && (f != SaturnLibraryFilter.All || string.IsNullOrEmpty(activeMod));
            chip.Background = sel ? new SolidColorBrush(Color.FromArgb(80, acc.R, acc.G, acc.B)) : StormThemeBrushes.RowSurface;
            chip.BorderBrush = sel ? new SolidColorBrush(acc) : StormThemeBrushes.SubtleBorder;
            lbl.Foreground = sel ? StormThemeBrushes.PrimaryText : StormThemeBrushes.BodyText;
        }
        foreach (var (modFilter, chip, lbl) in _modChips)
        {
            bool sel = string.Equals(modFilter, activeMod, StringComparison.OrdinalIgnoreCase);
            bool isRus = modFilter == RomModTagExtractor.AnyModSentinel || RomModTagExtractor.IsRussianModTag(modFilter);
            Color acc = Color.Parse(isRus ? "#10B981" : "#F59E0B");
            chip.Background = sel ? new SolidColorBrush(Color.FromArgb(80, acc.R, acc.G, acc.B)) : StormThemeBrushes.RowSurface;
            chip.BorderBrush = sel ? new SolidColorBrush(acc) : new SolidColorBrush(Color.FromArgb(100, acc.R, acc.G, acc.B));
            lbl.Foreground = sel ? StormThemeBrushes.PrimaryText : StormThemeBrushes.BodyText;
        }
    }

    private void RebuildModChipsIfNeeded()
    {
        var (totalModCount, options) = StormSaturnUiState.Instance.Library.GetAvailableModOptions();
        string key = $"{LocalizationService.CurrentLanguage}|{totalModCount}|{string.Join(",", options.Select(o => $"{o.Tag}:{o.Count}"))}";
        if (key == _lastModChipsKey) return;
        _lastModChipsKey = key;

        _modChipsPanel.Children.Clear();
        _modChips.Clear();
        if (options.Count == 0)
        {
            _modChipsPanel.IsVisible = false;
            return;
        }

        _modChipsPanel.IsVisible = true;
        AddModChip(RomModTagExtractor.AnyModSentinel, $"{LocalizationService.T("FilterModsAll")} ({totalModCount})");
        foreach (var (tag, count) in options)
        {
            AddModChip(tag, $"{tag} ({count})");
        }
    }

    private void AddModChip(string modFilter, string label)
    {
        var lbl = new TextBlock { Text = label, FontSize = 10.5, FontWeight = FontWeight.SemiBold, Foreground = StormThemeBrushes.BodyText, VerticalAlignment = VerticalAlignment.Center };
        var chip = new Border
        {
            Height = 27,
            Padding = new Thickness(10, 0),
            Margin = new Thickness(0, 0, 6, 4),
            CornerRadius = new CornerRadius(14),
            BorderThickness = new Thickness(1),
            Cursor = new Cursor(StandardCursorType.Hand),
            Child = lbl
        };
        chip.PointerPressed += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            StormSaturnUiState.Instance.SetModFilter(modFilter);
            UpdateChipStyles();
        };
        _modChipsPanel.Children.Add(chip);
        _modChips.Add((modFilter, chip, lbl));
    }

    private void UpdateViewBtnStyles()
    {
        var mode = StormSaturnUiState.Instance.Settings.LibraryViewMode;
        foreach (var (m, _, btn, lbl) in _viewBtns)
        {
            bool sel = m == mode;
            btn.Background = sel ? StormThemeBrushes.HoverSurface : StormThemeBrushes.RowSurface;
            btn.BorderBrush = sel ? StormThemeBrushes.Accent : StormThemeBrushes.SubtleBorder;
            lbl.Foreground = sel ? StormThemeBrushes.PrimaryText : StormThemeBrushes.SecondaryText;
        }
    }

    private void RefreshContinueBar()
    {
        var g = StormSaturnUiState.Instance.SelectedGame ?? StormSaturnUiState.Instance.Library.AllGames.FirstOrDefault();
        if (g == null)
        {
            _continueTitle.Text = "STORM SATURN";
            _continueSub.Text = LocalizationService.T("LibraryHeroEmpty");
            return;
        }
        var core = SaturnEmulatorSession.ResolveCoreForGame(g, StormSaturnUiState.Instance.Settings);
        string coreName = SaturnCoreCatalog.GetDescriptor(core).DisplayName;
        _continueTitle.Text = g.GetDisplayTitle();
        _continueSub.Text = $"{g.Format} | {g.RegionBadgeCode} | {coreName} | {LocalizationService.T("PlaytimeLabel")}: {g.GetFormattedPlayTime()}";
    }

    private void RefreshGames()
    {
        RebuildModChipsIfNeeded();
        UpdateChipStyles();
        var games = StormSaturnUiState.Instance.GetFilteredGames();
        var s = StormSaturnUiState.Instance.Settings;
        var mode = s.LibraryViewMode;

        _cardsWrap.Children.Clear();
        _listPanel.Children.Clear();
        _cardsWrap.IsVisible = mode != SaturnLibraryViewMode.ListTable;
        _listPanel.IsVisible = mode == SaturnLibraryViewMode.ListTable;

        if (games.Count == 0)
        {
            string emptyTitle = !string.IsNullOrWhiteSpace(StormSaturnUiState.Instance.ActiveModFilter)
                ? LocalizationService.T("FilterModEmpty")
                : LocalizationService.T("LibraryEmptyTitle");
            var empty = new AuroraGlassCard
            {
                Width = 520,
                Padding = new Thickness(24),
                Margin = new Thickness(0, 20, 0, 0),
                Content = new StackPanel
                {
                    Spacing = 8,
                    Children =
                    {
                        new TextBlock { Text = emptyTitle, FontSize = 16, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.PrimaryText },
                        new TextBlock { Text = LocalizationService.T("LibraryEmptyDesc"), FontSize = 12, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap }
                    }
                }
            };
            if (mode == SaturnLibraryViewMode.ListTable) _listPanel.Children.Add(empty);
            else _cardsWrap.Children.Add(empty);
            return;
        }

        foreach (var game in games)
        {
            if (mode == SaturnLibraryViewMode.ListTable) _listPanel.Children.Add(BuildListRow(game, s));
            else _cardsWrap.Children.Add(BuildGameCard(game, s, mode));
        }
    }

    private Control BuildGameCard(SaturnGameRecord game, SaturnSettings s, SaturnLibraryViewMode mode)
    {
        bool is3d = mode == SaturnLibraryViewMode.Grid3DBoxart;
        bool isFlat = mode == SaturnLibraryViewMode.FlatMinimal;
        double cardW = isFlat ? 185 : 210;

        var content = new StackPanel { Spacing = 8 };

        // Saturn Long Jewel Case Cover Box
        double artH = is3d ? 215 : 175;
        var artBox = new Border
        {
            Height = artH,
            CornerRadius = new CornerRadius(is3d ? 6 : 10),
            ClipToBounds = true,
            Background = new SolidColorBrush(Color.Parse("#0B1020")),
            BorderBrush = new SolidColorBrush(is3d ? Color.Parse("#475569") : Color.Parse("#334155")),
            BorderThickness = new Thickness(is3d ? 1.5 : 1)
        };

        var artGrid = new Grid();
        var bmp = s.ShowLibretroCovers ? BitmapHelper.TryLoadBitmap(game.CoverLocalPath, 240) : null;
        if (bmp != null)
        {
            artGrid.Children.Add(new Image { Source = bmp, Stretch = Stretch.UniformToFill });
        }
        else
        {
            artGrid.Children.Add(new StackPanel
            {
                VerticalAlignment = VerticalAlignment.Center,
                HorizontalAlignment = HorizontalAlignment.Center,
                Margin = new Thickness(is3d ? 16 : 6, 0, 6, 0),
                Spacing = 4,
                Children =
                {
                    new AuroraVectorIcon { Kind = AuroraIconKind.RomCartridge, Size = 34, HorizontalAlignment = HorizontalAlignment.Center },
                    new TextBlock { Text = game.GetCleanTitle(), FontSize = 11.5, FontWeight = FontWeight.Bold, Foreground = Brushes.White, TextWrapping = TextWrapping.Wrap, MaxWidth = 146, TextAlignment = TextAlignment.Center }
                }
            });
        }

        // Authentic Sega Saturn Long Jewel Case left plastic ribbed spine with vertical -90deg SEGA SATURN text
        if (is3d)
        {
            const double spineW = 16;
            var spineCanvas = new Canvas { Width = spineW, Height = artH, ClipToBounds = true };
            var spineText = new TextBlock
            {
                Text = "SEGA SATURN",
                FontSize = 7.5,
                FontWeight = FontWeight.Black,
                LetterSpacing = 1.3,
                Foreground = new SolidColorBrush(Color.Parse("#CBD5E1")),
                Width = 170,
                Height = 14,
                TextAlignment = TextAlignment.Center,
                VerticalAlignment = VerticalAlignment.Center,
                RenderTransform = new RotateTransform(-90)
            };
            Canvas.SetLeft(spineText, (spineW - 170) * 0.5);
            Canvas.SetTop(spineText, (artH - 14) * 0.5);
            spineCanvas.Children.Add(spineText);

            artGrid.Children.Add(new Border
            {
                Width = spineW,
                HorizontalAlignment = HorizontalAlignment.Left,
                Background = new SolidColorBrush(Color.FromArgb(215, 16, 20, 32)),
                BorderBrush = new SolidColorBrush(Color.FromArgb(115, 255, 255, 255)),
                BorderThickness = new Thickness(0, 0, 1, 0),
                Child = spineCanvas
            });
        }

        // Top Badges Overlay
        var badges = BuildBadgesWrap(game, s);
        badges.Margin = new Thickness(is3d ? 20 : 6, 6, 6, 6);
        badges.VerticalAlignment = VerticalAlignment.Top;
        artGrid.Children.Add(badges);

        artBox.Child = artGrid;
        content.Children.Add(artBox);

        content.Children.Add(new TextBlock
        {
            Text = game.GetDisplayTitle(),
            FontSize = 12.5,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.PrimaryText,
            MaxLines = 2,
            TextTrimming = TextTrimming.CharacterEllipsis
        });

        var metaRow = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto") };
        metaRow.Children.Add(new TextBlock
        {
            Text = $"{game.Format} | {game.GetFormattedPlayTime()}",
            FontSize = 10.5,
            Foreground = StormThemeBrushes.SecondaryText,
            VerticalAlignment = VerticalAlignment.Center
        });
        var favBtn = new Button
        {
            Width = 26,
            Height = 26,
            Padding = new Thickness(0),
            Background = Brushes.Transparent,
            BorderThickness = new Thickness(0),
            Content = new AuroraVectorIcon { Kind = AuroraIconKind.StarFavorite, Size = 14, CustomColorOverride = game.IsFavorite ? new SolidColorBrush(Color.Parse("#FACC15")) : StormThemeBrushes.SecondaryText }
        };
        favBtn.Click += (_, e) => { e.Handled = true; StormSaturnUiState.Instance.ToggleFavorite(game); };
        metaRow.Children.Add(favBtn);
        Grid.SetColumn(favBtn, 1);
        content.Children.Add(metaRow);

        var card = new Border
        {
            Width = cardW,
            Margin = new Thickness(0, 0, 12, 12),
            Padding = new Thickness(10),
            CornerRadius = new CornerRadius(14),
            Background = mode == SaturnLibraryViewMode.Glassmorphism ? StormThemeBrushes.GlassPanel : StormThemeBrushes.CardSurface,
            BorderBrush = ReferenceEquals(StormSaturnUiState.Instance.SelectedGame, game) ? StormThemeBrushes.Accent : StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(ReferenceEquals(StormSaturnUiState.Instance.SelectedGame, game) ? 1.8 : 1),
            Cursor = new Cursor(StandardCursorType.Hand),
            ContextMenu = BuildGameContextMenu(game),
            Child = content
        };

        card.PointerPressed += (_, e) =>
        {
            if (e.GetCurrentPoint(card).Properties.IsRightButtonPressed)
            {
                StormSaturnUiState.Instance.SelectGame(game);
                return;
            }
            StormSaturnUiState.Instance.SelectGame(game);
            if (e.ClickCount >= 2) StormSaturnUiState.Instance.StartEmulation(game);
        };
        return card;
    }

    private Control BuildListRow(SaturnGameRecord game, SaturnSettings s)
    {
        var grid = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto,Auto,Auto"), ColumnSpacing = 12 };
        var titleCol = new StackPanel { Spacing = 2, VerticalAlignment = VerticalAlignment.Center };
        titleCol.Children.Add(new TextBlock { Text = game.GetDisplayTitle(), FontSize = 13, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.PrimaryText });
        titleCol.Children.Add(new TextBlock { Text = $"{game.ProductId} | {game.Format} | {game.GetFormattedPlayTime()}", FontSize = 10.5, Foreground = StormThemeBrushes.SecondaryText });
        grid.Children.Add(titleCol);

        var badges = BuildBadgesWrap(game, s);
        badges.VerticalAlignment = VerticalAlignment.Center;
        grid.Children.Add(badges);
        Grid.SetColumn(badges, 1);

        var detailsBtn = new AuroraVolumetricButton { Height = 28, Padding = new Thickness(10, 0) };
        detailsBtn.Content = new TextBlock { Text = LocalizationService.T("BtnInfoCore"), FontSize = 11, VerticalAlignment = VerticalAlignment.Center };
        detailsBtn.Click += (_, _) => StormSaturnUiState.Instance.RequestGameDetails(game, 0);
        grid.Children.Add(detailsBtn);
        Grid.SetColumn(detailsBtn, 2);

        var playBtn = new AuroraVolumetricButton { Height = 28, Padding = new Thickness(12, 0) };
        playBtn.Content = new TextBlock { Text = LocalizationService.T("BtnPlay"), FontSize = 11, FontWeight = FontWeight.Bold, VerticalAlignment = VerticalAlignment.Center };
        playBtn.Click += (_, _) => StormSaturnUiState.Instance.StartEmulation(game);
        grid.Children.Add(playBtn);
        Grid.SetColumn(playBtn, 3);

        var rowBorder = new Border
        {
            Padding = new Thickness(12, 8),
            CornerRadius = new CornerRadius(10),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            ContextMenu = BuildGameContextMenu(game),
            Child = grid
        };
        rowBorder.PointerPressed += (_, e) =>
        {
            StormSaturnUiState.Instance.SelectGame(game);
            if (!e.GetCurrentPoint(rowBorder).Properties.IsRightButtonPressed && e.ClickCount >= 2)
            {
                StormSaturnUiState.Instance.StartEmulation(game);
            }
        };
        return rowBorder;
    }

    private static ContextMenu BuildGameContextMenu(SaturnGameRecord game)
    {
        var cm = new ContextMenu();
        cm.Items.Add(CreateMenuItem(LocalizationService.T("LaunchGame"), () => StormSaturnUiState.Instance.StartEmulation(game)));
        cm.Items.Add(CreateMenuItem(
            LocalizationService.T(game.IsFavorite ? "CtxRemoveFavorite" : "CtxAddFavorite"),
            () => StormSaturnUiState.Instance.ToggleFavorite(game)));
        cm.Items.Add(new Separator());
        cm.Items.Add(CreateMenuItem(LocalizationService.T("CtxGameInfo"), () => StormSaturnUiState.Instance.RequestGameDetails(game, 0)));
        cm.Items.Add(CreateMenuItem(LocalizationService.T("CtxGameConfig"), () => StormSaturnUiState.Instance.RequestGameDetails(game, 1)));
        cm.Items.Add(CreateMenuItem(LocalizationService.T("CtxGameCheats"), () => StormSaturnUiState.Instance.RequestGameDetails(game, 2)));
        cm.Items.Add(CreateMenuItem(LocalizationService.T("CtxGameSaves"), () => StormSaturnUiState.Instance.RequestGameDetails(game, 4)));
        if (!string.IsNullOrWhiteSpace(game.FilePath) && File.Exists(game.FilePath))
        {
            cm.Items.Add(new Separator());
            cm.Items.Add(CreateMenuItem(LocalizationService.T("CtxOpenFolder"), () =>
            {
                try
                {
                    if (OperatingSystem.IsWindows())
                    {
                        Process.Start(new ProcessStartInfo("explorer.exe", $"/select,\"{game.FilePath}\"") { UseShellExecute = true });
                    }
                }
                catch { }
            }));
        }
        return cm;
    }

    private static MenuItem CreateMenuItem(string header, Action onClick)
    {
        var item = new MenuItem { Header = header };
        item.Click += (_, _) => onClick();
        return item;
    }

    private static WrapPanel BuildBadgesWrap(SaturnGameRecord game, SaturnSettings s)
    {
        var wrap = new WrapPanel { Orientation = Orientation.Horizontal };
        if (s.ShowPlatformBadge)
        {
            string platHex = game.PlatformKind switch
            {
                SaturnPlatformKind.VictorVSaturn => "#0D9488",
                SaturnPlatformKind.SegaStv => "#0891B2",
                _ => "#3B82F6",
            };
            wrap.Children.Add(MakeBadge(game.PlatformBadgeText, platHex));
        }
        if (s.ShowRegionBadge)
        {
            string reg = game.RegionBadgeCode;
            if (!(s.ShowRusBadge && game.IsRussianTranslation && string.Equals(reg, "RUS", StringComparison.OrdinalIgnoreCase)))
            {
                wrap.Children.Add(MakeBadge(reg, "#2563EB"));
            }
        }
        if (s.ShowMultiDiscBadge && game.IsMultiDisc) wrap.Children.Add(MakeBadge(LocalizationService.FormatDiscsBadge(game.DiscTotal), "#06B6D4"));
        if (s.ShowRaBadge && (!string.IsNullOrWhiteSpace(game.RaHash) || game.RaGameId > 0)) wrap.Children.Add(MakeBadge("RA", "#EAB308"));
        string? modTag = RomModTagExtractor.PrimaryModTag(game);
        if (!string.IsNullOrEmpty(modTag))
        {
            wrap.Children.Add(MakeBadge(modTag, RomModTagExtractor.IsRussianModTag(modTag) ? "#059669" : "#D97706"));
        }
        else if (s.ShowRusBadge && game.IsRussianTranslation)
        {
            wrap.Children.Add(MakeBadge("RUS", "#10B981"));
        }
        if (s.ShowCartBadge && !string.IsNullOrEmpty(game.CartBadgeText)) wrap.Children.Add(MakeBadge(game.CartBadgeText, "#8B5CF6"));
        if (s.ShowCartBadge && game.Supports3DPad) wrap.Children.Add(MakeBadge("3D PAD", "#6366F1"));
        if (s.ShowSgwUpdateBadge && StormSaturnUiState.Instance.GetUpdateForGame(game) != null) wrap.Children.Add(MakeBadge(LocalizationService.T("BadgeSgwUpdate"), "#F97316"));
        return wrap;
    }

    private static Border MakeBadge(string text, string hex) => new()
    {
        Margin = new Thickness(0, 0, 4, 4),
        Padding = new Thickness(5, 2),
        CornerRadius = new CornerRadius(5),
        Background = new SolidColorBrush(Color.Parse(hex)),
        Child = new TextBlock { Text = text, FontSize = 9, FontWeight = FontWeight.Black, Foreground = Brushes.White }
    };

    private async Task PickAndAddFolderAsync()
    {
        var top = TopLevel.GetTopLevel(this);
        if (top?.StorageProvider == null) return;
        var folders = await top.StorageProvider.OpenFolderPickerAsync(new FolderPickerOpenOptions { Title = LocalizationService.T("MenuScanFolder"), AllowMultiple = false });
        string? folder = folders.Count > 0 ? folders[0].TryGetLocalPath() : null;
        if (!string.IsNullOrWhiteSpace(folder) && Directory.Exists(folder))
        {
            if (!StormSaturnUiState.Instance.Settings.GameDirectories.Contains(folder, StringComparer.OrdinalIgnoreCase))
            {
                StormSaturnUiState.Instance.Settings.GameDirectories.Add(folder);
                StormSaturnUiState.Instance.SaveSettings();
            }
            await StormSaturnUiState.Instance.Library.ScanDirectoriesAsync(StormSaturnUiState.Instance.Settings.GameDirectories);
        }
    }
}
