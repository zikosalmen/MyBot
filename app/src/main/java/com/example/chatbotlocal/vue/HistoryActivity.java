package com.example.chatbotlocal.vue;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.chatbotlocal.R;
import com.example.chatbotlocal.ai.SummaryManager;
import com.example.chatbotlocal.database.ChatDbHelper;
import com.example.chatbotlocal.model.AssistantMode;
import com.example.chatbotlocal.model.Conversation;
import com.example.chatbotlocal.model.ConversationSummary;
import com.example.chatbotlocal.model.Message;
import com.example.chatbotlocal.utils.ExportHelper;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Activité d'historique des conversations avec recherche, filtrage par date,
 * épinglage, renommage, résumé local et export TXT/PDF.
 */
public class HistoryActivity extends AppCompatActivity {

    private ImageButton btnHistoryBack;
    private EditText etSearchHistory;
    private TextView filterAll;
    private TextView filterToday;
    private TextView filterWeek;
    private TextView filterMonth;
    private ListView lvConversations;
    private View tvEmptyHistory;

    private ChatDbHelper dbHelper;
    private final List<Conversation> conversations = new ArrayList<>();
    private ConversationAdapter adapter;

    private String currentQuery = "";
    private int currentMaxAgeDays = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_history);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        init();
        setupListeners();
        refreshList();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshList();
    }

    private void init() {
        btnHistoryBack = findViewById(R.id.btnHistoryBack);
        etSearchHistory = findViewById(R.id.etSearchHistory);
        filterAll = findViewById(R.id.filterAll);
        filterToday = findViewById(R.id.filterToday);
        filterWeek = findViewById(R.id.filterWeek);
        filterMonth = findViewById(R.id.filterMonth);
        lvConversations = findViewById(R.id.lvConversations);
        tvEmptyHistory = findViewById(R.id.tvEmptyHistory);

        dbHelper = new ChatDbHelper(this);
        adapter = new ConversationAdapter();
        lvConversations.setAdapter(adapter);
        updateFilterChipsUi();
    }

    private void setupListeners() {
        btnHistoryBack.setOnClickListener(v -> finish());

        etSearchHistory.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                currentQuery = s != null ? s.toString() : "";
                refreshList();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        filterAll.setOnClickListener(v -> selectDateFilter(0));
        filterToday.setOnClickListener(v -> selectDateFilter(1));
        filterWeek.setOnClickListener(v -> selectDateFilter(7));
        filterMonth.setOnClickListener(v -> selectDateFilter(30));

        lvConversations.setOnItemClickListener((parent, view, position, id) -> {
            Conversation conv = conversations.get(position);
            openConversation(conv);
        });

        lvConversations.setOnItemLongClickListener((parent, view, position, id) -> {
            Conversation conv = conversations.get(position);
            showConversationActionsDialog(conv);
            return true;
        });
    }

    private void selectDateFilter(int days) {
        currentMaxAgeDays = days;
        updateFilterChipsUi();
        refreshList();
    }

    private void updateFilterChipsUi() {
        styleFilterChip(filterAll, currentMaxAgeDays == 0);
        styleFilterChip(filterToday, currentMaxAgeDays == 1);
        styleFilterChip(filterWeek, currentMaxAgeDays == 7);
        styleFilterChip(filterMonth, currentMaxAgeDays == 30);
    }

    private void styleFilterChip(TextView chip, boolean selected) {
        chip.setBackgroundResource(selected ? R.drawable.bg_pill_chip : R.drawable.bg_pill_badge);
        chip.setTextColor(getResources().getColor(selected ? R.color.primary_dark : R.color.text_secondary, null));
    }

    private void refreshList() {
        conversations.clear();
        conversations.addAll(dbHelper.searchConversations(currentQuery, currentMaxAgeDays));
        adapter.notifyDataSetChanged();

        boolean isEmpty = conversations.isEmpty();
        tvEmptyHistory.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        lvConversations.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
    }

    private void openConversation(Conversation conv) {
        Intent intent = new Intent(HistoryActivity.this, ChatActivity.class);
        intent.putExtra(ChatActivity.EXTRA_CONVERSATION_ID, conv.getId());
        startActivity(intent);
    }

    private void showConversationActionsDialog(Conversation conv) {
        String pinLabel = conv.isPinned() ? getString(R.string.action_unpin) : getString(R.string.action_pin);
        String[] actions = new String[]{
                getString(R.string.action_open),
                pinLabel,
                getString(R.string.action_rename),
                getString(R.string.action_summary),
                getString(R.string.action_export_txt),
                getString(R.string.action_export_pdf),
                getString(R.string.action_delete)
        };

        new AlertDialog.Builder(this)
                .setTitle(conv.getTitre())
                .setItems(actions, (dialog, which) -> {
                    switch (which) {
                        case 0:
                            openConversation(conv);
                            break;
                        case 1:
                            dbHelper.setConversationPinned(conv.getId(), !conv.isPinned());
                            refreshList();
                            break;
                        case 2:
                            showRenameDialog(conv);
                            break;
                        case 3:
                            showOrGenerateSummary(conv);
                            break;
                        case 4:
                            exportConversation(conv, false);
                            break;
                        case 5:
                            exportConversation(conv, true);
                            break;
                        case 6:
                            confirmDelete(conv);
                            break;
                    }
                })
                .show();
    }

    private void showRenameDialog(Conversation conv) {
        final EditText input = new EditText(this);
        input.setText(conv.getTitre());
        input.setSelection(input.getText().length());

        new AlertDialog.Builder(this)
                .setTitle(R.string.action_rename)
                .setView(input)
                .setPositiveButton(R.string.save, (d, w) -> {
                    String newTitle = input.getText().toString().trim();
                    if (!newTitle.isEmpty()) {
                        dbHelper.updateConversationTitle(conv.getId(), newTitle);
                        refreshList();
                    }
                })
                .setNegativeButton(R.string.no, null)
                .show();
    }

    private void showOrGenerateSummary(Conversation conv) {
        ConversationSummary existing = dbHelper.getConversationSummary(conv.getId());
        if (existing != null && existing.getSummaryText() != null && !existing.getSummaryText().trim().isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.action_summary)
                    .setMessage(existing.getSummaryText())
                    .setPositiveButton(R.string.ok, null)
                    .show();
            return;
        }

        List<Message> msgs = dbHelper.getMessagesByConversation(conv.getId());
        SummaryManager.generateAndSaveSummary(conv.getId(), msgs, dbHelper, true, new SummaryManager.SummaryCallback() {
            @Override
            public void onSummaryReady(ConversationSummary summary) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    new AlertDialog.Builder(HistoryActivity.this)
                            .setTitle(R.string.action_summary)
                            .setMessage(summary.getSummaryText())
                            .setPositiveButton(R.string.ok, null)
                            .show();
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> Toast.makeText(HistoryActivity.this, message, Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void exportConversation(Conversation conv, boolean asPdf) {
        try {
            List<Message> messages = dbHelper.getMessagesByConversation(conv.getId());
            ConversationSummary summary = dbHelper.getConversationSummary(conv.getId());
            File file = asPdf
                    ? ExportHelper.exportToPdf(this, conv, messages, summary)
                    : ExportHelper.exportToTxt(this, conv, messages, summary);
            String mime = asPdf ? "application/pdf" : "text/plain";
            ExportHelper.shareFile(this, file, mime);
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.export_error, e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private void confirmDelete(Conversation conv) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.delete_conv_title)
                .setMessage(R.string.delete_conv_message)
                .setPositiveButton(R.string.yes, (dialog, which) -> {
                    dbHelper.deleteConversation(conv.getId());
                    refreshList();
                    Toast.makeText(HistoryActivity.this, R.string.conv_deleted, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.no, null)
                .show();
    }

    private class ConversationAdapter extends BaseAdapter {

        @Override
        public int getCount() {
            return conversations.size();
        }

        @Override
        public Object getItem(int position) {
            return conversations.get(position);
        }

        @Override
        public long getItemId(int position) {
            return conversations.get(position).getId();
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View view = convertView;
            if (view == null) {
                view = LayoutInflater.from(HistoryActivity.this)
                        .inflate(R.layout.item_conversation, parent, false);
            }

            Conversation conv = conversations.get(position);
            ImageView ivPinned = view.findViewById(R.id.ivConvPinned);
            TextView tvTitle = view.findViewById(R.id.tvConvTitle);
            TextView tvMode = view.findViewById(R.id.tvConvMode);
            TextView tvDate = view.findViewById(R.id.tvConvDate);
            ImageButton btnMenu = view.findViewById(R.id.btnConvMenu);

            ivPinned.setVisibility(conv.isPinned() ? View.VISIBLE : View.GONE);
            tvTitle.setText(conv.getTitre());
            AssistantMode mode = AssistantMode.fromId(conv.getModeId());
            tvMode.setText(mode.getTitleResId());
            tvDate.setText(conv.getDateCreation());

            btnMenu.setOnClickListener(v -> showConversationActionsDialog(conv));

            return view;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (dbHelper != null) {
            dbHelper.close();
        }
    }
}
