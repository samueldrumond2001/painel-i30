package br.i30.painel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin
import kotlin.math.tanh

class SaudeTest {
    private val agua = Limites(60, 104, 112)
    private fun item(i: Item, e: EstadoPainel) = Saude.avaliar(e, agua).first { it.item == i }

    /** Onda parecida com a de uma sonda: [periodo] em ms, [taxa] leituras por segundo. */
    private fun onda(periodo: Int, taxa: Int = 8, ms: Int = 10_000) = (0..ms step 1000 / taxa).map {
        Ponto(it.toLong(), .45f + .38f * tanh(3 * sin(it.toDouble() / periodo * 2 * Math.PI)).toFloat())
    }

    @Test fun bateriaSoReclamaDepoisDe20Segundos() {
        val a = Acompanhamento()
        assertEquals(Nivel.IDEAL, a.medir(1_000, 90, 800, 11.8f, null, null).bateria)
        assertEquals(Nivel.IDEAL, a.medir(15_000, 90, 800, 11.8f, null, null).bateria)
        assertEquals(Nivel.CRITICO, a.medir(22_000, 90, 800, 11.8f, null, null).bateria)
        assertEquals(Nivel.IDEAL, a.medir(23_000, 90, 800, 14.1f, null, null).bateria)
        // Motor desligado: 12,3 V e normal.
        assertEquals(Nivel.IDEAL, a.medir(90_000, 90, 0, 12.3f, null, null).bateria)
    }

    @Test fun aquecimentoContaSoDeMotorFrio() {
        val frio = Acompanhamento()
        frio.medir(1_000, 25, 900, 14f, null, null)
        assertTrue(frio.medir(301_000, 70, 900, 14f, null, null).aquecendo)
        val pronto = frio.medir(421_000, 80, 900, 14f, null, null)
        assertEquals(7f, pronto.aquecimento!!, .01f); assertEquals(false, pronto.aquecendo)
        val quente = Acompanhamento()
        assertNull(quente.medir(1_000, 88, 900, 14f, null, null).aquecimento)
    }

    @Test fun transitoGuardaAMaiorTemperaturaParado() {
        val a = Acompanhamento()
        a.medir(1_000, 90, 800, 14f, 0f, null); a.medir(40_000, 97, 800, 14f, 0f, null)
        assertNull(a.atual.parado)
        assertEquals(97, a.medir(62_000, 95, 800, 14f, 0f, null).parado)
    }

    @Test fun misturaSomaAsDuasCorrecoes() {
        fun e(longo: Float, curto: Float, malha: Float = MALHA_FECHADA) =
            EstadoPainel(dados = mapOf(Dado.LONGO to longo, Dado.MALHA to malha), tendencia = Tendencia(curto = curto))
        assertEquals("Equilibrada", item(Item.MISTURA, e(2f, 1f)).recado)
        assertEquals(Nivel.ATENCAO, item(Item.MISTURA, e(9f, 5f)).nivel)
        assertEquals("Pobre", item(Item.MISTURA, e(9f, 5f)).recado)
        assertEquals("Rica", item(Item.MISTURA, e(-9f, -5f)).recado)
        assertEquals(Nivel.IDEAL, item(Item.MISTURA, e(9f, 5f, 1f)).nivel)
    }

    @Test fun sensorQueOCarroNaoTemFicaSemValor() {
        val a = item(Item.AR, EstadoPainel(suportados = setOf(5, 12)))
        assertEquals("Não informado", a.recado); assertNull(a.valor)
    }

    @Test fun avisosContamCodigosELuz() {
        assertEquals(0, Saude.avisos(EstadoPainel(falhas = Falhas(false, emptyList(), emptyList())), agua))
        assertEquals(1, Saude.avisos(EstadoPainel(falhas = Falhas(true, listOf("P0133"), emptyList())), agua))
        assertEquals(1, Saude.avisos(EstadoPainel(falhas = Falhas(true, emptyList(), emptyList())), agua))
    }

    @Test fun sondaRapidaELenta() {
        fun p(o: List<Ponto>, malha: Float? = MALHA_FECHADA, agua: Int? = 92, giros: List<Float> = listOf(2400f, 2500f, 2450f)) =
            AnaliseSonda.primeira(Sondas(o, giro = giros.mapIndexed { i, g -> Ponto(i * 1000L, g) }), malha, agua)
        assertEquals("Rápida", p(onda(1250)).estado)
        assertEquals("Lenta", p(onda(6000)).estado)
        assertEquals(Nivel.ATENCAO, p(onda(6000)).nivel)
        assertEquals("Tensão de fio aberto", p(onda(1250).map { it.copy(v = .45f) }).detalhe)
        assertEquals("Não está oscilando", p(onda(1250).map { it.copy(v = .1f) }).detalhe)
        // Sem condicao de julgar, nao acusa a sonda.
        assertNull("acelerando", p(onda(6000), giros = listOf(1500f, 2300f, 3100f)).nivel)
        assertNull("sem giro", p(onda(6000), giros = emptyList()).nivel)
        assertEquals("marcha lenta tem o mesmo minimo", "Lenta", p(onda(6000), giros = listOf(780f, 800f, 790f)).estado)
        assertEquals("Aquecendo", p(onda(6000), agua = 40).estado)
        assertEquals("Em espera", p(onda(6000), malha = 1f).estado)
        assertEquals("Sem avaliar", p(onda(6000, taxa = 2)).estado)
        assertEquals("Medindo", p(onda(1250, ms = 4000)).estado)
        assertEquals("--", p(emptyList()).estado)
    }

    @Test fun janelaDasSondasGuardaDezSegundos() {
        var s = Sondas()
        for (t in 0..30_000L step 500) s = s.com(Dado.SONDA1, Ponto(t, .5f))
        assertEquals(20_000L, s.um.first().ms); assertEquals(30_000L, s.um.last().ms)
    }

    @Test fun segundaSondaComFioAberto() {
        assertEquals("Estável", AnaliseSonda.segunda(onda(1250).map { it.copy(v = .72f) }).estado)
        assertEquals("Tensão de fio aberto", AnaliseSonda.segunda(onda(1250).map { it.copy(v = .44f) }).detalhe)
        assertEquals("Oscilando", AnaliseSonda.segunda(onda(1250)).estado)
    }

    @Test fun tempoDeTrocaMedeSubidaEDescida() {
        // Sobe em 1 s e desce em 0,5 s, entre 0,1 e 0,9 V.
        val p = listOf(0 to .1f, 200 to .1f, 1200 to .9f, 1400 to .9f, 1900 to .1f, 2100 to .1f).map { Ponto(it.first.toLong(), it.second) }
        val (sobe, desce) = AnaliseSonda.trocas(p)
        assertEquals(375f, sobe.single(), 1f); assertEquals(187.5f, desce.single(), 1f)
        assertTrue("meia volta nao conta", AnaliseSonda.trocas(listOf(Ponto(0, .1f), Ponto(200, .5f), Ponto(400, .1f))).first.isEmpty())
    }
}
