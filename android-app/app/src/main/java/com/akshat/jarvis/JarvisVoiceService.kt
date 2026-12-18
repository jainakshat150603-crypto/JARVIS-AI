package com.akshat.jarvis

import android.app.*
import android.content.Intent
import android.os.Bundle
import android.os.IBinder
import android.speech.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.akshat.jarvis.commands.SafeCommandExecutor
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

class JarvisVoiceService:Service(),TextToSpeech.OnInitListener{
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
 private var recognizer:SpeechRecognizer?=null
 private var tts:TextToSpeech?=null
 private val http=OkHttpClient.Builder()
  .connectTimeout(5,TimeUnit.SECONDS)
  .readTimeout(40,TimeUnit.SECONDS)
  .callTimeout(45,TimeUnit.SECONDS)
  .build()
 private val executor by lazy{SafeCommandExecutor(this)}
 private var mode=Mode.WAKE
 private var recognitionBusy=false
 private val channel="jarvis_listening"
 private enum class Mode{WAKE,COMMAND,PAUSED,SHUTDOWN}
 override fun onCreate(){super.onCreate();tts=TextToSpeech(this,this);createChannel();startForeground(77,notification("Say Hey JARVIS"),android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);listen(Mode.WAKE)}
 override fun onStartCommand(i:Intent?,flags:Int,startId:Int)=START_STICKY
 private fun createChannel(){getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(channel,"JARVIS voice assistant",NotificationManager.IMPORTANCE_LOW))}
 private fun notification(s:String)=Notification.Builder(this,channel).setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("JARVIS").setContentText(s).setOngoing(true).build()
 private fun listen(next:Mode){
  if(!scope.isActive||recognitionBusy)return
  mode=next
  recognizer?.destroy()
  recognizer=SpeechRecognizer.createSpeechRecognizer(this)
  recognizer?.setRecognitionListener(object:RecognitionListener{
   override fun onReadyForSpeech(p:Bundle?){update(if(mode==Mode.WAKE)"Listening for Hey JARVIS" else if(mode==Mode.COMMAND)"Listening for your command" else "JARVIS paused")}
   override fun onResults(b:Bundle?){
    recognitionBusy=false
    val heard=b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim(); android.util.Log.i("JARVIS_VOICE","Recognized speech: $heard")
    recognizer?.destroy();recognizer=null
    handle(heard)
   }
   override fun onError(e:Int){recognitionBusy=false;recognizer?.destroy();recognizer=null;scope.launch{delay(350);if(mode==Mode.WAKE||mode==Mode.COMMAND)listen(mode)}}
   override fun onBeginningOfSpeech(){recognitionBusy=true}
   override fun onRmsChanged(v:Float){}
   override fun onBufferReceived(b:ByteArray?){}
   override fun onEndOfSpeech(){recognitionBusy=false}
   override fun onPartialResults(b:Bundle?){}
   override fun onEvent(t:Int,b:Bundle?){}
  })
  recognitionBusy=true
  recognizer?.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply{putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);putExtra(RecognizerIntent.EXTRA_LANGUAGE,Locale.getDefault());putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,3);putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false)})
 }
 private fun handle(raw:String){
  val text=raw.lowercase(Locale.US).replace(Regex("[^a-z0-9 ]")," ").trim()
  if(text.isBlank()){listen(mode);return}
  if(text.contains("shut down")||text.contains("shutdown")){speakThen("Bye, A K. Say Hey JARVIS when you need me."){mode=Mode.WAKE;listen(Mode.WAKE)};return}
  if(mode==Mode.SHUTDOWN){if(text.contains("hey jarvis")||text=="jarvis"){speakThen("Hey A K, what can I do for you?"){listen(Mode.COMMAND)}}else listen(Mode.SHUTDOWN);return}
  if(text.contains("hey jarvis")||text=="jarvis"||text.contains("hey javis")){
   speakThen("Hey A K, what can I do for you?"){listen(Mode.COMMAND)};return
  }
  if(text.contains("jarvis stop")||text=="stop"){mode=Mode.PAUSED;speakThen("Okay, I am paused. Say Jarvis continue when you need me."){listen(Mode.PAUSED)};return}
  if(mode==Mode.PAUSED){if(text.contains("continue")||text.contains("perform the task")||text.contains("resume")){speakThen("I am listening again."){listen(Mode.COMMAND)}}else listen(Mode.PAUSED);return}
  if(text.contains("jarvis continue")||text.contains("jarvis perform the task")){speakThen("I am listening again."){listen(Mode.COMMAND)};return}
  if(mode==Mode.COMMAND)scope.launch{process(raw)} else listen(Mode.WAKE)
 }
 private fun speakThen(text:String,after:()->Unit){
  val id="jarvis_"+System.nanoTime()
  tts?.setOnUtteranceProgressListener(object:UtteranceProgressListener(){
   override fun onStart(u:String?){}
   override fun onDone(u:String?){if(u==id)scope.launch(Dispatchers.Main){delay(250);after()}}
   @Deprecated("Deprecated") override fun onError(u:String?){if(u==id)scope.launch(Dispatchers.Main){after()}}
   override fun onError(u:String?,code:Int){if(u==id)scope.launch(Dispatchers.Main){after()}}
  })
  update(text);tts?.speak(text,TextToSpeech.QUEUE_FLUSH,null,id)?:after()
 }
 private suspend fun process(text:String){
  update("Command: $text")
  val answer=withContext(Dispatchers.IO){try{
   val body=JSONObject().put("text",text).toString().toRequestBody("application/json".toMediaType())
   http.newCall(Request.Builder().url("${BuildConfig.JARVIS_API_BASE_URL.trimEnd('/')}/api/v1/assistant/command").post(body).build()).execute().use{r->
    if(!r.isSuccessful)"Backend error HTTP ${r.code}" else {val j=JSONObject(r.body?.string()?:"{}");if(!j.optBoolean("success"))j.optString("response_text","I don't support that command yet.")else{val intent=j.optString("intent");val params=j.optJSONObject("parameters");val app=params?.optString("app_name");val target=params?.optString("target");executor.execute(intent,app,target).fold({it},{it.message?:"Action failed"})}}
   }
  }catch(e:Exception){"Backend connection failed (${e.javaClass.simpleName}). Check that the phone and computer are on the same Wi-Fi, the backend is running on port 5173, and the app was built with the computer Wi-Fi address."}}
  speakThen(answer){listen(if(mode==Mode.COMMAND)Mode.COMMAND else mode)}
 }
 private fun update(s:String){getSystemService(NotificationManager::class.java).notify(77,notification(s))}
 override fun onInit(status:Int){if(status==TextToSpeech.SUCCESS)tts?.language=Locale.US}
 override fun onDestroy(){recognizer?.destroy();tts?.stop();tts?.shutdown();scope.cancel();super.onDestroy()}
 override fun onBind(i:Intent?):IBinder?=null
}