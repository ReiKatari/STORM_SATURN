// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Security.Cryptography;
using StormSaturn.Core.Native;

namespace StormSaturn.Core.Subsystems;

public sealed record SaturnBiosEntry(
    string Key,
    string CanonicalFileName,
    string DisplayName,
    string Role,
    long ExpectedBytes,
    string[] Aliases,
    bool Exists,
    bool SizeValid,
    bool Md5Valid,
    string ActualMd5,
    string ResolvedPath
);

/// <summary>
/// Manages Sega Saturn, JVC Victor V-Saturn, Cartridge ROM, and Sega ST-V BIOS files.
/// Strictly isolates V-Saturn BIOS (vsaturn_bios.bin + aliases vsaturn.bin, mpr-17940.bin, jvc_vsaturn.bin)
/// from standard Sega Saturn BIOS files (sega_101.bin / mpr-17933.bin) so they never cross-contaminate.
/// </summary>
public static class BiosService
{
    public const long StandardBiosBytes = 512L * 1024L;
    public const string VSaturnCanonicalFile = "vsaturn_bios.bin";
    public static readonly string[] VSaturnAliases = ["vsaturn.bin", "mpr-17940.bin", "jvc_vsaturn.bin"];

    private static readonly HashSet<string> s_knownJpMd5 = new(StringComparer.OrdinalIgnoreCase)
    {
        "85ec9ca47d8f6807718151cbcca8b964", // sega_101.bin (JP v1.01)
        "af5828fdff51384f99b3c4926be27762", // sega_100.bin (JP v1.00)
    };

    private static readonly HashSet<string> s_knownUsEuMd5 = new(StringComparer.OrdinalIgnoreCase)
    {
        "3240872c70984b6cbfda1586cab68dbe", // mpr-17933.bin (US/EU v1.01a)
        "f273555d7d91e8a5a6bfd9bcf066331c", // mpr-17933 alternate
    };

    private static readonly HashSet<string> s_knownVSaturnMd5 = new(StringComparer.OrdinalIgnoreCase)
    {
        "69889d764e6f0c9451b1b6aa548779a0", // Victor V-Saturn BIOS v1.01 (RG-JX1/RG-JX2)
        "0f2a0f22a0335567b7f23269c0cc1402", // Victor V-Saturn v1.00
    };

    public static unsafe IReadOnlyList<SaturnBiosEntry> InspectAll(string biosDir)
    {
        var list = new List<SaturnBiosEntry>(7);
        StormSaturnBiosStatus native = default;
        bool hasNative = false;
        if (NativeSaturnInterop.IsAvailable && !string.IsNullOrWhiteSpace(biosDir))
        {
            try
            {
                NativeSaturnInterop.storm_saturn_inspect_bios(biosDir, &native);
                hasNative = true;
            }
            catch
            {
            }
        }

        // 1. Standard Sega Saturn JP BIOS
        list.Add(InspectSingle(
            biosDir,
            key: "jp",
            canonical: "sega_101.bin",
            displayName: "sega_101.bin",
            role: "Japan Saturn BIOS (512 KB)",
            expectedBytes: StandardBiosBytes,
            aliases: ["sega_100.bin"],
            knownMd5s: s_knownJpMd5,
            nativeExists: hasNative ? native.has_jp_bios != 0 : null,
            nativeMd5Valid: hasNative ? native.jp_md5_valid != 0 : null,
            nativeMd5: hasNative ? native.GetJpMd5() : string.Empty));

        // 2. Standard Sega Saturn US/EU BIOS
        list.Add(InspectSingle(
            biosDir,
            key: "useu",
            canonical: "mpr-17933.bin",
            displayName: "mpr-17933.bin",
            role: "USA / Europe Saturn BIOS (512 KB)",
            expectedBytes: StandardBiosBytes,
            aliases: ["sega_100a.bin"],
            knownMd5s: s_knownUsEuMd5,
            nativeExists: hasNative ? native.has_us_eu_bios != 0 : null,
            nativeMd5Valid: hasNative ? native.us_eu_md5_valid != 0 : null,
            nativeMd5: hasNative ? native.GetUsEuMd5() : string.Empty));

        // 3. Dedicated JVC Victor V-Saturn BIOS (strictly isolated from sega_101.bin and mpr-17933.bin!)
        list.Add(InspectSingle(
            biosDir,
            key: "vsaturn",
            canonical: VSaturnCanonicalFile,
            displayName: "vsaturn_bios.bin",
            role: "JVC Victor V-Saturn BIOS (512 KB)",
            expectedBytes: StandardBiosBytes,
            aliases: VSaturnAliases,
            knownMd5s: s_knownVSaturnMd5,
            nativeExists: null,
            nativeMd5Valid: null,
            nativeMd5: string.Empty));

        // 4. Generic Saturn BIOS
        list.Add(InspectSingle(
            biosDir,
            key: "generic",
            canonical: "saturn_bios.bin",
            displayName: "saturn_bios.bin",
            role: "Generic Region-Free BIOS (512 KB)",
            expectedBytes: StandardBiosBytes,
            aliases: [],
            knownMd5s: null,
            nativeExists: hasNative ? native.has_generic_bios != 0 : null,
            nativeMd5Valid: hasNative ? native.has_generic_bios != 0 : null,
            nativeMd5: hasNative ? native.GetGenericMd5() : string.Empty));

        // 5. KOF 95 ROM Cartridge
        list.Add(InspectSingle(
            biosDir,
            key: "kof95",
            canonical: "mpr-18811-mx.ic1",
            displayName: "mpr-18811-mx.ic1",
            role: "King of Fighters '95 ROM Cart",
            expectedBytes: 0,
            aliases: [],
            knownMd5s: null,
            nativeExists: hasNative ? native.has_kof95_rom != 0 : null,
            nativeMd5Valid: hasNative ? native.has_kof95_rom != 0 : null,
            nativeMd5: string.Empty));

        // 6. Ultraman ROM Cartridge
        list.Add(InspectSingle(
            biosDir,
            key: "ultraman",
            canonical: "mpr-19367-mx.ic1",
            displayName: "mpr-19367-mx.ic1",
            role: "Ultraman Hikari no Kyojin ROM Cart",
            expectedBytes: 0,
            aliases: [],
            knownMd5s: null,
            nativeExists: hasNative ? native.has_ultraman_rom != 0 : null,
            nativeMd5Valid: hasNative ? native.has_ultraman_rom != 0 : null,
            nativeMd5: string.Empty));

        // 7. Sega ST-V Arcade BIOS
        list.Add(InspectSingle(
            biosDir,
            key: "stv",
            canonical: "stvbios.zip",
            displayName: "stvbios.zip",
            role: "Sega ST-V Titan Arcade BIOS",
            expectedBytes: 0,
            aliases: ["stvbios.bin"],
            knownMd5s: null,
            nativeExists: hasNative ? native.has_stv_bios != 0 : null,
            nativeMd5Valid: hasNative ? native.has_stv_bios != 0 : null,
            nativeMd5: string.Empty));

        return list;
    }

