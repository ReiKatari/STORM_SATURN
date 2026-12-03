// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Runtime.InteropServices;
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
        bool isRu = string.Equals(LocalizationService.CurrentLanguage, "ru", StringComparison.OrdinalIgnoreCase);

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
            Padding = new Thickness(10, 6),
            BorderBrush = StormThemeBrushes.Accent,
            BorderThickness = new Thickness(2, 0, 0, 0),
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

        // Consolidated Unified Engine Card (STORM CORE + Execution Profile + STORM COMPILER + JIT Cache + SH-2 Clock + Threading)
        var engineStack = new StackPanel { Spacing = 10 };
        engineStack.Children.Add(new TextBlock
        {
            Text = isRu ? "Единый движок STORM CORE" : "STORM CORE Engine",
            FontSize = 12.5,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.Accent
        });
        engineStack.Children.Add(LabelRow(isRu ? "Ядро STORM CORE" : "STORM CORE", coreBox));
        engineStack.Children.Add(coreDescCard);

        static string GetExecProfileDesc(SaturnExecutionProfile p) => p switch
        {
            SaturnExecutionProfile.PerformanceHW => LocalizationService.T("ExecProfDescPerf"),
            SaturnExecutionProfile.AccuracySwJit => LocalizationService.T("ExecProfDescAcc"),
            SaturnExecutionProfile.YmirThreaded => LocalizationService.T("ExecProfDescThreaded"),
            _ => LocalizationService.T("ExecProfDescAuto"),
        };

        var execProfDescText = new TextBlock
        {
            Text = GetExecProfileDesc(s.ExecutionProfile),
            FontSize = 11.5,
            Foreground = StormThemeBrushes.SecondaryText,
            TextWrapping = TextWrapping.Wrap
        };
        engineStack.Children.Add(LabelRow(
            isRu ? "Профиль исполнения" : "Execution Profile",
            MakeEnumCombo(
                [
                    isRu ? "Auto-Hybrid (Рекомендуется)" : "Auto-Hybrid (Recommended)",
                    "Performance HW (GPU Compute)",
                    isRu ? "Accuracy SW (Потактовый STORM CORE)" : "Accuracy SW (STORM CORE Cycle)",
                    "STORM THREADED (Dual SH-2)"
                ],
                (int)s.ExecutionProfile,
                v =>
                {
                    s.ExecutionProfile = (SaturnExecutionProfile)Math.Clamp(v, 0, 3);
                    execProfDescText.Text = GetExecProfileDesc(s.ExecutionProfile);
                    SyncDerivedEngineSettings(s);
                    SaveNow();
                })));
        engineStack.Children.Add(new Border
        {
            Padding = new Thickness(10, 5),
            BorderBrush = StormThemeBrushes.Accent,
            BorderThickness = new Thickness(2, 0, 0, 0),
            Child = execProfDescText
        });

        static string GetCompilerModeDesc(SaturnCompilerMode m) => m switch
        {
            SaturnCompilerMode.Off => LocalizationService.T("CompModeDescOff"),
            SaturnCompilerMode.Balanced => LocalizationService.T("CompModeDescBalanced"),
            SaturnCompilerMode.Supercharged => LocalizationService.T("CompModeDescTurbo"),
            _ => LocalizationService.T("CompModeDescMax"),
        };

        int effCompilerIdx = s.StormCompilerEnabled
            ? Math.Clamp((int)s.CompilerMode, 0, 3)
            : (int)SaturnCompilerMode.Off;
        var compModeDescText = new TextBlock
        {
            Text = GetCompilerModeDesc((SaturnCompilerMode)effCompilerIdx),
            FontSize = 11.5,
            Foreground = StormThemeBrushes.SecondaryText,
            TextWrapping = TextWrapping.Wrap
        };
        engineStack.Children.Add(LabelRow(
            isRu ? "Режим STORM COMPILER" : "STORM COMPILER Mode",
            MakeEnumCombo(
                [
                    isRu ? "Отключен (Безопасный интерпретатор)" : "Off (Safe Interpreter)",
                    isRu ? "Сбалансированный STORM COMPILER JIT" : "Balanced STORM COMPILER JIT",
                    "STORM TURBO (SH-2 + DSP)",
                    isRu ? "Максимум (Агрессивный STORM COMPILER)" : "Maximum (Aggressive STORM COMPILER)"
                ],
                effCompilerIdx,
                v =>
                {
                    s.CompilerMode = (SaturnCompilerMode)Math.Clamp(v, 0, 3);
                    compModeDescText.Text = GetCompilerModeDesc(s.CompilerMode);
                    SyncDerivedEngineSettings(s);
                    SaveNow();
                })));
        engineStack.Children.Add(new Border
        {
            Padding = new Thickness(10, 5),
            BorderBrush = StormThemeBrushes.Accent,
            BorderThickness = new Thickness(2, 0, 0, 0),
            Child = compModeDescText
        });

        int[] cacheSizes = [32, 64, 128, 256, 512];
        int cacheIdx = Math.Max(0, Array.IndexOf(cacheSizes, s.JitCacheMb));
        engineStack.Children.Add(LabelRow(
            isRu ? "Кэш JIT-компилятора" : "JIT Code Cache Size",
            MakeEnumCombo(
                ["32 MB", "64 MB", "128 MB", "256 MB", "512 MB"],
                cacheIdx,
                v => { s.JitCacheMb = cacheSizes[Math.Clamp(v, 0, cacheSizes.Length - 1)]; SaveNow(); })));

        int[] ocSteps = [50, 75, 100, 125, 150, 175, 200];
        int ocIdx = Math.Max(0, Array.IndexOf(ocSteps, s.Sh2OverclockPct));
        var ocCombo = MakeEnumCombo(
            ["50%", "75%", "100% (Native)", "125%", "150%", "175%", "200%"],
            ocIdx, v => { s.Sh2OverclockPct = ocSteps[Math.Clamp(v, 0, ocSteps.Length - 1)]; SaveNow(); });
        ocCombo.IsEnabled = !s.RetroAchievementsHardcoreMode;
        engineStack.Children.Add(LabelRow(LocalizationService.T("LblSh2Overclock"), ocCombo));

        engineStack.Children.Add(MakeCheck(LocalizationService.T("ChkThreadedVdp"), s.ThreadedVdp, v => { s.ThreadedVdp = v; SaveNow(); }));
        engineStack.Children.Add(MakeCheck(isRu ? "Многопоточный аудиопроцессор SCSP" : "Threaded SCSP Sound Processor", s.ThreadedScsp, v => { s.ThreadedScsp = v; SaveNow(); }));
        engineStack.Children.Add(MakeCheck(isRu ? "Вычисления RBG (поворотные фоны VDP2)" : "RBG Compute Acceleration (VDP2 Rotation)", s.RbgCompute, v => { s.RbgCompute = v; SaveNow(); }));
        engineStack.Children.Add(MakeCheck(LocalizationService.T("ChkSh2Cache"), s.Sh2CacheEmulation, v => { s.Sh2CacheEmulation = v; SaveNow(); }));
        engineStack.Children.Add(MakeCheck(isRu ? "Ускорение чтения CD-ROM (Fast CD)" : "Fast CD-ROM Drive Seek", s.FastCd, v => { s.FastCd = v; SaveNow(); }));

        string telemetry = StormSaturnUiState.Instance.Emulator.GetCompilerTelemetry();
        if (!string.IsNullOrWhiteSpace(telemetry))
        {
            engineStack.Children.Add(new TextBlock
            {
                Text = $"Telemetry: {telemetry}",
                FontSize = 11,
                FontFamily = new FontFamily("Consolas, monospace"),
                Foreground = StormThemeBrushes.Accent,
                TextWrapping = TextWrapping.Wrap
            });
        }

        sp.Children.Add(new Border
        {
            Padding = new Thickness(14, 12),
            CornerRadius = new CornerRadius(10),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            Child = engineStack
        });

        // Hardware, Cartridge, Region, Controllers & Compatibility
        SaturnConsoleModel[] modelValues =
        [
            SaturnConsoleModel.Auto,
            SaturnConsoleModel.SegaSaturn,
            SaturnConsoleModel.VictorVSaturn,
            SaturnConsoleModel.SegaStv
        ];
        int modelIdx = Math.Max(0, Array.IndexOf(modelValues, s.ConsoleModel));
        sp.Children.Add(LabelRow(
            isRu ? "Модель консоли" : "Console Hardware Model",
            MakeEnumCombo(
                [
                    isRu ? "Авто (по образу диска)" : "Auto (Detect from Disc)",
                    "Sega Saturn (MK-80000 / HST-3200)",
                    "JVC Victor V-Saturn (RG-JX1 / RG-JX2)",
                    "Sega ST-V Titan Arcade"
                ],
                modelIdx,
                v => { s.ConsoleModel = modelValues[Math.Clamp(v, 0, modelValues.Length - 1)]; SaveNow(); })));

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
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkRewind"), s.RewindEnabled, v => { s.RewindEnabled = v; SaveNow(); }));

        // BIOS Status Summary Card (including dedicated JVC Victor V-Saturn BIOS)
        sp.Children.Add(SectionTitle(LocalizationService.T("SecBiosTitle")));
        string biosDir = !string.IsNullOrWhiteSpace(s.CustomBiosDirectory) ? s.CustomBiosDirectory : SaturnPaths.BiosDirectory;
        sp.Children.Add(new BiosManagerView(biosDir, () => LoadTab(0)));
        return sp;
    }

    private static void SyncDerivedEngineSettings(SaturnSettings s)
    {
        s.StormCompilerEnabled = s.CompilerMode != SaturnCompilerMode.Off;
        s.PerformanceMode = s.ExecutionProfile switch
        {
            SaturnExecutionProfile.PerformanceHW or SaturnExecutionProfile.YmirThreaded => SaturnPerfMode.Performance,
            SaturnExecutionProfile.AccuracySwJit => SaturnPerfMode.Balanced,
            _ => s.CompilerMode == SaturnCompilerMode.Maximum ? SaturnPerfMode.Performance : SaturnPerfMode.Auto,
        };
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

    private Control BuildVideoShadersTab()
    {
        var s = StormSaturnUiState.Instance.Settings;
        var sp = new StackPanel { Spacing = 12 };
        sp.Children.Add(SectionTitle(LocalizationService.T("SecVideoTitle")));

        // Graphics Renderer Picker (strictly Vulkan / OpenGL, Vulkan default, no version numbers in picker labels)
        sp.Children.Add(LabelRow(LocalizationService.T("LblRendererBackend"), MakeEnumCombo(
            [LocalizationService.T("RendererVulkan"), LocalizationService.T("RendererOpenGL")],
            s.RendererBackend == SaturnRendererBackend.OpenGL ? 1 : 0,
            v => { s.RendererBackend = v == 1 ? SaturnRendererBackend.OpenGL : SaturnRendererBackend.Vulkan; SaveNow(); })));

        // GPU API Info Block (device current API version AND minimum required API version)
        var gpuInfoText = new TextBlock
        {
            Text = FormatGpuApiInfoText(),
            FontSize = 11.5,
            Foreground = StormThemeBrushes.SecondaryText,
            TextWrapping = TextWrapping.Wrap
        };
        sp.Children.Add(LabelRow(LocalizationService.T("LblGpuApiInfo"), new Border
        {
            Padding = new Thickness(10, 6),
            CornerRadius = new CornerRadius(8),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            Child = gpuInfoText
        }));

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

        // RetroArch Shaders (.glsl / .glslp / .slang / .slangp / .zip) + Pass Filter/Scale + Pack Downloads
        sp.Children.Add(SectionTitle(LocalizationService.T("SecSlangTitle")));
        var shaderFiles = RetroArchSkslShaderEngine.DiscoverAllShaders();
        var slangCombo = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch };
        slangCombo.Items.Add(LocalizationService.T("SlangNone"));
        int slangIdx = 0;
        for (int i = 0; i < shaderFiles.Count; i++)
        {
            string f = shaderFiles[i];
            string label = Path.GetFileName(f);
            if (f.StartsWith(SaturnPaths.RetroArchPackDirectory, StringComparison.OrdinalIgnoreCase))
            {
                string rel = Path.GetRelativePath(SaturnPaths.RetroArchPackDirectory, f).Replace('\\', '/');
                label = $"[Pack] {rel}";
            }
            else if (f.StartsWith(SaturnPaths.CustomShadersDirectory, StringComparison.OrdinalIgnoreCase))
            {
                label = $"[Custom] {label}";
            }
            slangCombo.Items.Add(label);
            if (string.Equals(f, s.SlangpShaderPath, StringComparison.OrdinalIgnoreCase)
                || string.Equals(Path.GetFileName(f), Path.GetFileName(s.SlangpShaderPath), StringComparison.OrdinalIgnoreCase) && !string.IsNullOrWhiteSpace(s.SlangpShaderPath) && slangIdx == 0)
            {
                slangIdx = i + 1;
            }
        }
        slangCombo.SelectedIndex = slangIdx;

        AuroraNeonCheckBox? libCheck = null;
        slangCombo.SelectionChanged += (_, _) =>
        {
            if (slangCombo.SelectedIndex < 0) return;
            s.SlangpShaderPath = slangCombo.SelectedIndex == 0 ? string.Empty : shaderFiles[slangCombo.SelectedIndex - 1];
            var activeProf = s.GetOverlayProfileForPlatform(s.GetActiveConsolePlatform(StormSaturnUiState.Instance.SelectedGame?.PlatformKind));
            activeProf.RetroArchShaderPath = s.SlangpShaderPath;
            if (!string.IsNullOrWhiteSpace(s.SlangpShaderPath))
            {
                s.EnableLibrashader = true;
                if (libCheck != null) libCheck.IsChecked = true;
            }
            RetroArchSkslShaderEngine.InvalidateCache();
            SaveNow();
        };
        sp.Children.Add(slangCombo);

        libCheck = MakeCheck(LocalizationService.T("ChkLibrashader"), s.EnableLibrashader, v =>
        {
            s.EnableLibrashader = v;
            SaveNow();
        });
        sp.Children.Add(libCheck);

        string[] filterValues = ["default", "nearest", "linear"];
        int filterIdx = Math.Max(0, Array.IndexOf(filterValues, (s.ShaderPassFilter ?? "default").ToLowerInvariant()));
        sp.Children.Add(LabelRow(LocalizationService.T("LblShaderPassFilter"), MakeEnumCombo(
            [
                LocalizationService.T("ShaderFilterDefault"),
                LocalizationService.T("ShaderFilterNearest"),
                LocalizationService.T("ShaderFilterLinear")
            ],
            filterIdx,
            v =>
            {
                s.ShaderPassFilter = filterValues[Math.Clamp(v, 0, filterValues.Length - 1)];
                SaveNow();
            })));

        sp.Children.Add(LabelRow(LocalizationService.T("LblShaderPassScale"), MakeEnumCombo(
            [LocalizationService.T("ShaderScaleDefault"), "1x", "2x", "3x", "4x", "5x"],
            Math.Clamp(s.ShaderPassScale, 0, 5),
            v =>
            {
                s.ShaderPassScale = Math.Clamp(v, 0, 5);
                SaveNow();
            })));

        var shaderStatusLbl = new TextBlock
        {
            IsVisible = false,
            FontSize = 11.5,
            Foreground = StormThemeBrushes.Accent,
            TextWrapping = TextWrapping.Wrap
        };

        var shaderActionsRow = new WrapPanel { Orientation = Orientation.Horizontal };

        var importShaderBtn = new AuroraVolumetricButton
        {
            Height = 32,
            Margin = new Thickness(0, 0, 8, 6),
            Padding = new Thickness(12, 0),
            Content = new TextBlock { Text = LocalizationService.T("BtnImportShader"), FontSize = 11.5, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center }
        };
        importShaderBtn.Click += async (_, _) =>
        {
            var top = TopLevel.GetTopLevel(this);
            if (top?.StorageProvider == null) return;
            var files = await top.StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions
            {
                Title = LocalizationService.T("ShaderImportPickerTitle"),
                AllowMultiple = false,
                FileTypeFilter =
                [
                    new FilePickerFileType("RetroArch Shaders") { Patterns = ["*.glsl", "*.glslp", "*.slang", "*.slangp", "*.zip"] }
                ]
            });
            string? picked = files.Count > 0 ? files[0].TryGetLocalPath() : null;
            if (string.IsNullOrWhiteSpace(picked)) return;

            string? imported = RetroArchSkslShaderEngine.ImportCustomShader(picked);
            if (!string.IsNullOrWhiteSpace(imported))
            {
                s.SlangpShaderPath = imported;
                s.GetOverlayProfileForPlatform(s.GetActiveConsolePlatform(StormSaturnUiState.Instance.SelectedGame?.PlatformKind)).RetroArchShaderPath = imported;
                s.EnableLibrashader = true;
                SaveNow();
                StormSaturnUiState.Instance.NotifyStatus(LocalizationService.F("ShaderImportSuccessFmt", Path.GetFileName(imported)));
                LoadTab(1);
            }
            else
            {
                shaderStatusLbl.Text = LocalizationService.T("ShaderImportFailed");
                shaderStatusLbl.IsVisible = true;
            }
        };
        shaderActionsRow.Children.Add(importShaderBtn);

        AuroraVolumetricButton? dlSlangBtn = null;
        AuroraVolumetricButton? dlGlslBtn = null;

        async Task DownloadPackAsync(bool isGlsl)
        {
            if (dlSlangBtn != null) dlSlangBtn.IsEnabled = false;
            if (dlGlslBtn != null) dlGlslBtn.IsEnabled = false;
            string packLabel = isGlsl ? "shaders_glsl.zip" : "shaders_slang.zip";
            shaderStatusLbl.IsVisible = true;
            shaderStatusLbl.Text = LocalizationService.F("ShaderDownloadingFmt", packLabel);

            var prog = new Progress<StormSaturnToolsDownloader.DownloadProgress>(p =>
            {
                Dispatcher.UIThread.Post(() =>
                {
                    if (p.Stage == "extracting")
                    {
                        shaderStatusLbl.Text = LocalizationService.F("ShaderExtractingFmt", packLabel);
                    }
                    else if (p.TotalBytes > 0)
                    {
                        int pct = (int)Math.Clamp(p.DownloadedBytes * 100L / p.TotalBytes, 0, 100);
                        shaderStatusLbl.Text = $"{LocalizationService.F("ShaderDownloadingFmt", packLabel)} ({pct}%)";
                    }
                });
            });

            var res = await StormSaturnToolsDownloader.DownloadShaderPackAsync(isGlsl, prog);
            Dispatcher.UIThread.Post(() =>
            {
                if (dlSlangBtn != null) dlSlangBtn.IsEnabled = true;
                if (dlGlslBtn != null) dlGlslBtn.IsEnabled = true;
                if (res.Success)
                {
                    RetroArchSkslShaderEngine.InvalidateCache();
                    StormSaturnUiState.Instance.NotifyStatus(LocalizationService.F("ShaderPackInstalledFmt", packLabel, res.ExtractedFiles.Count));
                    LoadTab(1);
                }
                else
                {
                    shaderStatusLbl.Text = LocalizationService.F("ShaderPackFailedFmt", packLabel, res.ErrorMessage ?? "Error");
                }
            });
        }

        dlSlangBtn = new AuroraVolumetricButton
        {
            Height = 32,
            Margin = new Thickness(0, 0, 8, 6),
            Padding = new Thickness(12, 0),
            Content = new TextBlock { Text = LocalizationService.T("BtnDownloadSlangPack"), FontSize = 11.5, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center }
        };
        dlSlangBtn.Click += async (_, _) => await DownloadPackAsync(isGlsl: false);
        shaderActionsRow.Children.Add(dlSlangBtn);

        dlGlslBtn = new AuroraVolumetricButton
        {
            Height = 32,
            Margin = new Thickness(0, 0, 8, 6),
            Padding = new Thickness(12, 0),
            Content = new TextBlock { Text = LocalizationService.T("BtnDownloadGlslPack"), FontSize = 11.5, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center }
        };
        dlGlslBtn.Click += async (_, _) => await DownloadPackAsync(isGlsl: true);
        shaderActionsRow.Children.Add(dlGlslBtn);

        sp.Children.Add(shaderActionsRow);
        sp.Children.Add(shaderStatusLbl);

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
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkScreenViewLock"), s.ScreenViewLocked, v => { s.ScreenViewLocked = v; SaveNow(); }));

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
        string[] actions = ["Up", "Down", "Left", "Right", "A", "B", "C", "X", "Y", "Z", "L", "R", "Start", "FastForward", "HoldFastForward", "OpenMenu", "Rewind", "QuickSave", "QuickLoad", "SwapDisc", "Screenshot"];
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
        var activePlat = s.GetActiveConsolePlatform(StormSaturnUiState.Instance.SelectedGame?.PlatformKind);
        var prof = s.GetOverlayProfileForPlatform(activePlat);
        var effectiveSkin = SaturnSkinCanvasControl.GetEffectiveSkin(s, prof, isFullscreen: false);
        bool skinEnabled = effectiveSkin != SaturnConsoleSkin.None;
        bool syncingSkinUi = false;

        var skinBox = new ComboBox
        {
            HorizontalAlignment = HorizontalAlignment.Stretch,
            IsEnabled = skinEnabled
        };
        skinBox.Items.Add(LocalizationService.T("ShellNone"));
        foreach (var sk in SaturnSkinCanvasControl.AllSkins) skinBox.Items.Add(sk.DisplayName);
        skinBox.SelectedIndex = Math.Clamp((int)effectiveSkin, 0, Math.Max(0, skinBox.Items.Count - 1));

        AuroraNeonCheckBox? skinToggle = null;
        skinToggle = MakeCheck(LocalizationService.T("ChkShowConsoleSkin"), skinEnabled, v =>
        {
            if (syncingSkinUi) return;
            syncingSkinUi = true;
            try
            {
                if (v)
                {
                    var restored = s.ResolvePreferredConsoleSkin(activePlat);
                    s.SetConsoleSkinAcrossProfiles(restored, activePlat);
                    skinBox.SelectedIndex = Math.Clamp((int)restored, 0, Math.Max(0, skinBox.Items.Count - 1));
                    skinBox.IsEnabled = true;
                }
                else
                {
                    s.SetConsoleSkinAcrossProfiles(SaturnConsoleSkin.None, activePlat);
                    skinBox.SelectedIndex = 0;
                    skinBox.IsEnabled = false;
                }
            }
            finally
            {
                syncingSkinUi = false;
            }
            StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
        });
        sp.Children.Add(skinToggle);

        skinBox.SelectionChanged += (_, _) =>
        {
            if (syncingSkinUi || skinBox.SelectedIndex < 0) return;
            syncingSkinUi = true;
            try
            {
                var chosen = (SaturnConsoleSkin)Math.Clamp(skinBox.SelectedIndex, 0, Math.Max(0, skinBox.Items.Count - 1));
                s.SetConsoleSkinAcrossProfiles(chosen, activePlat);
                bool enabled = chosen != SaturnConsoleSkin.None;
                if (skinToggle != null) skinToggle.IsChecked = enabled;
                skinBox.IsEnabled = enabled;
            }
            finally
            {
                syncingSkinUi = false;
            }
            StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
        };
        sp.Children.Add(LabelRow(LocalizationService.T("LblConsoleShell30"), skinBox));

        var btnThemeBox = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch };
        foreach (var bt in SaturnTouchOverlayControl.AllButtonThemes) btnThemeBox.Items.Add(bt.DisplayName);
        btnThemeBox.SelectedIndex = Math.Clamp((int)s.ButtonTheme, 0, Math.Max(0, btnThemeBox.Items.Count - 1));
        btnThemeBox.SelectionChanged += (_, _) => { s.ButtonTheme = (SaturnButtonTheme)btnThemeBox.SelectedIndex; StormSaturnUiState.Instance.NotifySkinOrOverlayChanged(); };
        sp.Children.Add(LabelRow(LocalizationService.T("LblButtonTheme34"), btnThemeBox));

        sp.Children.Add(LabelRow(LocalizationService.T("LblFastForwardMode"), MakeEnumCombo(
            [LocalizationService.T("FfModeToggle"), LocalizationService.T("FfModeHold")],
            string.Equals(s.FastForwardMode, "hold", StringComparison.OrdinalIgnoreCase) ? 1 : 0,
            v => { s.FastForwardMode = v == 1 ? "hold" : "toggle"; SaveNow(); })));

        sp.Children.Add(MakeCheck(LocalizationService.T("ChkEnableTouchControls"), s.ShowTouchControls, v =>
        {
            s.ShowTouchControls = v;
            StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
        }));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkHideTouchOnGamepad"), s.HideTouchOnGamepad, v =>
        {
            s.HideTouchOnGamepad = v;
            StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
        }));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkShowTouchPad"), s.ShowTouchOverlay, v =>
        {
            s.ShowTouchOverlay = v;
            prof.ShowControlsDeck = v;
            StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
        }));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkNightDimming"), s.SkinNightDimming, v => { s.SkinNightDimming = v; StormSaturnUiState.Instance.NotifySkinOrOverlayChanged(); }));
        sp.Children.Add(MakeSliderRow(LocalizationService.T("LblOverlayOpacity"), (int)Math.Round(s.OverlayOpacity * 100), 10, 100, "%", v => { s.OverlayOpacity = v / 100f; StormSaturnUiState.Instance.NotifySkinOrOverlayChanged(); }));

        sp.Children.Add(new Border
        {
            Margin = new Thickness(0, 6, 0, 0),
            Padding = new Thickness(12),
            CornerRadius = new CornerRadius(10),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            Child = ImageBezelSelectorPanel.Build(
                activePlat,
                this,
                compactMode: true,
                onPlatformTabChanged: null,
                onChanged: () => StormSaturnUiState.Instance.NotifySkinOrOverlayChanged())
        });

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
        int mirrorIdx = (s.DefaultUpdateSource ?? string.Empty).Trim().ToLowerInvariant() switch
        {
            "github" => 1,
            "storm" or "storm_games_world" => 2,
            _ => 0,
        };
        sp.Children.Add(LabelRow(LocalizationService.T("LblUpdateMirror"), MakeEnumCombo(
            [
                LocalizationService.T("UpdateMirrorAsk"),
                LocalizationService.T("UpdateMirrorGithub"),
                LocalizationService.T("UpdateMirrorStorm"),
            ],
            mirrorIdx,
            v =>
            {
                s.DefaultUpdateSource = v switch
                {
                    1 => "github",
                    2 => "storm",
                    _ => "ask",
                };
                SaveNow();
            })));
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkAutoCheckUpdates"), s.AutoCheckUpdates, v => { s.AutoCheckUpdates = v; SaveNow(); }));

        var updBtn = new AuroraVolumetricButton { Height = 34, Width = 240, HorizontalAlignment = HorizontalAlignment.Left };
        updBtn.Content = new TextBlock { Text = LocalizationService.T("MenuCheckUpdates"), FontWeight = FontWeight.Bold, VerticalAlignment = VerticalAlignment.Center };
        updBtn.Click += (_, _) => StormSaturnUiState.Instance.RequestUpdateCheck(true);
        sp.Children.Add(updBtn);

        sp.Children.Add(new Border
        {
            Margin = new Thickness(0, 8, 0, 0),
            Padding = new Thickness(14),
            CornerRadius = new CornerRadius(12),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            Child = new StackPanel
            {
                Spacing = 6,
                Children =
                {
                    new TextBlock { Text = LocalizationService.T("AboutCreditsTitle"), FontSize = 13, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.Accent },
                    new TextBlock { Text = LocalizationService.T("AboutCreditsBody"), FontSize = 11.5, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap }
                }
            }
        });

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
        var g = new Grid { ColumnDefinitions = new ColumnDefinitions("*,*"), ColumnSpacing = 12 };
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

    private static AuroraNeonCheckBox MakeCheck(string label, bool value, Action<bool> onChanged)
    {
        var chk = new AuroraNeonCheckBox
        {
            Label = label,
            IsChecked = value,
        };
        chk.IsCheckedChanged += (_, v) => onChanged(v);
        return chk;
    }

    private static Control MakeSliderRow(string label, int current, int min, int max, string unit, Action<int> onChanged)
    {
        var lbl = new TextBlock { Text = $"{label}: {current}{unit}", FontSize = 12, Foreground = StormThemeBrushes.PrimaryText, VerticalAlignment = VerticalAlignment.Center, TextWrapping = TextWrapping.Wrap };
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
        var g = new Grid { ColumnDefinitions = new ColumnDefinitions("*,*"), ColumnSpacing = 12 };
        g.Children.Add(lbl);
        g.Children.Add(sl);
        Grid.SetColumn(sl, 1);
        return g;
    }

    private static string FormatGpuApiInfoText()
    {
        string active = SkiaSaturnViewportControl.ActiveRendererInfo;
        string vkVer = ProbeVulkanVersion();
        string glVer = ProbeOpenGlMinLabel();
        return LocalizationService.F("GpuApiInfoFmt", active, vkVer, glVer);
    }

    [DllImport("vulkan-1.dll", CallingConvention = CallingConvention.StdCall)]
    private static extern int vkEnumerateInstanceVersion(out uint pApiVersion);

    private static string ProbeVulkanVersion()
    {
        if (!OperatingSystem.IsWindows()) return "1.1+";
        try
        {
            if (vkEnumerateInstanceVersion(out uint ver) == 0 && ver != 0)
            {
                uint major = (ver >> 22) & 0x7FU;
                uint minor = (ver >> 12) & 0x3FFU;
                uint patch = ver & 0xFFFU;
                return $"{major}.{minor}.{patch}";
            }
        }
        catch
        {
            // Fallback when vulkan-1.dll exports only 1.0 or loader unavailable
            try
            {
                if (NativeLibrary.TryLoad("vulkan-1.dll", out nint lib))
                {
                    NativeLibrary.Free(lib);
                    return "1.0";
                }
            }
            catch { }
        }
        return "N/A";
    }

    private static string ProbeOpenGlMinLabel()
    {
        try
        {
            if (OperatingSystem.IsWindows() && NativeLibrary.TryLoad("opengl32.dll", out nint lib))
            {
                NativeLibrary.Free(lib);
                return "3.3+ (WGL/ANGLE)";
            }
        }
        catch { }
        return "N/A";
    }
}
