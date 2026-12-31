package br.i30.painel

import br.i30.painel.obd.ItemDiagnostico
import br.i30.painel.obd.Sessao
import br.i30.painel.obd.TempoEsgotado
import br.i30.painel.obd.Transporte
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

class SessaoTest {
    private class Falso(val respostas: MutableMap<String, String?>) : Transporte {
        val pedidos = mutableListOf<String>()
        override suspend fun abrir() {}
        override fun fechar() {}
        override suspend fun perguntar(comando: String, limiteMs: Long): String {
            pedidos += comando
            return if (comando in respostas) respostas[comando] ?: throw TempoEsgotado(comando)
            else if (comando.startsWith("AT")) "OK\r" else "NO DATA\r"
        }
    }

    private fun carro(vararg extra: Pair<String, String?>) = Falso(mutableMapOf<String, String?>(
        "0100" to "SEARCHING...\r41 00 BE 3E B8 11\r", "0140" to "NO DATA\r",
        "0105" to "41 05 84\r", "010C" to "41 0C 0B B8\r", "ATRV" to "14.1V\r").apply { putAll(extra) })

    @Test fun carroSemOleoContinuaLendoArrefecimento() = runTest {
        val f = carro(); val s = Sessao(f) {}
        s.iniciar(); assertTrue(s.acharCarro()); s.verificarSensores()
        assertNull(s.oleoDisponivel)
        repeat(3) { val m = s.ciclo(); assertEquals(92, m.agua); assertNull(m.oleo); assertEquals(750, m.rpm) }
        assertEquals(false, s.oleoDisponivel)
        f.pedidos.clear(); s.ciclo()
        assertFalse("nao insiste no oleo", "015C" in f.pedidos)
    }

    @Test fun oleoNaoDeclaradoMasRespondido() = runTest {
        val s = Sessao(carro("015C" to "41 5C 8A\r")) {}
        s.verificarSensores()
        assertEquals(98, s.ciclo().oleo)
        assertEquals(true, s.oleoDisponivel)
    }

    @Test fun oleoDeclaradoSemSensor() = runTest {
        val s = Sessao(carro("0140" to "41 40 00 00 00 10\r", "015C" to "41 5C 00\r")) {}
        s.verificarSensores(); assertEquals(true, s.oleoDisponivel)
        repeat(3) { assertNull(s.ciclo().oleo) }
        assertEquals(false, s.oleoDisponivel)
    }

    @Test fun ignicaoDesligadaNaoCondenaOleo() = runTest {
        val s = Sessao(carro("0105" to "NO DATA\r", "010C" to "NO DATA\r")) {}
        repeat(5) { assertFalse(s.ciclo().respondeu) }
        assertNull(s.oleoDisponivel)
    }

    @Test fun silencioRepetidoDerrubaConexao() = runTest {
        val s = Sessao(carro("010C" to null, "0105" to null, "015C" to null)) {}
        try { s.ciclo(); fail("deveria cair") } catch (_: IOException) {}
    }

    @Test fun somenteComandosDeLeitura() = runTest {
        val f = carro("015C" to "41 5C 8A\r", "22E001" to "7F 22 11\r"); val s = Sessao(f) {}
        val itens = mutableListOf<ItemDiagnostico>()
        s.iniciar(); s.acharCarro(); s.verificarSensores(); s.ciclo(); s.diagnosticar { itens += it }
        s.verificarSensores(); s.ciclo(foco = true); s.falhas(); s.retrato(); s.testesSonda()
        // 04 apaga os codigos de falha: nunca pode sair daqui.
        for (p in f.pedidos) assertTrue(p, p.startsWith("AT") || p.take(2) in setOf("01", "02", "03", "05", "06", "07", "21", "22"))
        assertEquals("O carro não aceita este código", itens.first { "22E001" in it.nome }.resultado)
        assertEquals("98 °C", itens.first { "015C" in it.nome }.resultado)
    }

    @Test fun focoLeASonda1EntreAsOutras() = runTest {
        val f = carro("0114" to "41 14 5A FF\r", "0115" to "41 15 88 FF\r", "0106" to "41 06 82\r"); val s = Sessao(f) {}
        s.acharCarro(); s.verificarSensores(); f.pedidos.clear()
        val lidos = mutableListOf<Pair<Dado, Float>>()
        repeat(20) { s.ciclo(foco = true) { d, v -> lidos += d to v } }
        assertEquals(100, f.pedidos.count { it == "0114" })
        assertEquals(.45f, lidos.first { it.first == Dado.SONDA1 }.second, .001f)
        assertEquals(1.56f, lidos.first { it.first == Dado.CURTO }.second, .01f)
        assertTrue(f.pedidos.containsAll(listOf("0104", "0107", "010D", "0103", "010F")))
    }

    @Test fun naoPerguntaSensorQueOCarroNaoTem() = runTest {
        // Sem os PIDs 14 e 15 no mapa.
        val f = carro("0100" to "41 00 BE 3E A0 11\r"); val s = Sessao(f) {}
        s.acharCarro(); s.verificarSensores(); f.pedidos.clear()
        repeat(8) { s.ciclo(foco = true); s.ciclo() }
        assertFalse("0114" in f.pedidos || "0115" in f.pedidos)
    }

    @Test fun respostaUnicaSoQuandoOAdaptadorAceita() = runTest {
        val f = carro("01051" to "41 05 84\r", "010C1" to "41 0C 0B B8\r"); val s = Sessao(f) {}
        s.acharCarro(); s.verificarSensores(); f.pedidos.clear()
        assertEquals(750, s.ciclo().rpm)
        assertTrue("010C1" in f.pedidos && "010C" !in f.pedidos)
    }

    @Test fun falhasERetrato() = runTest {
        val s = Sessao(carro(
            "0101" to "41 01 81 07 65 00\r", "03" to "43 01 01 33\r", "07" to "47 02 01 33 01 71\r",
            "020200" to "42 02 00 01 33\r", "020C00" to "42 0C 00 23 28\r", "020500" to "42 05 00 84\r"
        )) {}
        assertEquals(Falhas(true, listOf("P0133"), listOf("P0171")), s.falhas())
        assertEquals(listOf("Retrato da falha P0133: giro_rpm 2250.0, agua_c 92.0"), s.retrato())
    }

    @Test fun semRespostaDeFalhasNaoInventaResultado() = runTest {
        val s = Sessao(carro()) {}
        assertNull(s.falhas()); assertTrue(s.retrato().isEmpty()); assertTrue(s.testesSonda().isEmpty())
    }

    @Test fun testeDaSondaNoCan() = runTest {
        val s = Sessao(carro("0601" to "013\r0:460105100120\r1:00000 0C80106100048\r2:000000C8\r")) {}
        val t = s.testesSonda()
        assertEquals(2, t.size)
        assertTrue(t[0], t[0].startsWith("Teste 05") && "valor 288, aceito de 0 a 200" in t[0] && t[0].endsWith("reprovou"))
        assertTrue(t[1], t[1].endsWith("passou"))
    }

    @Test fun testeDaSondaAntesDoCan() = runTest {
        val s = Sessao(carro("050501" to "45 05 01 12 00 19\r")) {}
        assertEquals(listOf("Teste 05 da sonda 1 (tempo de rica para pobre): 72 ms, aceito de 0 a 100 ms, passou"), s.testesSonda())
    }
}
