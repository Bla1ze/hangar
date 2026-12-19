package dev.bla1ze.hangar

import android.content.Context
import android.graphics.Bitmap
import android.text.format.DateUtils
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Art and icon loading for the whole screen. */
class Images(private val context: Context) {
    val art = ArtRepository(context)
    val sites = SiteIcons(context)

    /** Website shortcut id to its address, kept current by MainActivity so tiles can fetch icons. */
    @Volatile var siteUrls: Map<String, String> = emptyMap()
    private val icons = LruCache<String, Pair<ImageBitmap, Color>>(300)

    /** The app's own icon, and a dark color taken from it for tiles with no art. */
    suspend fun icon(pkg: String): Pair<ImageBitmap, Color>? {
        icons.get(pkg)?.let { return it }
        return withContext(Dispatchers.IO) {
            AppRepository.KNOWN_ICONS[pkg]?.let { (res, color) ->
                val glyph = ContextCompat.getDrawable(context, res)?.toBitmap(192, 192, Bitmap.Config.ARGB_8888)
                if (glyph != null) return@withContext (glyph.asImageBitmap() to Color(color)).also { icons.put(pkg, it) }
            }
            val bmp = AppRepository.icon(context, pkg)?.toBitmap(192, 192, Bitmap.Config.ARGB_8888)
                ?: return@withContext null
            val tint = tileTint(bmp)
            (bmp.asImageBitmap() to tint).also { icons.put(pkg, it) }
        }
    }
}

val LocalImages = staticCompositionLocalOf<Images> { error("Images not provided") }

/** Packages set to "Use icon instead of art": every art surface shows their icon. */
val LocalIconOnly = compositionLocalOf<Set<String>> { emptySet() }

/**
 * Cover art for a package, or its icon on a tinted panel when MetaMetadata has nothing (or when
 * [iconOnly] asks for the icon view). Website shortcuts get a monogram of [label] instead.
 */
@Composable
fun ArtBox(
    pkg: String,
    kind: ArtKind,
    modifier: Modifier = Modifier,
    iconSize: Int = 72,
    iconOnly: Boolean = false,
    label: String? = null,
) {
    if (WebLinks.isWeb(pkg)) {
        WebArt(pkg, label, modifier, iconSize)
        return
    }
    val images = LocalImages.current
    val skipArt = iconOnly || pkg in LocalIconOnly.current
    val art by produceState<ImageBitmap?>(null, pkg, kind, skipArt) {
        value = if (skipArt) null
        else (images.art.load(pkg, kind) ?: if (kind == ArtKind.HERO) images.art.load(pkg, ArtKind.BANNER) else null)
            ?.asImageBitmap()
    }
    val iconLoad by produceState<IconLoad?>(null, pkg) { value = IconLoad(images.icon(pkg)) }
    val icon = iconLoad?.icon
    val noIcon = iconLoad != null && icon == null // the app declares none: show its first letter

    Box(modifier.background(HangarColors.SurfaceHigh), contentAlignment = Alignment.Center) {
        Crossfade(targetState = art, animationSpec = tween(250), label = "art") { bmp ->
            if (bmp != null) {
                Image(bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                val tint = icon?.second ?: if (noIcon) hueOf(pkg) else HangarColors.SurfaceHigh
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.linearGradient(listOf(tint, tint.copy(alpha = 0.55f).compositeOver(HangarColors.Ink)))
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        icon != null -> Image(icon.first, contentDescription = null, Modifier.size(iconSize.dp))
                        noIcon && label != null && iconSize > 0 -> Monogram(label, iconSize)
                    }
                }
            }
        }
    }
}

/**
 * A website tile: the site's own icon on a color taken from it, or until (and unless) there is one,
 * its first letter on a color picked from its id, so each site keeps its color.
 */
