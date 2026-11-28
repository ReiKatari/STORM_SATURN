// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Text;
using System.Text.Json;
using StormSaturn.Core.Configuration;
using StormSaturn.Core.Native;
using StormSaturn.Core.Paths;

namespace StormSaturn.Core.Subsystems;

public sealed record SaturnMemSearchHit(uint Address, uint Value);

/// <summary>
/// Manages Action Replay / GameShark cheats and live RAM Cheat Finder across Saturn Work RAM High/Low & Backup RAM.
/// </summary>
public sealed unsafe class SaturnCheatService
{
    private readonly List<SaturnCheatEntry> _entries = [];
    private string _activeGameKey = string.Empty;

    public IReadOnlyList<SaturnCheatEntry> Entries => _entries;

    public void LoadCheatsForGame(string gameKey)
    {
        _activeGameKey = gameKey ?? string.Empty;
        _entries.Clear();
        if (string.IsNullOrWhiteSpace(_activeGameKey)) return;

        string path = SaturnPaths.GetCheatsFilePath(_activeGameKey);
        if (!File.Exists(path)) return;
        try
        {
            string json = File.ReadAllText(path, Encoding.UTF8);
            var loaded = JsonSerializer.Deserialize(json, SaturnJsonContext.Default.ListSaturnCheatEntry);
            if (loaded != null) _entries.AddRange(loaded);
        }
        catch { }
    }

    public void SaveCheats()
    {
        if (string.IsNullOrWhiteSpace(_activeGameKey)) return;
        try
        {
            SaturnPaths.EnsureDirectories();
            string path = SaturnPaths.GetCheatsFilePath(_activeGameKey);
            File.WriteAllText(path, JsonSerializer.Serialize(_entries, SaturnJsonContext.Default.ListSaturnCheatEntry), Encoding.UTF8);
        }
        catch { }
    }

    public void AddOrUpdateCheat(string name, string code, bool enabled)
    {
        if (string.IsNullOrWhiteSpace(code)) return;
        _entries.Add(new SaturnCheatEntry { Name = name.Trim(), Code = code.Trim(), Enabled = enabled });
        SaveCheats();
    }

    public void RemoveCheat(int index)
    {
        if (index >= 0 && index < _entries.Count)
        {
            _entries.RemoveAt(index);
            SaveCheats();
        }
    }

    public void ApplyToNative(nint ctx, bool cheatsAllowed)
    {
        if (ctx == nint.Zero || !NativeSaturnInterop.IsAvailable) return;
        NativeSaturnInterop.storm_saturn_cheats_clear(ctx);
        if (!cheatsAllowed) return;
        foreach (var c in _entries)
        {
            if (c.Enabled && !string.IsNullOrWhiteSpace(c.Code))
            {
                NativeSaturnInterop.storm_saturn_cheat_add(ctx, c.Name, c.Code, 1);
            }
        }
    }

    public int ResetMemorySearch(nint ctx, SaturnMemoryRegion region, int valueSizeBytes, bool hardcoreMode)
    {
        if (hardcoreMode || ctx == nint.Zero || !NativeSaturnInterop.IsAvailable) return -1;
        return NativeSaturnInterop.storm_saturn_mem_search_reset(ctx, (int)region, Math.Clamp(valueSizeBytes, 1, 4));
    }

    public int FilterMemorySearch(nint ctx, SaturnSearchCmp cmp, uint targetValue, bool hardcoreMode)
    {
        if (hardcoreMode || ctx == nint.Zero || !NativeSaturnInterop.IsAvailable) return -1;
        return NativeSaturnInterop.storm_saturn_mem_search_filter(ctx, (int)cmp, targetValue);
    }

    public IReadOnlyList<SaturnMemSearchHit> GetSearchResults(nint ctx, int maxCount = 128)
    {
        if (ctx == nint.Zero || !NativeSaturnInterop.IsAvailable || maxCount <= 0) return [];
        uint[] addrs = new uint[maxCount];
        uint[] vals = new uint[maxCount];
        int count;
        fixed (uint* pa = addrs)
        fixed (uint* pv = vals)
        {
            count = NativeSaturnInterop.storm_saturn_mem_search_get_results(ctx, pa, pv, maxCount);
        }
        if (count <= 0) return [];
        var list = new List<SaturnMemSearchHit>(count);
        for (int i = 0; i < count && i < maxCount; i++)
        {
            list.Add(new SaturnMemSearchHit(addrs[i], vals[i]));
        }
        return list;
    }

    public bool WriteMemoryValue(nint ctx, SaturnMemoryRegion region, uint addr, uint val, int sizeBytes, bool hardcoreMode)
    {
        if (hardcoreMode || ctx == nint.Zero || !NativeSaturnInterop.IsAvailable) return false;
        byte[] buf = BitConverter.GetBytes(val);
        fixed (byte* p = buf)
        {
            return NativeSaturnInterop.storm_saturn_write_memory(ctx, (int)region, addr, p, (nuint)Math.Clamp(sizeBytes, 1, 4)) == 0;
        }
    }
}
