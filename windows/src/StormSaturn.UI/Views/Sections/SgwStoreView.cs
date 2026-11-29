// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Threading;
using Storm.AuroraFluid.Kit.Controls;
using Storm.AuroraFluid.Kit.Icons;
using StormSaturn.Core.Configuration;
using StormSaturn.Core.Localization;
using StormSaturn.Core.Subsystems;
using StormSaturn.UI.Common;

namespace StormSaturn.UI.Views.Sections;

/// <summary>
/// Unified STORM GAMES WORLD catalog window for Sega Saturn (platformId = 246).
/// Matches STORM DS / STORM GBCA tab layout, aligned 2-column metadata table,
/// region-matched covers, 1-to-1 per-edition installed status, and in-place updates.
/// </summary>
public sealed class SgwStoreView : Grid
{
    private enum StoreTab
    {
        Saturn = 0,
        Translations = 1,
        Updates = 2,
    }

    private readonly TextBlock _headerTitle = new() { FontSize = 18, FontWeight = FontWeight.Black, Foreground = StormThemeBrushes.PrimaryText };
    private readonly TextBlock _headerSubtitle = new() { FontSize = 11.5, Foreground = StormThemeBrushes.SecondaryText };
    private readonly TextBox _searchBox = new() { MinWidth = 280 };
    private readonly TextBlock _refreshBtnLabel = new() { FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center };
    private readonly TextBlock _statusText = new() { FontSize = 11.5, Foreground = StormThemeBrushes.SecondaryText };

    private readonly Border _tabSaturnBtn;
    private readonly TextBlock _tabSaturnLabel = new() { FontSize = 12, FontWeight = FontWeight.Bold };
    private readonly Border _tabTranslationsBtn;
    private readonly TextBlock _tabTranslationsLabel = new() { FontSize = 12, FontWeight = FontWeight.Bold };
    private readonly Border _tabUpdatesBtn;
    private readonly TextBlock _tabUpdatesLabel = new() { FontSize = 12, FontWeight = FontWeight.Bold };

    private readonly Border _activeDownloadBanner;
    private readonly TextBlock _dlTitleLabel = new() { FontSize = 13, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.PrimaryText };
    private readonly TextBlock _dlDetailLabel = new() { FontSize = 11.5, Foreground = StormThemeBrushes.SecondaryText };
    private readonly ProgressBar _dlProgressBar = new() { Minimum = 0, Maximum = 100, Height = 6 };
    private readonly TextBlock _dlCancelLabel = new() { FontSize = 11.5, FontWeight = FontWeight.Bold };

    private readonly StackPanel _listPanel = new() { Spacing = 10 };
    private StoreTab _activeTab = StoreTab.Saturn;
    private bool _loadedOnce;
    private bool _isDownloading;
    private CancellationTokenSource? _downloadCts;
    private CancellationTokenSource? _coverRenderCts;

