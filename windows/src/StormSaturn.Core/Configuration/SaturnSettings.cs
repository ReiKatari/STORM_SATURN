// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Serialization;
using System.Text.RegularExpressions;
using StormSaturn.Core.Localization;
using StormSaturn.Core.Native;
using StormSaturn.Core.Paths;

namespace StormSaturn.Core.Configuration;

public enum SaturnRendererBackend
{
    Vulkan = 0,
    OpenGL = 1,
}

public enum SaturnLibraryViewMode
{
    Grid3DBoxart = 0,
    Glassmorphism = 1,
    FlatMinimal = 2,
    ListTable = 3,
}

public enum SaturnScaleMode
{
    AspectFit = 0,
    IntegerPixelPerfect = 1,
    StretchFill = 2,
    Widescreen169 = 3,
}

public enum SaturnLeftControlMode
{
    DpadOrLever = 0,
    VirtualStick = 1,
    FloatingStick = 2,
}

public enum SaturnBezelStyle
{
    None = 0,
    MinimalFrame = 1,
    ClassicBezel = 2,
    GlassDeck = 3,
    SaturnNeonDeck = 4,
    CyberGrid = 5,
}

public enum SaturnConsoleSkin
{
    None = 0,
    JpModel1Gray = 1,
    JpModel2White = 2,
    UsEuModel1Black = 3,
    UsEuModel2Black = 4,
    ThisIsCoolSkeleton = 5,
    DerbyStallionClear = 6,
    HiSaturnNavi = 7,
    SakuraTaisenPink = 11,
    NightsIntoDreams = 12,
    PanzerDragoonBronze = 13,
    SonicRBlue = 14,
    VirtuaFighterTitanium = 15,
    SegaRallyCarbon = 16,
    ShiningForceRoyal = 17,
    RadiantSilvergunSteel = 18,
    XMenVsStreetFighter = 19,
    StreetFighterAlphaGold = 20,
    GuardianHeroesCrimson = 21,
    GrandiaAzure = 22,
    DeepFearAbyss = 23,
    BurningRangersFlame = 24,
    HouseOfTheDeadBio = 25,
    SegaAgeArcadeStv = 26,
    CrystalIceClear = 27,
    OledObsidian = 28,
    GoldAnniversary = 29,
    StormAuroraSaturn = 30,
    StvArcadeCabinet = 32,
    StvVersusCity = 33,
    StvBlastCity = 34,
    StvAeroCity = 35,
    StvRadiantShmup = 36,
    StvDieHardCab = 37,
    StvTitanClearPcb = 38,
    StvStormCyberCab = 39,
}

public enum SaturnButtonTheme
{
    JpGrayClassic = 0,
    JpWhitePastel = 1,
    UsBlackStealth = 2,
    EuCharcoalRed = 3,
    Model1OvalBlack = 4,
    Model2RoundRgb = 5,
    SkeletonTranslucent = 6,
    DerbySmokeClear = 7,
    ThreeDPadAnalog = 8,
    VirtuaStickArcade = 9,
    TwinStickCyber = 10,
    HiSaturnSilver = 12,
    SakuraPink = 13,
    NightsViolet = 14,
    PanzerBronze = 15,
    SonicRSpeedBlue = 16,
    SegaRallyYellow = 17,
    ShiningRoyalGold = 18,
    RadiantCrimson = 19,
    Capcom6BtnStreet = 20,
    SnkNeoGeoDark = 21,
    GuardianAmber = 22,
    GrandiaSky = 23,
    BurningFlame = 24,
    DeepFearSonar = 25,
    ArcadeStvNeon = 26,
    EightBitDoM30 = 27,
    RetroBitSaturnBlue = 28,
    StormAuroraNeon = 29,
    CrystalGlass = 30,
    Cyberpunk2099 = 31,
    EmeraldMatrix = 32,
    MatteStealth = 33,
}

public sealed class SaturnScreenRectSettings
{
    public bool UseCustom { get; set; } = false;
    // 0 = 4:3 Classic, 1 = 16:9 Widescreen, 2 = Integer Pixel-Perfect, 3 = Fullscreen Stretch, 4 = Custom
    public int ScreenPreset { get; set; } = 0;
    public bool HideSkinInFullscreen { get; set; } = true;
    public float CenterX { get; set; } = 0.50f;
    public float CenterY { get; set; } = 0.46f;
    public float WidthFraction { get; set; } = 0.84f;
    public float HeightFraction { get; set; } = 0.80f;
    public int RotationDeg { get; set; } = 0; // 0, 90, 180, 270
}

public sealed class SaturnSystemOverlayProfile
{
    public SaturnConsoleSkin ConsoleSkin { get; set; } = SaturnConsoleSkin.None;
    public SaturnButtonTheme ButtonTheme { get; set; } = SaturnButtonTheme.Model2RoundRgb;
    public SaturnBezelStyle BezelStyle { get; set; } = SaturnBezelStyle.GlassDeck;
    public SaturnPadType PadType { get; set; } = SaturnPadType.Standard6Btn;
    public SaturnVideoFilter VideoFilter { get; set; } = SaturnVideoFilter.DitherBlend;
    public string RetroArchShaderPath { get; set; } = string.Empty;
    public string ImageBezelKey { get; set; } = string.Empty;
    public float Opacity { get; set; } = 0.88f;
    public float Scale { get; set; } = 1.0f;
    public bool ShowControlsDeck { get; set; } = true;
    public bool ShowShoulders { get; set; } = true;
    public SaturnScreenRectSettings ScreenRect { get; set; } = new();
}

