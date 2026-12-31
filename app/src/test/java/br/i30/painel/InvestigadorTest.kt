package br.i30.painel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.exp

class InvestigadorTest {
    /** Um motor de mentira: [periodo] da oscilacao em segundos e [atraso] da sonda, que arredonda o sinal quando ela esta gasta. */
    private class Carro(
        val periodo: Float = 1.2f, val periodoLenta: Float = 2f, val atraso: Float = .05f, val dois: Float = .74f,
        val parado: Float = 1f, val andando: Float = 2f, val taxa: Int = 6, val fioAberto: (Float) -> Boolean = { false }
    )

    /** 40 s em marcha lenta, 2 minutos andando em giro constante e, parado, 3 aceleradas seguidas de soltar. */
    private fun rodar(c: Carro, vararg notas: String) = Investigador().apply {
        notas.forEach(::anotacao)
        var v = .5f
        var antes = 0f
        for (i in 0 until 200 * c.taxa) {
            val t = i / c.taxa.toFloat()
            val prova = (t - 170) % 10
            val giro = when { t < 40 -> 780f; t < 160 -> 2300f; t < 170 -> 790f; prova < 3 -> 800f + prova * 900; prova < 4 -> 3500f - (prova - 3) * 2700; else -> 800f }
            val andando = t in 40f..160f
            val periodo = if (giro < 1200) c.periodoLenta else c.periodo
            val rica = when { t >= 170 && prova < 3.3f -> true; t >= 170 && prova < 5.5f -> false; else -> t % periodo < periodo / 2 }
            v += ((if (rica) .85f else .08f) - v) * (1 - exp(-(t - antes) / c.atraso)); antes = t
            medir(t, Dado.SONDA1, if (c.fioAberto(t)) .45f else v)
            if (i % 3 == 0) { medir(t, Dado.GIRO, giro); medir(t, Dado.SONDA2, c.dois) }
            if (i % 6 == 0) {
                medir(t, Dado.AGUA, 91f); medir(t, Dado.MALHA, 2f); medir(t, Dado.VELOCIDADE, if (andando) 70f else 0f)
                medir(t, Dado.CARGA, if (andando) 38f else 24f); medir(t, Dado.LONGO, if (andando) c.andando else c.parado); medir(t, Dado.CURTO, 0f)
            }
        }
        terminar()
    }

    private val p0133 = "Códigos de falha no início: P0133 Sonda 1 com resposta lenta"
    private fun Conclusao.causa() = suspeitas.first().causa
    private fun afirma(causa: Causa, c: Conclusao, minimo: Forca = Forca.MEDIA) {
        assertEquals("$c", Situacao.COM_SUSPEITA, c.situacao); assertEquals("$c", causa, c.causa())
        assertTrue("$c", c.suspeitas.first().forca >= minimo)
    }

    @Test fun sondaBoaNaoLevaCulpa() {
        val i = rodar(Carro())
        val c = i.concluir()
        assertEquals("$c", Situacao.SEM_DEFEITO, c.situacao)
        assertTrue("$c", c.etapas.all { it.pronta }); assertTrue("$c", c.suspeitas.isEmpty())
        assertEquals(3, i.soltouBem); assertEquals(0, i.soltouMal)
    }

    @Test fun sondaGastaTrocaDevagar() = afirma(Causa.SONDA, rodar(Carro(periodo = 5f, periodoLenta = 6f, atraso = 1.1f), p0133).concluir(), Forca.FORTE)

    @Test fun falhaQueVaiEVoltaApontaOConector() {
        val c = rodar(Carro(), p0133).concluir()
        assertEquals("$c", Situacao.SEM_DEFEITO, c.situacao)
        assertTrue("$c", "vai e volta" in c.resumo); assertEquals(Causa.FIACAO, c.causa())
    }

    @Test fun pausaNaLeituraNaoViraFioSolto() {
        // O Bluetooth cai por 6 s, e nos dois lados da pausa o sinal estava no meio do caminho.
        val i = Investigador()
        for (n in 0 until 120 * 6) {
            val t = n / 6f
            if (t % 30f in 20f..26f) continue
            val meio = t % 30f in 19.6f..26.4f
            i.medir(t, Dado.AGUA, 91f); i.medir(t, Dado.GIRO, 2300f); i.medir(t, Dado.SONDA1, if (meio) .43f else if (t % 1.2f < .6f) .1f else .8f)
        }
        i.terminar()
        val c = i.concluir()
        assertTrue("${i.abertoAndando}", i.abertoAndando.isEmpty())
        assertEquals("$c", Situacao.SEM_DEFEITO, c.situacao); assertTrue("$c", c.suspeitas.isEmpty())
    }

    @Test fun noLimiteDoManualNaoInventaDefeito() {
        val c = rodar(Carro(periodo = 3.1f, periodoLenta = 3.1f)).concluir()
        assertEquals("$c", Situacao.SEM_DEFEITO, c.situacao); assertTrue("$c", c.suspeitas.isEmpty())
    }

