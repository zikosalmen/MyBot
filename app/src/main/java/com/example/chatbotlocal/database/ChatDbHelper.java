package com.example.chatbotlocal.database;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import androidx.annotation.Nullable;

import com.example.chatbotlocal.ai.ModelCatalog;
import com.example.chatbotlocal.model.AssistantMode;
import com.example.chatbotlocal.model.Conversation;
import com.example.chatbotlocal.model.ConversationSummary;
import com.example.chatbotlocal.model.Message;
import com.example.chatbotlocal.model.UserProfile;

import java.io.File;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Helper SQLite pour la persistance locale des conversations, messages, résumés et profil.
 * Architecture inspirée du TP6 (SQLiteOpenHelper + POJO + opérations LDD/LMD).
 */
public class ChatDbHelper extends SQLiteOpenHelper {

    public static final String DATABASE_NAME = "chatbotLocalDB";
    public static final int DATABASE_VERSION = 4;

    public static final String TABLE_CONVERSATION = "conversation";
    public static final String TABLE_MESSAGE = "message";
    public static final String TABLE_USER_PROFILE = "user_profile";
    public static final String TABLE_SUMMARY = "conversation_summary";

    private final Context appContext;

    public ChatDbHelper(@Nullable Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
        this.appContext = context != null ? context.getApplicationContext() : null;
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        super.onConfigure(db);
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE_CONVERSATION + " ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "titre TEXT NOT NULL, "
                + "date_creation TEXT NOT NULL, "
                + "mode_id TEXT NOT NULL DEFAULT 'general', "
                + "is_pinned INTEGER NOT NULL DEFAULT 0, "
                + "updated_at TEXT)");

        db.execSQL("CREATE TABLE " + TABLE_MESSAGE + " ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "conversation_id INTEGER NOT NULL, "
                + "role TEXT NOT NULL, "
                + "contenu TEXT NOT NULL, "
                + "horodatage TEXT NOT NULL, "
                + "FOREIGN KEY(conversation_id) REFERENCES " + TABLE_CONVERSATION + "(_id) ON DELETE CASCADE)");

