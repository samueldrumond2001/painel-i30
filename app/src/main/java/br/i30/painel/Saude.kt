package br.i30.painel

import java.util.Locale
import kotlin.math.abs

/** Tudo o que o app le do carro. [coluna] e o nome usado no arquivo da rodagem. */
enum class Dado(val pid: String, val coluna: String) {
    GIRO("0C", "giro_rpm"), AGUA("05", "agua_c"), OLEO("5C", "oleo_c"), VOLTS("", "bateria_v"),
    SONDA1("14", "sonda1_v"), SONDA2("15", "sonda2_v"), CURTO("06", "correcao_curta_pct"), LONGO("07", "correcao_longa_pct"),
    MALHA("03", "malha"), CARGA("04", "carga_pct"), VELOCIDADE("0D", "velocidade_kmh"), AR("0F", "ar_c");

    val numero get() = pid.toIntOrNull(16)

    companion object {
        /** Lidos aos poucos, sem atrasar as temperaturas. */
        val EXTRAS = listOf(CARGA, CURTO, VELOCIDADE, LONGO, SONDA1, AR, SONDA2, MALHA)
    }
}

/** Resposta do PID 03 quando a injecao esta corrigindo a mistura pela sonda. */
const val MALHA_FECHADA = 2f

data class Falhas(val luz: Boolean, val confirmadas: List<String>, val pendentes: List<String>) {
    val todas get() = confirmadas + pendentes
}

/** O que depende de acompanhar o carro por um tempo, e nao de uma leitura so. */
data class Tendencia(
    val bateria: Nivel = Nivel.IDEAL,
    val aquecimento: Float? = null,
    val aquecendo: Boolean = false,
    val parado: Int? = null,
    val curto: Float? = null
)

class Acompanhamento {
    private var foraDesde = 0L
    private var conferido = false
    private var frioDesde = 0L
    private var paradoDesde = 0L
    private var maior = 0
    var atual = Tendencia()
        private set

    fun medir(ms: Long, agua: Int?, rpm: Int?, volts: Float?, velocidade: Float?, curto: Float?): Tendencia {
        val ligado = (rpm ?: 0) > 400
        var t = atual

        val medido = if (ligado && volts != null) nivelBateria(volts) else Nivel.IDEAL
        if (medido == Nivel.IDEAL) { foraDesde = 0; t = t.copy(bateria = Nivel.IDEAL) }
        else {
            if (foraDesde == 0L) foraDesde = ms
            if (ms - foraDesde >= 20_000) t = t.copy(bateria = medido) // a partida derruba a tensao por instantes
        }

        if (rpm == 0) { conferido = false; t = t.copy(aquecendo = false) }
        if (ligado && agua != null) {
            if (!conferido) {
                conferido = true
                if (agua <= 50) { frioDesde = ms; t = t.copy(aquecendo = true) }
            }
            if (t.aquecendo) t = t.copy(aquecimento = (ms - frioDesde) / 60_000f, aquecendo = agua < 80)
        }

        if (velocidade != null && agua != null) {
            if (ligado && velocidade < 3f && agua >= 80) {
                if (paradoDesde == 0L) { paradoDesde = ms; maior = agua }
                maior = maxOf(maior, agua)
                if (ms - paradoDesde >= 60_000) t = t.copy(parado = maior)
            } else paradoDesde = 0
        }

        if (curto != null) t = t.copy(curto = t.curto?.let { it + (curto - it) * .15f } ?: curto)
        atual = t
        return t
    }

    fun limpar() { foraDesde = 0; conferido = false; frioDesde = 0; paradoDesde = 0; maior = 0; atual = Tendencia() }

    companion object {
        /** Pontos de partida para o motor ligado. O adaptador costuma errar alguns decimos de volt. */
        fun nivelBateria(v: Float) = when {
            v < 12.4f || v > 15.3f -> Nivel.CRITICO
            v < 13.2f || v > 14.9f -> Nivel.ATENCAO
            else -> Nivel.IDEAL
        }
    }
}

enum class Item(val nome: String, val min: Float, val max: Float, val passo: Float, val dado: Dado?) {
    BATERIA("Bateria", 11f, 16f, .5f, null),
    MISTURA("Mistura", -25f, 25f, 5f, Dado.LONGO),
    ESFORCO("Esforço", 0f, 100f, 10f, Dado.CARGA),
    AQUECIMENTO("Aquecimento", 0f, 25f, 2.5f, null),
    TRANSITO("No trânsito", 60f, 130f, 10f, Dado.VELOCIDADE),
    AR("Ar que entra", 0f, 80f, 10f, Dado.AR)
}