public sealed class SaturnSettings
{
    // Appearance & Window
    public string Theme { get; set; } = "STORM MIDNIGHT";
    public string AccentName { get; set; } = "DefaultThemeAccent";
    public string TypographyName { get; set; } = "Inter";
    public string Language { get; set; } = "ru";
    public SaturnLibraryViewMode LibraryViewMode { get; set; } = SaturnLibraryViewMode.Grid3DBoxart;
    public double UiScaleFactor { get; set; } = 0.0;
    public double WindowWidth { get; set; } = 1380;
    public double WindowHeight { get; set; } = 860;
    public bool WindowMaximized { get; set; } = false;
    public bool UiTactileAudioEnabled { get; set; } = true;

    // Auto-Updater & SGW
    public bool AutoCheckUpdates { get; set; } = true;
    public string DefaultUpdateSource { get; set; } = "ask";
    public bool AutoCheckGameUpdates { get; set; } = true;
    public string SkippedUpdateVersion { get; set; } = string.Empty;
    public SaturnRendererBackend RendererBackend { get; set; } = SaturnRendererBackend.Vulkan;

    // Library Covers & Badges
    public bool AutoFetchCovers { get; set; } = true;
    public bool ShowLibretroCovers { get; set; } = true;
    public bool ShowRaCovers { get; set; } = true;
    public bool ShowPlatformBadge { get; set; } = true;
    public bool ShowRegionBadge { get; set; } = true;
    public bool ShowMultiDiscBadge { get; set; } = true;
    public bool ShowRaBadge { get; set; } = true;
    public bool ShowRusBadge { get; set; } = true;
    public bool ShowSgwUpdateBadge { get; set; } = true;
    public bool ShowCartBadge { get; set; } = true;

    // Core & Hardware
    public SaturnCoreId PreferredCore { get; set; } = SaturnCoreId.Unified;
    public SaturnExecutionProfile ExecutionProfile { get; set; } = SaturnExecutionProfile.AutoHybrid;
    public SaturnConsoleModel ConsoleModel { get; set; } = SaturnConsoleModel.Auto;
    public Dictionary<string, int> PerGameCores { get; set; } = new(StringComparer.OrdinalIgnoreCase);
    public Dictionary<string, int> PerGameConsoleModels { get; set; } = new(StringComparer.OrdinalIgnoreCase);
    public string YmirStandalonePath { get; set; } = string.Empty;
    public int ResolutionScale { get; set; } = 1; // 1, 2, 3, 4, 6, 8
    public SaturnCartridge Cartridge { get; set; } = SaturnCartridge.Auto;
    public SaturnRegion Region { get; set; } = SaturnRegion.Auto;
    public SaturnPadType PadTypeP1 { get; set; } = SaturnPadType.Standard6Btn;
    public SaturnPadType PadTypeP2 { get; set; } = SaturnPadType.Standard6Btn;
    public bool HleBiosFallback { get; set; } = true;
    public bool Deinterlace { get; set; } = true;
    public bool TransparentMesh { get; set; } = true;
    public bool Sh2CacheEmulation { get; set; } = false;
    public bool ThreadedVdp { get; set; } = true;
    public bool ThreadedScsp { get; set; } = true;
    public bool RbgCompute { get; set; } = true;
    public bool FastCd { get; set; } = true;
    public bool StormCompilerEnabled { get; set; } = true;
    public SaturnCompilerMode CompilerMode { get; set; } = SaturnCompilerMode.Auto;
    public int JitCacheMb { get; set; } = 128;
    public SaturnPerfMode PerformanceMode { get; set; } = SaturnPerfMode.Auto;
    public int Sh2OverclockPct { get; set; } = 100;
    public string CustomBiosDirectory { get; set; } = string.Empty;

    // Video, Shaders & 3D Depth
    public int OverscanCrop { get; set; } = 0; // 0=Off (safe default for Beetle), 1=Auto, 2=Custom
    public int FirstScanline { get; set; } = 0;
    public int LastScanline { get; set; } = 239;
    public bool Widescreen169 { get; set; } = false;
    public int FrameSkip { get; set; } = 0;
    public SaturnScaleMode ScaleMode { get; set; } = SaturnScaleMode.AspectFit;
    public SaturnVideoFilter VideoFilter { get; set; } = SaturnVideoFilter.DitherBlend;
    public string SlangpShaderPath { get; set; } = string.Empty;
    public bool EnableLibrashader { get; set; } = false;
    public string ShaderPassFilter { get; set; } = "default"; // "default", "nearest", "linear"
    public int ShaderPassScale { get; set; } = 0; // 0 = default, 1..5 = 1x..5x
    public int FsrSharpness { get; set; } = 30;
    public SaturnFsrQuality FsrQualityMode { get; set; } = SaturnFsrQuality.SuperQuality;
    public bool FrameGeneration { get; set; } = false;
    public Saturn3DMode Depth3DMode { get; set; } = Saturn3DMode.Off;
    public int Depth3DStrength { get; set; } = 45;
    public int Depth3DConvergence { get; set; } = 0; // -50..+50
    public int Depth3DMouseSensitivity { get; set; } = 100; // 50..250%