@Composable
private fun WebArt(id: String, label: String?, modifier: Modifier, iconSize: Int) {
    val images = LocalImages.current
    val url = images.siteUrls[id]
    val icon by produceState<Pair<ImageBitmap, Color>?>(null, id, url) {
        val bmp = url?.let { images.sites.load(id, it) } ?: return@produceState
        value = bmp.asImageBitmap() to tileTint(bmp)
    }
    val base = icon?.second ?: hueOf(id)
    Box(
        modifier.background(Brush.linearGradient(listOf(base, base.copy(alpha = 0.5f).compositeOver(HangarColors.Ink)))),
        contentAlignment = Alignment.Center,
    ) {
        if (iconSize <= 0) return@Box
        Crossfade(targetState = icon?.first, animationSpec = tween(250), label = "site") { bmp ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (bmp != null) {
                    // Site icons are drawn for phone home screens: round the corners like one.
                    Image(
                        bmp, contentDescription = null, contentScale = ContentScale.Fit,
                        modifier = Modifier.size((iconSize * 1.1f).dp).clip(RoundedCornerShape((iconSize * 0.22f).dp)),
                    )
                } else if (label != null) {
                    Monogram(label, iconSize)
                }
            }
        }
    }
}

/**
 * The background color for a tile showing [bmp]: a color from the icon, held dark enough that a
 * mostly white icon (the Store's bag) doesn't sit on a pale gray tile among dark ones.
 */
private fun tileTint(bmp: Bitmap): Color {
    val p = Palette.from(bmp).generate()
    val swatch = p.darkVibrantSwatch ?: p.vibrantSwatch ?: p.darkMutedSwatch ?: p.mutedSwatch ?: p.dominantSwatch
        ?: return HangarColors.SurfaceHigh
    val hsl = swatch.hsl.copyOf()
    hsl[1] = hsl[1].coerceAtMost(MAX_TILE_SATURATION) // a lime or orange icon stays rich, not neon
    hsl[2] = hsl[2].coerceAtMost(MAX_TILE_LIGHTNESS)
    return Color(ColorUtils.HSLToColor(hsl))
}

private const val MAX_TILE_LIGHTNESS = 0.26f
private const val MAX_TILE_SATURATION = 0.65f

/** An icon lookup that has finished; [icon] is null when the app declares none. */
private class IconLoad(val icon: Pair<ImageBitmap, Color>?)

/** A color picked from [id], so a tile with no icon keeps the same color every time. */
private fun hueOf(id: String): Color =
    Color.hsl(((id.hashCode().toLong() and 0xffffffffL) % 360).toFloat(), 0.45f, 0.32f)

@Composable
private fun Monogram(label: String, iconSize: Int) {
    Text(
        label.trim().take(1).uppercase(),
        style = MaterialTheme.typography.displaySmall.copy(fontSize = (iconSize * 0.75f).sp),
        color = HangarColors.Text.copy(alpha = 0.92f),
    )
}

private fun Color.compositeOver(bg: Color): Color {
    val a = alpha
    return Color(red * a + bg.red * (1 - a), green * a + bg.green * (1 - a), blue * a + bg.blue * (1 - a), 1f)
}

/** The blurred art behind everything. It follows whatever the controller is pointing at. */
@Composable
fun Backdrop(pkg: String?) {
    Box(Modifier.fillMaxSize().background(HangarColors.Ink)) {
        Crossfade(targetState = pkg, animationSpec = tween(600), label = "backdrop") { p ->
            if (p != null) {
                ArtBox(p, ArtKind.HERO, Modifier.fillMaxSize().graphicsLayer { alpha = 0.42f }.blur(48.dp), iconSize = 0)
            }
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to HangarColors.Ink.copy(alpha = 0.35f),
                    0.45f to HangarColors.Ink.copy(alpha = 0.82f),
                    1f to HangarColors.Ink,
                )
            )
        )
    }
}

