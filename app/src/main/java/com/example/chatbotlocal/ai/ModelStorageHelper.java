package com.example.chatbotlocal.ai;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.provider.OpenableColumns;

import com.example.chatbotlocal.model.UserProfile;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Gère la localisation, le téléchargement automatique et l'importation locale
 * des modèles Qwen 2.5 (0.5B rapide et 1.5B plus intelligent).
 */
public class ModelStorageHelper {

    public static final String DEFAULT_MODEL_FILENAME = ModelCatalog.QWEN_0_5B.getFileName();
    private static final long MIN_VALID_MODEL_BYTES = 50L * 1024L * 1024L;

    public interface DownloadProgressListener {
        void onProgress(long downloadedBytes, long totalBytes, int percent);
    }

    public static File getInternalModelsDir(Context context) {
        File dir = new File(context.getFilesDir(), "models");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    public static boolean isModelInstalled(Context context, ModelInfo model) {
        return findModelFile(context, model) != null;
    }

    public static List<ModelInfo> getInstalledModels(Context context) {
        List<ModelInfo> installed = new ArrayList<>();
        for (ModelInfo info : ModelCatalog.getAllModels()) {
            if (isModelInstalled(context, info)) {
                installed.add(info);
            }
        }
        return installed;
    }

    /**
     * Recherche le fichier d'un modèle spécifique dans les répertoires supportés.
     */
    public static File findModelFile(Context context, ModelInfo model) {
        if (context == null || model == null) {
            return null;
        }
        for (File dir : getSearchDirectories(context)) {
            File exact = new File(dir, model.getFileName());
            if (exact.isFile() && exact.length() > MIN_VALID_MODEL_BYTES) {
                return exact;
            }
            File keywordMatch = findModelInDirectoryByKeyword(dir, model.getMatchKeyword());
            if (keywordMatch != null) {
                return keywordMatch;
            }
        }
        return null;
    }

    /**
     * Retourne le fichier du modèle choisi par l'utilisateur s'il est installé,
     * sinon un autre modèle installé disponible.
     */
    public static File findActiveOrFallbackModel(Context context, UserProfile profile) {
        if (profile != null && profile.getSelectedModelId() != null) {
            ModelInfo selected = ModelCatalog.getById(profile.getSelectedModelId());
            File selectedFile = findModelFile(context, selected);
            if (selectedFile != null) {
                return selectedFile;
            }
        }
        return findInstalledModel(context);
    }

    public static File findInstalledModel(Context context) {
        for (ModelInfo info : ModelCatalog.getAllModels()) {
            File match = findModelFile(context, info);
            if (match != null) {
                return match;
            }
        }
        for (File dir : getSearchDirectories(context)) {
            File anyMatch = findModelInDirectory(dir);
            if (anyMatch != null) {
                return anyMatch;
            }
        }
        return null;
    }

    private static List<File> getSearchDirectories(Context context) {
        List<File> dirs = new ArrayList<>();
        dirs.add(getInternalModelsDir(context));
        File externalBase = context.getExternalFilesDir(null);
        if (externalBase != null) {
            dirs.add(new File(externalBase, "models"));
            dirs.add(externalBase);
        }
        dirs.add(new File("/data/local/tmp/llm"));
        File publicDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (publicDownloads != null) {
            dirs.add(publicDownloads);
        }
        dirs.add(new File("/sdcard/models"));
        return dirs;
    }

    private static File findModelInDirectoryByKeyword(File dir, String keyword) {
        if (dir == null || !dir.exists() || !dir.isDirectory() || keyword == null) {
            return null;
        }
        File[] files = dir.listFiles();
        if (files == null) {
            return null;
        }
        String lowerKey = keyword.toLowerCase(Locale.ROOT);
        for (File file : files) {
            if (file.isFile()
                    && isSupportedModelFile(file.getName())
                    && file.length() > MIN_VALID_MODEL_BYTES
                    && file.getName().toLowerCase(Locale.ROOT).contains(lowerKey)) {
                return file;
            }
        }
        return null;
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
            if (file.isFile() && isSupportedModelFile(file.getName()) && file.length() > MIN_VALID_MODEL_BYTES) {
                return file;
            }
        }
        return null;
    }

    public static boolean isSupportedModelFile(String filename) {
        if (filename == null) {
            return false;
        }
        String lower = filename.toLowerCase(Locale.ROOT);
        return lower.endsWith(".task") || lower.endsWith(".bin") || lower.endsWith(".litertlm");
    }

