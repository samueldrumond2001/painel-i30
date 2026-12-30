package br.i30.painel.obd

/** Interpreta o texto que os adaptadores ELM327 (inclusive os clones) devolvem. */
object Elm {
    private val ERROS = listOf(
        "NODATA", "UNABLETOCONNECT", "ERROR", "STOPPED", "BUFFERFULL", "LVRESET", "ACTALERT", "?"
    )
    private val RUIDO = Regex("SEARCHING\\.*|BUSINIT:?\\.*(OK)?")
    private val HEX = Regex("[0-9A-F]+")
    private val QUADRO = Regex("([0-9A-F]):([0-9A-F]+)")
    private val TENSAO = Regex("(\\d{1,2}\\.\\d{1,2})V?")

    private fun linhas(bruto: String): List<String> =
        bruto.uppercase().split('\r', '\n').map { l -> l.filterNot { it.isWhitespace() } }.filter { it.isNotEmpty() }

    fun erro(bruto: String): String? {
        val junto = linhas(bruto).joinToString("|")
        return ERROS.firstOrNull { it in junto }
    }

    /** Mensagens completas, juntando as respostas longas que vem em varios quadros ("0:", "1:"...). */
    fun mensagens(bruto: String): List<String> {
        val simples = mutableListOf<String>()
        val quadros = StringBuilder()
        for (linha in linhas(bruto).map { RUIDO.replace(it, "") }) {
            val quadro = QUADRO.matchEntire(linha)
            when {
                quadro != null -> quadros.append(quadro.groupValues[2])
                HEX.matches(linha) && linha.length % 2 == 0 -> simples += linha
            }
        }
        if (quadros.isNotEmpty()) simples += quadros.toString()
        return simples
    }

    /** Bytes que vem depois de [prefixo] (ex.: "4105"), um item por modulo do carro que respondeu. */
    fun dados(bruto: String, prefixo: String): List<List<Int>> =
        mensagens(bruto).filter { it.startsWith(prefixo) }.map { m ->
            m.drop(prefixo.length).chunked(2).filter { it.length == 2 }.map { it.toInt(16) }
        }

    /** PIDs que o carro diz suportar. [base] e 0x00, 0x20 ou 0x40. */
    fun pidsSuportados(bruto: String, base: Int): Set<Int> {
        val pids = mutableSetOf<Int>()
        for (bytes in dados(bruto, "41%02X".format(base))) {
            bytes.take(4).forEachIndexed { i, b ->
                for (bit in 0..7) if (b and (0x80 shr bit) != 0) pids += base + i * 8 + bit + 1
            }
        }
        return pids
    }

    /** Temperatura padrao OBD (A - 40). 00 e FF sao o que os modulos mandam quando nao ha sensor. */
    fun temperatura(bytes: List<Int>?): Int? {
        val a = bytes?.firstOrNull() ?: return null
        if (a == 0x00 || a == 0xFF) return null
        return (a - 40).takeIf { it <= 180 }
    }

    fun rotacao(bytes: List<Int>?): Int? =
        if (bytes == null || bytes.size < 2) null else (bytes[0] * 256 + bytes[1]) / 4

    fun tensao(bruto: String): Float? =
        linhas(bruto).firstNotNullOfOrNull { TENSAO.matchEntire(it)?.groupValues?.get(1)?.toFloatOrNull() }
            ?.takeIf { it in 6f..18f }
}
