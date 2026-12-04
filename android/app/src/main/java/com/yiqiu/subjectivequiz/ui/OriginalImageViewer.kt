package com.yiqiu.subjectivequiz.ui

import android.content.Context
import android.graphics.*
import android.view.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yiqiu.subjectivequiz.model.QuestionImage
import com.yiqiu.subjectivequiz.state.*
import org.json.*
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.*

internal object ImageSources {
    private val images=object:LinkedHashMap<String,QuestionImage>(64,.75f,true){override fun removeEldestEntry(e:MutableMap.MutableEntry<String,QuestionImage>?)=size>128}
    fun remember(image:QuestionImage){synchronized(images){images[image.localPath]=image}}
    fun find(context:Context,path:String):QuestionImage {
        synchronized(images){images[path]?.let{return it}}
        var found:QuestionImage?=null
        fun visit(value:Any?) {when(value){is JSONObject->{if(value.optString("localPath")==path) found=QuestionJsonCodec.parseImages(JSONArray().put(value)).firstOrNull();value.keys().forEach {visit(value.opt(it))}};is JSONArray->for(i in 0 until value.length())visit(value.opt(i))}}
        context.getSharedPreferences(StorageNames.PREFS,0).all.values.filterIsInstance<String>().forEach {raw->runCatching {if(raw.startsWith("{"))visit(JSONObject(raw)) else if(raw.startsWith("["))visit(JSONArray(raw))}}
        return found ?: QuestionImage(localPath=path)
    }
}
@Composable internal fun OriginalImageViewer(path:String,onClose:()->Unit) {
    val context=LocalContext.current;val info=remember(path){ImageSources.find(context,path)}
    var original by rememberSaveable(path){mutableStateOf(false)};var controls by rememberSaveable {mutableStateOf(true)}
    val shown=if(original)info.originalPath ?: path else path
    var ratio by rememberSaveable(shown){mutableFloatStateOf(1f)};var cx by rememberSaveable(shown){mutableFloatStateOf(.5f)};var cy by rememberSaveable(shown){mutableFloatStateOf(.5f)}
    var view by remember {mutableStateOf<TiledPhotoView?>(null)};var failure by remember(shown){mutableStateOf("")}
    Dialog(onDismissRequest=onClose,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        ScanWindowEffect()
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            key(shown){AndroidView(factory={ctx->TiledPhotoView(ctx,shown,ratio,cx,cy,{r,x,y->ratio=r;cx=x;cy=y},{controls=!controls},{failure=it}).also {view=it}},modifier=Modifier.fillMaxSize(),onRelease={it.release()})}
            val ctrlDur = LocalEffects.current.duration(AppMotion.state)
            AnimatedVisibility(
                visible = controls,
                enter = fadeIn(tween(ctrlDur)) + slideInVertically(tween(ctrlDur, easing = AppMotion.arrival)) { -it / 2 },
                exit = fadeOut(tween(LocalEffects.current.duration(AppMotion.exit))) + slideOutVertically(tween(LocalEffects.current.duration(AppMotion.exit))) { -it / 2 }
            ) {
                val darkPillColors = ButtonDefaults.outlinedButtonColors(
                    containerColor = Color.Black.copy(alpha = .58f),
                    contentColor = Color.White
                )
                val darkBorder = BorderStroke(.8.dp, Color.White.copy(alpha = .28f))
                Column(Modifier.fillMaxWidth().statusBarsPadding().background(Color.Black.copy(alpha = .55f)).padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppOutlinedButton(onClick = onClose, shape = AppButtonStyle.pillShape, colors = darkPillColors, border = darkBorder, contentPadding = AppButtonStyle.compactPadding) { Text("关闭") }
                        AppOutlinedButton(onClick = { view?.reset(false) }, shape = AppButtonStyle.pillShape, colors = darkPillColors, border = darkBorder, contentPadding = AppButtonStyle.compactPadding) { Text("适屏") }
                        AppOutlinedButton(onClick = { view?.reset(true) }, shape = AppButtonStyle.pillShape, colors = darkPillColors, border = darkBorder, contentPadding = AppButtonStyle.compactPadding) { Text("100%") }
                    }
                    if (info.originalPath != null && info.originalPath != path) AppTextButton(
                        onClick = { original = !original },
                        colors = ButtonDefaults.textButtonColors(contentColor = Color.White)
                    ) { Text(if (original) "原始照片 · 切换扫描结果" else "扫描结果 · 切换原始照片") }
                    if (failure.isNotBlank()) Text(failure, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
/** Decode only visible source tiles; source files are never rewritten by the viewer. */
internal class TiledPhotoView(context:Context,path:String,private var ratio:Float,private var centerX:Float,private var centerY:Float,
    val changed:(Float,Float,Float)->Unit,val tapped:()->Unit,val failed:(String)->Unit):View(context) {
    private var decoder:BitmapRegionDecoder?=null;private var sw=1;private var sh=1
    private var orientation=Matrix();private var oriented=RectF();private var fit=1f
    private val transform=Matrix();private val inverse=Matrix();private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val executor=Executors.newSingleThreadExecutor();private val pending=mutableSetOf<String>();private val failedTiles=mutableSetOf<String>();private var closed=false
    private val tiles=LinkedHashMap<String,Bitmap>(32,.75f,true);private var bytes=0
    private val limit=(Runtime.getRuntime().maxMemory()/8).coerceAtMost(32L*1024*1024)
    private val scaleGesture=ScaleGestureDetector(context,object:ScaleGestureDetector.SimpleOnScaleGestureListener(){override fun onScale(d:ScaleGestureDetector):Boolean {zoom(d.scaleFactor,d.focusX,d.focusY);return true}})
    private val gestures=GestureDetector(context,object:GestureDetector.SimpleOnGestureListener(){override fun onDown(e:MotionEvent)=true
        override fun onSingleTapConfirmed(e:MotionEvent):Boolean{tapped();return true}
        override fun onDoubleTap(e:MotionEvent):Boolean{if(abs(ratio-1f)>.01f)reset(false) else zoom(max(3f,1f/fit),e.x,e.y);return true}
        override fun onScroll(e:MotionEvent?,e2:MotionEvent,dx:Float,dy:Float):Boolean {if(!scaleGesture.isInProgress){centerX+=dx/(fit*ratio*oriented.width());centerY+=dy/(fit*ratio*oriented.height());clamp();emit()};return true}})
    init {setBackgroundColor(android.graphics.Color.BLACK);contentDescription="原图查看，可双指缩放和拖动"
        executor.execute {try {
            @Suppress("DEPRECATION") val d=BitmapRegionDecoder.newInstance(path,false) ?: error("图片无法读取")
            val exif=runCatching {android.media.ExifInterface(path).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION,1)}.getOrDefault(1)
            post {if(closed){d.recycle();return@post};decoder=d;sw=d.width;sh=d.height
                when(exif){2->orientation.setScale(-1f,1f);3->orientation.setRotate(180f);4->orientation.setScale(1f,-1f);5->{orientation.setRotate(90f);orientation.postScale(-1f,1f)};6->orientation.setRotate(90f);7->{orientation.setRotate(270f);orientation.postScale(-1f,1f)};8->orientation.setRotate(270f)}
                oriented=RectF(0f,0f,sw.toFloat(),sh.toFloat());orientation.mapRect(oriented);orientation.postTranslate(-oriented.left,-oriented.top);oriented.offsetTo(0f,0f);invalidate()}
        }catch(e:Exception){post{failed("图片无法读取：${e.message.orEmpty()}")}}}
    }
    fun reset(native:Boolean){ratio=if(native)1f/fit else 1f;centerX=.5f;centerY=.5f;emit()}
    private fun zoom(factor:Float,x:Float,y:Float){if(decoder==null)return;val old=ratio;ratio=(ratio*factor).coerceIn(min(1f,1f/fit),max(8f,1f/fit));centerX+=(x-width/2f)*(1/(old*fit)-1/(ratio*fit))/oriented.width();centerY+=(y-height/2f)*(1/(old*fit)-1/(ratio*fit))/oriented.height();clamp();emit()}
    private fun clamp(){val hx=min(.5f,width/(2*fit*ratio*oriented.width()));val hy=min(.5f,height/(2*fit*ratio*oriented.height()));centerX=centerX.coerceIn(hx,1-hx);centerY=centerY.coerceIn(hy,1-hy)}
    private fun emit(){changed(ratio,centerX,centerY);invalidate()}
    override fun onTouchEvent(e:MotionEvent):Boolean {parent?.requestDisallowInterceptTouchEvent(true);scaleGesture.onTouchEvent(e);gestures.onTouchEvent(e);return true}
    override fun onDraw(canvas:Canvas){super.onDraw(canvas);val d=decoder ?: return
        fit=min(width/oriented.width(),height/oriented.height());if(fit<=0)return;clamp()
        transform.set(orientation);transform.postScale(fit*ratio,fit*ratio);transform.postTranslate(width/2f-centerX*oriented.width()*fit*ratio,height/2f-centerY*oriented.height()*fit*ratio);transform.invert(inverse)
        val visible=RectF(0f,0f,width.toFloat(),height.toFloat());inverse.mapRect(visible);if(!visible.intersect(0f,0f,sw.toFloat(),sh.toFloat()))return
        var sample=1;while(sample*2*fit*ratio<1)sample*=2
        val step=512*sample;canvas.save();canvas.concat(transform)
        for(y in (visible.top.toInt()/step)*step until ceil(visible.bottom).toInt() step step) for(x in (visible.left.toInt()/step)*step until ceil(visible.right).toInt() step step){
            val rect=Rect(x,y,min(sw,x+step),min(sh,y+step));val key="$sample:$x:$y";val b=tiles[key]
            if(b!=null)canvas.drawBitmap(b,null,RectF(rect),paint) else if(key !in failedTiles && pending.add(key))executor.execute {val bitmap=runCatching {d.decodeRegion(rect,BitmapFactory.Options().apply{inSampleSize=sample;inPreferredConfig=Bitmap.Config.ARGB_8888})}.getOrNull();post {
                pending.remove(key);if(bitmap==null){failedTiles.add(key);failed("部分图片区域无法读取")};if(closed){bitmap?.recycle();return@post};if(bitmap!=null){tiles.put(key,bitmap)?.let{bytes-=it.byteCount;it.recycle()};bytes+=bitmap.byteCount
                    while(bytes>limit && tiles.size>1){val first=tiles.entries.iterator();val item=first.next();bytes-=item.value.byteCount;item.value.recycle();first.remove()}}
                invalidate()}}
        };canvas.restore()
    }
    fun release(){closed=true;executor.execute {decoder?.recycle();decoder=null};executor.shutdown();tiles.values.forEach{it.recycle()};tiles.clear()}
}
