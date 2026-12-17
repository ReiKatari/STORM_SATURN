// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Media.Imaging;
using Avalonia.Platform;
using Avalonia.Threading;
using SkiaSharp;
using StormSaturn.Core.Configuration;
using StormSaturn.Core.Localization;
using StormSaturn.Core.Native;

namespace StormSaturn.UI.Views.Emulation;

public sealed record SaturnButtonThemePalette(
    SaturnButtonTheme Theme,
    string DisplayName,
    SKColor DeckFill,
    SKColor DpadFill,
    SKColor AbcFill,
    SKColor XyzFill,
    SKColor ShoulderFill,
    SKColor StartFill,
    SKColor GlyphColor,
    SKColor GlowColor
)
{
    public string LocalizedDisplayName => LocalizationService.GetButtonThemeName(Theme, DisplayName);
}

public readonly record struct SaturnTouchHitbox(SaturnKeyMask Key, Rect Bounds, string Label);

/// <summary>
/// On-screen Sega Saturn 6-Button / 3D Control Pad touch overlay with 36 button themes,
/// authentic 3D Control Pad analog thumbstick with concentric grip rings and cardinal ticks,
/// smooth press easing/scale animation, and strict pointer capture.
/// </summary>
public sealed class SaturnTouchOverlayControl : Control
{
    public static readonly IReadOnlyList<SaturnButtonThemePalette> AllButtonThemes =
    [
        new(SaturnButtonTheme.JpGrayClassic, "JP Gray Classic", new(22, 26, 36, 155), SKColor.Parse("#3B4252"), SKColor.Parse("#2563EB"), SKColor.Parse("#64748B"), SKColor.Parse("#475569"), SKColor.Parse("#1D4ED8"), SKColor.Parse("#FFFFFF"), SKColor.Parse("#38BDF8")),
        new(SaturnButtonTheme.JpWhitePastel, "JP White Pastel", new(230, 236, 245, 140), SKColor.Parse("#94A3B8"), SKColor.Parse("#EC4899"), SKColor.Parse("#38BDF8"), SKColor.Parse("#CBD5E1"), SKColor.Parse("#6366F1"), SKColor.Parse("#0F172A"), SKColor.Parse("#EC4899")),
        new(SaturnButtonTheme.UsBlackStealth, "US Black Stealth", new(14, 16, 22, 165), SKColor.Parse("#27272A"), SKColor.Parse("#3F3F46"), SKColor.Parse("#52525B"), SKColor.Parse("#27272A"), SKColor.Parse("#18181B"), SKColor.Parse("#F8FAFC"), SKColor.Parse("#60A5FA")),
        new(SaturnButtonTheme.EuCharcoalRed, "EU Charcoal Red", new(24, 24, 28, 160), SKColor.Parse("#3F3F46"), SKColor.Parse("#DC2626"), SKColor.Parse("#52525B"), SKColor.Parse("#27272A"), SKColor.Parse("#B91C1C"), SKColor.Parse("#FFFFFF"), SKColor.Parse("#EF4444")),
        new(SaturnButtonTheme.Model1OvalBlack, "Model 1 Oval Black", new(18, 20, 26, 165), SKColor.Parse("#1E293B"), SKColor.Parse("#334155"), SKColor.Parse("#475569"), SKColor.Parse("#1E293B"), SKColor.Parse("#0F172A"), SKColor.Parse("#E2E8F0"), SKColor.Parse("#38BDF8")),
        new(SaturnButtonTheme.Model2RoundRgb, "Model 2 Round RGB", new(20, 22, 32, 160), SKColor.Parse("#475569"), SKColor.Parse("#22C55E"), SKColor.Parse("#3B82F6"), SKColor.Parse("#EAB308"), SKColor.Parse("#EF4444"), SKColor.Parse("#FFFFFF"), SKColor.Parse("#22C55E")),
        new(SaturnButtonTheme.SkeletonTranslucent, "Skeleton Translucent", new(100, 116, 139, 105), new(148, 163, 184, 150), new(56, 189, 248, 160), new(167, 139, 250, 150), new(203, 213, 225, 140), new(250, 204, 21, 160), SKColor.Parse("#FFFFFF"), SKColor.Parse("#38BDF8")),
        new(SaturnButtonTheme.DerbySmokeClear, "Derby Smoke Clear", new(51, 65, 85, 115), new(71, 85, 105, 160), new(34, 197, 94, 160), new(234, 179, 8, 150), new(100, 116, 139, 150), new(16, 185, 129, 160), SKColor.Parse("#FFFFFF"), SKColor.Parse("#4ADE80")),
        new(SaturnButtonTheme.ThreeDPadAnalog, "3D Control Pad Analog", new(16, 20, 30, 165), SKColor.Parse("#1E293B"), SKColor.Parse("#3B82F6"), SKColor.Parse("#6366F1"), SKColor.Parse("#334155"), SKColor.Parse("#475569"), SKColor.Parse("#F8FAFC"), SKColor.Parse("#60A5FA")),
        new(SaturnButtonTheme.VirtuaStickArcade, "Virtua Stick Arcade", new(28, 32, 42, 165), SKColor.Parse("#E11D48"), SKColor.Parse("#FACC15"), SKColor.Parse("#38BDF8"), SKColor.Parse("#CBD5E1"), SKColor.Parse("#22C55E"), SKColor.Parse("#0F172A"), SKColor.Parse("#FACC15")),
        new(SaturnButtonTheme.TwinStickCyber, "Twin Stick Cyber", new(12, 16, 28, 165), SKColor.Parse("#0EA5E9"), SKColor.Parse("#06B6D4"), SKColor.Parse("#A855F7"), SKColor.Parse("#1E293B"), SKColor.Parse("#EC4899"), SKColor.Parse("#FFFFFF"), SKColor.Parse("#00F0FF")),
        new(SaturnButtonTheme.HiSaturnSilver, "Hi-Saturn Silver", new(51, 65, 85, 150), SKColor.Parse("#94A3B8"), SKColor.Parse("#0EA5E9"), SKColor.Parse("#CBD5E1"), SKColor.Parse("#64748B"), SKColor.Parse("#0284C7"), SKColor.Parse("#0F172A"), SKColor.Parse("#38BDF8")),
        new(SaturnButtonTheme.SakuraPink, "Sakura Taisen Pink", new(80, 24, 52, 155), SKColor.Parse("#FBCFE8"), SKColor.Parse("#EC4899"), SKColor.Parse("#F472B6"), SKColor.Parse("#F9A8D4"), SKColor.Parse("#DB2777"), SKColor.Parse("#FFFFFF"), SKColor.Parse("#F472B6")),
        new(SaturnButtonTheme.NightsViolet, "NiGHTS Violet", new(30, 16, 62, 160), SKColor.Parse("#6D28D9"), SKColor.Parse("#A855F7"), SKColor.Parse("#FACC15"), SKColor.Parse("#4C1D95"), SKColor.Parse("#7C3AED"), SKColor.Parse("#FFFFFF"), SKColor.Parse("#C084FC")),
        new(SaturnButtonTheme.PanzerBronze, "Panzer Dragoon Bronze", new(46, 28, 16, 165), SKColor.Parse("#78350F"), SKColor.Parse("#D97706"), SKColor.Parse("#F59E0B"), SKColor.Parse("#92400E"), SKColor.Parse("#B45309"), SKColor.Parse("#FFFBEB"), SKColor.Parse("#FBBF24")),
        new(SaturnButtonTheme.SonicRSpeedBlue, "Sonic R Speed Blue", new(14, 30, 72, 160), SKColor.Parse("#1D4ED8"), SKColor.Parse("#3B82F6"), SKColor.Parse("#EF4444"), SKColor.Parse("#FACC15"), SKColor.Parse("#2563EB"), SKColor.Parse("#FFFFFF"), SKColor.Parse("#38BDF8")),
        new(SaturnButtonTheme.SegaRallyYellow, "Sega Rally Yellow", new(24, 24, 27, 165), SKColor.Parse("#3F3F46"), SKColor.Parse("#FACC15"), SKColor.Parse("#EF4444"), SKColor.Parse("#52525B"), SKColor.Parse("#EAB308"), SKColor.Parse("#0F172A"), SKColor.Parse("#FACC15")),
        new(SaturnButtonTheme.ShiningRoyalGold, "Shining Royal Gold", new(26, 22, 68, 160), SKColor.Parse("#3730A3"), SKColor.Parse("#D4AF37"), SKColor.Parse("#818CF8"), SKColor.Parse("#4338CA"), SKColor.Parse("#CA8A04"), SKColor.Parse("#FFFFFF"), SKColor.Parse("#FDE047")),
        new(SaturnButtonTheme.RadiantCrimson, "Radiant Crimson", new(38, 14, 20, 165), SKColor.Parse("#475569"), SKColor.Parse("#EF4444"), SKColor.Parse("#F97316"), SKColor.Parse("#64748B"), SKColor.Parse("#DC2626"), SKColor.Parse("#FFFFFF"), SKColor.Parse("#F87171")),
        new(SaturnButtonTheme.Capcom6BtnStreet, "Capcom 6-Btn Fighter", new(18, 22, 40, 165), SKColor.Parse("#1E3A8A"), SKColor.Parse("#EF4444"), SKColor.Parse("#3B82F6"), SKColor.Parse("#FACC15"), SKColor.Parse("#F97316"), SKColor.Parse("#FFFFFF"), SKColor.Parse("#FACC15")),
        new(SaturnButtonTheme.SnkNeoGeoDark, "SNK NeoGeo Dark", new(16, 16, 20, 170), SKColor.Parse("#27272A"), SKColor.Parse("#EF4444"), SKColor.Parse("#FACC15"), SKColor.Parse("#22C55E"), SKColor.Parse("#3B82F6"), SKColor.Parse("#FFFFFF"), SKColor.Parse("#EF4444")),
        new(SaturnButtonTheme.GuardianAmber, "Guardian Amber", new(42, 22, 12, 160), SKColor.Parse("#9A3412"), SKColor.Parse("#F59E0B"), SKColor.Parse("#FB923C"), SKColor.Parse("#7C2D12"), SKColor.Parse("#EA580C"), SKColor.Parse("#FFFFFF"), SKColor.Parse("#FBBF24")),
        new(SaturnButtonTheme.GrandiaSky, "Grandia Sky", new(12, 42, 68, 155), SKColor.Parse("#0369A1"), SKColor.Parse("#38BDF8"), SKColor.Parse("#7DD3FC"), SKColor.Parse("#0284C7"), SKColor.Parse("#FDE047"), SKColor.Parse("#0F172A"), SKColor.Parse("#38BDF8")),
        new(SaturnButtonTheme.BurningFlame, "Burning Flame", new(52, 18, 12, 165), SKColor.Parse("#9A3412"), SKColor.Parse("#EA580C"), SKColor.Parse("#FACC15"), SKColor.Parse("#DC2626"), SKColor.Parse("#F97316"), SKColor.Parse("#FFFFFF"), SKColor.Parse("#FB923C")),
        new(SaturnButtonTheme.DeepFearSonar, "Deep Fear Sonar", new(6, 36, 36, 160), SKColor.Parse("#115E59"), SKColor.Parse("#14B8A6"), SKColor.Parse("#2DD4BF"), SKColor.Parse("#0F766E"), SKColor.Parse("#0D9488"), SKColor.Parse("#FFFFFF"), SKColor.Parse("#2DD4BF")),
        new(SaturnButtonTheme.ArcadeStvNeon, "Arcade ST-V Neon", new(14, 18, 30, 165), SKColor.Parse("#1E293B"), SKColor.Parse("#06B6D4"), SKColor.Parse("#F59E0B"), SKColor.Parse("#334155"), SKColor.Parse("#EC4899"), SKColor.Parse("#FFFFFF"), SKColor.Parse("#06B6D4")),
        new(SaturnButtonTheme.EightBitDoM30, "8BitDo M30", new(18, 18, 24, 165), SKColor.Parse("#27272A"), SKColor.Parse("#EF4444"), SKColor.Parse("#52525B"), SKColor.Parse("#3F3F46"), SKColor.Parse("#DC2626"), SKColor.Parse("#FFFFFF"), SKColor.Parse("#F87171")),
        new(SaturnButtonTheme.RetroBitSaturnBlue, "Retro-Bit Clear Blue", new(18, 42, 82, 145), SKColor.Parse("#1D4ED8"), SKColor.Parse("#38BDF8"), SKColor.Parse("#60A5FA"), SKColor.Parse("#2563EB"), SKColor.Parse("#0284C7"), SKColor.Parse("#FFFFFF"), SKColor.Parse("#60A5FA")),
        new(SaturnButtonTheme.StormAuroraNeon, "STORM Aurora Neon", new(14, 16, 34, 160), SKColor.Parse("#1E293B"), SKColor.Parse("#8B5CF6"), SKColor.Parse("#06B6D4"), SKColor.Parse("#EC4899"), SKColor.Parse("#3B82F6"), SKColor.Parse("#FFFFFF"), SKColor.Parse("#00F0FF")),
        new(SaturnButtonTheme.CrystalGlass, "Crystal Glass", new(255, 255, 255, 85), new(226, 232, 240, 140), new(56, 189, 248, 155), new(168, 85, 247, 155), new(203, 213, 225, 140), new(148, 163, 184, 140), SKColor.Parse("#FFFFFF"), SKColor.Parse("#38BDF8")),
        new(SaturnButtonTheme.Cyberpunk2099, "Cyberpunk 2099", new(18, 12, 30, 165), SKColor.Parse("#1F1A38"), SKColor.Parse("#FCEE09"), SKColor.Parse("#FF007F"), SKColor.Parse("#00F0FF"), SKColor.Parse("#8B5CF6"), SKColor.Parse("#0B0A10"), SKColor.Parse("#FF007F")),
        new(SaturnButtonTheme.EmeraldMatrix, "Emerald Matrix", new(8, 26, 20, 165), SKColor.Parse("#064E3B"), SKColor.Parse("#10B981"), SKColor.Parse("#34D399"), SKColor.Parse("#047857"), SKColor.Parse("#059669"), SKColor.Parse("#FFFFFF"), SKColor.Parse("#34D399")),
        new(SaturnButtonTheme.MatteStealth, "Matte Stealth", new(18, 20, 26, 175), SKColor.Parse("#272A35"), SKColor.Parse("#323644"), SKColor.Parse("#3F4454"), SKColor.Parse("#272A35"), SKColor.Parse("#1F222D"), SKColor.Parse("#E2E8F0"), SKColor.Parse("#94A3B8")),
    ];

