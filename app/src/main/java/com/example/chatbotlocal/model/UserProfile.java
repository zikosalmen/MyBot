package com.example.chatbotlocal.model;

/**
 * Profil utilisateur persisté dans SQLite lors de la première ouverture.
 */
public class UserProfile {
    private int id;
    private String nom;
    private int age;
    private boolean modelInitialized;

    public UserProfile() {
    }

    public UserProfile(int id, String nom, int age, boolean modelInitialized) {
        this.id = id;
        this.nom = nom;
        this.age = age;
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

    public int getAge() {
        return age;
    }

    public void setAge(int age) {
        this.age = age;
    }

    public boolean isModelInitialized() {
        return modelInitialized;
    }

    public void setModelInitialized(boolean modelInitialized) {
        this.modelInitialized = modelInitialized;
    }
}
