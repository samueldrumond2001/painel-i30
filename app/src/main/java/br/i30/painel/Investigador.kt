package br.i30.painel

import java.util.Locale

/**
 * Padrao das sondas no manual de servico do Hyundai Elantra Touring 2.0 de 2011, nome do i30 nos Estados Unidos.
 * O carro vendido no Brasil pode ter ajustes proprios.
 */
object Manual {
    /** Fio do sinal aberto: a tensao fica parada nesta faixa (P0130 e P0136). */
    val FIO_ABERTO = .37f..(.49f)
    /** Variacao minima do sinal da sonda 1 (P0134). */
    const val CURSO_MIN = .25f
    /** Trocas de rica para pobre em 10 segundos, com o motor quente. */
    const val TROCAS_MIN = 3
    /** Condicoes em que o carro testa a rapidez da sonda 1 (P0133). */
    const val GIRO_MAX = 3400f
    const val AGUA_MIN = 74f
    /** Sonda 2 com o motor quente em marcha lenta. */
    const val SONDA2_MIN = .6f
    const val AQUECEDOR = "cerca de 9 ohms a 20\u00A0°C"
}

enum class Causa(val nome: String, val conferir: List<String>) {
    SONDA("Sonda 1 gasta ou contaminada", listOf(
        "Antes de comprar a peça, confira o conector e procure vazamento no escape.",
        "Pó branco na ponta da sonda é contaminação por silicone e pede a troca.",
        "Depois da troca, grave outra rodagem e compare."
    )),
    FIACAO("Mau contato na sonda 1", listOf(
        "Com o motor frio e desligado, veja o conector da sonda 1: zinabre, pino frouxo ou trava quebrada.",
        "Procure fio derretido perto do escape e confira o aterramento da sonda."
    )),
    AQUECEDOR("Aquecedor da sonda 1", listOf(
        "Meça o aquecedor na sonda fria, entre os pinos 3 e 4: ${Manual.AQUECEDOR}.",
        "Confira o fusível e se chegam 12 V no conector com a ignição ligada."
    )),
    ESCAPE("Vazamento no escape", listOf(
        "Ligue o motor frio e escute chiado ou estalo entre o motor e a sonda 1.",
        "Procure fuligem na junta do coletor e na rosca da sonda."
    )),
    AR("Entrada falsa de ar na admissão", listOf(
        "Confira as mangueiras de vácuo, a do respiro do motor (PCV) e a que vem do filtro de ar.",
        "Confira a junta do coletor de admissão."
    )),
    COMBUSTIVEL("Falta de combustível", listOf(
        "Meça a pressão de combustível e confira filtro, bomba e bicos.",
        "Confira também o sensor de pressão do coletor."
    )),
    EXCESSO("Excesso de combustível", listOf(
        "Procure bico pingando e pressão de combustível alta.",
        "Confira se a válvula de purga do cânister ficou presa aberta."
    )),
    IGNICAO("Falha de ignição", listOf(
        "Confira velas, cabos e bobinas antes de mexer na sonda."
    ))
}

enum class Forca(val rotulo: String) { FRACA("Pista fraca"), MEDIA("Pista média"), FORTE("Pista forte") }

data class Suspeita(val causa: Causa, val pontos: Int, val porque: List<String>) {
    val forca get() = if (pontos >= 7) Forca.FORTE else if (pontos >= 4) Forca.MEDIA else Forca.FRACA
}

/** Uma parte do que precisa ser medido para concluir. */
data class Etapa(val nome: String, val feito: Int, val total: Int, val como: String) { val pronta get() = feito >= total }

enum class Situacao { COLETANDO, SEM_DEFEITO, COM_SUSPEITA }

data class Conclusao(val situacao: Situacao, val titulo: String, val resumo: String, val suspeitas: List<Suspeita>, val etapas: List<Etapa>) {
    val proxima get() = etapas.firstOrNull { !it.pronta }
}

