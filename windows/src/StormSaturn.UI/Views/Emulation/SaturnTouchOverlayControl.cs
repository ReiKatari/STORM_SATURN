// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Media.Imaging;
using Avalonia.Platform;
using SkiaSharp;
using StormSaturn.Core.Configuration;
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
);

public readonly record struct SaturnTouchHitbox(SaturnKeyMask Key, Rect Bounds, string Label);

/// <summary>
/// Optional on-screen Sega Saturn 6-Button / 3D Control Pad touch overlay with 34 button themes.
/// Strictly captures pointer (e.Pointer.Capture(this)) so buttons never stick when dragging off-edge.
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
        new(SaturnButtonTheme.Model2RoundRgb, "Model 2 Round RGB", new(20, 22, 32, 160), SKColor.Parse("#475569"), SKColor.Parse("#22C55E"), SKColor.Parse("#EAB308"), SKColor.Parse("#3B82F6"), SKColor.Parse("#EF4444"), SKColor.Parse("#FFFFFF"), SKColor.Parse("#22C55E")),
        new(SaturnButtonTheme.SkeletonTranslucent, "Skeleton Translucent", new(100, 116, 139, 105), new(148, 163, 184, 150), new(56, 189, 248, 160), new(167, 139, 250, 150), new(203, 213, 225, 140), new(250, 204, 21, 160), SKColor.Parse("#FFFFFF"), SKColor.Parse("#38BDF8")),
        new(SaturnButtonTheme.DerbySmokeClear, "Derby Smoke Clear", new(51, 65, 85, 115), new(71, 85, 105, 160), new(34, 197, 94, 160), new(234, 179, 8, 150), new(100, 116, 139, 150), new(16, 185, 129, 160), SKColor.Parse("#FFFFFF"), SKColor.Parse("#4ADE80")),
        new(SaturnButtonTheme.ThreeDPadAnalog, "3D Control Pad Analog", new(16, 20, 30, 165), SKColor.Parse("#1E293B"), SKColor.Parse("#3B82F6"), SKColor.Parse("#6366F1"), SKColor.Parse("#334155"), SKColor.Parse("#475569"), SKColor.Parse("#F8FAFC"), SKColor.Parse("#60A5FA")),
        new(SaturnButtonTheme.VirtuaStickArcade, "Virtua Stick Arcade", new(28, 32, 42, 165), SKColor.Parse("#E11D48"), SKColor.Parse("#FACC15"), SKColor.Parse("#38BDF8"), SKColor.Parse("#CBD5E1"), SKColor.Parse("#22C55E"), SKColor.Parse("#0F172A"), SKColor.Parse("#FACC15")),
        new(SaturnButtonTheme.TwinStickCyber, "Twin Stick Cyber", new(12, 16, 28, 165), SKColor.Parse("#0EA5E9"), SKColor.Parse("#06B6D4"), SKColor.Parse("#A855F7"), SKColor.Parse("#1E293B"), SKColor.Parse("#EC4899"), SKColor.Parse("#FFFFFF"), SKColor.Parse("#00F0FF")),
        new(SaturnButtonTheme.VSaturnTealGold, "V-Saturn Teal Gold", new(18, 34, 38, 160), SKColor.Parse("#115E59"), SKColor.Parse("#14B8A6"), SKColor.Parse("#F59E0B"), SKColor.Parse("#0F766E"), SKColor.Parse("#D97706"), SKColor.Parse("#FFFFFF"), SKColor.Parse("#2DD4BF")),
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
    private Rect _viewportRect;
    private uint _visualMask;
    private uint _pointerMask;
    private bool _pointerDown;
    private List<SaturnTouchHitbox> _hitboxes = [];

    public event Action<uint>? PointerMaskChanged;
    public event Action<short, short>? TouchAnalogChanged;

    public SaturnTouchOverlayControl()
    {
        Cursor = new Cursor(StandardCursorType.Hand);
    }

    public void Configure(
        SaturnButtonTheme theme,
        SaturnBezelStyle bezelStyle,
        SaturnPadType padType,
        float opacity,
        float scale,
        bool showButtons,
        Rect viewportRect)
    {
        _theme = theme;
        _bezelStyle = bezelStyle;
        _padType = padType;
        _opacity = Math.Clamp(opacity, 0.1f, 1.0f);
        _scale = Math.Clamp(scale, 0.5f, 2.0f);
        _showButtons = showButtons;
        _viewportRect = viewportRect;
        _hitboxes = ComputeHitboxes((int)Bounds.Width, (int)Bounds.Height, _scale, _showButtons);
        InvalidateVisual();
    }

    public void SetVisualPressedMask(uint mask)
    {
        if (_visualMask != mask)
        {
            _visualMask = mask;
            InvalidateVisual();
        }
    }

    public static List<SaturnTouchHitbox> ComputeHitboxes(int w, int h, float scale, bool showButtons)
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

        list.Add(new(SaturnKeyMask.X, new Rect(rightCx - gapX - btnR, topY - btnR + 4, btnR * 2, btnR * 2), "X"));
        list.Add(new(SaturnKeyMask.Y, new Rect(rightCx - btnR, topY - btnR - 2, btnR * 2, btnR * 2), "Y"));
        list.Add(new(SaturnKeyMask.Z, new Rect(rightCx + gapX - btnR, topY - btnR + 4, btnR * 2, btnR * 2), "Z"));

        list.Add(new(SaturnKeyMask.A, new Rect(rightCx - gapX - btnR, botY - btnR + 2, btnR * 2, btnR * 2), "A"));
        list.Add(new(SaturnKeyMask.B, new Rect(rightCx - btnR, botY - btnR - 3, btnR * 2, btnR * 2), "B"));
        list.Add(new(SaturnKeyMask.C, new Rect(rightCx + gapX - btnR, botY - btnR + 2, btnR * 2, btnR * 2), "C"));

        // Start in center-bottom
        double pillW = Math.Clamp(64 * s, 48, 88);
        double pillH = Math.Clamp(20 * s, 16, 26);
        list.Add(new(SaturnKeyMask.Start, new Rect(w * 0.5 - pillW * 0.5, h - pillH - 12, pillW, pillH), "START"));

        // L & R triggers above deck
        double trigW = Math.Clamp(72 * s, 52, 96);
        double trigH = Math.Clamp(24 * s, 18, 30);
        double trigY = h - deckH - trigH * 0.45;
        list.Add(new(SaturnKeyMask.L, new Rect(18, trigY, trigW, trigH), "L"));
        list.Add(new(SaturnButtonTheme.JpGrayClassic == 0 ? SaturnKeyMask.R : SaturnKeyMask.R, new Rect(w - trigW - 18, trigY, trigW, trigH), "R"));

        return list;
    }

    protected override void OnSizeChanged(SizeChangedEventArgs e)
    {
        base.OnSizeChanged(e);
        _hitboxes = ComputeHitboxes((int)e.NewSize.Width, (int)e.NewSize.Height, _scale, _showButtons);
    }

    protected override void OnPointerPressed(PointerPressedEventArgs e)
    {
        base.OnPointerPressed(e);
        if (!_showButtons) return;
        _pointerDown = true;
        e.Pointer.Capture(this);
        UpdatePointer(e.GetPosition(this));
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
        foreach (var hb in _hitboxes)
        {
            if (hb.Bounds.Contains(p)) mask |= (uint)hb.Key;
        }
        if (mask != _pointerMask)
        {
            _pointerMask = mask;
            PointerMaskChanged?.Invoke(_pointerMask);
            InvalidateVisual();
        }
        if (_padType == SaturnPadType.Analog3D)
        {
            short ax = (short)(((mask & (uint)SaturnKeyMask.Right) != 0 ? 32767 : 0) - ((mask & (uint)SaturnKeyMask.Left) != 0 ? 32767 : 0));
            short ay = (short)(((mask & (uint)SaturnKeyMask.Down) != 0 ? 32767 : 0) - ((mask & (uint)SaturnKeyMask.Up) != 0 ? 32767 : 0));
            TouchAnalogChanged?.Invoke(ax, ay);
        }
    }

    private void ReleaseAll()
    {
        _pointerDown = false;
        if (_pointerMask != 0)
        {
            _pointerMask = 0;
            PointerMaskChanged?.Invoke(0);
            InvalidateVisual();
        }
        TouchAnalogChanged?.Invoke(0, 0);
    }

    public override void Render(Avalonia.Media.DrawingContext context)
    {
        int w = (int)Math.Round(Bounds.Width);
        int h = (int)Math.Round(Bounds.Height);
        if (w < 64 || h < 64) return;
        if (_bezelStyle == SaturnBezelStyle.None && !_showButtons) return;

        using var wb = RenderOverlayBitmap(w, h, _viewportRect, GetPalette(_theme), _bezelStyle, _showButtons, _scale, _opacity, _visualMask | _pointerMask);
        context.DrawImage(wb, new Rect(0, 0, w, h));
    }

    public static WriteableBitmap RenderPreviewBitmap(int w, int h, SaturnButtonTheme theme)
    {
        var pal = GetPalette(theme);
        var vp = new Rect(16, 10, w - 32, h * 0.45);
        return RenderOverlayBitmap(w, h, vp, pal, SaturnBezelStyle.GlassDeck, true, 0.72f, 0.94f, (uint)(SaturnKeyMask.A | SaturnKeyMask.Z));
    }

    public static WriteableBitmap RenderOverlayBitmap(
        int w,
        int h,
        Rect vp,
        SaturnButtonThemePalette pal,
        SaturnBezelStyle bezelStyle,
        bool showButtons,
        float scale,
        float opacity,
        uint pressedMask)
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
            var boxes = ComputeHitboxes(w, h, scale, true);
            using var tf = SKTypeface.FromFamilyName("Segoe UI", SKFontStyleWeight.Bold, SKFontStyleWidth.Normal, SKFontStyleSlant.Upright);

            foreach (var hb in boxes)
            {
                bool pressed = (pressedMask & (uint)hb.Key) != 0;
                var r = new SKRect((float)hb.Bounds.X, (float)hb.Bounds.Y, (float)hb.Bounds.Right, (float)hb.Bounds.Bottom);
                if (hb.Key is SaturnKeyMask.A or SaturnKeyMask.B or SaturnKeyMask.C or SaturnKeyMask.X or SaturnKeyMask.Y or SaturnKeyMask.Z)
                {
                    SKColor baseCol = hb.Key is SaturnKeyMask.A or SaturnKeyMask.B or SaturnKeyMask.C ? pal.AbcFill : pal.XyzFill;
                    SKColor fill = (pressed ? pal.GlowColor : baseCol).WithAlpha(alpha);
                    float rad = r.Width * 0.45f;
                    if (pressed)
                    {
                        using var gp = new SKPaint { Color = pal.GlowColor.WithAlpha(160), MaskFilter = SKMaskFilter.CreateBlur(SKBlurStyle.Normal, 5f), IsAntialias = true };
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
                    SKColor fill = (pressed ? pal.GlowColor : baseCol).WithAlpha(alpha);
                    using var p = new SKPaint { Color = fill, IsAntialias = true };
                    canvas.DrawRoundRect(new SKRoundRect(r, 6f), p);
                    using var border = new SKPaint { Style = SKPaintStyle.Stroke, StrokeWidth = pressed ? 1.6f : 1.0f, Color = new SKColor(255, 255, 255, 120), IsAntialias = true };
                    canvas.DrawRoundRect(new SKRoundRect(r, 6f), border);

                    if (hb.Key is SaturnKeyMask.Up or SaturnKeyMask.Down or SaturnKeyMask.Left or SaturnKeyMask.Right)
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
