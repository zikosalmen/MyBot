package com.example.chatbotlocal.model;

/**
 * Classe modèle (POJO) représentant une conversation stockée dans SQLite.
 */
public class Conversation {
    private int id;
    private String titre;
    private String dateCreation;

    public Conversation() {
    }

    public Conversation(String titre, String dateCreation) {
        this.titre = titre;
        this.dateCreation = dateCreation;
    }

    public Conversation(int id, String titre, String dateCreation) {
        this.id = id;
        this.titre = titre;
        this.dateCreation = dateCreation;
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
}
