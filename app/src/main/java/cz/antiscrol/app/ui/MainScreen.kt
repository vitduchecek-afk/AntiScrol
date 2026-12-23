package cz.antiscrol.app.ui

import android.view.ViewGroup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import cz.antiscrol.app.web.Section
import cz.antiscrol.app.web.WebController
import cz.antiscrol.core.Category

@OptIn(ExperimentalLayoutApi::class)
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
                    // Keeps the message field above the keyboard. The page goes to its final size
                    // at once: resizing it on every frame of the animation makes the site crawl.
                    .windowInsetsPadding(WindowInsets.imeAnimationTarget),
            ) {
                // Always stays in the composition; the other screens are drawn on top of it.
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = {
                        controller.container.apply {
                            (parent as? ViewGroup)?.removeView(this)
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                        }
                    },
                )

                PageProgress(controller, Modifier.align(Alignment.TopCenter))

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
                    visible = !controller.visiblePageReady,
                    enter = EnterTransition.None,
                    exit = fadeOut(),
                ) {
                    LoadingScreen()
                }

                if (controller.blockedVisible) {
                    BlockedScreen(onBackToStories = { controller.dismissBlockedToStories() })
                }
                AnimatedVisibility(
                    visible = settingsVisible,
                    enter = fadeIn(tween(140)) + slideInVertically(tween(180)) { it / 24 },
                    exit = fadeOut(tween(120)),
                ) {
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

/** On its own, so that a loading page redraws only this line and not the whole screen. */
@Composable
private fun PageProgress(controller: WebController, modifier: Modifier = Modifier) {
    val visible by remember(controller) {
        derivedStateOf { controller.progress in 1..99 && controller.visiblePageReady }
    }
    if (visible) {
        LinearProgressIndicator(
            progress = { controller.progress / 100f },
            modifier = modifier
                .fillMaxWidth()
                .height(2.dp),
            trackColor = Color.Transparent,
            drawStopIndicator = {},
        )
    }
}
