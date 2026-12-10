// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Media;
using Avalonia.Platform;
using Avalonia.Rendering.SceneGraph;
using Avalonia.Skia;
using Avalonia.Threading;
using SkiaSharp;
using StormSaturn.Core.Engine;
using StormSaturn.Core.Native;

namespace StormSaturn.UI.Views.Emulation;

/// <summary>
/// Thread-safe hardware-accelerated Avalonia 12 + SkiaSharp 3 viewport for Sega Saturn.
/// Enforces <= 8 .eval() taps/pixel across all SkSL shaders, render-thread-only GPU SKImage disposal,
/// Optical-Flow FrameGen, FSR1/FSR3, Saturn Dither Blend, CRT Scanlines, Vibrant HD, NTSC Composite,
/// and 7-mode 3D Depth shader (Off, Mouse Parallax 3D, Anaglyph, SBS XR, SBS Full, Interlaced, Cardboard VR).
/// </summary>
public sealed class SkiaSaturnViewportControl : Control
{
    public static string ActiveRendererInfo { get; private set; } =
        "Auto (Vulkan -> OpenGL/ANGLE -> Software)";

    public static event Action<string>? RendererInfoDetected;

    private static readonly SKSamplingOptions s_nearestSampling = new(SKFilterMode.Nearest);
    private static readonly SKSamplingOptions s_linearSampling = new(SKFilterMode.Linear);
    private static readonly SKSamplingOptions s_catmullRomSampling = new(SKCubicResampler.CatmullRom);

    private static readonly object s_shaderLock = new();
    private static bool s_shadersInitialized;
    private static SKRuntimeEffect? s_frameGenEffect;
    private static SKRuntimeEffect? s_fsr1EasuEffect;
    private static SKRuntimeEffect? s_fsr3TemporalEffect;
    private static SKRuntimeEffect? s_rcasEffect;
    private static SKRuntimeEffect? s_sharpBilinearEffect;
    private static SKRuntimeEffect? s_crtScanlinesEffect;
    private static SKRuntimeEffect? s_ditherBlendEffect;
    private static SKRuntimeEffect? s_vibrantHdEffect;
    private static SKRuntimeEffect? s_ntscCompositeEffect;
    private static SKRuntimeEffect? s_depth3DEffect;

    private readonly object _stateLock = new();
    private byte[] _prevBgra = [];
    private byte[] _currBgra = [];
    private int _srcWidth;
    private int _srcHeight;
    private long _frameSeq;
    private long _lastCountedSeq;
    private uint _haltonIndex;
    private float _fgProgress;
    private SaturnVideoFilter _filter = SaturnVideoFilter.DitherBlend;
    private int _fsrSharpness = 65;
    private int _fsrQualityMode;
    private bool _frameGeneration;
    private Saturn3DMode _depth3DMode = Saturn3DMode.Off;
    private int _depth3DStrength = 45;
    private int _depth3DConvergence = 0;
    private int _depth3DMouseSensitivity = 100;
    private float _mouseParallaxX;
    private float _mouseParallaxY;
    private bool _enableLibrashader;
    private string _slangpShaderPath = string.Empty;
    private string _shaderPassFilter = "default";
    private int _shaderPassScale;
    private volatile bool _pendingHistoryReset;

    private nint _lastGrHandle;
    private SKImage? _fsr3History;
    private int _fsr3HistW;
    private int _fsr3HistH;

    public int SourceWidth { get { lock (_stateLock) return _srcWidth; } }
    public int SourceHeight { get { lock (_stateLock) return _srcHeight; } }

    public SkiaSaturnViewportControl()
    {
        ClipToBounds = true;
    }

    public void SetMouseParallax(float normX, float normY)
    {
        lock (_stateLock)
        {
            _mouseParallaxX = Math.Clamp(normX, -1f, 1f);
            _mouseParallaxY = Math.Clamp(normY, -1f, 1f);
        }
    }

    public static string DescribeRenderer(GRContext? grContext)
    {
        if (grContext == null) return "Software Skia CPU";
        return grContext.Backend switch
        {
            GRBackend.Vulkan => "Vulkan / Skia GPU",
            GRBackend.OpenGL => "OpenGL / ANGLE / Skia GPU",
            GRBackend.Direct3D => "Direct3D / Skia GPU",
            GRBackend.Dawn => "Dawn WebGPU / Skia GPU",
            GRBackend.Metal => "Metal / Skia GPU",
            _ => $"{grContext.Backend} / Skia GPU",
        };
    }

    public static void UpdateRendererInfo(GRContext? grContext)
    {
        string info = DescribeRenderer(grContext);
        if (!string.Equals(ActiveRendererInfo, info, StringComparison.Ordinal))
        {
            ActiveRendererInfo = info;
            Dispatcher.UIThread.Post(() => RendererInfoDetected?.Invoke(info));
        }
    }

    public void UpdateShaderOptions(
        bool enableLibrashader,
        string? slangpShaderPath,
        string? shaderPassFilter,
        int shaderPassScale)
    {
        lock (_stateLock)
        {
            _enableLibrashader = enableLibrashader;
            _slangpShaderPath = slangpShaderPath ?? string.Empty;
            _shaderPassFilter = string.IsNullOrWhiteSpace(shaderPassFilter) ? "default" : shaderPassFilter.Trim().ToLowerInvariant();
            _shaderPassScale = Math.Clamp(shaderPassScale, 0, 5);
        }
        InvalidateVisual();
    }

