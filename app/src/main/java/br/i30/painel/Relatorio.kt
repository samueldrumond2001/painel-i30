package br.i30.painel

import java.util.Locale

/**
 * Resumo da rodagem para achar o defeito sem ler milhares de linhas.
 * A causa provavel vem do [Investigador]; aqui entram os numeros que a sustentam e o que saiu do normal.
 */
class Relatorio(private val limiteAgua: Limites, private val limiteOleo: Limites) {
    private inner class Vigia(val nome: String, val minimo: Float, val unidade: String, val maiorEhPior: Boolean) {
        var desde: Float? = null; var pior = 0f; var ultimo = 0f
        fun ver(t: Float, fora: Boolean, v: Float) {
            if (fora) {
                if (desde == null) { desde = t; pior = v }
                pior = if (maiorEhPior) maxOf(pior, v) else minOf(pior, v)
                ultimo = t
            } else fechar()
        }
        fun fechar() {
            val d = desde ?: return
            if (ultimo - d >= minimo) eventos += d to "$nome por ${(ultimo - d).toInt()} s, pior valor ${num(pior)} $unidade"
            desde = null
        }
    }

    private val caso = Investigador()
    private val agora = mutableMapOf<Dado, Float>()
    private val contas = sortedMapOf<Dado, Investigador.Conta>()
    private val eventos = mutableListOf<Pair<Float, String>>()
    private var fim = 0f
    private var frio: Float? = null
    private var quente: Float? = null

    private val vigias = listOf(
        Vigia("Arrefecimento acima de ${limiteAgua.atencao} °C", 0f, "°C", true), Vigia("Óleo acima de ${limiteOleo.atencao} °C", 0f, "°C", true),
        Vigia("Bateria abaixo de 13,2 V com o motor ligado", 20f, "V", false), Vigia("Mistura pobre, correção acima de +10 %", 5f, "%", true),
        Vigia("Mistura rica, correção abaixo de -10 %", 5f, "%", false)
    )

    private fun num(v: Float, casas: Int = 1) = String.format(BR, "%.${casas}f", v)
    private fun hora(t: Float) = "%02d:%02d".format(t.toInt() / 60, t.toInt() % 60)

    private fun medir(t: Float, d: Dado, v: Float) {
        fim = t
        agora[d] = v
        contas.getOrPut(d) { Investigador.Conta() }.mais(v)
        caso.medir(t, d, v)
        val giro = agora[Dado.GIRO] ?: 0f
        when (d) {
            Dado.AGUA -> {
                if (frio == null && quente == null) { if (v <= 50) frio = t else quente = -1f }
                if (frio != null && quente == null && v >= 80) quente = t
                vigias[0].ver(t, v >= limiteAgua.atencao, v)
            }
            Dado.OLEO -> vigias[1].ver(t, v >= limiteOleo.atencao, v)
            Dado.VOLTS -> vigias[2].ver(t, giro > 400 && v < 13.2f, v)
            Dado.CURTO, Dado.LONGO -> {
                val total = (agora[Dado.CURTO] ?: 0f) + (agora[Dado.LONGO] ?: 0f)
                val vale = (agora[Dado.AGUA] ?: 0f) >= Manual.AGUA_MIN && giro > 400 && Dado.LONGO in agora &&
                    (agora[Dado.MALHA] ?: MALHA_FECHADA) == MALHA_FECHADA
                vigias[3].ver(t, vale && total > 10, total)
                vigias[4].ver(t, vale && total < -10, total)
            }
            else -> {}
        }
    }

    /** Um codigo novo no meio da rodagem: guarda como o motor estava. */
    private fun apareceu(texto: String) {
        val como = listOf(Dado.GIRO, Dado.VELOCIDADE, Dado.CARGA, Dado.AGUA, Dado.CURTO, Dado.LONGO)
            .mapNotNull { d -> agora[d]?.let { "${d.coluna} ${num(it, 0)}" } }.joinToString(", ")
        eventos += fim to texto.substringAfter(' ').substringAfter(' ') + if (como.isEmpty()) "" else ". Naquele momento: $como"
    }

