// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.IO.Compression;
using System.Text;
using StormSaturn.Core.Native;
using StormSaturn.Core.Paths;

namespace StormSaturn.Core.Subsystems;

public sealed record SaturnSaveSlotInfo(
    int SlotIndex,
    bool Exists,
    bool HasUndoBackup,
    DateTime? TimestampUtc,
    long SizeBytes,
    string StatePath,
    string ThumbnailPath
);

/// <summary>
/// Manages 11 save state slots (Slot 0 Quick + Slots 1..10), PNG thumbnails, and undo backups.
/// </summary>
public sealed class SaveStateService
{
    public const int TotalSlots = 11; // 0 = Quick Save, 1..10 = Visual Slots

    public IReadOnlyList<SaturnSaveSlotInfo> ListSlots(string gameKey)
    {
        var list = new List<SaturnSaveSlotInfo>(TotalSlots);
        if (string.IsNullOrWhiteSpace(gameKey))
        {
            for (int i = 0; i < TotalSlots; i++)
            {
                list.Add(new SaturnSaveSlotInfo(i, false, false, null, 0, string.Empty, string.Empty));
            }
            return list;
        }

        for (int i = 0; i < TotalSlots; i++)
        {
            string statePath = SaturnPaths.GetSaveStateFilePath(gameKey, i);
            string bakPath = SaturnPaths.GetSaveStateBackupPath(gameKey, i);
            string thumbPath = SaturnPaths.GetSaveStateThumbnailPath(gameKey, i);
            bool exists = File.Exists(statePath);
            DateTime? ts = exists ? File.GetLastWriteTimeUtc(statePath) : null;
            long size = exists ? new FileInfo(statePath).Length : 0;
            list.Add(new SaturnSaveSlotInfo(i, exists, File.Exists(bakPath), ts, size, statePath, File.Exists(thumbPath) ? thumbPath : string.Empty));
        }
        return list;
    }

    public bool SaveSlot(nint ctx, string gameKey, int slot, bool hardcoreMode, ReadOnlySpan<byte> frameBgra, int width, int height)
    {
        if (ctx == nint.Zero || slot < 0 || slot >= TotalSlots || string.IsNullOrWhiteSpace(gameKey))
            return false;

        SaturnPaths.EnsureDirectories();
        string path = SaturnPaths.GetSaveStateFilePath(gameKey, slot);
        string bakPath = SaturnPaths.GetSaveStateBackupPath(gameKey, slot);

        // Preserve undo backup before overwriting existing slot
        if (File.Exists(path))
        {
            try { File.Copy(path, bakPath, overwrite: true); } catch { }
        }

        bool ok = NativeSaturnInterop.storm_saturn_save_state_file(ctx, path) == 0;
        if (!ok) return false;

        if (!hardcoreMode)
        {
            byte[] raProg = NativeSaturnInterop.SerializeRaProgress(ctx);
            if (raProg.Length > 0)
            {
                try { File.WriteAllBytes(path + ".raprog", raProg); } catch { }
            }
        }

        if (width > 0 && height > 0 && frameBgra.Length >= width * height * 4)
        {
            try
            {
                WriteBgraPng(SaturnPaths.GetSaveStateThumbnailPath(gameKey, slot), frameBgra, width, height);
            }
            catch
            {
            }
        }
        return true;
    }

    public bool LoadSlot(nint ctx, string gameKey, int slot, bool hardcoreMode)
    {
        if (hardcoreMode || ctx == nint.Zero || slot < 0 || slot >= TotalSlots || string.IsNullOrWhiteSpace(gameKey))
            return false;

        string path = SaturnPaths.GetSaveStateFilePath(gameKey, slot);
        if (!File.Exists(path)) return false;

        // Save undo pre-load snapshot so user can undo accidental QuickLoad
        string preLoadUndo = SaturnPaths.GetSaveStateBackupPath(gameKey, 0);
        try { NativeSaturnInterop.storm_saturn_save_state_file(ctx, preLoadUndo); } catch { }

        bool ok = NativeSaturnInterop.storm_saturn_load_state_file(ctx, path) == 0;
        if (ok)
        {
            string progPath = path + ".raprog";
            if (File.Exists(progPath))
            {
                try
                {
                    byte[] progBytes = File.ReadAllBytes(progPath);
                    NativeSaturnInterop.DeserializeRaProgress(ctx, progBytes);
                }
                catch
                {
                }
            }
        }
        return ok;
    }

