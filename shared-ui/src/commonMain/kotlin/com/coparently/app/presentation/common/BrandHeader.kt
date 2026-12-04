package com.coparently.app.presentation.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.coparently.app.domain.model.ChildInfo
import com.coparently.app.presentation.theme.Spacing
import com.coparently.app.presentation.theme.headlineSmallEmphasized
import com.coparently.app.presentation.theme.onestFontFamily
import com.coparently.app.resources.Res
import com.coparently.app.resources.brand_wordmark
import com.coparently.app.resources.children_avatars_description
import com.coparently.app.resources.children_avatars_more
import org.jetbrains.compose.resources.stringResource

/**
 * Home's first row: the "CoPlanly" wordmark, then the children's and pets' avatars and the settings
 * gear, in [AppHeaderRow] with the Calendar's header so the avatars and the gear stand still between
 * the two tabs ([FamilyAvatarsAndGear]; owner, 24 November 2026).
 *
 * @param members The family's children and pets, in the order they are shown
 * @param onSettingsClick Opens Settings; null draws no gear (a screen with nowhere to send it)
 * @param modifier Modifier for the row
 * @param coParent The co-parent whose calendar this parent sees, first in the row as a picture, or
 *   null to draw none
 */
@Composable
fun BrandHeader(
    members: List<FamilyMember>,
    onSettingsClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    coParent: CoParentAvatar? = null
) {
    AppHeaderRow(
        modifier = modifier,
        leading = {
            Box(modifier = Modifier.weight(1f)) { Wordmark() }
        },
        trailing = { FamilyAvatarsAndGear(members = members, onSettings = onSettingsClick, coParent = coParent) }
    )
}

/**
 * The "CoPlanly" wordmark. A logo set in type, so it grows with the font only to
 * [WORDMARK_MAX_FONT_SCALE]: at 200 % it took half the row, and three avatars and the gear beside it
 * ran into its full stop.
 */
@Composable
private fun Wordmark() {
    BrandWordmark(MaterialTheme.typography.headlineSmallEmphasized)
}

/**
 * "CoPlanly" set in Onest at [base]'s size, in `onPrimaryContainer` (owner, 24 November 2026: it was
 * "coplanly." in lower case with the full stop in `primary`). The header's wordmark and the sign-in
 * screen's title are this one composable, and the two splash screens draw the same word as a picture
 * (tools/brand/generate-brand-assets.py).
 */
@Composable
internal fun BrandWordmark(base: TextStyle, modifier: Modifier = Modifier) {
    CappedFontScale(max = WORDMARK_MAX_FONT_SCALE) {
        Text(
            text = stringResource(Res.string.brand_wordmark),
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            style = wordmarkStyle(base, onestFontFamily()),
            maxLines = 1,
            softWrap = false,
            modifier = modifier
        )
    }
}

/**
 * The wordmark's style: [base] set in [onest], the brand's typeface on both platforms, whatever
 * family the theme sets the body in (SF Pro on the iPhone, MON-24 phase 3, part D). On Android the
 * theme's family is Onest already, so the style is the one the wordmark always had.
 */
internal fun wordmarkStyle(base: TextStyle, onest: FontFamily): TextStyle = base.copy(fontFamily = onest)

@Composable
internal fun ChildAvatarStack(children: List<ChildInfo>, size: Dp = AVATAR_SIZE) {
    val shown = AvatarStack.visible(children.size)
    if (shown == 0) return
    val overflow = AvatarStack.overflow(children.size)
    val description = stringResource(
        Res.string.children_avatars_description,
        children.joinToString(", ") { it.childName }
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(-OVERLAP),
        modifier = Modifier
            .padding(end = Spacing.S)
            .clearAndSetSemantics { contentDescription = description }
    ) {
        for (index in 0 until shown) {
            Ringed { ChildAvatar(children[index], size) }
        }
        if (overflow > 0) {
            Ringed {
                Box(
                    modifier = Modifier
                        .size(size)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    val style = MaterialTheme.typography.labelLarge
                    CappedFontScale(max = fontScaleToFit(size, style.fontSize, INITIAL_SHARE)) {
                        Text(
                            text = stringResource(Res.string.children_avatars_more, overflow),
                            style = style,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }
    }
}

/** Draws [content] in a [RING_WIDTH] ring of `surface`. */
@Composable
private fun Ringed(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface)
            .padding(RING_WIDTH)
    ) { content() }
}

/** Which avatars of a family's children the header shows. */
internal object AvatarStack {
    /** At most this many avatars are drawn; the rest become a "+n" disc. */
    const val MAX_VISIBLE = 3

    /** How many of [count] children get an avatar of their own. */
    fun visible(count: Int): Int = count.coerceIn(0, MAX_VISIBLE)

    /** How many of [count] children the "+n" disc stands for. */
    fun overflow(count: Int): Int = (count - MAX_VISIBLE).coerceAtLeast(0)
}

/** The largest font scale the wordmark is drawn at ([Wordmark]). */
private const val WORDMARK_MAX_FONT_SCALE = 1.3f

private val AVATAR_SIZE = 38.dp
private val OVERLAP = 12.dp
private val RING_WIDTH = 2.dp
