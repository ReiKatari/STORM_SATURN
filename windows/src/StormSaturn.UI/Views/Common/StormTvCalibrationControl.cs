// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Runtime.InteropServices;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Platform;
using Avalonia.Threading;
using SkiaSharp;
using StormSaturn.Core.Localization;
using StormSaturn.UI.Common;

namespace StormSaturn.UI.Views.Common;

public enum TvCalibrationModeKind
{
    Off,
    WhiteSnow,
    Ueit,
    Tit0249,
    Smpte,
    Pm5544,
    Ebu,
    Fubk,
    IndianHead,
}

public static class TvCalibrationModes
{
    public static readonly TvCalibrationModeKind[] Selectable =
    [
        TvCalibrationModeKind.WhiteSnow,
        TvCalibrationModeKind.Ueit,
        TvCalibrationModeKind.Tit0249,
        TvCalibrationModeKind.Smpte,
        TvCalibrationModeKind.Pm5544,
        TvCalibrationModeKind.Ebu,
        TvCalibrationModeKind.Fubk,
        TvCalibrationModeKind.IndianHead,
    ];

    public static string ToId(TvCalibrationModeKind mode) => mode switch
    {
        TvCalibrationModeKind.WhiteSnow => "white_snow",
        TvCalibrationModeKind.Ueit => "ueit",
        TvCalibrationModeKind.Tit0249 => "tit_0249",
        TvCalibrationModeKind.Smpte => "smpte",
        TvCalibrationModeKind.Pm5544 => "pm5544",
        TvCalibrationModeKind.Ebu => "ebu",
        TvCalibrationModeKind.Fubk => "fubk",
        TvCalibrationModeKind.IndianHead => "indian_head",
        _ => "off",
    };

    public static TvCalibrationModeKind FromId(string? id) => (id ?? string.Empty).Trim().ToLowerInvariant() switch
    {
        "white_snow" => TvCalibrationModeKind.WhiteSnow,
        "ueit" => TvCalibrationModeKind.Ueit,
        "tit_0249" => TvCalibrationModeKind.Tit0249,
        "smpte" => TvCalibrationModeKind.Smpte,
        "pm5544" => TvCalibrationModeKind.Pm5544,
        "ebu" => TvCalibrationModeKind.Ebu,
        "fubk" => TvCalibrationModeKind.Fubk,
        "indian_head" => TvCalibrationModeKind.IndianHead,
        _ => TvCalibrationModeKind.Off,
    };

    public static TvCalibrationModeKind Next(TvCalibrationModeKind current)
    {
        int idx = Array.IndexOf(Selectable, current);
        return idx < 0 ? Selectable[0] : Selectable[(idx + 1) % Selectable.Length];
    }

    public static TvCalibrationModeKind Prev(TvCalibrationModeKind current)
    {
        int idx = Array.IndexOf(Selectable, current);
        return idx < 0 ? Selectable[0] : Selectable[(idx - 1 + Selectable.Length) % Selectable.Length];
    }

    public static string Label(TvCalibrationModeKind mode) => mode switch
    {
        TvCalibrationModeKind.Off => LocalizationService.T("TvModeOff"),
        TvCalibrationModeKind.WhiteSnow => LocalizationService.T("TvModeWhiteSnow"),
        TvCalibrationModeKind.Ueit => LocalizationService.T("TvModeUeit"),
        TvCalibrationModeKind.Tit0249 => LocalizationService.T("TvModeTit0249"),
        TvCalibrationModeKind.Smpte => LocalizationService.T("TvModeSmpte"),
        TvCalibrationModeKind.Pm5544 => LocalizationService.T("TvModePm5544"),
        TvCalibrationModeKind.Ebu => LocalizationService.T("TvModeEbu"),
        TvCalibrationModeKind.Fubk => LocalizationService.T("TvModeFubk"),
        TvCalibrationModeKind.IndianHead => LocalizationService.T("TvModeIndianHead"),
        _ => LocalizationService.T("TvModeOff"),
    };
}

/// <summary>
/// Authentic broadcast TV test card and CRT white-snow SkiaSharp renderer (zero fake labels).
/// </summary>
public sealed class TvTestCardSkiaPainter
{
    private const int SnowW = 320;
    private const int SnowH = 240;
    private uint _rng = 0x7A35B1C9u;
    private readonly byte[] _snowBgra = new byte[SnowW * SnowH * 4];
    private static SKBitmap? s_indianHeadBmp;
    private static bool s_indianHeadLoaded;

