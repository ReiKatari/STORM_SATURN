// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

namespace StormSaturn.Core.Paths;

/// <summary>
/// Resolves user data directories and bundled core/shader directories for STORM SATURN.
/// Supports both installed (%APPDATA%\STORM_SATURN) and portable (.portable / portable.txt) modes.
/// </summary>
public static class SaturnPaths
{
    private const string AppFolderName = "STORM_SATURN";
    private const string PortableMarkerFileName = "portable.txt";

    private static readonly Lazy<string> s_rootDirectory = new(ResolveRootDirectory);

    public static string RootDirectory => s_rootDirectory.Value;
    public static string SettingsFilePath => Path.Combine(RootDirectory, "settings.json");

    public static string GamesDirectory => Path.Combine(RootDirectory, "games");
    public static string SavesDirectory => Path.Combine(RootDirectory, "saves");
    public static string StatesDirectory => Path.Combine(RootDirectory, "states");
    public static string BiosDirectory => Path.Combine(RootDirectory, "bios");
    public static string CheatsDirectory => Path.Combine(RootDirectory, "cheats");
    public static string OverlaysDirectory => Path.Combine(RootDirectory, "overlays");
    public static string CustomBezelsDirectory => Path.Combine(OverlaysDirectory, "custom_bezels");
    public static string UserShadersDirectory => Path.Combine(RootDirectory, "shaders");
    public static string CustomShadersDirectory => Path.Combine(UserShadersDirectory, "custom");
    public static string RetroArchPackDirectory => Path.Combine(UserShadersDirectory, "retroarch_pack");
    public static string ConfigDirectory => Path.Combine(RootDirectory, "config");
    public static string CacheDirectory => Path.Combine(RootDirectory, "cache");
    public static string CoversDirectory => Path.Combine(CacheDirectory, "covers");
    public static string ScreenshotsDirectory => Path.Combine(RootDirectory, "screenshots");
    public static string LogsDirectory => Path.Combine(RootDirectory, "logs");

    public static string RetroAchievementsQueuePath => Path.Combine(ConfigDirectory, "ra_offline_queue.json");
    public static string LibraryCachePath => Path.Combine(CacheDirectory, "saturn_library.json");

    public static string BundledCoresDirectory
    {
        get
        {
            string local = Path.Combine(AppContext.BaseDirectory, "cores");
            if (Directory.Exists(local)) return local;

            string dev = @"F:\STORM SATURN\third_party\cores\win64";
            if (Directory.Exists(dev)) return dev;

            return local;
        }
    }

    public static string YmirStandaloneDirectory
    {
        get
        {
            string local = Path.Combine(AppContext.BaseDirectory, "cores", "ymir");
            if (Directory.Exists(local)) return local;

            string dev = @"F:\STORM SATURN\third_party\cores\ymir_standalone";
            if (Directory.Exists(dev)) return dev;

            return local;
        }
    }

    public static string ShadersDirectory
    {
        get
        {
            string local = Path.Combine(AppContext.BaseDirectory, "shaders");
            if (Directory.Exists(local)) return local;

            string dev = @"F:\STORM SATURN\windows\assets\shaders";
            if (Directory.Exists(dev)) return dev;

            return local;
        }
    }

    public static void EnsureDirectories()
    {
        try
        {
            Directory.CreateDirectory(RootDirectory);
            Directory.CreateDirectory(GamesDirectory);
            Directory.CreateDirectory(SavesDirectory);
            Directory.CreateDirectory(StatesDirectory);
            Directory.CreateDirectory(BiosDirectory);
            Directory.CreateDirectory(CheatsDirectory);
            Directory.CreateDirectory(OverlaysDirectory);
            Directory.CreateDirectory(CustomBezelsDirectory);
            Directory.CreateDirectory(UserShadersDirectory);
            Directory.CreateDirectory(CustomShadersDirectory);
            Directory.CreateDirectory(RetroArchPackDirectory);
            Directory.CreateDirectory(ConfigDirectory);
            Directory.CreateDirectory(CacheDirectory);
            Directory.CreateDirectory(CoversDirectory);
            Directory.CreateDirectory(ScreenshotsDirectory);
            Directory.CreateDirectory(LogsDirectory);
            StormSaturn.Core.Subsystems.BiosService.EnsureBundledBiosExtracted(BiosDirectory);
        }
        catch (Exception ex)
        {
            Console.Error.WriteLine($"[SaturnPaths] Failed to create directories: {ex.Message}");
        }
    }