/**
 * Acompanha as duas sondas e a mistura e soma pistas para cada causa possivel do P0133.
 * Recebe so o que esta no arquivo da rodagem, entao a tela ao vivo e o relatorio chegam ao mesmo resultado.
 * Os pontos sao regras simples: ordenam o que conferir primeiro, nao substituem o teste da peca.
 */
class Investigador {
    class Conta {
        var n = 0; private var soma = 0.0; var min = Float.MAX_VALUE; var max = -Float.MAX_VALUE
        fun mais(v: Float) { n++; soma += v; min = minOf(min, v); max = maxOf(max, v) }
        val media get() = (soma / n).toFloat()
    }

    /** 10 segundos com o giro parado no mesmo lugar. */
    class Janela(val inicio: Float, val ciclos: Int, val amplitude: Float, val amplitude2: Float?) { val lenta get() = ciclos < Manual.TROCAS_MIN }

    private class Trecho(val inicio: Float) {
        val um = mutableListOf<Ponto>(); val dois = mutableListOf<Ponto>()
        var giroMin = Float.MAX_VALUE; var giroMax = 0f; var valido = true
    }

    /** Depois de soltar ou pisar no acelerador, a sonda tem poucos segundos para reagir. */
    private class Prova(val soltou: Boolean, val ate: Float) { var melhor = if (soltou) 9f else -9f; var n = 0 }

    private val agora = mutableMapOf<Dado, Float>()
    private var trecho = Trecho(0f)
    val constantes = mutableListOf<Janela>()
    val lentas = mutableListOf<Janela>()
    var lentosDemais = 0
        private set
    val marchaLenta = Conta()
    val cruzeiro = Conta()
    val cargaAlta = Conta()
    private val sonda2 = Conta()
    private val subidas = mutableListOf<Float>()
    private val descidas = mutableListOf<Float>()

    private val giros = ArrayDeque<Pair<Float, Float>>()
    private val sinais = ArrayDeque<Pair<Float, Float>>()
    private var prova: Prova? = null
    private var provouEm = mapOf(true to -99f, false to -99f)
    var soltouBem = 0
        private set
    var soltouMal = 0
        private set
    private var pisouBem = 0
    private var pisouMal = 0

    private var abertoDesde: Float? = null
    /** Momentos em que o sinal parou na tensao de fio aberto: andando e em marcha lenta. */
    val abertoAndando = mutableListOf<Float>()
    val abertoParado = mutableListOf<Float>()
    private var altoDesde: Float? = null
    private var altos = 0

    private val codigos = sortedSetOf<String>()
    private var reprovados = 0
    private var misturaNaFalha: Float? = null
    private var semSonda1: String? = null

    // ---------- entrada ----------

    /** Linhas de anotacao da gravacao: codigos, testes do carro e sensores que ele tem. */
    @Synchronized
    fun anotacao(texto: String) {
        when {
            texto.startsWith("Códigos de falha ") || texto.startsWith("Aos ") -> codigos += CODIGO.findAll(texto).map { it.value }
            texto.startsWith("Teste ") -> if (texto.endsWith("reprovou")) reprovados++
            texto.startsWith("Retrato da falha P013") -> {
                fun ler(d: Dado) = Regex("${d.coluna} (-?[0-9.]+)").find(texto)?.groupValues?.get(1)?.toFloatOrNull()
                misturaNaFalha = ler(Dado.LONGO)?.let { it + (ler(Dado.CURTO) ?: 0f) }
            }
            texto.startsWith(SENSORES) -> {
                val tem = texto.removePrefix(SENSORES).trim().split(' ')
                semSonda1 = when {
                    "14" in tem -> null
                    "24" in tem || "34" in tem -> "A sonda 1 deste carro é de banda larga, e o app ainda não sabe avaliar esse tipo."
                    else -> "O carro não informa a sonda 1 pelo OBD."
                }
            }
        }
    }

