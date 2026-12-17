package com.stormsaturn.emulator.sgw

import java.text.Normalizer
import java.util.Locale

object SgwVersionComparator {

    private val NON_ALNUM_REGEX = Regex("[^a-z0-9\\u0400-\\u04FF]+")
    private val PAREN_TAG_REGEX = Regex("\\s*[\\[(]([^\\])]*)[\\])]")
    private val EXTENSION_REGEX = Regex("\\.(chd|cue|ccd|iso|mds|m3u|zip|7z|rar)$", RegexOption.IGNORE_CASE)
    private val EXPLICIT_VERSION_EXTRACT_REGEX = Regex(
        """(?:^|[\s._\-\[\(])(?:rev|ver|version|v)[\s._-]*([0-9]+(?:\.[0-9]+)*|[A-Za-z])(?=$|[\s._\-\]\)])""",
        RegexOption.IGNORE_CASE,
    )
    private val DOTTED_VERSION_EXTRACT_REGEX = Regex(
        """(?:^|[\s._\-\[\(])([0-9]+\.[0-9]+(?:\.[0-9]+)*)(?=$|[\s._\-\]\)])""",
    )
    private val BUILD_EXTRACT_REGEX = Regex(
        """(?:^|[\s._\-\[\(])b(?:uild)?[\s._-]*([0-9]+)(?=$|[\s._\-\]\)])""",
        RegexOption.IGNORE_CASE,
    )
    private val RUS_HINT_REGEX = Regex(
        """(?:^|[\s._\-\[\(\{+,/])(?:rus|ru|russian|rusub|m\.?\s*rus|перевод|русификатор|storm[\s._-]*team)(?:$|[\s._\-\]\)\}+,/])""",
        RegexOption.IGNORE_CASE,
    )
    private val STORM_TEAM_HINT_REGEX = Regex(
        """(?:^|[\s._\-\[\(\{+,/])(?:storm[\s._-]*team|stormteam)(?:$|[\s._\-\]\)\}+,/])""",
        RegexOption.IGNORE_CASE,
    )
    private val CYRILLIC_REGEX = Regex("""[\u0400-\u04FF]""")
    private val BRACKET_OR_PAREN_REGEX = Regex("""[\(\[]([^\)\]]+)[\)\]]""")
    private val SATURN_CODENAME_REGEX = Regex("""\b((?:MK|GS|T|HSS|610|810|G|P)-[A-Z0-9]{2,6}(?:-[A-Z0-9]{1,3})?)\b""", RegexOption.IGNORE_CASE)
    private val EIGHT_HEX_CANDIDATE_REGEX = Regex("""(?:^|[\s\-_(\[])([0-9A-Fa-f]{8})(?=$|[\s\-_)\].])""")
    private val SGW_STORM_MOD_SIG_REGEX = Regex("""\[\s*MOD\s*[-:_/]\s*(?:M\.?\s*)?RUS\s*]|\(\s*1G\s*\+\s*\d+M\s*\)""", RegexOption.IGNORE_CASE)
    private val SCENARIO_EDITION_REGEX = Regex("""\bscenario\s*(\d+|i{1,3})\b""", RegexOption.IGNORE_CASE)
    private val DISC_EDITION_REGEX = Regex("""\bdis[ck]\s*(\d+)\b""", RegexOption.IGNORE_CASE)

    fun isSaturnPlatform(platformName: String?): Boolean {
        val norm = platformName?.trim().orEmpty()
        return norm.equals("Sega Saturn", ignoreCase = true) ||
            (norm.contains("SATURN", ignoreCase = true) && !norm.contains("Android", ignoreCase = true))
    }

    fun normalizeGameTitle(raw: String): String {
        var text = raw.trim()
        text = EXTENSION_REGEX.replace(text, "")
        text = PAREN_TAG_REGEX.replace(text, " ")
        text = EXPLICIT_VERSION_EXTRACT_REGEX.replace(text, " ")
        text = Normalizer.normalize(text, Normalizer.Form.NFKD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.ROOT)
        text = text.replace("&", " and ")
        text = NON_ALNUM_REGEX.replace(text, " ").trim()
        // Normalize Roman numerals to Arabic so "Shining Force III" matches "Shining Force 3"
        text = text
            .replace(Regex("""\biii\b"""), "3")
            .replace(Regex("""\biv\b"""), "4")
            .replace(Regex("""\bii\b"""), "2")
        if (text.startsWith("the ") && text.length > 6) {
            text = text.removePrefix("the ").trim()
        }
        return text
    }

    fun extractEightHexSerial(vararg texts: String?): String {
        for (raw in texts) {
            if (raw.isNullOrBlank()) continue
            val matches = EIGHT_HEX_CANDIDATE_REGEX.findAll(raw).toList()
            for (m in matches) {
                val tok = m.groupValues[1].uppercase(Locale.ROOT)
                // Prefer tokens that contain hex A-F OR appear in metadata blocks like "(1.0 - MK-SHFO - 06AF0903)"
                val hasHexLetter = tok.any { it in 'A'..'F' }
                val inMetaParen = raw.contains("- $tok", ignoreCase = true) || raw.contains("-$tok", ignoreCase = true)
                if (hasHexLetter || inMetaParen) {
                    return tok
                }
            }
        }
        return ""
    }