    public void UpdateFromSession(
        SaturnEmulatorSession emu,
        SaturnVideoFilter filter,
        int fsrSharpness,
        int fsrQualityMode,
        bool frameGeneration,
        Saturn3DMode depth3DMode,
        int depth3DStrength,
        int depth3DConvergence = 0,
        int depth3DMouseSensitivity = 100,
        bool enableLibrashader = false,
        string? slangpShaderPath = null,
        string? shaderPassFilter = null,
        int shaderPassScale = 0)
    {
        lock (_stateLock)
        {
            if (!emu.CopyFramePairBgra(ref _prevBgra, ref _currBgra, out int w, out int h, out long seq, out float progress))
            {
                return;
            }

            if (seq != _lastCountedSeq)
            {
                _lastCountedSeq = seq;
                _haltonIndex = (_haltonIndex + 1) & 31u;
            }

            _srcWidth = w;
            _srcHeight = h;
            _frameSeq = seq;
            _fgProgress = progress;
            _filter = filter;
            _fsrSharpness = Math.Clamp(fsrSharpness, 0, 100);
            _fsrQualityMode = Math.Clamp(fsrQualityMode, 0, 5);
            _frameGeneration = frameGeneration;
            _depth3DMode = depth3DMode;
            _depth3DStrength = Math.Clamp(depth3DStrength, 0, 100);
            _depth3DConvergence = Math.Clamp(depth3DConvergence, -50, 50);
            _depth3DMouseSensitivity = Math.Clamp(depth3DMouseSensitivity, 50, 250);
            _enableLibrashader = enableLibrashader;
            _slangpShaderPath = slangpShaderPath ?? string.Empty;
            _shaderPassFilter = string.IsNullOrWhiteSpace(shaderPassFilter) ? "default" : shaderPassFilter.Trim().ToLowerInvariant();
            _shaderPassScale = Math.Clamp(shaderPassScale, 0, 5);
        }

        InvalidateVisual();
    }

    public void ResetHistory() => _pendingHistoryReset = true;

    public void SetVerifyUiPreviewFrame()
    {
        const int w = 320;
        const int h = 224;
        byte[] frame = new byte[w * h * 4];
        for (int y = 0; y < h; y++)
        {
            float ny = y / (float)(h - 1);
            for (int x = 0; x < w; x++)
            {
                float nx = x / (float)(w - 1);
                bool grid = ((x / 16) + (y / 16)) % 2 == 0;
                double cx = nx - 0.5;
                double cy = ny - 0.48;
                double r = Math.Sqrt(cx * cx + cy * cy);
                bool ring = Math.Abs(r - 0.25) < 0.03 || Math.Abs(cx * 0.7 - cy * 0.7) < 0.018 && r < 0.34;
                byte b = (byte)Math.Clamp((int)(65 + 150 * (1.0 - ny) + (ring ? 60 : 0) + (grid ? 8 : 0)), 0, 255);
                byte g = (byte)Math.Clamp((int)(24 + 90 * nx + (ring ? 110 : 0) + (grid ? 6 : 0)), 0, 255);
                byte red = (byte)Math.Clamp((int)(18 + 60 * ny + (ring ? 80 : 0)), 0, 255);
                int idx = (y * w + x) * 4;
                frame[idx] = b;
                frame[idx + 1] = g;
                frame[idx + 2] = red;
                frame[idx + 3] = 255;
            }
        }
        lock (_stateLock)
        {
            _srcWidth = w;
            _srcHeight = h;
            _currBgra = frame;
            _prevBgra = frame;
            _frameSeq = 2;
            _fgProgress = 0f;
            _filter = SaturnVideoFilter.DitherBlend;
            _depth3DMode = Saturn3DMode.Off;
        }
        InvalidateVisual();
    }

    private void DisposeHistoryOnRenderThread()
    {
        _fsr3History?.Dispose();
        _fsr3History = null;
        _fsr3HistW = 0;
        _fsr3HistH = 0;
    }

    protected override void OnDetachedFromVisualTree(VisualTreeAttachmentEventArgs e)
    {
        ResetHistory();
        base.OnDetachedFromVisualTree(e);
    }

    public override void Render(DrawingContext context)
    {
        var bounds = new Rect(0, 0, Bounds.Width, Bounds.Height);
        if (bounds.Width < 1 || bounds.Height < 1) return;
        context.Custom(new SaturnDrawOperation(this, bounds));
    }

