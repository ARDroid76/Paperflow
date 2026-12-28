package com.paperflow.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.security.MessageDigest

/** Stores annotation metadata separately from the source PDF. Original PDF bytes are never modified. */
class AnnotationStore(context: Context) {
    private val prefs = context.getSharedPreferences("paperflow_annotations_v1", Context.MODE_PRIVATE)

    fun getForDocument(documentId: String): List<AnnotationRecord> {
        val raw = prefs.getString(key(documentId), null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    add(AnnotationRecord(
                        id = item.getString("id"), documentId = documentId,
                        pageIndex = item.getInt("pageIndex"),
                        kind = AnnotationKind.valueOf(item.getString("kind")),
                        text = item.optString("text").takeIf(String::isNotBlank),
                        colorArgb = item.optLong("colorArgb", 0xFFFFE082),
                        boundsJson = item.optString("boundsJson", "{}")
                    ))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun addNote(documentId: String, pageIndex: Int, text: String): Boolean {
        if (text.isBlank()) return false
        return save(documentId, getForDocument(documentId) + AnnotationRecord(
            id = UUID.randomUUID().toString(), documentId = documentId,
            pageIndex = pageIndex, kind = AnnotationKind.NOTE, text = text.trim(),
            colorArgb = 0xFFFFE082, boundsJson = "{}"
        ))
    }

    fun addHighlight(documentId: String, pageIndex: Int, boundsJson: String): Boolean {
        if (boundsJson.isBlank()) return false
        return save(documentId, getForDocument(documentId) + AnnotationRecord(
            id = UUID.randomUUID().toString(), documentId = documentId,
            pageIndex = pageIndex, kind = AnnotationKind.HIGHLIGHT, text = null,
            colorArgb = 0x66FFEB3B, boundsJson = boundsJson
        ))
    }

    private fun save(documentId: String, records: List<AnnotationRecord>): Boolean {
        val array = JSONArray()
        records.forEach { record ->
            array.put(JSONObject().apply {
                put("id", record.id); put("pageIndex", record.pageIndex)
                put("kind", record.kind.name); put("text", record.text ?: "")
                put("colorArgb", record.colorArgb); put("boundsJson", record.boundsJson)
            })
        }
        return prefs.edit().putString(key(documentId), array.toString()).commit()
    }

    private fun key(documentId: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(documentId.toByteArray())
        val stableId = digest.take(16).joinToString("") { "%02x".format(it) }
        return "doc_$stableId"
    }
}