    // Audio & Rewind
    public float MasterVolume { get; set; } = 1.0f;
    public int AudioInterpMode { get; set; } = 2; // 0=Nearest, 1=Linear, 2=Hermite
    public bool AudioMuted { get; set; } = false;
    public int AudioStereoPanorama { get; set; } = 0; // 0=Off, 1..12 Dual-Stage M/S + Decorrelator
    public bool TvCalibrationBackgroundEnabled { get; set; } = false;
    public string TvCalibrationMode { get; set; } = "off";
    public bool RewindEnabled { get; set; } = true;
    public int RewindBufferMb { get; set; } = 64;
    public int RewindInterval { get; set; } = 15;
    public float RewindSpeedMultiplier { get; set; } = 1.0f;
    public float FastForwardMultiplier { get; set; } = 3.0f;
    public bool SwapPlayerPorts { get; set; } = false;
    public int GamepadDeadzonePct { get; set; } = 15;

    public SaturnPadType TogglePadTypeP1()
    {
        PadTypeP1 = PadTypeP1 == SaturnPadType.Standard6Btn
            ? SaturnPadType.Analog3D
            : SaturnPadType.Standard6Btn;
        return PadTypeP1;
    }

    // 3D Console Skins, Curated Image Bezels & On-Screen Touch Pad
    public SaturnConsoleSkin ConsoleSkin { get; set; } = SaturnConsoleSkin.None;
    public SaturnConsoleSkin LastSelectedConsoleSkin { get; set; } = SaturnConsoleSkin.None;
    public bool EnableImageBezel { get; set; } = false;
    public bool BezelAutoPerSystem { get; set; } = true;
    public int BezelBrightness { get; set; } = 100;
    public SaturnButtonTheme ButtonTheme { get; set; } = SaturnButtonTheme.Model2RoundRgb;
    public SaturnBezelStyle BezelStyle { get; set; } = SaturnBezelStyle.GlassDeck;
    public bool SkinNightDimming { get; set; } = false;
    public bool ShowTouchOverlay { get; set; } = false;
    public bool ShowTouchControls { get; set; } = true;
    public bool HideTouchOnGamepad { get; set; } = true;
    public SaturnLeftControlMode LeftControlMode { get; set; } = SaturnLeftControlMode.DpadOrLever;

    public static SaturnLeftControlMode[] GetAllowedLeftControlModes(bool isArcadeSystem) => isArcadeSystem
        ? [SaturnLeftControlMode.DpadOrLever, SaturnLeftControlMode.FloatingStick]
        : [SaturnLeftControlMode.DpadOrLever, SaturnLeftControlMode.VirtualStick, SaturnLeftControlMode.FloatingStick];

    public SaturnLeftControlMode NormalizeLeftControlMode(bool isArcadeSystem) =>
        isArcadeSystem && LeftControlMode == SaturnLeftControlMode.VirtualStick
            ? SaturnLeftControlMode.DpadOrLever
            : LeftControlMode;

    public SaturnLeftControlMode CycleLeftControlMode(bool isArcadeSystem)
    {
        var allowed = GetAllowedLeftControlModes(isArcadeSystem);
        var current = NormalizeLeftControlMode(isArcadeSystem);
        int idx = Array.IndexOf(allowed, current);
        LeftControlMode = allowed[(idx + 1) % allowed.Length];
        return LeftControlMode;
    }
    public string FastForwardMode { get; set; } = "toggle"; // "toggle" | "hold"
    public bool ScreenViewLocked { get; set; } = false;
    public float OverlayOpacity { get; set; } = 0.88f;
    public float OverlayScale { get; set; } = 1.0f;
    public SaturnSystemOverlayProfile SaturnProfile { get; set; } = new()
    {
        ConsoleSkin = SaturnConsoleSkin.None,
        ButtonTheme = SaturnButtonTheme.Model2RoundRgb,
        BezelStyle = SaturnBezelStyle.GlassDeck,
    };
    public SaturnSystemOverlayProfile VSaturnProfile { get; set; } = new()
    {
        ConsoleSkin = SaturnConsoleSkin.None,
        ButtonTheme = SaturnButtonTheme.JpGrayClassic,
        BezelStyle = SaturnBezelStyle.GlassDeck,
    };
    public SaturnSystemOverlayProfile HiSaturnProfile { get; set; } = new()
    {
        ConsoleSkin = SaturnConsoleSkin.None,
        ButtonTheme = SaturnButtonTheme.HiSaturnSilver,
        BezelStyle = SaturnBezelStyle.GlassDeck,
    };
    public SaturnSystemOverlayProfile StvProfile { get; set; } = new()
    {
        ConsoleSkin = SaturnConsoleSkin.None,
        ButtonTheme = SaturnButtonTheme.ArcadeStvNeon,
        BezelStyle = SaturnBezelStyle.SaturnNeonDeck,
    };

    public SaturnPlatformKind GetActiveConsolePlatform(SaturnPlatformKind? gamePlatform = null)
    {
        if (gamePlatform.HasValue) return gamePlatform.Value;
        return ConsoleModel switch
        {
            SaturnConsoleModel.SegaStv => SaturnPlatformKind.SegaStv,
            _ => SaturnPlatformKind.SegaSaturn,
        };
    }