    fun montar(linhas: Sequence<String>): List<String> {
        val doCarro = mutableListOf<String>()
        for (l in linhas) {
            if (l.startsWith("#")) {
                val texto = l.drop(1).trim()
                doCarro += texto
                caso.anotacao(texto)
                if (texto.startsWith("Aos ")) apareceu(texto)
            } else Investigador.medida(l)?.let { (t, d, v) -> medir(t, d, v) }
        }
        caso.terminar()
        vigias.forEach { it.fechar() }
        val c = caso.concluir()

        return buildList {
            add("RELATÓRIO DA RODAGEM"); addAll(doCarro); add("Duração: ${hora(fim)} (minutos:segundos)")
            add(""); add("CONCLUSÃO (regras simples, não é laudo)"); addAll(conclusao(c))
            add(""); add("O QUE FOI MEDIDO"); c.etapas.forEach { add("${it.nome}: ${it.feito} de ${it.total}" + if (it.pronta) "" else ". Falta: ${it.como}") }
            add(""); add("SONDA 1, ANTES DO CATALISADOR")
            addAll(sobreSonda("Giro constante, 1.500 a 3.400 rpm", caso.constantes)); addAll(sobreSonda("Marcha lenta", caso.lentas))
            if (caso.lentosDemais > 0) add("${caso.lentosDemais} trechos sem avaliar: menos de 4 leituras por segundo")
            add("Tempo de troca: " + (caso.tempoSubida?.let { "pobre para rica ${num(it, 0)} ms" } ?: "pobre para rica sem leitura") + ", " +
                (caso.tempoDescida?.let { "rica para pobre ${num(it, 0)} ms" } ?: "rica para pobre sem leitura"))
            add("Ao soltar o acelerador: caiu a 0,2 V ou menos em ${caso.soltouBem} de ${caso.soltouBem + caso.soltouMal} vezes")
            add("Sinal parado na tensão de fio aberto: " + (caso.abertoAndando + caso.abertoParado).sorted().let { m -> if (m.isEmpty()) "nenhuma vez" else m.take(12).joinToString(" ") { hora(it) } })
            add(""); add("SONDA 2, DEPOIS DO CATALISADOR")
            val dois = caso.constantes.mapNotNull { it.amplitude2 }
            add(if (dois.isEmpty()) "Sem trecho para avaliar" else "Em giro constante: média de ${caso.mediaSonda2?.let { num(it, 2) } ?: "--"} V, variação de ${num(dois.average().toFloat(), 2)} V")
            add(""); add("MISTURA, correção total com o motor quente")
            for ((nome, m) in listOf("Marcha lenta, parado" to caso.marchaLenta, "Giro de 1.500 a 3.500 rpm" to caso.cruzeiro, "Carga alta, acima de 70 %" to caso.cargaAlta))
                add(if (m.n == 0) "$nome: sem leitura" else "$nome: média ${num(m.media)} %, de ${num(m.min)} a ${num(m.max)}")
            add(""); add("PADRÃO USADO, do manual do mesmo carro nos Estados Unidos")
            add("Sonda 1 quente: rica de 0,6 a 1,0 V, pobre de 0 a 0,4 V, no mínimo 3 trocas em 10 s. Fio aberto: 0,37 a 0,49 V. Aquecedor: ${Manual.AQUECEDOR}.")
            add("Sonda 2 quente em marcha lenta: 0,6 V ou mais. Mistura: o app avisa em 10 %; o carro só grava código em +35 ou -25 %.")
            add(""); add("FORA DO NORMAL"); addAll(eventos.sortedBy { it.first }.map { (t, x) -> "${hora(t)} $x" }.ifEmpty { listOf("Nada") })
            add(""); add("AQUECIMENTO"); add(quente.let { q -> val f = frio; when {
                f == null -> "O motor já estava quente"
                q == null -> "Não chegou a 80 °C nesta rodagem"
                else -> "Chegou a 80 °C em ${hora(q - f)}"
            } })
            add(""); add("RESUMO DOS SENSORES: mínimo | média | máximo | leituras por segundo")
            for ((d, x) in contas) add("${d.coluna}: ${num(x.min, 2)} | ${num(x.media, 2)} | ${num(x.max, 2)} | ${num(if (fim > 0) x.n / fim else 0f)}")
            add(""); add("Abaixo, todas as leituras: tempo em segundos; sensor; valor")
        }
    }

    private fun conclusao(c: Conclusao): List<String> = buildList {
        add(c.titulo + (if (c.situacao == Situacao.COM_SUSPEITA) ", ${c.suspeitas.first().forca.rotulo.lowercase()}" else "") + ". " + c.resumo)
        for (s in c.suspeitas) {
            add("- ${s.causa.nome}: ${s.forca.rotulo.lowercase()}, ${s.pontos} ${if (s.pontos == 1) "ponto" else "pontos"}")
            s.porque.forEach { add("    $it") }
        }
        if (c.situacao == Situacao.COM_SUSPEITA) { add("Conferir primeiro:"); c.suspeitas.first().causa.conferir.forEach { add("    $it") } }
        if (caso.catalisadorFraco) add("À parte: a sonda 2 varia muito em giro constante, e o catalisador pode estar fraco.")
    }

    private fun sobreSonda(nome: String, j: List<Investigador.Janela>): List<String> {
        if (j.isEmpty()) return listOf("$nome: sem trecho de 10 s para avaliar")
        val poucos = j.filter { it.lenta }
        return listOf(
            "$nome: ${j.size} trechos de 10 s, média de ${num(j.map { it.ciclos }.average().toFloat())} trocas, variação média de ${num(j.map { it.amplitude }.average().toFloat(), 2)} V",
            "  Com menos de 3 trocas: ${poucos.size}" + if (poucos.isEmpty()) "" else ", em " + poucos.take(12).joinToString(" ") { hora(it.inicio) }
        )
    }

    companion object { private val BR = Locale.forLanguageTag("pt-BR") }
}
