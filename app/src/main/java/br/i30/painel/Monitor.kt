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
import java.io.IOException

/** Mantem a conexao, as leituras e os alertas, com a tela aberta ou nao. */
@SuppressLint("StaticFieldLeak") // guarda so o contexto da aplicacao
object Monitor {
    private const val VALIDADE_MS = 10_000L
    private const val PARADO_MAX_MS = 5 * 60_000L

    private lateinit var app: Context
    lateinit var prefs: Preferencias
        private set
    val registro = Registro()

    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _estado = MutableStateFlow(EstadoPainel())
    val estado = _estado.asStateFlow()

    private val alarme = Alarme()
    private val acordar = Channel<Unit>(Channel.CONFLATED)
    private var trabalho: Job? = null
    @Volatile private var transporte: Transporte? = null
    @Volatile private var sessao: Sessao? = null
    @Volatile private var ultimaAgua = 0L
    @Volatile private var ultimoOleo = 0L
    @Volatile private var ultimoGiro = 0L
    @Volatile var telaVisivel = false

    fun preparar(contexto: Context) {
        app = contexto.applicationContext
        prefs = Preferencias(app)
        _estado.value = EstadoPainel(fase = if (prefs.destino == null) Fase.SEM_ADAPTADOR else Fase.PARADO)
        escopo.launch { vigiar() }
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
                _estado.update { it.copy(fase = Fase.CONECTANDO, volts = null, falha = "Não consegui falar com ${destino.nome}.") }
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
                s.verificarOleo()
                fase(Fase.LENDO)
                var falhas = 0
                var paradoDesde = 0L
                while (falhas < 5) {
                    val m = s.ciclo()
                    publicar(m, s.oleoDisponivel)
                    falhas = if (m.respondeu) 0 else falhas + 1
                    val agora = SystemClock.elapsedRealtime()
                    if (m.rpm != 0) paradoDesde = 0 else if (paradoDesde == 0L) paradoDesde = agora
                    if (paradoDesde != 0L && agora - paradoDesde > PARADO_MAX_MS) { soTensao = true; break }
                    delay(200)
                }
                semCarroDesde = SystemClock.elapsedRealtime()
            }
            esperarMotor(s, soTensao, semCarroDesde)
        }
    }

    /** Com o motor desligado so consulta a tensao, que o adaptador mede sozinho, sem acordar o carro. */
    private suspend fun esperarMotor(s: Sessao, soTensao: Boolean, semCarroDesde: Long) {
        registro.anotar("Motor desligado ou carro sem resposta: leituras pausadas")
        fase(Fase.AGUARDANDO_CARRO)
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

    private fun publicar(m: Medidas, oleoDisponivel: Boolean?) {
        val agora = SystemClock.elapsedRealtime()
        if (m.agua != null) ultimaAgua = agora
        if (m.oleo != null) ultimoOleo = agora
        if (m.rpm != null) ultimoGiro = agora
        _estado.update {
            it.copy(
                agua = if (m.agua != null) leitura(Sensor.AGUA, m.agua) else it.agua,
                oleo = if (m.oleo != null) leitura(Sensor.OLEO, m.oleo) else it.oleo,
                rpm = m.rpm ?: it.rpm, volts = m.volts, oleoDisponivel = oleoDisponivel
            )
        }
        anotarHistorico(agora / 1000f, 5f)
        conferirSilencio()
    }

    private fun leitura(s: Sensor, v: Int) = Leitura(v, alarme.avaliar(s, v, prefs.limites(s))!!)

    private fun conferirSilencio() {
        if (_estado.value.critico == null || alarme.deveTocar()) _estado.update { it.copy(silenciado = false) }
    }

    private fun anotarHistorico(seg: Float, passo: Float) = _estado.update { e ->
        val ultima = e.historico.lastOrNull()
        if (ultima != null && seg - ultima.seg < passo) e
        else e.copy(historico = e.historico.filter { seg - it.seg <= 610f } + Amostra(seg, e.oleo?.valor, e.agua?.valor))
    }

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
                    oleoDisponivel = true, rpm = Demo.rpm(t), volts = if (t < .2f) 14.3f else 14.1f
                )
            }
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
            }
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
