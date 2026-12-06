package com.example.chatbotlocal.vue;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.chatbotlocal.R;
import com.example.chatbotlocal.ai.LocalLlmManager;
import com.example.chatbotlocal.ai.ModelStorageHelper;
import com.example.chatbotlocal.database.ChatDbHelper;
import com.example.chatbotlocal.model.Conversation;
import com.example.chatbotlocal.model.Message;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Activité principale de discussion hors ligne avec Qwen 2.5 0.5B.
 * Sauvegarde automatiquement tous les messages dans SQLite.
 */
public class ChatActivity extends AppCompatActivity {

    public static final String EXTRA_CONVERSATION_ID = "conversation_id";
    public static final String EXTRA_INITIAL_PROMPT = "initial_prompt";

    private ImageButton btnBack;
    private ImageButton btnChatHistory;
    private TextView tvChatTitle;
    private View viewChatDot;
    private TextView tvChatStatus;
    private ProgressBar pbModelLoading;
    private View layoutEmptyChat;
    private ListView lvMessages;
    private EditText etPrompt;
    private ImageButton btnSend;

    private ChatDbHelper dbHelper;
    private LocalLlmManager llmManager;
    private MessageAdapter messageAdapter;
    private final List<Message> messageList = new ArrayList<>();

    private int conversationId = -1;
    private String pendingInitialPrompt = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_chat);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        init();
        loadConversationIfNeeded();
        setupListeners();
        initializeLocalModel();
    }

    private void init() {
        btnBack = findViewById(R.id.btnBack);
        btnChatHistory = findViewById(R.id.btnChatHistory);
        tvChatTitle = findViewById(R.id.tvChatTitle);
        viewChatDot = findViewById(R.id.viewChatDot);
        tvChatStatus = findViewById(R.id.tvChatStatus);
        pbModelLoading = findViewById(R.id.pbModelLoading);
        layoutEmptyChat = findViewById(R.id.layoutEmptyChat);
        lvMessages = findViewById(R.id.lvMessages);
        etPrompt = findViewById(R.id.etPrompt);
        btnSend = findViewById(R.id.btnSend);

        dbHelper = new ChatDbHelper(this);
        llmManager = LocalLlmManager.getInstance();
        messageAdapter = new MessageAdapter(this, messageList);
        lvMessages.setAdapter(messageAdapter);
    }

    private void loadConversationIfNeeded() {
        conversationId = getIntent().getIntExtra(EXTRA_CONVERSATION_ID, -1);
        pendingInitialPrompt = getIntent().getStringExtra(EXTRA_INITIAL_PROMPT);

        if (conversationId != -1) {
            Conversation conv = dbHelper.getOneConversation(conversationId);
            if (conv != null) {
                tvChatTitle.setText(conv.getTitre());
            }
            messageList.clear();
            messageList.addAll(dbHelper.getMessagesByConversation(conversationId));
            messageAdapter.notifyDataSetChanged();
            scrollToBottom();
        }
        updateEmptyState();
    }

    private void updateEmptyState() {
        boolean isEmpty = messageList.isEmpty();
        layoutEmptyChat.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        lvMessages.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
    }

    private void setSendEnabled(boolean enabled) {
        btnSend.setEnabled(enabled);
        btnSend.setAlpha(enabled ? 1.0f : 0.45f);
    }

    private void setupListeners() {
        btnBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });

        btnChatHistory.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(ChatActivity.this, HistoryActivity.class));
            }
        });

        btnSend.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendPrompt(etPrompt.getText().toString().trim());
            }
        });
    }

    private void initializeLocalModel() {
        File modelFile = ModelStorageHelper.findInstalledModel(this);
        if (modelFile == null) {
            pbModelLoading.setVisibility(View.GONE);
            viewChatDot.setVisibility(View.VISIBLE);
            viewChatDot.setBackgroundResource(R.drawable.dot_offline);
            setSendEnabled(false);
            tvChatStatus.setText(R.string.chat_no_model_status);
            return;
        }

        pbModelLoading.setVisibility(View.VISIBLE);
        viewChatDot.setVisibility(View.GONE);
        setSendEnabled(false);
        tvChatStatus.setText(R.string.chat_loading_model);

        llmManager.initializeAsync(this, modelFile.getAbsolutePath(), new LocalLlmManager.InitCallback() {
            @Override
            public void onReady(String modelName) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    pbModelLoading.setVisibility(View.GONE);
                    viewChatDot.setVisibility(View.VISIBLE);
                    viewChatDot.setBackgroundResource(R.drawable.dot_online);
                    setSendEnabled(true);
                    tvChatStatus.setText(R.string.chat_ready_status);

                    if (pendingInitialPrompt != null && !pendingInitialPrompt.trim().isEmpty()) {
                        String promptToRun = pendingInitialPrompt.trim();
                        pendingInitialPrompt = null;
                        sendPrompt(promptToRun);
                    }
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    pbModelLoading.setVisibility(View.GONE);
                    viewChatDot.setVisibility(View.VISIBLE);
                    viewChatDot.setBackgroundResource(R.drawable.dot_offline);
                    setSendEnabled(false);
                    tvChatStatus.setText(message);
                });
            }
        });
    }

    private void sendPrompt(String promptText) {
        if (promptText.isEmpty()) {
            Toast.makeText(this, R.string.prompt_empty_warning, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!llmManager.isInitialized()) {
            Toast.makeText(this, R.string.chat_no_model_status, Toast.LENGTH_SHORT).show();
            return;
        }
        if (llmManager.isGenerating()) {
            return;
        }

        etPrompt.setText("");
        setSendEnabled(false);
        pbModelLoading.setVisibility(View.VISIBLE);
        viewChatDot.setVisibility(View.GONE);
        tvChatStatus.setText(R.string.chat_generating_status);

        String nowTime = getCurrentTime();
        if (conversationId == -1) {
            String title = promptText.length() > 36 ? promptText.substring(0, 36) + "…" : promptText;
            conversationId = (int) dbHelper.insertConversation(new Conversation(title, getCurrentDateTime()));
            tvChatTitle.setText(title);
        }

        List<Message> historySnapshot = new ArrayList<>(messageList);

        Message userMsg = new Message(conversationId, Message.ROLE_USER, promptText, nowTime);
        dbHelper.insertMessage(userMsg);
        messageList.add(userMsg);

        Message botMsg = new Message(conversationId, Message.ROLE_ASSISTANT, "…", nowTime);
        messageList.add(botMsg);
        final int botIndex = messageList.size() - 1;
        updateEmptyState();
        messageAdapter.notifyDataSetChanged();
        scrollToBottom();

        llmManager.generateReplyAsync(historySnapshot, promptText, dbHelper.getUserProfile(), new LocalLlmManager.GenerationCallback() {
            @Override
            public void onToken(String partialText) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    messageList.get(botIndex).setContenu(partialText);
                    messageAdapter.notifyDataSetChanged();
                    scrollToBottom();
                });
            }

            @Override
            public void onComplete(String fullText) {
                final String finalAnswer = fullText.isEmpty() ? getString(R.string.empty_bot_reply) : fullText;
                final String finalTime = getCurrentTime();
                dbHelper.insertMessage(new Message(conversationId, Message.ROLE_ASSISTANT, finalAnswer, finalTime));

                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    Message finalBotMsg = messageList.get(botIndex);
                    finalBotMsg.setContenu(finalAnswer);
                    finalBotMsg.setHorodatage(finalTime);

                    messageAdapter.notifyDataSetChanged();
                    scrollToBottom();
                    pbModelLoading.setVisibility(View.GONE);
                    viewChatDot.setVisibility(View.VISIBLE);
                    viewChatDot.setBackgroundResource(R.drawable.dot_online);
                    setSendEnabled(true);
                    tvChatStatus.setText(R.string.chat_offline_active);
                });
            }

            @Override
            public void onError(String errorMessage) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    messageList.get(botIndex).setContenu(errorMessage);
                    messageAdapter.notifyDataSetChanged();
                    pbModelLoading.setVisibility(View.GONE);
                    viewChatDot.setVisibility(View.VISIBLE);
                    viewChatDot.setBackgroundResource(R.drawable.dot_offline);
                    setSendEnabled(true);
                    tvChatStatus.setText(errorMessage);
                });
            }
        });
    }

    private void scrollToBottom() {
        if (!messageList.isEmpty()) {
            lvMessages.setSelection(messageList.size() - 1);
        }
    }

    private String getCurrentTime() {
        return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
    }

    private String getCurrentDateTime() {
        return new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(new Date());
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (dbHelper != null) {
            dbHelper.close();
        }
    }
}
