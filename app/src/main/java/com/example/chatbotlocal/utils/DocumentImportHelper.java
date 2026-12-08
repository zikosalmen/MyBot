package com.example.chatbotlocal.utils;

import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.view.LayoutInflater;
import android.view.View;

import androidx.core.content.FileProvider;

import com.example.chatbotlocal.R;
import com.google.android.gms.tasks.Tasks;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.label.ImageLabel;
import com.google.mlkit.vision.label.ImageLabeler;
import com.google.mlkit.vision.label.ImageLabeling;
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.text.PDFTextStripper;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;

/**
 * Utilitaire 100 % hors ligne pour importer et analyser :
 * - des fichiers texte (.txt, .md, .csv, .json...)
 * - des photos (analyse visuelle ML Kit Image Labeling + couleurs/dimensions + OCR)
 * - des PDF (extraction PDFBox + fallback OCR pour PDF scannés).
 */
public final class DocumentImportHelper {

    public static final int MAX_EXTRACTED_CHARS = 1800;
    private static final int MAX_READ_CHARS = 24000;
    private static final int MAX_PDF_TEXT_PAGES = 8;
    private static final int MAX_PDF_OCR_PAGES = 4;

    public enum ImportType {
        TEXT,
        PHOTO,
        PDF
    }

    public static class ImportedDocument {
        private final ImportType type;
        private final String fileName;
        private final String extractedText;
        private final String previewLabel;
        private final String previewUri;
        private final int totalChars;

        public ImportedDocument(
                ImportType type,
                String fileName,
                String extractedText,
                String previewLabel,
                String previewUri,
                int totalChars
        ) {
            this.type = type;
            this.fileName = fileName;
            this.extractedText = extractedText;
            this.previewLabel = previewLabel;
            this.previewUri = previewUri;
            this.totalChars = totalChars;
        }

        public ImportType getType() {
            return type;
        }

        public String getFileName() {
            return fileName;
        }

        public String getExtractedText() {
            return extractedText;
        }

        public String getPreviewLabel() {
            return previewLabel;
        }

        public String getPreviewUri() {
            return previewUri;
        }

        public int getTotalChars() {
            return totalChars;
        }
    }

    private DocumentImportHelper() {
    }

    public static void showImportBottomSheet(
            Context context,
            Runnable onPickText,
            Runnable onPickPhoto,
            Runnable onPickPdf,
            Runnable onTakePhoto
    ) {
        BottomSheetDialog dialog = new BottomSheetDialog(context);
        View sheetView = LayoutInflater.from(context).inflate(R.layout.dialog_import_sheet, null);
        dialog.setContentView(sheetView);

        sheetView.findViewById(R.id.btnSheetText).setOnClickListener(v -> {
            dialog.dismiss();
            if (onPickText != null) {
                onPickText.run();
            }
        });
        sheetView.findViewById(R.id.btnSheetPhoto).setOnClickListener(v -> {
            dialog.dismiss();
            if (onPickPhoto != null) {
                onPickPhoto.run();
            }
        });
        sheetView.findViewById(R.id.btnSheetPdf).setOnClickListener(v -> {
            dialog.dismiss();
            if (onPickPdf != null) {
                onPickPdf.run();
            }
        });
        sheetView.findViewById(R.id.btnSheetCamera).setOnClickListener(v -> {
            dialog.dismiss();
            if (onTakePhoto != null) {
                onTakePhoto.run();
            }
        });

        dialog.show();
    }

    public static Uri createCameraOutputUri(Context context) throws IOException {
        File cameraDir = new File(context.getCacheDir(), "camera");
        if (!cameraDir.exists() && !cameraDir.mkdirs()) {
            throw new IOException("Impossible de créer le dossier caméra.");
        }
        File photoFile = new File(cameraDir, "photo_" + System.currentTimeMillis() + ".jpg");
        return FileProvider.getUriForFile(
                context,
                context.getPackageName() + ".fileprovider",
                photoFile
        );
    }

    public static ImportedDocument importDocument(Context context, Uri uri, ImportType type) throws IOException {
        String fileName = resolveFileName(context, uri, type);
        if (type == ImportType.PHOTO) {
            return analyzePhoto(context, uri, fileName);
        }

        String rawText = (type == ImportType.PDF)
                ? extractTextFromPdf(context, uri)
                : extractTextFromFile(context, uri);

        String normalized = normalizeWhitespace(rawText);
        if (normalized.isEmpty()) {
            throw new IOException("Aucun texte exploitable détecté dans ce fichier.");
        }

        int totalChars = normalized.length();
        String clipped = totalChars > MAX_EXTRACTED_CHARS
                ? normalized.substring(0, MAX_EXTRACTED_CHARS) + "\n[…]"
                : normalized;

        return new ImportedDocument(
                type,
                fileName,
                clipped,
                fileName + " • " + totalChars + " car.",
                uri.toString(),
                totalChars
        );
    }

