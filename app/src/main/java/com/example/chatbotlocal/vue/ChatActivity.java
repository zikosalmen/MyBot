package com.example.chatbotlocal.vue;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.chatbotlocal.R;
import com.example.chatbotlocal.ai.ContextManager;
import com.example.chatbotlocal.ai.LocalLlmManager;
import com.example.chatbotlocal.ai.ModelStorageHelper;
import com.example.chatbotlocal.ai.PromptManager;
import com.example.chatbotlocal.ai.SummaryManager;
import com.example.chatbotlocal.database.ChatDbHelper;
import com.example.chatbotlocal.model.AssistantMode;
import com.example.chatbotlocal.model.Conversation;
import com.example.chatbotlocal.model.ConversationSummary;
import com.example.chatbotlocal.model.Message;
import com.example.chatbotlocal.model.UserProfile;
import com.example.chatbotlocal.model.UserSettings;
import com.example.chatbotlocal.utils.ExportHelper;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Activité principale de discussion hors ligne avec Qwen 2.5 0.5B.
 * Gère les modes spécialisés, la mémoire contextuelle, les suggestions,
 * l'arrêt de génération et les actions sur les réponses.
 */
public class ChatActivity extends AppCompatActivity implements MessageAdapter.OnMessageActionListener {

    public static final String EXTRA_CONVERSATION_ID = "conversation_id";
    public static final String EXTRA_INITIAL_PROMPT = "initial_prompt";
    public static final String EXTRA_MODE_ID = "mode_id";

    private ImageButton btnBack;
    private ImageButton btnChatMenu;
    private TextView tvChatTitle;
    private TextView tvActiveModeBadge;
    private View viewChatDot;
    private TextView tvChatStatus;
    private ProgressBar pbModelLoading;
    private View layoutEmptyChat;
    private TextView tvChatEmptyModeTitle;
    private TextView tvChatEmptyModeDesc;
    private HorizontalScrollView hsvSuggestions;
    private LinearLayout layoutSuggestions;
    private ListView lvMessages;
    private EditText etPrompt;
    private ImageButton btnSend;
    private ImageButton btnStop;

    private ChatDbHelper dbHelper;
    private LocalLlmManager llmManager;
    private UserSettings settings;
    private MessageAdapter messageAdapter;
    private final List<Message> messageList = new ArrayList<>();

    private int conversationId = -1;
    private AssistantMode activeMode = AssistantMode.GENERAL;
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

    @Override
    protected void onResume() {
        super.onResume();
        if (messageAdapter != null) {
            messageAdapter.notifyDataSetChanged();
        }
        initializeLocalModel();
    }

    private void init() {
        btnBack = findViewById(R.id.btnBack);
        btnChatMenu = findViewById(R.id.btnChatMenu);
        tvChatTitle = findViewById(R.id.tvChatTitle);
        tvActiveModeBadge = findViewById(R.id.tvActiveModeBadge);
        viewChatDot = findViewById(R.id.viewChatDot);
        tvChatStatus = findViewById(R.id.tvChatStatus);
        pbModelLoading = findViewById(R.id.pbModelLoading);
        layoutEmptyChat = findViewById(R.id.layoutEmptyChat);
        tvChatEmptyModeTitle = findViewById(R.id.tvChatEmptyModeTitle);
        tvChatEmptyModeDesc = findViewById(R.id.tvChatEmptyModeDesc);
        hsvSuggestions = findViewById(R.id.hsvSuggestions);
        layoutSuggestions = findViewById(R.id.layoutSuggestions);
        lvMessages = findViewById(R.id.lvMessages);
        etPrompt = findViewById(R.id.etPrompt);
        btnSend = findViewById(R.id.btnSend);
        btnStop = findViewById(R.id.btnStop);

        dbHelper = new ChatDbHelper(this);
        llmManager = LocalLlmManager.getInstance();
        settings = new UserSettings(this);
        messageAdapter = new MessageAdapter(this, messageList);
        messageAdapter.setOnMessageActionListener(this);
        lvMessages.setAdapter(messageAdapter);
    }

