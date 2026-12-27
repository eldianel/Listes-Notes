package com.eldianel.listesnotes

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eldianel.listesnotes.ui.AppTheme
import com.eldianel.listesnotes.ui.CertificateDialog
import com.eldianel.listesnotes.ui.ColorsScreen
import com.eldianel.listesnotes.ui.EditorScreen
import com.eldianel.listesnotes.ui.HomeScreen
import com.eldianel.listesnotes.ui.InfoScreen
import com.eldianel.listesnotes.ui.LocalSettings
import com.eldianel.listesnotes.ui.NasScreen
import com.eldianel.listesnotes.ui.SecurityKeyDialog
import com.eldianel.listesnotes.ui.SettingsScreen
import com.eldianel.listesnotes.ui.UnlockDialog

class MainActivity : FragmentActivity() {
    val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { Root(vm) }
    }

    override fun onStart() {
        super.onStart()
        vm.onForeground()
    }

    override fun onStop() {
        super.onStop()
        vm.onBackground()
    }
}

@Composable
private fun Root(vm: MainViewModel) {
    val settings by vm.settings.settings.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    CompositionLocalProvider(LocalSettings provides settings) {
        AppTheme(settings) {
            Surface(Modifier.fillMaxSize()) {
                Box {
                    when (vm.screen) {
                        Screen.HOME -> HomeScreen(vm)
                        Screen.EDITOR -> vm.editor?.let { EditorScreen(vm, it) }
                        Screen.SETTINGS -> SettingsScreen(vm)
                        Screen.NAS -> NasScreen(vm)
                        Screen.COLORS -> ColorsScreen(vm)
                        Screen.INFO -> InfoScreen(vm)
                    }
                    vm.unlock?.let { UnlockDialog(vm, it) }
                    vm.securityKey?.let { SecurityKeyDialog(it, vm::securityKeySeen) }
                    CertificateDialog(vm)
                    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(bottom = 76.dp))
                }
            }
        }
    }
}