        createUserProfileTable(db);
        createSummaryTable(db);
    }

    private void createUserProfileTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_USER_PROFILE + " ("
                + "_id INTEGER PRIMARY KEY, "
                + "nom TEXT NOT NULL, "
                + "prenom TEXT NOT NULL DEFAULT '', "
                + "age INTEGER NOT NULL, "
                + "statut_social TEXT NOT NULL DEFAULT '', "
                + "selected_model_id TEXT NOT NULL DEFAULT '" + ModelCatalog.ID_QWEN_1_5B + "', "
                + "model_initialized INTEGER NOT NULL DEFAULT 0)");
    }

    private void createSummaryTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_SUMMARY + " ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "conversation_id INTEGER NOT NULL UNIQUE, "
                + "summary_text TEXT NOT NULL, "
                + "message_count INTEGER NOT NULL DEFAULT 0, "
                + "updated_at TEXT NOT NULL, "
                + "FOREIGN KEY(conversation_id) REFERENCES " + TABLE_CONVERSATION + "(_id) ON DELETE CASCADE)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            createUserProfileTable(db);
        }
        if (oldVersion < 3) {
            Set<String> convCols = getTableColumns(db, TABLE_CONVERSATION);
            if (!convCols.contains("mode_id")) {
                db.execSQL("ALTER TABLE " + TABLE_CONVERSATION + " ADD COLUMN mode_id TEXT NOT NULL DEFAULT 'general'");
            }
            if (!convCols.contains("is_pinned")) {
                db.execSQL("ALTER TABLE " + TABLE_CONVERSATION + " ADD COLUMN is_pinned INTEGER NOT NULL DEFAULT 0");
            }
            if (!convCols.contains("updated_at")) {
                db.execSQL("ALTER TABLE " + TABLE_CONVERSATION + " ADD COLUMN updated_at TEXT");
            }
            createSummaryTable(db);
        }
        if (oldVersion < 4) {
            createUserProfileTable(db);
            Set<String> profileCols = getTableColumns(db, TABLE_USER_PROFILE);
            if (!profileCols.contains("prenom")) {
                db.execSQL("ALTER TABLE " + TABLE_USER_PROFILE + " ADD COLUMN prenom TEXT NOT NULL DEFAULT ''");
            }
            if (!profileCols.contains("statut_social")) {
                db.execSQL("ALTER TABLE " + TABLE_USER_PROFILE + " ADD COLUMN statut_social TEXT NOT NULL DEFAULT ''");
            }
            if (!profileCols.contains("selected_model_id")) {
                db.execSQL("ALTER TABLE " + TABLE_USER_PROFILE + " ADD COLUMN selected_model_id TEXT NOT NULL DEFAULT '"
                        + ModelCatalog.ID_QWEN_0_5B + "'");
            }
        }
    }

    private Set<String> getTableColumns(SQLiteDatabase db, String tableName) {
        Set<String> columns = new HashSet<>();
        Cursor cursor = db.rawQuery("PRAGMA table_info(" + tableName + ")", null);
        int nameIndex = cursor.getColumnIndex("name");
        while (cursor.moveToNext()) {
            if (nameIndex >= 0) {
                columns.add(cursor.getString(nameIndex));
            }
        }
        cursor.close();
        return columns;
    }

    // --- Opérations LMD sur le profil utilisateur ---

    public void saveUserProfile(String nom, String prenom, int age, String statutSocial, String selectedModelId) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("_id", 1);
        cv.put("nom", nom);
        cv.put("prenom", prenom);
        cv.put("age", age);
        cv.put("statut_social", statutSocial);
        if (selectedModelId != null && !selectedModelId.isEmpty()) {
            cv.put("selected_model_id", selectedModelId);
        }

        int updated = db.update(TABLE_USER_PROFILE, cv, "_id=?", new String[]{"1"});
        if (updated == 0) {
            if (!cv.containsKey("selected_model_id")) {
                cv.put("selected_model_id", ModelCatalog.ID_QWEN_1_5B);
            }
            cv.put("model_initialized", 0);
            db.insert(TABLE_USER_PROFILE, null, cv);
        }
        db.close();
    }

    public void saveUserAccount(String nom, String prenom, int age, String statutSocial) {
        saveUserProfile(nom, prenom, age, statutSocial, null);
    }

    public UserProfile getUserProfile() {
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor cursor = db.rawQuery(
                "SELECT _id, nom, prenom, age, statut_social, selected_model_id, model_initialized FROM "
                        + TABLE_USER_PROFILE + " WHERE _id=1",
                null
        );
        UserProfile profile = null;
        if (cursor.moveToFirst()) {
            profile = new UserProfile(
                    cursor.getInt(0),
                    cursor.getString(1),
                    cursor.getString(2),
                    cursor.getInt(3),
                    cursor.getString(4),
                    cursor.getString(5),
                    cursor.getInt(6) == 1
            );
        }
        cursor.close();
        db.close();
        return profile;
    }

    public void updateSelectedModel(String modelId) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("selected_model_id", modelId);
        db.update(TABLE_USER_PROFILE, cv, "_id=?", new String[]{"1"});
        db.close();
    }

    public void markModelInitialized(String modelId) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("model_initialized", 1);
        if (modelId != null && !modelId.isEmpty()) {
            cv.put("selected_model_id", modelId);
        }
        db.update(TABLE_USER_PROFILE, cv, "_id=?", new String[]{"1"});
        db.close();
    }

    // --- Opérations LMD sur les conversations ---

    public long insertConversation(Conversation conversation) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("titre", conversation.getTitre());
        cv.put("date_creation", conversation.getDateCreation());
        cv.put("mode_id", conversation.getModeId());
        cv.put("is_pinned", conversation.isPinned() ? 1 : 0);
        cv.put("updated_at", conversation.getUpdatedAt());
        long id = db.insert(TABLE_CONVERSATION, null, cv);
        db.close();
        return id;
    }

    public void updateConversationTitle(int id, String nouveauTitre) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("titre", nouveauTitre);
        db.update(TABLE_CONVERSATION, cv, "_id=?", new String[]{String.valueOf(id)});
        db.close();
    }

    public void updateConversationMode(int id, String modeId) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("mode_id", modeId != null ? modeId : AssistantMode.GENERAL.getId());
        db.update(TABLE_CONVERSATION, cv, "_id=?", new String[]{String.valueOf(id)});
        db.close();
    }

    public void setConversationPinned(int id, boolean pinned) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("is_pinned", pinned ? 1 : 0);
        db.update(TABLE_CONVERSATION, cv, "_id=?", new String[]{String.valueOf(id)});
        db.close();
    }

    public void touchConversationUpdatedAt(int id, String updatedAt) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("updated_at", updatedAt);
        db.update(TABLE_CONVERSATION, cv, "_id=?", new String[]{String.valueOf(id)});
        db.close();
    }

    public void deleteConversation(int id) {
        SQLiteDatabase db = this.getWritableDatabase();
        db.delete(TABLE_CONVERSATION, "_id=?", new String[]{String.valueOf(id)});
        db.close();
    }

    public void deleteAllConversations() {
        SQLiteDatabase db = this.getWritableDatabase();
        db.delete(TABLE_SUMMARY, null, null);
        db.delete(TABLE_MESSAGE, null, null);
        db.delete(TABLE_CONVERSATION, null, null);
        db.close();
    }

    public Cursor getAllConversationsCursor() {
        SQLiteDatabase db = this.getReadableDatabase();
        return db.rawQuery(
                "SELECT _id, titre, date_creation, mode_id, is_pinned, updated_at FROM "
                        + TABLE_CONVERSATION + " ORDER BY is_pinned DESC, _id DESC",
                null
        );
    }

    /**
     * Recherche les conversations par titre ou contenu des messages, avec filtre optionnel par ancienneté (en jours).
     */
    public List<Conversation> searchConversations(String query, int maxAgeDays) {
        List<Conversation> result = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();

        String trimmed = query != null ? query.trim() : "";
        Cursor cursor;
        if (trimmed.isEmpty()) {
            cursor = db.rawQuery(
                    "SELECT _id, titre, date_creation, mode_id, is_pinned, updated_at FROM "
                            + TABLE_CONVERSATION + " ORDER BY is_pinned DESC, _id DESC",
                    null
            );
        } else {
            String like = "%" + trimmed + "%";
            cursor = db.rawQuery(
                    "SELECT DISTINCT c._id, c.titre, c.date_creation, c.mode_id, c.is_pinned, c.updated_at "
                            + "FROM " + TABLE_CONVERSATION + " c "
                            + "LEFT JOIN " + TABLE_MESSAGE + " m ON c._id = m.conversation_id "
                            + "WHERE c.titre LIKE ? OR m.contenu LIKE ? "
                            + "ORDER BY c.is_pinned DESC, c._id DESC",
                    new String[]{like, like}
            );
        }

        while (cursor.moveToNext()) {
            Conversation conv = new Conversation(
                    cursor.getInt(0),
                    cursor.getString(1),
                    cursor.getString(2),
                    cursor.getString(3),
                    cursor.getInt(4) == 1,
                    cursor.getString(5)
            );
            if (maxAgeDays <= 0 || isWithinDays(conv.getDateCreation(), maxAgeDays)) {
                result.add(conv);
            }
        }
        cursor.close();
        db.close();
        return result;
    }

    private boolean isWithinDays(String dateStr, int maxAgeDays) {
        if (dateStr == null || dateStr.trim().isEmpty()) {
            return true;
        }
        SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault());
        try {
            Date date = sdf.parse(dateStr.trim());
            if (date == null) {
                return true;
            }
            Calendar cal = Calendar.getInstance();
            if (maxAgeDays == 1) {
                // Aujourd'hui
                SimpleDateFormat dayFmt = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault());
                return dayFmt.format(date).equals(dayFmt.format(cal.getTime()));
            }
            cal.add(Calendar.DAY_OF_YEAR, -maxAgeDays);
            return !date.before(cal.getTime());
        } catch (ParseException e) {
            return true;
        }
    }

    public Conversation getOneConversation(int id) {
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor cursor = db.rawQuery(
                "SELECT _id, titre, date_creation, mode_id, is_pinned, updated_at FROM "
                        + TABLE_CONVERSATION + " WHERE _id=?",
                new String[]{String.valueOf(id)}
        );
        Conversation conversation = null;
        if (cursor.moveToFirst()) {
            conversation = new Conversation(
                    cursor.getInt(0),
                    cursor.getString(1),
                    cursor.getString(2),
                    cursor.getString(3),
                    cursor.getInt(4) == 1,
                    cursor.getString(5)
            );
        }
        cursor.close();
        db.close();
        return conversation;
    }

    // --- Opérations LMD sur les messages ---

    public long insertMessage(Message message) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("conversation_id", message.getConversationId());
        cv.put("role", message.getRole());
        cv.put("contenu", message.getContenu());
        cv.put("horodatage", message.getHorodatage());
        long id = db.insert(TABLE_MESSAGE, null, cv);
        db.close();
        return id;
    }

    public void updateMessageContent(int messageId, String newContent, String newTimestamp) {
        if (messageId <= 0) {
            return;
        }
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("contenu", newContent);
        if (newTimestamp != null) {
            cv.put("horodatage", newTimestamp);
        }
        db.update(TABLE_MESSAGE, cv, "_id=?", new String[]{String.valueOf(messageId)});
        db.close();
    }

    public List<Message> getMessagesByConversation(int conversationId) {
        List<Message> messages = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor cursor = db.rawQuery(
                "SELECT _id, conversation_id, role, contenu, horodatage FROM "
                        + TABLE_MESSAGE + " WHERE conversation_id=? ORDER BY _id ASC",
                new String[]{String.valueOf(conversationId)}
        );
        while (cursor.moveToNext()) {
            messages.add(new Message(
                    cursor.getInt(0),
                    cursor.getInt(1),
                    cursor.getString(2),
                    cursor.getString(3),
                    cursor.getString(4)
            ));
        }
        cursor.close();
        db.close();
        return messages;
    }

    // --- Opérations LMD sur les résumés ---

    public void upsertConversationSummary(ConversationSummary summary) {
        if (summary == null || summary.getConversationId() <= 0) {
            return;
        }
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("conversation_id", summary.getConversationId());
        cv.put("summary_text", summary.getSummaryText());
        cv.put("message_count", summary.getCoveredMessageCount());
        cv.put("updated_at", summary.getUpdatedAt());

        int updated = db.update(
                TABLE_SUMMARY,
                cv,
                "conversation_id=?",
                new String[]{String.valueOf(summary.getConversationId())}
        );
        if (updated == 0) {
            db.insert(TABLE_SUMMARY, null, cv);
        }
        db.close();
    }

    public ConversationSummary getConversationSummary(int conversationId) {
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor cursor = db.rawQuery(
                "SELECT _id, conversation_id, summary_text, message_count, updated_at FROM "
                        + TABLE_SUMMARY + " WHERE conversation_id=?",
                new String[]{String.valueOf(conversationId)}
        );
        ConversationSummary summary = null;
        if (cursor.moveToFirst()) {
            summary = new ConversationSummary(
                    cursor.getInt(0),
                    cursor.getInt(1),
                    cursor.getString(2),
                    cursor.getInt(3),
                    cursor.getString(4)
            );
        }
        cursor.close();
        db.close();
        return summary;
    }

    // --- Statistiques de stockage ---

    public int getConversationCount() {
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT COUNT(*) FROM " + TABLE_CONVERSATION, null);
        int count = c.moveToFirst() ? c.getInt(0) : 0;
        c.close();
        db.close();
        return count;
    }

    public int getMessageCount() {
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT COUNT(*) FROM " + TABLE_MESSAGE, null);
        int count = c.moveToFirst() ? c.getInt(0) : 0;
        c.close();
        db.close();
        return count;
    }

    public long getDatabaseSizeBytes() {
        if (appContext == null) {
            return 0L;
        }
        File dbFile = appContext.getDatabasePath(DATABASE_NAME);
        return (dbFile != null && dbFile.exists()) ? dbFile.length() : 0L;
    }
}
