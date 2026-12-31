package br.i30.painel.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.i30.painel.Monitor
import kotlinx.coroutines.delay
import java.io.File

private fun minutos(s: Int) = "%02d:%02d".format(s / 60, s % 60)

/** Gravar e enviar, igual nas telas Sondas e Analise. */
@Composable
fun BarraGravacao() {
    val g by Monitor.gravacao.collectAsStateWithLifecycle()
    val contexto = LocalContext.current
    val forma = RoundedCornerShape(14.dp)
    var agora by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var escolhendo by remember { mutableStateOf(false) }
    LaunchedEffect(g.inicio) { while (g.inicio != null) { agora = SystemClock.elapsedRealtime(); delay(500) } }
    LaunchedEffect(g.recado) { if (g.recado != null) { delay(8000); Monitor.recadoGravacao(null) } }
    BackHandler(escolhendo) { escolhendo = false }
    LaunchedEffect(escolhendo) { if (escolhendo) { delay(15_000); escolhendo = false } }
    fun mandar(quais: List<File>) { escolhendo = false; Monitor.recadoGravacao(enviar(contexto, quais, Monitor.prefs.enviarAoDrive)) }

    Row(
        Modifier.fillMaxWidth().height(120.dp).background(FundoCartao, forma).border(1.5.dp, Cores.grade, forma).padding(horizontal = 24.dp),
        Arrangement.spacedBy(20.dp), Alignment.CenterVertically
    ) {
        if (escolhendo) {
            Column(Modifier.weight(1f)) {
                Texto("Enviar quais rodagens?", 25, forte = true)
                if (g.inicio != null) Texto("A de agora só entra depois de parar a gravação", 20, cor = Cores.gelo, maxLinhas = 1)
            }
            Botao("Voltar", Modifier.width(150.dp), 80.dp, 25) { escolhendo = false }
            Botao("Só a última", Modifier.width(230.dp), 80.dp, 25) { mandar(g.arquivos.take(1)) }
            if (g.arquivos.size > 1) Botao("Todas as ${g.arquivos.size}", Modifier.width(230.dp), 80.dp, 25, Cores.luz, Color.White) { mandar(g.arquivos) }
            return@Row
        }
        val gravando = g.inicio != null
        val tom = if (gravando) Cores.alerta else Cores.luz
        Botao(if (gravando) "Parar gravação" else "Gravar rodagem", Modifier.width(290.dp), 80.dp, 25, tom, Color.White, tom) {
            if (gravando) Monitor.pararGravacao() else Monitor.gravar()
        }
        val guardadas = when (val n = g.arquivos.size) { 0 -> "Nenhuma rodagem guardada"; 1 -> "1 rodagem guardada, com relatório"; else -> "$n rodagens guardadas, com relatório" }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Texto(when {
                gravando -> "Gravando " + minutos(((agora - (g.inicio ?: agora)).coerceAtLeast(0) / 1000).toInt())
                g.recado != null -> g.recado!!
                g.ultima != null -> "Última rodagem: " + minutos(g.ultima!!.segundos)
                else -> "Pronto para gravar"
            }, 25, forte = true, alinhar = TextAlign.Center, maxLinhas = 2)
            Texto(when {
                gravando -> g.recado ?: if (g.automatica) "Começou sozinha e para com o motor" else guardadas
                g.arquivos.isEmpty() && Monitor.prefs.gravarSempre -> "Começa sozinha com o motor ligado"
                else -> guardadas
            }, 20, cor = Cores.gelo, alinhar = TextAlign.Center, maxLinhas = 1)
        }
        Botao("Enviar para a nuvem", Modifier.width(290.dp), 80.dp, 25, Cores.luz, Color.White) {
            when {
                g.arquivos.isEmpty() -> Monitor.recadoGravacao(if (gravando) "Pare a gravação antes de enviar" else "Grave uma rodagem primeiro")
                g.arquivos.size == 1 && !gravando -> mandar(g.arquivos)
                else -> escolhendo = true
            }
        }
    }
}

private const val DRIVE = "com.google.android.apps.docs"

/** Entrega os arquivos ao app escolhido; quem faz o envio, com a conta do usuario, e ele. */
private fun enviar(c: Context, quais: List<File>, drive: Boolean): String {
    val uris = quais.mapNotNull { f -> runCatching { FileProvider.getUriForFile(c, c.packageName + ".arquivos", f) }.getOrNull() }.ifEmpty { return "Não achei o arquivo da rodagem" }
    val envio = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).setType("text/csv").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    if (uris.size == 1) envio.putExtra(Intent.EXTRA_STREAM, uris[0]).putExtra(Intent.EXTRA_SUBJECT, quais[0].name)
    else envio.putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList<Uri>(uris))
    envio.clipData = ClipData.newRawUri("rodagem", uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
    if (drive) try {
        c.startActivity(Intent(envio).setPackage(DRIVE))
        return "No Drive, escolha a pasta e toque em Salvar"
    } catch (_: ActivityNotFoundException) { }
    return try {
        c.startActivity(Intent.createChooser(envio, "Enviar rodagem"))
        if (drive) "Google Drive não encontrado, escolha outro app" else "Escolha por onde enviar"
    } catch (_: ActivityNotFoundException) { "Nenhum app para enviar. A cópia está na pasta Download" }
}
