package br.i30.painel.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import br.i30.painel.EstadoPainel
import br.i30.painel.Fase
import br.i30.painel.Limites
import br.i30.painel.Monitor
import br.i30.painel.Saude
import br.i30.painel.Sensor
import kotlinx.coroutines.launch

private val PAGINAS = listOf("Temperaturas", "Motor", "Sondas", "Análise")

/** Muitas voltas das mesmas telas: da para arrastar sempre, para qualquer lado. */
const val TOTAL_PAGINAS = 4000
const val PAGINA_INICIAL = 2000

@Composable
fun PrincipalTela(e: EstadoPainel, pager: PagerState, limites: (Sensor) -> Limites, acoes: AcoesPainel) {
    val escopo = rememberCoroutineScope()
    val atual = pager.targetPage.mod(PAGINAS.size)
    fun ir(n: Int) {
        val passo = when (val d = n - atual) { 3 -> -1; -3 -> 1; else -> d }
        if (passo != 0) escopo.launch { pager.animateScrollToPage(pager.targetPage + passo) }
    }
    // O alerta critico precisa aparecer inteiro, esteja em que tela estiver.
    LaunchedEffect(e.critico != null) { if (e.critico != null) ir(0) }
    DisposableEffect(pager.settledPage) {
        Monitor.telaSondas = pager.settledPage.mod(PAGINAS.size) >= 2
        onDispose { Monitor.telaSondas = false }
    }
    val agua = limites(Sensor.AGUA)
    val avisos = Saude.avisos(e, agua)

    Column(Modifier.fillMaxSize().padding(top = 18.dp, bottom = 20.dp)) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 28.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Texto("i30 2.0", 28, forte = true)
            val aceso = e.fase == Fase.LENDO || e.fase == Fase.DEMO
            Canvas(Modifier.padding(start = 6.dp).size(14.dp)) { drawCircle(if (aceso) Cores.luz else Cores.apagado) }
            Texto(situacao(e.fase), 20, Modifier.weight(1f), maxLinhas = 1)
            PAGINAS.forEachIndexed { i, nome ->
                val aqui = i == atual
                val rotulo = if (i == 1 && avisos > 0) "Motor: $avisos " + (if (avisos == 1) "aviso" else "avisos") else nome
                Botao(
                    rotulo, altura = 52.dp, tam = 20, fundo = if (aqui) Cores.luz else Cores.botao, cor = if (aqui) Color.White else Cores.letra,
                    borda = if (aqui) Cores.luz else if (i == 1 && avisos > 0) Cores.ambar else Cores.grade
                ) { ir(i) }
            }
            if (e.fase == Fase.DEMO) Botao("Parar demonstração", altura = 52.dp, tam = 20, aoTocar = acoes.pararDemo)
            else Botao("Ajustes", altura = 52.dp, tam = 20, aoTocar = acoes.ajustes)
        }
        HorizontalPager(
            pager, Modifier.fillMaxWidth().weight(1f), reverseLayout = true, // arrastar para a direita mostra a proxima
            userScrollEnabled = Monitor.prefs.arrastar, key = { it },
            // Basta um arrasto curto, mesmo devagar: quem dirige nao vai atravessar a tela com o dedo.
            flingBehavior = PagerDefaults.flingBehavior(pager, snapPositionalThreshold = .12f)
        ) { p ->
            Box(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
                when (p.mod(PAGINAS.size)) {
                    0 -> TemperaturasPagina(e, limites, acoes)
                    1 -> MotorPagina(e, agua, { ir(2) }) { ir(3) }
                    2 -> SondasPagina(e)
                    else -> AnalisePagina(e)
                }
            }
        }
    }
    if (e.critico != null) BordaPiscando()
}

private fun situacao(f: Fase) = when (f) {
    Fase.SEM_ADAPTADOR -> "Sem OBD"
    Fase.SEM_PERMISSAO, Fase.BLUETOOTH_DESLIGADO -> "Sem Bluetooth"
    Fase.PARADO -> "Leitura parada"
    Fase.CONECTANDO -> "Conectando ao OBD"
    Fase.PROCURANDO_CARRO -> "Procurando o carro"
    Fase.AGUARDANDO_CARRO -> "Aguardando o carro ligar"
    Fase.LENDO -> "OBD conectado"
    Fase.DEMO -> "Valores simulados"
}