    private static readonly SKColor[] Smpte75 =
    [
        new(191, 191, 191), new(191, 191, 0), new(0, 191, 191),
        new(0, 191, 0), new(191, 0, 191), new(191, 0, 0), new(0, 0, 191),
    ];

    private static readonly SKColor[] Ebu8 =
    [
        new(255, 255, 255), new(192, 192, 0), new(0, 192, 192), new(0, 192, 0),
        new(192, 0, 192), new(192, 0, 0), new(0, 0, 192), new(0, 0, 0),
    ];

    private static readonly SKColor[] Pm5544Colors =
    [
        new(191, 191, 0), new(0, 191, 191), new(0, 191, 0),
        new(191, 0, 191), new(191, 0, 0), new(0, 0, 191),
    ];

    private static SKBitmap? GetIndianHeadBitmap()
    {
        if (s_indianHeadLoaded) return s_indianHeadBmp;
        s_indianHeadLoaded = true;
        try
        {
            var uri = new Uri("avares://StormSaturn.UI/Assets/tv_card_indian_head.png");
            if (AssetLoader.Exists(uri))
            {
                using var stream = AssetLoader.Open(uri);
                s_indianHeadBmp = SKBitmap.Decode(stream);
                if (s_indianHeadBmp != null) return s_indianHeadBmp;
            }
        }
        catch { }

        try
        {
            string disk = Path.Combine(AppContext.BaseDirectory, "assets", "tv_card_indian_head.png");
            if (File.Exists(disk))
            {
                s_indianHeadBmp = SKBitmap.Decode(disk);
            }
        }
        catch { }
        return s_indianHeadBmp;
    }

    public void AdvanceSnowFrame()
    {
        uint x = _rng;
        int i = 0;
        for (int y = 0; y < SnowH; y++)
        {
            int band = ((y + (int)(x & 15)) & 31) < 3 ? 18 : 0;
            for (int px = 0; px < SnowW; px++)
            {
                x ^= x << 13;
                x ^= x >> 17;
                x ^= x << 5;
                int v = (int)((x >> 24) & 0xFF);
                if (band > 0) v = Math.Clamp(v + band, 0, 255);
                byte b = (byte)v;
                _snowBgra[i++] = b;
                _snowBgra[i++] = b;
                _snowBgra[i++] = b;
                _snowBgra[i++] = 255;
            }
        }
        _rng = x == 0 ? 0x7A35B1C9u : x;
    }

    public WriteableBitmap RenderToBitmap(TvCalibrationModeKind mode, int width, int height)
    {
        int w = Math.Max(64, width);
        int h = Math.Max(64, height);
        var wb = new WriteableBitmap(new PixelSize(w, h), new Vector(96, 96), PixelFormat.Bgra8888, AlphaFormat.Premul);
        using var bmp = new SKBitmap(w, h, SKColorType.Bgra8888, SKAlphaType.Premul);
        using (var canvas = new SKCanvas(bmp))
        {
            canvas.Clear(SKColors.Black);
            switch (mode)
            {
                case TvCalibrationModeKind.WhiteSnow:
                    DrawWhiteSnow(canvas, w, h);
                    break;
                case TvCalibrationModeKind.Ueit:
                    DrawUeit(canvas, w, h);
                    break;
                case TvCalibrationModeKind.Tit0249:
                    DrawTit0249(canvas, w, h);
                    break;
                case TvCalibrationModeKind.Smpte:
                    DrawSmpte(canvas, w, h);
                    break;
                case TvCalibrationModeKind.Pm5544:
                    DrawPm5544(canvas, w, h);
                    break;
                case TvCalibrationModeKind.Ebu:
                    DrawEbu(canvas, w, h);
                    break;
                case TvCalibrationModeKind.Fubk:
                    DrawFubk(canvas, w, h);
                    break;
                case TvCalibrationModeKind.IndianHead:
                    DrawIndianHead(canvas, w, h);
                    break;
            }
        }

        using (var fb = wb.Lock())
        {
            IntPtr src = bmp.GetPixels();
            int bytes = bmp.RowBytes * h;
            int dstBytes = fb.RowBytes * h;
            unsafe
            {
                Buffer.MemoryCopy((void*)src, (void*)fb.Address, dstBytes, Math.Min(bytes, dstBytes));
            }
        }
        return wb;
    }

