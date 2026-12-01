// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using StormSaturn.Core.Native;
using StormSaturn.Core.Paths;

namespace StormSaturn.Core.Engine;

public sealed record SaturnCoreDescriptor(
    SaturnCoreId Id,
    string DisplayName,
    string Version,
    string BinaryName,
    string UserAgentSegment,
    bool IsStandalone,
    bool SupportsHighResGl,
    bool SupportsRetroAchievements,
    bool SupportsStvArcade,
    string Summary
);

/// <summary>
/// Catalog of all Windows Sega Saturn emulation engines supported by STORM SATURN.
/// </summary>
public static class SaturnCoreCatalog
{
    public static readonly IReadOnlyList<SaturnCoreDescriptor> AllCores =
    [
        new(
            SaturnCoreId.Unified,
            "STORM Saturn Core (Unified)",
            "1.9.0",
            "storm_saturn_core.dll",
            "storm_saturn/1.9.0",
            IsStandalone: false,
            SupportsHighResGl: true,
            SupportsRetroAchievements: true,
            SupportsStvArcade: true,
            Summary: "Unified STORM Saturn engine with Auto-Hybrid, Performance HW, Accuracy SW JIT, and Ymir Threaded profiles"
        ),
        new(
            SaturnCoreId.Emir,
            "Emir (Ymir 0.4.0)",
            "0.4.0",
            "ymir_libretro.dll",
            "ymir/0.4.0",
            IsStandalone: false,
            SupportsHighResGl: false,
            SupportsRetroAchievements: true,
            SupportsStvArcade: false,
            Summary: "Default Ymir Libretro core with deinterlacing, SH-2 cache accuracy, and integrated RetroAchievements"
        ),
        new(
            SaturnCoreId.YmirStandalone,
            "Ymir Standalone (0.4.1)",
            "0.4.1",
            "ymir-sdl3.exe",
            "ymir-standalone/0.4.1",
            IsStandalone: true,
            SupportsHighResGl: true,
            SupportsRetroAchievements: false,
            SupportsStvArcade: false,
            Summary: "Launches bundled cores/ymir/ymir-sdl3.exe with D3D12 hardware acceleration and full BIOS integration"
        ),
        new(
            SaturnCoreId.Beetle,
            "Beetle Saturn (1.32.1)",
            "1.32.1",
            "mednafen_saturn_libretro.dll",
            "mednafen_saturn/1.32.1",
            IsStandalone: false,
            SupportsHighResGl: false,
            SupportsRetroAchievements: true,
            SupportsStvArcade: false,
            Summary: "Reference cycle-level accuracy and primary RetroAchievements Saturn core"
        ),
        new(
            SaturnCoreId.Kronos,
            "Kronos (2.7.0)",
            "2.7.0",
            "kronos_libretro.dll",
            "kronos/2.7.0",
            IsStandalone: false,
            SupportsHighResGl: true,
            SupportsRetroAchievements: true,
            SupportsStvArcade: true,
            Summary: "High-Resolution OpenGL Core 4.3 (1x..8x) and Sega ST-V arcade hardware"
        ),
        new(
            SaturnCoreId.YabaSanshiro,
            "YabaSanshiro (3.4.2)",
            "3.4.2",
            "yabasanshiro_libretro.dll",
            "yabasanshiro/3.4.2",
            IsStandalone: false,
            SupportsHighResGl: true,
            SupportsRetroAchievements: true,
            SupportsStvArcade: false,
            Summary: "High-Resolution OpenGL (1x..8x) with fast SH-2 dynarec and widescreen support"
        ),
        new(
            SaturnCoreId.Yabause,
            "Yabause (0.9.15)",
            "0.9.15",
            "yabause_libretro.dll",
            "yabause/0.9.15",
            IsStandalone: false,
            SupportsHighResGl: false,
            SupportsRetroAchievements: true,
            SupportsStvArcade: false,
            Summary: "Legacy software renderer with built-in HLE BIOS fallback"
        ),
    ];

    public static SaturnCoreDescriptor GetDescriptor(SaturnCoreId id)
        => AllCores.FirstOrDefault(c => c.Id == id) ?? AllCores[0];

    public static bool IsCoreAvailable(SaturnCoreId id, string? customYmirExePath = null)
    {
        if (id == SaturnCoreId.Unified)
        {
            return IsCoreAvailable(SaturnCoreId.Emir, customYmirExePath)
                || IsCoreAvailable(SaturnCoreId.Beetle, customYmirExePath)
                || IsCoreAvailable(SaturnCoreId.Kronos, customYmirExePath)
                || IsCoreAvailable(SaturnCoreId.YabaSanshiro, customYmirExePath);
        }

        if (id == SaturnCoreId.YmirStandalone)
        {
            string exe = ResolveYmirStandaloneExe(customYmirExePath);
            return File.Exists(exe);
        }

        string coresDir = SaturnPaths.BundledCoresDirectory;
        if (NativeSaturnInterop.IsAvailable)
        {
            try
            {
                if (NativeSaturnInterop.storm_saturn_is_core_available(coresDir, (int)id) != 0)
                {
                    return true;
                }
            }
            catch
            {
            }
        }

        var desc = GetDescriptor(id);
        return File.Exists(Path.Combine(coresDir, desc.BinaryName));
    }

    public static SaturnCoreId ResolveUnifiedFallbackCore(SaturnExecutionProfile profile, SaturnConsoleModel model)
    {
        if (model == SaturnConsoleModel.SegaStv) return SaturnCoreId.Kronos;
        return profile switch
        {
            SaturnExecutionProfile.PerformanceHW => SaturnCoreId.YabaSanshiro,
            SaturnExecutionProfile.AccuracySwJit => SaturnCoreId.Beetle,
            SaturnExecutionProfile.YmirThreaded => SaturnCoreId.Emir,
            _ => SaturnCoreId.Emir,
        };
    }

    public static string ResolveYmirStandaloneExe(string? customPath = null)
    {
        if (!string.IsNullOrWhiteSpace(customPath) && File.Exists(customPath))
        {
            return customPath;
        }
        string local = Path.Combine(SaturnPaths.YmirStandaloneDirectory, "ymir-sdl3.exe");
        if (File.Exists(local)) return local;

        string dev = @"F:\STORM SATURN\third_party\cores\ymir_standalone\ymir-sdl3.exe";
        if (File.Exists(dev)) return dev;

        return local;
    }

    public static string GetUserAgentSegment(SaturnCoreId id) => GetDescriptor(id).UserAgentSegment;
}