    @Synchronized
    fun medir(t: Float, d: Dado, v: Float) {
        agora[d] = v
        val giro = agora[Dado.GIRO] ?: 0f
        val quente = (agora[Dado.AGUA] ?: 0f) >= Manual.AGUA_MIN
        val corrigindo = (agora[Dado.MALHA] ?: MALHA_FECHADA) == MALHA_FECHADA
        when (d) {
            Dado.CURTO, Dado.LONGO -> if (quente && corrigindo && giro > 400) agora[Dado.LONGO]?.let { misturar(it + (agora[Dado.CURTO] ?: 0f), giro) }
            Dado.SONDA1 -> {
                // Depois de uma pausa na leitura nao se sabe o que o sinal fez: nada do que veio antes continua.
                if (sinais.isNotEmpty() && t - sinais.last().first > PAUSA) { abertoDesde = null; altoDesde = null }
                sinais.addLast(t to v)
                while (t - sinais.first().first > 2f) sinais.removeFirst()
                procurarFioAberto(t, v, quente && corrigindo && giro > 500, giro)
            }
            Dado.GIRO -> {
                giros.addLast(t to v)
                while (t - giros.first().first > 3f) giros.removeFirst()
            }
            else -> {}
        }
        provar(t, d, v, quente, giro)
        if (t - trecho.inicio >= 10f) { fecharTrecho(); trecho = Trecho(t) }
        trecho.run {
            if (d == Dado.SONDA1) um += Ponto((t * 1000).toLong(), v)
            if (d == Dado.SONDA2) dois += Ponto((t * 1000).toLong(), v)
            giroMin = minOf(giroMin, giro); giroMax = maxOf(giroMax, giro)
            if (!quente || !corrigindo) valido = false
        }
    }

    /** Fecha o ultimo trecho, no fim da gravacao. */
    @Synchronized
    fun terminar() { fecharTrecho(); trecho = Trecho(Float.MAX_VALUE) }

    private fun misturar(total: Float, giro: Float) = when {
        (agora[Dado.CARGA] ?: 0f) >= 70 -> cargaAlta.mais(total)
        giro < 1100 && (agora[Dado.VELOCIDADE] ?: 0f) < 3 -> marchaLenta.mais(total)
        giro in 1500f..3500f -> cruzeiro.mais(total)
        else -> {}
    }

    private fun procurarFioAberto(t: Float, v: Float, vale: Boolean, giro: Float) {
        if (vale && v in Manual.FIO_ABERTO) {
            val d = abertoDesde ?: t.also { abertoDesde = it }
            if (d >= 0 && t - d >= 4f) { (if (giro >= 1500) abertoAndando else abertoParado) += d; abertoDesde = -1f } // conta uma vez
        } else abertoDesde = null
        if (vale && v > 1.05f) {
            val d = altoDesde ?: t.also { altoDesde = it }
            if (d >= 0 && t - d >= 2f) { altos++; altoDesde = -1f }
        } else altoDesde = null
    }

    /** O teste do manual, feito com o que acontece na rodagem: pisar enriquece, soltar corta o combustivel. */
    private fun provar(t: Float, d: Dado, v: Float, quente: Boolean, giro: Float) {
        prova?.let { p ->
            if (t > p.ate) terminarProva(t)
            else if (d == Dado.SONDA1) { p.n++; p.melhor = if (p.soltou) minOf(p.melhor, v) else maxOf(p.melhor, v) }
        }
        if (prova?.soltou == true || !quente || (d != Dado.GIRO && d != Dado.CARGA) || giros.isEmpty()) return
        val parado = (agora[Dado.VELOCIDADE] ?: 0f) < 3
        val soltou = if (parado) giros.maxOf { it.second } >= 2800 && giro <= giros.maxOf { it.second } - 700
            else d == Dado.CARGA && v <= 16f && giro >= 1500
        val pisou = giro >= 1200 && if (parado) giro >= giros.minOf { it.second } + 900 && giro == giros.maxOf { it.second } else d == Dado.CARGA && v >= 65f
        if (!soltou && !pisou || t - provouEm.getValue(soltou) < 3f) return
        if (prova != null) { if (soltou) terminarProva(t) else return } // soltou antes de a acelerada terminar de ser medida
        // A reacao comeca antes de o giro mudar, por isso conta tambem o que acabou de chegar.
        prova = Prova(soltou, t + 3f).also { p ->
            for ((_, s) in sinais.filter { t - it.first <= 1f }) { p.n++; p.melhor = if (soltou) minOf(p.melhor, s) else maxOf(p.melhor, s) }
        }
    }

