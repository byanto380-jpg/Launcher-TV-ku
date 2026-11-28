package com.example.ui

import android.view.KeyEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.TextView

object TvFocusHelper {

    private val focusInterpolator = OvershootInterpolator(1.1f)
    private val blurInterpolator = DecelerateInterpolator()

    fun attachTvFocusAnimation(
        view: View,
        scaleUp: Float = 1.09f,
        titleView: TextView? = null,
        onFocused: ((View) -> Unit)? = null
    ) {
        view.setOnFocusChangeListener { v, hasFocus ->
            v.animate().cancel()
            if (hasFocus) {
                v.translationZ = 18f
                v.animate()
                    .scaleX(scaleUp)
                    .scaleY(scaleUp)
                    .setDuration(150L)
                    .setInterpolator(focusInterpolator)
                    .start()
                titleView?.isSelected = true
                onFocused?.invoke(v)
            } else {
                v.translationZ = 0f
                v.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .setDuration(120L)
                    .setInterpolator(blurInterpolator)
                    .start()
                titleView?.isSelected = false
            }
        }
    }

    fun attachAppInteractions(
        view: View,
        onClick: () -> Unit,
        onLongPressOk: () -> Unit,
        onMenuKey: () -> Unit
    ) {
        view.isFocusable = true
        view.isClickable = true
        view.isLongClickable = true

        view.setOnClickListener { onClick() }
        view.setOnLongClickListener {
            onLongPressOk()
            true
        }
        view.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN &&
                (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_INFO)
            ) {
                onMenuKey()
                true
            } else {
                false
            }
        }
    }
}
