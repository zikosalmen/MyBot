package com.example.chatbotlocal.model;

import com.example.chatbotlocal.R;

/**
 * Définit les 7 modes spécialisés de l'assistant IA hors ligne.
 * Chaque mode adapte le prompt système, la température et les suggestions
 * sans multiplier les modèles locaux chargés en mémoire.
 */
public enum AssistantMode {

    GENERAL(
            "general",
            R.string.mode_general_title,
            R.string.mode_general_desc,
            0.6f,
            40,
            new int[]{
                    R.string.sug_general_1,
                    R.string.sug_general_2,
                    R.string.sug_general_3
            }
    ),
    SUMMARY(
            "summary",
            R.string.mode_summary_title,
            R.string.mode_summary_desc,
            0.3f,
            30,
            new int[]{
                    R.string.sug_summary_1,
                    R.string.sug_summary_2,
                    R.string.sug_summary_3
            }
    ),
    TRANSLATOR(
            "translator",
            R.string.mode_translator_title,
            R.string.mode_translator_desc,
            0.2f,
            20,
            new int[]{
                    R.string.sug_translator_1,
                    R.string.sug_translator_2,
                    R.string.sug_translator_3
            }
    ),
    STUDENT(
            "student",
            R.string.mode_student_title,
            R.string.mode_student_desc,
            0.5f,
            40,
            new int[]{
                    R.string.sug_student_1,
                    R.string.sug_student_2,
                    R.string.sug_student_3
            }
    ),
    WRITING(
            "writing",
            R.string.mode_writing_title,
            R.string.mode_writing_desc,
            0.55f,
            40,
            new int[]{
                    R.string.sug_writing_1,
                    R.string.sug_writing_2,
                    R.string.sug_writing_3
            }
    ),
    IDEAS(
            "ideas",
            R.string.mode_ideas_title,
            R.string.mode_ideas_desc,
            0.8f,
            50,
            new int[]{
                    R.string.sug_ideas_1,
                    R.string.sug_ideas_2,
                    R.string.sug_ideas_3
            }
    ),
    CODING(
            "coding",
            R.string.mode_coding_title,
            R.string.mode_coding_desc,
            0.25f,
            25,
            new int[]{
                    R.string.sug_coding_1,
                    R.string.sug_coding_2,
                    R.string.sug_coding_3
            }
    );

    private final String id;
    private final int titleResId;
    private final int descriptionResId;
    private final float temperature;
    private final int topK;
    private final int[] suggestionResIds;

    AssistantMode(
            String id,
            int titleResId,
            int descriptionResId,
            float temperature,
            int topK,
            int[] suggestionResIds
    ) {
        this.id = id;
        this.titleResId = titleResId;
        this.descriptionResId = descriptionResId;
        this.temperature = temperature;
        this.topK = topK;
        this.suggestionResIds = suggestionResIds;
    }

    public String getId() {
        return id;
    }

    public int getTitleResId() {
        return titleResId;
    }

    public int getDescriptionResId() {
        return descriptionResId;
    }

    public float getTemperature() {
        return temperature;
    }

    public int getTopK() {
        return topK;
    }

    public int[] getSuggestionResIds() {
        return suggestionResIds;
    }

    public static AssistantMode fromId(String id) {
        if (id != null) {
            for (AssistantMode mode : values()) {
                if (mode.id.equalsIgnoreCase(id)) {
                    return mode;
                }
            }
        }
        return GENERAL;
    }
}