    private fun terminarProva(t: Float) {
        val p = prova ?: return
        if (p.n >= 4) {
            if (p.soltou) { if (p.melhor <= .2f) soltouBem++ else soltouMal++ }
            else { if (p.melhor >= .6f) pisouBem++ else pisouMal++ }
        }
        prova = null
        provouEm = provouEm + (p.soltou to t)
    }

    private fun fecharTrecho() = trecho.run {
        if (!valido || um.size < 3 || um.last().ms - um.first().ms < 8000) return
        if (AnaliseSonda.taxa(um) < 4f) { lentosDemais++; return }
        if (um.zipWithNext().any { (a, b) -> b.ms - a.ms > PAUSA * 1000 }) return
        val (sobe, desce) = AnaliseSonda.trocas(um)
        subidas += sobe; descidas += desce
        if (giroMax > Manual.GIRO_MAX || giroMax - giroMin > 500) return // acelerando, a sonda fica rica de proposito
        val j = Janela(inicio, AnaliseSonda.ciclos(um), AnaliseSonda.amplitude(um), if (dois.size < 3) null else AnaliseSonda.amplitude(dois))
        if (giroMin >= 1500) { constantes += j; dois.forEach { sonda2.mais(it.v) } }
        else if (giroMin >= 500 && giroMax < 1200) { lentas += j }
    }

    // ---------- numeros usados no relatorio ----------

    private fun media(j: List<Janela>) = j.map { it.ciclos }.average().toFloat()
    private fun lenta(j: List<Janela>) = j.size >= 3 && media(j) < Manual.TROCAS_MIN
    private fun mediana(l: List<Float>) = if (l.size < 3) null else l.sorted()[l.size / 2]
    /** Tempo, em ms, para o sinal ir de 0,3 a 0,6 V e voltar. */
    val tempoSubida get() = mediana(subidas)
    val tempoDescida get() = mediana(descidas)
    val mediaSonda2 get() = if (sonda2.n < 5) null else sonda2.media
    val catalisadorFraco: Boolean
        get() { val a = constantes.mapNotNull { it.amplitude2 }; return a.size >= 3 && a.average() > .4 }

    // ---------- conclusao ----------

