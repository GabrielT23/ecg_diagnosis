package com.gabriel.ecg_diagnosis

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.material3.Text
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.gabriel.ecg_diagnosis.presentation.navigation.SetupNavigation
import com.gabriel.ecg_diagnosis.presentation.theme.EcgDiagnosisTheme


class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Launcher para solicitar múltiplas permissões (READ + WRITE)
        val permissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { permissions ->
            // Aqui você pode reagir ao resultado se quiser; neste exemplo simples,
            // não fazemos ação adicional imediata.
        }

        // Se não for gerenciador de armazenamento (Android 11+), abrir tela de gerenciamento
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                // Usando toUri para formar "package:<your_package_name>"
                intent.data = "package:$packageName".toUri()
                startActivity(intent)
            }
        }

        // Solicitar permissões (READ e WRITE). Em Android 11+ a Settings screen é necessária
        // para MANAGE_EXTERNAL_STORAGE; mesmo assim, solicitamos READ/WRITE para compatibilidade.
        permissionLauncher.launch(
            arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            )
        )

        // Inicializa UI Compose (vai rodar independente do resultado das permissões; ajuste se necessário)
        setContent {
            EcgDiagnosisTheme {
                SetupNavigation()
            }
        }

    }
}


@Composable
fun Greeting(name: String, modifier: Modifier = Modifier) {
    Text(
        text = "Hello $name!",
        modifier = modifier
    )
}

@Preview(showBackground = true)
@Composable
fun GreetingPreview() {
    EcgDiagnosisTheme {
        Greeting("Android")
    }
}