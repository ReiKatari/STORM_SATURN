// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Globalization;
using System.Text;
using System.Text.Json;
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
using StormSaturn.UI.Common;

namespace StormSaturn.UI.Views.Sections;

/// <summary>
/// 3-Tab Player Statistics View (Overview, Analytics Bar Chart, By Game) with JSON/CSV export.
/// </summary>
public sealed class PlayerStatsView : Grid
{
    private readonly StackPanel _tabRow;
    private readonly ScrollViewer _contentScroll;
    private readonly TextBlock _headerTitle;
    private readonly List<(int Index, Border Btn, TextBlock Label)> _tabButtons = [];
    private TextBlock? _exportJsonLbl;
    private TextBlock? _exportCsvLbl;
    private int _activeTab;

    public PlayerStatsView()
    {
        Margin = new Thickness(16, 8, 16, 8);
        RowDefinitions = new RowDefinitions("Auto,Auto,*");

        var headerGrid = new Grid
        {
            ColumnDefinitions = new ColumnDefinitions("*,Auto"),
            Margin = new Thickness(0, 0, 0, 10)
        };
        var headerStack = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 10,
            VerticalAlignment = VerticalAlignment.Center
        };
        headerStack.Children.Add(new AuroraVectorIcon { Kind = AuroraIconKind.TimelineFilm, Size = 22, VerticalAlignment = VerticalAlignment.Center });
        _headerTitle = new TextBlock
        {
            Text = LocalizationService.T("NavStats"),
            FontSize = 18,
            FontWeight = FontWeight.Bold,
            VerticalAlignment = VerticalAlignment.Center
        };
        headerStack.Children.Add(_headerTitle);
        headerGrid.Children.Add(headerStack);

