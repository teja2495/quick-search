package com.tk.quicksearch.search.voiceSearch.tinyAsr

import java.util.Locale

/** A gzipped file in the model repository. [sha256] and [downloadBytes] are of the gzipped file. */
internal data class TinyAsrFile(
    val name: String,
    val downloadBytes: Long,
    val sha256: String,
) {
    val url: String get() = "${TinyAsrModels.BASE_URL}/$name.gz"
}

/** A speech model for one or more languages; a session listens in exactly one of them. */
internal data class TinyAsrModel(
    val file: TinyAsrFile,
    val languages: List<String>,
)

/** A language the user speaks, and the model that listens in it. */
internal data class TinyAsrLanguage(
    val code: String,
    val model: TinyAsrModel,
)

/**
 * TinyASR's downloadable models (Apache-2.0), pinned to one revision of the repository. Update the
 * revision and checksums together with the library's source revision in `native/tinyasr/build.sh`.
 */
internal object TinyAsrModels {
    private const val REVISION = "0b8ad96c026b90e3d47e20fa2b3d7b0c87a68239"
    const val BASE_URL = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/$REVISION/models"

    /** Files of another revision are never mixed with this one's. */
    const val FOLDER = "tinyasr-0b8ad96c"

    /** Silero VAD (MIT), which finds the speech in the audio for every model. */
    val VOICE_DETECTOR =
        TinyAsrFile(
            name = "silero_vad.onnx",
            downloadBytes = 1_936_861L,
            sha256 = "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13",
        )

    /** Hears which language is spoken. Only needed for more than one language. */
    val LANGUAGE_DETECTOR =
        TinyAsrFile(
            name = "tinylid.bin",
            downloadBytes = 3_877_996L,
            sha256 = "40237963d6012b31ac8a62a3efe887f0a1a1a07ed6dd99bf0b3e48b739029876",
        )

    // The first model with a language is used for it, unless another one is needed anyway.
    val MODELS: List<TinyAsrModel> =
        listOf(
            model("en-ru-uk", 33_400_935L, "5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53"),
            model("en-es-it-pt", 32_201_841L, "7f2dcfcf16abd076769291aff538afa48ae08697c1ec69b90c7b9896f28b2e20"),
            model("fr-de", 32_274_593L, "bad824503ae2250abab9004e36e863746e540209e01200a2294314e185a6b226"),
            model("hi-mr-ur", 31_845_582L, "e3e961db0dfb0fc7508b70015280a1e7aae97d5a458840ca08b7d475e59a94ed"),
            model("ar", 31_288_180L, "ab77dcb6a17fd2b4b0d0ecf1534f6b1147ab28dbabcd6e5a4c4340bdd5eeb4e3"),
            model("bn", 35_834_382L, "acf676cdf33b97072f83224a5af7af105f1a4d86d7e448b6a4afc5d387cba791"),
            model("el", 35_845_004L, "d3f8672c1908d2bcc34c92ee33b32ea89deea0c0e94559b923d5b4a7f3cc2361"),
            model("id-ms", 31_307_736L, "5f4dc3a9a59b4ffbac3dfcef3cbd487c1859cb3967f38c1400e7a85230ae7eac"),
            model("ja", 38_764_152L, "a45ae9ceefd835f445129186d305162ee40a2c7603b2c8bd762e4a51cbb303d7"),
            model("ko", 37_771_646L, "90628502ceb88b0d06f7d47a0d01f2a2c5be7ff5df940050c8a58837396a24f0"),
            model("nl-sv-no-da-is-af", 38_278_216L, "f3953e13b986071c11fc333ae6d9ca973fc0a67e9364fb5203e4ac7082e8d234"),
            model("pl-cs-sk", 31_813_763L, "66ecf9a7b787e9dc77e8b1eb56357e38f309101ea8c531825b34961f8da891fd"),
            model("ta-te-kn-ml", 38_749_394L, "650a602c38c3472f0edc7aed79419fa059dc1b8887dc2e49e2333503add04853"),
            model("th-lo", 36_804_870L, "0293cfe94a3a344c308365e348570427d6436f7bcc737da961d69eedc4c2b7d8"),
            model("tr-az", 31_313_496L, "8c24de3262e4615cb0734a32be7ebf9e48eaddf60d9a9bfd4f95d16bb0691a78"),
            model("vi", 36_794_068L, "57435cb0ccc03aabd571b15fe550dcb5474f7abc75d4e7f541aaa7d5cf6d25fe"),
            model("zh", 37_248_428L, "533cd1ccf30fc6f4e0308dfa81f80f0323bacc51a927c1850a24e7a8e176bb59"),
            model("yue", 39_728_127L, "8e7cce5aed5c546930259bb7f0eb5073b72194c2a403775b5b30e00c32fec29e"),
            model("am", 36_730_123L, "51a75b6df8bdc1b1d220015c5a9849499dfe63b8e1c59b7e9d4fa5777f6bb827"),
            model("be", 36_771_925L, "550c75a2e67f7d9a8f9a294a30d174ea3d4e6823035ce7905581f034c406f744"),
            model("bg-sr-hr-bs-sl-mk", 36_792_910L, "5a0818f88129b4ca15a6e5684901329a056661d9b8b8025d69ac8bb242d9d189"),
            model("fa", 35_815_690L, "88dce8f9af55e337f325834222808017fe5764a35e5a8ac52375b4779808e71f"),
            model("gu-bn-pa-si-or-as", 38_290_793L, "5199fb8981ed019731d7baa1b078043607814b9c10ee76f0ef741a4583d9c83d"),
            model("he", 37_799_563L, "dcda824d137c690816796803af6dfccaab82beb3a1d9387e446803b12aa2d365"),
            model("hu-fi-et", 37_774_766L, "1a9748a89206e1dd0d34111d36e9c26e6ce81118da9258287601adcaaebca353"),
            model("ka-hy", 36_813_389L, "28977ea8f4dae34968e1bc8f717dc8c34773fdbad97e5991c4fa369e22e5d73b"),
            model("kk-ky", 37_766_858L, "9af0bc3bb49824d7c5e02a9f81118b19d5d8984af75479a8ab18e8e0ccc7bd12"),
            model("lt-lv", 36_807_639L, "908d833e27a77289c20ff114b9567e45836d33eb7b79af037df649906b7d6991"),
            model("ro-sq", 36_809_390L, "3ded1e7a2330cf38ebabbf1521d90f91ab6f3c32fbf01be009910fc190546d91"),
            model("uz", 34_192_838L, "28593eb4d94907077162a508c3953913e25ee1ae7e1c49888812e86e4a955546"),
            model(
                "ku",
                36_787_158L,
                "142e1985f19571e75761fecd7d40d27d67f6c21090e4245cdebbb28205b08ae8",
                languages = listOf("ku", "ckb"),
            ),
            model("mn", 36_715_471L, "4ad0c074a4996f2e7de27a96504b5967fb53dc218b1c701c7c7b34d87f50f295"),
            model("my", 35_838_550L, "d0deec7b8c745e5f66424c3b98e745d300b0c5f881372a040216dfcbdffda7ce"),
            model("tg", 36_742_394L, "362f72d70df36b7c7dfeb78b440165d2c3035468dcb39eed0997aa371ebe2f69"),
            model("tk", 36_778_359L, "17c8a03f92f6a80f3d20536fea81b685b8fe801f7b2226c767cf0f27fb27c967"),
            model("tt-ba", 37_754_681L, "3417ec872ce7cd9fff0935534a01d788d05b66d5c3e1b6c84f2b46d020442052"),
            // Its English isn't offered: the first two models have it.
            model(
                "en-km",
                30_127_841L,
                "3c967ecf85208ef859f8610084df306b844f01a82f072aeda1413f960774d590",
                languages = listOf("km"),
            ),
        )