    public static SaturnConsoleSkin GetDefaultConsoleSkinForPlatform(SaturnPlatformKind platform) => platform switch
    {
        SaturnPlatformKind.SegaStv => SaturnConsoleSkin.StvArcadeCabinet,
        _ => SaturnConsoleSkin.JpModel1Gray,
    };

    public SaturnConsoleSkin ResolvePreferredConsoleSkin(SaturnPlatformKind? gamePlatform = null)
    {
        var plat = GetActiveConsolePlatform(gamePlatform);
        var prof = GetOverlayProfileForPlatform(plat);
        if (prof.ConsoleSkin != SaturnConsoleSkin.None) return prof.ConsoleSkin;
        if (ConsoleSkin != SaturnConsoleSkin.None) return ConsoleSkin;
        if (LastSelectedConsoleSkin != SaturnConsoleSkin.None) return LastSelectedConsoleSkin;
        return GetDefaultConsoleSkinForPlatform(plat);
    }

    public void SetConsoleSkinAcrossProfiles(SaturnConsoleSkin skin, SaturnPlatformKind? gamePlatform = null)
    {
        var plat = GetActiveConsolePlatform(gamePlatform);
        if (skin != SaturnConsoleSkin.None)
        {
            LastSelectedConsoleSkin = skin;
            ConsoleSkin = skin;
            GetOverlayProfileForPlatform(plat).ConsoleSkin = skin;
            return;
        }

        var activeProfSkin = GetOverlayProfileForPlatform(plat).ConsoleSkin;
        if (activeProfSkin != SaturnConsoleSkin.None)
        {
            LastSelectedConsoleSkin = activeProfSkin;
        }
        else if (ConsoleSkin != SaturnConsoleSkin.None)
        {
            LastSelectedConsoleSkin = ConsoleSkin;
        }

        ConsoleSkin = SaturnConsoleSkin.None;
        SaturnProfile.ConsoleSkin = SaturnConsoleSkin.None;
        VSaturnProfile.ConsoleSkin = SaturnConsoleSkin.None;
        HiSaturnProfile.ConsoleSkin = SaturnConsoleSkin.None;
        StvProfile.ConsoleSkin = SaturnConsoleSkin.None;
    }

    public SaturnSystemOverlayProfile GetOverlayProfileForPlatform(SaturnPlatformKind platform) => platform switch
    {
        SaturnPlatformKind.VSaturn => VSaturnProfile,
        SaturnPlatformKind.HiSaturn => HiSaturnProfile,
        SaturnPlatformKind.SegaStv => StvProfile,
        _ => SaturnProfile,
    };

    public static string NormalizeBezelKey(string? key)
    {
        if (string.IsNullOrWhiteSpace(key)) return string.Empty;
        string trimmed = key.Trim();
        return string.Equals(trimmed, "none", StringComparison.OrdinalIgnoreCase) ? string.Empty : trimmed;
    }

    public string GetImageBezelForPlatform(SaturnPlatformKind platform)
    {
        string profKey = NormalizeBezelKey(GetOverlayProfileForPlatform(platform).ImageBezelKey);
        if (BezelAutoPerSystem || !string.IsNullOrEmpty(profKey))
        {
            return profKey;
        }
        foreach (var p in new[] { SaturnPlatformKind.SegaSaturn, SaturnPlatformKind.VSaturn, SaturnPlatformKind.HiSaturn, SaturnPlatformKind.SegaStv })
        {
            string k = NormalizeBezelKey(GetOverlayProfileForPlatform(p).ImageBezelKey);
            if (!string.IsNullOrEmpty(k)) return k;
        }
        return string.Empty;
    }

    public string GetEffectiveImageBezelForPlatform(SaturnPlatformKind platform) =>
        EnableImageBezel ? GetImageBezelForPlatform(platform) : string.Empty;

    public void SetImageBezelForPlatform(SaturnPlatformKind platform, string? bezelKey)
    {
        string norm = NormalizeBezelKey(bezelKey);
        if (BezelAutoPerSystem)
        {
            GetOverlayProfileForPlatform(platform).ImageBezelKey = norm;
        }
        else
        {
            SaturnProfile.ImageBezelKey = norm;
            VSaturnProfile.ImageBezelKey = norm;
            HiSaturnProfile.ImageBezelKey = norm;
            StvProfile.ImageBezelKey = norm;
        }

        if (!string.IsNullOrEmpty(norm))
        {
            EnableImageBezel = true;
            var rect = GetOverlayProfileForPlatform(platform).ScreenRect;
            if (rect != null && !rect.UseCustom && rect.ScreenPreset == 1)
            {
                rect.ScreenPreset = 0;
            }
        }
        else
        {
            bool anyActive = !string.IsNullOrEmpty(NormalizeBezelKey(SaturnProfile.ImageBezelKey))
                          || !string.IsNullOrEmpty(NormalizeBezelKey(VSaturnProfile.ImageBezelKey))
                          || !string.IsNullOrEmpty(NormalizeBezelKey(HiSaturnProfile.ImageBezelKey))
                          || !string.IsNullOrEmpty(NormalizeBezelKey(StvProfile.ImageBezelKey));
            if (!anyActive)
            {
                EnableImageBezel = false;
            }
        }
    }

