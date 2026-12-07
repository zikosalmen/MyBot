package com.example.chatbotlocal.vue;

import android.content.Context;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.example.chatbotlocal.R;
import com.example.chatbotlocal.model.Message;
import com.example.chatbotlocal.model.UserSettings;

import java.util.List;

/**
 * Adaptateur personnalisé pour afficher les bulles de discussion modernes
 * et la barre d'actions sous les réponses de l'assistant.
 */
public class MessageAdapter extends BaseAdapter {

    public interface OnMessageActionListener {
        void onCopy(Message message);
        void onShare(Message message);
        void onRegenerate(int position, Message message);
        void onTransform(int position, Message message, View anchor);
    }

    private final Context context;
    private final List<Message> messages;
    private final UserSettings settings;
    private OnMessageActionListener actionListener;
    private boolean showActions = true;

    public MessageAdapter(Context context, List<Message> messages) {
        this.context = context;
        this.messages = messages;
        this.settings = new UserSettings(context);
    }

    public void setOnMessageActionListener(OnMessageActionListener listener) {
        this.actionListener = listener;
    }

    public void setShowActions(boolean showActions) {
        this.showActions = showActions;
    }

    @Override
    public int getCount() {
        return messages.size();
    }

    @Override
    public Object getItem(int position) {
        return messages.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        View view = convertView;
        if (view == null) {
            view = LayoutInflater.from(context).inflate(R.layout.item_message, parent, false);
        }

        LinearLayout container = view.findViewById(R.id.messageContainer);
        ImageView ivBotAvatar = view.findViewById(R.id.ivBotAvatar);
        LinearLayout bubble = view.findViewById(R.id.messageBubble);
        TextView tvRole = view.findViewById(R.id.tvRole);
        TextView tvContent = view.findViewById(R.id.tvContent);
        TextView tvTime = view.findViewById(R.id.tvTime);
        LinearLayout layoutActions = view.findViewById(R.id.layoutMessageActions);
        ImageButton btnCopy = view.findViewById(R.id.btnActionCopy);
        ImageButton btnShare = view.findViewById(R.id.btnActionShare);
        ImageButton btnRegenerate = view.findViewById(R.id.btnActionRegenerate);
        TextView btnTransform = view.findViewById(R.id.btnActionTransform);

        Message msg = messages.get(position);
        tvContent.setText(msg.getContenu());
        tvContent.setTextSize(settings.getMessageTextSizeSp());
        tvTime.setText(msg.getHorodatage());

        if (msg.isUser()) {
            container.setGravity(Gravity.END);
            ivBotAvatar.setVisibility(View.GONE);
            bubble.setBackgroundResource(R.drawable.bg_bubble_user);
            tvRole.setText(R.string.role_user);
            tvRole.setTextColor(context.getResources().getColor(R.color.bubble_user_role, null));
            tvContent.setTextColor(context.getResources().getColor(R.color.white, null));
            tvTime.setTextColor(context.getResources().getColor(R.color.bubble_user_time, null));
            layoutActions.setVisibility(View.GONE);
        } else {
            container.setGravity(Gravity.START);
            ivBotAvatar.setVisibility(View.VISIBLE);
            bubble.setBackgroundResource(R.drawable.bg_bubble_bot);
            tvRole.setText(R.string.role_assistant);
            tvRole.setTextColor(context.getResources().getColor(R.color.primary, null));
            tvContent.setTextColor(context.getResources().getColor(R.color.text_primary, null));
            tvTime.setTextColor(context.getResources().getColor(R.color.text_muted, null));

            boolean isPlaceholder = "…".equals(msg.getContenu());
            if (showActions && actionListener != null && !isPlaceholder) {
                layoutActions.setVisibility(View.VISIBLE);
                btnCopy.setOnClickListener(v -> actionListener.onCopy(msg));
                btnShare.setOnClickListener(v -> actionListener.onShare(msg));
                btnRegenerate.setOnClickListener(v -> actionListener.onRegenerate(position, msg));
                btnTransform.setOnClickListener(v -> actionListener.onTransform(position, msg, v));
            } else {
                layoutActions.setVisibility(View.GONE);
            }
        }

        return view;
    }
}
