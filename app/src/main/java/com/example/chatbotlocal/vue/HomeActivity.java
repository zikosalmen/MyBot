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
import com.example.chatbotlocal.model.UserProfile;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Interface principale : accueil + conversation directe avec le modèle local Qwen 2.5 0.5B.
 * Vérifie à l'ouverture que le profil (nom/âge) et le chargement initial ont été effectués.
 */
public class HomeActivity extends AppCompatActivity {

    public static final String EXTRA_CONVERSATION_ID = "conversation_id";

    private View viewModelDot;
    private ProgressBar pbHomeStatus;
    private TextView tvModelStatus;
    private TextView tvHomeTitle;
    private TextView tvModelHint;
    private View layoutHomeHero;
    private ListView lvHomeMessages;
    private EditText etHomePrompt;
    private ImageButton btnNewChat;
    private ImageButton btnNewConversation;
    private View btnHistory;
    private View chipSummarize;
    private View chipExplain;
    private View chipIdea;
    private View chipWrite;

    private ChatDbHelper dbHelper;
    private LocalLlmManager llmManager;
    private UserProfile userProfile;
    private MessageAdapter messageAdapter;
    private final List<Message> messageList = new ArrayList<>();

    private int conversationId = -1;
    private String pendingPrompt = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        dbHelper = new ChatDbHelper(this);
        userProfile = dbHelper.getUserProfile();
        if (userProfile == null) {
            startActivity(new Intent(this, OnboardingActivity.class));
            finish();
            return;
        }
        if (!userProfile.isModelInitialized()) {
            startActivity(new Intent(this, ModelLoadingActivity.class));
            finish();
            return;
        }

