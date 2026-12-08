package com.example.chatbotlocal.vue;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.chatbotlocal.R;
import com.example.chatbotlocal.ai.LocalLlmManager;
import com.example.chatbotlocal.ai.ModelCatalog;
import com.example.chatbotlocal.ai.ModelInfo;
import com.example.chatbotlocal.ai.ModelStorageHelper;
import com.example.chatbotlocal.database.ChatDbHelper;
import com.example.chatbotlocal.model.AssistantMode;
import com.example.chatbotlocal.model.UserProfile;
import com.example.chatbotlocal.model.UserSettings;
import com.example.chatbotlocal.utils.DocumentImportHelper;
import com.example.chatbotlocal.utils.LanguageHelper;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Écran d'accueil moderne de Chatbot Local :
 * - Applique le thème, la langue et le verrouillage par code PIN
 * - Vérifie l'onboarding et le chargement initial du modèle
 * - Donne accès aux modes spécialisés, à l'historique, aux paramètres et à la saisie rapide
 */
public class HomeActivity extends AppCompatActivity {

    public static final String EXTRA_CONVERSATION_ID = "conversation_id";

    private View viewModelDot;
    private ProgressBar pbHomeStatus;
    private TextView tvModelStatus;
    private TextView tvHomeTitle;
    private TextView tvModelHint;
    private EditText etHomePrompt;
    private ImageButton btnHomeAttach;
    private View layoutHomeAttachmentPreview;
    private ProgressBar pbHomeAttachment;
    private ImageView ivHomeAttachmentThumb;
    private TextView tvHomeAttachmentName;
    private ImageButton btnRemoveHomeAttachment;
    private ImageButton btnHomeMic;
    private ImageButton btnNewChat;
    private Button btnStartNewChat;
    private View btnHistory;
    private ImageButton btnSettings;
    private View btnAllModes;
    private LinearLayout layoutQuickModes;

    private ChatDbHelper dbHelper;
    private LocalLlmManager llmManager;
    private UserProfile userProfile;
    private UserSettings settings;
    private final ExecutorService importExecutor = Executors.newSingleThreadExecutor();
    private DocumentImportHelper.ImportedDocument pendingAttachment = null;
    private boolean isExtractingAttachment = false;
    private Uri pendingCameraUri = null;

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
        settings = new UserSettings(this);
        settings.applySavedTheme();
        LanguageHelper.applyLanguage(settings.getLanguageCode());

        super.onCreate(savedInstanceState);

        dbHelper = new ChatDbHelper(this);
        userProfile = dbHelper.getUserProfile();
        if (userProfile == null) {
            startActivity(new Intent(this, OnboardingActivity.class));
            finish();
            return;
        }
        if (!userProfile.isModelInitialized() && !settings.isSkipModelSetup()) {
            startActivity(new Intent(this, ModelLoadingActivity.class));
            finish();
            return;
        }
        if (settings.isPinEnabled() && !UserSettings.isSessionUnlocked()) {
            startActivity(new Intent(this, PinLockActivity.class));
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
        handleConversationIntentIfAny(getIntent());
        ensureModelReady();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleConversationIntentIfAny(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (dbHelper == null) {
            return;
        }
        userProfile = dbHelper.getUserProfile();
        refreshGreetingAndModelHint();
        ensureModelReady();
    }

    private void init() {
        viewModelDot = findViewById(R.id.viewModelDot);
        pbHomeStatus = findViewById(R.id.pbHomeStatus);
        tvModelStatus = findViewById(R.id.tvModelStatus);
        tvHomeTitle = findViewById(R.id.tvHomeTitle);
        tvModelHint = findViewById(R.id.tvModelHint);
        etHomePrompt = findViewById(R.id.etHomePrompt);
        btnHomeAttach = findViewById(R.id.btnHomeAttach);
        layoutHomeAttachmentPreview = findViewById(R.id.layoutHomeAttachmentPreview);
        pbHomeAttachment = findViewById(R.id.pbHomeAttachment);
        ivHomeAttachmentThumb = findViewById(R.id.ivHomeAttachmentThumb);
        tvHomeAttachmentName = findViewById(R.id.tvHomeAttachmentName);
        btnRemoveHomeAttachment = findViewById(R.id.btnRemoveHomeAttachment);
        btnHomeMic = findViewById(R.id.btnHomeMic);
        btnNewChat = findViewById(R.id.btnNewChat);
        btnStartNewChat = findViewById(R.id.btnStartNewChat);
        btnHistory = findViewById(R.id.btnHistory);
        btnSettings = findViewById(R.id.btnSettings);
        btnAllModes = findViewById(R.id.btnAllModes);
        layoutQuickModes = findViewById(R.id.layoutQuickModes);

        llmManager = LocalLlmManager.getInstance();
        populateQuickModes();
        refreshGreetingAndModelHint();
    }

    private void populateQuickModes() {
        layoutQuickModes.removeAllViews();
        int padH = dpToPx(14);
        int padV = dpToPx(12);
        int marginEnd = dpToPx(10);

        for (AssistantMode mode : AssistantMode.values()) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.START);
            card.setBackgroundResource(R.drawable.bg_card);
            card.setPadding(padH, padV, padH, padV);

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    dpToPx(150),
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            params.setMarginEnd(marginEnd);
            card.setLayoutParams(params);

            ImageView icon = new ImageView(this);
            icon.setImageResource(R.drawable.ic_sparkles);
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dpToPx(22), dpToPx(22));
            icon.setLayoutParams(iconParams);