    private void DrawWhiteSnow(SKCanvas canvas, int w, int h)
    {
        using var snowBmp = new SKBitmap(SnowW, SnowH, SKColorType.Bgra8888, SKAlphaType.Premul);
        Marshal.Copy(_snowBgra, 0, snowBmp.GetPixels(), _snowBgra.Length);
        using var p = new SKPaint { IsAntialias = false };
        canvas.DrawBitmap(snowBmp, new SKRect(0, 0, w, h), p);
    }

    private static SKRect Compute4x3Frame(int w, int h)
    {
        float targetAspect = 4f / 3f;
        float curAspect = (float)w / h;
        if (curAspect > targetAspect)
        {
            float fw = h * targetAspect;
            float left = (w - fw) * 0.5f;
            return new SKRect(left, 0, left + fw, h);
        }
        float fh = w / targetAspect;
        float top = (h - fh) * 0.5f;
        return new SKRect(0, top, w, top + fh);
    }

    private static void DrawGrid(SKCanvas canvas, float w, float h, int cols, int rows, SKColor lineColor)
    {
        using var fill = new SKPaint { Color = new SKColor(124, 124, 124) };
        canvas.DrawRect(0, 0, w, h, fill);
        using var line = new SKPaint { Color = lineColor, StrokeWidth = MathF.Max(1.2f, MathF.Min(w, h) * 0.0028f) };
        for (int c = 0; c <= cols; c++)
        {
            float x = w * c / cols;
            canvas.DrawLine(x, 0, x, h, line);
        }
        for (int r = 0; r <= rows; r++)
        {
            float y = h * r / rows;
            canvas.DrawLine(0, y, w, y, line);
        }
    }

    private static void DrawBars(SKCanvas canvas, SKRect rect, SKColor[] colors)
    {
        float bw = rect.Width / colors.Length;
        using var p = new SKPaint();
        for (int i = 0; i < colors.Length; i++)
        {
            p.Color = colors[i];
            canvas.DrawRect(rect.Left + i * bw, rect.Top, bw + 0.6f, rect.Height, p);
        }
    }

    private static void DrawGratings(SKCanvas canvas, SKRect rect, int pairs, SKColor c1, SKColor c2)
    {
        int total = Math.Max(2, pairs * 2);
        float sw = rect.Width / total;
        using var p = new SKPaint();
        for (int i = 0; i < total; i++)
        {
            p.Color = (i % 2 == 0) ? c1 : c2;
            canvas.DrawRect(rect.Left + i * sw, rect.Top, sw + 0.5f, rect.Height, p);
        }
    }

    private static void DrawGreySteps(SKCanvas canvas, SKRect rect, int steps)
    {
        float sw = rect.Width / steps;
        using var p = new SKPaint();
        for (int i = 0; i < steps; i++)
        {
            byte v = (byte)Math.Clamp((int)MathF.Round(255f * i / Math.Max(1, steps - 1)), 0, 255);
            p.Color = new SKColor(v, v, v);
            canvas.DrawRect(rect.Left + i * sw, rect.Top, sw + 0.6f, rect.Height, p);
        }
    }

    private static void DrawUeit(SKCanvas canvas, int w, int h)
    {
        DrawGrid(canvas, w, h, 16, 12, new SKColor(235, 235, 235));
        var f = Compute4x3Frame(w, h);
        float cx = f.MidX;
        float cy = f.MidY;
        float r = MathF.Min(f.Width, f.Height) * 0.44f;

        using var border = new SKPaint { Color = SKColors.Black, Style = SKPaintStyle.Stroke, StrokeWidth = r * 0.02f, IsAntialias = true };
        using var bg = new SKPaint { Color = new SKColor(20, 20, 20), IsAntialias = true };
        using var white = new SKPaint { Color = SKColors.White, StrokeWidth = 2f, IsAntialias = true };
        canvas.Save();
        using var clipPath = new SKPath();
        clipPath.AddCircle(cx, cy, r);
        canvas.ClipPath(clipPath);

        canvas.DrawRect(cx - r, cy - r, r * 2, r * 2, bg);
        DrawBars(canvas, new SKRect(cx - r, cy - r * 0.52f, cx + r, cy - r * 0.08f), Ebu8);
        DrawGreySteps(canvas, new SKRect(cx - r, cy + r * 0.08f, cx + r, cy + r * 0.28f), 6);
        DrawGratings(canvas, new SKRect(cx - r * 0.8f, cy + r * 0.28f, cx + r * 0.8f, cy + r * 0.52f), 28, SKColors.White, SKColors.Black);
        DrawBars(canvas, new SKRect(cx - r, cy - r * 0.72f, cx + r, cy - r * 0.52f), Smpte75);
        canvas.DrawRect(cx - r, cy + r * 0.52f, r * 2, r * 0.22f, new SKPaint { Color = new SKColor(192, 0, 0) });
        canvas.DrawLine(cx - r, cy, cx + r, cy, white);
        canvas.DrawLine(cx, cy - r, cx, cy + r, white);
        canvas.DrawRect(cx - r * 0.34f, cy - r * 0.90f, r * 0.68f, r * 0.14f, new SKPaint { Color = SKColors.Black });
        canvas.DrawRect(cx - r * 0.34f, cy + r * 0.76f, r * 0.68f, r * 0.14f, new SKPaint { Color = SKColors.Black });
        canvas.Restore();
        canvas.DrawCircle(cx, cy, r, border);
    }