data class Avaliacao(val item: Item, val valor: Float?, val texto: String, val recado: String, val nivel: Nivel = Nivel.IDEAL)

object Saude {
    const val AQUECIMENTO_MAX = 15f
    private val BR = Locale.forLanguageTag("pt-BR")

    fun zonas(i: Item, agua: Limites): List<Pair<Float, Nivel>> = when (i) {
        Item.BATERIA -> listOf(12.4f to Nivel.CRITICO, 13.2f to Nivel.ATENCAO, 14.9f to Nivel.IDEAL, 15.3f to Nivel.ATENCAO, 16f to Nivel.CRITICO)
        Item.MISTURA -> listOf(-10f to Nivel.ATENCAO, 10f to Nivel.IDEAL, 25f to Nivel.ATENCAO)
        Item.ESFORCO -> listOf(80f to Nivel.IDEAL, 100f to Nivel.ATENCAO)
        Item.AQUECIMENTO -> listOf(AQUECIMENTO_MAX to Nivel.IDEAL, 25f to Nivel.ATENCAO)
        Item.TRANSITO -> listOf(agua.atencao.toFloat() to Nivel.IDEAL, agua.critico.toFloat() to Nivel.ATENCAO, 130f to Nivel.CRITICO)
        Item.AR -> listOf(55f to Nivel.IDEAL, 80f to Nivel.ATENCAO)
    }

    fun avaliar(e: EstadoPainel, agua: Limites): List<Avaliacao> = Item.entries.map { avaliar(it, e, agua) }

    fun avisos(e: EstadoPainel, agua: Limites) = avaliar(e, agua).count { it.nivel > Nivel.IDEAL } +
        (e.falhas?.let { if (it.luz) maxOf(1, it.todas.size) else it.todas.size } ?: 0)

    private fun avaliar(i: Item, e: EstadoPainel, agua: Limites): Avaliacao {
        val t = e.tendencia
        fun vazio(recado: String = "Sem leitura") = Avaliacao(i, null, "--", recado)
        if (i.dado != null && e.suportados != null && i.dado.numero !in e.suportados) return vazio("Não informado")
        return when (i) {
            Item.BATERIA -> {
                val v = e.volts ?: return vazio()
                Avaliacao(i, v, String.format(BR, "%.1f V", v), when {
                    (e.rpm ?: 0) <= 400 -> "Motor desligado"
                    t.bateria == Nivel.IDEAL -> "Carregando"
                    v > 14f -> "Carga alta"
                    t.bateria == Nivel.CRITICO -> "Não carrega"
                    else -> "Carga baixa"
                }, t.bateria)
            }
            Item.MISTURA -> {
                val longo = e.dados[Dado.LONGO] ?: return vazio()
                val v = longo + (t.curto ?: 0f)
                val malha = e.dados[Dado.MALHA]
                val esperando = malha != null && malha != MALHA_FECHADA
                Avaliacao(i, v, String.format(BR, "%+d %%", Math.round(v)), when {
                    esperando -> "Sem corrigir"
                    v > 10f -> "Pobre"
                    v < -10f -> "Rica"
                    abs(v) > 8f -> "No limite"
                    else -> "Equilibrada"
                }, if (!esperando && abs(v) > 10f) Nivel.ATENCAO else Nivel.IDEAL)
            }
            Item.ESFORCO -> {
                val v = e.dados[Dado.CARGA] ?: return vazio()
                Avaliacao(i, v, "${Math.round(v)} %", if (v < 40) "Leve" else if (v < 80) "Médio" else "Alto")
            }
            Item.AQUECIMENTO -> {
                val v = t.aquecimento ?: return vazio("Só motor frio")
                val demorou = v > AQUECIMENTO_MAX
                Avaliacao(i, v, "${Math.round(v)} min", if (demorou) "Demorado" else if (t.aquecendo) "Aquecendo" else "Normal", if (demorou) Nivel.ATENCAO else Nivel.IDEAL)
            }
            Item.TRANSITO -> {
                val v = t.parado ?: return vazio("Não parou ainda")
                val n = maxOf(agua.nivel(v), Nivel.IDEAL)
                Avaliacao(i, v.toFloat(), "$v °C", if (n == Nivel.IDEAL) "Estável" else "Esquentando", n)
            }
            Item.AR -> {
                val v = e.dados[Dado.AR] ?: return vazio()
                Avaliacao(i, v, "${Math.round(v)} °C", if (v < 55) "Normal" else "Quente")
            }
        }
    }
}

data class Ponto(val ms: Long, val v: Float)

