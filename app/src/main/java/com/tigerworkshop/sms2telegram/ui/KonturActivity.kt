package com.tigerworkshop.sms2telegram.ui

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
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
    private lateinit var sendButton: MaterialButton
    private lateinit var fullName: TextInputEditText
    private lateinit var birthDate: TextInputEditText
    private lateinit var lastSeen: TextInputEditText
    private lateinit var location: TextInputEditText
    private lateinit var description: TextInputEditText
    private lateinit var applicant: TextInputEditText
    private lateinit var contact: TextInputEditText

    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        attachments.clear()
        attachments.addAll(uris.take(10))
        attachmentStatus.text = if (attachments.isEmpty()) {
            "Пока нет прикреплённых файлов"
        } else {
            "Выбрано файлов: ${attachments.size} из 10"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(17, 35, 59)
        window.navigationBarColor = Color.rgb(17, 35, 59)
        window.decorView.systemUiVisibility = 0

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(244, 247, 251))
        }
        val toolbar = MaterialToolbar(this).apply {
            title = "КОНТУР"
            setTitleTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(17, 35, 59))
            navigationIcon = androidx.appcompat.content.res.AppCompatResources.getDrawable(
                this@KonturActivity, androidx.appcompat.R.drawable.abc_ic_ab_back_material
            )
            navigationIcon?.setTint(Color.WHITE)
            setNavigationOnClickListener { finish() }
            elevation = dp(3).toFloat()
        }
        page.addView(toolbar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(56)
        ))

        val scroll = ScrollView(this).apply { clipToPadding = false }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(32))
        }
        scroll.addView(content)
        page.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        val hero = MaterialCardView(this).apply {
            radius = dp(22).toFloat()
            cardElevation = dp(2).toFloat()
            setCardBackgroundColor(Color.rgb(23, 48, 77))
            strokeWidth = 0
        }
        val heroContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(24), dp(22), dp(24))
        }
        heroContent.addView(TextView(this).apply {
            text = "ПОМОЩЬ В ПОИСКЕ"
            textSize = 11f
            letterSpacing = 0.14f
            setTextColor(Color.rgb(153, 190, 224))
            setTypeface(typeface, Typeface.BOLD)
        })
        heroContent.addView(TextView(this).apply {
            text = "Сообщить о пропавшем человеке"
            textSize = 24f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(9), 0, dp(7))
        })
        heroContent.addView(TextView(this).apply {
            text = "Заполните информацию ниже. Заявка поступит ответственному администратору."
            textSize = 14f
            setTextColor(Color.rgb(221, 231, 241))
            setLineSpacing(dp(3).toFloat(), 1f)
        })
        hero.addView(heroContent)
        content.addView(hero, marginParams(bottom = 18))

        val personCard = sectionCard("Информация о человеке", "Обязательное поле отмечено звёздочкой")
        fullName = addField(personCard, "ФИО пропавшего человека *", "Укажите полностью")
        birthDate = addField(personCard, "Дата рождения или возраст", "Например: 12.04.1985 или 39 лет")
        lastSeen = addField(personCard, "Когда видели в последний раз", "Дата и примерное время")
        location = addField(personCard, "Последнее известное местонахождение", "Населённый пункт, район, ориентир")
        description = addField(personCard, "Приметы и обстоятельства", "Одежда, внешность и важные подробности", multiline = true)
        content.addView(personCard, marginParams(bottom = 16))

        val applicantCard = sectionCard("Контакт заявителя", "Как с вами связаться для уточнения информации")
        applicant = addField(applicantCard, "Ваше имя")
        contact = addField(applicantCard, "Телефон или Telegram для связи *", "Укажите действующий контакт")
        content.addView(applicantCard, marginParams(bottom = 16))

        val filesCard = sectionCard("Фотографии и документы", "Можно прикрепить до 10 файлов")
        attachmentStatus = TextView(this).apply {
            text = "Пока нет прикреплённых файлов"
            textSize = 13f
            setTextColor(Color.rgb(91, 108, 128))
            setPadding(0, dp(4), 0, dp(12))
        }
        filesCard.addView(attachmentStatus)
        val addFiles = MaterialButton(this).apply {
            text = "＋  Добавить файлы"
            isAllCaps = false
            cornerRadius = dp(14)
            setTextColor(Color.rgb(24, 67, 111))
            setBackgroundColor(Color.rgb(231, 240, 249))
            setOnClickListener { picker.launch(arrayOf("image/*", "application/pdf")) }
        }
        filesCard.addView(addFiles, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(50)
        ))
        content.addView(filesCard, marginParams(bottom = 14))

        val privacy = TextView(this).apply {
            text = "Перед отправкой убедитесь, что у вас есть право передавать эти сведения и документы. Данные и вложения будут направлены администратору в Telegram."
            textSize = 12f
            setTextColor(Color.rgb(100, 116, 139))
            setPadding(dp(4), dp(4), dp(4), dp(14))
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        content.addView(privacy)

        sendButton = MaterialButton(this).apply {
            text = "Отправить заявку"
            isAllCaps = false
            textSize = 16f
            cornerRadius = dp(16)
            insetTop = 0
            insetBottom = 0
            setOnClickListener { submit() }
        }
        content.addView(sendButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(56)
        ))
        setContentView(page)
    }

    private fun sectionCard(title: String, subtitle: String): LinearLayout {
        val card = MaterialCardView(this).apply {
            radius = dp(20).toFloat()
            cardElevation = dp(1).toFloat()
            strokeWidth = dp(1)
            strokeColor = Color.rgb(229, 235, 243)
            setCardBackgroundColor(Color.WHITE)
        }
        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        inner.addView(TextView(this).apply {
            text = title
            textSize = 17f
            setTextColor(Color.rgb(25, 43, 64))
            setTypeface(typeface, Typeface.BOLD)
        })
        inner.addView(TextView(this).apply {
            text = subtitle
            textSize = 12f
            setTextColor(Color.rgb(112, 128, 148))
            setPadding(0, dp(4), 0, dp(12))
        })
        card.addView(inner)
        // The returned layout is hosted inside a card so its children remain naturally spaced.
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        card.tag = inner
        return inner
    }

    private fun addField(
        parent: LinearLayout,
        hint: String,
        helper: String? = null,
        multiline: Boolean = false
    ): TextInputEditText {
        val layout = TextInputLayout(this).apply {
            boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
            hint = hint
            boxCornerRadii = floatArrayOf(
                dp(12).toFloat(), dp(12).toFloat(), dp(12).toFloat(), dp(12).toFloat()
            )
            helperText = helper
            setBoxStrokeColor(Color.rgb(194, 207, 222))
            setPadding(0, dp(3), 0, dp(7))
        }
        val edit = TextInputEditText(layout.context).apply {
            textSize = 15f
            setTextColor(Color.rgb(31, 48, 68))
            setHintTextColor(Color.rgb(145, 158, 175))
            if (multiline) {
                minLines = 3
                maxLines = 5
                gravity = Gravity.TOP
                inputType = android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                    android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            } else {
                maxLines = 1
                inputType = android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            }
        }
        layout.addView(edit, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        parent.addView(layout, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        return edit
    }

    private fun marginParams(bottom: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(bottom)
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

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
        sendButton.text = "Отправляем…"
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { sendToTelegram(message) }
            sendButton.isEnabled = true
            sendButton.text = "Отправить заявку"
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