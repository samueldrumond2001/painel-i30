package br.i30.painel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.i30.painel.Conclusao
import br.i30.painel.Demo
import br.i30.painel.EstadoPainel
import br.i30.painel.Fase
import br.i30.painel.Monitor
import br.i30.painel.Situacao
import br.i30.painel.Suspeita

private val Azul = Color(0xFF5F94FF)

/** Junta o que as sondas, a mistura e os codigos mostraram e aponta o que conferir primeiro. */
@Composable
fun AnalisePagina(e: EstadoPainel) {
    val analises by Monitor.analises.collectAsStateWithLifecycle()
    val demo = e.fase == Fase.DEMO
    val c = if (demo) Demo.CONCLUSAO else analises.mostrar
    val atual = if (demo) Demo.CONCLUSAO else analises.atual
    Column(Modifier.fillMaxSize().padding(top = 12.dp), Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(18.dp)) {
            CartaoConclusao(c, c != null && c !== atual, Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.width(430.dp).fillMaxHeight(), Arrangement.spacedBy(14.dp)) {
                CartaoMedidas(atual ?: c, atual != null)
                CartaoCausas(c, Modifier.weight(1f))
            }
        }
        BarraGravacao()
    }
}

@Composable
private fun CartaoConclusao(c: Conclusao?, anterior: Boolean, modifier: Modifier) {
    val forma = RoundedCornerShape(14.dp)
    val suspeita = c?.takeIf { it.situacao == Situacao.COM_SUSPEITA }?.suspeitas?.first()
    Column(
        modifier.background(FundoCartao, forma).border(if (suspeita != null) 3.dp else 1.5.dp, if (suspeita != null) Cores.ambar else Cores.grade, forma).padding(26.dp, 18.dp),
        Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Texto((if (suspeita != null) "Causa mais provável" else "Resultado") + if (anterior) ", rodagem anterior" else "", 21, Modifier.weight(1f), cor = Cores.gelo, maxLinhas = 1)
            if (suspeita != null) Texto(suspeita.forca.rotulo, 21, cor = Cores.ambar, forte = true)
        }
        if (c == null) {
            Texto("Nenhuma rodagem analisada", 34, forte = true)
            Texto("Com o motor ligado, o app acompanha as duas sondas e a mistura e aponta a causa mais provável do P0133.", 22, cor = Cores.gelo)
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (c.situacao == Situacao.SEM_DEFEITO) Icone(Icones.IDEAL, 32.dp, Azul)
            if (suspeita != null) Icone(Icones.ATENCAO, 34.dp, Cores.ambar)
            Texto(c.titulo, 34, linha = 40, forte = true, maxLinhas = 2)
        }
        Texto(c.resumo, 21, cor = Cores.gelo, maxLinhas = 3)
        val pistas = (suspeita ?: c.suspeitas.firstOrNull())?.porque.orEmpty().take(3)
        if (pistas.isNotEmpty()) {
            Spacer(Modifier.height(2.dp))
            Texto(if (suspeita != null) "Por quê" else "O que já apareceu", 23, forte = true)
            pistas.forEach { Marcado(it) }
        }
        val primeiro = if (suspeita != null) suspeita.causa.conferir.take(if (pistas.size > 2) 1 else 2) else listOfNotNull(c.proxima?.como.takeIf { !anterior })
        if (primeiro.isNotEmpty()) {
            Spacer(Modifier.height(2.dp))
            Texto(if (suspeita != null) "Confira primeiro" else "Próximo passo", 23, forte = true)
            primeiro.forEach { Marcado(it) }
        }
        val falta = c.proxima?.como.takeIf { suspeita != null && !anterior && pistas.size < 3 }
        if (falta != null) {
            Spacer(Modifier.height(2.dp))
            Texto("Para ter mais certeza", 23, forte = true)
            Marcado(falta)
        }
    }
}

@Composable
private fun Marcado(texto: String) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Box(Modifier.padding(top = 10.dp).size(8.dp).background(Cores.luz, CircleShape))
    Texto(texto, 21, linha = 26, cor = Cores.gelo, maxLinhas = 2)
}

@Composable
private fun CartaoMedidas(c: Conclusao?, medindo: Boolean) {
    val forma = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxWidth().background(FundoCartao, forma).border(1.5.dp, Cores.grade, forma).padding(22.dp, 14.dp), Arrangement.spacedBy(7.dp)) {
        Texto(if (medindo) "Medindo agora" else "O que foi medido", 23, forte = true)
        if (c == null) Texto("Ligue o motor para começar", 21, cor = Cores.gelo)
        else c.etapas.forEach { x ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Texto(x.nome, 21, Modifier.weight(1f), cor = Cores.gelo, maxLinhas = 1)
                if (x.pronta) Icone(Icones.IDEAL, 24.dp, Azul) else Texto("${x.feito} de ${x.total}", 21, forte = true)
            }
        }
    }
}

@Composable
private fun CartaoCausas(c: Conclusao?, modifier: Modifier) {
    val forma = RoundedCornerShape(14.dp)
    Column(modifier.fillMaxWidth().background(FundoCartao, forma).border(1.5.dp, Cores.grade, forma).padding(22.dp, 14.dp), Arrangement.spacedBy(9.dp)) {
        val lista = c?.suspeitas.orEmpty()
        Texto("Causas possíveis", 23, forte = true)
        if (lista.isEmpty()) Texto("Nenhuma pista de defeito", 21, cor = Cores.gelo)
        lista.take(4).forEach { Barra(it) }
    }
}

@Composable
private fun Barra(s: Suspeita) = Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "${s.causa.nome}, ${s.forca.rotulo}" }, Arrangement.spacedBy(3.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        Texto(s.causa.nome, 20, Modifier.weight(1f), linha = 24, cor = Cores.gelo, maxLinhas = 1)
        Texto(s.forca.rotulo.removePrefix("Pista ").replaceFirstChar { it.uppercase() }, 20, linha = 24, forte = true, alinhar = TextAlign.End)
    }
    Box(Modifier.fillMaxWidth().height(7.dp).background(Cores.grade, CircleShape)) {
        Box(Modifier.fillMaxWidth((s.pontos / 10f).coerceIn(.05f, 1f)).fillMaxHeight().background(Cores.luz, CircleShape))
    }
}
