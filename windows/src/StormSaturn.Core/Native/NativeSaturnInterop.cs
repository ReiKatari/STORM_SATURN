// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Runtime.InteropServices;
using System.Text;

namespace StormSaturn.Core.Native;

[Flags]
public enum SaturnKeyMask : uint
{
    None  = 0,
    Up    = 1u << 0,
    Down  = 1u << 1,
    Left  = 1u << 2,
    Right = 1u << 3,
    A     = 1u << 4,
    B     = 1u << 5,
    C     = 1u << 6,
    X     = 1u << 7,
    Y     = 1u << 8,
    Z     = 1u << 9,
    L     = 1u << 10,
    R     = 1u << 11,
    Start = 1u << 12,
}

public enum SaturnCoreId : int
{
    Emir           = 0, // ymir_libretro (Ymir 0.4.0)
    Beetle         = 1, // mednafen_saturn_libretro (Beetle Saturn 1.32.1)
    YabaSanshiro   = 2, // yabasanshiro_libretro (YabaSanshiro 3.4.2, HW GLES/GL)
    Kronos         = 3, // kronos_libretro (Kronos 2.7.0, HW GL 4.3 / ST-V)
    Yabause        = 4, // yabause_libretro (Yabause 0.9.15, Software/HLE)
    YmirStandalone = 5, // Ymir Standalone 0.4.1 (Windows D3D12/SDL3)
    Unified        = 6, // STORM Saturn Core (Unified Auto-Hybrid / Performance HW / Accuracy SW JIT / Ymir Threaded) - Default
}

public enum SaturnConsoleModel : int
{
    SegaSaturn    = 0,
    SegaStv       = 2,
    Auto          = 3,
}

public enum SaturnExecutionProfile : int
{
    AutoHybrid    = 0,
    PerformanceHW = 1,
    AccuracySwJit = 2,
    YmirThreaded  = 3,
}

public enum SaturnCompilerMode : int
{
    Off           = 0,
    Compatibility = 0,
    Balanced      = 1,
    Supercharged  = 2,
    Performance   = 2,
    Maximum       = 3,
    Ultra         = 3,
    Auto          = 4,
}

public enum SaturnPlatformKind : int
{
    SegaSaturn    = 0,
    SegaStv       = 2,
    VSaturn       = 3,
    HiSaturn      = 4,
}

public static class SaturnPlatformExtensions
{
    public static string LinkedGroup(this SaturnPlatformKind p) => p switch
    {
        SaturnPlatformKind.SegaStv => "stv_arcade",
        _ => "saturn_family",
    };

    public static bool MatchesLinkedGroup(this SaturnPlatformKind a, SaturnPlatformKind b) =>
        a == b || a.LinkedGroup() == b.LinkedGroup();

    public static string FullDisplayName(this SaturnPlatformKind p) => p switch
    {
        SaturnPlatformKind.SegaStv => "Sega ST-V",
        SaturnPlatformKind.VSaturn => "JVC Victor V-Saturn",
        SaturnPlatformKind.HiSaturn => "Hitachi Hi-Saturn",
        _ => "Sega Saturn",
    };
}

public enum SaturnCartridge : int
{
    Auto         = 0,
    None         = 1,
    BackupRam    = 2,
    ExtRam1Mb    = 3,
    ExtRam4Mb    = 4,
    RomKof95     = 5,
    RomUltraman  = 6,
}

public enum SaturnRegion : int
{
    Auto = 0,
    Jp   = 1,
    Na   = 2,
    Eu   = 3,
    Tw   = 4,
    Kr   = 5,
}

public enum SaturnPadType : int
{
    Standard6Btn = 0,
    Analog3D     = 1,
}

public enum SaturnPixelFormat : int
{
    Rgba8888 = 0,
    Bgra8888 = 1,
}

public enum SaturnVideoFilter : int
{
    Nearest       = 0,
    Bilinear      = 1,
    CrtScanlines  = 2,
    DitherBlend   = 3,
    SharpBilinear = 4,
    VibrantHd     = 5,
    NtscComposite = 6,
    Fsr1          = 7,
    Fsr3          = 8,
}

public enum SaturnFsrQuality : int
{
    NativeAA         = 0,
    SuperQuality     = 1,
    Quality          = 2,
    Balanced         = 3,
    Performance      = 4,
    UltraPerformance = 5,
}

public enum Saturn3DMode : int
{
    Off               = 0,
    GyroParallax      = 1,
    Anaglyph          = 2,
    SbsXr             = 3,
    SbsFull           = 4,
    Interlaced        = 5,
    CardboardVr       = 6,
    ReverseInterlaced = 7,
}

