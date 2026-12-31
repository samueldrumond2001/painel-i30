package br.i30.painel

import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.Locale

/** Uma gravacao pronta. */
data class Rodagem(val arquivo: File, val segundos: Int)

/** [inicio] e o relogio do aparelho quando esta gravando. [arquivos] vem da mais nova para a mais antiga. */
data class Gravacao(
    val inicio: Long? = null, val automatica: Boolean = false, val arquivos: List<File> = emptyList(), val ultima: Rodagem? = null, val recado: String? = null
)

/** A conclusao da rodagem que esta sendo gravada e a da ultima guardada. */
data class Analises(val atual: Conclusao? = null, val anterior: Conclusao? = null) {
    /** Enquanto a atual ainda junta dados, vale a anterior. */
    val mostrar get() = atual?.takeIf { it.situacao != Situacao.COLETANDO } ?: anterior ?: atual
}

/**
 * Escreve a rodagem em texto simples: tempo;sensor;valor. Linhas com # sao anotacoes.
 * Fica com nome .parcial ate terminar, porque a multimidia pode ser desligada no meio.
 */
class Gravador(pasta: File, nome: String, private val inicioMs: Long, cabecalho: List<String>) {
    private val parcial = File(pasta.apply { mkdirs() }, "$nome.csv.parcial")
    private val saida = FileOutputStream(parcial)
    private val texto = saida.bufferedWriter()
    private var gravadoEm = inicioMs
    private var fechado = false

    init {
        cabecalho.forEach { texto.write("# $it\n") }
        texto.write("tempo_s;sensor;valor\n")
        garantir()
    }

    @Synchronized
    fun anotar(ms: Long, d: Dado, v: Float) {
        if (fechado) return
        texto.write(String.format(Locale.ROOT, "%.2f;%s;%.3f\n", (ms - inicioMs) / 1000f, d.coluna, v))
        if (ms - gravadoEm > 5000) { gravadoEm = ms; garantir() }
    }

    @Synchronized
    fun comentar(linhas: List<String>) { if (!fechado) { linhas.forEach { texto.write("# $it\n") }; garantir() } }

    /** Leva ate o armazenamento, para nao perder tudo num corte de energia. */
    private fun garantir() { texto.flush(); runCatching { saida.fd.sync() } }

    /** Encerra e devolve o arquivo ainda parcial, para [Rodagens.concluir]. */
    @Synchronized
    fun fechar(): File {
        if (!fechado) { fechado = true; garantir(); texto.close() }
        return parcial
    }
}

object Rodagens {
    const val GUARDAR = 20
    const val AUTOMATICA = "Gravação automática"

    /** Gravada sozinha e curta demais para servir: so uma manobra na garagem. */
    fun descartavel(f: File) = duracao(f) < 60 && f.useLines { linhas -> linhas.take(4).any { AUTOMATICA in it } }

    /** Monta o arquivo final: o relatorio em cima e todas as medidas embaixo. */
    fun concluir(parcial: File, agua: Limites, oleo: Limites): File {
        val pronto = File(parcial.parentFile, parcial.name.removeSuffix(".parcial"))
        val montando = File(parcial.parentFile, pronto.name + ".tmp")
        val relatorio = parcial.useLines { Relatorio(agua, oleo).montar(it) }
        montando.bufferedWriter().use { w ->
            relatorio.forEach { w.write("# $it".trimEnd() + "\n") }
            parcial.useLines { linhas -> linhas.filterNot { it.startsWith("#") }.forEach { w.write(it + "\n") } }
        }
        if (!montando.renameTo(pronto)) throw java.io.IOException("Não consegui guardar a rodagem")
        parcial.delete()
        return pronto
    }

    /** Gravacoes interrompidas pelo desligamento da multimidia. */
    fun interrompidas(pasta: File): List<File> = pasta.listFiles { f -> f.name.endsWith(".parcial") }.orEmpty().toList()

    /** Da mais nova para a mais antiga; o nome comeca pela data. */
    fun listar(pasta: File): List<File> = pasta.listFiles { f -> f.name.endsWith(".csv") }.orEmpty().sortedByDescending { it.name }

    fun limparAntigas(pasta: File) = listar(pasta).drop(GUARDAR).forEach { it.delete() }

    /** Duracao em segundos, tirada da ultima medida gravada. */
    fun duracao(f: File): Int = runCatching {
        RandomAccessFile(f, "r").use { r ->
            val bloco = ByteArray(minOf(r.length(), 8192L).toInt())
            r.seek(r.length() - bloco.size)
            r.readFully(bloco)
            String(bloco).lines().mapNotNull { it.substringBefore(';', "").toFloatOrNull() }.lastOrNull()?.toInt() ?: 0
        }
    }.getOrDefault(0)
}
