package br.i30.painel.ui

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import br.i30.painel.Destino
import br.i30.painel.EstadoPainel
import br.i30.painel.Fase
import br.i30.painel.Monitor

private data class Aparelho(val endereco: String, val nome: String, val pareado: Boolean) {
    val pareceObd get() = listOf("OBD", "ELM", "V-LINK", "VLINK", "VGATE").any { it in nome.uppercase() }
}

/** Primeira tela: escolher o adaptador e acompanhar a conexao. O painel so abre depois da primeira leitura. */
@Composable
fun ConexaoTela(
    e: EstadoPainel, escolhendo: Boolean, podeUsarBluetooth: Boolean, pedirPermissao: () -> Unit, abrirBluetooth: () -> Unit,
    escolher: (Destino) -> Unit, trocar: () -> Unit, tentar: () -> Unit, demonstrar: () -> Unit, abrirPainel: () -> Unit
) {
    Row(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 40.dp), Arrangement.spacedBy(48.dp)) {
        Column(Modifier.width(500.dp).fillMaxHeight()) {
            Texto("i30 2.0", 26, forte = true)
            Spacer(Modifier.height(28.dp))
            if (escolhendo) {
                Texto("Conectar ao OBD", 54, linha = 60, forte = true)
                Spacer(Modifier.height(32.dp))
                Orientacao("1", "Encaixe o adaptador na entrada OBD do carro.")
                Orientacao("2", "Ligue a chave ou o motor.")
                Orientacao("3", "Escolha o aparelho na lista ao lado.")
                Spacer(Modifier.weight(1f))
                Botao("Ver demonstração sem o carro", Modifier.fillMaxWidth(), altura = 68.dp, tam = 23, aoTocar = demonstrar)
            } else {
                Texto(if (e.agua != null) "Conectado" else "Conectando", 54, linha = 60, forte = true)
                Spacer(Modifier.height(12.dp))
                Texto(Monitor.prefs.destino?.nome ?: "", 26, maxLinhas = 1, cor = Cores.gelo)
                Spacer(Modifier.weight(1f))
                Botao("Trocar adaptador", Modifier.fillMaxWidth(), altura = 68.dp, tam = 23, aoTocar = trocar)
                Spacer(Modifier.height(14.dp))
                Botao("Abrir o painel assim mesmo", Modifier.fillMaxWidth(), altura = 68.dp, tam = 23, aoTocar = abrirPainel)
            }
        }
        Cartao(Modifier.weight(1f).fillMaxHeight()) {
            if (escolhendo) Adaptadores(podeUsarBluetooth, pedirPermissao, abrirBluetooth, escolher)
            else Andamento(e, pedirPermissao, abrirBluetooth, tentar)
        }
    }
}

@Composable
private fun Orientacao(numero: String, texto: String) =
    Row(Modifier.padding(bottom = 22.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).border(2.dp, Cores.luz, CircleShape), Alignment.Center) { Texto(numero, 24, numero = true) }
        Texto(texto, 24, linha = 30)
    }

private enum class Passagem { FEITA, AGORA, DEPOIS, PROBLEMA }