public enum SaturnPerfMode : int
{
    Auto        = 0,
    Battery     = 1,
    Balanced    = 2,
    Performance = 3,
}

public enum SaturnMemoryRegion : int
{
    WorkRamHigh = 0, // 0x06000000 - 0x060FFFFF (1 MiB)
    WorkRamLow  = 1, // 0x00200000 - 0x002FFFFF (1 MiB)
    AllWorkRam  = 2, // 2 MiB combined (Low + High)
    BackupRam   = 3, // Internal 32 KiB Backup SRAM
}

public enum SaturnSearchCmp : int
{
    Eq        = 0,
    Neq       = 1,
    Gt        = 2,
    Lt        = 3,
    Changed   = 4,
    Unchanged = 5,
    Increased = 6,
    Decreased = 7,
}

public enum SaturnRaEventType : int
{
    None             = 0,
    AchTriggered     = 1,
    AchPrimed        = 2,
    AchUnprimed      = 3,
    AchMeasured      = 4,
    LboardStarted    = 5,
    LboardUpdated    = 6,
    LboardCanceled   = 7,
    LboardTriggered  = 8,
    AchReset         = 9,
}

[StructLayout(LayoutKind.Sequential)]
public unsafe struct StormSaturnDiscInfo
{
    public fixed byte title[128];
    public fixed byte product_id[32];
    public fixed byte version[16];
    public fixed byte release_date[16];
    public fixed byte region[32];
    public fixed byte maker[32];
    public fixed byte format[16];
    public int disc_number;
    public int disc_total;
    public fixed byte ra_hash[33];
    public fixed byte active_core_name[32];
    public fixed byte active_core_version[32];
    public int active_core_id;
    public int recommended_cart;
    public int supports_3d_pad;
    public ulong file_size_bytes;

    public readonly string GetTitle() { fixed (byte* p = title) return ReadFixedUtf8(p, 128); }
    public readonly string GetProductId() { fixed (byte* p = product_id) return ReadFixedUtf8(p, 32); }
    public readonly string GetVersion() { fixed (byte* p = version) return ReadFixedUtf8(p, 16); }
    public readonly string GetReleaseDate() { fixed (byte* p = release_date) return ReadFixedUtf8(p, 16); }
    public readonly string GetRegion() { fixed (byte* p = region) return ReadFixedUtf8(p, 32); }
    public readonly string GetMaker() { fixed (byte* p = maker) return ReadFixedUtf8(p, 32); }
    public readonly string GetFormat() { fixed (byte* p = format) return ReadFixedUtf8(p, 16); }
    public readonly string GetRaHash() { fixed (byte* p = ra_hash) return ReadFixedUtf8(p, 33); }
    public readonly string GetActiveCoreName() { fixed (byte* p = active_core_name) return ReadFixedUtf8(p, 32); }
    public readonly string GetActiveCoreVersion() { fixed (byte* p = active_core_version) return ReadFixedUtf8(p, 32); }

    internal static string ReadFixedUtf8(byte* ptr, int maxLen)
    {
        int len = 0;
        while (len < maxLen && ptr[len] != 0) len++;
        return len == 0 ? string.Empty : Encoding.UTF8.GetString(ptr, len);
    }

    internal static void WriteFixedUtf8(byte* dst, int maxLen, string? value)
    {
        new Span<byte>(dst, maxLen).Clear();
        if (string.IsNullOrWhiteSpace(value)) return;
        byte[] utf8 = Encoding.UTF8.GetBytes(value.Trim());
        int count = Math.Min(utf8.Length, maxLen - 1);
        utf8.AsSpan(0, count).CopyTo(new Span<byte>(dst, count));
    }
}

[StructLayout(LayoutKind.Sequential)]
public unsafe struct StormSaturnBiosStatus
{
    public int has_jp_bios;
    public int jp_md5_valid;
    public int has_us_eu_bios;
    public int us_eu_md5_valid;
    public int has_generic_bios;
    public int has_kof95_rom;
    public int has_ultraman_rom;
    public int has_stv_bios;
    public fixed byte jp_md5[33];
    public fixed byte us_eu_md5[33];
    public fixed byte generic_md5[33];

    public readonly string GetJpMd5() { fixed (byte* p = jp_md5) return StormSaturnDiscInfo.ReadFixedUtf8(p, 33); }
    public readonly string GetUsEuMd5() { fixed (byte* p = us_eu_md5) return StormSaturnDiscInfo.ReadFixedUtf8(p, 33); }
    public readonly string GetGenericMd5() { fixed (byte* p = generic_md5) return StormSaturnDiscInfo.ReadFixedUtf8(p, 33); }
}

