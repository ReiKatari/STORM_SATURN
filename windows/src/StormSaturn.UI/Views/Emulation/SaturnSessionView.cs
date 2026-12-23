// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Controls.Primitives;
using Avalonia.Input;
using Avalonia.Interactivity;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Threading;
using Storm.AuroraFluid.Kit.Controls;
using Storm.AuroraFluid.Kit.Icons;
using Storm.AuroraFluid.Kit.Services;
using StormSaturn.Core.Configuration;
using StormSaturn.Core.Engine;
using StormSaturn.Core.Localization;
using StormSaturn.Core.Native;
using StormSaturn.Core.Paths;
using StormSaturn.Core.Subsystems;
using StormSaturn.UI.Common;

namespace StormSaturn.UI.Views.Emulation;

/// <summary>
/// Sega Saturn emulation viewport with 3D Console Skins, optional 6-btn/3D Pad touch overlay,
/// SkiaSharp SkSL filters + 3D Depth slider, 11-slot Save State carousel, Multi-Disc Swapper,
/// RAM Cheat Finder, Pause overlay, and RetroAchievements HUD toasts.
/// </summary>
public sealed class SaturnSessionView : Grid
{
    private readonly Border _hudBar;
    private readonly TextBlock _statsText;
    private readonly TextBlock _ffText;
    private readonly TextBlock _skinLabel;
    private readonly TextBlock _depthLabel;
    private readonly TextBlock _touchLabel;
    private readonly TextBlock _rwLabel;
    private readonly TextBlock _discLabel;
    private readonly TextBlock _cheatsLabel;
    private readonly TextBlock _slotsLabel;
    private readonly TextBlock _ldLabel;
    private readonly TextBlock _shotLabel;
    private readonly TextBlock _fsLabel;
    private readonly TextBlock _pauseLabel;
    private readonly TextBlock _stopLabel;
    private readonly Button _rwBtn;
    private readonly Button _ffBtn;
    private readonly Button _ldBtn;
    private readonly Button _discBtn;
    private SpeedHotkeyGestureController? _rwGesture;
    private SpeedHotkeyGestureController? _ffGesture;
    private Button? _slowdownPillBtn;
    private readonly List<(float Mult, Button Btn, TextBlock Label)> _speedPills = [];
    private readonly Grid _stageHost;
    private readonly SaturnSkinCanvasControl _skinCanvas;
    private readonly SkiaSaturnViewportControl _viewport;
    private readonly SaturnTouchOverlayControl _touchOverlay;
    private readonly SaturnPauseOverlay _pauseOverlay;
    private readonly Border _subModalBackdrop;
    private readonly ContentControl _subModalContent;
    private readonly DispatcherTimer _uiTimer;

    private readonly Border _raBannerCard;
    private readonly TextBlock _raBannerTitle;
    private readonly TextBlock _raBannerSub;
    private readonly DispatcherTimer _raBannerTimer;

    private readonly Border _raToastCard;
    private readonly TextBlock _raToastBadge;
    private readonly TextBlock _raToastTitle;
    private readonly TextBlock _raToastDesc;
    private readonly DispatcherTimer _raToastTimer;

    private readonly Border _raChallengePill;
    private readonly TextBlock _raChallengeText;
    private readonly Border _raMeasuredPill;
    private readonly TextBlock _raMeasuredText;
    private readonly DispatcherTimer _raMeasuredTimer;
    private readonly Border _raLeaderboardPill;
    private readonly TextBlock _raLeaderboardText;
    private readonly DispatcherTimer _raLeaderboardTimer;

    private int _srcW = 320;
    private int _srcH = 224;
    private float _aspect = 4f / 3f;
    private uint _keyboardMask;
    private uint _touchMask;
    private int _activeSlot = 1;
    private bool _fgLoopActive;
    private bool _fgLoopScheduled;
    private bool _ffKeyDown;
    private bool _pauseKeyDown;
    private bool _lastGpConnected;

    public SaturnSessionView()
    {
        Background = Brushes.Black;
        Focusable = true;
        RowDefinitions = new RowDefinitions("Auto,*");

        // Top HUD Bar
        _hudBar = new Border
        {
            MinHeight = 38,
            Background = new SolidColorBrush(Color.FromArgb(232, 12, 16, 28)),
            BorderBrush = new SolidColorBrush(Color.FromArgb(55, 255, 255, 255)),
            BorderThickness = new Thickness(0, 0, 0, 1),
            Padding = new Thickness(10, 4)
        };
        var hudGrid = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto"), ColumnSpacing = 10 };
        var actionsWrap = new WrapPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center };

        var skinBtn = CreateHudPill(AuroraIconKind.ShaderPrism, LocalizationService.T("HudNoShell"), Color.Parse("#6366F1"), CycleSkin);
        _skinLabel = skinBtn.Label;
        actionsWrap.Children.Add(skinBtn.Btn);

        var touchPair = CreateHudPill(AuroraIconKind.GamepadController, LocalizationService.T("HudTouchPad"), Color.Parse("#8B5CF6"), ToggleTouchOverlay);
        _touchLabel = touchPair.Label;
        actionsWrap.Children.Add(touchPair.Btn);

        var rwBtn = CreateHudPill(AuroraIconKind.RewindVortex, FormatRewindLabel(), Color.Parse("#38BDF8"), null);
        _rwBtn = rwBtn.Btn;
        _rwLabel = rwBtn.Label;
        _rwGesture = AttachSpeedHotkeyGestures(
            button: _rwBtn,
            isCurrentlyActive: () => StormSaturnUiState.Instance.Emulator.IsRewindActive,
            onSetActive: SetRewindActiveFromHotkey,
            onOpenSpeedWheel: () => OpenSpeedRadialWheel(isRewind: true));
        actionsWrap.Children.Add(rwBtn.Btn);

        var ffPair = CreateHudPill(AuroraIconKind.FastForwardBolt, $"{LocalizationService.T("HudFfPrefix")} (1x)", Color.Parse("#F59E0B"), null);
        _ffBtn = ffPair.Btn;
        _ffText = ffPair.Label;
        _ffGesture = AttachSpeedHotkeyGestures(
            button: _ffBtn,
            isCurrentlyActive: () => StormSaturnUiState.Instance.Emulator.IsEffectiveFastForward,
            onSetActive: SetFastForwardActiveFromHotkey,
            onOpenSpeedWheel: () => OpenSpeedRadialWheel(isRewind: false));
        actionsWrap.Children.Add(ffPair.Btn);

        actionsWrap.Children.Add(BuildSpeedControlGroup());

        var depthPair = CreateHudPill(AuroraIconKind.Depth3dMode, LocalizationService.T("Hud3dOff"), Color.Parse("#06B6D4"), Open3DDepthQuickModal);
        _depthLabel = depthPair.Label;
        actionsWrap.Children.Add(depthPair.Btn);

        var discPair = CreateHudPill(AuroraIconKind.ResetCycle, LocalizationService.T("HudSwapDisc"), Color.Parse("#A855F7"), OpenDiscSwapperModal);
        _discBtn = discPair.Btn;
        _discLabel = discPair.Label;
        actionsWrap.Children.Add(discPair.Btn);

        var cheatsPair = CreateHudPill(AuroraIconKind.CheatMatrix, LocalizationService.T("HudCheatsRam"), Color.Parse("#EC4899"), OpenCheatsModal);
        _cheatsLabel = cheatsPair.Label;
        actionsWrap.Children.Add(cheatsPair.Btn);

        var slotsPair = CreateHudPill(AuroraIconKind.SaveSlotRibbon, LocalizationService.T("HudSlots11"), Color.Parse("#10B981"), OpenSaveSlotsModal);
        _slotsLabel = slotsPair.Label;
        actionsWrap.Children.Add(slotsPair.Btn);

        var ldPair = CreateHudPill(AuroraIconKind.LoadSlotArrow, LocalizationService.T("HudLoadF7"), Color.Parse("#38BDF8"), () => PerformQuickLoad(_activeSlot));
        _ldBtn = ldPair.Btn;
        _ldLabel = ldPair.Label;
        actionsWrap.Children.Add(ldPair.Btn);

        var shotPair = CreateHudPill(AuroraIconKind.ScreenshotCamera, LocalizationService.T("HudShotF12"), Color.Parse("#14B8A6"), TakeScreenshot);
        _shotLabel = shotPair.Label;
        actionsWrap.Children.Add(shotPair.Btn);

        var fsPair = CreateHudPill(AuroraIconKind.FullScreenExpand, LocalizationService.T("HudFullscreen"), Color.Parse("#0EA5E9"), () => StormSaturnUiState.Instance.RequestToggleFullscreen());
        _fsLabel = fsPair.Label;
        actionsWrap.Children.Add(fsPair.Btn);

        var pausePair = CreateHudPill(AuroraIconKind.PauseTwin, LocalizationService.T("HudPauseEsc"), Color.Parse("#F59E0B"), () => SetPauseOverlay(true));
        _pauseLabel = pausePair.Label;
        actionsWrap.Children.Add(pausePair.Btn);

        var stopPair = CreateHudPill(AuroraIconKind.StopOctagon, LocalizationService.T("HudStop"), Color.Parse("#EF4444"), () => StormSaturnUiState.Instance.StopEmulation());
        _stopLabel = stopPair.Label;
        actionsWrap.Children.Add(stopPair.Btn);

        hudGrid.Children.Add(actionsWrap);
        _statsText = new TextBlock
        {
            Text = "59.9 FPS",
            FontSize = 11,
            FontWeight = FontWeight.SemiBold,
            Foreground = new SolidColorBrush(Color.Parse("#CBD5E1")),
            HorizontalAlignment = HorizontalAlignment.Right,
            VerticalAlignment = VerticalAlignment.Center
        };
        hudGrid.Children.Add(_statsText);
        Grid.SetColumn(_statsText, 1);
        _hudBar.Child = hudGrid;
        Children.Add(_hudBar);

        // Stage Viewport
        _stageHost = new Grid { ClipToBounds = true, Background = new SolidColorBrush(Color.Parse("#06080F")) };
        _skinCanvas = new SaturnSkinCanvasControl { IsHitTestVisible = false };
        _viewport = new SkiaSaturnViewportControl
        {
            HorizontalAlignment = HorizontalAlignment.Left,
            VerticalAlignment = VerticalAlignment.Top,
            IsHitTestVisible = false
        };
        _touchOverlay = new SaturnTouchOverlayControl();
        _touchOverlay.PointerMaskChanged += mask =>
        {
            _touchMask = mask;
            PushMasks();
        };
        _touchOverlay.TouchAnalogChanged += (ax, ay) => StormSaturnUiState.Instance.Emulator.SetTouchAnalog(ax, ay);

        _stageHost.PointerMoved += (_, e) =>
        {
            if (StormSaturnUiState.Instance.Settings.Depth3DMode == Saturn3DMode.GyroParallax && _stageHost.Bounds.Width > 0 && _stageHost.Bounds.Height > 0)
            {
                var p = e.GetPosition(_stageHost);
                float nx = (float)((p.X / _stageHost.Bounds.Width) * 2.0 - 1.0);
                float ny = (float)((p.Y / _stageHost.Bounds.Height) * 2.0 - 1.0);
                _viewport.SetMouseParallax(nx, ny);
            }
        };

        _stageHost.Children.Add(_skinCanvas);
        _stageHost.Children.Add(_viewport);
        _stageHost.Children.Add(_touchOverlay);