    public static string GetBackupRamPath(string gameKey)
    {
        string safe = SanitizeFileKey(Path.GetFileNameWithoutExtension(gameKey));
        return Path.Combine(SavesDirectory, $"{safe}.bkr");
    }

    public static string GetSaveStateFilePath(string gameKey, int slotIndex)
    {
        string safe = SanitizeFileKey(Path.GetFileNameWithoutExtension(gameKey));
        return Path.Combine(StatesDirectory, $"{safe}.st{slotIndex}");
    }

    public static string GetSaveStateBackupPath(string gameKey, int slotIndex)
    {
        string safe = SanitizeFileKey(Path.GetFileNameWithoutExtension(gameKey));
        return Path.Combine(StatesDirectory, $"{safe}.st{slotIndex}.bak");
    }

    public static string GetSaveStateThumbnailPath(string gameKey, int slotIndex)
    {
        string safe = SanitizeFileKey(Path.GetFileNameWithoutExtension(gameKey));
        return Path.Combine(StatesDirectory, $"{safe}.st{slotIndex}.png");
    }

    public static string GetCheatsFilePath(string gameKey)
    {
        string safe = SanitizeFileKey(gameKey);
        return Path.Combine(CheatsDirectory, $"{safe}.json");
    }

    public static string SanitizeFileKey(string raw)
    {
        if (string.IsNullOrWhiteSpace(raw)) return "STORM_SATURN_DISC";
        char[] invalid = Path.GetInvalidFileNameChars();
        char[] chars = raw.Trim().ToCharArray();
        for (int i = 0; i < chars.Length; i++)
        {
            if (Array.IndexOf(invalid, chars[i]) >= 0) chars[i] = '_';
        }
        return new string(chars);
    }

    public static IReadOnlyList<string> DiscoverGameDirectories()
    {
        var discovered = new List<string> { GamesDirectory };
        if (!OperatingSystem.IsWindows()) return discovered;

        string userProfile = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
        string documents = Environment.GetFolderPath(Environment.SpecialFolder.MyDocuments);
        string downloads = Path.Combine(userProfile, "Downloads");

        string[] candidates =
        [
            Path.Combine(downloads, "Saturn"),
            Path.Combine(downloads, "Sega Saturn"),
            Path.Combine(documents, "ROMs", "Saturn"),
            Path.Combine(documents, "ROMs", "Sega Saturn"),
            Path.Combine(userProfile, "Emulation", "roms", "saturn"),
            @"D:\ROMs\Saturn",
            @"D:\ROMs\Sega Saturn",
            @"E:\ROMs\Saturn",
            @"F:\ROMs\Saturn"
        ];

        foreach (string candidate in candidates)
        {
            if (Directory.Exists(candidate) && !discovered.Contains(candidate, StringComparer.OrdinalIgnoreCase))
            {
                discovered.Add(candidate);
            }
        }
        return discovered;
    }

    private static string ResolveRootDirectory()
    {
        string baseDirectory = AppContext.BaseDirectory;
        if (File.Exists(Path.Combine(baseDirectory, ".portable")))
        {
            return Path.Combine(baseDirectory, "data");
        }
        if (File.Exists(Path.Combine(baseDirectory, PortableMarkerFileName)))
        {
            return baseDirectory;
        }
        if (OperatingSystem.IsWindows())
        {
            string appData = Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData);
            return Path.Combine(appData, AppFolderName);
        }
        string home = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
        return Path.Combine(home, ".config", AppFolderName);
    }
}
