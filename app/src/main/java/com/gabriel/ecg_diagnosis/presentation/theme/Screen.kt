package com.gabriel.ecg_diagnosis.presentation.theme

import android.net.Uri

sealed class Screen(val route: String) {
    object FileList : Screen("fileList")
    object Process : Screen("process/{encodedUri}") {
        fun createRoute(uri: Uri): String {
            return "process/${Uri.encode(uri.toString())}"
        }
    }
    object Results : Screen("results")
    object ResultDetail : Screen("resultDetail/{resultId}") {
        fun createRoute(resultId: Long) = "resultDetail/$resultId"
    }
    object Settings : Screen("settings")
}