    private void RenderSkiaFrame(SKCanvas canvas, GRContext? gr, Rect bounds)
    {
        if (_pendingHistoryReset)
        {
            _pendingHistoryReset = false;
            DisposeHistoryOnRenderThread();
        }

        nint grHandle = gr?.Handle ?? nint.Zero;
        if (grHandle != _lastGrHandle)
        {
            DisposeHistoryOnRenderThread();
            _lastGrHandle = grHandle;
        }

        int srcW, srcH, fsrSharpness, fsrQualityMode, depth3DStrength, depth3DConvergence, depth3DMouseSensitivity, shaderPassScale;
        long frameSeq;
        uint haltonIndex;
        float fgProgress, mouseX, mouseY;
        SaturnVideoFilter filter;
        Saturn3DMode depth3DMode;
        bool frameGen, enableLibrashader;
        string slangpShaderPath, shaderPassFilter;
        SKImage? currImage = null;
        SKImage? prevImage = null;

        lock (_stateLock)
        {
            srcW = _srcWidth;
            srcH = _srcHeight;
            int need = srcW * srcH * 4;
            if (srcW <= 0 || srcH <= 0 || _currBgra.Length < need)
            {
                canvas.Clear(SKColors.Black);
                return;
            }

            frameSeq = _frameSeq;
            haltonIndex = _haltonIndex;
            fgProgress = _fgProgress;
            filter = _filter;
            fsrSharpness = _fsrSharpness;
            fsrQualityMode = _fsrQualityMode;
            frameGen = _frameGeneration;
            depth3DMode = _depth3DMode;
            depth3DStrength = _depth3DStrength;
            depth3DConvergence = _depth3DConvergence;
            depth3DMouseSensitivity = _depth3DMouseSensitivity;
            mouseX = _mouseParallaxX;
            mouseY = _mouseParallaxY;
            enableLibrashader = _enableLibrashader;
            slangpShaderPath = _slangpShaderPath;
            shaderPassFilter = _shaderPassFilter;
            shaderPassScale = _shaderPassScale;

            var srcInfo = new SKImageInfo(srcW, srcH, SKColorType.Bgra8888, SKAlphaType.Premul);
            currImage = SKImage.FromPixelCopy(srcInfo, _currBgra.AsSpan(0, need), srcW * 4);
            if (currImage == null)
            {
                canvas.Clear(SKColors.Black);
                return;
            }

            bool needPrev = gr != null && (
                (frameGen && fgProgress > 0.05f && fgProgress < 0.95f && frameSeq >= 2 && _prevBgra.Length >= need)
                || (filter == SaturnVideoFilter.Fsr3 && _prevBgra.Length >= need));
            if (needPrev)
            {
                prevImage = SKImage.FromPixelCopy(srcInfo, _prevBgra.AsSpan(0, need), srcW * 4);
            }
        }

        EnsureShadersCompiled();

        SKImage? fgImage = null;
        SKImage? filteredSurfaceImg = null;
        SKImage workingImage = currImage;

        try
        {
            var dstRect = SKRect.Create(0, 0, (float)bounds.Width, (float)bounds.Height);
            var totalMat = canvas.TotalMatrix;
            float scaleX = MathF.Sqrt(totalMat.ScaleX * totalMat.ScaleX + totalMat.SkewY * totalMat.SkewY);
            float scaleY = MathF.Sqrt(totalMat.SkewX * totalMat.SkewX + totalMat.ScaleY * totalMat.ScaleY);
            int outW = Math.Clamp((int)Math.Round(bounds.Width * Math.Max(1f, scaleX)), srcW, 3840);
            int outH = Math.Clamp((int)Math.Round(bounds.Height * Math.Max(1f, scaleY)), srcH, 2160);

            if (gr == null)
            {
                DisposeHistoryOnRenderThread();
                var cpuSampling = filter == SaturnVideoFilter.Nearest ? s_nearestSampling : (filter == SaturnVideoFilter.Bilinear ? s_linearSampling : s_catmullRomSampling);
                canvas.DrawImage(workingImage, dstRect, cpuSampling, null);
                return;
            }

            // Pass 0: Optional Optical-Flow Midpoint FrameGen (<= 8 taps/px)
            if (frameGen && fgProgress > 0.05f && fgProgress < 0.95f && frameSeq >= 2 && prevImage != null && s_frameGenEffect != null)
            {
                using var fgSurf = CreateOffscreenSurface(gr, srcW, srcH);
                if (fgSurf != null)
                {
                    using var pSh = prevImage.ToShader(SKShaderTileMode.Clamp, SKShaderTileMode.Clamp, s_linearSampling);
                    using var cSh = currImage.ToShader(SKShaderTileMode.Clamp, SKShaderTileMode.Clamp, s_linearSampling);
                    using var u = new SKRuntimeEffectUniforms(s_frameGenEffect) { ["uSrcSize"] = new SKPoint(srcW, srcH), ["uProgress"] = fgProgress };
                    using var ch = new SKRuntimeEffectChildren(s_frameGenEffect) { ["uPrev"] = pSh, ["uCurr"] = cSh };
                    using var eff = s_frameGenEffect.ToShader(u, ch);
                    if (eff != null)
                    {
                        using var paint = new SKPaint { Shader = eff };
                        fgSurf.Canvas.Clear(SKColors.Black);
                        fgSurf.Canvas.DrawRect(SKRect.Create(0, 0, srcW, srcH), paint);
                        fgImage = fgSurf.Snapshot();
                        if (fgImage != null) workingImage = fgImage;
                    }
                }
            }

            // If 3D Depth mode is active, render filtered pass into offscreen image then apply 3D Depth pass
            bool use3D = depth3DMode != Saturn3DMode.Off && depth3DStrength > 0 && s_depth3DEffect != null;
            if (use3D)
            {
                int midW = Math.Clamp(outW, srcW, 1920);
                int midH = Math.Clamp(outH, srcH, 1080);
                using var midSurf = CreateOffscreenSurface(gr, midW, midH);
                if (midSurf != null)
                {
                    bool shaderDrawn = enableLibrashader && !string.IsNullOrWhiteSpace(slangpShaderPath)
                        && RetroArchSkslShaderEngine.TryRenderPreset(
                            midSurf.Canvas, gr, workingImage, srcW, srcH, midW, midH, SKRect.Create(0, 0, midW, midH),
                            frameSeq, slangpShaderPath, shaderPassFilter, shaderPassScale);
                    if (!shaderDrawn)
                    {
                        DrawFilterPipeline(midSurf.Canvas, gr, workingImage, prevImage ?? workingImage, srcW, srcH, midW, midH, SKRect.Create(0, 0, midW, midH), filter, haltonIndex, fsrSharpness, fsrQualityMode);
                    }
                    filteredSurfaceImg = midSurf.Snapshot();
                    if (filteredSurfaceImg != null && Draw3DDepthPass(canvas, filteredSurfaceImg, midW, midH, dstRect, depth3DMode, depth3DStrength, depth3DConvergence, mouseX * (depth3DMouseSensitivity / 100f), mouseY * (depth3DMouseSensitivity / 100f)))
                    {
                        return;
                    }
                }
            }

            if (enableLibrashader && !string.IsNullOrWhiteSpace(slangpShaderPath) &&
                RetroArchSkslShaderEngine.TryRenderPreset(
                    canvas, gr, workingImage, srcW, srcH, outW, outH, dstRect,
                    frameSeq, slangpShaderPath, shaderPassFilter, shaderPassScale))
            {
                DisposeHistoryOnRenderThread();
                return;
            }

            if (!DrawFilterPipeline(canvas, gr, workingImage, prevImage ?? workingImage, srcW, srcH, outW, outH, dstRect, filter, haltonIndex, fsrSharpness, fsrQualityMode))
            {
                var fallback = filter == SaturnVideoFilter.Nearest ? s_nearestSampling : s_catmullRomSampling;
                canvas.DrawImage(workingImage, dstRect, fallback, null);
            }
        }
        finally
        {
            filteredSurfaceImg?.Dispose();
            fgImage?.Dispose();
            prevImage?.Dispose();
            currImage.Dispose();
        }
    }

