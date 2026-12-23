// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Controls.Primitives;
using Avalonia.Input;
using Avalonia.Layout;
using Avalonia.Media;
using Storm.AuroraFluid.Kit.Controls;
using Storm.AuroraFluid.Kit.Icons;
using Storm.AuroraFluid.Kit.Services;
using StormSaturn.Core.Configuration;
using StormSaturn.Core.Engine;
using StormSaturn.Core.Localization;
using StormSaturn.Core.Native;
using StormSaturn.UI.Common;

namespace StormSaturn.UI.Views.Emulation;

/// <summary>
/// Translucent Aurora Pause & Live-Tuning Overlay (ESC), matching STORM DS EmulationPauseOverlay 1:1.
/// Supports Quick Save/Load slots 1..4, Disc Swapper, 6-Button/3D Pad live toggle,
/// Screen Layout & 3D Depth, Fast Forward, AI Frame Translation, Cheats & RAM Finder,
/// RetroAchievements, Quick Settings, Rewind, Reset, and Exit to Library.
/// </summary>
public sealed class SaturnPauseOverlay : Border
{
    public event Action? ResumeRequested;
    public event Action<int>? SaveSlotRequested;
    public event Action<int>? LoadSlotRequested;
    public event Action? OpenAllSlotsRequested;
    public event Action? DiscSwapperRequested;
    public event Action? ToggleControllerModeRequested;
    public event Action? ScreenAnd3DRequested;
    public event Action? ToggleFastForwardRequested;
    public event Action? TranslateFrameRequested;
    public event Action? CheatsRequested;
    public event Action? RetroAchievementsRequested;
    public event Action? SettingsRequested;
    public event Action? RewindRequested;
    public event Action? ResetRequested;
    public event Action? StopEmulationRequested;

    private readonly TextBlock _titleBlock;
    private readonly TextBlock _subBlock;
    private readonly AuroraVolumetricButton _resumeBtn;
    private readonly TextBlock _resumeLabel;
    private readonly WrapPanel _telemetryWrap;
    private readonly Border _divider;
    private readonly TextBlock _slotsHeaderLabel;
    private readonly TextBlock _allSlotsLinkLabel;
    private readonly Border _allSlotsLinkBtn;
    private readonly List<(TextBlock SlotTitle, Button SaveBtn, TextBlock SaveLbl, Button LoadBtn, TextBlock LoadLbl, Border Card)> _slotCards = [];

    private readonly Border _discTile;
    private readonly TextBlock _discTitle;
    private readonly TextBlock _discSub;
    private readonly Border _padTile;
    private readonly TextBlock _padTitle;
    private readonly TextBlock _padSub;
    private readonly Border _screenTile;
    private readonly TextBlock _screenTitle;
    private readonly TextBlock _screenSub;
    private readonly Border _ffTile;
    private readonly TextBlock _ffTitle;
    private readonly TextBlock _ffSub;
    private readonly Border _aiTile;
    private readonly TextBlock _aiTitle;
    private readonly TextBlock _aiSub;
    private readonly Border _cheatsTile;
    private readonly TextBlock _cheatsTitle;
    private readonly TextBlock _cheatsSub;
    private readonly Border _raTile;
    private readonly TextBlock _raTitle;
    private readonly TextBlock _raSub;
    private readonly Border _settingsTile;
    private readonly TextBlock _settingsTitle;
    private readonly TextBlock _settingsSub;

    private readonly Button _rewindBtn;
    private readonly TextBlock _rewindLabel;
    private readonly Button _resetBtn;
    private readonly TextBlock _resetLabel;
    private readonly AuroraVolumetricButton _exitBtn;
    private readonly TextBlock _exitLabel;
    private readonly List<Border> _actionTiles = [];

