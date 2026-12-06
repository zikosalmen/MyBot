package com.example.chatbotlocal.database;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import androidx.annotation.Nullable;

import com.example.chatbotlocal.model.Conversation;
import com.example.chatbotlocal.model.Message;
import com.example.chatbotlocal.model.UserProfile;

import java.util.ArrayList;
import java.util.List;

/**
 * Helper SQLite pour la persistance locale des conversations et des messages.
 * Architecture inspirée du TP6 (SQLiteOpenHelper + POJO + opérations LDD/LMD).
 */
public class ChatDbHelper extends SQLiteOpenHelper {

    public static final String DATABASE_NAME = "chatbotLocalDB";
    public static final int DATABASE_VERSION = 2;

    public static final String TABLE_CONVERSATION = "conversation";
    public static final String TABLE_MESSAGE = "message";
    public static final String TABLE_USER_PROFILE = "user_profile";

    public ChatDbHelper(@Nullable Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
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
                + "date_creation TEXT NOT NULL)");

        db.execSQL("CREATE TABLE " + TABLE_MESSAGE + " ("
                + "_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "conversation_id INTEGER NOT NULL, "
                + "role TEXT NOT NULL, "
                + "contenu TEXT NOT NULL, "
                + "horodatage TEXT NOT NULL, "
                + "FOREIGN KEY(conversation_id) REFERENCES " + TABLE_CONVERSATION + "(_id) ON DELETE CASCADE)");

        createUserProfileTable(db);
    }

    private void createUserProfileTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_USER_PROFILE + " ("
                + "_id INTEGER PRIMARY KEY, "
                + "nom TEXT NOT NULL, "
                + "age INTEGER NOT NULL, "
                + "model_initialized INTEGER NOT NULL DEFAULT 0)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            createUserProfileTable(db);
        }
    }

    // --- Opérations LMD sur le profil utilisateur ---

    public void saveUserProfile(String nom, int age) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("_id", 1);
        cv.put("nom", nom);
        cv.put("age", age);

        int updated = db.update(TABLE_USER_PROFILE, cv, "_id=?", new String[]{"1"});
        if (updated == 0) {
            cv.put("model_initialized", 0);
            db.insert(TABLE_USER_PROFILE, null, cv);
        }
        db.close();
    }

    public UserProfile getUserProfile() {
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor cursor = db.rawQuery(
                "SELECT _id, nom, age, model_initialized FROM " + TABLE_USER_PROFILE + " WHERE _id=1",
                null
        );
        UserProfile profile = null;
        if (cursor.moveToFirst()) {
            profile = new UserProfile(
                    cursor.getInt(0),
                    cursor.getString(1),
                    cursor.getInt(2),
                    cursor.getInt(3) == 1
            );
        }
        cursor.close();
        db.close();
        return profile;
    }

    public void markModelInitialized() {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("model_initialized", 1);
        db.update(TABLE_USER_PROFILE, cv, "_id=?", new String[]{"1"});
        db.close();
    }

    // --- Opérations LMD sur les conversations ---

    public long insertConversation(Conversation conversation) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("titre", conversation.getTitre());
        cv.put("date_creation", conversation.getDateCreation());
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

    public void deleteConversation(int id) {
        SQLiteDatabase db = this.getWritableDatabase();
        db.delete(TABLE_CONVERSATION, "_id=?", new String[]{String.valueOf(id)});
        db.close();
    }

    public Cursor getAllConversationsCursor() {
        SQLiteDatabase db = this.getReadableDatabase();
        return db.rawQuery(
                "SELECT _id, titre, date_creation FROM " + TABLE_CONVERSATION + " ORDER BY _id DESC",
                null
        );
    }

    public Conversation getOneConversation(int id) {
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor cursor = db.rawQuery(
                "SELECT _id, titre, date_creation FROM " + TABLE_CONVERSATION + " WHERE _id=?",
                new String[]{String.valueOf(id)}
        );
        Conversation conversation = null;
        if (cursor.moveToFirst()) {
            conversation = new Conversation(
                    cursor.getInt(0),
                    cursor.getString(1),
                    cursor.getString(2)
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
}
