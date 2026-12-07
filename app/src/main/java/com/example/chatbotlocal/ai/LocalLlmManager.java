package com.example.chatbotlocal.ai;

import android.content.Context;
import android.util.Log;

import com.example.chatbotlocal.model.AssistantMode;
import com.example.chatbotlocal.model.Message;
import com.example.chatbotlocal.model.UserProfile;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.mediapipe.tasks.genai.llminference.LlmInference;
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Contrôleur d'inférence locale hors ligne utilisant MediaPipe GenAI (LiteRT)
 * pour exécuter Qwen 2.5 0.5B Instruct directement sur l'appareil.
 * Gère le cycle de vie du modèle, les modes spécialisés, l'annulation et la mémoire.
 */
public class LocalLlmManager {

    private static final String TAG = "LocalLlmManager";
    public static final int MAX_TOKENS = 1024;
    private static final int MAX_HISTORY_MESSAGES = 6;

    public interface InitCallback {
        void onReady(String modelName);
        void onError(String message);
    }

    public interface GenerationCallback {
        void onToken(String partialText);
        void onComplete(String fullText);
        void onError(String errorMessage);

        default void onCancelled(String partialText) {
            // Optionnel : les appelants peuvent surcharger ce callback pour gérer l'arrêt.
        }
    }

    private static LocalLlmManager instance;

