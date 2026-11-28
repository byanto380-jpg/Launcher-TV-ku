package com.example.ui

import android.app.Dialog
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.R
import com.example.data.ParentalControlHelper
import com.example.databinding.DialogParentalControlBinding
import com.example.databinding.DialogPinPadBinding
import com.example.model.AppCategory
import kotlinx.coroutines.launch

object ParentalControlDialogs {

    fun openParentalControlFlow(
        activity: AppCompatActivity,
        viewModel: LauncherViewModel,
        onDialogVisibilityChanged: (Boolean) -> Unit
    ) {
        val state = viewModel.uiState.value
        if (!state.hasParentalPin) {
            showPinSetupDialog(
                activity = activity,
                onDialogVisibilityChanged = onDialogVisibilityChanged
            ) { pin ->
                viewModel.saveParentalPin(pin)
                showParentalSettingsDialog(activity, viewModel, onDialogVisibilityChanged)
            }
        } else if (state.parentalEnabled && !state.isParentalSessionUnlocked) {
            showPinVerifyDialog(
                activity = activity,
                title = activity.getString(R.string.pin_title_verify),
                subtitle = activity.getString(R.string.pin_subtitle_verify),
                verify = { pin -> viewModel.verifyParentalPin(pin) },
                onDialogVisibilityChanged = onDialogVisibilityChanged
            ) {
                showParentalSettingsDialog(activity, viewModel, onDialogVisibilityChanged)
            }
        } else {
            showParentalSettingsDialog(activity, viewModel, onDialogVisibilityChanged)
        }
    }

    fun showPinVerifyDialog(
        activity: AppCompatActivity,
        title: String,
        subtitle: String,
        verify: (String) -> Boolean,
        onDialogVisibilityChanged: (Boolean) -> Unit,
        onSuccess: () -> Unit
    ): Dialog {
        val dialog = Dialog(activity, R.style.Theme_NovaTV_Dialog)
        val b = DialogPinPadBinding.inflate(LayoutInflater.from(activity))
        dialog.setContentView(b.root)

        b.tvPinTitle.text = title
        b.tvPinSubtitle.text = subtitle

        val entered = StringBuilder()
        val dots = listOf(b.tvPinDot1, b.tvPinDot2, b.tvPinDot3, b.tvPinDot4)

        fun refreshDots() {
            dots.forEachIndexed { index, dot ->
                dot.text = if (index < entered.length) "●" else "○"
            }
        }

        fun appendDigit(digit: Char) {
            if (entered.length >= 4) return
            b.tvPinError.visibility = View.INVISIBLE
            entered.append(digit)
            refreshDots()
            if (entered.length == 4) {
                val candidate = entered.toString()
                if (verify(candidate)) {
                    dialog.dismiss()
                    onSuccess()
                } else {
                    entered.clear()
                    refreshDots()
                    b.tvPinError.text = activity.getString(R.string.pin_error_wrong)
                    b.tvPinError.visibility = View.VISIBLE
                }
            }
        }

        fun backspace() {
            if (entered.isNotEmpty()) {
                entered.deleteCharAt(entered.length - 1)
                refreshDots()
            }
        }

        bindKeypad(dialog, b, ::appendDigit, ::backspace, onDialogVisibilityChanged)
        onDialogVisibilityChanged(true)
        dialog.show()
        applyPinDialogWindow(activity, dialog)
        b.btnPin1.requestFocus()
        return dialog
    }