    /** Every language that can be chosen. */
    val LANGUAGES: List<String> = MODELS.flatMap { it.languages }.distinct()

    /** The language in [LANGUAGES] for a tag such as "pt-BR", or null when TinyASR doesn't have it. */
    fun languageFor(languageTag: String): String? = primaryLanguage(languageTag).takeIf { it in LANGUAGES }

    /** The models for [languages], sharing downloads where one model has several of them. */
    fun choose(languages: List<String>): List<TinyAsrLanguage> {
        val options = languages.distinct().associateWith { code -> MODELS.filter { code in it.languages } }
        val required = options.values.mapNotNull { it.singleOrNull() }.toSet()
        return options.mapNotNull { (code, models) ->
            (models.firstOrNull { it in required } ?: models.firstOrNull())?.let { TinyAsrLanguage(code, it) }
        }
    }

    /** Every model that has [language], the chosen one first. */
    fun modelsFor(language: TinyAsrLanguage): List<TinyAsrModel> =
        listOf(language.model) + MODELS.filter { language.code in it.languages && it != language.model }

    /** Everything to download to listen in [languages]. */
    fun filesFor(languages: List<TinyAsrLanguage>): List<TinyAsrFile> =
        buildList {
            if (languages.isEmpty()) return@buildList
            add(VOICE_DETECTOR)
            addAll(languages.map { it.model.file }.distinct())
            if (languages.size > 1) add(LANGUAGE_DETECTOR)
        }

    /** What the language detector calls one of [LANGUAGES]. */
    fun detectorCode(language: String): String = KURDISH_CODES[language] ?: language

    /**
     * Which of a model's own [codes] to listen in for [languageTag]: the exact one, else the same
     * language in another region or script.
     */
    fun languageCode(codes: List<String>, languageTag: String): String? {
        val language = primaryLanguage(languageTag)
        val variant =
            KURDISH_CODES[language]
                ?: "zh-Hant".takeIf { language == "zh" && TRADITIONAL_CHINESE.containsMatchIn(languageTag) }
        return codes.firstOrNull { it.equals(variant, ignoreCase = true) }
            ?: codes.firstOrNull { it.equals(languageTag, ignoreCase = true) }
            ?: codes.firstOrNull { it.equals(language, ignoreCase = true) }
            ?: codes.firstOrNull { primaryLanguage(it) == language }
    }

    /** Java keeps old codes for some languages, and Norwegian is "no" in the models. */
    private fun primaryLanguage(languageTag: String): String =
        when (val language = languageTag.substringBefore('-').substringBefore('_').lowercase(Locale.ROOT)) {
            "in" -> "id"
            "iw" -> "he"
            "nb", "nn" -> "no"
            else -> language
        }

    private fun model(
        name: String,
        downloadBytes: Long,
        sha256: String,
        languages: List<String> = name.split('-'),
    ) = TinyAsrModel(
        file = TinyAsrFile(name = "$name.tzf", downloadBytes = downloadBytes, sha256 = sha256),
        languages = languages,
    )

    /** TinyASR treats Kurmanji and Sorani as variants; Android has a language code for each. */
    private val KURDISH_CODES = mapOf("ku" to "ku-Kurmanji", "ckb" to "ku-Sorani")
    private val TRADITIONAL_CHINESE = Regex("[-_](Hant|TW|HK|MO)\\b", RegexOption.IGNORE_CASE)
}