    public void SetImageBezelEnabled(bool enabled, SaturnPlatformKind? activePlatform = null)
    {
        EnableImageBezel = enabled;
        if (!enabled) return;

        var plat = GetActiveConsolePlatform(activePlatform);
        if (string.IsNullOrEmpty(GetImageBezelForPlatform(plat)))
        {
            var first = Subsystems.BezelCatalogService.Instance.GetBezelsForPlatform(plat).FirstOrDefault();
            if (first != null)
            {
                SetImageBezelForPlatform(plat, first.Id);
            }
        }
    }

    // Keyboard Mappings (Avalonia Key names)
    public Dictionary<string, string> KeyBindings { get; set; } = new()
    {
        ["Up"] = "Up",
        ["Down"] = "Down",
        ["Left"] = "Left",
        ["Right"] = "Right",
        ["A"] = "Z",
        ["B"] = "X",
        ["C"] = "C",
        ["X"] = "A",
        ["Y"] = "S",
        ["Z"] = "D",
        ["L"] = "Q",
        ["R"] = "E",
        ["Start"] = "Return",
        ["FastForward"] = "Space",
        ["HoldFastForward"] = "LeftShift",
        ["OpenMenu"] = "F1",
        ["Rewind"] = "Backspace",
        ["QuickSave"] = "F5",
        ["QuickLoad"] = "F7",
        ["SwapDisc"] = "F9",
        ["Screenshot"] = "F12",
    };

    // XInput Gamepad Hotkey Mappings (tokens: RS_RIGHT, RS_LEFT, LT, RT, LB, RB, L3, R3, BACK, START, A/B/X/Y, DPAD_*)
    public Dictionary<string, string> XInputHotkeyBindings { get; set; } = CreateDefaultXInputHotkeyBindings();

    public static Dictionary<string, string> CreateDefaultXInputHotkeyBindings() => new(StringComparer.OrdinalIgnoreCase)
    {
        ["Rewind"] = "RS_RIGHT",
        ["HoldFastForward"] = "BACK",
        ["FastForward"] = "RS_LEFT",
        ["QuickSave"] = "RS_UP",
        ["QuickLoad"] = "RS_DOWN",
        ["OpenMenu"] = "R3",
        ["SwapDisc"] = string.Empty,
        ["Screenshot"] = string.Empty,
    };

    // RetroAchievements (Token stored encrypted with Windows DPAPI!)
    public string RetroAchievementsUsername { get; set; } = string.Empty;
    public string RetroAchievementsTokenEncrypted { get; set; } = string.Empty;
    public bool RetroAchievementsHardcoreMode { get; set; } = false;
    public bool RetroAchievementsEnabled { get; set; } = true;
    public bool RaUnofficialEnabled { get; set; } = false;
    public bool RaEncoreEnabled { get; set; } = false;
    public bool RetroAchievementsRichPresence { get; set; } = true;
    public bool RetroAchievementsNotifications { get; set; } = true;
    public bool RetroAchievementsLeaderboards { get; set; } = true;
    public bool RetroAchievementsShowLeaderboardPopups { get; set; } = true;
    public bool RetroAchievementsProgressIndicators { get; set; } = true;
    public bool RetroAchievementsChallengeIndicators { get; set; } = true;
    public int RetroAchievementsPoints { get; set; } = 0;
    public int RetroAchievementsSoftcorePoints { get; set; } = 0;
    public int RetroAchievementsRank { get; set; } = 0;

    // Library
    public List<string> GameDirectories { get; set; } = [];
    public List<string> FavoriteGames { get; set; } = [];
    public List<string> RecentGames { get; set; } = [];
    public Dictionary<string, long> PlayTimeSeconds { get; set; } = new(StringComparer.OrdinalIgnoreCase);
    public bool DirectSgwLaunchEnabled { get; set; } = false;

    [JsonIgnore]
    public string RetroAchievementsToken
    {
        get => SaturnConfigService.UnprotectToken(RetroAchievementsTokenEncrypted);
        set => RetroAchievementsTokenEncrypted = SaturnConfigService.ProtectToken(value);
    }
}

public sealed class SaturnGameRecord
{
    public string FilePath { get; set; } = string.Empty;
    public string FileName { get; set; } = string.Empty;
    public string Title { get; set; } = string.Empty;
    public string ProductId { get; set; } = string.Empty;
    public string Version { get; set; } = string.Empty;
    public string ReleaseDate { get; set; } = string.Empty;
    public string Region { get; set; } = "WW";
    public string Maker { get; set; } = string.Empty;
    public string Format { get; set; } = "CUE";
    public int DiscNumber { get; set; } = 1;
    public int DiscTotal { get; set; } = 1;
    public string RaHash { get; set; } = string.Empty;
    public int RaGameId { get; set; }
    public int RecommendedCart { get; set; }
    public bool Supports3DPad { get; set; }
    public SaturnPlatformKind PlatformKind { get; set; } = SaturnPlatformKind.SegaSaturn;
    public ulong FileSizeBytes { get; set; }
    public string? CoverLocalPath { get; set; }
    public bool IsFavorite { get; set; }
    public bool IsRussianTranslation { get; set; }
    public int PlayCount { get; set; }
    public long PlayTimeSeconds { get; set; }
    public DateTime? LastPlayedUtc { get; set; }
    public SaturnVideoFilter? OverrideVideoFilter { get; set; }
    public SaturnScaleMode? OverrideScaleMode { get; set; }
    public float? OverrideFastForwardMultiplier { get; set; }
    public bool? OverrideRewindEnabled { get; set; }

