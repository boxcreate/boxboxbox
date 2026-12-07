package com.f1tracker.ui.design.paddock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.SkeletonBlock
import com.f1tracker.ui.redesign.round.DriverVisual

/*
 * The full-bleed hero at the top of a screen: one person on the team colour under the header, the
 * race number large behind, and the type set over the lower part where the image fades into the
 * ground.
 */

/** Height of the hero's image, from the header down to where it has faded into the ground. */
internal val HeroImageHeight = 372.dp

/** Height of the portrait in the hero, standing on the bottom of the image. */
internal val HeroPortraitHeight = 336.dp

/** Top of the hero's type, over the lower part of the image. */
internal val HeroTextTop = 240.dp

/** Space between the blocks of the hero's type, its top three and its actions. */
internal val HeroBlockGap = 20.dp

/**
 * The hero's image and type: [subject] stands on its team colour, or [backdrop] fills a neutral
 * panel when there is nobody to show; [content] is set from [HeroTextTop] down.
 */
@Composable
internal fun PhotoHero(
    subject: DriverVisual?,
    modifier: Modifier = Modifier,
    description: String? = null,
    backdrop: @Composable BoxScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val ground = BoxTheme.colors.ground
    Box(modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(HeroImageHeight)
                .background(NeutralPanel)
                .clipToBounds()
                .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
        ) {
            if (subject == null) {
                backdrop()
            } else {
                DriverPhoto(
                    driver = subject,
                    size = DriverPhotoSize.Hero,
                    scale = HeroPortraitHeight / HeroImageHeight,
                    headroom = (HeroImageHeight - HeroPortraitHeight) / HeroImageHeight,
                    shift = 44.dp,
                )
            }
            // The image fades into the ground under the type.
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.42f to Color.Transparent,
                            0.6f to ground.copy(alpha = 0.86f),
                            0.74f to ground,
                            1f to ground,
                        ),
                    ),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = HeroTextTop, start = Gutter, end = Gutter),
            content = content,
        )
    }
}

/** The headline style of a [PhotoHero]: the display face at 34sp, for a name or a race title. */
@Composable
internal fun heroTitleStyle() = BoxTheme.type.displayLarge.copy(fontSize = 34.sp, lineHeight = 36.sp)

/** Skeleton of the hero: a neutral image with the type's lines and the actions in place. */
@Composable
internal fun PhotoHeroSkeleton(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth()) {
        SkeletonBlock(
            Modifier
                .fillMaxWidth()
                .height(HeroTextTop - 24.dp),
            shape = SquareShape,
        )
        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = HeroTextTop, start = Gutter, end = Gutter),
        ) {
            SkeletonBar(110.dp, 14.dp)
            Spacer(Modifier.height(14.dp))
            SkeletonBar(240.dp, 30.dp)
            Spacer(Modifier.height(8.dp))
            SkeletonBar(200.dp, 30.dp)
            Spacer(Modifier.height(HeroBlockGap))
            TopThreeCardSkeleton(title = false)
            Spacer(Modifier.height(HeroBlockGap))
            SkeletonBlock(
                Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = ButtonShape,
            )
        }
    }
}
