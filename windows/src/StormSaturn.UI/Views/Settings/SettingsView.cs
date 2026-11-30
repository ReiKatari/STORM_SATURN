// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Security.Cryptography;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Platform.Storage;
using Avalonia.Threading;
using Storm.AuroraFluid.Kit.Controls;
using Storm.AuroraFluid.Kit.Icons;
using Storm.AuroraFluid.Kit.Services;
using Storm.AuroraFluid.Kit.Themes;
using StormSaturn.Core.Configuration;
using StormSaturn.Core.Engine;
using StormSaturn.Core.Localization;
using StormSaturn.Core.Native;
using StormSaturn.Core.Paths;
using StormSaturn.Core.Subsystems;
using StormSaturn.UI.Common;
using StormSaturn.UI.Views.Emulation;

namespace StormSaturn.UI.Views.Settings;

/// <summary>
/// Full 7-Tab Settings View for STORM SATURN:
/// 0=Cores/BIOS/System, 1=Video/Shaders/3D Depth, 2=Audio, 3=Controls/30 Skins/34 Buttons,
/// 4=RetroAchievements, 5=SGW Store & Library Badges, 6=Themes/Accents/Languages/Updates.
/// </summary>
public sealed class SettingsView : Grid
{
    private readonly AuroraSearchBox _searchBox;
    private readonly StackPanel _tabsRail;
    private readonly ContentControl _contentPresenter;
    private readonly TextBlock _savedFeedback;
    private readonly TextBlock _saveBtnLabel;
    private readonly List<(int Index, AuroraIconKind Icon, string Key, Border Btn, TextBlock Lbl)> _tabButtons = [];
    private int _activeTab;
    private string? _listeningKeyAction;

    public SettingsView()
    {
        Focusable = true;
        Margin = new Thickness(16, 8, 16, 12);
        RowDefinitions = new RowDefinitions("Auto,*");
        ColumnDefinitions = new ColumnDefinitions("245,*");

        var topHeader = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto"), Margin = new Thickness(0, 0, 0, 10) };
        _searchBox = new AuroraSearchBox { PlaceholderText = LocalizationService.T("SearchSettingsPlaceholder"), Height = 36, MaxWidth = 360, HorizontalAlignment = HorizontalAlignment.Left };
        topHeader.Children.Add(_searchBox);

        var rightBar = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 10 };
        _savedFeedback = new TextBlock { FontSize = 12, FontWeight = FontWeight.SemiBold, Foreground = new SolidColorBrush(Color.Parse("#10B981")), VerticalAlignment = VerticalAlignment.Center, IsVisible = false };
        rightBar.Children.Add(_savedFeedback);

        _saveBtnLabel = new TextBlock { Text = LocalizationService.T("SaveSettingsBtn"), FontWeight = FontWeight.Bold, VerticalAlignment = VerticalAlignment.Center };
        var saveBtn = new AuroraVolumetricButton { Height = 34, Padding = new Thickness(14, 0), Content = _saveBtnLabel };
        saveBtn.Click += (_, _) => SaveNow();
        rightBar.Children.Add(saveBtn);
        topHeader.Children.Add(rightBar);
        Grid.SetColumn(rightBar, 1);

        Children.Add(topHeader);
        Grid.SetColumnSpan(topHeader, 2);

        _tabsRail = new StackPanel { Spacing = 6, Margin = new Thickness(0, 0, 12, 0) };
        AddTab(0, AuroraIconKind.SettingsCore, "TabCoreSystem");
        AddTab(1, AuroraIconKind.ShaderPrism, "TabVideoShaders");
        AddTab(2, AuroraIconKind.AudioWaveDsp, "TabAudio");
        AddTab(3, AuroraIconKind.GamepadController, "TabControlsSkins");
        AddTab(4, AuroraIconKind.TrophyCrown, "TabRA");
        AddTab(5, AuroraIconKind.WifiGlobe, "TabStore");
        AddTab(6, AuroraIconKind.ThemePalette, "TabAbout");
        var railScroll = new ScrollViewer { Content = _tabsRail };
        Children.Add(railScroll);
        Grid.SetRow(railScroll, 1);

        _contentPresenter = new ContentControl();
        var card = new AuroraGlassCard { Padding = new Thickness(18), SpotlightEnabled = true, Content = new ScrollViewer { Content = _contentPresenter } };
        Children.Add(card);
        Grid.SetColumn(card, 1);
        Grid.SetRow(card, 1);

