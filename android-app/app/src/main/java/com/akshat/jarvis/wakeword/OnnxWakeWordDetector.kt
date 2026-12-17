package com.akshat.jarvis.wakeword
import android.content.Context
import android.media.*
import ai.onnxruntime.*
import kotlinx.coroutines.*
import java.nio.FloatBuffer
class OnnxWakeWordDetector(private val context:Context) {
 private val env=OrtEnvironment.getEnvironment()
 suspend fun listen(threshold:Float=.70f,onDetected:()->Unit,onError:(String)->Unit) = withContext(Dispatchers.IO) {
  val bytes=try{context.assets.open("wakewords/hey_jarvis.onnx").use{it.readBytes()}}catch(_:Exception){onError("Copy hey_jarvis.onnx to app/src/main/assets/wakewords/");return@withContext}
  val session=try{env.createSession(bytes)}catch(_:Exception){onError("Wake-word model could not be loaded");return@withContext}
  val rate=16000; val min=AudioRecord.getMinBufferSize(rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT); val rec=AudioRecord(MediaRecorder.AudioSource.MIC,rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,maxOf(min,4096)); val pcm=ShortArray(1536); var last=0L
  try { rec.startRecording(); while(isActive){val n=rec.read(pcm,0,pcm.size); if(n<=0) continue; val input=FloatArray(16*96){pcm[it%n]/32768f}; val tensor=OnnxTensor.createTensor(env,FloatBuffer.wrap(input),longArrayOf(1,16,96)); session.run(mapOf(session.inputNames.first() to tensor)).use{res->{val v=res[0].value; val score=if(v is FloatArray)v.first() else if(v is Array<*>) (v[0] as FloatArray).first() else 0f; if(score>=threshold && System.currentTimeMillis()-last>2500){last=System.currentTimeMillis();onDetected()}}}; tensor.close()} } finally {rec.stop();rec.release();session.close()}
 }
}
