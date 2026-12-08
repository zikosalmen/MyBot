package com.example.chatbotlocal.utils;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import com.example.chatbotlocal.R;

import java.util.ArrayList;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Gestionnaire vocal basse latence (« sans retard ») :
 * - Synthèse vocale (TTS) pré-chauffée avec sélection de la meilleure voix locale naturelle
 *   et lecture phrase par phrase en streaming pendant la génération du LLM.
 * - Reconnaissance vocale (STT) avec résultats partiels en temps réel et détection rapide de fin de phrase.
 */
public class VoiceAssistantManager {

    public interface VoiceListener {
        void onListeningStarted();
        void onRmsChanged(float rmsdB);
        void onPartialTranscript(String partialText);
        void onFinalTranscript(String finalText);
        void onSpeechError(int errorCode, String message);
        void onSpeakingStarted();
        void onSpeakingFinished();
    }

    private final Context appContext;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicInteger utteranceCounter = new AtomicInteger(0);

    private TextToSpeech tts;
    private volatile boolean ttsReady = false;
    private String preferredLanguageCode = LanguageHelper.LANG_FR;
    private Locale activeTtsLocale = Locale.FRENCH;

    private SpeechRecognizer speechRecognizer;
    private boolean isListening = false;
    private boolean isSpeaking = false;
    private int pendingUtterances = 0;
    private int spokenCursor = 0;
    private String lastDeliveredPartial = "";

    private VoiceListener listener;

    public VoiceAssistantManager(Context context, String languageCode) {
        this.appContext = context.getApplicationContext();
        this.preferredLanguageCode = languageCode != null ? languageCode : LanguageHelper.LANG_FR;
        initTts();
    }

    public void setListener(VoiceListener listener) {
        this.listener = listener;
    }

    public void setPreferredLanguageCode(String languageCode) {
        if (languageCode != null && !languageCode.isEmpty()) {
            this.preferredLanguageCode = languageCode;
            if (ttsReady) {
                applyBestVoice(resolveLocaleForCode(languageCode));
            }
        }
    }

    public boolean isListening() {
        return isListening;
    }

    public boolean isSpeaking() {
        return isSpeaking;
    }

    public static boolean isSpeechRecognitionAvailable(Context context) {
        return SpeechRecognizer.isRecognitionAvailable(context.getApplicationContext());
    }

