package br.i30.painel.obd

import br.i30.painel.Codigos
import br.i30.painel.Dado
import br.i30.painel.Falhas
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

data class Medidas(
    val agua: Int? = null,
    val oleo: Int? = null,
    val rpm: Int? = null,
    val volts: Float? = null,
    /** O modulo do motor respondeu pelo menos uma pergunta neste ciclo. */
    val respondeu: Boolean = false
)

data class ItemDiagnostico(val nome: String, val resultado: String)

/** Conversa com um ELM327. Usa somente comandos de leitura: nada e gravado no carro. */
class Sessao(private val transporte: Transporte, private val registrar: (String) -> Unit) {
    private val trava = Mutex()
    private var silencios = 0
    private var ciclos = 0
    private var testesOleo = 0
    private var volts: Float? = null
    private var vez = 0
    private var agua: List<Int>? = null
    /** Pedir uma resposta so ("01051") evita que o adaptador fique esperando outras. Nem todo clone aceita. */
    private var sufixo = ""

    var suportados: Set<Int> = emptySet()
        private set

    /** null enquanto ainda nao da para saber se o carro informa a temperatura do oleo. */
    var oleoDisponivel: Boolean? = null
        private set

    /** [rotina] marca as leituras repetidas: elas nao enchem o registro e o inicio da conversa fica guardado. */
    private suspend fun comando(texto: String, limiteMs: Long = 3000, rotina: Boolean = false): String = trava.withLock {
        try {
            val r = transporte.perguntar(texto, limiteMs)
            silencios = 0
            if (!rotina || ciclos < 5 || ciclos % 30 == 0 || Elm.erro(r) != null) registrar("$texto -> " + r.trim().replace(Regex("[\\r\\n]+"), " | ").ifEmpty { "(vazio)" })
            r
        } catch (e: TempoEsgotado) {
            registrar("$texto -> (sem resposta)")
            // O adaptador sempre devolve '>'; silencio repetido significa que a conexao caiu.
            if (++silencios >= 3) throw IOException("O adaptador parou de responder", e)
            delay(200)
            ""
        }
    }

    suspend fun iniciar() {
        delay(500) // os clones perdem o primeiro comando se ele chega logo apos a conexao
        comando("ATZ", 5000)
        for (c in listOf("ATE0", "ATL0", "ATS0", "ATH0", "ATSP0")) comando(c)
    }

    /** Procura o protocolo do carro. A primeira busca pode levar varios segundos. */
    suspend fun acharCarro(): Boolean {
        val r = comando("0100", 20_000)
        suportados = Elm.pidsSuportados(r, 0)
        return Elm.dados(r, "4100").isNotEmpty()
    }

    suspend fun verificarSensores() {
        testesOleo = 0
        if (0x20 in suportados) suportados = suportados + Elm.pidsSuportados(comando("0120"), 0x20)
        suportados = suportados + Elm.pidsSuportados(comando("0140"), 0x40)
        oleoDisponivel = if (0x5C in suportados) true else null
        sufixo = if (Elm.dados(comando("01051"), "4105").isNotEmpty()) "1" else ""
    }

    suspend fun tensao(): Float? = Elm.tensao(comando("ATRV", rotina = true))

    private suspend fun pid(pid: String): List<Int>? = Elm.dados(comando("01$pid$sufixo", rotina = true), "41$pid").firstOrNull()

    private suspend fun medir(d: Dado, aoMedir: (Dado, Float) -> Unit): List<Int>? {
        if (d.numero !in suportados && d != Dado.GIRO && d != Dado.AGUA && d != Dado.OLEO) return null
        val b = pid(d.pid)
        Elm.valor(d, b)?.let { aoMedir(d, it) }
        return b
    }

    private suspend fun lerOleo(aoMedir: (Dado, Float) -> Unit): Int? {
        if (oleoDisponivel == false) return null
        val oleo = Elm.temperatura(medir(Dado.OLEO, aoMedir))
        // Mesmo sem declarar, alguns modulos respondem. Desiste depois de 3 tentativas sem valor valido.
        if (oleo != null) { oleoDisponivel = true; testesOleo = 0 }
        else if (agua != null && ++testesOleo >= 3) oleoDisponivel = false
        return oleo
    }

    private suspend fun lerExtra(lista: List<Dado>, aoMedir: (Dado, Float) -> Unit) {
        val tem = lista.filter { it.numero in suportados }
        if (tem.isNotEmpty()) medir(tem[vez++ % tem.size], aoMedir)
    }