    public static SaturnButtonThemePalette GetPalette(SaturnButtonTheme theme)
        => AllButtonThemes.FirstOrDefault(t => t.Theme == theme) ?? AllButtonThemes[0];

    private SaturnButtonTheme _theme = SaturnButtonTheme.Model2RoundRgb;
    private SaturnBezelStyle _bezelStyle = SaturnBezelStyle.GlassDeck;
    private SaturnPadType _padType = SaturnPadType.Standard6Btn;
    private float _opacity = 0.88f;
    private float _scale = 1.0f;
    private bool _showButtons = true;
    private bool _showShoulders = true;
    private bool _isStvArcade = false;
    private SaturnLeftControlMode _leftControlMode = SaturnLeftControlMode.DpadOrLever;
    private Rect _viewportRect;
    private uint _visualMask;
    private uint _pointerMask;
    private bool _pointerDown;
    private bool _draggingStick;
    private bool _draggingFloating;
    private Point? _floatingAnchor;
    private Point _floatingKnob;
    private float _targetStickX;
    private float _targetStickY;
    private float _animStickX;
    private float _animStickY;
    private readonly Dictionary<SaturnKeyMask, float> _animPress = new();
    private readonly DispatcherTimer _animTimer;
    private List<SaturnTouchHitbox> _hitboxes = [];

