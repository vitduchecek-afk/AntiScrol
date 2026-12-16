package cz.antiscrol.app.ui

import android.view.ViewGroup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import cz.antiscrol.app.web.Section
import cz.antiscrol.app.web.WebController
import cz.antiscrol.core.Category

@Composable
fun MainScreen(
    controller: WebController,
    snackbarHostState: SnackbarHostState,
    settingsVisible: Boolean,
    welcomeVisible: Boolean,
    feed: FeedUi,
    onTab: (Tab) -> Unit,
    onOpenFeed: () -> Unit,
    onCloseFeed: () -> Unit,
    onStartLogin: () -> Unit,
    settingsContent: @Composable () -> Unit,
) {
    val selected = when {
        settingsVisible -> Tab.SETTINGS
        controller.section == Section.MESSAGES -> Tab.MESSAGES
        controller.section == Section.ADD_STORY -> Tab.ADD_STORY
        else -> Tab.STORIES
    }
    // While signed out the page is the login form: the tabs would lead nowhere.
    val showBar = controller.loggedIn

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                AnimatedVisibility(
                    visible = showBar,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                ) {
                    AppBottomBar(selected = selected, onSelect = onTab)
                }
            },
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    // Keeps the message field above the keyboard.
                    .imePadding(),
            ) {
                // Always stays in the composition; the other screens are drawn on top of it.
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = {
                        controller.webView.apply {
                            (parent as? ViewGroup)?.removeView(this)
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                        }
                    },
                )

                if (controller.progress in 1..99 && controller.firstPageShown) {
                    LinearProgressIndicator(
                        progress = { controller.progress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .align(Alignment.TopCenter),
                        trackColor = Color.Transparent,
                        drawStopIndicator = {},
                    )
                }

                val pillVisible = controller.loggedIn && feed.enabled && !controller.blockedVisible &&
                    !settingsVisible && (feed.open || controller.category == Category.HOME)
                AnimatedVisibility(
                    visible = pillVisible,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 18.dp),
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                ) {
                    FeedPill(feed = feed, onOpen = onOpenFeed, onClose = onCloseFeed)
                }

                AnimatedVisibility(
                    visible = !controller.firstPageShown,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    LoadingScreen()
                }

                if (controller.blockedVisible) {
                    BlockedScreen(onBackToStories = { controller.dismissBlockedToStories() })
                }
                if (settingsVisible) {
                    settingsContent()
                }
            }
        }

        AnimatedVisibility(
            visible = welcomeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            WelcomeScreen(onStartLogin = onStartLogin)
        }
    }
}
