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
    private readonly StackPanel _chipsPanel;
    private readonly ComboBox _catCombo;
    private readonly ComboBox _platCombo;
    private bool _updatingDropdowns;
    private readonly WrapPanel _modChipsPanel;
    private readonly WrapPanel _cardsWrap;
    private readonly StackPanel _listPanel;
    private readonly ScrollViewer _scroll;
    private readonly Border _continueBar;
    private readonly Border _sgwUpdatesBanner;
    private readonly TextBlock _sgwBannerLabel;
    private readonly TextBlock _sgwBannerDismissLabel;
    private bool _sgwBannerDismissed;
    private readonly TextBlock _continueTitle;
    private readonly TextBlock _continueSub;
    private readonly TextBlock _playHeroLabel;
    private readonly TextBlock _addFolderLabel;
    private readonly Border _gridToggleBtn;
    private readonly TextBlock _gridToggleLabel;
    private readonly Border _listToggleBtn;
    private readonly TextBlock _listToggleLabel;
    private readonly Border _gridStylePill;
    private readonly TextBlock _gridStyleLabel;
    private readonly List<(SaturnLibraryFilter Filter, string LocKey, Color Accent, Border Chip, TextBlock Label)> _chips = [];
    private readonly List<(string ModFilter, Border Chip, TextBlock Label)> _modChips = [];
    private string _lastModChipsKey = string.Empty;

    public SaturnLibraryView()
    {
        Margin = new Thickness(16, 0, 16, 0);
        RowDefinitions = new RowDefinitions("Auto,Auto,Auto,Auto,*");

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

        // Library-top SGW Updates Banner
        _sgwBannerLabel = new TextBlock
        {
            FontSize = 12,
            FontWeight = FontWeight.Bold,
            Foreground = new SolidColorBrush(Color.Parse("#A7F3D0")),
            VerticalAlignment = VerticalAlignment.Center,
            TextTrimming = TextTrimming.CharacterEllipsis
        };
        _sgwBannerDismissLabel = new TextBlock
        {
            Text = LocalizationService.T("SgwUpdatesDismiss"),
            FontSize = 11,
            FontWeight = FontWeight.SemiBold,
            Foreground = StormThemeBrushes.SecondaryText,
            VerticalAlignment = VerticalAlignment.Center
        };
        var dismissBtn = new Border
        {
            Padding = new Thickness(8, 4),
            CornerRadius = new CornerRadius(8),
            Background = new SolidColorBrush(Color.FromArgb(40, 255, 255, 255)),
            Cursor = new Cursor(StandardCursorType.Hand),
            Child = _sgwBannerDismissLabel
        };
        var bannerRow = new Grid { ColumnDefinitions = new ColumnDefinitions("Auto,*,Auto"), ColumnSpacing = 10 };
        bannerRow.Children.Add(new AuroraVectorIcon { Kind = AuroraIconKind.LanguageWorld, Size = 15, VerticalAlignment = VerticalAlignment.Center });
        bannerRow.Children.Add(_sgwBannerLabel);
        Grid.SetColumn(_sgwBannerLabel, 1);
        bannerRow.Children.Add(dismissBtn);
        Grid.SetColumn(dismissBtn, 2);

        _sgwUpdatesBanner = new Border
        {
            IsVisible = false,
            Margin = new Thickness(0, 0, 0, 6),
            Padding = new Thickness(14, 8),
            CornerRadius = new CornerRadius(12),
            Background = new SolidColorBrush(Color.FromArgb(35, 16, 185, 129)),
            BorderBrush = new SolidColorBrush(Color.Parse("#10B981")),
            BorderThickness = new Thickness(1),
            Cursor = new Cursor(StandardCursorType.Hand),
            Child = bannerRow
        };
        dismissBtn.PointerPressed += (_, e) =>
        {
            e.Handled = true;
            _sgwBannerDismissed = true;
            _sgwUpdatesBanner.IsVisible = false;
        };
        _sgwUpdatesBanner.PointerPressed += (_, _) => StormSaturnUiState.Instance.RequestStoreUpdates();
        Children.Add(_sgwUpdatesBanner);
        Grid.SetRow(_sgwUpdatesBanner, 1);

        // Unified STORM Ecosystem 2-Dropdown Filter Bar (Category + Hardware-Accurate Platform Icons)
        var barGrid = new Grid { Margin = new Thickness(0, 4, 0, 8), ColumnDefinitions = new ColumnDefinitions("*,Auto"), ColumnSpacing = 10 };
        _chipsPanel = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, VerticalAlignment = VerticalAlignment.Center };
        _catCombo = new ComboBox
        {
            MinWidth = 205,
            Height = 34,
            CornerRadius = new CornerRadius(10),
            VerticalAlignment = VerticalAlignment.Center,
            Cursor = new Cursor(StandardCursorType.Hand)
        };
        _platCombo = new ComboBox
        {
            MinWidth = 215,
            Height = 34,
            CornerRadius = new CornerRadius(10),
            VerticalAlignment = VerticalAlignment.Center,
            Cursor = new Cursor(StandardCursorType.Hand)
        };
        _catCombo.SelectionChanged += (_, _) =>
        {
            if (_updatingDropdowns) return;
            if (_catCombo.SelectedItem is ComboBoxItem { Tag: SaturnLibraryFilter f })
            {
                AuroraTactileFeedbackService.Instance.PlayClick();
                StormSaturnUiState.Instance.SetFilter(f);
                UpdateChipStyles();
            }
        };
        _platCombo.SelectionChanged += (_, _) =>
        {
            if (_updatingDropdowns) return;
            if (_platCombo.SelectedItem is ComboBoxItem { Tag: SaturnLibraryFilter f })
            {
                AuroraTactileFeedbackService.Instance.PlayClick();
                StormSaturnUiState.Instance.SetFilter(f);
                UpdateChipStyles();
            }
        };
        RebuildFilterDropdowns();
        _chipsPanel.Children.Add(_catCombo);
        _chipsPanel.Children.Add(_platCombo);
        barGrid.Children.Add(_chipsPanel);

        var rightWrap = new WrapPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center };
        _gridToggleLabel = new TextBlock { Text = LocalizationService.T("ViewModeGrid"), FontSize = 10.5, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center };
        _listToggleLabel = new TextBlock { Text = LocalizationService.T("ViewModeList"), FontSize = 10.5, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center };
        _gridStyleLabel = new TextBlock { FontSize = 10, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center };

        _gridToggleBtn = new Border
        {
            Height = 28,
            Padding = new Thickness(10, 0),
            CornerRadius = new CornerRadius(7),
            Cursor = new Cursor(StandardCursorType.Hand),
            Child = _gridToggleLabel
        };
        _gridToggleBtn.PointerPressed += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            var st = StormSaturnUiState.Instance.Settings;
            if (st.LibraryViewMode == SaturnLibraryViewMode.ListTable)
            {
                st.LibraryViewMode = SaturnLibraryViewMode.Grid3DBoxart;
            }
            else
            {
                st.LibraryViewMode = st.LibraryViewMode switch
                {
                    SaturnLibraryViewMode.Grid3DBoxart => SaturnLibraryViewMode.Glassmorphism,
                    SaturnLibraryViewMode.Glassmorphism => SaturnLibraryViewMode.FlatMinimal,
                    _ => SaturnLibraryViewMode.Grid3DBoxart
                };
            }
            StormSaturnUiState.Instance.SaveSettings();
            UpdateViewBtnStyles();
            RefreshGames();
        };

        _listToggleBtn = new Border
        {
            Height = 28,
            Padding = new Thickness(10, 0),
            CornerRadius = new CornerRadius(7),
            Cursor = new Cursor(StandardCursorType.Hand),
            Child = _listToggleLabel
        };
        _listToggleBtn.PointerPressed += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            StormSaturnUiState.Instance.Settings.LibraryViewMode = SaturnLibraryViewMode.ListTable;
            StormSaturnUiState.Instance.SaveSettings();
            UpdateViewBtnStyles();
            RefreshGames();
        };

        var segmentedToggle = new Border
        {
            Margin = new Thickness(0, 0, 6, 4),
            Padding = new Thickness(2),
            CornerRadius = new CornerRadius(9),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            Child = new StackPanel
            {
                Orientation = Orientation.Horizontal,
                Spacing = 2,
                Children = { _gridToggleBtn, _listToggleBtn }
            }
        };
        rightWrap.Children.Add(segmentedToggle);

        _gridStylePill = new Border
        {
            Height = 30,
            Padding = new Thickness(9, 0),
            Margin = new Thickness(0, 0, 4, 4),
            CornerRadius = new CornerRadius(8),
            BorderThickness = new Thickness(1),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            Cursor = new Cursor(StandardCursorType.Hand),
            Child = _gridStyleLabel
        };
        _gridStylePill.PointerPressed += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            var st = StormSaturnUiState.Instance.Settings;
            st.LibraryViewMode = st.LibraryViewMode switch
            {
                SaturnLibraryViewMode.Grid3DBoxart => SaturnLibraryViewMode.Glassmorphism,
                SaturnLibraryViewMode.Glassmorphism => SaturnLibraryViewMode.FlatMinimal,
                _ => SaturnLibraryViewMode.Grid3DBoxart
            };
            StormSaturnUiState.Instance.SaveSettings();
            UpdateViewBtnStyles();
            RefreshGames();
        };
        rightWrap.Children.Add(_gridStylePill);

        _addFolderLabel = new TextBlock { Text = LocalizationService.T("AddFolderBtn"), FontSize = 11, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center };
        var addFolderBtn = new AuroraVolumetricButton { Height = 30, Padding = new Thickness(10, 0), Margin = new Thickness(2, 0, 0, 4), Content = _addFolderLabel };
        addFolderBtn.Click += async (_, _) => await PickAndAddFolderAsync();
        rightWrap.Children.Add(addFolderBtn);

        barGrid.Children.Add(rightWrap);
        Grid.SetColumn(rightWrap, 1);
        Children.Add(barGrid);
        Grid.SetRow(barGrid, 2);

        _modChipsPanel = new WrapPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(0, 0, 0, 6), IsVisible = false };
        Children.Add(_modChipsPanel);
        Grid.SetRow(_modChipsPanel, 3);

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
        Grid.SetRow(_scroll, 4);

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
        _gridToggleLabel.Text = LocalizationService.T("ViewModeGrid");
        _listToggleLabel.Text = LocalizationService.T("ViewModeList");
        _sgwBannerDismissLabel.Text = LocalizationService.T("SgwUpdatesDismiss");
        RebuildFilterDropdowns();
        UpdateViewBtnStyles();
        _lastModChipsKey = string.Empty;
        RefreshContinueBar();
        RefreshGames();
    }

    private static void SelectByTag(ComboBox cb, SaturnLibraryFilter target)
    {
        for (int i = 0; i < cb.Items.Count; i++)
        {
            if (cb.Items[i] is ComboBoxItem { Tag: SaturnLibraryFilter f } && f == target)
            {
                cb.SelectedIndex = i;
                return;
            }
        }
        if (cb.Items.Count > 0) cb.SelectedIndex = 0;
    }

    private void RebuildFilterDropdowns()
    {
        _updatingDropdowns = true;
        try
        {
            _catCombo.Items.Clear();
            var cats = new (SaturnLibraryFilter F, string Icon, string Label)[]
            {
                (SaturnLibraryFilter.All, "ic_cat_all_games.png", LocalizationService.T("FilterAll")),
                (SaturnLibraryFilter.Favorites, "ic_cat_favorites.png", LocalizationService.T("FilterFavorites")),
                (SaturnLibraryFilter.Recent, "ic_cat_recent.png", LocalizationService.T("FilterRecent")),
                (SaturnLibraryFilter.Unplayed, "ic_cat_unplayed.png", LocalizationService.T("FilterUnplayed")),
                (SaturnLibraryFilter.HasSaves, "ic_cat_saves.png", LocalizationService.T("FilterHasSaves")),
                (SaturnLibraryFilter.RussianTranslations, "ic_cat_translations.png", LocalizationService.T("FilterRus")),
                (SaturnLibraryFilter.RetroAchievements, "ic_cat_achievements.png", LocalizationService.T("FilterRA")),
            };
            foreach (var (f, ico, lbl) in cats)
            {
                _catCombo.Items.Add(new ComboBoxItem { Tag = f, Content = StormDropdownIcons.BuildRow(ico, lbl) });
            }

            string platAllLabel = LocalizationService.CurrentLanguage switch
            {
                "ru" => "Все платформы",
                "de" => "Alle Plattformen",
                "es" => "Todas las plataformas",
                "fr" => "Toutes les plateformes",
                "id" => "Semua platform",
                "it" => "Tutte le piattaforme",
                "ja" => "すべてのプラットフォーム",
                "pt" => "Todas as plataformas",
                "zh" => "全部平台",
                "hi" => "सभी प्लेटफॉर्म",
                "ko" => "모든 플랫폼",
                _ => "All Platforms"
            };
            _platCombo.Items.Clear();
            var plats = new (SaturnLibraryFilter F, string Icon, string Label)[]
            {
                (SaturnLibraryFilter.All, "ic_plat_all.png", platAllLabel),
                (SaturnLibraryFilter.SegaSaturn, "ic_plat_saturn.png", LocalizationService.T("FilterPlatformSaturn")),
                (SaturnLibraryFilter.VSaturn, "ic_plat_vsaturn.png", "JVC V-Saturn"),
                (SaturnLibraryFilter.HiSaturn, "ic_plat_hisaturn.png", "Hitachi Hi-Saturn"),
                (SaturnLibraryFilter.SegaStv, "ic_plat_stv.png", LocalizationService.T("FilterPlatformStv")),
            };
            foreach (var (f, ico, lbl) in plats)
            {
                _platCombo.Items.Add(new ComboBoxItem { Tag = f, Content = StormDropdownIcons.BuildRow(ico, lbl) });
            }

            var active = StormSaturnUiState.Instance.ActiveFilter;
            bool isPlat = active is SaturnLibraryFilter.SegaSaturn or SaturnLibraryFilter.VSaturn or SaturnLibraryFilter.HiSaturn or SaturnLibraryFilter.SegaStv;
            SelectByTag(_catCombo, isPlat ? SaturnLibraryFilter.All : active);
            SelectByTag(_platCombo, isPlat ? active : SaturnLibraryFilter.All);
        }
        finally { _updatingDropdowns = false; }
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

    private void UpdateViewBtnStyles()
    {
        var mode = StormSaturnUiState.Instance.Settings.LibraryViewMode;
        bool isGrid = mode != SaturnLibraryViewMode.ListTable;
        _gridToggleBtn.Background = isGrid ? StormThemeBrushes.HoverSurface : Brushes.Transparent;
        _gridToggleLabel.Foreground = isGrid ? StormThemeBrushes.PrimaryText : StormThemeBrushes.SecondaryText;
        _listToggleBtn.Background = !isGrid ? StormThemeBrushes.HoverSurface : Brushes.Transparent;
        _listToggleLabel.Foreground = !isGrid ? StormThemeBrushes.PrimaryText : StormThemeBrushes.SecondaryText;
        _gridStylePill.IsVisible = isGrid;
        _gridStyleLabel.Text = mode switch
        {
            SaturnLibraryViewMode.Glassmorphism => LocalizationService.T("ViewGlass"),
            SaturnLibraryViewMode.FlatMinimal => LocalizationService.T("ViewFlat"),
            _ => LocalizationService.T("ViewGrid3D")
        };
        _gridStyleLabel.Foreground = StormThemeBrushes.SecondaryText;
    }

    private void RefreshSgwUpdatesBanner()
    {
        int count = StormSaturnUiState.Instance.AvailableGameUpdates.Count;
        if (count > 0 && !_sgwBannerDismissed)
        {
            _sgwBannerLabel.Text = LocalizationService.F("SgwUpdatesBannerFmt", count);
            _sgwUpdatesBanner.IsVisible = true;
        }
        else
        {
            _sgwUpdatesBanner.IsVisible = false;
        }
    }

    private void UpdateChipStyles()
    {
        var active = StormSaturnUiState.Instance.ActiveFilter;
        string? activeMod = StormSaturnUiState.Instance.ActiveModFilter;
        _updatingDropdowns = true;
        try
        {
            bool isPlat = active is SaturnLibraryFilter.SegaSaturn or SaturnLibraryFilter.VSaturn or SaturnLibraryFilter.HiSaturn or SaturnLibraryFilter.SegaStv;
            SelectByTag(_catCombo, isPlat ? SaturnLibraryFilter.All : active);
            SelectByTag(_platCombo, isPlat ? active : SaturnLibraryFilter.All);
        }
        finally { _updatingDropdowns = false; }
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

    private void RefreshContinueBar()
    {
        var g = StormSaturnUiState.Instance.SelectedGame ?? StormSaturnUiState.Instance.Library.AllGames.FirstOrDefault();
        if (g == null)
        {
            _continueTitle.Text = "STORM SATURN";
            _continueSub.Text = LocalizationService.T("LibraryHeroEmpty");
            return;
        }
        string coreName = "STORM CORE";
        _continueTitle.Text = g.GetDisplayTitle();
        _continueSub.Text = $"{g.Format} | {g.RegionBadgeCode} | {coreName} | {LocalizationService.T("PlaytimeLabel")}: {g.GetFormattedPlayTime()}";
    }

    private void RefreshGames()
    {
        RefreshSgwUpdatesBanner();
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
            var emptyStack = new StackPanel { Spacing = 10 };
            emptyStack.Children.Add(new TextBlock { Text = emptyTitle, FontSize = 16, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.PrimaryText });
            emptyStack.Children.Add(new TextBlock { Text = LocalizationService.T("LibraryEmptyDesc"), FontSize = 12, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap });
            var ctaWrap = new WrapPanel { Orientation = Orientation.Horizontal };
            var pickBtn = new AuroraVolumetricButton
            {
                Height = 32,
                Padding = new Thickness(14, 0),
                Margin = new Thickness(0, 0, 8, 6),
                IsHero = true,
                Content = new TextBlock { Text = LocalizationService.T("AddFolderBtn"), FontSize = 12, FontWeight = FontWeight.Bold, Foreground = Brushes.White, VerticalAlignment = VerticalAlignment.Center }
            };
            pickBtn.Click += async (_, _) => await PickAndAddFolderAsync();
            ctaWrap.Children.Add(pickBtn);
            try
            {
                foreach (var drv in SaturnLibraryService.EnumerateReadyDrives().Take(4))
                {
                    string drvRoot = drv.RootDirectory.FullName;
                    string label = string.IsNullOrWhiteSpace(drv.VolumeLabel) ? drv.DriveType.ToString() : drv.VolumeLabel;
                    var db = new AuroraVolumetricButton
                    {
                        Height = 32,
                        Padding = new Thickness(12, 0),
                        Margin = new Thickness(0, 0, 8, 6),
                        Content = new TextBlock { Text = LocalizationService.F("BtnDriveQuickScanFmt", drv.Name.TrimEnd('\\'), label), FontSize = 11.5, Foreground = StormThemeBrushes.PrimaryText, VerticalAlignment = VerticalAlignment.Center }
                    };
                    db.Click += async (_, _) =>
                    {
                        if (!StormSaturnUiState.Instance.Settings.GameDirectories.Contains(drvRoot, StringComparer.OrdinalIgnoreCase))
                        {
                            StormSaturnUiState.Instance.Settings.GameDirectories.Add(drvRoot);
                            StormSaturnUiState.Instance.SaveSettings();
                        }
                        await StormSaturnUiState.Instance.Library.ScanDirectoriesAsync(StormSaturnUiState.Instance.Settings.GameDirectories);
                    };
                    ctaWrap.Children.Add(db);
                }
            }
            catch { }
            emptyStack.Children.Add(ctaWrap);
            var empty = new AuroraGlassCard
            {
                Width = 560,
                Padding = new Thickness(24),
                Margin = new Thickness(0, 20, 0, 0),
                Content = emptyStack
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
            var fallbackPanel = new StackPanel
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
            };
            artGrid.Children.Add(fallbackPanel);
            if (game.IsCloudSgw && s.ShowLibretroCovers && !string.IsNullOrWhiteSpace(game.SgwCoverUrl))
            {
                var asyncImg = new Image { Stretch = Stretch.UniformToFill, IsVisible = false };
                artGrid.Children.Add(asyncImg);
                _ = Task.Run(async () =>
                {
                    var item = new StormSaturn.Core.Subsystems.SgwSaturnItem
                    {
                        GameId = game.SgwGameId,
                        PlatformId = game.SgwPlatformId,
                        Title = game.Title,
                        OriginalTitle = game.Title,
                        CoverUrl = game.SgwCoverUrl,
                        Regions = [game.RegionBadgeCode]
                    };
                    string? path = await StormSaturnUiState.Instance.StoreService.EnsureCatalogCoverCachedAsync(item).ConfigureAwait(false);
                    if (!string.IsNullOrWhiteSpace(path) && File.Exists(path))
                    {
                        var loadedBmp = BitmapHelper.TryLoadBitmap(path, 240);
                        if (loadedBmp != null)
                        {
                            game.CoverLocalPath = path;
                            Dispatcher.UIThread.Post(() =>
                            {
                                asyncImg.Source = loadedBmp;
                                asyncImg.IsVisible = true;
                                fallbackPanel.IsVisible = false;
                            });
                        }
                    }
                });
            }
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
        var badges = BuildBadgesWrap(game, s, includeSgwBadge: false);
        badges.Margin = new Thickness(is3d ? 20 : 6, 6, 6, 6);
        badges.VerticalAlignment = VerticalAlignment.Top;
        artGrid.Children.Add(badges);

        if (s.ShowSgwUpdateBadge && StormSaturnUiState.Instance.GetUpdateForGame(game) != null)
        {
            var sgwPlaque = MakeBadge(LocalizationService.T("BadgeSgwUpdate"), "#F97316");
            sgwPlaque.HorizontalAlignment = HorizontalAlignment.Center;
            sgwPlaque.VerticalAlignment = VerticalAlignment.Top;
            sgwPlaque.Margin = new Thickness(is3d ? 14 : 0, 6, 0, 0);
            artGrid.Children.Add(sgwPlaque);
        }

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

        var metaRow = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto,Auto"), ColumnSpacing = 2 };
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

        var ctxMenu = BuildGameContextMenu(game);
        var moreBtn = new Button
        {
            Width = 24,
            Height = 26,
            Padding = new Thickness(0),
            Background = Brushes.Transparent,
            BorderThickness = new Thickness(0),
            Cursor = new Cursor(StandardCursorType.Hand),
            Content = new TextBlock { Text = "...", FontSize = 13, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.SecondaryText, VerticalAlignment = VerticalAlignment.Center, HorizontalAlignment = HorizontalAlignment.Center }
        };
        moreBtn.Click += (_, e) => { e.Handled = true; StormSaturnUiState.Instance.SelectGame(game); ctxMenu.Open(moreBtn); };
        metaRow.Children.Add(moreBtn);
        Grid.SetColumn(moreBtn, 2);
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
            ContextMenu = ctxMenu,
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
        var grid = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto,Auto,Auto,Auto"), ColumnSpacing = 10 };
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

        var ctxMenu = BuildGameContextMenu(game);
        var moreBtn = new Button
        {
            Width = 28,
            Height = 28,
            Padding = new Thickness(0),
            Background = Brushes.Transparent,
            BorderThickness = new Thickness(0),
            Cursor = new Cursor(StandardCursorType.Hand),
            Content = new TextBlock { Text = "...", FontSize = 14, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.SecondaryText, VerticalAlignment = VerticalAlignment.Center, HorizontalAlignment = HorizontalAlignment.Center }
        };
        moreBtn.Click += (_, e) => { e.Handled = true; StormSaturnUiState.Instance.SelectGame(game); ctxMenu.Open(moreBtn); };
        grid.Children.Add(moreBtn);
        Grid.SetColumn(moreBtn, 4);

        var rowBorder = new Border
        {
            Padding = new Thickness(12, 8),
            CornerRadius = new CornerRadius(10),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            ContextMenu = ctxMenu,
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
        if (!game.IsCloudSgw)
        {
            cm.Items.Add(new Separator());
            if (!string.IsNullOrWhiteSpace(game.FilePath) && File.Exists(game.FilePath))
            {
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
            cm.Items.Add(CreateMenuItem(LocalizationService.T("CtxDeleteGame"), () => StormSaturnUiState.Instance.RequestDeleteGame(game)));
        }
        return cm;
    }

    private static MenuItem CreateMenuItem(string header, Action onClick)
    {
        var item = new MenuItem { Header = header };
        item.Click += (_, _) => onClick();
        return item;
    }

    private static WrapPanel BuildBadgesWrap(SaturnGameRecord game, SaturnSettings s, bool includeSgwBadge = true)
    {
        var wrap = new WrapPanel { Orientation = Orientation.Horizontal };
        if (false && s.ShowPlatformBadge)
        {
            string platHex = game.PlatformKind switch
            {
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
        if (s.ShowMultiDiscBadge && game.IsMultiDisc) wrap.Children.Add(MakeBadge($"Disc {game.DiscNumber}", "#06B6D4"));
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
        if (game.IsCloudSgw) wrap.Children.Add(MakeBadge("SGW", "#059669"));
        if (includeSgwBadge && s.ShowSgwUpdateBadge && StormSaturnUiState.Instance.GetUpdateForGame(game) != null) wrap.Children.Add(MakeBadge(LocalizationService.T("BadgeSgwUpdate"), "#F97316"));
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