    private static ImportedDocument analyzePhoto(Context context, Uri uri, String fileName) throws IOException {
        InputImage image = InputImage.fromFilePath(context, uri);

        List<String> detectedLabels = new ArrayList<>();
        ImageLabelerOptions labelOptions = new ImageLabelerOptions.Builder()
                .setConfidenceThreshold(0.50f)
                .build();
        ImageLabeler labeler = ImageLabeling.getClient(labelOptions);
        try {
            List<ImageLabel> labels = Tasks.await(labeler.process(image));
            if (labels != null) {
                int max = Math.min(8, labels.size());
                for (int i = 0; i < max; i++) {
                    ImageLabel lbl = labels.get(i);
                    int pct = Math.round(lbl.getConfidence() * 100f);
                    detectedLabels.add(lbl.getText() + " (" + pct + "%)");
                }
            }
        } catch (ExecutionException ignored) {
            // Poursuit avec l'OCR et l'analyse visuelle de base.
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Analyse de la photo interrompue.");
        } finally {
            labeler.close();
        }

        String ocrText = "";
        TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        try {
            Text result = Tasks.await(recognizer.process(image));
            if (result != null && result.getText() != null) {
                ocrText = normalizeWhitespace(result.getText());
            }
        } catch (ExecutionException ignored) {
            ocrText = "";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Analyse OCR interrompue.");
        } finally {
            recognizer.close();
        }

        String visualStats = inspectBitmapStats(context, uri);

        StringBuilder analysis = new StringBuilder();
        analysis.append("Analyse visuelle de l'image (").append(fileName).append(") :\n");
        if (!detectedLabels.isEmpty()) {
            analysis.append("- Objets / sujets détectés : ").append(String.join(", ", detectedLabels)).append("\n");
        } else {
            analysis.append("- Objets / sujets détectés : aucun libellé précis identifié\n");
        }
        if (!visualStats.isEmpty()) {
            analysis.append("- Propriétés visuelles : ").append(visualStats).append("\n");
        }
        if (!ocrText.isEmpty()) {
            String clippedOcr = ocrText.length() > 1100 ? ocrText.substring(0, 1100) + " […]" : ocrText;
            analysis.append("- Texte lisible dans l'image (OCR) : ").append(clippedOcr);
        } else {
            analysis.append("- Texte dans l'image : aucun texte visible");
        }

        String finalText = analysis.toString().trim();
        String previewSummary;
        if (!detectedLabels.isEmpty()) {
            int count = Math.min(2, detectedLabels.size());
            previewSummary = fileName + " • " + String.join(", ", detectedLabels.subList(0, count));
        } else if (!ocrText.isEmpty()) {
            previewSummary = fileName + " • OCR " + ocrText.length() + " car.";
        } else {
            previewSummary = fileName;
        }

        return new ImportedDocument(
                ImportType.PHOTO,
                fileName,
                finalText,
                previewSummary,
                uri.toString(),
                finalText.length()
        );
    }

    private static String inspectBitmapStats(Context context, Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                if (in == null) {
                    return "";
                }
                BitmapFactory.decodeStream(in, null, bounds);
            }
            int w = bounds.outWidth;
            int h = bounds.outHeight;
            if (w <= 0 || h <= 0) {
                return "";
            }

            String orientation = (w > h) ? "paysage" : (h > w ? "portrait" : "carré");
            int sample = 1;
            int maxDim = Math.max(w, h);
            while (maxDim / sample > 96) {
                sample *= 2;
            }

            BitmapFactory.Options sampleOpts = new BitmapFactory.Options();
            sampleOpts.inSampleSize = sample;
            Bitmap small = null;
            try (InputStream in2 = context.getContentResolver().openInputStream(uri)) {
                if (in2 != null) {
                    small = BitmapFactory.decodeStream(in2, null, sampleOpts);
                }
            }

            if (small == null) {
                return String.format(Locale.US, "%dx%d px (%s)", w, h, orientation);
            }

            long sumR = 0, sumG = 0, sumB = 0;
            int count = 0;
            int sw = small.getWidth();
            int sh = small.getHeight();
            for (int y = 0; y < sh; y++) {
                for (int x = 0; x < sw; x++) {
                    int px = small.getPixel(x, y);
                    sumR += Color.red(px);
                    sumG += Color.green(px);
                    sumB += Color.blue(px);
                    count++;
                }
            }
            small.recycle();

            if (count == 0) {
                return String.format(Locale.US, "%dx%d px (%s)", w, h, orientation);
            }

