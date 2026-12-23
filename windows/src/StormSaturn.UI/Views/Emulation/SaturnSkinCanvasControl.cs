// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Media.Imaging;
using Avalonia.Platform;
using SkiaSharp;
using StormSaturn.Core.Configuration;
using StormSaturn.Core.Localization;
using StormSaturn.Core.Native;
using StormSaturn.Core.Subsystems;

namespace StormSaturn.UI.Views.Emulation;

public enum SaturnShellForm
{
    Model1Oval = 0,
    Model2Round = 1,
    TranslucentSkeleton = 2,
    HiSaturn = 3,
    SpecialEdition = 5,
    ArcadeStv = 6,
    Aurora = 7,
}

public sealed record SaturnSkinPalette(
    SaturnConsoleSkin Skin,
    string DisplayName,
    SKColor BodyTop,
    SKColor BodyBottom,
    SKColor BezelOuter,
    SKColor BezelInner,
    SKColor AccentColor,
    SKColor SecondaryTrim,
    SKColor TextColor,
    SKColor PowerLedColor,
    SKColor AccessLedColor,
    SaturnShellForm Form,
    bool IsTranslucent,
    bool IsMetallic,
    string BrandTitle
)
{
    public string LocalizedDisplayName => LocalizationService.GetSkinName(Skin, DisplayName);
}

/// <summary>
/// Procedural 30-skin Sega Saturn 3D Console Chassis & Bezel renderer using SkiaSharp 3.119.4 (SKFont, zero CS0618).
/// </summary>
public sealed class SaturnSkinCanvasControl : Control
{
    private WriteableBitmap? _cachedBitmap;
    private string _lastKey = string.Empty;
    private SaturnConsoleSkin _skin = SaturnConsoleSkin.None;
    private string _imageBezelKey = string.Empty;
    private int _bezelBrightness = 100;
    private SaturnPlatformKind _platform = SaturnPlatformKind.SegaSaturn;
    private Rect _viewportRect;
    private bool _nightDimming;

