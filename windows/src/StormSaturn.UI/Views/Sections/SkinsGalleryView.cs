// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Controls.Primitives;
using Avalonia.Input;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Threading;
using Storm.AuroraFluid.Kit.Controls;
using Storm.AuroraFluid.Kit.Services;
using StormSaturn.Core.Configuration;
using StormSaturn.Core.Localization;
using StormSaturn.Core.Native;
using StormSaturn.Core.Paths;
using StormSaturn.UI.Common;
using StormSaturn.UI.Views.Emulation;

namespace StormSaturn.UI.Views.Sections;

/// <summary>
/// Per-system [Saturn] / [V-Saturn] / [ST-V] 3D Skin & Touch Overlay Preview Studio
/// with live SkiaSharp mini-renders, interactive combined Skin + Overlay + 3D Pad preview,
/// 36 button themes, ScreenRectSettings presets (0..4), and RetroArch .slangp shader picker.
/// </summary>
public sealed class SkinsGalleryView : Grid
{
    private readonly StackPanel _tabsRow;
    private readonly StackPanel _bodyStack;
    private readonly TextBlock _titleText;
    private readonly TextBlock _subtitleText;
    private Image? _studioLivePreview;
    private Grid? _ovGrid;
    private Border? _previewFrame;
    private int _selectedSystemTab; // 0 = Saturn, 1 = V-Saturn, 2 = ST-V

    public SkinsGalleryView()
    {
        Margin = new Thickness(16, 8, 16, 12);
        RowDefinitions = new RowDefinitions("Auto,*");

        var headerCard = new AuroraGlassCard { Padding = new Thickness(16, 12), Margin = new Thickness(0, 0, 0, 10), SpotlightEnabled = true };
        var hGrid = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto"), ColumnSpacing = 12, RowSpacing = 8 };
        var titleCol = new StackPanel { Spacing = 3 };
        _titleText = new TextBlock { Text = LocalizationService.T("SkinsGalleryTitle"), FontSize = 15, FontWeight = FontWeight.Black, Foreground = StormThemeBrushes.Accent, TextWrapping = TextWrapping.Wrap };
        _subtitleText = new TextBlock { Text = BuildSubtitle(), FontSize = 11.5, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap };
        titleCol.Children.Add(_titleText);
        titleCol.Children.Add(_subtitleText);
        hGrid.Children.Add(titleCol);

        _tabsRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, VerticalAlignment = VerticalAlignment.Center };
        AddSystemTab(0, "Saturn");
        AddSystemTab(1, "V-Saturn");
        AddSystemTab(2, "ST-V");
        hGrid.Children.Add(_tabsRow);
        Grid.SetColumn(_tabsRow, 1);

        headerCard.Content = hGrid;
        Children.Add(headerCard);

        var scroll = new ScrollViewer
        {
            Padding = new Thickness(0, 0, 14, 0),
            HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled
        };
        _bodyStack = new StackPanel { Spacing = 14 };
        scroll.Content = _bodyStack;
        Children.Add(scroll);
        Grid.SetRow(scroll, 1);

        PropertyChanged += (_, ch) =>
        {
            if (ch.Property == BoundsProperty && Bounds.Width > 0)
            {
                bool narrowHeader = Bounds.Width < 700;
                if (narrowHeader)
                {
                    hGrid.ColumnDefinitions = new ColumnDefinitions("*");
                    hGrid.RowDefinitions = new RowDefinitions("Auto,Auto");
                    Grid.SetColumn(_tabsRow, 0);
                    Grid.SetRow(_tabsRow, 1);
                }
                else
                {
                    hGrid.ColumnDefinitions = new ColumnDefinitions("*,Auto");
                    hGrid.RowDefinitions = new RowDefinitions("Auto");
                    Grid.SetColumn(_tabsRow, 1);
                    Grid.SetRow(_tabsRow, 0);
                }
                ApplyOvGridLayout();
            }
        };

