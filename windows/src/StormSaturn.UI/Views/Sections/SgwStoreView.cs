// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Controls.Primitives;
using Avalonia.Input;
using Avalonia.Input.Platform;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Threading;
using Storm.AuroraFluid.Kit.Controls;
using Storm.AuroraFluid.Kit.Icons;
using Storm.AuroraFluid.Kit.Services;
using StormSaturn.Core.Configuration;
using StormSaturn.Core.Library;
using StormSaturn.Core.Localization;
using StormSaturn.Core.Subsystems;
using StormSaturn.UI.Common;

namespace StormSaturn.UI.Views.Sections;

/// <summary>
/// Unified STORM GAMES WORLD catalog window for Sega Saturn (246) and Sega ST-V (259)
/// with status/region filters, sorting, full unbounded catalog rendering,
/// Serial/Title-ID copy pills, and multi-variant download picker modal.
/// </summary>
public sealed class SgwStoreView : Grid
{
    private enum StoreTab
    {
        All = 0,
        Saturn = 1,
        VSaturn = 2,
        Stv = 3,
        Translations = 4,
        Updates = 5,
        HiSaturn = 6,
    }

    private enum StatusFilter
    {
        All = 0,
        StormTeam = 1,
        Translations = 2,
        Installed = 3,
        OtherTeam = 4,
    }

    private sealed record SourceFilterChoice(StatusFilter Kind, string? TeamName = null)
    {
        public bool EqualsChoice(SourceFilterChoice? other) =>
            other != null && Kind == other.Kind &&
            string.Equals(TeamName, other.TeamName, StringComparison.OrdinalIgnoreCase);
    }

    private enum RegionFilter
    {
        All = 0,
        Usa = 1,
        Eur = 2,
        Jpn = 3,
        Ww = 4,
        Bra = 5,
        Kor = 6,
    }

    private enum SortOption
    {
        TitleAsc = 0,
        TitleDesc = 1,
        TranslationsFirst = 2,
        InstalledFirst = 3,
        SizeDesc = 4,
        SizeAsc = 5,
    }

    private readonly TextBlock _headerTitle = new() { FontSize = 18, FontWeight = FontWeight.Black, Foreground = StormThemeBrushes.PrimaryText };
    private readonly TextBlock _headerSubtitle = new() { FontSize = 11.5, Foreground = StormThemeBrushes.SecondaryText };
    private readonly TextBox _searchBox = new() { MinWidth = 240 };
    private readonly ComboBox _sortCombo = StormPlatformDropdownHelper.CreateIconDropdown(minWidth: 185, maxWidth: 260);
    private readonly TextBlock _refreshBtnLabel = new() { FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center };
    private readonly TextBlock _statusText = new() { FontSize = 11.5, Foreground = StormThemeBrushes.SecondaryText };

    private readonly ComboBox _tabCombo = StormPlatformDropdownHelper.CreateIconDropdown(minWidth: 220, maxWidth: 340);
    private readonly ComboBox _statusCombo = StormPlatformDropdownHelper.CreateIconDropdown(minWidth: 170, maxWidth: 280);
    private readonly ComboBox _regionCombo = StormPlatformDropdownHelper.CreateIconDropdown(minWidth: 150, maxWidth: 240);
    private bool _updatingFilterCombos;

    private readonly Border _activeDownloadBanner;
    private readonly TextBlock _dlTitleLabel = new() { FontSize = 13, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.PrimaryText };
    private readonly TextBlock _dlDetailLabel = new() { FontSize = 11.5, Foreground = StormThemeBrushes.SecondaryText };
    private readonly ProgressBar _dlProgressBar = new() { Minimum = 0, Maximum = 100, Height = 6 };
    private readonly TextBlock _dlCancelLabel = new() { FontSize = 11.5, FontWeight = FontWeight.Bold };

    private readonly Grid _splitGrid = new() { ColumnSpacing = 12, RowSpacing = 10 };
    private readonly ScrollViewer _listScroll;
    private readonly ScrollViewer _detailsScroll;
    private readonly Border _detailsHost = new();
    private readonly StackPanel _listPanel = new() { Spacing = 10 };
    private readonly Border _variantModalBackdrop;
    private readonly ContentControl _variantModalHost = new() { HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };

    private StoreTab _activeTab = StoreTab.All;
    private SourceFilterChoice _statusFilter = new(StatusFilter.All);
    private RegionFilter _regionFilter = RegionFilter.All;
    private SortOption _sortOption = SortOption.TranslationsFirst;
    private int? _selectedGameId;
    private bool _isWideSplit = true;
    private bool _loadedOnce;
    private bool _isDownloading;
    private CancellationTokenSource? _downloadCts;
    private CancellationTokenSource? _coverRenderCts;

