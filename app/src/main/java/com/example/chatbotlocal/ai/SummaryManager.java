package com.example.chatbotlocal.ai;

import com.example.chatbotlocal.database.ChatDbHelper;
import com.example.chatbotlocal.model.ConversationSummary;
import com.example.chatbotlocal.model.Message;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Gère la génération locale de résumés de conversations (via Qwen 2.5 0.5B
 * ou par repli extractif déterministe si le modèle est indisponible/occupé).
 */
public class SummaryManager {

    public interface SummaryCallback {
        void onSummaryReady(ConversationSummary summary);
        void onError(String message);
    }

    private static final int MIN_MESSAGES_FOR_SUMMARY = 6;
    private static final int DELTA_MESSAGES_FOR_REFRESH = 4;

    private SummaryManager() {
    }

    public static boolean shouldRefreshSummary(int totalMessages, ConversationSummary existingSummary) {
        if (totalMessages < MIN_MESSAGES_FOR_SUMMARY) {
            return false;
        }
        if (existingSummary == null) {
            return true;
        }
        return (totalMessages - existingSummary.getCoveredMessageCount()) >= DELTA_MESSAGES_FOR_REFRESH;
    }

    /**
     * Génère et persiste un résumé de la conversation dans SQLite.
     */
    public static void generateAndSaveSummary(
            int conversationId,
            List<Message> messages,
            ChatDbHelper dbHelper,
            boolean allowModelInference,
            SummaryCallback callback
    ) {
        if (conversationId <= 0 || messages == null || messages.isEmpty()) {
            if (callback != null) {
                callback.onError("Conversation vide.");
            }
            return;
        }

        LocalLlmManager llm = LocalLlmManager.getInstance();
        if (allowModelInference && llm.isInitialized() && !llm.isGenerating()) {
            String transcript = buildCompactTranscript(messages, 1200);
            String sysPrompt = "Résume en 2 ou 3 phrases courtes les sujets abordés et les informations clés de cette conversation, en français.";
            llm.generateOneShotAsync(sysPrompt, transcript, 0.25f, new LocalLlmManager.GenerationCallback() {
                @Override
                public void onToken(String partialText) {
                    // Pas besoin de streaming pour un résumé en arrière-plan
                }

                @Override
                public void onComplete(String fullText) {
                    String summaryText = (fullText != null && !fullText.trim().isEmpty())
                            ? fullText.trim()
                            : buildExtractiveFallback(messages);
                    ConversationSummary saved = saveSummary(conversationId, summaryText, messages.size(), dbHelper);
                    if (callback != null) {
                        callback.onSummaryReady(saved);
                    }
                }

                @Override
                public void onError(String errorMessage) {
                    String fallback = buildExtractiveFallback(messages);
                    ConversationSummary saved = saveSummary(conversationId, fallback, messages.size(), dbHelper);
                    if (callback != null) {
                        callback.onSummaryReady(saved);
                    }
                }

                @Override
                public void onCancelled(String partialText) {
                    String fallback = buildExtractiveFallback(messages);
                    ConversationSummary saved = saveSummary(conversationId, fallback, messages.size(), dbHelper);
                    if (callback != null) {
                        callback.onSummaryReady(saved);
                    }
                }
            });
        } else {
            String fallback = buildExtractiveFallback(messages);
            ConversationSummary saved = saveSummary(conversationId, fallback, messages.size(), dbHelper);
            if (callback != null) {
                callback.onSummaryReady(saved);
            }
        }
    }

    private static ConversationSummary saveSummary(
            int conversationId,
            String summaryText,
            int messageCount,
            ChatDbHelper dbHelper
    ) {
        String now = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(new Date());
        ConversationSummary summary = new ConversationSummary(conversationId, summaryText, messageCount, now);
        if (dbHelper != null) {
            dbHelper.upsertConversationSummary(summary);
        }
        return summary;
    }

    private static String buildCompactTranscript(List<Message> messages, int maxChars) {
        StringBuilder sb = new StringBuilder();
        int start = Math.max(0, messages.size() - 10);
        for (int i = start; i < messages.size(); i++) {
            Message m = messages.get(i);
            if (m == null || m.getContenu() == null || "…".equals(m.getContenu())) {
                continue;
            }
            String line = (m.isUser() ? "U: " : "IA: ") + m.getContenu().trim();
            if (line.length() > 160) {
                line = line.substring(0, 157) + "…";
            }
            if (sb.length() + line.length() + 1 > maxChars) {
                break;
            }
            sb.append(line).append("\n");
        }
        return sb.toString().trim();
    }

    public static String buildExtractiveFallback(List<Message> messages) {
        String firstTopic = "";
        String lastTopic = "";
        int userCount = 0;

        for (Message m : messages) {
            if (m != null && m.isUser() && m.getContenu() != null && !m.getContenu().trim().isEmpty()) {
                String clean = m.getContenu().trim();
                if (clean.length() > 80) {
                    clean = clean.substring(0, 77) + "…";
                }
                if (firstTopic.isEmpty()) {
                    firstTopic = clean;
                }
                lastTopic = clean;
                userCount++;
            }
        }

        if (firstTopic.isEmpty()) {
            return "Discussion locale (" + messages.size() + " messages).";
        }
        if (userCount == 1 || firstTopic.equals(lastTopic)) {
            return "Sujet principal : " + firstTopic;
        }
        return "Sujet initial : " + firstTopic + " • Dernier point abordé : " + lastTopic;
    }
}