    @Synchronized
    fun concluir(): Conclusao {
        val etapas = listOf(
            Etapa("Motor quente", if ((agora[Dado.AGUA] ?: 0f) >= Manual.AGUA_MIN || constantes.size + lentas.size > 0) 1 else 0, 1, "Espere o motor esquentar."),
            Etapa("Giro constante", constantes.size.coerceAtMost(6), 6, "Mantenha entre 1.500 e 3.400 rpm, sem mexer no pé, por 1 minuto."),
            Etapa("Marcha lenta", lentas.size.coerceAtMost(3), 3, "Deixe parado em marcha lenta por 30 segundos."),
            Etapa("Acelerar e soltar", (soltouBem + soltouMal).coerceAtMost(3), 3, "Parado e em ponto morto, vá a 3.500 rpm e solte. Repita 3 vezes.")
        )
        val suspeitas = pistas()
        val lenta = lenta(constantes)
        val primeira = suspeitas.firstOrNull()
        val semMedir = semSonda1 ?: if (lentosDemais >= 3 && constantes.isEmpty() && lentas.isEmpty())
            "O adaptador lê a sonda 1 menos de 4 vezes por segundo, e não dá para medir a rapidez dela." else null
        return when {
            primeira != null && (lenta || primeira.pontos >= 4 || primeira.pontos == 3 && constantes.size >= 3) -> {
                val outra = suspeitas.getOrNull(1)?.takeIf { it.pontos >= 2 && primeira.pontos - it.pontos <= 1 }
                Conclusao(Situacao.COM_SUSPEITA, primeira.causa.nome,
                    outra?.let { "Quase empatada com: ${minuscula(it.causa.nome)}." } ?: "É a causa com mais pistas até agora.", suspeitas, etapas)
            }
            semMedir != null -> Conclusao(Situacao.COLETANDO, "Sem medir a sonda 1", "$semMedir A mistura e os códigos ainda servem de pista.", suspeitas, etapas)
            constantes.size < 3 -> Conclusao(Situacao.COLETANDO, "Juntando dados", "Ainda não há medidas para concluir.", suspeitas, etapas)
            else -> Conclusao(Situacao.SEM_DEFEITO, "Sonda 1 respondeu bem",
                "Trocou de pobre para rica ${num(media(constantes))} vezes a cada 10 segundos. O mínimo é 3." + if (codigos.any { it == "P0133" })
                    " O P0133 vai e volta: continue gravando e confira o conector dela." else "", suspeitas, etapas)
        }
    }

