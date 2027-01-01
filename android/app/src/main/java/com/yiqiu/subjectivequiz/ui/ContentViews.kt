@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.yiqiu.subjectivequiz.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.model.QuestionContent
import com.yiqiu.subjectivequiz.model.QuestionImage
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Bounded in-memory cache so scrolling images or revisiting tabs renders synchronously on frame 0. */
private object SampledBitmapCache {
    private val maxKb = (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt().coerceIn(8 * 1024, 32 * 1024)
    private val cache = object : LruCache<String, Bitmap>(maxKb) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    fun keyFor(path: String, maxSide: Int): String {
        val stamp = runCatching { java.io.File(path).let { if (it.isFile) "${it.lastModified()}:${it.length()}" else "missing" } }.getOrDefault("err")
        return "$path@$maxSide@$stamp"
    }

    fun get(key: String): Bitmap? = synchronized(cache) {
        cache.get(key)?.takeUnless { it.isRecycled }
    }

    fun put(key: String, bitmap: Bitmap) {
        if (!bitmap.isRecycled) synchronized(cache) { cache.put(key, bitmap) }
    }
}

/** Decodes a local image with downsampling so a full-resolution scan never blows up the heap. */
@Composable
fun rememberLocalImage(path: String, maxSide: Int): Bitmap? =
    rememberLocalImageState(path, maxSide).bitmap

private data class LocalImageState(val bitmap: Bitmap? = null, val loading: Boolean = true)

@Composable
private fun rememberLocalImageState(path: String, maxSide: Int): LocalImageState = key(path, maxSide) {
    val cacheKey = remember(path, maxSide) { SampledBitmapCache.keyFor(path, maxSide) }
    val cached = remember(cacheKey) { SampledBitmapCache.get(cacheKey) }
    produceState(
        initialValue = if (cached != null) LocalImageState(cached, loading = false) else LocalImageState(),
        cacheKey
    ) {
        val hit = SampledBitmapCache.get(cacheKey)
        if (hit != null) {
            value = LocalImageState(hit, loading = false)
        } else {
            val decoded = withContext(Dispatchers.IO) {
                decodeSampled(path, maxSide)?.also { SampledBitmapCache.put(cacheKey, it) }
            }
            value = LocalImageState(decoded, loading = false)
        }
    }.value
}

fun decodeSampled(path: String, maxSide: Int): Bitmap? {
    if (maxSide <= 0) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
    return runCatching {
        val decoded=BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val orientation=runCatching {android.media.ExifInterface(path).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION,1)}.getOrDefault(1)
        val matrix=android.graphics.Matrix();when(orientation){2->matrix.setScale(-1f,1f);3->matrix.setRotate(180f);4->matrix.setScale(1f,-1f);5->{matrix.setRotate(90f);matrix.postScale(-1f,1f)};6->matrix.setRotate(90f);7->{matrix.setRotate(270f);matrix.postScale(-1f,1f)};8->matrix.setRotate(270f)}
        if(matrix.isIdentity)decoded else Bitmap.createBitmap(decoded,0,0,decoded.width,decoded.height,matrix,true).also {if(it!==decoded)decoded.recycle()}
    }.getOrNull()
}

