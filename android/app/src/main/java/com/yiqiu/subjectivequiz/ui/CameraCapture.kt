package com.yiqiu.subjectivequiz.ui

import android.net.Uri
import android.content.Context
import android.content.Intent
import android.content.ClipData
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

internal class RetainedTakePicture:ActivityResultContracts.TakePicture() {
    override fun createIntent(context:Context,input:Uri):Intent=super.createIntent(context,input).apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        clipData=ClipData.newRawUri("photo",input)
    }
}

/** Captures directly to app-private cache, never to MediaStore. */
@Composable
fun rememberCameraCapture(onCaptured: (Uri, String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val latestCallback by rememberUpdatedState(onCaptured)
    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(remember {RetainedTakePicture()}) { saved ->
        val path = pendingPath
        pendingPath = null
        if (path != null) {
            val file = File(path)
            if (saved && file.isFile && file.length() > 0) {
                latestCallback(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file), path)
            } else {file.delete();if(saved)Toast.makeText(context,"照片没有成功写入，请重新拍摄",Toast.LENGTH_LONG).show()}
        }
    }
    return {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "${UUID.randomUUID()}.jpg")
        pendingPath = file.absolutePath
        runCatching {launcher.launch(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file))}.onFailure {pendingPath=null;file.delete();Toast.makeText(context,"无法打开相机：${it.message}",Toast.LENGTH_LONG).show()}
    }
}