    [JsonIgnore]
    public bool IsCloudSgw { get; set; }

    [JsonIgnore]
    public int SgwGameId { get; set; }

    [JsonIgnore]
    public int SgwPlatformId { get; set; }

    [JsonIgnore]
    public string SgwDownloadUrl { get; set; } = string.Empty;

    [JsonIgnore]
    public List<string> SgwFallbackUrls { get; set; } = [];

    [JsonIgnore]
    public string SgwCoverUrl { get; set; } = string.Empty;

    [JsonIgnore]
    public string SgwVersion { get; set; } = string.Empty;

    [JsonIgnore]
    public bool SgwIsStormTeam { get; set; }

    [JsonIgnore]
    public string SgwTranslator { get; set; } = string.Empty;

    [JsonIgnore]
    public string ResolvedStreamFilePath { get; set; } = string.Empty;

    [JsonIgnore]
    public bool IsMultiDisc => DiscTotal > 1;

    [JsonIgnore]
    public string PlatformBadgeText => PlatformKind.FullDisplayName();

    [JsonIgnore]
    public string RegionBadgeCode => Region switch
    {
        var r when r.Contains("RUS", StringComparison.OrdinalIgnoreCase) || r.Contains("Russia", StringComparison.OrdinalIgnoreCase) || r.Equals("RU", StringComparison.OrdinalIgnoreCase) => "RUS",
        var r when r.Contains("Japan", StringComparison.OrdinalIgnoreCase) || r.Equals("JP", StringComparison.OrdinalIgnoreCase) || r.Equals("JPN", StringComparison.OrdinalIgnoreCase) => "JPN",
        var r when r.Contains("USA", StringComparison.OrdinalIgnoreCase) || r.Contains("America", StringComparison.OrdinalIgnoreCase) || r.Equals("NA", StringComparison.OrdinalIgnoreCase) || r.Equals("US", StringComparison.OrdinalIgnoreCase) => "USA",
        var r when r.Contains("Europe", StringComparison.OrdinalIgnoreCase) || r.Equals("EU", StringComparison.OrdinalIgnoreCase) || r.Equals("EUR", StringComparison.OrdinalIgnoreCase) || r.Equals("PAL", StringComparison.OrdinalIgnoreCase) => "EUR",
        var r when r.Contains("Korea", StringComparison.OrdinalIgnoreCase) || r.Equals("KR", StringComparison.OrdinalIgnoreCase) || r.Equals("KOR", StringComparison.OrdinalIgnoreCase) => "KOR",
        var r when r.Contains("China", StringComparison.OrdinalIgnoreCase) || r.Equals("CN", StringComparison.OrdinalIgnoreCase) || r.Equals("CHN", StringComparison.OrdinalIgnoreCase) => "CHN",
        var r when r.Contains("Germany", StringComparison.OrdinalIgnoreCase) || r.Equals("DE", StringComparison.OrdinalIgnoreCase) || r.Equals("GER", StringComparison.OrdinalIgnoreCase) => "GER",
        var r when r.Contains("France", StringComparison.OrdinalIgnoreCase) || r.Equals("FR", StringComparison.OrdinalIgnoreCase) || r.Equals("FRA", StringComparison.OrdinalIgnoreCase) => "FRA",
        var r when r.Contains("Italy", StringComparison.OrdinalIgnoreCase) || r.Equals("IT", StringComparison.OrdinalIgnoreCase) || r.Equals("ITA", StringComparison.OrdinalIgnoreCase) => "ITA",
        var r when r.Contains("Spain", StringComparison.OrdinalIgnoreCase) || r.Equals("ES", StringComparison.OrdinalIgnoreCase) || r.Equals("SPA", StringComparison.OrdinalIgnoreCase) => "SPA",
        var r when r.Contains("Australia", StringComparison.OrdinalIgnoreCase) || r.Equals("AU", StringComparison.OrdinalIgnoreCase) || r.Equals("AUS", StringComparison.OrdinalIgnoreCase) => "AUS",
        var r when r.Contains("Taiwan", StringComparison.OrdinalIgnoreCase) || r.Equals("TW", StringComparison.OrdinalIgnoreCase) || r.Equals("TWN", StringComparison.OrdinalIgnoreCase) => "TWN",
        _ => "WW",
    };

    [JsonIgnore]
    public string CartBadgeText => (SaturnCartridge)RecommendedCart switch
    {
        SaturnCartridge.ExtRam4Mb => "4MB RAM",
        SaturnCartridge.ExtRam1Mb => "1MB RAM",
        SaturnCartridge.RomKof95 => "KOF 95 ROM",
        SaturnCartridge.RomUltraman => "ULTRAMAN ROM",
        SaturnCartridge.BackupRam => "BACKUP RAM",
        _ => string.Empty,
    };

    private static readonly Regex s_metaTagRegex = new(@"\s*[\(\[].*", RegexOptions.Compiled);

    public string GetDisplayTitle()
    {
        string? arcadeTitle = ArcadeTitleResolver.ResolveOrNull(FileName);
        if (!string.IsNullOrWhiteSpace(arcadeTitle)) return arcadeTitle;
        if (!string.IsNullOrWhiteSpace(Title)) return Title;
        string fileTitle = Path.GetFileNameWithoutExtension(FileName);
        return !string.IsNullOrWhiteSpace(fileTitle) ? fileTitle : ProductId;
    }

