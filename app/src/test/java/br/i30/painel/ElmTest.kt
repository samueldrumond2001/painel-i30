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
}