    /**
     * Uma volta de leituras. Com [foco] nas sondas, a sonda 1 e lida entre todas as outras,
     * porque o que interessa nela e a velocidade com que o sinal sobe e desce.
     */
    suspend fun ciclo(foco: Boolean = false, aoMedir: (Dado, Float) -> Unit = { _, _ -> }): Medidas {
        val giro: List<Int>?
        val oleo: Int?
        val aguaNova: List<Int>?
        if (foco) {
            medir(Dado.SONDA1, aoMedir)
            giro = medir(Dado.GIRO, aoMedir)
            medir(Dado.SONDA1, aoMedir)
            medir(Dado.SONDA2, aoMedir)
            medir(Dado.SONDA1, aoMedir)
            medir(Dado.CURTO, aoMedir)
            medir(Dado.SONDA1, aoMedir)
            // Temperatura muda devagar: divide a vez com o que a analise precisa ver mudar rapido.
            val vezDaTemperatura = ciclos % 2 == 0
            oleo = if (vezDaTemperatura && oleoDisponivel != false) lerOleo(aoMedir) else { lerExtra(EXTRAS_FOCO, aoMedir); null }
            medir(Dado.SONDA1, aoMedir)
            aguaNova = if (vezDaTemperatura) medir(Dado.AGUA, aoMedir).also { agua = it } else { medir(Dado.CARGA, aoMedir); null }
        } else {
            giro = medir(Dado.GIRO, aoMedir)
            aguaNova = medir(Dado.AGUA, aoMedir).also { agua = it }
            oleo = lerOleo(aoMedir)
            repeat(2) { lerExtra(Dado.EXTRAS, aoMedir) }
        }
        if (ciclos++ % (if (foco) 5 else 10) == 0) tensao()?.let { volts = it; aoMedir(Dado.VOLTS, it) }
        return Medidas(
            agua = Elm.temperatura(aguaNova),
            oleo = oleo,
            rpm = Elm.rotacao(giro),
            volts = volts,
            respondeu = giro != null || aguaNova != null
        )
    }

    // ---------- falhas: so leitura, o app nao tem comando para apagar codigos ----------

    suspend fun falhas(): Falhas? {
        val estado = Elm.dados(comando("0101", rotina = true), "4101").ifEmpty { return null }
        val confirmadas = Elm.codigos(comando("03", rotina = true), "43")
        val pendentes = Elm.codigos(comando("07", rotina = true), "47") - confirmadas.toSet()
        return Falhas(estado.any { (it.firstOrNull() ?: 0) and 0x80 != 0 }, confirmadas, pendentes)
    }

    /** Situacao do motor que o modulo guardou quando gravou a falha. */
    suspend fun retrato(): List<String> {
        val b = Elm.dados(comando("020200"), "420200").firstOrNull() ?: return emptyList()
        if (b.size < 2 || (b[0] == 0 && b[1] == 0)) return emptyList()
        val valores = listOf(Dado.GIRO, Dado.AGUA, Dado.CARGA, Dado.VELOCIDADE, Dado.CURTO, Dado.LONGO).mapNotNull { d ->
            Elm.valor(d, Elm.dados(comando("02${d.pid}00"), "42${d.pid}00").firstOrNull())?.let { "${d.coluna} %.1f".format(java.util.Locale.ROOT, it) }
        }
        return listOf("Retrato da falha ${Elm.codigo(b[0], b[1])}: " + valores.joinToString(", "))
    }

    /** Resultado do teste que o proprio modulo da injecao faz na sonda 1, com o limite que ele aceita. */
    suspend fun testesSonda(): List<String> {
        val can = Elm.dados(comando("0601"), "46").flatMap { it.chunked(9) }.filter { it.size == 9 && it[0] == 1 }
        if (can.isNotEmpty()) return can.map { t ->
            fun n(i: Int): Int { val v = t[i] * 256 + t[i + 1]; return if (t[2] >= 0x80 && v > 32767) v - 65536 else v }
            val (v, min, max) = Triple(n(3), n(5), n(7))
            "Teste %02X da sonda 1%s: valor %d, aceito de %d a %d (%s), %s".format(
                t[1], TESTES[t[1]]?.let { " ($it)" } ?: "", v, min, max, if (t[2] == 0x10) "ms" else "unidade %02X".format(t[2]), if (v in min..max) "passou" else "reprovou")
        }
        // Carros anteriores ao CAN usam o servico 05.
        return listOf("05", "06").mapNotNull { t ->
            val b = Elm.dados(comando("05${t}01"), "45${t}01").firstOrNull()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            "Teste $t da sonda 1 (${TESTES[t.toInt()]}): ${b[0] * 4} ms" + if (b.size >= 3) ", aceito de ${b[1] * 4} a ${b[2] * 4} ms, " + (if (b[0] in b[1]..b[2]) "passou" else "reprovou") else ""
        }
    }

