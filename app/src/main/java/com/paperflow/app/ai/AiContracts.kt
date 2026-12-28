package com.paperflow.app.ai

/** Implementations will call an authenticated backend; never place provider secrets in the APK. */
interface DocumentAiService {
    suspend fun summarize(documentId: String): AiSummary
    suspend fun ask(documentId: String, question: String): AiAnswer
    suspend fun compare(leftDocumentId: String, rightDocumentId: String): AiComparison
}
data class AiSummary(val overview: String, val keyPoints: List<String>, val pageReferences: List<Int>)
data class AiAnswer(val answer: String, val pageReferences: List<Int>)
data class AiComparison(val summary: String, val changes: List<String>)
