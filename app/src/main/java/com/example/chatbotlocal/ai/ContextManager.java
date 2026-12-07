package com.example.chatbotlocal.ai;

import com.example.chatbotlocal.model.ConversationSummary;
import com.example.chatbotlocal.model.Message;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Gère la mémoire contextuelle envoyée au modèle local en la séparant
 * de l'historique SQLite complet.
 * Sélectionne un budget borné de messages récents et pertinents, complété
 * par le résumé de la conversation lorsqu'il existe.
 */
public class ContextManager {

    private static final int MAX_CONTEXT_CHARS = 1700;
    private static final int MAX_RECENT_MESSAGES = 6;
    private static final int MIN_KEYWORD_LENGTH = 4;

    public static class ContextResult {
        private final String summaryToInject;
        private final List<Message> selectedMessages;

        public ContextResult(String summaryToInject, List<Message> selectedMessages) {
            this.summaryToInject = summaryToInject;
            this.selectedMessages = selectedMessages;
        }

        public String getSummaryToInject() {
            return summaryToInject;
        }

        public List<Message> getSelectedMessages() {
            return selectedMessages;
        }
    }

    private ContextManager() {
    }

    /**
     * Construit le contexte optimal pour Qwen 2.5 0.5B à partir de l'historique complet,
     * du résumé persisté et de la requête courante.
     */
    public static ContextResult buildContext(
            List<Message> fullHistory,
            ConversationSummary existingSummary,
            String currentPrompt
    ) {
        if (fullHistory == null || fullHistory.isEmpty()) {
            String summaryText = (existingSummary != null) ? existingSummary.getSummaryText() : null;
            return new ContextResult(summaryText, new ArrayList<>());
        }

        int budget = MAX_CONTEXT_CHARS;
        String summaryToInject = null;

        if (existingSummary != null && existingSummary.getSummaryText() != null
                && !existingSummary.getSummaryText().trim().isEmpty()) {
            summaryToInject = existingSummary.getSummaryText().trim();
            if (summaryToInject.length() > 360) {
                summaryToInject = summaryToInject.substring(0, 357) + "…";
            }
            budget -= summaryToInject.length();
        }

        List<Message> selectedReverse = new ArrayList<>();
        Set<Integer> includedIndices = new HashSet<>();
        int usedChars = 0;

        // 1) Priorité aux derniers échanges immédiats (jusqu'à MAX_RECENT_MESSAGES)
        for (int i = fullHistory.size() - 1; i >= 0 && selectedReverse.size() < MAX_RECENT_MESSAGES; i--) {
            Message msg = fullHistory.get(i);
            if (msg == null || msg.getContenu() == null) {
                continue;
            }
            String content = msg.getContenu().trim();
            if (content.isEmpty() || "…".equals(content)) {
                continue;
            }
            int msgCost = Math.min(content.length(), 450);
            if (usedChars + msgCost > budget && !selectedReverse.isEmpty()) {
                break;
            }
            selectedReverse.add(trimMessageForContext(msg, 450));
            includedIndices.add(i);
            usedChars += msgCost;
        }

        // 2) Si du budget reste, récupérer un message plus ancien pertinent par mots-clés
        Set<String> keywords = extractKeywords(currentPrompt);
        if (!keywords.isEmpty() && usedChars < budget - 160) {
            for (int i = fullHistory.size() - 1; i >= 0; i--) {
                if (includedIndices.contains(i)) {
                    continue;
                }
                Message candidate = fullHistory.get(i);
                if (candidate == null || candidate.getContenu() == null) {
                    continue;
                }
                String lower = candidate.getContenu().toLowerCase(Locale.ROOT);
                boolean matches = false;
                for (String kw : keywords) {
                    if (lower.contains(kw)) {
                        matches = true;
                        break;
                    }
                }
                if (matches) {
                    int cost = Math.min(candidate.getContenu().length(), 280);
                    if (usedChars + cost <= budget) {
                        selectedReverse.add(trimMessageForContext(candidate, 280));
                        break;
                    }
                }
            }
        }

        // Remettre dans l'ordre chronologique
        List<Message> chronological = new ArrayList<>();
        for (int i = selectedReverse.size() - 1; i >= 0; i--) {
            chronological.add(selectedReverse.get(i));
        }

        return new ContextResult(summaryToInject, chronological);
    }

    private static Message trimMessageForContext(Message original, int maxChars) {
        String content = original.getContenu() != null ? original.getContenu().trim() : "";
        if (content.length() > maxChars) {
            content = content.substring(0, maxChars - 1) + "…";
        }
        return new Message(
                original.getId(),
                original.getConversationId(),
                original.getRole(),
                content,
                original.getHorodatage()
        );
    }

    private static Set<String> extractKeywords(String text) {
        Set<String> result = new HashSet<>();
        if (text == null) {
            return result;
        }
        String[] tokens = text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+");
        for (String token : tokens) {
            if (token.length() >= MIN_KEYWORD_LENGTH) {
                result.add(token);
            }
        }
        return result;
    }
}
