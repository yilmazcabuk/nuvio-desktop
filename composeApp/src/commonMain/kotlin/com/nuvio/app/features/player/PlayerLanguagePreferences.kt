package com.nuvio.app.features.player

import androidx.compose.runtime.Composable
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.lang_afrikaans
import nuvio.composeapp.generated.resources.lang_albanian
import nuvio.composeapp.generated.resources.lang_amharic
import nuvio.composeapp.generated.resources.lang_arabic
import nuvio.composeapp.generated.resources.lang_armenian
import nuvio.composeapp.generated.resources.lang_azerbaijani
import nuvio.composeapp.generated.resources.lang_basque
import nuvio.composeapp.generated.resources.lang_belarusian
import nuvio.composeapp.generated.resources.lang_bengali
import nuvio.composeapp.generated.resources.lang_bosnian
import nuvio.composeapp.generated.resources.lang_bulgarian
import nuvio.composeapp.generated.resources.lang_burmese
import nuvio.composeapp.generated.resources.lang_catalan
import nuvio.composeapp.generated.resources.lang_chinese
import nuvio.composeapp.generated.resources.lang_chinese_simplified
import nuvio.composeapp.generated.resources.lang_chinese_traditional
import nuvio.composeapp.generated.resources.lang_croatian
import nuvio.composeapp.generated.resources.lang_czech
import nuvio.composeapp.generated.resources.lang_danish
import nuvio.composeapp.generated.resources.lang_dutch
import nuvio.composeapp.generated.resources.lang_english
import nuvio.composeapp.generated.resources.lang_estonian
import nuvio.composeapp.generated.resources.lang_filipino
import nuvio.composeapp.generated.resources.lang_finnish
import nuvio.composeapp.generated.resources.lang_french
import nuvio.composeapp.generated.resources.lang_galician
import nuvio.composeapp.generated.resources.lang_georgian
import nuvio.composeapp.generated.resources.lang_german
import nuvio.composeapp.generated.resources.lang_greek
import nuvio.composeapp.generated.resources.lang_gujarati
import nuvio.composeapp.generated.resources.lang_hebrew
import nuvio.composeapp.generated.resources.lang_hindi
import nuvio.composeapp.generated.resources.lang_hungarian
import nuvio.composeapp.generated.resources.lang_icelandic
import nuvio.composeapp.generated.resources.lang_indonesian
import nuvio.composeapp.generated.resources.lang_irish
import nuvio.composeapp.generated.resources.lang_italian
import nuvio.composeapp.generated.resources.lang_japanese
import nuvio.composeapp.generated.resources.lang_kannada
import nuvio.composeapp.generated.resources.lang_kazakh
import nuvio.composeapp.generated.resources.lang_khmer
import nuvio.composeapp.generated.resources.lang_korean
import nuvio.composeapp.generated.resources.lang_lao
import nuvio.composeapp.generated.resources.lang_latvian
import nuvio.composeapp.generated.resources.lang_lithuanian
import nuvio.composeapp.generated.resources.lang_macedonian
import nuvio.composeapp.generated.resources.lang_malay
import nuvio.composeapp.generated.resources.lang_malayalam
import nuvio.composeapp.generated.resources.lang_maltese
import nuvio.composeapp.generated.resources.lang_marathi
import nuvio.composeapp.generated.resources.lang_mongolian
import nuvio.composeapp.generated.resources.lang_nepali
import nuvio.composeapp.generated.resources.lang_norwegian
import nuvio.composeapp.generated.resources.lang_persian
import nuvio.composeapp.generated.resources.lang_polish
import nuvio.composeapp.generated.resources.lang_portuguese_brazil
import nuvio.composeapp.generated.resources.lang_portuguese_portugal
import nuvio.composeapp.generated.resources.lang_punjabi
import nuvio.composeapp.generated.resources.lang_romanian
import nuvio.composeapp.generated.resources.lang_russian
import nuvio.composeapp.generated.resources.lang_serbian
import nuvio.composeapp.generated.resources.lang_sinhala
import nuvio.composeapp.generated.resources.lang_slovak
import nuvio.composeapp.generated.resources.lang_slovenian
import nuvio.composeapp.generated.resources.lang_spanish
import nuvio.composeapp.generated.resources.lang_spanish_latin_america
import nuvio.composeapp.generated.resources.lang_swahili
import nuvio.composeapp.generated.resources.lang_swedish
import nuvio.composeapp.generated.resources.lang_tamil
import nuvio.composeapp.generated.resources.lang_telugu
import nuvio.composeapp.generated.resources.lang_thai
import nuvio.composeapp.generated.resources.lang_turkish
import nuvio.composeapp.generated.resources.lang_ukrainian
import nuvio.composeapp.generated.resources.lang_urdu
import nuvio.composeapp.generated.resources.lang_uzbek
import nuvio.composeapp.generated.resources.lang_vietnamese
import nuvio.composeapp.generated.resources.lang_welsh
import nuvio.composeapp.generated.resources.lang_zulu
import nuvio.composeapp.generated.resources.settings_playback_option_default
import nuvio.composeapp.generated.resources.settings_playback_option_device_language
import nuvio.composeapp.generated.resources.settings_playback_option_forced
import nuvio.composeapp.generated.resources.settings_playback_option_none
import nuvio.composeapp.generated.resources.settings_playback_option_original
import nuvio.composeapp.generated.resources.subtitle_language_unknown
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

