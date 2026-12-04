package com.fgo.bond.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.fgo.bond.core.model.CraftEssenceData
import com.fgo.bond.core.model.HostConfig
import com.fgo.bond.core.model.ServantData

object AssetUrlResolver {
    fun resolveUrls(rawUrl: String?, hosts: HostConfig): List<String> {
        if (rawUrl.isNullOrBlank()) return emptyList()
        val trimmed = rawUrl.trim()
        val primary = hosts.atlasAssetPrimary.trimEnd('/')
        val fallback = hosts.atlasAssetFallback.trimEnd('/')
        val relative = when {
            trimmed.startsWith("https://static.atlasacademy.io/") -> trimmed.removePrefix("https://static.atlasacademy.io")
            trimmed.startsWith("https://static.atlas.chaldea.center/") -> trimmed.removePrefix("https://static.atlas.chaldea.center")
            trimmed.startsWith("/") -> trimmed
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> return listOf(trimmed)
            else -> "/$trimmed"
        }
        return listOf("$primary$relative", "$fallback$relative").distinct()
    }
}

fun rarityColor(rarity: Int): Color = when {
    rarity >= 5 -> Color(0xFFDAA520)
    rarity == 4 -> Color(0xFFB8860B)
    rarity == 3 -> Color(0xFF90A4AE)
    rarity == 2 -> Color(0xFFA1887F)
    rarity == 1 -> Color(0xFF8D6E63)
    else -> Color(0xFF546E7A)
}

fun classShortName(classId: Int): String = when (classId) {
    1 -> "剑"
    2 -> "弓"
    3 -> "枪"
    4 -> "骑"
    5 -> "术"
    6 -> "杀"
    7 -> "狂"
    8 -> "盾"
    9 -> "尺"
    10 -> "丑"
    11 -> "仇"
    23 -> "月"
    25 -> "降"
    28 -> "伪"
    29, 33, 34 -> "兽"
    else -> "Ex"
}

@Composable
fun ServantFaceIcon(
    servant: ServantData?,
    hosts: HostConfig,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    badgeText: String? = null,
    isGrand: Boolean = false,
    isSupport: Boolean = false
) {
    val urls = remember(servant?.faceUrl, hosts) { AssetUrlResolver.resolveUrls(servant?.faceUrl, hosts) }
    val borderColor = when {
        isGrand -> Color(0xFFFFB300)
        isSupport -> Color(0xFF26A69A)
        servant != null -> rarityColor(servant.rarity)
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(6.dp))
            .border(if (isGrand) 2.dp else 1.dp, borderColor, RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (servant == null) {
            Text(
                text = if (isSupport) "助战" else "+",
                style = MaterialTheme.typography.labelMedium,
                color = if (isSupport) Color(0xFF00897B) else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold
            )
        } else {
            MirrorAwareImage(
                urls = urls,
                contentDescription = servant.nameCn.ifBlank { servant.name },
                modifier = Modifier.fillMaxSize(),
                fallback = {
                    PlaceholderTile(
                        title = servant.nameCn.ifBlank { servant.name },
                        subLabel = "${classShortName(servant.classId)} ★${servant.rarity}",
                        accent = rarityColor(servant.rarity)
                    )
                }
            )
        }
        if (!badgeText.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .background(Color(0xCC111318), RoundedCornerShape(bottomStart = 4.dp))
                    .padding(horizontal = 3.dp, vertical = 1.dp)
            ) {
                Text(
                    text = badgeText,
                    color = Color.White,
                    fontSize = 9.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        if (isGrand) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .background(Color(0xE6FF8F00), RoundedCornerShape(topEnd = 4.dp))
                    .padding(horizontal = 3.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "冠",
                    color = Color.White,
                    fontSize = 9.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun CraftEssenceFaceIcon(
    ce: CraftEssenceData?,
    hosts: HostConfig,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    limitBreak: Boolean = true,
    emptyLabel: String = "礼装"
) {
    val urls = remember(ce?.faceUrl, hosts) { AssetUrlResolver.resolveUrls(ce?.faceUrl, hosts) }
    val borderColor = if (ce != null) rarityColor(ce.rarity) else MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(5.dp))
            .border(1.dp, borderColor, RoundedCornerShape(5.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (ce == null) {
            Text(
                text = emptyLabel,
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        } else {
            MirrorAwareImage(
                urls = urls,
                contentDescription = ce.nameCn.ifBlank { ce.name },
                modifier = Modifier.fillMaxSize(),
                fallback = {
                    PlaceholderTile(
                        title = ce.nameCn.ifBlank { ce.name },
                        subLabel = "★${ce.rarity} C${ce.cost}",
                        accent = rarityColor(ce.rarity)
                    )
                }
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .background(
                        color = if (limitBreak) Color(0xDD1976D2) else Color(0xCC616161),
                        shape = RoundedCornerShape(topStart = 4.dp)
                    )
                    .padding(horizontal = 2.dp, vertical = 0.5.dp)
            ) {
                Text(
                    text = if (limitBreak) "满" else "普",
                    color = Color.White,
                    fontSize = 8.sp,
                    lineHeight = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun MirrorAwareImage(
    urls: List<String>,
    contentDescription: String,
    modifier: Modifier,
    fallback: @Composable () -> Unit
) {
    if (urls.isEmpty()) {
        fallback()
        return
    }
    var index by remember(urls) { mutableIntStateOf(0) }
    val currentUrl = urls.getOrNull(index)
    if (currentUrl == null) {
        fallback()
        return
    }
    val context = LocalContext.current
    val request = remember(currentUrl) {
        ImageRequest.Builder(context)
            .data(currentUrl)
            .diskCachePolicy(CachePolicy.ENABLED)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .crossfade(false)
            .build()
    }
    SubcomposeAsyncImage(
        model = request,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = ContentScale.Crop,
        loading = { fallback() },
        error = {
            LaunchedEffect(currentUrl) {
                if (index + 1 < urls.size) index += 1
            }
            fallback()
        }
    )
}

@Composable
private fun PlaceholderTile(title: String, subLabel: String, accent: Color) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(accent.copy(alpha = 0.25f), accent.copy(alpha = 0.48f))
                )
            )
            .padding(2.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(
                text = subLabel,
                fontSize = 8.sp,
                lineHeight = 9.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                text = title,
                fontSize = 8.sp,
                lineHeight = 9.sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}
