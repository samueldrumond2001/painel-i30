package br.i30.painel.obd

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID

class TempoEsgotado(comando: String) : IOException("Sem resposta para $comando")

/** Canal de texto com o adaptador: manda um comando e le ate o sinal de pronto ('>'). */
interface Transporte {
    suspend fun abrir()
    suspend fun perguntar(comando: String, limiteMs: Long): String
    fun fechar()
}

abstract class TransporteFluxo : Transporte {
    protected var entrada: InputStream? = null
    protected var saida: OutputStream? = null

    override suspend fun perguntar(comando: String, limiteMs: Long): String = withContext(Dispatchers.IO) {
        val e = entrada ?: throw IOException("Conexão fechada")
        val s = saida ?: throw IOException("Conexão fechada")
        while (e.available() > 0) e.read()
        s.write((comando + "\r").toByteArray(Charsets.US_ASCII))
        s.flush()
        val texto = StringBuilder()
        val fim = System.nanoTime() + limiteMs * 1_000_000
        while (true) {
            ensureActive()
            if (e.available() > 0) {
                val c = e.read()
                if (c < 0) throw IOException("Conexão encerrada")
                if (c == '>'.code) break
                if (c != 0) texto.append(c.toChar())
            } else {
                if (System.nanoTime() > fim) throw TempoEsgotado(comando)
                delay(8)
            }
        }
        texto.toString()
    }
}

/** Bluetooth classico (porta serial SPP), usado pelos adaptadores azuis pequenos. */
@SuppressLint("MissingPermission")
class TransporteBluetooth(private val adaptador: BluetoothAdapter, private val endereco: String) : TransporteFluxo() {
    @Volatile private var socket: BluetoothSocket? = null
    @Volatile private var fechado = false

    override suspend fun abrir() = withContext(Dispatchers.IO) {
        val aparelho = adaptador.getRemoteDevice(endereco)
        runCatching { adaptador.cancelDiscovery() }
        // Clones e centrais variam: tenta o modo normal, o sem autenticacao e o canal 1 direto.
        val modos = listOf<(BluetoothDevice) -> BluetoothSocket>(
            { it.createRfcommSocketToServiceRecord(SPP) },
            { it.createInsecureRfcommSocketToServiceRecord(SPP) },
            {
                it.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                    .invoke(it, 1) as BluetoothSocket
            }
        )
        var ultimo: Exception? = null
        for (modo in modos) {
            ensureActive()
            if (fechado) throw IOException("Conexão cancelada")
            var s: BluetoothSocket? = null
            try {
                s = modo(aparelho)
                socket = s
                s.connect()
                entrada = s.inputStream
                saida = s.outputStream
                return@withContext
            } catch (e: SecurityException) {
                runCatching { s?.close() }
                throw e
            } catch (e: Exception) {
                runCatching { s?.close() }
                ultimo = e
                delay(400)
            }
        }
        throw IOException("Não consegui abrir o Bluetooth do adaptador", ultimo)
    }

    override fun fechar() {
        fechado = true
        runCatching { socket?.close() }
        entrada = null
        saida = null
    }

    private companion object {
        val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}

/** Adaptadores OBD Wi-Fi (geralmente 192.168.0.10, porta 35000). */
class TransporteWifi(
    private val conectividade: ConnectivityManager?,
    private val host: String,
    private val porta: Int
) : TransporteFluxo() {
    @Volatile private var socket: Socket? = null

    @SuppressLint("MissingPermission")
    override suspend fun abrir() = withContext(Dispatchers.IO) {
        // A rede do adaptador nao tem internet; sem fixar o Wi-Fi o Android pode sair pelo chip 4G.
        @Suppress("DEPRECATION")
        val wifi = conectividade?.allNetworks?.firstOrNull {
            conectividade.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
        val s = wifi?.socketFactory?.createSocket() ?: Socket()
        socket = s
        s.tcpNoDelay = true
        s.connect(InetSocketAddress(host, porta), 6000)
        entrada = s.getInputStream()
        saida = s.getOutputStream()
    }

    override fun fechar() {
        runCatching { socket?.close() }
        entrada = null
        saida = null
    }
}