    private void loadConversationIfNeeded() {
        conversationId = getIntent().getIntExtra(EXTRA_CONVERSATION_ID, -1);
        pendingInitialPrompt = getIntent().getStringExtra(EXTRA_INITIAL_PROMPT);
        String requestedMode = getIntent().getStringExtra(EXTRA_MODE_ID);

        if (conversationId != -1) {
            Conversation conv = dbHelper.getOneConversation(conversationId);
            if (conv != null) {
                tvChatTitle.setText(conv.getTitre());
                activeMode = AssistantMode.fromId(conv.getModeId());
            }
            messageList.clear();
            messageList.addAll(dbHelper.getMessagesByConversation(conversationId));
            messageAdapter.notifyDataSetChanged();
            scrollToBottom();
        } else if (requestedMode != null && !requestedMode.isEmpty()) {
            activeMode = AssistantMode.fromId(requestedMode);
        }

        updateModeUi();
        updateEmptyState();
    }

    private void updateModeUi() {
        tvActiveModeBadge.setText(activeMode.getTitleResId());
        tvChatEmptyModeTitle.setText(activeMode.getTitleResId());
        tvChatEmptyModeDesc.setText(activeMode.getDescriptionResId());
        populateSuggestions();
    }

    private void populateSuggestions() {
        layoutSuggestions.removeAllViews();
        List<String> suggestions = PromptManager.getSuggestionsForMode(this, activeMode);
        int marginEnd = Math.round(8 * getResources().getDisplayMetrics().density);
        int padH = Math.round(12 * getResources().getDisplayMetrics().density);
        int padV = Math.round(6 * getResources().getDisplayMetrics().density);

        for (String suggestion : suggestions) {
            TextView chip = new TextView(this);
            chip.setText(suggestion);
            chip.setTextSize(12f);
            chip.setTextColor(getResources().getColor(R.color.primary_dark, null));
            chip.setBackgroundResource(R.drawable.bg_pill_chip);
            chip.setPadding(padH, padV, padH, padV);
            chip.setMaxLines(1);
            chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
            chip.setMaxWidth(Math.round(240 * getResources().getDisplayMetrics().density));

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            params.setMarginEnd(marginEnd);
            chip.setLayoutParams(params);

            chip.setOnClickListener(v -> sendPrompt(suggestion));
            layoutSuggestions.addView(chip);
        }
    }

    private void updateEmptyState() {
        boolean isEmpty = messageList.isEmpty();
        layoutEmptyChat.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        lvMessages.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        hsvSuggestions.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
    }

    private void setGeneratingUi(boolean generating) {
        btnSend.setVisibility(generating ? View.GONE : View.VISIBLE);
        btnStop.setVisibility(generating ? View.VISIBLE : View.GONE);
        if (generating) {
            pbModelLoading.setVisibility(View.VISIBLE);
            viewChatDot.setVisibility(View.GONE);
            tvChatStatus.setText(R.string.chat_generating_status);
        } else {
            pbModelLoading.setVisibility(View.GONE);
            viewChatDot.setVisibility(View.VISIBLE);
            viewChatDot.setBackgroundResource(llmManager.isInitialized() ? R.drawable.dot_online : R.drawable.dot_offline);
            tvChatStatus.setText(llmManager.isInitialized() ? R.string.chat_offline_active : R.string.chat_no_model_status);
        }
    }

    private void setSendEnabled(boolean enabled) {
        btnSend.setEnabled(enabled);
        btnSend.setAlpha(enabled ? 1.0f : 0.45f);
    }

    private void setupListeners() {
        btnBack.setOnClickListener(v -> finish());
        tvActiveModeBadge.setOnClickListener(v -> showModeSelectorDialog());
        btnChatMenu.setOnClickListener(this::showChatMenu);

        btnSend.setOnClickListener(v -> sendPrompt(etPrompt.getText().toString().trim()));
        btnStop.setOnClickListener(v -> {
            llmManager.cancelGeneration();
            Toast.makeText(this, R.string.generation_stopped, Toast.LENGTH_SHORT).show();
        });
    }

