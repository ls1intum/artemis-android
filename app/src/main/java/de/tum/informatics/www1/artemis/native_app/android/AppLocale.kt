package de.tum.informatics.www1.artemis.native_app.android

import android.content.res.Resources
import java.util.Locale

/**
 * Lets everything that formats dates, relative times and numbers use English words with the region of the device, as on
 * iOS. The texts of the app are English only, but formatters follow the default locale of the process.
 */
internal fun useEnglishWithRegionOfDevice() {
    // The resources of the app only know the languages of the app, the ones of the system know the setting of the device.
    val deviceLocale = Resources.getSystem().configuration.locales[0]
    val isEnglish = deviceLocale.language == Locale.ENGLISH.language
    Locale.setDefault(if (isEnglish) deviceLocale else Locale(Locale.ENGLISH.language, deviceLocale.country))
}