    public SaturnPauseOverlay()
    {
        IsVisible = false;
        Background = new SolidColorBrush(Color.FromArgb(210, 10, 12, 20));
        HorizontalAlignment = HorizontalAlignment.Stretch;
        VerticalAlignment = VerticalAlignment.Stretch;

        var centerCard = new AuroraGlassCard
        {
            Width = 580,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center,
            Padding = new Thickness(24, 20),
            SpotlightEnabled = true
        };

        var stack = new StackPanel { Spacing = 14 };

        // Header Row
        var headerRow = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto"), ColumnSpacing = 12 };
        var titleStack = new StackPanel { Spacing = 3 };
        _titleBlock = new TextBlock
        {
            FontSize = 16,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.Accent,
            TextWrapping = TextWrapping.Wrap
        };
        _subBlock = new TextBlock
        {
            FontSize = 11,
            Foreground = StormThemeBrushes.SecondaryText,
            TextWrapping = TextWrapping.Wrap
        };
        _telemetryWrap = new WrapPanel
        {
            Orientation = Orientation.Horizontal,
            Margin = new Thickness(0, 3, 0, 0)
        };
        titleStack.Children.Add(_titleBlock);
        titleStack.Children.Add(_subBlock);
        titleStack.Children.Add(_telemetryWrap);
        headerRow.Children.Add(titleStack);

        _resumeBtn = new AuroraVolumetricButton
        {
            IsHero = true,
            Height = 36,
            Width = 140,
            VerticalAlignment = VerticalAlignment.Center
        };
        _resumeLabel = new TextBlock
        {
            FontSize = 12,
            FontWeight = FontWeight.Bold,
            Foreground = Brushes.White,
            VerticalAlignment = VerticalAlignment.Center
        };
        var resContent = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 6,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center
        };
        resContent.Children.Add(new AuroraVectorIcon { Kind = AuroraIconKind.PlayPrism, Size = 14, VerticalAlignment = VerticalAlignment.Center });
        resContent.Children.Add(_resumeLabel);
        _resumeBtn.Content = resContent;
        _resumeBtn.Click += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            ResumeRequested?.Invoke();
        };
        headerRow.Children.Add(_resumeBtn);
        Grid.SetColumn(_resumeBtn, 1);

        stack.Children.Add(headerRow);
        _divider = new Border { Height = 1, Background = StormThemeBrushes.SubtleBorder };
        stack.Children.Add(_divider);

        // Quick Slots 1..4 Section
        var slotsHeaderRow = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto") };
        _slotsHeaderLabel = new TextBlock
        {
            FontSize = 10,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.BodyText,
            VerticalAlignment = VerticalAlignment.Center
        };
        _allSlotsLinkLabel = new TextBlock
        {
            FontSize = 10,
            FontWeight = FontWeight.SemiBold,
            Foreground = StormThemeBrushes.Accent,
            VerticalAlignment = VerticalAlignment.Center
        };
        _allSlotsLinkBtn = new Border
        {
            Padding = new Thickness(8, 3),
            CornerRadius = new CornerRadius(6),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            Cursor = new Cursor(StandardCursorType.Hand),
            Child = _allSlotsLinkLabel
        };
        _allSlotsLinkBtn.PointerPressed += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            OpenAllSlotsRequested?.Invoke();
        };
        slotsHeaderRow.Children.Add(_slotsHeaderLabel);
        slotsHeaderRow.Children.Add(_allSlotsLinkBtn);
        Grid.SetColumn(_allSlotsLinkBtn, 1);
        stack.Children.Add(slotsHeaderRow);

        var slotsGrid = new UniformGrid { Columns = 4 };
        for (int i = 1; i <= 4; i++)
        {
            int slot = i;
            var card = new Border
            {
                Margin = new Thickness(2.5),
                Padding = new Thickness(5, 6),
                Background = StormThemeBrushes.RowSurface,
                BorderBrush = StormThemeBrushes.SubtleBorder,
                BorderThickness = new Thickness(1),
                CornerRadius = new CornerRadius(8)
            };

            var slotTitle = new TextBlock
            {
                FontSize = 11,
                FontWeight = FontWeight.Bold,
                Foreground = StormThemeBrushes.PrimaryText,
                HorizontalAlignment = HorizontalAlignment.Center
            };

            var btnRow = new Grid { ColumnDefinitions = new ColumnDefinitions("*,*"), ColumnSpacing = 3 };
            var (saveBtn, saveLbl) = CreateMiniSlotButton(Color.Parse("#10B981"), () => SaveSlotRequested?.Invoke(slot));
            var (loadBtn, loadLbl) = CreateMiniSlotButton(Color.Parse("#38BDF8"), () =>
            {
                if (StormSaturnUiState.Instance.Emulator.IsHardcoreMode)
                {
                    StormSaturnUiState.Instance.NotifyStatus(LocalizationService.T("PauseLoadHardcoreBlocked"));
                    return;
                }
                LoadSlotRequested?.Invoke(slot);
            });
            btnRow.Children.Add(saveBtn);
            btnRow.Children.Add(loadBtn);
            Grid.SetColumn(loadBtn, 1);

            card.Child = new StackPanel
            {
                Spacing = 4,
                Children = { slotTitle, btnRow }
            };
            slotsGrid.Children.Add(card);
            _slotCards.Add((slotTitle, saveBtn, saveLbl, loadBtn, loadLbl, card));
        }
        stack.Children.Add(slotsGrid);

        // 2-Column Action Tiles (8 Saturn Actions)
        var tuningGrid = new UniformGrid { Columns = 2 };

        var discTile = CreateActionTile(AuroraIconKind.ResetCycle, () => DiscSwapperRequested?.Invoke());
        _discTile = discTile.Tile;
        _discTitle = discTile.Title;
        _discSub = discTile.Sub;
        tuningGrid.Children.Add(_discTile);

        var padTile = CreateActionTile(AuroraIconKind.GamepadController, () => ToggleControllerModeRequested?.Invoke());
        _padTile = padTile.Tile;
        _padTitle = padTile.Title;
        _padSub = padTile.Sub;
        tuningGrid.Children.Add(_padTile);

        var screenTile = CreateActionTile(AuroraIconKind.Depth3dMode, () => ScreenAnd3DRequested?.Invoke());
        _screenTile = screenTile.Tile;
        _screenTitle = screenTile.Title;
        _screenSub = screenTile.Sub;
        tuningGrid.Children.Add(_screenTile);

        var ffTile = CreateActionTile(AuroraIconKind.FastForwardBolt, () => ToggleFastForwardRequested?.Invoke());
        _ffTile = ffTile.Tile;
        _ffTitle = ffTile.Title;
        _ffSub = ffTile.Sub;
        tuningGrid.Children.Add(_ffTile);

        var aiTile = CreateActionTile(AuroraIconKind.AiTranslatorSpark, () => TranslateFrameRequested?.Invoke());
        _aiTile = aiTile.Tile;
        _aiTitle = aiTile.Title;
        _aiSub = aiTile.Sub;
        tuningGrid.Children.Add(_aiTile);

        var cheatsTile = CreateActionTile(AuroraIconKind.CheatMatrix, () => CheatsRequested?.Invoke());
        _cheatsTile = cheatsTile.Tile;
        _cheatsTitle = cheatsTile.Title;
        _cheatsSub = cheatsTile.Sub;
        tuningGrid.Children.Add(_cheatsTile);

        var raTile = CreateActionTile(AuroraIconKind.TrophyCrown, () => RetroAchievementsRequested?.Invoke());
        _raTile = raTile.Tile;
        _raTitle = raTile.Title;
        _raSub = raTile.Sub;
        tuningGrid.Children.Add(_raTile);

        var settingsTile = CreateActionTile(AuroraIconKind.SettingsCore, () => SettingsRequested?.Invoke());
        _settingsTile = settingsTile.Tile;
        _settingsTitle = settingsTile.Title;
        _settingsSub = settingsTile.Sub;
        tuningGrid.Children.Add(_settingsTile);

        stack.Children.Add(tuningGrid);

        // Bottom Row (Left: Rewind + Reset | Right: Red Exit to Library)
        var bottomRow = new Grid
        {
            ColumnDefinitions = new ColumnDefinitions("*,Auto"),
            Margin = new Thickness(0, 6, 0, 0)
        };

        var leftActions = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 12,
            VerticalAlignment = VerticalAlignment.Center
        };

        _rewindBtn = new Button
        {
            Background = Brushes.Transparent,
            BorderThickness = new Thickness(0),
            Padding = new Thickness(4, 2),
            Cursor = new Cursor(StandardCursorType.Hand)
        };
        _rewindLabel = new TextBlock
        {
            FontSize = 11,
            FontWeight = FontWeight.SemiBold,
            Foreground = new SolidColorBrush(Color.Parse("#94A3B8")),
            VerticalAlignment = VerticalAlignment.Center
        };
        var rwStack = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 6 };
        rwStack.Children.Add(new AuroraVectorIcon { Kind = AuroraIconKind.RewindVortex, Size = 15, VerticalAlignment = VerticalAlignment.Center });
        rwStack.Children.Add(_rewindLabel);
        _rewindBtn.Content = rwStack;
        _rewindBtn.Click += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            if (StormSaturnUiState.Instance.Emulator.IsHardcoreMode)
            {
                StormSaturnUiState.Instance.NotifyStatus(LocalizationService.T("PauseRewindHardcoreBlocked"));
                return;
            }
            RewindRequested?.Invoke();
        };
        leftActions.Children.Add(_rewindBtn);

        _resetBtn = new Button
        {
            Background = Brushes.Transparent,
            BorderThickness = new Thickness(0),
            Padding = new Thickness(4, 2),
            Cursor = new Cursor(StandardCursorType.Hand)
        };
        _resetLabel = new TextBlock
        {
            FontSize = 11,
            FontWeight = FontWeight.SemiBold,
            Foreground = new SolidColorBrush(Color.Parse("#F59E0B")),
            VerticalAlignment = VerticalAlignment.Center
        };
        var rstStack = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 5 };
        rstStack.Children.Add(new AuroraVectorIcon { Kind = AuroraIconKind.ResetCycle, Size = 14, VerticalAlignment = VerticalAlignment.Center });
        rstStack.Children.Add(_resetLabel);
        _resetBtn.Content = rstStack;
        _resetBtn.Click += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            ResetRequested?.Invoke();
        };
        leftActions.Children.Add(_resetBtn);

        bottomRow.Children.Add(leftActions);

        _exitBtn = new AuroraVolumetricButton
        {
            Height = 32,
            MinWidth = 170,
            Padding = new Thickness(12, 2)
        };
        _exitLabel = new TextBlock
        {
            FontSize = 11,
            FontWeight = FontWeight.SemiBold,
            Foreground = new SolidColorBrush(Color.Parse("#EF4444")),
            VerticalAlignment = VerticalAlignment.Center
        };
        var exStack = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 6,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center
        };
        exStack.Children.Add(new AuroraVectorIcon { Kind = AuroraIconKind.StopOctagon, Size = 13, VerticalAlignment = VerticalAlignment.Center });
        exStack.Children.Add(_exitLabel);
        _exitBtn.Content = exStack;
        _exitBtn.Click += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            StopEmulationRequested?.Invoke();
        };
        bottomRow.Children.Add(_exitBtn);
        Grid.SetColumn(_exitBtn, 1);

        stack.Children.Add(bottomRow);

        centerCard.Content = new ScrollViewer
        {
            MaxHeight = 600,
            VerticalScrollBarVisibility = ScrollBarVisibility.Auto,
            HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled,
            Content = stack
        };
        Child = new ScrollViewer
        {
            VerticalScrollBarVisibility = ScrollBarVisibility.Auto,
            HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled,
            Padding = new Thickness(16),
            Content = centerCard
        };

        StormThemeBrushes.BindTheme(this, ApplyThemeColors);
        ApplyLocalization();
    }

    public void ApplyLocalization()
    {
        _titleBlock.Text = LocalizationService.T("PauseTitle");
        _subBlock.Text = LocalizationService.T("PauseEscSubtitle");
        _resumeLabel.Text = LocalizationService.T("PauseResumeBtn");
        _slotsHeaderLabel.Text = LocalizationService.T("PauseQuickSlotsTitle").ToUpperInvariant();
        _allSlotsLinkLabel.Text = LocalizationService.T("PauseAllSlotsLink");

        StormTooltipHelper.SetTip(_resumeBtn, LocalizationService.T("PauseResumeBtn"));
        StormTooltipHelper.SetTip(_allSlotsLinkBtn, LocalizationService.T("PauseAllSlotsLink"));

        for (int i = 0; i < _slotCards.Count; i++)
        {
            var entry = _slotCards[i];
            string slotName = LocalizationService.F("SlotNumFmt", i + 1);
            entry.SlotTitle.Text = slotName;
            entry.SaveLbl.Text = LocalizationService.T("BtnSave");
            entry.LoadLbl.Text = LocalizationService.T("BtnLoad");
            StormTooltipHelper.SetTip(entry.SaveBtn, $"{slotName}: {LocalizationService.T("BtnSave")}");
            StormTooltipHelper.SetTip(entry.LoadBtn, $"{slotName}: {LocalizationService.T("BtnLoad")}");
        }

        _discTitle.Text = LocalizationService.T("PauseTileDiscTitle");
        _padTitle.Text = LocalizationService.T("PauseTilePadTitle");
        _screenTitle.Text = LocalizationService.T("PauseTileScreenTitle");
        _ffTitle.Text = LocalizationService.T("PauseTileFfTitle");
        _aiTitle.Text = LocalizationService.T("PauseTileAiTitle");
        _aiSub.Text = LocalizationService.T("PauseTileAiSub");
        _cheatsTitle.Text = LocalizationService.T("PauseTileCheatsTitle");
        _raTitle.Text = LocalizationService.T("PauseTileRaTitle");
        _settingsTitle.Text = LocalizationService.T("PauseTileSettingsTitle");
        _settingsSub.Text = LocalizationService.T("PauseTileSettingsSub");

        _rewindLabel.Text = LocalizationService.T("PauseRewindBtn");
        _resetLabel.Text = LocalizationService.T("PauseResetShort");
        _exitLabel.Text = LocalizationService.T("ConfirmExitBtn");

        StormTooltipHelper.SetTip(_discTile, LocalizationService.T("PauseTileDiscTitle"));
        StormTooltipHelper.SetTip(_padTile, LocalizationService.T("PauseTilePadTitle"));
        StormTooltipHelper.SetTip(_screenTile, LocalizationService.T("PauseTileScreenTitle"));
        StormTooltipHelper.SetTip(_ffTile, LocalizationService.T("PauseTileFfTitle"));
        StormTooltipHelper.SetTip(_aiTile, $"{LocalizationService.T("PauseTileAiTitle")} - {LocalizationService.T("PauseTileAiSub")}");
        StormTooltipHelper.SetTip(_cheatsTile, LocalizationService.T("PauseTileCheatsTitle"));
        StormTooltipHelper.SetTip(_raTile, LocalizationService.T("PauseTileRaTitle"));
        StormTooltipHelper.SetTip(_settingsTile, $"{LocalizationService.T("PauseTileSettingsTitle")} - {LocalizationService.T("PauseTileSettingsSub")}");
        StormTooltipHelper.SetTip(_rewindBtn, LocalizationService.T("PauseRewindBtn"));
        StormTooltipHelper.SetTip(_resetBtn, LocalizationService.T("PauseReset"));
        StormTooltipHelper.SetTip(_exitBtn, LocalizationService.T("ConfirmExitDesc"));

        RefreshState();
    }

    public void RefreshState()
    {
        var st = StormSaturnUiState.Instance;
        var emu = st.Emulator;
        var s = st.Settings;
        var m = st.LastMetrics;
        bool hc = emu.IsHardcoreMode;

        // Telemetry pills
        _telemetryWrap.Children.Clear();
        double targetFps = m.TargetFps > 1f ? m.TargetFps : (emu.TargetFps > 1f ? emu.TargetFps : SaturnEmulatorSession.NominalSaturnFps);
        double fps = emu.MeasuredFps > 1.0 ? emu.MeasuredFps : (m.MeasuredFps > 1.0 ? m.MeasuredFps : targetFps * emu.SpeedMultiplier);
        int speedPct = (int)Math.Round(fps / Math.Max(1.0, targetFps) * 100.0);
        string renderer = s.RendererBackend == SaturnRendererBackend.OpenGL ? "OpenGL" : "Vulkan";
        string coreName = string.IsNullOrWhiteSpace(emu.ActiveCoreName) ? "STORM CORE" : emu.ActiveCoreName;
        int discIdx = emu.DiscIndex + 1;
        int discTotal = Math.Max(1, emu.DiscCount);

        void AddPill(string text, string bgHex, string fgHex)
        {
            _telemetryWrap.Children.Add(new Border
            {
                Margin = new Thickness(0, 0, 5, 3),
                Padding = new Thickness(7, 2.5),
                CornerRadius = new CornerRadius(5),
                Background = new SolidColorBrush(Color.Parse(bgHex)),
                Child = new TextBlock
                {
                    Text = text,
                    FontSize = 10,
                    FontWeight = FontWeight.Bold,
                    Foreground = new SolidColorBrush(Color.Parse(fgHex))
                }
            });
        }

        AddPill($"{fps:0.#} FPS | {speedPct}%", "#1E293B", "#38BDF8");
        AddPill(coreName, "#1E293B", "#E2E8F0");
        AddPill($"{renderer} {s.ResolutionScale}x", "#1E293B", "#A7F3D0");
        AddPill(LocalizationService.F("PauseDiscPillFmt", discIdx, discTotal), "#164E63", "#67E8F9");
        AddPill(hc ? "RA HARDCORE" : "RA SOFTCORE", hc ? "#451A03" : "#1E3A8A", hc ? "#FACC15" : "#93C5FD");

        // Hardcore state on Quick Load & Rewind
        foreach (var entry in _slotCards)
        {
            entry.LoadBtn.IsEnabled = !hc;
            entry.LoadBtn.Opacity = hc ? 0.42 : 1.0;
        }
        _rewindBtn.Opacity = hc ? 0.42 : 1.0;

        // Dynamic subtitles for Saturn action tiles
        _discSub.Text = LocalizationService.F("DiscActiveFmt", discIdx, discTotal);

        string padModeName = s.PadTypeP1 == SaturnPadType.Analog3D
            ? LocalizationService.T("Pad3dAnalog")
            : LocalizationService.T("Pad6Btn");
        _padSub.Text = padModeName;

        string d3dText = s.Depth3DMode == Saturn3DMode.Off
            ? LocalizationService.T("Hud3dOff")
            : $"3D {s.Depth3DStrength}%";
        SaturnScaleMode effScale = st.SelectedGame?.OverrideScaleMode ?? s.ScaleMode;
        string scaleText = effScale switch
        {
            SaturnScaleMode.IntegerPixelPerfect => LocalizationService.T("ScaleInteger"),
            SaturnScaleMode.StretchFill => LocalizationService.T("ScaleStretch"),
            SaturnScaleMode.Widescreen169 => LocalizationService.T("ScaleWide"),
            _ => LocalizationService.T("ScaleFit")
        };
        _screenSub.Text = $"{scaleText} | {d3dText}";

        float effFfMult = Math.Clamp(st.SelectedGame?.OverrideFastForwardMultiplier ?? s.FastForwardMultiplier, 1f, 8f);
        _ffSub.Text = emu.IsFastForward
            ? LocalizationService.F("PauseTileFfActiveFmt", emu.SpeedMultiplier)
            : LocalizationService.F("PauseTileFfIdleFmt", effFfMult);

        _cheatsSub.Text = hc
            ? LocalizationService.T("PauseTileCheatsHcSub")
            : LocalizationService.T("PauseTileCheatsSub");

        _raSub.Text = hc
            ? LocalizationService.T("PauseRaHardcore")
            : LocalizationService.T("PauseRaCasual");

        StormTooltipHelper.SetTip(_discTile, $"{_discTitle.Text}: {_discSub.Text}");
        StormTooltipHelper.SetTip(_padTile, $"{_padTitle.Text}: {_padSub.Text}");
        StormTooltipHelper.SetTip(_screenTile, $"{_screenTitle.Text}: {_screenSub.Text}");
        StormTooltipHelper.SetTip(_ffTile, $"{_ffTitle.Text}: {_ffSub.Text}");
        StormTooltipHelper.SetTip(_cheatsTile, $"{_cheatsTitle.Text}: {_cheatsSub.Text}");
        StormTooltipHelper.SetTip(_raTile, $"{_raTitle.Text}: {_raSub.Text}");
        StormTooltipHelper.SetTip(_rewindBtn, hc ? LocalizationService.T("PauseRewindHardcoreBlocked") : LocalizationService.T("PauseRewindBtn"));
    }

    private void ApplyThemeColors()
    {
        _titleBlock.Foreground = StormThemeBrushes.Accent;
        _subBlock.Foreground = StormThemeBrushes.SecondaryText;
        _divider.Background = StormThemeBrushes.SubtleBorder;
        _slotsHeaderLabel.Foreground = StormThemeBrushes.BodyText;
        _allSlotsLinkLabel.Foreground = StormThemeBrushes.Accent;
        _allSlotsLinkBtn.Background = StormThemeBrushes.RowSurface;
        _allSlotsLinkBtn.BorderBrush = StormThemeBrushes.SubtleBorder;

        foreach (var entry in _slotCards)
        {
            entry.Card.Background = StormThemeBrushes.RowSurface;
            entry.Card.BorderBrush = StormThemeBrushes.SubtleBorder;
            entry.SlotTitle.Foreground = StormThemeBrushes.PrimaryText;
            entry.SaveLbl.Foreground = StormThemeBrushes.PrimaryText;
            entry.LoadLbl.Foreground = StormThemeBrushes.PrimaryText;
        }

        foreach (var tile in _actionTiles)
        {
            tile.Background = StormThemeBrushes.RowSurface;
            tile.BorderBrush = StormThemeBrushes.SubtleBorder;
        }

        _discTitle.Foreground = StormThemeBrushes.PrimaryText;
        _discSub.Foreground = StormThemeBrushes.SecondaryText;
        _padTitle.Foreground = StormThemeBrushes.PrimaryText;
        _padSub.Foreground = StormThemeBrushes.SecondaryText;
        _screenTitle.Foreground = StormThemeBrushes.PrimaryText;
        _screenSub.Foreground = StormThemeBrushes.SecondaryText;
        _ffTitle.Foreground = StormThemeBrushes.PrimaryText;
        _ffSub.Foreground = StormThemeBrushes.SecondaryText;
        _aiTitle.Foreground = StormThemeBrushes.PrimaryText;
        _aiSub.Foreground = StormThemeBrushes.SecondaryText;
        _cheatsTitle.Foreground = StormThemeBrushes.PrimaryText;
        _cheatsSub.Foreground = StormThemeBrushes.SecondaryText;
        _raTitle.Foreground = StormThemeBrushes.PrimaryText;
        _raSub.Foreground = StormThemeBrushes.SecondaryText;
        _settingsTitle.Foreground = StormThemeBrushes.PrimaryText;
        _settingsSub.Foreground = StormThemeBrushes.SecondaryText;
    }

    private static (Button Btn, TextBlock Label) CreateMiniSlotButton(Color accent, Action onClick, string? tooltip = null)
    {
        var lbl = new TextBlock
        {
            FontSize = 9,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.PrimaryText,
            TextAlignment = TextAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center
        };
        var btn = new Button
        {
            Height = 25,
            Padding = new Thickness(3, 1),
            Background = new SolidColorBrush(Color.FromArgb(45, accent.R, accent.G, accent.B)),
            BorderBrush = new SolidColorBrush(Color.FromArgb(120, accent.R, accent.G, accent.B)),
            BorderThickness = new Thickness(1),
            CornerRadius = new CornerRadius(5),
            Cursor = new Cursor(StandardCursorType.Hand),
            HorizontalAlignment = HorizontalAlignment.Stretch,
            HorizontalContentAlignment = HorizontalAlignment.Center,
            VerticalContentAlignment = VerticalAlignment.Center,
            Content = lbl
        };
        StormTooltipHelper.SetTip(btn, tooltip);
        btn.Click += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            onClick();
        };
        return (btn, lbl);
    }

    private (Border Tile, TextBlock Title, TextBlock Sub) CreateActionTile(AuroraIconKind icon, Action onClick, string? tooltip = null)
    {
        var border = new Border
        {
            Margin = new Thickness(4),
            Padding = new Thickness(8, 6),
            CornerRadius = new CornerRadius(8),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = StormThemeBrushes.SubtleBorder,
            BorderThickness = new Thickness(1),
            Cursor = new Cursor(StandardCursorType.Hand)
        };
        StormTooltipHelper.SetTip(border, tooltip);

        var row = new Grid { ColumnDefinitions = new ColumnDefinitions("Auto,*") };
        row.Children.Add(new AuroraVectorIcon
        {
            Kind = icon,
            Size = 18,
            VerticalAlignment = VerticalAlignment.Center,
            Margin = new Thickness(0, 0, 8, 0)
        });

        var titleTb = new TextBlock
        {
            FontSize = 11,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.PrimaryText,
            TextWrapping = TextWrapping.Wrap
        };
        var subTb = new TextBlock
        {
            FontSize = 9.5,
            Foreground = StormThemeBrushes.SecondaryText,
            TextWrapping = TextWrapping.Wrap
        };
        var textStack = new StackPanel
        {
            VerticalAlignment = VerticalAlignment.Center,
            Children = { titleTb, subTb }
        };
        row.Children.Add(textStack);
        Grid.SetColumn(textStack, 1);

        border.Child = row;
        border.PointerPressed += (_, _) =>
        {
            AuroraTactileFeedbackService.Instance.PlayClick();
            onClick();
        };
        _actionTiles.Add(border);
        return (border, titleTb, subTb);
    }
}