    fun showPinSetupDialog(
        activity: AppCompatActivity,
        onDialogVisibilityChanged: (Boolean) -> Unit,
        onPinConfirmed: (String) -> Unit
    ): Dialog {
        val dialog = Dialog(activity, R.style.Theme_NovaTV_Dialog)
        val b = DialogPinPadBinding.inflate(LayoutInflater.from(activity))
        dialog.setContentView(b.root)

        var firstPin: String? = null
        val entered = StringBuilder()
        val dots = listOf(b.tvPinDot1, b.tvPinDot2, b.tvPinDot3, b.tvPinDot4)

        fun updateHeaderForStep() {
            if (firstPin == null) {
                b.tvPinTitle.text = activity.getString(R.string.pin_title_create)
                b.tvPinSubtitle.text = activity.getString(R.string.pin_subtitle_create)
            } else {
                b.tvPinTitle.text = activity.getString(R.string.pin_title_confirm)
                b.tvPinSubtitle.text = activity.getString(R.string.pin_subtitle_confirm)
            }
        }

        fun refreshDots() {
            dots.forEachIndexed { index, dot ->
                dot.text = if (index < entered.length) "●" else "○"
            }
        }

        fun appendDigit(digit: Char) {
            if (entered.length >= 4) return
            b.tvPinError.visibility = View.INVISIBLE
            entered.append(digit)
            refreshDots()
            if (entered.length == 4) {
                val candidate = entered.toString()
                entered.clear()
                refreshDots()
                val initial = firstPin
                if (initial == null) {
                    if (ParentalControlHelper.isValidPin(candidate)) {
                        firstPin = candidate
                        updateHeaderForStep()
                    }
                } else if (initial == candidate) {
                    dialog.dismiss()
                    onPinConfirmed(candidate)
                } else {
                    firstPin = null
                    updateHeaderForStep()
                    b.tvPinError.text = activity.getString(R.string.pin_error_mismatch)
                    b.tvPinError.visibility = View.VISIBLE
                }
            }
        }

        fun backspace() {
            if (entered.isNotEmpty()) {
                entered.deleteCharAt(entered.length - 1)
                refreshDots()
            }
        }

        updateHeaderForStep()
        bindKeypad(dialog, b, ::appendDigit, ::backspace, onDialogVisibilityChanged)
        onDialogVisibilityChanged(true)
        dialog.show()
        applyPinDialogWindow(activity, dialog)
        b.btnPin1.requestFocus()
        return dialog
    }

