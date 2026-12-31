package br.i30.painel

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.ConnectivityManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import br.i30.painel.obd.ItemDiagnostico
import br.i30.painel.obd.Medidas
import br.i30.painel.obd.Sessao
import br.i30.painel.obd.Transporte
import br.i30.painel.obd.TransporteBluetooth
import br.i30.painel.obd.TransporteWifi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Mantem a conexao, as leituras e os alertas, com a tela aberta ou nao. */
@SuppressLint("StaticFieldLeak") // guarda so o contexto da aplicacao
object Monitor {
    private const val VALIDADE_MS = 10_000L
    private const val PARADO_MAX_MS = 5 * 60_000L
    private const val VALIDADE_EXTRA_MS = 40_000L
    private const val FALHAS_A_CADA_MS = 60_000L
    private const val FALHAS_GRAVANDO_MS = 30_000L
    private const val FIM_SEM_CARRO_MS = 120_000L
    private const val FIM_MOTOR_PARADO_MS = 60_000L

    private lateinit var app: Context
    lateinit var prefs: Preferencias
        private set
    val registro = Registro()

    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _estado = MutableStateFlow(EstadoPainel())
    val estado = _estado.asStateFlow()
    private val _sondas = MutableStateFlow(Sondas())
    val sondas = _sondas.asStateFlow()
    private val _gravacao = MutableStateFlow(Gravacao())
    val gravacao = _gravacao.asStateFlow()
    private val _analises = MutableStateFlow(Analises())
    val analises = _analises.asStateFlow()

    private val acompanhamento = Acompanhamento()
    private val quando = ConcurrentHashMap<Dado, Long>()
    @Volatile private var gravador: Gravador? = null
    @Volatile private var investigador: Investigador? = null
    @Volatile private var inicioGravacao = 0L
    @Volatile private var falhasNaGravacao: Falhas? = null
    @Volatile private var retratos = emptyList<String>()
    /** Quem parou foi o usuario: nao recomeca sozinho ate o motor desligar. */
    @Volatile private var paradaPeloUsuario = false
    @Volatile private var ultimaResposta = 0L
    private val pasta by lazy { File(app.filesDir, "rodagens") }

    private val alarme = Alarme()
    private val acordar = Channel<Unit>(Channel.CONFLATED)
    private var trabalho: Job? = null
    @Volatile private var transporte: Transporte? = null
    @Volatile private var sessao: Sessao? = null
    @Volatile private var ultimaAgua = 0L
    @Volatile private var ultimoOleo = 0L
    @Volatile private var ultimoGiro = 0L
    @Volatile var telaVisivel = false
    /** A tela das sondas esta na frente: elas passam a ser lidas mais vezes. */
    @Volatile var telaSondas = false

    fun preparar(contexto: Context) {
        app = contexto.applicationContext
        prefs = Preferencias(app)
        _estado.value = EstadoPainel(fase = if (prefs.destino == null) Fase.SEM_ADAPTADOR else Fase.PARADO)
        escopo.launch { vigiar() }
        escopo.launch(Dispatchers.IO) {
            Rodagens.interrompidas(pasta).forEach(::guardar)
            contarRodagens(null)
            analisarUltima()
        }
    }

    // iniciar, parar e demonstrar sao chamados sempre na thread principal.

    fun iniciar() {
        if (trabalho?.isActive == true) { acordar.trySend(Unit); return }
        trocarTrabalho { conectarSempre() }
    }

    fun reiniciar() = trocarTrabalho { conectarSempre() }

    fun parar() {
        trocarTrabalho(null)
    }

    fun demonstrar() = trocarTrabalho { rodarDemo() }

    private fun trocarTrabalho(novo: (suspend () -> Unit)?) {
        val antigo = trabalho
        val aberto = transporte
        trabalho = escopo.launch {
            launch(Dispatchers.IO) { aberto?.fechar() } // destrava um connect() em andamento
            antigo?.cancelAndJoin()
            limpar(if (prefs.destino == null) Fase.SEM_ADAPTADOR else Fase.PARADO)
            novo?.invoke()
        }
    }

