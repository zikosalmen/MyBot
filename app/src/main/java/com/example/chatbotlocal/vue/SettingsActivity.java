package com.example.chatbotlocal.vue;

import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.text.format.Formatter;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.chatbotlocal.R;
import com.example.chatbotlocal.ai.LocalLlmManager;
import com.example.chatbotlocal.ai.ModelCatalog;
import com.example.chatbotlocal.ai.ModelInfo;
import com.example.chatbotlocal.ai.ModelStorageHelper;
import com.example.chatbotlocal.database.ChatDbHelper;
import com.example.chatbotlocal.model.UserProfile;
import com.example.chatbotlocal.model.UserSettings;
import com.example.chatbotlocal.utils.LanguageHelper;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Écran de configuration :
 * - Espace Compte (nom, prénom, âge, statut social) synchronisé avec SQLite et le modèle IA
 * - Installation & choix du modèle IA actif (Qwen 2.5 1.5B vs 0.5B)
 * - Apparence, langue, taille du texte, stockage et code PIN.
 */
public class SettingsActivity extends AppCompatActivity {

    private UserSettings settings;
    private ChatDbHelper dbHelper;
    private LocalLlmManager llmManager;
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean downloadCancelled = new AtomicBoolean(false);
    private volatile String downloadingModelId = null;

    // Espace Compte
    private EditText etAccountLastName;
    private EditText etAccountFirstName;
    private EditText etAccountAge;
    private AutoCompleteTextView actvAccountSocialStatus;
    private Button btnSaveAccount;

    // Modèles IA
    private TextView tvSettingsModelStatus;
    private View cardSettings15B;
    private View cardSettings05B;
    private TextView tvBadgeSettings15B;
    private TextView tvBadgeSettings05B;
    private ProgressBar pbDownload15B;
    private ProgressBar pbDownload05B;
    private TextView tvProgress15B;
    private TextView tvProgress05B;
    private Button btnAction15B;
    private Button btnAction05B;
    private Button btnDelete15B;
    private Button btnDelete05B;

    // Stockage & Sécurité
    private TextView tvStorageInfo;
    private SwitchCompat switchPinLock;

    // Apparence
    private Button btnThemeSystem;
    private Button btnThemeLight;
    private Button btnThemeDark;
    private Button btnLangFr;
    private Button btnLangEn;
    private Button btnLangAr;
    private Button btnTextSmall;
    private Button btnTextNormal;
    private Button btnTextLarge;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        settings = new UserSettings(this);
        dbHelper = new ChatDbHelper(this);
        llmManager = LocalLlmManager.getInstance();