        // RetroAchievements HUD Layer
        var raHudLayer = new Grid { IsHitTestVisible = false, Margin = new Thickness(14) };
        _raBannerTitle = new TextBlock { FontSize = 13, FontWeight = FontWeight.Black, Foreground = Brushes.White, HorizontalAlignment = HorizontalAlignment.Center };
        _raBannerSub = new TextBlock { FontSize = 11.5, FontWeight = FontWeight.SemiBold, Foreground = new SolidColorBrush(Color.Parse("#E2E8F0")), HorizontalAlignment = HorizontalAlignment.Center };
        _raBannerCard = new Border
        {
            IsVisible = false,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Top,
            Padding = new Thickness(18, 9),
            CornerRadius = new CornerRadius(12),
            Background = new SolidColorBrush(Color.FromArgb(232, 11, 15, 25)),
            BorderThickness = new Thickness(1.5),
            Child = new StackPanel { Spacing = 2, Children = { _raBannerTitle, _raBannerSub } }
        };
        raHudLayer.Children.Add(_raBannerCard);

        _raToastBadge = new TextBlock { FontSize = 10, FontWeight = FontWeight.Black };
        _raToastTitle = new TextBlock { FontSize = 12.5, FontWeight = FontWeight.Bold, Foreground = Brushes.White, TextWrapping = TextWrapping.Wrap };
        _raToastDesc = new TextBlock { FontSize = 11, Foreground = new SolidColorBrush(Color.Parse("#CBD5E1")), TextWrapping = TextWrapping.Wrap };
        _raToastCard = new Border
        {
            IsVisible = false,
            MaxWidth = 340,
            HorizontalAlignment = HorizontalAlignment.Right,
            VerticalAlignment = VerticalAlignment.Top,
            Padding = new Thickness(14, 10),
            CornerRadius = new CornerRadius(12),
            Background = new SolidColorBrush(Color.FromArgb(238, 15, 23, 42)),
            BorderBrush = new SolidColorBrush(Color.Parse("#FACC15")),
            BorderThickness = new Thickness(1.5),
            Child = new StackPanel
            {
                Spacing = 3,
                Children =
                {
                    new StackPanel
                    {
                        Orientation = Orientation.Horizontal,
                        Spacing = 6,
                        Children =
                        {
                            new AuroraVectorIcon { Kind = AuroraIconKind.TrophyCrown, Size = 15, VerticalAlignment = VerticalAlignment.Center },
                            _raToastBadge
                        }
                    },
                    _raToastTitle,
                    _raToastDesc
                }
            }
        };
        raHudLayer.Children.Add(_raToastCard);

        var bottomStatus = new StackPanel { Spacing = 6, HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Bottom };
        _raChallengeText = new TextBlock { FontSize = 11, FontWeight = FontWeight.Bold, Foreground = new SolidColorBrush(Color.Parse("#FDE047")) };
        _raChallengePill = new Border { IsVisible = false, Padding = new Thickness(10, 5), CornerRadius = new CornerRadius(8), Background = new SolidColorBrush(Color.FromArgb(220, 30, 27, 15)), BorderBrush = new SolidColorBrush(Color.Parse("#FACC15")), BorderThickness = new Thickness(1), Child = _raChallengeText };
        _raMeasuredText = new TextBlock { FontSize = 11, FontWeight = FontWeight.SemiBold, Foreground = new SolidColorBrush(Color.Parse("#BAE6FD")) };
        _raMeasuredPill = new Border { IsVisible = false, Padding = new Thickness(10, 5), CornerRadius = new CornerRadius(8), Background = new SolidColorBrush(Color.FromArgb(220, 12, 24, 38)), BorderBrush = new SolidColorBrush(Color.Parse("#38BDF8")), BorderThickness = new Thickness(1), Child = _raMeasuredText };
        _raLeaderboardText = new TextBlock { FontSize = 11, FontWeight = FontWeight.SemiBold, Foreground = new SolidColorBrush(Color.Parse("#DDD6FE")) };
        _raLeaderboardPill = new Border { IsVisible = false, Padding = new Thickness(10, 5), CornerRadius = new CornerRadius(8), Background = new SolidColorBrush(Color.FromArgb(220, 24, 16, 42)), BorderBrush = new SolidColorBrush(Color.Parse("#A855F7")), BorderThickness = new Thickness(1), Child = _raLeaderboardText };
        bottomStatus.Children.Add(_raChallengePill);
        bottomStatus.Children.Add(_raMeasuredPill);
        bottomStatus.Children.Add(_raLeaderboardPill);
        raHudLayer.Children.Add(bottomStatus);
        _stageHost.Children.Add(raHudLayer);

