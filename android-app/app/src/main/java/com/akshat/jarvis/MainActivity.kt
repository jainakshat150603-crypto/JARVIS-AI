package com.akshat.jarvis
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
class MainActivity:ComponentActivity(){
 override fun onCreate(state:Bundle?){super.onCreate(state);setContent{MaterialTheme{Surface(Modifier.fillMaxSize()){Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){Text("Hey Jarvis",style=MaterialTheme.typography.headlineLarge)}}}};requestSetup()}
 private fun requestSetup(){if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),100);return};startAssistant()}
 private fun startAssistant(){if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),101);val i=Intent(this,JarvisVoiceService::class.java);if(Build.VERSION.SDK_INT>=26)startForegroundService(i)else startService(i)}
 override fun onRequestPermissionsResult(c:Int,p:Array<String>,g:IntArray){super.onRequestPermissionsResult(c,p,g);if(c==100&&g.firstOrNull()==PackageManager.PERMISSION_GRANTED)startAssistant()}
}