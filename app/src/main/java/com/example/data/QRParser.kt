package com.example.data

import org.json.JSONObject
import java.util.Locale

data class QRResult(val sku: String, val code: String)

object QRParser {
    fun parse(text: String): QRResult? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null

        return try {
            val json = JSONObject(trimmed)
            if (!json.has("sku") || json.isNull("sku") || !json.has("code") || json.isNull("code")) {
                return null
            }

            val rawSku = json.optString("sku", "").trim().uppercase(Locale.ROOT)
            val rawCode = json.optString("code", "").trim().uppercase(Locale.ROOT)

            if (rawSku.isEmpty() || rawCode.isEmpty() || rawSku == "NULL" || rawCode == "NULL") {
                null
            } else {
                QRResult(sku = rawSku, code = rawCode)
            }
        } catch (e: Exception) {
            null
        }
    }
}