    public static void EnsureBundledBiosExtracted(string biosDir)
    {
        if (string.IsNullOrWhiteSpace(biosDir)) return;
        try
        {
            Directory.CreateDirectory(biosDir);
            string[] candidateDirs =
            [
                Path.Combine(AppContext.BaseDirectory, "bios"),
                @"F:\STORM SATURN\windows\assets\bios",
            ];
            string? srcDir = candidateDirs.FirstOrDefault(Directory.Exists);
            if (srcDir != null)
            {
                string[] bundled = ["saturn_bios.bin", "sega_101.bin", "mpr-17933.bin", "hisaturn.bin", "vsaturn.bin", "stvbios.zip"];
                foreach (string fileName in bundled)
                {
                    string src = Path.Combine(srcDir, fileName);
                    string dst = Path.Combine(biosDir, fileName);
                    if (File.Exists(src) && (!File.Exists(dst) || SafeFileLength(dst) == 0))
                    {
                        File.Copy(src, dst, overwrite: true);
                    }
                }
            }

            string vsaturnAlias = Path.Combine(biosDir, "vsaturn.bin");
            string vsaturnCanonical = Path.Combine(biosDir, VSaturnCanonicalFile);
            if (File.Exists(vsaturnAlias) && (!File.Exists(vsaturnCanonical) || SafeFileLength(vsaturnCanonical) == 0))
            {
                File.Copy(vsaturnAlias, vsaturnCanonical, overwrite: true);
            }

            SyncIsolatedGroup(biosDir, VSaturnCanonicalFile, VSaturnAliases, StandardBiosBytes);
        }
        catch
        {
        }
    }

    public static void SyncAllAliases(string biosDir)
    {
        if (string.IsNullOrWhiteSpace(biosDir)) return;
        Directory.CreateDirectory(biosDir);

        if (NativeSaturnInterop.IsAvailable)
        {
            try
            {
                NativeSaturnInterop.storm_saturn_sync_bios_aliases(biosDir);
            }
            catch
            {
            }
        }

        // Sync ONLY within the isolated V-Saturn BIOS group (never copy sega_101.bin or mpr-17933.bin!)
        SyncIsolatedGroup(biosDir, VSaturnCanonicalFile, VSaturnAliases, StandardBiosBytes);
    }

