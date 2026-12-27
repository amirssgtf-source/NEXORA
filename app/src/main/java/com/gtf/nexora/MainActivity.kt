package com.gtf.nexora

import androidx.activity.ComponentActivity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.*
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.Scope
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.json.JSONArray
import java.io.IOException
import android.util.Base64

class MainActivity : ComponentActivity() {
 private val http = OkHttpClient()
 private var token: String? = null
 private lateinit var status: TextView
 private lateinit var messages: TextView
 private lateinit var recipient: EditText
 private lateinit var body: EditText

 private val authLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
  try {
   val auth = Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(result.data)
   token = auth.accessToken
   status.text = "اتصال Gmail برقرار شد."
   refreshInbox()
  } catch (e: Exception) { status.text = "مجوز صادر نشد: " + e.message }
 }

 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  window.statusBarColor = Color.rgb(7,10,25)
  window.navigationBarColor = Color.rgb(7,10,25)
  buildUi()
 }

 private fun buildUi() {
  val root = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(26,34,26,24); setBackgroundColor(Color.rgb(7,10,25)) }
  root.addView(TextView(this).apply { text="NEXORA"; textSize=30f; setTextColor(Color.WHITE); gravity=Gravity.CENTER })
  root.addView(TextView(this).apply { text="MESSENGER · ANDROID"; textSize=12f; setTextColor(Color.CYAN); gravity=Gravity.CENTER })
  status = TextView(this).apply { text="برای اتصال، مجوز Gmail را از گوگل تأیید کنید."; setTextColor(Color.LTGRAY); setPadding(0,22,0,16) }
  root.addView(status)
  root.addView(button("اتصال امن به Google / Gmail") { authorizeGmail() })
  recipient = EditText(this).apply { hint="ایمیل گیرنده"; setSingleLine(); setTextColor(Color.WHITE); setHintTextColor(Color.GRAY) }
  body = EditText(this).apply { hint="پیام شما"; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY) }
  root.addView(recipient); root.addView(body)
  root.addView(button("ارسال پیام NEXORA از طریق Gmail") { sendMessage() })
  root.addView(button("دریافت پیام‌های NEXORA") { refreshInbox() })
  messages = TextView(this).apply { setTextColor(Color.WHITE); textSize=14f; setPadding(0,20,0,0); text="هنوز پیامی بارگذاری نشده است." }
  root.addView(messages)
  root.addView(TextView(this).apply {
   text="این نسخه از Gmail به‌عنوان مسیر انتقال استفاده می‌کند؛ پیام‌رسانی لحظه‌ای نیست. پیام‌ها ایمیل هستند و فراداده برای Gmail قابل مشاهده است. رمزگذاری سرتاسری هنوز پیاده‌سازی نشده است."
   setTextColor(Color.LTGRAY); textSize=11f; setPadding(0,22,0,0)
  })
  val scroll=ScrollView(this); scroll.addView(root); setContentView(scroll)
 }

 private fun button(label:String, action:()->Unit)=Button(this).apply { text=label; setOnClickListener { action() } }

 private fun authorizeGmail() {
  status.text="درخواست مجوز از Google…"
  val scopes=listOf(
   Scope("openid"), Scope("email"),
   Scope("https://www.googleapis.com/auth/gmail.send"),
   Scope("https://www.googleapis.com/auth/gmail.readonly")
  )
  val request=AuthorizationRequest.builder().setRequestedScopes(scopes).build()
  Identity.getAuthorizationClient(this).authorize(request)
   .addOnSuccessListener { result ->
    if(result.hasResolution()) {
     val pending=result.pendingIntent ?: return@addOnSuccessListener
     authLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
    } else { token=result.accessToken; status.text="Gmail متصل شد."; refreshInbox() }
   }
   .addOnFailureListener { status.text="اتصال ناموفق: " + it.message }
 }

 private fun sendMessage() {
  val access=token
  val to=recipient.text.toString().trim()
  val text=body.text.toString()
  if(access==null) { status.text="ابتدا به Gmail متصل شوید."; return }
  if(!android.util.Patterns.EMAIL_ADDRESS.matcher(to).matches() || text.isBlank()) { status.text="ایمیل گیرنده و متن پیام را کامل کنید."; return }
  val mail="To: "+to+"\r\nSubject: NEXORA\r\nMIME-Version: 1.0\r\nContent-Type: text/plain; charset=UTF-8\r\n\r\n"+text
  val encoded=Base64.encodeToString(mail.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
  val json=JSONObject().put("raw",encoded)
  val req=Request.Builder().url("https://gmail.googleapis.com/gmail/v1/users/me/messages/send")
   .addHeader("Authorization","Bearer "+access)
   .post(json.toString().toRequestBody("application/json".toMediaType())).build()
  status.text="در حال ارسال…"
  http.newCall(req).enqueue(object:Callback {
   override fun onFailure(call:Call,e:IOException){ runOnUiThread { status.text="خطای شبکه: "+e.message } }
   override fun onResponse(call:Call,response:Response){ response.use { runOnUiThread { status.text=if(it.isSuccessful) "پیام از طریق Gmail ارسال شد." else "ارسال ناموفق ("+it.code+")." } } }
  })
 }

 private fun refreshInbox() {
  val access=token ?: run { status.text="ابتدا به Gmail متصل شوید."; return }
  status.text="در حال بررسی صندوق ورودی…"
  val req=Request.Builder().url("https://gmail.googleapis.com/gmail/v1/users/me/messages?q=subject%3ANEXORA&maxResults=15")
   .addHeader("Authorization","Bearer "+access).get().build()
  http.newCall(req).enqueue(object:Callback {
   override fun onFailure(call:Call,e:IOException){ runOnUiThread { status.text="خطای شبکه: "+e.message } }
   override fun onResponse(call:Call,response:Response) {
    response.use {
     if(!it.isSuccessful){ runOnUiThread { status.text="دریافت ناموفق ("+it.code+")." }; return }
     val ids=JSONObject(it.body?.string().orEmpty()).optJSONArray("messages") ?: JSONArray()
     val out=StringBuilder()
     for(i in 0 until ids.length()) {
      val id=ids.getJSONObject(i).optString("id")
      val detailReq=Request.Builder().url("https://gmail.googleapis.com/gmail/v1/users/me/messages/"+id+"?format=metadata&metadataHeaders=From")
       .addHeader("Authorization","Bearer "+access).get().build()
      http.newCall(detailReq).execute().use { detail ->
       if(detail.isSuccessful) {
        val obj=JSONObject(detail.body?.string().orEmpty())
        val headers=obj.optJSONObject("payload")?.optJSONArray("headers") ?: JSONArray()
        var from="فرستنده نامشخص"
        for(j in 0 until headers.length()) {
         val h=headers.getJSONObject(j)
         if(h.optString("name").equals("From",true)) from=h.optString("value")
        }
        out.append("• ").append(from).append("\n").append(obj.optString("snippet")).append("\n\n")
       }
      }
     }
     runOnUiThread { messages.text=if(out.isEmpty()) "پیام NEXORA پیدا نشد." else out.toString(); status.text="صندوق ورودی به‌روزرسانی شد." }
    }
   }
  })
 }
}
