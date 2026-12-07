package com.example.chatbotlocal.ai;

import java.util.Arrays;
import java.util.List;

/**
 * Catalogue des modèles Qwen 2.5 disponibles hors ligne (0.5B rapide vs 1.5B plus intelligent).
 */
public final class ModelCatalog {

    public static final String ID_QWEN_0_5B = "qwen_0_5b";
    public static final String ID_QWEN_1_5B = "qwen_1_5b";

    public static final ModelInfo QWEN_0_5B = new ModelInfo(
            ID_QWEN_0_5B,
            "Qwen 2.5 • 0.5B",
            "Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
            "https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct/resolve/main/Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
            521,
            "0.5b"
    );

    public static final ModelInfo QWEN_1_5B = new ModelInfo(
            ID_QWEN_1_5B,
            "Qwen 2.5 • 1.5B",
            "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
            "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
            1524,
            "1.5b"
    );

    private ModelCatalog() {
    }

    public static List<ModelInfo> getAllModels() {
        return Arrays.asList(QWEN_1_5B, QWEN_0_5B);
    }

    public static ModelInfo getById(String id) {
        if (ID_QWEN_0_5B.equals(id)) {
            return QWEN_0_5B;
        }
        return QWEN_1_5B;
    }

    public static ModelInfo getOtherModel(String id) {
        if (ID_QWEN_0_5B.equals(id)) {
            return QWEN_1_5B;
        }
        return QWEN_0_5B;
    }
}