    public SgwStoreView()
    {
        Margin = new Thickness(16, 8, 16, 12);
        RowDefinitions = new RowDefinitions("Auto,Auto,*");

        _searchBox.TextChanged += (_, _) => RenderList();

        _sortCombo.HorizontalAlignment = HorizontalAlignment.Right;
        _sortCombo.SelectionChanged += (_, _) =>
        {
            if (_updatingFilterCombos) return;
            if (_sortCombo.SelectedItem is StormDropdownOptionItem { Tag: SortOption sortOpt })
            {
                _sortOption = sortOpt;
                RenderList();
            }
        };

        var refreshBtn = new AuroraVolumetricButton { Height = 34, Padding = new Thickness(14, 0), Content = _refreshBtnLabel };
        refreshBtn.Click += async (_, _) => await LoadAsync(force: true);

        _tabCombo.HorizontalAlignment = HorizontalAlignment.Stretch;
        _tabCombo.SelectionChanged += (_, _) =>
        {
            if (_updatingFilterCombos) return;
            if (_tabCombo.SelectedItem is StormDropdownOptionItem { Tag: StoreTab tab })
            {
                AuroraTactileFeedbackService.Instance.PlayClick();
                SelectTab(tab);
            }
        };
        _statusCombo.HorizontalAlignment = HorizontalAlignment.Stretch;
        _statusCombo.SelectionChanged += (_, _) =>
        {
            if (_updatingFilterCombos) return;
            if (_statusCombo.SelectedItem is StormDropdownOptionItem { Tag: SourceFilterChoice f })
            {
                AuroraTactileFeedbackService.Instance.PlayClick();
                _statusFilter = f;
                RenderList();
            }
        };
        _regionCombo.HorizontalAlignment = HorizontalAlignment.Stretch;
        _regionCombo.SelectionChanged += (_, _) =>
        {
            if (_updatingFilterCombos) return;
            if (_regionCombo.SelectedItem is StormDropdownOptionItem { Tag: RegionFilter reg })
            {
                AuroraTactileFeedbackService.Instance.PlayClick();
                _regionFilter = reg;
                RenderList();
            }
        };

        var searchSortRow = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto"), ColumnSpacing = 10 };
        searchSortRow.Children.Add(_searchBox);
        searchSortRow.Children.Add(_sortCombo);
        Grid.SetColumn(_sortCombo, 1);

        var dropdownsGrid = new Grid
        {
            ColumnDefinitions = new ColumnDefinitions("1.4*,1*,0.9*"),
            ColumnSpacing = 8
        };
        dropdownsGrid.Children.Add(_tabCombo);
        dropdownsGrid.Children.Add(_statusCombo);
        Grid.SetColumn(_statusCombo, 1);
        dropdownsGrid.Children.Add(_regionCombo);
        Grid.SetColumn(_regionCombo, 2);

        var headerRow = new Grid
        {
            ColumnDefinitions = new ColumnDefinitions("Auto,*,Auto"),
            ColumnSpacing = 12,
        };
        var iconBox = new Border
        {
            Width = 40,
            Height = 40,
            CornerRadius = new CornerRadius(10),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            Child = new AuroraVectorIcon
            {
                Kind = AuroraIconKind.WifiGlobe,
                Width = 20,
                Height = 20,
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Center,
            }
        };
        var titleStack = new StackPanel
        {
            Spacing = 2,
            VerticalAlignment = VerticalAlignment.Center,
            Children = { _headerTitle, _headerSubtitle }
        };
        headerRow.Children.Add(iconBox);
        headerRow.Children.Add(titleStack);
        Grid.SetColumn(titleStack, 1);
        headerRow.Children.Add(refreshBtn);
        Grid.SetColumn(refreshBtn, 2);

        var topCard = new AuroraGlassCard
        {
            Padding = new Thickness(14),
            Margin = new Thickness(0, 0, 0, 10),
            Content = new StackPanel
            {
                Spacing = 8,
                Children =
                {
                    headerRow,
                    searchSortRow,
                    dropdownsGrid,
                    _statusText
                }
            }
        };
        Children.Add(topCard);

        var cancelBtn = new AuroraVolumetricButton { Height = 30, Padding = new Thickness(12, 0), Content = _dlCancelLabel };
        cancelBtn.Click += (_, _) => _downloadCts?.Cancel();

        var dlTop = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto"), ColumnSpacing = 10 };
        dlTop.Children.Add(new StackPanel { Spacing = 2, Children = { _dlTitleLabel, _dlDetailLabel } });
        dlTop.Children.Add(cancelBtn);
        Grid.SetColumn(cancelBtn, 1);

        _activeDownloadBanner = new Border
        {
            IsVisible = false,
            Margin = new Thickness(0, 0, 0, 10),
            Padding = new Thickness(12, 10),
            CornerRadius = new CornerRadius(10),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = new SolidColorBrush(Color.Parse("#10B981")),
            BorderThickness = new Thickness(1.2),
            Child = new StackPanel { Spacing = 6, Children = { dlTop, _dlProgressBar } }
        };
        Children.Add(_activeDownloadBanner);
        Grid.SetRow(_activeDownloadBanner, 1);

        _listScroll = new ScrollViewer { Content = _listPanel, Padding = new Thickness(0, 0, 8, 14) };
        _detailsScroll = new ScrollViewer
        {
            Padding = new Thickness(0, 0, 8, 14),
            HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled,
            VerticalScrollBarVisibility = ScrollBarVisibility.Auto,
            Content = _detailsHost
        };
        _splitGrid.Children.Add(_listScroll);
        _splitGrid.Children.Add(_detailsScroll);
        ApplyResponsiveSplitLayout(width: 1200);
        SizeChanged += (_, e) => ApplyResponsiveSplitLayout(e.NewSize.Width);
        Children.Add(_splitGrid);
        Grid.SetRow(_splitGrid, 2);

        _variantModalBackdrop = new Border
        {
            IsVisible = false,
            IsHitTestVisible = false,
            Background = new SolidColorBrush(Color.FromArgb(185, 5, 8, 16)),
            Child = _variantModalHost
        };
        _variantModalBackdrop.PointerPressed += (_, e) =>
        {
            if (ReferenceEquals(e.Source, _variantModalBackdrop)) CloseVariantModal();
        };
        Children.Add(_variantModalBackdrop);
        Grid.SetRowSpan(_variantModalBackdrop, 3);

        LocalizationService.LanguageChanged += _ => Dispatcher.UIThread.Post(ApplyLocalization);
        StormSaturnUiState.Instance.GameUpdatesChanged += () => Dispatcher.UIThread.Post(() =>
        {
            UpdateTabLabelsAndStyles();
            RenderList();
        });
        StormThemeBrushes.BindTheme(this, () =>
        {
            _headerTitle.Foreground = StormThemeBrushes.PrimaryText;
            _headerSubtitle.Foreground = StormThemeBrushes.SecondaryText;
            _statusText.Foreground = StormThemeBrushes.SecondaryText;
            UpdateTabLabelsAndStyles();
            RenderList();
        });

        ApplyLocalization();
    }

    private void ApplyResponsiveSplitLayout(double width)
    {
        bool wide = width >= 900 || width <= 0;
        if (_isWideSplit == wide && _splitGrid.ColumnDefinitions.Count > 0) return;
        _isWideSplit = wide;
        if (wide)
        {
            _splitGrid.ColumnDefinitions = new ColumnDefinitions("1.15*,0.85*");
            _splitGrid.RowDefinitions = new RowDefinitions("*");
            Grid.SetRow(_listScroll, 0);
            Grid.SetColumn(_listScroll, 0);
            Grid.SetRow(_detailsScroll, 0);
            Grid.SetColumn(_detailsScroll, 1);
            _detailsScroll.MaxHeight = double.PositiveInfinity;
        }
        else
        {
            _splitGrid.ColumnDefinitions = new ColumnDefinitions("*");
            _splitGrid.RowDefinitions = new RowDefinitions("*,Auto");
            Grid.SetRow(_listScroll, 0);
            Grid.SetColumn(_listScroll, 0);
            Grid.SetRow(_detailsScroll, 1);
            Grid.SetColumn(_detailsScroll, 0);
            _detailsScroll.MaxHeight = 290;
        }
    }

    private void SelectTab(StoreTab tab)
    {
        _activeTab = tab;
        UpdateTabLabelsAndStyles();
        RenderList();
    }

    public void OpenUpdatesTab()
    {
        SelectTab(StoreTab.Updates);
    }

    private void ApplyLocalization()
    {
        _headerTitle.Text = "STORM GAMES WORLD";
        _headerSubtitle.Text = LocalizationService.T("SgwStoreSubtitle");
        _searchBox.PlaceholderText = LocalizationService.T("SgwSearchPlaceholder");
        _refreshBtnLabel.Text = LocalizationService.T("SgwRefreshBtn");
        _dlCancelLabel.Text = LocalizationService.T("SgwCancelBtn");

        _updatingFilterCombos = true;
        try
        {
            _sortCombo.Items.Clear();
            (SortOption Opt, string IconFile, string Label)[] sortDefs =
            [
                (SortOption.TitleAsc, "ic_sort_az.png", LocalizationService.T("SgwSortTitleAsc")),
                (SortOption.TitleDesc, "ic_sort_az.png", LocalizationService.T("SgwSortTitleDesc")),
                (SortOption.TranslationsFirst, "ic_cat_translations.png", LocalizationService.T("SgwSortTranslationsFirst")),
                (SortOption.InstalledFirst, "ic_src_installed.png", LocalizationService.T("SgwSortInstalledFirst")),
                (SortOption.SizeDesc, "ic_sort_platform.png", LocalizationService.T("SgwSortSizeDesc")),
                (SortOption.SizeAsc, "ic_sort_platform.png", LocalizationService.T("SgwSortSizeAsc")),
            ];
            int selSort = 0;
            for (int i = 0; i < sortDefs.Length; i++)
            {
                _sortCombo.Items.Add(new StormDropdownOptionItem
                {
                    Key = sortDefs[i].Opt.ToString(),
                    Label = sortDefs[i].Label,
                    IconFile = sortDefs[i].IconFile,
                    Tag = sortDefs[i].Opt
                });
                if (sortDefs[i].Opt == _sortOption) selSort = i;
            }
            _sortCombo.SelectedIndex = selSort;
        }
        finally
        {
            _updatingFilterCombos = false;
        }

        RebuildFilterDropdowns();
        UpdateTabLabelsAndStyles();
        RenderList();
    }

    private static List<string> ExtractOtherTranslationTeams(IReadOnlyList<SgwSaturnItem> items)
    {
        var seen = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
        foreach (var item in items)
        {
            void Consider(string? raw)
            {
                string trimmed = (raw ?? string.Empty).Trim();
                if (string.IsNullOrEmpty(trimmed) ||
                    trimmed.Equals("STORM TEAM", StringComparison.OrdinalIgnoreCase) ||
                    trimmed.Equals("STORMTEAM", StringComparison.OrdinalIgnoreCase) ||
                    trimmed.Equals("STORM", StringComparison.OrdinalIgnoreCase))
                    return;
                seen.TryAdd(trimmed, trimmed);
            }

            Consider(item.TranslationAuthor);
            foreach (var rel in item.Releases) Consider(rel.Author);
        }
        return seen.Values.OrderBy(x => x, StringComparer.OrdinalIgnoreCase).ToList();
    }