    fun extractSaturnCodeName(vararg texts: String?): String {
        for (raw in texts) {
            if (raw.isNullOrBlank()) continue
            val found = SATURN_CODENAME_REGEX.find(raw)?.groupValues?.getOrNull(1)?.uppercase(Locale.ROOT)
            if (!found.isNullOrBlank()) return found
        }
        return ""
    }

    fun hasSgwStormModSignature(vararg texts: String?): Boolean {
        return texts.any { raw ->
            !raw.isNullOrBlank() && SGW_STORM_MOD_SIG_REGEX.containsMatchIn(raw)
        }
    }

    fun extractEditionQualifier(vararg texts: String?): String {
        val combined = texts.filterNotNull().joinToString(" ").lowercase(Locale.ROOT)
        if (combined.isBlank()) return ""
        return when {
            combined.contains("collection deluxe") -> "collection_deluxe"
            combined.contains("deluxe") -> "deluxe"
            combined.contains("premium disc") || combined.contains("premium disk") -> "premium_disc"
            else -> {
                val sc = SCENARIO_EDITION_REGEX.find(combined)?.groupValues?.getOrNull(1)
                if (!sc.isNullOrBlank()) {
                    val scNum = when (sc.lowercase(Locale.ROOT)) {
                        "iii" -> "3"
                        "ii" -> "2"
                        "i" -> "1"
                        else -> sc
                    }
                    return "scenario_$scNum"
                }
                val dc = DISC_EDITION_REGEX.find(combined)?.groupValues?.getOrNull(1)
                if (!dc.isNullOrBlank()) "disc_$dc" else ""
            }
        }
    }

    fun titlesMatch(
        localTitle: String,
        localFileName: String,
        siteTitle: String,
        siteAltTitles: List<String> = emptyList(),
    ): Boolean {
        val localCandidates = listOf(
            normalizeGameTitle(localTitle),
            normalizeGameTitle(localFileName),
        ).filter { it.length >= 3 }.distinct()
        if (localCandidates.isEmpty()) return false

        val siteCandidates = (listOf(siteTitle) + siteAltTitles)
            .map { normalizeGameTitle(it) }
            .filter { it.length >= 3 }
            .distinct()
        if (siteCandidates.isEmpty()) return false

        for (localNorm in localCandidates) {
            for (siteNorm in siteCandidates) {
                if (localNorm == siteNorm) return true
                if (localNorm.length >= 12 && siteNorm.length >= 12) {
                    val shorter = if (localNorm.length <= siteNorm.length) localNorm else siteNorm
                    val longer = if (localNorm.length > siteNorm.length) localNorm else siteNorm
                    if (longer.startsWith(shorter) && (longer.length - shorter.length) <= 6) {
                        return true
                    }
                }
            }
        }
        return false
    }

    fun hasRussianHint(fileName: String, title: String = ""): Boolean {
        return RUS_HINT_REGEX.containsMatchIn(fileName) ||
            RUS_HINT_REGEX.containsMatchIn(title) ||
            CYRILLIC_REGEX.containsMatchIn(fileName)
    }

    fun hasStormTeamHint(vararg texts: String?): Boolean {
        return texts.any { raw ->
            !raw.isNullOrBlank() && STORM_TEAM_HINT_REGEX.containsMatchIn(raw)
        }
    }

    fun normalizeTranslatorName(raw: String?): String {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return ""
        return NON_ALNUM_REGEX.replace(text.lowercase(Locale.ROOT), " ").trim()
    }

    fun extractVersionFromFileName(fileName: String): String {
        val withoutExt = EXTENSION_REGEX.replace(fileName.trim(), "")
        val explicit = EXPLICIT_VERSION_EXTRACT_REGEX.find(withoutExt)?.groupValues?.getOrNull(1)?.trim()
        if (!explicit.isNullOrBlank()) {
            return cleanVersionString(explicit)
        }
        val dotted = DOTTED_VERSION_EXTRACT_REGEX.find(withoutExt)?.groupValues?.getOrNull(1)?.trim()
        if (!dotted.isNullOrBlank()) {
            return cleanVersionString(dotted)
        }
        return ""
    }

    fun extractBuildNumber(text: String): Int {
        val match = BUILD_EXTRACT_REGEX.find(text) ?: return 0
        return match.groupValues.getOrNull(1)?.toIntOrNull() ?: 0
    }

    fun cleanVersionString(version: String?): String {
        val trimmed = version?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        return trimmed.removePrefix("v").removePrefix("V").trim()
    }

    fun extractCanonicalRegions(regions: List<String>, text: String = ""): Set<String> {
        val result = LinkedHashSet<String>()
        for (r in regions) {
            for (part in r.split(',', '/', ';', '+')) {
                canonicalRegion(part)?.let { result.add(it) }
            }
        }
        if (text.isNotBlank()) {
            for (m in BRACKET_OR_PAREN_REGEX.findAll(text)) {
                for (part in m.groupValues[1].split(',', '/', ';', '+', '-', ' ')) {
                    canonicalRegion(part)?.let { result.add(it) }
                }
            }
        }
        return result
    }

