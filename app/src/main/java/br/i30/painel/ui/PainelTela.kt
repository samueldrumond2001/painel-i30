package br.i30.painel.ui

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import br.i30.painel.Amostra
import br.i30.painel.EstadoPainel
import br.i30.painel.Fase
import br.i30.painel.Leitura
import br.i30.painel.Limites
import br.i30.painel.Nivel
import br.i30.painel.Sensor
import br.i30.painel.TEMP_MIN
import br.i30.painel.Textos
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

class AcoesPainel(
    val ajustes: () -> Unit, val pararDemo: () -> Unit, val retomar: () -> Unit,
    val permitir: () -> Unit, val abrirBluetooth: () -> Unit, val silenciar: () -> Unit, val reativarSom: () -> Unit
)

@Composable
fun PainelTela(e: EstadoPainel, limites: (Sensor) -> Limites, acoes: AcoesPainel) {
    val critico = e.critico
    Column(Modifier.fillMaxSize().padding(start = 28.dp, end = 28.dp, top = 18.dp, bottom = 20.dp)) {
        Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
            Texto("i30 2.0", 28, forte = true)
            Spacer(Modifier.width(20.dp))
            val aceso = e.fase == Fase.LENDO || e.fase == Fase.DEMO
            Canvas(Modifier.size(14.dp)) { drawCircle(if (aceso) Cores.luz else Cores.apagado) }
            Spacer(Modifier.width(10.dp))
            Texto(situacao(e.fase), 20, Modifier.weight(1f), maxLinhas = 1)
            if (e.fase == Fase.DEMO) Botao("Parar demonstração", altura = 52.dp, tam = 20, aoTocar = acoes.pararDemo)
            else Botao("Ajustes", altura = 52.dp, tam = 20, aoTocar = acoes.ajustes)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(top = 4.dp), contentAlignment = Alignment.Center) {
            val k = minOf(maxHeight / 446.dp, maxWidth / 1224.dp)
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density * k, 1f)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Mostrador(Sensor.OLEO, e.oleo, limites(Sensor.OLEO), e.oleoDisponivel == false)
                    Visor(e)
                    Mostrador(Sensor.AGUA, e.agua, limites(Sensor.AGUA), false)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Box(Modifier.fillMaxWidth().height(164.dp)) {
            when {
                critico != null -> FaixaAlerta(critico, e.leitura(critico)!!.valor, e.silenciado, acoes)
                e.fase == Fase.SEM_PERMISSAO -> FaixaAviso(
                    "Falta a permissão de Bluetooth", "Sem ela o app não consegue falar com o OBD.", "Permitir" to acoes.permitir
                )
                e.fase == Fase.BLUETOOTH_DESLIGADO -> FaixaAviso(
                    "Bluetooth desligado", "Ligue o Bluetooth da multimídia para ler o OBD.", "Abrir Bluetooth" to acoes.abrirBluetooth
                )
                e.fase == Fase.PARADO -> FaixaAviso("Leitura parada", "O app não está consultando o carro.", "Voltar a ler" to acoes.retomar)
                else -> Historico(e.historico, e.oleoDisponivel != false)
            }
        }
    }
    if (critico != null) BordaPiscando()
}

private fun situacao(f: Fase) = when (f) {
    Fase.SEM_ADAPTADOR -> "Sem OBD"
    Fase.SEM_PERMISSAO, Fase.BLUETOOTH_DESLIGADO -> "Sem Bluetooth"
    Fase.PARADO -> "Leitura parada"
    Fase.CONECTANDO -> "Conectando ao OBD"
    Fase.PROCURANDO_CARRO -> "OBD conectado, procurando o carro"
    Fase.AGUARDANDO_CARRO -> "OBD conectado, aguardando o carro ligar"
    Fase.LENDO -> "OBD conectado"
    Fase.DEMO -> "Demonstração com valores simulados"
}