    @Test fun lentaSoEmAlgunsMomentosSuspeitaDoContato() {
        // Dois momentos com o sinal preso em pobre, fora da tensao de fio aberto.
        val i = Investigador()
        val limpo = rodar(Carro()); assertEquals(Situacao.SEM_DEFEITO, limpo.concluir().situacao)
        for (n in 0 until 120 * 6) {
            val t = n / 6f
            val preso = t in 30f..50f || t in 80f..100f
            i.medir(t, Dado.AGUA, 91f); i.medir(t, Dado.GIRO, 2300f); i.medir(t, Dado.SONDA1, if (preso || t % 1.2f < .6f) .1f else .8f)
        }
        i.terminar()
        afirma(Causa.FIACAO, i.concluir(), Forca.FRACA)
    }

    @Test fun sinalNaTensaoDeFioAbertoAndando() = afirma(Causa.FIACAO, rodar(Carro(fioAberto = { it in 70f..77f || it in 120f..126f }), p0133).concluir())

    @Test fun fioAbertoSoEmMarchaLentaApontaOAquecedor() = afirma(Causa.AQUECEDOR, rodar(Carro(fioAberto = { it in 8f..35f }), p0133).concluir())

    @Test fun lentaSoEmMarchaLentaApontaOAquecedor() = afirma(Causa.AQUECEDOR, rodar(Carro(periodoLenta = 6f)).concluir(), Forca.FRACA)

    @Test fun codigoDoAquecedorBasta() = afirma(Causa.AQUECEDOR, rodar(Carro(), "$p0133; P0135 Aquecedor da sonda 1 com falha").concluir())

    @Test fun pobreSoEmMarchaLentaEEntradaDeAr() = afirma(Causa.AR, rodar(Carro(periodo = 3.8f, parado = 15f, andando = 2f), p0133).concluir())

    @Test fun sonda2RicaComSonda1PobreEVazamentoNoEscape() =
        afirma(Causa.ESCAPE, rodar(Carro(periodo = 3.8f, parado = 15f, andando = 12f, dois = .88f), p0133, "Aos 02:10 apareceu P0171 Mistura pobre (pendente)").concluir())

    @Test fun pobreAndandoNasDuasSondasEFaltaDeCombustivel() = afirma(Causa.COMBUSTIVEL, rodar(Carro(parado = 2f, andando = 15f, dois = .3f)).concluir())

    @Test fun misturaRica() = afirma(Causa.EXCESSO, rodar(Carro(parado = -13f, andando = -14f)).concluir())

    @Test fun falhaDeIgnicaoVemAntesDaSonda() = afirma(Causa.IGNICAO, rodar(Carro(), "$p0133; P0302 Falha de ignição no cilindro 2").concluir())

    @Test fun lentaMasDeTrocaRapidaNaoCondenaAPeca() {
        val c = rodar(Carro(periodo = 3.8f), p0133).concluir()
        assertEquals("$c", Situacao.COM_SUSPEITA, c.situacao)
        assertEquals("$c", Forca.FRACA, c.suspeitas.first().forca)
        assertTrue("$c", c.resumo.startsWith("Quase empatada"))
    }

    @Test fun adaptadorLentoNaoJulga() {
        val c = rodar(Carro(taxa = 3, periodo = 5f, atraso = 1.1f), p0133).concluir()
        assertEquals("$c", Situacao.COLETANDO, c.situacao); assertTrue("$c", "menos de 4 vezes" in c.resumo)
    }

    @Test fun carroSemSonda1OuDeOutroTipo() {
        fun com(pids: String) = Investigador().apply { anotacao("${Investigador.SENSORES} $pids") }.concluir()
        assertTrue("não informa a sonda 1" in com("04 05 0C").resumo)
        assertTrue("banda larga" in com("04 05 0C 34").resumo)
        assertEquals("Juntando dados", com("05 0C 14 15").titulo)
    }

    @Test fun poucoTempoPedeOProximoPasso() {
        val c = Investigador().apply { medir(0f, Dado.AGUA, 40f) }.concluir()
        assertEquals(Situacao.COLETANDO, c.situacao); assertEquals("Motor quente", c.proxima!!.nome)
    }

    @Test fun motorFrioNaoContaContraASonda() {
        val i = Investigador()
        for (n in 0 until 600) { val t = n / 6f; i.medir(t, Dado.AGUA, 55f); i.medir(t, Dado.GIRO, 1200f); i.medir(t, Dado.SONDA1, .45f) }
        i.terminar()
        assertTrue(i.abertoParado.isEmpty() && i.constantes.isEmpty()); assertTrue(i.concluir().suspeitas.isEmpty())
    }

    @Test fun retratoDaFalhaContaAMistura() {
        val c = Investigador().apply { anotacao("Retrato da falha P0133: giro_rpm 2250.0, correcao_curta_pct 6.2, correcao_longa_pct 9.4") }.concluir()
        assertTrue("$c", c.suspeitas.any { it.causa == Causa.AR && "+16 %" in it.porque.first() })
    }

    @Test fun textoDoRelatorioNaoViraPista() {
        val i = Investigador()
        listOf("- Aquecedor da sonda 1: pista fraca, P0135", "    O carro gravou P0302.", "Conferir primeiro:").forEach(i::anotacao)
        assertFalse(i.concluir().suspeitas.any())
    }
}
