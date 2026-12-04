@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.yiqiu.subjectivequiz.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

/** Decodes a local image with downsampling so a full-resolution scan never blows up the heap. */
@Composable
fun rememberLocalImage(path: String, maxSide: Int): Bitmap? =
    rememberLocalImageState(path, maxSide).bitmap

private data class LocalImageState(val bitmap: Bitmap? = null, val loading: Boolean = true)

@Composable
private fun rememberLocalImageState(path: String, maxSide: Int): LocalImageState = key(path, maxSide) {
    produceState(LocalImageState(), path, maxSide) {
        value = LocalImageState(withContext(Dispatchers.IO) { decodeSampled(path, maxSide) }, loading = false)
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
fun QuestionContentView(content: QuestionContent, modifier: Modifier = Modifier, onImageClick: ((String) -> Unit)? = null) {
    when (content) {
        is QuestionContent.Blocks -> Column(modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            content.blocks.forEach {b->key(b.id){if(b.kind==NoteBlockKind.MARKDOWN)MarkdownContent(b.text) else QuestionContentView(QuestionContent.Images(b.images),onImageClick=onImageClick)}}
        }
        is QuestionContent.Markdown -> Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            content.blocks.forEachIndexed { index, block -> key(block.id) {
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
                MarkdownContent(block.text, Modifier.fillMaxWidth())
            } }
        }
        is QuestionContent.Images -> Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            content.images.sortedBy { it.order }.forEachIndexed { index, image ->
                val state = rememberLocalImageState(image.localPath, 1600)
                val bitmap = state.bitmap
                if (bitmap != null) Image(
                    bitmap = bitmap.asImageBitmap(), contentDescription = "图片 ${index + 1}",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(enabled = onImageClick != null) { ImageSources.remember(image);onImageClick?.invoke(image.localPath) }
                ) else if (state.loading) Text("正在加载图片…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else Text("图片无法读取", color = MaterialTheme.colorScheme.error)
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
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        images.forEachIndexed { index, image ->
            AppCard {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val bitmap = rememberLocalImage(image.localPath, 256)
                        if (bitmap != null) Image(bitmap.asImageBitmap(), "查看图片 ${index + 1}", Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)).clickable { ImageSources.remember(image);onView(image.localPath) }, contentScale = ContentScale.Crop)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text("图片 ${index + 1}", maxLines = 1, style = MaterialTheme.typography.titleSmall)
                            Text(image.scanFilter.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
