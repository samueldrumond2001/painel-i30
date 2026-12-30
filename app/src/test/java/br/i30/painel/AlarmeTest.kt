package br.i30.painel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmeTest {
    private val l = Limites(75, 104, 112)
    private val s = Sensor.AGUA

    @Test fun leituraIsoladaNaoDispara() {
        val a = Alarme(); a.avaliar(s, 95, l)
        assertEquals(Nivel.ATENCAO, a.avaliar(s, 130, l)); assertFalse(a.deveTocar())
        assertEquals(Nivel.IDEAL, a.avaliar(s, 95, l))
        a.avaliar(s, 113, l); assertEquals(Nivel.CRITICO, a.avaliar(s, 113, l)); assertTrue(a.deveTocar())
    }

    @Test fun naoOscilaNoLimite() {
        val a = Alarme(); repeat(2) { a.avaliar(s, 112, l) }
        assertEquals(Nivel.CRITICO, a.avaliar(s, 111, l))
        assertEquals(Nivel.ATENCAO, a.avaliar(s, 110, l))
    }

    @Test fun silenciarValeSoParaEsteAlerta() {
        val a = Alarme(); repeat(2) { a.avaliar(s, 115, l) }
        a.silenciar(); assertFalse(a.deveTocar())
        repeat(2) { a.avaliar(Sensor.OLEO, 140, Limites(75, 115, 130)) }
        assertTrue("outro sensor toca", a.deveTocar())
        a.avaliar(Sensor.OLEO, 90, Limites(75, 115, 130)); a.avaliar(s, 90, l)
        repeat(2) { a.avaliar(s, 115, l) }
        assertTrue("novo alerta toca", a.deveTocar())
    }

    @Test fun demonstracaoPassaPorTodosOsNiveis() {
        val a = Alarme()
        val vistos = (0..200).mapNotNull { a.avaliar(Sensor.OLEO, Demo.oleo(it / 200f), Limites(75, 115, 130)) }.toSet()
        assertEquals(Nivel.entries.toSet(), vistos)
    }
}
