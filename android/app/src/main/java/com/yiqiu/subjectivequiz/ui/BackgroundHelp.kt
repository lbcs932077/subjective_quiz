package com.yiqiu.subjectivequiz.ui

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable internal fun BackgroundHelp(onDismiss:()->Unit) {
    val c=LocalContext.current
    val owner=androidx.compose.ui.platform.LocalLifecycleOwner.current
    var resumed by remember {mutableIntStateOf(0)}
    DisposableEffect(owner){val observer=androidx.lifecycle.LifecycleEventObserver {_,event->if(event==androidx.lifecycle.Lifecycle.Event.ON_RESUME)resumed++};owner.lifecycle.addObserver(observer);onDispose {owner.lifecycle.removeObserver(observer)}}
    var message by remember {mutableStateOf("")}
    fun open(intent:Intent){runCatching {c.startActivity(intent)}.onFailure {message="未能打开系统页面，请在手机设置中找到本软件的应用信息。"}}
    ComfortAlertDialog(onDismissRequest=onDismiss,title={Text("切屏与后台帮助")},text={Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
        Text("切换应用、拍照和返回时会保留当前编辑现场。若手机经常清理本软件，可在系统应用设置中将电池策略设为“不限制”或“允许后台运行”。")
        Text("部分手机还提供自启动管理及最近任务锁定，可按需开启；各机型名称可能不同。")
        val restricted=remember(resumed){android.os.Build.VERSION.SDK_INT>=28 && (c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isBackgroundRestricted}
        val exempt=remember(resumed){(c.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(c.packageName)}
        Text(if(restricted)"系统目前限制了后台运行" else if(exempt)"当前已不受电池优化限制" else "当前使用系统默认后台管理")
        AppOutlinedButton(onClick={open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:${c.packageName}")))}){Text("应用后台设置")}
        AppOutlinedButton(onClick={open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))}){Text("电池优化设置")}
        if(message.isNotBlank())Text(message,color=MaterialTheme.colorScheme.error)
    }},confirmButton={AppTextButton(onClick=onDismiss){Text("关闭")}})
}