    public string GetCleanTitle()
    {
        string? arcadeTitle = ArcadeTitleResolver.ResolveOrNull(FileName);
        if (!string.IsNullOrWhiteSpace(arcadeTitle)) return arcadeTitle;
        string raw = Path.GetFileNameWithoutExtension(FileName);
        if (string.IsNullOrWhiteSpace(raw)) raw = GetDisplayTitle();
        string cleaned = s_metaTagRegex.Replace(raw, string.Empty).Trim().TrimEnd('-', '_').Trim();
        return string.IsNullOrWhiteSpace(cleaned) ? raw : cleaned;
    }

    public string GetFormattedPlayTime() => LocalizationService.FormatPlayTime(PlayTimeSeconds);
}

public sealed class SaturnCheatEntry
{
    public string Name { get; set; } = string.Empty;
    public string Code { get; set; } = string.Empty;
    public bool Enabled { get; set; } = true;
}

public sealed class RetroAchievementsQueueItem
{
    public string ItemType { get; set; } = "achievement";
    public int AchievementId { get; set; }
    public int LeaderboardId { get; set; }
    public int Score { get; set; }
    public bool Hardcore { get; set; }
    public string GameHash { get; set; } = string.Empty;
    public string Username { get; set; } = string.Empty;
    public DateTime TimestampUtc { get; set; } = DateTime.UtcNow;
}

[JsonSourceGenerationOptions(WriteIndented = true)]
[JsonSerializable(typeof(SaturnSettings))]
[JsonSerializable(typeof(SaturnScreenRectSettings))]
[JsonSerializable(typeof(SaturnSystemOverlayProfile))]
[JsonSerializable(typeof(List<SaturnGameRecord>))]
[JsonSerializable(typeof(List<SaturnCheatEntry>))]
[JsonSerializable(typeof(List<RetroAchievementsQueueItem>))]
internal partial class SaturnJsonContext : JsonSerializerContext
{
}

/// <summary>
/// Loads and saves persistent STORM SATURN JSON configuration with Windows DPAPI encryption for tokens.
/// </summary>
public static class SaturnConfigService
{
    private static readonly byte[] s_dpapiEntropy = Encoding.UTF8.GetBytes("STORM_SATURN_RA_TOKEN_V1");

    public static string ProtectToken(string? plainToken)
    {
        if (string.IsNullOrWhiteSpace(plainToken)) return string.Empty;
        try
        {
            byte[] raw = Encoding.UTF8.GetBytes(plainToken.Trim());
            if (OperatingSystem.IsWindows())
            {
                byte[] enc = ProtectedData.Protect(raw, s_dpapiEntropy, DataProtectionScope.CurrentUser);
                return "DPAPI:" + Convert.ToBase64String(enc);
            }
            return Convert.ToBase64String(raw);
        }
        catch
        {
            return string.Empty;
        }
    }

    public static string UnprotectToken(string? stored)
    {
        if (string.IsNullOrWhiteSpace(stored)) return string.Empty;
        try
        {
            if (stored.StartsWith("DPAPI:", StringComparison.Ordinal) && OperatingSystem.IsWindows())
            {
                byte[] enc = Convert.FromBase64String(stored["DPAPI:".Length..]);
                byte[] raw = ProtectedData.Unprotect(enc, s_dpapiEntropy, DataProtectionScope.CurrentUser);
                return Encoding.UTF8.GetString(raw);
            }
            return Encoding.UTF8.GetString(Convert.FromBase64String(stored));
        }
        catch
        {
            return string.Empty;
        }
    }

    public static SaturnSettings Load()
    {
        SaturnPaths.EnsureDirectories();
        string path = SaturnPaths.SettingsFilePath;
        if (File.Exists(path))
        {
            try
            {
                string json = File.ReadAllText(path, Encoding.UTF8);
                var loaded = JsonSerializer.Deserialize(json, SaturnJsonContext.Default.SaturnSettings);
                if (loaded != null)
                {
                    Normalize(loaded);
                    return loaded;
                }
            }
            catch (Exception ex)
            {
                Console.Error.WriteLine($"[SaturnConfigService] Failed reading settings.json: {ex.Message}");
            }
        }

        var fresh = new SaturnSettings();
        Normalize(fresh);
        return fresh;
    }

    public static void Save(SaturnSettings settings)
    {
        try
        {
            Normalize(settings);
            SaturnPaths.EnsureDirectories();
            string json = JsonSerializer.Serialize(settings, SaturnJsonContext.Default.SaturnSettings);
            File.WriteAllText(SaturnPaths.SettingsFilePath, json, Encoding.UTF8);
        }
        catch (Exception ex)
        {
            Console.Error.WriteLine($"[SaturnConfigService] Failed saving settings.json: {ex.Message}");
        }
    }

