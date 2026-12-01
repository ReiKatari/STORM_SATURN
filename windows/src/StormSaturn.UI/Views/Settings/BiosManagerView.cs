// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Platform.Storage;
using Storm.AuroraFluid.Kit.Controls;
using StormSaturn.Core.Localization;
using StormSaturn.Core.Paths;
using StormSaturn.Core.Subsystems;
using StormSaturn.UI.Common;

namespace StormSaturn.UI.Views.Settings;

/// <summary>
/// Dedicated BIOS Manager view supporting standard Sega Saturn BIOS, isolated JVC Victor V-Saturn BIOS
/// (vsaturn_bios.bin + aliases vsaturn.bin, mpr-17940.bin, jvc_vsaturn.bin), Expansion ROM carts, and ST-V BIOS.
/// </summary>
public sealed class BiosManagerView : StackPanel
{
    private readonly Action? _onChanged;
    private readonly string _biosDir;

    public BiosManagerView(string? customBiosDir = null, Action? onBiosDirChanged = null)
    {
        Spacing = 10;
        _onChanged = onBiosDirChanged;
        _biosDir = !string.IsNullOrWhiteSpace(customBiosDir) ? customBiosDir : SaturnPaths.BiosDirectory;
        Rebuild();
    }

    public void Rebuild()
    {
        Children.Clear();
        var entries = BiosService.InspectAll(_biosDir);
        int readyCount = entries.Count(e => e.Exists && e.Md5Valid);

        var cardStack = new StackPanel { Spacing = 8 };
        var headerRow = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto"), ColumnSpacing = 10 };
        headerRow.Children.Add(new TextBlock
        {
            Text = $"{LocalizationService.T("BiosDirLabel")}: {_biosDir}",
            FontSize = 11.5,
            Foreground = StormThemeBrushes.SecondaryText,
            TextWrapping = TextWrapping.Wrap,
            VerticalAlignment = VerticalAlignment.Center
        });
        var summaryBadge = new Border
        {
            Padding = new Thickness(8, 3),
            CornerRadius = new CornerRadius(6),
            Background = new SolidColorBrush(Color.Parse(readyCount > 0 ? "#065F46" : "#334155")),
            Child = new TextBlock
            {
                Text = LocalizationService.F("BiosSummaryReadyFmt", readyCount, entries.Count),
                FontSize = 10.5,
                FontWeight = FontWeight.Bold,
                Foreground = Brushes.White
            }
        };
        headerRow.Children.Add(summaryBadge);
        Grid.SetColumn(summaryBadge, 1);
        cardStack.Children.Add(headerRow);

        var table = new Grid { ColumnDefinitions = new ColumnDefinitions("175,*,Auto,Auto"), RowSpacing = 6, ColumnSpacing = 10 };
        for (int i = 0; i < entries.Count; i++)
        {
            table.RowDefinitions.Add(new RowDefinition(GridLength.Auto));
            var e = entries[i];

            string roleText = e.Key switch
            {
                "jp" => LocalizationService.T("BiosRoleJp"),
                "useu" => LocalizationService.T("BiosRoleUsEu"),
                "vsaturn" => LocalizationService.T("BiosRoleVSaturn"),
                "generic" => LocalizationService.T("BiosRoleGeneric"),
                "kof95" => LocalizationService.T("BiosRoleKof95"),
                "ultraman" => LocalizationService.T("BiosRoleUltraman"),
                "stv" => LocalizationService.T("BiosRoleStv"),
                _ => e.Role,
            };

            string statusText = e.Exists
                ? (e.Md5Valid ? LocalizationService.T("BiosStatusVerified") : LocalizationService.T("BiosStatusMismatch"))
                : LocalizationService.T("BiosStatusMissingHle");
            string statusHex = e.Exists ? (e.Md5Valid ? "#10B981" : "#F59E0B") : "#64748B";
            if (e.Key == "vsaturn" && e.Exists && e.SizeValid)
            {
                statusHex = e.Md5Valid ? "#14B8A6" : "#F59E0B";
            }

            var nameTb = new TextBlock { Text = e.DisplayName, FontSize = 11.5, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.PrimaryText, VerticalAlignment = VerticalAlignment.Center };
            string aliasNote = e.Aliases.Length > 0 ? $" ({string.Join(", ", e.Aliases)})" : string.Empty;
            var roleTb = new TextBlock
            {
                Text = e.Key == "vsaturn" ? roleText + aliasNote : roleText,
                FontSize = 11,
                Foreground = StormThemeBrushes.SecondaryText,
                TextWrapping = TextWrapping.Wrap,
                VerticalAlignment = VerticalAlignment.Center
            };
            var statusPill = new Border
            {
                Padding = new Thickness(7, 2),
                CornerRadius = new CornerRadius(5),
                Background = new SolidColorBrush(Color.Parse(statusHex)),
                VerticalAlignment = VerticalAlignment.Center,
                Child = new TextBlock { Text = statusText, FontSize = 10, FontWeight = FontWeight.Bold, Foreground = Brushes.White }
            };
            var md5Tb = new TextBlock
            {
                Text = !string.IsNullOrWhiteSpace(e.ActualMd5) ? $"MD5: {e.ActualMd5}" : "-",
                FontSize = 10,
                FontFamily = new FontFamily("Consolas, monospace"),
                Foreground = StormThemeBrushes.SecondaryText,
                VerticalAlignment = VerticalAlignment.Center
            };

            Grid.SetRow(nameTb, i); Grid.SetColumn(nameTb, 0);
            Grid.SetRow(roleTb, i); Grid.SetColumn(roleTb, 1);
            Grid.SetRow(statusPill, i); Grid.SetColumn(statusPill, 2);
            Grid.SetRow(md5Tb, i); Grid.SetColumn(md5Tb, 3);
            table.Children.Add(nameTb);
            table.Children.Add(roleTb);
            table.Children.Add(statusPill);
            table.Children.Add(md5Tb);
        }
        cardStack.Children.Add(table);

        Children.Add(new Border
        {
            Padding = new Thickness(14),
            CornerRadius = new CornerRadius(12),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            Child = cardStack
        });

        var biosBtns = new WrapPanel { Orientation = Orientation.Horizontal, ItemSpacing = 8, LineSpacing = 6 };
        var dlBiosBtn = new AuroraVolumetricButton { Height = 32, Padding = new Thickness(12, 0) };
        var dlBiosLbl = new TextBlock { Text = LocalizationService.T("BtnDownloadBiosTools"), FontWeight = FontWeight.Bold, VerticalAlignment = VerticalAlignment.Center };
        dlBiosBtn.Content = dlBiosLbl;
        dlBiosBtn.Click += async (_, _) =>
        {
            dlBiosBtn.IsEnabled = false;
            dlBiosLbl.Text = LocalizationService.T("BiosDownloadingMsg");
            var res = await StormSaturnToolsDownloader.DownloadAndInstallAsync(_biosDir);
            if (res.Success) BiosService.SyncAllAliases(_biosDir);
            dlBiosBtn.IsEnabled = true;
            dlBiosLbl.Text = LocalizationService.T("BtnDownloadBiosTools");
            StormSaturnUiState.Instance.NotifyStatus(res.Success
                ? LocalizationService.T("BiosDownloadSuccessMsg")
                : $"{LocalizationService.T("BiosDownloadFailedMsg")} ({res.ErrorMessage})");
            Rebuild();
        };
        biosBtns.Children.Add(dlBiosBtn);

        var importSyncBtn = new AuroraVolumetricButton { Height = 32, Padding = new Thickness(12, 0) };
        importSyncBtn.Content = new TextBlock { Text = LocalizationService.T("BtnImportBiosSync"), FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center };
        importSyncBtn.Click += async (_, _) => await ImportBiosAndSyncAsync();
        biosBtns.Children.Add(importSyncBtn);

        var syncOnlyBtn = new AuroraVolumetricButton { Height = 32, Padding = new Thickness(12, 0) };
        syncOnlyBtn.Content = new TextBlock { Text = LocalizationService.T("BtnSyncAliases"), VerticalAlignment = VerticalAlignment.Center };
        syncOnlyBtn.Click += (_, _) =>
        {
            BiosService.SyncAllAliases(_biosDir);
            StormSaturnUiState.Instance.NotifyStatus(LocalizationService.T("BiosAliasesSyncedMsg"));
            Rebuild();
        };
        biosBtns.Children.Add(syncOnlyBtn);

        var browseBiosBtn = new AuroraVolumetricButton { Height = 32, Padding = new Thickness(12, 0) };
        browseBiosBtn.Content = new TextBlock { Text = LocalizationService.T("BtnBrowseBiosDir"), VerticalAlignment = VerticalAlignment.Center };
        browseBiosBtn.Click += async (_, _) =>
        {
            var top = TopLevel.GetTopLevel(this);
            if (top?.StorageProvider == null) return;
            var res = await top.StorageProvider.OpenFolderPickerAsync(new FolderPickerOpenOptions { Title = LocalizationService.T("BtnBrowseBiosDir"), AllowMultiple = false });
            string? dir = res.Count > 0 ? res[0].TryGetLocalPath() : null;
            if (!string.IsNullOrWhiteSpace(dir))
            {
                StormSaturnUiState.Instance.Settings.CustomBiosDirectory = dir;
                StormSaturnUiState.Instance.SaveSettings(notify: true);
                _onChanged?.Invoke();
            }
        };
        biosBtns.Children.Add(browseBiosBtn);

        Children.Add(biosBtns);
    }

    private async Task ImportBiosAndSyncAsync()
    {
        var top = TopLevel.GetTopLevel(this);
        if (top?.StorageProvider == null) return;
        var files = await top.StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions
        {
            Title = LocalizationService.T("BiosImportPickerTitle"),
            AllowMultiple = true,
            FileTypeFilter =
            [
                new FilePickerFileType("Saturn / V-Saturn / ST-V BIOS") { Patterns = ["*.bin", "*.ic1", "*.zip", "*.rom"] },
                FilePickerFileTypes.All
            ]
        });

        foreach (var f in files)
        {
            string? src = f.TryGetLocalPath();
            if (!string.IsNullOrWhiteSpace(src))
            {
                BiosService.ImportBiosFile(src, _biosDir);
            }
        }

        BiosService.SyncAllAliases(_biosDir);
        StormSaturnUiState.Instance.NotifyStatus(LocalizationService.T("BiosAliasesSyncedMsg"));
        Rebuild();
    }
}