        _raBannerTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(4) };
        _raBannerTimer.Tick += (_, _) => { _raBannerTimer.Stop(); _raBannerCard.IsVisible = false; };
        _raToastTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(4.5) };
        _raToastTimer.Tick += (_, _) => { _raToastTimer.Stop(); _raToastCard.IsVisible = false; };
        _raMeasuredTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(4) };
        _raMeasuredTimer.Tick += (_, _) => { _raMeasuredTimer.Stop(); _raMeasuredPill.IsVisible = false; };
        _raLeaderboardTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(4) };
        _raLeaderboardTimer.Tick += (_, _) => { _raLeaderboardTimer.Stop(); _raLeaderboardPill.IsVisible = false; };

        _stageHost.PropertyChanged += (_, ch) => { if (ch.Property == BoundsProperty) InvalidateStageLayout(); };
        Children.Add(_stageHost);
        Grid.SetRow(_stageHost, 1);

        // Pause Overlay
        _pauseOverlay = new SaturnPauseOverlay();
        WirePauseOverlayEvents();
        Children.Add(_pauseOverlay);
        Grid.SetRowSpan(_pauseOverlay, 2);

        // In-Emulation Sub-Modal Backdrop (11-Slot Carousel, Multi-Disc Swapper, Cheats/RAM Finder, 3D Depth)
        _subModalContent = new ContentControl { HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
        var subModalScroll = new ScrollViewer
        {
            VerticalScrollBarVisibility = ScrollBarVisibility.Auto,
            HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled,
            Padding = new Thickness(16),
            Content = _subModalContent
        };
        _subModalBackdrop = new Border
        {
            IsVisible = false,
            IsHitTestVisible = false,
            Background = new SolidColorBrush(Color.FromArgb(175, 4, 6, 12)),
            Child = subModalScroll
        };
        _subModalBackdrop.PointerPressed += (_, e) =>
        {
            if (ReferenceEquals(e.Source, _subModalBackdrop) || ReferenceEquals(e.Source, subModalScroll)) CloseSubModal();
        };
        Children.Add(_subModalBackdrop);
        Grid.SetRowSpan(_subModalBackdrop, 2);

        _uiTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(16) };
        _uiTimer.Tick += OnUiTick;

        StormSaturnUiState.Instance.EmulationStarted += OnEmulationStarted;
        StormSaturnUiState.Instance.EmulationStopped += OnEmulationStopped;
        StormSaturnUiState.Instance.SkinOrOverlayChanged += () => Dispatcher.UIThread.Post(() =>
        {
            UpdateHardcoreButtons();
            InvalidateStageLayout();
            EnsureFrameGenLoop();
        });
        StormSaturnUiState.Instance.FullscreenChanged += fs =>
        {
            _hudBar.IsVisible = !fs;
            InvalidateStageLayout();
        };

        var emu = StormSaturnUiState.Instance.Emulator;
        emu.RaSessionActivated += (session, hc) => Dispatcher.UIThread.Post(() => { UpdateHardcoreButtons(); ShowStartupBanner(session, hc); });
        emu.RaAchievementUnlocked += (ach, hc) => Dispatcher.UIThread.Post(() => ShowUnlockToast(ach, hc));
        emu.RaChallengePrimedChanged += (_, title, primed) => Dispatcher.UIThread.Post(() => UpdateChallengePill(title, primed));
        emu.RaMeasuredProgressUpdated += (_, title, val, target, fmt) => Dispatcher.UIThread.Post(() => ShowMeasuredPill(title, val, target, fmt));
        emu.RaLeaderboardUpdated += (_, title, score, fmt, type) => Dispatcher.UIThread.Post(() => UpdateLeaderboardPill(title, score, fmt, type));
        emu.XInputHotkeyTriggered += action => Dispatcher.UIThread.Post(() => HandleXInputHotkeyAction(action));

        KeyDown += OnViewKeyDown;
        KeyUp += OnViewKeyUp;
        LostFocus += (_, _) => { _keyboardMask = 0; _touchMask = 0; PushMasks(); StormSaturnUiState.Instance.Emulator.SetKeyboardRewindHeld(false); };
        LocalizationService.LanguageChanged += _ => Dispatcher.UIThread.Post(ApplyLocalization);
    }

    private void ApplyLocalization()
    {
        _touchLabel.Text = LocalizationService.T("HudTouchPad");
        _rwLabel.Text = FormatRewindLabel();
        _discLabel.Text = LocalizationService.T("HudSwapDisc");
        _cheatsLabel.Text = LocalizationService.T("HudCheatsRam");
        _slotsLabel.Text = LocalizationService.T("HudSlots11");
        _ldLabel.Text = LocalizationService.T("HudLoadF7");
        _shotLabel.Text = LocalizationService.T("HudShotF12");
        _fsLabel.Text = LocalizationService.T("HudFullscreen");
        _pauseLabel.Text = LocalizationService.T("HudPauseEsc");
        _stopLabel.Text = LocalizationService.T("HudStop");
        if (_slowdownPillBtn != null) ToolTip.SetTip(_slowdownPillBtn, LocalizationService.T("HudSlowdownTip"));
        _pauseOverlay.ApplyLocalization();

        var emu = StormSaturnUiState.Instance.Emulator;
        _ffText.Text = emu.SpeedMultiplier > 1.01f
            ? $"{LocalizationService.T("HudFfPrefix")} ({emu.SpeedMultiplier:0.#}x)"
            : $"{LocalizationService.T("HudFfPrefix")} (1x)";
        UpdateHardcoreButtons();
        InvalidateStageLayout();
    }

    private void OnEmulationStarted(SaturnGameRecord game)
    {
        _pauseOverlay.IsVisible = false;
        CloseSubModal();
        _keyboardMask = 0;
        _touchMask = 0;
        _ffText.Text = $"{LocalizationService.T("HudFfPrefix")} (1x)";
        _discBtn.IsVisible = StormSaturnUiState.Instance.Emulator.DiscCount > 1 || game.IsMultiDisc;
        _raBannerCard.IsVisible = false;
        _raToastCard.IsVisible = false;
        _raChallengePill.IsVisible = false;
        _raMeasuredPill.IsVisible = false;
        _raLeaderboardPill.IsVisible = false;
        UpdateHardcoreButtons();
        UpdateSpeedControlVisuals();
        InvalidateStageLayout();
        if (!_uiTimer.IsEnabled) _uiTimer.Start();
        EnsureFrameGenLoop();
        Focus();
    }

    private void OnEmulationStopped()
    {
        _fgLoopActive = false;
        _fgLoopScheduled = false;
        _rwGesture?.OnCancel();
        _ffGesture?.OnCancel();
        _uiTimer.Stop();
        _viewport.ResetHistory();
        _raBannerTimer.Stop();
        _raToastTimer.Stop();
        _raMeasuredTimer.Stop();
        _raLeaderboardTimer.Stop();
        _pauseOverlay.IsVisible = false;
        CloseSubModal();
    }

    private void UpdateHardcoreButtons()
    {
        bool hc = StormSaturnUiState.Instance.Emulator.IsHardcoreMode;
        _rwBtn.IsEnabled = !hc;
        _rwBtn.Opacity = hc ? 0.42 : 1.0;
        _ldBtn.IsEnabled = !hc;
        _ldBtn.Opacity = hc ? 0.42 : 1.0;
        _pauseOverlay.RefreshState();
        UpdateSpeedControlVisuals();
    }

    private Border BuildSpeedControlGroup()
    {
        var row = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 3, VerticalAlignment = VerticalAlignment.Center };
        row.Children.Add(new AuroraVectorIcon { Kind = AuroraIconKind.SpeedGauge, Size = 13, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(0, 0, 3, 0) });

        float[] speeds = [0.5f, 1.0f, 2.0f, 4.0f];
        string[] labels = ["0.5x", "1x", "2x", "4x"];
        for (int i = 0; i < speeds.Length; i++)
        {
            float mult = speeds[i];
            var lbl = new TextBlock { Text = labels[i], FontSize = 10.5, FontWeight = FontWeight.Bold, Foreground = Brushes.White, VerticalAlignment = VerticalAlignment.Center };
            var btn = new Button
            {
                Height = 22,
                Padding = new Thickness(6, 0),
                CornerRadius = new CornerRadius(5),
                BorderThickness = new Thickness(1),
                Cursor = new Cursor(StandardCursorType.Hand),
                Content = lbl
            };
            if (mult < 1.0f)
            {
                _slowdownPillBtn = btn;
                ToolTip.SetTip(btn, LocalizationService.T("HudSlowdownTip"));
            }
            btn.Click += (_, _) =>
            {
                AuroraTactileFeedbackService.Instance.PlayClick();
                SelectSpeedMultiplier(mult);
            };
            row.Children.Add(btn);
            _speedPills.Add((mult, btn, lbl));
        }

        UpdateSpeedControlVisuals();
        return new Border
        {
            Height = 28,
            Margin = new Thickness(0, 0, 6, 0),
            Padding = new Thickness(7, 0),
            CornerRadius = new CornerRadius(7),
            Background = new SolidColorBrush(Color.FromArgb(46, 16, 185, 129)),
            BorderBrush = new SolidColorBrush(Color.FromArgb(145, 16, 185, 129)),
            BorderThickness = new Thickness(1),
            Child = row
        };
    }

    private void SelectSpeedMultiplier(float mult)
    {
        var emu = StormSaturnUiState.Instance.Emulator;
        if (mult < 1.0f && emu.IsHardcoreMode)
        {
            ShowHardcoreSlowdownBlockedNotice();
            UpdateSpeedControlVisuals();
            return;
        }

        if (!emu.SetSpeedMultiplier(mult))
        {
            ShowHardcoreSlowdownBlockedNotice();
        }
        _ffText.Text = emu.SpeedMultiplier > 1.01f
            ? $"{LocalizationService.T("HudFfPrefix")} ({emu.SpeedMultiplier:0.#}x)"
            : $"{LocalizationService.T("HudFfPrefix")} (1x)";
        UpdateSpeedControlVisuals();
    }

    private void ShowHardcoreSlowdownBlockedNotice()
    {
        string msg = LocalizationService.T("HudHcSlowdownDesc");
        StormSaturnUiState.Instance.NotifyStatus(msg);
        Color hcAmber = Color.Parse("#FACC15");
        _raToastCard.BorderBrush = new SolidColorBrush(hcAmber);
        _raToastBadge.Foreground = new SolidColorBrush(hcAmber);
        _raToastBadge.Text = LocalizationService.T("HudHcGuardBadge");
        _raToastTitle.Text = LocalizationService.T("HudHcSlowdownTitle");
        _raToastDesc.Text = msg;
        _raToastCard.IsVisible = true;
        _raToastTimer.Stop();
        _raToastTimer.Start();
    }

    private void UpdateSpeedControlVisuals()
    {
        var emu = StormSaturnUiState.Instance.Emulator;
        bool hc = emu.IsHardcoreMode;
        float cur = emu.SpeedMultiplier;
        foreach (var (mult, btn, lbl) in _speedPills)
        {
            bool active = Math.Abs(cur - mult) < 0.05f;
            bool blocked = hc && mult < 1.0f;
            btn.Opacity = blocked ? 0.42 : 1.0;
            btn.Background = active
                ? new SolidColorBrush(Color.FromArgb(185, 16, 185, 129))
                : new SolidColorBrush(Color.FromArgb(30, 255, 255, 255));
            btn.BorderBrush = active
                ? new SolidColorBrush(Color.Parse("#34D399"))
                : new SolidColorBrush(Color.FromArgb(55, 255, 255, 255));
            lbl.Foreground = blocked ? new SolidColorBrush(Color.Parse("#94A3B8")) : Brushes.White;
        }
        bool rwActive = emu.IsRewindActive;
        _rwBtn.Background = new SolidColorBrush(rwActive ? Color.FromArgb(165, 56, 189, 248) : Color.FromArgb(46, 56, 189, 248));
        _rwBtn.BorderBrush = new SolidColorBrush(rwActive ? Color.Parse("#38BDF8") : Color.FromArgb(145, 56, 189, 248));

        bool ffActive = emu.IsEffectiveFastForward;
        _ffBtn.Background = new SolidColorBrush(ffActive ? Color.FromArgb(165, 245, 158, 11) : Color.FromArgb(46, 245, 158, 11));
        _ffBtn.BorderBrush = new SolidColorBrush(ffActive ? Color.Parse("#F59E0B") : Color.FromArgb(145, 245, 158, 11));
    }

    public void SetupVerifyUiPreview()
    {
        _pauseOverlay.IsVisible = false;
        CloseSubModal();
        var s = StormSaturnUiState.Instance.Settings;
        s.SetConsoleSkinAcrossProfiles(SaturnConsoleSkin.NightsIntoDreams, StormSaturnUiState.Instance.SelectedGame?.PlatformKind);
        s.ShowTouchOverlay = true;
        _viewport.SetVerifyUiPreviewFrame();
        _srcW = 320;
        _srcH = 224;
        _aspect = 4f / 3f;
        _ffText.Text = $"{LocalizationService.T("HudFfPrefix")} (1x)";
        _statsText.Text = $"59.9 FPS | {LocalizationService.T("Hud3dOff")} | STORM CORE (320x224)";
        UpdateHardcoreButtons();
        InvalidateStageLayout();
    }

    private void OnUiTick(object? sender, EventArgs e)
    {
        if (!StormSaturnUiState.Instance.IsEmulationActive || StormSaturnUiState.Instance.IsPaused) return;
        var emu = StormSaturnUiState.Instance.Emulator;
        if (emu.IsStandaloneRunning) return;

        emu.PollRaEvents();
        if (ShouldRunFgLoop()) EnsureFrameGenLoop();
        else _fgLoopActive = false;

        if (!_fgLoopActive && !_fgLoopScheduled) PushFrameToViewport();

        var settings = StormSaturnUiState.Instance.Settings;
        uint gpMask = emu.Gamepad.PollSaturnPad(0, settings.PadTypeP1, out _, out _, out _, out _, out _);
        bool gpNow = emu.Gamepad.IsConnected;
        if (gpNow != _lastGpConnected)
        {
            _lastGpConnected = gpNow;
            InvalidateStageLayout();
        }
        _touchOverlay.SetVisualPressedMask(_keyboardMask | _touchMask | gpMask);
        if (emu.IsEffectiveFastForward)
        {
            _ffText.Text = $"{LocalizationService.T("HudFfPrefix")} ({Math.Max(emu.SpeedMultiplier, settings.FastForwardMultiplier):0.#}x)";
        }
        else if (!emu.IsFastForward)
        {
            _ffText.Text = $"{LocalizationService.T("HudFfPrefix")} (1x)";
        }
        UpdateSpeedControlVisuals();

        var m = StormSaturnUiState.Instance.LastMetrics;
        if (m.Width > 0)
        {
            double targetFps = m.TargetFps > 1f ? m.TargetFps : SaturnEmulatorSession.NominalSaturnFps;
            int speedPct = (int)Math.Round(m.MeasuredFps / targetFps * 100.0);
            string fg = settings.FrameGeneration ? " | FG 120" : string.Empty;
            string d3d = settings.Depth3DMode != Saturn3DMode.Off ? $" | 3D {settings.Depth3DStrength}%" : string.Empty;
            _statsText.Text = $"{m.MeasuredFps:0.0} FPS ({speedPct}%){fg}{d3d} | {m.ActiveCore} ({m.Width}x{m.Height})";
        }
    }

    private static bool ShouldRunFgLoop()
    {
        var st = StormSaturnUiState.Instance;
        return st.Settings.FrameGeneration && st.IsEmulationActive && !st.IsPaused && st.Emulator.IsRunning && !st.Emulator.IsStandaloneRunning;
    }

    private void EnsureFrameGenLoop()
    {
        if (!ShouldRunFgLoop()) { _fgLoopActive = false; return; }
        if (_fgLoopScheduled || TopLevel.GetTopLevel(this) == null) return;
        _fgLoopActive = true;
        ScheduleNextFgFrame();
    }

    private void ScheduleNextFgFrame()
    {
        if (_fgLoopScheduled || !ShouldRunFgLoop()) { _fgLoopActive = false; return; }
        var top = TopLevel.GetTopLevel(this);
        if (top == null) { _fgLoopActive = false; return; }

        _fgLoopScheduled = true;
        top.RequestAnimationFrame(_ =>
        {
            _fgLoopScheduled = false;
            if (!ShouldRunFgLoop()) { _fgLoopActive = false; return; }
            _fgLoopActive = true;
            PushFrameToViewport();
            ScheduleNextFgFrame();
        });
    }

    private void PushFrameToViewport()
    {
        var st = StormSaturnUiState.Instance;
        var emu = st.Emulator;
        var s = st.Settings;
        var activePlat = s.GetActiveConsolePlatform(st.SelectedGame?.PlatformKind);
        var prof = s.GetOverlayProfileForPlatform(activePlat);
        string activeShader = !string.IsNullOrWhiteSpace(s.SlangpShaderPath) ? s.SlangpShaderPath : prof.RetroArchShaderPath;
        var effFilter = st.SelectedGame?.OverrideVideoFilter ?? s.VideoFilter;
        _viewport.UpdateFromSession(
            emu, effFilter, s.FsrSharpness, (int)s.FsrQualityMode, s.FrameGeneration,
            s.Depth3DMode, s.Depth3DStrength, s.Depth3DConvergence, s.Depth3DMouseSensitivity,
            s.EnableLibrashader, activeShader, s.ShaderPassFilter, s.ShaderPassScale);

        var m = StormSaturnUiState.Instance.LastMetrics;
        float nextAspect = m.AspectRatio > 0.5f ? m.AspectRatio : (4f / 3f);
        if (_viewport.SourceWidth > 0 && _viewport.SourceHeight > 0 &&
            (_srcW != _viewport.SourceWidth || _srcH != _viewport.SourceHeight || Math.Abs(_aspect - nextAspect) > 0.02f))
        {
            _srcW = _viewport.SourceWidth;
            _srcH = _viewport.SourceHeight;
            _aspect = nextAspect;
            InvalidateStageLayout();
        }
    }

    private void InvalidateStageLayout()
    {
        double w = _stageHost.Bounds.Width;
        double h = _stageHost.Bounds.Height;
        if (w < 64 || h < 64) return;

        var st = StormSaturnUiState.Instance;
        var s = st.Settings;
        var activePlat = s.GetActiveConsolePlatform(st.SelectedGame?.PlatformKind);
        var prof = s.GetOverlayProfileForPlatform(activePlat);
        bool isFs = st.IsFullscreen;
        SaturnConsoleSkin effSkin = SaturnSkinCanvasControl.GetEffectiveSkin(s, prof, isFs);
        string activeBezel = SaturnSkinCanvasControl.GetEffectiveImageBezel(s, activePlat, isFs);
        string activeShader = !string.IsNullOrWhiteSpace(s.SlangpShaderPath) ? s.SlangpShaderPath : prof.RetroArchShaderPath;

        var vp = SaturnSkinCanvasControl.ComputeViewportRect(w, h, _srcW, _srcH, _aspect, s, prof, isFs, activePlat, st.SelectedGame?.OverrideScaleMode);
        _viewport.Width = vp.Width;
        _viewport.Height = vp.Height;
        _viewport.Margin = new Thickness(vp.X, vp.Y, 0, 0);
        if (prof.ScreenRect.RotationDeg != 0)
        {
            _viewport.RenderTransformOrigin = RelativePoint.Center;
            _viewport.RenderTransform = new RotateTransform(prof.ScreenRect.RotationDeg);
        }
        else
        {
            _viewport.RenderTransform = null;
        }
        _viewport.UpdateShaderOptions(s.EnableLibrashader, activeShader, s.ShaderPassFilter, s.ShaderPassScale);

        _skinCanvas.UpdateSkin(effSkin, vp, s.SkinNightDimming, activeBezel, s.BezelBrightness, activePlat);
        bool gpConn = StormSaturnUiState.Instance.Emulator.Gamepad.IsConnected;
        bool effectiveTouch = s.ShowTouchControls && s.ShowTouchOverlay && !(s.HideTouchOnGamepad && gpConn);
        _touchOverlay.Configure(
            s.ButtonTheme,
            s.BezelStyle,
            s.PadTypeP1,
            s.OverlayOpacity,
            s.OverlayScale,
            effectiveTouch,
            vp,
            prof.ShowShoulders,
            activePlat == SaturnPlatformKind.SegaStv,
            s.NormalizeLeftControlMode(activePlat == SaturnPlatformKind.SegaStv));

        if (!string.IsNullOrEmpty(activeBezel))
        {
            _skinLabel.Text = BezelCatalogService.Instance.FindBezel(activeBezel)?.Title ?? activeBezel;
        }
        else
        {
            var pal = SaturnSkinCanvasControl.GetPalette(effSkin);
            _skinLabel.Text = effSkin == SaturnConsoleSkin.None ? LocalizationService.T("HudNoShell") : pal.DisplayName;
        }
        _depthLabel.Text = s.Depth3DMode == Saturn3DMode.Off ? LocalizationService.T("Hud3dOff") : $"3D {s.Depth3DStrength}%";
    }

    private void CycleSkin()
    {
        var st = StormSaturnUiState.Instance;
        var s = st.Settings;
        var activePlat = s.GetActiveConsolePlatform(st.SelectedGame?.PlatformKind);
        var prof = s.GetOverlayProfileForPlatform(activePlat);
        var cur = SaturnSkinCanvasControl.GetEffectiveSkin(s, prof, isFullscreen: false);
        var platSkins = SaturnSkinCanvasControl.GetSkinsForPlatform(activePlat);
        var cycleList = new List<SaturnConsoleSkin>(platSkins.Count + 1) { SaturnConsoleSkin.None };
        foreach (var p in platSkins) cycleList.Add(p.Skin);
        int idx = cycleList.IndexOf(cur);
        var nextSkin = cycleList[(idx + 1) % cycleList.Count];
        s.SetConsoleSkinAcrossProfiles(nextSkin, activePlat);
        st.NotifySkinOrOverlayChanged();
    }

    private void ToggleTouchOverlay()
    {
        var s = StormSaturnUiState.Instance.Settings;
        s.ShowTouchOverlay = !s.ShowTouchOverlay;
        StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
    }

    private static string FormatRewindLabel()
    {
        float spd = Math.Clamp(StormSaturnUiState.Instance.Settings.RewindSpeedMultiplier, 0.5f, 4.0f);
        string baseLbl = LocalizationService.T("HudRewind");
        return Math.Abs(spd - 1.0f) < 0.05f ? baseLbl : $"{baseLbl} ({spd:0.#}x)";
    }

    private void CycleRewindSpeed()
    {
        float[] speeds = [0.5f, 1.0f, 1.5f, 2.0f, 3.0f, 4.0f];
        var s = StormSaturnUiState.Instance.Settings;
        int curIdx = Array.FindIndex(speeds, x => Math.Abs(x - s.RewindSpeedMultiplier) < 0.08f);
        float next = speeds[(curIdx + 1) % speeds.Length];
        s.RewindSpeedMultiplier = next;
        StormSaturnUiState.Instance.Emulator.SetRewindSpeedMultiplier(next);
        StormSaturnUiState.Instance.SaveSettings();
        _rwLabel.Text = FormatRewindLabel();
        StormSaturnUiState.Instance.NotifyStatus($"{LocalizationService.T("LblRewindSpeed")}: {next:0.#}x");
    }

    private void SetRewindActiveFromHotkey(bool active)
    {
        var emu = StormSaturnUiState.Instance.Emulator;
        if (active && emu.IsHardcoreMode)
        {
            StormSaturnUiState.Instance.NotifyStatus(LocalizationService.T("PauseRewindHardcoreBlocked"));
            emu.SetRewindToggled(false);
            UpdateSpeedControlVisuals();
            return;
        }
        if (active && emu.IsFastForward)
        {
            emu.SetFastForward(false, 1.0f);
            _ffText.Text = $"{LocalizationService.T("HudFfPrefix")} (1x)";
        }
        emu.SetRewindToggled(active);
        UpdateSpeedControlVisuals();
    }

    private void SetFastForwardActiveFromHotkey(bool active)
    {
        var emu = StormSaturnUiState.Instance.Emulator;
        var s = StormSaturnUiState.Instance.Settings;
        if (active && emu.IsRewindActive)
        {
            emu.SetRewindToggled(false);
            emu.SetPointerRewindHeld(false);
        }
        emu.SetFastForward(active, s.FastForwardMultiplier);
        _ffText.Text = active ? $"{LocalizationService.T("HudFfPrefix")} ({emu.SpeedMultiplier:0.#}x)" : $"{LocalizationService.T("HudFfPrefix")} (1x)";
        UpdateSpeedControlVisuals();
    }

    private SpeedHotkeyGestureController AttachSpeedHotkeyGestures(
        Button button,
        Func<bool> isCurrentlyActive,
        Action<bool> onSetActive,
        Action onOpenSpeedWheel)
    {
        var controller = new SpeedHotkeyGestureController(isCurrentlyActive, onSetActive, onOpenSpeedWheel);
        button.AddHandler(InputElement.PointerPressedEvent, (_, pe) =>
        {
            var props = pe.GetCurrentPoint(button).Properties;
            if (props.IsRightButtonPressed)
            {
                AuroraTactileFeedbackService.Instance.PlayClick();
                onOpenSpeedWheel();
                pe.Handled = true;
                return;
            }
            if (props.IsLeftButtonPressed)
            {
                AuroraTactileFeedbackService.Instance.PlayClick();
                controller.OnDown();
                pe.Handled = true;
            }
        }, RoutingStrategies.Tunnel);

        button.AddHandler(InputElement.PointerReleasedEvent, (_, pe) =>
        {
            var pt = pe.GetPosition(button);
            bool inside = pt.X >= -6 && pt.X <= button.Bounds.Width + 6 &&
                          pt.Y >= -6 && pt.Y <= button.Bounds.Height + 6;
            controller.OnUp(inside);
            pe.Handled = true;
        }, RoutingStrategies.Tunnel);

        button.PointerCaptureLost += (_, _) => controller.OnCancel();
        return controller;
    }

    private void OpenSpeedRadialWheel(bool isRewind)
    {
        var s = StormSaturnUiState.Instance.Settings;
        var emu = StormSaturnUiState.Instance.Emulator;
        float[] speeds = isRewind ? [0.5f, 1.0f, 1.5f, 2.0f, 3.0f, 4.0f] : [1.5f, 2.0f, 3.0f, 4.0f, 6.0f, 8.0f];
        float cur = isRewind ? s.RewindSpeedMultiplier : s.FastForwardMultiplier;
        Color accent = Color.Parse(isRewind ? "#38BDF8" : "#F59E0B");
        string title = isRewind ? LocalizationService.T("LblRewindSpeed") : LocalizationService.T("LblFastForwardSpeed");

        const double wheelSize = 248.0;
        const double orbitR = 86.0;
        const double nodeSize = 52.0;
        double center = wheelSize / 2.0;

        var wheelCanvas = new Canvas { Width = wheelSize, Height = wheelSize };
        wheelCanvas.Children.Add(new Avalonia.Controls.Shapes.Ellipse
        {
            Width = wheelSize,
            Height = wheelSize,
            Fill = new SolidColorBrush(Color.FromArgb(230, 11, 18, 32)),
            Stroke = new SolidColorBrush(Color.FromArgb(140, accent.R, accent.G, accent.B)),
            StrokeThickness = 2
        });

        var hub = new Border
        {
            Width = 68,
            Height = 68,
            CornerRadius = new CornerRadius(34),
            Background = new SolidColorBrush(Color.Parse("#0E1728")),
            BorderBrush = new SolidColorBrush(accent),
            BorderThickness = new Thickness(2),
            Child = new TextBlock
            {
                Text = $"{cur:0.#}x",
                FontSize = 13,
                FontWeight = FontWeight.Black,
                Foreground = Brushes.White,
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Center
            }
        };
        Canvas.SetLeft(hub, center - 34);
        Canvas.SetTop(hub, center - 34);
        wheelCanvas.Children.Add(hub);

        for (int i = 0; i < speeds.Length; i++)
        {
            float mult = speeds[i];
            bool isSel = Math.Abs(cur - mult) < 0.08f;
            double angle = (-90.0 + i * (360.0 / speeds.Length)) * (Math.PI / 180.0);
            double x = center + Math.Cos(angle) * orbitR - nodeSize / 2.0;
            double y = center + Math.Sin(angle) * orbitR - nodeSize / 2.0;

            var nodeBtn = new Button
            {
                Width = nodeSize,
                Height = nodeSize,
                CornerRadius = new CornerRadius(nodeSize / 2.0),
                Background = new SolidColorBrush(isSel ? accent : Color.Parse("#162033")),
                BorderBrush = new SolidColorBrush(isSel ? Colors.White : Color.FromArgb(165, accent.R, accent.G, accent.B)),
                BorderThickness = new Thickness(isSel ? 2 : 1.2),
                Cursor = new Cursor(StandardCursorType.Hand),
                Content = new TextBlock
                {
                    Text = $"{mult:0.#}x",
                    FontSize = 12,
                    FontWeight = FontWeight.Black,
                    Foreground = new SolidColorBrush(isSel ? Color.Parse("#07101C") : Colors.White),
                    HorizontalAlignment = HorizontalAlignment.Center,
                    VerticalAlignment = VerticalAlignment.Center
                }
            };
            nodeBtn.Click += (_, _) =>
            {
                AuroraTactileFeedbackService.Instance.PlayClick();
                if (isRewind)
                {
                    s.RewindSpeedMultiplier = mult;
                    emu.SetRewindSpeedMultiplier(mult);
                    _rwLabel.Text = FormatRewindLabel();
                    StormSaturnUiState.Instance.NotifyStatus($"{LocalizationService.T("LblRewindSpeed")}: {mult:0.#}x");
                }
                else
                {
                    s.FastForwardMultiplier = mult;
                    if (emu.IsFastForward)
                    {
                        emu.SetFastForward(true, mult);
                        _ffText.Text = $"{LocalizationService.T("HudFfPrefix")} ({emu.SpeedMultiplier:0.#}x)";
                    }
                    StormSaturnUiState.Instance.NotifyStatus($"{LocalizationService.T("LblFastForwardSpeed")}: {mult:0.#}x");
                }
                StormSaturnUiState.Instance.SaveSettings();
                UpdateSpeedControlVisuals();
                CloseSubModal();
            };
            Canvas.SetLeft(nodeBtn, x);
            Canvas.SetTop(nodeBtn, y);
            wheelCanvas.Children.Add(nodeBtn);
        }

        var titleChip = new Border
        {
            Padding = new Thickness(14, 6),
            CornerRadius = new CornerRadius(12),
            Background = new SolidColorBrush(Color.FromArgb(238, 11, 18, 32)),
            BorderBrush = new SolidColorBrush(Color.FromArgb(180, accent.R, accent.G, accent.B)),
            BorderThickness = new Thickness(1),
            HorizontalAlignment = HorizontalAlignment.Center,
            Child = new TextBlock
            {
                Text = title,
                FontSize = 13,
                FontWeight = FontWeight.Bold,
                Foreground = new SolidColorBrush(accent)
            }
        };

        _subModalContent.Content = new StackPanel
        {
            Spacing = 12,
            HorizontalAlignment = HorizontalAlignment.Center,
            Children = { titleChip, wheelCanvas }
        };
        _subModalBackdrop.IsVisible = true;
        _subModalBackdrop.IsHitTestVisible = true;
    }

    private void PerformRewind()
    {
        if (StormSaturnUiState.Instance.Emulator.IsHardcoreMode) return;
        int steps = Math.Clamp((int)Math.Round(StormSaturnUiState.Instance.Settings.RewindSpeedMultiplier), 1, 4);
        bool any = false;
        for (int i = 0; i < steps; i++)
        {
            if (StormSaturnUiState.Instance.Emulator.RewindStep()) any = true;
            else break;
        }
        if (any) PushFrameToViewport();
    }

    private void ToggleFastForward()
    {
        var emu = StormSaturnUiState.Instance.Emulator;
        var s = StormSaturnUiState.Instance.Settings;
        float effFf = Math.Clamp(StormSaturnUiState.Instance.SelectedGame?.OverrideFastForwardMultiplier ?? s.FastForwardMultiplier, 1f, 8f);
        bool next = !emu.IsFastForward;
        emu.SetFastForward(next, effFf);
        _ffText.Text = next ? $"{LocalizationService.T("HudFfPrefix")} ({emu.SpeedMultiplier:0.#}x)" : $"{LocalizationService.T("HudFfPrefix")} (1x)";
        UpdateSpeedControlVisuals();
    }

    private void PerformQuickSave(int slot)
    {
        StormSaturnUiState.Instance.Emulator.SaveState(slot);
    }

    private void PerformQuickLoad(int slot)
    {
        if (StormSaturnUiState.Instance.RetroAchievements.IsFeatureAllowedInCurrentMode("loadstate"))
        {
            if (StormSaturnUiState.Instance.Emulator.LoadState(slot)) PushFrameToViewport();
        }
    }

    private void TakeScreenshot()
    {
        var emu = StormSaturnUiState.Instance.Emulator;
        byte[] buf = [];
        int copied = emu.CopyCurrentFrameBgra(ref buf, out int w, out int h);
        if (copied <= 0 || w <= 0 || h <= 0) return;

        Directory.CreateDirectory(SaturnPaths.ScreenshotsDirectory);
        string name = SaturnPaths.SanitizeFileKey(Path.GetFileNameWithoutExtension(emu.ActiveGameKey));
        string file = Path.Combine(SaturnPaths.ScreenshotsDirectory, $"{name}_{DateTime.Now:yyyyMMdd_HHmmss}.png");
        SaveStateService.WriteBgraPng(file, buf, w, h);
        StormSaturnUiState.Instance.NotifyStatus(LocalizationService.F("StatusScreenshotFmt", Path.GetFileName(file)));
    }

    private void WirePauseOverlayEvents()
    {
        _pauseOverlay.ResumeRequested += () => SetPauseOverlay(false);
        _pauseOverlay.SaveSlotRequested += slot =>
        {
            PerformQuickSave(slot);
            SetPauseOverlay(false);
        };
        _pauseOverlay.LoadSlotRequested += slot =>
        {
            PerformQuickLoad(slot);
            SetPauseOverlay(false);
        };
        _pauseOverlay.OpenAllSlotsRequested += () =>
        {
            _pauseOverlay.IsVisible = false;
            OpenSaveSlotsModal();
        };
        _pauseOverlay.DiscSwapperRequested += () =>
        {
            _pauseOverlay.IsVisible = false;
            OpenDiscSwapperModal();
        };
        _pauseOverlay.ToggleControllerModeRequested += () =>
        {
            var next = StormSaturnUiState.Instance.ToggleControllerPadMode();
            _pauseOverlay.RefreshState();
            string modeLabel = next == SaturnPadType.Analog3D
                ? LocalizationService.T("Pad3dAnalog")
                : LocalizationService.T("Pad6Btn");
            StormSaturnUiState.Instance.NotifyStatus(LocalizationService.F("StatusPadModeChangedFmt", modeLabel));
        };
        _pauseOverlay.ScreenAnd3DRequested += () =>
        {
            _pauseOverlay.IsVisible = false;
            Open3DDepthQuickModal();
        };
        _pauseOverlay.ToggleFastForwardRequested += () =>
        {
            ToggleFastForward();
            _pauseOverlay.RefreshState();
        };
        _pauseOverlay.TranslateFrameRequested += () =>
        {
            SetPauseOverlay(false);
            PerformAiTranslateFrame();
        };
        _pauseOverlay.CheatsRequested += () =>
        {
            _pauseOverlay.IsVisible = false;
            OpenCheatsModal();
        };
        _pauseOverlay.RetroAchievementsRequested += () =>
        {
            _pauseOverlay.IsVisible = false;
            OpenRetroAchievementsModal();
        };
        _pauseOverlay.SettingsRequested += () =>
        {
            _pauseOverlay.IsVisible = false;
            OpenSessionQuickSettingsModal();
        };
        _pauseOverlay.RewindRequested += () =>
        {
            PerformRewind();
            _pauseOverlay.RefreshState();
        };
        _pauseOverlay.ResetRequested += () => ShowPauseConfirmModal(
            LocalizationService.T("ConfirmResetTitle"),
            LocalizationService.T("ConfirmResetDesc"),
            LocalizationService.T("ConfirmResetBtn"),
            () => StormSaturnUiState.Instance.Emulator.Reset());
        _pauseOverlay.StopEmulationRequested += () => ShowPauseConfirmModal(
            LocalizationService.T("ConfirmExitTitle"),
            LocalizationService.T("ConfirmExitDesc"),
            LocalizationService.T("ConfirmExitBtn"),
            () => StormSaturnUiState.Instance.StopEmulation());
    }

    private void PerformAiTranslateFrame()
    {
        var emu = StormSaturnUiState.Instance.Emulator;
        byte[] buf = [];
        int copied = emu.CopyCurrentFrameBgra(ref buf, out int w, out int h);
        if (copied <= 0 || w <= 0 || h <= 0)
        {
            StormSaturnUiState.Instance.NotifyStatus(LocalizationService.T("StatusAiNoFrame"));
            return;
        }

        Directory.CreateDirectory(SaturnPaths.ScreenshotsDirectory);
        string name = SaturnPaths.SanitizeFileKey(Path.GetFileNameWithoutExtension(emu.ActiveGameKey));
        string file = Path.Combine(SaturnPaths.ScreenshotsDirectory, $"{name}_ocr_{DateTime.Now:yyyyMMdd_HHmmss}.png");
        SaveStateService.WriteBgraPng(file, buf, w, h);
        StormSaturnUiState.Instance.NotifyStatus(LocalizationService.F("StatusAiFrameCapturedFmt", w, h, Path.GetFileName(file)));
    }

    private void OpenRetroAchievementsModal()
    {
        var emu = StormSaturnUiState.Instance.Emulator;
        bool hc = emu.IsHardcoreMode;

        var card = new AuroraGlassCard { Width = 460, Padding = new Thickness(20), SpotlightEnabled = true };
        var sp = new StackPanel { Spacing = 12 };
        sp.Children.Add(new TextBlock
        {
            Text = LocalizationService.T("PauseTileRaTitle"),
            FontSize = 16,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.Accent
        });
        sp.Children.Add(new TextBlock
        {
            Text = hc ? LocalizationService.T("DetailsRaHardcoreOn") : LocalizationService.T("DetailsRaHardcoreOff"),
            FontSize = 12.5,
            Foreground = StormThemeBrushes.PrimaryText,
            TextWrapping = TextWrapping.Wrap
        });

        string rp = emu.CurrentRichPresence;
        if (!string.IsNullOrWhiteSpace(rp))
        {
            sp.Children.Add(new Border
            {
                Padding = new Thickness(10, 8),
                CornerRadius = new CornerRadius(8),
                Background = StormThemeBrushes.RowSurface,
                BorderBrush = StormThemeBrushes.SubtleBorder,
                BorderThickness = new Thickness(1),
                Child = new TextBlock
                {
                    Text = rp,
                    FontSize = 11.5,
                    Foreground = StormThemeBrushes.SecondaryText,
                    TextWrapping = TextWrapping.Wrap
                }
            });
        }

        var toggleBtn = new AuroraVolumetricButton { Height = 36, HorizontalAlignment = HorizontalAlignment.Stretch };
        toggleBtn.Content = new TextBlock
        {
            Text = hc ? LocalizationService.T("PauseRaHardcore") : LocalizationService.T("PauseRaCasual"),
            FontWeight = FontWeight.Bold,
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center
        };
        toggleBtn.Click += (_, _) =>
        {
            CloseSubModal();
            StormSaturnUiState.Instance.RequestToggleHardcoreMode(!hc);
        };
        sp.Children.Add(toggleBtn);

        var closeBtn = new AuroraVolumetricButton { Height = 32, Width = 120, HorizontalAlignment = HorizontalAlignment.Right };
        closeBtn.Content = new TextBlock { Text = LocalizationService.T("ActionClose"), HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
        closeBtn.Click += (_, _) => CloseSubModal();
        sp.Children.Add(closeBtn);

        card.Content = WrapModalScroll(sp);
        ShowSubModal(card);
    }

    private void OpenSessionQuickSettingsModal()
    {
        var st = StormSaturnUiState.Instance;
        var s = st.Settings;

        var card = new AuroraGlassCard { Width = 500, Padding = new Thickness(20), SpotlightEnabled = true };
        var sp = new StackPanel { Spacing = 12 };
        sp.Children.Add(new TextBlock
        {
            Text = LocalizationService.T("PauseTileSettingsTitle"),
            FontSize = 16,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.Accent,
            TextWrapping = TextWrapping.Wrap
        });

        // Video Filter
        sp.Children.Add(new TextBlock { Text = LocalizationService.T("LblVideoFilter"), FontSize = 12, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap });
        var vfBox = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch };
        string[] vfNames =
        [
            LocalizationService.T("VfNearest"),
            LocalizationService.T("VfBilinear"),
            LocalizationService.T("VfCrt"),
            LocalizationService.T("VfDither"),
            LocalizationService.T("VfSharpBilinear"),
            LocalizationService.T("VfVibrant"),
            LocalizationService.T("VfNtsc"),
            LocalizationService.T("VfFsr1"),
            LocalizationService.T("VfFsr3"),
        ];
        foreach (string n in vfNames) vfBox.Items.Add(n);
        vfBox.SelectedIndex = Math.Clamp((int)s.VideoFilter, 0, vfNames.Length - 1);
        vfBox.SelectionChanged += (_, _) =>
        {
            s.VideoFilter = (SaturnVideoFilter)Math.Clamp(vfBox.SelectedIndex, 0, vfNames.Length - 1);
            st.NotifySkinOrOverlayChanged();
        };
        sp.Children.Add(vfBox);

        // Master Volume
        var volLabel = new TextBlock
        {
            Text = $"{LocalizationService.T("LblMasterVolume")}: {Math.Round(s.MasterVolume * 100)}%",
            FontSize = 12,
            Foreground = StormThemeBrushes.SecondaryText,
            TextWrapping = TextWrapping.Wrap
        };
        var volSlider = new Slider { Minimum = 0, Maximum = 150, Value = Math.Round(s.MasterVolume * 100) };
        volSlider.PropertyChanged += (_, ch) =>
        {
            if (ch.Property == Slider.ValueProperty)
            {
                s.MasterVolume = (float)(volSlider.Value / 100.0);
                volLabel.Text = $"{LocalizationService.T("LblMasterVolume")}: {Math.Round(volSlider.Value)}%";
                st.SaveSettings();
            }
        };
        sp.Children.Add(volLabel);
        sp.Children.Add(volSlider);

        // Touch Overlay Toggle + Left Control Mode Selector
        var touchChk = new CheckBox
        {
            Content = LocalizationService.T("ChkShowTouchPad"),
            IsChecked = s.ShowTouchOverlay
        };
        touchChk.IsCheckedChanged += (_, _) =>
        {
            s.ShowTouchOverlay = touchChk.IsChecked == true;
            st.NotifySkinOrOverlayChanged();
        };
        sp.Children.Add(touchChk);

        bool isStvNow = s.GetActiveConsolePlatform(st.SelectedGame?.PlatformKind) == SaturnPlatformKind.SegaStv;
        var allowedLeftModes = SaturnSettings.GetAllowedLeftControlModes(isStvNow);
        var currentLeftMode = s.NormalizeLeftControlMode(isStvNow);
        var leftModeBox = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch };
        foreach (var lm in allowedLeftModes)
        {
            string lbl = (isStvNow, lm) switch
            {
                (true, SaturnLeftControlMode.FloatingStick) => LocalizationService.T("LeftModeFloatingArcade"),
                (true, _) => LocalizationService.T("LeftModeArcadeLever"),
                (false, SaturnLeftControlMode.VirtualStick) => LocalizationService.T("LeftModeStick"),
                (false, SaturnLeftControlMode.FloatingStick) => LocalizationService.T("LeftModeFloating"),
                _ => LocalizationService.T("LeftModeDpad"),
            };
            leftModeBox.Items.Add(lbl);
        }
        leftModeBox.SelectedIndex = Math.Max(0, Array.IndexOf(allowedLeftModes, currentLeftMode));
        leftModeBox.SelectionChanged += (_, _) =>
        {
            if (leftModeBox.SelectedIndex >= 0 && leftModeBox.SelectedIndex < allowedLeftModes.Length)
            {
                s.LeftControlMode = allowedLeftModes[leftModeBox.SelectedIndex];
                st.NotifySkinOrOverlayChanged();
            }
        };
        sp.Children.Add(new TextBlock { Text = LocalizationService.T("LblLeftControlMode"), FontSize = 12, Foreground = StormThemeBrushes.SecondaryText });
        sp.Children.Add(leftModeBox);

        var closeBtn = new AuroraVolumetricButton { Height = 34, Width = 140, HorizontalAlignment = HorizontalAlignment.Right };
        closeBtn.Content = new TextBlock { Text = LocalizationService.T("ActionClose"), HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
        closeBtn.Click += (_, _) => CloseSubModal();
        sp.Children.Add(closeBtn);

        card.Content = WrapModalScroll(sp);
        ShowSubModal(card);
    }

    private void ShowPauseConfirmModal(string title, string desc, string confirmLabel, Action onConfirm)
    {
        _pauseOverlay.IsVisible = false;
        var card = new AuroraGlassCard { Width = 420, Padding = new Thickness(22), SpotlightEnabled = true };
        var sp = new StackPanel { Spacing = 12 };
        sp.Children.Add(new TextBlock { Text = title, FontSize = 16, FontWeight = FontWeight.Black, Foreground = StormThemeBrushes.PrimaryText, TextWrapping = TextWrapping.Wrap });
        sp.Children.Add(new TextBlock { Text = desc, FontSize = 12.5, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap });

        var row = new Grid { ColumnDefinitions = new ColumnDefinitions("*,*"), ColumnSpacing = 10 };
        var cancelBtn = new AuroraVolumetricButton
        {
            Height = 36,
            HorizontalAlignment = HorizontalAlignment.Stretch,
            Content = new TextBlock { Text = LocalizationService.T("SgwCancelBtn"), FontWeight = FontWeight.SemiBold, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center }
        };
        cancelBtn.Click += (_, _) =>
        {
            CloseSubModal();
            SetPauseOverlay(true);
        };

        var confirmBtn = new AuroraVolumetricButton
        {
            Height = 36,
            HorizontalAlignment = HorizontalAlignment.Stretch,
            Background = new SolidColorBrush(Color.FromArgb(140, 220, 38, 38)),
            BorderBrush = new SolidColorBrush(Color.Parse("#EF4444")),
            Content = new TextBlock { Text = confirmLabel, FontWeight = FontWeight.Bold, Foreground = Brushes.White, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center }
        };
        confirmBtn.Click += (_, _) =>
        {
            CloseSubModal();
            onConfirm();
        };

        row.Children.Add(cancelBtn);
        row.Children.Add(confirmBtn);
        Grid.SetColumn(confirmBtn, 1);
        sp.Children.Add(row);

        card.Content = WrapModalScroll(sp);
        ShowSubModal(card);
    }

    private void SetPauseOverlay(bool paused)
    {
        if (paused)
        {
            StormSaturnUiState.Instance.Emulator.SetKeyboardRewindHeld(false);
        }
        StormSaturnUiState.Instance.SetPaused(paused);
        if (paused)
        {
            UpdateHardcoreButtons();
        }
        _pauseOverlay.IsVisible = paused;
        if (!paused) Focus();
    }

    private void ShowSubModal(Control content)
    {
        StormSaturnUiState.Instance.SetPaused(true);
        _subModalContent.Content = content;
        _subModalBackdrop.IsVisible = true;
        _subModalBackdrop.IsHitTestVisible = true;
    }

    private void CloseSubModal()
    {
        _subModalBackdrop.IsVisible = false;
        _subModalBackdrop.IsHitTestVisible = false;
        _subModalContent.Content = null;
        StormSaturnUiState.Instance.SetPaused(false);
        Focus();
    }

    private static ScrollViewer WrapModalScroll(Control body, double maxHeight = 600) => new()
    {
        MaxHeight = maxHeight,
        VerticalScrollBarVisibility = ScrollBarVisibility.Auto,
        HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled,
        Content = body
    };

    private void Open3DDepthQuickModal()
    {
        var s = StormSaturnUiState.Instance.Settings;
        var card = new AuroraGlassCard { Width = 460, Padding = new Thickness(20), SpotlightEnabled = true };
        var sp = new StackPanel { Spacing = 12 };
        sp.Children.Add(new TextBlock { Text = LocalizationService.T("PauseTileScreenTitle"), FontSize = 16, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.PrimaryText, TextWrapping = TextWrapping.Wrap });

        sp.Children.Add(new TextBlock { Text = LocalizationService.T("LblScaleMode"), FontSize = 12, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap });
        var scaleBox = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch };
        string[] scaleNames =
        [
            LocalizationService.T("ScaleFit"),
            LocalizationService.T("ScaleInteger"),
            LocalizationService.T("ScaleStretch"),
            LocalizationService.T("ScaleWide"),
        ];
        foreach (string sn in scaleNames) scaleBox.Items.Add(sn);
        scaleBox.SelectedIndex = Math.Clamp((int)s.ScaleMode, 0, scaleNames.Length - 1);
        scaleBox.SelectionChanged += (_, _) =>
        {
            s.ScaleMode = (SaturnScaleMode)Math.Clamp(scaleBox.SelectedIndex, 0, scaleNames.Length - 1);
            StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
        };
        sp.Children.Add(scaleBox);

        sp.Children.Add(new TextBlock { Text = LocalizationService.T("Lbl3dMode"), FontSize = 12, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap });
        var modeBox = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch };
        string[] names =
        [
            LocalizationService.T("D3dOff"),
            LocalizationService.T("D3dParallax"),
            LocalizationService.T("D3dAnaglyph"),
            LocalizationService.T("D3dSbsXr"),
            LocalizationService.T("D3dSbsFull"),
            LocalizationService.T("D3dInterlaced"),
            LocalizationService.T("D3dCardboard"),
            LocalizationService.T("D3dReverseInterlaced")
        ];
        foreach (string n in names) modeBox.Items.Add(n);
        modeBox.SelectedIndex = Math.Clamp((int)s.Depth3DMode, 0, names.Length - 1);
        modeBox.SelectionChanged += (_, _) =>
        {
            s.Depth3DMode = (Saturn3DMode)Math.Clamp(modeBox.SelectedIndex, 0, 7);
            StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
        };
        sp.Children.Add(modeBox);

        var valText = new TextBlock { Text = $"{LocalizationService.T("Depth3DStrength")}: {s.Depth3DStrength}%", FontSize = 12, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap };
        var slider = new Slider { Minimum = 0, Maximum = 100, Value = s.Depth3DStrength };
        slider.PropertyChanged += (_, ch) =>
        {
            if (ch.Property == Slider.ValueProperty)
            {
                s.Depth3DStrength = (int)Math.Round(slider.Value);
                valText.Text = $"{LocalizationService.T("Depth3DStrength")}: {s.Depth3DStrength}%";
                StormSaturnUiState.Instance.NotifySkinOrOverlayChanged();
            }
        };
        sp.Children.Add(valText);
        sp.Children.Add(slider);

        var closeBtn = new AuroraVolumetricButton { Height = 34, Width = 140, HorizontalAlignment = HorizontalAlignment.Right };
        closeBtn.Content = new TextBlock { Text = LocalizationService.T("ActionClose"), HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
        closeBtn.Click += (_, _) => CloseSubModal();
        sp.Children.Add(closeBtn);
        card.Content = WrapModalScroll(sp);
        ShowSubModal(card);
    }

    private void OpenSaveSlotsModal()
    {
        var emu = StormSaturnUiState.Instance.Emulator;
        bool hc = emu.IsHardcoreMode;
        var slots = emu.SaveStates.ListSlots(emu.ActiveGameKey);
        var card = new AuroraGlassCard { Width = 780, MaxHeight = 560, Padding = new Thickness(20), SpotlightEnabled = true };
        var root = new StackPanel { Spacing = 12 };
        root.Children.Add(new TextBlock { Text = LocalizationService.T("SaveSlotsTitle"), FontSize = 17, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.PrimaryText });

        var wrap = new WrapPanel { Orientation = Orientation.Horizontal };
        foreach (var sl in slots)
        {
            var box = new Border
            {
                Width = 170,
                Margin = new Thickness(0, 0, 10, 10),
                Padding = new Thickness(10),
                CornerRadius = new CornerRadius(10),
                Background = StormThemeBrushes.RowSurface,
                BorderBrush = sl.SlotIndex == _activeSlot ? StormThemeBrushes.Accent : StormThemeBrushes.SubtleBorder,
                BorderThickness = new Thickness(sl.SlotIndex == _activeSlot ? 1.5 : 1)
            };
            var bs = new StackPanel { Spacing = 6 };
            bs.Children.Add(new TextBlock
            {
                Text = sl.SlotIndex == 0 ? LocalizationService.T("SlotQuick") : LocalizationService.F("SlotNumFmt", sl.SlotIndex),
                FontSize = 12,
                FontWeight = FontWeight.Bold,
                Foreground = StormThemeBrushes.PrimaryText
            });

            if (sl.Exists && !string.IsNullOrEmpty(sl.ThumbnailPath))
            {
                var bmp = BitmapHelper.TryLoadBitmap(sl.ThumbnailPath, 160);
                if (bmp != null)
                {
                    bs.Children.Add(new Image { Source = bmp, Height = 82, Stretch = Stretch.Uniform });
                }
            }
            else
            {
                bs.Children.Add(new Border
                {
                    Height = 82,
                    CornerRadius = new CornerRadius(6),
                    Background = new SolidColorBrush(Color.FromArgb(40, 0, 0, 0)),
                    Child = new TextBlock { Text = sl.Exists ? LocalizationService.T("SlotSaved") : LocalizationService.T("SlotEmpty"), FontSize = 11, Foreground = StormThemeBrushes.SecondaryText, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center }
                });
            }

            var btnRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 4 };
            var sv = new AuroraVolumetricButton { Height = 26, Padding = new Thickness(8, 0) };
            sv.Content = new TextBlock { Text = LocalizationService.T("BtnSave"), FontSize = 10.5, VerticalAlignment = VerticalAlignment.Center };
            sv.Click += (_, _) => { _activeSlot = sl.SlotIndex; emu.SaveState(sl.SlotIndex); CloseSubModal(); };
            btnRow.Children.Add(sv);

            var ld = new AuroraVolumetricButton { Height = 26, Padding = new Thickness(8, 0), IsEnabled = sl.Exists && !hc };
            ld.Content = new TextBlock { Text = LocalizationService.T("BtnLoad"), FontSize = 10.5, VerticalAlignment = VerticalAlignment.Center };
            ld.Click += (_, _) => { _activeSlot = sl.SlotIndex; emu.LoadState(sl.SlotIndex); CloseSubModal(); };
            btnRow.Children.Add(ld);

            if (sl.HasUndoBackup && !hc)
            {
                var un = new AuroraVolumetricButton { Height = 26, Padding = new Thickness(6, 0) };
                un.Content = new TextBlock { Text = LocalizationService.T("BtnUndo"), FontSize = 10.5, VerticalAlignment = VerticalAlignment.Center };
                un.Click += (_, _) => { emu.SaveStates.UndoLastLoadOrOverwrite(emu.NativeContext, emu.ActiveGameKey, sl.SlotIndex, hc); CloseSubModal(); };
                btnRow.Children.Add(un);
            }
            bs.Children.Add(btnRow);
            box.Child = bs;
            wrap.Children.Add(box);
        }

        root.Children.Add(new ScrollViewer { MaxHeight = 420, Content = wrap });
        var closeBtn = new AuroraVolumetricButton { Height = 32, Width = 130, HorizontalAlignment = HorizontalAlignment.Right };
        closeBtn.Content = new TextBlock { Text = LocalizationService.T("ActionClose"), HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
        closeBtn.Click += (_, _) => CloseSubModal();
        root.Children.Add(closeBtn);
        card.Content = root;
        ShowSubModal(card);
    }

    private void OpenDiscSwapperModal()
    {
        var emu = StormSaturnUiState.Instance.Emulator;
        int count = Math.Max(1, emu.DiscCount);
        int cur = emu.DiscIndex;

        var card = new AuroraGlassCard { Width = 420, Padding = new Thickness(20), SpotlightEnabled = true };
        var sp = new StackPanel { Spacing = 10 };
        sp.Children.Add(new TextBlock { Text = LocalizationService.T("SwapDiscTitle"), FontSize = 16, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.PrimaryText });
        sp.Children.Add(new TextBlock { Text = LocalizationService.F("DiscActiveFmt", cur + 1, count), FontSize = 12, Foreground = StormThemeBrushes.SecondaryText });

        for (int i = 0; i < count; i++)
        {
            int idx = i;
            var btn = new AuroraVolumetricButton { Height = 34, HorizontalAlignment = HorizontalAlignment.Stretch };
            btn.Content = new TextBlock
            {
                Text = idx == cur ? LocalizationService.F("DiscInsertedFmt", idx + 1) : LocalizationService.F("DiscInsertFmt", idx + 1),
                FontWeight = idx == cur ? FontWeight.Bold : FontWeight.Medium,
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Center
            };
            btn.Click += (_, _) => { emu.SwapDisc(idx); CloseSubModal(); };
            sp.Children.Add(btn);
        }

        var closeBtn = new AuroraVolumetricButton { Height = 32, Width = 120, HorizontalAlignment = HorizontalAlignment.Right };
        closeBtn.Content = new TextBlock { Text = LocalizationService.T("ActionClose"), HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
        closeBtn.Click += (_, _) => CloseSubModal();
        sp.Children.Add(closeBtn);
        card.Content = WrapModalScroll(sp);
        ShowSubModal(card);
    }

    private void OpenCheatsModal()
    {
        var emu = StormSaturnUiState.Instance.Emulator;
        var cheats = StormSaturnUiState.Instance.Cheats;
        bool hc = emu.IsHardcoreMode;

        var card = new AuroraGlassCard { Width = 660, MaxHeight = 560, Padding = new Thickness(20), SpotlightEnabled = true };
        var sp = new StackPanel { Spacing = 10 };
        sp.Children.Add(new TextBlock { Text = LocalizationService.T("CheatsTitle"), FontSize = 16, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.PrimaryText });

        if (hc)
        {
            sp.Children.Add(new TextBlock { Text = LocalizationService.T("CheatsHcBlocked"), FontSize = 12, Foreground = new SolidColorBrush(Color.Parse("#FACC15")), TextWrapping = TextWrapping.Wrap });
        }

        var nameBox = new TextBox { PlaceholderText = LocalizationService.T("CheatNamePlaceholder"), Width = 200 };
        var codeBox = new TextBox { PlaceholderText = LocalizationService.T("CheatCodePlaceholder"), Width = 290 };
        var addBtn = new AuroraVolumetricButton { Height = 32, Padding = new Thickness(12, 0), IsEnabled = !hc };
        addBtn.Content = new TextBlock { Text = LocalizationService.T("CheatAddBtn"), VerticalAlignment = VerticalAlignment.Center };

        var cheatListPanel = new StackPanel { Spacing = 6 };
        void RebuildCheatList()
        {
            cheatListPanel.Children.Clear();
            for (int i = 0; i < cheats.Entries.Count; i++)
            {
                int idx = i;
                var c = cheats.Entries[i];
                var row = new Grid { ColumnDefinitions = new ColumnDefinitions("Auto,*,Auto") };
                var chk = new CheckBox { IsChecked = c.Enabled, IsEnabled = !hc };
                chk.IsCheckedChanged += (_, _) => { c.Enabled = chk.IsChecked == true; cheats.SaveCheats(); StormSaturnUiState.Instance.ApplyLiveCheats(); };
                row.Children.Add(chk);
                var lbl = new TextBlock { Text = $"{c.Name}  [{c.Code}]", FontSize = 11.5, Foreground = StormThemeBrushes.PrimaryText, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(8, 0) };
                row.Children.Add(lbl);
                Grid.SetColumn(lbl, 1);
                var del = new AuroraVolumetricButton { Height = 24, Padding = new Thickness(8, 0) };
                del.Content = new TextBlock { Text = LocalizationService.T("CheatDelBtn"), FontSize = 10.5 };
                del.Click += (_, _) => { cheats.RemoveCheat(idx); StormSaturnUiState.Instance.ApplyLiveCheats(); RebuildCheatList(); };
                row.Children.Add(del);
                Grid.SetColumn(del, 2);
                cheatListPanel.Children.Add(row);
            }
        }
        addBtn.Click += (_, _) =>
        {
            if (!string.IsNullOrWhiteSpace(codeBox.Text))
            {
                cheats.AddOrUpdateCheat(string.IsNullOrWhiteSpace(nameBox.Text) ? "Cheat" : nameBox.Text, codeBox.Text, true);
                StormSaturnUiState.Instance.ApplyLiveCheats();
                nameBox.Text = string.Empty;
                codeBox.Text = string.Empty;
                RebuildCheatList();
            }
        };
        RebuildCheatList();

        sp.Children.Add(new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, Children = { nameBox, codeBox, addBtn } });
        sp.Children.Add(new ScrollViewer { MaxHeight = 140, Content = cheatListPanel });

        // RAM Cheat Finder
        sp.Children.Add(new TextBlock { Text = LocalizationService.T("CheatRamTitle"), FontSize = 13, FontWeight = FontWeight.SemiBold, Foreground = StormThemeBrushes.Accent });
        var valInput = new TextBox { PlaceholderText = LocalizationService.T("CheatValPlaceholder"), Width = 150 };
        var resultsList = new StackPanel { Spacing = 4 };
        var resetRam = new AuroraVolumetricButton { Height = 30, Padding = new Thickness(10, 0), IsEnabled = !hc };
        resetRam.Content = new TextBlock { Text = LocalizationService.T("CheatNewSearch") };
        resetRam.Click += (_, _) =>
        {
            int hits = cheats.ResetMemorySearch(emu.NativeContext, SaturnMemoryRegion.AllWorkRam, 2, hc);
            resultsList.Children.Clear();
            resultsList.Children.Add(new TextBlock { Text = LocalizationService.F("CheatSnapshotFmt", hits), FontSize = 11, Foreground = StormThemeBrushes.SecondaryText });
        };

        var eqRam = new AuroraVolumetricButton { Height = 30, Padding = new Thickness(10, 0), IsEnabled = !hc };
        eqRam.Content = new TextBlock { Text = LocalizationService.T("CheatFilterEq") };
        eqRam.Click += (_, _) =>
        {
            if (uint.TryParse(valInput.Text, out uint v))
            {
                cheats.FilterMemorySearch(emu.NativeContext, SaturnSearchCmp.Eq, v, hc);
                var hits = cheats.GetSearchResults(emu.NativeContext, 20);
                resultsList.Children.Clear();
                foreach (var hit in hits)
                {
                    resultsList.Children.Add(new TextBlock { Text = $"0x{hit.Address:X8} = {hit.Value} (0x{hit.Value:X4})", FontSize = 11, FontFamily = new FontFamily("Consolas, monospace"), Foreground = StormThemeBrushes.PrimaryText });
                }
            }
        };

        sp.Children.Add(new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, Children = { valInput, resetRam, eqRam } });
        sp.Children.Add(new ScrollViewer { MaxHeight = 120, Content = resultsList });

        var closeBtn = new AuroraVolumetricButton { Height = 32, Width = 120, HorizontalAlignment = HorizontalAlignment.Right };
        closeBtn.Content = new TextBlock { Text = LocalizationService.T("ActionClose"), HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
        closeBtn.Click += (_, _) => CloseSubModal();
        sp.Children.Add(closeBtn);

        card.Content = sp;
        ShowSubModal(card);
    }

    private void PushMasks() => StormSaturnUiState.Instance.Emulator.SetKeyboardMask(_keyboardMask);

    private void HandleXInputHotkeyAction(string action)
    {
        if (!StormSaturnUiState.Instance.IsEmulationActive) return;
        if (string.Equals(action, "OpenMenu", StringComparison.OrdinalIgnoreCase))
        {
            if (_subModalBackdrop.IsVisible) CloseSubModal();
            else SetPauseOverlay(!_pauseOverlay.IsVisible);
            return;
        }
        if (_pauseOverlay.IsVisible || _subModalBackdrop.IsVisible) return;
        switch (action.ToUpperInvariant())
        {
            case "FASTFORWARDTOGGLE":
                ToggleFastForward();
                break;
            case "QUICKSAVE":
                PerformQuickSave(_activeSlot);
                break;
            case "QUICKLOAD":
                PerformQuickLoad(_activeSlot);
                break;
            case "SWAPDISC":
                OpenDiscSwapperModal();
                break;
            case "SCREENSHOT":
                TakeScreenshot();
                break;
        }
    }

    private void OnViewKeyDown(object? sender, KeyEventArgs e)
    {
        var s = StormSaturnUiState.Instance.Settings;
        if (e.Key == Key.Escape || Matches(e.Key, s.KeyBindings, "OpenMenu", Key.F1))
        {
            if (!_pauseKeyDown)
            {
                _pauseKeyDown = true;
                if (_subModalBackdrop.IsVisible) CloseSubModal();
                else SetPauseOverlay(!_pauseOverlay.IsVisible);
            }
            e.Handled = true;
            return;
        }
        if (_pauseOverlay.IsVisible || _subModalBackdrop.IsVisible || TopLevel.GetTopLevel(this)?.FocusManager?.GetFocusedElement() is TextBox) return;

        if (Matches(e.Key, s.KeyBindings, "QuickSave", Key.F5)) { PerformQuickSave(_activeSlot); e.Handled = true; return; }
        if (Matches(e.Key, s.KeyBindings, "QuickLoad", Key.F7)) { PerformQuickLoad(_activeSlot); e.Handled = true; return; }
        if (Matches(e.Key, s.KeyBindings, "SwapDisc", Key.F9)) { OpenDiscSwapperModal(); e.Handled = true; return; }
        if (Matches(e.Key, s.KeyBindings, "Screenshot", Key.F12)) { TakeScreenshot(); e.Handled = true; return; }
        if (Matches(e.Key, s.KeyBindings, "HoldFastForward", Key.LeftShift))
        {
            if (!StormSaturnUiState.Instance.Emulator.IsFastForward)
            {
                float effFf = Math.Clamp(StormSaturnUiState.Instance.SelectedGame?.OverrideFastForwardMultiplier ?? s.FastForwardMultiplier, 1f, 8f);
                StormSaturnUiState.Instance.Emulator.SetFastForward(true, effFf);
                _ffText.Text = $"{LocalizationService.T("HudFfPrefix")} ({effFf:0.#}x)";
                UpdateSpeedControlVisuals();
            }
            e.Handled = true;
            return;
        }
        if (Matches(e.Key, s.KeyBindings, "FastForward", Key.Space))
        {
            bool isHoldMode = string.Equals(s.FastForwardMode, "hold", StringComparison.OrdinalIgnoreCase);
            if (isHoldMode)
            {
                if (!StormSaturnUiState.Instance.Emulator.IsFastForward)
                {
                    float effFf = Math.Clamp(StormSaturnUiState.Instance.SelectedGame?.OverrideFastForwardMultiplier ?? s.FastForwardMultiplier, 1f, 8f);
                    StormSaturnUiState.Instance.Emulator.SetFastForward(true, effFf);
                    _ffText.Text = $"{LocalizationService.T("HudFfPrefix")} ({effFf:0.#}x)";
                    UpdateSpeedControlVisuals();
                }
            }
            else if (!_ffKeyDown)
            {
                _ffKeyDown = true;
                ToggleFastForward();
            }
            e.Handled = true;
            return;
        }
        if (Matches(e.Key, s.KeyBindings, "Rewind", Key.Back))
        {
            if (StormSaturnUiState.Instance.Emulator.IsHardcoreMode)
            {
                StormSaturnUiState.Instance.NotifyStatus(LocalizationService.T("PauseRewindHardcoreBlocked"));
            }
            else
            {
                StormSaturnUiState.Instance.Emulator.SetKeyboardRewindHeld(true);
            }
            e.Handled = true;
            return;
        }
        if (e.Key == Key.T && MapKeyToMask(e.Key, s.KeyBindings) == 0) { PerformAiTranslateFrame(); e.Handled = true; return; }

        if (Matches(e.Key, s.KeyBindings, "Rewind", Key.Back))
        {
            StormSaturnUiState.Instance.Emulator.SetKeyboardRewindHeld(false);
            e.Handled = true;
            return;
        }
        uint bit = MapKeyToMask(e.Key, s.KeyBindings);
        if (bit != 0)
        {
            _keyboardMask |= bit;
            PushMasks();
            e.Handled = true;
        }
    }

    private void OnViewKeyUp(object? sender, KeyEventArgs e)
    {
        var s = StormSaturnUiState.Instance.Settings;
        if (e.Key == Key.Escape || Matches(e.Key, s.KeyBindings, "OpenMenu", Key.F1))
        {
            _pauseKeyDown = false;
            e.Handled = true;
            return;
        }
        if (Matches(e.Key, s.KeyBindings, "HoldFastForward", Key.LeftShift))
        {
            if (StormSaturnUiState.Instance.Emulator.IsFastForward)
            {
                StormSaturnUiState.Instance.Emulator.SetFastForward(false, 1.0f);
                _ffText.Text = $"{LocalizationService.T("HudFfPrefix")} (1x)";
                UpdateSpeedControlVisuals();
            }
            e.Handled = true;
            return;
        }
        if (Matches(e.Key, s.KeyBindings, "FastForward", Key.Space))
        {
            _ffKeyDown = false;
            if (string.Equals(s.FastForwardMode, "hold", StringComparison.OrdinalIgnoreCase) && StormSaturnUiState.Instance.Emulator.IsFastForward)
            {
                StormSaturnUiState.Instance.Emulator.SetFastForward(false, 1.0f);
                _ffText.Text = $"{LocalizationService.T("HudFfPrefix")} (1x)";
                UpdateSpeedControlVisuals();
            }
            e.Handled = true;
            return;
        }
        uint bit = MapKeyToMask(e.Key, s.KeyBindings);
        if (bit != 0)
        {
            _keyboardMask &= ~bit;
            PushMasks();
            e.Handled = true;
        }
    }

    private static uint MapKeyToMask(Key k, Dictionary<string, string> b)
    {
        if (Matches(k, b, "Up", Key.Up)) return (uint)SaturnKeyMask.Up;
        if (Matches(k, b, "Down", Key.Down)) return (uint)SaturnKeyMask.Down;
        if (Matches(k, b, "Left", Key.Left)) return (uint)SaturnKeyMask.Left;
        if (Matches(k, b, "Right", Key.Right)) return (uint)SaturnKeyMask.Right;
        if (Matches(k, b, "A", Key.Z)) return (uint)SaturnKeyMask.A;
        if (Matches(k, b, "B", Key.X)) return (uint)SaturnKeyMask.B;
        if (Matches(k, b, "C", Key.C)) return (uint)SaturnKeyMask.C;
        if (Matches(k, b, "X", Key.A)) return (uint)SaturnKeyMask.X;
        if (Matches(k, b, "Y", Key.S)) return (uint)SaturnKeyMask.Y;
        if (Matches(k, b, "Z", Key.D)) return (uint)SaturnKeyMask.Z;
        if (Matches(k, b, "L", Key.Q)) return (uint)SaturnKeyMask.L;
        if (Matches(k, b, "R", Key.E)) return (uint)SaturnKeyMask.R;
        if (Matches(k, b, "Start", Key.Return)) return (uint)SaturnKeyMask.Start;
        return 0;
    }

    private static bool Matches(Key pressed, Dictionary<string, string> map, string action, Key fallback)
    {
        if (map.TryGetValue(action, out string? name) && Enum.TryParse<Key>(name, true, out var mapped))
            return pressed == mapped;
        return pressed == fallback;
    }

    private void ShowStartupBanner(RaGameSessionInfo session, bool hc)
    {
        Color accent = hc ? Color.Parse("#FACC15") : Color.Parse("#38BDF8");
        _raBannerCard.BorderBrush = new SolidColorBrush(accent);
        _raBannerTitle.Foreground = new SolidColorBrush(accent);
        _raBannerTitle.Text = hc ? LocalizationService.T("RaBannerHardcore") : LocalizationService.T("RaBannerCasual");
        _raBannerSub.Text = $"{session.GameTitle}  |  {session.UnlockedCount} / {session.TotalCount}";
        _raBannerCard.IsVisible = true;
        _raBannerTimer.Stop();
        _raBannerTimer.Start();
    }

    private void ShowUnlockToast(RaAchievementInfo ach, bool hc)
    {
        if (!StormSaturnUiState.Instance.Settings.RetroAchievementsNotifications) return;
        Color accent = hc ? Color.Parse("#FACC15") : Color.Parse("#38BDF8");
        _raToastCard.BorderBrush = new SolidColorBrush(accent);
        _raToastBadge.Foreground = new SolidColorBrush(accent);
        _raToastBadge.Text = hc
            ? LocalizationService.F("RaToastHardcoreFmt", ach.Points)
            : LocalizationService.F("RaToastCasualFmt", ach.Points);
        _raToastTitle.Text = ach.Title;
        _raToastDesc.Text = ach.Description;
        _raToastCard.IsVisible = true;
        _raToastTimer.Stop();
        _raToastTimer.Start();
        AuroraTactileFeedbackService.Instance.PlayAchievementChime();
    }

    private void UpdateChallengePill(string title, bool isPrimed)
    {
        if (!StormSaturnUiState.Instance.Settings.RetroAchievementsChallengeIndicators) { _raChallengePill.IsVisible = false; return; }
        var primed = StormSaturnUiState.Instance.Emulator.GetPrimedAchievementsSnapshot();
        if (primed.Count == 0 && !isPrimed) { _raChallengePill.IsVisible = false; return; }
        _raChallengeText.Text = primed.Count > 1
            ? LocalizationService.F("RaChallengeMultiFmt", primed.Count, title)
            : LocalizationService.F("RaChallengeSingleFmt", title);
        _raChallengePill.IsVisible = true;
    }

    private void ShowMeasuredPill(string title, int val, int target, string fmt)
    {
        if (!StormSaturnUiState.Instance.Settings.RetroAchievementsProgressIndicators) return;
        _raMeasuredText.Text = $"{title}: {(!string.IsNullOrWhiteSpace(fmt) ? fmt : $"{val}/{target}")}";
        _raMeasuredPill.IsVisible = true;
        _raMeasuredTimer.Stop();
        _raMeasuredTimer.Start();
    }

    private void UpdateLeaderboardPill(string title, int score, string fmt, SaturnRaEventType type)
    {
        if (!StormSaturnUiState.Instance.Settings.RetroAchievementsShowLeaderboardPopups) return;
        string v = !string.IsNullOrWhiteSpace(fmt) ? fmt : score.ToString();
        _raLeaderboardText.Text = type switch
        {
            SaturnRaEventType.LboardStarted => LocalizationService.F("RaLbStartedFmt", title),
            SaturnRaEventType.LboardTriggered => LocalizationService.F("RaLbTriggeredFmt", title, v),
            SaturnRaEventType.LboardCanceled => LocalizationService.F("RaLbCanceledFmt", title),
            _ => $"{title}: {v}"
        };
        _raLeaderboardPill.IsVisible = true;
        _raLeaderboardTimer.Stop();
        if (type is SaturnRaEventType.LboardTriggered or SaturnRaEventType.LboardCanceled) _raLeaderboardTimer.Start();
    }

    private static (Button Btn, TextBlock Label) CreateHudPill(AuroraIconKind icon, string text, Color accent, Action? onClick)
    {
        var lbl = new TextBlock { Text = text, FontSize = 11, FontWeight = FontWeight.SemiBold, Foreground = Brushes.White, VerticalAlignment = VerticalAlignment.Center };
        var stack = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 5, VerticalAlignment = VerticalAlignment.Center };
        stack.Children.Add(new AuroraVectorIcon { Kind = icon, Size = 13, VerticalAlignment = VerticalAlignment.Center });
        stack.Children.Add(lbl);
        var btn = new Button
        {
            Height = 28,
            Margin = new Thickness(0, 0, 6, 0),
            Padding = new Thickness(9, 0),
            CornerRadius = new CornerRadius(7),
            Background = new SolidColorBrush(Color.FromArgb(46, accent.R, accent.G, accent.B)),
            BorderBrush = new SolidColorBrush(Color.FromArgb(145, accent.R, accent.G, accent.B)),
            BorderThickness = new Thickness(1),
            Cursor = new Cursor(StandardCursorType.Hand),
            Content = stack
        };
        if (onClick != null)
        {
            btn.Click += (_, _) => { AuroraTactileFeedbackService.Instance.PlayClick(); onClick(); };
        }
        return (btn, lbl);
    }
}
