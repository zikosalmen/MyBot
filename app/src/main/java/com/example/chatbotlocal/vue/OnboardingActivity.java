package com.example.chatbotlocal.vue;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.chatbotlocal.R;
import com.example.chatbotlocal.ai.ModelCatalog;
import com.example.chatbotlocal.ai.ModelStorageHelper;
import com.example.chatbotlocal.database.ChatDbHelper;

/**
 * Écran affiché uniquement lors de la première ouverture pour saisir le compte
 * (nom, prénom, âge, statut social) et choisir le modèle IA à installer.
 */
public class OnboardingActivity extends AppCompatActivity {

    private EditText etUserLastName;
    private EditText etUserFirstName;
    private EditText etUserAge;
    private AutoCompleteTextView actvSocialStatus;
    private View cardModel15B;
    private View cardModel05B;
    private RadioButton rbModel15B;
    private RadioButton rbModel05B;
    private TextView tvBadge15B;
    private TextView tvBadge05B;
    private Button btnContinueOnboarding;
    private ChatDbHelper dbHelper;

    private String selectedModelId = ModelCatalog.ID_QWEN_1_5B;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_onboarding);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        initViews();
        setupSocialStatusDropdown();
        refreshInstalledBadges();
        setupListeners();
    }

    private void initViews() {
        etUserLastName = findViewById(R.id.etUserLastName);
        etUserFirstName = findViewById(R.id.etUserFirstName);
        etUserAge = findViewById(R.id.etUserAge);
        actvSocialStatus = findViewById(R.id.actvSocialStatus);
        cardModel15B = findViewById(R.id.cardModel15B);
        cardModel05B = findViewById(R.id.cardModel05B);
        rbModel15B = findViewById(R.id.rbModel15B);
        rbModel05B = findViewById(R.id.rbModel05B);
        tvBadge15B = findViewById(R.id.tvBadge15B);
        tvBadge05B = findViewById(R.id.tvBadge05B);
        btnContinueOnboarding = findViewById(R.id.btnContinueOnboarding);
        dbHelper = new ChatDbHelper(this);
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
        actvSocialStatus.setAdapter(adapter);
        actvSocialStatus.setOnClickListener(v -> actvSocialStatus.showDropDown());
        actvSocialStatus.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                actvSocialStatus.showDropDown();
            }
        });
    }

    private void refreshInstalledBadges() {
        boolean has15B = ModelStorageHelper.isModelInstalled(this, ModelCatalog.QWEN_1_5B);
        boolean has05B = ModelStorageHelper.isModelInstalled(this, ModelCatalog.QWEN_0_5B);

        styleBadge(tvBadge15B, has15B);
        styleBadge(tvBadge05B, has05B);

        // Par défaut, recommande le 1.5B (plus intelligent), sauf si seul le 0.5B est déjà présent localement.
        if (!has15B && has05B) {
            selectModel(ModelCatalog.ID_QWEN_0_5B);
        } else {
            selectModel(ModelCatalog.ID_QWEN_1_5B);
        }
    }

    private void styleBadge(TextView badge, boolean installed) {
        badge.setText(installed ? R.string.model_badge_installed_local : R.string.model_badge_not_installed);
        badge.setTextColor(getResources().getColor(installed ? R.color.status_ok : R.color.text_secondary, null));
    }

    private void setupListeners() {
        cardModel15B.setOnClickListener(v -> selectModel(ModelCatalog.ID_QWEN_1_5B));
        cardModel05B.setOnClickListener(v -> selectModel(ModelCatalog.ID_QWEN_0_5B));
        btnContinueOnboarding.setOnClickListener(v -> submitUserInfo());
    }

    private void selectModel(String modelId) {
        selectedModelId = modelId;
        boolean is15B = ModelCatalog.ID_QWEN_1_5B.equals(modelId);
        rbModel15B.setChecked(is15B);
        rbModel05B.setChecked(!is15B);
        cardModel15B.setBackgroundResource(is15B ? R.drawable.bg_model_card_active : R.drawable.bg_model_card);
        cardModel05B.setBackgroundResource(!is15B ? R.drawable.bg_model_card_active : R.drawable.bg_model_card);
    }

    private void submitUserInfo() {
        String nom = etUserLastName.getText().toString().trim();
        String prenom = etUserFirstName.getText().toString().trim();
        String ageText = etUserAge.getText().toString().trim();
        String statutSocial = actvSocialStatus.getText().toString().trim();

        if (nom.isEmpty()) {
            etUserLastName.setError(getString(R.string.onboarding_error_lastname));
            etUserLastName.requestFocus();
            return;
        }
        if (prenom.isEmpty()) {
            etUserFirstName.setError(getString(R.string.onboarding_error_firstname));
            etUserFirstName.requestFocus();
            return;
        }

        int age;
        try {
            age = Integer.parseInt(ageText);
        } catch (NumberFormatException e) {
            etUserAge.setError(getString(R.string.onboarding_error_age));
            etUserAge.requestFocus();
            return;
        }
        if (age < 1 || age > 120) {
            etUserAge.setError(getString(R.string.onboarding_error_age));
            etUserAge.requestFocus();
            return;
        }

        if (statutSocial.isEmpty()) {
            actvSocialStatus.setError(getString(R.string.onboarding_error_social));
            actvSocialStatus.requestFocus();
            return;
        }

        dbHelper.saveUserProfile(nom, prenom, age, statutSocial, selectedModelId);
        Toast.makeText(this, getString(R.string.onboarding_saved, prenom), Toast.LENGTH_SHORT).show();

        Intent intent = new Intent(OnboardingActivity.this, ModelLoadingActivity.class);
        startActivity(intent);
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (dbHelper != null) {
            dbHelper.close();
        }
    }
}