    private fun pistas(): List<Suspeita> {
        val soma = mutableMapOf<Causa, Int>()
        val textos = mutableMapOf<Causa, MutableList<Pair<Int, String>>>()
        fun pista(pontos: Int, texto: String?, vararg causas: Causa) = causas.forEach {
            soma[it] = (soma[it] ?: 0) + pontos
            if (texto != null && pontos > 0) textos.getOrPut(it) { mutableListOf() } += pontos to texto
        }

        val total = constantes.size
        val lenta = lenta(constantes)
        val lentaParada = lenta(lentas)
        // Bem abaixo do proprio normal: um ciclo a menos pode ser so o corte dos 10 segundos.
        val falhas = if (total < 3) 0 else constantes.map { it.ciclos }.sorted()[total / 2].let { m -> constantes.count { it.lenta && it.ciclos * 2 < m } }
        val fioAberto = abertoAndando.size + abertoParado.size > 0

        // Rapidez do sinal.
        if (lenta) {
            pista(3, "Em giro constante, trocou só ${num(media(constantes))} vezes a cada 10 segundos. O mínimo é 3.", Causa.SONDA)
            pista(1, "O manual cita esta causa para sonda com resposta lenta.", Causa.FIACAO, Causa.ESCAPE, Causa.AR)
        } else if (falhas >= 2) {
            pista(3, "Ficou lenta só em alguns momentos: $falhas de $total trechos.", Causa.FIACAO)
            pista(2, "Ficou lenta só em alguns momentos: $falhas de $total trechos.", Causa.SONDA)
        }
        if (lentaParada) {
            if (lenta) pista(1, "Em marcha lenta também ficou abaixo de 3 trocas em 10 segundos.", Causa.SONDA)
            else if (total >= 3) pista(3, "Lenta só em marcha lenta, quando o escape esfria e ela depende do aquecedor.", Causa.AQUECEDOR)
        }
        val troca = listOfNotNull(tempoSubida, tempoDescida).maxOrNull()
        if (troca != null && subidas.size + descidas.size >= 6) when {
            troca > 500 -> pista(3, "Leva ${num(troca / 1000)} s para trocar entre pobre e rica. Acima de 0,5 s é lento.", Causa.SONDA)
            troca > 300 -> pista(1, "Leva ${num(troca / 1000)} s para trocar entre pobre e rica, perto do limite de 0,5 s.", Causa.SONDA)
            lenta && troca <= 250 -> {
                pista(-1, null, Causa.SONDA)
                pista(1, "Quando troca, a sonda é rápida: a demora pode vir de ar entrando, não da peça.", Causa.ESCAPE, Causa.AR)
            }
        }
        if (total >= 3 && !fioAberto && constantes.map { it.amplitude }.sorted()[total / 2] < Manual.CURSO_MIN)
            pista(3, "O sinal quase não varia. O manual pede pelo menos 0,25 V.", Causa.SONDA)
        if (soltouMal >= 2 && soltouMal >= soltouBem) pista(3, "Ao soltar o acelerador, não caiu abaixo de 0,2 V em $soltouMal de ${soltouMal + soltouBem} vezes.", Causa.SONDA)
        if (reprovados > 0) pista(2, "O próprio carro reprovou a sonda 1 em $reprovados ${if (reprovados == 1) "teste" else "testes"}.", Causa.SONDA)

        // Fiacao e aquecedor.
        val foraDoAr = "O sinal parou na tensão de fio aberto, perto de 0,45 V"
        if (abertoAndando.isNotEmpty()) pista(5, "$foraDoAr, ${vezes(abertoAndando.size)} andando.", Causa.FIACAO)
        else if (abertoParado.isNotEmpty()) {
            val repetiu = abertoParado.size > 1 // uma vez so ainda e pouco para apontar a peca
            pista(if (repetiu) 4 else 3, "$foraDoAr, ${vezes(abertoParado.size)} em marcha lenta. Sonda fria dá esse sinal.", Causa.AQUECEDOR)
            pista(if (repetiu) 3 else 2, "$foraDoAr, ${vezes(abertoParado.size)}.", Causa.FIACAO)
        }
        if (altos > 0) pista(4, "O sinal passou de 1 V, comum em fio encostando na alimentação.", Causa.FIACAO)

        // Mistura.
        val parada = marchaLenta.takeIf { it.n >= 5 }?.media
        val andando = cruzeiro.takeIf { it.n >= 5 }?.media
        val forte = cargaAlta.takeIf { it.n >= 5 }?.media
        fun p(v: Float) = String.format(BR, "%+.0f %%", v)
        when {
            parada != null && andando != null && parada > 10 && andando < 6 -> {
                pista(4, "Mistura pobre em marcha lenta (${p(parada)}) e normal andando (${p(andando)}).", Causa.AR)
                pista(2, "Mistura pobre em marcha lenta (${p(parada)}), onde o vazamento pesa mais.", Causa.ESCAPE)
            }
            andando != null && andando > 10 && (parada ?: 0f) < 6 -> pista(4, "Mistura pobre andando (${p(andando)}).", Causa.COMBUSTIVEL)
            andando != null && andando > 10 -> {
                pista(3, "Mistura pobre parado (${p(parada!!)}) e andando (${p(andando)}).", Causa.COMBUSTIVEL, Causa.ESCAPE)
                pista(1, "Mistura pobre parado e andando.", Causa.AR)
            }
            minOf(andando ?: 0f, parada ?: 0f) < -10 -> pista(4, "Mistura rica (${p(minOf(andando ?: 0f, parada ?: 0f))}).", Causa.EXCESSO)
            maxOf(andando ?: 0f, parada ?: 0f) > 6 -> pista(1, "Mistura perto do limite de pobre (${p(maxOf(andando ?: 0f, parada ?: 0f))}).", Causa.COMBUSTIVEL, Causa.ESCAPE, Causa.AR)
        }
        if (forte != null && forte > 10 && forte - (andando ?: 0f) >= 5) pista(2, "Fica mais pobre com o motor em carga alta (${p(forte)}).", Causa.COMBUSTIVEL)
        if (pisouMal >= 2 && pisouMal >= pisouBem) {
            if ((andando ?: 0f) > 8) pista(2, "Ao acelerar, a mistura não enriqueceu.", Causa.COMBUSTIVEL)
            else pista(1, "Ao acelerar, não passou de 0,6 V em $pisouMal de ${pisouMal + pisouBem} vezes.", Causa.SONDA)
        }

        // A sonda 2 desempata: ela mostra se falta mesmo combustivel ou se a sonda 1 esta sendo enganada.
        val dois = mediaSonda2
        if (dois != null && maxOf(andando ?: 0f, parada ?: 0f) > 8) {
            if (dois >= .82f) pista(2, "A sonda 2 vê mistura rica (${num(dois, 2)} V) enquanto a 1 pede mais combustível.", Causa.ESCAPE)
            else if (dois < .5f) pista(2, "As duas sondas concordam que falta combustível.", Causa.COMBUSTIVEL)
        }

        // Codigos gravados pelo carro.
        for (c in codigos) when (c) {
            "P0030", "P0031", "P0032", "P0135" -> pista(6, "O carro gravou $c, do aquecedor.", Causa.AQUECEDOR)
            "P0130" -> pista(4, "O carro gravou $c, de fio aberto.", Causa.FIACAO)
            "P0131", "P0132" -> pista(3, "O carro gravou $c, de tensão fora da faixa.", Causa.FIACAO)
            "P0134" -> pista(2, "O carro gravou $c, de sonda sem atividade.", Causa.FIACAO, Causa.SONDA)
            "P0171" -> pista(1, "O carro também gravou $c, mistura pobre.", Causa.COMBUSTIVEL, Causa.AR, Causa.ESCAPE)
            "P0172" -> pista(3, "O carro também gravou $c, mistura rica.", Causa.EXCESSO)
            in "P0300".."P0304" -> pista(5, "O carro gravou $c. A falha manda oxigênio para o escape e engana a sonda.", Causa.IGNICAO)
        }
        misturaNaFalha?.let {
            if (it > 10) pista(1, "Quando a falha foi gravada, a mistura já estava pobre (${p(it)}).", Causa.COMBUSTIVEL, Causa.AR, Causa.ESCAPE)
            if (it < -10) pista(2, "Quando a falha foi gravada, a mistura já estava rica (${p(it)}).", Causa.EXCESSO)
        }
        if ("P0133" in codigos && total >= 3 && !lenta && falhas == 0) pista(2, "O P0133 está gravado, mas a sonda respondeu bem. Para falha que vai e volta, o manual aponta mau contato.", Causa.FIACAO)

        return soma.filterValues { it > 0 }.map { (c, n) -> Suspeita(c, n, textos[c].orEmpty().sortedByDescending { it.first }.map { it.second }) }
            .sortedWith(compareByDescending<Suspeita> { it.pontos }.thenBy { it.causa })
    }

