package com.tigerworkshop.sms2telegram.ui

import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.tigerworkshop.sms2telegram.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class KonturActivity : AppCompatActivity() {
    private val attachments = mutableListOf<Uri>()
    private lateinit var attachmentStatus: TextView
    private lateinit var sendButton: Button
    private lateinit var fullName: EditText
    private lateinit var birthDate: EditText
    private lateinit var lastSeen: EditText
    private lateinit var location: EditText
    private lateinit var description: EditText
    private lateinit var applicant: EditText
    private lateinit var contact: EditText

    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        attachments.clear()
        attachments.addAll(uris.take(10))
        attachmentStatus.text = "Прикреплено файлов: ${attachments.size} (максимум 10)"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "КОНТУР — заявка"
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 32)
        }
        fun field(hint: String): EditText = EditText(this).also {
            it.hint = hint
            it.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            root.addView(it)
        }
        root.addView(TextView(this).apply { text = "Заявка о пропавшем человеке"; textSize = 20f })
        root.addView(TextView(this).apply {
            text = "Перед отправкой убедитесь, что у вас есть право передавать эти сведения и документы."
            textSize = 14f
        })
        fullName = field("ФИО пропавшего человека *")
        birthDate = field("Дата рождения или возраст")
        lastSeen = field("Когда пропал / последний раз видели")
        location = field("Место последнего нахождения")
        description = field("Приметы, одежда и обстоятельства")
        applicant = field("Ваше ФИО")
        contact = field("Контакт для связи (телефон или Telegram) *")
        attachmentStatus = TextView(this).apply { text = "Файлы не прикреплены"; setPadding(0, 20, 0, 8) }
        root.addView(attachmentStatus)
        root.addView(Button(this).apply {
            text = "Добавить фото и документы"
            setOnClickListener { picker.launch(arrayOf("image/*", "application/pdf")) }
        })
        root.addView(TextView(this).apply {
            text = "Заявка и вложения будут отправлены администратору в Telegram. Не отправляйте документы без согласия их владельца."
            textSize = 12f
            setPadding(0, 12, 0, 12)
        })
        sendButton = Button(this).apply {
            text = "Отправить заявку"
            setOnClickListener { submit() }
        }
        root.addView(sendButton)
        setContentView(root)
    }

    private fun submit() {
        if (fullName.text.isNullOrBlank() || contact.text.isNullOrBlank()) {
            Toast.makeText(this, "Заполните ФИО пропавшего и контакт для связи", Toast.LENGTH_LONG).show()
            return
        }
        if (BuildConfig.KONTUR_BOT_TOKEN.isBlank() || BuildConfig.KONTUR_ADMIN_CHAT_ID.isBlank()) {
            Toast.makeText(this, "КОНТУР пока не настроен: не заданы параметры сборки.", Toast.LENGTH_LONG).show()
            return
        }
        val message = """
            НОВАЯ ЗАЯВКА КОНТУР
            ФИО: ${fullName.text}
            Дата рождения/возраст: ${birthDate.text}
            Последний раз видели: ${lastSeen.text}
            Место: ${location.text}
            Приметы и обстоятельства: ${description.text}
            Заявитель: ${applicant.text}
            Контакт: ${contact.text}
            Вложения: ${attachments.size}
        """.trimIndent()
        sendButton.isEnabled = false
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { sendToTelegram(message) }
            sendButton.isEnabled = true
            if (result.isSuccess) {
                Toast.makeText(this@KonturActivity, "Заявка отправлена администратору", Toast.LENGTH_LONG).show()
                finish()
            } else {
                Toast.makeText(this@KonturActivity, "Не удалось отправить: ${result.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun sendToTelegram(message: String): Result<Unit> {
        val client = OkHttpClient.Builder().callTimeout(90, TimeUnit.SECONDS).build()
        val token = BuildConfig.KONTUR_BOT_TOKEN
        val chatId = BuildConfig.KONTUR_ADMIN_CHAT_ID
        try {
            val textBody = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("chat_id", chatId).addFormDataPart("text", message).build()
            post(client, "https://api.telegram.org/bot$token/sendMessage", textBody)
            attachments.forEachIndexed { index, uri ->
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IOException("Не удалось прочитать вложение")
                val mime = contentResolver.getType(uri) ?: "application/octet-stream"
                val ext = when (mime) {
                    "application/pdf" -> "pdf"
                    "image/png" -> "png"
                    "image/jpeg" -> "jpg"
                    else -> "bin"
                }
                val body = MultipartBody.Builder().setType(MultipartBody.FORM)
                    .addFormDataPart("chat_id", chatId)
                    .addFormDataPart("document", "kontur_${index + 1}.$ext", bytes.toRequestBody(mime.toMediaType()))
                    .build()
                post(client, "https://api.telegram.org/bot$token/sendDocument", body)
            }
            return Result.success(Unit)
        } catch (e: Exception) {
            return Result.failure(e)
        }
    }

    private fun post(client: OkHttpClient, url: String, body: MultipartBody) {
        val request = Request.Builder().url(url).post(body).build()
        client.newCall(request).execute().use { response ->
            val json = JSONObject(response.body?.string().orEmpty())
            if (!response.isSuccessful || !json.optBoolean("ok")) {
                throw IOException("Telegram API error ${response.code}")
            }
        }
    }
}
