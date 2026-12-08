package com.example.chatbotlocal.model;

/**
 * Classe modèle (POJO) représentant un message échangé dans le chatbot local.
 */
public class Message {
    public static final String ROLE_USER = "user";
    public static final String ROLE_ASSISTANT = "assistant";

    private int id;
    private int conversationId;
    private String role;
    private String contenu;
    private String horodatage;
    private transient boolean thinking;

    public Message() {
    }

    public Message(int conversationId, String role, String contenu, String horodatage) {
        this.conversationId = conversationId;
        this.role = role;
        this.contenu = contenu;
        this.horodatage = horodatage;
    }

    public Message(int id, int conversationId, String role, String contenu, String horodatage) {
        this.id = id;
        this.conversationId = conversationId;
        this.role = role;
        this.contenu = contenu;
        this.horodatage = horodatage;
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

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public String getContenu() {
        return contenu;
    }

    public void setContenu(String contenu) {
        this.contenu = contenu;
    }

    public String getHorodatage() {
        return horodatage;
    }

    public void setHorodatage(String horodatage) {
        this.horodatage = horodatage;
    }

    public boolean isUser() {
        return ROLE_USER.equals(role);
    }

    public boolean isThinking() {
        return thinking;
    }

    public void setThinking(boolean thinking) {
        this.thinking = thinking;
    }
}