[StructLayout(LayoutKind.Sequential)]
public unsafe struct StormSaturnConfig
{
    public int core_id;
    public int resolution_scale;
    public int region;
    public int cartridge;
    public int pad_type_p1;
    public int pad_type_p2;
    public int hle_bios_fallback;
    public int deinterlace;
    public int transparent_mesh;
    public int sh2_cache_emulation;
    public int threaded_vdp;
    public int overscan_crop;
    public int first_scanline;
    public int last_scanline;
    public int widescreen_16_9;
    public int frame_skip;
    public int video_filter;
    public int depth_3d_mode;
    public int depth_3d_strength;
    public float master_volume;
    public int audio_interp_mode;
    public int rewind_enabled;
    public int rewind_buffer_mb;
    public int rewind_interval;
    public fixed byte cores_dir[512];
    public fixed byte system_dir[512];
    public fixed byte save_dir[512];

    public void SetCoresDir(string? path) { fixed (byte* p = cores_dir) StormSaturnDiscInfo.WriteFixedUtf8(p, 512, path); }
    public void SetSystemDir(string? path) { fixed (byte* p = system_dir) StormSaturnDiscInfo.WriteFixedUtf8(p, 512, path); }
    public void SetSaveDir(string? path) { fixed (byte* p = save_dir) StormSaturnDiscInfo.WriteFixedUtf8(p, 512, path); }
}

[StructLayout(LayoutKind.Sequential)]
public unsafe struct StormSaturnRaEvent
{
    public int type;
    public uint id;
    public int value;
    public int target;
    public fixed byte formatted[64];

    public readonly string GetFormatted()
    {
        fixed (byte* p = formatted) return StormSaturnDiscInfo.ReadFixedUtf8(p, 64);
    }
}

public enum StormNetplayMode : int
{
    None           = 0,
    Local          = 1,
    LanHost        = 2,
    LanClient      = 3,
    InternetHost   = 4,
    InternetClient = 5,
    LocalNetHost   = 6,
    LocalNetClient = 7,
}

[StructLayout(LayoutKind.Sequential)]
public unsafe struct StormNetplayStatus
{
    public int mode;
    public int active;
    public int connected;
    public int player_slot;
    public int player_count;
    public int ping_ms;
    public ulong tx_packets;
    public ulong rx_packets;
    public fixed byte room_code[64];
    public fixed byte status_text[64];

    public readonly string GetRoomCode() { fixed (byte* p = room_code) return StormSaturnDiscInfo.ReadFixedUtf8(p, 64); }
    public readonly string GetStatusText() { fixed (byte* p = status_text) return StormSaturnDiscInfo.ReadFixedUtf8(p, 64); }
}

[StructLayout(LayoutKind.Sequential)]
public unsafe struct StormNetplayLanRoom
{
    public fixed byte host_ip[64];
    public ushort port;
    public fixed byte room_name[64];
    public fixed byte emulator[32];
    public fixed byte game_title[128];
    public int player_count;

    public readonly string GetHostIp() { fixed (byte* p = host_ip) return StormSaturnDiscInfo.ReadFixedUtf8(p, 64); }
    public readonly string GetRoomName() { fixed (byte* p = room_name) return StormSaturnDiscInfo.ReadFixedUtf8(p, 64); }
    public readonly string GetEmulator() { fixed (byte* p = emulator) return StormSaturnDiscInfo.ReadFixedUtf8(p, 32); }
    public readonly string GetGameTitle() { fixed (byte* p = game_title) return StormSaturnDiscInfo.ReadFixedUtf8(p, 128); }
}

public sealed record SaturnNetplayRoomInfo(
    string HostIp,
    ushort Port,
    string RoomName,
    string Emulator,
    string GameTitle,
    int PlayerCount
);

public sealed record SaturnNetplayStatusInfo(
    StormNetplayMode Mode,
    bool Active,
    bool Connected,
    int PlayerSlot,
    int PlayerCount,
    int PingMs,
    ulong TxPackets,
    ulong RxPackets,
    string RoomCode,
    string StatusText
);

/// <summary>
/// Complete P/Invoke bindings for storm_saturn_core.dll matching core/include/storm_saturn_core.h 1:1.
/// </summary>
public static unsafe partial class NativeSaturnInterop
{
    public const string DllName = "storm_saturn_core";

    public const int StormOk = 0;
    public const int StormErrGeneric = -1;
    public const int StormErrInvalidArg = -2;
    public const int StormErrCoreLoad = -3;
    public const int StormErrRomLoad = -4;
    public const int StormErrBiosMissing = -5;
    public const int StormErrHardcoreBlocked = -10;

    private static nint s_loadedHandle;