@Composable
private fun ColumnScope.Andamento(e: EstadoPainel, pedirPermissao: () -> Unit, abrirBluetooth: () -> Unit, tentar: () -> Unit) {
    val chegou = when {
        e.agua != null -> 3
        e.fase == Fase.LENDO -> 2
        e.fase == Fase.PROCURANDO_CARRO || e.fase == Fase.AGUARDANDO_CARRO -> 1
        else -> 0
    }
    val problema: Triple<String, String, () -> Unit>? = when {
        e.fase == Fase.SEM_PERMISSAO -> Triple("Falta a permissão de Bluetooth.", "Permitir", pedirPermissao)
        e.fase == Fase.BLUETOOTH_DESLIGADO -> Triple("O Bluetooth da multimídia está desligado.", "Abrir Bluetooth", abrirBluetooth)
        e.fase == Fase.PARADO -> Triple("A leitura está parada.", "Conectar", tentar)
        e.fase == Fase.AGUARDANDO_CARRO -> Triple("O adaptador respondeu, mas o carro não. Ligue a chave ou o motor.", "Tentar agora", tentar)
        chegou == 0 && e.falha != null -> Triple("${e.falha} Veja se está encaixado e se outro app não está usando. Vou continuar tentando.", "Tentar agora", tentar)
        else -> null
    }
    Spacer(Modifier.height(8.dp))
    listOf(
        "Adaptador" to "Abrindo a conexão com o OBD",
        "Carro" to "Procurando o módulo do motor",
        "Temperaturas" to "Esperando a primeira leitura"
    ).forEachIndexed { i, (nome, texto) ->
        val p = when {
            i < chegou -> Passagem.FEITA
            i > chegou -> Passagem.DEPOIS
            problema != null -> Passagem.PROBLEMA
            else -> Passagem.AGORA
        }
        Row(Modifier.fillMaxWidth().height(96.dp), Arrangement.spacedBy(22.dp), Alignment.CenterVertically) {
            Sinal(p)
            Column {
                Texto(nome, 30, forte = true, cor = if (p == Passagem.DEPOIS) Cores.apagado else Cores.letra)
                Texto(when (p) { Passagem.FEITA -> "Pronto"; Passagem.AGORA -> texto; Passagem.PROBLEMA -> "Precisa de atenção"; Passagem.DEPOIS -> "Aguardando" }, 21,
                    cor = if (p == Passagem.DEPOIS) Cores.apagado else Cores.gelo)
            }
        }
    }
    Spacer(Modifier.weight(1f))
    if (problema != null) {
        Texto(problema.first, 23, linha = 30)
        Botao(problema.second, Modifier.fillMaxWidth(), altura = 68.dp, tam = 23, fundo = Cores.luz, cor = Color.White, aoTocar = problema.third)
    }
}

