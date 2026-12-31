package br.i30.painel.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.i30.painel.Fase
import br.i30.painel.Monitor
import br.i30.painel.MonitorService
import kotlinx.coroutines.delay

private enum class Tela { CONEXAO, PAINEL, AJUSTES, DIAGNOSTICO }

class MainActivity : ComponentActivity() {
    private var podeBluetooth by mutableStateOf(false)

    private val permissoes: Array<String>
        get() = buildList {
            if (Build.VERSION.SDK_INT >= 31) { add(Manifest.permission.BLUETOOTH_CONNECT); add(Manifest.permission.BLUETOOTH_SCAN) }
            else add(Manifest.permission.ACCESS_FINE_LOCATION) // exigida ate o Android 11 para procurar aparelhos
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.toTypedArray()

    private val pedido = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        conferirPermissao()
        if (Monitor.prefs.destino != null) ligar()
    }

    private fun faltaPermissao() = permissoes.any { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }

    private fun conferirPermissao() {
        podeBluetooth = Build.VERSION.SDK_INT < 31 ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    }

    private fun ligar(reiniciar: Boolean = false) {
        if (reiniciar) Monitor.reiniciar() else Monitor.iniciar()
        MonitorService.ligar(this)
    }

    private fun abrirBluetooth() {
        runCatching { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
            .onFailure { runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        conferirPermissao()
        setContent {
            val estado by Monitor.estado.collectAsStateWithLifecycle()
            // Se o servico ja esta lendo (app reaberto), vai direto ao painel.
            var tela by rememberSaveable { mutableStateOf(if (Monitor.estado.value.agua != null) Tela.PAINEL else Tela.CONEXAO) }
            val pager = rememberPagerState(PAGINA_INICIAL) { TOTAL_PAGINAS }
            var escolhendo by rememberSaveable { mutableStateOf(Monitor.prefs.destino == null) }
            BackHandler(tela == Tela.AJUSTES || tela == Tela.DIAGNOSTICO) { tela = if (tela == Tela.DIAGNOSTICO) Tela.AJUSTES else Tela.PAINEL }
            LaunchedEffect(tela, escolhendo, estado.fase, estado.agua != null) {
                if (tela == Tela.CONEXAO && !escolhendo && estado.fase == Fase.LENDO && estado.agua != null) {
                    delay(1200) // da tempo de ver que as tres etapas deram certo
                    tela = Tela.PAINEL
                }
                if (tela == Tela.PAINEL && estado.fase == Fase.SEM_ADAPTADOR) {
                    delay(600) // a demonstracao leva um instante para comecar
                    escolhendo = true
                    tela = Tela.CONEXAO
                }
            }
            val demonstrar = { Monitor.demonstrar(); tela = Tela.PAINEL }
            Raiz {
                when (tela) {
                    Tela.CONEXAO -> ConexaoTela(
                        estado, escolhendo, podeBluetooth,
                        pedirPermissao = { pedido.launch(permissoes) },
                        abrirBluetooth = ::abrirBluetooth,
                        escolher = { Monitor.prefs.destino = it; escolhendo = false; ligar(reiniciar = true) },
                        trocar = { escolhendo = true },
                        tentar = { ligar() },
                        demonstrar = demonstrar,
                        abrirPainel = { tela = Tela.PAINEL }
                    )
                    Tela.PAINEL -> PrincipalTela(estado, pager, Monitor.prefs::limites, AcoesPainel(
                        ajustes = { tela = Tela.AJUSTES },
                        pararDemo = { if (Monitor.prefs.destino == null) Monitor.parar() else ligar(reiniciar = true) },
                        retomar = { ligar() },
                        permitir = { pedido.launch(permissoes) },
                        abrirBluetooth = ::abrirBluetooth,
                        silenciar = Monitor::silenciar,
                        reativarSom = Monitor::reativarSom
                    ))
                    Tela.AJUSTES -> AjustesTela(
                        voltar = { tela = Tela.PAINEL },
                        trocarAdaptador = { escolhendo = true; tela = Tela.CONEXAO },
                        demonstrar = demonstrar,
                        parar = { Monitor.parar(); MonitorService.desligar(this); tela = Tela.PAINEL },
                        diagnostico = { tela = Tela.DIAGNOSTICO }
                    )
                    Tela.DIAGNOSTICO -> DiagnosticoTela { tela = Tela.AJUSTES }
                }
            }
        }
        if (savedInstanceState == null) when {
            faltaPermissao() -> pedido.launch(permissoes)
            Monitor.prefs.destino != null -> ligar()
        }
    }

    override fun onStart() { super.onStart(); Monitor.telaVisivel = true; conferirPermissao() }

    override fun onStop() { super.onStop(); Monitor.telaVisivel = false }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}
