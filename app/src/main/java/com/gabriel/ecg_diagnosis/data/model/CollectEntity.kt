package com.gabriel.ecg_diagnosis.data.model

data class CollectEntity(
    val id: Int = 0,
    val filename: String,
    val path: String,
    val classification: String = "Não processado"
)