        setContentView(R.layout.activity_home);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        init();
        setupListeners();
        loadConversationFromIntent(getIntent());
        ensureModelReady();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (dbHelper == null) {
            return;
        }
        loadConversationFromIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (dbHelper == null) {
            return;
        }
        userProfile = dbHelper.getUserProfile();
        if (conversationId != -1 && dbHelper.getOneConversation(conversationId) == null) {
            resetToNewConversation();
        }
        refreshGreetingAndModelHint();
    }

    private void init() {
        viewModelDot = findViewById(R.id.viewModelDot);
        pbHomeStatus = findViewById(R.id.pbHomeStatus);
        tvModelStatus = findViewById(R.id.tvModelStatus);
        tvHomeTitle = findViewById(R.id.tvHomeTitle);
        tvModelHint = findViewById(R.id.tvModelHint);
        layoutHomeHero = findViewById(R.id.layoutHomeHero);
        lvHomeMessages = findViewById(R.id.lvHomeMessages);
        etHomePrompt = findViewById(R.id.etHomePrompt);
        btnNewChat = findViewById(R.id.btnNewChat);
        btnNewConversation = findViewById(R.id.btnNewConversation);
        btnHistory = findViewById(R.id.btnHistory);
        chipSummarize = findViewById(R.id.chipSummarize);
        chipExplain = findViewById(R.id.chipExplain);
        chipIdea = findViewById(R.id.chipIdea);
        chipWrite = findViewById(R.id.chipWrite);

        llmManager = LocalLlmManager.getInstance();
        messageAdapter = new MessageAdapter(this, messageList);
        lvHomeMessages.setAdapter(messageAdapter);

        refreshGreetingAndModelHint();
        updateChatVisibility();
    }

    private void setupListeners() {
        btnNewChat.setOnClickListener(v -> {
            String prompt = etHomePrompt.getText().toString().trim();
            etHomePrompt.setText("");
            sendPromptInMain(prompt);
        });

        btnNewConversation.setOnClickListener(v -> resetToNewConversation());

        btnHistory.setOnClickListener(v ->
                startActivity(new Intent(HomeActivity.this, HistoryActivity.class))
        );

        bindChip(chipSummarize, R.string.chip_summarize_prompt);
        bindChip(chipExplain, R.string.chip_explain_prompt);
        bindChip(chipIdea, R.string.chip_idea_prompt);
        bindChip(chipWrite, R.string.chip_write_prompt);
    }

    private void bindChip(View chip, int promptResId) {
        chip.setOnClickListener(v -> sendPromptInMain(getString(promptResId)));
    }

    private void loadConversationFromIntent(Intent intent) {
        if (intent == null) {
            return;
        }
        int requestedId = intent.getIntExtra(EXTRA_CONVERSATION_ID, -1);
        if (requestedId != -1) {
            conversationId = requestedId;
            messageList.clear();
            messageList.addAll(dbHelper.getMessagesByConversation(conversationId));
            messageAdapter.notifyDataSetChanged();
            updateChatVisibility();
            scrollToBottom();
        }
    }

    private void resetToNewConversation() {
        if (llmManager != null && llmManager.isGenerating()) {
            return;
        }
        conversationId = -1;
        messageList.clear();
        messageAdapter.notifyDataSetChanged();
        updateChatVisibility();
    }

    private void updateChatVisibility() {
        boolean isEmpty = messageList.isEmpty();
        layoutHomeHero.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        lvHomeMessages.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        btnNewConversation.setVisibility(isEmpty ? View.INVISIBLE : View.VISIBLE);
    }

    private void refreshGreetingAndModelHint() {
        if (userProfile != null && userProfile.getNom() != null && !userProfile.getNom().trim().isEmpty()) {
            tvHomeTitle.setText(getString(R.string.home_title_user, userProfile.getNom().trim()));
        } else {
            tvHomeTitle.setText(R.string.home_title);
        }

        File modelFile = ModelStorageHelper.findInstalledModel(this);
        if (modelFile != null) {
            long sizeMb = modelFile.length() / (1024 * 1024);
            tvModelHint.setText(getString(R.string.home_subtitle_ready, sizeMb));
        } else {
            tvModelHint.setText(R.string.home_subtitle_missing);
        }
    }

    private void ensureModelReady() {
        if (llmManager.isInitialized()) {
            showReadyStatus();
            return;
        }

        File modelFile = ModelStorageHelper.findInstalledModel(this);
        if (modelFile == null) {
            pbHomeStatus.setVisibility(View.GONE);
            viewModelDot.setVisibility(View.VISIBLE);
            viewModelDot.setBackgroundResource(R.drawable.dot_offline);
            tvModelStatus.setText(R.string.home_badge_missing);
            return;
        }

        pbHomeStatus.setVisibility(View.VISIBLE);
        viewModelDot.setVisibility(View.GONE);
        tvModelStatus.setText(R.string.home_badge_loading);

        llmManager.initializeAsync(this, modelFile.getAbsolutePath(), new LocalLlmManager.InitCallback() {
            @Override
            public void onReady(String modelName) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    showReadyStatus();
                    if (pendingPrompt != null && !pendingPrompt.trim().isEmpty()) {
                        String queued = pendingPrompt.trim();
                        pendingPrompt = null;
                        sendPromptInMain(queued);
                    }
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    pbHomeStatus.setVisibility(View.GONE);
                    viewModelDot.setVisibility(View.VISIBLE);
                    viewModelDot.setBackgroundResource(R.drawable.dot_offline);
                    tvModelStatus.setText(R.string.home_badge_missing);
                    Toast.makeText(HomeActivity.this, message, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void showReadyStatus() {
        pbHomeStatus.setVisibility(View.GONE);
        viewModelDot.setVisibility(View.VISIBLE);
        viewModelDot.setBackgroundResource(R.drawable.dot_online);
        tvModelStatus.setText(R.string.home_badge_ready);
        setSendEnabled(true);
    }

    private void setSendEnabled(boolean enabled) {
        btnNewChat.setEnabled(enabled);
        btnNewChat.setAlpha(enabled ? 1.0f : 0.45f);
    }

    private void sendPromptInMain(String promptText) {
        if (promptText == null || promptText.trim().isEmpty()) {
            Toast.makeText(this, R.string.prompt_empty_warning, Toast.LENGTH_SHORT).show();
            return;
        }
        final String cleanPrompt = promptText.trim();

        if (!llmManager.isInitialized()) {
            File modelFile = ModelStorageHelper.findInstalledModel(this);
            if (modelFile == null) {
                Toast.makeText(this, R.string.chat_no_model_status, Toast.LENGTH_SHORT).show();
                return;
            }
            pendingPrompt = cleanPrompt;
            Toast.makeText(this, R.string.chat_loading_model, Toast.LENGTH_SHORT).show();
            ensureModelReady();
            return;
        }

        if (llmManager.isGenerating()) {
            return;
        }

        setSendEnabled(false);
        pbHomeStatus.setVisibility(View.VISIBLE);
        viewModelDot.setVisibility(View.GONE);
        tvModelStatus.setText(R.string.chat_generating_status);

        String nowTime = getCurrentTime();
        if (conversationId == -1) {
            String title = cleanPrompt.length() > 36 ? cleanPrompt.substring(0, 36) + "…" : cleanPrompt;
            conversationId = (int) dbHelper.insertConversation(new Conversation(title, getCurrentDateTime()));
        }

        List<Message> historySnapshot = new ArrayList<>(messageList);

        Message userMsg = new Message(conversationId, Message.ROLE_USER, cleanPrompt, nowTime);
        dbHelper.insertMessage(userMsg);
        messageList.add(userMsg);

        Message botMsg = new Message(conversationId, Message.ROLE_ASSISTANT, "…", nowTime);
        messageList.add(botMsg);
        final int botIndex = messageList.size() - 1;
        updateChatVisibility();
        messageAdapter.notifyDataSetChanged();
        scrollToBottom();

        UserProfile currentProfile = dbHelper.getUserProfile();
        llmManager.generateReplyAsync(historySnapshot, cleanPrompt, currentProfile, new LocalLlmManager.GenerationCallback() {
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
                    showReadyStatus();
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
                    pbHomeStatus.setVisibility(View.GONE);
                    viewModelDot.setVisibility(View.VISIBLE);
                    viewModelDot.setBackgroundResource(R.drawable.dot_offline);
                    setSendEnabled(true);
                    tvModelStatus.setText(errorMessage);
                });
            }
        });
    }

    private void scrollToBottom() {
        if (!messageList.isEmpty()) {
            lvHomeMessages.setSelection(messageList.size() - 1);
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
