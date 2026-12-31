package br.i30.painel

const val TEMP_MIN = 20

enum class Sensor(val nome: String, val max: Int) {
    OLEO("Óleo do motor", 150),
    AGUA("Arrefecimento", 130)
}

enum class Nivel(val rotulo: String) { FRIO("Frio"), IDEAL("Ideal"), ATENCAO("Atenção"), CRITICO("Crítico") }

data class Limites(val frio: Int, val atencao: Int, val critico: Int) {
    fun nivel(t: Int): Nivel = when {
        t >= critico -> Nivel.CRITICO
        t >= atencao -> Nivel.ATENCAO
        t >= frio -> Nivel.IDEAL
        else -> Nivel.FRIO
    }

    fun entrada(n: Nivel): Int = when (n) {
        Nivel.CRITICO -> critico
        Nivel.ATENCAO -> atencao
        Nivel.IDEAL -> frio
        Nivel.FRIO -> Int.MIN_VALUE
    }
}

enum class Fase {
    SEM_ADAPTADOR, SEM_PERMISSAO, BLUETOOTH_DESLIGADO, PARADO, CONECTANDO, PROCURANDO_CARRO, AGUARDANDO_CARRO, LENDO, DEMO
}

data class Leitura(val valor: Int, val nivel: Nivel)

/** [seg] em segundos numa linha de tempo continua. */
data class Amostra(val seg: Float, val oleo: Int?, val agua: Int?)

data class EstadoPainel(
    val fase: Fase = Fase.SEM_ADAPTADOR,
    val oleo: Leitura? = null,
    val agua: Leitura? = null,
    val oleoDisponivel: Boolean? = null,
    val rpm: Int? = null,
    val volts: Float? = null,
    val historico: List<Amostra> = emptyList(),
    val silenciado: Boolean = false,
    /** Ultima falha de conexao, ate a proxima dar certo. */
    val falha: String? = null,
    val dados: Map<Dado, Float> = emptyMap(),
    /** Sensores que o carro diz ter; nulo ate perguntar. */
    val suportados: Set<Int>? = null,
    val falhas: Falhas? = null,
    val tendencia: Tendencia = Tendencia()
) {
    fun leitura(s: Sensor) = if (s == Sensor.OLEO) oleo else agua

    /** Em empate o arrefecimento vem primeiro: e o que obriga a parar o carro. */
    val critico: Sensor?
        get() = listOf(Sensor.AGUA, Sensor.OLEO).firstOrNull { leitura(it)?.nivel == Nivel.CRITICO }
}

/** Decide o nivel de cada sensor, evitando alarme por uma leitura isolada ou oscilando no limite. */
class Alarme {
    private val niveis = mutableMapOf<Sensor, Nivel>()
    private val confirmacoes = mutableMapOf<Sensor, Int>()
    private val silenciados = mutableSetOf<Sensor>()

    @Synchronized
    fun avaliar(sensor: Sensor, temp: Int?, limites: Limites): Nivel? {
        if (temp == null) {
            niveis -= sensor; confirmacoes -= sensor; silenciados -= sensor
            return null
        }
        val medido = limites.nivel(temp)
        val atual = niveis[sensor]
        val novo = when {
            medido == Nivel.CRITICO && atual != Nivel.CRITICO -> {
                val n = (confirmacoes[sensor] ?: 0) + 1
                confirmacoes[sensor] = n
                if (n >= 2) Nivel.CRITICO else Nivel.ATENCAO
            }
            atual != null && medido < atual && temp > limites.entrada(atual) - 2 -> atual
            else -> medido
        }
        if (medido != Nivel.CRITICO) confirmacoes -= sensor
        if (novo != Nivel.CRITICO) silenciados -= sensor
        niveis[sensor] = novo
        return novo
    }

    @Synchronized
    fun silenciar() { silenciados += niveis.filterValues { it == Nivel.CRITICO }.keys }

    @Synchronized
    fun reativar() = silenciados.clear()

    @Synchronized
    fun deveTocar(): Boolean = niveis.any { it.value == Nivel.CRITICO && it.key !in silenciados }

    @Synchronized
    fun limpar() { niveis.clear(); confirmacoes.clear(); silenciados.clear() }
}

/** Curvas simuladas da demonstracao: motor frio, uso normal, superaquecimento do oleo e volta ao normal. */
object Demo {
    const val DURACAO_MS = 32_000L
    const val SEGUNDOS_SIMULADOS = 1714f
    private val OLEO = listOf(0f to 22f, .1f to 38f, .22f to 66f, .34f to 90f, .5f to 98f, .62f to 104f, .72f to 121f, .8f to 131f, .84f to 134f, .92f to 112f, 1f to 99f)
    private val AGUA = listOf(0f to 24f, .1f to 61f, .18f to 84f, .34f to 91f, .5f to 92f, .62f to 95f, .72f to 101f, .8f to 106f, .84f to 108f, .92f to 97f, 1f to 92f)
    private val GIRO = listOf(0f to 1250f, .1f to 1100f, .34f to 1900f, .5f to 2150f, .72f to 4200f, .84f to 3900f, 1f to 2100f)

    private fun em(k: List<Pair<Float, Float>>, t: Float): Float {
        val i = k.indexOfFirst { it.first >= t }.coerceAtLeast(1)
        val (t0, v0) = k[i - 1]
        val (t1, v1) = k[i]
        return v0 + (v1 - v0) * ((t - t0) / (t1 - t0)).coerceIn(0f, 1f)
    }

    fun oleo(t: Float) = Math.round(em(OLEO, t))
    fun agua(t: Float) = Math.round(em(AGUA, t))
    fun rpm(t: Float) = Math.round(em(GIRO, t) / 50) * 50

    fun dados(t: Float): Map<Dado, Float> {
        val giro = em(GIRO, t)
        return mapOf(
            Dado.CARGA to 14f + (giro - 900f) / 55f, Dado.CURTO to 1f, Dado.LONGO to 2f, Dado.VELOCIDADE to giro / 40f,
            Dado.AR to 34f, Dado.MALHA to MALHA_FECHADA
        )
    }

    fun sonda1(ms: Long) = .45f + .38f * kotlin.math.tanh(3 * kotlin.math.sin(ms / 1250.0 * 2 * Math.PI)).toFloat()
    fun sonda2(ms: Long) = .68f + .02f * kotlin.math.sin(ms / 1700.0).toFloat()
    val CONCLUSAO = Conclusao(Situacao.SEM_DEFEITO, "Sonda 1 respondeu bem", "Foi rápida em 6 de 6 trechos.", emptyList(),
        listOf("Motor quente", "Giro constante", "Marcha lenta", "Acelerar e soltar").map { Etapa(it, 1, 1, "") })
    val TENDENCIA = Tendencia(aquecimento = 6f, parado = 94, curto = 1f)
}