    static NativeSaturnInterop()
    {
        NativeLibrary.SetDllImportResolver(typeof(NativeSaturnInterop).Assembly, (name, assembly, searchPath) =>
        {
            if (!string.Equals(name, DllName, StringComparison.OrdinalIgnoreCase))
            {
                return nint.Zero;
            }

            string baseDir = AppContext.BaseDirectory;
            string[] candidates =
            [
                Path.Combine(baseDir, "storm_saturn_core.dll"),
                Path.Combine(baseDir, "native", "storm_saturn_core.dll"),
                Path.Combine(baseDir, "runtimes", "win-x64", "native", "storm_saturn_core.dll"),
                @"F:\STORM SATURN\core\build_win\storm_saturn_core.dll",
                @"F:\STORM SATURN\core\build_win\Release\storm_saturn_core.dll"
            ];

            foreach (string candidate in candidates)
            {
                if (File.Exists(candidate) && NativeLibrary.TryLoad(candidate, out nint handle))
                {
                    s_loadedHandle = handle;
                    return handle;
                }
            }

            if (NativeLibrary.TryLoad(name, assembly, searchPath, out nint fallback))
            {
                s_loadedHandle = fallback;
                return fallback;
            }
            return nint.Zero;
        });
    }

    public static bool HasExport(string symbolName)
        => IsAvailable && s_loadedHandle != nint.Zero && NativeLibrary.TryGetExport(s_loadedHandle, symbolName, out _);

    public static bool HasUnifiedCompilerApi => HasExport("storm_saturn_set_compiler_config");
    public static bool HasConsoleModelApi => HasExport("storm_saturn_set_console_model");
    public static bool HasCompilerTelemetryApi => HasExport("storm_saturn_get_compiler_telemetry");
    public static bool HasRunFramesApi => HasExport("storm_saturn_run_frames");

    public static bool IsAvailable
    {
        get
        {
            try
            {
                return !string.IsNullOrEmpty(GetVersionString());
            }
            catch
            {
                return false;
            }
        }
    }

    public static string GetVersionString()
    {
        byte* ptr = storm_saturn_version();
        return ptr == null ? string.Empty : (Marshal.PtrToStringUTF8((nint)ptr) ?? string.Empty);
    }

    // Lifecycle
    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial byte* storm_saturn_version();

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial nint storm_saturn_create();

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial void storm_saturn_destroy(nint ctx);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial void storm_saturn_reset(nint ctx);

    // Configuration & Core Availability
    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial void storm_saturn_get_default_config(StormSaturnConfig* out_cfg);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_set_config(nint ctx, StormSaturnConfig* cfg);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_set_compiler_options(nint ctx, int storm_compiler_enabled, int perf_mode, int sh2_overclock_pct);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_set_console_model(nint ctx, int console_model);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_set_compiler_config(
        nint ctx,
        int compiler_mode,
        int cache_mb,
        int sh2_overclock_pct,
        int threaded_vdp,
        int threaded_scsp,
        int rbg_compute,
        int fast_cd,
        int exec_profile);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_get_compiler_telemetry(nint ctx, byte* out_buf, int out_cap);

    public static int storm_saturn_get_compiler_telemetry(nint ctx, StringBuilder outBuf, int outCap)
    {
        if (ctx == nint.Zero || outBuf == null || outCap <= 0 || !HasCompilerTelemetryApi) return StormErrInvalidArg;
        int cap = Math.Clamp(outCap, 1, 4096);
        byte* buf = stackalloc byte[cap];
        int rc = storm_saturn_get_compiler_telemetry(ctx, buf, cap);
        outBuf.Clear();
        string txt = StormSaturnDiscInfo.ReadFixedUtf8(buf, cap);
        if (!string.IsNullOrEmpty(txt)) outBuf.Append(txt);
        return rc;
    }

    public static int TrySetConsoleModel(nint ctx, int consoleModel)
    {
        if (ctx == nint.Zero || !HasConsoleModelApi) return StormErrGeneric;
        try { return storm_saturn_set_console_model(ctx, consoleModel); }
        catch (EntryPointNotFoundException) { return StormErrGeneric; }
    }

    public static int TrySetCompilerConfig(
        nint ctx,
        int compilerMode,
        int cacheMb,
        int sh2OverclockPct,
        int threadedVdp,
        int threadedScsp,
        int rbgCompute,
        int fastCd,
        int execProfile)
    {
        if (ctx == nint.Zero || !HasUnifiedCompilerApi) return StormErrGeneric;
        try
        {
            return storm_saturn_set_compiler_config(
                ctx, compilerMode, cacheMb, sh2OverclockPct,
                threadedVdp, threadedScsp, rbgCompute, fastCd, execProfile);
        }
        catch (EntryPointNotFoundException)
        {
            return StormErrGeneric;
        }
    }