    private void RebuildFilterDropdowns()
    {
        _updatingFilterCombos = true;
        try
        {
            _statusCombo.Items.Clear();
            var stDefs = new List<(SourceFilterChoice Choice, string IconFile, string Label)>
            {
                (new SourceFilterChoice(StatusFilter.All), StormPlatformDropdownHelper.GetSourceTeamIconFile("ALL"), LocalizationService.T("FilterAll")),
                (new SourceFilterChoice(StatusFilter.StormTeam), StormPlatformDropdownHelper.GetSourceTeamIconFile("STORM TEAM"), "STORM TEAM"),
                (new SourceFilterChoice(StatusFilter.Translations), StormPlatformDropdownHelper.GetSourceTeamIconFile("TRANSLATIONS"), LocalizationService.T("SgwTabTranslations")),
                (new SourceFilterChoice(StatusFilter.Installed), StormPlatformDropdownHelper.GetSourceTeamIconFile("INSTALLED"), LocalizationService.T("SgwBadgeInstalled")),
            };
            foreach (string team in ExtractOtherTranslationTeams(StormSaturnUiState.Instance.StoreGames))
            {
                stDefs.Add((new SourceFilterChoice(StatusFilter.OtherTeam, team), StormPlatformDropdownHelper.GetSourceTeamIconFile(team), team));
            }
            int selStatus = 0;
            for (int i = 0; i < stDefs.Count; i++)
            {
                _statusCombo.Items.Add(new StormDropdownOptionItem
                {
                    Key = stDefs[i].Choice.TeamName ?? stDefs[i].Choice.Kind.ToString(),
                    Label = stDefs[i].Label,
                    IconFile = stDefs[i].IconFile,
                    Tag = stDefs[i].Choice
                });
                if (stDefs[i].Choice.EqualsChoice(_statusFilter)) selStatus = i;
            }
            _statusCombo.SelectedIndex = selStatus;

            _regionCombo.Items.Clear();
            (RegionFilter F, string IconFile, string Label)[] regDefs =
            [
                (RegionFilter.All, StormPlatformDropdownHelper.GetRegionIconFile("ALL"), LocalizationService.T("SgwRegionAll")),
                (RegionFilter.Usa, StormPlatformDropdownHelper.GetRegionIconFile("USA"), "USA"),
                (RegionFilter.Eur, StormPlatformDropdownHelper.GetRegionIconFile("EUR"), "EUR"),
                (RegionFilter.Jpn, StormPlatformDropdownHelper.GetRegionIconFile("JPN"), "JPN"),
                (RegionFilter.Ww, StormPlatformDropdownHelper.GetRegionIconFile("WW"), LocalizationService.T("SgwRegionWw")),
                (RegionFilter.Bra, StormPlatformDropdownHelper.GetRegionIconFile("BRA"), "BRA"),
                (RegionFilter.Kor, StormPlatformDropdownHelper.GetRegionIconFile("KOR"), "KOR"),
            ];
            int selReg = 0;
            for (int i = 0; i < regDefs.Length; i++)
            {
                _regionCombo.Items.Add(new StormDropdownOptionItem
                {
                    Key = regDefs[i].F.ToString(),
                    Label = regDefs[i].Label,
                    IconFile = regDefs[i].IconFile,
                    Tag = regDefs[i].F
                });
                if (regDefs[i].F == _regionFilter) selReg = i;
            }
            _regionCombo.SelectedIndex = selReg;
        }
        finally
        {
            _updatingFilterCombos = false;
        }
    }

    private void UpdateTabLabelsAndStyles()
    {
        var items = StormSaturnUiState.Instance.StoreGames;
        int allCount = items.Count;
        int saturnCount = items.Count(i => i.PlatformId == SgwStoreService.SaturnPlatformId);
        int stvCount = items.Count(i => i.PlatformId == SgwStoreService.StvPlatformId);
        int transCount = items.Count(i => i.IsRussianTranslation || i.IsTranslationRelease);
        int updatesCount = StormSaturnUiState.Instance.AvailableGameUpdates.Count;

        _updatingFilterCombos = true;
        try
        {
            _tabCombo.Items.Clear();
            (StoreTab Tab, string Icon, string Label)[] tabDefs =
            [
                (StoreTab.All, "ic_plat_all.png", $"{LocalizationService.T("SgwTabAllPlatforms")} ({allCount})"),
                (StoreTab.Saturn, StormPlatformDropdownHelper.GetPlatformIconFile(Core.Native.SaturnPlatformKind.SegaSaturn), $"Sega Saturn ({saturnCount})"),
                (StoreTab.VSaturn, StormPlatformDropdownHelper.GetPlatformIconFile(Core.Native.SaturnPlatformKind.VSaturn), $"JVC Victor V-Saturn ({saturnCount})"),
                (StoreTab.HiSaturn, StormPlatformDropdownHelper.GetPlatformIconFile(Core.Native.SaturnPlatformKind.HiSaturn), $"Hitachi Hi-Saturn ({saturnCount})"),
                (StoreTab.Stv, StormPlatformDropdownHelper.GetPlatformIconFile(Core.Native.SaturnPlatformKind.SegaStv), $"Sega ST-V ({stvCount})"),
                (StoreTab.Translations, "ic_cat_translations.png", $"{LocalizationService.T("SgwTabTranslations")} ({transCount})"),
                (StoreTab.Updates, "ic_plat_all.png", LocalizationService.F("SgwTabUpdatesFmt", updatesCount)),
            ];
            int selIdx = 0;
            for (int i = 0; i < tabDefs.Length; i++)
            {
                _tabCombo.Items.Add(new StormDropdownOptionItem
                {
                    Key = tabDefs[i].Tab.ToString(),
                    Label = tabDefs[i].Label,
                    IconFile = tabDefs[i].Icon,
                    Tag = tabDefs[i].Tab
                });
                if (tabDefs[i].Tab == _activeTab) selIdx = i;
            }
            _tabCombo.SelectedIndex = selIdx;
        }
        finally
        {
            _updatingFilterCombos = false;
        }
    }

    public async Task EnsureLoadedAsync()
    {
        if (!_loadedOnce) await LoadAsync(force: false);
        else RenderList();
    }

    public void RefreshList()
    {
        UpdateTabLabelsAndStyles();
        RenderList();
    }

    private async Task LoadAsync(bool force)
    {
        _loadedOnce = true;
        _statusText.Text = LocalizationService.T("SgwSyncing");
        await StormSaturnUiState.Instance.RefreshStoreAndUpdatesAsync(force);
        Dispatcher.UIThread.Post(() =>
        {
            UpdateTabLabelsAndStyles();
            RebuildFilterDropdowns();
            RenderList();
        });
    }