    private void initTts() {
        tts = new TextToSpeech(appContext, status -> {
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true;
                applyBestVoice(resolveLocaleForCode(preferredLanguageCode));
                tts.setSpeechRate(1.03f);
                tts.setPitch(1.0f);
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override
                    public void onStart(String utteranceId) {
                        mainHandler.post(() -> {
                            boolean wasSpeaking = isSpeaking;
                            isSpeaking = true;
                            if (!wasSpeaking && listener != null) {
                                listener.onSpeakingStarted();
                            }
                        });
                    }

                    @Override
                    public void onDone(String utteranceId) {
                        mainHandler.post(() -> handleUtteranceEnded());
                    }

                    @Override
                    public void onError(String utteranceId) {
                        mainHandler.post(() -> handleUtteranceEnded());
                    }
                });
            }
        });
    }

    private void handleUtteranceEnded() {
        pendingUtterances = Math.max(0, pendingUtterances - 1);
        if (pendingUtterances == 0) {
            isSpeaking = false;
            if (listener != null) {
                listener.onSpeakingFinished();
            }
        }
    }

    private void applyBestVoice(Locale targetLocale) {
        if (tts == null || !ttsReady || targetLocale == null) {
            return;
        }
        if (activeTtsLocale != null
                && activeTtsLocale.getLanguage().equals(targetLocale.getLanguage())
                && tts.getVoice() != null) {
            return;
        }

        activeTtsLocale = targetLocale;
        tts.setLanguage(targetLocale);

        try {
            Set<Voice> voices = tts.getVoices();
            if (voices == null || voices.isEmpty()) {
                return;
            }
            Voice best = null;
            int bestScore = Integer.MIN_VALUE;
            String targetLang = targetLocale.getLanguage();

            for (Voice voice : voices) {
                if (voice.getLocale() == null || !targetLang.equals(voice.getLocale().getLanguage())) {
                    continue;
                }
                int score = 0;
                if (!voice.isNetworkConnectionRequired()) {
                    score += 40; // Zéro latence réseau
                }
                int quality = voice.getQuality();
                if (quality >= Voice.QUALITY_VERY_HIGH) {
                    score += 35;
                } else if (quality >= Voice.QUALITY_HIGH) {
                    score += 25;
                } else if (quality >= Voice.QUALITY_NORMAL) {
                    score += 15;
                }
                if (voice.getLatency() <= Voice.LATENCY_NORMAL) {
                    score += 10;
                }
                String name = voice.getName() != null ? voice.getName().toLowerCase(Locale.ROOT) : "";
                if (name.contains("local") || name.contains("neural") || name.contains("wavenet")) {
                    score += 8;
                }
                if (voice.getLocale().equals(targetLocale)) {
                    score += 5;
                }
                if (score > bestScore) {
                    bestScore = score;
                    best = voice;
                }
            }

            if (best != null) {
                tts.setVoice(best);
            }
        } catch (Exception ignored) {
            // Fallback sur la langue par défaut déjà appliquée via setLanguage().
        }
    }

    public void resetStreamingCursor() {
        spokenCursor = 0;
    }

    /**
     * Parle chaque phrase complète dès qu'elle est générée (streaming sans attendre la fin totale).
     */
    public void onStreamingToken(String fullPartialText) {
        if (!ttsReady || fullPartialText == null || fullPartialText.length() <= spokenCursor) {
            return;
        }

        String remaining = fullPartialText.substring(spokenCursor);
        int cutIndex = findSentenceBoundary(remaining);
        if (cutIndex <= 0) {
            return;
        }

        String sentence = remaining.substring(0, cutIndex);
        spokenCursor += cutIndex;
        enqueueCleanSpeech(sentence, false);
    }

    /**
     * Lit la fin de la réponse une fois la génération terminée.
     */
    public void flushStreamingEnd(String fullText) {
        if (!ttsReady || fullText == null) {
            if (pendingUtterances == 0 && listener != null) {
                listener.onSpeakingFinished();
            }
            return;
        }

        if (spokenCursor < fullText.length()) {
            String tail = fullText.substring(spokenCursor);
            spokenCursor = fullText.length();
            enqueueCleanSpeech(tail, false);
        }

        if (pendingUtterances == 0 && listener != null) {
            listener.onSpeakingFinished();
        }
    }

    /**
     * Lit un message complet immédiatement (ex. bouton haut-parleur sur une bulle).
     */
    public void speakFullMessage(String text) {
        if (!ttsReady || text == null || text.trim().isEmpty()) {
            return;
        }
        stopListening();
        stopSpeaking();
        enqueueCleanSpeech(text, true);
    }

    private void enqueueCleanSpeech(String rawText, boolean flushQueue) {
        String clean = sanitizeForSpeech(rawText);
        if (clean.isEmpty() || tts == null || !ttsReady) {
            return;
        }

        Locale detectedLocale = detectLocaleForText(clean);
        applyBestVoice(detectedLocale);

        if (flushQueue) {
            pendingUtterances = 0;
        }
        pendingUtterances++;

        String utteranceId = "utt_" + utteranceCounter.incrementAndGet();
        int queueMode = flushQueue ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD;
        Bundle params = new Bundle();
        params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId);
        tts.speak(clean, queueMode, params, utteranceId);
    }

    public void stopSpeaking() {
        pendingUtterances = 0;
        isSpeaking = false;
        spokenCursor = 0;
        if (tts != null) {
            try {
                tts.stop();
            } catch (Exception ignored) {
            }
        }
    }

    public void startListening() {
        stopSpeaking();
        if (!isSpeechRecognitionAvailable(appContext)) {
            if (listener != null) {
                listener.onSpeechError(-1, appContext.getString(R.string.voice_unavailable));
            }
            return;
        }

        destroyRecognizer();
        lastDeliveredPartial = "";
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(appContext);
        speechRecognizer.setRecognitionListener(new RecognitionListener() {
            @Override
            public void onReadyForSpeech(Bundle params) {
                isListening = true;
                if (listener != null) {
                    listener.onListeningStarted();
                }
            }

            @Override
            public void onBeginningOfSpeech() {
            }

            @Override
            public void onRmsChanged(float rmsdB) {
                if (listener != null) {
                    listener.onRmsChanged(rmsdB);
                }
            }

            @Override
            public void onBufferReceived(byte[] buffer) {
            }

            @Override
            public void onEndOfSpeech() {
                isListening = false;
            }

            @Override
            public void onError(int error) {
                isListening = false;
                if (listener != null) {
                    listener.onSpeechError(error, mapSpeechError(error));
                }
            }

            @Override
            public void onResults(Bundle results) {
                isListening = false;
                String text = extractFirstResult(results);
                if ((text == null || text.isEmpty()) && !lastDeliveredPartial.isEmpty()) {
                    text = lastDeliveredPartial;
                }
                if (text != null && !text.trim().isEmpty()) {
                    if (listener != null) {
                        listener.onFinalTranscript(text.trim());
                    }
                } else if (listener != null) {
                    listener.onSpeechError(SpeechRecognizer.ERROR_NO_MATCH, mapSpeechError(SpeechRecognizer.ERROR_NO_MATCH));
                }
            }

            @Override
            public void onPartialResults(Bundle partialResults) {
                String partial = extractFirstResult(partialResults);
                if (partial != null && !partial.trim().isEmpty()) {
                    lastDeliveredPartial = partial.trim();
                    if (listener != null) {
                        listener.onPartialTranscript(lastDeliveredPartial);
                    }
                }
            }

            @Override
            public void onEvent(int eventType, Bundle params) {
            }
        });

        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, resolveSpeechTag(preferredLanguageCode));
        // Détection rapide de fin de phrase pour minimiser le délai de réponse
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1100L);
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 850L);
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 300L);

        isListening = true;
        speechRecognizer.startListening(intent);
    }

    public void stopListening() {
        isListening = false;
        if (speechRecognizer != null) {
            try {
                speechRecognizer.stopListening();
            } catch (Exception ignored) {
            }
        }
    }

    public void cancelListening() {
        isListening = false;
        destroyRecognizer();
    }

    private void destroyRecognizer() {
        if (speechRecognizer != null) {
            try {
                speechRecognizer.destroy();
            } catch (Exception ignored) {
            }
            speechRecognizer = null;
        }
    }

    private String extractFirstResult(Bundle bundle) {
        if (bundle == null) {
            return null;
        }
        ArrayList<String> matches = bundle.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (matches != null && !matches.isEmpty()) {
            return matches.get(0);
        }
        return null;
    }

    private int findSentenceBoundary(String text) {
        int len = text.length();
        for (int i = 0; i < len; i++) {
            char c = text.charAt(i);
            boolean isEndPunct = (c == '.' || c == '!' || c == '?' || c == '؟');
            if (isEndPunct) {
                boolean nextIsBoundary = (i + 1 < len) && Character.isWhitespace(text.charAt(i + 1));
                if (nextIsBoundary && i >= 12) {
                    return i + 2;
                }
            } else if (c == '\n' && i >= 24) {
                return i + 1;
            }
        }
        return -1;
    }

    public static String sanitizeForSpeech(String raw) {
        if (raw == null) {
            return "";
        }
        return raw
                .replaceAll("```[\\s\\S]*?```", " ")
                .replaceAll("https?://\\S+", " ")
                .replaceAll("[#*`>_~|\\[\\]]", " ")
                .replaceAll("\\s{2,}", " ")
                .trim();
    }

    private Locale detectLocaleForText(String text) {
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch >= '\u0600' && ch <= '\u06FF') {
                return new Locale("ar");
            }
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.matches(".*[àâäéèêëîïôöùûüçœ].*")
                || lower.contains("bonjour")
                || lower.contains(" je ")
                || lower.contains(" vous ")
                || lower.contains(" est ")) {
            return Locale.FRENCH;
        }
        if (lower.contains("hello")
                || lower.contains(" you ")
                || lower.contains(" the ")
                || lower.contains(" is ")) {
            return Locale.US;
        }
        return resolveLocaleForCode(preferredLanguageCode);
    }

    private Locale resolveLocaleForCode(String code) {
        if (LanguageHelper.LANG_EN.equals(code)) {
            return Locale.US;
        }
        if (LanguageHelper.LANG_AR.equals(code)) {
            return new Locale("ar");
        }
        return Locale.FRENCH;
    }

    private String resolveSpeechTag(String code) {
        if (LanguageHelper.LANG_EN.equals(code)) {
            return "en-US";
        }
        if (LanguageHelper.LANG_AR.equals(code)) {
            return "ar-SA";
        }
        return "fr-FR";
    }

    private String mapSpeechError(int error) {
        switch (error) {
            case SpeechRecognizer.ERROR_AUDIO:
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                return appContext.getString(R.string.voice_error_permission);
            case SpeechRecognizer.ERROR_NO_MATCH:
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                return appContext.getString(R.string.voice_error_no_speech);
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                return appContext.getString(R.string.voice_error_network);
            default:
                return appContext.getString(R.string.voice_error_generic);
        }
    }

    public void shutdown() {
        cancelListening();
        stopSpeaking();
        if (tts != null) {
            try {
                tts.shutdown();
            } catch (Exception ignored) {
            }
            tts = null;
        }
        ttsReady = false;
    }
}