    private fun num(v: Float, casas: Int = 1) = String.format(BR, "%.${casas}f", v)
    private fun vezes(n: Int) = if (n == 1) "1 vez" else "$n vezes"
    private fun minuscula(s: String) = s.replaceFirstChar { it.lowercase() }

    companion object {
        const val SENSORES = "Sensores que o carro informa:"
        /** Tempo sem ler a sonda 1, em segundos, a partir do qual a leitura foi interrompida. */
        private const val PAUSA = 1.5f
        private val BR = Locale.forLanguageTag("pt-BR")
        private val CODIGO = Regex("\\b[PCBU][0-3][0-9A-F]{3}\\b")
        private val COLUNAS = Dado.entries.associateBy { it.coluna }

        /** Le uma linha do arquivo da rodagem; nulo quando nao e uma medida. */
        fun medida(linha: String): Triple<Float, Dado, Float>? {
            val c = linha.split(';')
            return Triple(c[0].toFloatOrNull() ?: return null, COLUNAS[c.getOrNull(1)] ?: return null, c.getOrNull(2)?.toFloatOrNull() ?: return null)
        }

        /** Refaz a conclusao de uma rodagem guardada. */
        fun analisar(linhas: Sequence<String>): Conclusao = Investigador().run {
            for (l in linhas) if (l.startsWith("#")) anotacao(l.drop(1).trim()) else medida(l)?.let { (t, d, v) -> medir(t, d, v) }
            terminar()
            concluir()
        }
    }
}
