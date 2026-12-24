package com.mersad.gold.domain

data class AnalysisRecord(
    val id: Long,
    val createdAt: String,
    val mode: String,
    val status: String,
    val total: String?,
    val snapshotJson: String
)
