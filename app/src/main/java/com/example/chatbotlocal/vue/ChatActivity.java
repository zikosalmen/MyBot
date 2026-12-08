package com.example.chatbotlocal.vue;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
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
import com.example.chatbotlocal.utils.DocumentImportHelper;
import com.example.chatbotlocal.utils.ExportHelper;
import com.example.chatbotlocal.utils.VoiceAssistantManager;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Activité principale de discussion hors ligne avec Qwen 2.5 0.5B.
 * Gère les modes spécialisés, la mémoire contextuelle, les suggestions,
 * l'arrêt de génération et les actions sur les réponses.
 */
public class ChatActivity extends AppCompatActivity implements MessageAdapter.OnMessageActionListener {

    public static final String EXTRA_CONVERSATION_ID = "conversation_id";
    public static final String EXTRA_INITIAL_PROMPT = "initial_prompt";
    public static final String EXTRA_MODE_ID = "mode_id";
    public static final String EXTRA_START_VOICE = "start_voice";
    public static final String EXTRA_ATTACHMENT_NAME = "attachment_name";
    public static final String EXTRA_ATTACHMENT_TEXT = "attachment_text";
    public static final String EXTRA_ATTACHMENT_TYPE = "attachment_type";
    public static final String EXTRA_ATTACHMENT_PREVIEW_LABEL = "attachment_preview_label";
    public static final String EXTRA_ATTACHMENT_PREVIEW_URI = "attachment_preview_uri";
    public static final String EXTRA_ATTACHMENT_TOTAL_CHARS = "attachment_total_chars";

    private ImageButton btnBack;
    private ImageButton btnVoiceAutoSpeak;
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
    private View layoutAttachmentPreview;
    private ProgressBar pbAttachment;
    private ImageView ivAttachmentThumb;
    private TextView tvAttachmentName;
    private ImageButton btnRemoveAttachment;
    private ImageButton btnAttach;
    private EditText etPrompt;
    private ImageButton btnMic;
    private ImageButton btnSend;
    private ImageButton btnStop;

    private View layoutVoiceOverlay;
    private View viewVoicePulseHalo;
    private TextView tvVoiceState;
    private TextView tvVoiceTranscript;
    private Button btnVoiceAction;
    private Button btnCloseVoice;

    private ChatDbHelper dbHelper;
    private LocalLlmManager llmManager;
    private UserSettings settings;
    private VoiceAssistantManager voiceManager;
    private MessageAdapter messageAdapter;
    private final List<Message> messageList = new ArrayList<>();
    private final ExecutorService importExecutor = Executors.newSingleThreadExecutor();

    private int conversationId = -1;
    private AssistantMode activeMode = AssistantMode.GENERAL;
    private String pendingInitialPrompt = null;
    private DocumentImportHelper.ImportedDocument pendingAttachment = null;
    private boolean isExtractingAttachment = false;
    private Uri pendingCameraUri = null;
    private boolean isVoiceModeActive = false;
    private boolean isAutoSpeakEnabled = false;
    private boolean pendingVoiceStart = false;

