package com.example.chatbotlocal.vue;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.chatbotlocal.R;
import com.example.chatbotlocal.model.UserSettings;

/**
 * Écran de verrouillage local par code PIN à 4 chiffres.
 */
public class PinLockActivity extends AppCompatActivity {

    private EditText etPinCode;
    private UserSettings settings;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_pin_lock);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        settings = new UserSettings(this);
        etPinCode = findViewById(R.id.etPinCode);
        Button btnUnlock = findViewById(R.id.btnUnlockPin);

        btnUnlock.setOnClickListener(v -> attemptUnlock());

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                moveTaskToBack(true);
            }
        });
    }

    private void attemptUnlock() {
        String entered = etPinCode.getText().toString().trim();
        if (entered.length() != 4) {
            etPinCode.setError(getString(R.string.pin_error_length));
            return;
        }
        if (settings.verifyPin(entered)) {
            UserSettings.setSessionUnlocked(true);
            Intent intent = new Intent(PinLockActivity.this, HomeActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        } else {
            etPinCode.setError(getString(R.string.pin_error_invalid));
            etPinCode.setText("");
        }
    }
}
