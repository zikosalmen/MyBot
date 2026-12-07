package com.example.chatbotlocal.vue;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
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
import com.example.chatbotlocal.ai.ModelStorageHelper;
import com.example.chatbotlocal.database.ChatDbHelper;
import com.example.chatbotlocal.model.UserProfile;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Interface de chargement initial du modèle IA (affichée uniquement la première fois).
 */
public class ModelLoadingActivity extends AppCompatActivity {

    private TextView tvLoadingWelcome;
    private TextView tvLoadingStatus;
    private TextView tvLoadingSubtitle;
    private ProgressBar pbFirstModelLoad;
    private Button btnRetryLoad;
    private Button btnImportModelLoading;
    private Button btnSkipModelLoading;

    private ChatDbHelper dbHelper;
    private final ExecutorService storageExecutor = Executors.newSingleThreadExecutor();

    private final ActivityResultLauncher<String[]> modelPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::handleModelImport);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_model_loading);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        tvLoadingWelcome = findViewById(R.id.tvLoadingWelcome);
        tvLoadingStatus = findViewById(R.id.tvLoadingStatus);
        tvLoadingSubtitle = findViewById(R.id.tvLoadingSubtitle);
        pbFirstModelLoad = findViewById(R.id.pbFirstModelLoad);
        btnRetryLoad = findViewById(R.id.btnRetryLoad);
        btnImportModelLoading = findViewById(R.id.btnImportModelLoading);
        btnSkipModelLoading = findViewById(R.id.btnSkipModelLoading);

        dbHelper = new ChatDbHelper(this);
        UserProfile profile = dbHelper.getUserProfile();
        if (profile != null && profile.getNom() != null && !profile.getNom().isEmpty()) {
            tvLoadingWelcome.setText(getString(R.string.loading_welcome_user, profile.getNom()));
        }

        btnRetryLoad.setOnClickListener(v -> startFirstTimeModelLoad());
        btnImportModelLoading.setOnClickListener(v -> modelPickerLauncher.launch(new String[]{"*/*"}));
        btnSkipModelLoading.setOnClickListener(v -> {
            new com.example.chatbotlocal.model.UserSettings(this).setSkipModelSetup(true);
            Intent intent = new Intent(ModelLoadingActivity.this, HomeActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        });

        startFirstTimeModelLoad();
    }

    private void handleModelImport(Uri uri) {
        if (uri == null) {
            return;
        }
        pbFirstModelLoad.setVisibility(View.VISIBLE);
        btnRetryLoad.setVisibility(View.GONE);
        btnImportModelLoading.setVisibility(View.GONE);
        btnSkipModelLoading.setVisibility(View.GONE);
        tvLoadingStatus.setText(R.string.loading_model_title);

        storageExecutor.execute(() -> {
            try {
                File imported = ModelStorageHelper.importModelFromUri(ModelLoadingActivity.this, uri);
                runOnUiThread(() -> {
                    Toast.makeText(ModelLoadingActivity.this,
                            getString(R.string.settings_model_imported, imported.getName()),
                            Toast.LENGTH_SHORT).show();
                    startFirstTimeModelLoad();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    pbFirstModelLoad.setVisibility(View.GONE);
                    btnRetryLoad.setVisibility(View.VISIBLE);
                    btnImportModelLoading.setVisibility(View.VISIBLE);
                    tvLoadingStatus.setText(R.string.loading_model_error);
                    tvLoadingSubtitle.setText(e.getMessage());
                });
            }
        });
    }

    private void startFirstTimeModelLoad() {
        pbFirstModelLoad.setVisibility(View.VISIBLE);
        btnRetryLoad.setVisibility(View.GONE);
        btnImportModelLoading.setVisibility(View.GONE);
        btnSkipModelLoading.setVisibility(View.GONE);
        tvLoadingStatus.setText(R.string.loading_model_title);
        tvLoadingSubtitle.setText(R.string.loading_model_subtitle);

        storageExecutor.execute(() -> {
            try {
                File modelFile = ModelStorageHelper.findOrExtractModel(ModelLoadingActivity.this);
                if (modelFile == null) {
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        pbFirstModelLoad.setVisibility(View.GONE);
                        btnRetryLoad.setVisibility(View.VISIBLE);
                        btnImportModelLoading.setVisibility(View.VISIBLE);
                        btnSkipModelLoading.setVisibility(View.VISIBLE);
                        tvLoadingStatus.setText(R.string.loading_model_missing);
                        tvLoadingSubtitle.setText(R.string.loading_model_missing_hint);
                    });
                    return;
                }

                LocalLlmManager.getInstance().initializeAsync(
                        ModelLoadingActivity.this,
                        modelFile.getAbsolutePath(),
                        new LocalLlmManager.InitCallback() {
                            @Override
                            public void onReady(String modelName) {
                                dbHelper.markModelInitialized();
                                runOnUiThread(() -> {
                                    if (isFinishing() || isDestroyed()) {
                                        return;
                                    }
                                    Intent intent = new Intent(ModelLoadingActivity.this, HomeActivity.class);
                                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                                    startActivity(intent);
                                    finish();
                                });
                            }

                            @Override
                            public void onError(String message) {
                                runOnUiThread(() -> {
                                    if (isFinishing() || isDestroyed()) {
                                        return;
                                    }
                                    pbFirstModelLoad.setVisibility(View.GONE);
                                    btnRetryLoad.setVisibility(View.VISIBLE);
                                    btnImportModelLoading.setVisibility(View.VISIBLE);
                                    tvLoadingStatus.setText(R.string.loading_model_error);
                                    tvLoadingSubtitle.setText(message);
                                });
                            }
                        }
                );
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    pbFirstModelLoad.setVisibility(View.GONE);
                    btnRetryLoad.setVisibility(View.VISIBLE);
                    btnImportModelLoading.setVisibility(View.VISIBLE);
                    tvLoadingStatus.setText(R.string.loading_model_error);
                    tvLoadingSubtitle.setText(e.getMessage());
                });
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        storageExecutor.shutdown();
        if (dbHelper != null) {
            dbHelper.close();
        }
    }
}