    private static void DrawTit0249(SKCanvas canvas, int w, int h)
    {
        using var bg = new SKPaint { Color = new SKColor(145, 145, 145) };
        canvas.DrawRect(0, 0, w, h, bg);
        var f = Compute4x3Frame(w, h);
        float cx = f.MidX;
        float cy = f.MidY;
        float minD = MathF.Min(f.Width, f.Height);
        float rOuter = minD * 0.44f;
        float rInner = minD * 0.26f;

        using var strokeW = new SKPaint { Color = SKColors.White, Style = SKPaintStyle.Stroke, StrokeWidth = MathF.Max(1.5f, minD * 0.004f), IsAntialias = true };
        using var strokeB = new SKPaint { Color = SKColors.Black, Style = SKPaintStyle.Stroke, StrokeWidth = MathF.Max(1.5f, minD * 0.004f), IsAntialias = true };
        canvas.DrawRect(f.Left + f.Width * 0.04f, f.Top + f.Height * 0.04f, f.Width * 0.92f, f.Height * 0.92f, strokeB);
        canvas.DrawCircle(cx, cy, rOuter, strokeW);
        canvas.DrawCircle(cx, cy, rInner, strokeB);

        // Corner calibration circles
        float cr = minD * 0.10f;
        float ox = f.Width * 0.14f;
        float oy = f.Height * 0.17f;
        canvas.DrawCircle(f.Left + ox, f.Top + oy, cr, strokeB);
        canvas.DrawCircle(f.Right - ox, f.Top + oy, cr, strokeB);
        canvas.DrawCircle(f.Left + ox, f.Bottom - oy, cr, strokeB);
        canvas.DrawCircle(f.Right - ox, f.Bottom - oy, cr, strokeB);

        // Grey steps + resolution gratings
        DrawGreySteps(canvas, new SKRect(cx - rInner * 0.9f, cy - rInner * 0.12f, cx + rInner * 0.9f, cy + rInner * 0.12f), 10);
        DrawGratings(canvas, new SKRect(cx - rInner * 0.7f, cy - rOuter * 0.58f, cx + rInner * 0.7f, cy - rOuter * 0.34f), 20, SKColors.White, SKColors.Black);
        DrawGratings(canvas, new SKRect(cx - rInner * 0.7f, cy + rOuter * 0.34f, cx + rInner * 0.7f, cy + rOuter * 0.58f), 32, SKColors.White, SKColors.Black);
        canvas.DrawLine(f.Left, cy, f.Right, cy, strokeB);
        canvas.DrawLine(cx, f.Top, cx, f.Bottom, strokeB);
    }

    private static void DrawSmpte(SKCanvas canvas, int w, int h)
    {
        DrawBars(canvas, new SKRect(0, 0, w, h * 0.67f), Smpte75);
        SKColor[] rev =
        [
            new(0, 0, 191), new(19, 19, 19), new(191, 0, 191), new(19, 19, 19),
            new(0, 191, 191), new(19, 19, 19), new(191, 191, 191),
        ];
        DrawBars(canvas, new SKRect(0, h * 0.67f, w, h * 0.75f), rev);
        float y2 = h * 0.75f;
        float h2 = h - y2;
        float u = w / 28f;
        using var p = new SKPaint();
        p.Color = new SKColor(0, 33, 76); canvas.DrawRect(0, y2, u * 5, h2, p);
        p.Color = SKColors.White; canvas.DrawRect(u * 5, y2, u * 5, h2, p);
        p.Color = new SKColor(50, 0, 106); canvas.DrawRect(u * 10, y2, u * 5, h2, p);
        p.Color = new SKColor(19, 19, 19); canvas.DrawRect(u * 15, y2, u * 5, h2, p);
        p.Color = new SKColor(9, 9, 9); canvas.DrawRect(u * 20, y2, u * 1.33f, h2, p);
        p.Color = new SKColor(19, 19, 19); canvas.DrawRect(u * 21.33f, y2, u * 1.33f, h2, p);
        p.Color = new SKColor(29, 29, 29); canvas.DrawRect(u * 22.66f, y2, u * 1.34f, h2, p);
        p.Color = new SKColor(19, 19, 19); canvas.DrawRect(u * 24, y2, u * 4, h2, p);
    }

