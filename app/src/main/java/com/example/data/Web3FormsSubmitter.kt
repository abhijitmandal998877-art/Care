package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

object Web3FormsSubmitter {
    private val client = OkHttpClient()

    suspend fun submitForm(
        name: String,
        email: String,
        message: String,
        accessKey: String = "dff5d0db-ba49-4936-b7b3-7911641705e1"
    ): Result<String> {
        return withContext(Dispatchers.IO) {
            try {
                val jsonString = """
                    {
                        "access_key": "$accessKey",
                        "name": "${name.escapeJson()}",
                        "email": "${email.escapeJson()}",
                        "message": "${message.escapeJson()}"
                    }
                """.trimIndent()

                val body = jsonString.toRequestBody("application/json; charset=utf-8".toMediaType())
                val request = Request.Builder()
                    .url("https://api.web3forms.com/submit")
                    .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/114.0.0.0 Mobile Safari/537.36")
                    .addHeader("Accept", "application/json")
                    .addHeader("Origin", "https://api.web3forms.com")
                    .post(body)
                    .build()

                client.newCall(request).execute().use { response ->
                    val respBody = response.body?.string() ?: ""
                    if (response.isSuccessful) {
                        Result.success(respBody)
                    } else {
                        Result.failure(Exception("Server returned ${response.code}: $respBody"))
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    private fun String.escapeJson(): String {
        return this.replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
    }
}