    private bool DrawFilterPipeline(
        SKCanvas canvas,
        GRContext gr,
        SKImage workingImage,
        SKImage prevImage,
        int srcW,
        int srcH,
        int outW,
        int outH,
        SKRect dstRect,
        SaturnVideoFilter filter,
        uint haltonIndex,
        int fsrSharpness,
        int fsrQualityMode)
    {
        if (filter == SaturnVideoFilter.Fsr1)
        {
            if (RenderFsr1(canvas, gr, workingImage, srcW, srcH, outW, outH, dstRect, fsrSharpness, fsrQualityMode))
                return true;
        }
        else if (filter == SaturnVideoFilter.Fsr3)
        {
            if (RenderFsr3(canvas, gr, workingImage, prevImage, srcW, srcH, outW, outH, dstRect, haltonIndex, fsrSharpness, fsrQualityMode))
                return true;
        }
        else
        {
            DisposeHistoryOnRenderThread();
            if (filter == SaturnVideoFilter.Nearest)
            {
                canvas.DrawImage(workingImage, dstRect, s_nearestSampling, null);
                return true;
            }
            if (filter == SaturnVideoFilter.Bilinear)
            {
                canvas.DrawImage(workingImage, dstRect, s_linearSampling, null);
                return true;
            }
            if (DrawSinglePassEffect(canvas, workingImage, srcW, srcH, dstRect, filter))
                return true;
        }

        canvas.DrawImage(workingImage, dstRect, s_catmullRomSampling, null);
        return true;
    }

    private static bool DrawSinglePassEffect(SKCanvas canvas, SKImage workingImage, int srcW, int srcH, SKRect dstRect, SaturnVideoFilter filter)
    {
        SKRuntimeEffect? effect = filter switch
        {
            SaturnVideoFilter.SharpBilinear => s_sharpBilinearEffect,
            SaturnVideoFilter.CrtScanlines => s_crtScanlinesEffect,
            SaturnVideoFilter.DitherBlend => s_ditherBlendEffect,
            SaturnVideoFilter.VibrantHd => s_vibrantHdEffect,
            SaturnVideoFilter.NtscComposite => s_ntscCompositeEffect,
            _ => null,
        };
        if (effect == null) return false;

        var childSampling = filter is SaturnVideoFilter.SharpBilinear or SaturnVideoFilter.VibrantHd
            ? s_linearSampling
            : s_nearestSampling;
        using var texShader = workingImage.ToShader(SKShaderTileMode.Clamp, SKShaderTileMode.Clamp, childSampling);
        using var uniforms = new SKRuntimeEffectUniforms(effect)
        {
            ["uSrcSize"] = new SKPoint(srcW, srcH),
            ["uDstSize"] = new SKPoint(dstRect.Width, dstRect.Height),
        };
        using var children = new SKRuntimeEffectChildren(effect) { ["uTex"] = texShader };
        using var shader = effect.ToShader(uniforms, children);
        if (shader == null) return false;

        using var paint = new SKPaint { Shader = shader };
        canvas.DrawRect(dstRect, paint);
        return true;
    }

    private static bool Draw3DDepthPass(
        SKCanvas canvas,
        SKImage srcImage,
        int srcW,
        int srcH,
        SKRect dstRect,
        Saturn3DMode mode,
        int strength0To100,
        int convergenceMinus50To50,
        float mouseX,
        float mouseY)
    {
        if (s_depth3DEffect == null) return false;
        using var texShader = srcImage.ToShader(SKShaderTileMode.Clamp, SKShaderTileMode.Clamp, s_linearSampling);
        using var uniforms = new SKRuntimeEffectUniforms(s_depth3DEffect)
        {
            ["uSrcSize"] = new SKPoint(srcW, srcH),
            ["uDstSize"] = new SKPoint(dstRect.Width, dstRect.Height),
            ["uMode"] = (float)(int)mode,
            ["uStrength"] = Math.Clamp(strength0To100 / 100f, 0f, 1f),
            ["uConvergence"] = Math.Clamp(convergenceMinus50To50 / 100f, -0.5f, 0.5f),
            ["uMouse"] = new SKPoint(mouseX, mouseY),
        };
        using var children = new SKRuntimeEffectChildren(s_depth3DEffect) { ["uTex"] = texShader };
        using var shader = s_depth3DEffect.ToShader(uniforms, children);
        if (shader == null) return false;

        using var paint = new SKPaint { Shader = shader };
        canvas.DrawRect(dstRect, paint);
        return true;
    }

    private bool RenderFsr1(SKCanvas canvas, GRContext gr, SKImage srcImage, int srcW, int srcH, int outW, int outH, SKRect dstRect, int fsrSharpness, int fsrQualityMode)
    {
        DisposeHistoryOnRenderThread();
        if (s_fsr1EasuEffect == null || s_rcasEffect == null) return false;

        ComputeQualityTargetSize(srcW, srcH, outW, outH, fsrQualityMode, out int pass1W, out int pass1H);
        using var pass1Surface = CreateOffscreenSurface(gr, pass1W, pass1H);
        if (pass1Surface == null) return false;

        using var srcShader = srcImage.ToShader(SKShaderTileMode.Clamp, SKShaderTileMode.Clamp, s_nearestSampling);
        using var uniforms = new SKRuntimeEffectUniforms(s_fsr1EasuEffect)
        {
            ["uSrcSize"] = new SKPoint(srcW, srcH),
            ["uDstSize"] = new SKPoint(pass1W, pass1H),
        };
        using var children = new SKRuntimeEffectChildren(s_fsr1EasuEffect) { ["uTex"] = srcShader };
        using var easuShader = s_fsr1EasuEffect.ToShader(uniforms, children);
        if (easuShader == null) return false;

        using (var paint = new SKPaint { Shader = easuShader })
        {
            pass1Surface.Canvas.Clear(SKColors.Black);
            pass1Surface.Canvas.DrawRect(SKRect.Create(0, 0, pass1W, pass1H), paint);
        }

        using var pass1Image = pass1Surface.Snapshot();
        return pass1Image != null && DrawRcasPass(canvas, pass1Image, pass1W, pass1H, dstRect, fsrSharpness, fsrQualityMode);
    }

