package com.stormsaturn.emulator.translator.context

import android.content.Context
import android.os.Environment
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.stormsaturn.emulator.translator.grammar.Gender
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs

/**
 * Studio-Grade Story & Character Context Graph for Game OCR, Multi-Speaker Detection,
 * Gender Grammar Inference, and Persistent Per-Game Voice Timbre Registry.
 *
 * Ensures that every named or recurring character across any Sega Saturn / Saturn game
 * is assigned a deterministic, unique vocal profile (base neural actor, persona archetype,
 * SSML pitch/rate offsets, hardware formant multiplier, and studio EQ/reverb preset)
 * and keeps that exact voice throughout the entire game and across app restarts.
 */
object OcrContextGraph {
    private const val TAG = "OcrContextGraph"

    data class CharacterEntity(
        val name: String,
        val aliases: List<String>,
        val gender: Gender,
        val role: String,
        val defaultPersona: String,
        val preferredActorIndex: Int = -1,
        val customPitchOffsetHz: Int? = null,
        val customRateOffsetPercent: Int? = null,
        val customTimbreMultiplier: Float? = null,
        val customEqPreset: Int? = null
    )

    /**
     * Studio Acoustic EQ & Resonance Presets applied to MediaPlayer's audio session.
     */
    object TimbreEqPreset {
        const val STUDIO_CONDENSER = 0       // Balanced warm broadcast studio mic
        const val DARK_CHEST_BARITONE = 1    // Deep chest resonance (+180Hz boost, smooth highs)
        const val CRISP_LEAD_TENOR = 2       // Articulate presence (+3kHz clarity, tight lows)
        const val SUB_ABYSS_BOSS = 3         // Massive sub-bass + cavern resonance
        const val BRIGHT_YOUTH_CRYSTAL = 4   // Light vocal tract (-lows, +4kHz-8kHz sparkle)
        const val RADIO_CYBORG_COMMS = 5     // Band-pass metallic comms / droid / Pokedex
        const val ETHEREAL_HALL_SPIRIT = 6   // Spacious cathedral reverb + airy shimmer
        const val VELVET_ROYAL_ALTO = 7      // Rich mid-warmth for royalty, scholars & mentors
    }

    /**
     * Persistent acoustic signature assigned to an individual character in a game.
     */
    data class SpeakerVoiceProfile(
        val speakerKey: String,
        val displayName: String,
        val gender: Gender,
        val persona: String,
        val voiceActorIndex: Int,
        val pitchHzOffset: Int,
        val ratePercentOffset: Int,
        val timbrePitchMultiplier: Float,
        val eqPreset: Int
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put("speakerKey", speakerKey)
            put("displayName", displayName)
            put("gender", gender.name)
            put("persona", persona)
            put("voiceActorIndex", voiceActorIndex)
            put("pitchHzOffset", pitchHzOffset)
            put("ratePercentOffset", ratePercentOffset)
            put("timbrePitchMultiplier", timbrePitchMultiplier.toDouble())
            put("eqPreset", eqPreset)
        }

