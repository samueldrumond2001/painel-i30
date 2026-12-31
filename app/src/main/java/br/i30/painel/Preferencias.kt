package br.i30.painel

import android.content.Context
import androidx.core.content.edit

sealed interface Destino {
    val nome: String

    data class Bluetooth(val endereco: String, override val nome: String) : Destino
    data class Wifi(val host: String, val porta: Int) : Destino {
        override val nome get() = "Wi-Fi $host:$porta"
    }
}

class Preferencias(contexto: Context) {
    private val p = contexto.getSharedPreferences("painel", Context.MODE_PRIVATE)

    var destino: Destino?
        get() = when (p.getString("tipo", null)) {
            "bt" -> Destino.Bluetooth(p.getString("endereco", "")!!, p.getString("nome", "OBD")!!)
            "wifi" -> Destino.Wifi(p.getString("host", "")!!, p.getInt("porta", 35000))
            else -> null
        }
        set(d) = p.edit {
            when (d) {
                is Destino.Bluetooth -> { putString("tipo", "bt"); putString("endereco", d.endereco); putString("nome", d.nome) }
                is Destino.Wifi -> { putString("tipo", "wifi"); putString("host", d.host); putInt("porta", d.porta) }
                null -> remove("tipo")
            }
        }

    /** Pontos de partida; o usuario ajusta na tela. */
    fun limites(s: Sensor): Limites = when (s) {
        Sensor.OLEO -> Limites(75, p.getInt("oleoAtencao", 115), p.getInt("oleoCritico", 130))
        Sensor.AGUA -> Limites(75, p.getInt("aguaAtencao", 104), p.getInt("aguaCritico", 112))
    }

    fun salvarLimites(s: Sensor, atencao: Int, critico: Int) {
        val critLimpo = critico.coerceIn(85, s.max - 4)
        val atenLimpo = atencao.coerceIn(80, critLimpo - 2)
        val base = if (s == Sensor.OLEO) "oleo" else "agua"
        p.edit { putInt(base + "Atencao", atenLimpo); putInt(base + "Critico", critLimpo) }
    }

    var som: Boolean
        get() = p.getBoolean("som", true)
        set(v) = p.edit { putBoolean("som", v) }

    var arrastar: Boolean
        get() = p.getBoolean("arrastar", true)
        set(v) = p.edit { putBoolean("arrastar", v) }

    /** Grava toda rodagem sozinho: a falha que vai e volta nao avisa quando vem. */
    var gravarSempre: Boolean
        get() = p.getBoolean("gravarSempre", true)
        set(v) = p.edit { putBoolean("gravarSempre", v) }

    /** Abre o Google Drive direto; desligado, pergunta por onde enviar. */
    var enviarAoDrive: Boolean
        get() = p.getBoolean("enviarAoDrive", true)
        set(v) = p.edit { putBoolean("enviarAoDrive", v) }

    var iniciarAoLigar: Boolean
        get() = p.getBoolean("iniciarAoLigar", true)
        set(v) = p.edit { putBoolean("iniciarAoLigar", v) }
}