            TextView tvTitle = new TextView(this);
            tvTitle.setText(mode.getTitleResId());
            tvTitle.setTextColor(getResources().getColor(R.color.text_primary, null));
            tvTitle.setTextSize(13f);
            tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);
            tvTitle.setMaxLines(1);
            tvTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            titleParams.topMargin = dpToPx(8);
            tvTitle.setLayoutParams(titleParams);

            TextView tvDesc = new TextView(this);
            tvDesc.setText(mode.getDescriptionResId());
            tvDesc.setTextColor(getResources().getColor(R.color.text_secondary, null));
            tvDesc.setTextSize(11f);
            tvDesc.setMaxLines(2);
            tvDesc.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams descParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            descParams.topMargin = dpToPx(4);
            tvDesc.setLayoutParams(descParams);

            card.addView(icon);
            card.addView(tvTitle);
            card.addView(tvDesc);

            card.setOnClickListener(v -> openChat(AssistantMode.fromId(mode.getId()), null));
            layoutQuickModes.addView(card);
        }
    }

    private void setupListeners() {
        btnStartNewChat.setOnClickListener(v -> openChat(AssistantMode.GENERAL, null));

        btnHomeAttach.setOnClickListener(this::showAttachMenu);
        btnRemoveHomeAttachment.setOnClickListener(v -> clearAttachment());
        btnHomeMic.setOnClickListener(v -> openVoiceChat());

        btnNewChat.setOnClickListener(v -> {
            if (isExtractingAttachment) {
                return;
            }
            String prompt = etHomePrompt.getText().toString().trim();
            if (prompt.isEmpty() && pendingAttachment == null) {
                Toast.makeText(this, R.string.prompt_empty_warning, Toast.LENGTH_SHORT).show();
                return;
            }
            etHomePrompt.setText("");
            openChat(AssistantMode.GENERAL, prompt);
        });

        btnHistory.setOnClickListener(v ->
                startActivity(new Intent(HomeActivity.this, HistoryActivity.class))
        );

        btnSettings.setOnClickListener(v ->
                startActivity(new Intent(HomeActivity.this, SettingsActivity.class))
        );

        btnAllModes.setOnClickListener(v ->
                startActivity(new Intent(HomeActivity.this, ModesActivity.class))
        );
    }

    private void showAttachMenu(View anchor) {
        if (isExtractingAttachment) {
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
        layoutHomeAttachmentPreview.setVisibility(View.VISIBLE);
        pbHomeAttachment.setVisibility(View.VISIBLE);
        ivHomeAttachmentThumb.setVisibility(View.GONE);
        btnRemoveHomeAttachment.setVisibility(View.GONE);
        tvHomeAttachmentName.setText(getString(R.string.attach_extracting, fileName));

        importExecutor.execute(() -> {
            try {
                DocumentImportHelper.ImportedDocument doc = DocumentImportHelper.importDocument(HomeActivity.this, uri, type);
                runOnUiThread(() -> {
                    isExtractingAttachment = false;
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    pendingAttachment = doc;
                    layoutHomeAttachmentPreview.setVisibility(View.VISIBLE);
                    pbHomeAttachment.setVisibility(View.GONE);
                    btnRemoveHomeAttachment.setVisibility(View.VISIBLE);
                    tvHomeAttachmentName.setText(doc.getPreviewLabel());
                    if (doc.getType() == DocumentImportHelper.ImportType.PHOTO && doc.getPreviewUri() != null) {
                        ivHomeAttachmentThumb.setVisibility(View.VISIBLE);
                        ivHomeAttachmentThumb.setImageURI(Uri.parse(doc.getPreviewUri()));
                    } else {
                        ivHomeAttachmentThumb.setVisibility(View.GONE);
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    isExtractingAttachment = false;
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    clearAttachment();
                    Toast.makeText(
                            HomeActivity.this,
                            getString(R.string.attach_error, e.getMessage()),
                            Toast.LENGTH_LONG
                    ).show();
                });
            }
        });
    }

    private void clearAttachment() {
        pendingAttachment = null;
        isExtractingAttachment = false;
        layoutHomeAttachmentPreview.setVisibility(View.GONE);
        pbHomeAttachment.setVisibility(View.GONE);
        ivHomeAttachmentThumb.setVisibility(View.GONE);
        ivHomeAttachmentThumb.setImageDrawable(null);
    }

    private void openVoiceChat() {
        Intent intent = new Intent(HomeActivity.this, ChatActivity.class);
        intent.putExtra(ChatActivity.EXTRA_MODE_ID, AssistantMode.GENERAL.getId());
        intent.putExtra(ChatActivity.EXTRA_START_VOICE, true);
        startActivity(intent);
    }

    private void openChat(AssistantMode mode, String initialPrompt) {
        Intent intent = new Intent(HomeActivity.this, ChatActivity.class);
        intent.putExtra(ChatActivity.EXTRA_MODE_ID, mode.getId());
        if (initialPrompt != null && !initialPrompt.isEmpty()) {
            intent.putExtra(ChatActivity.EXTRA_INITIAL_PROMPT, initialPrompt);
        }
        if (pendingAttachment != null) {
            intent.putExtra(ChatActivity.EXTRA_ATTACHMENT_NAME, pendingAttachment.getFileName());
            intent.putExtra(ChatActivity.EXTRA_ATTACHMENT_TEXT, pendingAttachment.getExtractedText());
            intent.putExtra(ChatActivity.EXTRA_ATTACHMENT_TYPE, pendingAttachment.getType().name());
            intent.putExtra(ChatActivity.EXTRA_ATTACHMENT_PREVIEW_LABEL, pendingAttachment.getPreviewLabel());
            intent.putExtra(ChatActivity.EXTRA_ATTACHMENT_PREVIEW_URI, pendingAttachment.getPreviewUri());
            intent.putExtra(ChatActivity.EXTRA_ATTACHMENT_TOTAL_CHARS, pendingAttachment.getTotalChars());
            clearAttachment();
        }
        startActivity(intent);
    }

    private void handleConversationIntentIfAny(Intent intent) {
        if (intent == null) {
            return;
        }
        int requestedId = intent.getIntExtra(EXTRA_CONVERSATION_ID, -1);
        if (requestedId != -1) {
            Intent chatIntent = new Intent(this, ChatActivity.class);
            chatIntent.putExtra(ChatActivity.EXTRA_CONVERSATION_ID, requestedId);
            startActivity(chatIntent);
        }
    }

    private void refreshGreetingAndModelHint() {
        if (userProfile != null && !userProfile.getDisplayFirstName().isEmpty()) {
            tvHomeTitle.setText(getString(R.string.home_title_user, userProfile.getDisplayFirstName()));
        } else {
            tvHomeTitle.setText(R.string.home_title);
        }

        ModelInfo activeInfo = getActiveModelInfo();
        File modelFile = ModelStorageHelper.findActiveOrFallbackModel(this, userProfile);
        if (modelFile != null) {
            long sizeMb = modelFile.length() / (1024 * 1024);
            tvModelHint.setText(getString(R.string.home_subtitle_ready_named, activeInfo.getDisplayName(), sizeMb));
        } else {
            tvModelHint.setText(R.string.home_subtitle_missing);
        }
    }

    private ModelInfo getActiveModelInfo() {
        if (userProfile != null && userProfile.getSelectedModelId() != null) {
            return ModelCatalog.getById(userProfile.getSelectedModelId());
        }
        return ModelCatalog.QWEN_1_5B;
    }

    private void ensureModelReady() {
        File modelFile = ModelStorageHelper.findActiveOrFallbackModel(this, userProfile);
        if (modelFile == null) {
            pbHomeStatus.setVisibility(View.GONE);
            viewModelDot.setVisibility(View.VISIBLE);
            viewModelDot.setBackgroundResource(R.drawable.dot_offline);
            tvModelStatus.setText(R.string.home_badge_missing);
            return;
        }

        if (llmManager.isInitialized() && modelFile.getAbsolutePath().equals(llmManager.getLoadedModelPath())) {
            showReadyStatus();
            return;
        }

        pbHomeStatus.setVisibility(View.VISIBLE);
        viewModelDot.setVisibility(View.GONE);
        tvModelStatus.setText(R.string.home_badge_loading);

        llmManager.initializeAsync(this, modelFile.getAbsolutePath(), new LocalLlmManager.InitCallback() {
            @Override
            public void onReady(String modelName) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        showReadyStatus();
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
        tvModelStatus.setText(getString(R.string.home_badge_ready_named, getActiveModelInfo().getDisplayName()));
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        importExecutor.shutdownNow();
        if (dbHelper != null) {
            dbHelper.close();
        }
    }
}