    public static string TryGetCompilerTelemetry(nint ctx)
    {
        if (ctx == nint.Zero || !HasCompilerTelemetryApi) return string.Empty;
        try
        {
            var sb = new StringBuilder(512);
            return storm_saturn_get_compiler_telemetry(ctx, sb, sb.Capacity) >= 0 ? sb.ToString() : string.Empty;
        }
        catch (EntryPointNotFoundException)
        {
            return string.Empty;
        }
    }

    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_is_core_available(string cores_dir, int core_id);

    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_get_core_info(
        string cores_dir,
        int core_id,
        byte* out_name,
        int name_cap,
        byte* out_version,
        int ver_cap,
        int* out_hw_render);

    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_inspect_bios(string system_dir, StormSaturnBiosStatus* out_status);

    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_sync_bios_aliases(string system_dir);

    // Disc Loading & Inspection
    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_load_game(nint ctx, string disc_path);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial void storm_saturn_unload_game(nint ctx);

    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_inspect_disc(string disc_path, StormSaturnDiscInfo* out_info);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_get_disc_info(nint ctx, StormSaturnDiscInfo* out_info);

    // Multi-Disc Swapping (.m3u / CD tray)
    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_disc_get_count(nint ctx);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_disc_get_index(nint ctx);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_disc_swap(nint ctx, int new_index);

    // Execution & Input
    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial void storm_saturn_set_keys(nint ctx, int port, uint mask);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial void storm_saturn_set_analog(nint ctx, int port, short lx, short ly, ushort l_trig, ushort r_trig);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_run_frame(nint ctx);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_run_frames(nint ctx, int count, int skipIntermediateVideo);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial void storm_saturn_set_fast_forward(nint ctx, float mult);

    // Video
    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_get_video_info(nint ctx, int* out_w, int* out_h, float* out_fps, float* out_aspect);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_copy_frame(nint ctx, uint* dst, int dst_stride_px, int pixel_format);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_get_raw_frame_rgba(nint ctx, uint** out_ptr, int* out_w, int* out_h);

    // Audio
    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_read_audio(nint ctx, short* dst_interleaved, int max_frames);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_get_audio_sample_rate(nint ctx);

    // Save States & Backup RAM
    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_save_state_file(nint ctx, string path);

    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_load_state_file(nint ctx, string path);

    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_save_backup_ram(nint ctx, string path);

    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_load_backup_ram(nint ctx, string path);

    // Rewind
    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_rewind_step(nint ctx);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_rewind_available_frames(nint ctx);

    // Cheats & RAM Cheat Finder
    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial void storm_saturn_cheats_clear(nint ctx);

    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_cheat_add(nint ctx, string name, string code, int enabled);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial nuint storm_saturn_read_memory(nint ctx, int region, uint addr, byte* dst, nuint len);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_write_memory(nint ctx, int region, uint addr, byte* src, nuint len);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_mem_search_reset(nint ctx, int region, int value_size_bytes);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_mem_search_filter(nint ctx, int cmp_op, uint target_value);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_mem_search_get_results(nint ctx, uint* out_addrs, uint* out_vals, int max_count);

    // RetroAchievements (rcheevos 12.5.0, RC_CONSOLE_SATURN = 39)
    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_compute_ra_hash(string disc_path, byte* out_hash_33);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_get_loaded_ra_hash(nint ctx, byte* out_hash_33);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_set_hardcore_mode(nint ctx, int enabled);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_get_hardcore_mode(nint ctx);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial void storm_saturn_ra_reset(nint ctx);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial void storm_saturn_ra_clear_all(nint ctx);

    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_ra_activate_achievement(nint ctx, uint id, string memaddr);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial void storm_saturn_ra_deactivate_achievement(nint ctx, uint id);

    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_ra_activate_leaderboard(nint ctx, uint id, string memaddr, string format);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial void storm_saturn_ra_deactivate_leaderboard(nint ctx, uint id);

    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_ra_activate_rich_presence(nint ctx, string script);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_ra_poll_event(nint ctx, StormSaturnRaEvent* out_event);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_ra_get_rich_presence(nint ctx, byte* out_buf, int buf_size);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_ra_get_achievement_measured(nint ctx, uint id, uint* out_val, uint* out_target);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_ra_get_achievement_state(nint ctx, uint id);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_ra_serialize_progress(nint ctx, byte* dst, int capacity);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_ra_deserialize_progress(nint ctx, byte* src, int size);

    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_ra_build_login_request(
        string username, string password, string api_token,
        byte* out_url, int url_cap, byte* out_post, int post_cap);

    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_ra_build_start_session_request(
        string username, string api_token, uint game_id, string game_hash, int hardcore,
        byte* out_url, int url_cap, byte* out_post, int post_cap);

    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_ra_build_award_request(
        string username, string api_token, uint achievement_id, int hardcore, string game_hash,
        byte* out_url, int url_cap, byte* out_post, int post_cap);

    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_ra_build_lboard_request(
        string username, string api_token, uint lboard_id, int score, string game_hash,
        byte* out_url, int url_cap, byte* out_post, int post_cap);

    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_ra_build_ping_request(
        string username, string api_token, uint game_id, string rich_presence, string game_hash, int hardcore,
        byte* out_url, int url_cap, byte* out_post, int post_cap);

