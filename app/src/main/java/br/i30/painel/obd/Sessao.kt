package br.i30.painel.obd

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
    suspend fun acharCarro(): Boolean = Elm.dados(comando("0100", 20_000), "4100").isNotEmpty()

    suspend fun verificarOleo() {
        testesOleo = 0
        val declarado = 0x5C in Elm.pidsSuportados(comando("0140"), 0x40)
        oleoDisponivel = if (declarado) true else null
    }

    suspend fun tensao(): Float? = Elm.tensao(comando("ATRV", rotina = true))

    private suspend fun pid(pid: String): List<Int>? = Elm.dados(comando("01$pid", rotina = true), "41$pid").firstOrNull()

    suspend fun ciclo(): Medidas {
        val giro = pid("0C")
        val agua = pid("05")
        var oleo: Int? = null
        if (oleoDisponivel != false) {
            oleo = Elm.temperatura(pid("5C"))
            // Mesmo sem declarar, alguns modulos respondem. Desiste depois de 3 ciclos sem valor valido.
            if (oleo != null) { oleoDisponivel = true; testesOleo = 0 }
            else if (agua != null && ++testesOleo >= 3) oleoDisponivel = false
        }
        if (ciclos++ % 10 == 0) volts = tensao() ?: volts
        return Medidas(
            agua = Elm.temperatura(agua),
            oleo = oleo,
            rpm = Elm.rotacao(giro),
            volts = volts,
            respondeu = giro != null || agua != null
        )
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
        comando("0120"); comando("0140")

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
}
