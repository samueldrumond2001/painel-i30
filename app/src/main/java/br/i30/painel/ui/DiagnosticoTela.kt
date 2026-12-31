package br.i30.painel.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.i30.painel.Monitor
import br.i30.painel.obd.ItemDiagnostico
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DiagnosticoTela(voltar: () -> Unit) {
    val contexto = LocalContext.current
    val escopo = rememberCoroutineScope()
    val linhas by Monitor.registro.ultimas.collectAsStateWithLifecycle()
    val itens = remember { mutableStateListOf<ItemDiagnostico>() }
    var recado by remember { mutableStateOf("Com o carro ligado, toque em Testar. O teste só lê, não altera nada no carro.") }
    var testando by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().padding(28.dp, 18.dp, 28.dp, 20.dp), Arrangement.spacedBy(16.dp)) {
        Cabecalho("Diagnóstico", voltar) {
            Botao(if (testando) "Testando..." else "Testar") {
                if (!testando) escopo.launch {
                    testando = true; itens.clear(); recado = "Consultando o carro..."
                    val ok = Monitor.diagnosticar { itens += it }
                    recado = if (ok) "Teste concluído. Toque em Salvar para guardar o registro." else "Sem conexão com o adaptador. Confira a tela de Ajustes."
                    testando = false
                }
            }
            Botao("Salvar") {
                val cabecalho = "Painel i30 ${Monitor.versao}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}\n" +
                    itens.joinToString("\n") { "${it.nome}: ${it.resultado}" }
                escopo.launch {
                    recado = runCatching { withContext(Dispatchers.IO) { Monitor.registro.salvar(contexto, cabecalho) } }
                        .fold({ "Registro salvo em $it" }, { "Não consegui salvar: ${it.message}" })
                }
            }
        }
        Texto(recado, 21)
        Row(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(20.dp)) {
            Cartao(Modifier.weight(1f).fillMaxHeight()) {
                Texto("Resultado", 24, forte = true)
                Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                    for (i in itens) Column { Texto(i.nome, 19, cor = Cores.gelo); Texto(i.resultado, 22, forte = true) }
                }
            }
            Cartao(Modifier.weight(1f).fillMaxHeight()) {
                Texto("Conversa com o OBD", 24, forte = true)
                val rolagem = rememberScrollState()
                LaunchedEffect(linhas.size, linhas.lastOrNull()) { rolagem.scrollTo(rolagem.maxValue) }
                Column(Modifier.verticalScroll(rolagem)) { for (l in linhas) Texto(l, 17, cor = Cores.risco) }
            }
        }
    }
}