    fun silenciar() {
        alarme.silenciar()
        _estado.update { it.copy(silenciado = true) }
    }

    fun reativarSom() {
        alarme.reativar()
        _estado.update { it.copy(silenciado = false) }
    }

    private fun limpar(fase: Fase) {
        alarme.limpar()
        ultimaAgua = 0; ultimoOleo = 0; ultimoGiro = 0
        acompanhamento.limpar(); quando.clear()
        _sondas.value = Sondas()
        paradaPeloUsuario = false
        _estado.value = EstadoPainel(fase = fase)
    }

    private fun fase(f: Fase) = _estado.update { it.copy(fase = f) }

    private fun permitido(p: String) = ContextCompat.checkSelfPermission(app, p) == PackageManager.PERMISSION_GRANTED

    // ---------- conexao ----------

    private suspend fun conectarSempre() {
        var tentativa = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val destino = prefs.destino ?: return fase(Fase.SEM_ADAPTADOR)
            var leu = false
            try {
                val t = criarTransporte(destino)
                if (t != null) {
                    transporte = t
                    fase(Fase.CONECTANDO)
                    registro.anotar("Conectando em ${destino.nome}")
                    t.abrir()
                    registro.anotar("Conexão aberta")
                    _estado.update { it.copy(falha = null) }
                    val s = Sessao(t, registro::anotar)
                    s.iniciar()
                    sessao = s
                    lerSempre(s) { leu = true }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: SecurityException) {
                fase(Fase.SEM_PERMISSAO)
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                registro.anotar("Falha: ${e.message}")
                _estado.update { it.copy(fase = Fase.CONECTANDO, volts = null, dados = emptyMap(), falha = "Não consegui falar com ${destino.nome}.") }
            } finally {
                sessao = null
                transporte?.fechar()
                transporte = null
            }
            tentativa = if (leu) 0 else tentativa + 1
            withTimeoutOrNull((3000L * (tentativa + 1)).coerceAtMost(15_000L)) { acordar.receive() }
        }
    }

    private fun criarTransporte(d: Destino): Transporte? = when (d) {
        is Destino.Wifi -> TransporteWifi(app.getSystemService(ConnectivityManager::class.java), d.host, d.porta)
        is Destino.Bluetooth -> {
            val adaptador = app.getSystemService(BluetoothManager::class.java)?.adapter
            if (Build.VERSION.SDK_INT >= 31 && !permitido(Manifest.permission.BLUETOOTH_CONNECT)) {
                fase(Fase.SEM_PERMISSAO); null
            } else if (adaptador == null || !adaptador.isEnabled) {
                fase(Fase.BLUETOOTH_DESLIGADO); null
            } else TransporteBluetooth(adaptador, d.endereco)
        }
    }

    // ---------- leitura ----------

