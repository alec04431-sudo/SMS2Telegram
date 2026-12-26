package com.tigerworkshop.sms2telegram.ui

import android.graphics.Color
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import android.util.Base64
import java.io.ByteArrayOutputStream
import com.tigerworkshop.sms2telegram.data.SettingsRepository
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
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.rgb(229, 235, 243))
            }
            elevation = dp(1).toFloat()
            addView(TextView(this@KonturActivity).apply {
                text = title
                textSize = 17f
                setTextColor(Color.rgb(25, 43, 64))
                setTypeface(typeface, Typeface.BOLD)
            })
            addView(TextView(this@KonturActivity).apply {
                text = subtitle
                textSize = 12f
                setTextColor(Color.rgb(112, 128, 148))
                setPadding(0, dp(4), 0, dp(12))
            })
        }
    }

    private fun addField(
        parent: LinearLayout,
        hint: String,
        helper: String? = null,
        multiline: Boolean = false
    ): TextInputEditText {
        val layout = TextInputLayout(this).apply {
            boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
            this.hint = hint
            // Keep field labels and helper text readable before the user taps a field.
            setDefaultHintTextColor(ColorStateList.valueOf(Color.rgb(82, 101, 123)))
            setHelperTextColor(ColorStateList.valueOf(Color.rgb(100, 116, 139)))
            setBoxCornerRadii(dp(12).toFloat(), dp(12).toFloat(), dp(12).toFloat(), dp(12).toFloat())
            helperText = helper
            setBoxStrokeColor(Color.rgb(160, 174, 192))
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
        layout.addView(edit, LinearLayout.LayoutParams(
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
        val settings = SettingsRepository(this).loadSettings()
        if (settings == null || settings.apiToken.isBlank() || settings.chatId.isBlank()) {
            Toast.makeText(this, "Сначала настройте адрес Google Apps Script и секрет подключения.", Toast.LENGTH_LONG).show()
            return
        }
        val fields = mapOf(
            "full_name" to fullName.text.toString(),
            "birth_date" to birthDate.text.toString(),
            "last_seen" to lastSeen.text.toString(),
            "location" to location.text.toString(),
            "description" to description.text.toString(),
            "applicant" to applicant.text.toString(),
            "contact" to contact.text.toString()
        )
        val files = attachments.toList()
        sendButton.isEnabled = false
        sendButton.text = "Отправляем…"
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { sendToServer(fields, files) }
            sendButton.isEnabled = true
            sendButton.text = "Отправить заявку"
            result.onSuccess { failedFiles ->
                val text = if (failedFiles == 0) {
                    "Заявка отправлена администратору"
                } else {
                    "Заявка отправлена, но не дошло файлов: $failedFiles. Администратор об этом знает."
                }
                Toast.makeText(this@KonturActivity, text, Toast.LENGTH_LONG).show()
                finish()
            }.onFailure { error ->
                Toast.makeText(this@KonturActivity, "Не удалось отправить: ${error.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    /** Sends the application and selected files through the shared Apps Script endpoint. */
    private fun sendToServer(fields: Map<String, String>, files: List<Uri>): Result<Int> {
        try {
            val settings = SettingsRepository(this).loadSettings()
                ?: throw IOException("Не настроено подключение Google Apps Script")
            val sizes = files.map { fileSize(it) }
            if (sizes.any { it > MAX_FILE_BYTES }) throw IOException("один файл может быть до 9 МБ")
            if (sizes.sum() > MAX_TOTAL_BYTES) throw IOException("все файлы вместе могут быть до 20 МБ")

            val jsonFiles = org.json.JSONArray()
            var actualTotalBytes = 0L
            files.forEachIndexed { index, uri ->
                val output = ByteArrayOutputStream()
                contentResolver.openInputStream(uri)?.use { input ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                } ?: throw IOException("не удалось прочитать вложение")
                actualTotalBytes += output.size().toLong()
                if (output.size().toLong() > MAX_FILE_BYTES || actualTotalBytes > MAX_TOTAL_BYTES) {
                    throw IOException("Размер вложений превышает допустимый лимит")
                }
                val mime = contentResolver.getType(uri) ?: "application/octet-stream"
                if (!(mime.startsWith("image/") || mime == "application/pdf")) {
                    throw IOException("Поддерживаются только фотографии и PDF")
                }
                val name = queryDisplayName(uri) ?: "attachment_${index + 1}"
                jsonFiles.put(JSONObject().put("name", name).put("mime_type", mime)
                    .put("data", Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)))
            }

            val payload = JSONObject().put("kind", "kontur").put("device_key", settings.chatId)
                .put("fields", JSONObject(fields)).put("files", jsonFiles)
            val request = Request.Builder().url(settings.apiToken)
                .post(okhttp3.RequestBody.create("application/json; charset=utf-8".toMediaTypeOrNull(), payload.toString()))
                .build()
            val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
                .callTimeout(5, TimeUnit.MINUTES).writeTimeout(3, TimeUnit.MINUTES)
                .readTimeout(3, TimeUnit.MINUTES).build()
            var response = client.newCall(request).execute()
            if (response.code in 301..303) {
                val redirect = response.header("Location")
                response.close()
                if (redirect.isNullOrBlank()) throw IOException("Google Apps Script не вернул адрес ответа")
                response = client.newCall(Request.Builder().url(redirect).get().build()).execute()
            }
            val failedFiles = response.use { result ->
                val text = result.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull()
                if (!result.isSuccessful || json == null || !json.optBoolean("ok")) {
                    throw IOException(json?.optString("error")?.takeIf { it.isNotBlank() }
                        ?: "ошибка сервера ${result.code}")
                }
                json.optInt("failed_files")
            }
            return Result.success(failedFiles)
        } catch (e: Exception) {
            return Result.failure(e)
        }
    }

    private fun queryDisplayName(uri: Uri): String? =
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    private fun fileSize(uri: Uri): Long =
        contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else 0L
        } ?: 0L

    private companion object {
        // Ограничения согласованы с Google Apps Script и лимитами отправки Telegram.
        const val MAX_FILE_BYTES = 9L * 1024 * 1024
        const val MAX_TOTAL_BYTES = 20L * 1024 * 1024
    }
}