private fun recado(e: EstadoPainel): String {
    val niveis = listOfNotNull(e.oleo?.nivel, e.agua?.nivel)
    return when {
        Nivel.CRITICO in niveis -> "Pare em local seguro"
        Nivel.ATENCAO in niveis -> "Alivie o acelerador"
        Nivel.FRIO in niveis -> "Evite acelerar forte"
        e.oleo != null && e.agua != null -> "Temperatura normal"
        e.agua != null -> "Arrefecimento normal"
        e.fase == Fase.AGUARDANDO_CARRO -> "Aguardando o carro"
        e.fase == Fase.CONECTANDO || e.fase == Fase.PROCURANDO_CARRO -> "Conectando"
        else -> "Sem leitura"
    }
}

@Composable
private fun Visor(e: EstadoPainel) {
    val forma = RoundedCornerShape(12.dp)
    Column(
        Modifier.size(228.dp, 348.dp)
            .drawBehind {
                for ((folga, alfa) in listOf(20f to .06f, 13f to .09f, 6f to .16f)) {
                    val f = folga * density
                    drawRoundRect(Cores.luz.copy(alpha = alfa), Offset(-f, -f), Size(size.width + 2 * f, size.height + 2 * f), CornerRadius(12 * density + f))
                }
            }
            .background(Cores.visor, forma)
            .background(Brush.radialGradient(0.5f to Color.Transparent, 1f to Cores.luz.copy(alpha = .13f)), forma)
            .border(2.dp, Cores.luz, forma).padding(horizontal = 16.dp, vertical = 22.dp),
        Arrangement.SpaceBetween, Alignment.CenterHorizontally
    ) {
        Box(Modifier.height(60.dp), Alignment.Center) { Texto(recado(e), 24, linha = 30, forte = true, alinhar = TextAlign.Center) }
        for ((nome, valor) in listOf(
            "Rotação (rpm)" to (e.rpm?.let { String.format(BR, "%,d", it) } ?: "--"),
            "Bateria (volts)" to (e.volts?.let { String.format(BR, "%.1f", it) } ?: "--")
        )) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Texto(nome, 20, linha = 24)
            Texto(valor, 58, linha = 62, numero = true)
        }
    }
}

private val BR = Locale.forLanguageTag("pt-BR")