        LocalizationService.LanguageChanged += _ => Dispatcher.UIThread.Post(() =>
        {
            _titleText.Text = LocalizationService.T("SkinsGalleryTitle");
            _subtitleText.Text = BuildSubtitle();
            RefreshBody();
        });
        StormThemeBrushes.BindTheme(this, RefreshBody);
        RefreshBody();
    }

    private static string BuildSubtitle() =>
        string.Equals(LocalizationService.CurrentLanguage, "ru", StringComparison.OrdinalIgnoreCase)
            ? "Студия 3D-корпусов, сенсорного оверлея 6-Btn / 3D Control Pad, пресетов экрана и шейдеров"
            : "3D Console Skins, 6-Btn / 3D Control Pad Touch Overlay Studio, Screen Geometry & Shaders";

    private void ApplyOvGridLayout()
    {
        if (_ovGrid == null || _previewFrame == null) return;
        bool stackVert = Bounds.Width > 0 && Bounds.Width < 880;
        if (stackVert)
        {
            _ovGrid.ColumnDefinitions = new ColumnDefinitions("*");
            _ovGrid.RowDefinitions = new RowDefinitions("Auto,Auto");
            Grid.SetColumn(_previewFrame, 0);
            Grid.SetRow(_previewFrame, 1);
        }
        else
        {
            _ovGrid.ColumnDefinitions = new ColumnDefinitions("*,320");
            _ovGrid.RowDefinitions = new RowDefinitions("Auto");
            Grid.SetColumn(_previewFrame, 1);
            Grid.SetRow(_previewFrame, 0);
        }
    }

    private void AddSystemTab(int idx, string code)
    {
        var b = new Border
        {
            Height = 36,
            Padding = new Thickness(16, 4),
            CornerRadius = new CornerRadius(10),
            BorderThickness = new Thickness(1.5),
            Cursor = new Cursor(StandardCursorType.Hand),
            Child = new TextBlock { Text = code, FontSize = 12.5, FontWeight = FontWeight.Bold, Foreground = Brushes.White, VerticalAlignment = VerticalAlignment.Center, HorizontalAlignment = HorizontalAlignment.Center }
        };
        b.PointerPressed += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            _selectedSystemTab = idx;
            RefreshBody();
        };
        _tabsRow.Children.Add(b);
    }

    public void RefreshBody()
    {
        bool isRu = string.Equals(LocalizationService.CurrentLanguage, "ru", StringComparison.OrdinalIgnoreCase);
        _titleText.Foreground = StormThemeBrushes.Accent;
        _subtitleText.Foreground = StormThemeBrushes.SecondaryText;

        Color[] tabColors = [Color.Parse("#3B82F6"), Color.Parse("#0D9488"), Color.Parse("#0891B2")];
        for (int i = 0; i < _tabsRow.Children.Count; i++)
        {
            if (_tabsRow.Children[i] is Border b)
            {
                bool sel = i == _selectedSystemTab;
                Color c = tabColors[i];
                b.Background = sel ? new SolidColorBrush(Color.FromArgb(200, c.R, c.G, c.B)) : StormThemeBrushes.RowSurface;
                b.BorderBrush = new SolidColorBrush(sel ? c : Color.FromArgb(80, c.R, c.G, c.B));
                if (b.Child is TextBlock tb) tb.Foreground = sel ? Brushes.White : StormThemeBrushes.BodyText;
            }
        }

        _bodyStack.Children.Clear();
        var s = StormSaturnUiState.Instance.Settings;
        SaturnPlatformKind plat = _selectedSystemTab switch
        {
            1 => SaturnPlatformKind.VictorVSaturn,
            2 => SaturnPlatformKind.SegaStv,
            _ => SaturnPlatformKind.SegaSaturn,
        };
        var prof = s.GetOverlayProfileForPlatform(plat);
        prof.ScreenRect ??= new SaturnScreenRectSettings();

        // 1. 3D Console Skins Catalog with Live SkiaSharp Mini-Renders
        var skinCard = new AuroraGlassCard { Padding = new Thickness(16), SpotlightEnabled = true };
        var skinStack = new StackPanel { Spacing = 10 };
        skinStack.Children.Add(new TextBlock
        {
            Text = $"{LocalizationService.T("SkinsGalleryShells")} [{plat switch { SaturnPlatformKind.VictorVSaturn => "V-Saturn", SaturnPlatformKind.SegaStv => "ST-V", _ => "Saturn" }}]",
            FontSize = 12,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.Accent
        });

        var skinsWrap = new WrapPanel { Orientation = Orientation.Horizontal };
        skinsWrap.Children.Add(BuildSkinTile(
            SaturnSkinCanvasControl.GetPalette(SaturnConsoleSkin.None),
            prof.ConsoleSkin == SaturnConsoleSkin.None,
            () =>
            {
                prof.ConsoleSkin = SaturnConsoleSkin.None;
                s.ConsoleSkin = SaturnConsoleSkin.None;
                StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
                RefreshBody();
            }));

        foreach (var pal in SaturnSkinCanvasControl.GetSkinsForPlatform(plat))
        {
            var captured = pal;
            bool active = prof.ConsoleSkin == captured.Skin;
            skinsWrap.Children.Add(BuildSkinTile(captured, active, () =>
            {
                prof.ConsoleSkin = captured.Skin;
                s.ConsoleSkin = captured.Skin;
                s.LastSelectedConsoleSkin = captured.Skin;
                StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
                RefreshBody();
            }));
        }
        skinStack.Children.Add(skinsWrap);

        var nightCheck = new AuroraNeonCheckBox { Label = LocalizationService.T("ChkNightDimming"), IsChecked = s.SkinNightDimming };
        nightCheck.IsCheckedChanged += (_, v) =>
        {
            s.SkinNightDimming = v;
            StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
            UpdateStudioPreview(s, prof);
        };
        skinStack.Children.Add(nightCheck);
        skinCard.Content = skinStack;
        _bodyStack.Children.Add(skinCard);

        // 1b. Curated Image Bezels (Saturn / V-Saturn / ST-V + Custom PNG/WebP/CFG)
        var bezelCard = new AuroraGlassCard { Padding = new Thickness(16), SpotlightEnabled = true };
        bezelCard.Content = ImageBezelSelectorPanel.Build(
            plat,
            this,
            compactMode: false,
            onPlatformTabChanged: nextPlat =>
            {
                _selectedSystemTab = nextPlat switch
                {
                    SaturnPlatformKind.VictorVSaturn => 1,
                    SaturnPlatformKind.SegaStv => 2,
                    _ => 0,
                };
                RefreshBody();
            },
            onChanged: () => UpdateStudioPreview(s, prof, plat));
        _bodyStack.Children.Add(bezelCard);

        // 2. Interactive Live Skin + Touch Overlay Preview Studio & Button Themes
        var overlayCard = new AuroraGlassCard { Padding = new Thickness(16), SpotlightEnabled = true };
        _ovGrid = new Grid { ColumnDefinitions = new ColumnDefinitions("*,320"), ColumnSpacing = 16, RowSpacing = 12 };

        var controlsCol = new StackPanel { Spacing = 8 };
        controlsCol.Children.Add(new TextBlock
        {
            Text = isRu ? "Студия сенсорного оверлея и 3D Control Pad" : "Touch Overlay & 3D Control Pad Studio",
            FontSize = 12,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.Accent
        });

        controlsCol.Children.Add(CreateCombo(
            isRu ? "Стиль рамки" : "Bezel Style",
            Enum.GetNames<SaturnBezelStyle>(),
            (int)prof.BezelStyle,
            idx =>
            {
                prof.BezelStyle = (SaturnBezelStyle)idx;
                s.BezelStyle = prof.BezelStyle;
                StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
                UpdateStudioPreview(s, prof);
            }));

        controlsCol.Children.Add(CreateCombo(
            LocalizationService.T("LblButtonTheme34"),
            SaturnTouchOverlayControl.AllButtonThemes.Select(b => b.DisplayName).ToArray(),
            Math.Clamp((int)prof.ButtonTheme, 0, SaturnTouchOverlayControl.AllButtonThemes.Count - 1),
            idx =>
            {
                prof.ButtonTheme = SaturnTouchOverlayControl.AllButtonThemes[idx].Theme;
                s.ButtonTheme = prof.ButtonTheme;
                StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
                UpdateStudioPreview(s, prof);
            }));

        controlsCol.Children.Add(CreateCombo(
            isRu ? "Тип контроллера" : "Controller Layout",
            [LocalizationService.T("Pad6Btn"), LocalizationService.T("Pad3dAnalog")],
            (int)prof.PadType,
            idx =>
            {
                prof.PadType = (SaturnPadType)Math.Clamp(idx, 0, 1);
                s.PadTypeP1 = prof.PadType;
                StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
                UpdateStudioPreview(s, prof);
            }));

        controlsCol.Children.Add(CreateCombo(
            LocalizationService.T("LblVideoFilter"),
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
            (int)prof.VideoFilter,
            idx =>
            {
                prof.VideoFilter = (SaturnVideoFilter)idx;
                s.VideoFilter = prof.VideoFilter;
                StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
            }));

        controlsCol.Children.Add(CreateSlider(LocalizationService.T("LblOverlayOpacity"), 0.15, 1.0, prof.Opacity, string.Empty, v =>
        {
            prof.Opacity = (float)v;
            s.OverlayOpacity = prof.Opacity;
            StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
            UpdateStudioPreview(s, prof);
        }));

        controlsCol.Children.Add(CreateSlider(isRu ? "Масштаб оверлея" : "Overlay Scale", 0.6, 1.6, prof.Scale, "x", v =>
        {
            prof.Scale = (float)v;
            s.OverlayScale = prof.Scale;
            StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
            UpdateStudioPreview(s, prof);
        }));

        var showPadCheck = new AuroraNeonCheckBox { Label = LocalizationService.T("ChkShowTouchPad"), IsChecked = prof.ShowControlsDeck };
        showPadCheck.IsCheckedChanged += (_, v) =>
        {
            prof.ShowControlsDeck = v;
            s.ShowTouchOverlay = v;
            StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
            UpdateStudioPreview(s, prof);
        };
        controlsCol.Children.Add(showPadCheck);

        var showLrCheck = new AuroraNeonCheckBox { Label = isRu ? "Показывать триггеры L / R" : "Show L / R Shoulders", IsChecked = prof.ShowShoulders };
        showLrCheck.IsCheckedChanged += (_, v) =>
        {
            prof.ShowShoulders = v;
            StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
            UpdateStudioPreview(s, prof);
        };
        controlsCol.Children.Add(showLrCheck);

        _ovGrid.Children.Add(controlsCol);

        _studioLivePreview = new Image { Width = 300, Height = 185, Stretch = Stretch.Uniform };
        _previewFrame = new Border
        {
            CornerRadius = new CornerRadius(12),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = StormThemeBrushes.StrongBorder,
            BorderThickness = new Thickness(1),
            Padding = new Thickness(10),
            VerticalAlignment = VerticalAlignment.Center,
            Child = new StackPanel
            {
                Spacing = 8,
                HorizontalAlignment = HorizontalAlignment.Center,
                Children =
                {
                    new TextBlock
                    {
                        Text = isRu ? "ИНТЕРАКТИВНОЕ ПРЕВЬЮ (3D SKIN + OVERLAY)" : "LIVE STUDIO PREVIEW (3D SKIN + OVERLAY)",
                        FontSize = 10,
                        FontWeight = FontWeight.Bold,
                        Foreground = StormThemeBrushes.SecondaryText,
                        HorizontalAlignment = HorizontalAlignment.Center
                    },
                    _studioLivePreview
                }
            }
        };
        _ovGrid.Children.Add(_previewFrame);
        Grid.SetColumn(_previewFrame, 1);
        ApplyOvGridLayout();

        overlayCard.Content = _ovGrid;
        _bodyStack.Children.Add(overlayCard);
        UpdateStudioPreview(s, prof);

        // 2b. Visual Gallery of All Button Themes (incl. V-Saturn RG-JX1 & RG-JX2)
        var btnGalleryCard = new AuroraGlassCard { Padding = new Thickness(16), SpotlightEnabled = true };
        var btnGalleryStack = new StackPanel { Spacing = 10 };
        btnGalleryStack.Children.Add(new TextBlock
        {
            Text = LocalizationService.T("SkinsGalleryButtons"),
            FontSize = 12,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.Accent
        });
        var buttonsWrap = new WrapPanel { Orientation = Orientation.Horizontal };
        foreach (var bt in SaturnTouchOverlayControl.AllButtonThemes)
        {
            var captured = bt;
            bool sel = prof.ButtonTheme == captured.Theme;
            buttonsWrap.Children.Add(BuildButtonTile(captured, sel, prof.PadType, () =>
            {
                prof.ButtonTheme = captured.Theme;
                s.ButtonTheme = captured.Theme;
                StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
                RefreshBody();
            }));
        }
        btnGalleryStack.Children.Add(buttonsWrap);
        btnGalleryCard.Content = btnGalleryStack;
        _bodyStack.Children.Add(btnGalleryCard);

        // 3. Per-System Screen Geometry Presets (0..4) & RetroArch .slangp Shader
        var scr = prof.ScreenRect;
        var screenCard = new AuroraGlassCard { Padding = new Thickness(16), SpotlightEnabled = true };
        var screenStack = new StackPanel { Spacing = 8 };
        screenStack.Children.Add(new TextBlock
        {
            Text = isRu ? "Геометрия экрана (ScreenRectSettings) и RetroArch .slangp шейдеры" : "Screen Geometry (ScreenRectSettings) & RetroArch .slangp Shaders",
            FontSize = 12,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.Accent
        });

        var presetRow = new WrapPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 2, 0, 4) };
        (int Id, string Label)[] screenPresets =
        [
            (0, "4:3 Classic"),
            (1, "16:9 Widescreen"),
            (2, "Integer Pixel-Perfect"),
            (3, "Fullscreen Stretch"),
            (4, isRu ? "Пользовательский" : "Custom")
        ];
        foreach (var pr in screenPresets)
        {
            bool activePreset = (pr.Id == 4 && scr.UseCustom) || (!scr.UseCustom && scr.ScreenPreset == pr.Id);
            var pBtn = new AuroraVolumetricButton { IsHero = activePreset, Height = 30, Margin = new Thickness(0, 0, 8, 6), Padding = new Thickness(12, 0) };
            pBtn.Content = new TextBlock
            {
                Text = pr.Label,
                FontSize = 11,
                FontWeight = activePreset ? FontWeight.Bold : FontWeight.SemiBold,
                Foreground = activePreset ? Brushes.White : StormThemeBrushes.PrimaryText,
                VerticalAlignment = VerticalAlignment.Center
            };
            pBtn.Click += (_, _) =>
            {
                scr.ScreenPreset = pr.Id;
                scr.UseCustom = pr.Id == 4;
                if (pr.Id == 1) s.Widescreen169 = true;
                else if (pr.Id == 0) s.Widescreen169 = false;
                StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
                RefreshBody();
            };
            presetRow.Children.Add(pBtn);
        }
        screenStack.Children.Add(presetRow);

        var hideSkinFs = new AuroraNeonCheckBox
        {
            Label = isRu ? "Скрывать 3D-корпус в полноэкранном режиме (HideSkinInFullscreen)" : "Hide 3D Skin in Fullscreen (HideSkinInFullscreen)",
            IsChecked = scr.HideSkinInFullscreen
        };
        hideSkinFs.IsCheckedChanged += (_, v) =>
        {
            scr.HideSkinInFullscreen = v;
            StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
        };
        screenStack.Children.Add(hideSkinFs);

        screenStack.Children.Add(CreateSlider(isRu ? "Ширина экрана" : "Screen Width", 25, 100, Math.Round(scr.WidthFraction * 100), "%", v =>
        {
            scr.UseCustom = true;
            scr.ScreenPreset = 4;
            scr.WidthFraction = (float)(v / 100.0);
            StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
            UpdateStudioPreview(s, prof);
        }));
        screenStack.Children.Add(CreateSlider(isRu ? "Высота экрана" : "Screen Height", 20, 100, Math.Round(scr.HeightFraction * 100), "%", v =>
        {
            scr.UseCustom = true;
            scr.ScreenPreset = 4;
            scr.HeightFraction = (float)(v / 100.0);
            StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
            UpdateStudioPreview(s, prof);
        }));
        screenStack.Children.Add(CreateSlider(isRu ? "Позиция X" : "Center X", 10, 90, Math.Round(scr.CenterX * 100), "%", v =>
        {
            scr.UseCustom = true;
            scr.ScreenPreset = 4;
            scr.CenterX = (float)(v / 100.0);
            StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
            UpdateStudioPreview(s, prof);
        }));
        screenStack.Children.Add(CreateSlider(isRu ? "Позиция Y" : "Center Y", 10, 90, Math.Round(scr.CenterY * 100), "%", v =>
        {
            scr.UseCustom = true;
            scr.ScreenPreset = 4;
            scr.CenterY = (float)(v / 100.0);
            StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
            UpdateStudioPreview(s, prof);
        }));

        int[] rotAngles = [0, 90, 180, 270];
        int rotIdx = Math.Max(0, Array.IndexOf(rotAngles, scr.RotationDeg));
        screenStack.Children.Add(CreateCombo(isRu ? "Поворот экрана (TATE)" : "Screen Rotation (TATE)", ["0 deg", "90 deg", "180 deg", "270 deg"], rotIdx, idx =>
        {
            scr.RotationDeg = rotAngles[Math.Clamp(idx, 0, rotAngles.Length - 1)];
            StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
        }));

        var shaderFiles = RetroArchSkslShaderEngine.DiscoverAllShaders();
        var shaderLabels = new List<string> { LocalizationService.T("SlangNone") };
        shaderLabels.AddRange(shaderFiles.Select(Path.GetFileName)!);
        int shaderIdx = 0;
        string curShader = !string.IsNullOrWhiteSpace(prof.RetroArchShaderPath) ? prof.RetroArchShaderPath : s.SlangpShaderPath;
        if (!string.IsNullOrWhiteSpace(curShader))
        {
            int found = shaderFiles.FindIndex(f => string.Equals(f, curShader, StringComparison.OrdinalIgnoreCase)
                || string.Equals(Path.GetFileName(f), Path.GetFileName(curShader), StringComparison.OrdinalIgnoreCase));
            if (found >= 0) shaderIdx = found + 1;
        }
        screenStack.Children.Add(CreateCombo("RetroArch Shader (.glsl/.glslp/.slang/.slangp)", shaderLabels.ToArray(), shaderIdx, idx =>
        {
            prof.RetroArchShaderPath = idx == 0 ? string.Empty : shaderFiles[idx - 1];
            s.SlangpShaderPath = prof.RetroArchShaderPath;
            if (!string.IsNullOrWhiteSpace(s.SlangpShaderPath))
            {
                s.EnableLibrashader = true;
            }
            StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
        }));

        var resetBtn = new AuroraVolumetricButton { Height = 32, Width = 240, HorizontalAlignment = HorizontalAlignment.Left };
        resetBtn.Content = new TextBlock
        {
            Text = isRu ? "Сбросить геометрию экрана" : "Reset Screen Geometry",
            FontSize = 11.5,
            FontWeight = FontWeight.SemiBold,
            Foreground = StormThemeBrushes.PrimaryText,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center
        };
        resetBtn.Click += (_, _) =>
        {
            prof.ScreenRect = new SaturnScreenRectSettings();
            StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
            RefreshBody();
        };
        screenStack.Children.Add(resetBtn);

        screenCard.Content = screenStack;
        _bodyStack.Children.Add(screenCard);
    }

    private void UpdateStudioPreview(SaturnSettings s, SaturnSystemOverlayProfile prof, SaturnPlatformKind? platOverride = null)
    {
        if (_studioLivePreview == null) return;
        SaturnPlatformKind plat = platOverride ?? _selectedSystemTab switch
        {
            1 => SaturnPlatformKind.VictorVSaturn,
            2 => SaturnPlatformKind.SegaStv,
            _ => SaturnPlatformKind.SegaSaturn,
        };
        var skinPal = SaturnSkinCanvasControl.GetPalette(prof.ConsoleSkin);
        var btnPal = SaturnTouchOverlayControl.GetPalette(prof.ButtonTheme);
        string activeBezel = s.GetEffectiveImageBezelForPlatform(plat);
        _studioLivePreview.Source = SaturnSkinCanvasControl.RenderStudioPreviewBitmap(
            300, 185, skinPal, btnPal, prof.BezelStyle, prof.PadType,
            prof.ScreenRect, prof.ShowControlsDeck, prof.ShowShoulders,
            s.SkinNightDimming, prof.Opacity, prof.Scale,
            activeBezel, s.BezelBrightness, plat);
    }

    private static Border BuildSkinTile(SaturnSkinPalette pal, bool isSelected, Action onSelect)
    {
        var accent = StormThemeBrushes.AccentPrimaryColor;
        var tile = new Border
        {
            Width = 176,
            Margin = new Thickness(0, 0, 10, 10),
            Padding = new Thickness(8),
            CornerRadius = new CornerRadius(12),
            Background = isSelected ? StormThemeBrushes.HoverSurface : StormThemeBrushes.RowSurface,
            BorderBrush = isSelected ? new SolidColorBrush(accent) : StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(isSelected ? 2 : 1),
            Cursor = new Cursor(StandardCursorType.Hand)
        };

        Control preview = pal.Skin == SaturnConsoleSkin.None
            ? new Border
            {
                Width = 158,
                Height = 104,
                CornerRadius = new CornerRadius(8),
                Background = new SolidColorBrush(Color.Parse("#0B0D16")),
                Child = new TextBlock { Text = LocalizationService.T("SkinsNoShell"), FontSize = 11.5, FontWeight = FontWeight.Bold, Foreground = Brushes.White, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center }
            }
            : new Border
            {
                Width = 158,
                Height = 104,
                CornerRadius = new CornerRadius(8),
                ClipToBounds = true,
                Child = new Image
                {
                    Width = 158,
                    Height = 104,
                    Stretch = Stretch.UniformToFill,
                    Source = SaturnSkinCanvasControl.RenderPreviewBitmap(158, 104, pal)
                }
            };

        var stack = new StackPanel { Spacing = 6 };
        stack.Children.Add(preview);
        stack.Children.Add(new TextBlock
        {
            Text = pal.Skin == SaturnConsoleSkin.None ? LocalizationService.T("ShellNone") : pal.DisplayName,
            FontSize = 11.5,
            FontWeight = isSelected ? FontWeight.Bold : FontWeight.SemiBold,
            Foreground = StormThemeBrushes.PrimaryText,
            HorizontalAlignment = HorizontalAlignment.Center,
            TextTrimming = TextTrimming.CharacterEllipsis
        });

        tile.Child = stack;
        tile.PointerPressed += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            onSelect();
        };
        return tile;
    }

    private static Border BuildButtonTile(SaturnButtonThemePalette pal, bool selected, SaturnPadType padType, Action onSelect)
    {
        var bmp = SaturnTouchOverlayControl.RenderPreviewBitmap(180, 96, pal.Theme, SaturnBezelStyle.GlassDeck, padType);
        var card = new Border
        {
            Width = 186,
            Margin = new Thickness(0, 0, 10, 10),
            Padding = new Thickness(9),
            CornerRadius = new CornerRadius(12),
            Background = selected ? StormThemeBrushes.HoverSurface : StormThemeBrushes.RowSurface,
            BorderBrush = selected ? StormThemeBrushes.Accent : StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(selected ? 2 : 1),
            Cursor = new Cursor(StandardCursorType.Hand),
            Child = new StackPanel
            {
                Spacing = 6,
                Children =
                {
                    new Image { Source = bmp, Height = 86, Stretch = Stretch.Uniform },
                    new TextBlock { Text = pal.DisplayName, FontSize = 11, FontWeight = selected ? FontWeight.Bold : FontWeight.SemiBold, Foreground = StormThemeBrushes.PrimaryText, TextTrimming = TextTrimming.CharacterEllipsis, HorizontalAlignment = HorizontalAlignment.Center }
                }
            }
        };
        card.PointerPressed += (_, _) => { AuroraTactileFeedbackService.Instance.PlayClick(); onSelect(); };
        return card;
    }

    private static Grid CreateCombo(string label, string[] options, int selectedIdx, Action<int> onChanged)
    {
        var g = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto"), ColumnSpacing = 12, Margin = new Thickness(0, 2) };
        g.Children.Add(new TextBlock
        {
            Text = label,
            FontSize = 11.5,
            Foreground = StormThemeBrushes.BodyText,
            VerticalAlignment = VerticalAlignment.Center,
            TextWrapping = TextWrapping.Wrap
        });
        var combo = new ComboBox
        {
            ItemsSource = options,
            SelectedIndex = Math.Clamp(selectedIdx, 0, Math.Max(0, options.Length - 1)),
            HorizontalAlignment = HorizontalAlignment.Stretch,
            MinWidth = 200,
            MaxWidth = 260
        };
        combo.SelectionChanged += (_, _) =>
        {
            if (combo.SelectedIndex >= 0) onChanged(combo.SelectedIndex);
        };
        g.Children.Add(combo);
        Grid.SetColumn(combo, 1);
        return g;
    }

    private static Grid CreateSlider(string label, double min, double max, double val, string unit, Action<double> onChanged)
    {
        var g = new Grid { RowDefinitions = new RowDefinitions("Auto,Auto"), Margin = new Thickness(0, 2) };
        var lbl = new TextBlock { Text = $"{label}: {val:0.00} {unit}".Trim(), FontSize = 11, Foreground = StormThemeBrushes.BodyText };
        g.Children.Add(lbl);
        var sld = new AuroraVolumetricSlider { Minimum = min, Maximum = max, Value = Math.Clamp(val, min, max), Height = 22 };
        sld.ValueChanged += (_, v) =>
        {
            lbl.Text = $"{label}: {v:0.00} {unit}".Trim();
            onChanged(v);
        };
        g.Children.Add(sld);
        Grid.SetRow(sld, 1);
        return g;
    }
}
