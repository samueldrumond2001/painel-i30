package br.i30.painel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.math.sin
import kotlin.math.tanh

class RodagemTest {
    @get:Rule val temp = TemporaryFolder()
    private val agua = Limites(60, 104, 112)
    private val oleo = Limites(60, 120, 130)

    /** Dirige [seg] segundos em giro constante e devolve o arquivo pronto. */
    private fun rodar(seg: Int, periodo: Double, longo: Float = 2f, cabecalho: List<String> = emptyList(), aguaEm: (Double) -> Float = { 92f }): File {
        val g = Gravador(temp.root, "rodagem-i30-20260101-100000", 5_000, cabecalho)
        for (i in 0 until seg * 8) {
            val t = i / 8.0
            val ms = 5_000 + (t * 1000).toLong()
            g.anotar(ms, Dado.SONDA1, .45f + .38f * tanh(3 * sin(t / periodo * 2 * Math.PI)).toFloat())
            if (i % 4 == 0) { g.anotar(ms, Dado.GIRO, 2300f); g.anotar(ms, Dado.SONDA2, .68f) }
            if (i % 8 == 0) { g.anotar(ms, Dado.AGUA, aguaEm(t)); g.anotar(ms, Dado.LONGO, longo); g.anotar(ms, Dado.CURTO, 1f); g.anotar(ms, Dado.MALHA, 2f) }
        }
        return Rodagens.concluir(g.fechar(), agua, oleo)
    }

    @Test fun relatorioApontaSondaLentaComP0133() {
        val f = rodar(120, 6.0, cabecalho = listOf("Códigos de falha no início: P0133 Sonda 1 com resposta lenta"))
        val t = f.readText()
        assertTrue(t, "o que combina com o P0133" in t)
        assertTrue(t, "RELATÓRIO DA RODAGEM" in t.lines().first())
        assertTrue(t, "Duração: 01:59" in t)
        assertFalse(File(temp.root, f.name + ".parcial").exists())
    }

    @Test fun relatorioNaoCulpaSondaBoa() {
        val com = rodar(120, 1.25, cabecalho = listOf("Códigos de falha no início: P0133 Sonda 1 com resposta lenta")).readText()
        assertTrue(com, "a sonda 1 respondeu bem na maior parte" in com)
        val sem = rodar(120, 1.25, cabecalho = listOf("Códigos de falha no início: nenhum")).readText()
        assertTrue(sem, "Sonda 1 respondeu bem em" in sem)
    }

    @Test fun relatorioMostraMisturaEMomentoForaDoNormal() {
        val t = rodar(120, 1.25, longo = 14f) { s -> if (s in 60.0..70.0) 108f else 92f }.readText()
        assertTrue(t, "Pobre também andando" in t)
        assertTrue(t, "01:00 Arrefecimento acima de 104 °C por 10 s, pior valor 108,0 °C" in t)
        assertTrue(t, "Mistura pobre" in t)
    }

    @Test fun poucoTempoPedeOutraGravacao() {
        assertTrue("Poucos trechos com giro constante" in rodar(15, 6.0).readText())
    }

    @Test fun medidasFicamInteirasAbaixoDoRelatorio() {
        val linhas = rodar(20, 1.25).readLines()
        val dados = linhas.filterNot { it.startsWith("#") }
        assertEquals("tempo_s;sensor;valor", dados.first())
        assertEquals(1 + 160 + 2 * 40 + 4 * 20, dados.size)
        assertEquals("0.00;sonda1_v;0.450", dados[1])
    }

    @Test fun gravacaoInterrompidaERecuperada() {
        val g = Gravador(temp.root, "rodagem-i30-20260102-100000", 0, listOf("teste"))
        g.anotar(1_000, Dado.AGUA, 90f); g.anotar(7_000, Dado.AGUA, 91f)
        // A multimidia desligou aqui, no meio de uma linha.
        File(temp.root, "rodagem-i30-20260102-100000.csv.parcial").appendText("7.5")
        val p = Rodagens.interrompidas(temp.root).single()
        val f = Rodagens.concluir(p, agua, oleo)
        assertEquals(7, Rodagens.duracao(f))
        assertTrue(Rodagens.interrompidas(temp.root).isEmpty())
        g.fechar()
    }

    @Test fun arquivoVazioNaoQuebra() {
        val f = Rodagens.concluir(Gravador(temp.root, "rodagem-i30-20260103-100000", 0, emptyList()).fechar(), agua, oleo)
        assertEquals(0, Rodagens.duracao(f))
        assertTrue("Nada" in f.readText())
    }

    @Test fun guardaSoAsMaisNovas() {
        repeat(25) { File(temp.root, "rodagem-i30-202601%02d-100000.csv".format(it + 1)).writeText("x") }
        Rodagens.limparAntigas(temp.root)
        val r = Rodagens.listar(temp.root)
        assertEquals(20, r.size); assertEquals("rodagem-i30-20260125-100000.csv", r.first().name)
    }
}
