package com.example.chatbotlocal.utils;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import androidx.core.content.FileProvider;

import com.example.chatbotlocal.R;
import com.example.chatbotlocal.model.AssistantMode;
import com.example.chatbotlocal.model.Conversation;
import com.example.chatbotlocal.model.ConversationSummary;
import com.example.chatbotlocal.model.Message;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Utilitaire d'exportation hors ligne des conversations au format TXT et PDF,
 * ainsi que de partage local via FileProvider (sans permission de stockage).
 */
public class ExportHelper {

    private static final int PAGE_WIDTH = 595;
    private static final int PAGE_HEIGHT = 842;
    private static final int MARGIN = 40;

    private ExportHelper() {
    }

    public static File getExportsDir(Context context) {
        File dir = new File(context.getCacheDir(), "exports");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    public static File exportToTxt(
            Context context,
            Conversation conversation,
            List<Message> messages,
            ConversationSummary summary
    ) throws IOException {
        String safeName = sanitizeFilename(conversation != null ? conversation.getTitre() : "conversation");
        File outFile = new File(getExportsDir(context), safeName + ".txt");

        StringBuilder sb = new StringBuilder();
        sb.append("=== ").append(context.getString(R.string.app_name)).append(" ===\n");
        if (conversation != null) {
            AssistantMode mode = AssistantMode.fromId(conversation.getModeId());
            sb.append("Titre : ").append(conversation.getTitre()).append("\n");
            sb.append("Date : ").append(conversation.getDateCreation()).append("\n");
            sb.append("Mode : ").append(context.getString(mode.getTitleResId())).append("\n");
        }
        if (summary != null && summary.getSummaryText() != null && !summary.getSummaryText().trim().isEmpty()) {
            sb.append("\n--- Résumé ---\n");
            sb.append(summary.getSummaryText().trim()).append("\n");
        }
        sb.append("\n--- Messages ---\n\n");

        if (messages != null) {
            for (Message msg : messages) {
                String author = msg.isUser()
                        ? context.getString(R.string.role_user)
                        : context.getString(R.string.role_assistant);
                sb.append("[").append(msg.getHorodatage()).append("] ")
                        .append(author).append(" :\n")
                        .append(msg.getContenu()).append("\n\n");
            }
        }

        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            fos.write(sb.toString().getBytes(StandardCharsets.UTF_8));
            fos.flush();
        }
        return outFile;
    }

    public static File exportToPdf(
            Context context,
            Conversation conversation,
            List<Message> messages,
            ConversationSummary summary
    ) throws IOException {
        String safeName = sanitizeFilename(conversation != null ? conversation.getTitre() : "conversation");
        File outFile = new File(getExportsDir(context), safeName + ".pdf");

        PdfDocument document = new PdfDocument();
        int contentWidth = PAGE_WIDTH - (MARGIN * 2);

        TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        titlePaint.setColor(Color.parseColor("#1E293B"));
        titlePaint.setTextSize(16f);
        titlePaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));

        TextPaint metaPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        metaPaint.setColor(Color.parseColor("#64748B"));
        metaPaint.setTextSize(10f);

        TextPaint rolePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        rolePaint.setColor(Color.parseColor("#4F46E5"));
        rolePaint.setTextSize(11f);
        rolePaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));

        TextPaint bodyPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        bodyPaint.setColor(Color.parseColor("#0F172A"));
        bodyPaint.setTextSize(11f);

        int pageNumber = 1;
        PdfDocument.Page page = document.startPage(new PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create());
        Canvas canvas = page.getCanvas();
        int y = MARGIN;

        String title = conversation != null ? conversation.getTitre() : context.getString(R.string.app_name);
        y = drawWrappedText(canvas, title, titlePaint, MARGIN, y, contentWidth) + 4;

        if (conversation != null) {
            AssistantMode mode = AssistantMode.fromId(conversation.getModeId());
            String meta = conversation.getDateCreation() + " • " + context.getString(mode.getTitleResId());
            y = drawWrappedText(canvas, meta, metaPaint, MARGIN, y, contentWidth) + 12;
        }

        if (summary != null && summary.getSummaryText() != null && !summary.getSummaryText().trim().isEmpty()) {
            y = drawWrappedText(canvas, "Résumé :", rolePaint, MARGIN, y, contentWidth) + 2;
            y = drawWrappedText(canvas, summary.getSummaryText().trim(), bodyPaint, MARGIN, y, contentWidth) + 12;
        }

        if (messages != null) {
            for (Message msg : messages) {
                String author = msg.isUser()
                        ? context.getString(R.string.role_user)
                        : context.getString(R.string.role_assistant);
                String header = author + " (" + msg.getHorodatage() + ")";
                String body = msg.getContenu() != null ? msg.getContenu() : "";

                int estimatedHeight = estimateHeight(header, rolePaint, contentWidth)
                        + estimateHeight(body, bodyPaint, contentWidth) + 16;

                if (y + estimatedHeight > PAGE_HEIGHT - MARGIN) {
                    document.finishPage(page);
                    pageNumber++;
                    page = document.startPage(new PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create());
                    canvas = page.getCanvas();
                    y = MARGIN;
                }

                rolePaint.setColor(msg.isUser() ? Color.parseColor("#4F46E5") : Color.parseColor("#0EA5E9"));
                y = drawWrappedText(canvas, header, rolePaint, MARGIN, y, contentWidth) + 2;
                y = drawWrappedText(canvas, body, bodyPaint, MARGIN, y, contentWidth) + 12;
            }
        }

        document.finishPage(page);

        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            document.writeTo(fos);
            fos.flush();
        } finally {
            document.close();
        }
        return outFile;
    }

    private static int drawWrappedText(Canvas canvas, String text, TextPaint paint, int x, int y, int width) {
        StaticLayout layout = StaticLayout.Builder.obtain(text, 0, text.length(), paint, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(2f, 1.1f)
                .build();
        canvas.save();
        canvas.translate(x, y);
        layout.draw(canvas);
        canvas.restore();
        return y + layout.getHeight();
    }

    private static int estimateHeight(String text, TextPaint paint, int width) {
        StaticLayout layout = StaticLayout.Builder.obtain(text, 0, text.length(), paint, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(2f, 1.1f)
                .build();
        return layout.getHeight();
    }

    public static void shareFile(Context context, File file, String mimeType) {
        Uri uri = FileProvider.getUriForFile(
                context,
                context.getPackageName() + ".fileprovider",
                file
        );
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType(mimeType);
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.action_share)));
    }

    public static void shareText(Context context, String text) {
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TEXT, text);
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.action_share)));
    }

    private static String sanitizeFilename(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return "conversation";
        }
        String cleaned = raw.trim().replaceAll("[^a-zA-Z0-9\\-_]", "_");
        if (cleaned.length() > 36) {
            cleaned = cleaned.substring(0, 36);
        }
        return cleaned.isEmpty() ? "conversation" : cleaned;
    }
}
