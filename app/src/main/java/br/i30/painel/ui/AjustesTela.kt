package br.i30.painel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.i30.painel.Monitor
import br.i30.painel.Sensor

@Composable
fun Cabecalho(titulo: String, voltar: () -> Unit, extra: @Composable () -> Unit = {}) =
    Row(Modifier.fillMaxWidth().height(60.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
        Botao("Voltar", aoTocar = voltar)
        Texto(titulo, 30, Modifier.weight(1f), forte = true)
        extra()
    }

@Composable
fun Cartao(modifier: Modifier, conteudo: @Composable ColumnScope.() -> Unit) {
    val forma = RoundedCornerShape(14.dp)
    Column(modifier.background(Color(0xFF050B1F), forma).border(1.dp, Cores.grade, forma).padding(22.dp), Arrangement.spacedBy(14.dp), content = conteudo)
}

@Composable
fun AjustesTela(voltar: () -> Unit, trocarAdaptador: () -> Unit, demonstrar: () -> Unit, parar: () -> Unit, diagnostico: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(28.dp, 18.dp, 28.dp, 20.dp), Arrangement.spacedBy(16.dp)) {
        Cabecalho("Ajustes", voltar)
        Row(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(20.dp)) {
            Cartao(Modifier.weight(1f).fillMaxHeight()) {
                Texto("Limites de alerta", 26, forte = true)
                LimitesDe(Sensor.OLEO)
                Spacer(Modifier.height(6.dp))
                LimitesDe(Sensor.AGUA)
            }
            Cartao(Modifier.weight(1f).fillMaxHeight()) {
                Texto("Adaptador OBD", 26, forte = true)
                Texto(Monitor.prefs.destino?.let { "Usando: ${it.nome}" } ?: "Nenhum escolhido", 21, maxLinhas = 1)
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Botao("Trocar", Modifier.weight(1f), aoTocar = trocarAdaptador)
                    Botao("Parar leitura", Modifier.weight(1f), aoTocar = parar)
                }
                var som by remember { mutableStateOf(Monitor.prefs.som) }
                Opcao("Som do alerta", som) { som = !som; Monitor.prefs.som = som; if (som) Monitor.tocar() }
                var boot by remember { mutableStateOf(Monitor.prefs.iniciarAoLigar) }
                Opcao("Iniciar junto com a multimídia", boot) { boot = !boot; Monitor.prefs.iniciarAoLigar = boot }
                var arrastar by remember { mutableStateOf(Monitor.prefs.arrastar) }
                Opcao("Arrastar para trocar de tela", arrastar) { arrastar = !arrastar; Monitor.prefs.arrastar = arrastar }
                var sempre by remember { mutableStateOf(Monitor.prefs.gravarSempre) }
                Opcao("Gravar toda rodagem sozinho", sempre) { sempre = !sempre; Monitor.prefs.gravarSempre = sempre }
                var drive by remember { mutableStateOf(Monitor.prefs.enviarAoDrive) }
                Opcao("Enviar rodagens para", drive, "Google Drive", "Perguntar") { drive = !drive; Monitor.prefs.enviarAoDrive = drive }
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Botao("Diagnóstico", Modifier.weight(1f), aoTocar = diagnostico)
                    Botao("Demonstração", Modifier.weight(1f), aoTocar = demonstrar)
                }
            }
        }
    }
}

@Composable
private fun LimitesDe(s: Sensor) {
    var versao by remember { mutableIntStateOf(0) }
    val l = remember(versao) { Monitor.prefs.limites(s) }
    fun mudar(atencao: Int, critico: Int) { Monitor.prefs.salvarLimites(s, atencao, critico); versao++ }
    Texto(s.nome, 22, forte = true)
    Passo("Atenção", l.atencao, { mudar(l.atencao - 1, l.critico) }) { mudar(l.atencao + 1, l.critico) }
    Passo("Crítico", l.critico, { mudar(l.atencao, l.critico - 1) }) { mudar(l.atencao, l.critico + 1) }
}

@Composable
private fun Passo(nome: String, valor: Int, menos: () -> Unit, mais: () -> Unit) =
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Texto(nome, 21, Modifier.weight(1f))
        Botao("−", Modifier.width(72.dp), tam = 28, aoTocar = menos)
        Texto("$valor °C", 26, Modifier.width(104.dp), numero = true, alinhar = TextAlign.Center)
        Botao("+", Modifier.width(72.dp), tam = 28, aoTocar = mais)
    }

@Composable
private fun Opcao(nome: String, ligado: Boolean, sim: String = "Ligado", nao: String = "Desligado", trocar: () -> Unit) =
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Texto(nome, 21, Modifier.weight(1f))
        Botao(if (ligado) sim else nao, Modifier.width(186.dp), altura = 50.dp, fundo = if (ligado) Cores.luz else Cores.botao, cor = if (ligado) Color.White else Cores.letra, aoTocar = trocar)
    }