    // High-level managed helpers
    public static bool PollRaEvent(nint ctx, out StormSaturnRaEvent ev)
    {
        ev = default;
        if (ctx == nint.Zero || !IsAvailable) return false;
        StormSaturnRaEvent tmp = default;
        if (storm_saturn_ra_poll_event(ctx, &tmp) != 0)
        {
            ev = tmp;
            return true;
        }
        return false;
    }

    public static string GetRichPresence(nint ctx)
    {
        if (ctx == nint.Zero || !IsAvailable) return string.Empty;
        byte* buf = stackalloc byte[512];
        int len = storm_saturn_ra_get_rich_presence(ctx, buf, 512);
        return len > 0 ? StormSaturnDiscInfo.ReadFixedUtf8(buf, 512) : string.Empty;
    }

    public static string? GetLoadedRaHash(nint ctx)
    {
        if (ctx == nint.Zero || !IsAvailable) return null;
        byte* buf = stackalloc byte[33];
        if (storm_saturn_get_loaded_ra_hash(ctx, buf) != 0) return null;
        string hash = StormSaturnDiscInfo.ReadFixedUtf8(buf, 33);
        return hash.Length == 32 ? hash : null;
    }

    public static string ComputeRaHash(string discPath)
    {
        if (string.IsNullOrWhiteSpace(discPath) || !File.Exists(discPath) || !IsAvailable) return string.Empty;
        byte* buf = stackalloc byte[33];
        if (storm_saturn_compute_ra_hash(discPath, buf) != 0) return string.Empty;
        return StormSaturnDiscInfo.ReadFixedUtf8(buf, 33);
    }

    public static byte[] SerializeRaProgress(nint ctx)
    {
        if (ctx == nint.Zero || !IsAvailable) return [];
        int need = storm_saturn_ra_serialize_progress(ctx, null, 0);
        if (need <= 0) return [];
        byte[] buf = new byte[need];
        fixed (byte* p = buf)
        {
            int written = storm_saturn_ra_serialize_progress(ctx, p, buf.Length);
            if (written <= 0) return [];
            if (written < buf.Length) Array.Resize(ref buf, written);
            return buf;
        }
    }

    public static bool DeserializeRaProgress(nint ctx, byte[] data)
    {
        if (ctx == nint.Zero || data == null || data.Length == 0 || !IsAvailable) return false;
        fixed (byte* p = data)
        {
            return storm_saturn_ra_deserialize_progress(ctx, p, data.Length) == 0;
        }
    }

    public static bool BuildLoginRequest(string username, string password, string apiToken, out string url, out string postBody)
    {
        url = string.Empty;
        postBody = string.Empty;
        if (!IsAvailable) return false;
        byte* pu = stackalloc byte[1024];
        byte* pp = stackalloc byte[2048];
        if (storm_saturn_ra_build_login_request(username ?? string.Empty, password ?? string.Empty, apiToken ?? string.Empty, pu, 1024, pp, 2048) != 0)
            return false;
        url = StormSaturnDiscInfo.ReadFixedUtf8(pu, 1024);
        postBody = StormSaturnDiscInfo.ReadFixedUtf8(pp, 2048);
        return !string.IsNullOrWhiteSpace(url);
    }

    public static bool BuildStartSessionRequest(string username, string apiToken, uint gameId, string gameHash, bool hardcore, out string url, out string postBody)
    {
        url = string.Empty;
        postBody = string.Empty;
        if (!IsAvailable) return false;
        byte* pu = stackalloc byte[1024];
        byte* pp = stackalloc byte[2048];
        if (storm_saturn_ra_build_start_session_request(username ?? string.Empty, apiToken ?? string.Empty, gameId, gameHash ?? string.Empty, hardcore ? 1 : 0, pu, 1024, pp, 2048) != 0)
            return false;
        url = StormSaturnDiscInfo.ReadFixedUtf8(pu, 1024);
        postBody = StormSaturnDiscInfo.ReadFixedUtf8(pp, 2048);
        return !string.IsNullOrWhiteSpace(url);
    }

