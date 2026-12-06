package com.example.chatbotlocal.vue;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.chatbotlocal.R;
import com.example.chatbotlocal.database.ChatDbHelper;

/**
 * Écran affiché uniquement lors de la première ouverture pour saisir le nom et l'âge.
 */
public class OnboardingActivity extends AppCompatActivity {

    private EditText etUserName;
    private EditText etUserAge;
    private Button btnContinueOnboarding;
    private ChatDbHelper dbHelper;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_onboarding);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        etUserName = findViewById(R.id.etUserName);
        etUserAge = findViewById(R.id.etUserAge);
        btnContinueOnboarding = findViewById(R.id.btnContinueOnboarding);
        dbHelper = new ChatDbHelper(this);

        btnContinueOnboarding.setOnClickListener(v -> submitUserInfo());
    }

    private void submitUserInfo() {
        String nom = etUserName.getText().toString().trim();
        String ageText = etUserAge.getText().toString().trim();

        if (nom.isEmpty()) {
            etUserName.setError(getString(R.string.onboarding_error_name));
            etUserName.requestFocus();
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

        dbHelper.saveUserProfile(nom, age);
        Toast.makeText(this, getString(R.string.onboarding_saved, nom), Toast.LENGTH_SHORT).show();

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
