package com.example.chatbotlocal.vue;

import android.net.Uri;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.text.format.Formatter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.chatbotlocal.R;
import com.example.chatbotlocal.ai.LocalLlmManager;
import com.example.chatbotlocal.ai.ModelStorageHelper;
import com.example.chatbotlocal.database.ChatDbHelper;
import com.example.chatbotlocal.model.UserSettings;
import com.example.chatbotlocal.utils.LanguageHelper;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Écran des paramètres : thème, langue (FR/EN/AR), taille du texte,
 * gestion du modèle IA, stockage SQLite et verrouillage par code PIN.
 */
public class SettingsActivity extends AppCompatActivity {

    private UserSettings settings;
    private ChatDbHelper dbHelper;
    private LocalLlmManager llmManager;
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();

    private TextView tvSettingsModelStatus;
    private TextView tvStorageInfo;
    private SwitchCompat switchPinLock;

    private Button btnThemeSystem;
    private Button btnThemeLight;
    private Button btnThemeDark;
    private Button btnLangFr;
    private Button btnLangEn;
    private Button btnLangAr;
    private Button btnTextSmall;
    private Button btnTextNormal;
    private Button btnTextLarge;

    private final ActivityResultLauncher<String[]> modelPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::handleModelImport);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        settings = new UserSettings(this);
        dbHelper = new ChatDbHelper(this);
        llmManager = LocalLlmManager.getInstance();

        initViews();
        refreshState();
    }

    private void initViews() {
        ImageButton btnBack = findViewById(R.id.btnSettingsBack);
        btnBack.setOnClickListener(v -> finish());

        tvSettingsModelStatus = findViewById(R.id.tvSettingsModelStatus);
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

        findViewById(R.id.btnImportModel).setOnClickListener(v ->
                modelPickerLauncher.launch(new String[]{"*/*"})
        );
        findViewById(R.id.btnReloadModel).setOnClickListener(v -> reloadModel());
        findViewById(R.id.btnUnloadModel).setOnClickListener(v -> {
            llmManager.unloadModel(() -> runOnUiThread(this::refreshModelStatus));
        });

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
        refreshModelStatus();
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

    private void refreshModelStatus() {
        if (llmManager.isInitialized() && llmManager.getLoadedModelName() != null) {
            tvSettingsModelStatus.setText(getString(R.string.settings_model_status_loaded, llmManager.getLoadedModelName()));
        } else {
            tvSettingsModelStatus.setText(R.string.settings_model_status_unloaded);
        }
    }

    private void refreshStorageInfo() {
        int convCount = dbHelper.getConversationCount();
        int msgCount = dbHelper.getMessageCount();
        String dbSize = Formatter.formatShortFileSize(this, dbHelper.getDatabaseSizeBytes());
        String modelSize = Formatter.formatShortFileSize(this, getFolderSize(ModelStorageHelper.getInternalModelsDir(this)));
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

    private void handleModelImport(Uri uri) {
        if (uri == null) {
            return;
        }
        ioExecutor.execute(() -> {
            try {
                File imported = ModelStorageHelper.importModelFromUri(SettingsActivity.this, uri);
                runOnUiThread(() -> {
                    Toast.makeText(SettingsActivity.this,
                            getString(R.string.settings_model_imported, imported.getName()),
                            Toast.LENGTH_SHORT).show();
                    reloadModel();
                    refreshStorageInfo();
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(SettingsActivity.this,
                        getString(R.string.settings_model_import_error, e.getMessage()),
                        Toast.LENGTH_LONG).show());
            }
        });
    }

    private void reloadModel() {
        File modelFile = ModelStorageHelper.findInstalledModel(this);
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
                        refreshModelStatus();
                    }
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        refreshModelStatus();
                        Toast.makeText(SettingsActivity.this, message, Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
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
        ioExecutor.shutdown();
        if (dbHelper != null) {
            dbHelper.close();
        }
    }
}
