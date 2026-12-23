// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Runtime.InteropServices;
using System.Text.Json;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Platform;
using Avalonia.Platform.Storage;
using Avalonia.Threading;
using SkiaSharp;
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
using StormSaturn.UI.Views.Common;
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
    private readonly AuroraVolumetricButton _saveBtn;
    private readonly List<(int Index, AuroraIconKind Icon, string Key, Border Btn, TextBlock Lbl)> _tabButtons = [];
    private int _activeTab;
    private string? _listeningKeyAction;
    private string? _listeningGamepadHotkeyAction;
    private DispatcherTimer? _gamepadCaptureTimer;
    private HashSet<string>? _gamepadCaptureBaseline;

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
        _saveBtn = new AuroraVolumetricButton { Height = 34, Padding = new Thickness(14, 0), Content = _saveBtnLabel };
        _saveBtn.Click += (_, _) => SaveNow();
        StormTooltipHelper.SetTip(_saveBtn, LocalizationService.T("SaveSettingsBtn"));
        rightBar.Children.Add(_saveBtn);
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
        DetachedFromVisualTree += (_, _) => StopGamepadHotkeyCapture();
        LocalizationService.LanguageChanged += _ => Dispatcher.UIThread.Post(RefreshTabLabels);
        StormThemeBrushes.BindTheme(this, () => LoadTab(_activeTab));
        OpenTab(0);
    }

    public void OpenTab(int index)
    {
        StopGamepadHotkeyCapture();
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
        StormTooltipHelper.SetTip(btn, LocalizationService.T(locKey));
        _tabsRail.Children.Add(btn);
        _tabButtons.Add((index, icon, locKey, btn, lbl));
    }

    private void RefreshTabLabels()
    {
        _searchBox.PlaceholderText = LocalizationService.T("SearchSettingsPlaceholder");
        _saveBtnLabel.Text = LocalizationService.T("SaveSettingsBtn");
        StormTooltipHelper.SetTip(_saveBtn, LocalizationService.T("SaveSettingsBtn"));
        foreach (var (_, _, key, btn, lbl) in _tabButtons)
        {
            string title = LocalizationService.T(key);
            lbl.Text = title;
            StormTooltipHelper.SetTip(btn, title);
        }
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
        s.PreferredCore = SaturnCoreId.Unified;
        var sp = new StackPanel { Spacing = 12 };
        bool isRu = string.Equals(LocalizationService.CurrentLanguage, "ru", StringComparison.OrdinalIgnoreCase);

        sp.Children.Add(SectionTitle(LocalizationService.T("SecEnginesTitle")));

        // Consolidated Unified Engine Card (STORM CORE + Execution Profile + STORM COMPILER + JIT Cache + SH-2 Clock + Threading)
        var engineStack = new StackPanel { Spacing = 10 };
        engineStack.Children.Add(new TextBlock
        {
            Text = "STORM CORE",
            FontSize = 12.5,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.Accent
        });
        engineStack.Children.Add(new Border
        {
            Padding = new Thickness(10, 6),
            BorderBrush = StormThemeBrushes.Accent,
            BorderThickness = new Thickness(2, 0, 0, 0),
            Child = new TextBlock
            {
                Text = LocalizationService.T("CoreSummaryUnified"),
                FontSize = 11.5,
                Foreground = StormThemeBrushes.SecondaryText,
                TextWrapping = TextWrapping.Wrap
            }
        });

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
                }),
            LocalizationService.T("ExecProfDescAuto")));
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
            SaturnCompilerMode.Maximum => LocalizationService.T("CompModeDescMax"),
            _ => LocalizationService.T("CompModeDescAuto"),
        };

        SaturnCompilerMode[] compModes =
        [
            SaturnCompilerMode.Auto,
            SaturnCompilerMode.Compatibility,
            SaturnCompilerMode.Balanced,
            SaturnCompilerMode.Performance,
            SaturnCompilerMode.Ultra,
        ];
        SaturnCompilerMode effMode = s.StormCompilerEnabled
            ? s.CompilerMode
            : SaturnCompilerMode.Compatibility;
        int effCompilerIdx = Math.Max(0, Array.IndexOf(compModes, effMode));
        var compModeDescText = new TextBlock
        {
            Text = GetCompilerModeDesc(effMode),
            FontSize = 11.5,
            Foreground = StormThemeBrushes.SecondaryText,
            TextWrapping = TextWrapping.Wrap
        };
        engineStack.Children.Add(LabelRow(
            isRu ? "STORM COMPILER" : "STORM COMPILER",
            MakeEnumCombo(
                [
                    isRu ? "Авто (рекомендуется)" : "Auto (Recommended)",
                    isRu ? "Совместимость" : "Compatibility",
                    isRu ? "Сбалансированный" : "Balanced",
                    isRu ? "Производительность (STORM TURBO)" : "Performance (STORM TURBO)",
                    isRu ? "Ультра" : "Ultra"
                ],
                effCompilerIdx,
                v =>
                {
                    s.CompilerMode = compModes[Math.Clamp(v, 0, compModes.Length - 1)];
                    compModeDescText.Text = GetCompilerModeDesc(s.CompilerMode);
                    SyncDerivedEngineSettings(s);
                    SaveNow();
                }),
            LocalizationService.T("CompModeDescAuto")));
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
            isRu ? "Кэш STORM COMPILER" : "STORM COMPILER Cache Size",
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
            SaturnConsoleModel.SegaStv
        ];
        int modelIdx = Math.Max(0, Array.IndexOf(modelValues, s.ConsoleModel));
        var modelCombo = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch };
        modelCombo.Items.Add(new ComboBoxItem { Content = StormDropdownIcons.BuildRow("ic_plat_all.png", isRu ? "Авто (по образу диска)" : "Auto (Detect from Disc)") });
        modelCombo.Items.Add(new ComboBoxItem { Content = StormDropdownIcons.BuildRow("ic_plat_saturn.png", "Sega Saturn (MK-80000 / HST-3200)") });
        modelCombo.Items.Add(new ComboBoxItem { Content = StormDropdownIcons.BuildRow("ic_plat_stv.png", "Sega ST-V Titan Arcade") });
        modelCombo.SelectedIndex = Math.Clamp(modelIdx, 0, 2);
        modelCombo.SelectionChanged += (_, _) =>
        {
            if (modelCombo.SelectedIndex >= 0 && modelCombo.SelectedIndex < modelValues.Length)
            {
                s.ConsoleModel = modelValues[modelCombo.SelectedIndex];
                SaveNow();
            }
        };
        sp.Children.Add(LabelRow(isRu ? "Модель консоли" : "Console Hardware Model", modelCombo));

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
        sp.Children.Add(MakeCheck(LocalizationService.T("ChkRewind"), s.RewindEnabled, v => { s.RewindEnabled = v; SaveNow(); }, LocalizationService.T("HudHcSlowdownDesc")));

        // BIOS Status Summary Card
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
            _ => s.CompilerMode is SaturnCompilerMode.Ultra or SaturnCompilerMode.Performance
                ? SaturnPerfMode.Performance
                : SaturnPerfMode.Auto,
        };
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
            if (fsrQualityRow != null) fsrQualityRow.IsVisible = isFsr;
            if (fsrSharpRow != null) fsrSharpRow.IsVisible = isFsr;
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
                LocalizationService.T("FsrNativeAa"),
                LocalizationService.T("FsrSuperQuality"),
                LocalizationService.T("FsrQuality"),
                LocalizationService.T("FsrBalanced"),
                LocalizationService.T("FsrPerf"),
                LocalizationService.T("FsrUltraPerf")
            ],
            Math.Clamp((int)s.FsrQualityMode, 0, 5),
            v => { s.FsrQualityMode = (SaturnFsrQuality)Math.Clamp(v, 0, 5); RefreshFsrRows(); SaveNow(); }));
        sp.Children.Add(fsrQualityRow);

        fsrSharpRow = MakeSliderRow(LocalizationService.T("LblFsrSharpness"), s.FsrSharpness, 0, 100, "%", v => { s.FsrSharpness = v; SaveNow(); });
        sp.Children.Add(fsrSharpRow);
        RefreshFsrRows();

        sp.Children.Add(MakeCheck(LocalizationService.T("ChkFrameGen"), s.FrameGeneration, v => { s.FrameGeneration = v; SaveNow(); }));

        // RetroArch Shaders (.glsl / .glslp / .slang / .slangp / .zip) + Category Pills + Live SkiaSharp Before/After Preview + Apply/Cancel
        sp.Children.Add(SectionTitle(LocalizationService.T("SecSlangTitle")));
        var shaderFiles = RetroArchSkslShaderEngine.DiscoverAllShaders();
        var catalogMeta = LoadShaderCatalogMeta();

        string draftShaderPath = s.SlangpShaderPath;
        string draftFilter = string.IsNullOrWhiteSpace(s.ShaderPassFilter) ? "default" : s.ShaderPassFilter;
        int draftScale = Math.Clamp(s.ShaderPassScale, 0, 5);
        string selectedCat = "ALL";
        int previewMode = 0; // 0=Split, 1=After, 2=Before
        double splitFrac = 0.5;
        bool isDraggingSplit = false;

        var previewImage = new Image
        {
            Height = 180,
            Stretch = Stretch.Fill,
            HorizontalAlignment = HorizontalAlignment.Stretch
        };
        var origPill = new Border
        {
            Padding = new Thickness(7, 3),
            CornerRadius = new CornerRadius(6),
            Background = new SolidColorBrush(Color.FromArgb(170, 0, 0, 0)),
            HorizontalAlignment = HorizontalAlignment.Left,
            VerticalAlignment = VerticalAlignment.Top,
            Margin = new Thickness(8),
            Child = new TextBlock { Text = LocalizationService.T("ShaderPreviewOriginal"), FontSize = 10, FontWeight = FontWeight.Bold, Foreground = Brushes.White }
        };
        var prevPill = new Border
        {
            Padding = new Thickness(7, 3),
            CornerRadius = new CornerRadius(6),
            Background = new SolidColorBrush(Color.FromArgb(170, 0, 0, 0)),
            HorizontalAlignment = HorizontalAlignment.Right,
            VerticalAlignment = VerticalAlignment.Top,
            Margin = new Thickness(8),
            Child = new TextBlock { Text = LocalizationService.T("ShaderPreviewPreview"), FontSize = 10, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.Accent }
        };
        var previewViewport = new Grid
        {
            Height = 180,
            ClipToBounds = true,
            Background = Brushes.Black,
            Cursor = new Cursor(StandardCursorType.SizeWestEast)
        };
        previewViewport.Children.Add(previewImage);
        previewViewport.Children.Add(origPill);
        previewViewport.Children.Add(prevPill);

        void RefreshShaderPreview()
        {
            origPill.IsVisible = previewMode == 0;
            prevPill.IsVisible = previewMode == 0;
            previewImage.Source = RenderShaderPreviewBitmap(480, 180, draftShaderPath, draftFilter, draftScale, splitFrac, previewMode);
        }

        previewViewport.PointerPressed += (_, e) =>
        {
            if (previewMode != 0) return;
            isDraggingSplit = true;
            double w = Math.Max(1.0, previewViewport.Bounds.Width);
            splitFrac = Math.Clamp(e.GetPosition(previewViewport).X / w, 0.02, 0.98);
            RefreshShaderPreview();
        };
        previewViewport.PointerMoved += (_, e) =>
        {
            if (!isDraggingSplit || previewMode != 0) return;
            double w = Math.Max(1.0, previewViewport.Bounds.Width);
            splitFrac = Math.Clamp(e.GetPosition(previewViewport).X / w, 0.02, 0.98);
            RefreshShaderPreview();
        };
        previewViewport.PointerReleased += (_, _) => isDraggingSplit = false;

        var modeTabRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 6, HorizontalAlignment = HorizontalAlignment.Right };
        var modeBtns = new List<(int Mode, Border Box, TextBlock Txt)>();
        void UpdateModeTabs()
        {
            foreach (var (m, box, txt) in modeBtns)
            {
                bool active = m == previewMode;
                box.Background = active ? new SolidColorBrush(Color.FromArgb(55, 0, 229, 255)) : StormThemeBrushes.RowSurface;
                box.BorderBrush = active ? StormThemeBrushes.Accent : StormThemeBrushes.SubtleBorder;
                txt.Foreground = active ? StormThemeBrushes.Accent : StormThemeBrushes.SecondaryText;
            }
        }
        foreach (var (m, locKey) in new[] { (0, "ShaderPreviewSplit"), (1, "ShaderPreviewAfter"), (2, "ShaderPreviewBefore") })
        {
            var tb = new TextBlock { Text = LocalizationService.T(locKey), FontSize = 10.5, FontWeight = FontWeight.SemiBold };
            var box = new Border
            {
                Padding = new Thickness(9, 4),
                CornerRadius = new CornerRadius(8),
                BorderThickness = new Thickness(1),
                Cursor = new Cursor(StandardCursorType.Hand),
                Child = tb
            };
            int capturedM = m;
            box.PointerPressed += (_, _) =>
            {
                previewMode = capturedM;
                UpdateModeTabs();
                RefreshShaderPreview();
            };
            modeBtns.Add((m, box, tb));
            modeTabRow.Children.Add(box);
        }
        UpdateModeTabs();

        var previewCard = new Border
        {
            Padding = new Thickness(10),
            CornerRadius = new CornerRadius(12),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            Child = new StackPanel
            {
                Spacing = 8,
                Children =
                {
                    new Grid
                    {
                        ColumnDefinitions = new ColumnDefinitions("*,Auto"),
                        Children =
                        {
                            new TextBlock { Text = LocalizationService.T("ShaderPreviewPreview"), FontSize = 11.5, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.SecondaryText, VerticalAlignment = VerticalAlignment.Center },
                        }
                    },
                    new Border
                    {
                        CornerRadius = new CornerRadius(8),
                        ClipToBounds = true,
                        BorderBrush = StormThemeBrushes.SubtleBorder,
                        BorderThickness = new Thickness(1),
                        Child = previewViewport
                    }
                }
            }
        };
        if (previewCard.Child is StackPanel pcStack && pcStack.Children[0] is Grid pcHeader)
        {
            pcHeader.Children.Add(modeTabRow);
            Grid.SetColumn(modeTabRow, 1);
        }
        sp.Children.Add(previewCard);

        // Category filter dropdown (Zero horizontal pill strips)
        var slangCombo = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch };
        var visibleShaderFiles = new List<string>();
        bool suppressCombo = false;

        void RebuildFilteredCombo()
        {
            suppressCombo = true;
            slangCombo.Items.Clear();
            visibleShaderFiles.Clear();
            slangCombo.Items.Add(LocalizationService.T("SlangNone"));
            int selIdx = 0;

            foreach (string f in shaderFiles)
            {
                string fileName = Path.GetFileName(f);
                string? relPack = f.StartsWith(SaturnPaths.RetroArchPackDirectory, StringComparison.OrdinalIgnoreCase)
                    ? Path.GetRelativePath(SaturnPaths.RetroArchPackDirectory, f).Replace('\\', '/')
                    : null;
                bool hasMeta = (relPack != null && catalogMeta.TryGetValue(relPack, out var meta))
                    || catalogMeta.TryGetValue(fileName, out meta);

                bool catOk = selectedCat switch
                {
                    "ALL" => true,
                    "featured" => hasMeta && meta.Featured,
                    "custom" => !hasMeta,
                    _ => (hasMeta && string.Equals(meta.Group, selectedCat, StringComparison.OrdinalIgnoreCase))
                         || f.Replace('\\', '/').Contains($"/{selectedCat}/", StringComparison.OrdinalIgnoreCase)
                };
                if (!catOk) continue;

                visibleShaderFiles.Add(f);
                string label = fileName;
                if (relPack != null) label = $"[Pack] {relPack}";
                else if (f.StartsWith(SaturnPaths.CustomShadersDirectory, StringComparison.OrdinalIgnoreCase)) label = $"[Custom] {fileName}";
                slangCombo.Items.Add(label);
            }
            int matchedIdx = RetroArchSkslShaderEngine.ResolveSelectedShaderIndex(visibleShaderFiles, draftShaderPath);
            selIdx = matchedIdx >= 0 ? matchedIdx + 1 : 0;
            slangCombo.SelectedIndex = selIdx;
            suppressCombo = false;
        }

        var catDefs = new (string Key, string LocKey)[]
        {
            ("ALL", "ShaderCatAll"),
            ("featured", "ShaderCatFeatured"),
            ("handheld", "ShaderCatHandheld"),
            ("crt", "ShaderCatCrt"),
            ("pixel", "ShaderCatPixel"),
            ("upscale_aa", "ShaderCatUpscaleAa"),
            ("analog_fx", "ShaderCatAnalogFx"),
            ("custom", "ShaderCatCustom")
        };
        var catCombo = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch };
        foreach (var (catKey, locKey) in catDefs)
        {
            catCombo.Items.Add(new ComboBoxItem { Tag = catKey, Content = LocalizationService.T(locKey) });
        }
        catCombo.SelectedIndex = 0;
        catCombo.SelectionChanged += (_, _) =>
        {
            if (catCombo.SelectedItem is ComboBoxItem { Tag: string capturedCat })
            {
                selectedCat = capturedCat;
                RebuildFilteredCombo();
            }
        };
        RebuildFilteredCombo();
        RefreshShaderPreview();
        sp.Children.Add(catCombo);

        AuroraNeonCheckBox? libCheck = null;
        slangCombo.SelectionChanged += (_, _) =>
        {
            if (suppressCombo || slangCombo.SelectedIndex < 0) return;
            draftShaderPath = slangCombo.SelectedIndex == 0 ? string.Empty : visibleShaderFiles[slangCombo.SelectedIndex - 1];
            RefreshShaderPreview();
        };
        sp.Children.Add(slangCombo);

        libCheck = MakeCheck(LocalizationService.T("ChkLibrashader"), s.EnableLibrashader, v =>
        {
            s.EnableLibrashader = v;
            SaveNow();
        });
        sp.Children.Add(libCheck);

        string[] filterValues = ["default", "nearest", "linear"];
        int filterIdx = Math.Max(0, Array.IndexOf(filterValues, draftFilter.ToLowerInvariant()));
        var filterCombo = MakeEnumCombo(
            [
                LocalizationService.T("ShaderFilterDefault"),
                LocalizationService.T("ShaderFilterNearest"),
                LocalizationService.T("ShaderFilterLinear")
            ],
            filterIdx,
            v =>
            {
                draftFilter = filterValues[Math.Clamp(v, 0, filterValues.Length - 1)];
                RefreshShaderPreview();
            });
        sp.Children.Add(LabelRow(LocalizationService.T("LblShaderPassFilter"), filterCombo));

        var scaleCombo = MakeEnumCombo(
            [LocalizationService.T("ShaderScaleDefault"), "1x", "2x", "3x", "4x", "5x"],
            draftScale,
            v =>
            {
                draftScale = Math.Clamp(v, 0, 5);
                RefreshShaderPreview();
            });
        sp.Children.Add(LabelRow(LocalizationService.T("LblShaderPassScale"), scaleCombo));

        // Explicit Apply / Cancel row for Shader selection
        var shaderApplyRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8 };
        var cancelShaderBtn = new AuroraVolumetricButton
        {
            Height = 32,
            Padding = new Thickness(14, 0),
            Content = new TextBlock { Text = LocalizationService.T("ActionCancel"), FontSize = 11.5, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center }
        };
        cancelShaderBtn.Click += (_, _) =>
        {
            draftShaderPath = s.SlangpShaderPath;
            draftFilter = string.IsNullOrWhiteSpace(s.ShaderPassFilter) ? "default" : s.ShaderPassFilter;
            draftScale = Math.Clamp(s.ShaderPassScale, 0, 5);
            filterCombo.SelectedIndex = Math.Max(0, Array.IndexOf(filterValues, draftFilter.ToLowerInvariant()));
            scaleCombo.SelectedIndex = draftScale;
            RebuildFilteredCombo();
            RefreshShaderPreview();
        };
        var applyShaderBtn = new AuroraVolumetricButton
        {
            Height = 32,
            Padding = new Thickness(16, 0),
            IsHero = true,
            Content = new TextBlock { Text = LocalizationService.T("ActionApply"), FontSize = 11.5, FontWeight = FontWeight.Bold, VerticalAlignment = VerticalAlignment.Center }
        };
        applyShaderBtn.Click += (_, _) =>
        {
            s.SlangpShaderPath = draftShaderPath;
            s.ShaderPassFilter = draftFilter;
            s.ShaderPassScale = draftScale;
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
        shaderApplyRow.Children.Add(cancelShaderBtn);
        shaderApplyRow.Children.Add(applyShaderBtn);
        sp.Children.Add(shaderApplyRow);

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

        // TV Calibration (analog CRT white snow + 7 classic broadcast test cards)
        sp.Children.Add(SectionTitle(LocalizationService.T("TvCalibrationTitle")));
        sp.Children.Add(new TextBlock
        {
            Text = LocalizationService.T("TvCalibrationDesc"),
            FontSize = 11.5,
            Foreground = StormThemeBrushes.SecondaryText,
            TextWrapping = TextWrapping.Wrap,
        });
        sp.Children.Add(MakeCheck(LocalizationService.T("TvCalibrationBgToggle"), s.TvCalibrationBackgroundEnabled, v =>
        {
            s.TvCalibrationBackgroundEnabled = v;
            if (v && (string.IsNullOrWhiteSpace(s.TvCalibrationMode) || string.Equals(s.TvCalibrationMode, "off", StringComparison.OrdinalIgnoreCase)))
            {
                s.TvCalibrationMode = "white_snow";
            }
            SaveNow();
        }));
        string[] tvModeIds = ["off", "white_snow", "ueit", "tit_0249", "smpte", "pm5544", "ebu", "fubk", "indian_head"];
        string[] tvModeLabels = tvModeIds.Select(id => TvCalibrationModes.Label(TvCalibrationModes.FromId(id))).ToArray();
        int curTvIdx = Math.Max(0, Array.IndexOf(tvModeIds, (s.TvCalibrationMode ?? "off").ToLowerInvariant()));
        sp.Children.Add(LabelRow(LocalizationService.T("TvCalibrationBgDesc"), MakeEnumCombo(
            tvModeLabels,
            curTvIdx,
            idx =>
            {
                s.TvCalibrationMode = tvModeIds[Math.Clamp(idx, 0, tvModeIds.Length - 1)];
                SaveNow();
            })));
        var openTvBtn = new AuroraVolumetricButton
        {
            Height = 34,
            HorizontalAlignment = HorizontalAlignment.Left,
            Padding = new Thickness(14, 0),
            Content = new TextBlock { Text = LocalizationService.T("TvCalibrationOpenViewer"), FontSize = 12, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center },
        };
        openTvBtn.Click += (_, _) => StormSaturnUiState.Instance.RequestTvCalibrationViewer();
        sp.Children.Add(openTvBtn);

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

        // Dual-Stage Stereo Panorama DSP (0 = Off / Выключено, 1..12)
        int curPano = Math.Clamp(s.AudioStereoPanorama, 0, 12);
        var panoValText = new TextBlock
        {
            Text = curPano <= 0
                ? LocalizationService.T("AudioStereoPanoramaOff")
                : LocalizationService.F("AudioStereoPanoramaLevelFmt", curPano),
            FontSize = 12,
            FontWeight = FontWeight.SemiBold,
            Foreground = StormThemeBrushes.Accent,
            MinWidth = 104,
            HorizontalAlignment = HorizontalAlignment.Right,
            TextAlignment = TextAlignment.Right,
            VerticalAlignment = VerticalAlignment.Center,
        };
        var panoSlider = new Slider
        {
            Minimum = 0,
            Maximum = 12,
            Value = curPano,
            TickFrequency = 1,
            IsSnapToTickEnabled = true,
            VerticalAlignment = VerticalAlignment.Center,
        };
        panoSlider.ValueChanged += (_, e) =>
        {
            int lvl = Math.Clamp((int)Math.Round(e.NewValue), 0, 12);
            panoValText.Text = lvl <= 0
                ? LocalizationService.T("AudioStereoPanoramaOff")
                : LocalizationService.F("AudioStereoPanoramaLevelFmt", lvl);
            s.AudioStereoPanorama = lvl;
            SaveNow();
        };
        var panoRow = new Grid { ColumnDefinitions = new ColumnDefinitions("220,*,110"), ColumnSpacing = 12 };
        panoRow.Children.Add(new StackPanel
        {
            Spacing = 2,
            VerticalAlignment = VerticalAlignment.Center,
            Children =
            {
                new TextBlock { Text = LocalizationService.T("LblAudioStereoPanorama"), FontSize = 12.5, Foreground = StormThemeBrushes.BodyText },
                new TextBlock { Text = LocalizationService.T("AudioStereoPanoramaDesc"), FontSize = 10.5, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap },
            },
        });
        panoRow.Children.Add(panoSlider);
        Grid.SetColumn(panoSlider, 1);
        panoRow.Children.Add(panoValText);
        Grid.SetColumn(panoValText, 2);
        sp.Children.Add(panoRow);
        StormTooltipHelper.SetTip(panoRow, LocalizationService.T("AudioStereoPanoramaDesc"));
        StormTooltipHelper.SetTip(panoSlider, LocalizationService.T("AudioStereoPanoramaDesc"));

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
        bool gp2Connected = StormSaturnUiState.Instance.Emulator.Gamepad.IsPort2Connected;
        var p1Color = Color.Parse("#00E5FF");
        var p2Color = Color.Parse("#10B981");

        var playersGrid = new Grid
        {
            ColumnDefinitions = new ColumnDefinitions("*,Auto,*"),
            ColumnSpacing = 10
        };
        var p1Card = new Border
        {
            Padding = new Thickness(12, 8),
            CornerRadius = new CornerRadius(10),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = new SolidColorBrush(s.SwapPlayerPorts ? p2Color : p1Color),
            BorderThickness = new Thickness(1.2),
            Child = new StackPanel
            {
                Spacing = 2,
                Children =
                {
                    new TextBlock { Text = $"1P - {LocalizationService.T("Player1Label")}", FontSize = 12, FontWeight = FontWeight.Bold, Foreground = new SolidColorBrush(p1Color) },
                    new TextBlock { Text = (s.SwapPlayerPorts ? gp2Connected : gpConnected) ? LocalizationService.T("XInputConnected") : LocalizationService.T("XInputDisconnected"), FontSize = 11, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap }
                }
            }
        };
        var swapBtn = new AuroraVolumetricButton
        {
            Height = 36,
            Padding = new Thickness(12, 0),
            VerticalAlignment = VerticalAlignment.Center,
            Content = new TextBlock { Text = LocalizationService.T("SwapPlayers"), FontSize = 11.5, FontWeight = FontWeight.Bold, VerticalAlignment = VerticalAlignment.Center }
        };
        swapBtn.Click += (_, _) =>
        {
            s.SwapPlayerPorts = !s.SwapPlayerPorts;
            StormSaturnUiState.Instance.Emulator.SetSwapPlayerPorts(s.SwapPlayerPorts);
            SaveNow();
            LoadTab(3);
        };
        var p2Card = new Border
        {
            Padding = new Thickness(12, 8),
            CornerRadius = new CornerRadius(10),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = new SolidColorBrush(s.SwapPlayerPorts ? p1Color : p2Color),
            BorderThickness = new Thickness(1.2),
            Child = new StackPanel
            {
                Spacing = 2,
                Children =
                {
                    new TextBlock { Text = $"2P - {LocalizationService.T("Player2Label")}", FontSize = 12, FontWeight = FontWeight.Bold, Foreground = new SolidColorBrush(p2Color) },
                    new TextBlock { Text = (s.SwapPlayerPorts ? gpConnected : gp2Connected) ? LocalizationService.T("XInputP2Connected") : LocalizationService.T("XInputP2Disconnected"), FontSize = 11, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap }
                }
            }
        };
        playersGrid.Children.Add(p1Card);
        playersGrid.Children.Add(swapBtn);
        Grid.SetColumn(swapBtn, 1);
        playersGrid.Children.Add(p2Card);
        Grid.SetColumn(p2Card, 2);
        sp.Children.Add(playersGrid);
        sp.Children.Add(MakeSliderRow(
            LocalizationService.T("LblGamepadDeadzone"),
            Math.Clamp(s.GamepadDeadzonePct, 5, 40),
            5,
            40,
            "%",
            v => { s.GamepadDeadzonePct = v; SaveNow(); }));

        sp.Children.Add(SectionTitle(LocalizationService.T("SecXInputHotkeysTitle")));
        var gpGrid = new WrapPanel { Orientation = Orientation.Horizontal };
        string[] gpActions = ["Rewind", "FastForward", "HoldFastForward", "OpenMenu", "QuickSave", "QuickLoad", "SwapDisc", "Screenshot"];
        foreach (string act in gpActions)
        {
            string curToken = s.XInputHotkeyBindings.TryGetValue(act, out string? tk) && !string.IsNullOrWhiteSpace(tk)
                ? tk
                : LocalizationService.T("XInputUnbound");
            string actLabel = LocalizeKeyAction(act);
            var b = new AuroraVolumetricButton { Width = 220, Height = 34, Margin = new Thickness(0, 0, 8, 8) };
            var tb = new TextBlock
            {
                Text = _listeningGamepadHotkeyAction == act
                    ? $"{actLabel}: [{LocalizationService.T("PressGamepadPrompt")}]"
                    : $"{actLabel}: {curToken}",
                FontSize = 11.5,
                VerticalAlignment = VerticalAlignment.Center
            };
            b.Content = tb;
            b.Click += (_, _) =>
            {
                _listeningKeyAction = null;
                StartGamepadHotkeyCapture(act);
                Focus();
                LoadTab(3);
            };
            b.PointerPressed += (_, pe) =>
            {
                if (pe.GetCurrentPoint(b).Properties.IsRightButtonPressed)
                {
                    StopGamepadHotkeyCapture();
                    s.XInputHotkeyBindings[act] = string.Empty;
                    StormSaturnUiState.Instance.Emulator.UpdateXInputHotkeys(s);
                    SaveNow();
                    LoadTab(3);
                    pe.Handled = true;
                }
            };
            gpGrid.Children.Add(b);
        }
        sp.Children.Add(gpGrid);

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
        foreach (var sk in SaturnSkinCanvasControl.AllSkins) skinBox.Items.Add(sk.LocalizedDisplayName);
        int selectedSkinIdx = 0;
        if (effectiveSkin != SaturnConsoleSkin.None)
        {
            for (int i = 0; i < SaturnSkinCanvasControl.AllSkins.Count; i++)
            {
                if (SaturnSkinCanvasControl.AllSkins[i].Skin == effectiveSkin) { selectedSkinIdx = i + 1; break; }
            }
        }
        skinBox.SelectedIndex = selectedSkinIdx;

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
                    int idx = 0;
                    for (int i = 0; i < SaturnSkinCanvasControl.AllSkins.Count; i++)
                    {
                        if (SaturnSkinCanvasControl.AllSkins[i].Skin == restored) { idx = i + 1; break; }
                    }
                    skinBox.SelectedIndex = idx;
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
                var chosen = skinBox.SelectedIndex == 0
                    ? SaturnConsoleSkin.None
                    : SaturnSkinCanvasControl.AllSkins[Math.Clamp(skinBox.SelectedIndex - 1, 0, SaturnSkinCanvasControl.AllSkins.Count - 1)].Skin;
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
        foreach (var bt in SaturnTouchOverlayControl.AllButtonThemes) btnThemeBox.Items.Add(bt.LocalizedDisplayName);
        int selectedBtIdx = 0;
        for (int i = 0; i < SaturnTouchOverlayControl.AllButtonThemes.Count; i++)
        {
            if (SaturnTouchOverlayControl.AllButtonThemes[i].Theme == s.ButtonTheme) { selectedBtIdx = i; break; }
        }
        btnThemeBox.SelectedIndex = selectedBtIdx;
        btnThemeBox.SelectionChanged += (_, _) =>
        {
            if (btnThemeBox.SelectedIndex >= 0 && btnThemeBox.SelectedIndex < SaturnTouchOverlayControl.AllButtonThemes.Count)
            {
                s.ButtonTheme = SaturnTouchOverlayControl.AllButtonThemes[btnThemeBox.SelectedIndex].Theme;
                StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
            }
        };
        sp.Children.Add(LabelRow(LocalizationService.T("LblButtonTheme34"), btnThemeBox));

        sp.Children.Add(LabelRow(LocalizationService.T("LblFastForwardMode"), MakeEnumCombo(
            [LocalizationService.T("FfModeToggle"), LocalizationService.T("FfModeHold")],
            string.Equals(s.FastForwardMode, "hold", StringComparison.OrdinalIgnoreCase) ? 1 : 0,
            v => { s.FastForwardMode = v == 1 ? "hold" : "toggle"; SaveNow(); })));

        // E322: Keep FF/Rewind speeds solely inside Controls & Gamepads tab
        float[] rwSpeeds = [0.5f, 1.0f, 1.5f, 2.0f, 3.0f, 4.0f];
        string[] rwLabels = ["0.5x", "1x", "1.5x", "2x", "3x", "4x"];
        int rwSelIdx = Array.FindIndex(rwSpeeds, x => Math.Abs(x - s.RewindSpeedMultiplier) < 0.08f);
        if (rwSelIdx < 0) rwSelIdx = 1;
        sp.Children.Add(LabelRow(LocalizationService.T("LblRewindSpeed"), MakeEnumCombo(
            rwLabels,
            rwSelIdx,
            v =>
            {
                s.RewindSpeedMultiplier = rwSpeeds[Math.Clamp(v, 0, rwSpeeds.Length - 1)];
                StormSaturnUiState.Instance.Emulator.SetRewindSpeedMultiplier(s.RewindSpeedMultiplier);
                SaveNow();
            })));

        float[] ffSpeeds = [1.5f, 2.0f, 3.0f, 4.0f, 6.0f, 8.0f];
        string[] ffLabels = ["1.5x", "2x", "3x", "4x", "6x", "8x"];
        int ffSelIdx = Array.FindIndex(ffSpeeds, x => Math.Abs(x - s.FastForwardMultiplier) < 0.2f);
        if (ffSelIdx < 0) ffSelIdx = 2;
        sp.Children.Add(LabelRow(LocalizationService.T("LblFastForwardSpeed"), MakeEnumCombo(
            ffLabels,
            ffSelIdx,
            v =>
            {
                s.FastForwardMultiplier = ffSpeeds[Math.Clamp(v, 0, ffSpeeds.Length - 1)];
                SaveNow();
            })));

        sp.Children.Add(MakeCheck(LocalizationService.T("ChkEnableTouchControls"), s.ShowTouchControls, v =>
        {
            s.ShowTouchControls = v;
            StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
        }));
        bool isStvPlatform = activePlat == SaturnPlatformKind.SegaStv;
        var allowedLeftModes = SaturnSettings.GetAllowedLeftControlModes(isStvPlatform);
        var normLeftMode = s.NormalizeLeftControlMode(isStvPlatform);
        var leftModeItems = allowedLeftModes.Select(lm => (isStvPlatform, lm) switch
        {
            (true, SaturnLeftControlMode.FloatingStick) => LocalizationService.T("LeftModeFloatingArcade"),
            (true, _) => LocalizationService.T("LeftModeArcadeLever"),
            (false, SaturnLeftControlMode.VirtualStick) => LocalizationService.T("LeftModeStick"),
            (false, SaturnLeftControlMode.FloatingStick) => LocalizationService.T("LeftModeFloating"),
            _ => LocalizationService.T("LeftModeDpad"),
        }).ToArray();
        sp.Children.Add(LabelRow(LocalizationService.T("LblLeftControlMode"), MakeEnumCombo(
            leftModeItems,
            Math.Max(0, Array.IndexOf(allowedLeftModes, normLeftMode)),
            v =>
            {
                s.LeftControlMode = allowedLeftModes[Math.Clamp(v, 0, allowedLeftModes.Length - 1)];
                StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
            })));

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

    private void StartGamepadHotkeyCapture(string action)
    {
        StopGamepadHotkeyCapture();
        _listeningGamepadHotkeyAction = action;
        _gamepadCaptureBaseline = StormSaturnUiState.Instance.Emulator.Gamepad.PollRawState(0).GetActiveTokens();
        _gamepadCaptureTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(30) };
        _gamepadCaptureTimer.Tick += (_, _) =>
        {
            if (string.IsNullOrEmpty(_listeningGamepadHotkeyAction))
            {
                StopGamepadHotkeyCapture();
                return;
            }
            var raw = StormSaturnUiState.Instance.Emulator.Gamepad.PollRawState(0);
            string? detected = raw.DetectFirstNewToken(_gamepadCaptureBaseline);
            if (!string.IsNullOrEmpty(detected))
            {
                string targetAct = _listeningGamepadHotkeyAction;
                StopGamepadHotkeyCapture();
                var settings = StormSaturnUiState.Instance.Settings;
                settings.XInputHotkeyBindings[targetAct] = detected;
                StormSaturnUiState.Instance.Emulator.UpdateXInputHotkeys(settings);
                SaveNow();
                LoadTab(3);
            }
        };
        _gamepadCaptureTimer.Start();
    }

    private void StopGamepadHotkeyCapture()
    {
        _listeningGamepadHotkeyAction = null;
        _gamepadCaptureBaseline = null;
        if (_gamepadCaptureTimer != null)
        {
            _gamepadCaptureTimer.Stop();
            _gamepadCaptureTimer = null;
        }
    }

    private void OnKeybindCapture(object? sender, KeyEventArgs e)
    {
        if (!string.IsNullOrEmpty(_listeningGamepadHotkeyAction))
        {
            if (e.Key == Key.Escape)
            {
                StopGamepadHotkeyCapture();
                LoadTab(3);
                e.Handled = true;
                return;
            }
            if (e.Key is Key.Back or Key.Delete)
            {
                string targetAct = _listeningGamepadHotkeyAction;
                StopGamepadHotkeyCapture();
                var settings = StormSaturnUiState.Instance.Settings;
                settings.XInputHotkeyBindings[targetAct] = string.Empty;
                StormSaturnUiState.Instance.Emulator.UpdateXInputHotkeys(settings);
                SaveNow();
                LoadTab(3);
                e.Handled = true;
                return;
            }
        }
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

        sp.Children.Add(SectionTitle(LocalizationService.T("SecRomFoldersTitle")));
        var dirsStack = new StackPanel { Spacing = 6 };
        void RebuildDirRows()
        {
            dirsStack.Children.Clear();
            if (s.GameDirectories.Count == 0)
            {
                dirsStack.Children.Add(new TextBlock
                {
                    Text = LocalizationService.T("RomFoldersEmptyHint"),
                    FontSize = 11.5,
                    Foreground = StormThemeBrushes.SecondaryText,
                    TextWrapping = TextWrapping.Wrap
                });
            }
            else
            {
                foreach (string dir in s.GameDirectories.ToList())
                {
                    string captured = dir;
                    var row = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto"), ColumnSpacing = 8 };
                    row.Children.Add(new TextBlock
                    {
                        Text = captured,
                        FontSize = 11.5,
                        Foreground = StormThemeBrushes.PrimaryText,
                        VerticalAlignment = VerticalAlignment.Center,
                        TextTrimming = TextTrimming.CharacterEllipsis
                    });
                    var removeBtn = new AuroraVolumetricButton
                    {
                        Height = 26,
                        Padding = new Thickness(10, 0),
                        Content = new TextBlock { Text = LocalizationService.T("ActionRemove"), FontSize = 10.5, VerticalAlignment = VerticalAlignment.Center }
                    };
                    removeBtn.Click += async (_, _) =>
                    {
                        s.GameDirectories.RemoveAll(d => string.Equals(d, captured, StringComparison.OrdinalIgnoreCase));
                        SaveNow();
                        RebuildDirRows();
                        await StormSaturnUiState.Instance.Library.ScanDirectoriesAsync(s.GameDirectories);
                    };
                    row.Children.Add(removeBtn);
                    Grid.SetColumn(removeBtn, 1);
                    dirsStack.Children.Add(new Border
                    {
                        Padding = new Thickness(10, 6),
                        CornerRadius = new CornerRadius(8),
                        Background = StormThemeBrushes.RowSurface,
                        BorderBrush = StormThemeBrushes.SubtleBorder,
                        BorderThickness = new Thickness(1),
                        Child = row
                    });
                }
            }
        }
        RebuildDirRows();
        sp.Children.Add(dirsStack);

        var addFolderBtn = new AuroraVolumetricButton
        {
            Height = 32,
            Padding = new Thickness(14, 0),
            HorizontalAlignment = HorizontalAlignment.Left,
            Content = new TextBlock { Text = LocalizationService.T("AddFolderBtn"), FontSize = 11.5, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center }
        };
        addFolderBtn.Click += async (_, _) =>
        {
            var top = TopLevel.GetTopLevel(this);
            if (top?.StorageProvider == null) return;
            var picked = await top.StorageProvider.OpenFolderPickerAsync(new FolderPickerOpenOptions { Title = LocalizationService.T("MenuScanFolder"), AllowMultiple = false });
            string? folder = picked.Count > 0 ? picked[0].TryGetLocalPath() : null;
            if (!string.IsNullOrWhiteSpace(folder) && Directory.Exists(folder))
            {
                if (!s.GameDirectories.Contains(folder, StringComparer.OrdinalIgnoreCase))
                {
                    s.GameDirectories.Add(folder);
                    SaveNow();
                    RebuildDirRows();
                }
                await StormSaturnUiState.Instance.Library.ScanDirectoriesAsync(s.GameDirectories);
            }
        };
        sp.Children.Add(addFolderBtn);

        sp.Children.Add(MakeCheck(
            LocalizationService.T("ChkDirectSgwLaunch"),
            s.DirectSgwLaunchEnabled,
            v =>
            {
                s.DirectSgwLaunchEnabled = v;
                SaveNow();
                StormSaturnUiState.Instance.NotifyDirectSgwLaunchChanged();
            }));
        sp.Children.Add(new TextBlock
        {
            Text = LocalizationService.T("ChkDirectSgwLaunchDesc"),
            FontSize = 11,
            Foreground = StormThemeBrushes.SecondaryText,
            TextWrapping = TextWrapping.Wrap,
            Margin = new Thickness(26, -4, 0, 4)
        });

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

    private static Control LabelRow(string label, Control control, string? tooltip = null)
    {
        var g = new Grid { ColumnDefinitions = new ColumnDefinitions("*,*"), ColumnSpacing = 12 };
        g.Children.Add(new TextBlock { Text = label, FontSize = 12, Foreground = StormThemeBrushes.PrimaryText, VerticalAlignment = VerticalAlignment.Center, TextWrapping = TextWrapping.Wrap });
        g.Children.Add(control);
        Grid.SetColumn(control, 1);
        string tip = string.IsNullOrWhiteSpace(tooltip) ? label : tooltip;
        StormTooltipHelper.SetTip(g, tip);
        StormTooltipHelper.SetTip(control, tip);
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

    private static AuroraNeonCheckBox MakeCheck(string label, bool value, Action<bool> onChanged, string? tooltip = null)
    {
        var chk = new AuroraNeonCheckBox
        {
            Label = label,
            IsChecked = value,
        };
        chk.IsCheckedChanged += (_, v) => onChanged(v);
        StormTooltipHelper.SetTip(chk, string.IsNullOrWhiteSpace(tooltip) ? label : tooltip);
        return chk;
    }

    private static Control MakeSliderRow(string label, int current, int min, int max, string unit, Action<int> onChanged, string? tooltip = null)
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
        string tip = string.IsNullOrWhiteSpace(tooltip) ? label : tooltip;
        StormTooltipHelper.SetTip(g, tip);
        StormTooltipHelper.SetTip(sl, tip);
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

    private sealed record ShaderCatalogMetaEntry(string Group, bool Featured);

    private static Dictionary<string, ShaderCatalogMetaEntry> LoadShaderCatalogMeta()
    {
        var map = new Dictionary<string, ShaderCatalogMetaEntry>(StringComparer.OrdinalIgnoreCase);
        try
        {
            string[] candidates =
            [
                Path.Combine(AppContext.BaseDirectory, "shaders", "shaders_catalog.json"),
                Path.Combine(AppContext.BaseDirectory, "assets", "shaders", "shaders_catalog.json"),
                @"F:\STORM SATURN\windows\assets\shaders\shaders_catalog.json"
            ];
            string? path = candidates.FirstOrDefault(File.Exists);
            if (path == null) return map;

            using var doc = JsonDocument.Parse(File.ReadAllText(path));
            if (doc.RootElement.ValueKind != JsonValueKind.Array) return map;
            foreach (var el in doc.RootElement.EnumerateArray())
            {
                string grp = el.TryGetProperty("group", out var gp) ? (gp.GetString() ?? "pixel")
                    : (el.TryGetProperty("category", out var cp) ? (cp.GetString() ?? "pixel") : "pixel");
                bool feat = el.TryGetProperty("featured", out var fp) && fp.ValueKind == JsonValueKind.True;
                var entry = new ShaderCatalogMetaEntry(grp, feat);
                foreach (string prop in new[] { "slangpFallback", "presetPath" })
                {
                    if (el.TryGetProperty(prop, out var pp))
                    {
                        string? rel = pp.GetString();
                        if (!string.IsNullOrWhiteSpace(rel))
                        {
                            map[rel] = entry;
                            map[Path.GetFileName(rel)] = entry;
                        }
                    }
                }
            }
        }
        catch { }
        return map;
    }

    private static WriteableBitmap RenderShaderPreviewBitmap(
        int w,
        int h,
        string? shaderPath,
        string filterMode,
        int scaleMode,
        double splitFrac,
        int previewMode)
    {
        const int baseW = 320;
        const int baseH = 180;
        using var baseBmp = new SKBitmap(baseW, baseH, SKColorType.Bgra8888, SKAlphaType.Premul);
        using (var bc = new SKCanvas(baseBmp))
        {
            // Sky gradient + VDP2 perspective checkered floor
            using var p = new SKPaint { IsAntialias = false };
            for (int y = 0; y < baseH; y++)
            {
                if (y < baseH * 58 / 100)
                {
                    float t = y / (float)baseH;
                    p.Color = new SKColor((byte)(10 + t * 36), (byte)(14 + t * 48), (byte)(42 + t * 95));
                    bc.DrawLine(0, y, baseW, y, p);
                }
                else
                {
                    float fy = (y - baseH * 0.58f) / (baseH * 0.42f);
                    for (int x = 0; x < baseW; x += 4)
                    {
                        float u = (x - baseW * 0.5f) / (0.28f + fy * 1.6f);
                        float v = 6f / (fy + 0.14f);
                        bool chk = (((int)Math.Floor(u / 18f) + (int)Math.Floor(v)) & 1) == 0;
                        p.Color = chk ? new SKColor(24, 152, 224) : new SKColor(12, 34, 78);
                        bc.DrawRect(x, y, 4, 1, p);
                    }
                }
            }
            p.IsAntialias = true;
            p.Color = new SKColor(0, 229, 255);
            bc.DrawCircle(baseW * 0.68f, baseH * 0.34f, 26f, p);
            p.Color = new SKColor(18, 60, 128);
            bc.DrawCircle(baseW * 0.66f, baseH * 0.32f, 21f, p);
            p.Style = SKPaintStyle.Stroke;
            p.StrokeWidth = 3.5f;
            p.Color = new SKColor(255, 210, 63);
            bc.Save();
            bc.RotateDegrees(-18f, baseW * 0.68f, baseH * 0.34f);
            bc.DrawOval(new SKRect(baseW * 0.68f - 44f, baseH * 0.34f - 10f, baseW * 0.68f + 44f, baseH * 0.34f + 10f), p);
            bc.Restore();

            p.Style = SKPaintStyle.Fill;
            p.IsAntialias = false;
            for (int py = 0; py < 32; py += 2)
            {
                for (int px = 0; px < 32; px += 2)
                {
                    if (((px + py) / 2) % 2 == 0)
                    {
                        p.Color = new SKColor(255, 64, 129);
                        bc.DrawRect(34 + px, 56 + py, 2, 2, p);
                    }
                }
            }
            using var tf = SKTypeface.FromFamilyName("Consolas", SKFontStyleWeight.Bold, SKFontStyleWidth.Normal, SKFontStyleSlant.Upright);
            using var font = new SKFont(tf, 14f);
            p.Color = SKColors.White;
            bc.DrawText("SATURN 32-BIT", 14f, 22f, SKTextAlign.Left, font, p);
            p.Color = new SKColor(0, 255, 170);
            font.Size = 11f;
            bc.DrawText("60 FPS  VDP1+VDP2", 14f, 38f, SKTextAlign.Left, font, p);
        }

        using var baseImg = SKImage.FromBitmap(baseBmp);
        using var procBmp = new SKBitmap(w, h, SKColorType.Bgra8888, SKAlphaType.Premul);
        using (var pc = new SKCanvas(procBmp))
        {
            pc.Clear(SKColors.Black);
            bool rendered = !string.IsNullOrWhiteSpace(shaderPath)
                && RetroArchSkslShaderEngine.TryRenderPreset(pc, null, baseImg, baseW, baseH, w, h, SKRect.Create(0, 0, w, h), 1, shaderPath, filterMode, scaleMode);
            if (!rendered)
            {
                var samp = string.Equals(filterMode, "linear", StringComparison.OrdinalIgnoreCase)
                    ? new SKSamplingOptions(SKFilterMode.Linear)
                    : new SKSamplingOptions(SKFilterMode.Nearest);
                pc.DrawImage(baseImg, SKRect.Create(0, 0, w, h), samp);
                ApplyProceduralShaderOverlay(pc, procBmp, w, h, shaderPath, filterMode, scaleMode);
            }
        }
        using var procImg = SKImage.FromBitmap(procBmp);

        var wb = new WriteableBitmap(new PixelSize(w, h), new Vector(96, 96), PixelFormat.Bgra8888, AlphaFormat.Premul);
        using var locked = wb.Lock();
        var info = new SKImageInfo(w, h, SKColorType.Bgra8888, SKAlphaType.Premul);
        using var surf = SKSurface.Create(info, locked.Address, locked.RowBytes);
        var canvas = surf.Canvas;
        canvas.Clear(SKColors.Black);

        var nearestSamp = new SKSamplingOptions(SKFilterMode.Nearest);
        var fullDst = SKRect.Create(0, 0, w, h);

        if (previewMode == 2)
        {
            canvas.DrawImage(baseImg, fullDst, nearestSamp);
        }
        else if (previewMode == 1)
        {
            canvas.DrawImage(procImg, fullDst, nearestSamp);
        }
        else
        {
            float splitX = (float)Math.Clamp(w * splitFrac, 2.0, w - 2.0);
            canvas.Save();
            canvas.ClipRect(new SKRect(0, 0, splitX, h));
            canvas.DrawImage(baseImg, fullDst, nearestSamp);
            canvas.Restore();

            canvas.Save();
            canvas.ClipRect(new SKRect(splitX, 0, w, h));
            canvas.DrawImage(procImg, fullDst, nearestSamp);
            canvas.Restore();

            using var linePaint = new SKPaint { Color = new SKColor(0, 229, 255), StrokeWidth = 2.5f, IsAntialias = true };
            canvas.DrawLine(splitX, 0, splitX, h, linePaint);
            using var handleFill = new SKPaint { Color = new SKColor(0, 229, 255), IsAntialias = true };
            using var handleRing = new SKPaint { Color = SKColors.White, Style = SKPaintStyle.Stroke, StrokeWidth = 2f, IsAntialias = true };
            canvas.DrawCircle(splitX, h * 0.5f, 10f, handleFill);
            canvas.DrawCircle(splitX, h * 0.5f, 10f, handleRing);
        }

        return wb;
    }

    private static void ApplyProceduralShaderOverlay(SKCanvas pc, SKBitmap bmp, int w, int h, string? shaderPath, string filterMode, int scaleMode)
    {
        string key = (shaderPath ?? string.Empty).ToLowerInvariant();
        if (string.IsNullOrWhiteSpace(key)) return;

        bool isCrt = key.Contains("crt") || key.Contains("scanline") || key.Contains("geom") || key.Contains("lottes") || key.Contains("easymode") || key.Contains("aperture");
        bool isLcd = key.Contains("lcd") || key.Contains("dot") || key.Contains("handheld") || key.Contains("dmg") || key.Contains("olive");
        bool isNtsc = key.Contains("ntsc") || key.Contains("vhs") || key.Contains("composite");
        bool isGray = key.Contains("gray") || key.Contains("pocket");
        bool isVibrant = key.Contains("vibrant") || key.Contains("hd") || key.Contains("fsr") || key.Contains("sharp");

        if (isGray)
        {
            using var gp = new SKPaint
            {
                ColorFilter = SKColorFilter.CreateColorMatrix(
                [
                    0.299f, 0.587f, 0.114f, 0, 0,
                    0.299f, 0.587f, 0.114f, 0, 0,
                    0.299f, 0.587f, 0.114f, 0, 0,
                    0,      0,      0,      1, 0
                ])
            };
            using var copy = bmp.Copy();
            using var snap = SKImage.FromBitmap(copy);
            pc.DrawImage(snap, 0, 0, gp);
        }
        else if (isVibrant)
        {
            float c = scaleMode >= 2 ? 1.18f : 1.12f;
            float t = (1f - c) * 0.5f;
            using var vp = new SKPaint
            {
                ColorFilter = SKColorFilter.CreateColorMatrix(
                [
                    c, 0, 0, 0, t,
                    0, c, 0, 0, t,
                    0, 0, c, 0, t,
                    0, 0, 0, 1, 0
                ])
            };
            using var copy = bmp.Copy();
            using var snap = SKImage.FromBitmap(copy);
            pc.DrawImage(snap, 0, 0, vp);
        }

        if (isCrt)
        {
            using var scan = new SKPaint { Color = new SKColor(0, 0, 0, 95), StrokeWidth = 1f };
            for (int y = 0; y < h; y += 3) pc.DrawLine(0, y, w, y, scan);
            using var vig = new SKPaint { Color = new SKColor(0, 0, 0, 55), Style = SKPaintStyle.Stroke, StrokeWidth = 14f };
            pc.DrawRect(2, 2, w - 4, h - 4, vig);
        }
        else if (isLcd)
        {
            using var grid = new SKPaint { Color = new SKColor(0, 0, 0, 68), StrokeWidth = 1f };
            for (int y = 0; y < h; y += 3) pc.DrawLine(0, y, w, y, grid);
            for (int x = 0; x < w; x += 3) pc.DrawLine(x, 0, x, h, grid);
        }
        else if (isNtsc)
        {
            using var bleed = new SKPaint { Color = new SKColor(255, 110, 40, 28) };
            pc.DrawRect(0, 0, w, h, bleed);
            using var scan = new SKPaint { Color = new SKColor(0, 0, 0, 55), StrokeWidth = 1f };
            for (int y = 1; y < h; y += 2) pc.DrawLine(0, y, w, y, scan);
        }
    }
}
