package com.example.chatbotlocal.ai;

/**
 * Décrit un modèle IA local compatible MediaPipe GenAI (.task).
 */
public class ModelInfo {
    private final String id;
    private final String displayName;
    private final String fileName;
    private final String downloadUrl;
    private final int approxSizeMb;
    private final String matchKeyword;

    public ModelInfo(
            String id,
            String displayName,
            String fileName,
            String downloadUrl,
            int approxSizeMb,
            String matchKeyword
    ) {
        this.id = id;
        this.displayName = displayName;
        this.fileName = fileName;
        this.downloadUrl = downloadUrl;
        this.approxSizeMb = approxSizeMb;
        this.matchKeyword = matchKeyword;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getFileName() {
        return fileName;
    }

    public String getDownloadUrl() {
        return downloadUrl;
    }

    public int getApproxSizeMb() {
        return approxSizeMb;
    }

    public String getMatchKeyword() {
        return matchKeyword;
    }
}

