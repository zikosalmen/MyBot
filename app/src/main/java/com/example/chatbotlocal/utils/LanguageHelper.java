package com.example.chatbotlocal.utils;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

/**
 * Utilitaire de gestion multilingue (français, anglais, arabe) 100% hors ligne.
 */
public class LanguageHelper {

    public static final String LANG_FR = "fr";
    public static final String LANG_EN = "en";
    public static final String LANG_AR = "ar";

    private LanguageHelper() {
    }

    public static void applyLanguage(String languageCode) {
        String safeCode = (languageCode != null && !languageCode.trim().isEmpty())
                ? languageCode.trim()
                : LANG_FR;
        LocaleListCompat locales = LocaleListCompat.forLanguageTags(safeCode);
        AppCompatDelegate.setApplicationLocales(locales);
    }
}