    private bool RenderFsr3(SKCanvas canvas, GRContext gr, SKImage currImage, SKImage prevImage, int srcW, int srcH, int outW, int outH, SKRect dstRect, uint haltonIndex, int fsrSharpness, int fsrQualityMode)
    {
        if (s_fsr3TemporalEffect == null || s_rcasEffect == null) return false;

        ComputeQualityTargetSize(srcW, srcH, outW, outH, fsrQualityMode, out int pass1W, out int pass1H);
        using var pass1Surface = CreateOffscreenSurface(gr, pass1W, pass1H);
        if (pass1Surface == null) return false;

        bool hasHistory = _fsr3History != null && _fsr3HistW == pass1W && _fsr3HistH == pass1H;
        SKImage histSrc = hasHistory ? _fsr3History! : currImage;

        float jx = (Halton((int)haltonIndex + 1, 2) - 0.5f) * 0.35f;
        float jy = (Halton((int)haltonIndex + 1, 3) - 0.5f) * 0.35f;

        using var currSh = currImage.ToShader(SKShaderTileMode.Clamp, SKShaderTileMode.Clamp, s_nearestSampling);
        using var prevSh = prevImage.ToShader(SKShaderTileMode.Clamp, SKShaderTileMode.Clamp, s_linearSampling);
        using var histSh = histSrc.ToShader(SKShaderTileMode.Clamp, SKShaderTileMode.Clamp, s_linearSampling);

        using var uniforms = new SKRuntimeEffectUniforms(s_fsr3TemporalEffect)
        {
            ["uSrcSize"] = new SKPoint(srcW, srcH),
            ["uDstSize"] = new SKPoint(pass1W, pass1H),
            ["uJitter"] = new SKPoint(jx, jy),
            ["uHasHistory"] = hasHistory ? 1.0f : 0.0f,
        };
        using var children = new SKRuntimeEffectChildren(s_fsr3TemporalEffect) { ["uTex"] = currSh, ["uPrev"] = prevSh, ["uHistory"] = histSh };
        using var tShader = s_fsr3TemporalEffect.ToShader(uniforms, children);
        if (tShader == null) return false;

        using (var paint = new SKPaint { Shader = tShader })
        {
            pass1Surface.Canvas.Clear(SKColors.Black);
            pass1Surface.Canvas.DrawRect(SKRect.Create(0, 0, pass1W, pass1H), paint);
        }

        var nextHist = pass1Surface.Snapshot();
        if (nextHist == null) return false;

        _fsr3History?.Dispose();
        _fsr3History = nextHist;
        _fsr3HistW = pass1W;
        _fsr3HistH = pass1H;

        return DrawRcasPass(canvas, nextHist, pass1W, pass1H, dstRect, fsrSharpness, fsrQualityMode);
    }

    private static bool DrawRcasPass(SKCanvas canvas, SKImage pass1Image, int pass1W, int pass1H, SKRect dstRect, int fsrSharpness, int fsrQualityMode)
    {
        if (s_rcasEffect == null) return false;
        int effectivePct = fsrQualityMode switch
        {
            0 => 15,
            1 => 30,
            2 => 50,
            3 => 65,
            4 => 80,
            5 => 90,
            _ => fsrSharpness,
        };
        float sharpness = Math.Clamp(effectivePct / 100f, 0f, 1f);
        float qualityBias = fsrQualityMode switch { 0 => 0.0f, 1 => 0.02f, 2 => 0.05f, 3 => 0.09f, 4 => 0.14f, 5 => 0.18f, _ => 0.02f };

        using var p1Sh = pass1Image.ToShader(SKShaderTileMode.Clamp, SKShaderTileMode.Clamp, s_linearSampling);
        using var uniforms = new SKRuntimeEffectUniforms(s_rcasEffect)
        {
            ["uSrcSize"] = new SKPoint(pass1W, pass1H),
            ["uDstSize"] = new SKPoint(dstRect.Width, dstRect.Height),
            ["uSharpness"] = sharpness,
            ["uQualityBias"] = qualityBias,
        };
        using var children = new SKRuntimeEffectChildren(s_rcasEffect) { ["uTex"] = p1Sh };
        using var shader = s_rcasEffect.ToShader(uniforms, children);
        if (shader == null) return false;

        using var paint = new SKPaint { Shader = shader };
        canvas.DrawRect(dstRect, paint);
        return true;
    }

    private static void ComputeQualityTargetSize(int srcW, int srcH, int outW, int outH, int mode, out int pass1W, out int pass1H)
    {
        float scale = mode switch { 0 => 1.00f, 1 => 0.80f, 2 => 0.67f, 3 => 0.59f, 4 => 0.50f, 5 => 0.33f, _ => 0.80f };
        if (mode == 0 || outW <= srcW * 2) { pass1W = outW; pass1H = outH; return; }
        pass1W = Math.Clamp((int)Math.Round(outW * scale), srcW, outW);
        pass1H = Math.Clamp((int)Math.Round(outH * scale), srcH, outH);
    }

    private static SKSurface? CreateOffscreenSurface(GRContext gr, int width, int height)
    {
        var bgra = new SKImageInfo(width, height, SKColorType.Bgra8888, SKAlphaType.Premul);
        return SKSurface.Create(gr, false, bgra) ?? SKSurface.Create(gr, false, new SKImageInfo(width, height, SKColorType.Rgba8888, SKAlphaType.Premul));
    }

    private static float Halton(int index, int radix)
    {
        float f = 1f, r = 0f;
        for (int i = index; i > 0; i /= radix) { f /= radix; r += f * (i % radix); }
        return r;
    }

