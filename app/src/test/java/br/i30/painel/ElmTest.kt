package br.i30.painel

import br.i30.painel.obd.Elm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ElmTest {
    private fun temp(r: String, p: String) = Elm.temperatura(Elm.dados(r, p).firstOrNull())

    @Test fun leComESemEspacos() {
        assertEquals(92, temp("41 05 84 \r\r", "4105"))
        assertEquals(92, temp("410584\r", "4105"))
    }

    @Test fun ignoraEcoEBusca() {
        assertEquals(92, temp("0105\rSEARCHING...\r41 05 84\r", "4105"))
        assertEquals(92, temp("SEARCHING...410584\r", "4105"))
        assertEquals(92, temp("BUS INIT: ...OK\r41 05 84\r", "4105"))
        assertEquals(92, temp("BUS INIT: OK\r41 05 84\r", "4105"))
    }

    @Test fun errosNaoViramTemperatura() {
        for (r in listOf("NO DATA\r", "UNABLE TO CONNECT\r", "BUS INIT: ...ERROR\r", "CAN ERROR\r", "STOPPED\r", "?\r", "7F 01 12\r", "", "41 05\r", "4105 8<DATA ERROR\r"))
            assertNull(r, temp(r, "4105"))
        assertEquals("NODATA", Elm.erro("NO DATA\r"))
    }

    @Test fun sensorAusenteNaoViraValor() {
        assertNull(temp("41 5C 00\r", "415C"))
        assertNull(temp("41 5C FF\r", "415C"))
        assertEquals(98, temp("41 5C 8A\r", "415C"))
    }

    @Test fun respostaDeOutroPidNaoServe() = assertNull(temp("41 0C 0B B8\r", "4105"))

    @Test fun rotacao() = assertEquals(750, Elm.rotacao(Elm.dados("41 0C 0B B8\r", "410C").first()))

    @Test fun pids() {
        assertTrue(0x5C in Elm.pidsSuportados("41 40 00 00 00 10\r", 0x40))
        assertFalse(0x5C in Elm.pidsSuportados("41 40 FF FF FF EF\r", 0x40))
        assertTrue(0x05 in Elm.pidsSuportados("4100BE3EA813\r410098180001\r", 0x00))
    }

    @Test fun respostaLonga() {
        val d = Elm.dados("00A\r0:62E001010203\r1:04050607AAAAAA\r", "62E001").first()
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7), d.take(7))
    }

    @Test fun tensao() {
        assertEquals(14.1f, Elm.tensao("14.1V\r")!!, .01f)
        assertNull(Elm.tensao("?\r"))
        assertNull(Elm.tensao("0.0V\r"))
    }

    @Test fun codigosDeFalha() {
        assertEquals(listOf("P0133"), Elm.codigos("43 01 01 33\r", "43"))
        assertEquals(emptyList<String>(), Elm.codigos("43 00\r", "43"))
        assertEquals(emptyList<String>(), Elm.codigos("NO DATA\r", "43"))
        // Varios quadros no CAN, com sobra no fim.
        assertEquals(listOf("P0133", "P0171", "U0100"), Elm.codigos("008\r0:430301330171\r1:C1000000000000\r", "43"))
        // Protocolos antigos: tres pares por linha, completados com zeros.
        assertEquals(listOf("P0133", "C0035", "B1200", "P0420"), Elm.codigos("43 01 33 40 35 92 00\r43 04 20 00 00 00 00\r", "43"))
        // Dois modulos respondendo o mesmo codigo.
        assertEquals(listOf("P0133"), Elm.codigos("43 01 01 33\r43 01 01 33\r", "43"))
    }

    @Test fun valoresDosSensores() {
        fun v(d: Dado, r: String) = Elm.valor(d, Elm.dados(r, "41" + d.pid).firstOrNull())
        assertEquals(.45f, v(Dado.SONDA1, "41 14 5A FF\r")!!, .001f)
        assertEquals(-25f, v(Dado.LONGO, "41 07 60\r")!!, .001f)
        assertEquals(100f, v(Dado.CARGA, "41 04 FF\r")!!, .001f)
        assertEquals(34f, v(Dado.AR, "41 0F 4A\r")!!, .001f)
        assertNull(v(Dado.SONDA2, "NO DATA\r"))
    }
}