    public SgwStoreView()
    {
        Margin = new Thickness(16, 8, 16, 12);
        RowDefinitions = new RowDefinitions("Auto,Auto,*");

        _searchBox.TextChanged += (_, _) => RenderList();

        var refreshBtn = new AuroraVolumetricButton { Height = 34, Padding = new Thickness(14, 0), Content = _refreshBtnLabel };
        refreshBtn.Click += async (_, _) => await LoadAsync(force: true);

        _tabSaturnBtn = CreateTabButton(_tabSaturnLabel, () => SelectTab(StoreTab.Saturn));
        _tabTranslationsBtn = CreateTabButton(_tabTranslationsLabel, () => SelectTab(StoreTab.Translations));
        _tabUpdatesBtn = CreateTabButton(_tabUpdatesLabel, () => SelectTab(StoreTab.Updates));

        var tabsGrid = new Grid
        {
            ColumnDefinitions = new ColumnDefinitions("*,*,*"),
            ColumnSpacing = 8,
            Children = { _tabSaturnBtn, _tabTranslationsBtn, _tabUpdatesBtn }
        };
        Grid.SetColumn(_tabTranslationsBtn, 1);
        Grid.SetColumn(_tabUpdatesBtn, 2);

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
                Spacing = 10,
                Children =
                {
                    headerRow,
                    _searchBox,
                    tabsGrid,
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

        var scroll = new ScrollViewer { Content = _listPanel, Padding = new Thickness(0, 0, 10, 14) };
        Children.Add(scroll);
        Grid.SetRow(scroll, 2);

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

    private Border CreateTabButton(TextBlock label, Action onClick)
    {
        label.HorizontalAlignment = HorizontalAlignment.Center;
        label.VerticalAlignment = VerticalAlignment.Center;
        var b = new Border
        {
            Height = 34,
            CornerRadius = new CornerRadius(8),
            Padding = new Thickness(10, 0),
            Cursor = new Avalonia.Input.Cursor(Avalonia.Input.StandardCursorType.Hand),
            Child = label,
        };
        b.PointerPressed += (_, _) => onClick();
        return b;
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
        UpdateTabLabelsAndStyles();
        RenderList();
    }

    private void UpdateTabLabelsAndStyles()
    {
        int updatesCount = StormSaturnUiState.Instance.AvailableGameUpdates.Count;
        _tabSaturnLabel.Text = "Sega Saturn";
        _tabTranslationsLabel.Text = LocalizationService.T("SgwTabTranslations");
        _tabUpdatesLabel.Text = LocalizationService.F("SgwTabUpdatesFmt", updatesCount);

        StyleTab(_tabSaturnBtn, _tabSaturnLabel, _activeTab == StoreTab.Saturn);
        StyleTab(_tabTranslationsBtn, _tabTranslationsLabel, _activeTab == StoreTab.Translations);
        StyleTab(_tabUpdatesBtn, _tabUpdatesLabel, _activeTab == StoreTab.Updates);
    }

    private static void StyleTab(Border btn, TextBlock lbl, bool selected)
    {
        btn.Background = selected ? StormThemeBrushes.Accent : StormThemeBrushes.RowSurface;
        btn.BorderBrush = selected ? StormThemeBrushes.Accent : StormThemeBrushes.SubtleBorder;
        btn.BorderThickness = new Thickness(1);
        lbl.Foreground = selected ? Brushes.White : StormThemeBrushes.SecondaryText;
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
            var updList = updatesByPath.Values.Where(u =>
                string.IsNullOrEmpty(q) ||
                u.LocalGame.GetDisplayTitle().Contains(q, StringComparison.OrdinalIgnoreCase) ||
                MatchesQuery(u.RemoteGame, q)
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
                return;
            }
            foreach (var upd in updList.Take(120))
            {
                _listPanel.Children.Add(BuildCatalogCard(upd.RemoteGame, upd, installedRom: null, coverCt));
            }
            return;
        }

        var filtered = items.Where(item =>
        {
            if (_activeTab == StoreTab.Translations && !item.IsRussianTranslation) return false;
            return string.IsNullOrEmpty(q) || MatchesQuery(item, q);
        }).ToList();

        _statusText.Text = LocalizationService.F("SgwCountSummary", filtered.Count, updatesByPath.Count);
        if (filtered.Count == 0)
        {
            _listPanel.Children.Add(new TextBlock
            {
                Text = LocalizationService.T("SgwNoMatches"),
                FontSize = 12.5,
                Foreground = StormThemeBrushes.SecondaryText,
                Margin = new Thickness(6)
            });
            return;
        }

        foreach (var item in filtered.Take(120))
        {
            updatesByGameId.TryGetValue(item.GameId, out var upd);
            installedByGameId.TryGetValue(item.GameId, out var installedRom);
            if (upd != null) installedRom = null;
            _listPanel.Children.Add(BuildCatalogCard(item, upd, installedRom, coverCt));
        }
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

        // Cover box with region-matched image
        var placeholderIcon = new AuroraVectorIcon
        {
            Kind = upd != null ? AuroraIconKind.UpdateRocket : (item.IsRussianTranslation ? AuroraIconKind.AiTranslatorSpark : AuroraIconKind.RomCartridge),
            Width = 22,
            Height = 22,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center,
        };
        var coverImage = new Image
        {
            Stretch = Stretch.UniformToFill,
            IsVisible = false,
        };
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

        // Title & badges
        var badgesWrap = new WrapPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 3, 0, 0) };
        badgesWrap.Children.Add(MakeBadge("Sega Saturn", "#3B82F6"));
        if (item.IsRussianTranslation)
        {
            badgesWrap.Children.Add(MakeBadge(item.IsStormTeam ? "STORM TEAM" : "RUS", "#10B981"));
        }
        if (item.HasRetroAchievements)
        {
            badgesWrap.Children.Add(MakeBadge("RA", "#EAB308"));
        }