data class LanguagePreferenceOption(
    val code: String,
    val labelRes: StringResource,
)

val AvailableLanguageOptions: List<LanguagePreferenceOption> = PlaybackLanguage.entries.map { language ->
    val label = when (language) {
        PlaybackLanguage.AFRIKAANS -> Res.string.lang_afrikaans
        PlaybackLanguage.ALBANIAN -> Res.string.lang_albanian
        PlaybackLanguage.AMHARIC -> Res.string.lang_amharic
        PlaybackLanguage.ARABIC -> Res.string.lang_arabic
        PlaybackLanguage.ARMENIAN -> Res.string.lang_armenian
        PlaybackLanguage.AZERBAIJANI -> Res.string.lang_azerbaijani
        PlaybackLanguage.BASQUE -> Res.string.lang_basque
        PlaybackLanguage.BELARUSIAN -> Res.string.lang_belarusian
        PlaybackLanguage.BENGALI -> Res.string.lang_bengali
        PlaybackLanguage.BOSNIAN -> Res.string.lang_bosnian
        PlaybackLanguage.BULGARIAN -> Res.string.lang_bulgarian
        PlaybackLanguage.BURMESE -> Res.string.lang_burmese
        PlaybackLanguage.CATALAN -> Res.string.lang_catalan
        PlaybackLanguage.CHINESE -> Res.string.lang_chinese
        PlaybackLanguage.CHINESE_SIMPLIFIED -> Res.string.lang_chinese_simplified
        PlaybackLanguage.CHINESE_TRADITIONAL -> Res.string.lang_chinese_traditional
        PlaybackLanguage.CROATIAN -> Res.string.lang_croatian
        PlaybackLanguage.CZECH -> Res.string.lang_czech
        PlaybackLanguage.DANISH -> Res.string.lang_danish
        PlaybackLanguage.DUTCH -> Res.string.lang_dutch
        PlaybackLanguage.ENGLISH -> Res.string.lang_english
        PlaybackLanguage.ESTONIAN -> Res.string.lang_estonian
        PlaybackLanguage.FILIPINO -> Res.string.lang_filipino
        PlaybackLanguage.FINNISH -> Res.string.lang_finnish
        PlaybackLanguage.FRENCH -> Res.string.lang_french
        PlaybackLanguage.GALICIAN -> Res.string.lang_galician
        PlaybackLanguage.GEORGIAN -> Res.string.lang_georgian
        PlaybackLanguage.GERMAN -> Res.string.lang_german
        PlaybackLanguage.GREEK -> Res.string.lang_greek
        PlaybackLanguage.GUJARATI -> Res.string.lang_gujarati
        PlaybackLanguage.HEBREW -> Res.string.lang_hebrew
        PlaybackLanguage.HINDI -> Res.string.lang_hindi
        PlaybackLanguage.HUNGARIAN -> Res.string.lang_hungarian
        PlaybackLanguage.ICELANDIC -> Res.string.lang_icelandic
        PlaybackLanguage.INDONESIAN -> Res.string.lang_indonesian
        PlaybackLanguage.IRISH -> Res.string.lang_irish
        PlaybackLanguage.ITALIAN -> Res.string.lang_italian
        PlaybackLanguage.JAPANESE -> Res.string.lang_japanese
        PlaybackLanguage.KANNADA -> Res.string.lang_kannada
        PlaybackLanguage.KAZAKH -> Res.string.lang_kazakh
        PlaybackLanguage.KHMER -> Res.string.lang_khmer
        PlaybackLanguage.KOREAN -> Res.string.lang_korean
        PlaybackLanguage.LAO -> Res.string.lang_lao
        PlaybackLanguage.LATVIAN -> Res.string.lang_latvian
        PlaybackLanguage.LITHUANIAN -> Res.string.lang_lithuanian
        PlaybackLanguage.MACEDONIAN -> Res.string.lang_macedonian
        PlaybackLanguage.MALAY -> Res.string.lang_malay
        PlaybackLanguage.MALAYALAM -> Res.string.lang_malayalam
        PlaybackLanguage.MALTESE -> Res.string.lang_maltese
        PlaybackLanguage.MARATHI -> Res.string.lang_marathi
        PlaybackLanguage.MONGOLIAN -> Res.string.lang_mongolian
        PlaybackLanguage.NEPALI -> Res.string.lang_nepali
        PlaybackLanguage.NORWEGIAN -> Res.string.lang_norwegian
        PlaybackLanguage.PUNJABI -> Res.string.lang_punjabi
        PlaybackLanguage.PERSIAN -> Res.string.lang_persian
        PlaybackLanguage.POLISH -> Res.string.lang_polish
        PlaybackLanguage.PORTUGUESE_PORTUGAL -> Res.string.lang_portuguese_portugal
        PlaybackLanguage.PORTUGUESE_BRAZIL -> Res.string.lang_portuguese_brazil
        PlaybackLanguage.ROMANIAN -> Res.string.lang_romanian
        PlaybackLanguage.RUSSIAN -> Res.string.lang_russian
        PlaybackLanguage.SERBIAN -> Res.string.lang_serbian
        PlaybackLanguage.SINHALA -> Res.string.lang_sinhala
        PlaybackLanguage.SLOVAK -> Res.string.lang_slovak
        PlaybackLanguage.SLOVENIAN -> Res.string.lang_slovenian
        PlaybackLanguage.SPANISH -> Res.string.lang_spanish
        PlaybackLanguage.SPANISH_LATIN_AMERICA -> Res.string.lang_spanish_latin_america
        PlaybackLanguage.SWAHILI -> Res.string.lang_swahili
        PlaybackLanguage.SWEDISH -> Res.string.lang_swedish
        PlaybackLanguage.TAMIL -> Res.string.lang_tamil
        PlaybackLanguage.TELUGU -> Res.string.lang_telugu
        PlaybackLanguage.THAI -> Res.string.lang_thai
        PlaybackLanguage.TURKISH -> Res.string.lang_turkish
        PlaybackLanguage.UKRAINIAN -> Res.string.lang_ukrainian
        PlaybackLanguage.URDU -> Res.string.lang_urdu
        PlaybackLanguage.UZBEK -> Res.string.lang_uzbek
        PlaybackLanguage.VIETNAMESE -> Res.string.lang_vietnamese
        PlaybackLanguage.WELSH -> Res.string.lang_welsh
        PlaybackLanguage.ZULU -> Res.string.lang_zulu
    }
    LanguagePreferenceOption(language.code, label)
}