    private static void Normalize(SaturnSettings s)
    {
        s.PerGameCores ??= new Dictionary<string, int>(StringComparer.OrdinalIgnoreCase);
        s.PerGameConsoleModels ??= new Dictionary<string, int>(StringComparer.OrdinalIgnoreCase);
        s.KeyBindings ??= new Dictionary<string, string>();
        s.XInputHotkeyBindings = s.XInputHotkeyBindings == null
            ? SaturnSettings.CreateDefaultXInputHotkeyBindings()
            : new Dictionary<string, string>(s.XInputHotkeyBindings, StringComparer.OrdinalIgnoreCase);
        s.GameDirectories ??= [];
        s.FavoriteGames ??= [];
        s.RecentGames ??= [];
        s.PlayTimeSeconds ??= new Dictionary<string, long>(StringComparer.OrdinalIgnoreCase);
        if (!Enum.IsDefined(typeof(SaturnConsoleModel), s.ConsoleModel))
        {
            s.ConsoleModel = SaturnConsoleModel.Auto;
        }
        s.SaturnProfile ??= new SaturnSystemOverlayProfile { ConsoleSkin = s.ConsoleSkin, ButtonTheme = s.ButtonTheme, BezelStyle = s.BezelStyle };
        s.SaturnProfile.ScreenRect ??= new SaturnScreenRectSettings();
        s.VSaturnProfile ??= new SaturnSystemOverlayProfile { ConsoleSkin = SaturnConsoleSkin.None, ButtonTheme = SaturnButtonTheme.JpGrayClassic };
        s.VSaturnProfile.ScreenRect ??= new SaturnScreenRectSettings();
        s.HiSaturnProfile ??= new SaturnSystemOverlayProfile { ConsoleSkin = SaturnConsoleSkin.None, ButtonTheme = SaturnButtonTheme.HiSaturnSilver };
        s.HiSaturnProfile.ScreenRect ??= new SaturnScreenRectSettings();
        s.StvProfile ??= new SaturnSystemOverlayProfile { ConsoleSkin = SaturnConsoleSkin.None, ButtonTheme = SaturnButtonTheme.ArcadeStvNeon };
        s.StvProfile.ScreenRect ??= new SaturnScreenRectSettings();

        s.JitCacheMb = Math.Clamp(s.JitCacheMb, 16, 512);
        s.Sh2OverclockPct = Math.Clamp(s.Sh2OverclockPct, 50, 200);
        if (s.ResolutionScale is not (1 or 2 or 3 or 4 or 6 or 8))
        {
            s.ResolutionScale = Math.Clamp(s.ResolutionScale, 1, 8);
        }
        s.FirstScanline = Math.Clamp(s.FirstScanline, 0, 40);
        s.LastScanline = Math.Clamp(s.LastScanline, 200, 239);
        s.FrameSkip = Math.Clamp(s.FrameSkip, 0, 3);
        s.FsrSharpness = Math.Clamp(s.FsrSharpness, 0, 100);
        s.Depth3DStrength = Math.Clamp(s.Depth3DStrength, 0, 100);
        s.MasterVolume = Math.Clamp(s.MasterVolume, 0f, 2.0f);
        s.AudioInterpMode = Math.Clamp(s.AudioInterpMode, 0, 2);
        s.AudioStereoPanorama = Math.Clamp(s.AudioStereoPanorama, 0, 12);
        s.TvCalibrationMode = s.TvCalibrationMode?.Trim().ToLowerInvariant() switch
        {
            "white_snow" or "ueit" or "tit_0249" or "smpte" or "pm5544" or "ebu" or "fubk" or "indian_head" => s.TvCalibrationMode.Trim().ToLowerInvariant(),
            _ => "off",
        };
        s.RewindBufferMb = Math.Clamp(s.RewindBufferMb, 16, 256);
        s.RewindInterval = Math.Clamp(s.RewindInterval, 1, 30);
        s.FastForwardMultiplier = Math.Clamp(s.FastForwardMultiplier, 1f, 8f);
        s.OverlayOpacity = Math.Clamp(s.OverlayOpacity, 0.1f, 1.0f);
        s.OverlayScale = Math.Clamp(s.OverlayScale, 0.5f, 2.0f);
        s.GamepadDeadzonePct = Math.Clamp(s.GamepadDeadzonePct, 5, 40);
        if (!Enum.IsDefined(typeof(SaturnLeftControlMode), s.LeftControlMode))
        {
            s.LeftControlMode = SaturnLeftControlMode.DpadOrLever;
        }
        s.BezelBrightness = Math.Clamp(s.BezelBrightness, 30, 100);
        s.ShaderPassScale = Math.Clamp(s.ShaderPassScale, 0, 5);
        s.ShaderPassFilter = s.ShaderPassFilter?.Trim().ToLowerInvariant() switch
        {
            "nearest" => "nearest",
            "linear" => "linear",
            _ => "default",
        };
        s.SaturnProfile.ImageBezelKey = SaturnSettings.NormalizeBezelKey(s.SaturnProfile.ImageBezelKey);
        s.VSaturnProfile.ImageBezelKey = SaturnSettings.NormalizeBezelKey(s.VSaturnProfile.ImageBezelKey);
        s.HiSaturnProfile.ImageBezelKey = SaturnSettings.NormalizeBezelKey(s.HiSaturnProfile.ImageBezelKey);
        s.StvProfile.ImageBezelKey = SaturnSettings.NormalizeBezelKey(s.StvProfile.ImageBezelKey);
        s.DefaultUpdateSource = s.DefaultUpdateSource?.Trim().ToLowerInvariant() switch
        {
            "github" => "github",
            "storm" or "storm_games_world" => "storm",
            _ => "ask",
        };
    }
}