    private void showModeSelectorDialog() {
        AssistantMode[] modes = AssistantMode.values();
        String[] labels = new String[modes.length];
        for (int i = 0; i < modes.length; i++) {
            labels[i] = getString(modes[i].getTitleResId());
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.chat_change_mode)
                .setItems(labels, (dialog, which) -> {
                    activeMode = modes[which];
                    if (conversationId != -1) {
                        dbHelper.updateConversationMode(conversationId, activeMode.getId());
                    }
                    updateModeUi();
                })
                .show();
    }

    private void showChatMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, R.string.btn_history_short);
        menu.getMenu().add(0, 2, 1, R.string.action_summary);
        menu.getMenu().add(0, 3, 2, R.string.action_export_txt);
        menu.getMenu().add(0, 4, 3, R.string.action_export_pdf);
        menu.getMenu().add(0, 5, 4, R.string.settings_title);

        menu.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == 1) {
                startActivity(new Intent(this, HistoryActivity.class));
                return true;
            } else if (id == 2) {
                showConversationSummary();
                return true;
            } else if (id == 3) {
                exportCurrentConversation(false);
                return true;
            } else if (id == 4) {
                exportCurrentConversation(true);
                return true;
            } else if (id == 5) {
                startActivity(new Intent(this, SettingsActivity.class));
                return true;
            }
            return false;
        });
        menu.show();
    }

    private void showConversationSummary() {
        if (conversationId == -1 || messageList.isEmpty()) {
            Toast.makeText(this, R.string.history_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        SummaryManager.generateAndSaveSummary(conversationId, messageList, dbHelper, true, new SummaryManager.SummaryCallback() {
            @Override
            public void onSummaryReady(ConversationSummary summary) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    new AlertDialog.Builder(ChatActivity.this)
                            .setTitle(R.string.action_summary)
                            .setMessage(summary.getSummaryText())
                            .setPositiveButton(R.string.ok, null)
                            .show();
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> Toast.makeText(ChatActivity.this, message, Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void exportCurrentConversation(boolean asPdf) {
        if (conversationId == -1 || messageList.isEmpty()) {
            Toast.makeText(this, R.string.history_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Conversation conv = dbHelper.getOneConversation(conversationId);
            ConversationSummary summary = dbHelper.getConversationSummary(conversationId);
            File file = asPdf
                    ? ExportHelper.exportToPdf(this, conv, messageList, summary)
                    : ExportHelper.exportToTxt(this, conv, messageList, summary);
            ExportHelper.shareFile(this, file, asPdf ? "application/pdf" : "text/plain");
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.export_error, e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private void initializeLocalModel() {
        UserProfile profile = dbHelper.getUserProfile();
        File modelFile = ModelStorageHelper.findActiveOrFallbackModel(this, profile);
        if (modelFile == null) {
            pbModelLoading.setVisibility(View.GONE);
            viewChatDot.setVisibility(View.VISIBLE);
            viewChatDot.setBackgroundResource(R.drawable.dot_offline);
            setSendEnabled(false);
            tvChatStatus.setText(R.string.chat_no_model_status);
            return;
        }

        if (llmManager.isInitialized() && modelFile.getAbsolutePath().equals(llmManager.getLoadedModelPath())) {
            pbModelLoading.setVisibility(View.GONE);
            viewChatDot.setVisibility(View.VISIBLE);
            viewChatDot.setBackgroundResource(R.drawable.dot_online);
            setSendEnabled(true);
            tvChatStatus.setText(R.string.chat_ready_status);
            runPendingPromptIfAny();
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
                    runPendingPromptIfAny();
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

    private void runPendingPromptIfAny() {
        if (pendingInitialPrompt != null && !pendingInitialPrompt.trim().isEmpty()) {
            String promptToRun = pendingInitialPrompt.trim();
            pendingInitialPrompt = null;
            sendPrompt(promptToRun);
        }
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
        setGeneratingUi(true);

        String nowTime = getCurrentTime();
        String nowDateTime = getCurrentDateTime();
        if (conversationId == -1) {
            String title = promptText.length() > 36 ? promptText.substring(0, 36) + "…" : promptText;
            conversationId = (int) dbHelper.insertConversation(new Conversation(title, nowDateTime, activeMode.getId()));
            tvChatTitle.setText(title);
        } else {
            dbHelper.touchConversationUpdatedAt(conversationId, nowDateTime);
        }

        List<Message> historySnapshot = new ArrayList<>(messageList);
        ConversationSummary existingSummary = dbHelper.getConversationSummary(conversationId);
        ContextManager.ContextResult ctx = ContextManager.buildContext(historySnapshot, existingSummary, promptText);

        Message userMsg = new Message(conversationId, Message.ROLE_USER, promptText, nowTime);
        long userId = dbHelper.insertMessage(userMsg);
        userMsg.setId((int) userId);
        messageList.add(userMsg);

        Message botMsg = new Message(conversationId, Message.ROLE_ASSISTANT, "…", nowTime);
        messageList.add(botMsg);
        final int botIndex = messageList.size() - 1;
        updateEmptyState();
        messageAdapter.notifyDataSetChanged();
        scrollToBottom();

        UserProfile profile = dbHelper.getUserProfile();
        llmManager.generateReplyAsync(
                ctx.getSelectedMessages(),
                promptText,
                profile,
                activeMode,
                ctx.getSummaryToInject(),
                new LocalLlmManager.GenerationCallback() {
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
                        long botId = dbHelper.insertMessage(new Message(conversationId, Message.ROLE_ASSISTANT, finalAnswer, finalTime));

                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            Message finalBotMsg = messageList.get(botIndex);
                            finalBotMsg.setId((int) botId);
                            finalBotMsg.setContenu(finalAnswer);
                            finalBotMsg.setHorodatage(finalTime);
                            messageAdapter.notifyDataSetChanged();
                            scrollToBottom();
                            setGeneratingUi(false);
                            maybeRefreshSummaryInBackground();
                        });
                    }

                    @Override
                    public void onCancelled(String partialText) {
                        final String saved = (partialText != null && !partialText.trim().isEmpty())
                                ? partialText.trim()
                                : getString(R.string.generation_stopped);
                        final String finalTime = getCurrentTime();
                        long botId = dbHelper.insertMessage(new Message(conversationId, Message.ROLE_ASSISTANT, saved, finalTime));

                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            Message finalBotMsg = messageList.get(botIndex);
                            finalBotMsg.setId((int) botId);
                            finalBotMsg.setContenu(saved);
                            finalBotMsg.setHorodatage(finalTime);
                            messageAdapter.notifyDataSetChanged();
                            setGeneratingUi(false);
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
                            setGeneratingUi(false);
                            tvChatStatus.setText(errorMessage);
                        });
                    }
                }
        );
    }

    private void maybeRefreshSummaryInBackground() {
        if (!settings.isAutoSummarize() || conversationId == -1) {
            return;
        }
        ConversationSummary existing = dbHelper.getConversationSummary(conversationId);
        if (SummaryManager.shouldRefreshSummary(messageList.size(), existing)) {
            SummaryManager.generateAndSaveSummary(conversationId, messageList, dbHelper, false, null);
        }
    }

    // --- Actions sous les réponses de l'assistant ---

    @Override
    public void onCopy(Message message) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("Chatbot Local", message.getContenu()));
            Toast.makeText(this, R.string.copied_to_clipboard, Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onShare(Message message) {
        ExportHelper.shareText(this, message.getContenu());
    }

    @Override
    public void onRegenerate(int position, Message message) {
        if (!llmManager.isInitialized() || llmManager.isGenerating()) {
            return;
        }
        String previousUserPrompt = null;
        for (int i = position - 1; i >= 0; i--) {
            if (messageList.get(i).isUser()) {
                previousUserPrompt = messageList.get(i).getContenu();
                break;
            }
        }
        if (previousUserPrompt == null) {
            return;
        }

        List<Message> contextSlice = new ArrayList<>(messageList.subList(0, Math.max(0, position - 1)));
        ConversationSummary existingSummary = dbHelper.getConversationSummary(conversationId);
        ContextManager.ContextResult ctx = ContextManager.buildContext(contextSlice, existingSummary, previousUserPrompt);

        setGeneratingUi(true);
        message.setContenu("…");
        messageAdapter.notifyDataSetChanged();

        llmManager.generateReplyAsync(
                ctx.getSelectedMessages(),
                previousUserPrompt,
                dbHelper.getUserProfile(),
                activeMode,
                ctx.getSummaryToInject(),
                createUpdateCallback(position, message)
        );
    }

    @Override
    public void onTransform(int position, Message message, View anchor) {
        if (!llmManager.isInitialized() || llmManager.isGenerating()) {
            return;
        }
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, R.string.transform_shorten);
        menu.getMenu().add(0, 2, 1, R.string.transform_expand);
        menu.getMenu().add(0, 3, 2, R.string.transform_simplify);
        menu.getMenu().add(0, 4, 3, R.string.transform_translate_fr);
        menu.getMenu().add(0, 5, 4, R.string.transform_translate_en);
        menu.getMenu().add(0, 6, 5, R.string.transform_translate_ar);

        menu.setOnMenuItemClickListener(item -> {
            PromptManager.TransformAction action;
            switch (item.getItemId()) {
                case 1:
                    action = PromptManager.TransformAction.SHORTEN;
                    break;
                case 2:
                    action = PromptManager.TransformAction.EXPAND;
                    break;
                case 4:
                    action = PromptManager.TransformAction.TRANSLATE_FR;
                    break;
                case 5:
                    action = PromptManager.TransformAction.TRANSLATE_EN;
                    break;
                case 6:
                    action = PromptManager.TransformAction.TRANSLATE_AR;
                    break;
                case 3:
                default:
                    action = PromptManager.TransformAction.SIMPLIFY;
                    break;
            }
            runTransform(position, message, action);
            return true;
        });
        menu.show();
    }

    private void runTransform(int position, Message message, PromptManager.TransformAction action) {
        String original = message.getContenu();
        String userPrompt = PromptManager.buildTransformUserPrompt(action, original);
        String sysPrompt = PromptManager.getSystemInstruction(activeMode);

        setGeneratingUi(true);
        message.setContenu("…");
        messageAdapter.notifyDataSetChanged();

        llmManager.generateOneShotAsync(sysPrompt, userPrompt, 0.35f, createUpdateCallback(position, message));
    }

    private LocalLlmManager.GenerationCallback createUpdateCallback(int position, Message targetMessage) {
        return new LocalLlmManager.GenerationCallback() {
            @Override
            public void onToken(String partialText) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    targetMessage.setContenu(partialText);
                    messageAdapter.notifyDataSetChanged();
                });
            }

            @Override
            public void onComplete(String fullText) {
                String finalText = fullText.isEmpty() ? getString(R.string.empty_bot_reply) : fullText;
                String finalTime = getCurrentTime();
                dbHelper.updateMessageContent(targetMessage.getId(), finalText, finalTime);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    targetMessage.setContenu(finalText);
                    targetMessage.setHorodatage(finalTime);
                    messageAdapter.notifyDataSetChanged();
                    setGeneratingUi(false);
                });
            }

            @Override
            public void onCancelled(String partialText) {
                String finalText = (partialText != null && !partialText.trim().isEmpty())
                        ? partialText.trim()
                        : getString(R.string.generation_stopped);
                dbHelper.updateMessageContent(targetMessage.getId(), finalText, getCurrentTime());
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    targetMessage.setContenu(finalText);
                    messageAdapter.notifyDataSetChanged();
                    setGeneratingUi(false);
                });
            }

            @Override
            public void onError(String errorMessage) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    targetMessage.setContenu(errorMessage);
                    messageAdapter.notifyDataSetChanged();
                    setGeneratingUi(false);
                });
            }
        };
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