/** Hover lift shared by every clickable piece of art: a little scale and an accent edge. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.liftable(
    shape: RoundedCornerShape,
    onHover: (Boolean) -> Unit,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    scaleTo: Float = 1.045f,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    LaunchedEffect(hovered) { onHover(hovered) }
    val scale by animateFloatAsState(if (hovered) scaleTo else 1f, tween(160), label = "lift")
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clip(shape)
        .border(2.dp, if (hovered) HangarColors.Accent else Color.Transparent, shape)
        .hoverable(interaction)
        .combinedClickable(
            interactionSource = interaction,
            indication = ripple(),
            onClick = onClick,
            onLongClick = onLongClick,
        )
}

@Composable
fun AppCard(
    app: LaunchableApp,
    label: String,
    favorite: Boolean,
    onHover: (Boolean) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    style: TileStyle = TileStyle.BANNER,
    iconSize: Int = 72,
) {
    val shape = RoundedCornerShape(16.dp)
    val icons = style == TileStyle.ICON
    Column {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(if (icons) 1f else 16f / 9f)
                .liftable(shape, onHover, onClick, onLongClick)
        ) {
            ArtBox(app.packageName, ArtKind.BANNER, Modifier.fillMaxSize(), iconSize = iconSize, iconOnly = icons, label = label)
            if (favorite) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(8.dp).size(26.dp)
                        .clip(RoundedCornerShape(50)).background(HangarColors.Ink.copy(alpha = 0.6f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Star, contentDescription = "Favorite", tint = HangarColors.Accent, modifier = Modifier.size(16.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 2.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!icons) {
                Spacer(Modifier.width(6.dp))
                KindTag(app.kind)
            }
        }
    }
}

@Composable
fun KindTag(kind: AppKind) {
    Text(
        when (kind) { AppKind.VR -> "VR"; AppKind.PANEL -> "2D"; AppKind.WEB -> "WEB" },
        style = MaterialTheme.typography.labelMedium,
        color = if (kind == AppKind.VR) HangarColors.Accent else HangarColors.Muted,
        modifier = Modifier
            .border(1.dp, if (kind == AppKind.VR) HangarColors.Accent.copy(alpha = 0.5f) else HangarColors.Line, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/** "Jump back in": the last thing you played, big, with the next few beside it. */
@Composable
fun HeroCard(
    state: UiState,
    onHover: (String?) -> Unit,
    onLaunch: (LaunchableApp) -> Unit,
    onLongClick: (LaunchableApp) -> Unit,
) {
    val recent = state.recent
    val top = recent.firstOrNull() ?: return
    val shape = RoundedCornerShape(24.dp)
    Row(Modifier.fillMaxWidth().height(208.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(
            Modifier.weight(1f).fillMaxHeight()
                .liftable(shape, { if (it) onHover(top.packageName) }, { onLaunch(top) }, { onLongClick(top) }, scaleTo = 1.015f)
        ) {
            ArtBox(top.packageName, ArtKind.HERO, Modifier.fillMaxSize(), iconSize = 96, label = state.labelOf(top))
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(
                        0f to HangarColors.Ink.copy(alpha = 0.92f),
                        0.55f to HangarColors.Ink.copy(alpha = 0.35f),
                        1f to Color.Transparent,
                    )
                )
            )
            Column(Modifier.align(Alignment.CenterStart).padding(horizontal = 28.dp).fillMaxWidth(0.6f)) {
                Text("Jump back in", style = MaterialTheme.typography.labelLarge, color = HangarColors.Accent)
                Spacer(Modifier.height(6.dp))
                Text(
                    state.labelOf(top),
                    style = MaterialTheme.typography.displaySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(HangarColors.Accent)
                            .padding(start = 14.dp, end = 18.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = HangarColors.OnAccent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (top.kind == AppKind.WEB) "Open" else "Play", style = MaterialTheme.typography.labelLarge, color = HangarColors.OnAccent)
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(
                        playedAgo(state.lastPlayed[top.packageName] ?: 0),
                        style = MaterialTheme.typography.bodyMedium,
                        color = HangarColors.Muted,
                    )
                }
            }
        }
        val next = recent.drop(1).take(3)
        if (next.isNotEmpty()) {
            Column(Modifier.width(196.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                next.forEach { app ->
                    Box(
                        Modifier.weight(1f).fillMaxWidth()
                            .liftable(RoundedCornerShape(14.dp), { if (it) onHover(app.packageName) }, { onLaunch(app) }, { onLongClick(app) })
                    ) {
                        ArtBox(app.packageName, ArtKind.BANNER, Modifier.fillMaxSize(), iconSize = 32, label = state.labelOf(app))
                        ScrimLabel(state.labelOf(app))
                    }
                }
            }
        }
    }
}

private fun playedAgo(time: Long): String {
    val now = System.currentTimeMillis()
    if (now - time < DateUtils.MINUTE_IN_MILLIS) return "Played just now"
    val span = DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS).toString()
    return "Played " + span.replaceFirstChar { it.lowercase() } // "Played yesterday", not "Played Yesterday"
}

@Composable
private fun BoxScope.ScrimLabel(text: String) {
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(0.45f to Color.Transparent, 1f to HangarColors.Ink.copy(alpha = 0.85f))
        )
    )
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 10.dp, vertical = 6.dp),
    )
}
