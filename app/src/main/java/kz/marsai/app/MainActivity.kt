package kz.marsai.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class ChatLine(val text: String, val fromUser: Boolean)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MarsApp() }
    }
}

@Composable
fun MarsApp() {
    var apiKey by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val messages = remember { mutableStateListOf(ChatLine("Привет! Я Mars AI. Добавь API-ключ Gemini в настройках, и сможем общаться.", false)) }
    val scope = rememberCoroutineScope()

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Color(0xFF8B7CFF), background = Color(0xFF10111A),
        surface = Color(0xFF1A1B28), onSurface = Color(0xFFF2F1FA)
    )) {
        Column(Modifier.fillMaxSize().background(Color(0xFF10111A)).padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("MARS AI", color = Color(0xFFB7AFFF), fontSize = 25.sp)
                    Text("Твой личный помощник", color = Color.LightGray, fontSize = 12.sp)
                }
                TextButton(onClick = { showSettings = true }) { Text("Настройки") }
            }
            Spacer(Modifier.height(12.dp))
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(messages) { msg ->
                    Column(Modifier.fillMaxWidth(), horizontalAlignment =
                        if (msg.fromUser) androidx.compose.ui.Alignment.End else androidx.compose.ui.Alignment.Start) {
                        Surface(color = if (msg.fromUser) Color(0xFF38305F) else Color(0xFF202231),
                            shape = RoundedCornerShape(16.dp)) {
                            Text(msg.text, Modifier.padding(12.dp), color = Color.White)
                        }
                    }
                }
                if (busy) item { Text("Mars AI думает…", color = Color.LightGray) }
            }
            if (error.isNotBlank()) Text(error, color = Color(0xFFFF8A8A), fontSize = 12.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f),
                    placeholder = { Text("Напиши сообщение…") }, enabled = !busy, maxLines = 4)
                Button(onClick = {
                    val prompt = input.trim()
                    if (prompt.isNotEmpty() && !busy) {
                        messages.add(ChatLine(prompt, true)); input = ""; error = ""; busy = true
                        scope.launch {
                            try { messages.add(ChatLine(callGemini(apiKey, messages.dropLast(1), prompt), false)) }
                            catch (e: Exception) { error = e.message ?: "Не удалось получить ответ" }
                            finally { busy = false }
                        }
                    }
                }, enabled = !busy && input.isNotBlank()) { Text("➤") }
            }
        }
        if (showSettings) {
            AlertDialog(onDismissRequest = { showSettings = false },
                title = { Text("Подключение ИИ") },
                text = {
                    Column {
                        Text("Бесплатный ключ Gemini можно получить в Google AI Studio. Ключ хранится только в памяти приложения до его закрытия.")
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value = apiKey, onValueChange = { apiKey = it },
                            label = { Text("Gemini API key") }, singleLine = true)
                    }
                },
                confirmButton = { TextButton(onClick = { showSettings = false }) { Text("Сохранить") } },
                dismissButton = { TextButton(onClick = { apiKey = ""; showSettings = false }) { Text("Очистить") } })
        }
    }
}

suspend fun callGemini(key: String, history: List<ChatLine>, prompt: String): String = withContext(Dispatchers.IO) {
    require(key.isNotBlank()) { "Сначала добавь Gemini API-ключ в Настройках." }
    val parts = JSONArray()
    history.takeLast(12).forEach { line ->
        parts.put(JSONObject().put("role", if (line.fromUser) "user" else "model")
            .put("parts", JSONArray().put(JSONObject().put("text", line.text))))
    }
    parts.put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt))))
    val body = JSONObject().put("contents", parts).toString()
        .toRequestBody("application/json".toMediaType())
    val request = Request.Builder()
        .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=$key")
        .post(body).build()
    OkHttpClient().newCall(request).execute().use { response ->
        val raw = response.body?.string().orEmpty()
        if (!response.isSuccessful) error("Gemini: HTTP ${response.code}. Проверь ключ или лимит.")
        val json = JSONObject(raw)
        json.getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
    }
}