    private suspend fun lerSempre(s: Sessao, aoLer: () -> Unit) {
        var semCarroDesde = SystemClock.elapsedRealtime()
        while (true) {
            fase(Fase.PROCURANDO_CARRO)
            var soTensao = false
            if (s.acharCarro()) {
                aoLer()
                s.verificarSensores()
                _estado.update { it.copy(suportados = s.suportados) }
                fase(Fase.LENDO)
                var falhasEm = 0L
                var focoAntes = false
                var falhas = 0
                var paradoDesde = 0L
                while (falhas < 5) {
                    val foco = gravador != null || (telaSondas && telaVisivel)
                    // As leituras espacadas de antes fariam a sonda parecer mal medida.
                    if (foco && !focoAntes) _sondas.value = Sondas()
                    focoAntes = foco
                    val m = s.ciclo(foco, ::receber)
                    publicar(m, s.oleoDisponivel)
                    if (m.respondeu && SystemClock.elapsedRealtime() - falhasEm > (if (gravador != null) FALHAS_GRAVANDO_MS else FALHAS_A_CADA_MS)) {
                        falhasEm = SystemClock.elapsedRealtime()
                        s.falhas()?.let { f -> _estado.update { it.copy(falhas = f) }; compararFalhas(s, f) }
                    }
                    falhas = if (m.respondeu) 0 else falhas + 1
                    val agora = SystemClock.elapsedRealtime()
                    if (m.rpm != 0) paradoDesde = 0 else if (paradoDesde == 0L) paradoDesde = agora
                    gravarSozinho(m.rpm ?: 0, if (paradoDesde == 0L) 0 else agora - paradoDesde)
                    if (paradoDesde != 0L && agora - paradoDesde > PARADO_MAX_MS) { soTensao = true; break }
                    if (!foco) delay(200)
                }
                semCarroDesde = SystemClock.elapsedRealtime()
            }
            esperarMotor(s, soTensao, semCarroDesde)
        }
    }

    /** Com o motor desligado so consulta a tensao, que o adaptador mede sozinho, sem acordar o carro. */
    private suspend fun esperarMotor(s: Sessao, soTensao: Boolean, semCarroDesde: Long) {
        registro.anotar("Motor desligado ou carro sem resposta: leituras pausadas")
        paradaPeloUsuario = false
        _estado.update { it.copy(fase = Fase.AGUARDANDO_CARRO, dados = emptyMap()) }
        val inicio = SystemClock.elapsedRealtime()
        var menor = Float.MAX_VALUE
        while (true) {
            val v = s.tensao()
            _estado.update { it.copy(volts = v) }
            if (v != null) {
                if (v >= menor + 0.5f) return // o alternador comecou a carregar
                menor = minOf(menor, v)
            }
            if (withTimeoutOrNull(5000) { acordar.receive() } != null) return
            val agora = SystemClock.elapsedRealtime()
            // Nos primeiros minutos ainda insiste: pode ser so a chave que ainda nao foi ligada.
            if (!soTensao && agora - semCarroDesde < PARADO_MAX_MS && agora - inicio > 20_000) return
            // Adaptador que nao mede tensao: sobra tentar de vez em quando.
            if (v == null && agora - inicio > 60_000) return
        }
    }

    /** Chamado a cada valor que chega, no meio do ciclo. */
    private fun receber(d: Dado, v: Float) {
        val agora = SystemClock.elapsedRealtime()
        ultimaResposta = agora
        gravador?.anotar(agora, d, v)
        investigador?.medir((agora - inicioGravacao) / 1000f, d, v)
        if (d == Dado.SONDA1 || d == Dado.SONDA2 || d == Dado.GIRO) _sondas.update { it.com(d, Ponto(agora, v)) }
        if (d in Dado.EXTRAS) {
            quando[d] = agora
            _estado.update { it.copy(dados = it.dados + (d to v)) }
        }
        if (d == Dado.CURTO) curtoNovo = v
    }

    @Volatile private var curtoNovo: Float? = null

    private fun publicar(m: Medidas, oleoDisponivel: Boolean?) {
        val agora = SystemClock.elapsedRealtime()
        val tendencia = acompanhamento.medir(agora, m.agua, m.rpm, m.volts, _estado.value.dados[Dado.VELOCIDADE], curtoNovo)
        curtoNovo = null
        if (m.agua != null) ultimaAgua = agora
        if (m.oleo != null) ultimoOleo = agora
        if (m.rpm != null) ultimoGiro = agora
        _estado.update {
            it.copy(
                agua = if (m.agua != null) leitura(Sensor.AGUA, m.agua) else it.agua,
                oleo = if (m.oleo != null) leitura(Sensor.OLEO, m.oleo) else it.oleo,
                rpm = m.rpm ?: it.rpm, volts = m.volts, oleoDisponivel = oleoDisponivel, tendencia = tendencia
            )
        }
        anotarHistorico(agora / 1000f, 5f)
        conferirSilencio()
        investigador?.let { i ->
            if (agora - concluidoEm > 2000) { concluidoEm = agora; val c = i.concluir(); _analises.update { it.copy(atual = c) } }
        }
    }

