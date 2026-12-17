// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Media.Imaging;
using Avalonia.Platform;

namespace StormSaturn.UI.Common;

public static class StormDropdownIcons
{
    private static readonly Dictionary<string, Bitmap?> Cache = new(StringComparer.OrdinalIgnoreCase);

    public static Bitmap? Load(string fileName)
    {
        if (Cache.TryGetValue(fileName, out var cached)) return cached;
        try
        {
            var uri = new Uri($"avares://StormSaturn.UI/Assets/Icons/Dropdowns/{fileName}");
            if (AssetLoader.Exists(uri))
            {
                using var stream = AssetLoader.Open(uri);
                var bmp = new Bitmap(stream);
                Cache[fileName] = bmp;
                return bmp;
            }
        }
        catch { }
        Cache[fileName] = null;
        return null;
    }

    public static string GetRegionIconFile(string? regionCode)
    {
        string norm = (regionCode ?? string.Empty).Trim().ToUpperInvariant();
        return norm switch
        {
            "" or "ALL" => "ic_reg_all.png",
            "USA" or "US" => "ic_reg_usa.png",
            "EUR" or "EU" => "ic_reg_eur.png",
            "JPN" or "JP" => "ic_reg_jpn.png",
            "WW" or "WORLD" => "ic_reg_ww.png",
            "BRA" or "BR" or "BRAZIL" => "ic_reg_bra.png",
            "KOR" or "KR" or "KOREA" => "ic_reg_kor.png",
            _ => "ic_reg_ww.png"
        };
    }

    public static string GetSourceIconFile(string? sourceKey)
    {
        string norm = (sourceKey ?? string.Empty).Trim();
        if (string.IsNullOrEmpty(norm) || norm.Equals("ALL", StringComparison.OrdinalIgnoreCase))
            return "ic_src_all.png";
        if (norm.Equals("STORM TEAM", StringComparison.OrdinalIgnoreCase) ||
            norm.Equals("STORM_TEAM", StringComparison.OrdinalIgnoreCase))
            return "ic_src_storm_team.png";
        if (norm.Equals("TRANSLATIONS", StringComparison.OrdinalIgnoreCase))
            return "ic_cat_translations.png";
        if (norm.Equals("INSTALLED", StringComparison.OrdinalIgnoreCase))
            return "ic_src_installed.png";
        return "ic_src_other_team.png";
    }

    public static Control BuildRow(string iconFile, string label, double iconSize = 18)
    {
        var sp = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            Spacing = 8,
            VerticalAlignment = VerticalAlignment.Center
        };
        var bmp = Load(iconFile);
        if (bmp != null)
        {
            sp.Children.Add(new Image
            {
                Source = bmp,
                Width = iconSize,
                Height = iconSize,
                Stretch = Stretch.Uniform,
                VerticalAlignment = VerticalAlignment.Center
            });
        }
        sp.Children.Add(new TextBlock
        {
            Text = label,
            FontSize = 11.5,
            FontWeight = FontWeight.SemiBold,
            VerticalAlignment = VerticalAlignment.Center,
            TextTrimming = TextTrimming.CharacterEllipsis
        });
        return sp;
    }
}