        var headerCenter = new StackPanel { Spacing = 2, VerticalAlignment = VerticalAlignment.Center };
        headerCenter.Children.Add(new TextBlock
        {
            Text = item.Title,
            FontSize = 14,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.PrimaryText,
            TextWrapping = TextWrapping.Wrap
        });
        headerCenter.Children.Add(badgesWrap);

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

        // Action / Status button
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
                Cursor = new Avalonia.Input.Cursor(Avalonia.Input.StandardCursorType.Hand),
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
                    await StartDownloadAsync(item, installedRom);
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
            actionBtn.Click += async (_, _) => await StartDownloadAsync(item, upd?.LocalGame);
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

        // Separator
        var separator = new Border
        {
            Height = 1,
            Margin = new Thickness(0, 10, 0, 8),
            Background = StormThemeBrushes.SubtleBorder
        };

        // Aligned 2-column Metadata Table matching STORM DS / STORM GBCA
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

        if (item.Regions.Count > 0)
            AddMetaRow(LocalizationService.T("SgwMetaRegion"), string.Join(", ", item.Regions));
        if (!string.IsNullOrWhiteSpace(item.CleanGameVersion))
            AddMetaRow(LocalizationService.T("SgwMetaVersion"), item.CleanGameVersion);
        if (!string.IsNullOrWhiteSpace(item.CodeName))
            AddMetaRow(LocalizationService.T("SgwMetaCodeName"), item.CodeName);
        if (!string.IsNullOrWhiteSpace(item.SerialId))
            AddMetaRow(LocalizationService.T("SgwMetaTitleId"), item.SerialId);
        if (!string.IsNullOrWhiteSpace(item.TranslationAuthor))
        {
            string extras = item.IsStormTeam
                ? string.Join(", ", new[] { item.TranslationType, item.TranslationProgress }.Where(s => !string.IsNullOrWhiteSpace(s)))
                : string.Empty;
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

        // Collapsible STORM TEAM notes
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
                Cursor = new Avalonia.Input.Cursor(Avalonia.Input.StandardCursorType.Hand),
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

        return new Border
        {
            Padding = new Thickness(14, 12),
            CornerRadius = new CornerRadius(12),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = upd != null ? new SolidColorBrush(Color.Parse("#10B981")) : StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(upd != null ? 1.5 : 1),
            Child = new StackPanel { Children = { topRow, separator, metaStack } }
        };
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

    private async Task StartDownloadAsync(SgwSaturnItem item, SaturnGameRecord? replacingGame)
    {
        if (_isDownloading) return;
        _isDownloading = true;
        _downloadCts?.Dispose();
        _downloadCts = new CancellationTokenSource();

        _activeDownloadBanner.IsVisible = true;
        _dlTitleLabel.Text = item.Title;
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
            var res = await StormSaturnUiState.Instance.DownloadStoreGameAsync(item, replacingGame, prog, _downloadCts.Token);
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
