package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesManager
import com.example.data.repository.AppRepository
import com.example.data.repository.GeminiRepository
import com.example.data.repository.CloudSyncRepository
import com.example.data.repository.FirestoreSyncRepository
import com.example.ui.MainApp
import com.example.ui.PosViewModel
import com.example.ui.theme.MyApplicationTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    
    private val viewModel: PosViewModel by viewModels {
        object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val database = AppDatabase.getDatabase(applicationContext)
                val prefs = PreferencesManager(applicationContext)
                val repository = AppRepository(database, prefs)
                val cloudSyncRepository = CloudSyncRepository(repository)
                val firestoreSyncRepository = FirestoreSyncRepository(repository, applicationContext)
                val geminiRepository = GeminiRepository(prefs)
                return PosViewModel(repository, geminiRepository, cloudSyncRepository, firestoreSyncRepository) as T
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            viewModel.forceVerifyBcvRateOnEntry(applicationContext)
            viewModel.restoreOrRetrySupabaseSessionOnLaunch(applicationContext)
        }
        // Modo kiosco: al arrancar el telefono (o al abrir la app), si esta prendido, la app es
        // duena y la licencia esta vigente, se vuelve a entrar en kiosco sola. Sin eso el bloqueo
        // se pierde al reiniciar y el telefono queda con los botones del sistema andando.
        val kioscoAlArrancar = intent?.getBooleanExtra(
            com.example.admin.KioskBootReceiver.EXTRA_ENTRAR_KIOSCO,
            false
        ) == true
        if (kioscoAlArrancar || viewModel.prefs.kioskEnabled) {
            window.decorView.postDelayed({
                try {
                    val dpm = getSystemService(android.app.admin.DevicePolicyManager::class.java)
                    val esDueno = dpm?.isDeviceOwnerApp(packageName) == true
                    if (viewModel.prefs.kioskEnabled && esDueno && viewModel.prefs.isLicensed) {
                        dpm?.setLockTaskPackages(
                            com.example.admin.CajaposDeviceAdminReceiver.componente(this),
                            com.example.admin.AccesosKiosco.paquetesPermitidos(this)
                        )
                        startLockTask()
                    }
                } catch (_: Exception) {
                    // Si el telefono no lo permite, la app sigue normal; la salida esta en Ajustes.
                }
            }, 1500L)
        }

        // Modo kiosco nivel 1: si el dueno lo dejo configurado, se pide fijar la pantalla.
        // Android muestra su propia confirmacion; nunca se fuerza sin su OK.
        if (viewModel.prefs.kioskEnabled && viewModel.prefs.kioskPinOnStart && !kioscoAlArrancar) {
            window.decorView.postDelayed({
                try {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        startLockTask()
                    }
                } catch (_: Exception) {
                    // Si el telefono no lo permite, la app sigue normal; el aviso esta en Ajustes.
                }
            }, 1200L)
        }
        setContent {
            val appTheme by viewModel.appTheme.collectAsStateWithLifecycle()
            MyApplicationTheme(darkTheme = (appTheme == "DARK")) {
                // Pantalla de carga encima de la app: la app ya arranca detras, asi el tiempo de
                // carga no se suma. Se va con un fundido, sin salto desde la pantalla del sistema.
                var mostrandoArranque by remember { mutableStateOf(true) }
                LaunchedEffect(Unit) {
                    delay(1500)
                    mostrandoArranque = false
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        MainApp(viewModel)
                    }
                    AnimatedVisibility(
                        visible = mostrandoArranque,
                        exit = fadeOut(animationSpec = tween(durationMillis = 500))
                    ) {
                        com.example.ui.arranque.PantallaDeCarga(
                            sinAnimaciones = viewModel.sinAnimaciones.collectAsState().value
                        )
                    }
                }
            }
        }
    }
}
