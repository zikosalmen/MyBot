package com.example.chatbotlocal.vue;

import android.animation.Animator;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.content.Context;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.BaseAdapter;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.example.chatbotlocal.R;
import com.example.chatbotlocal.model.Message;
import com.example.chatbotlocal.model.UserSettings;

import java.util.ArrayList;
import java.util.List;

/**
 * Adaptateur personnalisé pour afficher les bulles de discussion modernes,
 * l'animation fluide de réflexion de l'IA et la barre d'actions sous les réponses.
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
        LinearLayout layoutThinking = view.findViewById(R.id.layoutThinking);
        View dot1 = view.findViewById(R.id.dotThinking1);
        View dot2 = view.findViewById(R.id.dotThinking2);
        View dot3 = view.findViewById(R.id.dotThinking3);
        TextView tvThinkingLabel = view.findViewById(R.id.tvThinkingLabel);
        TextView tvTime = view.findViewById(R.id.tvTime);
        LinearLayout layoutActions = view.findViewById(R.id.layoutMessageActions);
        ImageButton btnCopy = view.findViewById(R.id.btnActionCopy);
        ImageButton btnShare = view.findViewById(R.id.btnActionShare);
        ImageButton btnRegenerate = view.findViewById(R.id.btnActionRegenerate);
        TextView btnTransform = view.findViewById(R.id.btnActionTransform);

        Message msg = messages.get(position);
        tvContent.setTextSize(settings.getMessageTextSizeSp());
        tvTime.setText(msg.getHorodatage());

        if (msg.isUser()) {
            stopThinkingAnimation(layoutThinking, ivBotAvatar, dot1, dot2, dot3, tvThinkingLabel);
            layoutThinking.setVisibility(View.GONE);
            tvContent.setVisibility(View.VISIBLE);
            tvContent.setText(msg.getContenu());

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

            boolean isThinking = msg.isThinking() || "…".equals(msg.getContenu());
            if (isThinking) {
                tvContent.setVisibility(View.GONE);
                layoutThinking.setVisibility(View.VISIBLE);
                layoutActions.setVisibility(View.GONE);
                startThinkingAnimation(layoutThinking, ivBotAvatar, dot1, dot2, dot3, tvThinkingLabel);
            } else {
                stopThinkingAnimation(layoutThinking, ivBotAvatar, dot1, dot2, dot3, tvThinkingLabel);
                layoutThinking.setVisibility(View.GONE);
                tvContent.setVisibility(View.VISIBLE);
                tvContent.setText(msg.getContenu());

                if (showActions && actionListener != null) {
                    layoutActions.setVisibility(View.VISIBLE);
                    btnCopy.setOnClickListener(v -> actionListener.onCopy(msg));
                    btnShare.setOnClickListener(v -> actionListener.onShare(msg));
                    btnRegenerate.setOnClickListener(v -> actionListener.onRegenerate(position, msg));
                    btnTransform.setOnClickListener(v -> actionListener.onTransform(position, msg, v));
                } else {
                    layoutActions.setVisibility(View.GONE);
                }
            }
        }

        return view;
    }

    private void startThinkingAnimation(
            View containerTagHost,
            View avatar,
            View dot1,
            View dot2,
            View dot3,
            View label
    ) {
        if (containerTagHost.getTag() instanceof AnimatorSet) {
            AnimatorSet existing = (AnimatorSet) containerTagHost.getTag();
            if (existing.isRunning()) {
                return;
            }
        }

        float jumpPx = -5f * context.getResources().getDisplayMetrics().density;
        List<Animator> animators = new ArrayList<>();
        View[] dots = new View[]{dot1, dot2, dot3};
        for (int i = 0; i < dots.length; i++) {
            ObjectAnimator dotAnim = ObjectAnimator.ofPropertyValuesHolder(
                    dots[i],
                    PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, 0f, jumpPx, 0f),
                    PropertyValuesHolder.ofFloat(View.SCALE_X, 0.85f, 1.25f, 0.85f),
                    PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.85f, 1.25f, 0.85f),
                    PropertyValuesHolder.ofFloat(View.ALPHA, 0.45f, 1.0f, 0.45f)
            );
            dotAnim.setDuration(750L);
            dotAnim.setStartDelay(i * 150L);
            dotAnim.setRepeatCount(ValueAnimator.INFINITE);
            dotAnim.setRepeatMode(ValueAnimator.RESTART);
            dotAnim.setInterpolator(new AccelerateDecelerateInterpolator());
            animators.add(dotAnim);
        }

        ObjectAnimator labelPulse = ObjectAnimator.ofFloat(label, View.ALPHA, 0.55f, 1.0f);
        labelPulse.setDuration(750L);
        labelPulse.setRepeatCount(ValueAnimator.INFINITE);
        labelPulse.setRepeatMode(ValueAnimator.REVERSE);
        animators.add(labelPulse);

        ObjectAnimator avatarPulse = ObjectAnimator.ofPropertyValuesHolder(
                avatar,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 1.0f, 1.12f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 1.0f, 1.12f)
        );
        avatarPulse.setDuration(750L);
        avatarPulse.setRepeatCount(ValueAnimator.INFINITE);
        avatarPulse.setRepeatMode(ValueAnimator.REVERSE);
        animators.add(avatarPulse);

        AnimatorSet set = new AnimatorSet();
        set.playTogether(animators);
        set.start();
        containerTagHost.setTag(set);
    }

    private void stopThinkingAnimation(
            View containerTagHost,
            View avatar,
            View dot1,
            View dot2,
            View dot3,
            View label
    ) {
        Object tag = containerTagHost.getTag();
        if (tag instanceof AnimatorSet) {
            ((AnimatorSet) tag).cancel();
            containerTagHost.setTag(null);
        }
        resetViewTransform(avatar, 1.0f);
        resetViewTransform(dot1, 1.0f);
        resetViewTransform(dot2, 1.0f);
        resetViewTransform(dot3, 1.0f);
        label.setAlpha(1.0f);
    }

    private void resetViewTransform(View v, float scale) {
        v.setTranslationY(0f);
        v.setScaleX(scale);
        v.setScaleY(scale);
        v.setAlpha(1.0f);
    }
}