    public static readonly IReadOnlyList<SaturnSkinPalette> AllSkins =
    [
        new(SaturnConsoleSkin.JpModel1Gray, "JP Model 1 Classic Gray", SKColor.Parse("#A4AAB4"), SKColor.Parse("#6F7785"), SKColor.Parse("#2B3445"), SKColor.Parse("#141923"), SKColor.Parse("#2563EB"), SKColor.Parse("#3B82F6"), SKColor.Parse("#F1F5F9"), SKColor.Parse("#22C55E"), SKColor.Parse("#F59E0B"), SaturnShellForm.Model1Oval, false, false, "SEGA SATURN"),
        new(SaturnConsoleSkin.JpModel2White, "JP Model 2 Mist White", SKColor.Parse("#E9EDF3"), SKColor.Parse("#C4CCD8"), SKColor.Parse("#94A3B8"), SKColor.Parse("#1D2432"), SKColor.Parse("#EC4899"), SKColor.Parse("#38BDF8"), SKColor.Parse("#F8FAFC"), SKColor.Parse("#22C55E"), SKColor.Parse("#FB7185"), SaturnShellForm.Model2Round, false, false, "SEGA SATURN"),
        new(SaturnConsoleSkin.UsEuModel1Black, "US/EU Model 1 Carbon Black", SKColor.Parse("#282C37"), SKColor.Parse("#12141B"), SKColor.Parse("#475569"), SKColor.Parse("#0B0D14"), SKColor.Parse("#38BDF8"), SKColor.Parse("#1E293B"), SKColor.Parse("#E2E8F0"), SKColor.Parse("#22C55E"), SKColor.Parse("#F59E0B"), SaturnShellForm.Model1Oval, false, false, "SEGA SATURN"),
        new(SaturnConsoleSkin.UsEuModel2Black, "US/EU Model 2 Matte Black", SKColor.Parse("#22252D"), SKColor.Parse("#0E1015"), SKColor.Parse("#334155"), SKColor.Parse("#090B10"), SKColor.Parse("#6366F1"), SKColor.Parse("#475569"), SKColor.Parse("#F8FAFC"), SKColor.Parse("#22C55E"), SKColor.Parse("#F59E0B"), SaturnShellForm.Model2Round, false, false, "SEGA SATURN"),
        new(SaturnConsoleSkin.ThisIsCoolSkeleton, "This Is Cool Skeleton (PCB)", SKColor.Parse("#8A95A5"), SKColor.Parse("#4E5866"), SKColor.Parse("#64748B"), SKColor.Parse("#141923"), SKColor.Parse("#38BDF8"), SKColor.Parse("#FACC15"), SKColor.Parse("#F1F5F9"), SKColor.Parse("#22C55E"), SKColor.Parse("#FACC15"), SaturnShellForm.TranslucentSkeleton, true, false, "THIS IS COOL"),
        new(SaturnConsoleSkin.DerbyStallionClear, "Derby Stallion Smoke Clear", SKColor.Parse("#69768C"), SKColor.Parse("#364152"), SKColor.Parse("#475569"), SKColor.Parse("#121620"), SKColor.Parse("#22C55E"), SKColor.Parse("#EAB308"), SKColor.Parse("#ECFDF5"), SKColor.Parse("#22C55E"), SKColor.Parse("#F59E0B"), SaturnShellForm.TranslucentSkeleton, true, false, "DERBY STALLION"),
        new(SaturnConsoleSkin.HiSaturnNavi, "Hitachi Hi-Saturn Navi", SKColor.Parse("#393F4D"), SKColor.Parse("#1D212A"), SKColor.Parse("#0EA5E9"), SKColor.Parse("#0D121B"), SKColor.Parse("#0EA5E9"), SKColor.Parse("#94A3B8"), SKColor.Parse("#E0F2FE"), SKColor.Parse("#00F0FF"), SKColor.Parse("#F59E0B"), SaturnShellForm.HiSaturn, false, true, "Hi-SATURN"),
        new(SaturnConsoleSkin.SakuraTaisenPink, "Sakura Taisen Imperial", SKColor.Parse("#F472B6"), SKColor.Parse("#9D174D"), SKColor.Parse("#FBCFE8"), SKColor.Parse("#25111D"), SKColor.Parse("#FDE047"), SKColor.Parse("#F43F5E"), SKColor.Parse("#FFF1F2"), SKColor.Parse("#FDE047"), SKColor.Parse("#FB7185"), SaturnShellForm.SpecialEdition, false, false, "SAKURA TAISEN"),
        new(SaturnConsoleSkin.NightsIntoDreams, "NiGHTS into Dreams Violet", SKColor.Parse("#5B21B6"), SKColor.Parse("#1E1B4B"), SKColor.Parse("#A855F7"), SKColor.Parse("#0E0B1F"), SKColor.Parse("#FACC15"), SKColor.Parse("#C084FC"), SKColor.Parse("#FAF5FF"), SKColor.Parse("#A855F7"), SKColor.Parse("#FACC15"), SaturnShellForm.SpecialEdition, false, true, "NiGHTS"),
        new(SaturnConsoleSkin.PanzerDragoonBronze, "Panzer Dragoon Saga Bronze", SKColor.Parse("#855836"), SKColor.Parse("#3D2514"), SKColor.Parse("#D97706"), SKColor.Parse("#17100A"), SKColor.Parse("#FBBF24"), SKColor.Parse("#92400E"), SKColor.Parse("#FEF3C7"), SKColor.Parse("#FBBF24"), SKColor.Parse("#38BDF8"), SaturnShellForm.SpecialEdition, false, true, "PANZER DRAGOON"),
        new(SaturnConsoleSkin.SonicRBlue, "Sonic R Velocity Blue", SKColor.Parse("#1D4ED8"), SKColor.Parse("#172554"), SKColor.Parse("#38BDF8"), SKColor.Parse("#0A1024"), SKColor.Parse("#EF4444"), SKColor.Parse("#FACC15"), SKColor.Parse("#EFF6FF"), SKColor.Parse("#38BDF8"), SKColor.Parse("#EF4444"), SaturnShellForm.SpecialEdition, false, true, "SONIC R"),
        new(SaturnConsoleSkin.VirtuaFighterTitanium, "Virtua Fighter 2 Titanium", SKColor.Parse("#64748B"), SKColor.Parse("#293548"), SKColor.Parse("#CBD5E1"), SKColor.Parse("#111620"), SKColor.Parse("#38BDF8"), SKColor.Parse("#E2E8F0"), SKColor.Parse("#F8FAFC"), SKColor.Parse("#38BDF8"), SKColor.Parse("#F59E0B"), SaturnShellForm.Model1Oval, false, true, "VIRTUA FIGHTER"),
        new(SaturnConsoleSkin.SegaRallyCarbon, "Sega Rally Championship", SKColor.Parse("#27272A"), SKColor.Parse("#09090B"), SKColor.Parse("#FACC15"), SKColor.Parse("#111114"), SKColor.Parse("#FACC15"), SKColor.Parse("#EF4444"), SKColor.Parse("#FEF9C3"), SKColor.Parse("#22C55E"), SKColor.Parse("#EF4444"), SaturnShellForm.Model2Round, false, false, "SEGA RALLY"),
        new(SaturnConsoleSkin.ShiningForceRoyal, "Shining Force III Royal", SKColor.Parse("#3730A3"), SKColor.Parse("#1E1B4B"), SKColor.Parse("#D4AF37"), SKColor.Parse("#100E24"), SKColor.Parse("#FDE047"), SKColor.Parse("#818CF8"), SKColor.Parse("#EEF2FF"), SKColor.Parse("#FDE047"), SKColor.Parse("#38BDF8"), SaturnShellForm.SpecialEdition, false, true, "SHINING FORCE III"),
        new(SaturnConsoleSkin.RadiantSilvergunSteel, "Radiant Silvergun Steel", SKColor.Parse("#475569"), SKColor.Parse("#1E293B"), SKColor.Parse("#EF4444"), SKColor.Parse("#0F172A"), SKColor.Parse("#F87171"), SKColor.Parse("#94A3B8"), SKColor.Parse("#F8FAFC"), SKColor.Parse("#EF4444"), SKColor.Parse("#FACC15"), SaturnShellForm.SpecialEdition, false, true, "RADIANT SILVERGUN"),
        new(SaturnConsoleSkin.XMenVsStreetFighter, "X-Men vs Street Fighter 4MB", SKColor.Parse("#B91C1C"), SKColor.Parse("#1E3A8A"), SKColor.Parse("#FACC15"), SKColor.Parse("#120E18"), SKColor.Parse("#FACC15"), SKColor.Parse("#38BDF8"), SKColor.Parse("#FEF08A"), SKColor.Parse("#FACC15"), SKColor.Parse("#EF4444"), SaturnShellForm.SpecialEdition, false, false, "4MB RAM EDITION"),
        new(SaturnConsoleSkin.StreetFighterAlphaGold, "Street Fighter Alpha Gold", SKColor.Parse("#CA8A04"), SKColor.Parse("#713F12"), SKColor.Parse("#FEF08A"), SKColor.Parse("#1A1408"), SKColor.Parse("#FEF08A"), SKColor.Parse("#EF4444"), SKColor.Parse("#FEF9C3"), SKColor.Parse("#22C55E"), SKColor.Parse("#EF4444"), SaturnShellForm.SpecialEdition, false, true, "STREET FIGHTER"),
        new(SaturnConsoleSkin.GuardianHeroesCrimson, "Guardian Heroes Crimson", SKColor.Parse("#991B1B"), SKColor.Parse("#450A0A"), SKColor.Parse("#F59E0B"), SKColor.Parse("#180A0A"), SKColor.Parse("#F59E0B"), SKColor.Parse("#FCA5A5"), SKColor.Parse("#FEF2F2"), SKColor.Parse("#F59E0B"), SKColor.Parse("#22C55E"), SaturnShellForm.SpecialEdition, false, false, "GUARDIAN HEROES"),
        new(SaturnConsoleSkin.GrandiaAzure, "Grandia Azure", SKColor.Parse("#0284C7"), SKColor.Parse("#0C4A6E"), SKColor.Parse("#7DD3FC"), SKColor.Parse("#081C2E"), SKColor.Parse("#38BDF8"), SKColor.Parse("#FDE047"), SKColor.Parse("#F0F9FF"), SKColor.Parse("#38BDF8"), SKColor.Parse("#FDE047"), SaturnShellForm.SpecialEdition, false, false, "GRANDIA"),
        new(SaturnConsoleSkin.DeepFearAbyss, "Deep Fear Abyssal", SKColor.Parse("#0F766E"), SKColor.Parse("#042F2E"), SKColor.Parse("#2DD4BF"), SKColor.Parse("#061618"), SKColor.Parse("#2DD4BF"), SKColor.Parse("#0EA5E9"), SKColor.Parse("#CCFBF1"), SKColor.Parse("#2DD4BF"), SKColor.Parse("#EF4444"), SaturnShellForm.SpecialEdition, false, false, "DEEP FEAR"),
        new(SaturnConsoleSkin.BurningRangersFlame, "Burning Rangers Flame", SKColor.Parse("#EA580C"), SKColor.Parse("#7C2D12"), SKColor.Parse("#FDBA74"), SKColor.Parse("#1C100B"), SKColor.Parse("#FACC15"), SKColor.Parse("#EF4444"), SKColor.Parse("#FFF7ED"), SKColor.Parse("#FACC15"), SKColor.Parse("#EF4444"), SaturnShellForm.SpecialEdition, false, false, "BURNING RANGERS"),
        new(SaturnConsoleSkin.HouseOfTheDeadBio, "House of the Dead Bio", SKColor.Parse("#15803D"), SKColor.Parse("#052E16"), SKColor.Parse("#4ADE80"), SKColor.Parse("#09150E"), SKColor.Parse("#4ADE80"), SKColor.Parse("#EF4444"), SKColor.Parse("#ECFDF5"), SKColor.Parse("#4ADE80"), SKColor.Parse("#EF4444"), SaturnShellForm.SpecialEdition, false, false, "BIO HAZARD"),
        new(SaturnConsoleSkin.SegaAgeArcadeStv, "Sega ST-V Titan Arcade", SKColor.Parse("#334155"), SKColor.Parse("#0F172A"), SKColor.Parse("#06B6D4"), SKColor.Parse("#090D16"), SKColor.Parse("#06B6D4"), SKColor.Parse("#F59E0B"), SKColor.Parse("#ECFEFF"), SKColor.Parse("#06B6D4"), SKColor.Parse("#F59E0B"), SaturnShellForm.ArcadeStv, false, true, "SEGA ST-V TITAN"),
        new(SaturnConsoleSkin.CrystalIceClear, "Crystal Ice Clear (PCB)", SKColor.Parse("#C4DDF2"), SKColor.Parse("#6B97BD"), SKColor.Parse("#BAE6FD"), SKColor.Parse("#142233"), SKColor.Parse("#38BDF8"), SKColor.Parse("#E0F2FE"), SKColor.Parse("#F0F9FF"), SKColor.Parse("#38BDF8"), SKColor.Parse("#22C55E"), SaturnShellForm.TranslucentSkeleton, true, false, "CRYSTAL SATURN"),
        new(SaturnConsoleSkin.OledObsidian, "OLED Obsidian Matte", SKColor.Parse("#121318"), SKColor.Parse("#050507"), SKColor.Parse("#27272A"), SKColor.Parse("#030305"), SKColor.Parse("#A855F7"), SKColor.Parse("#3F3F46"), SKColor.Parse("#F4F4F5"), SKColor.Parse("#A855F7"), SKColor.Parse("#06B6D4"), SaturnShellForm.Model2Round, false, false, "OLED SATURN"),
        new(SaturnConsoleSkin.GoldAnniversary, "30th Anniversary Gold", SKColor.Parse("#ECC94B"), SKColor.Parse("#9A6B12"), SKColor.Parse("#FEF08A"), SKColor.Parse("#17130A"), SKColor.Parse("#FEF08A"), SKColor.Parse("#78350F"), SKColor.Parse("#FEFCE8"), SKColor.Parse("#FEF08A"), SKColor.Parse("#22C55E"), SaturnShellForm.Model1Oval, false, true, "SATURN GOLD"),
        new(SaturnConsoleSkin.StormAuroraSaturn, "STORM AURORA SATURN", SKColor.Parse("#12142B"), SKColor.Parse("#050712"), SKColor.Parse("#00F0FF"), SKColor.Parse("#070914"), SKColor.Parse("#00F0FF"), SKColor.Parse("#A855F7"), SKColor.Parse("#E0F2FE"), SKColor.Parse("#00F0FF"), SKColor.Parse("#A855F7"), SaturnShellForm.Aurora, false, false, "STORM SATURN"),
        new(SaturnConsoleSkin.StvArcadeCabinet, "ST-V ARCADE", SKColor.Parse("#1E293B"), SKColor.Parse("#090D16"), SKColor.Parse("#F59E0B"), SKColor.Parse("#0B0F19"), SKColor.Parse("#F59E0B"), SKColor.Parse("#06B6D4"), SKColor.Parse("#FEF3C7"), SKColor.Parse("#22C55E"), SKColor.Parse("#F59E0B"), SaturnShellForm.ArcadeStv, false, true, "ST-V ARCADE"),
        new(SaturnConsoleSkin.StvVersusCity, "Sega Versus City Cabinet", SKColor.Parse("#E2E8F0"), SKColor.Parse("#94A3B8"), SKColor.Parse("#2563EB"), SKColor.Parse("#0F172A"), SKColor.Parse("#2563EB"), SKColor.Parse("#F59E0B"), SKColor.Parse("#F8FAFC"), SKColor.Parse("#22C55E"), SKColor.Parse("#F59E0B"), SaturnShellForm.ArcadeStv, false, false, "VERSUS CITY"),
        new(SaturnConsoleSkin.StvBlastCity, "Sega Blast City Cabinet", SKColor.Parse("#F1F5F9"), SKColor.Parse("#CBD5E1"), SKColor.Parse("#06B6D4"), SKColor.Parse("#0F172A"), SKColor.Parse("#06B6D4"), SKColor.Parse("#EC4899"), SKColor.Parse("#F8FAFC"), SKColor.Parse("#22C55E"), SKColor.Parse("#EC4899"), SaturnShellForm.ArcadeStv, false, false, "BLAST CITY"),
        new(SaturnConsoleSkin.StvAeroCity, "Sega Aero City Classic", SKColor.Parse("#94A3B8"), SKColor.Parse("#475569"), SKColor.Parse("#3B82F6"), SKColor.Parse("#111827"), SKColor.Parse("#38BDF8"), SKColor.Parse("#FACC15"), SKColor.Parse("#F1F5F9"), SKColor.Parse("#38BDF8"), SKColor.Parse("#FACC15"), SaturnShellForm.ArcadeStv, false, true, "AERO CITY"),
        new(SaturnConsoleSkin.StvRadiantShmup, "ST-V Radiant Arcade", SKColor.Parse("#27272A"), SKColor.Parse("#111114"), SKColor.Parse("#EF4444"), SKColor.Parse("#09090B"), SKColor.Parse("#EF4444"), SKColor.Parse("#FACC15"), SKColor.Parse("#FEF2F2"), SKColor.Parse("#EF4444"), SKColor.Parse("#FACC15"), SaturnShellForm.ArcadeStv, false, true, "ST-V SHMUP"),
        new(SaturnConsoleSkin.StvDieHardCab, "ST-V Die Hard Arcade", SKColor.Parse("#1E293B"), SKColor.Parse("#0B1120"), SKColor.Parse("#F59E0B"), SKColor.Parse("#070A12"), SKColor.Parse("#F59E0B"), SKColor.Parse("#EF4444"), SKColor.Parse("#FEF3C7"), SKColor.Parse("#22C55E"), SKColor.Parse("#F59E0B"), SaturnShellForm.ArcadeStv, false, false, "ST-V ARCADE"),
        new(SaturnConsoleSkin.StvTitanClearPcb, "Sega ST-V Titan Clear PCB", SKColor.Parse("#0F4C3A"), SKColor.Parse("#06291F"), SKColor.Parse("#10B981"), SKColor.Parse("#041913"), SKColor.Parse("#34D399"), SKColor.Parse("#FACC15"), SKColor.Parse("#ECFDF5"), SKColor.Parse("#34D399"), SKColor.Parse("#FACC15"), SaturnShellForm.TranslucentSkeleton, true, false, "ST-V TITAN PCB"),
        new(SaturnConsoleSkin.StvStormCyberCab, "STORM ST-V CYBER CAB", SKColor.Parse("#1B1035"), SKColor.Parse("#090514"), SKColor.Parse("#00E5FF"), SKColor.Parse("#06030D"), SKColor.Parse("#00E5FF"), SKColor.Parse("#EC4899"), SKColor.Parse("#E0F2FE"), SKColor.Parse("#00E5FF"), SKColor.Parse("#EC4899"), SaturnShellForm.Aurora, false, false, "STORM ST-V"),
    ];