    private static void EnsureShadersCompiled()
    {
        if (s_shadersInitialized) return;
        lock (s_shaderLock)
        {
            if (s_shadersInitialized) return;
            s_frameGenEffect = Compile(FrameGenSksl, "FrameGen");
            s_fsr1EasuEffect = Compile(Fsr1EasuSksl, "FSR1_EASU");
            s_fsr3TemporalEffect = Compile(Fsr3TemporalSksl, "FSR3_Temporal");
            s_rcasEffect = Compile(RcasSksl, "RCAS");
            s_sharpBilinearEffect = Compile(SharpBilinearSksl, "SharpBilinear");
            s_crtScanlinesEffect = Compile(CrtScanlinesSksl, "CrtScanlines");
            s_ditherBlendEffect = Compile(DitherBlendSksl, "DitherBlend");
            s_vibrantHdEffect = Compile(VibrantHdSksl, "VibrantHd");
            s_ntscCompositeEffect = Compile(NtscCompositeSksl, "NtscComposite");
            s_depth3DEffect = Compile(Depth3DSksl, "Depth3D");
            s_shadersInitialized = true;
        }
    }

    private static SKRuntimeEffect? Compile(string sksl, string tag)
    {
        try
        {
            var eff = SKRuntimeEffect.CreateShader(sksl, out string err);
            if (eff == null && !string.IsNullOrWhiteSpace(err))
                Console.Error.WriteLine($"[SkiaSaturnViewportControl] SkSL {tag}: {err}");
            return eff;
        }
        catch (Exception ex)
        {
            Console.Error.WriteLine($"[SkiaSaturnViewportControl] SkSL {tag} exception: {ex.Message}");
            return null;
        }
    }

    private sealed class SaturnDrawOperation : ICustomDrawOperation
    {
        private readonly SkiaSaturnViewportControl _owner;
        public SaturnDrawOperation(SkiaSaturnViewportControl owner, Rect bounds) { _owner = owner; Bounds = bounds; }
        public Rect Bounds { get; }
        public bool HitTest(Point p) => Bounds.Contains(p);
        public bool Equals(ICustomDrawOperation? other) => false;
        public void Dispose() { }
        public void Render(ImmediateDrawingContext context)
        {
            var leaseFeature = context.TryGetFeature<ISkiaSharpApiLeaseFeature>();
            if (leaseFeature == null) { context.FillRectangle(Brushes.Black, Bounds); return; }
            using var lease = leaseFeature.Lease();
            UpdateRendererInfo(lease.GrContext);
            _owner.RenderSkiaFrame(lease.SkCanvas, lease.GrContext, Bounds);
        }
    }

    // All SkSL shaders strictly <= 8 .eval() taps/px for GPU stability across Vulkan / ANGLE / GL

    private const string FrameGenSksl = @"
uniform shader uPrev;
uniform shader uCurr;
uniform float2 uSrcSize;
uniform float uProgress;
float luma(float3 c) { return dot(c, float3(0.299, 0.587, 0.114)); }
float3 sp(float2 p) { return float3(uPrev.eval(clamp(p, float2(0.5), uSrcSize - float2(0.5))).rgb); }
float3 sc(float2 p) { return float3(uCurr.eval(clamp(p, float2(0.5), uSrcSize - float2(0.5))).rgb); }
half4 main(float2 fragCoord) {
    float3 rP = sp(fragCoord); float3 rC = sc(fragCoord);
    float Ix = 0.5 * (luma(sc(fragCoord + float2(1.0, 0.0))) - luma(sc(fragCoord + float2(-1.0, 0.0))));
    float Iy = 0.5 * (luma(sc(fragCoord + float2(0.0, 1.0))) - luma(sc(fragCoord + float2(0.0, -1.0))));
    float It = luma(rC) - luma(rP);
    float2 flow = -(It / (Ix * Ix + Iy * Iy + 0.02)) * float2(Ix, Iy);
    float fl = length(flow); if (fl > 4.0) flow *= 4.0 / fl;
    float3 wP = sp(fragCoord - flow * uProgress);
    float3 wC = sc(fragCoord + flow * (1.0 - uProgress));
    float3 res = mix(mix(wP, wC, uProgress), mix(rP, rC, uProgress), smoothstep(0.10, 0.36, length(wP - wC)));
    res = mix(res, uProgress < 0.5 ? rP : rC, smoothstep(0.28, 0.45, abs(It)));
    return half4(half3(clamp(res, 0.0, 1.0)), 1.0);
}";

    private const string Fsr1EasuSksl = @"
uniform shader uTex;
uniform float2 uSrcSize;
uniform float2 uDstSize;
float3 tap(float2 ip) { return float3(uTex.eval(clamp(ip + float2(0.5), float2(0.5), uSrcSize - float2(0.5))).rgb); }
float luma(float3 c) { return 0.5 * c.g + 0.25 * (c.r + c.b); }
half4 main(float2 fragCoord) {
    // 8-tap directional EASU edge-adaptive filter (<= 8 taps/px)
    float2 pp = fragCoord * (uSrcSize / uDstSize) - float2(0.5);
    float2 fp = floor(pp);
    float2 f = pp - fp;
    float3 c00 = tap(fp);
    float3 c10 = tap(fp + float2(1.0, 0.0));
    float3 c01 = tap(fp + float2(0.0, 1.0));
    float3 c11 = tap(fp + float2(1.0, 1.0));
    float3 cN  = tap(fp + float2(0.5, -1.0));
    float3 cS  = tap(fp + float2(0.5, 2.0));
    float3 cW  = tap(fp + float2(-1.0, 0.5));
    float3 cE  = tap(fp + float2(2.0, 0.5));
    float gx = abs(luma(cE) - luma(cW));
    float gy = abs(luma(cS) - luma(cN));
    float edge = clamp(abs(gx - gy) * 2.0, 0.0, 0.6);
    float3 bi = mix(mix(c00, c10, f.x), mix(c01, c11, f.x), f.y);
    float3 ring = 0.25 * (cN + cS + cW + cE);
    float3 sharp = clamp(bi + (bi - ring) * (0.35 + edge * 0.4), min(min(c00, c10), min(c01, c11)), max(max(c00, c10), max(c01, c11)));
    return half4(half3(sharp), 1.0);
}";