/** A bounded preview measures the complete content and scrolls to its end. */
@Composable
internal fun QuestionPreviewView(content: QuestionContent, onImage: (String) -> Unit) {
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(scroll).testTag("question-preview-scroll")) {
            QuestionContentView(content, onImageClick = onImage)
        }
        if (scroll.maxValue > 0) Text("上下滑动查看题面", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun QuestionContentView(
    content: QuestionContent,
    modifier: Modifier = Modifier,
    onImageClick: ((String) -> Unit)? = null,
    showCopy: Boolean = true
) {
    when (content) {
        is QuestionContent.Blocks -> Column(modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            content.blocks.forEach {b->key(b.id){if(b.kind==NoteBlockKind.MARKDOWN)MarkdownContent(b.text, showCopy = showCopy) else QuestionContentView(QuestionContent.Images(b.images),onImageClick=onImageClick, showCopy = showCopy)}}
        }
        is QuestionContent.Markdown -> Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            content.blocks.forEachIndexed { index, block -> key(block.id) {
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
                MarkdownContent(block.text, Modifier.fillMaxWidth(), showCopy = showCopy)
            } }
        }
        is QuestionContent.Images -> Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val sorted = content.images.sortedBy { it.order }
            SideEffect { ImageSources.rememberGallery(sorted) }
            sorted.forEachIndexed { index, image ->
                val state = rememberLocalImageState(image.localPath, 1600)
                val bitmap = state.bitmap
                val cardShape = RoundedCornerShape(16.dp)
                if (bitmap != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(cardShape)
                            .clickable(enabled = onImageClick != null) {
                                ImageSources.rememberGallery(sorted)
                                onImageClick?.invoke(image.localPath)
                            },
                        shape = cardShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(.85.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .48f))
                    ) {
                        Box(Modifier.fillMaxWidth()) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "图片 ${index + 1}",
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (onImageClick != null) {
                                Surface(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(10.dp),
                                    shape = AppButtonStyle.pillShape,
                                    color = Color(0xFF101318).copy(alpha = .66f),
                                    border = BorderStroke(.7.dp, Color.White.copy(alpha = .24f))
                                ) {
                                    Row(
                                        Modifier.padding(
                                            horizontal = if (sorted.size > 1) 9.dp else 7.dp,
                                            vertical = 4.dp
                                        ),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.ZoomIn,
                                            contentDescription = null,
                                            modifier = Modifier.size(13.dp),
                                            tint = Color.White
                                        )
                                        if (sorted.size > 1) {
                                            Text(
                                                "${index + 1} / ${sorted.size}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (state.loading) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().height(132.dp),
                        shape = cardShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .38f))
                    ) {
                        Row(
                            Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("正在加载图片…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = cardShape,
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = .38f),
                        border = BorderStroke(.8.dp, MaterialTheme.colorScheme.error.copy(alpha = .35f))
                    ) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.BrokenImage, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                            Text("图片无法读取", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EditableImageList(
    images: List<QuestionImage>,
    onMove: (Int, Int) -> Unit,
    onRemove: (Int) -> Unit,
    onReprocess: (Int) -> Unit,
    onView: (String) -> Unit
) {
    SideEffect { ImageSources.rememberGallery(images) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        images.forEachIndexed { index, image ->
            AppCard {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val bitmap = rememberLocalImage(image.localPath, 320)
                        val thumbShape = RoundedCornerShape(12.dp)
                        Surface(
                            modifier = Modifier
                                .size(74.dp)
                                .clip(thumbShape)
                                .clickable {
                                    ImageSources.rememberGallery(images)
                                    onView(image.localPath)
                                },
                            shape = thumbShape,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
                        ) {
                            Box(Modifier.fillMaxSize()) {
                                if (bitmap != null) {
                                    Image(
                                        bitmap.asImageBitmap(),
                                        "查看图片 ${index + 1}",
                                        Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    Icon(
                                        Icons.Default.BrokenImage,
                                        null,
                                        Modifier.align(Alignment.Center).size(22.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Box(
                                    Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(4.dp)
                                        .background(Color(0xFF101318).copy(alpha = .62f), RoundedCornerShape(50))
                                        .padding(3.dp)
                                ) {
                                    Icon(Icons.Default.ZoomIn, null, Modifier.size(11.dp), tint = Color.White)
                                }
                            }
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("图片 ${index + 1}", maxLines = 1, style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Surface(
                                    shape = AppButtonStyle.pillShape,
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = .72f)
                                ) {
                                    Text(
                                        image.scanFilter.label,
                                        Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                                val demoireMode = remember(image.editRecipe) {
                                    image.editRecipe?.let { raw ->
                                        runCatching { DemoireMode.fromNameOrDefault(org.json.JSONObject(raw).optString("demoire")) }.getOrDefault(DemoireMode.OFF)
                                    } ?: DemoireMode.OFF
                                }
                                if (demoireMode != DemoireMode.OFF) {
                                    val teal = LocalAppAccents.current.teal
                                    Surface(
                                        shape = AppButtonStyle.pillShape,
                                        color = teal.copy(alpha = .14f),
                                        border = BorderStroke(.65.dp, teal.copy(alpha = .34f))
                                    ) {
                                        Text(
                                            if (demoireMode == DemoireMode.STRONG) "去摩尔纹·强力" else "去摩尔纹",
                                            Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = teal
                                        )
                                    }
                                }
                                val w = image.width ?: 0
                                val h = image.height ?: 0
                                if (w > 0 && h > 0) {
                                    Text(
                                        "${w}×${h}",
                                        modifier = Modifier.align(Alignment.CenterVertically),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        AppTextButton(onClick = { onReprocess(index) }) { Text("重新处理") }
                        IconButton(onClick = { if(index>0) onMove(index,index-1) }, enabled=index>0) { Icon(Icons.Default.KeyboardArrowUp,"上移") }
                        IconButton(onClick = { if(index<images.lastIndex) onMove(index,index+1) }, enabled=index<images.lastIndex) { Icon(Icons.Default.KeyboardArrowDown,"下移") }
                        IconButton(onClick = { onRemove(index) }) { Icon(Icons.Default.Close,"删除") }
                    }
                }
            }
        }
    }
}