    public static bool BuildAwardRequest(string username, string apiToken, uint achievementId, bool hardcore, string gameHash, out string url, out string postBody)
    {
        url = string.Empty;
        postBody = string.Empty;
        if (!IsAvailable) return false;
        byte* pu = stackalloc byte[1024];
        byte* pp = stackalloc byte[2048];
        if (storm_saturn_ra_build_award_request(username ?? string.Empty, apiToken ?? string.Empty, achievementId, hardcore ? 1 : 0, gameHash ?? string.Empty, pu, 1024, pp, 2048) != 0)
            return false;
        url = StormSaturnDiscInfo.ReadFixedUtf8(pu, 1024);
        postBody = StormSaturnDiscInfo.ReadFixedUtf8(pp, 2048);
        return !string.IsNullOrWhiteSpace(url);
    }

    public static bool BuildLboardRequest(string username, string apiToken, uint lboardId, int score, string gameHash, out string url, out string postBody)
    {
        url = string.Empty;
        postBody = string.Empty;
        if (!IsAvailable) return false;
        byte* pu = stackalloc byte[1024];
        byte* pp = stackalloc byte[2048];
        if (storm_saturn_ra_build_lboard_request(username ?? string.Empty, apiToken ?? string.Empty, lboardId, score, gameHash ?? string.Empty, pu, 1024, pp, 2048) != 0)
            return false;
        url = StormSaturnDiscInfo.ReadFixedUtf8(pu, 1024);
        postBody = StormSaturnDiscInfo.ReadFixedUtf8(pp, 2048);
        return !string.IsNullOrWhiteSpace(url);
    }

    public static bool BuildPingRequest(string username, string apiToken, uint gameId, string richPresence, string gameHash, bool hardcore, out string url, out string postBody)
    {
        url = string.Empty;
        postBody = string.Empty;
        if (!IsAvailable) return false;
        byte* pu = stackalloc byte[1024];
        byte* pp = stackalloc byte[2048];
        if (storm_saturn_ra_build_ping_request(username ?? string.Empty, apiToken ?? string.Empty, gameId, richPresence ?? string.Empty, gameHash ?? string.Empty, hardcore ? 1 : 0, pu, 1024, pp, 2048) != 0)
            return false;
        url = StormSaturnDiscInfo.ReadFixedUtf8(pu, 1024);
        postBody = StormSaturnDiscInfo.ReadFixedUtf8(pp, 2048);
        return !string.IsNullOrWhiteSpace(url);
    }

    // Unified Netplay (Local / LAN / Internet / Local-over-Internet)
    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_netplay_start_local(nint ctx, string game_title);

    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_netplay_start_lan_host(nint ctx, string game_title, string room_name, ushort tcp_port);

    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_netplay_start_lan_client(nint ctx, string host_ip, ushort tcp_port);

