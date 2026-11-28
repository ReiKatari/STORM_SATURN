// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia.Media.Imaging;

namespace StormSaturn.UI.Common;

public static class BitmapHelper
{
    public static Bitmap? TryLoadBitmap(string? path, int decodeWidth = 360)
    {
        if (string.IsNullOrWhiteSpace(path) || !File.Exists(path)) return null;
        try
        {
            using var fs = File.OpenRead(path);
            return decodeWidth > 0 ? Bitmap.DecodeToWidth(fs, decodeWidth) : new Bitmap(fs);
        }
        catch
        {
            return null;
        }
    }
}
