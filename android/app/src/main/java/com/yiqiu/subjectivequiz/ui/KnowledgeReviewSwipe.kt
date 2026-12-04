@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.yiqiu.subjectivequiz.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Repository remains the source of truth; a cancelled or failed swipe returns to its saved page. */
@Composable
internal fun KnowledgeReviewPager(
    sessionId: String,
    ids: List<String>,
    index: Int,
    onNavigate: (Int) -> Boolean,
    modifier: Modifier = Modifier,
    content: @Composable (String) -> Unit
) {
    key(sessionId) {
        val effects = LocalEffects.current
        val pager = rememberPagerState(initialPage = index.coerceIn(0, ids.lastIndex.coerceAtLeast(0))) { ids.size }
        val currentOnNavigate by rememberUpdatedState(onNavigate)
        val currentIndex by rememberUpdatedState(index)
        var synchronizing by remember { mutableStateOf(false) }

        LaunchedEffect(index) {
            if (!pager.isScrollInProgress && pager.settledPage != index) {
                synchronizing = true
                try {
                    if (effects.duration(AppMotion.state) == 0) pager.scrollToPage(index)
                    else pager.animateScrollToPage(index)
                } finally { synchronizing = false }
            }
        }
        LaunchedEffect(pager) {
            snapshotFlow { pager.isScrollInProgress to pager.settledPage }
                .distinctUntilChanged()
                .collect { (moving, settled) ->
                    if (!moving && !synchronizing && settled != currentIndex) {
                        if (!currentOnNavigate(settled)) {
                            synchronizing = true
                            try {
                                if (effects.duration(AppMotion.state) == 0) pager.scrollToPage(currentIndex)
                                else pager.animateScrollToPage(currentIndex)
                            } finally { synchronizing = false }
                        }
                    }
                }
        }

        HorizontalPager(
            state = pager,
            key = { ids[it] },
            modifier = modifier.fillMaxSize().testTag("knowledge-review-swipe").semantics {
                contentDescription = "知识复习内容，左滑下一条，右滑上一条"
            }
        ) { page ->
            val animEnabled = effects.duration(AppMotion.state) > 0
            Box(Modifier.fillMaxSize().graphicsLayer {
                if (animEnabled) {
                    val pageOffset = abs((pager.currentPage - page) + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                    val scale = 1f - pageOffset * .032f
                    scaleX = scale
                    scaleY = scale
                    alpha = 1f - pageOffset * .18f
                }
            }) {
                content(ids[page])
            }
        }
    }
}

/** Endless review is a random draw rather than a linear history, so only a forward swipe exists. */
@Composable
internal fun KnowledgeReviewEndlessSwipe(
    identity: String,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val effects = LocalEffects.current
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    var lastIdentity by remember { mutableStateOf(identity) }
    val currentNext by rememberUpdatedState(onNext)

    LaunchedEffect(identity) {
        if (identity != lastIdentity) {
            lastIdentity = identity
            if (effects.duration(AppMotion.state) == 0) {
                offset.snapTo(0f)
            } else if (offset.value != 0f) {
                offset.animateTo(0f, spring(dampingRatio = .84f, stiffness = 520f))
            }
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .testTag("knowledge-review-swipe")
            .semantics { contentDescription = "无尽知识复习内容，左滑抽取下一条" }
            .pointerInput(identity, effects) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val shouldAdvance = offset.value <= -(width * .18f).coerceIn(64f, 132f)
                        scope.launch {
                            if (!shouldAdvance) {
                                if (effects.duration(AppMotion.state) == 0) offset.snapTo(0f)
                                else offset.animateTo(0f, spring(dampingRatio = .82f, stiffness = 540f))
                            } else if (effects.duration(AppMotion.exit) == 0) {
                                currentNext()
                                offset.snapTo(0f)
                            } else {
                                offset.animateTo(-width * .92f, tween(AppMotion.exit, easing = AppMotion.emphasized))
                                offset.snapTo(width * .26f)
                                currentNext()
                                offset.animateTo(0f, spring(dampingRatio = .84f, stiffness = 520f))
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            if (effects.duration(AppMotion.state) == 0) offset.snapTo(0f)
                            else offset.animateTo(0f, spring(dampingRatio = .82f, stiffness = 540f))
                        }
                    },
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val resisted = if (offset.value + amount > 0f) (offset.value + amount) * .22f else offset.value + amount
                        scope.launch { offset.snapTo(resisted.coerceIn(-width, width * .22f)) }
                    }
                )
            }
    ) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val width = size.width.coerceAtLeast(1f)
                val fraction = (abs(offset.value) / width).coerceIn(0f, 1f)
                translationX = offset.value
                val scale = 1f - fraction * .035f
                scaleX = scale
                scaleY = scale
                alpha = 1f - fraction * .22f
            },
            content = { content() }
        )
    }
}
