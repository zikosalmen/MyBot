package com.example.chatbotlocal.vue;

import android.content.Context;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.example.chatbotlocal.R;
import com.example.chatbotlocal.model.Message;

import java.util.List;

/**
 * Adaptateur personnalisé pour afficher les bulles de discussion modernes (Utilisateur / Qwen).
 */
public class MessageAdapter extends BaseAdapter {

    private final Context context;
    private final List<Message> messages;

    public MessageAdapter(Context context, List<Message> messages) {
        this.context = context;
        this.messages = messages;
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

        Message msg = messages.get(position);
        tvContent.setText(msg.getContenu());
        tvTime.setText(msg.getHorodatage());

        if (msg.isUser()) {
            container.setGravity(Gravity.END);
            ivBotAvatar.setVisibility(View.GONE);
            bubble.setBackgroundResource(R.drawable.bg_bubble_user);
            tvRole.setText(R.string.role_user);
            tvRole.setTextColor(context.getResources().getColor(R.color.bubble_user_role, null));
            tvContent.setTextColor(context.getResources().getColor(R.color.white, null));
            tvTime.setTextColor(context.getResources().getColor(R.color.bubble_user_time, null));
        } else {
            container.setGravity(Gravity.START);
            ivBotAvatar.setVisibility(View.VISIBLE);
            bubble.setBackgroundResource(R.drawable.bg_bubble_bot);
            tvRole.setText(R.string.role_assistant);
            tvRole.setTextColor(context.getResources().getColor(R.color.primary, null));
            tvContent.setTextColor(context.getResources().getColor(R.color.text_primary, null));
            tvTime.setTextColor(context.getResources().getColor(R.color.text_muted, null));
        }

        return view;
    }
}
