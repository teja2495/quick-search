package com.tk.quicksearch.onboarding.permissionScreen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.app.navigation.NAVIGATION_ANIMATION_DURATION_MS
import com.tk.quicksearch.search.core.AppTheme
import com.tk.quicksearch.settings.aboutSettings.PrivacyPolicyDocument
import com.tk.quicksearch.settings.shared.SettingsScreenBackground
import com.tk.quicksearch.settings.shared.settingsContentWidth
import com.tk.quicksearch.settings.shared.settingsScrollClip
import com.tk.quicksearch.shared.ui.components.AppTopAppBar
import com.tk.quicksearch.shared.ui.components.PredictiveBackPreviewHandler
import com.tk.quicksearch.shared.ui.components.predictiveBackPreview
import com.tk.quicksearch.shared.ui.components.rememberPredictiveBackPreviewState
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/**
 * The privacy policy over the setup's permissions step, looking like its Settings page. The step
 * stays composed underneath, so going back returns to it as it was.
 */
@Composable
internal fun OnboardingPrivacyPolicy(
    visible: Boolean,
    onBack: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(tween(NAVIGATION_ANIMATION_DURATION_MS, easing = AppMotion.EmphasizedEasing)) { it },
        exit = slideOutHorizontally(tween(NAVIGATION_ANIMATION_DURATION_MS, easing = AppMotion.EmphasizedEasing)) { it },
    ) {
        val backPreview = rememberPredictiveBackPreviewState()
        PredictiveBackPreviewHandler(backPreview, enabled = visible, onBack = onBack)
        val scrollState = rememberScrollState()
        SettingsScreenBackground(
            appTheme = AppTheme.MONOCHROME,
            overlayThemeIntensity = 0.5f,
            modifier = Modifier.predictiveBackPreview(backPreview),
        ) {
            Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                AppTopAppBar(title = stringResource(R.string.common_privacy_policy), onBack = onBack)
                Column(
                    modifier =
                        Modifier
                            .settingsContentWidth()
                            .fillMaxHeight()
                            .align(Alignment.CenterHorizontally)
                            .padding(horizontal = DesignTokens.ContentHorizontalPadding)
                            .settingsScrollClip(scrollState)
                            .verticalScroll(scrollState)
                            .padding(bottom = DesignTokens.SectionTopPadding),
                ) {
                    PrivacyPolicyDocument(scrollState = scrollState)
                }
            }
        }
    }
}