    fun showParentalSettingsDialog(
        activity: AppCompatActivity,
        viewModel: LauncherViewModel,
        onDialogVisibilityChanged: (Boolean) -> Unit
    ): Dialog {
        val dialog = Dialog(activity, R.style.Theme_NovaTV_Dialog)
        val b = DialogParentalControlBinding.inflate(LayoutInflater.from(activity))
        dialog.setContentView(b.root)

        listOf(
            b.btnParentalEnable,
            b.btnParentalHideMature,
            b.btnLockCategoryMedia,
            b.btnLockCategoryGames,
            b.btnLockCategoryUtilities,
            b.btnLockCategoryOther,
            b.btnParentalSessionToggle,
            b.btnParentalChangePin,
            b.btnCloseParental
        ).forEach { TvFocusHelper.attachTvFocusAnimation(it, scaleUp = 1.03f) }

        fun renderState(state: LauncherUiState) {
            b.switchParentalEnabled.isChecked = state.parentalEnabled
            b.switchHideMature.isChecked = state.hideMatureApps
            b.switchLockMedia.isChecked = state.lockedCategories.contains(AppCategory.MEDIA)
            b.switchLockGames.isChecked = state.lockedCategories.contains(AppCategory.GAMES)
            b.switchLockUtilities.isChecked = state.lockedCategories.contains(AppCategory.UTILITIES)
            b.switchLockOther.isChecked = state.lockedCategories.contains(AppCategory.OTHER)

            b.btnParentalSessionToggle.visibility =
                if (state.parentalEnabled) View.VISIBLE else View.GONE
            if (state.isParentalSessionUnlocked) {
                b.btnParentalSessionToggle.text = activity.getString(R.string.parental_relock_now)
                b.btnParentalSessionToggle.setTextColor(
                    ContextCompat.getColor(activity, R.color.tv_accent_emerald)
                )
            } else {
                b.btnParentalSessionToggle.text = activity.getString(R.string.parental_unlock_session)
                b.btnParentalSessionToggle.setTextColor(
                    ContextCompat.getColor(activity, R.color.tv_accent_amber)
                )
            }
        }

        val collectJob = activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state -> renderState(state) }
            }
        }

        b.btnParentalEnable.setOnClickListener {
            val current = viewModel.uiState.value
            if (!current.hasParentalPin && !current.parentalEnabled) {
                showPinSetupDialog(activity, onDialogVisibilityChanged) { pin ->
                    viewModel.saveParentalPin(pin)
                }
            } else {
                viewModel.setParentalEnabled(!current.parentalEnabled)
            }
        }
        b.btnParentalHideMature.setOnClickListener {
            val current = viewModel.uiState.value
            viewModel.setHideMatureApps(!current.hideMatureApps)
        }
        b.btnLockCategoryMedia.setOnClickListener {
            viewModel.toggleLockedCategory(AppCategory.MEDIA)
        }
        b.btnLockCategoryGames.setOnClickListener {
            viewModel.toggleLockedCategory(AppCategory.GAMES)
        }
        b.btnLockCategoryUtilities.setOnClickListener {
            viewModel.toggleLockedCategory(AppCategory.UTILITIES)
        }
        b.btnLockCategoryOther.setOnClickListener {
            viewModel.toggleLockedCategory(AppCategory.OTHER)
        }
        b.btnParentalSessionToggle.setOnClickListener {
            val current = viewModel.uiState.value
            if (current.isParentalSessionUnlocked) {
                viewModel.lockParentalSession()
            } else {
                viewModel.unlockParentalSession()
            }
        }
        b.btnParentalChangePin.setOnClickListener {
            showPinSetupDialog(activity, onDialogVisibilityChanged) { newPin ->
                viewModel.saveParentalPin(newPin)
            }
        }
        b.btnCloseParental.setOnClickListener { dialog.dismiss() }

        dialog.setOnDismissListener {
            collectJob.cancel()
            onDialogVisibilityChanged(false)
        }

        onDialogVisibilityChanged(true)
        dialog.show()
        dialog.window?.let { win ->
            val maxDialogWidth = (activity.resources.displayMetrics.widthPixels * 0.72f).toInt()
                .coerceAtMost((640 * activity.resources.displayMetrics.density).toInt())
            win.setLayout(maxDialogWidth, WindowManager.LayoutParams.WRAP_CONTENT)
        }
        b.btnParentalHideMature.requestFocus()
        return dialog
    }

    private fun bindKeypad(
        dialog: Dialog,
        b: DialogPinPadBinding,
        onDigit: (Char) -> Unit,
        onBackspace: () -> Unit,
        onDialogVisibilityChanged: (Boolean) -> Unit
    ) {
        val digitButtons = listOf(
            b.btnPin0 to '0',
            b.btnPin1 to '1',
            b.btnPin2 to '2',
            b.btnPin3 to '3',
            b.btnPin4 to '4',
            b.btnPin5 to '5',
            b.btnPin6 to '6',
            b.btnPin7 to '7',
            b.btnPin8 to '8',
            b.btnPin9 to '9'
        )
        digitButtons.forEach { (view, digit) ->
            TvFocusHelper.attachTvFocusAnimation(view, scaleUp = 1.08f)
            view.setOnClickListener { onDigit(digit) }
        }
        TvFocusHelper.attachTvFocusAnimation(b.btnPinBackspace, scaleUp = 1.08f)
        TvFocusHelper.attachTvFocusAnimation(b.btnPinCancel, scaleUp = 1.06f)

        b.btnPinBackspace.setOnClickListener { onBackspace() }
        b.btnPinCancel.setOnClickListener { dialog.dismiss() }

        dialog.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN) {
                when (keyCode) {
                    in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> {
                        val digit = ('0'.code + (keyCode - KeyEvent.KEYCODE_0)).toChar()
                        onDigit(digit)
                        true
                    }
                    KeyEvent.KEYCODE_DEL -> {
                        onBackspace()
                        true
                    }
                    else -> false
                }
            } else {
                false
            }
        }

        dialog.setOnDismissListener {
            onDialogVisibilityChanged(false)
        }
    }

    private fun applyPinDialogWindow(activity: AppCompatActivity, dialog: Dialog) {
        dialog.window?.let { win ->
            val width = (380 * activity.resources.displayMetrics.density).toInt()
                .coerceAtMost((activity.resources.displayMetrics.widthPixels * 0.85f).toInt())
            win.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
        }
    }
}
