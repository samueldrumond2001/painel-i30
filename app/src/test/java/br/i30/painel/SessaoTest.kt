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
        s.iniciar(); assertTrue(s.acharCarro()); s.verificarOleo()
        assertNull(s.oleoDisponivel)
        repeat(3) { val m = s.ciclo(); assertEquals(92, m.agua); assertNull(m.oleo); assertEquals(750, m.rpm) }
        assertEquals(false, s.oleoDisponivel)
        f.pedidos.clear(); s.ciclo()
        assertFalse("nao insiste no oleo", "015C" in f.pedidos)
    }

    @Test fun oleoNaoDeclaradoMasRespondido() = runTest {
        val s = Sessao(carro("015C" to "41 5C 8A\r")) {}
        s.verificarOleo()
        assertEquals(98, s.ciclo().oleo)
        assertEquals(true, s.oleoDisponivel)
    }

    @Test fun oleoDeclaradoSemSensor() = runTest {
        val s = Sessao(carro("0140" to "41 40 00 00 00 10\r", "015C" to "41 5C 00\r")) {}
        s.verificarOleo(); assertEquals(true, s.oleoDisponivel)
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
        s.iniciar(); s.acharCarro(); s.verificarOleo(); s.ciclo(); s.diagnosticar { itens += it }
        for (p in f.pedidos) assertTrue(p, p.startsWith("AT") || p.take(2) in setOf("01", "21", "22"))
        assertEquals("O carro não aceita este código", itens.first { "22E001" in it.nome }.resultado)
        assertEquals("98 °C", itens.first { "015C" in it.nome }.resultado)
    }
}