    private const string Fsr3TemporalSksl = @"
uniform shader uTex;
uniform shader uPrev;
uniform shader uHistory;
uniform float2 uSrcSize;
uniform float2 uDstSize;
uniform float2 uJitter;
uniform float uHasHistory;
float3 tapC(float2 ip) { return float3(uTex.eval(clamp(ip + float2(0.5), float2(0.5), uSrcSize - float2(0.5))).rgb); }
half4 main(float2 fragCoord) {
    // 7-tap temporal accumulation with neighborhood clamping (<= 8 taps/px)
    float2 pp = fragCoord * (uSrcSize / uDstSize) - float2(0.5) + uJitter;
    float2 fp = floor(pp);
    float3 cC = tapC(fp);
    float3 cL = tapC(fp + float2(-1.0, 0.0));
    float3 cR = tapC(fp + float2(1.0, 0.0));
    float3 cU = tapC(fp + float2(0.0, -1.0));
    float3 cD = tapC(fp + float2(0.0, 1.0));
    float3 prevC = float3(uPrev.eval(clamp(pp + float2(0.5), float2(0.5), uSrcSize - float2(0.5))).rgb);
    float3 hist = float3(uHistory.eval(clamp(fragCoord, float2(0.5), uDstSize - float2(0.5))).rgb);
    float3 lo = min(cC, min(min(cL, cR), min(cU, cD)));
    float3 hi = max(cC, max(max(cL, cR), max(cU, cD)));
    float3 clampedHist = clamp(hist, lo, hi);
    float motion = clamp(length(cC - prevC) * 4.5, 0.0, 1.0);
    float alpha = uHasHistory > 0.5 ? mix(0.18, 0.72, motion) : 1.0;
    return half4(half3(mix(clampedHist, cC, alpha)), 1.0);
}";

    private const string RcasSksl = @"
uniform shader uTex;
uniform float2 uSrcSize;
uniform float2 uDstSize;
uniform float uSharpness;
uniform float uQualityBias;
float3 tap(float2 p) { return float3(uTex.eval(clamp(p, float2(0.5), uSrcSize - float2(0.5))).rgb); }
half4 main(float2 fragCoord) {
    // 5-tap RCAS
    float2 p = fragCoord * (uSrcSize / uDstSize);
    float3 c = tap(p);
    float3 n = tap(p + float2(0.0, -1.0));
    float3 s = tap(p + float2(0.0, 1.0));
    float3 w = tap(p + float2(-1.0, 0.0));
    float3 e = tap(p + float2(1.0, 0.0));
    float3 mn = min(c, min(min(n, s), min(w, e)));
    float3 mx = max(c, max(max(n, s), max(w, e)));
    float amp = clamp(min(mn.g, 1.0 - mx.g) / max(mx.g, 0.001), 0.0, 1.0);
    float k = -sqrt(amp) * mix(0.06, 0.24, clamp(uSharpness + uQualityBias, 0.0, 1.0));
    float3 res = clamp((c + k * (n + s + w + e)) / (1.0 + 4.0 * k), mn, mx);
    return half4(half3(res), 1.0);
}";

    private const string SharpBilinearSksl = @"
uniform shader uTex;
uniform float2 uSrcSize;
uniform float2 uDstSize;
half4 main(float2 fragCoord) {
    float2 texel = fragCoord * (uSrcSize / uDstSize);
    float2 scale = max(uDstSize / uSrcSize, float2(1.0));
    float2 i = floor(texel);
    float2 f = texel - i;
    float2 sf = clamp((f - 0.5) * scale + 0.5, 0.0, 1.0);
    float2 p = clamp(i + sf, float2(0.5), uSrcSize - float2(0.5));
    return uTex.eval(p);
}";

    private const string CrtScanlinesSksl = @"
uniform shader uTex;
uniform float2 uSrcSize;
uniform float2 uDstSize;
half4 main(float2 fragCoord) {
    float2 p = clamp(fragCoord * (uSrcSize / uDstSize), float2(0.5), uSrcSize - float2(0.5));
    float3 cL = float3(uTex.eval(clamp(p - float2(0.35, 0.0), float2(0.5), uSrcSize - float2(0.5))).rgb);
    float3 cC = float3(uTex.eval(p).rgb);
    float3 cR = float3(uTex.eval(clamp(p + float2(0.35, 0.0), float2(0.5), uSrcSize - float2(0.5))).rgb);
    float3 col = cL * 0.2 + cC * 0.6 + cR * 0.2;
    float scan = 0.84 + 0.16 * sin((fragCoord.y * uSrcSize.y / uDstSize.y) * 6.2831853);
    float mask = 0.94 + 0.06 * sin(fragCoord.x * 2.094395);
    return half4(half3(clamp(col * scan * mask * 1.08, 0.0, 1.0)), 1.0);
}";

    private const string DitherBlendSksl = @"
uniform shader uTex;
uniform float2 uSrcSize;
uniform float2 uDstSize;
float3 tap(float2 p) { return float3(uTex.eval(clamp(p, float2(0.5), uSrcSize - float2(0.5))).rgb); }
half4 main(float2 fragCoord) {
    // Sega Saturn VDP1/VDP2 checkerboard dither & mesh transparency smoother (4 taps)
    float2 p = fragCoord * (uSrcSize / uDstSize);
    float3 c  = tap(p);
    float3 cR = tap(p + float2(1.0, 0.0));
    float3 cL = tap(p - float2(1.0, 0.0));
    float3 avgH = 0.5 * c + 0.25 * (cL + cR);
    float diff = length(cL - cR);
    float meshDetect = 1.0 - smoothstep(0.05, 0.28, diff);
    float3 res = mix(c, avgH, 0.68 * meshDetect);
    return half4(half3(res), 1.0);
}";