    public event Action<uint>? PointerMaskChanged;
    public event Action<short, short>? TouchAnalogChanged;

    public SaturnTouchOverlayControl()
    {
        Cursor = new Cursor(StandardCursorType.Hand);
        _animTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(16) };
        _animTimer.Tick += OnAnimTick;
    }

    public void Configure(
        SaturnButtonTheme theme,
        SaturnBezelStyle bezelStyle,
        SaturnPadType padType,
        float opacity,
        float scale,
        bool showButtons,
        Rect viewportRect,
        bool showShoulders = true,
        bool isStvArcade = false,
        SaturnLeftControlMode leftControlMode = SaturnLeftControlMode.DpadOrLever)
    {
        _theme = theme;
        _bezelStyle = bezelStyle;
        _padType = padType;
        _opacity = Math.Clamp(opacity, 0.1f, 1.0f);
        _scale = Math.Clamp(scale, 0.5f, 2.0f);
        _showButtons = showButtons;
        _showShoulders = showShoulders;
        _isStvArcade = isStvArcade;
        _leftControlMode = (isStvArcade && leftControlMode == SaturnLeftControlMode.VirtualStick)
            ? SaturnLeftControlMode.DpadOrLever
            : leftControlMode;
        if (_leftControlMode != SaturnLeftControlMode.FloatingStick)
        {
            _draggingFloating = false;
            _floatingAnchor = null;
        }
        _viewportRect = viewportRect;
        _hitboxes = ComputeHitboxes((int)Bounds.Width, (int)Bounds.Height, _scale, _showButtons, _showShoulders, _isStvArcade);
        InvalidateVisual();
    }

    public void SetVisualPressedMask(uint mask)
    {
        if (_visualMask != mask)
        {
            _visualMask = mask;
            EnsureAnimTimer();
            InvalidateVisual();
        }
    }

    private void EnsureAnimTimer()
    {
        if (!_animTimer.IsEnabled) _animTimer.Start();
    }

    private void OnAnimTick(object? sender, EventArgs e)
    {
        uint active = _visualMask | _pointerMask;
        bool anyMoving = false;
        foreach (var hb in _hitboxes)
        {
            float target = (active & (uint)hb.Key) != 0 ? 1f : 0f;
            float cur = _animPress.TryGetValue(hb.Key, out float v) ? v : 0f;
            float next = cur + (target - cur) * 0.36f;
            if (MathF.Abs(target - next) < 0.015f) next = target;
            else anyMoving = true;
            _animPress[hb.Key] = next;
        }

        float nextSx = _animStickX + (_targetStickX - _animStickX) * 0.40f;
        float nextSy = _animStickY + (_targetStickY - _animStickY) * 0.40f;
        if (MathF.Abs(_targetStickX - nextSx) < 0.015f) nextSx = _targetStickX;
        else anyMoving = true;
        if (MathF.Abs(_targetStickY - nextSy) < 0.015f) nextSy = _targetStickY;
        else anyMoving = true;
        _animStickX = nextSx;
        _animStickY = nextSy;

        InvalidateVisual();
        if (!anyMoving && active == 0 && MathF.Abs(_animStickX) < 0.01f && MathF.Abs(_animStickY) < 0.01f)
        {
            _animTimer.Stop();
        }
    }

    public static (Point Center, double Radius) ComputeAnalogWell(int w, int h, float scale)
    {
        double s = Math.Clamp(scale, 0.5, 2.0);
        double deckH = Math.Clamp(h * 0.22 * s, 84, 175);
        double cy = h - deckH * 0.50;
        double dpadR = Math.Clamp(deckH * 0.38, 26, 56);
        double dpadCx = Math.Clamp(w * 0.095, dpadR + 16, 148);
        return (new Point(dpadCx, cy), dpadR);
    }

    public static List<SaturnTouchHitbox> ComputeHitboxes(int w, int h, float scale, bool showButtons, bool showShoulders = true, bool isStvArcade = false)
    {
        var list = new List<SaturnTouchHitbox>();
        if (!showButtons || w < 140 || h < 140) return list;

        double s = Math.Clamp(scale, 0.5, 2.0);
        double deckH = Math.Clamp(h * 0.22 * s, 84, 175);
        double cy = h - deckH * 0.50;

        // D-Pad on left
        double dpadR = Math.Clamp(deckH * 0.34, 24, 50);
        double dpadCx = Math.Clamp(w * 0.09, dpadR + 16, 140);
        double arm = dpadR * 0.72;
        list.Add(new(SaturnKeyMask.Up, new Rect(dpadCx - arm * 0.5, cy - dpadR, arm, arm), "^"));
        list.Add(new(SaturnKeyMask.Down, new Rect(dpadCx - arm * 0.5, cy + dpadR - arm, arm, arm), "v"));
        list.Add(new(SaturnKeyMask.Left, new Rect(dpadCx - dpadR, cy - arm * 0.5, arm, arm), "<"));
        list.Add(new(SaturnKeyMask.Right, new Rect(dpadCx + dpadR - arm, cy - arm * 0.5, arm, arm), ">"));

        // 6-Button Saturn Diamond/Arc on right: Top row X Y Z, Bottom row A B C
        double btnR = Math.Clamp(deckH * 0.155, 13, 24);
        double gapX = btnR * 2.35;
        double rightCx = w - Math.Clamp(w * 0.125, gapX * 1.4 + 24, 210);
        double topY = cy - btnR * 1.15;
        double botY = cy + btnR * 1.15;

        if (isStvArcade)
        {
            list.Add(new(SaturnKeyMask.X, new Rect(rightCx - gapX * 0.55 - btnR, topY - btnR + 2, btnR * 2, btnR * 2), "4"));
            list.Add(new(SaturnKeyMask.Y, new Rect(rightCx + gapX * 0.55 - btnR, topY - btnR + 2, btnR * 2, btnR * 2), "5"));
            list.Add(new(SaturnKeyMask.A, new Rect(rightCx - gapX - btnR, botY - btnR + 2, btnR * 2, btnR * 2), "1"));
            list.Add(new(SaturnKeyMask.B, new Rect(rightCx - btnR, botY - btnR - 3, btnR * 2, btnR * 2), "2"));
            list.Add(new(SaturnKeyMask.C, new Rect(rightCx + gapX - btnR, botY - btnR + 2, btnR * 2, btnR * 2), "3"));
        }
        else
        {
            list.Add(new(SaturnKeyMask.X, new Rect(rightCx - gapX - btnR, topY - btnR + 4, btnR * 2, btnR * 2), "X"));
            list.Add(new(SaturnKeyMask.Y, new Rect(rightCx - btnR, topY - btnR - 2, btnR * 2, btnR * 2), "Y"));
            list.Add(new(SaturnKeyMask.Z, new Rect(rightCx + gapX - btnR, topY - btnR + 4, btnR * 2, btnR * 2), "Z"));

            list.Add(new(SaturnKeyMask.A, new Rect(rightCx - gapX - btnR, botY - btnR + 2, btnR * 2, btnR * 2), "A"));
            list.Add(new(SaturnKeyMask.B, new Rect(rightCx - btnR, botY - btnR - 3, btnR * 2, btnR * 2), "B"));
            list.Add(new(SaturnKeyMask.C, new Rect(rightCx + gapX - btnR, botY - btnR + 2, btnR * 2, btnR * 2), "C"));
        }

        // Start (1P in ST-V) + Coin in center-bottom
        double pillW = Math.Clamp(64 * s, 48, 88);
        double pillH = Math.Clamp(20 * s, 16, 26);
        if (isStvArcade)
        {
            list.Add(new(SaturnKeyMask.L, new Rect(w * 0.5 - pillW - 6, h - pillH - 12, pillW, pillH), "COIN"));
            list.Add(new(SaturnKeyMask.Start, new Rect(w * 0.5 + 6, h - pillH - 12, pillW, pillH), "1P"));
        }
        else
        {
            list.Add(new(SaturnKeyMask.Start, new Rect(w * 0.5 - pillW * 0.5, h - pillH - 12, pillW, pillH), "START"));
        }

        // L & R triggers above deck (Saturn only; hidden for ST-V arcade)
        if (showShoulders && !isStvArcade)
        {
            double trigW = Math.Clamp(72 * s, 52, 96);
            double trigH = Math.Clamp(24 * s, 18, 30);
            double trigY = h - deckH - trigH * 0.45;
            list.Add(new(SaturnKeyMask.L, new Rect(18, trigY, trigW, trigH), "L"));
            list.Add(new(SaturnKeyMask.R, new Rect(w - trigW - 18, trigY, trigW, trigH), "R"));
        }

        return list;
    }

    protected override void OnSizeChanged(SizeChangedEventArgs e)
    {
        base.OnSizeChanged(e);
        _hitboxes = ComputeHitboxes((int)e.NewSize.Width, (int)e.NewSize.Height, _scale, _showButtons, _showShoulders, _isStvArcade);
    }

    protected override void OnPointerPressed(PointerPressedEventArgs e)
    {
        base.OnPointerPressed(e);
        if (!_showButtons) return;
        _pointerDown = true;
        e.Pointer.Capture(this);
        var p = e.GetPosition(this);
        bool hitButton = false;
        foreach (var hb in _hitboxes)
        {
            bool isDpad = hb.Key is SaturnKeyMask.Up or SaturnKeyMask.Down or SaturnKeyMask.Left or SaturnKeyMask.Right;
            if (_leftControlMode == SaturnLeftControlMode.FloatingStick && isDpad) continue;
            if (hb.Bounds.Contains(p))
            {
                hitButton = true;
                break;
            }
        }
        if (_leftControlMode == SaturnLeftControlMode.FloatingStick && !hitButton && p.X <= Bounds.Width * 0.5)
        {
            _draggingFloating = true;
            _floatingAnchor = p;
            _floatingKnob = p;
        }
        else if (_padType == SaturnPadType.Analog3D || _leftControlMode == SaturnLeftControlMode.VirtualStick)
        {
            var (center, rad) = ComputeAnalogWell((int)Bounds.Width, (int)Bounds.Height, _scale);
            double dx = p.X - center.X;
            double dy = p.Y - center.Y;
            if (Math.Sqrt(dx * dx + dy * dy) <= rad * 1.25)
            {
                _draggingStick = true;
            }
        }
        UpdatePointer(p);
        EnsureAnimTimer();
        e.Handled = true;
    }

    protected override void OnPointerMoved(PointerEventArgs e)
    {
        base.OnPointerMoved(e);
        if (_pointerDown)
        {
            UpdatePointer(e.GetPosition(this));
        }
    }

    protected override void OnPointerReleased(PointerReleasedEventArgs e)
    {
        base.OnPointerReleased(e);
        if (e.Pointer.Captured == this)
        {
            e.Pointer.Capture(null);
        }
        ReleaseAll();
        e.Handled = true;
    }

    protected override void OnPointerCaptureLost(PointerCaptureLostEventArgs e)
    {
        base.OnPointerCaptureLost(e);
        ReleaseAll();
    }

    private void UpdatePointer(Point p)
    {
        uint mask = 0;
        if (_draggingFloating && _leftControlMode == SaturnLeftControlMode.FloatingStick && _floatingAnchor is Point anchor)
        {
            double maxR = Math.Max(28.0, Math.Min(Bounds.Width, Bounds.Height) * 0.14);
            double dx = p.X - anchor.X;
            double dy = p.Y - anchor.Y;
            double dist = Math.Sqrt(dx * dx + dy * dy);
            if (dist > maxR && dist > 0.001)
            {
                dx = dx * maxR / dist;
                dy = dy * maxR / dist;
            }
            _floatingKnob = new Point(anchor.X + dx, anchor.Y + dy);
            float nx = (float)(dx / maxR);
            float ny = (float)(dy / maxR);
            _targetStickX = nx;
            _targetStickY = ny;
            const float thresh = 0.24f;
            if (nx < -thresh) mask |= (uint)SaturnKeyMask.Left;
            if (nx > thresh) mask |= (uint)SaturnKeyMask.Right;
            if (ny < -thresh) mask |= (uint)SaturnKeyMask.Up;
            if (ny > thresh) mask |= (uint)SaturnKeyMask.Down;
            short ax = (short)Math.Clamp(Math.Round(nx * 32767f), -32768, 32767);
            short ay = (short)Math.Clamp(Math.Round(ny * 32767f), -32768, 32767);
            TouchAnalogChanged?.Invoke(ax, ay);
        }
        else if (_draggingStick && (_padType == SaturnPadType.Analog3D || _leftControlMode == SaturnLeftControlMode.VirtualStick))
        {
            var (center, rad) = ComputeAnalogWell((int)Bounds.Width, (int)Bounds.Height, _scale);
            double maxR = Math.Max(8.0, rad * 0.72);
            double dx = p.X - center.X;
            double dy = p.Y - center.Y;
            double dist = Math.Sqrt(dx * dx + dy * dy);
            if (dist > maxR)
            {
                dx = dx * maxR / dist;
                dy = dy * maxR / dist;
            }
            _targetStickX = (float)(dx / maxR);
            _targetStickY = (float)(dy / maxR);
            short ax = (short)Math.Clamp(Math.Round(_targetStickX * 32767f), -32768, 32767);
            short ay = (short)Math.Clamp(Math.Round(_targetStickY * 32767f), -32768, 32767);
            TouchAnalogChanged?.Invoke(ax, ay);
            const float dThresh = 0.28f;
            if (_leftControlMode == SaturnLeftControlMode.VirtualStick && _padType != SaturnPadType.Analog3D)
            {
                if (_targetStickX < -dThresh) mask |= (uint)SaturnKeyMask.Left;
                if (_targetStickX > dThresh) mask |= (uint)SaturnKeyMask.Right;
                if (_targetStickY < -dThresh) mask |= (uint)SaturnKeyMask.Up;
                if (_targetStickY > dThresh) mask |= (uint)SaturnKeyMask.Down;
            }
        }

        foreach (var hb in _hitboxes)
        {
            bool isDpad = hb.Key is SaturnKeyMask.Up or SaturnKeyMask.Down or SaturnKeyMask.Left or SaturnKeyMask.Right;
            if ((_draggingStick || _leftControlMode == SaturnLeftControlMode.FloatingStick) && isDpad) continue;
            if (hb.Bounds.Contains(p)) mask |= (uint)hb.Key;
        }
        if (mask != _pointerMask)
        {
            _pointerMask = mask;
            PointerMaskChanged?.Invoke(_pointerMask);
            EnsureAnimTimer();
            InvalidateVisual();
        }
        if (_padType == SaturnPadType.Analog3D && !_draggingStick && !_draggingFloating)
        {
            short ax = (short)(((mask & (uint)SaturnKeyMask.Right) != 0 ? 32767 : 0) - ((mask & (uint)SaturnKeyMask.Left) != 0 ? 32767 : 0));
            short ay = (short)(((mask & (uint)SaturnKeyMask.Down) != 0 ? 32767 : 0) - ((mask & (uint)SaturnKeyMask.Up) != 0 ? 32767 : 0));
            _targetStickX = ax / 32767f;
            _targetStickY = ay / 32767f;
            TouchAnalogChanged?.Invoke(ax, ay);
        }
    }

    private void ReleaseAll()
    {
        _pointerDown = false;
        _draggingStick = false;
        _draggingFloating = false;
        _floatingAnchor = null;
        _targetStickX = 0f;
        _targetStickY = 0f;
        if (_pointerMask != 0)
        {
            _pointerMask = 0;
            PointerMaskChanged?.Invoke(0);
        }
        TouchAnalogChanged?.Invoke(0, 0);
        EnsureAnimTimer();
        InvalidateVisual();
    }

    public override void Render(Avalonia.Media.DrawingContext context)
    {
        int w = (int)Math.Round(Bounds.Width);
        int h = (int)Math.Round(Bounds.Height);
        if (w < 64 || h < 64) return;
        if (_bezelStyle == SaturnBezelStyle.None && !_showButtons) return;

        using var wb = RenderOverlayBitmap(
            w, h, _viewportRect, GetPalette(_theme), _bezelStyle, _padType,
            _showButtons, _showShoulders, _scale, _opacity, _visualMask | _pointerMask,
            _animStickX, _animStickY, _animPress, _isStvArcade, _leftControlMode, _floatingAnchor);
        context.DrawImage(wb, new Rect(0, 0, w, h));
    }

    public static WriteableBitmap RenderPreviewBitmap(
        int w,
        int h,
        SaturnButtonTheme theme,
        SaturnBezelStyle bezelStyle = SaturnBezelStyle.GlassDeck,
        SaturnPadType padType = SaturnPadType.Standard6Btn,
        float scale = 0.72f,
        float opacity = 0.94f,
        bool showButtons = true,
        bool showShoulders = true)
    {
        var pal = GetPalette(theme);
        var vp = new Rect(16, 10, w - 32, h * 0.45);
        return RenderOverlayBitmap(
            w, h, vp, pal, bezelStyle, padType, showButtons, showShoulders,
            scale, opacity, (uint)(SaturnKeyMask.A | SaturnKeyMask.Z),
            padType == SaturnPadType.Analog3D ? 0.35f : 0f,
            padType == SaturnPadType.Analog3D ? -0.25f : 0f,
            null);
    }

    public static WriteableBitmap RenderOverlayBitmap(
        int w,
        int h,
        Rect vp,
        SaturnButtonThemePalette pal,
        SaturnBezelStyle bezelStyle,
        SaturnPadType padType,
        bool showButtons,
        bool showShoulders,
        float scale,
        float opacity,
        uint pressedMask,
        float stickNormX = 0f,
        float stickNormY = 0f,
        IReadOnlyDictionary<SaturnKeyMask, float>? animPress = null,
        bool isStvArcade = false,
        SaturnLeftControlMode leftControlMode = SaturnLeftControlMode.DpadOrLever,
        Point? floatingAnchor = null)
    {
        var wb = new WriteableBitmap(new PixelSize(w, h), new Vector(96, 96), PixelFormat.Bgra8888, AlphaFormat.Premul);
        using var locked = wb.Lock();
        var info = new SKImageInfo(w, h, SKColorType.Bgra8888, SKAlphaType.Premul);
        using var surface = SKSurface.Create(info, locked.Address, locked.RowBytes);
        var canvas = surface.Canvas;
        canvas.Clear(SKColors.Transparent);

        byte alpha = (byte)Math.Clamp((int)(opacity * 255f), 25, 255);
        if (bezelStyle != SaturnBezelStyle.None && vp.Width > 10 && vp.Height > 10)
        {
            var r = new SKRect((float)vp.X - 3, (float)vp.Y - 3, (float)vp.Right + 3, (float)vp.Bottom + 3);
            using var stroke = new SKPaint
            {
                Style = SKPaintStyle.Stroke,
                StrokeWidth = bezelStyle is SaturnBezelStyle.SaturnNeonDeck or SaturnBezelStyle.CyberGrid ? 2.2f : 1.4f,
                Color = (bezelStyle is SaturnBezelStyle.SaturnNeonDeck or SaturnBezelStyle.CyberGrid ? pal.GlowColor : SKColor.Parse("#94A3B8")).WithAlpha(alpha),
                IsAntialias = true
            };
            canvas.DrawRoundRect(new SKRoundRect(r, 8f), stroke);
        }

        if (showButtons)
        {
            var boxes = ComputeHitboxes(w, h, scale, true, showShoulders, isStvArcade);
            using var tf = SKTypeface.FromFamilyName("Segoe UI", SKFontStyleWeight.Bold, SKFontStyleWidth.Normal, SKFontStyleSlant.Upright);

            bool isFloating = leftControlMode == SaturnLeftControlMode.FloatingStick;
            bool isStvLever = isStvArcade && !isFloating;
            bool isVirtualStick = !isStvArcade && !isFloating && (padType == SaturnPadType.Analog3D || leftControlMode == SaturnLeftControlMode.VirtualStick);

            var (wellCenter, wellR) = ComputeAnalogWell(w, h, scale);
            float dnx = stickNormX;
            float dny = stickNormY;
            if (MathF.Abs(dnx) < 0.01f && MathF.Abs(dny) < 0.01f)
            {
                dnx = ((pressedMask & (uint)SaturnKeyMask.Right) != 0 ? 1f : 0f) - ((pressedMask & (uint)SaturnKeyMask.Left) != 0 ? 1f : 0f);
                dny = ((pressedMask & (uint)SaturnKeyMask.Down) != 0 ? 1f : 0f) - ((pressedMask & (uint)SaturnKeyMask.Up) != 0 ? 1f : 0f);
            }

            if (isFloating)
            {
                float fx = floatingAnchor is Point fa ? (float)fa.X : (float)wellCenter.X;
                float fy = floatingAnchor is Point fa2 ? (float)fa2.Y : (float)wellCenter.Y;
                byte hintA = floatingAnchor != null ? (byte)Math.Clamp((int)(alpha * 0.85f), 60, 220) : (byte)Math.Clamp((int)(alpha * 0.28f), 22, 85);
                if (isStvArcade)
                {
                    DrawStvArcadeLever(canvas, fx, fy, (float)wellR, dnx, dny, pal, hintA);
                }
                else
                {
                    DrawAnalog3DThumbstick(canvas, fx, fy, (float)wellR, dnx, dny, pal, hintA);
                }
            }
            else if (isStvLever)
            {
                DrawStvArcadeLever(canvas, (float)wellCenter.X, (float)wellCenter.Y, (float)wellR, dnx, dny, pal, alpha);
            }
            else if (isVirtualStick)
            {
                DrawAnalog3DThumbstick(canvas, (float)wellCenter.X, (float)wellCenter.Y, (float)wellR, dnx, dny, pal, alpha);
            }

            foreach (var hb in boxes)
            {
                bool isDpad = hb.Key is SaturnKeyMask.Up or SaturnKeyMask.Down or SaturnKeyMask.Left or SaturnKeyMask.Right;
                if ((isFloating || isStvLever || isVirtualStick) && isDpad) continue;

                bool pressed = (pressedMask & (uint)hb.Key) != 0;
                float pressAmount = animPress != null && animPress.TryGetValue(hb.Key, out float av) ? av : (pressed ? 1f : 0f);
                float pressScale = 1.0f - 0.10f * pressAmount;

                var rawR = new SKRect((float)hb.Bounds.X, (float)hb.Bounds.Y, (float)hb.Bounds.Right, (float)hb.Bounds.Bottom);
                var r = ScaleRectCentered(rawR, pressScale);

                if (hb.Key is SaturnKeyMask.A or SaturnKeyMask.B or SaturnKeyMask.C or SaturnKeyMask.X or SaturnKeyMask.Y or SaturnKeyMask.Z)
                {
                    SKColor baseCol = hb.Key is SaturnKeyMask.A or SaturnKeyMask.B or SaturnKeyMask.C ? pal.AbcFill : pal.XyzFill;
                    SKColor fill = MixColor(baseCol, pal.GlowColor, pressAmount).WithAlpha(alpha);
                    float rad = r.Width * 0.45f;
                    if (pressAmount > 0.05f)
                    {
                        using var gp = new SKPaint { Color = pal.GlowColor.WithAlpha((byte)(160 * pressAmount)), MaskFilter = SKMaskFilter.CreateBlur(SKBlurStyle.Normal, 5f), IsAntialias = true };
                        canvas.DrawCircle(r.MidX, r.MidY, rad + 2.5f, gp);
                    }
                    using var p = new SKPaint { Color = fill, IsAntialias = true };
                    canvas.DrawCircle(r.MidX, r.MidY, rad, p);
                    using var border = new SKPaint { Style = SKPaintStyle.Stroke, StrokeWidth = 1.2f, Color = new SKColor(255, 255, 255, 130), IsAntialias = true };
                    canvas.DrawCircle(r.MidX, r.MidY, rad, border);

                    using var font = new SKFont(tf, Math.Max(9.5f, rad * 0.90f));
                    using var tp = new SKPaint { Color = pal.GlyphColor.WithAlpha(alpha), IsAntialias = true };
                    DrawCenteredGlyph(canvas, hb.Label, r.MidX, r.MidY, font, tp);
                }
                else
                {
                    SKColor baseCol = hb.Key is SaturnKeyMask.L or SaturnKeyMask.R ? pal.ShoulderFill : (hb.Key == SaturnKeyMask.Start ? pal.StartFill : pal.DpadFill);
                    SKColor fill = MixColor(baseCol, pal.GlowColor, pressAmount).WithAlpha(alpha);
                    using var p = new SKPaint { Color = fill, IsAntialias = true };
                    canvas.DrawRoundRect(new SKRoundRect(r, 6f), p);
                    using var border = new SKPaint { Style = SKPaintStyle.Stroke, StrokeWidth = pressed ? 1.6f : 1.0f, Color = new SKColor(255, 255, 255, 120), IsAntialias = true };
                    canvas.DrawRoundRect(new SKRoundRect(r, 6f), border);

                    if (isDpad)
                    {
                        using var arrowPaint = new SKPaint { Color = pal.GlyphColor.WithAlpha(alpha), Style = SKPaintStyle.Fill, IsAntialias = true };
                        DrawDpadArrowTriangle(canvas, hb.Key, r, arrowPaint);
                    }
                    else
                    {
                        using var font = new SKFont(tf, Math.Clamp(r.Height * 0.54f, 8.5f, 12.5f));
                        using var tp = new SKPaint { Color = pal.GlyphColor.WithAlpha(alpha), IsAntialias = true };
                        DrawCenteredGlyph(canvas, hb.Label, r.MidX, r.MidY, font, tp);
                    }
                }
            }
        }

        canvas.Flush();
        return wb;
    }

    private static void DrawStvArcadeLever(
        SKCanvas canvas,
        float cx,
        float cy,
        float wellR,
        float normX,
        float normY,
        SaturnButtonThemePalette pal,
        byte alpha)
    {
        using (var wellFill = new SKPaint { Color = pal.DeckFill.WithAlpha((byte)Math.Clamp((int)(alpha * 0.85f), 22, 225)), IsAntialias = true })
            canvas.DrawCircle(cx, cy, wellR, wellFill);
        using (var wellRim = new SKPaint { Style = SKPaintStyle.Stroke, StrokeWidth = 1.6f, Color = pal.GlowColor.WithAlpha((byte)(alpha * 0.65f)), IsAntialias = true })
            canvas.DrawCircle(cx, cy, wellR, wellRim);
        using (var washerFill = new SKPaint { Color = new SKColor(20, 23, 31, (byte)Math.Clamp((int)(alpha * 0.90f), 22, 235)), IsAntialias = true })
            canvas.DrawCircle(cx, cy, wellR * 0.56f, washerFill);
        using (var tickPaint = new SKPaint { Color = new SKColor(255, 255, 255, (byte)(alpha * 0.45f)), StrokeWidth = 1.4f, IsAntialias = true })
        {
            for (int deg = 0; deg < 360; deg += 45)
            {
                double rad = deg * (Math.PI / 180.0);
                float c = (float)Math.Cos(rad);
                float s = (float)Math.Sin(rad);
                canvas.DrawLine(cx + c * wellR * 0.76f, cy + s * wellR * 0.76f, cx + c * wellR * 0.94f, cy + s * wellR * 0.94f, tickPaint);
            }
        }

        float len = MathF.Sqrt(normX * normX + normY * normY);
        float ux = len > 1f ? normX / len : normX;
        float uy = len > 1f ? normY / len : normY;
        float bx = cx + ux * wellR * 0.44f;
        float by = cy + uy * wellR * 0.44f;
        float ballR = wellR * 0.42f;

        using (var shaft = new SKPaint { Style = SKPaintStyle.Stroke, StrokeWidth = MathF.Max(3.5f, wellR * 0.14f), StrokeCap = SKStrokeCap.Round, Color = new SKColor(210, 220, 232, alpha), IsAntialias = true })
            canvas.DrawLine(cx, cy, bx, by, shaft);
        using (var ball = new SKPaint { Color = new SKColor(229, 28, 35, alpha), IsAntialias = true })
            canvas.DrawCircle(bx, by, ballR, ball);
        using (var spec = new SKPaint { Color = new SKColor(255, 255, 255, (byte)(alpha * 0.68f)), IsAntialias = true })
            canvas.DrawCircle(bx - ballR * 0.30f, by - ballR * 0.32f, ballR * 0.24f, spec);
    }

    private static void DrawAnalog3DThumbstick(
        SKCanvas canvas,
        float cx,
        float cy,
        float wellR,
        float normX,
        float normY,
        SaturnButtonThemePalette pal,
        byte alpha)
    {
        // Outer recessed circular well
        using (var wellFill = new SKPaint { Color = pal.DeckFill.WithAlpha((byte)Math.Clamp((int)(alpha * 0.85f), 40, 230)), IsAntialias = true })
            canvas.DrawCircle(cx, cy, wellR, wellFill);

        using (var wellRim = new SKPaint { Style = SKPaintStyle.Stroke, StrokeWidth = 1.6f, Color = pal.GlowColor.WithAlpha((byte)(alpha * 0.65f)), IsAntialias = true })
            canvas.DrawCircle(cx, cy, wellR, wellRim);

        // Inner recessed ring
        using (var innerRing = new SKPaint { Style = SKPaintStyle.Stroke, StrokeWidth = 1.0f, Color = new SKColor(255, 255, 255, (byte)(alpha * 0.28f)), IsAntialias = true })
            canvas.DrawCircle(cx, cy, wellR * 0.72f, innerRing);

        // Cardinal ticks (N, E, S, W)
        using (var tickPaint = new SKPaint { Color = pal.GlowColor.WithAlpha((byte)(alpha * 0.75f)), StrokeWidth = 1.6f, StrokeCap = SKStrokeCap.Round, IsAntialias = true })
        {
            float r0 = wellR * 0.78f;
            float r1 = wellR * 0.94f;
            canvas.DrawLine(cx, cy - r0, cx, cy - r1, tickPaint);
            canvas.DrawLine(cx, cy + r0, cx, cy + r1, tickPaint);
            canvas.DrawLine(cx - r0, cy, cx - r1, cy, tickPaint);
            canvas.DrawLine(cx + r0, cy, cx + r1, cy, tickPaint);
        }

        // Thumbstick shaft & dish
        float maxTravel = wellR * 0.52f;
        float kx = cx + Math.Clamp(normX, -1f, 1f) * maxTravel;
        float ky = cy + Math.Clamp(normY, -1f, 1f) * maxTravel;
        float knobR = wellR * 0.48f;
        bool deflected = MathF.Abs(normX) > 0.04f || MathF.Abs(normY) > 0.04f;

        if (deflected)
        {
            using var glow = new SKPaint { Color = pal.GlowColor.WithAlpha((byte)(alpha * 0.55f)), MaskFilter = SKMaskFilter.CreateBlur(SKBlurStyle.Normal, 5f), IsAntialias = true };
            canvas.DrawCircle(kx, ky, knobR + 2f, glow);
        }

        using (var knobFill = new SKPaint { Color = (deflected ? MixColor(pal.DpadFill, pal.GlowColor, 0.45f) : pal.DpadFill).WithAlpha(alpha), IsAntialias = true })
            canvas.DrawCircle(kx, ky, knobR, knobFill);

        using (var knobRim = new SKPaint { Style = SKPaintStyle.Stroke, StrokeWidth = 1.4f, Color = new SKColor(255, 255, 255, (byte)(alpha * 0.65f)), IsAntialias = true })
            canvas.DrawCircle(kx, ky, knobR, knobRim);

        // Concentric grip rings inside Saturn 3D thumbstick dish
        using (var gripPaint = new SKPaint { Style = SKPaintStyle.Stroke, StrokeWidth = 1.0f, Color = pal.GlyphColor.WithAlpha((byte)(alpha * 0.38f)), IsAntialias = true })
        {
            canvas.DrawCircle(kx, ky, knobR * 0.68f, gripPaint);
            canvas.DrawCircle(kx, ky, knobR * 0.36f, gripPaint);
        }
    }

    private static SKRect ScaleRectCentered(SKRect r, float scale)
    {
        if (MathF.Abs(scale - 1f) < 0.001f) return r;
        float hw = r.Width * 0.5f * scale;
        float hh = r.Height * 0.5f * scale;
        return new SKRect(r.MidX - hw, r.MidY - hh, r.MidX + hw, r.MidY + hh);
    }

    private static SKColor MixColor(SKColor a, SKColor b, float t) => new(
        (byte)(a.Red + (b.Red - a.Red) * t),
        (byte)(a.Green + (b.Green - a.Green) * t),
        (byte)(a.Blue + (b.Blue - a.Blue) * t),
        (byte)(a.Alpha + (b.Alpha - a.Alpha) * t));

    private static void DrawCenteredGlyph(SKCanvas canvas, string text, float cx, float cy, SKFont font, SKPaint paint)
    {
        font.MeasureText(text, out SKRect bounds);
        float x = cx - (bounds.Left + bounds.Right) * 0.5f;
        float y = cy - (bounds.Top + bounds.Bottom) * 0.5f;
        canvas.DrawText(text, x, y, SKTextAlign.Left, font, paint);
    }

    private static void DrawDpadArrowTriangle(SKCanvas canvas, SaturnKeyMask dir, SKRect r, SKPaint paint)
    {
        float cx = r.MidX;
        float cy = r.MidY;
        float triH = MathF.Min(r.Width, r.Height) * 0.42f;
        float halfH = triH * 0.5f;
        float halfBase = triH * 0.57735027f;

        using var path = new SKPath();
        switch (dir)
        {
            case SaturnKeyMask.Up:
                path.MoveTo(cx, cy - halfH);
                path.LineTo(cx + halfBase, cy + halfH);
                path.LineTo(cx - halfBase, cy + halfH);
                break;
            case SaturnKeyMask.Down:
                path.MoveTo(cx, cy + halfH);
                path.LineTo(cx + halfBase, cy - halfH);
                path.LineTo(cx - halfBase, cy - halfH);
                break;
            case SaturnKeyMask.Left:
                path.MoveTo(cx - halfH, cy);
                path.LineTo(cx + halfH, cy - halfBase);
                path.LineTo(cx + halfH, cy + halfBase);
                break;
            case SaturnKeyMask.Right:
                path.MoveTo(cx + halfH, cy);
                path.LineTo(cx - halfH, cy - halfBase);
                path.LineTo(cx - halfH, cy + halfBase);
                break;
        }
        path.Close();
        canvas.DrawPath(path, paint);
    }
}