    public static synchronized LocalLlmManager getInstance() {
        if (instance == null) {
            instance = new LocalLlmManager();
        }
        return instance;
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private LlmInference llmInference;
    private volatile boolean isInitialized = false;
    private volatile boolean isGenerating = false;
    private volatile String loadedModelPath = null;

    private final AtomicBoolean cancelRequested = new AtomicBoolean(false);
    private volatile ListenableFuture<String> activeFuture = null;

    public boolean isInitialized() {
        return isInitialized;
    }

    public boolean isGenerating() {
        return isGenerating;
    }

    public String getLoadedModelPath() {
        return loadedModelPath;
    }

    public String getLoadedModelName() {
        if (loadedModelPath == null) {
            return null;
        }
        return new File(loadedModelPath).getName();
    }

    public void initializeAsync(Context context, String modelPath, InitCallback callback) {
        executor.execute(() -> {
            try {
                if (isInitialized && modelPath.equals(loadedModelPath) && llmInference != null) {
                    callback.onReady(new File(modelPath).getName());
                    return;
                }

                closeInternal();

                try {
                    LlmInference.LlmInferenceOptions options = LlmInference.LlmInferenceOptions.builder()
                            .setModelPath(modelPath)
                            .setMaxTokens(MAX_TOKENS)
                            .setPreferredBackend(LlmInference.Backend.DEFAULT)
                            .build();
                    llmInference = LlmInference.createFromOptions(context.getApplicationContext(), options);
                } catch (Throwable primaryError) {
                    Log.w(TAG, "Backend par défaut indisponible, bascule sur CPU", primaryError);
                    LlmInference.LlmInferenceOptions cpuOptions = LlmInference.LlmInferenceOptions.builder()
                            .setModelPath(modelPath)
                            .setMaxTokens(MAX_TOKENS)
                            .setPreferredBackend(LlmInference.Backend.CPU)
                            .build();
                    llmInference = LlmInference.createFromOptions(context.getApplicationContext(), cpuOptions);
                }

                loadedModelPath = modelPath;
                isInitialized = true;
                Log.i(TAG, "Modèle chargé hors ligne : " + modelPath);
                callback.onReady(new File(modelPath).getName());
            } catch (Throwable t) {
                Log.e(TAG, "Erreur lors du chargement du modèle local", t);
                closeInternal();
                callback.onError("Échec du chargement du modèle : " + t.getMessage());
            }
        });
    }

    public void generateReplyAsync(List<Message> history, String userPrompt, GenerationCallback callback) {
        generateReplyAsync(history, userPrompt, null, AssistantMode.GENERAL, null, callback);
    }

    public void generateReplyAsync(
            List<Message> history,
            String userPrompt,
            UserProfile userProfile,
            GenerationCallback callback
    ) {
        generateReplyAsync(history, userPrompt, userProfile, AssistantMode.GENERAL, null, callback);
    }

    public void generateReplyAsync(
            List<Message> history,
            String userPrompt,
            UserProfile userProfile,
            AssistantMode mode,
            GenerationCallback callback
    ) {
        generateReplyAsync(history, userPrompt, userProfile, mode, null, callback);
    }

    public void generateReplyAsync(
            List<Message> history,
            String userPrompt,
            UserProfile userProfile,
            AssistantMode mode,
            String conversationSummary,
            GenerationCallback callback
    ) {
        AssistantMode activeMode = (mode != null) ? mode : AssistantMode.GENERAL;
        List<Message> trimmedHistory = trimHistory(history, MAX_HISTORY_MESSAGES);
        String formattedPrompt = PromptManager.buildChatMlPrompt(
                activeMode,
                userProfile,
                conversationSummary,
                trimmedHistory,
                userPrompt
        );

        runInferenceAsync(formattedPrompt, activeMode.getTemperature(), activeMode.getTopK(), callback);
    }

    /**
     * Exécute une inférence ponctuelle sans historique conversationnel
     * (utilisé pour la transformation de réponses et les résumés locaux).
     */
    public void generateOneShotAsync(
            String systemInstruction,
            String userContent,
            float temperature,
            GenerationCallback callback
    ) {
        String formattedPrompt = PromptManager.buildOneShotChatMlPrompt(systemInstruction, userContent);
        runInferenceAsync(formattedPrompt, temperature, 35, callback);
    }

    private void runInferenceAsync(
            String formattedPrompt,
            float temperature,
            int topK,
            GenerationCallback callback
    ) {
        if (!isInitialized || llmInference == null) {
            callback.onError("Le modèle local n'est pas encore initialisé.");
            return;
        }
        if (isGenerating) {
            callback.onError("Une réponse est déjà en cours de génération.");
            return;
        }

        isGenerating = true;
        cancelRequested.set(false);

        executor.execute(() -> {
            LlmInferenceSession session = null;
            StringBuilder fullResponse = new StringBuilder();
            try {
                LlmInferenceSession.LlmInferenceSessionOptions sessionOptions =
                        LlmInferenceSession.LlmInferenceSessionOptions.builder()
                                .setTemperature(temperature)
                                .setTopK(topK)
                                .setTopP(0.95f)
                                .build();

                session = LlmInferenceSession.createFromOptions(llmInference, sessionOptions);
                session.addQueryChunk(formattedPrompt);

                ListenableFuture<String> future = session.generateResponseAsync((partialResult, done) -> {
                    if (cancelRequested.get()) {
                        return;
                    }
                    if (partialResult != null && !partialResult.isEmpty()) {
                        fullResponse.append(partialResult);
                        callback.onToken(cleanQwenOutput(fullResponse.toString()));
                    }
                });
                activeFuture = future;

                String finalRaw = future.get();
                if (cancelRequested.get()) {
                    isGenerating = false;
                    callback.onCancelled(cleanQwenOutput(fullResponse.toString()));
                    return;
                }

                if ((finalRaw == null || finalRaw.isEmpty()) && fullResponse.length() > 0) {
                    finalRaw = fullResponse.toString();
                }

                isGenerating = false;
                callback.onComplete(cleanQwenOutput(finalRaw));
            } catch (CancellationException | InterruptedException e) {
                Log.i(TAG, "Génération annulée par l'utilisateur");
                isGenerating = false;
                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                callback.onCancelled(cleanQwenOutput(fullResponse.toString()));
            } catch (Throwable t) {
                isGenerating = false;
                if (cancelRequested.get()) {
                    Log.i(TAG, "Génération interrompue suite à l'annulation");
                    callback.onCancelled(cleanQwenOutput(fullResponse.toString()));
                } else {
                    Log.e(TAG, "Erreur pendant la génération", t);
                    callback.onError("Erreur de génération : " + t.getMessage());
                }
            } finally {
                activeFuture = null;
                if (session != null) {
                    try {
                        session.close();
                    } catch (Exception ignored) {
                    }
                }
            }
        });
    }

    /**
     * Demande l'annulation de la génération en cours.
     */
    public void cancelGeneration() {
        if (!isGenerating) {
            return;
        }
        cancelRequested.set(true);
        ListenableFuture<String> future = activeFuture;
        if (future != null && !future.isDone()) {
            future.cancel(true);
        }
    }

    /**
     * Libère les ressources natives du modèle sans fermer l'exécuteur.
     */
    public void unloadModel(Runnable onDone) {
        cancelGeneration();
        executor.execute(() -> {
            closeInternal();
            if (onDone != null) {
                onDone.run();
            }
        });
    }

    private List<Message> trimHistory(List<Message> history, int maxMessages) {
        if (history == null || history.isEmpty()) {
            return new ArrayList<>();
        }
        int start = Math.max(0, history.size() - maxMessages);
        return new ArrayList<>(history.subList(start, history.size()));
    }

    private String cleanQwenOutput(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("<|im_end|>", "").replace("<|endoftext|>", "").trim();
    }

    private void closeInternal() {
        if (llmInference != null) {
            try {
                llmInference.close();
            } catch (Exception ignored) {
            }
            llmInference = null;
        }
        isInitialized = false;
        loadedModelPath = null;
    }

    public void shutdown() {
        cancelGeneration();
        executor.execute(this::closeInternal);
        executor.shutdown();
    }
}
