package com.example.chatbotlocal.vue;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;

/**
 * Vue personnalisée pour l'icône orbe du modèle IA, animée en continu
 * (rotation fluide + respiration lumineuse + lévitation douce sur les grands formats).
 */
public class AnimatedOrbView extends AppCompatImageView {

    private AnimatorSet animatorSet;

    public AnimatedOrbView(@NonNull Context context) {
        super(context);
    }

    public AnimatedOrbView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public AnimatedOrbView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        startOrbAnimationIfVisible();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopOrbAnimation();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && isAttachedToWindow()) {
            startOrbAnimationIfVisible();
        } else {
            stopOrbAnimation();
        }
    }

    private void startOrbAnimationIfVisible() {
        if (getVisibility() != VISIBLE) {
            return;
        }
        if (animatorSet != null && animatorSet.isRunning()) {
            return;
        }

        ObjectAnimator rotateAnim = ObjectAnimator.ofFloat(this, View.ROTATION, 0f, 360f);
        rotateAnim.setDuration(10_000L);
        rotateAnim.setRepeatCount(ValueAnimator.INFINITE);
        rotateAnim.setRepeatMode(ValueAnimator.RESTART);
        rotateAnim.setInterpolator(new LinearInterpolator());

        ObjectAnimator pulseAnim = ObjectAnimator.ofPropertyValuesHolder(
                this,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 0.94f, 1.06f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.94f, 1.06f)
        );
        pulseAnim.setDuration(2_000L);
        pulseAnim.setRepeatCount(ValueAnimator.INFINITE);
        pulseAnim.setRepeatMode(ValueAnimator.REVERSE);
        pulseAnim.setInterpolator(new AccelerateDecelerateInterpolator());

        float floatDp = 2.5f * getResources().getDisplayMetrics().density;
        ObjectAnimator floatAnim = ObjectAnimator.ofFloat(this, View.TRANSLATION_Y, -floatDp, floatDp);
        floatAnim.setDuration(2_400L);
        floatAnim.setRepeatCount(ValueAnimator.INFINITE);
        floatAnim.setRepeatMode(ValueAnimator.REVERSE);
        floatAnim.setInterpolator(new AccelerateDecelerateInterpolator());

        animatorSet = new AnimatorSet();
        animatorSet.playTogether(rotateAnim, pulseAnim, floatAnim);
        animatorSet.start();
    }

    private void stopOrbAnimation() {
        if (animatorSet != null) {
            animatorSet.cancel();
            animatorSet = null;
        }
        setRotation(0f);
        setScaleX(1.0f);
        setScaleY(1.0f);
        setTranslationY(0f);
    }
}
