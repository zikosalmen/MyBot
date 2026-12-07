package com.example.chatbotlocal.vue;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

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
import com.example.chatbotlocal.model.UserProfile;
import com.example.chatbotlocal.model.UserSettings;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Interface de téléchargement (si nécessaire) et de chargement initial du modèle IA choisi
 * (affichée uniquement la première fois).
 */
public class ModelLoadingActivity extends AppCompatActivity {

    private TextView tvLoadingWelcome;
    private TextView tvLoadingStatus;
    private TextView tvLoadingSubtitle;
    private TextView tvDownloadProgress;
    private ProgressBar pbFirstModelLoad;
    private Button btnRetryLoad;
    private Button btnUseOtherInstalledModel;
    private Button btnSkipModelLoading;

    private ChatDbHelper dbHelper;
    private ModelInfo targetModel;
    private final ExecutorService storageExecutor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean cancelled = new AtomicBoolean(false);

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
        tvDownloadProgress = findViewById(R.id.tvDownloadProgress);
        pbFirstModelLoad = findViewById(R.id.pbFirstModelLoad);
        btnRetryLoad = findViewById(R.id.btnRetryLoad);
        btnUseOtherInstalledModel = findViewById(R.id.btnUseOtherInstalledModel);
        btnSkipModelLoading = findViewById(R.id.btnSkipModelLoading);

        dbHelper = new ChatDbHelper(this);
        UserProfile profile = dbHelper.getUserProfile();
        if (profile != null && !profile.getDisplayFirstName().isEmpty()) {
            tvLoadingWelcome.setText(getString(R.string.loading_welcome_user, profile.getDisplayFirstName()));
        }
        targetModel = ModelCatalog.getById(profile != null ? profile.getSelectedModelId() : ModelCatalog.ID_QWEN_1_5B);

        btnRetryLoad.setOnClickListener(v -> startFirstTimeModelLoad());
        btnSkipModelLoading.setOnClickListener(v -> {
            new UserSettings(this).setSkipModelSetup(true);
            openHome();
        });

        startFirstTimeModelLoad();
    }

    private void startFirstTimeModelLoad() {
        pbFirstModelLoad.setVisibility(View.VISIBLE);
        pbFirstModelLoad.setIndeterminate(true);
        tvDownloadProgress.setVisibility(View.GONE);
        btnRetryLoad.setVisibility(View.GONE);
        btnUseOtherInstalledModel.setVisibility(View.GONE);
        btnSkipModelLoading.setVisibility(View.GONE);
        tvLoadingStatus.setText(getString(R.string.loading_model_named, targetModel.getDisplayName()));
        tvLoadingSubtitle.setText(R.string.loading_model_subtitle);

        storageExecutor.execute(() -> {
            try {
                File modelFile = ModelStorageHelper.findModelFile(ModelLoadingActivity.this, targetModel);
                if (modelFile == null) {
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        pbFirstModelLoad.setIndeterminate(false);
                        pbFirstModelLoad.setProgress(0);
                        tvDownloadProgress.setVisibility(View.VISIBLE);
                        tvDownloadProgress.setText(getString(R.string.loading_download_progress, 0, targetModel.getApproxSizeMb(), 0));
                        tvLoadingStatus.setText(getString(R.string.loading_downloading_model, targetModel.getDisplayName()));
                    });

                    modelFile = ModelStorageHelper.downloadModel(
                            ModelLoadingActivity.this,
                            targetModel,
                            cancelled,
                            (downloadedBytes, totalBytes, percent) -> runOnUiThread(() -> {
                                if (isFinishing() || isDestroyed()) {
                                    return;
                                }
                                int dlMb = (int) (downloadedBytes / (1024L * 1024L));
                                int totMb = (int) Math.max(1L, totalBytes / (1024L * 1024L));
                                pbFirstModelLoad.setIndeterminate(false);
                                pbFirstModelLoad.setProgress(percent);
                                tvDownloadProgress.setText(getString(R.string.loading_download_progress, dlMb, totMb, percent));
                            })
                    );
                }

                final File readyFile = modelFile;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    pbFirstModelLoad.setIndeterminate(true);
                    tvDownloadProgress.setVisibility(View.GONE);
                    tvLoadingStatus.setText(getString(R.string.loading_model_named, targetModel.getDisplayName()));
                    tvLoadingSubtitle.setText(R.string.loading_model_subtitle);
                });

                LocalLlmManager.getInstance().initializeAsync(
                        ModelLoadingActivity.this,
                        readyFile.getAbsolutePath(),
                        new LocalLlmManager.InitCallback() {
                            @Override
                            public void onReady(String modelName) {
                                dbHelper.markModelInitialized(targetModel.getId());
                                runOnUiThread(() -> {
                                    if (!isFinishing() && !isDestroyed()) {
                                        openHome();
                                    }
                                });
                            }

                            @Override
                            public void onError(String message) {
                                showFailureUi(getString(R.string.loading_model_error), message);
                            }
                        }
                );
            } catch (Exception e) {
                String msg = (e instanceof java.net.UnknownHostException
                        || e instanceof java.net.ConnectException)
                        ? getString(R.string.error_no_internet_download)
                        : e.getMessage();
                showFailureUi(getString(R.string.loading_download_error), msg);
            }
        });
    }

    private void showFailureUi(String title, String detail) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            pbFirstModelLoad.setVisibility(View.GONE);
            tvDownloadProgress.setVisibility(View.GONE);
            btnRetryLoad.setVisibility(View.VISIBLE);
            btnSkipModelLoading.setVisibility(View.VISIBLE);
            tvLoadingStatus.setText(title);
            tvLoadingSubtitle.setText(detail != null ? detail : getString(R.string.loading_model_missing_hint));

            ModelInfo fallback = ModelCatalog.getOtherModel(targetModel.getId());
            if (ModelStorageHelper.isModelInstalled(this, fallback)) {
                btnUseOtherInstalledModel.setVisibility(View.VISIBLE);
                btnUseOtherInstalledModel.setText(getString(R.string.loading_use_installed_model, fallback.getDisplayName()));
                btnUseOtherInstalledModel.setOnClickListener(v -> {
                    targetModel = fallback;
                    dbHelper.updateSelectedModel(fallback.getId());
                    startFirstTimeModelLoad();
                });
            }
        });
    }

    private void openHome() {
        Intent intent = new Intent(ModelLoadingActivity.this, HomeActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cancelled.set(true);
        storageExecutor.shutdownNow();
        if (dbHelper != null) {
            dbHelper.close();
        }
    }
}