// When several options normalize to the same code, the first one wins.
private val LanguageLabelResByNormalizedCode: Map<String, StringResource> by lazy {
    buildMap {
        AvailableLanguageOptions.forEach { option ->
            val normalized = normalizeLanguageCode(option.code) ?: return@forEach
            getOrPut(normalized) { option.labelRes }
        }
    }
}

internal fun languageLabelResForCode(code: String?): StringResource? {
    val normalized = normalizeLanguageCode(code) ?: return null
    return LanguageLabelResByNormalizedCode[normalized]
}

@Composable
fun languageLabelForCode(code: String?): String = when {
    code.isNullOrBlank() || code.equals(SubtitleLanguageOption.NONE, ignoreCase = true) ->
        stringResource(Res.string.settings_playback_option_none)
    code.equals(SubtitleLanguageOption.FORCED, ignoreCase = true) ->
        stringResource(Res.string.settings_playback_option_forced)
    code.equals(AudioLanguageOption.DEFAULT, ignoreCase = true) ->
        stringResource(Res.string.settings_playback_option_default)
    code.equals(AudioLanguageOption.DEVICE, ignoreCase = true) ||
        code.equals(SubtitleLanguageOption.DEVICE, ignoreCase = true) ->
        stringResource(Res.string.settings_playback_option_device_language)
    code.equals(AudioLanguageOption.ORIGINAL, ignoreCase = true) ->
        stringResource(Res.string.settings_playback_option_original)
    else -> languageLabelResForCode(code)?.let { stringResource(it) }
        ?: stringResource(Res.string.subtitle_language_unknown)
}

suspend fun getLanguageLabelForCode(code: String?): String = when {
    code.isNullOrBlank() || code.equals(SubtitleLanguageOption.NONE, ignoreCase = true) ->
        getString(Res.string.settings_playback_option_none)
    code.equals(SubtitleLanguageOption.FORCED, ignoreCase = true) ->
        getString(Res.string.settings_playback_option_forced)
    code.equals(AudioLanguageOption.DEFAULT, ignoreCase = true) ->
        getString(Res.string.settings_playback_option_default)
    code.equals(AudioLanguageOption.DEVICE, ignoreCase = true) ||
        code.equals(SubtitleLanguageOption.DEVICE, ignoreCase = true) ->
        getString(Res.string.settings_playback_option_device_language)
    code.equals(AudioLanguageOption.ORIGINAL, ignoreCase = true) ->
        getString(Res.string.settings_playback_option_original)
    else -> languageLabelResForCode(code)?.let { getString(it) }
        ?: getString(Res.string.subtitle_language_unknown)
}

internal expect object DeviceLanguagePreferences {
    fun preferredLanguageCodes(): List<String>
}
