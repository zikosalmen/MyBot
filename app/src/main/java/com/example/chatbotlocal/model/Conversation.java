package com.example.chatbotlocal.model;

/**
 * Classe modèle (POJO) représentant une conversation stockée dans SQLite.
 */
public class Conversation {
    private int id;
    private String titre;
    private String dateCreation;
    private String modeId;
    private boolean pinned;
    private String updatedAt;

    public Conversation() {
        this.modeId = AssistantMode.GENERAL.getId();
    }

    public Conversation(String titre, String dateCreation) {
        this(titre, dateCreation, AssistantMode.GENERAL.getId());
    }

    public Conversation(String titre, String dateCreation, String modeId) {
        this.titre = titre;
        this.dateCreation = dateCreation;
        this.modeId = (modeId != null && !modeId.isEmpty()) ? modeId : AssistantMode.GENERAL.getId();
        this.updatedAt = dateCreation;
    }

    public Conversation(int id, String titre, String dateCreation) {
        this(id, titre, dateCreation, AssistantMode.GENERAL.getId(), false, dateCreation);
    }

    public Conversation(int id, String titre, String dateCreation, String modeId) {
        this(id, titre, dateCreation, modeId, false, dateCreation);
    }

    public Conversation(int id, String titre, String dateCreation, String modeId, boolean pinned, String updatedAt) {
        this.id = id;
        this.titre = titre;
        this.dateCreation = dateCreation;
        this.modeId = (modeId != null && !modeId.isEmpty()) ? modeId : AssistantMode.GENERAL.getId();
        this.pinned = pinned;
        this.updatedAt = (updatedAt != null && !updatedAt.isEmpty()) ? updatedAt : dateCreation;
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getTitre() {
        return titre;
    }

    public void setTitre(String titre) {
        this.titre = titre;
    }

    public String getDateCreation() {
        return dateCreation;
    }

    public void setDateCreation(String dateCreation) {
        this.dateCreation = dateCreation;
    }

    public String getModeId() {
        return modeId != null ? modeId : AssistantMode.GENERAL.getId();
    }

    public void setModeId(String modeId) {
        this.modeId = (modeId != null && !modeId.isEmpty()) ? modeId : AssistantMode.GENERAL.getId();
    }

    public boolean isPinned() {
        return pinned;
    }

    public void setPinned(boolean pinned) {
        this.pinned = pinned;
    }

    public String getUpdatedAt() {
        return updatedAt != null ? updatedAt : dateCreation;
    }

    public void setUpdatedAt(String updatedAt) {
        this.updatedAt = updatedAt;
    }
}
