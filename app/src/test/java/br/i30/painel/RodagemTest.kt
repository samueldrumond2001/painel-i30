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

    @Test fun relatorioApontaACausaEATelaChegaNaMesma() {
        val f = rodar(120, 6.0, cabecalho = listOf("Códigos de falha no início: P0133 Sonda 1 com resposta lenta", "Teste 05 da sonda 1 (tempo de rica para pobre): 288 ms, aceito de 0 a 200 ms, reprovou"))
        val t = f.readText()
        assertTrue(t, "Sonda 1 gasta ou contaminada, pista média" in t)
        assertTrue(t, "Conferir primeiro:" in t)
        // Reabrir o arquivo pronto, com o relatorio em cima, nao pode mudar o resultado.
        val c = f.useLines(block = Investigador::analisar)
        assertEquals(Causa.SONDA, c.suspeitas.first().causa); assertEquals(Forca.MEDIA, c.suspeitas.first().forca)
        assertTrue(t, "RELATÓRIO DA RODAGEM" in t.lines().first())
        assertTrue(t, "Duração: 01:59" in t)
        assertFalse(File(temp.root, f.name + ".parcial").exists())
    }

    @Test fun relatorioNaoCulpaSondaBoa() {
        val com = rodar(120, 1.25, cabecalho = listOf("Códigos de falha no início: P0133 Sonda 1 com resposta lenta")).readText()
        assertTrue(com, "Sonda 1 respondeu bem. Trocou de pobre para rica" in com && "O P0133 vai e volta" in com)
        val sem = rodar(120, 1.25, cabecalho = listOf("Códigos de falha no início: nenhum")).readText()
        assertTrue(sem, "Sonda 1 respondeu bem" in sem && "Mau contato" !in sem)
    }

    @Test fun relatorioMostraMisturaEMomentoForaDoNormal() {
        val t = rodar(120, 1.25, longo = 14f) { s -> if (s in 60.0..70.0) 108f else 92f }.readText()
        assertTrue(t, "Mistura pobre andando (+15 %)" in t)
        assertTrue(t, "01:00 Arrefecimento acima de 104 °C por 10 s, pior valor 108,0 °C" in t)
        assertTrue(t, "Mistura pobre" in t)
    }

    @Test fun poucoTempoPedeOutraGravacao() {
        val t = rodar(15, 6.0).readText()
        assertTrue(t, "Juntando dados" in t && "Giro constante: 0 de 6. Falta: Mantenha" in t)
    }

    @Test fun codigoQueApareceNoMeioFicaMarcado() {
        val g = Gravador(temp.root, "rodagem-i30-20260104-100000", 0, emptyList())
        g.anotar(90_000, Dado.GIRO, 2300f); g.anotar(90_000, Dado.VELOCIDADE, 70f)
        g.comentar(listOf("Aos 01:30 apareceu P0133 Sonda 1 com resposta lenta (pendente)"))
        g.anotar(95_000, Dado.GIRO, 2300f)
        val t = Rodagens.concluir(g.fechar(), agua, oleo).readText()
        assertTrue(t, "01:30 apareceu P0133 Sonda 1 com resposta lenta (pendente). Naquele momento: giro_rpm 2300, velocidade_kmh 70" in t)
    }

    @Test fun soDescartaACurtaQueComecouSozinha() {
        fun curta(nome: String, nota: String, seg: Int) = Gravador(temp.root, nome, 0, listOf("Painel i30", nota)).run { anotar(seg * 1000L, Dado.AGUA, 90f); fechar() }
        assertTrue(Rodagens.descartavel(curta("a", Rodagens.AUTOMATICA, 40)))
        assertFalse(Rodagens.descartavel(curta("b", Rodagens.AUTOMATICA, 90)))
        assertFalse(Rodagens.descartavel(curta("c", "Gravação pedida pelo usuário", 40)))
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
