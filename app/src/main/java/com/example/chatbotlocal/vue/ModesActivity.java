package com.example.chatbotlocal.vue;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.chatbotlocal.R;
import com.example.chatbotlocal.model.AssistantMode;

/**
 * Écran présentant les 7 modes IA spécialisés sous forme de cartes interactives.
 */
public class ModesActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_modes);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        ImageButton btnBack = findViewById(R.id.btnModesBack);
        btnBack.setOnClickListener(v -> finish());

        LinearLayout container = findViewById(R.id.layoutModesContainer);
        populateModeCards(container);
    }

    private void populateModeCards(LinearLayout container) {
        int marginBottom = dpToPx(12);
        int pad = dpToPx(16);

        for (AssistantMode mode : AssistantMode.values()) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackgroundResource(R.drawable.bg_card);
            card.setPadding(pad, pad, pad, pad);

            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            cardParams.bottomMargin = marginBottom;
            card.setLayoutParams(cardParams);

            ImageView icon = new ImageView(this);
            icon.setImageResource(R.drawable.ic_sparkles);
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dpToPx(36), dpToPx(36));
            iconParams.setMarginEnd(dpToPx(14));
            icon.setLayoutParams(iconParams);
            icon.setBackgroundResource(R.drawable.bg_pill_chip);
            int iconPad = dpToPx(8);
            icon.setPadding(iconPad, iconPad, iconPad, iconPad);

            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvTitle = new TextView(this);
            tvTitle.setText(mode.getTitleResId());
            tvTitle.setTextColor(getResources().getColor(R.color.text_primary, null));
            tvTitle.setTextSize(16f);
            tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);

            TextView tvDesc = new TextView(this);
            tvDesc.setText(mode.getDescriptionResId());
            tvDesc.setTextColor(getResources().getColor(R.color.text_secondary, null));
            tvDesc.setTextSize(13f);
            LinearLayout.LayoutParams descParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            descParams.topMargin = dpToPx(4);
            tvDesc.setLayoutParams(descParams);

            textCol.addView(tvTitle);
            textCol.addView(tvDesc);

            card.addView(icon);
            card.addView(textCol);

            card.setOnClickListener(v -> {
                Intent intent = new Intent(ModesActivity.this, ChatActivity.class);
                intent.putExtra(ChatActivity.EXTRA_MODE_ID, mode.getId());
                startActivity(intent);
            });

            container.addView(card);
        }
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }
}