@Composable
private fun Mostrador(sensor: Sensor, leitura: Leitura?, limites: Limites, indisponivel: Boolean) {
    val critico = leitura?.nivel == Nivel.CRITICO
    val texto = if (critico) Color.White else Cores.letra
    val aro = if (critico) Color(0xFFFF8A80) else Cores.luz
    fun grau(v: Int) = 150f + 240f * (v.coerceIn(TEMP_MIN, sensor.max) - TEMP_MIN) / (sensor.max - TEMP_MIN)
    val estado = when {
        leitura != null -> leitura.nivel.rotulo
        indisponivel -> "Não disponível"
        else -> "Sem leitura"
    }
    val medidor = rememberTextMeasurer(16)

    Box(Modifier.size(480.dp, 446.dp).semantics(mergeDescendants = true) { contentDescription = "${sensor.nome}: ${leitura?.valor ?: ""} $estado" }) {
        Canvas(Modifier.fillMaxSize()) {
            val u = density
            val centro = Offset(240 * u, 222 * u)
            fun ponto(g: Float, r: Float): Offset {
                val a = Math.toRadians(g.toDouble())
                return Offset(centro.x + r * u * cos(a).toFloat(), centro.y + r * u * sin(a).toFloat())
            }
            val fundo = if (critico) Cores.alertaEscuro else Color(0xFF04070F)
            val halo = if (critico) Cores.alerta else if (leitura != null) Color(0xFF0B2474) else Color(0xFF071230)
            drawCircle(Brush.radialGradient(0f to fundo, .45f to fundo, 1f to halo, center = centro, radius = 211 * u), 211 * u, centro)
            drawCircle(aro, 211 * u, centro, style = Stroke(2 * u))

            val zonas = listOf(
                Triple(TEMP_MIN, limites.frio, Cores.gelo), Triple(limites.frio, limites.atencao, Cores.luz),
                Triple(limites.atencao, limites.critico, Cores.ambar),
                Triple(limites.critico, sensor.max, if (critico) Color.White else Cores.limite)
            )
            val caixa = Size(400 * u, 400 * u)
            val canto = centro - Offset(200 * u, 200 * u)
            for ((largura, alfa) in listOf(21f to .10f, 13f to .18f))
                drawArc(aro.copy(alpha = alfa), 150f, 240f, false, canto, caixa, style = Stroke(largura * u))
            for ((de, ate, cor) in zonas)
                drawArc(cor, grau(de) + .7f, grau(ate) - grau(de) - 1.4f, false, canto, caixa, style = Stroke(7 * u))

            val risco = if (critico) Color.White else if (leitura != null) Cores.risco else Cores.apagado
            for (v in TEMP_MIN..sensor.max step 5) {
                val forte = v % 10 == 0
                val a = ponto(grau(v), if (forte) 172f else 180f)
                val b = ponto(grau(v), 190f)
                drawLine(aro.copy(alpha = .3f), a, b, (if (forte) 11 else 7) * u)
                drawLine(risco, a, b, (if (forte) 5f else 2.5f) * u)
                if (v % 20 == 0) {
                    val t = medidor.measure(v.toString(), estilo(30, 30, texto, numero = true))
                    drawText(t, topLeft = ponto(grau(v), 146f) - Offset(t.size.width / 2f, t.size.height / 2f))
                }
            }
        }
        if (leitura != null) {
            val g by animateFloatAsState(grau(leitura.valor), spring(stiffness = 120f), label = "ponteiro")
            Canvas(Modifier.fillMaxSize()) {
                val u = density
                val centro = Offset(240 * u, 222 * u)
                val cor = if (critico) Color.White else Cores.ponteiro
                rotate(g, centro) {
                    val p = Path().apply {
                        moveTo(centro.x, centro.y - 6 * u); lineTo(centro.x + 184 * u, centro.y - 1.6f * u)
                        lineTo(centro.x + 184 * u, centro.y + 1.6f * u); lineTo(centro.x, centro.y + 6 * u); close()
                    }
                    drawPath(p, cor.copy(alpha = .22f), style = Stroke(9 * u, join = StrokeJoin.Round))
                    drawPath(p, cor)
                }
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val centro = Offset(240 * density, 222 * density)
            drawCircle(Color(0xFF05070D), 27 * density, centro)
            drawCircle(aro, 27 * density, centro, style = Stroke(2 * density))
        }
        Texto(sensor.nome, 23, Modifier.fillMaxWidth().offset(y = 254.dp), linha = 28, cor = texto, forte = true, alinhar = TextAlign.Center)
        Box(Modifier.fillMaxWidth().offset(y = 270.dp), Alignment.TopCenter) {
            Texto(leitura?.valor?.toString() ?: "--", 100, linha = 92, cor = texto, numero = true)
            if (leitura != null) {
                // o grau fica ao lado sem tirar o numero do centro
                val meia = with(LocalDensity.current) { medidor.measure(leitura.valor.toString(), estilo(100, 92, texto, numero = true)).size.width.toDp() } / 2
                Texto("°", 40, Modifier.offset(x = meia + 11.dp, y = 8.dp), linha = 44, cor = texto, numero = true)
            }
        }
        Row(Modifier.fillMaxWidth().offset(y = 383.dp), Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            val (icone, cor) = when (leitura?.nivel) {
                Nivel.FRIO -> Icones.FRIO to Cores.gelo
                Nivel.IDEAL -> Icones.IDEAL to Color(0xFF5F94FF)
                Nivel.ATENCAO -> Icones.ATENCAO to Cores.ambar
                Nivel.CRITICO -> Icones.CRITICO to Color.White
                null -> Icones.AUSENTE to Cores.letra
            }
            Icone(icone, 27.dp, cor)
            Texto(estado, 25, linha = 30, cor = texto, forte = true)
        }
    }
}

@Composable
private fun Historico(amostras: List<Amostra>, comOleo: Boolean) {
    val medidor = rememberTextMeasurer()
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (comOleo) { Legenda("Óleo", Cores.letra); Spacer(Modifier.width(32.dp)) }
            Legenda("Arrefecimento", Cores.gelo)
            Spacer(Modifier.weight(1f))
            Texto("Últimos 10 minutos", 19, linha = 24)
        }
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Histórico das temperaturas nos últimos 10 minutos" }) {
            val u = density
            fun y(t: Int) = (25.5f + (120 - t.coerceIn(20, 140)) * .95f) * u
            for (t in listOf(120, 80, 40)) {
                drawLine(Cores.grade, Offset(48 * u, y(t)), Offset(size.width, y(t)), u)
                val r = medidor.measure(t.toString(), estilo(19, 22, Cores.letra))
                drawText(r, topLeft = Offset(36 * u - r.size.width, y(t) - r.size.height / 2f))
            }
            val fim = amostras.lastOrNull()?.seg ?: return@Canvas
            val largura = size.width - 56 * u
            fun linha(valor: (Amostra) -> Int?): Path {
                val p = Path()
                var aberta = false
                var antes = 0f
                for (a in amostras) {
                    val v = valor(a)
                    val x = size.width - 4 * u - largura * (fim - a.seg) / 600f
                    if (v == null || x < 48 * u) { aberta = false; continue }
                    // pausa na leitura vira um vao, nao uma reta inventada
                    if (aberta && a.seg - antes < 30f) p.lineTo(x, y(v)) else p.moveTo(x, y(v))
                    aberta = true
                    antes = a.seg
                }
                return p
            }
            val traco = Stroke(3 * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawPath(linha { it.agua }, Cores.gelo, style = traco)
            if (comOleo) drawPath(linha { it.oleo }, Cores.letra, style = traco)
        }
    }
}

