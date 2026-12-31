package br.i30.painel

import java.util.Locale

/**
 * Resumo da rodagem para achar o defeito sem ler milhares de linhas.
 * As pistas sao regras simples: ajudam a escolher o que conferir primeiro, nao substituem o teste da peca.
 */
class Relatorio(private val limiteAgua: Limites, private val limiteOleo: Limites) {
    private class Conta { var n = 0; var soma = 0.0; var min = Float.MAX_VALUE; var max = -Float.MAX_VALUE
        fun mais(v: Float) { n++; soma += v; min = minOf(min, v); max = maxOf(max, v) }
        val media get() = (soma / n).toFloat()
    }

    private class Trecho(val inicio: Float) {
        val um = mutableListOf<Ponto>(); val dois = mutableListOf<Ponto>()
        var giroMin = Float.MAX_VALUE; var giroMax = 0f; var valido = true
    }

    private class Janela(val inicio: Float, val ciclos: Int, val amplitude: Float, val amplitude2: Float?)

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

    private val agora = mutableMapOf<Dado, Float>()
    private val contas = sortedMapOf<Dado, Conta>()
    private val eventos = mutableListOf<Pair<Float, String>>()
    private val constantes = mutableListOf<Janela>()
    private val lentas = mutableListOf<Janela>()
    private val mistura = linkedMapOf(LENTA to Conta(), CRUZEIRO to Conta(), CARGA to Conta())
    private var lentosDemais = 0
    private var fim = 0f
    private var trecho = Trecho(0f)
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
        contas.getOrPut(d) { Conta() }.mais(v)
        val giro = agora[Dado.GIRO] ?: 0f
        val agua = agora[Dado.AGUA]
        val quenteAgora = (agua ?: 0f) >= 70f
        val corrigindo = (agora[Dado.MALHA] ?: MALHA_FECHADA) == MALHA_FECHADA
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
                val vale = quenteAgora && corrigindo && giro > 400 && Dado.LONGO in agora
                vigias[3].ver(t, vale && total > 10, total)
                vigias[4].ver(t, vale && total < -10, total)
                if (vale) when {
                    (agora[Dado.CARGA] ?: 0f) >= 70 -> mistura.getValue(CARGA).mais(total)
                    giro < 1100 && (agora[Dado.VELOCIDADE] ?: 0f) < 3 -> mistura.getValue(LENTA).mais(total)
                    giro in 1500f..3500f -> mistura.getValue(CRUZEIRO).mais(total)
                }
            }
            else -> {}
        }
        if (t - trecho.inicio >= 10f) { fecharTrecho(); trecho = Trecho(t) }
        trecho.run {
            if (d == Dado.SONDA1) um += Ponto((t * 1000).toLong(), v)
            if (d == Dado.SONDA2) dois += Ponto((t * 1000).toLong(), v)
            giroMin = minOf(giroMin, giro); giroMax = maxOf(giroMax, giro)
            if (!quenteAgora || !corrigindo) valido = false
        }
    }

    private fun fecharTrecho() = trecho.run {
        if (!valido || um.size < 3 || um.last().ms - um.first().ms < 8000) return
        if (AnaliseSonda.taxa(um) < 4f) { lentosDemais++; return }
        val j = Janela(inicio, AnaliseSonda.ciclos(um), AnaliseSonda.amplitude(um), if (dois.size < 3) null else AnaliseSonda.amplitude(dois))
        when {
            giroMin >= 1500 && giroMax <= 3500 -> constantes += j
            giroMin >= 500 && giroMax < 1200 -> lentas += j
        }
    }

    fun montar(linhas: Sequence<String>): List<String> {
        val doCarro = mutableListOf<String>()
        for (l in linhas) {
            if (l.startsWith("#")) { doCarro += l.drop(1).trim(); continue }
            val c = l.split(';')
            val t = c.getOrNull(0)?.toFloatOrNull() ?: continue
            val d = COLUNAS[c.getOrNull(1)] ?: continue
            medir(t, d, c.getOrNull(2)?.toFloatOrNull() ?: continue)
        }
        fecharTrecho()
        vigias.forEach { it.fechar() }

        return buildList {
            add("RELATÓRIO DA RODAGEM"); addAll(doCarro); add("Duração: ${hora(fim)} (minutos:segundos)")
            add(""); add("PISTAS (regras simples, não são laudo)"); addAll(pistas(doCarro).map { "- $it" })
            add("")
            add("CRITÉRIOS: um ciclo é a sonda ir de menos de 0,35 V a mais de 0,55 V. Lenta tem menos de 3 ciclos em 10 s. Mistura normal fica entre -10 e +10 %.")
            add(""); add("SONDA 1, ANTES DO CATALISADOR"); addAll(sobreSonda("Giro constante, 1.500 a 3.500 rpm", constantes)); addAll(sobreSonda("Marcha lenta", lentas))
            if (lentosDemais > 0) add("$lentosDemais trechos sem avaliar: menos de 4 leituras por segundo")
            add(""); add("SONDA 2, DEPOIS DO CATALISADOR")
            val dois = constantes.mapNotNull { it.amplitude2 }
            add(if (dois.isEmpty()) "Sem trecho para avaliar" else "Variação média em giro constante: ${num(dois.average().toFloat(), 2)} V (pequena é o esperado)")
            add(""); add("MISTURA, correção total com o motor quente")
            for ((nome, c) in mistura) add(if (c.n == 0) "$nome: sem leitura" else "$nome: média ${num(c.media)} %, de ${num(c.min)} a ${num(c.max)}")
            add(""); add("FORA DO NORMAL"); addAll(eventos.sortedBy { it.first }.map { (t, x) -> "${hora(t)} $x" }.ifEmpty { listOf("Nada") })
            add(""); add("AQUECIMENTO"); add(quente.let { q -> val f = frio; when {
                f == null -> "O motor já estava quente"
                q == null -> "Não chegou a 80 °C nesta rodagem"
                else -> "Chegou a 80 °C em ${hora(q - f)}"
            } })
            add(""); add("RESUMO DOS SENSORES: mínimo | média | máximo | leituras por segundo")
            for ((d, c) in contas) add("${d.coluna}: ${num(c.min, 2)} | ${num(c.media, 2)} | ${num(c.max, 2)} | ${num(if (fim > 0) c.n / fim else 0f)}")
            add(""); add("Abaixo, todas as leituras: tempo em segundos; sensor; valor")
        }
    }

    private fun sobreSonda(nome: String, j: List<Janela>): List<String> {
        if (j.isEmpty()) return listOf("$nome: sem trecho de 10 s para avaliar")
        val poucos = j.filter { it.ciclos < 3 }
        return listOf(
            "$nome: ${j.size} trechos de 10 s, média de ${num(j.map { it.ciclos }.average().toFloat())} ciclos, variação média de ${num(j.map { it.amplitude }.average().toFloat(), 2)} V",
            "  Com menos de 3 ciclos: ${poucos.size}" + if (poucos.isEmpty()) "" else ", em " + poucos.take(12).joinToString(" ") { hora(it.inicio) }
        )
    }

    private fun pistas(doCarro: List<String>): List<String> = buildList {
        val codigos = CODIGO.findAll(doCarro.joinToString(" ")).map { it.value }.toSet()
        val ruins = constantes.count { it.ciclos < 3 }
        val daSonda = codigos.filter { it in "P0130".."P0135" }
        val reprovados = doCarro.count { it.endsWith("reprovou") }
        if (reprovados > 0) add("O próprio carro reprovou a sonda 1 em $reprovados ${if (reprovados == 1) "teste" else "testes"}. É a pista mais forte, porque ele mede sem a demora do adaptador.")
        if (constantes.size < 3) add("Poucos trechos com giro constante. Para julgar a sonda 1, grave de novo e segure 2.500 rpm por 1 minuto com o motor quente.")
        else if (ruins * 2 >= constantes.size) add("Sonda 1 lenta em $ruins de ${constantes.size} trechos${if ("P0133" in daSonda) ", o que combina com o P0133" else ""}. Antes de trocar, confira vazamento no escape perto dela, o conector e a fiação.")
        else if (daSonda.isNotEmpty()) add("Há ${daSonda.joinToString()} gravado, mas a sonda 1 respondeu bem na maior parte desta rodagem. Suspeite de falha intermitente, conector ou código antigo.")
        else add("Sonda 1 respondeu bem em ${constantes.size - ruins} de ${constantes.size} trechos.")

        val lenta = mistura.getValue(LENTA).takeIf { it.n >= 5 }?.media
        val cruzeiro = mistura.getValue(CRUZEIRO).takeIf { it.n >= 5 }?.media
        if (cruzeiro != null) when {
            lenta != null && lenta > 10 && cruzeiro < 6 -> add("Pobre só na marcha lenta: procure entrada falsa de ar em mangueiras, coletor e juntas.")
            cruzeiro > 10 -> add("Pobre também andando: confira pressão de combustível, filtro, bicos e medidor de ar. Vazamento no escape antes da sonda 1 também engana assim.")
            cruzeiro < -10 -> add("Rica andando: confira bicos vazando, pressão de combustível e a válvula de purga do cânister.")
            else -> add("Mistura dentro do esperado andando.")
        }
        val dois = constantes.mapNotNull { it.amplitude2 }
        if (dois.size >= 3 && dois.average() > .4) add("Sonda 2 variando muito em giro constante: o catalisador pode estar fraco. O adaptador lê pouco esta sonda, então confirme antes.")
    }

    companion object {
        private const val LENTA = "Marcha lenta, parado"
        private const val CRUZEIRO = "Giro de 1.500 a 3.500 rpm"
        private const val CARGA = "Carga alta, acima de 70 %"
        private val BR = Locale.forLanguageTag("pt-BR")
        private val CODIGO = Regex("\\b[PCBU][0-3][0-9A-F]{3}\\b")
        private val COLUNAS = Dado.entries.associateBy { it.coluna }
    }
}