    private var concluidoEm = 0L

    private fun leitura(s: Sensor, v: Int) = Leitura(v, alarme.avaliar(s, v, prefs.limites(s))!!)

    private fun conferirSilencio() {
        if (_estado.value.critico == null || alarme.deveTocar()) _estado.update { it.copy(silenciado = false) }
    }

    private fun anotarHistorico(seg: Float, passo: Float) = _estado.update { e ->
        val ultima = e.historico.lastOrNull()
        if (ultima != null && seg - ultima.seg < passo) e
        else e.copy(historico = e.historico.filter { seg - it.seg <= 610f } + Amostra(seg, e.oleo?.valor, e.agua?.valor))
    }

    // ---------- gravacao da rodagem ----------

    val versao: String get() = app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: ""

    private fun gravarSozinho(rpm: Int, paradoMs: Long) {
        if (rpm == 0 && paradoMs > 0) paradaPeloUsuario = false
        if (gravador != null) { if (_gravacao.value.automatica && paradoMs > FIM_MOTOR_PARADO_MS) encerrar() }
        else if (prefs.gravarSempre && !paradaPeloUsuario && rpm > 400) gravar(automatica = true)
    }

    fun gravar(automatica: Boolean = false) {
        if (gravador != null || _gravacao.value.inicio != null) return
        val s = sessao
        if (_estado.value.fase != Fase.LENDO || s == null) {
            _gravacao.update { it.copy(recado = if (_estado.value.fase == Fase.DEMO) "Na demonstração não há o que gravar" else "Ligue o carro e conecte o OBD para gravar") }
            return
        }
        val agora = SystemClock.elapsedRealtime()
        _gravacao.update { it.copy(inicio = agora, automatica = automatica, recado = null) }
        escopo.launch(Dispatchers.IO) {
            try {
                val nome = "rodagem-i30-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
                val cabecalho = listOf(
                    "Painel i30 $versao, início em " + SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.ROOT).format(Date()),
                    if (automatica) Rodagens.AUTOMATICA else "Gravação pedida pelo usuário",
                    Investigador.SENSORES + " " + s.suportados.sorted().joinToString(" ") { "%02X".format(it) }
                )
                inicioGravacao = agora
                falhasNaGravacao = null; retratos = emptyList()
                investigador = Investigador().also { cabecalho.forEach(it::anotacao) }
                gravador = Gravador(pasta, nome, agora, cabecalho)
                ultimaResposta = agora
                val f = s.falhas()
                falhasNaGravacao = f
                retratos = s.retrato()
                comentar(textoFalhas("no início", f) + retratos + s.testesSonda())
            } catch (e: IOException) {
                registro.anotar("Gravação: ${e.message}")
                if (gravador == null) _gravacao.update { it.copy(inicio = null, recado = "Não consegui começar a gravar") }
            }
        }
    }

    private fun textoFalhas(momento: String, f: Falhas?): List<String> {
        if (f == null) return listOf("Códigos de falha $momento: o carro não informou")
        val codigos = f.todas.map { nomear(it, it in f.pendentes) }
        return listOf("Luz da injeção $momento: " + (if (f.luz) "acesa" else "apagada"), "Códigos de falha $momento: " + codigos.joinToString("; ").ifEmpty { "nenhum" })
    }

    private fun comentar(linhas: List<String>) {
        gravador?.comentar(linhas)
        investigador?.let { linhas.forEach(it::anotacao) }
    }

    /** Marca o momento em que a luz ou um codigo aparece durante a gravacao. */
    private suspend fun compararFalhas(s: Sessao, f: Falhas) {
        if (gravador == null) return
        val antes = falhasNaGravacao
        falhasNaGravacao = f
        if (antes == null) return comentar(textoFalhas("no início", f)) // a primeira consulta falhou
        val seg = ((SystemClock.elapsedRealtime() - inicioGravacao) / 1000).toInt()
        val hora = "Aos %02d:%02d".format(seg / 60, seg % 60)
        val novos = f.todas - antes.todas.toSet()
        val confirmados = f.confirmadas.filter { it in antes.pendentes }
        if (novos.isNotEmpty()) comentar(listOf("$hora apareceu " + novos.joinToString("; ") { nomear(it, it in f.pendentes) }) + s.retrato().filter { it !in retratos })
        if (confirmados.isNotEmpty()) comentar(listOf("$hora passou de pendente a confirmado: " + confirmados.joinToString("; ") { nomear(it, false) }))
        if (f.luz != antes.luz) comentar(listOf("$hora a luz da injeção " + if (f.luz) "acendeu" else "apagou"))
    }

    private fun nomear(codigo: String, pendente: Boolean) = "$codigo ${Codigos.explicar(codigo)}" + if (pendente) " (pendente)" else ""

    fun pararGravacao() { paradaPeloUsuario = true; encerrar() }

    @Synchronized
    private fun encerrar() {
        val g = gravador ?: return
        gravador = null
        investigador = null
        _gravacao.update { it.copy(inicio = null, recado = "Montando o relatório") }
        escopo.launch(Dispatchers.IO) {
            g.comentar(textoFalhas("no fim", _estado.value.falhas))
            val parcial = g.fechar()
            val curta = Rodagens.descartavel(parcial)
            val pronto = guardar(parcial)
            contarRodagens(if (curta) "Rodagem de menos de 1 minuto, não guardei" else if (pronto == null) "Não consegui guardar a rodagem" else null)
            analisarUltima()
        }
    }

    /** A conclusao da ultima rodagem guardada, que tambem vale quando o app acabou de abrir. */
    private fun analisarUltima() {
        val f = _gravacao.value.arquivos.firstOrNull()
        val c = f?.let { runCatching { it.useLines(block = Investigador::analisar) }.getOrNull() }
        _analises.update { it.copy(atual = if (gravador == null) null else it.atual, anterior = c) }
    }

    /** Fecha o arquivo com o relatorio e deixa uma copia em Download, para levar por pendrive. */
    private fun guardar(parcial: File): File? = runCatching {
        if (Rodagens.descartavel(parcial)) { parcial.delete(); return null }
        val f = Rodagens.concluir(parcial, prefs.limites(Sensor.AGUA), prefs.limites(Sensor.OLEO))
        runCatching { Baixados.salvar(app, f.name, "text/csv") { saida -> f.inputStream().use { it.copyTo(saida) } } }
            .onFailure { registro.anotar("Cópia em Download: ${it.message}") }
        Rodagens.limparAntigas(pasta)
        f
    }.onFailure { registro.anotar("Gravação: ${it.message}") }.getOrNull()

    private fun contarRodagens(recado: String?) {
        val todas = Rodagens.listar(pasta)
        _gravacao.update { it.copy(arquivos = todas, ultima = todas.firstOrNull()?.let { f -> Rodagem(f, Rodagens.duracao(f)) }, recado = recado) }
    }

    fun recadoGravacao(texto: String?) = _gravacao.update { it.copy(recado = texto) }

    // ---------- demonstracao ----------

    private suspend fun rodarDemo() {
        fase(Fase.DEMO)
        val inicio = SystemClock.elapsedRealtime()
        while (true) {
            val t = (SystemClock.elapsedRealtime() - inicio) / Demo.DURACAO_MS.toFloat()
            if (t >= 1f) break
            _estado.update {
                it.copy(
                    oleo = leitura(Sensor.OLEO, Demo.oleo(t)), agua = leitura(Sensor.AGUA, Demo.agua(t)),
                    oleoDisponivel = true, rpm = Demo.rpm(t), volts = if (t < .2f) 14.3f else 14.1f,
                    dados = Demo.dados(t), falhas = Falhas(false, emptyList(), emptyList()), tendencia = Demo.TENDENCIA
                )
            }
            val ms = SystemClock.elapsedRealtime()
            _sondas.update { it.com(Dado.SONDA1, Ponto(ms, Demo.sonda1(ms))).com(Dado.SONDA2, Ponto(ms, Demo.sonda2(ms))) }
            anotarHistorico(t * Demo.SEGUNDOS_SIMULADOS, 6f)
            conferirSilencio()
            delay(120)
        }
        limpar(if (prefs.destino == null) Fase.SEM_ADAPTADOR else Fase.PARADO)
        if (prefs.destino != null) conectarSempre()
    }

    // ---------- vigia: leitura velha some da tela e o alarme toca ----------

    private suspend fun vigiar() {
        val antes = mutableMapOf<Sensor, Nivel?>()
        while (true) {
            val e = _estado.value
            if (e.fase != Fase.DEMO) {
                val agora = SystemClock.elapsedRealtime()
                // Um numero congelado na tela seria pior do que nenhum.
                if (e.agua != null && agora - ultimaAgua > VALIDADE_MS) {
                    alarme.avaliar(Sensor.AGUA, null, prefs.limites(Sensor.AGUA)); _estado.update { it.copy(agua = null) }
                }
                if (e.oleo != null && agora - ultimoOleo > VALIDADE_MS) {
                    alarme.avaliar(Sensor.OLEO, null, prefs.limites(Sensor.OLEO)); _estado.update { it.copy(oleo = null) }
                }
                if (e.rpm != null && agora - ultimoGiro > VALIDADE_MS) _estado.update { it.copy(rpm = null) }
                val velhos = e.dados.keys.filter { agora - (quando[it] ?: 0L) > VALIDADE_EXTRA_MS }
                if (velhos.isNotEmpty()) _estado.update { it.copy(dados = it.dados - velhos.toSet()) }
                val s = _sondas.value
                if (s.um.isNotEmpty() && agora - maxOf(s.um.last().ms, s.dois.lastOrNull()?.ms ?: 0L) > VALIDADE_MS) _sondas.value = Sondas()
            }
            // Desligou o carro sem parar a gravacao: encerra sozinho.
            if (gravador != null && SystemClock.elapsedRealtime() - ultimaResposta > FIM_SEM_CARRO_MS) encerrar()
            val entrouEmAtencao = Sensor.entries.any {
                val n = e.leitura(it)?.nivel
                val subiu = n == Nivel.ATENCAO && (antes[it] == Nivel.IDEAL || antes[it] == Nivel.FRIO)
                antes[it] = n
                subiu
            }
            when {
                !prefs.som -> {}
                alarme.deveTocar() -> tocar(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 600)
                entrouEmAtencao -> tocar(ToneGenerator.TONE_PROP_BEEP2, 300)
            }
            delay(1000)
        }
    }

    private var tom: ToneGenerator? = null

    /** Canal de musica: e o que sempre sai pelos alto-falantes do carro. */
    fun tocar(som: Int = ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, ms: Int = 600) {
        runCatching {
            val t = tom ?: ToneGenerator(AudioManager.STREAM_MUSIC, ToneGenerator.MAX_VOLUME).also { tom = it }
            t.startTone(som, ms)
        }.onFailure { tom = null }
    }

    // ---------- diagnostico ----------

    /** Devolve false se nao ha conexao com o adaptador. */
    suspend fun diagnosticar(emitir: (ItemDiagnostico) -> Unit): Boolean {
        val s = sessao ?: return false
        return try { s.diagnosticar(emitir); true } catch (e: IOException) { registro.anotar("Diagnóstico interrompido: ${e.message}"); false }
    }
}
