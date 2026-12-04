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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.fgo.bond.app.ui.theme.ChaldeaGold
import com.fgo.bond.app.ui.theme.ChaldeaTealPrimary
import com.fgo.bond.core.model.CraftEssenceData
import com.fgo.bond.core.model.HostConfig
import com.fgo.bond.core.model.ServantData

object AssetUrlResolver {
    const val EMPTY_SVT_PATH = "/JP/Faces/f_1000000.png"
    const val EMPTY_CE_PATH = "/file/aa-fgo-extract-jp/Battle/BattleResult/PartyOrganizationAtlas/formation_blank_02.png"
    const val SUPPORT_HANDSHAKE_PATH = "/JP/Items/12.png"
    const val TEAPOT_ITEM_PATH = "/JP/Items/94065901.png"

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

    fun borderedUrls(rawUrl: String?, hosts: HostConfig): List<String> {
        if (rawUrl.isNullOrBlank()) return emptyList()
        val bordered = makeBordered(rawUrl)
        val primaryList = resolveUrls(bordered, hosts)
        val unborderedList = resolveUrls(rawUrl, hosts)
        return (primaryList + unborderedList).distinct()
    }

    fun equipFaceUrls(ce: CraftEssenceData?, hosts: HostConfig): List<String> {
        if (ce == null) return resolveUrls(EMPTY_CE_PATH, hosts)
        val raw = ce.faceUrl
        val equip = if (!raw.isNullOrBlank()) {
            raw.replace("_bordered.png", ".png").replace("/Faces/", "/EquipFaces/")
        } else {
            "/JP/EquipFaces/f_${ce.id}0.png"
        }
        return (resolveUrls(equip, hosts) + resolveUrls(raw, hosts)).distinct()
    }

    fun classIconUrls(classId: Int, rarityTier: Int = 3, hosts: HostConfig): List<String> {
        val iconId = when (classId) {
            0 -> 1001 // All
            1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 23, 25, 28 -> classId
            29, 33, 34 -> 33 // Beast
            else -> 12
        }
        val tier = when (iconId) {
            1001 -> 3
            else -> rarityTier.coerceIn(0, 3)
        }
        return resolveUrls("/JP/ClassIcons/class${tier}_${iconId}.png", hosts)
    }