    public static IReadOnlyList<SaturnSkinPalette> GetSkinsForPlatform(SaturnPlatformKind plat) => plat switch
    {
        SaturnPlatformKind.SegaStv => AllSkins.Where(s =>
            s.Skin is SaturnConsoleSkin.StvArcadeCabinet
                or SaturnConsoleSkin.SegaAgeArcadeStv
                or SaturnConsoleSkin.StvVersusCity
                or SaturnConsoleSkin.StvBlastCity
                or SaturnConsoleSkin.StvAeroCity
                or SaturnConsoleSkin.StvRadiantShmup
                or SaturnConsoleSkin.StvDieHardCab
                or SaturnConsoleSkin.StvTitanClearPcb
                or SaturnConsoleSkin.StvStormCyberCab
                or SaturnConsoleSkin.StormAuroraSaturn
                or SaturnConsoleSkin.OledObsidian).ToList(),
        _ => AllSkins.Where(s =>
            s.Skin is not SaturnConsoleSkin.StvArcadeCabinet
                and not SaturnConsoleSkin.StvVersusCity
                and not SaturnConsoleSkin.StvBlastCity
                and not SaturnConsoleSkin.StvAeroCity
                and not SaturnConsoleSkin.StvRadiantShmup
                and not SaturnConsoleSkin.StvDieHardCab
                and not SaturnConsoleSkin.StvTitanClearPcb
                and not SaturnConsoleSkin.StvStormCyberCab).ToList(),
    };

    public static SaturnSkinPalette GetPalette(SaturnConsoleSkin skin)
    {
        if (skin == SaturnConsoleSkin.None)
        {
            return new(SaturnConsoleSkin.None, "None", SKColors.Transparent, SKColors.Transparent, SKColor.Parse("#11131A"), SKColor.Parse("#11131A"), SKColor.Parse("#6366F1"), SKColor.Parse("#6366F1"), SKColors.White, SKColor.Parse("#22C55E"), SKColor.Parse("#F59E0B"), SaturnShellForm.Model1Oval, false, false, "NONE");
        }
        return AllSkins.FirstOrDefault(s => s.Skin == skin) ?? AllSkins[0];
    }

    public static SaturnConsoleSkin GetEffectiveSkin(
        SaturnSettings settings,
        SaturnSystemOverlayProfile? profile = null,
        bool isFullscreen = false)
    {
        bool hideSkin = isFullscreen && (profile?.ScreenRect?.HideSkinInFullscreen ?? false);
        if (hideSkin) return SaturnConsoleSkin.None;
        return profile?.ConsoleSkin ?? settings.ConsoleSkin;
    }

    public static string GetEffectiveImageBezel(
        SaturnSettings settings,
        SaturnPlatformKind platform,
        bool isFullscreen = false)
    {
        var profile = settings.GetOverlayProfileForPlatform(platform);
        bool hideSkin = isFullscreen && (profile?.ScreenRect?.HideSkinInFullscreen ?? false);
        if (hideSkin) return string.Empty;
        return settings.GetEffectiveImageBezelForPlatform(platform);
    }