data class Sondas(val um: List<Ponto> = emptyList(), val dois: List<Ponto> = emptyList(), val giro: List<Ponto> = emptyList()) {
    fun com(d: Dado, p: Ponto): Sondas {
        fun List<Ponto>.mais() = filter { p.ms - it.ms <= JANELA_MS } + p
        return when (d) { Dado.SONDA1 -> copy(um = um.mais()); Dado.SONDA2 -> copy(dois = dois.mais()); Dado.GIRO -> copy(giro = giro.mais()); else -> this }
    }

    /** Acelerando ou soltando, a sonda sai do ritmo sem ter defeito. */
    val giroConstante: Boolean
        get() = giro.size >= 3 && giro.minOf { it.v }.let { m -> val x = giro.maxOf { it.v }; m >= 500 && x <= Manual.GIRO_MAX && x - m <= 500 }

    companion object { const val JANELA_MS = 10_000L }
}

/** [nivel] nulo quando ainda nao da para julgar. */
data class Parecer(val estado: String, val detalhe: String, val nivel: Nivel? = null)

/** Leitura simplificada das sondas. E uma pista, nao um laudo: escape furado e fiacao tambem mudam o sinal. */
object AnaliseSonda {
    private const val POBRE = .35f
    private const val RICA = .55f

    /** Quantas vezes o sinal foi de pobre para rico. */
    fun ciclos(p: List<Ponto>): Int {
        var baixo = false
        var n = 0
        for (x in p) if (x.v < POBRE) baixo = true else if (x.v > RICA && baixo) { n++; baixo = false }
        return n
    }

    fun amplitude(p: List<Ponto>) = if (p.isEmpty()) 0f else p.maxOf { it.v } - p.minOf { it.v }

    /** Leituras por segundo. */
    fun taxa(p: List<Ponto>): Float {
        val dur = if (p.size < 2) 0 else p.last().ms - p.first().ms
        return if (dur <= 0) 0f else (p.size - 1) * 1000f / dur
    }

    /** Tempo, em ms, de cada subida de 0,3 a 0,6 V e de cada descida. Entre duas leituras, supoe uma reta. */
    fun trocas(p: List<Ponto>): Pair<List<Float>, List<Float>> = subidas(p) to subidas(p.map { it.copy(v = .9f - it.v) })

    private fun subidas(p: List<Ponto>): List<Float> = buildList {
        var saiu: Float? = null
        for ((a, b) in p.zipWithNext()) {
            fun em(v: Float) = a.ms + (b.ms - a.ms) * (v - a.v) / (b.v - a.v)
            if (a.v <= .3f && b.v > .3f) saiu = em(.3f)
            if (b.v <= .3f) saiu = null
            if (b.v >= .6f) { saiu?.let { add(em(.6f) - it) }; saiu = null }
        }
    }

    fun primeira(s: Sondas, malha: Float?, agua: Int?): Parecer {
        val p = s.um
        if (p.size < 3) return Parecer("--", "Sem leitura")
        if (p.last().ms - p.first().ms < 8000) return Parecer("Medindo", "Aguarde 10 segundos")
        if (agua != null && agua < Manual.AGUA_MIN) return Parecer("Aquecendo", "Avalie com o motor quente")
        if (malha != null && malha != MALHA_FECHADA) return Parecer("Em espera", "A injeção não a está usando")
        if (taxa(p) < 4f) return Parecer("Sem avaliar", "O adaptador lê devagar demais")
        val c = ciclos(p)
        val vezes = if (c == 1) "1 ciclo em 10 s" else "$c ciclos em 10 s"
        return when {
            amplitude(p) < Manual.CURSO_MIN -> Parecer("Parada", if (p.all { it.v in Manual.FIO_ABERTO }) "Tensão de fio aberto" else "Não está oscilando", Nivel.ATENCAO)
            c >= 5 -> Parecer("Rápida", vezes, Nivel.IDEAL)
            c >= Manual.TROCAS_MIN -> Parecer("Normal", vezes, Nivel.IDEAL)
            s.giroConstante -> Parecer("Lenta", vezes, Nivel.ATENCAO)
            else -> Parecer("Sem avaliar", "Mantenha o giro constante")
        }
    }

    fun segunda(p: List<Ponto>): Parecer = when {
        p.size < 3 -> Parecer("--", "Sem leitura")
        p.last().ms - p.first().ms >= 8000 && p.all { it.v in Manual.FIO_ABERTO } -> Parecer("Parada", "Tensão de fio aberto", Nivel.ATENCAO)
        amplitude(p) < .3f -> Parecer("Estável", "Quase não oscila, normal", Nivel.IDEAL)
        else -> Parecer("Oscilando", "Comum ao acelerar e soltar")
    }
}