    private static void DrawPm5544(SKCanvas canvas, int w, int h)
    {
        DrawGrid(canvas, w, h, 17, 13, SKColors.White);
        var f = Compute4x3Frame(w, h);
        float cx = f.MidX;
        float cy = f.MidY;
        float r = MathF.Min(f.Width, f.Height) * 0.43f;

        // Castellated black/white border bars
        using var p = new SKPaint();
        int blocks = 14;
        float bw = w / (float)blocks;
        for (int i = 0; i < blocks; i++)
        {
            p.Color = (i % 2 == 0) ? SKColors.Black : SKColors.White;
            canvas.DrawRect(i * bw, 0, bw + 0.5f, h * 0.045f, p);
            canvas.DrawRect(i * bw, h * 0.955f, bw + 0.5f, h * 0.045f, p);
        }

        canvas.Save();
        using var clip = new SKPath();
        clip.AddCircle(cx, cy, r);
        canvas.ClipPath(clip);
        canvas.DrawRect(cx - r, cy - r, r * 2, r * 2, new SKPaint { Color = new SKColor(20, 20, 20) });
        DrawBars(canvas, new SKRect(cx - r, cy - r * 0.48f, cx + r, cy - r * 0.08f), Pm5544Colors);
        DrawGratings(canvas, new SKRect(cx - r, cy + r * 0.08f, cx + r, cy + r * 0.34f), 26, SKColors.White, SKColors.Black);
        DrawGreySteps(canvas, new SKRect(cx - r, cy + r * 0.34f, cx + r, cy + r * 0.54f), 6);
        canvas.DrawRect(cx - r, cy - r * 0.08f, r * 2, r * 0.16f, new SKPaint { Color = SKColors.Black });
        using var line = new SKPaint { Color = SKColors.White, StrokeWidth = 2f };
        canvas.DrawLine(cx - r, cy, cx + r, cy, line);
        canvas.DrawLine(cx, cy - r * 0.08f, cx, cy + r * 0.08f, line);
        canvas.DrawRect(cx - r * 0.42f, cy - r * 0.72f, r * 0.84f, r * 0.16f, new SKPaint { Color = SKColors.Black });
        canvas.DrawRect(cx - r * 0.24f, cy + r * 0.62f, r * 0.48f, r * 0.16f, new SKPaint { Color = SKColors.Black });
        canvas.DrawRect(cx - r, cy + r * 0.54f, r * 2, r * 0.46f, new SKPaint { Color = new SKColor(191, 191, 0) });
        canvas.DrawRect(cx - r * 0.18f, cy + r * 0.54f, r * 0.36f, r * 0.46f, new SKPaint { Color = new SKColor(191, 0, 0) });
        canvas.Restore();
        using var ring = new SKPaint { Color = SKColors.White, Style = SKPaintStyle.Stroke, StrokeWidth = 2.5f, IsAntialias = true };
        canvas.DrawCircle(cx, cy, r, ring);
    }

    private static void DrawEbu(SKCanvas canvas, int w, int h)
    {
        DrawBars(canvas, new SKRect(0, 0, w, h), Ebu8);
    }

