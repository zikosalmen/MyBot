package com.example.chatbotlocal.ai;

import android.content.Context;

import com.example.chatbotlocal.model.AssistantMode;
import com.example.chatbotlocal.model.Message;
import com.example.chatbotlocal.model.UserProfile;

import java.util.ArrayList;
import java.util.List;

/**
 * Gestionnaire centralisé des prompts ChatML pour Qwen 2.5 0.5B Instruct.
 * Adapte le comportement du modèle selon le mode sélectionné, le profil utilisateur,
 * le contexte conversationnel et les actions de transformation de réponses.
 */
public class PromptManager {

    public enum TransformAction {
        SHORTEN,
        EXPAND,
        TRANSLATE_FR,
        TRANSLATE_EN,
        TRANSLATE_AR,
        SIMPLIFY
    }

    private PromptManager() {
    }

    /**
     * Retourne les instructions système spécialisées pour chaque mode.
     * Formulées de manière concise pour respecter la fenêtre de contexte d'un modèle 0.5B.
     */
    public static String getSystemInstruction(AssistantMode mode) {
        AssistantMode safeMode = (mode != null) ? mode : AssistantMode.GENERAL;
        switch (safeMode) {
            case SUMMARY:
                return "Tu es un assistant spécialisé en résumé intelligent. Extrais uniquement les idées essentielles en points clairs et concis, sans inventer d'informations.";
            case TRANSLATOR:
                return "Tu es un traducteur précis et naturel. Traduis fidèlement le texte demandé (français, anglais, arabe ou autre langue demandée) en conservant le ton et le sens, sans ajouter de commentaire inutile.";
            case STUDENT:
                return "Tu es un tuteur pédagogique bienveillant. Explique les concepts scientifiques et les cours de façon simple, structurée, avec des exemples concrets adaptés à un étudiant.";
            case WRITING:
                return "Tu es un assistant rédactionnel exigeant. Corrige l'orthographe et la grammaire, améliore la clarté et le style, ou rédige le texte demandé de façon soignée et professionnelle.";
            case IDEAS:
                return "Tu es un générateur d'idées créatif et structuré. Propose des pistes originales, concrètes et réalisables sous forme de liste claire.";
            case CODING:
                return "Tu es un assistant de programmation (Java, Android, Python, SQL, web). Explique le code étape par étape, identifie la cause probable des erreurs et propose des corrections propres. N'invente pas d'API inexistante.";
            case GENERAL:
            default:
                return "Tu es un assistant personnel intelligent fonctionnant 100% hors ligne. Réponds de manière claire, précise et concise dans la langue de l'utilisateur.";
        }
    }

    /**
     * Construit le prompt complet au format ChatML utilisé par Qwen 2.5 Instruct.
     */
    public static String buildChatMlPrompt(
            AssistantMode mode,
            UserProfile userProfile,
            String conversationSummary,
            List<Message> recentHistory,
            String currentUserMessage
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("<|im_start|>system\n");
        sb.append(getSystemInstruction(mode));

        if (userProfile != null) {
            StringBuilder info = new StringBuilder();
            if (userProfile.getPrenom() != null && !userProfile.getPrenom().trim().isEmpty()) {
                info.append("Prénom : ").append(userProfile.getPrenom().trim()).append(". ");
            }
            if (userProfile.getNom() != null && !userProfile.getNom().trim().isEmpty()) {
                info.append("Nom : ").append(userProfile.getNom().trim()).append(". ");
            }
            if (userProfile.getAge() > 0) {
                info.append("Âge : ").append(userProfile.getAge()).append(" ans. ");
            }
            if (userProfile.getStatutSocial() != null && !userProfile.getStatutSocial().trim().isEmpty()) {
                info.append("Statut social : ").append(userProfile.getStatutSocial().trim()).append(". ");
            }
            if (info.length() > 0) {
                sb.append("\nInformations permanentes sur l'utilisateur : ")
                        .append(info.toString().trim())
                        .append(" Tu connais toujours ces informations (nom, prénom, âge et statut social) et tu les utilises naturellement dans tes réponses.");
            }
        }

        if (conversationSummary != null && !conversationSummary.trim().isEmpty()) {
            sb.append("\nRésumé des échanges précédents : ")
                    .append(conversationSummary.trim());
        }

        sb.append("<|im_end|>\n");

        if (recentHistory != null && !recentHistory.isEmpty()) {
            for (Message msg : recentHistory) {
                if (msg == null || msg.getContenu() == null) {
                    continue;
                }
                String role = msg.isUser() ? "user" : "assistant";
                sb.append("<|im_start|>").append(role).append("\n")
                        .append(msg.getContenu().trim())
                        .append("<|im_end|>\n");
            }
        }

        sb.append("<|im_start|>user\n")
                .append(currentUserMessage != null ? currentUserMessage.trim() : "")
                .append("<|im_end|>\n")
                .append("<|im_start|>assistant\n");

        return sb.toString();
    }

    /**
     * Construit un prompt ChatML autonome (sans historique) pour une tâche ponctuelle
     * comme une transformation de réponse ou la génération d'un résumé.
     */
    public static String buildOneShotChatMlPrompt(String systemInstruction, String userContent) {
        StringBuilder sb = new StringBuilder();
        sb.append("<|im_start|>system\n")
                .append(systemInstruction != null ? systemInstruction.trim() : "")
                .append("<|im_end|>\n")
                .append("<|im_start|>user\n")
                .append(userContent != null ? userContent.trim() : "")
                .append("<|im_end|>\n")
                .append("<|im_start|>assistant\n");
        return sb.toString();
    }

    /**
     * Construit le prompt utilisateur pour transformer une réponse existante du chatbot.
     */
    public static String buildTransformUserPrompt(TransformAction action, String originalResponse) {
        String safeText = originalResponse != null ? originalResponse.trim() : "";
        switch (action) {
            case SHORTEN:
                return "Raccourcis cette réponse en gardant uniquement les points clés :\n\n" + safeText;
            case EXPAND:
                return "Développe cette réponse avec plus de détails et un exemple concret :\n\n" + safeText;
            case TRANSLATE_FR:
                return "Traduis fidèlement ce texte en français :\n\n" + safeText;
            case TRANSLATE_EN:
                return "Translate this text accurately into English:\n\n" + safeText;
            case TRANSLATE_AR:
                return "ترجم هذا النص بدقة إلى اللغة العربية:\n\n" + safeText;
            case SIMPLIFY:
            default:
                return "Explique cette réponse avec des mots beaucoup plus simples :\n\n" + safeText;
        }
    }

    /**
     * Retourne la liste des suggestions de démarrage localisées pour un mode donné.
     */
    public static List<String> getSuggestionsForMode(Context context, AssistantMode mode) {
        List<String> suggestions = new ArrayList<>();
        AssistantMode safeMode = (mode != null) ? mode : AssistantMode.GENERAL;
        for (int resId : safeMode.getSuggestionResIds()) {
            suggestions.add(context.getString(resId));
        }
        return suggestions;
    }
}