    public static Rect ComputeViewportRect(
        double width,
        double height,
        int srcW,
        int srcH,
        float aspectRatio,
        SaturnSettings settings,
        SaturnSystemOverlayProfile? profile = null,
        bool isFullscreen = false,
        SaturnPlatformKind? platform = null,
        SaturnScaleMode? scaleModeOverride = null)
    {
        var activePlat = platform ?? settings.GetActiveConsolePlatform();
        var scr = profile?.ScreenRect;
        SaturnConsoleSkin effSkin = GetEffectiveSkin(settings, profile, isFullscreen);
        string activeBezel = GetEffectiveImageBezel(settings, activePlat, isFullscreen);
        bool hasBezel = !string.IsNullOrEmpty(activeBezel);
        bool noSkinAndNoBezel = effSkin == SaturnConsoleSkin.None && !hasBezel;

        if (scr != null && (scr.UseCustom || scr.ScreenPreset == 4))
        {
            double cw = Math.Max(80, width * Math.Clamp(scr.WidthFraction, 0.2f, 1.0f));
            double ch = Math.Max(64, height * Math.Clamp(scr.HeightFraction, 0.2f, 1.0f));
            double cx = width * Math.Clamp(scr.CenterX, 0.1f, 0.9f);
            double cy = height * Math.Clamp(scr.CenterY, 0.1f, 0.9f);
            double rx = Math.Clamp(Math.Round(cx - cw * 0.5), 0, Math.Max(0, width - cw));
            double ry = Math.Clamp(Math.Round(cy - ch * 0.5), 0, Math.Max(0, height - ch));
            return new Rect(rx, ry, Math.Round(cw), Math.Round(ch));
        }

        int preset = scr?.ScreenPreset ?? -1;
        SaturnScaleMode effScaleMode = scaleModeOverride ?? settings.ScaleMode;
        bool widePreset = preset == 1 || settings.Widescreen169 || effScaleMode == SaturnScaleMode.Widescreen169;
        bool integerPreset = preset == 2 || (preset < 0 && effScaleMode == SaturnScaleMode.IntegerPixelPerfect);
        bool fullStretchPreset = preset == 3 || (preset < 0 && effScaleMode == SaturnScaleMode.StretchFill);
        bool rotated = scr != null && (scr.RotationDeg == 90 || scr.RotationDeg == 270);

        double effAspect = widePreset && !hasBezel
            ? 16.0 / 9.0
            : (hasBezel
                ? (rotated ? 3.0 / 4.0 : 4.0 / 3.0)
                : Math.Clamp(aspectRatio > 0.5f ? aspectRatio : 4.0 / 3.0, 1.0, 2.2));

        bool showDeck = settings.ShowTouchOverlay;

        if (hasBezel && !fullStretchPreset && !integerPreset)
        {
            var entry = BezelCatalogService.Instance.FindBezel(activeBezel, activePlat);
            bool portrait = height > width;
            if (portrait)
            {
                double pW = Math.Max(240, entry?.PortraitCanvasW ?? 720);
                double pH = Math.Max(320, entry?.PortraitCanvasH ?? 1600);
                double portLeftRatio = entry != null && entry.PortraitCutoutLeft > 0f && entry.PortraitCutoutRight > entry.PortraitCutoutLeft
                    ? Math.Clamp(entry.PortraitCutoutLeft, 0.01, 0.20)
                    : (entry != null && entry.PortraitCutRight > entry.PortraitCutLeft
                        ? Math.Clamp(entry.PortraitCutLeft / pW, 0.01, 0.20)
                        : 0.05);
                double portTopRatio = entry != null && entry.PortraitCutoutTop > 0f && entry.PortraitCutoutBottom > entry.PortraitCutoutTop
                    ? Math.Clamp(entry.PortraitCutoutTop, 0.04, 0.30)
                    : (entry != null && entry.PortraitCutBottom > entry.PortraitCutTop
                        ? Math.Clamp(entry.PortraitCutTop / pH, 0.04, 0.30)
                        : 0.14);
                double topMarquee = Math.Clamp(height * portTopRatio, 48, 220);
                double sideRail = Math.Clamp(width * portLeftRatio, 12, 48);
                double chin = Math.Clamp(height * 0.055, 34, 68);
                double deck = showDeck ? Math.Clamp(height * 0.22, 118, 220) : 12;
                double aW = Math.Max(80, width - sideRail * 2);
                double aH = Math.Max(64, height - topMarquee - chin - deck);
                FitAspect(aW, aH, effAspect, out double bW, out double bH);
                double bx = Math.Round((width - bW) * 0.5);
                double by = Math.Round(topMarquee + (aH - bH) * 0.5);
                return new Rect(bx, by, Math.Round(bW), Math.Round(bH));
            }
            else
            {
                double canvasW = Math.Max(320, entry?.CanvasW ?? 1280);
                double canvasH = Math.Max(240, entry?.CanvasH ?? 720);
                double cutTopRatio = Math.Clamp((entry?.CutTop ?? 10) / canvasH, 0.01, 0.16);
                double cutBotRatio = Math.Clamp((canvasH - (entry?.CutBottom ?? 710)) / canvasH, 0.01, 0.16);
                double wingRatio = Math.Clamp((entry?.CutLeft ?? 170) / canvasW, 0.06, 0.24);

                double padT = Math.Round(height * cutTopRatio);
                double deck = showDeck ? Math.Clamp(height * 0.17, 68, 128) : 0;
                double padB = Math.Max(Math.Round(height * cutBotRatio), deck);
                double minSide = Math.Round(Math.Min(width * wingRatio, height * 0.22));
                double aW = Math.Max(80, width - minSide * 2);
                double aH = Math.Max(64, height - padT - padB);
                FitAspect(aW, aH, effAspect, out double bW, out double bH);
                double bx = Math.Round((width - bW) * 0.5);
                double by = Math.Round(padT + (aH - bH) * 0.5);
                return new Rect(bx, by, Math.Round(bW), Math.Round(bH));
            }
        }

        double padX = noSkinAndNoBezel ? 0 : Math.Clamp(width * 0.065, 22, 92);
        double padTop = noSkinAndNoBezel ? 0 : Math.Clamp(height * 0.05, 18, 44);
        double deckReserve = noSkinAndNoBezel
            ? (showDeck ? Math.Clamp(height * 0.20, 80, 160) : 0)
            : (showDeck ? Math.Clamp(height * 0.22, 90, 175) : 38);
        double availW = Math.Max(80, width - padX * 2);
        double availH = Math.Max(64, height - padTop - deckReserve);

        double drawW, drawH;
        if (fullStretchPreset)
        {
            drawW = availW;
            drawH = availH;
        }
        else if (integerPreset && srcW > 0 && srcH > 0)
        {
            int k = Math.Max(1, (int)Math.Floor(Math.Min(availW / srcW, availH / srcH)));
            drawW = Math.Min(availW, srcW * k);
            drawH = Math.Min(availH, srcH * k);
        }
        else
        {
            FitAspect(availW, availH, effAspect, out drawW, out drawH);
        }

        double x = Math.Round((width - drawW) * 0.5);
        double y = Math.Round(padTop + (availH - drawH) * 0.5);
        return new Rect(x, y, Math.Round(drawW), Math.Round(drawH));
    }

    private static void FitAspect(double maxW, double maxH, double aspect, out double outW, out double outH)
    {
        if (maxW / maxH > aspect)
        {
            outH = maxH;
            outW = outH * aspect;
        }
        else
        {
            outW = maxW;
            outH = outW / aspect;
        }
    }

    public void UpdateSkin(
        SaturnConsoleSkin skin,
        Rect viewportRect,
        bool nightDimming,
        string? imageBezelKey = null,
        int bezelBrightness = 100,
        SaturnPlatformKind platform = SaturnPlatformKind.SegaSaturn)
    {
        _skin = skin;
        _viewportRect = viewportRect;
        _nightDimming = nightDimming;
        _imageBezelKey = imageBezelKey ?? string.Empty;
        _bezelBrightness = Math.Clamp(bezelBrightness, 30, 100);
        _platform = platform;
        InvalidateVisual();
    }

    public override void Render(Avalonia.Media.DrawingContext context)
    {
        if (_skin == SaturnConsoleSkin.None && string.IsNullOrEmpty(_imageBezelKey)) return;
        int w = (int)Math.Round(Bounds.Width);
        int h = (int)Math.Round(Bounds.Height);
        if (w < 64 || h < 64) return;

        string key = $"{w}x{h}|{_skin}|{_imageBezelKey}|{_bezelBrightness}|{_platform}|{_nightDimming}|{_viewportRect.X},{_viewportRect.Y},{_viewportRect.Width},{_viewportRect.Height}";
        if (_cachedBitmap == null || _lastKey != key)
        {
            _lastKey = key;
            _cachedBitmap?.Dispose();
            _cachedBitmap = RenderChassisBitmap(w, h, _viewportRect, GetPalette(_skin), _nightDimming, isPreview: false, _imageBezelKey, _bezelBrightness, _platform);
        }
        if (_cachedBitmap != null)
        {
            context.DrawImage(_cachedBitmap, new Rect(0, 0, w, h));
        }
    }

    public static WriteableBitmap RenderPreviewBitmap(int width, int height, SaturnSkinPalette palette)
    {
        var screenRect = new Rect(width * 0.16, height * 0.16, width * 0.68, height * 0.60);
        return RenderChassisBitmap(width, height, screenRect, palette, nightDimming: false, isPreview: true);
    }