@Composable
private fun Legenda(nome: String, cor: Color) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(28.dp, 5.dp).background(cor, RoundedCornerShape(3.dp)))
    Spacer(Modifier.width(10.dp))
    Texto(nome, 19, linha = 24)
}

@Composable
private fun FaixaAviso(titulo: String, texto: String, botao: Pair<String, () -> Unit>) {
    val forma = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxSize().background(Cores.visor, forma).border(2.dp, Cores.luz, forma).padding(horizontal = 32.dp),
        Arrangement.spacedBy(20.dp), Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) { Texto(titulo, 34, forte = true); Texto(texto, 22) }
        Botao(botao.first, altura = 80.dp, tam = 25, fundo = Cores.luz, cor = Color.White, aoTocar = botao.second)
    }
}

@Composable
private fun FaixaAlerta(sensor: Sensor, valor: Int, silenciado: Boolean, acoes: AcoesPainel) {
    Row(
        Modifier.fillMaxSize().background(Color.White, RoundedCornerShape(14.dp)).padding(horizontal = 32.dp),
        Arrangement.spacedBy(28.dp), Alignment.CenterVertically
    ) {
        Icone(Icones.CRITICO, 72.dp, Cores.alerta, 2.2f)
        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
            Texto(Textos.tituloAlerta(sensor, valor), 40, linha = 46, cor = Cores.alertaEscuro, forte = true)
            Texto(Textos.alerta(sensor), 25, linha = 31, cor = Color(0xFF2A1214))
        }
        Botao(
            if (silenciado) "Som desligado" else "Silenciar", altura = 80.dp, tam = 25, fundo = Color(0xFFB5121A), cor = Color.White,
            borda = Color(0xFFB5121A), aoTocar = if (silenciado) acoes.reativarSom else acoes.silenciar
        )
    }
}

@Composable
private fun BordaPiscando() {
    val brilho by rememberInfiniteTransition(label = "alerta").animateFloat(
        1f, .08f, infiniteRepeatable(keyframes { durationMillis = 1200; 1f at 0; 1f at 699; .08f at 700; .08f at 1200 }), label = "borda"
    )
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.White, alpha = brilho, style = Stroke(18 * density)) })
}