    private static void DrawFubk(SKCanvas canvas, int w, int h)
    {
        DrawGrid(canvas, w, h, 16, 12, new SKColor(225, 225, 225));
        var f = Compute4x3Frame(w, h);
        float cx = f.MidX;
        float cy = f.MidY;
        float r = MathF.Min(f.Width, f.Height) * 0.44f;

        canvas.Save();
        using var clip = new SKPath();
        clip.AddCircle(cx, cy, r);
        canvas.ClipPath(clip);
        canvas.DrawRect(cx - r, cy - r, r * 2, r * 2, new SKPaint { Color = new SKColor(24, 24, 24) });
        DrawBars(canvas, new SKRect(cx - r, cy - r * 0.52f, cx + r, cy - r * 0.06f), Ebu8);
        DrawGreySteps(canvas, new SKRect(cx - r, cy - r * 0.06f, cx + r, cy + r * 0.14f), 6);
        DrawGratings(canvas, new SKRect(cx - r, cy + r * 0.14f, cx + r, cy + r * 0.44f), 24, SKColors.White, SKColors.Black);
        canvas.DrawRect(cx - r, cy + r * 0.44f, r * 2, r * 0.18f, new SKPaint { Color = new SKColor(192, 0, 0) });
        canvas.DrawRect(cx - r * 0.36f, cy - r * 0.80f, r * 0.72f, r * 0.16f, new SKPaint { Color = SKColors.Black });
        canvas.Restore();
        using var ring = new SKPaint { Color = SKColors.White, Style = SKPaintStyle.Stroke, StrokeWidth = 2.5f, IsAntialias = true };
        canvas.DrawCircle(cx, cy, r, ring);
    }

    private static void DrawIndianHead(SKCanvas canvas, int w, int h)
    {
        var bmp = GetIndianHeadBitmap();
        if (bmp == null)
        {
            DrawTit0249(canvas, w, h);
            return;
        }
        var f = Compute4x3Frame(w, h);
        using var p = new SKPaint { IsAntialias = true };
        canvas.DrawBitmap(bmp, f, p);
    }
}

/// <summary>
/// Live TV calibration background control behind main navigation/settings.
/// Opacity: 0.52 dark / 0.38 light; readability scrim: 0.22 dark / 0.30 light.
/// </summary>
public sealed class StormTvCalibrationBackgroundControl : Control
{
    private readonly TvTestCardSkiaPainter _painter = new();
    private readonly DispatcherTimer _snowTimer;
    private WriteableBitmap? _cached;
    private TvCalibrationModeKind _cachedMode = TvCalibrationModeKind.Off;
    private int _cachedW;
    private int _cachedH;

    public StormTvCalibrationBackgroundControl()
    {
        IsHitTestVisible = false;
        _snowTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(48) };
        _snowTimer.Tick += (_, _) =>
        {
            _painter.AdvanceSnowFrame();
            _cached = null;
            InvalidateVisual();
        };

        AttachedToVisualTree += (_, _) => RefreshState();
        DetachedFromVisualTree += (_, _) => _snowTimer.Stop();
        StormSaturnUiState.Instance.SettingsSaved += OnSettingsChanged;
        StormThemeBrushes.BindTheme(this, RefreshState);
    }

    private void OnSettingsChanged() => Dispatcher.UIThread.Post(RefreshState);

    public void RefreshState()
    {
        var s = StormSaturnUiState.Instance.Settings;
        var mode = TvCalibrationModes.FromId(s.TvCalibrationMode);
        bool active = s.TvCalibrationBackgroundEnabled && mode != TvCalibrationModeKind.Off;
        IsVisible = active;
        if (active && mode == TvCalibrationModeKind.WhiteSnow)
        {
            if (!_snowTimer.IsEnabled) _snowTimer.Start();
        }
        else
        {
            _snowTimer.Stop();
        }
        if (_cachedMode != mode)
        {
            _cachedMode = mode;
            _cached = null;
        }
        InvalidateVisual();
    }

    public override void Render(DrawingContext context)
    {
        var s = StormSaturnUiState.Instance.Settings;
        var mode = TvCalibrationModes.FromId(s.TvCalibrationMode);
        if (!s.TvCalibrationBackgroundEnabled || mode == TvCalibrationModeKind.Off) return;
        double w = Bounds.Width;
        double h = Bounds.Height;
        if (w <= 2 || h <= 2) return;

        int rw = mode == TvCalibrationModeKind.WhiteSnow ? 320 : Math.Clamp((int)Math.Round(w), 320, 1280);
        int rh = mode == TvCalibrationModeKind.WhiteSnow ? 240 : Math.Clamp((int)Math.Round(h), 240, 720);

        if (_cached == null || _cachedMode != mode || (mode != TvCalibrationModeKind.WhiteSnow && (_cachedW != rw || _cachedH != rh)))
        {
            _cached?.Dispose();
            _cached = _painter.RenderToBitmap(mode, rw, rh);
            _cachedMode = mode;
            _cachedW = rw;
            _cachedH = rh;
        }

        bool isDark = StormThemeBrushes.IsDark;
        double cardOpacity = isDark ? 0.52 : 0.38;
        using (context.PushOpacity(cardOpacity))
        {
            context.DrawImage(_cached, new Rect(0, 0, _cached.PixelSize.Width, _cached.PixelSize.Height), new Rect(0, 0, w, h));
        }

        byte scrimAlpha = isDark ? (byte)56 : (byte)77; // 0.22 / 0.30
        var scrimColor = isDark ? Color.FromArgb(scrimAlpha, 10, 12, 18) : Color.FromArgb(scrimAlpha, 246, 247, 250);
        context.FillRectangle(new SolidColorBrush(scrimColor), new Rect(0, 0, w, h));
    }
}