            int avgR = (int) (sumR / count);
            int avgG = (int) (sumG / count);
            int avgB = (int) (sumB / count);
            double luma = 0.299 * avgR + 0.587 * avgG + 0.114 * avgB;
            String brightness = luma < 75 ? "sombre" : (luma > 185 ? "lumineuse" : "équilibrée");
            String dominantTone = describeTone(avgR, avgG, avgB);

            return String.format(
                    Locale.US,
                    "%dx%d px (%s), luminosité %s, teinte dominante %s",
                    w, h, orientation, brightness, dominantTone
            );
        } catch (Exception e) {
            return "";
        }
    }

    private static String describeTone(int r, int g, int b) {
        int max = Math.max(r, Math.max(g, b));
        int min = Math.min(r, Math.min(g, b));
        if (max - min < 22) {
            if (max < 70) {
                return "noir / gris foncé";
            }
            if (max > 195) {
                return "blanc / gris clair";
            }
            return "neutre / gris";
        }
        if (r >= g && r >= b) {
            return (g > 110 && b < 90) ? "chaude (orange / doré)" : "chaude (rouge / brun)";
        }
        if (g >= r && g >= b) {
            return "verte / naturelle";
        }
        return "bleue / froide";
    }

    private static String extractTextFromFile(Context context, Uri uri) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IOException("Impossible d'ouvrir le fichier texte.");
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                char[] buf = new char[2048];
                int read;
                while ((read = reader.read(buf)) != -1 && sb.length() < MAX_READ_CHARS) {
                    sb.append(buf, 0, read);
                }
            }
        }
        return sb.toString();
    }

    private static String extractTextFromPdf(Context context, Uri uri) throws IOException {
        PDFBoxResourceLoader.init(context.getApplicationContext());
        String extracted = "";
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IOException("Impossible d'ouvrir le fichier PDF.");
            }
            try (PDDocument document = PDDocument.load(in)) {
                PDFTextStripper stripper = new PDFTextStripper();
                stripper.setStartPage(1);
                stripper.setEndPage(Math.min(document.getNumberOfPages(), MAX_PDF_TEXT_PAGES));
                extracted = stripper.getText(document);
            }
        } catch (Exception ignored) {
            extracted = "";
        }

        if (normalizeWhitespace(extracted).length() >= 15) {
            return extracted;
        }

        return extractTextFromPdfWithOcr(context, uri);
    }

    private static String extractTextFromPdfWithOcr(Context context, Uri uri) throws IOException {
        StringBuilder sb = new StringBuilder();
        TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        try (ParcelFileDescriptor pfd = context.getContentResolver().openFileDescriptor(uri, "r")) {
            if (pfd == null) {
                throw new IOException("Impossible de lire le PDF.");
            }
            try (PdfRenderer renderer = new PdfRenderer(pfd)) {
                int pageCount = Math.min(renderer.getPageCount(), MAX_PDF_OCR_PAGES);
                for (int i = 0; i < pageCount; i++) {
                    try (PdfRenderer.Page page = renderer.openPage(i)) {
                        int width = Math.min(1600, Math.max(800, page.getWidth() * 2));
                        int height = Math.round(width * ((float) page.getHeight() / Math.max(1, page.getWidth())));
                        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                        Canvas canvas = new Canvas(bitmap);
                        canvas.drawColor(Color.WHITE);
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);

                        try {
                            Text result = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0)));
                            if (result != null && result.getText() != null && !result.getText().trim().isEmpty()) {
                                sb.append(result.getText()).append("\n");
                            }
                        } finally {
                            bitmap.recycle();
                        }
                    }
                }
            }
        } catch (ExecutionException e) {
            throw new IOException("Erreur OCR PDF : " + (e.getCause() != null ? e.getCause().getMessage() : e.getMessage()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Lecture PDF interrompue.");
        } finally {
            recognizer.close();
        }
        return sb.toString();
    }

    public static String resolveFileName(Context context, Uri uri, ImportType type) {
        String name = null;
        if ("content".equals(uri.getScheme())) {
            try (Cursor cursor = context.getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (idx >= 0) {
                        name = cursor.getString(idx);
                    }
                }
            }
        }
        if (name == null) {
            String path = uri.getPath();
            if (path != null) {
                int cut = path.lastIndexOf('/');
                name = cut != -1 ? path.substring(cut + 1) : path;
            }
        }
        if (name != null && !name.trim().isEmpty()) {
            return name.trim();
        }
        switch (type) {
            case PHOTO:
                return "photo.jpg";
            case PDF:
                return "document.pdf";
            case TEXT:
            default:
                return "texte.txt";
        }
    }

    private static String normalizeWhitespace(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("\r\n", "\n")
                .replaceAll("[ \\t\\x0B\\f]+", " ")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
    }
}