    [LibraryImport(DllName, StringMarshalling = StringMarshalling.Utf8)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_netplay_start_internet(
        nint ctx,
        int mode,
        string room_code,
        int player_slot,
        string game_title,
        nint relay_cb,
        nint user_data);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_netplay_discover_lan(StormNetplayLanRoom* out_rooms, int max_rooms, int timeout_ms);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_netplay_push_relay_packet(
        nint ctx,
        uint frame,
        ushort channel,
        byte player_slot,
        byte flags,
        byte* payload,
        ushort payload_len);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_netplay_get_status(nint ctx, StormNetplayStatus* out_status);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial void storm_saturn_netplay_stop(nint ctx);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_netplay_send_input(nint ctx, uint frame, byte player_slot, uint pad_mask);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_netplay_poll_input(nint ctx, uint* out_frame, byte* out_player_slot, uint* out_pad_mask);

    [LibraryImport(DllName)]
    [UnmanagedCallConv(CallConvs = [typeof(System.Runtime.CompilerServices.CallConvCdecl)])]
    public static partial int storm_saturn_netplay_set_relay_info(nint ctx, int player_count, int ping_ms);

    public static bool HasNetplayApi => HasExport("storm_saturn_netplay_start_local");

    public static int NetplayStartLocal(nint ctx, string gameTitle)
    {
        if (ctx == nint.Zero || !IsAvailable || !HasNetplayApi) return StormErrGeneric;
        return storm_saturn_netplay_start_local(ctx, gameTitle ?? string.Empty);
    }

    public static int NetplayStartLanHost(nint ctx, string gameTitle, string roomName, ushort tcpPort = 54325)
    {
        if (ctx == nint.Zero || !IsAvailable || !HasNetplayApi) return StormErrGeneric;
        return storm_saturn_netplay_start_lan_host(ctx, gameTitle ?? string.Empty, roomName ?? string.Empty, tcpPort);
    }

    public static int NetplayStartLanClient(nint ctx, string hostIp, ushort tcpPort = 54325)
    {
        if (ctx == nint.Zero || !IsAvailable || !HasNetplayApi) return StormErrGeneric;
        return storm_saturn_netplay_start_lan_client(ctx, hostIp ?? "127.0.0.1", tcpPort);
    }

    public static int NetplayStartInternet(
        nint ctx,
        StormNetplayMode mode,
        string roomCode,
        int playerSlot,
        string gameTitle,
        nint relayCallbackPtr = 0,
        nint userData = 0)
    {
        if (ctx == nint.Zero || !IsAvailable || !HasNetplayApi) return StormErrGeneric;
        return storm_saturn_netplay_start_internet(
            ctx,
            (int)mode,
            roomCode ?? string.Empty,
            playerSlot,
            gameTitle ?? string.Empty,
            relayCallbackPtr,
            userData);
    }

    public static List<SaturnNetplayRoomInfo> NetplayDiscoverLan(int timeoutMs = 600)
    {
        var list = new List<SaturnNetplayRoomInfo>();
        if (!IsAvailable || !HasExport("storm_saturn_netplay_discover_lan")) return list;
        const int maxRooms = 16;
        StormNetplayLanRoom* rooms = stackalloc StormNetplayLanRoom[maxRooms];
        int count = storm_saturn_netplay_discover_lan(rooms, maxRooms, timeoutMs);
        for (int i = 0; i < count && i < maxRooms; i++)
        {
            list.Add(new SaturnNetplayRoomInfo(
                rooms[i].GetHostIp(),
                rooms[i].port,
                rooms[i].GetRoomName(),
                rooms[i].GetEmulator(),
                rooms[i].GetGameTitle(),
                rooms[i].player_count));
        }
        return list;
    }

    public static int NetplayPushRelayPacket(nint ctx, uint frame, ushort channel, byte playerSlot, byte flags, ReadOnlySpan<byte> payload)
    {
        if (ctx == nint.Zero || !IsAvailable || !HasExport("storm_saturn_netplay_push_relay_packet")) return StormErrGeneric;
        fixed (byte* ptr = payload)
        {
            ushort len = (ushort)Math.Min(payload.Length, 60000);
            return storm_saturn_netplay_push_relay_packet(ctx, frame, channel, playerSlot, flags, ptr, len);
        }
    }

    public static int NetplaySendInput(nint ctx, uint frame, byte playerSlot, uint padMask)
    {
        if (ctx == nint.Zero || !IsAvailable || !HasExport("storm_saturn_netplay_send_input")) return StormErrGeneric;
        return storm_saturn_netplay_send_input(ctx, frame, playerSlot, padMask);
    }

    public static bool NetplayPollInput(nint ctx, out uint frame, out byte playerSlot, out uint padMask)
    {
        frame = 0;
        playerSlot = 0;
        padMask = 0;
        if (ctx == nint.Zero || !IsAvailable || !HasExport("storm_saturn_netplay_poll_input")) return false;
        uint f = 0;
        byte s = 0;
        uint m = 0;
        if (storm_saturn_netplay_poll_input(ctx, &f, &s, &m) == 0) return false;
        frame = f;
        playerSlot = s;
        padMask = m;
        return true;
    }

    public static int NetplaySetRelayInfo(nint ctx, int playerCount, int pingMs)
    {
        if (ctx == nint.Zero || !IsAvailable || !HasExport("storm_saturn_netplay_set_relay_info")) return StormErrGeneric;
        return storm_saturn_netplay_set_relay_info(ctx, playerCount, pingMs);
    }

    public static SaturnNetplayStatusInfo? NetplayGetStatus(nint ctx)
    {
        if (ctx == nint.Zero || !IsAvailable || !HasExport("storm_saturn_netplay_get_status")) return null;
        StormNetplayStatus st = default;
        if (storm_saturn_netplay_get_status(ctx, &st) != 0) return null;
        return new SaturnNetplayStatusInfo(
            (StormNetplayMode)st.mode,
            st.active != 0,
            st.connected != 0,
            st.player_slot,
            st.player_count,
            st.ping_ms,
            st.tx_packets,
            st.rx_packets,
            st.GetRoomCode(),
            st.GetStatusText());
    }

    public static void NetplayStop(nint ctx)
    {
        if (ctx == nint.Zero || !IsAvailable || !HasExport("storm_saturn_netplay_stop")) return;
        storm_saturn_netplay_stop(ctx);
    }
}
