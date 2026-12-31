package br.i30.painel

/** Explicacao curta dos codigos de falha mais comuns em motores como o do i30 2.0. */
object Codigos {
    private val TEXTOS = mapOf(
        "P0011" to "Comando variável adiantado demais", "P0016" to "Virabrequim e comando fora de sincronia",
        "P0030" to "Aquecedor da sonda 1", "P0031" to "Aquecedor da sonda 1, sinal baixo", "P0032" to "Aquecedor da sonda 1, sinal alto",
        "P0036" to "Aquecedor da sonda 2", "P0037" to "Aquecedor da sonda 2, sinal baixo", "P0038" to "Aquecedor da sonda 2, sinal alto",
        "P0101" to "Medidor de ar fora do esperado", "P0102" to "Medidor de ar, sinal baixo", "P0103" to "Medidor de ar, sinal alto",
        "P0106" to "Pressão do coletor fora do esperado", "P0107" to "Pressão do coletor, sinal baixo", "P0108" to "Pressão do coletor, sinal alto",
        "P0111" to "Temperatura do ar fora do esperado", "P0112" to "Temperatura do ar, sinal baixo", "P0113" to "Temperatura do ar, sinal alto",
        "P0116" to "Temperatura da água fora do esperado", "P0117" to "Temperatura da água, sinal baixo", "P0118" to "Temperatura da água, sinal alto",
        "P0121" to "Posição da borboleta fora do esperado", "P0122" to "Posição da borboleta, sinal baixo", "P0123" to "Posição da borboleta, sinal alto",
        "P0125" to "Motor demora a chegar na temperatura", "P0128" to "Motor abaixo da temperatura, ver termostática",
        "P0130" to "Sonda 1, falha no circuito", "P0131" to "Sonda 1, sinal baixo", "P0132" to "Sonda 1, sinal alto",
        "P0133" to "Sonda 1 com resposta lenta", "P0134" to "Sonda 1 sem atividade", "P0135" to "Aquecedor da sonda 1 com falha",
        "P0136" to "Sonda 2, falha no circuito", "P0137" to "Sonda 2, sinal baixo", "P0138" to "Sonda 2, sinal alto",
        "P0139" to "Sonda 2 com resposta lenta", "P0140" to "Sonda 2 sem atividade", "P0141" to "Aquecedor da sonda 2 com falha",
        "P0170" to "Correção da mistura com falha", "P0171" to "Mistura pobre", "P0172" to "Mistura rica",
        "P0201" to "Bico injetor do cilindro 1", "P0202" to "Bico injetor do cilindro 2", "P0203" to "Bico injetor do cilindro 3", "P0204" to "Bico injetor do cilindro 4",
        "P0300" to "Falhas de ignição em vários cilindros", "P0301" to "Falha de ignição no cilindro 1", "P0302" to "Falha de ignição no cilindro 2",
        "P0303" to "Falha de ignição no cilindro 3", "P0304" to "Falha de ignição no cilindro 4",
        "P0325" to "Sensor de detonação", "P0326" to "Sensor de detonação fora do esperado", "P0335" to "Sensor de rotação", "P0336" to "Sensor de rotação fora do esperado",
        "P0340" to "Sensor do comando de válvulas", "P0341" to "Sensor do comando fora do esperado",
        "P0420" to "Catalisador com baixa eficiência", "P0441" to "Purga do cânister fora do esperado", "P0442" to "Pequeno vazamento de vapor de combustível",
        "P0443" to "Válvula de purga do cânister", "P0455" to "Grande vazamento de vapor, ver tampa do tanque",
        "P0500" to "Sensor de velocidade", "P0501" to "Sensor de velocidade fora do esperado",
        "P0505" to "Controle da marcha lenta", "P0506" to "Marcha lenta baixa demais", "P0507" to "Marcha lenta alta demais",
        "P0560" to "Tensão do sistema elétrico", "P0562" to "Tensão do sistema baixa", "P0563" to "Tensão do sistema alta", "P0605" to "Memória do módulo da injeção"
    )

    fun explicar(codigo: String) = TEXTOS[codigo] ?: when {
        codigo.startsWith("P1") -> "Código próprio da fabricante"
        codigo.startsWith("P") -> "Falha no motor ou câmbio"
        codigo.startsWith("C") -> "Falha no chassi"
        codigo.startsWith("B") -> "Falha na carroceria"
        else -> "Falha de comunicação entre módulos"
    }
}