        KeyDown += OnKeybindCapture;
        LocalizationService.LanguageChanged += _ => Dispatcher.UIThread.Post(RefreshTabLabels);
        StormThemeBrushes.BindTheme(this, () => LoadTab(_activeTab));
        OpenTab(0);
    }

    public void OpenTab(int index)
    {
        _activeTab = Math.Clamp(index, 0, 6);
        foreach (var (idx, _, _, btn, lbl) in _tabButtons)
        {
            bool sel = idx == _activeTab;
            btn.Background = sel ? StormThemeBrushes.HoverSurface : StormThemeBrushes.RowSurface;
            btn.BorderBrush = sel ? StormThemeBrushes.Accent : StormThemeBrushes.SubtleBorder;
            lbl.Foreground = sel ? StormThemeBrushes.PrimaryText : StormThemeBrushes.SecondaryText;
        }
        LoadTab(_activeTab);
    }

    private void AddTab(int index, AuroraIconKind icon, string locKey)
    {
        var lbl = new TextBlock { Text = LocalizationService.T(locKey), FontSize = 11.5, FontWeight = FontWeight.SemiBold, TextWrapping = TextWrapping.Wrap, VerticalAlignment = VerticalAlignment.Center };
        var iconCtrl = new AuroraVectorIcon { Kind = icon, Size = 16, VerticalAlignment = VerticalAlignment.Center };
        var row = new Grid { ColumnDefinitions = new ColumnDefinitions("Auto,*"), ColumnSpacing = 8 };
        row.Children.Add(iconCtrl);
        row.Children.Add(lbl);
        Grid.SetColumn(lbl, 1);
        var btn = new Border
        {
            MinHeight = 40,
            Padding = new Thickness(10, 6),
            CornerRadius = new CornerRadius(10),
            BorderThickness = new Thickness(1),
            Cursor = new Cursor(StandardCursorType.Hand),
            Child = row
        };
        btn.PointerPressed += (_, _) => { AuroraTactileFeedbackService.Instance.PlayClick(); OpenTab(index); };
        _tabsRail.Children.Add(btn);
        _tabButtons.Add((index, icon, locKey, btn, lbl));
    }

    private void RefreshTabLabels()
    {
        _searchBox.PlaceholderText = LocalizationService.T("SearchSettingsPlaceholder");
        _saveBtnLabel.Text = LocalizationService.T("SaveSettingsBtn");
        foreach (var (_, _, key, _, lbl) in _tabButtons) lbl.Text = LocalizationService.T(key);
        LoadTab(_activeTab);
    }

    private void SaveNow()
    {
        StormSaturnUiState.Instance.SaveSettings(notify: true);
        _savedFeedback.Text = LocalizationService.T("SettingsSavedMsg");
        _savedFeedback.IsVisible = true;
        DispatcherTimer.RunOnce(() => _savedFeedback.IsVisible = false, TimeSpan.FromSeconds(2.5));
    }

    private void LoadTab(int tab)
    {
        _contentPresenter.Content = tab switch
        {
            0 => BuildCoreSystemTab(),
            1 => BuildVideoShadersTab(),
            2 => BuildAudioTab(),
            3 => BuildControlsSkinsTab(),
            4 => BuildRaTab(),
            5 => BuildStoreLibraryTab(),
            _ => BuildThemesUpdatesTab(),
        };
    }

    private Control BuildCoreSystemTab()
    {
        var s = StormSaturnUiState.Instance.Settings;
        var sp = new StackPanel { Spacing = 12 };
        sp.Children.Add(SectionTitle(LocalizationService.T("SecEnginesTitle")));

        var coreBox = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch };
        string readyWord = LocalizationService.T("CoreStatusReady");
        string missingWord = LocalizationService.T("CoreStatusMissing");
        foreach (var c in SaturnCoreCatalog.AllCores)
        {
            bool avail = SaturnCoreCatalog.IsCoreAvailable(c.Id, s.YmirStandalonePath);
            coreBox.Items.Add($"{c.DisplayName} - {(avail ? readyWord : missingWord)}");
        }
        int curIdx = 0;
        for (int i = 0; i < SaturnCoreCatalog.AllCores.Count; i++)
        {
            if (SaturnCoreCatalog.AllCores[i].Id == s.PreferredCore) { curIdx = i; break; }
        }
        coreBox.SelectedIndex = curIdx;

        var coreDescText = new TextBlock
        {
            Text = FormatCoreDetails(SaturnCoreCatalog.AllCores[curIdx]),
            FontSize = 11.5,
            Foreground = StormThemeBrushes.SecondaryText,
            TextWrapping = TextWrapping.Wrap
        };
        var coreDescCard = new Border
        {
            Padding = new Thickness(12, 8),
            CornerRadius = new CornerRadius(8),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            Child = coreDescText
        };

        coreBox.SelectionChanged += (_, _) =>
        {
            if (coreBox.SelectedIndex >= 0 && coreBox.SelectedIndex < SaturnCoreCatalog.AllCores.Count)
            {
                var chosen = SaturnCoreCatalog.AllCores[coreBox.SelectedIndex];
                s.PreferredCore = chosen.Id;
                coreDescText.Text = FormatCoreDetails(chosen);
                SaveNow();
            }
        };
        sp.Children.Add(coreBox);
        sp.Children.Add(coreDescCard);

        // Expansion Cartridge & Region
        sp.Children.Add(LabelRow(LocalizationService.T("LblExpCart"), MakeEnumCombo(
            [
                LocalizationService.T("CartAuto"),
                LocalizationService.T("CartNone"),
                LocalizationService.T("CartBackup"),
                LocalizationService.T("CartExt1Mb"),
                LocalizationService.T("CartExt4Mb"),
                LocalizationService.T("CartKof95"),
                LocalizationService.T("CartUltraman")
            ],
            (int)s.Cartridge, v => { s.Cartridge = (SaturnCartridge)v; SaveNow(); })));

        sp.Children.Add(LabelRow(LocalizationService.T("LblConsoleRegion"), MakeEnumCombo(
            [
                LocalizationService.T("RegAuto"),
                LocalizationService.T("RegJp"),
                LocalizationService.T("RegNa"),
                LocalizationService.T("RegEu"),
                LocalizationService.T("RegTw"),
                LocalizationService.T("RegKr")
            ],
            (int)s.Region, v => { s.Region = (SaturnRegion)v; SaveNow(); })));

        string[] padItems = [LocalizationService.T("Pad6Btn"), LocalizationService.T("Pad3dAnalog")];
        sp.Children.Add(LabelRow(LocalizationService.T("LblPad1"), MakeEnumCombo(padItems, (int)s.PadTypeP1, v => { s.PadTypeP1 = (SaturnPadType)v; SaveNow(); })));
        sp.Children.Add(LabelRow(LocalizationService.T("LblPad2"), MakeEnumCombo(padItems, (int)s.PadTypeP2, v => { s.PadTypeP2 = (SaturnPadType)v; SaveNow(); })));

        sp.Children.Add(MakeCheck(LocalizationService.T("ChkHleBios"), s.HleBiosFallback, v => { s.HleBiosFallback = v; SaveNow(); }));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkDeinterlace"), s.Deinterlace, v => { s.Deinterlace = v; SaveNow(); }));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkTransMesh"), s.TransparentMesh, v => { s.TransparentMesh = v; SaveNow(); }));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkSh2Cache"), s.Sh2CacheEmulation, v => { s.Sh2CacheEmulation = v; SaveNow(); }));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkThreadedVdp"), s.ThreadedVdp, v => { s.ThreadedVdp = v; SaveNow(); }));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkRewind"), s.RewindEnabled, v => { s.RewindEnabled = v; SaveNow(); }));

        // STORM Compiler & Performance
        sp.Children.Add(SectionTitle(LocalizationService.T("SecStormCompilerTitle")));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkStormCompiler"), s.StormCompilerEnabled, v => { s.StormCompilerEnabled = v; SaveNow(); }));
        sp.Children.Add(LabelRow(LocalizationService.T("LblPerfMode"), MakeEnumCombo(
            [
                LocalizationService.T("PerfAuto"),
                LocalizationService.T("PerfBattery"),
                LocalizationService.T("PerfBalanced"),
                LocalizationService.T("PerfMax")
            ],
            (int)s.PerformanceMode, v => { s.PerformanceMode = (SaturnPerfMode)v; SaveNow(); })));
        int[] ocSteps = [50, 75, 100, 125, 150, 175, 200];
        int ocIdx = Math.Max(0, Array.IndexOf(ocSteps, s.Sh2OverclockPct));
        var ocCombo = MakeEnumCombo(
            ["50%", "75%", "100% (Native)", "125%", "150%", "175%", "200%"],
            ocIdx, v => { s.Sh2OverclockPct = ocSteps[Math.Clamp(v, 0, ocSteps.Length - 1)]; SaveNow(); });
        ocCombo.IsEnabled = !s.RetroAchievementsHardcoreMode;
        sp.Children.Add(LabelRow(LocalizationService.T("LblSh2Overclock"), ocCombo));

        // BIOS Status Summary Card
        sp.Children.Add(SectionTitle(LocalizationService.T("SecBiosTitle")));
        string biosDir = !string.IsNullOrWhiteSpace(s.CustomBiosDirectory) ? s.CustomBiosDirectory : SaturnPaths.BiosDirectory;
        sp.Children.Add(BuildBiosSummaryCard(biosDir));

        var biosBtns = new WrapPanel { Orientation = Orientation.Horizontal, ItemSpacing = 8, LineSpacing = 6 };
        var dlBiosBtn = new AuroraVolumetricButton { Height = 32, Padding = new Thickness(12, 0) };
        var dlBiosLbl = new TextBlock { Text = LocalizationService.T("BtnDownloadBiosTools"), FontWeight = FontWeight.Bold, VerticalAlignment = VerticalAlignment.Center };
        dlBiosBtn.Content = dlBiosLbl;
        dlBiosBtn.Click += async (_, _) =>
        {
            dlBiosBtn.IsEnabled = false;
            dlBiosLbl.Text = LocalizationService.T("BiosDownloadingMsg");
            var res = await StormSaturnToolsDownloader.DownloadAndInstallAsync(biosDir);
            dlBiosBtn.IsEnabled = true;
            dlBiosLbl.Text = LocalizationService.T("BtnDownloadBiosTools");
            StormSaturnUiState.Instance.NotifyStatus(res.Success
                ? LocalizationService.T("BiosDownloadSuccessMsg")
                : $"{LocalizationService.T("BiosDownloadFailedMsg")} ({res.ErrorMessage})");
            LoadTab(0);
        };
        biosBtns.Children.Add(dlBiosBtn);

        var importSyncBtn = new AuroraVolumetricButton { Height = 32, Padding = new Thickness(12, 0) };
        importSyncBtn.Content = new TextBlock { Text = LocalizationService.T("BtnImportBiosSync"), FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center };
        importSyncBtn.Click += async (_, _) => await ImportBiosAndSyncAsync(biosDir);
        biosBtns.Children.Add(importSyncBtn);

        var syncOnlyBtn = new AuroraVolumetricButton { Height = 32, Padding = new Thickness(12, 0) };
        syncOnlyBtn.Content = new TextBlock { Text = LocalizationService.T("BtnSyncAliases"), VerticalAlignment = VerticalAlignment.Center };
        syncOnlyBtn.Click += (_, _) =>
        {
            Directory.CreateDirectory(biosDir);
            if (NativeSaturnInterop.IsAvailable) NativeSaturnInterop.storm_saturn_sync_bios_aliases(biosDir);
            StormSaturnUiState.Instance.NotifyStatus(LocalizationService.T("BiosAliasesSyncedMsg"));
            LoadTab(0);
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
            if (!string.IsNullOrWhiteSpace(dir)) { s.CustomBiosDirectory = dir; SaveNow(); LoadTab(0); }
        };
        biosBtns.Children.Add(browseBiosBtn);

        sp.Children.Add(biosBtns);
        return sp;
    }

    private static string FormatCoreDetails(SaturnCoreDescriptor desc)
    {
        string summary = LocalizationService.GetCoreSummary(desc.Id);
        var tags = new List<string> { desc.BinaryName };
        if (desc.IsStandalone) tags.Add("Direct3D 12");
        if (desc.SupportsHighResGl) tags.Add("OpenGL 1x..8x");
        if (desc.SupportsRetroAchievements) tags.Add("RetroAchievements");
        if (desc.SupportsStvArcade) tags.Add("Sega ST-V");
        return $"{summary} [{string.Join(" | ", tags)}]";
    }

    private async Task ImportBiosAndSyncAsync(string biosDir)
    {
        var top = TopLevel.GetTopLevel(this);
        if (top?.StorageProvider == null) return;
        var files = await top.StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions
        {
            Title = LocalizationService.T("BiosImportPickerTitle"),
            AllowMultiple = true,
            FileTypeFilter =
            [
                new FilePickerFileType("Saturn BIOS / ROM") { Patterns = ["*.bin", "*.ic1", "*.zip", "*.rom"] },
                FilePickerFileTypes.All
            ]
        });

        Directory.CreateDirectory(biosDir);
        foreach (var f in files)
        {
            string? src = f.TryGetLocalPath();
            if (!string.IsNullOrWhiteSpace(src) && File.Exists(src))
            {
                string dest = Path.Combine(biosDir, Path.GetFileName(src));
                if (!string.Equals(Path.GetFullPath(src), Path.GetFullPath(dest), StringComparison.OrdinalIgnoreCase))
                {
                    File.Copy(src, dest, overwrite: true);
                }
            }
        }

        if (NativeSaturnInterop.IsAvailable)
        {
            NativeSaturnInterop.storm_saturn_sync_bios_aliases(biosDir);
        }
        StormSaturnUiState.Instance.NotifyStatus(LocalizationService.T("BiosAliasesSyncedMsg"));
        LoadTab(0);
    }

    private static unsafe Control BuildBiosSummaryCard(string biosDir)
    {
        var entries = new List<(string FileName, string Role, bool Exists, bool Valid, string Md5)>();
        if (NativeSaturnInterop.IsAvailable)
        {
            StormSaturnBiosStatus st = default;
            NativeSaturnInterop.storm_saturn_inspect_bios(biosDir, &st);
            entries.Add(("sega_101.bin", LocalizationService.T("BiosRoleJp"), st.has_jp_bios != 0, st.jp_md5_valid != 0, FirstMd5(st.GetJpMd5(), Path.Combine(biosDir, "sega_101.bin"))));
            entries.Add(("mpr-17933.bin", LocalizationService.T("BiosRoleUsEu"), st.has_us_eu_bios != 0, st.us_eu_md5_valid != 0, FirstMd5(st.GetUsEuMd5(), Path.Combine(biosDir, "mpr-17933.bin"))));
            entries.Add(("saturn_bios.bin", LocalizationService.T("BiosRoleGeneric"), st.has_generic_bios != 0, st.has_generic_bios != 0, FirstMd5(st.GetGenericMd5(), Path.Combine(biosDir, "saturn_bios.bin"))));
            entries.Add(("mpr-18811-mx.ic1", LocalizationService.T("BiosRoleKof95"), st.has_kof95_rom != 0, st.has_kof95_rom != 0, ComputeMd5IfExists(Path.Combine(biosDir, "mpr-18811-mx.ic1"))));
            entries.Add(("mpr-19367-mx.ic1", LocalizationService.T("BiosRoleUltraman"), st.has_ultraman_rom != 0, st.has_ultraman_rom != 0, ComputeMd5IfExists(Path.Combine(biosDir, "mpr-19367-mx.ic1"))));
            entries.Add(("stvbios.zip", LocalizationService.T("BiosRoleStv"), st.has_stv_bios != 0, st.has_stv_bios != 0, ComputeMd5IfExists(Path.Combine(biosDir, "stvbios.zip"))));
        }
        else
        {
            (string FileName, string Role)[] defs =
            [
                ("sega_101.bin", LocalizationService.T("BiosRoleJp")),
                ("mpr-17933.bin", LocalizationService.T("BiosRoleUsEu")),
                ("saturn_bios.bin", LocalizationService.T("BiosRoleGeneric")),
                ("mpr-18811-mx.ic1", LocalizationService.T("BiosRoleKof95")),
                ("mpr-19367-mx.ic1", LocalizationService.T("BiosRoleUltraman")),
                ("stvbios.zip", LocalizationService.T("BiosRoleStv"))
            ];
            foreach (var (fn, role) in defs)
            {
                string p = Path.Combine(biosDir, fn);
                bool ok = File.Exists(p);
                entries.Add((fn, role, ok, ok, ComputeMd5IfExists(p)));
            }
        }

        int readyCount = entries.Count(e => e.Exists && e.Valid);
        var cardStack = new StackPanel { Spacing = 8 };

        var headerRow = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto"), ColumnSpacing = 10 };
        headerRow.Children.Add(new TextBlock
        {
            Text = $"{LocalizationService.T("BiosDirLabel")}: {biosDir}",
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
            var (fn, role, exists, valid, md5) = entries[i];

            string statusText = exists
                ? (valid ? LocalizationService.T("BiosStatusVerified") : LocalizationService.T("BiosStatusMismatch"))
                : LocalizationService.T("BiosStatusMissingHle");
            string statusHex = exists ? (valid ? "#10B981" : "#F59E0B") : "#64748B";

            var nameTb = new TextBlock { Text = fn, FontSize = 11.5, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.PrimaryText, VerticalAlignment = VerticalAlignment.Center };
            var roleTb = new TextBlock { Text = role, FontSize = 11, Foreground = StormThemeBrushes.SecondaryText, VerticalAlignment = VerticalAlignment.Center };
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
                Text = !string.IsNullOrWhiteSpace(md5) ? $"MD5: {md5}" : "-",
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

        return new Border
        {
            Padding = new Thickness(14),
            CornerRadius = new CornerRadius(12),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            Child = cardStack
        };
    }

    private static string FirstMd5(string nativeMd5, string filePath)
        => !string.IsNullOrWhiteSpace(nativeMd5) ? nativeMd5 : ComputeMd5IfExists(filePath);

    private static string ComputeMd5IfExists(string filePath)
    {
        try
        {
            if (!File.Exists(filePath)) return string.Empty;
            using var fs = File.OpenRead(filePath);
            byte[] hash = MD5.HashData(fs);
            return Convert.ToHexStringLower(hash);
        }
        catch
        {
            return string.Empty;
        }
    }

    private Control BuildVideoShadersTab()
    {
        var s = StormSaturnUiState.Instance.Settings;
        var sp = new StackPanel { Spacing = 12 };
        sp.Children.Add(SectionTitle(LocalizationService.T("SecVideoTitle")));

        int[] scales = [1, 2, 3, 4, 6, 8];
        int resIdx = Math.Max(0, Array.IndexOf(scales, s.ResolutionScale));
        sp.Children.Add(LabelRow(LocalizationService.T("LblInternalRes"), MakeEnumCombo(
            [LocalizationService.T("Res1x"), "2x (640x448)", "3x (960x672)", "4x (1280x896)", "6x (1920x1344)", "8x (2560x1792)"],
            resIdx, v => { s.ResolutionScale = scales[Math.Clamp(v, 0, scales.Length - 1)]; SaveNow(); })));

        Control? fsrQualityRow = null;
        Control? fsrSharpRow = null;
        void RefreshFsrRows()
        {
            bool isFsr = s.VideoFilter is SaturnVideoFilter.Fsr1 or SaturnVideoFilter.Fsr3;
            bool isCustom = s.FsrQualityMode == SaturnFsrQuality.Custom;
            if (fsrQualityRow != null) fsrQualityRow.IsVisible = isFsr;
            if (fsrSharpRow != null) fsrSharpRow.IsVisible = isFsr && isCustom;
        }

        sp.Children.Add(LabelRow(LocalizationService.T("LblVideoFilter"), MakeEnumCombo(
            [
                LocalizationService.T("VfNearest"),
                LocalizationService.T("VfBilinear"),
                LocalizationService.T("VfCrt"),
                LocalizationService.T("VfDither"),
                LocalizationService.T("VfSharpBilinear"),
                LocalizationService.T("VfVibrant"),
                LocalizationService.T("VfNtsc"),
                LocalizationService.T("VfFsr1"),
                LocalizationService.T("VfFsr3")
            ],
            (int)s.VideoFilter, v => { s.VideoFilter = (SaturnVideoFilter)v; RefreshFsrRows(); SaveNow(); })));

        fsrQualityRow = LabelRow(LocalizationService.T("LblFsrQuality"), MakeEnumCombo(
            [
                LocalizationService.T("FsrUltraQuality"),
                LocalizationService.T("FsrQuality"),
                LocalizationService.T("FsrBalanced"),
                LocalizationService.T("FsrPerf"),
                LocalizationService.T("FsrCustom")
            ],
            Math.Clamp((int)s.FsrQualityMode, 0, 4),
            v => { s.FsrQualityMode = (SaturnFsrQuality)Math.Clamp(v, 0, 4); RefreshFsrRows(); SaveNow(); }));
        sp.Children.Add(fsrQualityRow);

        fsrSharpRow = MakeSliderRow(LocalizationService.T("LblFsrSharpness"), s.FsrSharpness, 0, 100, "%", v => { s.FsrSharpness = v; SaveNow(); });
        sp.Children.Add(fsrSharpRow);
        RefreshFsrRows();

        sp.Children.Add(MakeCheck(LocalizationService.T("ChkFrameGen"), s.FrameGeneration, v => { s.FrameGeneration = v; SaveNow(); }));

        // .slangp Shader Presets
        sp.Children.Add(SectionTitle(LocalizationService.T("SecSlangTitle")));
        var slangCombo = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch };
        slangCombo.Items.Add(LocalizationService.T("SlangNone"));
        var presets = Directory.Exists(SaturnPaths.ShadersDirectory)
            ? Directory.GetFiles(SaturnPaths.ShadersDirectory, "*.slangp").OrderBy(f => f).ToList()
            : [];
        int slangIdx = 0;
        for (int i = 0; i < presets.Count; i++)
        {
            slangCombo.Items.Add(Path.GetFileName(presets[i]));
            if (string.Equals(presets[i], s.SlangpShaderPath, StringComparison.OrdinalIgnoreCase)) slangIdx = i + 1;
        }
        slangCombo.SelectedIndex = slangIdx;
        slangCombo.SelectionChanged += (_, _) =>
        {
            s.SlangpShaderPath = slangCombo.SelectedIndex <= 0 ? string.Empty : presets[slangCombo.SelectedIndex - 1];
            SaveNow();
        };
        sp.Children.Add(slangCombo);
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkLibrashader"), s.EnableLibrashader, v => { s.EnableLibrashader = v; SaveNow(); }));

        // 3D Depth
        sp.Children.Add(SectionTitle(LocalizationService.T("Sec3dDepthTitle")));
        sp.Children.Add(LabelRow(LocalizationService.T("Lbl3dMode"), MakeEnumCombo(
            [
                LocalizationService.T("D3dOff"),
                LocalizationService.T("D3dParallax"),
                LocalizationService.T("D3dAnaglyph"),
                LocalizationService.T("D3dSbsXr"),
                LocalizationService.T("D3dSbsFull"),
                LocalizationService.T("D3dInterlaced"),
                LocalizationService.T("D3dCardboard"),
                LocalizationService.T("D3dReverseInterlaced")
            ],
            (int)s.Depth3DMode, v => { s.Depth3DMode = (Saturn3DMode)v; SaveNow(); })));
        sp.Children.Add(MakeSliderRow(LocalizationService.T("Depth3DStrength"), s.Depth3DStrength, 0, 100, "%", v => { s.Depth3DStrength = v; SaveNow(); }));
        sp.Children.Add(MakeSliderRow(LocalizationService.T("Lbl3dConvergence"), s.Depth3DConvergence, -50, 50, "%", v => { s.Depth3DConvergence = v; SaveNow(); }));
        sp.Children.Add(MakeSliderRow(LocalizationService.T("Lbl3dMouseSens"), s.Depth3DMouseSensitivity, 50, 250, "%", v => { s.Depth3DMouseSensitivity = v; SaveNow(); }));

        // Aspect, Widescreen, Overscan
        sp.Children.Add(SectionTitle(LocalizationService.T("SecAspectTitle")));
        sp.Children.Add(LabelRow(LocalizationService.T("LblScaleMode"), MakeEnumCombo(
            [LocalizationService.T("ScaleFit"), LocalizationService.T("ScaleInteger"), LocalizationService.T("ScaleStretch"), LocalizationService.T("ScaleWide")],
            (int)s.ScaleMode, v => { s.ScaleMode = (SaturnScaleMode)v; SaveNow(); })));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkWidescreen169"), s.Widescreen169, v => { s.Widescreen169 = v; SaveNow(); }));
        sp.Children.Add(LabelRow(LocalizationService.T("LblOverscan"), MakeEnumCombo(
            [LocalizationService.T("OverscanOff"), LocalizationService.T("OverscanAuto"), LocalizationService.T("OverscanCustom")],
            s.OverscanCrop, v => { s.OverscanCrop = v; SaveNow(); })));
        sp.Children.Add(MakeSliderRow(LocalizationService.T("LblFirstScanline"), s.FirstScanline, 0, 40, string.Empty, v => { s.FirstScanline = v; SaveNow(); }));
        sp.Children.Add(MakeSliderRow(LocalizationService.T("LblLastScanline"), s.LastScanline, 200, 239, string.Empty, v => { s.LastScanline = v; SaveNow(); }));
        sp.Children.Add(MakeSliderRow(LocalizationService.T("LblFrameSkip"), s.FrameSkip, 0, 3, string.Empty, v => { s.FrameSkip = v; SaveNow(); }));

        return sp;
    }

    private Control BuildAudioTab()
    {
        var s = StormSaturnUiState.Instance.Settings;
        var sp = new StackPanel { Spacing = 12 };
        sp.Children.Add(SectionTitle(LocalizationService.T("SecAudioTitle")));
        sp.Children.Add(MakeSliderRow(LocalizationService.T("LblMasterVolume"), (int)Math.Round(s.MasterVolume * 100), 0, 200, "%", v => { s.MasterVolume = v / 100f; SaveNow(); }));
        sp.Children.Add(LabelRow(LocalizationService.T("LblAudioInterp"), MakeEnumCombo(
            [LocalizationService.T("InterpNearest"), LocalizationService.T("InterpLinear"), LocalizationService.T("InterpHermite")],
            s.AudioInterpMode, v => { s.AudioInterpMode = v; SaveNow(); })));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkMuteAudio"), s.AudioMuted, v => { s.AudioMuted = v; SaveNow(); }));
        return sp;
    }

    private Control BuildControlsSkinsTab()
    {
        var s = StormSaturnUiState.Instance.Settings;
        var sp = new StackPanel { Spacing = 12 };
        sp.Children.Add(SectionTitle(LocalizationService.T("SecKeymapTitle")));

        var grid = new WrapPanel { Orientation = Orientation.Horizontal };
        string[] actions = ["Up", "Down", "Left", "Right", "A", "B", "C", "X", "Y", "Z", "L", "R", "Start", "FastForward", "Rewind", "QuickSave", "QuickLoad", "SwapDisc", "Screenshot"];
        foreach (string act in actions)
        {
            string curKey = s.KeyBindings.TryGetValue(act, out string? kv) ? kv : "?";
            string actLabel = LocalizeKeyAction(act);
            var b = new AuroraVolumetricButton { Width = 195, Height = 34, Margin = new Thickness(0, 0, 8, 8) };
            var tb = new TextBlock { Text = _listeningKeyAction == act ? $"{actLabel}: [{LocalizationService.T("PressKeyPrompt")}]" : $"{actLabel}: {curKey}", FontSize = 11.5, VerticalAlignment = VerticalAlignment.Center };
            b.Content = tb;
            b.Click += (_, _) =>
            {
                _listeningKeyAction = act;
                Focus();
                LoadTab(3);
            };
            grid.Children.Add(b);
        }
        sp.Children.Add(grid);

        bool gpConnected = StormSaturnUiState.Instance.Emulator.Gamepad.IsConnected;
        sp.Children.Add(new TextBlock
        {
            Text = gpConnected ? LocalizationService.T("XInputConnected") : LocalizationService.T("XInputDisconnected"),
            FontSize = 12,
            Foreground = StormThemeBrushes.Accent
        });

        sp.Children.Add(SectionTitle(LocalizationService.T("SecSkinsOverlayTitle")));
        var skinBox = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch };
        skinBox.Items.Add(LocalizationService.T("ShellNone"));
        foreach (var sk in SaturnSkinCanvasControl.AllSkins) skinBox.Items.Add(sk.DisplayName);
        skinBox.SelectedIndex = Math.Clamp((int)s.ConsoleSkin, 0, 30);
        skinBox.SelectionChanged += (_, _) => { s.ConsoleSkin = (SaturnConsoleSkin)skinBox.SelectedIndex; StormSaturnUiState.Instance.NotifySkinOrOverlayChanged(); };
        sp.Children.Add(LabelRow(LocalizationService.T("LblConsoleShell30"), skinBox));

        var btnThemeBox = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch };
        foreach (var bt in SaturnTouchOverlayControl.AllButtonThemes) btnThemeBox.Items.Add(bt.DisplayName);
        btnThemeBox.SelectedIndex = Math.Clamp((int)s.ButtonTheme, 0, 33);
        btnThemeBox.SelectionChanged += (_, _) => { s.ButtonTheme = (SaturnButtonTheme)btnThemeBox.SelectedIndex; StormSaturnUiState.Instance.NotifySkinOrOverlayChanged(); };
        sp.Children.Add(LabelRow(LocalizationService.T("LblButtonTheme34"), btnThemeBox));

        sp.Children.Add(MakeCheck(LocalizationService.T("ChkShowTouchPad"), s.ShowTouchOverlay, v => { s.ShowTouchOverlay = v; StormSaturnUiState.Instance.NotifySkinOrOverlayChanged(); }));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkNightDimming"), s.SkinNightDimming, v => { s.SkinNightDimming = v; StormSaturnUiState.Instance.NotifySkinOrOverlayChanged(); }));
        sp.Children.Add(MakeSliderRow(LocalizationService.T("LblOverlayOpacity"), (int)Math.Round(s.OverlayOpacity * 100), 10, 100, "%", v => { s.OverlayOpacity = v / 100f; StormSaturnUiState.Instance.NotifySkinOrOverlayChanged(); }));

        return sp;
    }

    private static string LocalizeKeyAction(string act)
    {
        string key = "KeyAction_" + act;
        string val = LocalizationService.T(key);
        return string.Equals(val, key, StringComparison.Ordinal) ? act : val;
    }

    private void OnKeybindCapture(object? sender, KeyEventArgs e)
    {
        if (string.IsNullOrEmpty(_listeningKeyAction)) return;
        if (e.Key != Key.Escape)
        {
            StormSaturnUiState.Instance.Settings.KeyBindings[_listeningKeyAction] = e.Key.ToString();
            SaveNow();
        }
        _listeningKeyAction = null;
        LoadTab(3);
        e.Handled = true;
    }

    private Control BuildRaTab()
    {
        var s = StormSaturnUiState.Instance.Settings;
        var ra = StormSaturnUiState.Instance.RetroAchievements;
        var sp = new StackPanel { Spacing = 12 };
        sp.Children.Add(SectionTitle(LocalizationService.T("SecRaAccountTitle")));

        var userBox = new TextBox { PlaceholderText = LocalizationService.T("RaUserPlaceholder"), Text = s.RetroAchievementsUsername, Width = 260 };
        var passBox = new TextBox { PlaceholderText = LocalizationService.T("RaPassPlaceholder"), PasswordChar = '*', Width = 340 };
        var statusLbl = new TextBlock
        {
            Text = ra.IsLoggedIn
                ? LocalizationService.F("RaStatusSignedInFmt", ra.Username)
                : LocalizationService.T("RaStatusNotSignedIn"),
            FontSize = 12,
            Foreground = StormThemeBrushes.Accent
        };

        var loginBtn = new AuroraVolumetricButton { Height = 34, Padding = new Thickness(14, 0) };
        loginBtn.Content = new TextBlock { Text = LocalizationService.T("RaSignIn"), FontWeight = FontWeight.Bold, VerticalAlignment = VerticalAlignment.Center };
        loginBtn.Click += async (_, _) =>
        {
            var (ok, msg) = await ra.LoginAsync(userBox.Text ?? string.Empty, passBox.Text ?? string.Empty);
            Dispatcher.UIThread.Post(() =>
            {
                if (ok)
                {
                    s.RetroAchievementsUsername = ra.Username;
                    s.RetroAchievementsToken = ra.Token;
                    s.RetroAchievementsPoints = ra.Points;
                    s.RetroAchievementsSoftcorePoints = ra.SoftcorePoints;
                    s.RetroAchievementsRank = ra.Rank;
                    SaveNow();
                }
                statusLbl.Text = msg;
            });
        };

        var logoutBtn = new AuroraVolumetricButton { Height = 34, Padding = new Thickness(14, 0) };
        logoutBtn.Content = new TextBlock { Text = LocalizationService.T("RaSignOut"), VerticalAlignment = VerticalAlignment.Center };
        logoutBtn.Click += (_, _) =>
        {
            ra.Logout();
            s.RetroAchievementsUsername = string.Empty;
            s.RetroAchievementsTokenEncrypted = string.Empty;
            SaveNow();
            statusLbl.Text = LocalizationService.T("RaStatusSignedOut");
        };

        sp.Children.Add(new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, Children = { userBox, passBox } });
        sp.Children.Add(new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, Children = { loginBtn, logoutBtn } });
        sp.Children.Add(statusLbl);

        sp.Children.Add(MakeCheck(LocalizationService.T("ChkRaEnable"), s.RetroAchievementsEnabled, v => { s.RetroAchievementsEnabled = v; SaveNow(); }));
        sp.Children.Add(MakeCheck(
            LocalizationService.T("ChkRaHardcore"),
            s.RetroAchievementsHardcoreMode,
            v => StormSaturnUiState.Instance.RequestToggleHardcoreMode(v, () => Dispatcher.UIThread.Post(() => LoadTab(4)))));
        sp.Children.Add(MakeCheck(
            LocalizationService.T("ChkRaUnofficial"),
            s.RaUnofficialEnabled,
            v => { s.RaUnofficialEnabled = v; SaveNow(); StormSaturnUiState.Instance.Emulator.RefreshRaRuntimeRules(); }));
        sp.Children.Add(MakeCheck(
            LocalizationService.T("ChkRaEncore"),
            s.RaEncoreEnabled,
            v => { s.RaEncoreEnabled = v; SaveNow(); StormSaturnUiState.Instance.Emulator.RefreshRaRuntimeRules(); }));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkRaRichPresence"), s.RetroAchievementsRichPresence, v => { s.RetroAchievementsRichPresence = v; SaveNow(); }));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkRaNotifs"), s.RetroAchievementsNotifications, v => { s.RetroAchievementsNotifications = v; SaveNow(); }));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkRaLeaderboards"), s.RetroAchievementsLeaderboards, v => { s.RetroAchievementsLeaderboards = v; s.RetroAchievementsShowLeaderboardPopups = v; SaveNow(); }));
        return sp;
    }

    private Control BuildStoreLibraryTab()
    {
        var s = StormSaturnUiState.Instance.Settings;
        var sp = new StackPanel { Spacing = 10 };
        sp.Children.Add(SectionTitle(LocalizationService.T("SecBadgesTitle")));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkAutoCovers"), s.AutoFetchCovers, v => { s.AutoFetchCovers = v; SaveNow(); }));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkShowCovers"), s.ShowLibretroCovers, v => { s.ShowLibretroCovers = v; SaveNow(); }));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkBadgePlatform"), s.ShowPlatformBadge, v => { s.ShowPlatformBadge = v; SaveNow(); }));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkBadgeRegion"), s.ShowRegionBadge, v => { s.ShowRegionBadge = v; SaveNow(); }));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkBadgeMultiDisc"), s.ShowMultiDiscBadge, v => { s.ShowMultiDiscBadge = v; SaveNow(); }));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkBadgeRa"), s.ShowRaBadge, v => { s.ShowRaBadge = v; SaveNow(); }));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkBadgeRus"), s.ShowRusBadge, v => { s.ShowRusBadge = v; SaveNow(); }));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkBadgeSgwUpdate"), s.ShowSgwUpdateBadge, v => { s.ShowSgwUpdateBadge = v; SaveNow(); }));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkBadgeCart"), s.ShowCartBadge, v => { s.ShowCartBadge = v; SaveNow(); }));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkAutoGameUpdates"), s.AutoCheckGameUpdates, v => { s.AutoCheckGameUpdates = v; SaveNow(); }));
        return sp;
    }

    private Control BuildThemesUpdatesTab()
    {
        var s = StormSaturnUiState.Instance.Settings;
        var sp = new StackPanel { Spacing = 12 };
        sp.Children.Add(SectionTitle(LocalizationService.T("SecThemesLangTitle")));

        var themeBox = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch };
        var themes = AuroraThemeManager.Instance.GetAvailableThemes().ToList();
        int tIdx = 0;
        for (int i = 0; i < themes.Count; i++)
        {
            themeBox.Items.Add(themes[i].DisplayName);
            if (string.Equals(themes[i].Id, AuroraThemeManager.Instance.CurrentTheme.Id, StringComparison.OrdinalIgnoreCase)) tIdx = i;
        }
        themeBox.SelectedIndex = tIdx;
        themeBox.SelectionChanged += (_, _) =>
        {
            var th = themes[Math.Clamp(themeBox.SelectedIndex, 0, themes.Count - 1)];
            s.Theme = th.DisplayName;
            AuroraThemeManager.Instance.ApplyTheme(th.Id);
            SaveNow();
        };
        sp.Children.Add(LabelRow(LocalizationService.T("LblStormTheme"), themeBox));

        var accentBox = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch };
        var accents = Enum.GetValues<AuroraAccentKind>();
        int aIdx = Array.IndexOf(accents, AuroraThemeManager.Instance.CurrentAccentOverride);
        foreach (var a in accents) accentBox.Items.Add(a.ToString());
        accentBox.SelectedIndex = Math.Max(0, aIdx);
        accentBox.SelectionChanged += (_, _) =>
        {
            var acc = accents[Math.Clamp(accentBox.SelectedIndex, 0, accents.Length - 1)];
            s.AccentName = acc.ToString();
            AuroraThemeManager.Instance.ApplyTheme(AuroraThemeManager.Instance.CurrentTheme.Id, acc);
            SaveNow();
        };
        sp.Children.Add(LabelRow(LocalizationService.T("LblAccentColor"), accentBox));

        var langBox = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch };
        int lIdx = 0;
        for (int i = 0; i < LocalizationService.SupportedLanguages.Count; i++)
        {
            var l = LocalizationService.SupportedLanguages[i];
            langBox.Items.Add($"{l.NativeName} ({l.EnglishName})");
            if (string.Equals(l.Code, LocalizationService.CurrentLanguage, StringComparison.OrdinalIgnoreCase)) lIdx = i;
        }
        langBox.SelectedIndex = lIdx;
        langBox.SelectionChanged += (_, _) =>
        {
            var l = LocalizationService.SupportedLanguages[Math.Clamp(langBox.SelectedIndex, 0, LocalizationService.SupportedLanguages.Count - 1)];
            s.Language = l.Code;
            LocalizationService.CurrentLanguage = l.Code;
            SaveNow();
        };
        sp.Children.Add(LabelRow(LocalizationService.T("LblLanguage"), langBox));

        sp.Children.Add(SectionTitle(LocalizationService.F("SecUpdatesAboutFmt", LocalizationService.AppVersion)));
        sp.Children.Add(LabelRow(LocalizationService.T("LblUpdateMirror"), MakeEnumCombo(
            ["STORM GAMES WORLD (stormgamesworld.ru)", "GitHub Releases (ReiKatari/STORM_SATURN)"],
            string.Equals(s.DefaultUpdateSource, "github", StringComparison.OrdinalIgnoreCase) ? 1 : 0,
            v => { s.DefaultUpdateSource = v == 1 ? "github" : "storm"; SaveNow(); })));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkAutoCheckUpdates"), s.AutoCheckUpdates, v => { s.AutoCheckUpdates = v; SaveNow(); }));

        var updBtn = new AuroraVolumetricButton { Height = 34, Width = 240, HorizontalAlignment = HorizontalAlignment.Left };
        updBtn.Content = new TextBlock { Text = LocalizationService.T("MenuCheckUpdates"), FontWeight = FontWeight.Bold, VerticalAlignment = VerticalAlignment.Center };
        updBtn.Click += (_, _) => StormSaturnUiState.Instance.RequestUpdateCheck(true);
        sp.Children.Add(updBtn);

        return sp;
    }

    private static TextBlock SectionTitle(string text) => new()
    {
        Text = text,
        FontSize = 14,
        FontWeight = FontWeight.Black,
        Foreground = StormThemeBrushes.Accent,
        Margin = new Thickness(0, 6, 0, 2),
        TextWrapping = TextWrapping.Wrap
    };

    private static Control LabelRow(string label, Control control)
    {
        var g = new Grid { ColumnDefinitions = new ColumnDefinitions("280,*"), ColumnSpacing = 12 };
        g.Children.Add(new TextBlock { Text = label, FontSize = 12, Foreground = StormThemeBrushes.PrimaryText, VerticalAlignment = VerticalAlignment.Center, TextWrapping = TextWrapping.Wrap });
        g.Children.Add(control);
        Grid.SetColumn(control, 1);
        return g;
    }

    private static ComboBox MakeEnumCombo(string[] items, int selected, Action<int> onChanged)
    {
        var cb = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch };
        foreach (string it in items) cb.Items.Add(it);
        cb.SelectedIndex = Math.Clamp(selected, 0, Math.Max(0, items.Length - 1));
        cb.SelectionChanged += (_, _) => onChanged(cb.SelectedIndex);
        return cb;
    }

    private static CheckBox MakeCheck(string label, bool value, Action<bool> onChanged)
    {
        var chk = new CheckBox
        {
            Content = new TextBlock { Text = label, Foreground = StormThemeBrushes.PrimaryText, TextWrapping = TextWrapping.Wrap },
            IsChecked = value,
            Foreground = StormThemeBrushes.PrimaryText
        };
        chk.IsCheckedChanged += (_, _) => onChanged(chk.IsChecked == true);
        return chk;
    }

    private static Control MakeSliderRow(string label, int current, int min, int max, string unit, Action<int> onChanged)
    {
        var lbl = new TextBlock { Text = $"{label}: {current}{unit}", FontSize = 12, Foreground = StormThemeBrushes.PrimaryText, VerticalAlignment = VerticalAlignment.Center };
        var sl = new Slider { Minimum = min, Maximum = max, Value = Math.Clamp(current, min, max), VerticalAlignment = VerticalAlignment.Center };
        sl.PropertyChanged += (_, ch) =>
        {
            if (ch.Property == Slider.ValueProperty)
            {
                int val = (int)Math.Round(sl.Value);
                lbl.Text = $"{label}: {val}{unit}";
                onChanged(val);
            }
        };
        var g = new Grid { ColumnDefinitions = new ColumnDefinitions("280,*"), ColumnSpacing = 12 };
        g.Children.Add(lbl);
        g.Children.Add(sl);
        Grid.SetColumn(sl, 1);
        return g;
    }
}
