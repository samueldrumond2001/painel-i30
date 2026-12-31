package br.i30.painel.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.i30.painel.AnaliseSonda
import br.i30.painel.Dado
import br.i30.painel.EstadoPainel
import br.i30.painel.Item
import br.i30.painel.Monitor
import br.i30.painel.Nivel
import br.i30.painel.Parecer
import br.i30.painel.Ponto
import br.i30.painel.Saude
import br.i30.painel.Sensor
import br.i30.painel.Sondas

@Composable
fun SondasPagina(e: EstadoPainel) {
    val sondas by Monitor.sondas.collectAsStateWithLifecycle()
    fun falta(d: Dado) = e.suportados != null && d.numero !in e.suportados
    val um = if (falta(Dado.SONDA1)) Parecer("--", "O carro não informa") else AnaliseSonda.primeira(sondas, e.dados[Dado.MALHA], e.agua?.valor)
    val dois = if (falta(Dado.SONDA2)) Parecer("--", "O carro não informa") else AnaliseSonda.segunda(sondas.dois)
    val mistura = Saude.avaliar(e, Monitor.prefs.limites(Sensor.AGUA)).first { it.item == Item.MISTURA }

    Column(Modifier.fillMaxSize().padding(top = 12.dp), Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(18.dp)) {
            Grafico(sondas, Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.width(380.dp).fillMaxHeight(), Arrangement.spacedBy(12.dp)) {
                CartaoSonda("Sonda 1", um.estado, "Comanda a mistura", um.detalhe, um.nivel, Modifier.weight(1f))
                CartaoSonda("Sonda 2", dois.estado, "Vigia o catalisador", dois.detalhe, dois.nivel, Modifier.weight(1f))
                CartaoSonda("Mistura", mistura.texto, mistura.recado, when {
                    mistura.valor == null -> "Correção da injeção"
                    mistura.valor > 5 -> "Injetando mais combustível"
                    mistura.valor < -5 -> "Injetando menos combustível"
                    else -> "Quase sem corrigir"
                }, if (mistura.valor == null) null else mistura.nivel, Modifier.weight(1f))
            }
        }
        BarraGravacao()
    }
}

@Composable
private fun CartaoSonda(nome: String, estado: String, papel: String, detalhe: String, nivel: Nivel?, modifier: Modifier) {
    val forma = RoundedCornerShape(14.dp)
    val atencao = nivel == Nivel.ATENCAO
    Column(
        modifier.fillMaxWidth().background(FundoCartao, forma).border(if (atencao) 3.dp else 1.5.dp, if (atencao) Cores.ambar else Cores.grade, forma).padding(horizontal = 20.dp),
        Arrangement.Center
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Texto(nome, 25, Modifier.weight(1f), forte = true)
            Texto(estado, 27, forte = true, maxLinhas = 1)
            if (nivel != null) Icone(if (atencao) Icones.ATENCAO else Icones.IDEAL, 27.dp, if (atencao) Cores.ambar else Color(0xFF5F94FF))
        }
        Texto(papel, 21, cor = Cores.gelo, maxLinhas = 1)
        Texto(detalhe, 21, cor = Cores.gelo, maxLinhas = 1)
    }
}

@Composable
private fun Grafico(s: Sondas, modifier: Modifier) {
    val forma = RoundedCornerShape(14.dp)
    val medidor = rememberTextMeasurer()
    Column(modifier.background(FundoCartao, forma).border(1.5.dp, Cores.grade, forma).padding(22.dp, 16.dp), Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(28.dp), Alignment.CenterVertically) {
            Legenda("Sonda 1, antes do catalisador", Cores.letra)
            Legenda("Sonda 2, depois", Cores.gelo)
            Texto("Volts em 10 s", 19, Modifier.weight(1f), cor = Cores.gelo, alinhar = TextAlign.End, maxLinhas = 1)
        }
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Tensão das duas sondas nos últimos 10 segundos" }) {
            val u = density
            val esq = 46 * u
            val alto = 12 * u
            val area = size.height - 2 * alto
            fun y(v: Float) = alto + area * (1f - v.coerceIn(0f, 1.1f) / 1.1f)
            for ((v, t) in listOf(1f to "1,0", .5f to "0,5", 0f to "0")) {
                drawLine(Cores.grade, Offset(esq, y(v)), Offset(size.width, y(v)), u)
                val r = medidor.measure(t, estilo(20, 24, Cores.letra))
                drawText(r, topLeft = Offset(esq - 10 * u - r.size.width, y(v) - r.size.height / 2f))
            }
            val fim = maxOf(s.um.lastOrNull()?.ms ?: 0L, s.dois.lastOrNull()?.ms ?: 0L)
            fun linha(p: List<Ponto>) = Path().apply {
                var antes: Long? = null
                for (x in p) {
                    val px = size.width - (size.width - esq) * (fim - x.ms) / Sondas.JANELA_MS
                    if (px < esq) continue
                    if (antes != null && x.ms - antes < 4000) lineTo(px, y(x.v)) else moveTo(px, y(x.v))
                    antes = x.ms
                }
            }
            val traco = Stroke(3.5f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawPath(linha(s.dois), Cores.gelo, style = traco)
            drawPath(linha(s.um), Cores.letra, style = traco)
        }
    }
}