@Composable
private fun Sinal(p: Passagem) {
    Box(Modifier.size(60.dp), Alignment.Center) {
        when (p) {
            Passagem.AGORA -> {
                val giro by rememberInfiniteTransition(label = "espera").animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "giro")
                Canvas(Modifier.size(52.dp)) {
                    drawCircle(Cores.grade, style = Stroke(5 * density))
                    drawArc(Cores.luz, giro, 100f, false, style = Stroke(5 * density, cap = StrokeCap.Round))
                }
            }
            Passagem.FEITA -> { Canvas(Modifier.size(56.dp)) { drawCircle(Cores.luz) }; Icone(Icones.IDEAL, 34.dp, Color.White, 3f) }
            Passagem.PROBLEMA -> Icone(Icones.ATENCAO, 48.dp, Cores.ambar, 2.2f)
            Passagem.DEPOIS -> Canvas(Modifier.size(52.dp)) { drawCircle(Cores.grade, style = Stroke(5 * density)) }
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun ColumnScope.Adaptadores(pode: Boolean, pedir: () -> Unit, abrirBluetooth: () -> Unit, escolher: (Destino) -> Unit) {
    val contexto = LocalContext.current
    val adaptador = remember { contexto.getSystemService(BluetoothManager::class.java)?.adapter }
    val lista = remember { mutableStateListOf<Aparelho>() }
    var buscando by remember { mutableStateOf(false) }
    val atual = Monitor.prefs.destino

    fun juntar(d: BluetoothDevice, nomeVisto: String?) {
        val nome = nomeVisto ?: runCatching { d.name }.getOrNull() ?: return
        val novo = Aparelho(d.address, nome, d.bondState == BluetoothDevice.BOND_BONDED)
        lista.removeAll { it.endereco == novo.endereco }
        lista += novo
        lista.sortWith(compareByDescending<Aparelho> { it.pareceObd }.thenByDescending { it.pareado }.thenBy { it.nome })
    }

    DisposableEffect(pode) {
        val ouvinte = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.action) {
                    BluetoothDevice.ACTION_FOUND ->
                        IntentCompat.getParcelableExtra(i, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                            ?.let { juntar(it, i.getStringExtra(BluetoothDevice.EXTRA_NAME)) }
                    android.bluetooth.BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> buscando = false
                }
            }
        }
        if (pode) {
            runCatching { adaptador?.bondedDevices?.forEach { juntar(it, null) } }
            ContextCompat.registerReceiver(contexto, ouvinte, IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_FOUND)
                addAction(android.bluetooth.BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            }, ContextCompat.RECEIVER_EXPORTED)
        }
        onDispose { if (pode) { runCatching { adaptador?.cancelDiscovery() }; contexto.unregisterReceiver(ouvinte) } }
    }

    Texto("Aparelhos Bluetooth", 26, forte = true)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
        when {
            adaptador == null -> Texto("Esta central não oferece Bluetooth para os aplicativos. Use um OBD Wi-Fi.", 21)
            !pode -> { Texto("Permita o Bluetooth para ver os aparelhos.", 21); Botao("Permitir Bluetooth", aoTocar = pedir) }
            !adaptador.isEnabled -> { Texto("O Bluetooth está desligado.", 21); Botao("Abrir Bluetooth", aoTocar = abrirBluetooth) }
            lista.isEmpty() -> Texto(if (buscando) "Procurando aparelhos..." else "Nenhum aparelho pareado. Toque em Procurar. A senha costuma ser 1234 ou 0000.", 21)
        }
        for (a in lista) {
            val escolhido = (atual as? Destino.Bluetooth)?.endereco == a.endereco
            val forma = RoundedCornerShape(10.dp)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(forma).background(Cores.botao)
                    .border(2.dp, if (escolhido) Cores.letra else if (a.pareceObd) Cores.luz else Cores.grade, forma)
                    .clickable(role = Role.Button) { escolher(Destino.Bluetooth(a.endereco, a.nome)) }.padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Texto(a.nome, 23, Modifier.weight(1f), forte = true, maxLinhas = 1)
                Texto(if (escolhido) "Em uso" else if (a.pareceObd) "Provável OBD" else if (a.pareado) "Pareado" else "Novo", 19)
            }
        }
    }
    if (pode && adaptador != null && adaptador.isEnabled) Botao(
        if (buscando) "Procurando..." else "Procurar aparelhos", Modifier.fillMaxWidth(), altura = 64.dp, tam = 23, fundo = Cores.luz, cor = Color.White
    ) {
        buscando = runCatching { adaptador.cancelDiscovery(); adaptador.startDiscovery() }.getOrDefault(false)
    }
    var endereco by remember { mutableStateOf((atual as? Destino.Wifi)?.let { "${it.host}:${it.porta}" } ?: "192.168.0.10:35000") }
    val teclado = LocalSoftwareKeyboardController.current
    fun usarWifi() {
        val host = endereco.substringBefore(':')
        val porta = endereco.substringAfter(':', "35000").toIntOrNull()
        if (host.isNotEmpty() && porta != null && porta in 1..65535) { teclado?.hide(); escolher(Destino.Wifi(host, porta)) }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Texto("OBD Wi-Fi", 20)
        BasicTextField(
            endereco, { endereco = it.trim() },
            Modifier.weight(1f).height(56.dp).background(Cores.fundo, RoundedCornerShape(10.dp)).border(2.dp, Cores.grade, RoundedCornerShape(10.dp)),
            textStyle = estilo(21, 26, Cores.letra), singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { usarWifi() }), cursorBrush = SolidColor(Cores.letra),
            decorationBox = { campo -> Box(Modifier.padding(horizontal = 14.dp), Alignment.CenterStart) { campo() } }
        )
        Botao("Usar", aoTocar = ::usarWifi)
    }
}
