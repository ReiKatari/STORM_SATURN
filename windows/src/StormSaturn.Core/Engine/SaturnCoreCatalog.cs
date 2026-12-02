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
            "STORM CORE",
            "1.13.0",
            "storm_saturn_core.dll",
            "storm_saturn/1.13.0",
            IsStandalone: false,
            SupportsHighResGl: true,
            SupportsRetroAchievements: true,
            SupportsStvArcade: true,
            Summary: "Unified STORM CORE engine with STORM COMPILER, Auto-Hybrid, Performance HW, Accuracy SW, and STORM THREADED profiles"
        ),
        new(
            SaturnCoreId.Emir,
            "STORM CORE (Balanced)",
            "1.13.0",
            "ymir_libretro.dll",
            "storm_saturn_core/1.13.0",
            IsStandalone: false,
            SupportsHighResGl: false,
            SupportsRetroAchievements: true,
            SupportsStvArcade: false,
            Summary: "Default balanced STORM CORE SH-2 & VDP1/VDP2 Saturn pipeline with deinterlacing, SH-2 cache accuracy, and integrated RetroAchievements"
        ),
        new(
            SaturnCoreId.YmirStandalone,
            "STORM CORE (Standalone)",
            "1.13.0",
            "ymir-sdl3.exe",
            "storm_standalone/1.13.0",
            IsStandalone: true,
            SupportsHighResGl: true,
            SupportsRetroAchievements: false,
            SupportsStvArcade: false,
            Summary: "Launches bundled Direct3D 12 STORM CORE standalone engine with hardware acceleration and full BIOS integration"
        ),
        new(
            SaturnCoreId.Beetle,
            "STORM CORE (Accuracy)",
            "1.13.0",
            "mednafen_saturn_libretro.dll",
            "storm_saturn_core/1.13.0",
            IsStandalone: false,
            SupportsHighResGl: false,
            SupportsRetroAchievements: true,
            SupportsStvArcade: false,
            Summary: "STORM CORE cycle-level accuracy profile and RetroAchievements Saturn pipeline"
        ),
        new(
            SaturnCoreId.Kronos,
            "STORM CORE (Hardware ST-V)",
            "1.13.0",
            "kronos_libretro.dll",
            "storm_saturn_core/1.13.0",
            IsStandalone: false,
            SupportsHighResGl: true,
            SupportsRetroAchievements: true,
            SupportsStvArcade: true,
            Summary: "STORM CORE high-resolution hardware renderer (1x-8x) and Sega ST-V arcade support"
        ),
        new(
            SaturnCoreId.YabaSanshiro,
            "STORM CORE (Hardware 3D)",
            "1.13.0",
            "yabasanshiro_libretro.dll",
            "storm_saturn_core/1.13.0",
            IsStandalone: false,
            SupportsHighResGl: true,
            SupportsRetroAchievements: true,
            SupportsStvArcade: false,
            Summary: "STORM CORE high-resolution 3D renderer (1x-8x) with STORM COMPILER SH-2 dynarec and widescreen support"
        ),
        new(
            SaturnCoreId.Yabause,
            "STORM CORE (Legacy HLE)",
            "1.13.0",
            "yabause_libretro.dll",
            "storm_saturn_core/1.13.0",
            IsStandalone: false,
            SupportsHighResGl: false,
            SupportsRetroAchievements: true,
            SupportsStvArcade: false,
            Summary: "STORM CORE legacy compatibility profile with built-in HLE BIOS fallback"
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