/// <summary>
/// Fullscreen TV calibration viewer overlay with keyboard nav (Left/Right/Enter/Space/Esc),
/// pattern selector chips, and live background toggle saving BOTH enabled and mode.
/// </summary>
public sealed class StormTvCalibrationViewerOverlay : Grid
{
    private readonly TvTestCardSkiaPainter _painter = new();
    private readonly Image _image;
    private readonly Border _topHud;
    private readonly Border _bottomHud;
    private readonly TextBlock _titleText;
    private readonly WrapPanel _chipsPanel;
    private readonly ToggleSwitch _bgToggle;
    private readonly DispatcherTimer _snowTimer;
    private TvCalibrationModeKind _currentMode;
    private bool _hudVisible = true;
    private WriteableBitmap? _currentBmp;

    public event Action? Closed;

    public StormTvCalibrationViewerOverlay()
    {
        Background = Brushes.Black;
        Focusable = true;
        var s = StormSaturnUiState.Instance.Settings;
        var savedMode = TvCalibrationModes.FromId(s.TvCalibrationMode);
        _currentMode = savedMode == TvCalibrationModeKind.Off ? TvCalibrationModeKind.WhiteSnow : savedMode;

        _image = new Image { Stretch = Stretch.Uniform };
        Children.Add(_image);

        // Top HUD
        _titleText = new TextBlock { FontSize = 15, FontWeight = FontWeight.SemiBold, Foreground = Brushes.White };
        var hintText = new TextBlock
        {
            Text = LocalizationService.T("TvCalibrationHudHint"),
            FontSize = 11.5,
            Foreground = new SolidColorBrush(Color.Parse("#B8C4D9")),
        };
        var closeBtn = new Button
        {
            Content = LocalizationService.T("ActionClose"),
            Padding = new Thickness(14, 7),
            CornerRadius = new CornerRadius(10),
            Background = new SolidColorBrush(Color.Parse("#2B354B")),
            BorderBrush = new SolidColorBrush(Color.Parse("#6638BDF8")),
            BorderThickness = new Thickness(1),
            Foreground = Brushes.White,
            Cursor = new Cursor(StandardCursorType.Hand),
        };
        closeBtn.Click += (_, _) => Close();
        var topRow = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 14,
            Children =
            {
                new StackPanel { Spacing = 2, Children = { _titleText, hintText } },
                closeBtn,
            },
        };
        _topHud = new Border
        {
            Margin = new Thickness(16),
            Padding = new Thickness(16, 10),
            CornerRadius = new CornerRadius(14),
            Background = new SolidColorBrush(Color.FromArgb(204, 17, 22, 34)),
            BorderBrush = new SolidColorBrush(Color.Parse("#5538BDF8")),
            BorderThickness = new Thickness(1),
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Top,
            Child = topRow,
        };
        Children.Add(_topHud);