    private void RenderList()
    {
        _coverRenderCts?.Cancel();
        _coverRenderCts?.Dispose();
        _coverRenderCts = new CancellationTokenSource();
        var coverCt = _coverRenderCts.Token;

        var state = StormSaturnUiState.Instance;
        var items = state.StoreGames;
        var updatesByPath = state.AvailableGameUpdates;
        var updatesByGameId = state.UpdatesByCatalogGameId;
        var installedByGameId = state.InstalledCatalogGamesById;

        string q = _searchBox.Text?.Trim() ?? string.Empty;
        _listPanel.Children.Clear();

        if (_activeTab == StoreTab.Updates)
        {
            var updList = updatesByPath.Values
                .GroupBy(u => $"{u.RemoteGame.PlatformId}|{u.RemoteGame.GameId}|{u.RemoteGame.IsRussianTranslation}|{u.RemoteGame.TranslationReleaseId}")
                .Select(g => g.First())
                .Where(u =>
                    (string.IsNullOrEmpty(q) ||
                     u.LocalGame.GetDisplayTitle().Contains(q, StringComparison.OrdinalIgnoreCase) ||
                     MatchesQuery(u.RemoteGame, q)) &&
                    MatchesStatusFilter(u.RemoteGame, installedByGameId, updatesByGameId) &&
                    MatchesRegionFilter(u.RemoteGame)
                ).ToList();

            _statusText.Text = LocalizationService.F("SgwCountSummary", updList.Count, updatesByPath.Count);
            if (updList.Count == 0)
            {
                _listPanel.Children.Add(new TextBlock
                {
                    Text = string.IsNullOrEmpty(q) ? LocalizationService.T("SgwNoUpdatesFound") : LocalizationService.T("SgwNoMatches"),
                    FontSize = 12.5,
                    Foreground = StormThemeBrushes.SecondaryText,
                    Margin = new Thickness(6)
                });
                RenderSelectedDetails(null, null, null, coverCt);
                return;
            }
            var chosenUpd = updList.FirstOrDefault(u => u.RemoteGame.GameId == _selectedGameId) ?? updList[0];
            _selectedGameId = chosenUpd.RemoteGame.GameId;
            foreach (var upd in updList)
            {
                _listPanel.Children.Add(BuildCatalogCard(upd.RemoteGame, upd, installedRom: null, coverCt));
            }
            RenderSelectedDetails(chosenUpd.RemoteGame, chosenUpd, null, coverCt);
            return;
        }

        var filtered = items.Where(item =>
        {
            if (_activeTab == StoreTab.Saturn && !SgwStoreService.MatchesPlatform(item, SgwPlatformFilter.Saturn)) return false;
            if (_activeTab == StoreTab.VSaturn && !SgwStoreService.MatchesPlatform(item, SgwPlatformFilter.VSaturn)) return false;
            if (_activeTab == StoreTab.HiSaturn && !SgwStoreService.MatchesPlatform(item, SgwPlatformFilter.HiSaturn)) return false;
            if (_activeTab == StoreTab.Stv && !SgwStoreService.MatchesPlatform(item, SgwPlatformFilter.Stv)) return false;
            if (_activeTab == StoreTab.Translations && !item.IsRussianTranslation && !item.IsTranslationRelease) return false;
            if (!MatchesStatusFilter(item, installedByGameId, updatesByGameId)) return false;
            if (!MatchesRegionFilter(item)) return false;
            return string.IsNullOrEmpty(q) || MatchesQuery(item, q);
        });

        filtered = _sortOption switch
        {
            SortOption.TitleAsc => filtered.OrderBy(i => i.Title, StringComparer.OrdinalIgnoreCase),
            SortOption.TitleDesc => filtered.OrderByDescending(i => i.Title, StringComparer.OrdinalIgnoreCase),
            SortOption.TranslationsFirst => filtered
                .OrderByDescending(i => i.IsRussianTranslation || i.IsTranslationRelease)
                .ThenByDescending(i => i.IsStormTeam)
                .ThenBy(i => i.Title, StringComparer.OrdinalIgnoreCase),
            SortOption.InstalledFirst => filtered
                .OrderByDescending(i => installedByGameId.ContainsKey(i.GameId) || updatesByGameId.ContainsKey(i.GameId))
                .ThenByDescending(i => updatesByGameId.ContainsKey(i.GameId))
                .ThenBy(i => i.Title, StringComparer.OrdinalIgnoreCase),
            SortOption.SizeDesc => filtered.OrderByDescending(i => i.FileSizeBytes).ThenBy(i => i.Title, StringComparer.OrdinalIgnoreCase),
            SortOption.SizeAsc => filtered.OrderBy(i => i.FileSizeBytes > 0 ? i.FileSizeBytes : long.MaxValue).ThenBy(i => i.Title, StringComparer.OrdinalIgnoreCase),
            _ => filtered.OrderBy(i => i.Title, StringComparer.OrdinalIgnoreCase),
        };

        var resultList = filtered.ToList();
        _statusText.Text = LocalizationService.F("SgwCountSummary", resultList.Count, updatesByPath.Count);
        if (resultList.Count == 0)
        {
            _listPanel.Children.Add(new TextBlock
            {
                Text = LocalizationService.T("SgwNoMatches"),
                FontSize = 12.5,
                Foreground = StormThemeBrushes.SecondaryText,
                Margin = new Thickness(6)
            });
            RenderSelectedDetails(null, null, null, coverCt);
            return;
        }

        var selectedItem = resultList.FirstOrDefault(i => i.GameId == _selectedGameId) ?? resultList[0];
        _selectedGameId = selectedItem.GameId;

        foreach (var item in resultList)
        {
            updatesByGameId.TryGetValue(item.GameId, out var upd);
            installedByGameId.TryGetValue(item.GameId, out var installedRom);
            if (upd != null) installedRom = null;
            _listPanel.Children.Add(BuildCatalogCard(item, upd, installedRom, coverCt));
        }

        updatesByGameId.TryGetValue(selectedItem.GameId, out var selUpd);
        installedByGameId.TryGetValue(selectedItem.GameId, out var selInst);
        if (selUpd != null) selInst = null;
        RenderSelectedDetails(selectedItem, selUpd, selInst, coverCt);
    }

    private bool MatchesStatusFilter(
        SgwSaturnItem item,
        IReadOnlyDictionary<int, SaturnGameRecord> installedByGameId,
        IReadOnlyDictionary<int, SgwSaturnUpdateInfo> updatesByGameId) => _statusFilter.Kind switch
    {
        StatusFilter.StormTeam => item.IsStormTeam,
        StatusFilter.Translations => item.IsRussianTranslation || item.IsTranslationRelease,
        StatusFilter.Installed => installedByGameId.ContainsKey(item.GameId) || updatesByGameId.ContainsKey(item.GameId),
        StatusFilter.OtherTeam => !item.IsStormTeam &&
            !string.IsNullOrWhiteSpace(_statusFilter.TeamName) &&
            (string.Equals(item.TranslationAuthor.Trim(), _statusFilter.TeamName, StringComparison.OrdinalIgnoreCase) ||
             item.Releases.Any(r => !string.Equals(r.Author.Trim(), "STORM TEAM", StringComparison.OrdinalIgnoreCase) &&
                                    string.Equals(r.Author.Trim(), _statusFilter.TeamName, StringComparison.OrdinalIgnoreCase))),
        _ => true,
    };

    private bool MatchesRegionFilter(SgwSaturnItem item)
    {
        if (_regionFilter == RegionFilter.All) return true;
        var canonical = GetCanonicalRegions(item);
        return _regionFilter switch
        {
            RegionFilter.Usa => canonical.Contains("USA", StringComparer.OrdinalIgnoreCase),
            RegionFilter.Eur => canonical.Contains("EUR", StringComparer.OrdinalIgnoreCase),
            RegionFilter.Jpn => canonical.Contains("JPN", StringComparer.OrdinalIgnoreCase),
            RegionFilter.Ww => canonical.Contains("WW", StringComparer.OrdinalIgnoreCase),
            RegionFilter.Bra => canonical.Contains("BRA", StringComparer.OrdinalIgnoreCase),
            RegionFilter.Kor => canonical.Contains("KOR", StringComparer.OrdinalIgnoreCase),
            _ => true,
        };
    }

    private static List<string> GetCanonicalRegions(SgwSaturnItem item)
    {
        var list = item.Regions
            .Select(r => SaturnLibraryService.ResolveCanonicalRegion(r, item.OriginalTitle))
            .Where(r => !string.IsNullOrWhiteSpace(r))
            .Distinct(StringComparer.OrdinalIgnoreCase)
            .ToList();
        if (list.Count == 0 && !string.IsNullOrWhiteSpace(item.OriginalTitle))
        {
            string fallback = SaturnLibraryService.ResolveCanonicalRegion(item.OriginalTitle, item.OriginalTitle);
            if (!string.IsNullOrWhiteSpace(fallback)) list.Add(fallback);
        }
        return list;
    }