    public static WriteableBitmap RenderStudioPreviewBitmap(
        int width,
        int height,
        SaturnSkinPalette skinPal,
        SaturnButtonThemePalette btnPal,
        SaturnBezelStyle bezelStyle,
        SaturnPadType padType,
        SaturnScreenRectSettings scr,
        bool showButtons,
        bool showShoulders,
        bool nightDimming,
        float opacity,
        float scale,
        string? imageBezelKey = null,
        int bezelBrightness = 100,
        SaturnPlatformKind platform = SaturnPlatformKind.SegaSaturn)
    {
        int w = Math.Max(160, width);
        int h = Math.Max(100, height);
        bool hasBezel = !string.IsNullOrWhiteSpace(imageBezelKey);
        bool wide = !hasBezel && !scr.UseCustom && scr.ScreenPreset == 1;
        bool full = !hasBezel && !scr.UseCustom && scr.ScreenPreset == 3;
        double padX = (skinPal.Skin == SaturnConsoleSkin.None && !hasBezel) ? 12 : 30;
        double padTop = (skinPal.Skin == SaturnConsoleSkin.None && !hasBezel) ? 10 : 18;
        double deckRes = showButtons ? 54 : 18;
        double avW = Math.Max(40, w - padX * 2);
        double avH = Math.Max(32, h - padTop - deckRes);

        double rw, rh, rx, ry;
        if (scr.UseCustom || scr.ScreenPreset == 4)
        {
            rw = avW * Math.Clamp(scr.WidthFraction, 0.25f, 1.0f);
            rh = avH * Math.Clamp(scr.HeightFraction, 0.20f, 1.0f);
            rx = w * Math.Clamp(scr.CenterX, 0.1f, 0.9f) - rw * 0.5;
            ry = Math.Max(4, h * Math.Clamp(scr.CenterY, 0.1f, 0.9f) - rh * 0.5);
        }
        else if (full)
        {
            rw = w - 20;
            rh = h - (showButtons ? 48 : 16);
            rx = 10;
            ry = 8;
        }
        else
        {
            double asp = wide ? (16.0 / 9.0) : (4.0 / 3.0);
            if (avW / avH > asp) { rh = avH; rw = rh * asp; }
            else { rw = avW; rh = rw / asp; }
            rx = (w - rw) * 0.5;
            ry = padTop + (avH - rh) * 0.5;
        }
        var sr = new Rect(rx, ry, rw, rh);

        using var baseBmp = (skinPal.Skin == SaturnConsoleSkin.None && !hasBezel)
            ? null
            : RenderChassisBitmap(w, h, sr, skinPal, nightDimming, isPreview: true, imageBezelKey, bezelBrightness, platform);
        using var ovBmp = SaturnTouchOverlayControl.RenderOverlayBitmap(
            w, h, sr, btnPal, bezelStyle, padType, showButtons, showShoulders,
            Math.Clamp(scale * 0.66f, 0.45f, 1.0f), opacity, (uint)(SaturnKeyMask.A | SaturnKeyMask.Z),
            padType == SaturnPadType.Analog3D ? 0.35f : 0f,
            padType == SaturnPadType.Analog3D ? -0.25f : 0f,
            null);

        var wb = new WriteableBitmap(new PixelSize(w, h), new Vector(96, 96), PixelFormat.Bgra8888, AlphaFormat.Premul);
        using var locked = wb.Lock();
        var info = new SKImageInfo(w, h, SKColorType.Bgra8888, SKAlphaType.Premul);
        using var surface = SKSurface.Create(info, locked.Address, locked.RowBytes);
        var canvas = surface.Canvas;
        canvas.Clear(SKColor.Parse("#0B0D16"));

        if (baseBmp != null)
        {
            using var l1 = baseBmp.Lock();
            using var img1 = SKImage.FromPixels(info, l1.Address, l1.RowBytes);
            canvas.DrawImage(img1, 0, 0);
        }
        else
        {
            var lcdRect = new SKRect((float)sr.X, (float)sr.Y, (float)sr.Right, (float)sr.Bottom);
            using var lcdFill = new SKPaint { Color = SKColor.Parse("#172554"), IsAntialias = true };
            canvas.DrawRect(lcdRect, lcdFill);
        }

        using (var l2 = ovBmp.Lock())
        using (var img2 = SKImage.FromPixels(info, l2.Address, l2.RowBytes))
        {
            canvas.DrawImage(img2, 0, 0);
        }

        canvas.Flush();
        return wb;
    }

    public static WriteableBitmap RenderBezelPreviewBitmap(
        int width,
        int height,
        SaturnPlatformKind platform,
        BezelEntry? entry)
    {
        int w = Math.Max(64, width);
        int h = Math.Max(48, height);
        var wb = new WriteableBitmap(new PixelSize(w, h), new Vector(96, 96), PixelFormat.Bgra8888, AlphaFormat.Premul);
        using var locked = wb.Lock();
        var info = new SKImageInfo(w, h, SKColorType.Bgra8888, SKAlphaType.Premul);
        using var surface = SKSurface.Create(info, locked.Address, locked.RowBytes);
        var canvas = surface.Canvas;
        canvas.Clear(SKColor.Parse("#0B0D16"));

        if (entry == null)
        {
            using var nonePaint = new SKPaint { Color = SKColor.Parse("#334155"), Style = SKPaintStyle.Stroke, StrokeWidth = 2, IsAntialias = true };
            canvas.DrawRoundRect(new SKRoundRect(new SKRect(8, 8, w - 8, h - 8), 8), nonePaint);
            using var txtFont = new SKFont(SKTypeface.Default, 11f);
            using var txtPaint = new SKPaint { Color = SKColor.Parse("#E2E8F0"), IsAntialias = true };
            canvas.DrawText(LocalizationService.T("SkinsNoShell"), w * 0.5f, h * 0.54f, SKTextAlign.Center, txtFont, txtPaint);
            canvas.Flush();
            return wb;
        }

        var bmp = BezelCatalogService.Instance.LoadBezelBitmap(entry.Id, isPortrait: false, platform: platform);
        if (bmp != null)
        {
            FitAspect(w * 0.72, h * 0.88, 4.0 / 3.0, out double sw, out double sh);
            var screenRect = new Rect((w - sw) * 0.5, (h - sh) * 0.5, sw, sh);
            DrawArtisticBezel(canvas, w, h, screenRect, platform, bmp, entry, nightDimming: false, dimmingPercent: 100, isPreview: true);
        }

        canvas.Flush();
        return wb;
    }

    public static WriteableBitmap RenderChassisBitmap(
        int width,
        int height,
        Rect screenRect,
        SaturnSkinPalette p,
        bool nightDimming,
        bool isPreview,
        string? imageBezelKey = null,
        int bezelBrightness = 100,
        SaturnPlatformKind platform = SaturnPlatformKind.SegaSaturn)
    {
        int w = Math.Max(64, width);
        int h = Math.Max(64, height);
        var wb = new WriteableBitmap(new PixelSize(w, h), new Vector(96, 96), PixelFormat.Bgra8888, AlphaFormat.Premul);
        using var locked = wb.Lock();
        var info = new SKImageInfo(w, h, SKColorType.Bgra8888, SKAlphaType.Premul);
        using var surface = SKSurface.Create(info, locked.Address, locked.RowBytes);
        var canvas = surface.Canvas;
        canvas.Clear(isPreview ? SKColor.Parse("#0B0D16") : SKColors.Transparent);

        if (!string.IsNullOrEmpty(imageBezelKey))
        {
            bool usePortrait = w < h && !isPreview;
            var entry = BezelCatalogService.Instance.FindBezel(imageBezelKey, platform);
            var bmp = BezelCatalogService.Instance.LoadBezelBitmap(imageBezelKey, isPortrait: usePortrait, platform: platform);
            if (bmp != null)
            {
                DrawArtisticBezel(canvas, w, h, screenRect, platform, bmp, entry, nightDimming, bezelBrightness, isPreview);
                canvas.Flush();
                return wb;
            }
        }

        if (p.Skin != SaturnConsoleSkin.None)
        {
            DrawSaturnChassis(canvas, w, h, screenRect, p, nightDimming, isPreview);
        }
        canvas.Flush();
        return wb;
    }

    private static string GetPlatformDisplayName(SaturnPlatformKind platform) => platform switch
    {
        SaturnPlatformKind.VSaturn => "VICTOR V-SATURN",
        SaturnPlatformKind.HiSaturn => "HITACHI Hi-SATURN",
        SaturnPlatformKind.SegaStv => "SEGA ST-V TITAN",
        _ => "SEGA SATURN",
    };

    private static string GetPlatformShortTag(SaturnPlatformKind platform) => platform.FullDisplayName();