        initViews();
        loadAccountFields();
        refreshState();
    }

    private void initViews() {
        ImageButton btnBack = findViewById(R.id.btnSettingsBack);
        btnBack.setOnClickListener(v -> finish());

        // Espace Compte
        etAccountLastName = findViewById(R.id.etAccountLastName);
        etAccountFirstName = findViewById(R.id.etAccountFirstName);
        etAccountAge = findViewById(R.id.etAccountAge);
        actvAccountSocialStatus = findViewById(R.id.actvAccountSocialStatus);
        btnSaveAccount = findViewById(R.id.btnSaveAccount);
        setupSocialStatusDropdown();
        btnSaveAccount.setOnClickListener(v -> saveAccountChanges());

        // Modèles IA
        tvSettingsModelStatus = findViewById(R.id.tvSettingsModelStatus);
        cardSettings15B = findViewById(R.id.cardSettings15B);
        cardSettings05B = findViewById(R.id.cardSettings05B);
        tvBadgeSettings15B = findViewById(R.id.tvBadgeSettings15B);
        tvBadgeSettings05B = findViewById(R.id.tvBadgeSettings05B);
        pbDownload15B = findViewById(R.id.pbDownload15B);
        pbDownload05B = findViewById(R.id.pbDownload05B);
        tvProgress15B = findViewById(R.id.tvProgress15B);
        tvProgress05B = findViewById(R.id.tvProgress05B);
        btnAction15B = findViewById(R.id.btnAction15B);
        btnAction05B = findViewById(R.id.btnAction05B);
        btnDelete15B = findViewById(R.id.btnDelete15B);
        btnDelete05B = findViewById(R.id.btnDelete05B);

        btnAction15B.setOnClickListener(v -> handleModelAction(ModelCatalog.QWEN_1_5B));
        btnAction05B.setOnClickListener(v -> handleModelAction(ModelCatalog.QWEN_0_5B));
        btnDelete15B.setOnClickListener(v -> deleteInstalledModel(ModelCatalog.QWEN_1_5B));
        btnDelete05B.setOnClickListener(v -> deleteInstalledModel(ModelCatalog.QWEN_0_5B));

        findViewById(R.id.btnReloadModel).setOnClickListener(v -> reloadActiveModel());
        findViewById(R.id.btnUnloadModel).setOnClickListener(v ->
                llmManager.unloadModel(() -> runOnUiThread(this::refreshModelCardsAndStatus))
        );

        // Apparence & Langue
        tvStorageInfo = findViewById(R.id.tvStorageInfo);
        switchPinLock = findViewById(R.id.switchPinLock);

        btnThemeSystem = findViewById(R.id.btnThemeSystem);
        btnThemeLight = findViewById(R.id.btnThemeLight);
        btnThemeDark = findViewById(R.id.btnThemeDark);

        btnThemeSystem.setOnClickListener(v -> selectTheme(UserSettings.THEME_SYSTEM));
        btnThemeLight.setOnClickListener(v -> selectTheme(UserSettings.THEME_LIGHT));
        btnThemeDark.setOnClickListener(v -> selectTheme(UserSettings.THEME_DARK));

        btnLangFr = findViewById(R.id.btnLangFr);
        btnLangEn = findViewById(R.id.btnLangEn);
        btnLangAr = findViewById(R.id.btnLangAr);

        btnLangFr.setOnClickListener(v -> selectLanguage(LanguageHelper.LANG_FR));
        btnLangEn.setOnClickListener(v -> selectLanguage(LanguageHelper.LANG_EN));
        btnLangAr.setOnClickListener(v -> selectLanguage(LanguageHelper.LANG_AR));

        btnTextSmall = findViewById(R.id.btnTextSmall);
        btnTextNormal = findViewById(R.id.btnTextNormal);
        btnTextLarge = findViewById(R.id.btnTextLarge);

        btnTextSmall.setOnClickListener(v -> selectTextSize(UserSettings.TEXT_SMALL));
        btnTextNormal.setOnClickListener(v -> selectTextSize(UserSettings.TEXT_NORMAL));
        btnTextLarge.setOnClickListener(v -> selectTextSize(UserSettings.TEXT_LARGE));

        findViewById(R.id.btnClearHistory).setOnClickListener(v -> confirmClearHistory());

        switchPinLock.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (!buttonView.isPressed()) {
                return;
            }
            if (isChecked) {
                showSetPinDialog();
            } else {
                settings.disablePin();
                Toast.makeText(this, R.string.settings_pin_disabled, Toast.LENGTH_SHORT).show();
            }
        });

        findViewById(R.id.btnConfigurePin).setOnClickListener(v -> showSetPinDialog());
    }

    private void setupSocialStatusDropdown() {
        String[] statuses = new String[]{
                getString(R.string.social_status_student),
                getString(R.string.social_status_employee),
                getString(R.string.social_status_freelance),
                getString(R.string.social_status_entrepreneur),
                getString(R.string.social_status_jobseeker),
                getString(R.string.social_status_retired),
                getString(R.string.social_status_other)
        };
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_dropdown_item_1line,
                statuses
        );
        actvAccountSocialStatus.setAdapter(adapter);
        actvAccountSocialStatus.setOnClickListener(v -> actvAccountSocialStatus.showDropDown());
    }

    private void loadAccountFields() {
        UserProfile profile = dbHelper.getUserProfile();
        if (profile == null) {
            return;
        }
        etAccountLastName.setText(profile.getNom() != null ? profile.getNom() : "");
        etAccountFirstName.setText(profile.getPrenom() != null ? profile.getPrenom() : "");
        etAccountAge.setText(profile.getAge() > 0 ? String.valueOf(profile.getAge()) : "");
        actvAccountSocialStatus.setText(profile.getStatutSocial() != null ? profile.getStatutSocial() : "", false);
    }

    private void saveAccountChanges() {
        String nom = etAccountLastName.getText().toString().trim();
        String prenom = etAccountFirstName.getText().toString().trim();
        String ageText = etAccountAge.getText().toString().trim();
        String statutSocial = actvAccountSocialStatus.getText().toString().trim();

        if (nom.isEmpty()) {
            etAccountLastName.setError(getString(R.string.onboarding_error_lastname));
            etAccountLastName.requestFocus();
            return;
        }
        if (prenom.isEmpty()) {
            etAccountFirstName.setError(getString(R.string.onboarding_error_firstname));
            etAccountFirstName.requestFocus();
            return;
        }

        int age;
        try {
            age = Integer.parseInt(ageText);
        } catch (NumberFormatException e) {
            etAccountAge.setError(getString(R.string.onboarding_error_age));
            etAccountAge.requestFocus();
            return;
        }
        if (age < 1 || age > 120) {
            etAccountAge.setError(getString(R.string.onboarding_error_age));
            etAccountAge.requestFocus();
            return;
        }

        if (statutSocial.isEmpty()) {
            actvAccountSocialStatus.setError(getString(R.string.onboarding_error_social));
            actvAccountSocialStatus.requestFocus();
            return;
        }

        dbHelper.saveUserAccount(nom, prenom, age, statutSocial);
        Toast.makeText(this, R.string.settings_account_saved, Toast.LENGTH_SHORT).show();
    }

    private void selectTheme(int themeMode) {
        settings.setThemeMode(themeMode);
        refreshSelectionButtons();
    }

    private void selectLanguage(String langCode) {
        settings.setLanguageCode(langCode);
        LanguageHelper.applyLanguage(langCode);
        refreshSelectionButtons();
    }

    private void selectTextSize(int scale) {
        settings.setTextSizeScale(scale);
        refreshSelectionButtons();
    }

    private void refreshState() {
        refreshSelectionButtons();
        refreshModelCardsAndStatus();
        refreshStorageInfo();
        switchPinLock.setChecked(settings.isPinEnabled());
    }

    private void refreshSelectionButtons() {
        int theme = settings.getThemeMode();
        styleOptionButton(btnThemeSystem, theme == UserSettings.THEME_SYSTEM);
        styleOptionButton(btnThemeLight, theme == UserSettings.THEME_LIGHT);
        styleOptionButton(btnThemeDark, theme == UserSettings.THEME_DARK);

        String lang = settings.getLanguageCode();
        styleOptionButton(btnLangFr, LanguageHelper.LANG_FR.equals(lang));
        styleOptionButton(btnLangEn, LanguageHelper.LANG_EN.equals(lang));
        styleOptionButton(btnLangAr, LanguageHelper.LANG_AR.equals(lang));

        int textScale = settings.getTextSizeScale();
        styleOptionButton(btnTextSmall, textScale == UserSettings.TEXT_SMALL);
        styleOptionButton(btnTextNormal, textScale == UserSettings.TEXT_NORMAL);
        styleOptionButton(btnTextLarge, textScale == UserSettings.TEXT_LARGE);
    }

    private void styleOptionButton(Button btn, boolean selected) {
        btn.setBackgroundResource(selected ? R.drawable.bg_pill_chip : R.drawable.bg_pill_badge);
        btn.setTextColor(getResources().getColor(selected ? R.color.primary_dark : R.color.text_secondary, null));
    }

    private void refreshModelCardsAndStatus() {
        UserProfile profile = dbHelper.getUserProfile();
        String activeModelId = (profile != null && profile.getSelectedModelId() != null)
                ? profile.getSelectedModelId()
                : ModelCatalog.ID_QWEN_1_5B;

        if (llmManager.isInitialized() && llmManager.getLoadedModelName() != null) {
            tvSettingsModelStatus.setText(getString(R.string.settings_model_status_loaded, llmManager.getLoadedModelName()));
        } else {
            tvSettingsModelStatus.setText(R.string.settings_model_status_unloaded);
        }

        boolean installed15B = ModelStorageHelper.isModelInstalled(this, ModelCatalog.QWEN_1_5B);
        boolean installed05B = ModelStorageHelper.isModelInstalled(this, ModelCatalog.QWEN_0_5B);

        bindModelCard(
                ModelCatalog.QWEN_1_5B,
                installed15B,
                ModelCatalog.ID_QWEN_1_5B.equals(activeModelId),
                installed05B,
                cardSettings15B,
                tvBadgeSettings15B,
                btnAction15B,
                btnDelete15B
        );
        bindModelCard(
                ModelCatalog.QWEN_0_5B,
                installed05B,
                ModelCatalog.ID_QWEN_0_5B.equals(activeModelId),
                installed15B,
                cardSettings05B,
                tvBadgeSettings05B,
                btnAction05B,
                btnDelete05B
        );
    }

    private void bindModelCard(
            ModelInfo model,
            boolean isInstalled,
            boolean isActive,
            boolean otherInstalled,
            View card,
            TextView badge,
            Button btnAction,
            Button btnDelete
    ) {
        boolean isDownloadingThis = model.getId().equals(downloadingModelId);
        boolean anyDownloading = downloadingModelId != null;

        card.setBackgroundResource(isActive ? R.drawable.bg_model_card_active : R.drawable.bg_model_card);

        if (isActive && isInstalled) {
            badge.setText(R.string.model_badge_active);
            badge.setTextColor(getResources().getColor(R.color.status_ok, null));
        } else if (isInstalled) {
            badge.setText(R.string.model_badge_installed_local);
            badge.setTextColor(getResources().getColor(R.color.primary_dark, null));
        } else {
            badge.setText(R.string.model_badge_not_installed);
            badge.setTextColor(getResources().getColor(R.color.text_secondary, null));
        }

        if (isDownloadingThis) {
            btnAction.setEnabled(false);
            btnAction.setAlpha(0.6f);
            btnAction.setText(R.string.home_badge_loading);
        } else if (!isInstalled) {
            btnAction.setEnabled(!anyDownloading);
            btnAction.setAlpha(anyDownloading ? 0.5f : 1.0f);
            btnAction.setText(getString(R.string.settings_model_install, model.getApproxSizeMb()));
        } else if (isActive) {
            btnAction.setEnabled(false);
            btnAction.setAlpha(0.65f);
            btnAction.setText(R.string.model_badge_active);
        } else {
            btnAction.setEnabled(!anyDownloading);
            btnAction.setAlpha(anyDownloading ? 0.5f : 1.0f);
            btnAction.setText(R.string.settings_model_select_to_chat);
        }

        // Permet de supprimer un modèle secondaire si un autre est déjà installé
        boolean canDelete = isInstalled && !isActive && otherInstalled && !anyDownloading;
        btnDelete.setVisibility(canDelete ? View.VISIBLE : View.GONE);
    }

    private void handleModelAction(ModelInfo model) {
        if (downloadingModelId != null) {
            return;
        }
        File existing = ModelStorageHelper.findModelFile(this, model);
        if (existing != null) {
            activateInstalledModel(model, existing);
        } else {
            startModelDownload(model);
        }
    }

    private void activateInstalledModel(ModelInfo model, File modelFile) {
        dbHelper.markModelInitialized(model.getId());
        settings.setSkipModelSetup(false);
        tvSettingsModelStatus.setText(R.string.home_badge_loading);
        Toast.makeText(this, getString(R.string.settings_model_selected, model.getDisplayName()), Toast.LENGTH_SHORT).show();
        refreshModelCardsAndStatus();

        llmManager.initializeAsync(this, modelFile.getAbsolutePath(), new LocalLlmManager.InitCallback() {
            @Override
            public void onReady(String modelName) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        refreshModelCardsAndStatus();
                    }
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        refreshModelCardsAndStatus();
                        Toast.makeText(SettingsActivity.this, message, Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    private void startModelDownload(ModelInfo model) {
        downloadingModelId = model.getId();
        boolean is15B = ModelCatalog.ID_QWEN_1_5B.equals(model.getId());
        ProgressBar pb = is15B ? pbDownload15B : pbDownload05B;
        TextView tvProg = is15B ? tvProgress15B : tvProgress05B;

        pb.setVisibility(View.VISIBLE);
        pb.setIndeterminate(false);
        pb.setProgress(0);
        tvProg.setVisibility(View.VISIBLE);
        tvProg.setText(getString(R.string.settings_model_installing, 0, 0, model.getApproxSizeMb()));
        refreshModelCardsAndStatus();

        ioExecutor.execute(() -> {
            try {
                File downloaded = ModelStorageHelper.downloadModel(
                        SettingsActivity.this,
                        model,
                        downloadCancelled,
                        (downloadedBytes, totalBytes, percent) -> runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            int dlMb = (int) (downloadedBytes / (1024L * 1024L));
                            int totMb = (int) Math.max(1L, totalBytes / (1024L * 1024L));
                            pb.setProgress(percent);
                            tvProg.setText(getString(R.string.settings_model_installing, percent, dlMb, totMb));
                        })
                );

                runOnUiThread(() -> {
                    downloadingModelId = null;
                    pb.setVisibility(View.GONE);
                    tvProg.setVisibility(View.GONE);
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    refreshStorageInfo();
                    activateInstalledModel(model, downloaded);
                });
            } catch (Exception e) {
                final String friendlyError = (e instanceof java.net.UnknownHostException
                        || e instanceof java.net.ConnectException)
                        ? getString(R.string.error_no_internet_download)
                        : getString(R.string.settings_model_download_error, e.getMessage());
                runOnUiThread(() -> {
                    downloadingModelId = null;
                    pb.setVisibility(View.GONE);
                    tvProg.setVisibility(View.GONE);
                    if (!isFinishing() && !isDestroyed()) {
                        refreshModelCardsAndStatus();
                        Toast.makeText(
                                SettingsActivity.this,
                                friendlyError,
                                Toast.LENGTH_LONG
                        ).show();
                    }
                });
            }
        });
    }

    private void deleteInstalledModel(ModelInfo model) {
        if (ModelStorageHelper.deleteModel(this, model)) {
            Toast.makeText(this, getString(R.string.settings_model_deleted, model.getDisplayName()), Toast.LENGTH_SHORT).show();
        }
        refreshModelCardsAndStatus();
        refreshStorageInfo();
    }

    private void reloadActiveModel() {
        UserProfile profile = dbHelper.getUserProfile();
        File modelFile = ModelStorageHelper.findActiveOrFallbackModel(this, profile);
        if (modelFile == null) {
            Toast.makeText(this, R.string.chat_no_model_status, Toast.LENGTH_SHORT).show();
            return;
        }
        tvSettingsModelStatus.setText(R.string.home_badge_loading);
        llmManager.initializeAsync(this, modelFile.getAbsolutePath(), new LocalLlmManager.InitCallback() {
            @Override
            public void onReady(String modelName) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        refreshModelCardsAndStatus();
                    }
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        refreshModelCardsAndStatus();
                        Toast.makeText(SettingsActivity.this, message, Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    private void refreshStorageInfo() {
        int convCount = dbHelper.getConversationCount();
        int msgCount = dbHelper.getMessageCount();
        String dbSize = Formatter.formatShortFileSize(this, dbHelper.getDatabaseSizeBytes());
        long modelsBytes = getFolderSize(ModelStorageHelper.getInternalModelsDir(this));
        File externalBase = getExternalFilesDir(null);
        if (externalBase != null) {
            modelsBytes += getFolderSize(new File(externalBase, "models"));
        }
        String modelSize = Formatter.formatShortFileSize(this, modelsBytes);
        tvStorageInfo.setText(getString(R.string.settings_storage_info, convCount, msgCount, dbSize, modelSize));
    }

    private long getFolderSize(File dir) {
        if (dir == null || !dir.exists()) {
            return 0L;
        }
        long total = 0L;
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                total += f.isFile() ? f.length() : getFolderSize(f);
            }
        }
        return total;
    }

    private void confirmClearHistory() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.settings_clear_history)
                .setMessage(R.string.settings_clear_history_confirm)
                .setPositiveButton(R.string.yes, (d, w) -> {
                    dbHelper.deleteAllConversations();
                    refreshStorageInfo();
                    Toast.makeText(this, R.string.settings_history_cleared, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.no, null)
                .show();
    }

    private void showSetPinDialog() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        input.setHint(R.string.pin_hint);

        new AlertDialog.Builder(this)
                .setTitle(R.string.pin_setup_title)
                .setView(input)
                .setPositiveButton(R.string.save, (d, w) -> {
                    String pin = input.getText().toString().trim();
                    if (pin.length() != 4) {
                        Toast.makeText(this, R.string.pin_error_length, Toast.LENGTH_SHORT).show();
                        switchPinLock.setChecked(settings.isPinEnabled());
                        return;
                    }
                    settings.setPin(pin);
                    switchPinLock.setChecked(true);
                    Toast.makeText(this, R.string.settings_pin_saved, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.no, (d, w) -> switchPinLock.setChecked(settings.isPinEnabled()))
                .show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        downloadCancelled.set(true);
        ioExecutor.shutdownNow();
        if (dbHelper != null) {
            dbHelper.close();
        }
    }
}