    private static string FormatCoveragePill(SgwSaturnItem item)
    {
        return string.Join(" ", new[] { item.TranslationType, item.TranslationProgress }
            .Where(s => !string.IsNullOrWhiteSpace(s))
            .Select(s => s.Trim()));
    }

    private static bool MatchesQuery(SgwSaturnItem item, string q)
    {
        return item.Title.Contains(q, StringComparison.OrdinalIgnoreCase) ||
               item.OriginalTitle.Contains(q, StringComparison.OrdinalIgnoreCase) ||
               item.CodeName.Contains(q, StringComparison.OrdinalIgnoreCase) ||
               item.SerialId.Contains(q, StringComparison.OrdinalIgnoreCase) ||
               item.TranslationAuthor.Contains(q, StringComparison.OrdinalIgnoreCase) ||
               item.Regions.Any(r => r.Contains(q, StringComparison.OrdinalIgnoreCase));
    }

    private Control BuildCatalogCard(
        SgwSaturnItem item,
        SgwSaturnUpdateInfo? upd,
        SaturnGameRecord? installedRom,
        CancellationToken coverCt)
    {
        bool isInstalled = installedRom != null && upd == null;
        bool canDownload = item.FileExists || !string.IsNullOrWhiteSpace(item.DownloadUrl);

        var placeholderIcon = new AuroraVectorIcon
        {
            Kind = upd != null ? AuroraIconKind.UpdateRocket : (item.IsRussianTranslation ? AuroraIconKind.AiTranslatorSpark : AuroraIconKind.RomCartridge),
            Width = 22,
            Height = 22,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center,
        };
        var coverImage = new Image { Stretch = Stretch.UniformToFill, IsVisible = false };
        var coverContainer = new Border
        {
            Width = 52,
            Height = 62,
            CornerRadius = new CornerRadius(8),
            ClipToBounds = true,
            Background = StormThemeBrushes.CardSurface,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            Child = new Grid { Children = { placeholderIcon, coverImage } }
        };
        LoadCoverAsync(item, coverImage, placeholderIcon, coverCt);

        var badgesWrap = new WrapPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 3, 0, 0) };
        string platLabel = SgwStoreService.GetFullPlatformName(item.PlatformId);
        string platHex = item.PlatformId switch
        {
            SgwStoreService.StvPlatformId => "#0891B2",
            _ => "#3B82F6",
        };
        badgesWrap.Children.Add(MakeBadge(platLabel, platHex));
        if (item.IsRussianTranslation)
        {
            badgesWrap.Children.Add(MakeBadge(item.IsStormTeam ? "STORM TEAM" : "RUS", "#10B981"));
        }
        if (item.HasRetroAchievements)
        {
            badgesWrap.Children.Add(MakeBadge("RA", "#EAB308"));
        }

        // Serial / Title-ID copy pill
        string copyId = !string.IsNullOrWhiteSpace(item.SerialId) ? item.SerialId : item.CodeName;
        if (!string.IsNullOrWhiteSpace(copyId))
        {
            badgesWrap.Children.Add(BuildCopySerialPill(copyId));
        }

        var headerCenter = new StackPanel { Spacing = 3, VerticalAlignment = VerticalAlignment.Center };
        headerCenter.Children.Add(new TextBlock
        {
            Text = item.Title,
            FontSize = 13.5,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.PrimaryText,
            TextWrapping = TextWrapping.Wrap
        });
        headerCenter.Children.Add(badgesWrap);

        // Version + Translation-version + Coverage + Region pill row
        var pillsRow = new WrapPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 2, 0, 0) };
        if (!string.IsNullOrWhiteSpace(item.CleanGameVersion))
            pillsRow.Children.Add(MakePill(item.CleanGameVersion, "#334155", "#E2E8F0"));
        if (!string.IsNullOrWhiteSpace(item.CleanTranslationVersion))
            pillsRow.Children.Add(MakePill($"{LocalizationService.T("SgwVersionTrPrefix")} {item.CleanTranslationVersion}", "#065F46", "#A7F3D0"));
        string cov = FormatCoveragePill(item);
        if (!string.IsNullOrWhiteSpace(cov))
            pillsRow.Children.Add(MakePill(cov, "#1E3A8A", "#BFDBFE"));
        foreach (string reg in GetCanonicalRegions(item))
            pillsRow.Children.Add(MakePill(reg, "#1E293B", "#93C5FD"));
        string cardSize = LocalizationService.FormatFileSize(item.FileSizeBytes, item.SizeText);
        if (!string.IsNullOrWhiteSpace(cardSize))
            pillsRow.Children.Add(MakePill(cardSize, "#1E293B", "#CBD5E1"));
        if (pillsRow.Children.Count > 0)
            headerCenter.Children.Add(pillsRow);

        if (upd != null)
        {
            string reasonKey = upd.Kind == SgwUpdateKind.TranslationAvailable
                ? "SgwReasonRusAvailable"
                : (item.IsRussianTranslation ? "SgwReasonTransUpdate" : "SgwReasonNewVersion");
            headerCenter.Children.Add(new TextBlock
            {
                Text = $"{LocalizationService.T(reasonKey)} ({upd.LocalVersion} -> {upd.RemoteVersion})",
                FontSize = 11.5,
                FontWeight = FontWeight.SemiBold,
                Foreground = new SolidColorBrush(Color.Parse("#10B981")),
                Margin = new Thickness(0, 2, 0, 0)
            });
        }

        Control actionControl;
        if (isInstalled)
        {
            var installedBtn = new Border
            {
                Height = 32,
                Padding = new Thickness(12, 0),
                CornerRadius = new CornerRadius(8),
                Background = new SolidColorBrush(Color.Parse("#1A10B981")),
                BorderBrush = new SolidColorBrush(Color.Parse("#10B981")),
                BorderThickness = new Thickness(1),
                VerticalAlignment = VerticalAlignment.Center,
                Cursor = new Cursor(StandardCursorType.Hand),
                Child = new TextBlock
                {
                    Text = LocalizationService.T("SgwBadgeInstalled"),
                    FontSize = 11.5,
                    FontWeight = FontWeight.Bold,
                    Foreground = new SolidColorBrush(Color.Parse("#10B981")),
                    VerticalAlignment = VerticalAlignment.Center
                }
            };
            installedBtn.PointerPressed += async (_, _) =>
            {
                if (!_isDownloading && canDownload)
                {
                    await BeginDownloadWithVariantCheckAsync(item, installedRom);
                }
            };
            actionControl = installedBtn;
        }
        else
        {
            var actionLbl = new TextBlock
            {
                Text = upd != null ? LocalizationService.T("SgwBtnUpdate") : LocalizationService.T("SgwBtnDownload"),
                FontSize = 11.5,
                FontWeight = FontWeight.Bold,
                VerticalAlignment = VerticalAlignment.Center
            };
            var actionBtn = new AuroraVolumetricButton
            {
                Height = 32,
                Padding = new Thickness(14, 0),
                IsEnabled = !_isDownloading && canDownload,
                VerticalAlignment = VerticalAlignment.Center,
                Content = actionLbl
            };
            actionBtn.Click += async (_, _) => await BeginDownloadWithVariantCheckAsync(item, upd?.LocalGame);
            actionControl = actionBtn;
        }

        var topRow = new Grid
        {
            ColumnDefinitions = new ColumnDefinitions("Auto,*,Auto"),
            ColumnSpacing = 12
        };
        topRow.Children.Add(coverContainer);
        topRow.Children.Add(headerCenter);
        Grid.SetColumn(headerCenter, 1);
        topRow.Children.Add(actionControl);
        Grid.SetColumn(actionControl, 2);

        var separator = new Border
        {
            Height = 1,
            Margin = new Thickness(0, 10, 0, 8),
            Background = StormThemeBrushes.SubtleBorder
        };

        var metaStack = new StackPanel { Spacing = 3 };
        void AddMetaRow(string label, string value, IBrush? valueBrush = null)
        {
            if (string.IsNullOrWhiteSpace(value)) return;
            var r = new Grid { ColumnDefinitions = new ColumnDefinitions("144,*"), ColumnSpacing = 8 };
            r.Children.Add(new TextBlock
            {
                Text = label,
                FontSize = 11.5,
                Foreground = StormThemeBrushes.SecondaryText,
                TextWrapping = TextWrapping.Wrap
            });
            var valTb = new TextBlock
            {
                Text = value,
                FontSize = 11.5,
                FontFamily = new FontFamily("Consolas, monospace"),
                FontWeight = FontWeight.Medium,
                Foreground = valueBrush ?? StormThemeBrushes.PrimaryText,
                TextWrapping = TextWrapping.Wrap
            };
            r.Children.Add(valTb);
            Grid.SetColumn(valTb, 1);
            metaStack.Children.Add(r);
        }

        var canonRegions = GetCanonicalRegions(item);
        if (canonRegions.Count > 0)
            AddMetaRow(LocalizationService.T("SgwMetaRegion"), string.Join(", ", canonRegions));
        if (!string.IsNullOrWhiteSpace(item.CleanGameVersion))
            AddMetaRow(LocalizationService.T("SgwMetaVersion"), item.CleanGameVersion);
        if (!string.IsNullOrWhiteSpace(item.CodeName))
            AddMetaRow(LocalizationService.T("SgwMetaCodeName"), item.CodeName);
        if (!string.IsNullOrWhiteSpace(item.SerialId))
            AddMetaRow(LocalizationService.T("SgwMetaTitleId"), item.SerialId);
        if (!string.IsNullOrWhiteSpace(item.TranslationAuthor))
        {
            string extras = item.IsStormTeam ? FormatCoveragePill(item) : string.Empty;
            string translatorText = string.IsNullOrWhiteSpace(extras)
                ? item.TranslationAuthor
                : $"{item.TranslationAuthor} ({extras})";
            AddMetaRow(
                LocalizationService.T("SgwMetaTranslator"),
                translatorText,
                (item.IsStormTeam || item.IsRussianTranslation) ? new SolidColorBrush(Color.Parse("#10B981")) : null
            );
        }
        if (!string.IsNullOrWhiteSpace(item.CleanTranslationVersion))
            AddMetaRow(LocalizationService.T("SgwMetaTranslationVersion"), item.CleanTranslationVersion);
        string formattedSize = LocalizationService.FormatFileSize(item.FileSizeBytes, item.SizeText);
        if (!string.IsNullOrWhiteSpace(formattedSize))
            AddMetaRow(LocalizationService.T("SgwMetaSize"), formattedSize);

        if (item.IsStormTeam && !string.IsNullOrWhiteSpace(item.Changelog))
        {
            bool expanded = false;
            var notesToggle = new TextBlock
            {
                Text = LocalizationService.T("SgwMetaNotesShow"),
                FontSize = 11.5,
                FontWeight = FontWeight.SemiBold,
                Foreground = new SolidColorBrush(Color.Parse("#10B981"))
            };
            var notesBody = new TextBlock
            {
                Text = item.Changelog.Trim(),
                FontSize = 11.5,
                Foreground = StormThemeBrushes.SecondaryText,
                TextWrapping = TextWrapping.Wrap,
                Margin = new Thickness(0, 6, 0, 0),
                IsVisible = false
            };
            var notesBox = new Border
            {
                Margin = new Thickness(0, 6, 0, 0),
                Padding = new Thickness(10, 7),
                CornerRadius = new CornerRadius(8),
                Background = StormThemeBrushes.CardSurface,
                BorderBrush = StormThemeBrushes.SubtleBorder,
                BorderThickness = new Thickness(1),
                Cursor = new Cursor(StandardCursorType.Hand),
                Child = new StackPanel { Children = { notesToggle, notesBody } }
            };
            notesBox.PointerPressed += (_, _) =>
            {
                expanded = !expanded;
                notesBody.IsVisible = expanded;
                notesToggle.Text = LocalizationService.T(expanded ? "SgwMetaNotesHide" : "SgwMetaNotesShow");
            };
            metaStack.Children.Add(notesBox);
        }

        bool isSelected = _selectedGameId == item.GameId;
        var card = new Border
        {
            Padding = new Thickness(14, 12),
            CornerRadius = new CornerRadius(12),
            Background = isSelected ? StormThemeBrushes.HoverSurface : StormThemeBrushes.RowSurface,
            BorderBrush = isSelected
                ? StormThemeBrushes.Accent
                : (upd != null ? new SolidColorBrush(Color.Parse("#10B981")) : StormThemeBrushes.SubtleBorder),
            BorderThickness = new Thickness(isSelected || upd != null ? 1.5 : 1),
            Cursor = new Cursor(StandardCursorType.Hand),
            Child = new StackPanel { Children = { topRow, separator, metaStack } }
        };
        card.PointerPressed += (_, _) =>
        {
            if (_selectedGameId == item.GameId) return;
            _selectedGameId = item.GameId;
            RenderList();
        };
        return card;
    }

    private void RenderSelectedDetails(
        SgwSaturnItem? item,
        SgwSaturnUpdateInfo? upd,
        SaturnGameRecord? installedRom,
        CancellationToken coverCt)
    {
        if (item == null)
        {
            _detailsHost.Child = new AuroraGlassCard
            {
                Padding = new Thickness(20),
                Content = new StackPanel
                {
                    Spacing = 8,
                    Children =
                    {
                        new TextBlock { Text = LocalizationService.T("SgwDetailsEmptyTitle"), FontSize = 15, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.PrimaryText, TextWrapping = TextWrapping.Wrap },
                        new TextBlock { Text = LocalizationService.T("SgwDetailsEmptyDesc"), FontSize = 12, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap }
                    }
                }
            };
            return;
        }

        bool isInstalled = installedRom != null && upd == null;
        bool canDownload = item.FileExists || !string.IsNullOrWhiteSpace(item.DownloadUrl);

        var coverPlaceholder = new AuroraVectorIcon
        {
            Kind = upd != null ? AuroraIconKind.UpdateRocket : (item.IsRussianTranslation ? AuroraIconKind.AiTranslatorSpark : AuroraIconKind.RomCartridge),
            Width = 34,
            Height = 34,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center
        };
        var coverImg = new Image { Stretch = Stretch.UniformToFill, IsVisible = false };
        var coverFrame = new Border
        {
            Width = 88,
            Height = 104,
            CornerRadius = new CornerRadius(10),
            ClipToBounds = true,
            Background = StormThemeBrushes.CardSurface,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            Child = new Grid { Children = { coverPlaceholder, coverImg } }
        };
        LoadCoverAsync(item, coverImg, coverPlaceholder, coverCt);

        var pills = new WrapPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 4, 0, 0) };
        if (!string.IsNullOrWhiteSpace(item.CleanGameVersion))
            pills.Children.Add(MakePill(item.CleanGameVersion, "#334155", "#E2E8F0"));
        if (!string.IsNullOrWhiteSpace(item.CleanTranslationVersion))
            pills.Children.Add(MakePill($"{LocalizationService.T("SgwVersionTrPrefix")} {item.CleanTranslationVersion}", "#065F46", "#A7F3D0"));
        string cov = FormatCoveragePill(item);
        if (!string.IsNullOrWhiteSpace(cov))
            pills.Children.Add(MakePill(cov, "#1E3A8A", "#BFDBFE"));
        foreach (string reg in GetCanonicalRegions(item))
            pills.Children.Add(MakePill(reg, "#1E293B", "#93C5FD"));
        string fmtSize = LocalizationService.FormatFileSize(item.FileSizeBytes, item.SizeText);
        if (!string.IsNullOrWhiteSpace(fmtSize))
            pills.Children.Add(MakePill(fmtSize, "#1E293B", "#CBD5E1"));

        var titleCol = new StackPanel
        {
            Spacing = 4,
            VerticalAlignment = VerticalAlignment.Center,
            Children =
            {
                new TextBlock { Text = item.Title, FontSize = 16, FontWeight = FontWeight.Black, Foreground = StormThemeBrushes.PrimaryText, TextWrapping = TextWrapping.Wrap },
                new TextBlock { Text = item.OriginalTitle, FontSize = 12, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap, IsVisible = !string.IsNullOrWhiteSpace(item.OriginalTitle) && !string.Equals(item.OriginalTitle, item.Title, StringComparison.OrdinalIgnoreCase) },
                pills
            }
        };

        var header = new Grid { ColumnDefinitions = new ColumnDefinitions("Auto,*"), ColumnSpacing = 12 };
        header.Children.Add(coverFrame);
        header.Children.Add(titleCol);
        Grid.SetColumn(titleCol, 1);

        var detailStack = new StackPanel { Spacing = 8 };
        detailStack.Children.Add(header);

        if (upd != null)
        {
            string reasonKey = upd.Kind == SgwUpdateKind.TranslationAvailable
                ? "SgwReasonRusAvailable"
                : (item.IsRussianTranslation ? "SgwReasonTransUpdate" : "SgwReasonNewVersion");
            detailStack.Children.Add(new Border
            {
                Padding = new Thickness(10, 6),
                CornerRadius = new CornerRadius(8),
                Background = new SolidColorBrush(Color.FromArgb(40, 16, 185, 129)),
                BorderBrush = new SolidColorBrush(Color.Parse("#10B981")),
                BorderThickness = new Thickness(1),
                Child = new TextBlock
                {
                    Text = $"{LocalizationService.T(reasonKey)} ({upd.LocalVersion} -> {upd.RemoteVersion})",
                    FontSize = 12,
                    FontWeight = FontWeight.Bold,
                    Foreground = new SolidColorBrush(Color.Parse("#10B981")),
                    TextWrapping = TextWrapping.Wrap
                }
            });
        }

        void AddDetailLine(string lbl, string val, string? hex = null)
        {
            if (string.IsNullOrWhiteSpace(val)) return;
            var r = new Grid { ColumnDefinitions = new ColumnDefinitions("140,*"), ColumnSpacing = 8 };
            r.Children.Add(new TextBlock { Text = lbl, FontSize = 12, Foreground = StormThemeBrushes.SecondaryText });
            var v = new TextBlock
            {
                Text = val,
                FontSize = 12,
                FontWeight = FontWeight.SemiBold,
                Foreground = string.IsNullOrWhiteSpace(hex) ? StormThemeBrushes.PrimaryText : new SolidColorBrush(Color.Parse(hex)),
                TextWrapping = TextWrapping.Wrap
            };
            r.Children.Add(v);
            Grid.SetColumn(v, 1);
            detailStack.Children.Add(r);
        }

        var regions = GetCanonicalRegions(item);
        if (regions.Count > 0) AddDetailLine(LocalizationService.T("SgwMetaRegion"), string.Join(", ", regions));
        if (!string.IsNullOrWhiteSpace(item.CleanGameVersion)) AddDetailLine(LocalizationService.T("SgwMetaVersion"), item.CleanGameVersion);
        if (!string.IsNullOrWhiteSpace(item.CleanTranslationVersion)) AddDetailLine(LocalizationService.T("SgwMetaTranslationVersion"), item.CleanTranslationVersion);
        if (!string.IsNullOrWhiteSpace(cov)) AddDetailLine(LocalizationService.T("SgwDetailsCoverageLabel"), cov, "#93C5FD");
        if (!string.IsNullOrWhiteSpace(item.TranslationAuthor)) AddDetailLine(LocalizationService.T("SgwMetaTranslator"), item.TranslationAuthor, "#10B981");
        if (!string.IsNullOrWhiteSpace(item.CodeName)) AddDetailLine(LocalizationService.T("SgwMetaCodeName"), item.CodeName);
        if (!string.IsNullOrWhiteSpace(item.SerialId)) AddDetailLine(LocalizationService.T("SgwMetaTitleId"), item.SerialId);
        if (!string.IsNullOrWhiteSpace(fmtSize)) AddDetailLine(LocalizationService.T("SgwMetaSize"), fmtSize);

        if (!string.IsNullOrWhiteSpace(item.Changelog))
        {
            detailStack.Children.Add(new Border
            {
                Margin = new Thickness(0, 4, 0, 0),
                Padding = new Thickness(10, 8),
                CornerRadius = new CornerRadius(8),
                Background = StormThemeBrushes.CardSurface,
                BorderBrush = StormThemeBrushes.SubtleBorder,
                BorderThickness = new Thickness(1),
                Child = new TextBlock { Text = item.Changelog.Trim(), FontSize = 11.5, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap }
            });
        }

        string primaryLabel = isInstalled
            ? LocalizationService.T("SgwBtnReinstall")
            : (upd != null ? LocalizationService.T("SgwBtnUpdate") : LocalizationService.T("SgwBtnDownload"));
        var primaryBtn = new AuroraVolumetricButton
        {
            Height = 36,
            HorizontalAlignment = HorizontalAlignment.Stretch,
            IsEnabled = !_isDownloading && canDownload,
            Content = new TextBlock { Text = primaryLabel, FontWeight = FontWeight.Bold, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center }
        };
        primaryBtn.Click += async (_, _) => await BeginDownloadWithVariantCheckAsync(item, upd?.LocalGame ?? installedRom);
        detailStack.Children.Add(primaryBtn);

        _detailsHost.Child = new AuroraGlassCard
        {
            Padding = new Thickness(16),
            SpotlightEnabled = true,
            Content = detailStack
        };
    }

    private static Border MakePill(string text, string bgHex, string fgHex) => new()
    {
        Margin = new Thickness(0, 0, 5, 3),
        Padding = new Thickness(7, 2),
        CornerRadius = new CornerRadius(6),
        Background = new SolidColorBrush(Color.Parse(bgHex)),
        Child = new TextBlock
        {
            Text = text,
            FontSize = 10,
            FontWeight = FontWeight.Bold,
            Foreground = new SolidColorBrush(Color.Parse(fgHex))
        }
    };

    private Border BuildCopySerialPill(string serialText)
    {
        var label = new TextBlock
        {
            Text = serialText,
            FontSize = 9.5,
            FontFamily = new FontFamily("Consolas, monospace"),
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.PrimaryText,
            VerticalAlignment = VerticalAlignment.Center
        };
        var pill = new Border
        {
            Margin = new Thickness(0, 0, 6, 2),
            Padding = new Thickness(7, 2),
            CornerRadius = new CornerRadius(5),
            Background = StormThemeBrushes.CardSurface,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            Cursor = new Cursor(StandardCursorType.Hand),
            Child = label
        };
        pill.PointerPressed += async (_, e) =>
        {
            e.Handled = true;
            AuroraTactileFeedbackService.Instance.PlayClick();
            try
            {
                var top = TopLevel.GetTopLevel(this);
                if (top?.Clipboard != null)
                {
                    await top.Clipboard.SetTextAsync(serialText);
                }
                label.Text = $"{serialText} [OK]";
                pill.BorderBrush = new SolidColorBrush(Color.Parse("#10B981"));
                StormSaturnUiState.Instance.NotifyStatus($"Copied: {serialText}");
                DispatcherTimer.RunOnce(() =>
                {
                    label.Text = serialText;
                    pill.BorderBrush = StormThemeBrushes.SubtleBorder;
                }, TimeSpan.FromSeconds(1.8));
            }
            catch { }
        };
        return pill;
    }

    private async Task BeginDownloadWithVariantCheckAsync(SgwSaturnItem item, SaturnGameRecord? replacingGame)
    {
        if (_isDownloading) return;
        try
        {
            var variants = await StormSaturnUiState.Instance.StoreService.FetchGameVariantsAsync(item).ConfigureAwait(false);
            if (variants.Count > 1)
            {
                Dispatcher.UIThread.Post(() => ShowVariantPickerModal(item, replacingGame, variants));
                return;
            }
        }
        catch { }

        await StartDownloadAsync(item, replacingGame, chosenVariant: null);
    }

    private void ShowVariantPickerModal(SgwSaturnItem item, SaturnGameRecord? replacingGame, IReadOnlyList<SgwGameVariant> variants)
    {
        bool isRu = string.Equals(LocalizationService.CurrentLanguage, "ru", StringComparison.OrdinalIgnoreCase);
        var card = new AuroraGlassCard { Width = 500, MaxHeight = 520, Padding = new Thickness(20), SpotlightEnabled = true };
        var sp = new StackPanel { Spacing = 10 };

        sp.Children.Add(new TextBlock
        {
            Text = isRu ? "Выберите вариант загрузки" : "Select Download Variant",
            FontSize = 16,
            FontWeight = FontWeight.Black,
            Foreground = StormThemeBrushes.Accent
        });
        sp.Children.Add(new TextBlock
        {
            Text = item.Title,
            FontSize = 12.5,
            FontWeight = FontWeight.SemiBold,
            Foreground = StormThemeBrushes.PrimaryText,
            TextWrapping = TextWrapping.Wrap
        });

        var list = new StackPanel { Spacing = 8 };
        foreach (var v in variants)
        {
            var captured = v;
            string sizeDisp = !string.IsNullOrWhiteSpace(v.SizeText) ? v.SizeText : LocalizationService.FormatFileSize(v.SizeBytes, string.Empty);
            var rowGrid = new Grid { ColumnDefinitions = new ColumnDefinitions("Auto,*,Auto"), ColumnSpacing = 10 };
            rowGrid.Children.Add(MakeBadge(v.Format, "#3B82F6"));

            var infoCol = new StackPanel { Spacing = 2, VerticalAlignment = VerticalAlignment.Center };
            infoCol.Children.Add(new TextBlock { Text = v.Title, FontSize = 12, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.PrimaryText, TextWrapping = TextWrapping.Wrap });
            infoCol.Children.Add(new TextBlock { Text = $"{v.Region} | {sizeDisp}".Trim(' ', '|'), FontSize = 10.5, Foreground = StormThemeBrushes.SecondaryText });
            rowGrid.Children.Add(infoCol);
            Grid.SetColumn(infoCol, 1);

            var pickBtn = new AuroraVolumetricButton { Height = 30, Padding = new Thickness(12, 0), VerticalAlignment = VerticalAlignment.Center };
            pickBtn.Content = new TextBlock { Text = LocalizationService.T("SgwBtnDownload"), FontSize = 11, FontWeight = FontWeight.Bold, VerticalAlignment = VerticalAlignment.Center };
            pickBtn.Click += async (_, _) =>
            {
                CloseVariantModal();
                await StartDownloadAsync(item, replacingGame, captured);
            };
            rowGrid.Children.Add(pickBtn);
            Grid.SetColumn(pickBtn, 2);

            list.Children.Add(new Border
            {
                Padding = new Thickness(10, 8),
                CornerRadius = new CornerRadius(10),
                Background = StormThemeBrushes.RowSurface,
                BorderBrush = StormThemeBrushes.SubtleBorder,
                BorderThickness = new Thickness(1),
                Child = rowGrid
            });
        }

        sp.Children.Add(new ScrollViewer { MaxHeight = 320, Content = list });

        var cancelBtn = new AuroraVolumetricButton { Height = 32, Padding = new Thickness(14, 0), HorizontalAlignment = HorizontalAlignment.Right };
        cancelBtn.Content = new TextBlock { Text = LocalizationService.T("ActionClose"), VerticalAlignment = VerticalAlignment.Center };
        cancelBtn.Click += (_, _) => CloseVariantModal();
        sp.Children.Add(cancelBtn);

        card.Content = sp;
        _variantModalHost.Content = card;
        _variantModalBackdrop.IsVisible = true;
        _variantModalBackdrop.IsHitTestVisible = true;
    }

    private void CloseVariantModal()
    {
        _variantModalBackdrop.IsVisible = false;
        _variantModalBackdrop.IsHitTestVisible = false;
        _variantModalHost.Content = null;
    }

    private void LoadCoverAsync(SgwSaturnItem item, Image targetImage, Control fallbackIcon, CancellationToken ct)
    {
        _ = Task.Run(async () =>
        {
            try
            {
                string? path = await StormSaturnUiState.Instance.StoreService.EnsureCatalogCoverCachedAsync(item, ct).ConfigureAwait(false);
                if (ct.IsCancellationRequested || string.IsNullOrWhiteSpace(path) || !File.Exists(path)) return;
                var bmp = new Bitmap(path);
                Dispatcher.UIThread.Post(() =>
                {
                    if (ct.IsCancellationRequested)
                    {
                        bmp.Dispose();
                        return;
                    }
                    targetImage.Source = bmp;
                    targetImage.IsVisible = true;
                    fallbackIcon.IsVisible = false;
                });
            }
            catch { }
        }, ct);
    }

    private async Task StartDownloadAsync(SgwSaturnItem item, SaturnGameRecord? replacingGame, SgwGameVariant? chosenVariant)
    {
        if (_isDownloading) return;
        _isDownloading = true;
        _downloadCts?.Dispose();
        _downloadCts = new CancellationTokenSource();

        _activeDownloadBanner.IsVisible = true;
        _dlTitleLabel.Text = chosenVariant != null ? $"{item.Title} ({chosenVariant.Format})" : item.Title;
        _dlDetailLabel.Text = LocalizationService.T("SgwSyncing");
        _dlProgressBar.IsIndeterminate = true;
        RenderList();

        var prog = new Progress<SgwDownloadProgress>(p =>
        {
            Dispatcher.UIThread.Post(() =>
            {
                if (p.TotalBytes > 0)
                {
                    _dlProgressBar.IsIndeterminate = false;
                    _dlProgressBar.Value = Math.Clamp(100.0 * p.DownloadedBytes / p.TotalBytes, 0.0, 100.0);
                    string dlMb = $"{p.DownloadedBytes / (1024.0 * 1024.0):0.1}";
                    string totMb = $"{p.TotalBytes / (1024.0 * 1024.0):0.1}";
                    _dlDetailLabel.Text = $"{p.StatusText}: {dlMb} / {totMb} MB ({p.SpeedMbPerSec:0.1} {LocalizationService.T("SgwSpeedUnit")})";
                }
                else
                {
                    _dlProgressBar.IsIndeterminate = true;
                    _dlDetailLabel.Text = $"{p.StatusText} ({p.SpeedMbPerSec:0.1} {LocalizationService.T("SgwSpeedUnit")})";
                }
            });
        });

        try
        {
            var res = await StormSaturnUiState.Instance.DownloadStoreGameAsync(item, replacingGame, prog, _downloadCts.Token, chosenVariant);
            Dispatcher.UIThread.Post(() =>
            {
                _statusText.Text = res.Success
                    ? $"{LocalizationService.T("SgwStatusInstalled")}: {item.Title}"
                    : (res.ErrorMessage ?? LocalizationService.T("SgwStatusFailed"));
            });
        }
        catch (OperationCanceledException)
        {
            Dispatcher.UIThread.Post(() => _statusText.Text = LocalizationService.T("SgwCancelBtn"));
        }
        finally
        {
            _isDownloading = false;
            Dispatcher.UIThread.Post(() =>
            {
                _activeDownloadBanner.IsVisible = false;
                UpdateTabLabelsAndStyles();
                RenderList();
            });
        }
    }

    private static Border MakeBadge(string text, string hex) => new()
    {
        Margin = new Thickness(0, 0, 6, 2),
        Padding = new Thickness(6, 2),
        CornerRadius = new CornerRadius(5),
        Background = new SolidColorBrush(Color.Parse(hex)),
        Child = new TextBlock { Text = text, FontSize = 9.5, FontWeight = FontWeight.Black, Foreground = Brushes.White }
    };
}
