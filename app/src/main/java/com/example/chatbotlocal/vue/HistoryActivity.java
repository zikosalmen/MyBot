package com.example.chatbotlocal.vue;

import android.content.Intent;
import android.database.Cursor;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ImageButton;
import android.widget.ListView;
import android.widget.SimpleCursorAdapter;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.chatbotlocal.R;
import com.example.chatbotlocal.database.ChatDbHelper;

/**
 * Activité d'historique des conversations (inspirée de listeProduit dans le TP6).
 * Utilise une ListView et un SimpleCursorAdapter liés à SQLite.
 */
public class HistoryActivity extends AppCompatActivity {

    private ImageButton btnHistoryBack;
    private ListView lvConversations;
    private View tvEmptyHistory;
    private ChatDbHelper dbHelper;
    private SimpleCursorAdapter adapter;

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
        loadConversations();
        setupListeners();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshCursor();
    }

    private void init() {
        btnHistoryBack = findViewById(R.id.btnHistoryBack);
        lvConversations = findViewById(R.id.lvConversations);
        tvEmptyHistory = findViewById(R.id.tvEmptyHistory);
        dbHelper = new ChatDbHelper(this);
    }

    private void loadConversations() {
        Cursor cursor = dbHelper.getAllConversationsCursor();
        String[] from = new String[]{"titre", "date_creation"};
        int[] to = new int[]{R.id.tvConvTitle, R.id.tvConvDate};

        adapter = new SimpleCursorAdapter(
                this,
                R.layout.item_conversation,
                cursor,
                from,
                to,
                0
        );
        lvConversations.setAdapter(adapter);
        updateEmptyState(cursor);
    }

    private void refreshCursor() {
        if (adapter != null) {
            Cursor newCursor = dbHelper.getAllConversationsCursor();
            adapter.changeCursor(newCursor);
            updateEmptyState(newCursor);
        }
    }

    private void updateEmptyState(Cursor cursor) {
        boolean isEmpty = (cursor == null || cursor.getCount() == 0);
        tvEmptyHistory.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        lvConversations.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
    }

    private void setupListeners() {
        btnHistoryBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });

        lvConversations.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                Intent intent = new Intent(HistoryActivity.this, HomeActivity.class);
                intent.putExtra(HomeActivity.EXTRA_CONVERSATION_ID, (int) id);
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(intent);
                finish();
            }
        });

        lvConversations.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                new AlertDialog.Builder(HistoryActivity.this)
                        .setTitle(R.string.delete_conv_title)
                        .setMessage(R.string.delete_conv_message)
                        .setPositiveButton(R.string.yes, (dialog, which) -> {
                            dbHelper.deleteConversation((int) id);
                            refreshCursor();
                            Toast.makeText(HistoryActivity.this, R.string.conv_deleted, Toast.LENGTH_SHORT).show();
                        })
                        .setNegativeButton(R.string.no, null)
                        .show();
                return true;
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (adapter != null && adapter.getCursor() != null) {
            adapter.getCursor().close();
        }
        if (dbHelper != null) {
            dbHelper.close();
        }
    }
}