    fun canonicalRegion(raw: String): String? {
        val tok = raw.trim().uppercase(Locale.ROOT)
        if (tok.isEmpty()) return null
        return when (tok) {
            "USA", "US", "U", "NTSC-U", "NORTH AMERICA", "CANADA", "США", "СЕВЕРНАЯ АМЕРИКА" -> "USA"
            "EUROPE", "EUR", "EU", "E", "PAL", "UK", "UNITED KINGDOM", "ЕВРОПА" -> "EUR"
            "AUSTRALIA", "AUS", "AU", "АВСТРАЛИЯ" -> "AUS"
            "JAPAN", "JPN", "JP", "J", "NTSC-J", "ЯПОНИЯ" -> "JPN"
            "RUSSIA", "RUS", "RU", "РОССИЯ" -> "RUS"
            "WORLD", "WW", "WLD", "GLOBAL", "МИР" -> "WW"
            "FRANCE", "FRA", "FR", "ФРАНЦИЯ" -> "FRA"
            "GERMANY", "GER", "DE", "ГЕРМАНИЯ" -> "GER"
            "SPAIN", "SPA", "ES", "ИСПАНИЯ" -> "SPA"
            "ITALY", "ITA", "IT", "ИТАЛИЯ" -> "ITA"
            "KOREA", "KOR", "KR", "КОРЕЯ" -> "KOR"
            "BRAZIL", "BRA", "BR", "БРАЗИЛИЯ" -> "BRA"
            "CHINA", "CHN", "CN", "КИТАЙ" -> "CHN"
            "TAIWAN", "TWN", "TW", "ASIA", "AS", "ТАЙВАНЬ" -> "TWN"
            else -> null
        }
    }

    /**
     * Returns > 0 if [remote] is newer than [local], 0 if equal/unknown, < 0 if [local] is newer.
     */
    fun compareVersions(remote: String?, local: String?): Int {
        val rClean = cleanVersionString(remote)
        val lClean = cleanVersionString(local)
        if (rClean.isEmpty() || lClean.isEmpty()) return 0
        if (rClean.equals(lClean, ignoreCase = true)) return 0

        val rTokens = tokenizeVersion(rClean)
        val lTokens = tokenizeVersion(lClean)
        val maxLen = maxOf(rTokens.size, lTokens.size)
        for (i in 0 until maxLen) {
            val rTok = rTokens.getOrNull(i)
            val lTok = lTokens.getOrNull(i)
            if (rTok == null && lTok == null) return 0
            val rNum = rTok?.toLongOrNull()
            val lNum = lTok?.toLongOrNull()
            if (rNum != null && lNum != null) {
                if (rNum != lNum) return rNum.compareTo(lNum)
                continue
            }
            if (rNum != null && lTok == null) {
                if (rNum > 0L) return 1
                continue
            }
            if (lNum != null && rTok == null) {
                if (lNum > 0L) return -1
                continue
            }
            val rStr = rTok.orEmpty().lowercase(Locale.ROOT)
            val lStr = lTok.orEmpty().lowercase(Locale.ROOT)
            val cmp = rStr.compareTo(lStr)
            if (cmp != 0) return cmp
        }
        return 0
    }

    fun isRemoteNewer(localVer: String?, remoteVer: String?): Boolean {
        val rClean = cleanVersionString(remoteVer)
        if (rClean.isEmpty()) return false
        val lClean = cleanVersionString(localVer)
        if (lClean.isEmpty()) {
            return compareVersions(rClean, "1.0") > 0
        }
        return compareVersions(rClean, lClean) > 0
    }

    private fun tokenizeVersion(text: String): List<String> {
        val norm = text.lowercase(Locale.ROOT)
            .replace("rev", "")
            .replace("revision", "")
            .replace("build", ".")
            .trim()
        if (norm.length == 1 && norm[0] in 'a'..'z') {
            return listOf(((norm[0] - 'a') + 1).toString())
        }
        val tokens = mutableListOf<String>()
        val cur = StringBuilder()
        var curIsDigit: Boolean? = null
        for (ch in norm) {
            when {
                ch.isDigit() -> {
                    if (curIsDigit == false && cur.isNotEmpty()) {
                        tokens.add(cur.toString())
                        cur.clear()
                    }
                    curIsDigit = true
                    cur.append(ch)
                }
                ch in 'a'..'z' -> {
                    if (curIsDigit == true && cur.isNotEmpty()) {
                        tokens.add(cur.toString())
                        cur.clear()
                    }
                    curIsDigit = false
                    cur.append(ch)
                }
                else -> {
                    if (cur.isNotEmpty()) {
                        tokens.add(cur.toString())
                        cur.clear()
                    }
                    curIsDigit = null
                }
            }
        }
        if (cur.isNotEmpty()) {
            tokens.add(cur.toString())
        }
        return tokens
    }
}
