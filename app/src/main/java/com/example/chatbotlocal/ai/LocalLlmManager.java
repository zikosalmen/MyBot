package com.example.chatbotlocal.ai;

import android.content.Context;
import android.util.Log;

import com.example.chatbotlocal.model.Message;
import com.example.chatbotlocal.model.UserProfile;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.mediapipe.tasks.genai.llminference.LlmInference;
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession;

import java.io.File;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Contrôleur d'inférence locale hors ligne utilisant MediaPipe GenAI (LiteRT)
 * pour exécuter un modèle léger tel que Qwen 2.5 0.5B Instruct directement sur l'appareil.
 */
public class LocalLlmManager {

    private static final String TAG = "LocalLlmManager";
    private static final int MAX_TOKENS = 1024;
    private static final int MAX_HISTORY_MESSAGES = 6;

    public interface InitCallback {
        void onReady(String modelName);
        void onError(String message);
    }

    public interface GenerationCallback {
        void onToken(String partialText);
        void onComplete(String fullText);
        void onError(String errorMessage);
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
    private String loadedModelPath = null;

    public boolean isInitialized() {
        return isInitialized;
    }

    public boolean isGenerating() {
        return isGenerating;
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
                isInitialized = false;
                callback.onError("Échec du chargement du modèle : " + t.getMessage());
            }
        });
    }

    public void generateReplyAsync(List<Message> history, String userPrompt, GenerationCallback callback) {
        generateReplyAsync(history, userPrompt, null, callback);
    }

    public void generateReplyAsync(
            List<Message> history,
            String userPrompt,
            UserProfile userProfile,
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
        final String formattedPrompt = buildQwenChatPrompt(history, userPrompt, userProfile);

        executor.execute(() -> {
            LlmInferenceSession session = null;
            try {
                LlmInferenceSession.LlmInferenceSessionOptions sessionOptions =
                        LlmInferenceSession.LlmInferenceSessionOptions.builder()
                                .setTemperature(0.6f)
                                .setTopK(40)
                                .setTopP(0.95f)
                                .build();

                session = LlmInferenceSession.createFromOptions(llmInference, sessionOptions);
                session.addQueryChunk(formattedPrompt);

                StringBuilder fullResponse = new StringBuilder();
                ListenableFuture<String> future = session.generateResponseAsync((partialResult, done) -> {
                    if (partialResult != null && !partialResult.isEmpty()) {
                        fullResponse.append(partialResult);
                        callback.onToken(cleanQwenOutput(fullResponse.toString()));
                    }
                });

                String finalRaw = future.get();
                if ((finalRaw == null || finalRaw.isEmpty()) && fullResponse.length() > 0) {
                    finalRaw = fullResponse.toString();
                }

                isGenerating = false;
                String cleaned = cleanQwenOutput(finalRaw);
                callback.onComplete(cleaned);
            } catch (Throwable t) {
                Log.e(TAG, "Erreur pendant la génération", t);
                isGenerating = false;
                callback.onError("Erreur de génération : " + t.getMessage());
            } finally {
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
     * Formate l'historique, le profil utilisateur (nom et âge) et la question au format ChatML utilisé par Qwen 2.5 Instruct.
     */
    private String buildQwenChatPrompt(List<Message> history, String currentUserMessage, UserProfile userProfile) {
        StringBuilder sb = new StringBuilder();
        sb.append("<|im_start|>system\n")
                .append("Tu es un assistant personnel léger fonctionnant 100% hors ligne. Réponds de manière claire et concise.");

        if (userProfile != null && userProfile.getNom() != null && !userProfile.getNom().trim().isEmpty()) {
            sb.append(" Informations permanentes sur l'utilisateur : il s'appelle ")
                    .append(userProfile.getNom().trim())
                    .append(" et il a ")
                    .append(userProfile.getAge())
                    .append(" ans. Tu connais toujours son nom et son âge et tu en tiens compte dans tes réponses.");
        }

        sb.append("<|im_end|>\n");

        if (history != null && !history.isEmpty()) {
            int start = Math.max(0, history.size() - MAX_HISTORY_MESSAGES);
            for (int i = start; i < history.size(); i++) {
                Message msg = history.get(i);
                String role = msg.isUser() ? "user" : "assistant";
                sb.append("<|im_start|>").append(role).append("\n")
                        .append(msg.getContenu())
                        .append("<|im_end|>\n");
            }
        }

        sb.append("<|im_start|>user\n")
                .append(currentUserMessage)
                .append("<|im_end|>\n")
                .append("<|im_start|>assistant\n");

        return sb.toString();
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
        executor.execute(this::closeInternal);
        executor.shutdown();
    }
}
