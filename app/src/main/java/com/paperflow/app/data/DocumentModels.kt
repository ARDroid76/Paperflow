package com.paperflow.app.data

/** Stable app-level models; PDF engine-specific types must not leak into domain code. */
data class PdfDocumentRecord(val id: String, val uri: String, val displayName: String, val pageCount: Int, val lastOpenedEpochMillis: Long)
data class AnnotationRecord(val id: String, val documentId: String, val pageIndex: Int, val kind: AnnotationKind, val text: String?, val colorArgb: Long, val boundsJson: String)
enum class AnnotationKind { HIGHLIGHT, UNDERLINE, NOTE, INK }
data class PdfComparisonResult(val leftDocumentId: String, val rightDocumentId: String, val changes: List<PdfChange>)
data class PdfChange(val pageLeft: Int?, val pageRight: Int?, val kind: ChangeKind, val excerpt: String)
enum class ChangeKind { ADDED, REMOVED, MODIFIED }