        var exportStack = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 8,
            VerticalAlignment = VerticalAlignment.Center
        };
        var jsonBtn = new AuroraVolumetricButton { Height = 30, Padding = new Thickness(12, 0) };
        _exportJsonLbl = new TextBlock { Text = LocalizationService.T("StatsExportJson"), FontSize = 11.5, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center };
        jsonBtn.Content = _exportJsonLbl;
        jsonBtn.Click += async (_, _) => await ExportStatsAsync(isCsv: false);
        exportStack.Children.Add(jsonBtn);

        var csvBtn = new AuroraVolumetricButton { Height = 30, Padding = new Thickness(12, 0) };
        _exportCsvLbl = new TextBlock { Text = LocalizationService.T("StatsExportCsv"), FontSize = 11.5, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center };
        csvBtn.Content = _exportCsvLbl;
        csvBtn.Click += async (_, _) => await ExportStatsAsync(isCsv: true);
        exportStack.Children.Add(csvBtn);

        headerGrid.Children.Add(exportStack);
        Grid.SetColumn(exportStack, 1);
        Children.Add(headerGrid);
        Grid.SetRow(headerGrid, 0);

        _tabRow = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 8,
            Margin = new Thickness(0, 0, 0, 12)
        };
        AddTab(0, "StatsTabOverview");
        AddTab(1, "StatsTabAnalytics");
        AddTab(2, "StatsTabByGame");
        Children.Add(_tabRow);
        Grid.SetRow(_tabRow, 1);

        _contentScroll = new ScrollViewer
        {
            Padding = new Thickness(0, 0, 16, 0),
            HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled
        };
        Children.Add(_contentScroll);
        Grid.SetRow(_contentScroll, 2);

        StormSaturnUiState.Instance.Library.LibraryChanged += () => Dispatcher.UIThread.Post(Refresh);
        StormSaturnUiState.Instance.EmulationStopped += () => Dispatcher.UIThread.Post(Refresh);
        LocalizationService.LanguageChanged += _ => Dispatcher.UIThread.Post(Refresh);
        StormThemeBrushes.BindTheme(this, Refresh);
        Refresh();
    }

    private void AddTab(int idx, string locKey)
    {
        var btn = new Border
        {
            Height = 32,
            Padding = new Thickness(14, 4),
            CornerRadius = new CornerRadius(10),
            BorderThickness = new Thickness(1),
            Cursor = new Cursor(StandardCursorType.Hand)
        };
        var tb = new TextBlock
        {
            Text = LocalizationService.T(locKey),
            FontSize = 12,
            FontWeight = FontWeight.SemiBold,
            VerticalAlignment = VerticalAlignment.Center
        };
        btn.Tag = locKey;
        btn.Child = tb;
        btn.PointerPressed += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            _activeTab = idx;
            Refresh();
        };
        _tabRow.Children.Add(btn);
        _tabButtons.Add((idx, btn, tb));
    }

    public void Refresh()
    {
        if (!Dispatcher.UIThread.CheckAccess())
        {
            Dispatcher.UIThread.Post(Refresh);
            return;
        }

        _headerTitle.Text = LocalizationService.T("NavStats");
        _headerTitle.Foreground = StormThemeBrushes.Accent;
        if (_exportJsonLbl != null) _exportJsonLbl.Text = LocalizationService.T("StatsExportJson");
        if (_exportCsvLbl != null) _exportCsvLbl.Text = LocalizationService.T("StatsExportCsv");

        var primary = StormThemeBrushes.AccentPrimaryColor;
        foreach (var (idx, btn, tb) in _tabButtons)
        {
            if (btn.Tag is string key) tb.Text = LocalizationService.T(key);
            bool sel = idx == _activeTab;
            btn.Background = sel
                ? new SolidColorBrush(Color.FromArgb(60, primary.R, primary.G, primary.B))
                : StormThemeBrushes.CardSurface;
            btn.BorderBrush = sel ? new SolidColorBrush(primary) : StormThemeBrushes.SubtleBorder;
            tb.Foreground = sel ? StormThemeBrushes.PrimaryText : StormThemeBrushes.SecondaryText;
        }

        var games = StormSaturnUiState.Instance.Library.AllGames;
        var panel = new StackPanel { Spacing = 14 };

        switch (_activeTab)
        {
            case 0:
                BuildOverview(panel, games);
                break;
            case 1:
                BuildAnalytics(panel, games);
                break;
            default:
                BuildByGame(panel, games);
                break;
        }

        _contentScroll.Content = panel;
    }

    private static void BuildOverview(StackPanel panel, IReadOnlyList<SaturnGameRecord> games)
    {
        long totalSeconds = games.Sum(g => g.PlayTimeSeconds);
        int playedCount = games.Count(g => g.PlayTimeSeconds > 0);
        int favorites = games.Count(g => g.IsFavorite);
        var topGame = games.OrderByDescending(g => g.PlayTimeSeconds)
            .FirstOrDefault(g => g.PlayTimeSeconds > 0);

        var cardsGrid = new UniformGrid { Columns = 4, Margin = new Thickness(0, 0, 0, 4) };
        cardsGrid.Children.Add(BuildStatCard(LocalizationService.T("StatsTotalGames"), games.Count.ToString(CultureInfo.InvariantCulture), Color.Parse("#38BDF8")));
        cardsGrid.Children.Add(BuildStatCard(LocalizationService.T("StatsTotalTime"), FormatDuration(totalSeconds), Color.Parse("#10B981")));
        cardsGrid.Children.Add(BuildStatCard(LocalizationService.T("StatsPlayedGames"), playedCount.ToString(CultureInfo.InvariantCulture), Color.Parse("#A855F7")));
        cardsGrid.Children.Add(BuildStatCard(LocalizationService.T("StatsFavorites"), favorites.ToString(CultureInfo.InvariantCulture), Color.Parse("#EF4444")));
        panel.Children.Add(cardsGrid);

        if (topGame != null)
        {
            var topCard = new AuroraGlassCard { Padding = new Thickness(16), SpotlightEnabled = true };
            var ts = new StackPanel { Spacing = 4 };
            ts.Children.Add(new TextBlock
            {
                Text = LocalizationService.T("StatsMostPlayed").ToUpperInvariant(),
                FontSize = 10.5,
                FontWeight = FontWeight.Bold,
                Foreground = StormThemeBrushes.Accent
            });
            ts.Children.Add(new TextBlock
            {
                Text = topGame.GetDisplayTitle(),
                FontSize = 16,
                FontWeight = FontWeight.Bold,
                Foreground = StormThemeBrushes.PrimaryText
            });
            ts.Children.Add(new TextBlock
            {
                Text = $"{FormatDuration(topGame.PlayTimeSeconds)} | {topGame.PlatformBadgeText} | {topGame.RegionBadgeCode} | {topGame.ProductId}",
                FontSize = 12,
                Foreground = StormThemeBrushes.SecondaryText
            });
            topCard.Content = ts;
            panel.Children.Add(topCard);
        }
    }

    private static void BuildAnalytics(StackPanel panel, IReadOnlyList<SaturnGameRecord> games)
    {
        var played = games.Where(g => g.PlayTimeSeconds > 0)
            .OrderByDescending(g => g.PlayTimeSeconds)
            .Take(10)
            .ToList();

        var card = new AuroraGlassCard { Padding = new Thickness(16), SpotlightEnabled = true };
        var stack = new StackPanel { Spacing = 10 };
        stack.Children.Add(new TextBlock
        {
            Text = LocalizationService.T("StatsTabAnalytics").ToUpperInvariant(),
            FontSize = 11,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.Accent
        });

        if (played.Count == 0)
        {
            stack.Children.Add(new TextBlock
            {
                Text = "-",
                FontSize = 12,
                Foreground = StormThemeBrushes.SecondaryText
            });
        }
        else
        {
            double maxVal = Math.Max(1.0, played.Max(g => (double)g.PlayTimeSeconds));
            var accent = StormThemeBrushes.AccentPrimaryColor;

            foreach (var game in played)
            {
                double ratio = Math.Clamp(game.PlayTimeSeconds / maxVal, 0.04, 1.0);

                var row = new Grid
                {
                    ColumnDefinitions = new ColumnDefinitions("220,*,90"),
                    ColumnSpacing = 10
                };
                row.Children.Add(new TextBlock
                {
                    Text = game.GetDisplayTitle(),
                    FontSize = 11.5,
                    Foreground = StormThemeBrushes.PrimaryText,
                    TextTrimming = TextTrimming.CharacterEllipsis,
                    VerticalAlignment = VerticalAlignment.Center
                });

                var track = new Border
                {
                    Height = 14,
                    CornerRadius = new CornerRadius(7),
                    Background = StormThemeBrushes.RowSurface,
                    VerticalAlignment = VerticalAlignment.Center,
                    ClipToBounds = true
                };
                var barGrid = new Grid();
                var fill = new Border
                {
                    HorizontalAlignment = HorizontalAlignment.Left,
                    Width = Math.Max(16, 360 * ratio),
                    CornerRadius = new CornerRadius(7),
                    Background = new SolidColorBrush(accent)
                };
                barGrid.Children.Add(fill);
                track.Child = barGrid;
                row.Children.Add(track);
                Grid.SetColumn(track, 1);

                var lbl = new TextBlock
                {
                    Text = FormatDuration(game.PlayTimeSeconds),
                    FontSize = 11,
                    Foreground = StormThemeBrushes.SecondaryText,
                    HorizontalAlignment = HorizontalAlignment.Right,
                    VerticalAlignment = VerticalAlignment.Center
                };
                row.Children.Add(lbl);
                Grid.SetColumn(lbl, 2);

                stack.Children.Add(row);
            }
        }

        card.Content = stack;
        panel.Children.Add(card);

        // Platform breakdown card
        var platCard = new AuroraGlassCard { Padding = new Thickness(16), SpotlightEnabled = true };
        var platStack = new StackPanel { Spacing = 6 };
        foreach (var grp in games.GroupBy(g => g.PlatformBadgeText))
        {
            long pSec = grp.Sum(g => g.PlayTimeSeconds);
            platStack.Children.Add(new TextBlock
            {
                Text = LocalizationService.F("StatsPlatformRowFmt", grp.Key, grp.Count(), pSec / 60),
                FontSize = 12,
                Foreground = StormThemeBrushes.BodyText
            });
        }
        platCard.Content = platStack;
        panel.Children.Add(platCard);
    }

    private static void BuildByGame(StackPanel panel, IReadOnlyList<SaturnGameRecord> games)
    {
        var sorted = games.OrderByDescending(g => g.PlayTimeSeconds)
            .ThenBy(g => g.GetDisplayTitle(), StringComparer.OrdinalIgnoreCase)
            .ToList();

        foreach (var game in sorted)
        {
            var row = new Border
            {
                Padding = new Thickness(12, 8),
                CornerRadius = new CornerRadius(10),
                Background = StormThemeBrushes.CardSurface,
                BorderBrush = StormThemeBrushes.SubtleBorder,
                BorderThickness = new Thickness(1),
                Cursor = new Cursor(StandardCursorType.Hand)
            };
            var g = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto,Auto"), ColumnSpacing = 12 };
            var left = new StackPanel { Spacing = 2 };
            left.Children.Add(new TextBlock
            {
                Text = game.GetDisplayTitle(),
                FontSize = 12.5,
                FontWeight = FontWeight.SemiBold,
                Foreground = StormThemeBrushes.PrimaryText,
                TextTrimming = TextTrimming.CharacterEllipsis
            });
            left.Children.Add(new TextBlock
            {
                Text = $"{game.ProductId} | {game.RegionBadgeCode} | {game.PlatformBadgeText}",
                FontSize = 10.5,
                Foreground = StormThemeBrushes.SecondaryText
            });
            g.Children.Add(left);

            var timeText = new TextBlock
            {
                Text = FormatDuration(game.PlayTimeSeconds),
                FontSize = 11.5,
                FontWeight = FontWeight.Bold,
                Foreground = StormThemeBrushes.Accent,
                VerticalAlignment = VerticalAlignment.Center
            };
            g.Children.Add(timeText);
            Grid.SetColumn(timeText, 1);

            var favText = new TextBlock
            {
                Text = game.IsFavorite ? "*" : "-",
                FontSize = 12,
                Foreground = game.IsFavorite ? new SolidColorBrush(Color.Parse("#FACC15")) : StormThemeBrushes.SecondaryText,
                VerticalAlignment = VerticalAlignment.Center
            };
            g.Children.Add(favText);
            Grid.SetColumn(favText, 2);

            row.Child = g;
            row.PointerPressed += (_, _) =>
            {
                StormSaturnUiState.Instance.SelectGame(game);
                StormSaturnUiState.Instance.StartEmulation(game);
            };
            panel.Children.Add(row);
        }
    }

    private async Task ExportStatsAsync(bool isCsv)
    {
        var top = TopLevel.GetTopLevel(this);
        if (top?.StorageProvider == null) return;
        string ext = isCsv ? "csv" : "json";
        var file = await top.StorageProvider.SaveFilePickerAsync(new FilePickerSaveOptions
        {
            Title = isCsv ? LocalizationService.T("StatsExportCsv") : LocalizationService.T("StatsExportJson"),
            SuggestedFileName = $"storm_saturn_stats.{ext}",
            DefaultExtension = ext,
            FileTypeChoices =
            [
                new FilePickerFileType(ext.ToUpperInvariant()) { Patterns = [$"*.{ext}"] }
            ]
        });
        string? outPath = file?.TryGetLocalPath();
        if (string.IsNullOrWhiteSpace(outPath)) return;

        var games = StormSaturnUiState.Instance.Library.AllGames;
        string payload;
        if (isCsv)
        {
            var sb = new StringBuilder();
            sb.AppendLine("Title,ProductId,Region,Platform,Favorite,PlayTimeSeconds,PlayTimeFormatted");
            foreach (var g in games.OrderByDescending(x => x.PlayTimeSeconds))
            {
                string escTitle = g.GetDisplayTitle().Replace("\"", "\"\"");
                string escPid = (g.ProductId ?? string.Empty).Replace("\"", "\"\"");
                sb.AppendLine($"\"{escTitle}\",\"{escPid}\",{g.RegionBadgeCode},{g.PlatformBadgeText},{g.IsFavorite},{g.PlayTimeSeconds},\"{FormatDuration(g.PlayTimeSeconds)}\"");
            }
            payload = sb.ToString();
        }
        else
        {
            var exportObj = new
            {
                ExportedAtUtc = DateTimeOffset.UtcNow,
                TotalGames = games.Count,
                PlayedGames = games.Count(x => x.PlayTimeSeconds > 0),
                TotalPlayTimeSeconds = games.Sum(x => x.PlayTimeSeconds),
                Favorites = games.Count(x => x.IsFavorite),
                Games = games.OrderByDescending(x => x.PlayTimeSeconds).Select(g => new
                {
                    Title = g.GetDisplayTitle(),
                    g.ProductId,
                    Region = g.RegionBadgeCode,
                    Platform = g.PlatformBadgeText,
                    g.IsFavorite,
                    g.PlayTimeSeconds,
                    PlayTimeFormatted = FormatDuration(g.PlayTimeSeconds)
                })
            };
            payload = JsonSerializer.Serialize(exportObj, new JsonSerializerOptions { WriteIndented = true });
        }

        await File.WriteAllTextAsync(outPath, payload, Encoding.UTF8);
        StormSaturnUiState.Instance.NotifyStatus(LocalizationService.F("StatsExportSavedFmt", Path.GetFileName(outPath)));
    }

    private static AuroraGlassCard BuildStatCard(string title, string value, Color accent)
    {
        var card = new AuroraGlassCard
        {
            Margin = new Thickness(0, 0, 8, 8),
            Padding = new Thickness(14, 12),
            SpotlightEnabled = true
        };
        var s = new StackPanel { Spacing = 4 };
        s.Children.Add(new TextBlock
        {
            Text = title,
            FontSize = 11,
            Foreground = StormThemeBrushes.SecondaryText,
            TextTrimming = TextTrimming.CharacterEllipsis
        });
        s.Children.Add(new TextBlock
        {
            Text = value,
            FontSize = 20,
            FontWeight = FontWeight.Bold,
            Foreground = new SolidColorBrush(accent)
        });
        card.Content = s;
        return card;
    }

    private static string FormatDuration(long totalSeconds)
    {
        if (totalSeconds <= 0) return "0m";
        long hours = totalSeconds / 3600;
        long mins = (totalSeconds % 3600) / 60;
        long secs = totalSeconds % 60;
        if (hours > 0) return $"{hours}h {mins}m";
        if (mins > 0) return $"{mins}m {secs}s";
        return $"{secs}s";
    }
}