    private final ActivityResultLauncher<String> micPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    enterLiveVoiceMode();
                } else {
                    Toast.makeText(this, R.string.voice_error_permission, Toast.LENGTH_LONG).show();
                }
            });

    private final ActivityResultLauncher<String[]> textPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(),
                    uri -> handlePickedDocument(uri, DocumentImportHelper.ImportType.TEXT));

    private final ActivityResultLauncher<String[]> photoPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(),
                    uri -> handlePickedDocument(uri, DocumentImportHelper.ImportType.PHOTO));

    private final ActivityResultLauncher<String[]> pdfPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(),
                    uri -> handlePickedDocument(uri, DocumentImportHelper.ImportType.PDF));

    private final ActivityResultLauncher<Uri> cameraLauncher =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), success -> {
                if (success && pendingCameraUri != null) {
                    handlePickedDocument(pendingCameraUri, DocumentImportHelper.ImportType.PHOTO);
                }
            });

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
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (isVoiceModeActive) {
                    exitLiveVoiceMode();
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });
        initializeLocalModel();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (voiceManager != null && settings != null) {
            voiceManager.setPreferredLanguageCode(settings.getLanguageCode());
        }
        if (messageAdapter != null) {
            messageAdapter.notifyDataSetChanged();
        }
        initializeLocalModel();
    }

    private void init() {
        btnBack = findViewById(R.id.btnBack);
        btnVoiceAutoSpeak = findViewById(R.id.btnVoiceAutoSpeak);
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
        layoutAttachmentPreview = findViewById(R.id.layoutAttachmentPreview);
        pbAttachment = findViewById(R.id.pbAttachment);
        ivAttachmentThumb = findViewById(R.id.ivAttachmentThumb);
        tvAttachmentName = findViewById(R.id.tvAttachmentName);
        btnRemoveAttachment = findViewById(R.id.btnRemoveAttachment);
        btnAttach = findViewById(R.id.btnAttach);
        etPrompt = findViewById(R.id.etPrompt);
        btnMic = findViewById(R.id.btnMic);
        btnSend = findViewById(R.id.btnSend);
        btnStop = findViewById(R.id.btnStop);

        layoutVoiceOverlay = findViewById(R.id.layoutVoiceOverlay);
        viewVoicePulseHalo = findViewById(R.id.viewVoicePulseHalo);
        tvVoiceState = findViewById(R.id.tvVoiceState);
        tvVoiceTranscript = findViewById(R.id.tvVoiceTranscript);
        btnVoiceAction = findViewById(R.id.btnVoiceAction);
        btnCloseVoice = findViewById(R.id.btnCloseVoice);

        dbHelper = new ChatDbHelper(this);
        llmManager = LocalLlmManager.getInstance();
        settings = new UserSettings(this);
        voiceManager = new VoiceAssistantManager(this, settings.getLanguageCode());
        setupVoiceCallbacks();

        messageAdapter = new MessageAdapter(this, messageList);
        messageAdapter.setOnMessageActionListener(this);
        lvMessages.setAdapter(messageAdapter);
        updateAutoSpeakButtonUi();
    }

    private void loadConversationIfNeeded() {
        conversationId = getIntent().getIntExtra(EXTRA_CONVERSATION_ID, -1);
        pendingInitialPrompt = getIntent().getStringExtra(EXTRA_INITIAL_PROMPT);
        pendingVoiceStart = getIntent().getBooleanExtra(EXTRA_START_VOICE, false);
        String requestedMode = getIntent().getStringExtra(EXTRA_MODE_ID);

        String extraAttName = getIntent().getStringExtra(EXTRA_ATTACHMENT_NAME);
        String extraAttText = getIntent().getStringExtra(EXTRA_ATTACHMENT_TEXT);
        if (extraAttName != null && extraAttText != null && !extraAttText.isEmpty()) {
            String typeStr = getIntent().getStringExtra(EXTRA_ATTACHMENT_TYPE);
            DocumentImportHelper.ImportType type = DocumentImportHelper.ImportType.TEXT;
            if (typeStr != null) {
                try {
                    type = DocumentImportHelper.ImportType.valueOf(typeStr);
                } catch (IllegalArgumentException ignored) {
                }
            }
            String previewLabel = getIntent().getStringExtra(EXTRA_ATTACHMENT_PREVIEW_LABEL);
            String previewUri = getIntent().getStringExtra(EXTRA_ATTACHMENT_PREVIEW_URI);
            int totalChars = getIntent().getIntExtra(EXTRA_ATTACHMENT_TOTAL_CHARS, extraAttText.length());
            if (previewLabel == null || previewLabel.isEmpty()) {
                previewLabel = getString(R.string.attach_ready_summary, extraAttName, totalChars);
            }
            pendingAttachment = new DocumentImportHelper.ImportedDocument(
                    type, extraAttName, extraAttText, previewLabel, previewUri, totalChars
            );
            showAttachmentReadyUi(pendingAttachment);
        }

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
        btnMic.setOnClickListener(v -> requestVoiceMode());
        btnVoiceAutoSpeak.setOnClickListener(v -> toggleAutoSpeak());
        btnVoiceAction.setOnClickListener(v -> handleVoiceOverlayAction());
        btnCloseVoice.setOnClickListener(v -> exitLiveVoiceMode());
        btnAttach.setOnClickListener(this::showAttachMenu);
        btnRemoveAttachment.setOnClickListener(v -> clearAttachment());
        btnStop.setOnClickListener(v -> {
            llmManager.cancelGeneration();
            if (voiceManager != null) {
                voiceManager.stopSpeaking();
            }
            Toast.makeText(this, R.string.generation_stopped, Toast.LENGTH_SHORT).show();
        });
    }

    private void setupVoiceCallbacks() {
        voiceManager.setListener(new VoiceAssistantManager.VoiceListener() {
            @Override
            public void onListeningStarted() {
                if (!isVoiceModeActive) {
                    return;
                }
                tvVoiceState.setText(R.string.voice_state_listening);
                tvVoiceTranscript.setText("");
                btnVoiceAction.setText(R.string.voice_btn_talk);
            }

            @Override
            public void onRmsChanged(float rmsdB) {
                if (!isVoiceModeActive) {
                    return;
                }
                float clamped = Math.max(0f, Math.min(1f, rmsdB / 12f));
                float scale = 1.0f + (clamped * 0.35f);
                viewVoicePulseHalo.setScaleX(scale);
                viewVoicePulseHalo.setScaleY(scale);
                viewVoicePulseHalo.setAlpha(0.30f + (clamped * 0.45f));
            }

            @Override
            public void onPartialTranscript(String partialText) {
                if (!isVoiceModeActive) {
                    return;
                }
                tvVoiceTranscript.setText(partialText);
            }

            @Override
            public void onFinalTranscript(String finalText) {
                if (!isVoiceModeActive) {
                    return;
                }
                viewVoicePulseHalo.setScaleX(1.0f);
                viewVoicePulseHalo.setScaleY(1.0f);
                tvVoiceState.setText(R.string.voice_state_thinking);
                tvVoiceTranscript.setText(finalText);
                btnVoiceAction.setText(R.string.voice_btn_interrupt);
                sendPrompt(finalText);
            }

            @Override
            public void onSpeechError(int errorCode, String message) {
                if (!isVoiceModeActive) {
                    return;
                }
                viewVoicePulseHalo.setScaleX(1.0f);
                viewVoicePulseHalo.setScaleY(1.0f);
                tvVoiceState.setText(message);
                btnVoiceAction.setText(R.string.voice_btn_talk);
            }

            @Override
            public void onSpeakingStarted() {
                if (!isVoiceModeActive) {
                    return;
                }
                tvVoiceState.setText(R.string.voice_state_speaking);
                btnVoiceAction.setText(R.string.voice_btn_interrupt);
            }

            @Override
            public void onSpeakingFinished() {
                if (!isVoiceModeActive) {
                    return;
                }
                if (!llmManager.isGenerating() && !voiceManager.isListening()) {
                    voiceManager.startListening();
                }
            }
        });
    }

    private void toggleAutoSpeak() {
        isAutoSpeakEnabled = !isAutoSpeakEnabled;
        if (!isAutoSpeakEnabled && voiceManager != null) {
            voiceManager.stopSpeaking();
        }
        updateAutoSpeakButtonUi();
        Toast.makeText(
                this,
                isAutoSpeakEnabled ? R.string.voice_auto_on : R.string.voice_auto_off,
                Toast.LENGTH_SHORT
        ).show();
    }

    private void updateAutoSpeakButtonUi() {
        btnVoiceAutoSpeak.setImageResource(
                (isAutoSpeakEnabled || isVoiceModeActive) ? R.drawable.ic_volume_on : R.drawable.ic_volume_off
        );
    }

    private void requestVoiceMode() {
        if (!llmManager.isInitialized()) {
            Toast.makeText(this, R.string.chat_loading_model, Toast.LENGTH_SHORT).show();
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED) {
            enterLiveVoiceMode();
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO);
        }
    }

    private void enterLiveVoiceMode() {
        if (!VoiceAssistantManager.isSpeechRecognitionAvailable(this)) {
            Toast.makeText(this, R.string.voice_unavailable, Toast.LENGTH_LONG).show();
            return;
        }
        isVoiceModeActive = true;
        isAutoSpeakEnabled = true;
        updateAutoSpeakButtonUi();
        layoutVoiceOverlay.setVisibility(View.VISIBLE);
        tvVoiceState.setText(R.string.voice_state_listening);
        tvVoiceTranscript.setText("");
        btnVoiceAction.setText(R.string.voice_btn_talk);
        voiceManager.startListening();
    }

    private void handleVoiceOverlayAction() {
        if (llmManager.isGenerating()) {
            llmManager.cancelGeneration();
            voiceManager.stopSpeaking();
            voiceManager.startListening();
            return;
        }
        if (voiceManager.isSpeaking()) {
            voiceManager.stopSpeaking();
            voiceManager.startListening();
            return;
        }
        if (voiceManager.isListening()) {
            voiceManager.stopListening();
            tvVoiceState.setText(R.string.voice_state_paused);
            btnVoiceAction.setText(R.string.voice_btn_talk);
        } else {
            voiceManager.startListening();
        }
    }

    private void exitLiveVoiceMode() {
        isVoiceModeActive = false;
        if (voiceManager != null) {
            voiceManager.cancelListening();
            voiceManager.stopSpeaking();
        }
        layoutVoiceOverlay.setVisibility(View.GONE);
        updateAutoSpeakButtonUi();
    }

    private void showAttachMenu(View anchor) {
        if (isExtractingAttachment || llmManager.isGenerating()) {
            return;
        }
        DocumentImportHelper.showImportBottomSheet(
                this,
                () -> textPickerLauncher.launch(new String[]{"text/*", "application/json", "application/xml"}),
                () -> photoPickerLauncher.launch(new String[]{"image/*"}),
                () -> pdfPickerLauncher.launch(new String[]{"application/pdf"}),
                this::launchCameraCapture
        );
    }

    private void launchCameraCapture() {
        try {
            pendingCameraUri = DocumentImportHelper.createCameraOutputUri(this);
            cameraLauncher.launch(pendingCameraUri);
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.attach_error, e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private void handlePickedDocument(Uri uri, DocumentImportHelper.ImportType type) {
        if (uri == null) {
            return;
        }
        String fileName = DocumentImportHelper.resolveFileName(this, uri, type);
        isExtractingAttachment = true;
        layoutAttachmentPreview.setVisibility(View.VISIBLE);
        pbAttachment.setVisibility(View.VISIBLE);
        ivAttachmentThumb.setVisibility(View.GONE);
        btnRemoveAttachment.setVisibility(View.GONE);
        tvAttachmentName.setText(getString(R.string.attach_extracting, fileName));

        importExecutor.execute(() -> {
            try {
                DocumentImportHelper.ImportedDocument doc = DocumentImportHelper.importDocument(ChatActivity.this, uri, type);
                runOnUiThread(() -> {
                    isExtractingAttachment = false;
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    pendingAttachment = doc;
                    showAttachmentReadyUi(doc);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    isExtractingAttachment = false;
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    clearAttachment();
                    Toast.makeText(
                            ChatActivity.this,
                            getString(R.string.attach_error, e.getMessage()),
                            Toast.LENGTH_LONG
                    ).show();
                });
            }
        });
    }

    private void showAttachmentReadyUi(DocumentImportHelper.ImportedDocument doc) {
        layoutAttachmentPreview.setVisibility(View.VISIBLE);
        pbAttachment.setVisibility(View.GONE);
        btnRemoveAttachment.setVisibility(View.VISIBLE);
        tvAttachmentName.setText(doc.getPreviewLabel());
        if (doc.getType() == DocumentImportHelper.ImportType.PHOTO && doc.getPreviewUri() != null) {
            ivAttachmentThumb.setVisibility(View.VISIBLE);
            ivAttachmentThumb.setImageURI(Uri.parse(doc.getPreviewUri()));
        } else {
            ivAttachmentThumb.setVisibility(View.GONE);
        }
    }

    private void clearAttachment() {
        pendingAttachment = null;
        isExtractingAttachment = false;
        layoutAttachmentPreview.setVisibility(View.GONE);
        pbAttachment.setVisibility(View.GONE);
        ivAttachmentThumb.setVisibility(View.GONE);
        ivAttachmentThumb.setImageDrawable(null);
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
        } else if (pendingAttachment != null) {
            sendPrompt("");
        } else if (pendingVoiceStart) {
            pendingVoiceStart = false;
            requestVoiceMode();
        }
    }

    private void sendPrompt(String promptText) {
        if (isExtractingAttachment) {
            return;
        }
        String cleanUserQuestion = promptText != null ? promptText.trim() : "";
        if (cleanUserQuestion.isEmpty() && pendingAttachment == null) {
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

        if (cleanUserQuestion.isEmpty()) {
            cleanUserQuestion = (pendingAttachment != null
                    && pendingAttachment.getType() == DocumentImportHelper.ImportType.PHOTO)
                    ? getString(R.string.attach_default_photo_prompt)
                    : getString(R.string.attach_default_prompt);
        }

        final DocumentImportHelper.ImportedDocument attachedDoc = pendingAttachment;
        final String displayUserText;
        final String llmPromptText;
        if (attachedDoc != null) {
            displayUserText = "[" + attachedDoc.getFileName() + "]\n" + cleanUserQuestion;
            if (attachedDoc.getType() == DocumentImportHelper.ImportType.PHOTO) {
                llmPromptText = "Tu disposes d'un capteur de vision local qui a déjà analysé l'image de l'utilisateur. "
                        + "Ne dis jamais que tu n'as pas accès à la photo : utilise directement ces résultats d'analyse pour répondre en français ou dans la langue de la demande.\n\n"
                        + attachedDoc.getExtractedText()
                        + "\n\nDemande de l'utilisateur : " + cleanUserQuestion;
            } else {
                llmPromptText = cleanUserQuestion
                        + "\n\nContenu extrait du fichier (" + attachedDoc.getFileName() + ") :\n"
                        + attachedDoc.getExtractedText();
            }
            clearAttachment();
        } else {
            displayUserText = cleanUserQuestion;
            llmPromptText = cleanUserQuestion;
        }

        etPrompt.setText("");
        setGeneratingUi(true);

        String nowTime = getCurrentTime();
        String nowDateTime = getCurrentDateTime();
        if (conversationId == -1) {
            String title = displayUserText.length() > 36 ? displayUserText.substring(0, 36) + "…" : displayUserText;
            conversationId = (int) dbHelper.insertConversation(new Conversation(title, nowDateTime, activeMode.getId()));
            tvChatTitle.setText(title);
        } else {
            dbHelper.touchConversationUpdatedAt(conversationId, nowDateTime);
        }

        List<Message> historySnapshot = new ArrayList<>(messageList);
        ConversationSummary existingSummary = dbHelper.getConversationSummary(conversationId);
        ContextManager.ContextResult ctx = ContextManager.buildContext(historySnapshot, existingSummary, llmPromptText);

        Message userMsg = new Message(conversationId, Message.ROLE_USER, displayUserText, nowTime);
        long userId = dbHelper.insertMessage(userMsg);
        userMsg.setId((int) userId);
        messageList.add(userMsg);

        Message botMsg = new Message(conversationId, Message.ROLE_ASSISTANT, "", nowTime);
        botMsg.setThinking(true);
        messageList.add(botMsg);
        final int botIndex = messageList.size() - 1;
        updateEmptyState();
        messageAdapter.notifyDataSetChanged();
        scrollToBottom();

        UserProfile profile = dbHelper.getUserProfile();
        if (voiceManager != null) {
            voiceManager.resetStreamingCursor();
        }
        final boolean shouldSpeakReply = isVoiceModeActive || isAutoSpeakEnabled;

        llmManager.generateReplyAsync(
                ctx.getSelectedMessages(),
                llmPromptText,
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
                            Message currentBot = messageList.get(botIndex);
                            if (partialText != null && !partialText.trim().isEmpty()) {
                                currentBot.setThinking(false);
                                currentBot.setContenu(partialText);
                                messageAdapter.notifyDataSetChanged();
                                scrollToBottom();
                                if (isVoiceModeActive) {
                                    tvVoiceTranscript.setText(partialText);
                                }
                                if (shouldSpeakReply && voiceManager != null) {
                                    voiceManager.onStreamingToken(partialText);
                                }
                            }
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
                            finalBotMsg.setThinking(false);
                            finalBotMsg.setContenu(finalAnswer);
                            finalBotMsg.setHorodatage(finalTime);
                            messageAdapter.notifyDataSetChanged();
                            scrollToBottom();
                            setGeneratingUi(false);
                            if (isVoiceModeActive) {
                                tvVoiceTranscript.setText(finalAnswer);
                            }
                            if (shouldSpeakReply && voiceManager != null) {
                                voiceManager.flushStreamingEnd(finalAnswer);
                            }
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
                            finalBotMsg.setThinking(false);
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
                            Message errBot = messageList.get(botIndex);
                            errBot.setThinking(false);
                            errBot.setContenu(errorMessage);
                            messageAdapter.notifyDataSetChanged();
                            setGeneratingUi(false);
                            tvChatStatus.setText(errorMessage);
                            if (isVoiceModeActive) {
                                tvVoiceState.setText(errorMessage);
                                btnVoiceAction.setText(R.string.voice_btn_talk);
                            }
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
    public void onSpeak(Message message) {
        if (voiceManager != null && message != null) {
            voiceManager.speakFullMessage(message.getContenu());
        }
    }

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
        message.setThinking(true);
        message.setContenu("");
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
        message.setThinking(true);
        message.setContenu("");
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
                    if (partialText != null && !partialText.trim().isEmpty()) {
                        targetMessage.setThinking(false);
                        targetMessage.setContenu(partialText);
                        messageAdapter.notifyDataSetChanged();
                    }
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
                    targetMessage.setThinking(false);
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
                    targetMessage.setThinking(false);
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
                    targetMessage.setThinking(false);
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
        if (voiceManager != null) {
            voiceManager.shutdown();
        }
        importExecutor.shutdownNow();
        if (dbHelper != null) {
            dbHelper.close();
        }
    }
}
