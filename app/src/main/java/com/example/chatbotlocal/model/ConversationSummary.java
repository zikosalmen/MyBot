package com.example.chatbotlocal.model;

/**
 * Résumé local d'une conversation, stocké dans SQLite pour alimenter
 * la mémoire contextuelle lors de la reprise d'une discussion.
 */
public class ConversationSummary {
    private int id;
    private int conversationId;
    private String summaryText;
    private int coveredMessageCount;
    private String updatedAt;

    public ConversationSummary() {
    }

    public ConversationSummary(int conversationId, String summaryText, int coveredMessageCount, String updatedAt) {
        this.conversationId = conversationId;
        this.summaryText = summaryText;
        this.coveredMessageCount = coveredMessageCount;
        this.updatedAt = updatedAt;
    }

    public ConversationSummary(int id, int conversationId, String summaryText, int coveredMessageCount, String updatedAt) {
        this.id = id;
        this.conversationId = conversationId;
        this.summaryText = summaryText;
        this.coveredMessageCount = coveredMessageCount;
        this.updatedAt = updatedAt;
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public int getConversationId() {
        return conversationId;
    }

    public void setConversationId(int conversationId) {
        this.conversationId = conversationId;
    }

    public String getSummaryText() {
        return summaryText;
    }

    public void setSummaryText(String summaryText) {
        this.summaryText = summaryText;
    }

    public int getCoveredMessageCount() {
        return coveredMessageCount;
    }

    public void setCoveredMessageCount(int coveredMessageCount) {
        this.coveredMessageCount = coveredMessageCount;
    }

    public String getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(String updatedAt) {
        this.updatedAt = updatedAt;
    }
}