        // Bottom HUD
        _chipsPanel = new WrapPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Center };
        _bgToggle = new ToggleSwitch
        {
            Content = new TextBlock { Text = LocalizationService.T("TvCalibrationBgToggle"), Foreground = Brushes.White, FontSize = 13 },
            IsChecked = s.TvCalibrationBackgroundEnabled,
            OnContent = LocalizationService.T("StatusOn"),
            OffContent = LocalizationService.T("TvModeOff"),
        };
        _bgToggle.IsCheckedChanged += (_, _) =>
        {
            bool enabled = _bgToggle.IsChecked == true;
            var cfg = StormSaturnUiState.Instance.Settings;
            cfg.TvCalibrationBackgroundEnabled = enabled;
            if (enabled)
            {
                cfg.TvCalibrationMode = TvCalibrationModes.ToId(_currentMode);
            }
            StormSaturnUiState.Instance.SaveSettings();
        };

        _bottomHud = new Border
        {
            Padding = new Thickness(16, 12),
            CornerRadius = new CornerRadius(18, 18, 0, 0),
            Background = new SolidColorBrush(Color.FromArgb(216, 17, 22, 34)),
            BorderBrush = new SolidColorBrush(Color.Parse("#4438BDF8")),
            BorderThickness = new Thickness(1, 1, 1, 0),
            VerticalAlignment = VerticalAlignment.Bottom,
            Child = new StackPanel
            {
                Spacing = 10,
                Children = { _chipsPanel, _bgToggle },
            },
        };
        Children.Add(_bottomHud);

        _snowTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(48) };
        _snowTimer.Tick += (_, _) =>
        {
            _painter.AdvanceSnowFrame();
            RenderFrame();
        };

        PointerPressed += (_, e) =>
        {
            if (ReferenceEquals(e.Source, this) || ReferenceEquals(e.Source, _image))
            {
                ToggleHud();
            }
        };
        KeyDown += OnViewerKeyDown;
        AttachedToVisualTree += (_, _) =>
        {
            Focus();
            RebuildChips();
            RenderFrame();
            UpdateSnowTimer();
        };
        DetachedFromVisualTree += (_, _) =>
        {
            _snowTimer.Stop();
            _currentBmp?.Dispose();
            _currentBmp = null;
        };
    }

    private void UpdateSnowTimer()
    {
        if (_currentMode == TvCalibrationModeKind.WhiteSnow)
        {
            if (!_snowTimer.IsEnabled) _snowTimer.Start();
        }
        else
        {
            _snowTimer.Stop();
        }
    }

    private void SelectMode(TvCalibrationModeKind mode)
    {
        _currentMode = mode;
        var cfg = StormSaturnUiState.Instance.Settings;
        cfg.TvCalibrationMode = TvCalibrationModes.ToId(mode);
        StormSaturnUiState.Instance.SaveSettings();
        RebuildChips();
        RenderFrame();
        UpdateSnowTimer();
    }

    private void RebuildChips()
    {
        _titleText.Text = $"{LocalizationService.T("TvCalibrationTitle")} - {TvCalibrationModes.Label(_currentMode)}";
        _chipsPanel.Children.Clear();
        foreach (var mode in TvCalibrationModes.Selectable)
        {
            bool selected = mode == _currentMode;
            var btn = new Button
            {
                Content = TvCalibrationModes.Label(mode),
                Margin = new Thickness(4),
                Padding = new Thickness(12, 7),
                CornerRadius = new CornerRadius(10),
                Background = new SolidColorBrush(Color.Parse(selected ? "#00B4D8" : "#232B3D")),
                BorderBrush = new SolidColorBrush(selected ? Colors.White : Color.Parse("#3A4660")),
                BorderThickness = new Thickness(1),
                Foreground = Brushes.White,
                FontWeight = selected ? FontWeight.Bold : FontWeight.Medium,
                FontSize = 12,
                Cursor = new Cursor(StandardCursorType.Hand),
            };
            var captured = mode;
            btn.Click += (_, _) => SelectMode(captured);
            _chipsPanel.Children.Add(btn);
        }
    }

    private void RenderFrame()
    {
        int w = _currentMode == TvCalibrationModeKind.WhiteSnow ? 320 : 1280;
        int h = _currentMode == TvCalibrationModeKind.WhiteSnow ? 240 : 720;
        var next = _painter.RenderToBitmap(_currentMode, w, h);
        _image.Source = next;
        _currentBmp?.Dispose();
        _currentBmp = next;
    }

    private void ToggleHud()
    {
        _hudVisible = !_hudVisible;
        _topHud.IsVisible = _hudVisible;
        _bottomHud.IsVisible = _hudVisible;
    }

    private void Close()
    {
        _snowTimer.Stop();
        Closed?.Invoke();
    }

    private void OnViewerKeyDown(object? sender, KeyEventArgs e)
    {
        switch (e.Key)
        {
            case Key.Left:
                SelectMode(TvCalibrationModes.Prev(_currentMode));
                e.Handled = true;
                break;
            case Key.Right:
                SelectMode(TvCalibrationModes.Next(_currentMode));
                e.Handled = true;
                break;
            case Key.Enter:
            case Key.Space:
                ToggleHud();
                e.Handled = true;
                break;
            case Key.Escape:
                Close();
                e.Handled = true;
                break;
        }
    }
}