    fun makeBordered(url: String): String {
        if (url.contains("_bordered.png")) return url
        return if (url.endsWith(".png")) url.removeSuffix(".png") + "_bordered.png" else url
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

/**
 * Chaldea-faithful official `_bordered.png` Servant card (aspect ratio 132:144).
 * Displays empty Chaldea diamond crest (`f_1000000.png`) when [servant] is null.
 */
@Composable
fun ServantBorderedCard(
    servant: ServantData?,
    hosts: HostConfig,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    overlayText: String? = null,
    isGrand: Boolean = false,
    isSupport: Boolean = false
) {
    val urls = remember(servant?.faceUrl, hosts) {
        if (servant != null) AssetUrlResolver.borderedUrls(servant.faceUrl, hosts)
        else AssetUrlResolver.resolveUrls(AssetUrlResolver.EMPTY_SVT_PATH, hosts)
    }
    val supportIconUrls = remember(hosts) {
        AssetUrlResolver.resolveUrls(AssetUrlResolver.SUPPORT_HANDSHAKE_PATH, hosts)
    }
    val grandClassUrls = remember(servant?.classId, hosts) {
        servant?.let { AssetUrlResolver.classIconUrls(it.classId, 3, hosts) }.orEmpty()
    }

    Box(
        modifier = modifier
            .aspectRatio(132f / 144f)
            .clip(RoundedCornerShape(4.dp))
    ) {
        MirrorAwareImage(
            urls = urls,
            contentDescription = servant?.let { it.nameCn.ifBlank { it.name } } ?: "从者",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.FillBounds,
            fallback = {
                if (servant == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF5D5F5E)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isSupport) "助战" else "+",
                            color = Color(0xFFD0D4D2),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    PlaceholderTile(
                        title = servant.nameCn.ifBlank { servant.name },
                        subLabel = "${classShortName(servant.classId)} ★${servant.rarity}",
                        accent = rarityColor(servant.rarity)
                    )
                }
            }
        )

        // Official green handshake badge in top-right for Support slots
        if (isSupport) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(22.dp)
            ) {
                MirrorAwareImage(
                    urls = supportIconUrls,
                    contentDescription = "助战",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                    fallback = {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(ChaldeaTealPrimary, RoundedCornerShape(4.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("助", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                )
            }
        }

        // Grand badge in bottom-left (crisp gold pill)
        if (isGrand) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .background(Color(0xE8D48800), RoundedCornerShape(topEnd = 4.dp))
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

        // Top-right dark badge (e.g. "+2", "前排", "绊14")
        if (!badgeText.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(if (isSupport) Alignment.TopStart else Alignment.TopEnd)
                    .background(Color(0xD61A1E1D), RoundedCornerShape(bottomStart = 4.dp, bottomEnd = 2.dp))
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

        // Chaldea-style crisp white outlined text overlay at bottom-left
        if (!overlayText.isNullOrBlank()) {
            Text(
                text = overlayText,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 2.dp, end = 2.dp, bottom = 10.dp),
                style = TextStyle(
                    color = Color.White,
                    fontSize = 9.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.Bold,
                    shadow = Shadow(
                        color = Color.Black,
                        offset = Offset(0.8f, 0.8f),
                        blurRadius = 2.5f
                    )
                ),
                maxLines = 3,
                overflow = TextOverflow.Clip
            )
        }
    }
}

/**
 * Chaldea-faithful wide Craft Essence strip (`EquipFaces`, aspect ratio 150:68) used in Team rows.
 */
@Composable
fun CraftEssenceStripIcon(
    ce: CraftEssenceData?,
    hosts: HostConfig,
    modifier: Modifier = Modifier,
    limitBreak: Boolean = true,
    showEmptyIcon: Boolean = true
) {
    val urls = remember(ce?.id, ce?.faceUrl, hosts) {
        AssetUrlResolver.equipFaceUrls(ce, hosts)
    }
    Box(
        modifier = modifier
            .aspectRatio(150f / 68f)
            .clip(RoundedCornerShape(3.dp))
    ) {
        if (ce == null && !showEmptyIcon) {
            Box(modifier = Modifier.fillMaxSize().background(Color(0xFF5D5F5E)))
        } else {
            MirrorAwareImage(
                urls = urls,
                contentDescription = ce?.let { it.nameCn.ifBlank { it.name } } ?: "礼装",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds,
                fallback = {
                    if (ce == null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF6B6E6D)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("◇", color = Color(0xFFB5BAB8), fontSize = 11.sp)
                        }
                    } else {
                        PlaceholderTile(
                            title = ce.nameCn.ifBlank { ce.name },
                            subLabel = "★${ce.rarity}",
                            accent = rarityColor(ce.rarity)
                        )
                    }
                }
            )
            if (ce != null && limitBreak) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .background(Color(0xD92C6860), RoundedCornerShape(topStart = 3.dp))
                        .padding(horizontal = 2.dp, vertical = 0.5.dp)
                ) {
                    Text(
                        text = "满",
                        color = Color.White,
                        fontSize = 7.5.sp,
                        lineHeight = 8.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/**
 * Chaldea-faithful official `_bordered.png` Craft Essence card (aspect ratio 132:144).
 */
@Composable
fun CraftEssenceBorderedCard(
    ce: CraftEssenceData?,
    hosts: HostConfig,
    modifier: Modifier = Modifier,
    limitBreak: Boolean = true,
    badgeText: String? = null
) {
    val urls = remember(ce?.id, ce?.faceUrl, hosts) {
        if (ce != null) AssetUrlResolver.borderedUrls(ce.faceUrl, hosts)
        else AssetUrlResolver.resolveUrls(AssetUrlResolver.EMPTY_CE_PATH, hosts)
    }
    Box(
        modifier = modifier
            .aspectRatio(132f / 144f)
            .clip(RoundedCornerShape(4.dp))
    ) {
        MirrorAwareImage(
            urls = urls,
            contentDescription = ce?.let { it.nameCn.ifBlank { it.name } } ?: "概念礼装",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.FillBounds,
            fallback = {
                if (ce == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF6B6E6D)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("礼装", color = Color(0xFFD0D4D2), fontSize = 10.sp)
                    }
                } else {
                    PlaceholderTile(
                        title = ce.nameCn.ifBlank { ce.name },
                        subLabel = "★${ce.rarity} C${ce.cost}",
                        accent = rarityColor(ce.rarity)
                    )
                }
            }
        )
        if (ce != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .background(
                        color = if (limitBreak) ChaldeaTealPrimary.copy(alpha = 0.90f) else Color(0xCC5A6260),
                        shape = RoundedCornerShape(topStart = 4.dp)
                    )
                    .padding(horizontal = 3.dp, vertical = 0.5.dp)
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
        if (!badgeText.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .background(Color(0xD61A1E1D), RoundedCornerShape(bottomStart = 4.dp))
                    .padding(horizontal = 3.dp, vertical = 1.dp)
            ) {
                Text(
                    text = badgeText,
                    color = Color.White,
                    fontSize = 8.5.sp,
                    lineHeight = 9.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

/**
 * Dedicated visual card for merged flat +5% bond CEs (User Requirement #4: "使用了5%加成的礼装只用显示5%加成").
 */
@Composable
fun FivePercentBondCeCard(
    modifier: Modifier = Modifier,
    count: Int = 1,
    compact: Boolean = false
) {
    val shape = RoundedCornerShape(5.dp)
    BoxWithConstraints(
        modifier = modifier
            .aspectRatio(if (compact) 150f / 68f else 132f / 144f)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF2C6860), Color(0xFF1E4C46))
                )
            )
            .border(1.2.dp, ChaldeaGold, shape),
        contentAlignment = Alignment.Center
    ) {
        val narrow = maxWidth <= 42.dp
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 2.dp)
        ) {
            if (narrow && !compact) {
                Text(
                    text = "5%",
                    color = Color.White,
                    fontSize = 11.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
                Text(
                    text = "加成",
                    color = Color(0xFFD1E8E2),
                    fontSize = 8.5.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            } else {
                Text(
                    text = "5%加成",
                    color = Color.White,
                    fontSize = if (compact) 8.5.sp else 10.5.sp,
                    lineHeight = if (compact) 10.sp else 12.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
                if (!compact) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "任意礼装",
                        color = Color(0xFFD1E8E2),
                        fontSize = 8.sp,
                        lineHeight = 9.5.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
            }
        }
        if (count > 1) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .background(ChaldeaGold, RoundedCornerShape(bottomStart = 4.dp))
                    .padding(horizontal = 3.dp, vertical = 0.5.dp)
            ) {
                Text(
                    text = "×$count",
                    color = Color(0xFF1A1C1B),
                    fontSize = 8.5.sp,
                    lineHeight = 9.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * Official FGO diamond Class icon (`ClassIcons/class3_*.png`).
 */
@Composable
fun ClassDiamondIcon(
    classId: Int,
    hosts: HostConfig,
    selected: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp
) {
    val urls = remember(classId, selected, hosts) {
        AssetUrlResolver.classIconUrls(classId, rarityTier = if (selected) 3 else 1, hosts)
    }
    Box(
        modifier = modifier
            .size(size)
            .alpha(if (selected) 1f else 0.72f),
        contentAlignment = Alignment.Center
    ) {
        MirrorAwareImage(
            urls = urls,
            contentDescription = if (classId == 0) "全部职阶" else classShortName(classId),
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
            fallback = {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (selected) ChaldeaTealPrimary else Color(0xFFB8C0BD)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (classId == 0) "全" else classShortName(classId),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        )
    }
}

/**
 * Official Starlight Teapot item icon (`JP/Items/94065901.png`).
 */
@Composable
fun TeapotItemIcon(
    hosts: HostConfig,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp
) {
    val urls = remember(hosts) { AssetUrlResolver.resolveUrls(AssetUrlResolver.TEAPOT_ITEM_PATH, hosts) }
    MirrorAwareImage(
        urls = urls,
        contentDescription = "占星茶壶",
        modifier = modifier.size(size).clip(RoundedCornerShape(4.dp)),
        contentScale = ContentScale.Fit,
        fallback = {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFFD8D4EA)),
                contentAlignment = Alignment.Center
            ) {
                Text("壶", fontSize = 12.sp, color = ChaldeaTealPrimary, fontWeight = FontWeight.Bold)
            }
        }
    )
}

// Backwards-compatible wrappers upgraded to official Chaldea `_bordered.png` frames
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
    ServantBorderedCard(
        servant = servant,
        hosts = hosts,
        modifier = modifier.width(size),
        badgeText = badgeText,
        isGrand = isGrand,
        isSupport = isSupport
    )
}

@Composable
fun CraftEssenceFaceIcon(
    ce: CraftEssenceData?,
    hosts: HostConfig,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    limitBreak: Boolean = true,
    emptyLabel: String = "礼装"
) {
    CraftEssenceBorderedCard(
        ce = ce,
        hosts = hosts,
        modifier = modifier.width(size),
        limitBreak = limitBreak
    )
}

@Composable
internal fun MirrorAwareImage(
    urls: List<String>,
    contentDescription: String,
    modifier: Modifier,
    contentScale: ContentScale = ContentScale.Crop,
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
        contentScale = contentScale,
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
                    colors = listOf(accent.copy(alpha = 0.22f), accent.copy(alpha = 0.45f))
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
