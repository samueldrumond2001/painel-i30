package br.i30.painel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.i30.painel.R

object Cores {
    val fundo = Color(0xFF03050B)
    val luz = Color(0xFF2F6BFF)
    val letra = Color(0xFFFF5546)
    val gelo = Color(0xFFA9CDFF)
    val risco = Color(0xFFC9DEFF)
    val apagado = Color(0xFF38508C)
    val ambar = Color(0xFFFFB020)
    val limite = Color(0xFFFF2D2D)
    val ponteiro = Color(0xFFFF3324)
    val visor = Color(0xFF050F33)
    val botao = Color(0xFF061029)
    val grade = Color(0xFF15295F)
    val alerta = Color(0xFFC4121A)
    val alertaEscuro = Color(0xFF8F0D14)
}

val Barlow = FontFamily(Font(R.font.barlow_medium, FontWeight.Medium), Font(R.font.barlow_semibold, FontWeight.SemiBold))
val Numeros = FontFamily(Font(R.font.barlow_semicondensed_semibold, FontWeight.SemiBold))

object Icones {
    const val FRIO = "M12 3v18M4.2 7.5l15.6 9M19.8 7.5l-15.6 9"
    const val IDEAL = "M5 12.5l4.5 4.5L19 7.5"
    const val ATENCAO = "M12 4l9 16H3zM12 10v4M12 17v.3"
    const val CRITICO = "M8 3h8l5 5v8l-5 5H8l-5-5V8zM12 8v5M12 16v.5"
    const val AUSENTE = "M5 5l14 14M19 5L5 19"
}

fun estilo(tam: Int, linha: Int, cor: Color, forte: Boolean = false, numero: Boolean = false, alinhar: TextAlign = TextAlign.Start) = TextStyle(
    color = cor, fontSize = tam.sp, lineHeight = linha.sp, textAlign = alinhar,
    fontFamily = if (numero) Numeros else Barlow,
    fontWeight = if (forte || numero) FontWeight.SemiBold else FontWeight.Medium,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
)

@Composable
fun Texto(
    texto: String, tam: Int, modifier: Modifier = Modifier, linha: Int = (tam * 1.25f).toInt(), cor: Color = Cores.letra,
    forte: Boolean = false, numero: Boolean = false, alinhar: TextAlign = TextAlign.Start, maxLinhas: Int = Int.MAX_VALUE
) = BasicText(texto, modifier, estilo(tam, linha, cor, forte, numero, alinhar), maxLines = maxLinhas, overflow = TextOverflow.Ellipsis)

@Composable
fun Icone(caminho: String, tam: Dp, cor: Color, traco: Float = 2.8f) {
    val path = remember(caminho) { PathParser().parsePathString(caminho).toPath() }
    Canvas(Modifier.size(tam)) {
        scale(size.width / 24f, Offset.Zero) { drawPath(path, cor, style = Stroke(traco, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    }
}

@Composable
fun Botao(
    texto: String, modifier: Modifier = Modifier, altura: Dp = 56.dp, tam: Int = 21,
    fundo: Color = Cores.botao, cor: Color = Cores.letra, borda: Color = Cores.luz, aoTocar: () -> Unit
) {
    val forma = RoundedCornerShape(10.dp)
    Box(
        modifier.height(altura).clip(forma).background(fundo).border(2.dp, borda, forma)
            .clickable(role = Role.Button, onClick = aoTocar).padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) { Texto(texto, tam, cor = cor, forte = true, maxLinhas = 1) }
}

/** Tudo e desenhado como se a tela tivesse 1280x720 e aumentado ou reduzido para a tela real. */
@Composable
fun Raiz(conteudo: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Cores.fundo).safeDrawingPadding()) {
        val escala = minOf(constraints.maxWidth / 1280f, constraints.maxHeight / 720f)
        CompositionLocalProvider(LocalDensity provides Density(escala, 1f)) { Box(Modifier.fillMaxSize()) { conteudo() } }
    }
}