    private static void DrawArtisticBezel(
        SKCanvas canvas,
        int w,
        int h,
        Rect screenRect,
        SaturnPlatformKind platform,
        SKBitmap bezelBmp,
        BezelEntry? entry,
        bool nightDimming,
        int dimmingPercent,
        bool isPreview)
    {
        using var img = SKImage.FromBitmap(bezelBmp);
        if (img == null) return;

        float bw = bezelBmp.Width;
        float bh = bezelBmp.Height;
        bool usePortraitCut = w < h && !isPreview && entry != null && !string.IsNullOrEmpty(entry.PortraitFullPath)
            && entry.PortraitCutRight > entry.PortraitCutLeft && entry.PortraitCutBottom > entry.PortraitCutTop;
        float cutL = Math.Clamp(usePortraitCut ? entry!.PortraitCutLeft : (entry?.CutLeft ?? (bw * 0.172f)), 1f, bw * 0.45f);
        float cutT = Math.Clamp(usePortraitCut ? entry!.PortraitCutTop : (entry?.CutTop ?? (bh * 0.062f)), 0f, bh * 0.35f);
        float cutR = Math.Clamp(usePortraitCut ? entry!.PortraitCutRight : (entry?.CutRight ?? (bw * 0.828f)), cutL + 16f, bw - 1f);
        float cutB = Math.Clamp(usePortraitCut ? entry!.PortraitCutBottom : (entry?.CutBottom ?? (bh * 0.938f)), cutT + 16f, bh);

        float sx = (float)screenRect.X;
        float sy = (float)screenRect.Y;
        float sw = (float)screenRect.Width;
        float sh = (float)screenRect.Height;

        var sampling = new SKSamplingOptions(SKFilterMode.Linear, SKMipmapMode.Linear);
        SKColor accent = SKColor.TryParse(entry?.AccentHex, out var parsedAccent) ? parsedAccent : SKColor.Parse("#38BDF8");

        if (w >= h)
        {
            // Landscape / Ultrawide: full-height proportional artwork pillars + smooth studio outer rails
            float pillarScale = h / Math.Max(1f, bh);
            float leftWingW = Math.Max(1f, cutL * pillarScale);
            float rightWingW = Math.Max(1f, (bw - cutR) * pillarScale);
            float leftOuterStart = sx - leftWingW;
            float rightOuterEnd = sx + sw + rightWingW;

            using (var backdropPaint = new SKPaint
            {
                Shader = SKShader.CreateLinearGradient(
                    new SKPoint(0f, 0f),
                    new SKPoint(0f, h),
                    [SKColor.Parse("#070A10"), SKColor.Parse("#0E131D"), SKColor.Parse("#070A10")],
                    [0f, 0.5f, 1f],
                    SKShaderTileMode.Clamp)
            })
            {
                canvas.DrawRect(new SKRect(0f, 0f, w, h), backdropPaint);
            }

            // Left hardware artwork pillar at full height h, clipped inside [0 .. sx]
            if (sx > 0.5f)
            {
                canvas.Save();
                canvas.ClipRect(new SKRect(0f, 0f, sx + 1f, h));
                canvas.DrawImage(img, new SKRect(0f, 0f, cutL, bh), new SKRect(leftOuterStart, 0f, sx + 1f, h), sampling, null);
                canvas.Restore();
            }

            // Right hardware artwork pillar at full height h, clipped inside [sx + sw .. w]
            if (sx + sw < w - 0.5f)
            {
                canvas.Save();
                canvas.ClipRect(new SKRect(sx + sw - 1f, 0f, w, h));
                canvas.DrawImage(img, new SKRect(cutR, 0f, bw, bh), new SKRect(sx + sw - 1f, 0f, rightOuterEnd, h), sampling, null);
                canvas.Restore();
            }

            // Top & bottom frame bars spanning [sx .. sx + sw]
            if (sy > 0.5f)
            {
                if (cutT >= 4f && sy <= cutT * pillarScale * 1.8f)
                {
                    canvas.DrawImage(img, new SKRect(cutL, 0f, cutR, cutT), new SKRect(sx - 1f, 0f, sx + sw + 1f, sy + 1f), sampling, null);
                }
                else
                {
                    using var barPaint = new SKPaint
                    {
                        Shader = SKShader.CreateLinearGradient(
                            new SKPoint(0f, 0f),
                            new SKPoint(0f, sy),
                            [SKColor.Parse("#070A11"), SKColor.Parse("#101622")],
                            null,
                            SKShaderTileMode.Clamp)
                    };
                    canvas.DrawRect(new SKRect(sx - 1f, 0f, sx + sw + 1f, sy), barPaint);
                    using var rimPaint = new SKPaint { Color = accent.WithAlpha(140), StrokeWidth = 1.5f, IsAntialias = true };
                    canvas.DrawLine(sx, sy - 1f, sx + sw, sy - 1f, rimPaint);
                }
            }
            if (sy + sh < h - 0.5f)
            {
                float botH = h - (sy + sh);
                float srcBotH = bh - cutB;
                if (srcBotH >= 4f && botH <= srcBotH * pillarScale * 1.8f)
                {
                    canvas.DrawImage(img, new SKRect(cutL, cutB, cutR, bh), new SKRect(sx - 1f, sy + sh - 1f, sx + sw + 1f, h), sampling, null);
                }
                else
                {
                    using var barPaint = new SKPaint
                    {
                        Shader = SKShader.CreateLinearGradient(
                            new SKPoint(0f, sy + sh),
                            new SKPoint(0f, h),
                            [SKColor.Parse("#101622"), SKColor.Parse("#070A11")],
                            null,
                            SKShaderTileMode.Clamp)
                    };
                    canvas.DrawRect(new SKRect(sx - 1f, sy + sh, sx + sw + 1f, h), barPaint);
                    using var rimPaint = new SKPaint { Color = accent.WithAlpha(140), StrokeWidth = 1.5f, IsAntialias = true };
                    canvas.DrawLine(sx, sy + sh + 1f, sx + sw, sy + sh + 1f, rimPaint);
                }
            }

            // Ultrawide outer studio metallic wings + subtle top/bottom pinstripes + smooth 28% pillar feather
            if (leftOuterStart > 2f)
            {
                using var outerPaintL = new SKPaint
                {
                    Shader = SKShader.CreateLinearGradient(
                        new SKPoint(0f, 0f),
                        new SKPoint(leftOuterStart, 0f),
                        [SKColor.Parse("#06090F"), SKColor.Parse("#0C111B")],
                        null,
                        SKShaderTileMode.Clamp)
                };
                canvas.DrawRect(new SKRect(0f, 0f, leftOuterStart, h), outerPaintL);

                using var pinPaintL = new SKPaint { Color = accent.WithAlpha(72), StrokeWidth = 1.5f, IsAntialias = true };
                canvas.DrawLine(0f, 6f, leftOuterStart, 6f, pinPaintL);
                canvas.DrawLine(0f, h - 6f, leftOuterStart, h - 6f, pinPaintL);

                float featherEnd = Math.Min(sx, leftOuterStart + leftWingW * 0.28f);
                if (featherEnd > leftOuterStart + 1f)
                {
                    using var featherPaintL = new SKPaint
                    {
                        Shader = SKShader.CreateLinearGradient(
                            new SKPoint(leftOuterStart, 0f),
                            new SKPoint(featherEnd, 0f),
                            [SKColor.Parse("#0C111B"), SKColor.Empty],
                            null,
                            SKShaderTileMode.Clamp)
                    };
                    canvas.DrawRect(new SKRect(leftOuterStart, 0f, featherEnd, h), featherPaintL);
                }
            }

            if (rightOuterEnd < w - 2f)
            {
                using var outerPaintR = new SKPaint
                {
                    Shader = SKShader.CreateLinearGradient(
                        new SKPoint(rightOuterEnd, 0f),
                        new SKPoint(w, 0f),
                        [SKColor.Parse("#0C111B"), SKColor.Parse("#06090F")],
                        null,
                        SKShaderTileMode.Clamp)
                };
                canvas.DrawRect(new SKRect(rightOuterEnd, 0f, w, h), outerPaintR);

                using var pinPaintR = new SKPaint { Color = accent.WithAlpha(72), StrokeWidth = 1.5f, IsAntialias = true };
                canvas.DrawLine(rightOuterEnd, 6f, w, 6f, pinPaintR);
                canvas.DrawLine(rightOuterEnd, h - 6f, w, h - 6f, pinPaintR);

                float featherStart = Math.Max(sx + sw, rightOuterEnd - rightWingW * 0.28f);
                if (rightOuterEnd > featherStart + 1f)
                {
                    using var featherPaintR = new SKPaint
                    {
                        Shader = SKShader.CreateLinearGradient(
                            new SKPoint(featherStart, 0f),
                            new SKPoint(rightOuterEnd, 0f),
                            [SKColor.Empty, SKColor.Parse("#0C111B")],
                            null,
                            SKShaderTileMode.Clamp)
                    };
                    canvas.DrawRect(new SKRect(featherStart, 0f, rightOuterEnd, h), featherPaintR);
                }
            }
        }
        else
        {
            // Portrait / Tall window: Top marquee header banner from bezel wings + thin side rails + sleek bottom chin strictly above touch deck
            using var bgPaint = new SKPaint
            {
                Shader = SKShader.CreateLinearGradient(
                    new SKPoint(0f, 0f),
                    new SKPoint(0f, h),
                    [SKColor.Parse("#0B0E18"), SKColor.Parse("#06080F")],
                    null,
                    SKShaderTileMode.Clamp)
            };
            canvas.DrawRect(new SKRect(0f, 0f, w, h), bgPaint);

            // Top marquee header composed from left & right bezel wings
            float marqueeH = Math.Max(24f, sy - 6f);
            float halfW = w * 0.5f;
            canvas.DrawImage(img, new SKRect(0f, 0f, cutL, bh), new SKRect(0f, 0f, halfW, marqueeH), sampling, null);
            canvas.DrawImage(img, new SKRect(cutR, 0f, bw, bh), new SKRect(halfW, 0f, w, marqueeH), sampling, null);

            using var marqueeVignette = new SKPaint
            {
                Shader = SKShader.CreateLinearGradient(
                    new SKPoint(0f, marqueeH * 0.45f),
                    new SKPoint(0f, marqueeH),
                    [new SKColor(8, 10, 18, 20), new SKColor(8, 10, 18, 220)],
                    null,
                    SKShaderTileMode.Clamp)
            };
            canvas.DrawRect(new SKRect(0f, 0f, w, marqueeH), marqueeVignette);

            string titleText = entry != null
                ? (entry.IsCustom ? entry.Title : LocalizationService.GetBezelTitle(entry.Platform, entry.VariantStyle, entry.Title))
                : GetPlatformDisplayName(platform);
            using var mType = SKTypeface.FromFamilyName("Segoe UI", SKFontStyleWeight.Bold, SKFontStyleWidth.Normal, SKFontStyleSlant.Upright);
            using var mFont = new SKFont(mType, isPreview ? 7.5f : Math.Clamp(marqueeH * 0.19f, 11f, 17f));
            using var mPaint = new SKPaint { Color = SKColors.White, IsAntialias = true };
            canvas.DrawText(titleText, w * 0.5f, marqueeH - (isPreview ? 6f : 14f), SKTextAlign.Center, mFont, mPaint);

            // Thin side rails hugging screenRect
            float railSampleW = Math.Max(8f, Math.Min(cutL, 48f));
            if (sx > 0f)
            {
                canvas.DrawImage(img, new SKRect(cutL - railSampleW, cutT, cutL, cutB), new SKRect(0f, sy, sx + 1f, sy + sh), sampling, null);
            }
            if (sx + sw < w)
            {
                canvas.DrawImage(img, new SKRect(cutR, cutT, Math.Min(bw, cutR + railSampleW), cutB), new SKRect(sx + sw - 1f, sy, w, sy + sh), sampling, null);
            }

            // Sleek bottom chin directly below screenRect and strictly above touch control deck
            float chinH = isPreview ? 12f : Math.Clamp(h * 0.052f, 30f, 60f);
            float chinTop = sy + sh;
            float chinBot = Math.Min(h, chinTop + chinH);
            using var chinPaint = new SKPaint
            {
                Shader = SKShader.CreateLinearGradient(
                    new SKPoint(0f, chinTop),
                    new SKPoint(0f, chinBot),
                    [SKColor.Parse("#191E2D"), SKColor.Parse("#0B0E17")],
                    null,
                    SKShaderTileMode.Clamp)
            };
            canvas.DrawRect(new SKRect(0f, chinTop, w, chinBot), chinPaint);
            using var trimLine = new SKPaint { Color = accent.WithAlpha(210), StrokeWidth = isPreview ? 1.2f : 2.2f, IsAntialias = true };
            canvas.DrawLine(sx, chinTop + 1f, sx + sw, chinTop + 1f, trimLine);
            canvas.DrawLine(0f, chinBot - 1f, w, chinBot - 1f, trimLine);

            using var ledGlow = new SKPaint { Color = accent, IsAntialias = true };
            canvas.DrawCircle(sx + (isPreview ? 6f : 14f), (chinTop + chinBot) * 0.5f, isPreview ? 1.6f : 3.2f, ledGlow);
            using var chinFont = new SKFont(mType, isPreview ? 6.5f : 11f);
            using var chinTxt = new SKPaint { Color = SKColor.Parse("#CBD5E1"), IsAntialias = true };
            canvas.DrawText(GetPlatformDisplayName(platform), w * 0.5f, (chinTop + chinBot) * 0.5f + (isPreview ? 2.5f : 4f), SKTextAlign.Center, chinFont, chinTxt);
        }

        // Subtle inner bezel rim around screenRect
        var cutoutRect = new SKRect(sx, sy, sx + sw, sy + sh);
        using (var rimPaint = new SKPaint { Color = accent.WithAlpha(115), Style = SKPaintStyle.Stroke, StrokeWidth = isPreview ? 1.2f : 2.0f, IsAntialias = true })
        {
            var outerRim = cutoutRect;
            outerRim.Inflate(1f, 1f);
            canvas.DrawRect(outerRim, rimPaint);
        }

        // Brightness / Night dimming veil (30..100%)
        int clampedDim = Math.Clamp(dimmingPercent, 30, 100);
        int dimAlpha = (int)Math.Round((100 - clampedDim) * 2.55);
        if (nightDimming) dimAlpha = Math.Max(dimAlpha, 88);
        if (!isPreview && dimAlpha > 0)
        {
            using var dimPaint = new SKPaint { Color = new SKColor(4, 6, 12, (byte)Math.Clamp(dimAlpha, 0, 200)), IsAntialias = false };
            canvas.DrawRect(new SKRect(0, 0, w, h), dimPaint);
        }

        // Crisp screen cutout / preview mockup
        if (isPreview)
        {
            using var lcdFill = new SKPaint
            {
                Shader = SKShader.CreateLinearGradient(
                    new SKPoint(cutoutRect.Left, cutoutRect.Top),
                    new SKPoint(cutoutRect.Right, cutoutRect.Bottom),
                    [Mix(accent, SKColor.Parse("#0F172A"), 0.72f), SKColor.Parse("#0B101E")],
                    null,
                    SKShaderTileMode.Clamp),
                IsAntialias = true
            };
            canvas.DrawRect(cutoutRect, lcdFill);
            using var dotFont = new SKFont(SKTypeface.Default, 8.2f);
            using var dotPaint = new SKPaint { Color = accent, IsAntialias = true };
            canvas.DrawText(GetPlatformShortTag(platform), cutoutRect.MidX, cutoutRect.MidY + 3f, SKTextAlign.Center, dotFont, dotPaint);
        }
        else
        {
            using var clearPaint = new SKPaint { BlendMode = SKBlendMode.Clear, IsAntialias = false };
            canvas.DrawRect(cutoutRect, clearPaint);
        }
    }