    private const string VibrantHdSksl = @"
uniform shader uTex;
uniform float2 uSrcSize;
uniform float2 uDstSize;
float3 tap(float2 p) { return float3(uTex.eval(clamp(p, float2(0.5), uSrcSize - float2(0.5))).rgb); }
half4 main(float2 fragCoord) {
    float2 p = fragCoord * (uSrcSize / uDstSize);
    float3 c = tap(p);
    float3 blur = 0.25 * (tap(p + float2(1.0, 0.0)) + tap(p - float2(1.0, 0.0)) + tap(p + float2(0.0, 1.0)) + tap(p - float2(0.0, 1.0)));
    float3 sharp = clamp(c + (c - blur) * 0.35, 0.0, 1.0);
    float l = dot(sharp, float3(0.299, 0.587, 0.114));
    float3 sat = clamp(mix(float3(l), sharp, 1.18), 0.0, 1.0);
    return half4(half3(pow(sat, float3(0.95))), 1.0);
}";

    private const string NtscCompositeSksl = @"
uniform shader uTex;
uniform float2 uSrcSize;
uniform float2 uDstSize;
float3 tap(float2 p) { return float3(uTex.eval(clamp(p, float2(0.5), uSrcSize - float2(0.5))).rgb); }
half4 main(float2 fragCoord) {
    float2 p = fragCoord * (uSrcSize / uDstSize);
    float3 c  = tap(p);
    float3 c1 = tap(p + float2(0.75, 0.0));
    float3 c2 = tap(p - float2(0.75, 0.0));
    float y = dot(c, float3(0.299, 0.587, 0.114));
    float3 chroma = 0.5 * c + 0.25 * (c1 + c2);
    float3 res = clamp(float3(y) + (chroma - float3(dot(chroma, float3(0.299, 0.587, 0.114)))) * 1.12, 0.0, 1.0);
    float scan = 0.90 + 0.10 * sin((fragCoord.y * uSrcSize.y / uDstSize.y) * 6.2831853);
    return half4(half3(res * scan), 1.0);
}";

    private const string Depth3DSksl = @"
uniform shader uTex;
uniform float2 uSrcSize;
uniform float2 uDstSize;
uniform float uMode;
uniform float uStrength;
uniform float uConvergence;
uniform float2 uMouse;

float luma(float3 c) { return dot(c, float3(0.299, 0.587, 0.114)); }
float3 sampleUV(float2 uv) {
    float2 p = clamp(uv * uSrcSize, float2(0.5), uSrcSize - float2(0.5));
    return float3(uTex.eval(p).rgb);
}
float estimateDepth(float2 uv, float3 c) {
    float l = luma(c);
    float mx = max(c.r, max(c.g, c.b));
    float mn = min(c.r, min(c.g, c.b));
    float sat = mx - mn;
    return clamp(l * 0.55 + sat * 0.20 + (1.0 - uv.y) * 0.25, 0.0, 1.0);
}
float3 sampleHaloFree(float2 uv, float2 shift) {
    float3 baseCol = sampleUV(uv);
    float baseD = estimateDepth(uv, baseCol);
    float2 sUv = clamp(uv + shift, float2(0.0), float2(1.0));
    float3 shifted = sampleUV(sUv);
    float shiftedD = estimateDepth(sUv, shifted);
    float occl = smoothstep(0.14, 0.36, abs(shiftedD - baseD));
    return mix(shifted, baseCol, occl * 0.65);
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uDstSize, float2(1.0));
    float depthShift = 0.016 * uStrength;
    float zeroPlane = 0.35 + uConvergence * 0.45;

    // 1 = Mouse Parallax 3D (halo-free occlusion-aware)
    if (uMode < 1.5) {
        float3 baseCol = sampleUV(uv);
        float d = estimateDepth(uv, baseCol);
        float2 off = -uMouse * depthShift * (d - zeroPlane);
        return half4(half3(sampleHaloFree(uv, off)), 1.0);
    }

    // 2 = Anaglyph Red/Cyan
    if (uMode < 2.5) {
        float3 baseCol = sampleUV(uv);
        float d = estimateDepth(uv, baseCol);
        float disp = depthShift * (d - zeroPlane);
        float3 left = sampleHaloFree(uv, float2(-disp, 0.0));
        float3 right = sampleHaloFree(uv, float2(disp, 0.0));
        return half4(half(left.r), half(right.g), half(right.b), 1.0);
    }

    // 3 = SBS XR, 4 = SBS Full, 6 = Cardboard VR
    if (uMode < 4.5 || (uMode > 5.5 && uMode < 6.5)) {
        bool isLeft = uv.x < 0.5;
        float2 eyeUv = float2(isLeft ? uv.x * 2.0 : (uv.x - 0.5) * 2.0, uv.y);
        if (uMode > 5.5) {
            float2 c = eyeUv - float2(0.5);
            float r2 = dot(c, c);
            eyeUv = float2(0.5) + c * (1.0 + 0.18 * r2);
            if (eyeUv.x < 0.0 || eyeUv.x > 1.0 || eyeUv.y < 0.0 || eyeUv.y > 1.0)
                return half4(0.0, 0.0, 0.0, 1.0);
        }
        float3 baseEye = sampleUV(eyeUv);
        float d = estimateDepth(eyeUv, baseEye);
        float disp = depthShift * (d - zeroPlane) * (isLeft ? -1.0 : 1.0);
        return half4(half3(sampleHaloFree(eyeUv, float2(disp, 0.0))), 1.0);
    }

    // 5 = Interlaced 3D, 7 = Reverse Interlaced 3D
    bool evenRow = mod(floor(fragCoord.y), 2.0) < 0.5;
    bool leftEye = (uMode > 6.5) ? !evenRow : evenRow;
    float3 baseRow = sampleUV(uv);
    float dRow = estimateDepth(uv, baseRow);
    float dispRow = depthShift * (dRow - zeroPlane) * (leftEye ? -1.0 : 1.0);
    return half4(half3(sampleHaloFree(uv, float2(dispRow, 0.0))), 1.0);
}";
}
