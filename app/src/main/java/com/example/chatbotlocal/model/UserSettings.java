package com.example.chatbotlocal.model;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatDelegate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Paramètres utilisateur persistés localement (thème, langue, taille du texte,
 * confidentialité et verrouillage par code PIN).
 */
public class UserSettings {

    public static final int THEME_SYSTEM = 0;
    public static final int THEME_LIGHT = 1;
    public static final int THEME_DARK = 2;

    public static final int TEXT_SMALL = 0;
    public static final int TEXT_NORMAL = 1;
    public static final int TEXT_LARGE = 2;

    private static final String PREFS_NAME = "chatbot_local_settings";
    private static final String KEY_THEME = "theme_mode";
    private static final String KEY_LANGUAGE = "language_code";
    private static final String KEY_TEXT_SIZE = "text_size_scale";
    private static final String KEY_PIN_ENABLED = "pin_enabled";
    private static final String KEY_PIN_HASH = "pin_hash";
    private static final String KEY_AUTO_SUMMARIZE = "auto_summarize";
    private static final String KEY_SKIP_MODEL_SETUP = "skip_model_setup";

    // Drapeau en mémoire pour ne demander le PIN qu'au lancement ou après verrouillage
    private static volatile boolean sessionUnlocked = false;

    private final SharedPreferences prefs;

    public UserSettings(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public int getThemeMode() {
        return prefs.getInt(KEY_THEME, THEME_SYSTEM);
    }

    public void setThemeMode(int themeMode) {
        prefs.edit().putInt(KEY_THEME, themeMode).apply();
        applyTheme(themeMode);
    }

    public void applySavedTheme() {
        applyTheme(getThemeMode());
    }

    public static void applyTheme(int themeMode) {
        switch (themeMode) {
            case THEME_LIGHT:
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
                break;
            case THEME_DARK:
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
                break;
            case THEME_SYSTEM:
            default:
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
                break;
        }
    }

    public String getLanguageCode() {
        return prefs.getString(KEY_LANGUAGE, "fr");
    }

    public void setLanguageCode(String languageCode) {
        prefs.edit().putString(KEY_LANGUAGE, languageCode).apply();
    }

    public int getTextSizeScale() {
        return prefs.getInt(KEY_TEXT_SIZE, TEXT_NORMAL);
    }

    public void setTextSizeScale(int scale) {
        prefs.edit().putInt(KEY_TEXT_SIZE, scale).apply();
    }

    public float getMessageTextSizeSp() {
        switch (getTextSizeScale()) {
            case TEXT_SMALL:
                return 13f;
            case TEXT_LARGE:
                return 17f;
            case TEXT_NORMAL:
            default:
                return 15f;
        }
    }

    public boolean isAutoSummarize() {
        return prefs.getBoolean(KEY_AUTO_SUMMARIZE, true);
    }

    public void setAutoSummarize(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_SUMMARIZE, enabled).apply();
    }

    public boolean isSkipModelSetup() {
        return prefs.getBoolean(KEY_SKIP_MODEL_SETUP, false);
    }

    public void setSkipModelSetup(boolean skip) {
        prefs.edit().putBoolean(KEY_SKIP_MODEL_SETUP, skip).apply();
    }

    public boolean isPinEnabled() {
        return prefs.getBoolean(KEY_PIN_ENABLED, false) && hasPinConfigured();
    }

    public boolean hasPinConfigured() {
        String hash = prefs.getString(KEY_PIN_HASH, "");
        return hash != null && !hash.isEmpty();
    }

    public void setPin(String rawPin) {
        String hash = sha256(rawPin);
        prefs.edit()
                .putString(KEY_PIN_HASH, hash)
                .putBoolean(KEY_PIN_ENABLED, true)
                .apply();
        sessionUnlocked = true;
    }

    public void disablePin() {
        prefs.edit()
                .putBoolean(KEY_PIN_ENABLED, false)
                .remove(KEY_PIN_HASH)
                .apply();
        sessionUnlocked = true;
    }

    public boolean verifyPin(String rawPin) {
        if (rawPin == null || !hasPinConfigured()) {
            return false;
        }
        String expected = prefs.getString(KEY_PIN_HASH, "");
        return expected.equals(sha256(rawPin));
    }

    public static boolean isSessionUnlocked() {
        return sessionUnlocked;
    }

    public static void setSessionUnlocked(boolean unlocked) {
        sessionUnlocked = unlocked;
    }

    private static String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] encoded = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : encoded) {
                String h = Integer.toHexString(0xff & b);
                if (h.length() == 1) {
                    hex.append('0');
                }
                hex.append(h);
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            return String.valueOf(input.hashCode());
        }
    }
}