    private static void DrawSaturnChassis(SKCanvas canvas, int w, int h, Rect sr, SaturnSkinPalette p, bool nightDimming, bool isPreview)
    {
        float sx = (float)sr.X;
        float sy = (float)sr.Y;
        float sw = (float)sr.Width;
        float sh = (float)sr.Height;

        float margin = isPreview ? 5f : 12f;
        float padX = isPreview ? 12f : Math.Clamp(sw * 0.055f, 18f, 44f);
        float padTop = isPreview ? 9f : Math.Clamp(sh * 0.055f, 14f, 30f);
        float padBottom = isPreview ? 14f : Math.Clamp(sh * 0.085f, 22f, 40f);

        float shellL = Math.Max(margin, sx - padX - (isPreview ? 8f : 18f));
        float shellT = Math.Max(margin, sy - padTop - (isPreview ? 5f : 12f));
        float shellR = Math.Min(w - margin, sx + sw + padX + (isPreview ? 8f : 18f));
        float shellB = Math.Min(h - margin, sy + sh + padBottom + (isPreview ? 8f : 16f));

        var shellRect = new SKRect(shellL, shellT, shellR, shellB);
        var shellRr = new SKRoundRect(shellRect, isPreview ? 10f : 18f);

        // 3D Shadow
        using (var shPaint = new SKPaint { Color = new SKColor(0, 0, 0, 155), MaskFilter = SKMaskFilter.CreateBlur(SKBlurStyle.Normal, isPreview ? 3.5f : 14f), IsAntialias = true })
        {
            var shR = shellRect;
            shR.Offset(0, isPreview ? 2f : 7f);
            canvas.DrawRoundRect(new SKRoundRect(shR, isPreview ? 10f : 18f), shPaint);
        }

        // Body gradient
        using (var bodyPaint = new SKPaint
        {
            IsAntialias = true,
            Shader = SKShader.CreateLinearGradient(
                new SKPoint(shellL, shellT),
                new SKPoint(shellR, shellB),
                p.IsMetallic ? new SKColor[] { p.BodyTop, Mix(p.BodyTop, SKColors.White, 0.22f), p.BodyBottom } : new SKColor[] { p.BodyTop, p.BodyBottom },
                (float[]?)null,
                SKShaderTileMode.Clamp)
        })
        {
            canvas.DrawRoundRect(shellRr, bodyPaint);
        }

        // Translucent Skeleton PCB (Dual SH-2 + VDP1 + VDP2 + gold traces)
        if (p.IsTranslucent)
        {
            canvas.Save();
            canvas.ClipRoundRect(shellRr, SKClipOperation.Intersect, true);
            using var pcbPaint = new SKPaint { Color = new SKColor(18, 88, 60, 72), IsAntialias = true };
            canvas.DrawRect(shellRect, pcbPaint);
            using var tracePaint = new SKPaint { Color = new SKColor(235, 198, 92, 90), Style = SKPaintStyle.Stroke, StrokeWidth = isPreview ? 0.8f : 1.5f, IsAntialias = true };
            float step = isPreview ? 12f : 26f;
            for (float tx = shellL + 8; tx < shellR - 8; tx += step)
            {
                canvas.DrawLine(tx, shellT + 4, tx + 6, shellT + (isPreview ? 12 : 24), tracePaint);
                canvas.DrawLine(tx, shellB - 4, tx - 5, shellB - (isPreview ? 12 : 24), tracePaint);
            }
            using var chipPaint = new SKPaint { Color = new SKColor(12, 16, 22, 120), IsAntialias = true };
            float csz = isPreview ? 10f : 22f;
            canvas.DrawRoundRect(new SKRoundRect(new SKRect(shellL + 10, shellB - csz - 8, shellL + 10 + csz, shellB - 8), 2f), chipPaint);
            canvas.DrawRoundRect(new SKRoundRect(new SKRect(shellL + 16 + csz, shellB - csz - 8, shellL + 16 + csz * 2, shellB - 8), 2f), chipPaint);
            canvas.Restore();
        }

        // Authentic Saturn top ribbed cooling vents + CD lid arc accent
        float ventW = (shellR - shellL) * 0.22f;
        using (var ventPaint = new SKPaint { Color = new SKColor(0, 0, 0, 68), StrokeWidth = isPreview ? 1f : 2.2f, IsAntialias = true })
        {
            for (int v = 0; v < 4; v++)
            {
                float vx = shellL + 14 + v * (isPreview ? 3.5f : 7f);
                canvas.DrawLine(vx, shellT + 3, vx, shellT + (isPreview ? 7f : 14f), ventPaint);
                float rx = shellR - 14 - v * (isPreview ? 3.5f : 7f);
                canvas.DrawLine(rx, shellT + 3, rx, shellT + (isPreview ? 7f : 14f), ventPaint);
            }
        }
        if (ventW > 0)
        {
            using var arcPaint = new SKPaint { Color = p.AccentColor.WithAlpha(110), Style = SKPaintStyle.Stroke, StrokeWidth = isPreview ? 1.2f : 2f, IsAntialias = true };
            canvas.DrawLine(shellL + ventW, shellT + 2.5f, shellR - ventW, shellT + 2.5f, arcPaint);
        }

        // Outer Rim
        using (var rimPaint = new SKPaint
        {
            Style = SKPaintStyle.Stroke,
            StrokeWidth = p.Form == SaturnShellForm.Aurora ? 2.2f : 1.4f,
            Color = p.Form == SaturnShellForm.Aurora ? p.AccentColor : new SKColor(255, 255, 255, 115),
            IsAntialias = true
        })
        {
            var inset = shellRect;
            inset.Inflate(-1.5f, -1.5f);
            canvas.DrawRoundRect(new SKRoundRect(inset, isPreview ? 9f : 17f), rimPaint);
        }

        // Recessed Screen Bezel
        var bezelRect = new SKRect(sx - padX, sy - padTop, sx + sw + padX, sy + sh + padBottom);
        var bezelRr = new SKRoundRect(bezelRect, 12f);
        using (var bezelFill = new SKPaint { Color = p.BezelInner, IsAntialias = true })
            canvas.DrawRoundRect(bezelRr, bezelFill);
        using (var bezelRim = new SKPaint { Color = p.BezelOuter, Style = SKPaintStyle.Stroke, StrokeWidth = p.Form == SaturnShellForm.Aurora ? 2.2f : 1.5f, IsAntialias = true })
            canvas.DrawRoundRect(bezelRr, bezelRim);

        // Twin Saturn LEDs (POWER + ACCESS) on top-left of bezel
        float ledX = bezelRect.Left + (isPreview ? 6f : 14f);
        float ledY = bezelRect.Top + (isPreview ? 6f : 14f);
        SKColor pwrCol = nightDimming ? p.PowerLedColor.WithAlpha(110) : p.PowerLedColor;
        SKColor accCol = nightDimming ? p.AccessLedColor.WithAlpha(110) : p.AccessLedColor;
        using (var pwrGlow = new SKPaint { Color = pwrCol.WithAlpha(140), MaskFilter = SKMaskFilter.CreateBlur(SKBlurStyle.Normal, isPreview ? 2f : 5f), IsAntialias = true })
            canvas.DrawCircle(ledX, ledY, isPreview ? 2.6f : 5.5f, pwrGlow);
        using (var pwrCore = new SKPaint { Color = pwrCol, IsAntialias = true })
            canvas.DrawCircle(ledX, ledY, isPreview ? 1.4f : 2.8f, pwrCore);
        using (var accCore = new SKPaint { Color = accCol, IsAntialias = true })
            canvas.DrawCircle(ledX + (isPreview ? 5f : 10f), ledY, isPreview ? 1.2f : 2.4f, accCore);

        // Model 1 Oval vs Model 2 Round Power/Reset buttons on bottom-left bezel
        float btnY = bezelRect.Bottom - (isPreview ? 6f : padBottom * 0.45f);
        using (var btnPaint = new SKPaint { Color = p.SecondaryTrim, IsAntialias = true })
        {
            float bx = bezelRect.Left + (isPreview ? 12f : 24f);
            if (p.Form == SaturnShellForm.Model1Oval)
            {
                canvas.DrawOval(new SKRect(bx, btnY - 3, bx + (isPreview ? 9f : 18f), btnY + 3), btnPaint);
                canvas.DrawOval(new SKRect(bx + (isPreview ? 12f : 24f), btnY - 3, bx + (isPreview ? 21f : 42f), btnY + 3), btnPaint);
            }
            else
            {
                float r = isPreview ? 3f : 5.5f;
                canvas.DrawCircle(bx + r, btnY, r, btnPaint);
                canvas.DrawCircle(bx + r * 3.5f, btnY, r, btnPaint);
            }
        }

        // Branding inside bottom bezel (using SKFont - zero CS0618!)
        float fontSize = isPreview ? 6.5f : Math.Clamp(padBottom * 0.45f, 11f, 15f);
        float textY = bezelRect.Bottom - (isPreview ? 3.5f : padBottom * 0.28f);
        using (var tf = SKTypeface.FromFamilyName("Segoe UI", SKFontStyleWeight.Bold, SKFontStyleWidth.Normal, SKFontStyleSlant.Italic))
        using (var font = new SKFont(tf, fontSize))
        using (var textPaint = new SKPaint { Color = p.TextColor, IsAntialias = true })
        {
            canvas.DrawText(p.BrandTitle, bezelRect.MidX, textY, SKTextAlign.Center, font, textPaint);
        }

        // Screen cutout / preview mockup
        var lcdRect = new SKRect(sx, sy, sx + sw, sy + sh);
        if (isPreview)
        {
            using var lcdFill = new SKPaint
            {
                Shader = SKShader.CreateLinearGradient(
                    new SKPoint(lcdRect.Left, lcdRect.Top),
                    new SKPoint(lcdRect.Right, lcdRect.Bottom),
                    [SKColor.Parse("#1E3A8A"), SKColor.Parse("#0F172A")],
                    null,
                    SKShaderTileMode.Clamp),
                IsAntialias = true
            };
            canvas.DrawRect(lcdRect, lcdFill);
            using var tagFont = new SKFont(SKTypeface.Default, 8.5f);
            using var tagPaint = new SKPaint { Color = p.AccentColor, IsAntialias = true };
            canvas.DrawText("SATURN", lcdRect.MidX, lcdRect.MidY + 3f, SKTextAlign.Center, tagFont, tagPaint);
        }
        else
        {
            using var cutPaint = new SKPaint { Color = SKColor.Parse("#040508"), IsAntialias = false };
            canvas.DrawRect(lcdRect, cutPaint);
        }
    }

    private static SKColor Mix(SKColor a, SKColor b, float t) => new(
        (byte)(a.Red + (b.Red - a.Red) * t),
        (byte)(a.Green + (b.Green - a.Green) * t),
        (byte)(a.Blue + (b.Blue - a.Blue) * t),
        a.Alpha);
}
