package com.example.chatbotlocal.model;

/**
 * Profil utilisateur complet persisté dans SQLite (espace compte + modèle actif).
 */
public class UserProfile {
    private int id;
    private String nom;
    private String prenom;
    private int age;
    private String statutSocial;
    private String selectedModelId;
    private boolean modelInitialized;

    public UserProfile() {
    }

    public UserProfile(
            int id,
            String nom,
            String prenom,
            int age,
            String statutSocial,
            String selectedModelId,
            boolean modelInitialized
    ) {
        this.id = id;
        this.nom = nom;
        this.prenom = prenom;
        this.age = age;
        this.statutSocial = statutSocial;
        this.selectedModelId = selectedModelId;
        this.modelInitialized = modelInitialized;
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getNom() {
        return nom;
    }

    public void setNom(String nom) {
        this.nom = nom;
    }

    public String getPrenom() {
        return prenom;
    }

    public void setPrenom(String prenom) {
        this.prenom = prenom;
    }

    public int getAge() {
        return age;
    }

    public void setAge(int age) {
        this.age = age;
    }

    public String getStatutSocial() {
        return statutSocial;
    }

    public void setStatutSocial(String statutSocial) {
        this.statutSocial = statutSocial;
    }

    public String getSelectedModelId() {
        return selectedModelId;
    }

    public void setSelectedModelId(String selectedModelId) {
        this.selectedModelId = selectedModelId;
    }

    public boolean isModelInitialized() {
        return modelInitialized;
    }

    public void setModelInitialized(boolean modelInitialized) {
        this.modelInitialized = modelInitialized;
    }

    public String getDisplayFirstName() {
        if (prenom != null && !prenom.trim().isEmpty()) {
            return prenom.trim();
        }
        return nom != null ? nom.trim() : "";
    }
}
