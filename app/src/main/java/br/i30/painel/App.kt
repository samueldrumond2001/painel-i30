package br.i30.painel

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import br.i30.painel.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Monitor.preparar(this)
    }
}

/** Mantem as leituras e os alertas com o mapa ou o CarPlay na frente. */
class MonitorService : Service() {
    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val gerente by lazy { getSystemService(NotificationManager::class.java) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        gerente.createNotificationChannel(NotificationChannel(CANAL, "Leitura do OBD", NotificationManager.IMPORTANCE_LOW))
        gerente.createNotificationChannel(
            NotificationChannel(CANAL_ALERTA, "Alerta de temperatura", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) }
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            ServiceCompat.startForeground(this, 1, aviso(resumo(Monitor.estado.value)), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } catch (e: Exception) {
            // Sem permissao ainda: o painel continua funcionando com a tela aberta.
            Monitor.registro.anotar("Segundo plano indisponível: ${e.message}")
            stopSelf()
            return START_NOT_STICKY
        }
        if (!observando) {
            observando = true
            escopo.launch { Monitor.estado.map(::resumo).distinctUntilChanged().collect { gerente.notify(1, aviso(it)) } }
            escopo.launch {
                Monitor.estado.map { if (Monitor.telaVisivel) null else it.critico?.let { s -> s to it.leitura(s)!!.valor } }
                    .distinctUntilChanged().collect { c -> if (c == null) gerente.cancel(2) else gerente.notify(2, alerta(c.first, c.second)) }
            }
        }
        if (intent == null) Monitor.iniciar() // o sistema recriou o servico
        return START_STICKY
    }

    private var observando = false

    override fun onDestroy() { escopo.cancel(); super.onDestroy() }

    private fun resumo(e: EstadoPainel): String = when (e.fase) {
        Fase.LENDO, Fase.DEMO -> "Óleo " + (e.oleo?.let { "${it.valor} °C" } ?: "--") + "   Arrefecimento " + (e.agua?.let { "${it.valor} °C" } ?: "--")
        Fase.AGUARDANDO_CARRO -> "Aguardando o carro ligar"
        else -> "Conectando ao OBD"
    }

    private fun abrir() = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    private fun aviso(texto: String): Notification = NotificationCompat.Builder(this, CANAL)
        .setSmallIcon(R.drawable.ic_aviso).setContentTitle("Painel i30").setContentText(texto)
        .setContentIntent(abrir()).setOngoing(true).setOnlyAlertOnce(true).build()

    private fun alerta(s: Sensor, v: Int): Notification = NotificationCompat.Builder(this, CANAL_ALERTA)
        .setSmallIcon(R.drawable.ic_aviso).setContentTitle(Textos.tituloAlerta(s, v)).setContentText(Textos.alerta(s))
        .setContentIntent(abrir()).setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_ALARM)
        .setOnlyAlertOnce(true).build()

    companion object {
        private const val CANAL = "leitura"
        private const val CANAL_ALERTA = "alerta"

        fun ligar(c: Context) {
            runCatching { ContextCompat.startForegroundService(c, Intent(c, MonitorService::class.java)) }
                .onFailure { Monitor.registro.anotar("Segundo plano indisponível: ${it.message}") }
        }

        fun desligar(c: Context) { c.stopService(Intent(c, MonitorService::class.java)) }
    }
}

object Textos {
    fun tituloAlerta(s: Sensor, v: Int) = (if (s == Sensor.AGUA) "Motor superaquecendo: " else "Óleo quente demais: ") + "$v °C"
    fun alerta(s: Sensor) =
        if (s == Sensor.AGUA) "Pare em local seguro e desligue o motor."
        else "Alivie o acelerador. Se não baixar, pare em local seguro."
}

/** Comeca a ler quando a multimidia liga, e tenta abrir a tela (nem toda central permite). */
class AoLigar : BroadcastReceiver() {
    override fun onReceive(contexto: Context, intent: Intent) {
        if (!Monitor.prefs.iniciarAoLigar || Monitor.prefs.destino == null) return
        Monitor.iniciar()
        MonitorService.ligar(contexto)
        runCatching {
            contexto.startActivity(Intent(contexto, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
