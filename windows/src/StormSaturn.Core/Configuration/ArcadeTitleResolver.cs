using System;
using System.Collections.Generic;
using System.IO;

namespace StormSaturn.Core.Configuration;

public static class ArcadeTitleResolver
{
    private static readonly Dictionary<string, string> s_titles = new(StringComparer.OrdinalIgnoreCase)
    {
        ["astrass"] = "Astra Superstars",
        ["bakubaku"] = "Baku Baku Animal",
        ["batmanfr"] = "Batman Forever: The Arcade Game",
        ["colmns97"] = "Columns '97",
        ["cotton2"] = "Cotton 2: Magical Night Dreams",
        ["cottonbm"] = "Cotton Boomerang",
        ["critcrsh"] = "Critter Crusher",
        ["danchih"] = "Danchi de Hanafuda",
        ["danchiq"] = "Danchi de Quiz",
        ["decathlt"] = "Decathlete",
        ["diehard"] = "Die Hard Arcade",
        ["dnmtdeka"] = "Die Hard Arcade",
        ["ejihon"] = "Ejihon Tantei Jimusho",
        ["elandore"] = "Elan Doree: Legend of Dragoon",
        ["elvis"] = "Elvis",
        ["ffreveng"] = "Final Fight Revenge",
        ["fhboxers"] = "Funky Head Boxers",
        ["findlove"] = "Find Love",
        ["gaxeduel"] = "Golden Axe: The Duel",
        ["grdforce"] = "Guardian Force",
        ["groovef"] = "Power Instinct 3: Groove on Fight",
        ["hanagumi"] = "Sakura Wars Columns",
        ["kiwames"] = "Pro Mahjong Kiwame S",
        ["magzun"] = "Magical Zunou Power",
        ["maruchan"] = "Maru-Chan de Goo!",
        ["marukodq"] = "Chibi Maruko-chan Deluxe Quiz",
        ["mausuke"] = "Mausuke no Ojama the World",
        ["microman"] = "Microman",
        ["mieiko"] = "Miekou",
        ["moffice"] = "Mahjong Office",
        ["myfairld"] = "Virtual Mahjong 2: My Fair Lady",
        ["nameclb3"] = "Print Club 2",
        ["ochan"] = "Ochan",
        ["othellos"] = "Othello Shiyouyo",
        ["packy"] = "Packy",
        ["pblbch"] = "Pebble Beach: The Great Shot",
        ["pblbeach"] = "Pebble Beach: The Great Shot",
        ["pclub2"] = "Print Club 2",
        ["prclb2"] = "Print Club 2",
        ["proshaka"] = "Pro Shakti",
        ["puyosun"] = "Puyo Puyo Sun",
        ["puyosunj"] = "Puyo Puyo Sun",
        ["rsgun"] = "Radiant Silvergun",
        ["rsgunj"] = "Radiant Silvergun",
        ["sandor"] = "Treasure Hunt",
        ["sanjeon"] = "Sando-R",
        ["sassisu"] = "Taisen Tanto-R Sasissu!",
        ["seabass"] = "Sea Bass Fishing",
        ["sfish2"] = "Sport Fishing 2",
        ["shanhigw"] = "Shanghai: The Great Wall",
        ["shienryu"] = "Shienryu",
        ["smleague"] = "Super Major League",
        ["sokyugrt"] = "Terra Diver",
        ["soukyug"] = "Terra Diver",
        ["sportfsh"] = "Sport Fishing 2",
        ["sss"] = "Steep Slope Sliders",
        ["stress"] = "Stress Busters",
        ["suikoenb"] = "Outlaws of the Lost Dynasty",
        ["suikoenbu"] = "Outlaws of the Lost Dynasty",
        ["techbowl"] = "Tecmo World Cup '98",
        ["thunt"] = "Treasure Hunt",
        ["twcup98"] = "Tecmo World Cup '98",
        ["twsoc98"] = "Tecmo World Cup '98",
        ["vfkids"] = "Virtua Fighter Kids",
        ["vfkidsj"] = "Virtua Fighter Kids",
        ["vfkidsu"] = "Virtua Fighter Kids",
        ["vfremix"] = "Virtua Fighter Remix",
        ["vfremixj"] = "Virtua Fighter Remix",
        ["vfremixu"] = "Virtua Fighter Remix",
        ["vmahjong"] = "Virtual Mahjong",
        ["vs2"] = "Virtua Striker 2",
        ["winterht"] = "Winter Heat",
        ["znpwfv"] = "All Japan Pro Wrestling Featuring Virtua",
    };

    public static string? ResolveOrNull(string? fileNameOrStem)
    {
        if (string.IsNullOrWhiteSpace(fileNameOrStem)) return null;
        string stem = Path.GetFileNameWithoutExtension(fileNameOrStem).Trim();
        if (stem.Length == 0) return null;
        if (s_titles.TryGetValue(stem, out string? exact)) return exact;
        int cut = stem.IndexOfAny(['(', '[']);
        if (cut > 0)
        {
            string baseStem = stem[..cut].Trim();
            if (baseStem.Length > 0 && s_titles.TryGetValue(baseStem, out string? mapped)) return mapped;
        }
        return null;
    }
}
