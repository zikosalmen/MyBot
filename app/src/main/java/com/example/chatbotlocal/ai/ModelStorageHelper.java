package com.example.chatbotlocal.ai;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Gère la localisation et l'importation locale du fichier modèle Qwen 2.5 0.5B (.task / .bin)
 * afin de garantir un fonctionnement 100% hors ligne sans permission de stockage complexe.
 */
public class ModelStorageHelper {

    public static final String DEFAULT_MODEL_FILENAME = "Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task";

    public static File getInternalModelsDir(Context context) {
        File dir = new File(context.getFilesDir(), "models");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    /**
     * Recherche un fichier modèle (.task ou .bin) déjà présent sur l'appareil :
     * 1) Stockage interne privé de l'app (importé via le sélecteur de fichiers)
     * 2) Stockage externe privé de l'app (Android/data/.../files/models)
     * 3) Dossier développeur ADB (/data/local/tmp/llm)
     */
    public static File findInstalledModel(Context context) {
        File internalMatch = findModelInDirectory(getInternalModelsDir(context));
        if (internalMatch != null) {
            return internalMatch;
        }

        File externalBase = context.getExternalFilesDir(null);
        if (externalBase != null) {
            File externalModels = new File(externalBase, "models");
            File externalMatch = findModelInDirectory(externalModels);
            if (externalMatch != null) {
                return externalMatch;
            }
            File rootExternalMatch = findModelInDirectory(externalBase);
            if (rootExternalMatch != null) {
                return rootExternalMatch;
            }
        }

        File tmpLlmDir = new File("/data/local/tmp/llm");
        return findModelInDirectory(tmpLlmDir);
    }

    /**
     * Retourne le modèle déjà installé sur l'appareil ou l'extrait depuis assets/ si présent dans l'APK.
     */
    public static File findOrExtractModel(Context context) throws IOException {
        File existing = findInstalledModel(context);
        if (existing != null) {
            return existing;
        }

        String[] assetFolders = new String[]{"models", ""};
        for (String folder : assetFolders) {
            String[] entries = context.getAssets().list(folder);
            if (entries == null) {
                continue;
            }
            for (String entry : entries) {
                if (isSupportedModelFile(entry)) {
                    String assetPath = folder.isEmpty() ? entry : (folder + "/" + entry);
                    File targetFile = new File(getInternalModelsDir(context), entry);
                    copyAssetToFile(context, assetPath, targetFile);
                    return targetFile;
                }
            }
        }
        return null;
    }

    private static void copyAssetToFile(Context context, String assetPath, File targetFile) throws IOException {
        try (InputStream in = context.getAssets().open(assetPath);
             OutputStream out = new FileOutputStream(targetFile)) {
            byte[] buffer = new byte[64 * 1024];
            int bytesRead;
            while ((bytesRead = in.read(buffer)) != -1) {
                out.write(buffer, 0, bytesRead);
            }
            out.flush();
        }
    }

    private static File findModelInDirectory(File dir) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) {
            return null;
        }
        File[] files = dir.listFiles();
        if (files == null) {
            return null;
        }
        for (File file : files) {
            if (file.isFile() && isSupportedModelFile(file.getName()) && file.length() > 1024 * 1024) {
                return file;
            }
        }
        return null;
    }

    public static boolean isSupportedModelFile(String filename) {
        if (filename == null) {
            return false;
        }
        String lower = filename.toLowerCase();
        return lower.endsWith(".task") || lower.endsWith(".bin") || lower.endsWith(".litertlm");
    }

    /**
     * Copie le modèle choisi par l'utilisateur (ex: depuis Téléchargements) vers le dossier privé de l'app.
     */
    public static File importModelFromUri(Context context, Uri uri) throws IOException {
        String fileName = resolveFileName(context, uri);
        if (!isSupportedModelFile(fileName)) {
            fileName = DEFAULT_MODEL_FILENAME;
        }

        File modelsDir = getInternalModelsDir(context);
        File targetFile = new File(modelsDir, fileName);

        try (InputStream in = context.getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(targetFile)) {
            if (in == null) {
                throw new IOException("Impossible d'ouvrir le fichier sélectionné.");
            }
            byte[] buffer = new byte[64 * 1024];
            int bytesRead;
            while ((bytesRead = in.read(buffer)) != -1) {
                out.write(buffer, 0, bytesRead);
            }
            out.flush();
        }
        return targetFile;
    }

    private static String resolveFileName(Context context, Uri uri) {
        String name = null;
        if ("content".equals(uri.getScheme())) {
            try (Cursor cursor = context.getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (index >= 0) {
                        name = cursor.getString(index);
                    }
                }
            }
        }
        if (name == null) {
            String path = uri.getPath();
            if (path != null) {
                int cut = path.lastIndexOf('/');
                name = (cut != -1) ? path.substring(cut + 1) : path;
            }
        }
        return name != null ? name : DEFAULT_MODEL_FILENAME;
    }
}