    public static bool ImportBiosFile(string sourcePath, string biosDir)
    {
        if (string.IsNullOrWhiteSpace(sourcePath) || !File.Exists(sourcePath) || string.IsNullOrWhiteSpace(biosDir))
        {
            return false;
        }

        Directory.CreateDirectory(biosDir);
        string fileName = Path.GetFileName(sourcePath);
        string destPath = Path.Combine(biosDir, fileName);

        if (!string.Equals(Path.GetFullPath(sourcePath), Path.GetFullPath(destPath), StringComparison.OrdinalIgnoreCase))
        {
            File.Copy(sourcePath, destPath, overwrite: true);
        }

        // If user imported a V-Saturn alias, also ensure canonical vsaturn_bios.bin exists without touching sega_101/mpr-17933
        if (VSaturnAliases.Contains(fileName, StringComparer.OrdinalIgnoreCase))
        {
            string canonicalPath = Path.Combine(biosDir, VSaturnCanonicalFile);
            if (!File.Exists(canonicalPath))
            {
                File.Copy(destPath, canonicalPath, overwrite: false);
            }
        }

        SyncAllAliases(biosDir);
        return true;
    }

    public static bool HasVSaturnBios(string biosDir)
    {
        if (string.IsNullOrWhiteSpace(biosDir) || !Directory.Exists(biosDir)) return false;
        if (IsValidBiosFile(Path.Combine(biosDir, VSaturnCanonicalFile), StandardBiosBytes)) return true;
        foreach (string alias in VSaturnAliases)
        {
            if (IsValidBiosFile(Path.Combine(biosDir, alias), StandardBiosBytes)) return true;
        }
        return false;
    }

    private static void SyncIsolatedGroup(string biosDir, string canonical, string[] aliases, long minBytes)
    {
        try
        {
            string canonicalPath = Path.Combine(biosDir, canonical);
            string? sourcePath = IsValidBiosFile(canonicalPath, minBytes) ? canonicalPath : null;
            if (sourcePath == null)
            {
                foreach (string alias in aliases)
                {
                    string candidate = Path.Combine(biosDir, alias);
                    if (IsValidBiosFile(candidate, minBytes))
                    {
                        sourcePath = candidate;
                        break;
                    }
                }
            }

            if (sourcePath == null) return;

            if (!IsValidBiosFile(canonicalPath, minBytes))
            {
                File.Copy(sourcePath, canonicalPath, overwrite: true);
            }

            foreach (string alias in aliases)
            {
                string target = Path.Combine(biosDir, alias);
                if (!File.Exists(target))
                {
                    File.Copy(canonicalPath, target, overwrite: false);
                }
            }
        }
        catch
        {
        }
    }

    private static SaturnBiosEntry InspectSingle(
        string biosDir,
        string key,
        string canonical,
        string displayName,
        string role,
        long expectedBytes,
        string[] aliases,
        HashSet<string>? knownMd5s,
        bool? nativeExists,
        bool? nativeMd5Valid,
        string nativeMd5)
    {
        string resolved = string.Empty;
        bool exists = false;
        long len = 0;

        if (!string.IsNullOrWhiteSpace(biosDir) && Directory.Exists(biosDir))
        {
            string primary = Path.Combine(biosDir, canonical);
            if (File.Exists(primary))
            {
                resolved = primary;
                exists = true;
                len = SafeFileLength(primary);
            }
            else
            {
                foreach (string alias in aliases)
                {
                    string cand = Path.Combine(biosDir, alias);
                    if (File.Exists(cand))
                    {
                        resolved = cand;
                        exists = true;
                        len = SafeFileLength(cand);
                        break;
                    }
                }
            }
        }

        if (!exists && nativeExists == true)
        {
            exists = true;
        }

        bool sizeValid = !exists
            ? false
            : expectedBytes <= 0 || len == 0 || len == expectedBytes;

        string md5 = !string.IsNullOrWhiteSpace(nativeMd5)
            ? nativeMd5
            : (!string.IsNullOrWhiteSpace(resolved) ? ComputeMd5Lower(resolved) : string.Empty);

        bool md5Valid;
        if (!exists)
        {
            md5Valid = false;
        }
        else if (nativeMd5Valid.HasValue)
        {
            md5Valid = nativeMd5Valid.Value && sizeValid;
        }
        else if (knownMd5s != null && knownMd5s.Count > 0 && !string.IsNullOrWhiteSpace(md5))
        {
            md5Valid = sizeValid && knownMd5s.Contains(md5);
        }
        else
        {
            md5Valid = sizeValid;
        }

        return new SaturnBiosEntry(
            key,
            canonical,
            displayName,
            role,
            expectedBytes,
            aliases,
            exists,
            sizeValid,
            md5Valid,
            md5,
            resolved);
    }

    private static bool IsValidBiosFile(string path, long minBytes)
        => File.Exists(path) && SafeFileLength(path) >= minBytes;

    private static long SafeFileLength(string path)
    {
        try { return new FileInfo(path).Length; }
        catch { return 0; }
    }

    public static string ComputeMd5Lower(string filePath)
    {
        try
        {
            if (!File.Exists(filePath)) return string.Empty;
            using var fs = File.OpenRead(filePath);
            return Convert.ToHexStringLower(MD5.HashData(fs));
        }
        catch
        {
            return string.Empty;
        }
    }
}
