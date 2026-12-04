package com.yiqiu.subjectivequiz.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yiqiu.subjectivequiz.model.QuestionImage
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KnowledgeImagesEditor(images: List<QuestionImage>, onImages: (List<QuestionImage>) -> Unit, onImage: (String) -> Unit) {
    var queue by rememberSaveable(stateSaver = UriListSaver) { mutableStateOf<List<Uri>>(emptyList()) }
    var replace by rememberSaveable { mutableStateOf<Int?>(null) }
    var cameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    fun enqueue(uris: List<Uri>) { replace = null; queue = uris.take((20 - images.size).coerceAtLeast(0)) }
    fun update(list: List<QuestionImage>) { onImages(list.mapIndexed { i, image -> image.copy(order = i) }) }
    fun advance() { cameraPath?.let { File(it).delete() }; cameraPath = null; queue = queue.drop(1); replace = null }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { enqueue(it) }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { enqueue(it) }
    val camera = rememberCameraCapture { uri, path -> cameraPath = path; enqueue(listOf(uri)) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${images.size}/20 张图片")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppButton(enabled = images.size < 20, onClick = { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("从相册选择") }
            AppOutlinedButton(enabled = images.size < 20, onClick = { files.launch(arrayOf("image/*")) }) { Text("从文件选择") }
            AppOutlinedButton(enabled = images.size < 20, onClick = { camera() }) { Text("拍照") }
        }
        EditableImageList(images, onMove = { a, b -> update(images.toMutableList().apply { add(b, removeAt(a)) }) },
            onRemove = { i -> update(images.filterIndexed { index, _ -> index != i }) },
            onReprocess = { i -> replace = i; queue = listOf(Uri.fromFile(File(images[i].originalPath ?: images[i].localPath))) }, onView = onImage)
    }
    queue.firstOrNull()?.let { uri ->
        Dialog(onDismissRequest = { advance() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            ScanWindowEffect()
            ScanScreen(uri, retainOriginal=replace==null || replace?.let{images.getOrNull(it)?.originalPath}!=null, originalPath=replace?.let {images.getOrNull(it)?.originalPath},recipe=replace?.let {images.getOrNull(it)?.editRecipe}, onCancel = { advance() }, onComplete = { image ->
                val at = replace
                update(if (at != null && at in images.indices) images.toMutableList().apply { set(at, image) } else images + image)
                advance()
            })
        }
    }
}
