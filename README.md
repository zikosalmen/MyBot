# Chatbot Local Hors Ligne (Java + SQLite + Qwen 2.5 0.5B)

Application Android réalisée en **Java** selon l'architecture MVC et la démarche des TPs LSI3 :
- **TP1** : Structure Android Studio & internationalisation (`values/strings.xml`, `values-en/strings.xml`)
- **TP2 / TP3** : Interfaces XML (`LinearLayout`, `EditText`, `Button`, `ListView`) et écouteurs explicites (`View.OnClickListener`)
- **TP4 / TP5** : Architecture MVC, `HomeActivity` comme `LAUNCHER` dans `AndroidManifest.xml`, navigation par `Intent` explicite avec `putExtra()`
- **TP6** : Persistance locale SQLite (`SQLiteOpenHelper`, POJO, `Cursor`, `SimpleCursorAdapter`, `OnItemClickListener`)
- **IA Embarquée Hors Ligne** : `com.google.mediapipe:tasks-genai:0.10.29` (`LlmInference` + `LlmInferenceSession`) pour exécuter **Qwen 2.5 0.5B Instruct** sans aucune connexion Internet.

## Architecture du dossier `projet/`

```text
projet/
├── build.gradle.kts
├── settings.gradle.kts
├── gradle/libs.versions.toml
└── app/
    ├── build.gradle.kts
    └── src/main/
        ├── AndroidManifest.xml
        ├── java/com/example/chatbotlocal/
        │   ├── model/
        │   │   ├── Conversation.java
        │   │   └── Message.java
        │   ├── database/
        │   │   └── ChatDbHelper.java
        │   ├── ai/
        │   │   ├── LocalLlmManager.java
        │   │   └── ModelStorageHelper.java
        │   └── vue/
        │       ├── HomeActivity.java
        │       ├── ChatActivity.java
        │       ├── HistoryActivity.java
        │       └── MessageAdapter.java
        └── res/
            ├── drawable/ (bg_bubble_user.xml, bg_bubble_bot.xml, bg_card.xml)
            ├── layout/ (activity_home.xml, activity_chat.xml, activity_history.xml, item_message.xml, item_conversation.xml)
            ├── values/ (colors.xml, strings.xml, themes.xml)
            └── values-en/ (strings.xml)
```

## Installer le modèle Qwen 2.5 0.5B sur le téléphone / émulateur

1. Téléchargez le modèle quantifié au format MediaPipe `.task` depuis Hugging Face (`litert-community/Qwen2.5-0.5B-Instruct`, ex. `Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task`, ~500 Mo).
2. Ouvrez le projet `projet/` dans **Android Studio** et lancez l'application (ou installez `app/build/outputs/apk/debug/app-debug.apk`).
3. Sur l'écran d'accueil, cliquez sur **Importer le modèle (.task)** et sélectionnez le fichier téléchargé (il sera copié dans le stockage privé de l'application), **ou** poussez-le via ADB :
   ```bash
   adb shell mkdir -p /data/local/tmp/llm
   adb push Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task /data/local/tmp/llm/
   ```
4. Coupez le Wi-Fi / les données mobiles : le chatbot répond localement et sauvegarde tout dans SQLite.
