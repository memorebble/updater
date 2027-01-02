package io.github.memorebble.updater

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model: UpdaterViewModel by viewModels {
        viewModelFactory { initializer { UpdaterViewModel(application) } }
    }
    private val preview: LivePreview by viewModels {
        viewModelFactory { initializer { LivePreview(application) } }
    }
    private val askForNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        CheckWorker.schedule(this)
        if (savedInstanceState == null && Build.VERSION.SDK_INT >= 33) {
            askForNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { model.followWatch() }
        }
        setContent {
            val state by model.state.collectAsState()
            UpdaterScreen(
                state = state,
                preview = preview,
                onCheck = model::check,
                onInstall = model::install,
                onInstalled = model::setInstalled,
                onNotInstalled = model::setNotInstalled,
                onIncludeTests = model::setIncludeTests,
                onFindOfficial = model::findOfficial,
                onInstallOfficial = model::installOfficial,
                onForgetOfficial = model::forgetOfficial,
                onUpdateApp = model::updateApp,
                onPebbleApp = { PebbleApp.show(this) },
            )
        }
    }
}