        companion object {
            fun fromJson(obj: JSONObject): SpeakerVoiceProfile? {
                return runCatching {
                    SpeakerVoiceProfile(
                        speakerKey = obj.getString("speakerKey"),
                        displayName = obj.optString("displayName", obj.getString("speakerKey")),
                        gender = runCatching { Gender.valueOf(obj.optString("gender", "MALE")) }.getOrDefault(Gender.MALE),
                        persona = obj.optString("persona", "PROTAGONIST_MALE"),
                        voiceActorIndex = obj.optInt("voiceActorIndex", 0),
                        pitchHzOffset = obj.optInt("pitchHzOffset", 0).coerceIn(-48, 48),
                        ratePercentOffset = obj.optInt("ratePercentOffset", 0).coerceIn(-25, 30),
                        timbrePitchMultiplier = obj.optDouble("timbrePitchMultiplier", 1.0).toFloat().coerceIn(0.75f, 1.30f),
                        eqPreset = obj.optInt("eqPreset", TimbreEqPreset.STUDIO_CONDENSER).coerceIn(0, 7)
                    )
                }.getOrNull()
            }
        }
    }

    private val entities = mutableMapOf<String, CharacterEntity>()
    private val glossary = mutableMapOf<String, String>()
    private val compiledGlossary = mutableListOf<Pair<Regex, String>>()

    private val ioScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val castWriteLock = Any()

    // Persistent & in-memory speaker voice profiles (keyed by normalized speaker name)
    private val speakerProfileCache = mutableMapOf<String, SpeakerVoiceProfile>()
    private val speakerPersonaCache = mutableMapOf<String, String>()

    private var currentGameKey: String = "global"
    private var lastActiveSpeaker: CharacterEntity? = null
    private var lastActiveProfile: SpeakerVoiceProfile? = null
    private var previousSpeakerWasMale = true
    var activeSpeakerName: String = ""
    var activeSpeakerGender: Gender = Gender.NEUTRAL

    fun setExplicitActiveSpeaker(name: String, gender: Gender) {
        activeSpeakerName = name
        activeSpeakerGender = gender
        val existing = entities[name.trim().lowercase()]
            ?: entities.values.firstOrNull { e ->
                e.name.equals(name, ignoreCase = true) || e.aliases.any { it.equals(name, ignoreCase = true) }
            }
        if (existing != null) {
            lastActiveSpeaker = existing.copy(gender = gender)
        } else if (name.isNotBlank()) {
            val entity = CharacterEntity(
                name = name,
                aliases = listOf(name),
                gender = gender,
                role = "character",
                defaultPersona = if (gender == Gender.FEMALE) "HEROINE" else "HERO"
            )
            lastActiveSpeaker = entity
        }
    }

    // Russian/English first-person past-tense verb & short-adjective markers for grammatical gender detection
    private val FEMALE_SELF_GRAMMAR = Regex(
        "(?i)\\bя\\s+(?:не\\s+|уже\\s+|так\\s+|очень\\s+|сама\\s+)*(?:пришла|ушла|видела|знала|думала|хотела|смогла|решила|сказала|слышала|нашла|поняла|забыла|сделала|была|стала|взяла|дала|ждала|жила|рада|готова|должна|уверена|согласна|виновата|устала|сама|одна)\\b"
    )
    private val MALE_SELF_GRAMMAR = Regex(
        "(?i)\\bя\\s+(?:не\\s+|уже\\s+|так\\s+|очень\\s+|сам\\s+)*(?:пришёл|пришел|ушёл|ушел|видел|знал|думал|хотел|смог|решил|сказал|слышал|нашёл|нашел|понял|забыл|сделал|был|стал|взял|дал|ждал|жил|рад|готов|должен|уверен|согласен|виноват|устал|сам|один)\\b"
    )

    private val FEMALE_TITLES_AND_ROLES = setOf(
        "мисс", "миссис", "леди", "госпожа", "мадам", "мадемуазель", "принцесса", "королева",
        "сестра", "медсестра", "тётя", "тетя", "бабушка", "мама", "мать", "девушка", "женщина",
        "девочка", "старуха", "старушка", "ведьма", "колдунья", "жрица", "богиня", "фея",
        "хозяйка", "горничная", "учительница", "графиня", "герцогиня", "императрица",
        "miss", "mrs", "ms", "lady", "madam", "princess", "queen", "sister", "nurse",
        "aunt", "grandma", "grandmother", "mother", "mom", "girl", "woman", "witch", "priestess", "goddess", "maid"
    )

    private val MALE_TITLES_AND_ROLES = setOf(
        "мистер", "м-р", "сэр", "лорд", "господин", "месье", "принц", "король", "император",
        "брат", "дядя", "дедушка", "дед", "отец", "папа", "парень", "мужчина", "мальчик",
        "старик", "старец", "капитан", "сержант", "лейтенант", "майор", "полковник", "генерал",
        "адмирал", "командир", "инспектор", "детектив", "комиссар", "шериф", "офицер",
        "профессор", "доктор", "мастер", "монах", "священник", "рыцарь", "стражник", "солдат",
        "трактирщик", "кузнец", "торговец", "пират", "судья", "барон", "граф", "герцог",
        "mr", "sir", "lord", "prince", "king", "emperor", "brother", "uncle", "grandpa",
        "grandfather", "father", "dad", "boy", "man", "old man", "captain", "sergeant",
        "lieutenant", "general", "commander", "inspector", "detective", "commissioner",
        "professor", "doctor", "dr", "master", "monk", "priest", "knight", "guard", "soldier", "judge"
    )

    init {
        preloadSegaSaturnFranchiseRoster()
        preloadUniversalGlossary()
    }

    private fun preloadSegaSaturnFranchiseRoster() {
        // === PANZER DRAGOON / PANZER DRAGOON ZWEI / PANZER DRAGOON SAGA ===
        registerEntity("KeilFluge", listOf("Кейл", "Кейл Флюге", "Keil", "Keil Fluge", "Kyle"), Gender.MALE, "Hero", "PROTAGONIST_MALE", 0, 2, 4, 1.01f, TimbreEqPreset.CRISP_LEAD_TENOR)
        registerEntity("Edge", listOf("Эдж", "Edge"), Gender.MALE, "Hero", "PROTAGONIST_MALE", 0, 4, 4, 1.02f, TimbreEqPreset.CRISP_LEAD_TENOR)
        registerEntity("Azel", listOf("Азель", "Azel"), Gender.FEMALE, "Heroine", "PROTAGONIST_FEMALE", 0, 8, 2, 1.03f, TimbreEqPreset.VELVET_ROYAL_ALTO)
        registerEntity("Paet", listOf("Пэт", "Paet"), Gender.MALE, "Engineer", "YOUNG_BOY", 1, 18, 8, 1.10f, TimbreEqPreset.BRIGHT_YOUTH_CRYSTAL)
        registerEntity("Craymen", listOf("Креймен", "Craymen", "Крэймен"), Gender.MALE, "Commander", "VILLAIN_BOSS", 0, -24, -8, 0.84f, TimbreEqPreset.DARK_CHEST_BARITONE)
        registerEntity("Zastava", listOf("Застава", "Zastava"), Gender.MALE, "Captain", "SOLDIER", 1, -14, 0, 0.89f, TimbreEqPreset.DARK_CHEST_BARITONE)
        registerEntity("Gash", listOf("Гэш", "Gash"), Gender.MALE, "Seeker", "GENTLEMAN_SCHOLAR", 2, -6, 2, 0.95f, TimbreEqPreset.VELVET_ROYAL_ALTO)

        // === SHINING FORCE III (SCENARIO 1 / 2 / 3) ===
        registerEntity("Synbios", listOf("Синбиос", "Synbios"), Gender.MALE, "Hero", "KNIGHT_WARRIOR", 0, 0, 4, 1.00f, TimbreEqPreset.CRISP_LEAD_TENOR)
        registerEntity("Medion", listOf("Медион", "Medion"), Gender.MALE, "Prince", "KNIGHT_WARRIOR", 1, -2, 2, 0.98f, TimbreEqPreset.CRISP_LEAD_TENOR)
        registerEntity("Julian", listOf("Джулиан", "Julian"), Gender.MALE, "Mercenary", "HERO_DARK_VIGILANTE", 2, -10, 0, 0.92f, TimbreEqPreset.DARK_CHEST_BARITONE)
        registerEntity("Masqurin", listOf("Маскурин", "Masqurin"), Gender.FEMALE, "Mage", "PROTAGONIST_FEMALE", 0, 12, 8, 1.05f, TimbreEqPreset.STUDIO_CONDENSER)
        registerEntity("Dantares", listOf("Дантерес", "Dantares"), Gender.MALE, "Knight", "KNIGHT_WARRIOR", 1, -16, -4, 0.88f, TimbreEqPreset.DARK_CHEST_BARITONE)
        registerEntity("Grace", listOf("Грейс", "Grace"), Gender.FEMALE, "Priest", "ROYAL_QUEEN", 1, 6, 0, 1.01f, TimbreEqPreset.VELVET_ROYAL_ALTO)
        registerEntity("Eldar", listOf("Элдар", "Eldar"), Gender.FEMALE, "Birdman", "PROTAGONIST_FEMALE", 2, 10, 6, 1.04f, TimbreEqPreset.CRISP_LEAD_TENOR)
        registerEntity("Gracia", listOf("Грация", "Gracia"), Gender.NEUTRAL, "Healer", "ANGELIC_DIVINE", 1, 20, 4, 1.10f, TimbreEqPreset.ETHEREAL_HALL_SPIRIT)

        // === GRANDIA ===
        registerEntity("Justin", listOf("Джастин", "Justin"), Gender.MALE, "Adventurer", "PROTAGONIST_MALE", 0, 14, 10, 1.08f, TimbreEqPreset.CRISP_LEAD_TENOR)
        registerEntity("Sue", listOf("Сью", "Sue"), Gender.FEMALE, "Companion", "YOUNG_GIRL", 0, 28, 12, 1.15f, TimbreEqPreset.BRIGHT_YOUTH_CRYSTAL)
        registerEntity("Feena", listOf("Фина", "Feena"), Gender.FEMALE, "Adventurer", "PROTAGONIST_FEMALE", 1, 6, 6, 1.02f, TimbreEqPreset.STUDIO_CONDENSER)
        registerEntity("Gadwin", listOf("Гадвин", "Gadwin"), Gender.MALE, "Knight", "KNIGHT_WARRIOR", 0, -20, -4, 0.86f, TimbreEqPreset.DARK_CHEST_BARITONE)
        registerEntity("Rapp", listOf("Рапп", "Rapp"), Gender.MALE, "Hunter", "PIRATE", 2, 8, 14, 1.03f, TimbreEqPreset.CRISP_LEAD_TENOR)
        registerEntity("Milda", listOf("Мильда", "Milda"), Gender.FEMALE, "Warrior", "KNIGHT_WARRIOR", 2, -6, 6, 0.94f, TimbreEqPreset.DARK_CHEST_BARITONE)
        registerEntity("Guido", listOf("Гвидо", "Guido"), Gender.MALE, "Merchant", "MERCHANT", 2, 12, 14, 1.06f, TimbreEqPreset.STUDIO_CONDENSER)
        registerEntity("Liete", listOf("Лиет", "Liete"), Gender.FEMALE, "Oracle", "ANGELIC_DIVINE", 1, 10, -4, 1.03f, TimbreEqPreset.ETHEREAL_HALL_SPIRIT)
        registerEntity("Baal", listOf("Баал", "Генерал Баал", "General Baal"), Gender.MALE, "General", "VILLAIN_BOSS", 0, -30, -12, 0.80f, TimbreEqPreset.SUB_ABYSS_BOSS)
        registerEntity("Mullen", listOf("Маллен", "Mullen"), Gender.MALE, "Colonel", "HERO_DARK_VIGILANTE", 1, -14, -4, 0.89f, TimbreEqPreset.DARK_CHEST_BARITONE)
        registerEntity("Leen", listOf("Лин", "Leen"), Gender.FEMALE, "Lieutenant", "ROYAL_QUEEN", 0, 4, 0, 1.00f, TimbreEqPreset.VELVET_ROYAL_ALTO)

        // === DRAGON FORCE ===
        registerEntity("Wein", listOf("Уэйн", "Вейн", "Wein"), Gender.MALE, "Prince", "KNIGHT_WARRIOR", 0, 0, 4, 0.99f, TimbreEqPreset.CRISP_LEAD_TENOR)
        registerEntity("Teiris", listOf("Тейрис", "Teiris"), Gender.FEMALE, "Princess", "ROYAL_QUEEN", 0, 8, 2, 1.03f, TimbreEqPreset.VELVET_ROYAL_ALTO)
        registerEntity("Junon", listOf("Джунон", "Junon"), Gender.FEMALE, "Knight", "PROTAGONIST_FEMALE", 1, -2, 2, 0.97f, TimbreEqPreset.VELVET_ROYAL_ALTO)
        registerEntity("Leon", listOf("Леон", "Leon"), Gender.MALE, "Emperor", "KNIGHT_WARRIOR", 1, -12, 0, 0.90f, TimbreEqPreset.DARK_CHEST_BARITONE)
        registerEntity("Mikhal", listOf("Михал", "Mikhal"), Gender.MALE, "Samurai", "GENTLEMAN_SCHOLAR", 2, -6, -4, 0.94f, TimbreEqPreset.VELVET_ROYAL_ALTO)
        registerEntity("Gongos", listOf("Гонгос", "Gongos"), Gender.MALE, "Beast", "VILLAIN_BOSS", 0, -28, -8, 0.81f, TimbreEqPreset.SUB_ABYSS_BOSS)
        registerEntity("Goldark", listOf("Голдарк", "Goldark"), Gender.MALE, "Warlord", "VILLAIN_BOSS", 1, -22, -6, 0.84f, TimbreEqPreset.DARK_CHEST_BARITONE)
        registerEntity("Reinhart", listOf("Рейнхарт", "Reinhart"), Gender.MALE, "Sorcerer", "GENTLEMAN_SCHOLAR", 2, -8, -4, 0.92f, TimbreEqPreset.ETHEREAL_HALL_SPIRIT)
        registerEntity("Madruk", listOf("Мадрук", "Madruk"), Gender.MALE, "God", "DEEP_DEMON", 0, -36, -18, 0.78f, TimbreEqPreset.SUB_ABYSS_BOSS)

        // === SAKURA WARS (SAKURA TAISEN 1 & 2) ===
        registerEntity("IchiroOgami", listOf("Огами", "Итиро Огами", "Ogami", "Ichiro Ogami"), Gender.MALE, "Captain", "PROTAGONIST_MALE", 0, 2, 4, 1.00f, TimbreEqPreset.CRISP_LEAD_TENOR)
        registerEntity("SakuraShinguji", listOf("Сакура", "Сакура Сингудзи", "Sakura", "Sakura Shinguji"), Gender.FEMALE, "Heroine", "PROTAGONIST_FEMALE", 0, 12, 8, 1.05f, TimbreEqPreset.STUDIO_CONDENSER)
        registerEntity("SumireKanzaki", listOf("Сумирэ", "Сумире", "Sumire", "Sumire Kanzaki"), Gender.FEMALE, "Noble", "ROYAL_QUEEN", 1, 4, 4, 0.99f, TimbreEqPreset.VELVET_ROYAL_ALTO)
        registerEntity("MariaTachibana", listOf("Мария", "Мария Татибана", "Maria", "Maria Tachibana"), Gender.FEMALE, "Officer", "PROTAGONIST_FEMALE", 2, -4, 0, 0.95f, TimbreEqPreset.VELVET_ROYAL_ALTO)
        registerEntity("IrisChateaubriand", listOf("Айрис", "Ирис", "Iris"), Gender.FEMALE, "Child", "YOUNG_GIRL", 2, 32, 12, 1.16f, TimbreEqPreset.BRIGHT_YOUTH_CRYSTAL)
        registerEntity("KohranLi", listOf("Коран", "Коуран", "Kohran", "Kohran Li"), Gender.FEMALE, "Engineer", "CHEERFUL_FAIRY", 1, 16, 14, 1.07f, TimbreEqPreset.CRISP_LEAD_TENOR)
        registerEntity("KannaKirishima", listOf("Канна", "Kanna", "Kanna Kirishima"), Gender.FEMALE, "Fighter", "KNIGHT_WARRIOR", 0, -8, 10, 0.92f, TimbreEqPreset.DARK_CHEST_BARITONE)
        registerEntity("AyameFujieda", listOf("Аямэ", "Ayame", "Ayame Fujieda"), Gender.FEMALE, "Commander", "ROYAL_QUEEN", 1, 0, -2, 0.97f, TimbreEqPreset.VELVET_ROYAL_ALTO)

        // === POLICENAUTS ===
        registerEntity("JonathanIngram", listOf("Джонатан", "Джонатан Ингрэм", "Jonathan", "Jonathan Ingram"), Gender.MALE, "Policenaut", "HERO_DARK_VIGILANTE", 0, -14, -4, 0.89f, TimbreEqPreset.DARK_CHEST_BARITONE)
        registerEntity("EdBrown", listOf("Эд", "Эд Браун", "Ed", "Ed Brown"), Gender.MALE, "Detective", "SOLDIER", 1, -12, 4, 0.91f, TimbreEqPreset.DARK_CHEST_BARITONE)
        registerEntity("KarenHojo", listOf("Карен", "Карен Ходзё", "Karen", "Karen Hojo"), Gender.FEMALE, "Heroine", "PROTAGONIST_FEMALE", 0, 8, 2, 1.03f, TimbreEqPreset.VELVET_ROYAL_ALTO)
        registerEntity("MerylSilverburgh", listOf("Мэрил", "Мерил", "Meryl", "Meryl Silverburgh"), Gender.FEMALE, "Agent", "PROTAGONIST_FEMALE", 1, 6, 8, 1.02f, TimbreEqPreset.CRISP_LEAD_TENOR)
        registerEntity("DaveForrest", listOf("Дэйв", "Dave", "Dave Forrest"), Gender.MALE, "Officer", "COMEDY_GOOFY", 2, 10, 12, 1.05f, TimbreEqPreset.CRISP_LEAD_TENOR)
        registerEntity("TonyRedwood", listOf("Тони", "Тони Редвуд", "Tony Redwood"), Gender.MALE, "Villain", "CYBORG_ROBOT", 2, -16, 4, 0.88f, TimbreEqPreset.RADIO_CYBORG_COMMS)

        // === RADIANT SILVERGUN ===
        registerEntity("Buster", listOf("Бастер", "Buster"), Gender.MALE, "Pilot", "SOLDIER", 0, -8, 6, 0.93f, TimbreEqPreset.RADIO_CYBORG_COMMS)
        registerEntity("Reana", listOf("Риана", "Реана", "Reana"), Gender.FEMALE, "Pilot", "PROTAGONIST_FEMALE", 0, 10, 6, 1.04f, TimbreEqPreset.RADIO_CYBORG_COMMS)
        registerEntity("Guy", listOf("Гай", "Guy"), Gender.MALE, "Pilot", "KNIGHT_WARRIOR", 1, -14, 2, 0.89f, TimbreEqPreset.DARK_CHEST_BARITONE)
        registerEntity("Tengai", listOf("Тэнгай", "Tengai"), Gender.MALE, "Commander", "WISE_ELDER", 2, -16, -6, 0.88f, TimbreEqPreset.VELVET_ROYAL_ALTO)
        registerEntity("Creator", listOf("Создатель", "Creator", "Stone-Like"), Gender.NEUTRAL, "Entity", "ANGELIC_DIVINE", 0, -24, -14, 0.83f, TimbreEqPreset.ETHEREAL_HALL_SPIRIT)

        // === CASTLEVANIA: NOCTURNE IN THE MOONLIGHT (SYMPHONY OF THE NIGHT SATURN) ===
        registerEntity("Alucard", listOf("Алукард", "Alucard"), Gender.MALE, "Vampire", "HERO_DARK_VIGILANTE", 0, -18, -8, 0.87f, TimbreEqPreset.DARK_CHEST_BARITONE)
        registerEntity("Richter", listOf("Рихтер", "Рихтер Бельмонт", "Richter Belmont"), Gender.MALE, "Hunter", "KNIGHT_WARRIOR", 1, -6, 2, 0.94f, TimbreEqPreset.CRISP_LEAD_TENOR)
        registerEntity("MariaRenard", listOf("Мария Ренар", "Maria Renard"), Gender.FEMALE, "Hunter", "PROTAGONIST_FEMALE", 0, 14, 6, 1.06f, TimbreEqPreset.BRIGHT_YOUTH_CRYSTAL)
        registerEntity("Dracula", listOf("Дракула", "Граф Дракула", "Dracula", "Lord Dracula"), Gender.MALE, "Dark Lord", "DEEP_DEMON", 0, -34, -18, 0.79f, TimbreEqPreset.SUB_ABYSS_BOSS)
        registerEntity("Death", listOf("Смерть", "Жнец", "Grim Reaper", "Death"), Gender.MALE, "Demon", "DEEP_DEMON", 1, -38, -20, 0.78f, TimbreEqPreset.ETHEREAL_HALL_SPIRIT)
        registerEntity("Shaft", listOf("Шафт", "Shaft"), Gender.MALE, "Priest", "VILLAIN_MANIC", 2, 10, 10, 1.02f, TimbreEqPreset.ETHEREAL_HALL_SPIRIT)

        // === VIRTUA FIGHTER 1 / 2 / REMIX / KIDS ===
        registerEntity("AkiraYuki", listOf("Акира", "Акира Юки", "Akira", "Akira Yuki"), Gender.MALE, "Fighter", "KNIGHT_WARRIOR", 0, -10, 4, 0.92f, TimbreEqPreset.DARK_CHEST_BARITONE)
        registerEntity("PaiChan", listOf("Пай", "Пай Чан", "Pai", "Pai Chan"), Gender.FEMALE, "Fighter", "PROTAGONIST_FEMALE", 0, 12, 10, 1.05f, TimbreEqPreset.CRISP_LEAD_TENOR)
        registerEntity("LauChan", listOf("Лау", "Лау Чан", "Lau Chan"), Gender.MALE, "Master", "WISE_ELDER", 1, -18, -8, 0.87f, TimbreEqPreset.DARK_CHEST_BARITONE)
        registerEntity("WolfHawkfield", listOf("Вулф", "Wolf", "Wolf Hawkfield"), Gender.MALE, "Wrestler", "VILLAIN_BOSS", 0, -26, -6, 0.82f, TimbreEqPreset.SUB_ABYSS_BOSS)
        registerEntity("SarahBryant", listOf("Сара", "Сара Брайант", "Sarah Bryant"), Gender.FEMALE, "Fighter", "ROYAL_QUEEN", 1, 4, 6, 0.99f, TimbreEqPreset.VELVET_ROYAL_ALTO)
        registerEntity("JackyBryant", listOf("Джеки", "Джеки Брайант", "Jacky Bryant"), Gender.MALE, "Fighter", "PIRATE", 2, 4, 12, 1.01f, TimbreEqPreset.CRISP_LEAD_TENOR)
        registerEntity("KageMaru", listOf("Кагэ", "Каге-Мару", "Kage-Maru"), Gender.MALE, "Ninja", "HERO_DARK_VIGILANTE", 1, -14, 0, 0.89f, TimbreEqPreset.DARK_CHEST_BARITONE)

        // === NiGHTS INTO DREAMS... & SEGA RALLY ===
        registerEntity("NiGHTS", listOf("Найтс", "NiGHTS"), Gender.NEUTRAL, "Nightmaren", "CHEERFUL_FAIRY", 1, 22, 12, 1.12f, TimbreEqPreset.ETHEREAL_HALL_SPIRIT)
        registerEntity("Elliot", listOf("Эллиот", "Эллиот Эдвардс", "Elliot Edwards"), Gender.MALE, "Dreamer", "YOUNG_BOY", 1, 24, 10, 1.14f, TimbreEqPreset.BRIGHT_YOUTH_CRYSTAL)
        registerEntity("Claris", listOf("Кларис", "Кларис Синклер", "Claris Sinclair"), Gender.FEMALE, "Dreamer", "YOUNG_GIRL", 0, 24, 8, 1.13f, TimbreEqPreset.BRIGHT_YOUTH_CRYSTAL)
        registerEntity("Wizeman", listOf("Вайзмен", "Wizeman"), Gender.MALE, "Boss", "DEEP_DEMON", 0, -34, -14, 0.79f, TimbreEqPreset.SUB_ABYSS_BOSS)
        registerEntity("Reala", listOf("Реала", "Reala"), Gender.MALE, "Rival", "VILLAIN_MANIC", 2, 12, 14, 1.04f, TimbreEqPreset.CRISP_LEAD_TENOR)
        registerEntity("CoDriver", listOf("Штурман", "Диктор", "Co-Driver", "Announcer"), Gender.MALE, "Narrator", "SOLDIER", 0, -6, 10, 0.95f, TimbreEqPreset.CRISP_LEAD_TENOR)

        // === LUNAR: SILVER STAR STORY COMPLETE / LUNAR 2: ETERNAL BLUE ===
        registerEntity("Alex", listOf("Алекс", "Alex"), Gender.MALE, "Hero", "PROTAGONIST_MALE", 0, 6, 4, 1.02f, TimbreEqPreset.CRISP_LEAD_TENOR)
        registerEntity("Luna", listOf("Луна", "Luna"), Gender.FEMALE, "Heroine", "ANGELIC_DIVINE", 0, 12, 0, 1.04f, TimbreEqPreset.ETHEREAL_HALL_SPIRIT)
        registerEntity("Nall", listOf("Налл", "Nall"), Gender.MALE, "Dragon", "YOUNG_BOY", 2, 30, 14, 1.16f, TimbreEqPreset.BRIGHT_YOUTH_CRYSTAL)
        registerEntity("Ghaleon", listOf("Галеон", "Ghaleon"), Gender.MALE, "Villain", "HERO_DARK_VIGILANTE", 0, -22, -8, 0.84f, TimbreEqPreset.DARK_CHEST_BARITONE)
        registerEntity("Hiro", listOf("Хиро", "Hiro"), Gender.MALE, "Hero", "PROTAGONIST_MALE", 1, 4, 6, 1.01f, TimbreEqPreset.CRISP_LEAD_TENOR)
        registerEntity("Lucia", listOf("Люсия", "Lucia"), Gender.FEMALE, "Heroine", "ROYAL_QUEEN", 1, 2, -4, 0.98f, TimbreEqPreset.ETHEREAL_HALL_SPIRIT)

        // === ALBERT ODYSSEY: LEGEND OF ELDEAN & MAGIC KNIGHT RAYEARTH ===
        registerEntity("Pike", listOf("Пайк", "Pike"), Gender.MALE, "Hero", "PROTAGONIST_MALE", 0, 6, 6, 1.03f, TimbreEqPreset.CRISP_LEAD_TENOR)
        registerEntity("Leos", listOf("Леос", "Leos"), Gender.MALE, "Companion", "KNIGHT_WARRIOR", 1, -8, 4, 0.93f, TimbreEqPreset.DARK_CHEST_BARITONE)
        registerEntity("Eka", listOf("Эка", "Eka"), Gender.FEMALE, "Mage", "YOUNG_GIRL", 0, 22, 8, 1.11f, TimbreEqPreset.BRIGHT_YOUTH_CRYSTAL)
        registerEntity("Gryzz", listOf("Гризз", "Gryzz"), Gender.MALE, "Warrior", "VILLAIN_BOSS", 0, -24, -4, 0.83f, TimbreEqPreset.SUB_ABYSS_BOSS)
        registerEntity("Hikaru", listOf("Хикару", "Хикару Сидо", "Hikaru Shidou"), Gender.FEMALE, "Magic Knight", "PROTAGONIST_FEMALE", 0, 16, 10, 1.08f, TimbreEqPreset.BRIGHT_YOUTH_CRYSTAL)
        registerEntity("Umi", listOf("Уми", "Уми Рюдзаки", "Umi Ryuuzaki"), Gender.FEMALE, "Magic Knight", "TSUNDERE", 1, 10, 10, 1.04f, TimbreEqPreset.CRISP_LEAD_TENOR)
        registerEntity("Fuu", listOf("Фу", "Фу Хоодзи", "Fuu Hououji"), Gender.FEMALE, "Magic Knight", "ROYAL_QUEEN", 2, 4, -2, 1.00f, TimbreEqPreset.VELVET_ROYAL_ALTO)
        registerEntity("Mokona", listOf("Мокона", "Mokona"), Gender.NEUTRAL, "Creature", "CHEERFUL_FAIRY", 2, 36, 18, 1.20f, TimbreEqPreset.BRIGHT_YOUTH_CRYSTAL)
    }

    private fun addGlossaryTerm(en: String, ru: String) {
        glossary[en] = ru
        compiledGlossary.add(Regex("(?i)\\b${Regex.escape(en)}\\b") to ru)
    }

    private fun preloadUniversalGlossary() {
        addGlossaryTerm("dragoon", "драгун")
        addGlossaryTerm("koubu", "кобу")
        addGlossaryTerm("imperial assault force", "имперский ударный отряд")
        addGlossaryTerm("mana egg", "яйцо маны")
        addGlossaryTerm("spirit stone", "камень духов")
        addGlossaryTerm("potion", "зелье")
        addGlossaryTerm("save point", "точка сохранения")
        addGlossaryTerm("action replay", "Action Replay")
        addGlossaryTerm("disc", "диск")
        addGlossaryTerm("memory cartridge", "картридж памяти")
        addGlossaryTerm("magic knight", "магический рыцарь")
        addGlossaryTerm("policenaut", "полиценавт")
    }

    fun registerEntity(
        name: String,
        aliases: List<String>,
        gender: Gender,
        role: String,
        defaultPersona: String,
        preferredActorIndex: Int = -1,
        customPitchOffsetHz: Int? = null,
        customRateOffsetPercent: Int? = null,
        customTimbreMultiplier: Float? = null,
        customEqPreset: Int? = null
    ) {
        val entity = CharacterEntity(
            name = name,
            aliases = aliases,
            gender = gender,
            role = role,
            defaultPersona = defaultPersona,
            preferredActorIndex = preferredActorIndex,
            customPitchOffsetHz = customPitchOffsetHz,
            customRateOffsetPercent = customRateOffsetPercent,
            customTimbreMultiplier = customTimbreMultiplier,
            customEqPreset = customEqPreset
        )
        entities[name.lowercase()] = entity
        aliases.forEach { alias ->
            entities[alias.lowercase()] = entity
        }
    }

    /**
     * Activates per-game voice cast storage and loads saved character voices from disk on Dispatchers.IO.
     */
    @Synchronized
    fun setActiveGame(context: Context, gameKey: String) {
        val normalizedKey = gameKey.ifBlank { "global" }.replace(Regex("[^a-zA-Z0-9_]"), "_").take(32)
        currentGameKey = normalizedKey
        speakerProfileCache.clear()
        speakerPersonaCache.clear()
        val appCtx = context.applicationContext
        ioScope.launch {
            val loadedProfiles = mutableMapOf<String, SpeakerVoiceProfile>()
            loadCastFileInto(getCastFiles(appCtx, "global").firstOrNull { it.exists() }, loadedProfiles)
            if (normalizedKey != "global") {
                loadCastFileInto(getCastFiles(appCtx, normalizedKey).firstOrNull { it.exists() }, loadedProfiles)
            }
            synchronized(this@OcrContextGraph) {
                if (currentGameKey == normalizedKey) {
                    for ((k, v) in loadedProfiles) {
                        speakerProfileCache.putIfAbsent(k, v)
                        speakerPersonaCache.putIfAbsent(k, v.persona)
                    }
                    Log.i(TAG, "Loaded ${speakerProfileCache.size} persistent character voice profiles for game [$normalizedKey]")
                }
            }
        }
    }

    private fun getCastFiles(context: Context, gameKey: String): List<File> {
        val fileName = "voice_cast_${gameKey}.json"
        val files = mutableListOf<File>()
        try {
            @Suppress("DEPRECATION")
            val stormSettingsDir = File(Environment.getExternalStorageDirectory(), "STORM SATURN/settings")
            files.add(File(stormSettingsDir, fileName))
        } catch (_: Throwable) {}
        files.add(File(File(context.filesDir, "voice_cast"), fileName))
        return files
    }

    private fun loadCastFileInto(file: File?, target: MutableMap<String, SpeakerVoiceProfile>) {
        if (file == null || !file.exists()) return
        try {
            val content = file.readText(Charsets.UTF_8)
            val arr = JSONArray(content)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val profile = SpeakerVoiceProfile.fromJson(obj) ?: continue
                target[profile.speakerKey] = profile
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to read voice cast file ${file.absolutePath}: ${e.message}")
        }
    }

    @Synchronized
    private fun saveCurrentGameCast(context: Context) {
        val profiles = speakerProfileCache.values.toList()
        if (profiles.isEmpty()) return
        val gameKey = currentGameKey
        val appCtx = context.applicationContext
        ioScope.launch {
            val arr = JSONArray()
            profiles.forEach { arr.put(it.toJson()) }
            val jsonStr = arr.toString(2)
            synchronized(castWriteLock) {
                for (target in getCastFiles(appCtx, gameKey)) {
                    try {
                        target.parentFile?.mkdirs()
                        target.writeText(jsonStr, Charsets.UTF_8)
                    } catch (_: Throwable) {}
                }
                if (gameKey != "global") {
                    for (globalTarget in getCastFiles(appCtx, "global")) {
                        try {
                            globalTarget.parentFile?.mkdirs()
                            globalTarget.writeText(jsonStr, Charsets.UTF_8)
                        } catch (_: Throwable) {}
                    }
                }
            }
        }
    }

    fun findEntity(text: String): CharacterEntity? {
        val clean = text.trim().lowercase()
        if (clean.isBlank()) return null

        // 1. Exact match on speaker name or alias
        entities[clean]?.let { return it }

        // 2. Word-boundary match for longer strings
        var bestMatch: CharacterEntity? = null
        var bestKeyLen = 0
        for ((key, entity) in entities) {
            if (key.length < 3 || key.length <= bestKeyLen) continue
            if (clean == key || clean.contains(key)) {
                val idx = clean.indexOf(key)
                val validStart = idx == 0 || !clean[idx - 1].isLetterOrDigit()
                val endIdx = idx + key.length
                val validEnd = endIdx >= clean.length || !clean[endIdx].isLetterOrDigit()
                if (validStart && validEnd) {
                    bestMatch = entity
                    bestKeyLen = key.length
                }
            }
        }
        return bestMatch
    }

    fun recordSpeaker(entity: CharacterEntity) {
        lastActiveSpeaker = entity
        previousSpeakerWasMale = entity.gender != Gender.FEMALE
    }

    /**
     * Infers speaker gender from character database, honorifics/titles, Russian/English name morphology,
     * and first-person grammatical verb/adjective endings in the spoken dialogue.
     */
    fun inferGender(speakerName: String, dialogueText: String, fallbackPersona: String): Gender {
        val entity = findEntity(speakerName) ?: findEntity(dialogueText)
        if (entity != null && entity.gender != Gender.NEUTRAL) {
            return entity.gender
        }

        // Check self-referential grammar in the dialogue line ("я пришла" vs "я пришёл")
        if (FEMALE_SELF_GRAMMAR.containsMatchIn(dialogueText)) return Gender.FEMALE
        if (MALE_SELF_GRAMMAR.containsMatchIn(dialogueText)) return Gender.MALE

        val cleanName = speakerName.trim().lowercase()
            .replace(Regex("[^\\p{L}\\s-]"), "")
            .trim()

        if (cleanName.isNotEmpty()) {
            val words = cleanName.split(Regex("\\s+"))
            if (words.any { it in FEMALE_TITLES_AND_ROLES }) return Gender.FEMALE
            if (words.any { it in MALE_TITLES_AND_ROLES }) return Gender.MALE
            if (cleanName.endsWith("-тян") || cleanName.endsWith("chan")) return Gender.FEMALE
            if (cleanName.endsWith("-кун") || cleanName.endsWith("kun")) return Gender.MALE

            val firstWord = words.first()
            // Male exceptions ending in -а/-я in Russian/Japanese
            val maleAExceptions = setOf(
                "лука", "никита", "илья", "фома", "кузьма", "савва", "добрыня", "сома", "сора",
                "кота", "кента", "рёта", "акира", "казуя", "такуя", "джошуа", "миллига"
            )
            if (firstWord in maleAExceptions) return Gender.MALE

            if (firstWord.endsWith("а") || firstWord.endsWith("я") || firstWord.endsWith("ия") ||
                firstWord.endsWith("на") || firstWord.endsWith("ка") || firstWord.endsWith("ша") ||
                firstWord.endsWith("ла") || firstWord.endsWith("ра")
            ) {
                return Gender.FEMALE
            }
        }

        return when (fallbackPersona) {
            "PROTAGONIST_FEMALE", "YOUNG_GIRL", "ROYAL_QUEEN", "TSUNDERE", "CHEERFUL_FAIRY", "ANGELIC_DIVINE" -> Gender.FEMALE
            "CYBORG_ROBOT" -> Gender.NEUTRAL
            else -> Gender.MALE
        }
    }

    /**
     * Resolves or deterministically creates and persists a complete studio voice profile
     * (persona, neural voice actor, pitch offset, rate offset, formant timbre multiplier, and EQ preset)
     * for any speaker in the game.
     */
    @Synchronized
    fun resolveSpeakerVoiceProfile(
        context: Context?,
        speakerName: String,
        dialogueText: String,
        fallbackPersona: String
    ): SpeakerVoiceProfile {
        val rawSpeaker = speakerName.trim()
        val canonicalKey = normalizeSpeakerKey(rawSpeaker)

        // 1. Named speaker: check persistent cache first!
        if (canonicalKey.isNotBlank()) {
            speakerProfileCache[canonicalKey]?.let { existing ->
                lastActiveProfile = existing
                previousSpeakerWasMale = existing.gender != Gender.FEMALE
                return existing
            }

            // Create deterministic studio profile for this named character
            val entity = findEntity(rawSpeaker)
            val gender = inferGender(rawSpeaker, dialogueText, entity?.defaultPersona ?: fallbackPersona)
            val assignedPersona = entity?.defaultPersona ?: refinePersonaByGenderAndRole(rawSpeaker, gender, fallbackPersona)
            val profile = createDeterministicProfile(
                speakerKey = canonicalKey,
                displayName = rawSpeaker,
                gender = gender,
                persona = assignedPersona,
                entity = entity
            )
            speakerProfileCache[canonicalKey] = profile
            speakerPersonaCache[canonicalKey] = profile.persona
            lastActiveProfile = profile
            previousSpeakerWasMale = profile.gender != Gender.FEMALE
            if (context != null) {
                saveCurrentGameCast(context)
            }
            Log.i(
                TAG,
                "Registered persistent studio voice for [$rawSpeaker]: persona=${profile.persona}, actor=${profile.voiceActorIndex}, " +
                        "pitch=${profile.pitchHzOffset}Hz, rate=${profile.ratePercentOffset}%, formant=${profile.timbrePitchMultiplier}, eq=${profile.eqPreset}"
            )
            return profile
        }

        // 2. Unnamed line: check if a known character is mentioned or implied
        val entityInText = findEntity(dialogueText)
        if (entityInText != null) {
            val entityKey = normalizeSpeakerKey(entityInText.name)
            val existing = speakerProfileCache[entityKey] ?: createDeterministicProfile(
                speakerKey = entityKey,
                displayName = entityInText.name,
                gender = entityInText.gender,
                persona = entityInText.defaultPersona,
                entity = entityInText
            ).also {
                speakerProfileCache[entityKey] = it
                if (context != null) saveCurrentGameCast(context)
            }
            recordSpeaker(entityInText)
            lastActiveProfile = existing
            return existing
        }

        // 3. Check grammatical self-reference ("я пришла" vs "я пришёл") or alternating dialogue turn
        val grammarGender = when {
            FEMALE_SELF_GRAMMAR.containsMatchIn(dialogueText) -> Gender.FEMALE
            MALE_SELF_GRAMMAR.containsMatchIn(dialogueText) -> Gender.MALE
            else -> null
        }

        val effectivePersona = when {
            grammarGender == Gender.FEMALE -> if (fallbackPersona in setOf("YOUNG_GIRL", "ROYAL_QUEEN", "TSUNDERE", "CHEERFUL_FAIRY")) fallbackPersona else "PROTAGONIST_FEMALE"
            grammarGender == Gender.MALE -> if (fallbackPersona != "NARRATOR" && fallbackPersona != "PROTAGONIST_FEMALE") fallbackPersona else "PROTAGONIST_MALE"
            else -> getNextTurnPersona(dialogueText, fallbackPersona)
        }

        val effectiveGender = grammarGender ?: inferGender("", dialogueText, effectivePersona)
        val syntheticKey = "anon_${effectivePersona.lowercase()}_${if (effectiveGender == Gender.FEMALE) "f" else "m"}"
        return createDeterministicProfile(
            speakerKey = syntheticKey,
            displayName = effectivePersona,
            gender = effectiveGender,
            persona = effectivePersona,
            entity = null
        ).also {
            lastActiveProfile = it
        }
    }

    private fun normalizeSpeakerKey(name: String): String {
        return name.trim().lowercase()
            .replace(Regex("^[\\[(«\"'【]+|[\\])»\"'】:\\-\\u2014]+$"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun refinePersonaByGenderAndRole(speakerName: String, gender: Gender, fallbackPersona: String): String {
        val lower = speakerName.lowercase()
        if (fallbackPersona != "NARRATOR" && fallbackPersona != "PROTAGONIST_MALE" && fallbackPersona != "PROTAGONIST_FEMALE") {
            return fallbackPersona
        }
        return when {
            lower.contains("детектив") || lower.contains("инспектор") || lower.contains("профессор") || lower.contains("доктор") ->
                if (gender == Gender.FEMALE) "ROYAL_QUEEN" else "GENTLEMAN_SCHOLAR"
            lower.contains("капитан") || lower.contains("сержант") || lower.contains("офицер") || lower.contains("страж") || lower.contains("солдат") ->
                "SOLDIER"
            lower.contains("король") || lower.contains("босс") || lower.contains("генерал") || lower.contains("лорд") ->
                "VILLAIN_BOSS"
            lower.contains("королева") || lower.contains("принцесса") || lower.contains("леди") || lower.contains("госпожа") ->
                "ROYAL_QUEEN"
            lower.contains("дед") || lower.contains("старик") || lower.contains("старейшина") || lower.contains("мудрец") ->
                "WISE_ELDER"
            lower.contains("мальчик") || lower.contains("парен") || lower.contains("малыш") ->
                "YOUNG_BOY"
            lower.contains("девочка") || lower.contains("малышка") || lower.contains("сестр") ->
                "YOUNG_GIRL"
            lower.contains("торговец") || lower.contains("продавец") || lower.contains("трактирщик") ->
                "MERCHANT"
            lower.contains("робот") || lower.contains("система") || lower.contains("терминал") ->
                "CYBORG_ROBOT"
            gender == Gender.FEMALE -> "PROTAGONIST_FEMALE"
            else -> "PROTAGONIST_MALE"
        }
    }

    private fun createDeterministicProfile(
        speakerKey: String,
        displayName: String,
        gender: Gender,
        persona: String,
        entity: CharacterEntity?
    ): SpeakerVoiceProfile {
        val hash = stableHash(speakerKey)
        val actorIdx = if (entity != null && entity.preferredActorIndex >= 0) {
            entity.preferredActorIndex
        } else {
            abs(hash) % 3
        }

        // Base acoustic coordinates by persona
        val (basePitchHz, baseRatePct, baseFormant, defaultEq) = when (persona) {
            "HERO_DARK_VIGILANTE" -> Quad(-18, -8, 0.87f, TimbreEqPreset.DARK_CHEST_BARITONE)
            "VILLAIN_BOSS" -> Quad(-28, -12, 0.81f, TimbreEqPreset.SUB_ABYSS_BOSS)
            "VILLAIN_MANIC" -> Quad(22, 20, 1.12f, TimbreEqPreset.CRISP_LEAD_TENOR)
            "DEEP_DEMON" -> Quad(-36, -18, 0.78f, TimbreEqPreset.SUB_ABYSS_BOSS)
            "WISE_ELDER" -> Quad(-14, -10, 0.89f, TimbreEqPreset.VELVET_ROYAL_ALTO)
            "YOUNG_BOY" -> Quad(24, 12, 1.15f, TimbreEqPreset.BRIGHT_YOUTH_CRYSTAL)
            "YOUNG_GIRL" -> Quad(26, 10, 1.14f, TimbreEqPreset.BRIGHT_YOUTH_CRYSTAL)
            "ROYAL_QUEEN" -> Quad(2, -2, 0.97f, TimbreEqPreset.VELVET_ROYAL_ALTO)
            "MERCHANT" -> Quad(8, 14, 1.03f, TimbreEqPreset.STUDIO_CONDENSER)
            "SOLDIER" -> Quad(-10, 4, 0.91f, TimbreEqPreset.DARK_CHEST_BARITONE)
            "CYBORG_ROBOT" -> Quad(-16, 6, 0.89f, TimbreEqPreset.RADIO_CYBORG_COMMS)
            "TSUNDERE" -> Quad(16, 14, 1.07f, TimbreEqPreset.CRISP_LEAD_TENOR)
            "WHISPER_MYSTERIOUS" -> Quad(-6, -16, 0.94f, TimbreEqPreset.ETHEREAL_HALL_SPIRIT)
            "CHEERFUL_FAIRY" -> Quad(34, 18, 1.18f, TimbreEqPreset.BRIGHT_YOUTH_CRYSTAL)
            "PIRATE" -> Quad(-4, 12, 0.96f, TimbreEqPreset.DARK_CHEST_BARITONE)
            "MAD_SCIENTIST" -> Quad(20, 18, 1.09f, TimbreEqPreset.CRISP_LEAD_TENOR)
            "GENTLEMAN_SCHOLAR" -> Quad(-6, -4, 0.94f, TimbreEqPreset.VELVET_ROYAL_ALTO)
            "GHOST_ETHEREAL" -> Quad(10, -20, 1.05f, TimbreEqPreset.ETHEREAL_HALL_SPIRIT)
            "KNIGHT_WARRIOR" -> Quad(-12, -2, 0.91f, TimbreEqPreset.DARK_CHEST_BARITONE)
            "COMEDY_GOOFY" -> Quad(24, 20, 1.13f, TimbreEqPreset.BRIGHT_YOUTH_CRYSTAL)
            "ANGELIC_DIVINE" -> Quad(12, -6, 1.04f, TimbreEqPreset.ETHEREAL_HALL_SPIRIT)
            "PROTAGONIST_FEMALE" -> Quad(8, 4, 1.03f, TimbreEqPreset.STUDIO_CONDENSER)
            "NARRATOR" -> Quad(0, 0, 1.00f, TimbreEqPreset.STUDIO_CONDENSER)
            else -> Quad(4, 4, 1.01f, TimbreEqPreset.CRISP_LEAD_TENOR)
        }

        // Deterministic per-character micro-variation so no two NPCs sound identical
        val pitchDelta = ((abs(hash shr 3) % 19) - 9) // -9..+9 Hz
        val rateDelta = ((abs(hash shr 7) % 13) - 6)  // -6..+6 %
        val formantDelta = (((abs(hash shr 11) % 13) - 6) * 0.01f) // -0.06f..+0.06f

        var finalPitchHz = (entity?.customPitchOffsetHz ?: (basePitchHz + pitchDelta)).coerceIn(-44, 44)
        val finalRatePct = (entity?.customRateOffsetPercent ?: (baseRatePct + rateDelta)).coerceIn(-22, 28)
        var finalFormant = (entity?.customTimbreMultiplier ?: (baseFormant + formantDelta)).coerceIn(0.78f, 1.24f)
        val finalEq = entity?.customEqPreset ?: defaultEq

        // Anti-collision timbre separation against the previous speaker in the scene
        val prev = lastActiveProfile
        if (prev != null && prev.speakerKey != speakerKey && prev.gender == gender) {
            if (abs(finalPitchHz - prev.pitchHzOffset) < 7) {
                finalPitchHz = if (finalPitchHz >= prev.pitchHzOffset) {
                    (prev.pitchHzOffset + 10).coerceAtMost(42)
                } else {
                    (prev.pitchHzOffset - 10).coerceAtLeast(-42)
                }
            }
            if (abs(finalFormant - prev.timbrePitchMultiplier) < 0.04f) {
                finalFormant = if (finalFormant >= prev.timbrePitchMultiplier) {
                    (prev.timbrePitchMultiplier + 0.06f).coerceAtMost(1.22f)
                } else {
                    (prev.timbrePitchMultiplier - 0.06f).coerceAtLeast(0.80f)
                }
            }
        }

        return SpeakerVoiceProfile(
            speakerKey = speakerKey,
            displayName = displayName,
            gender = gender,
            persona = persona,
            voiceActorIndex = actorIdx,
            pitchHzOffset = finalPitchHz,
            ratePercentOffset = finalRatePct,
            timbrePitchMultiplier = finalFormant,
            eqPreset = finalEq
        )
    }

    private data class Quad(val a: Int, val b: Int, val c: Float, val d: Int)

    private fun stableHash(input: String): Int {
        var h = 0x811c9dc5.toInt()
        for (ch in input) {
            h = h xor ch.code
            h *= 0x01000193
        }
        return h
    }

    /**
     * Retrieves or assigns a consistent persona for a given speaker tag/name.
     */
    fun getOrAssignSpeakerPersona(speakerName: String, fallbackPersona: String): String {
        val profile = resolveSpeakerVoiceProfile(null, speakerName, "", fallbackPersona)
        return profile.persona
    }

    fun getNextTurnPersona(text: String, detectedDirectly: String?): String {
        val entity = findEntity(text)
        if (entity != null) {
            recordSpeaker(entity)
            return entity.defaultPersona
        }

        if (FEMALE_SELF_GRAMMAR.containsMatchIn(text)) {
            previousSpeakerWasMale = false
            return "PROTAGONIST_FEMALE"
        }
        if (MALE_SELF_GRAMMAR.containsMatchIn(text)) {
            previousSpeakerWasMale = true
            return "PROTAGONIST_MALE"
        }

        if (detectedDirectly != null && detectedDirectly != "NARRATOR" && detectedDirectly != "NARRATOR_CHRONICLE") {
            lastActiveSpeaker = null
            return detectedDirectly
        }

        // Alternating dialogue heuristic
        if (text.startsWith("\u2014") || text.startsWith("-") || text.startsWith("\"") || text.startsWith("«")) {
            previousSpeakerWasMale = !previousSpeakerWasMale
            return if (previousSpeakerWasMale) "PROTAGONIST_MALE" else "PROTAGONIST_FEMALE"
        }

        val persona = lastActiveSpeaker?.defaultPersona ?: "NARRATOR"
        lastActiveSpeaker = null
        return persona
    }

    private const val MAX_DIALOGUE_HISTORY = 6
    private val dialogueHistory = ArrayDeque<String>()

    fun recordDialogueTurn(originalText: String, translatedText: String) {
        val cleanOrig = originalText.replace('\n', ' ').trim()
        val cleanTrans = translatedText.replace('\n', ' ').trim()
        if (cleanOrig.isBlank() || cleanTrans.isBlank()) return

        val entity = findEntity(cleanOrig) ?: findEntity(cleanTrans)
        if (entity != null) {
            recordSpeaker(entity)
        }

        val entry = "$cleanOrig => $cleanTrans"
        synchronized(dialogueHistory) {
            if (dialogueHistory.lastOrNull() != entry) {
                if (dialogueHistory.size >= MAX_DIALOGUE_HISTORY) {
                    dialogueHistory.removeFirst()
                }
                dialogueHistory.addLast(entry)
            }
        }
    }

    fun buildTranslationContextPrompt(): List<String> {
        val list = mutableListOf<String>()
        val spk = lastActiveSpeaker
        val speakerName = spk?.name?.ifBlank { null } ?: activeSpeakerName
        val gender = if (activeSpeakerGender != Gender.NEUTRAL) {
            activeSpeakerGender.name
        } else {
            spk?.gender?.name ?: "NEUTRAL"
        }

        if (speakerName.isNotBlank()) {
            list.add("Active speaker: $speakerName (gender: $gender)")
            if (gender == "FEMALE") {
                list.add("Localization rule: Active speaker is FEMALE. Translate first-person past tense verbs in Russian with female endings (e.g., 'я сказала', 'я поняла', 'я готова'). Do not use bracketed forms like 'понял(а)'.")
            } else if (gender == "MALE") {
                list.add("Localization rule: Active speaker is MALE. Translate first-person past tense verbs in Russian with male endings (e.g., 'я сказал', 'я понял', 'я готов').")
            }
        }
        synchronized(dialogueHistory) {
            list.addAll(dialogueHistory.takeLast(4))
        }
        return list
    }

    fun clearDialogueHistory() {
        synchronized(dialogueHistory) {
            dialogueHistory.clear()
        }
        lastActiveSpeaker = null
        lastActiveProfile = null
    }

    fun sanitizeTranslation(translatedText: String, targetLang: String = "ru"): String {
        var result = translatedText
        if (targetLang.lowercase().startsWith("ru")) {
            for ((regex, ru) in compiledGlossary) {
                result = result.replace(regex, ru)
            }
        }
        return result
    }
}
