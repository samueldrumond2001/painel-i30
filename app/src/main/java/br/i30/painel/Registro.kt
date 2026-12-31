package br.i30.painel

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Guarda as ultimas mensagens trocadas com o OBD para o diagnostico. */
class Registro {
    private val linhas = ArrayDeque<String>()
    private val hora = SimpleDateFormat("HH:mm:ss", Locale.ROOT)
    private val _ultimas = MutableStateFlow<List<String>>(emptyList())
    val ultimas = _ultimas.asStateFlow()

    @Synchronized
    fun anotar(texto: String) {
        linhas.addLast(hora.format(Date()) + "  " + texto)
        while (linhas.size > 3000) linhas.removeFirst()
        _ultimas.value = linhas.takeLast(60)
    }

    @Synchronized
    private fun texto(cabecalho: String) = cabecalho + "\n\n" + linhas.joinToString("\n") + "\n"

    fun salvar(contexto: Context, cabecalho: String): String {
        val nome = "painel-i30-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date()) + ".txt"
        return Baixados.salvar(contexto, nome, "text/plain") { it.write(texto(cabecalho).toByteArray()) }
    }
}

object Baixados {
    /** Salva em Downloads e devolve o caminho para mostrar ao usuario. */
    fun salvar(contexto: Context, nome: String, tipo: String, escrever: (OutputStream) -> Unit): String {
        if (Build.VERSION.SDK_INT >= 29) {
            val r = contexto.contentResolver
            val uri = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, nome)
                put(MediaStore.Downloads.MIME_TYPE, tipo)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            })
            if (uri != null) {
                r.openOutputStream(uri)!!.use(escrever)
                return "Download/$nome"
            }
        }
        val arquivo = File(contexto.getExternalFilesDir(null) ?: contexto.filesDir, nome)
        arquivo.outputStream().use(escrever)
        return arquivo.path
    }
}