    suspend fun diagnosticar(emitir: (ItemDiagnostico) -> Unit) {
        fun hex(b: List<Int>) = b.joinToString(" ") { "%02X".format(it) }
        fun falha(r: String) = when (Elm.erro(r)) {
            "NODATA" -> "O carro não informa"
            null -> when {
                r.isBlank() -> "Sem resposta"
                Elm.mensagens(r).any { it.startsWith("7F") } -> "O carro não aceita este código"
                else -> "Resposta desconhecida"
            }
            else -> "Erro: " + r.trim().take(40)
        }
        emitir(ItemDiagnostico("Adaptador", comando("ATI").trim().ifEmpty { "Não se identificou" }))
        emitir(ItemDiagnostico("Bateria", tensao()?.let { "%.1f V".format(it) } ?: "Não informada"))
        val carro = comando("0100", 20_000)
        val achou = Elm.dados(carro, "4100").isNotEmpty()
        emitir(ItemDiagnostico("Módulo do motor", if (achou) "Respondeu" else falha(carro)))
        emitir(ItemDiagnostico("Protocolo", comando("ATDP").trim().ifEmpty { "Desconhecido" }))
        if (!achou) return
        val pids = Elm.pidsSuportados(carro, 0) + Elm.pidsSuportados(comando("0120"), 0x20) + Elm.pidsSuportados(comando("0140"), 0x40)
        emitir(ItemDiagnostico("Sensores que o carro informa", pids.sorted().joinToString(" ") { "%02X".format(it) }))
        val f = falhas()
        emitir(ItemDiagnostico("Luz da injeção", when (f?.luz) { true -> "Acesa"; false -> "Apagada"; null -> "Não informada" }))
        emitir(ItemDiagnostico("Códigos de falha", f?.let { x ->
            (x.confirmadas.map { "$it ${Codigos.explicar(it)}" } + x.pendentes.map { "$it ${Codigos.explicar(it)} (pendente)" }).joinToString("\n").ifEmpty { "Nenhum" }
        } ?: "Não informados"))
        retrato().forEach { emitir(ItemDiagnostico("Quando a falha foi gravada", it)) }
        for ((d, nome) in listOf(Dado.SONDA1 to "Sonda 1 (0114)", Dado.SONDA2 to "Sonda 2 (0115)")) {
            val r = comando("01${d.pid}")
            emitir(ItemDiagnostico(nome, Elm.valor(d, Elm.dados(r, "41${d.pid}").firstOrNull())?.let { "%.2f V".format(it) } ?: falha(r)))
        }
        emitir(ItemDiagnostico("Teste da sonda 1 feito pelo carro", testesSonda().joinToString("\n").ifEmpty { "O carro não informa" }))

        val agua = comando("0105")
        val a = Elm.dados(agua, "4105").firstOrNull()
        emitir(ItemDiagnostico("Arrefecimento (0105)", Elm.temperatura(a)?.let { "$it °C" } ?: falha(agua)))

        val padrao = comando("015C")
        val o = Elm.dados(padrao, "415C").firstOrNull()
        emitir(ItemDiagnostico("Óleo, código padrão (015C)", when {
            o == null -> falha(padrao)
            else -> Elm.temperatura(o)?.let { "$it °C" } ?: "Respondeu sem sensor (${hex(o)})"
        }))

        // Codigos proprios da Hyundai: so mostrados aqui, nunca usados no painel sem confirmacao.
        for ((cmd, prefixo, nome) in listOf(
            Triple("22E001", "62E001", "Óleo, código Hyundai (22E001)"),
            Triple("2101", "6101", "Bloco Hyundai (2101)")
        )) {
            val r = comando(cmd, 5000)
            val d = Elm.dados(r, prefixo).firstOrNull()
            emitir(ItemDiagnostico(nome, if (d == null) falha(r) else "Respondeu ${d.size} bytes, veja o registro"))
        }
    }

    private companion object {
        val EXTRAS_FOCO = listOf(Dado.VELOCIDADE, Dado.LONGO, Dado.MALHA, Dado.VELOCIDADE, Dado.LONGO, Dado.MALHA, Dado.VELOCIDADE, Dado.AR)
        val TESTES = mapOf(
            5 to "tempo de rica para pobre", 6 to "tempo de pobre para rica", 7 to "menor tensão", 8 to "maior tensão",
            9 to "tempo entre trocas", 10 to "período"
        )
    }
}