    /**
     * Télécharge automatiquement le modèle choisi depuis Hugging Face vers le stockage interne privé,
     * en reprenant là où le téléchargement s'est arrêté si un fichier .part existe déjà.
     */
    public static File downloadModel(
            Context context,
            ModelInfo model,
            AtomicBoolean cancelled,
            DownloadProgressListener listener
    ) throws IOException {
        File existing = findModelFile(context, model);
        if (existing != null) {
            return existing;
        }

        File modelsDir = getInternalModelsDir(context);
        File partFile = new File(modelsDir, model.getFileName() + ".part");
        File finalFile = new File(modelsDir, model.getFileName());

        long resumeOffset = partFile.exists() ? partFile.length() : 0L;
        HttpURLConnection connection = openConnectionFollowingRedirects(model.getDownloadUrl(), resumeOffset);
        int responseCode = connection.getResponseCode();

        if (responseCode == 416) {
            connection.disconnect();
            //noinspection ResultOfMethodCallIgnored
            partFile.delete();
            resumeOffset = 0L;
            connection = openConnectionFollowingRedirects(model.getDownloadUrl(), 0L);
            responseCode = connection.getResponseCode();
        }

        boolean appendMode = (responseCode == HttpURLConnection.HTTP_PARTIAL && resumeOffset > 0L);
        long contentLength = connection.getContentLengthLong();
        long totalBytes = parseTotalBytes(connection.getHeaderField("Content-Range"));
        if (totalBytes <= 0L) {
            totalBytes = appendMode && contentLength > 0L
                    ? (resumeOffset + contentLength)
                    : contentLength;
        }
        if (totalBytes <= 0L) {
            totalBytes = (long) model.getApproxSizeMb() * 1024L * 1024L;
        }

        long downloaded = appendMode ? resumeOffset : 0L;
        if (listener != null && downloaded > 0L) {
            int startPercent = (int) Math.min(100L, (downloaded * 100L) / totalBytes);
            listener.onProgress(downloaded, totalBytes, startPercent);
        }

        try (InputStream in = new BufferedInputStream(connection.getInputStream(), 64 * 1024);
             OutputStream out = new FileOutputStream(partFile, appendMode)) {
            byte[] buffer = new byte[64 * 1024];
            int lastPercent = -1;
            long lastNotifyTime = 0L;
            int bytesRead;

            while ((bytesRead = in.read(buffer)) != -1) {
                if (cancelled != null && cancelled.get()) {
                    throw new IOException("Téléchargement mis en pause.");
                }
                out.write(buffer, 0, bytesRead);
                downloaded += bytesRead;

                int percent = totalBytes > 0 ? (int) Math.min(100L, (downloaded * 100L) / totalBytes) : 0;
                long now = System.currentTimeMillis();
                if (listener != null && (percent != lastPercent || now - lastNotifyTime >= 350L)) {
                    lastPercent = percent;
                    lastNotifyTime = now;
                    listener.onProgress(downloaded, totalBytes, percent);
                }
            }
            out.flush();
        } finally {
            connection.disconnect();
        }

        if (partFile.length() <= MIN_VALID_MODEL_BYTES) {
            //noinspection ResultOfMethodCallIgnored
            partFile.delete();
            throw new IOException("Fichier téléchargé incomplet ou invalide.");
        }

        if (finalFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            finalFile.delete();
        }
        if (!partFile.renameTo(finalFile)) {
            throw new IOException("Impossible de finaliser le fichier modèle.");
        }
        return finalFile;
    }

    private static long parseTotalBytes(String contentRange) {
        if (contentRange == null) {
            return -1L;
        }
        int slash = contentRange.lastIndexOf('/');
        if (slash == -1 || slash + 1 >= contentRange.length()) {
            return -1L;
        }
        String totalStr = contentRange.substring(slash + 1).trim();
        if ("*".equals(totalStr)) {
            return -1L;
        }
        try {
            return Long.parseLong(totalStr);
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    private static HttpURLConnection openConnectionFollowingRedirects(String urlString, long rangeStart) throws IOException {
        String currentUrl = urlString;
        for (int i = 0; i < 6; i++) {
            URL url = new URL(currentUrl);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(20_000);
            conn.setReadTimeout(30_000);
            conn.setRequestProperty("User-Agent", "ChatbotLocalAndroid/1.0");
            if (rangeStart > 0L) {
                conn.setRequestProperty("Range", "bytes=" + rangeStart + "-");
            }
            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == HttpURLConnection.HTTP_MOVED_PERM
                    || code == HttpURLConnection.HTTP_SEE_OTHER
                    || code == 307
                    || code == 308) {
                String location = conn.getHeaderField("Location");
                conn.disconnect();
                if (location == null || location.isEmpty()) {
                    throw new IOException("Redirection invalide (HTTP " + code + ").");
                }
                currentUrl = new URL(url, location).toString();
                continue;
            }
            if ((code >= 200 && code < 300) || code == 416) {
                return conn;
            }
            conn.disconnect();
            throw new IOException("Erreur serveur HTTP " + code);
        }
        throw new IOException("Trop de redirections lors du téléchargement.");
    }

    public static boolean deleteModel(Context context, ModelInfo model) {
        if (context == null || model == null) {
            return false;
        }
        boolean deletedAny = false;
        for (File dir : getSearchDirectories(context)) {
            if ("/data/local/tmp/llm".equals(dir.getAbsolutePath())) {
                continue;
            }
            File exact = new File(dir, model.getFileName());
            if (exact.exists() && exact.delete()) {
                deletedAny = true;
            }
            File keywordMatch = findModelInDirectoryByKeyword(dir, model.getMatchKeyword());
            if (keywordMatch != null && keywordMatch.delete()) {
                deletedAny = true;
            }
        }
        return deletedAny;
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
