package com.stormsaturn.emulator.ui.romlist.composables

import java.util.Locale

object ArcadeTitleResolver {
    private val SHORTNAME_TO_TITLE: Map<String, String> = mapOf(
        "astrass" to "Astra Superstars",
        "bakubaku" to "Baku Baku Animal",
        "batmanfr" to "Batman Forever: The Arcade Game",
        "colmns97" to "Columns '97",
        "cotton2" to "Cotton 2: Magical Night Dreams",
        "cottonbm" to "Cotton Boomerang",
        "critcrsh" to "Critter Crusher",
        "danchih" to "Danchi de Hanafuda",
        "danchiq" to "Danchi de Quiz",
        "decathlt" to "Decathlete",
        "diehard" to "Die Hard Arcade",
        "dnmtdeka" to "Die Hard Arcade",
        "ejihon" to "Ejihon Tantei Jimusho",
        "elandore" to "Elan Doree: Legend of Dragoon",
        "elvis" to "Elvis",
        "ffreveng" to "Final Fight Revenge",
        "fhboxers" to "Funky Head Boxers",
        "findlove" to "Find Love",
        "gaxeduel" to "Golden Axe: The Duel",
        "grdforce" to "Guardian Force",
        "groovef" to "Power Instinct 3: Groove on Fight",
        "hanagumi" to "Sakura Wars Columns",
        "kiwames" to "Pro Mahjong Kiwame S",
        "magzun" to "Magical Zunou Power",
        "maruchan" to "Maru-Chan de Goo!",
        "marukodq" to "Chibi Maruko-chan Deluxe Quiz",
        "mausuke" to "Mausuke no Ojama the World",
        "microman" to "Microman",
        "mieiko" to "Miekou",
        "moffice" to "Mahjong Office",
        "myfairld" to "Virtual Mahjong 2: My Fair Lady",
        "nameclb3" to "Print Club 2",
        "ochan" to "Ochan",
        "othellos" to "Othello Shiyouyo",
        "packy" to "Packy",
        "pblbch" to "Pebble Beach: The Great Shot",
        "pblbeach" to "Pebble Beach: The Great Shot",
        "pclub2" to "Print Club 2",
        "prclb2" to "Print Club 2",
        "proshaka" to "Pro Shakti",
        "puyosun" to "Puyo Puyo Sun",
        "puyosunj" to "Puyo Puyo Sun",
        "rsgun" to "Radiant Silvergun",
        "rsgunj" to "Radiant Silvergun",
        "sandor" to "Treasure Hunt",
        "sanjeon" to "Sando-R",
        "sassisu" to "Taisen Tanto-R Sasissu!",
        "seabass" to "Sea Bass Fishing",
        "sfish2" to "Sport Fishing 2",
        "shanhigw" to "Shanghai: The Great Wall",
        "shienryu" to "Shienryu",
        "smleague" to "Super Major League",
        "sokyugrt" to "Terra Diver",
        "soukyug" to "Terra Diver",
        "sportfsh" to "Sport Fishing 2",
        "sss" to "Steep Slope Sliders",
        "stress" to "Stress Busters",
        "suikoenb" to "Outlaws of the Lost Dynasty",
        "suikoenbu" to "Outlaws of the Lost Dynasty",
        "techbowl" to "Tecmo World Cup '98",
        "thunt" to "Treasure Hunt",
        "twcup98" to "Tecmo World Cup '98",
        "twsoc98" to "Tecmo World Cup '98",
        "vfkids" to "Virtua Fighter Kids",
        "vfkidsj" to "Virtua Fighter Kids",
        "vfkidsu" to "Virtua Fighter Kids",
        "vfremix" to "Virtua Fighter Remix",
        "vfremixj" to "Virtua Fighter Remix",
        "vfremixu" to "Virtua Fighter Remix",
        "vmahjong" to "Virtual Mahjong",
        "vs2" to "Virtua Striker 2",
        "winterht" to "Winter Heat",
        "znpwfv" to "All Japan Pro Wrestling Featuring Virtua",
    )

    fun resolveOrNull(fileNameOrStem: String): String? {
        val stem = fileNameOrStem.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.').trim()
        if (stem.isBlank()) return null
        val low = stem.lowercase(Locale.ROOT)
        SHORTNAME_TO_TITLE[low]?.let { return it }
        val beforeTag = low.substringBefore('(').substringBefore('[').trim()
        if (beforeTag.isNotEmpty()) {
            SHORTNAME_TO_TITLE[beforeTag]?.let { return it }
        }
        return null
    }
}
