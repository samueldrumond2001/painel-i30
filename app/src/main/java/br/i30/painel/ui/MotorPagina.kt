package br.i30.painel.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.i30.painel.Avaliacao
import br.i30.painel.Codigos
import br.i30.painel.EstadoPainel
import br.i30.painel.Item
import br.i30.painel.Limites
import br.i30.painel.Nivel
import br.i30.painel.Saude
import kotlin.math.cos
import kotlin.math.sin

val FundoCartao = Color(0xFF050B1F)

@Composable
fun MotorPagina(e: EstadoPainel, agua: Limites, verSondas: () -> Unit, verAnalise: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(top = 12.dp), Arrangement.spacedBy(16.dp)) {
        for (linha in Saude.avaliar(e, agua).chunked(3)) Row(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(18.dp)) {
            for (a in linha) CartaoMotor(a, Saude.zonas(a.item, agua), Modifier.weight(1f).fillMaxHeight(), if (a.item == Item.MISTURA) verSondas else null)
        }
        FaixaFalhas(e, verAnalise)
    }
}

@Composable
private fun CartaoMotor(a: Avaliacao, zonas: List<Pair<Float, Nivel>>, modifier: Modifier, abrir: (() -> Unit)?) {
    val forma = RoundedCornerShape(14.dp)
    val critico = a.nivel == Nivel.CRITICO
    val cor = if (critico) Color.White else Cores.letra
    Box(
        modifier.clip(forma).background(if (critico) Cores.alerta else FundoCartao)
            .border(if (a.nivel == Nivel.IDEAL) 1.5.dp else 3.dp, when (a.nivel) { Nivel.CRITICO -> Color.White; Nivel.ATENCAO -> Cores.ambar; else -> Cores.grade }, forma)
            .let { if (abrir != null) it.clickable(role = Role.Button, onClickLabel = "Ver as sondas", onClick = abrir) else it }
            .padding(start = 14.dp, end = 12.dp)
    ) {
        Row(Modifier.fillMaxSize(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            MiniMostrador(a, zonas, Modifier.size(172.dp))
            Column(Modifier.weight(1f)) {
                Texto(a.item.nome, 25, cor = cor, forte = true, maxLinhas = 1)
                Texto(a.texto, 56, linha = 66, cor = cor, numero = true, maxLinhas = 1)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    val (icone, tom) = when {
                        a.valor == null -> null
                        a.nivel == Nivel.CRITICO -> Icones.CRITICO to Color.White
                        a.nivel == Nivel.ATENCAO -> Icones.ATENCAO to Cores.ambar
                        else -> Icones.IDEAL to Color(0xFF5F94FF)
                    } ?: (null to cor)
                    if (icone != null) Icone(icone, 24.dp, tom)
                    Texto(a.recado, 21, cor = cor, forte = true, maxLinhas = 1)
                }
            }
        }
        if (abrir != null) Texto("Ver sondas ›", 20, Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 10.dp), cor = Cores.gelo, forte = true)
    }
}

@Composable
private fun MiniMostrador(a: Avaliacao, zonas: List<Pair<Float, Nivel>>, modifier: Modifier) {
    val i = a.item
    val critico = a.nivel == Nivel.CRITICO
    val aro = if (critico) Color(0xFFFF8A80) else Cores.luz
    fun grau(v: Float) = 150f + 240f * (v.coerceIn(i.min, i.max) - i.min) / (i.max - i.min)
    val g by animateFloatAsState(a.valor?.let(::grau) ?: 150f, spring(stiffness = 120f), label = i.nome)
    Canvas(modifier) {
        val c = center
        val r = size.minDimension / 2 - density
        fun ponto(graus: Float, raio: Float): Offset {
            val x = Math.toRadians(graus.toDouble())
            return Offset(c.x + raio * cos(x).toFloat(), c.y + raio * sin(x).toFloat())
        }
        val miolo = if (critico) Cores.alertaEscuro else Color(0xFF04070F)
        drawCircle(Brush.radialGradient(0f to miolo, .4f to miolo, 1f to if (critico) Cores.alerta else if (a.valor != null) Color(0xFF0B2474) else Color(0xFF071230), center = c, radius = r), r, c)
        drawCircle(aro, r, c, style = Stroke(1.5f * density))
        val ra = r * .92f
        val canto = c - Offset(ra, ra)
        drawArc(aro.copy(alpha = .16f), 150f, 240f, false, canto, Size(2 * ra, 2 * ra), style = Stroke(12 * density))
        var de = i.min
        for ((ate, nivel) in zonas) {
            val tom = when (nivel) { Nivel.CRITICO -> if (critico) Color.White else Cores.limite; Nivel.ATENCAO -> Cores.ambar; Nivel.FRIO -> Cores.gelo; Nivel.IDEAL -> Cores.luz }
            drawArc(tom, grau(de) + 1.2f, grau(ate) - grau(de) - 2.4f, false, canto, Size(2 * ra, 2 * ra), style = Stroke(5 * density))
            de = ate
        }
        var v = i.min
        while (v <= i.max + .001f) {
            drawLine(if (a.valor != null) Cores.risco else Cores.apagado, ponto(grau(v), r * .85f), ponto(grau(v), r * .75f), 2.2f * density)
            v += i.passo
        }
        if (a.valor != null) rotate(g, c) {
            val tom = if (critico) Color.White else Cores.ponteiro
            val p = Path().apply {
                moveTo(c.x, c.y - 4 * density); lineTo(c.x + r * .83f, c.y - density); lineTo(c.x + r * .83f, c.y + density); lineTo(c.x, c.y + 4 * density); close()
            }
            drawPath(p, tom.copy(alpha = .22f), style = Stroke(6 * density))
            drawPath(p, tom)
        }
        drawCircle(Color(0xFF05070D), r * .13f, c)
        drawCircle(aro, r * .13f, c, style = Stroke(1.5f * density))
    }
}

@Composable
private fun FaixaFalhas(e: EstadoPainel, verAnalise: () -> Unit) {
    val f = e.falhas
    val todas = f?.todas.orEmpty()
    val tem = todas.isNotEmpty() || f?.luz == true
    val forma = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().height(92.dp).clip(forma).background(FundoCartao).border(if (tem) 3.dp else 1.5.dp, if (tem) Cores.ambar else Cores.grade, forma)
            .let { if (tem) it.clickable(role = Role.Button, onClickLabel = "Ver a análise", onClick = verAnalise) else it }.padding(horizontal = 22.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically
    ) {
        if (f != null) Icone(if (tem) Icones.ATENCAO else Icones.IDEAL, 34.dp, if (tem) Cores.ambar else Color(0xFF5F94FF))
        Texto(when {
            f == null -> "Códigos de falha ainda não lidos"
            todas.size == 1 -> "1 código de falha"
            todas.isNotEmpty() -> "${todas.size} códigos de falha"
            f.luz -> "Luz da injeção acesa"
            else -> "Nenhuma falha gravada"
        }, 26, forte = true)
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            if (f != null && todas.isEmpty() && !f.luz) Texto("Luz da injeção apagada", 22, cor = Cores.gelo)
            for (c in todas.take(2)) {
                val resto = if (c == todas[1.coerceAtMost(todas.lastIndex)] && todas.size > 2) " (+${todas.size - 2})" else ""
                Texto("$c  ${Codigos.explicar(c)}" + (if (c in f!!.pendentes) ", pendente" else "") + resto, 22, cor = Cores.gelo, alinhar = TextAlign.End, maxLinhas = 1)
            }
        }
    }
}