    public bool UndoLastLoadOrOverwrite(nint ctx, string gameKey, int slot, bool hardcoreMode)
    {
        if (hardcoreMode || ctx == nint.Zero || slot < 0 || slot >= TotalSlots || string.IsNullOrWhiteSpace(gameKey))
            return false;

        string bakPath = SaturnPaths.GetSaveStateBackupPath(gameKey, slot);
        if (!File.Exists(bakPath)) return false;
        return NativeSaturnInterop.storm_saturn_load_state_file(ctx, bakPath) == 0;
    }

    public bool DeleteSlot(string gameKey, int slot)
    {
        if (slot < 0 || slot >= TotalSlots || string.IsNullOrWhiteSpace(gameKey)) return false;
        bool removed = false;
        foreach (string p in new[]
        {
            SaturnPaths.GetSaveStateFilePath(gameKey, slot),
            SaturnPaths.GetSaveStateBackupPath(gameKey, slot),
            SaturnPaths.GetSaveStateThumbnailPath(gameKey, slot),
            SaturnPaths.GetSaveStateFilePath(gameKey, slot) + ".raprog"
        })
        {
            if (File.Exists(p))
            {
                try { File.Delete(p); removed = true; } catch { }
            }
        }
        return removed;
    }

    public static void WriteBgraPng(string path, ReadOnlySpan<byte> bgra, int width, int height)
    {
        if (width <= 0 || height <= 0 || bgra.Length < width * height * 4) return;
        using var fs = File.Create(path);
        fs.Write([0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A]);

        Span<byte> ihdr = stackalloc byte[13];
        WriteBigEndianU32(ihdr[..4], (uint)width);
        WriteBigEndianU32(ihdr.Slice(4, 4), (uint)height);
        ihdr[8] = 8;
        ihdr[9] = 6; // RGBA
        ihdr[10] = 0;
        ihdr[11] = 0;
        ihdr[12] = 0;
        WritePngChunk(fs, "IHDR"u8, ihdr);

        using var zlibMs = new MemoryStream();
        zlibMs.WriteByte(0x78);
        zlibMs.WriteByte(0x9C);
        byte[] raw = new byte[(width * 4 + 1) * height];
        for (int y = 0; y < height; y++)
        {
            int dstRow = y * (width * 4 + 1);
            raw[dstRow] = 0;
            int srcRow = y * width * 4;
            for (int x = 0; x < width; x++)
            {
                int s = srcRow + x * 4;
                int d = dstRow + 1 + x * 4;
                raw[d] = bgra[s + 2];
                raw[d + 1] = bgra[s + 1];
                raw[d + 2] = bgra[s];
                raw[d + 3] = 255;
            }
        }
        using (var ds = new DeflateStream(zlibMs, CompressionLevel.Fastest, leaveOpen: true))
        {
            ds.Write(raw, 0, raw.Length);
        }
        uint adler = ComputeAdler32(raw);
        Span<byte> adlerBytes = stackalloc byte[4];
        WriteBigEndianU32(adlerBytes, adler);
        zlibMs.Write(adlerBytes);
        WritePngChunk(fs, "IDAT"u8, zlibMs.ToArray());
        WritePngChunk(fs, "IEND"u8, []);
    }

    private static void WritePngChunk(Stream s, ReadOnlySpan<byte> type, ReadOnlySpan<byte> data)
    {
        Span<byte> lenBytes = stackalloc byte[4];
        WriteBigEndianU32(lenBytes, (uint)data.Length);
        s.Write(lenBytes);
        s.Write(type);
        if (!data.IsEmpty) s.Write(data);

        uint crc = 0xFFFFFFFFu;
        crc = UpdateCrc32(crc, type);
        crc = UpdateCrc32(crc, data);
        crc ^= 0xFFFFFFFFu;
        Span<byte> crcBytes = stackalloc byte[4];
        WriteBigEndianU32(crcBytes, crc);
        s.Write(crcBytes);
    }

    private static uint UpdateCrc32(uint crc, ReadOnlySpan<byte> data)
    {
        foreach (byte b in data)
        {
            crc ^= b;
            for (int k = 0; k < 8; k++)
            {
                crc = (crc & 1) != 0 ? (crc >> 1) ^ 0xEDB88320u : (crc >> 1);
            }
        }
        return crc;
    }

    private static uint ComputeAdler32(ReadOnlySpan<byte> data)
    {
        uint a = 1, b = 0;
        foreach (byte v in data)
        {
            a = (a + v) % 65521;
            b = (b + a) % 65521;
        }
        return (b << 16) | a;
    }

    private static void WriteBigEndianU32(Span<byte> dst, uint v)
    {
        dst[0] = (byte)(v >> 24);
        dst[1] = (byte)(v >> 16);
        dst[2] = (byte)(v >> 8);
        dst[3] = (byte)v;
    }
}
