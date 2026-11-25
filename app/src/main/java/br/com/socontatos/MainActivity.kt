package br.com.socontatos

import android.Manifest
import android.app.role.RoleManager
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Paleta inspirada no iOS (modo escuro)
private val Green = Color(0xFF34C759)
private val TextPrimary = Color(0xFFF5F5F7)
private val TextSecondary = Color(0xFFB8BCCB)

class MainActivity : ComponentActivity() {

    private lateinit var prefs: Prefs
    private var enabled by mutableStateOf(false)
    private var hasContacts by mutableStateOf(false)
    private var hasRole by mutableStateOf(false)
    private var count by mutableIntStateOf(0)
    private var recent by mutableStateOf(emptyList<Pair<String, Long>>())
    private var repeatPass by mutableStateOf(true)
    private var allowed by mutableStateOf(emptyList<String>())

    /** Usuário tocou em "ligar": vamos pedindo o que falta, um passo de cada vez. */
    private var wantsEnable = false

    private val contactsLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { continueEnable() }
    private val roleLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { continueEnable() }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        setContent {
            Screen(
                enabled = enabled && hasContacts && hasRole,
                needsSetup = enabled && !(hasContacts && hasRole),
                count = count,
                recent = recent,
                onToggle = ::toggle,
                onClear = { prefs.clearHistory(); refresh() },
                repeatPass = repeatPass,
                onRepeatPass = { prefs.repeatPass = it; refresh() },
                allowed = allowed,
                onAllow = { n -> prefs.allow(n).also { refresh() } },
                onDisallow = { n -> prefs.disallow(n); refresh() },
            )
        }
    }

    private val prefsListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh() }

    override fun onResume() {
        super.onResume()
        refresh()
        prefs.listen(prefsListener)
    }

    override fun onPause() {
        prefs.unlisten(prefsListener)
        super.onPause()
    }

    private fun refresh() {
        hasContacts = checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        hasRole = getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
        enabled = prefs.enabled
        count = prefs.blockedCount
        recent = prefs.recent
        repeatPass = prefs.repeatPass
        allowed = prefs.allowed
        ToggleTile.refresh(this) // mantém o botão da barra rápida igual ao app
    }

    private fun toggle() {
        val active = prefs.enabled && hasContacts && hasRole
        if (active) {
            prefs.enabled = false
            refresh()
        } else {
            wantsEnable = true
            continueEnable()
        }
    }

    /** Último pedido feito; se voltar negado, paramos sem insistir. */
    private var lastAsked: String? = null

    private fun continueEnable() {
        refresh()
        if (!wantsEnable) return
        when {
            !hasContacts -> {
                if (lastAsked == "contacts") return stopAsking()
                lastAsked = "contacts"
                contactsLauncher.launch(Manifest.permission.READ_CONTACTS)
            }
            !hasRole -> {
                if (lastAsked == "role") return stopAsking()
                lastAsked = "role"
                roleLauncher.launch(
                    getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
                )
            }
            else -> {
                stopAsking()
                prefs.enabled = true
                refresh()
            }
        }
    }

    private fun stopAsking() {
        wantsEnable = false
        lastAsked = null
    }
}

/* ---------------------------------- UI ---------------------------------- */

@Composable
private fun Screen(
    enabled: Boolean,
    needsSetup: Boolean,
    count: Int,
    recent: List<Pair<String, Long>>,
    onToggle: () -> Unit,
    onClear: () -> Unit,
    repeatPass: Boolean,
    onRepeatPass: (Boolean) -> Unit,
    allowed: List<String>,
    onAllow: (String) -> Boolean,
    onDisallow: (String) -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0B0F1E), Color(0xFF15123A), Color(0xFF0A1A24))))
    ) {
        GlowBlobs(enabled)

        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(32.dp))
            BasicText(
                "Filtro de Ligações",
                style = TextStyle(color = TextPrimary, fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.3.sp)
            )
            Spacer(Modifier.height(6.dp))
            BasicText(
                "Só quem está na sua agenda consegue ligar",
                style = TextStyle(color = TextSecondary, fontSize = 16.sp, textAlign = TextAlign.Center)
            )

            Spacer(Modifier.height(56.dp))
            PowerButton(enabled, onToggle)
            Spacer(Modifier.height(28.dp))

            val statusColor by animateColorAsState(if (enabled) Green else TextSecondary, tween(300), label = "status")
            BasicText(
                if (enabled) "Bloqueio ligado" else "Bloqueio desligado",
                style = TextStyle(color = statusColor, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            )
            Spacer(Modifier.height(6.dp))
            BasicText(
                when {
                    needsSetup -> "Toque no botão para dar as permissões"
                    enabled -> "Números desconhecidos são recusados em silêncio"
                    else -> "Todas as ligações estão chegando normalmente"
                },
                style = TextStyle(color = TextSecondary, fontSize = 15.sp, textAlign = TextAlign.Center)
            )

            Spacer(Modifier.height(40.dp))
            HistoryCard(count, recent, onClear, allowed, onAllow)

            Spacer(Modifier.height(16.dp))
            RepeatCard(repeatPass, onRepeatPass)

            Spacer(Modifier.height(16.dp))
            AllowedCard(allowed, onAllow, onDisallow)

            Spacer(Modifier.height(16.dp))
            BasicText(
                "Funciona sozinho em segundo plano, sem anúncios e sem internet. " +
                    "Suas ligações para qualquer número continuam normais.",
                style = TextStyle(color = TextSecondary.copy(alpha = 0.8f), fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 18.sp)
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Manchas de luz coloridas atrás do vidro (o "brilho" do fundo). */
@Composable
private fun GlowBlobs(enabled: Boolean) {
    val accent by animateColorAsState(if (enabled) Green else Color(0xFF5E5CE6), tween(600), label = "accent")
    Canvas(Modifier.fillMaxSize()) {
        fun blob(center: Offset, radius: Float, color: Color) =
            drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center, radius), radius, center)
        blob(Offset(size.width * 0.15f, size.height * 0.12f), size.width * 0.8f, Color(0xFF7D5CFF).copy(alpha = 0.35f))
        blob(Offset(size.width * 0.95f, size.height * 0.45f), size.width * 0.75f, Color(0xFF1EC8E6).copy(alpha = 0.22f))
        blob(Offset(size.width * 0.5f, size.height * 0.36f), size.width * 0.6f, accent.copy(alpha = 0.28f))
        blob(Offset(size.width * 0.1f, size.height * 0.95f), size.width * 0.7f, Color(0xFFFF4F9A).copy(alpha = 0.16f))
    }
}

/** Superfície de vidro fosco: branco translúcido + borda que pega luz em cima. */
private fun Modifier.glass(shape: Shape, strength: Float = 1f) = this
    .clip(shape)
    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f * strength), Color.White.copy(alpha = 0.05f * strength))))
    .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.06f))), shape)

@Composable
private fun PowerButton(enabled: Boolean, onToggle: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.55f, stiffness = 500f), label = "scale")
    val iconColor by animateColorAsState(if (enabled) Green else Color.White.copy(alpha = 0.75f), tween(300), label = "icon")
    val glowAlpha by animateFloatAsState(if (enabled) 1f else 0f, tween(500), label = "glow")

    // "respiração" suave do brilho só enquanto ligado e com a tela aberta
    val pulse = if (enabled) {
        rememberInfiniteTransition(label = "pulse").animateFloat(
            0.85f, 1.05f, infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "p"
        ).value
    } else 1f

    val btn: Dp = 196.dp
    Box(Modifier.size(btn + 120.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = btn.toPx() / 2f * 1.55f * pulse
            drawCircle(Brush.radialGradient(listOf(Green.copy(alpha = 0.55f * glowAlpha), Color.Transparent), center, r), r)
        }
        Box(
            Modifier
                .size(btn)
                .scale(scale)
                .glass(CircleShape, if (enabled) 1.25f else 1f)
                .clickable(interactionSource = interaction, indication = null, role = Role.Switch) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggle()
                }
                .semantics {
                    contentDescription = "Bloquear ligações de números desconhecidos"
                    stateDescription = if (enabled) "Ligado" else "Desligado"
                },
            contentAlignment = Alignment.Center,
        ) {
            // anel interno de vidro
            Box(Modifier.size(btn - 36.dp).glass(CircleShape, 0.6f))
            Canvas(Modifier.size(64.dp)) {
                // símbolo de liga/desliga: arco aberto em cima + traço vertical
                val w = 6.5.dp.toPx()
                drawArc(iconColor, -60f, 300f, false, style = Stroke(w, cap = StrokeCap.Round))
                drawLine(iconColor, Offset(center.x, 0f), Offset(center.x, size.height * 0.45f), w, StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun HistoryCard(
    count: Int,
    recent: List<Pair<String, Long>>,
    onClear: () -> Unit,
    allowed: List<String>,
    onAllow: (String) -> Boolean,
) {
    val fmt = remember { SimpleDateFormat("dd/MM 'às' HH:mm", Locale("pt", "BR")) }
    Column(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(28.dp))
            .padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText("Ligações bloqueadas", style = TextStyle(color = TextSecondary, fontSize = 14.sp))
                BasicText("$count", style = TextStyle(color = TextPrimary, fontSize = 40.sp, fontWeight = FontWeight.Bold))
            }
            if (count > 0) {
                BasicText(
                    "Limpar",
                    style = TextStyle(color = Color(0xFF64D2FF), fontSize = 16.sp, fontWeight = FontWeight.Medium),
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onClear)
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                )
            }
        }
        if (recent.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            BasicText("Nenhuma ligação bloqueada ainda.", style = TextStyle(color = TextSecondary, fontSize = 15.sp))
        } else {
            Spacer(Modifier.height(12.dp))
            recent.take(8).forEachIndexed { i, (number, time) ->
                if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.08f)))
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(Color(0xFFFF453A), CircleShape))
                    Spacer(Modifier.width(12.dp))
                    BasicText(number, style = TextStyle(color = TextPrimary, fontSize = 16.sp), modifier = Modifier.weight(1f))
                    BasicText(fmt.format(Date(time)), style = TextStyle(color = TextSecondary, fontSize = 13.sp))
                    val canAllow = number != Prefs.HIDDEN && allowed.none { Prefs.samePhone(it, number) }
                    if (canAllow) {
                        Spacer(Modifier.width(8.dp))
                        LinkText("Liberar") { onAllow(number) }
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkText(text: String, onClick: () -> Unit) {
    BasicText(
        text,
        style = TextStyle(color = Color(0xFF64D2FF), fontSize = 15.sp, fontWeight = FontWeight.Medium),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    )
}

/** Chave liga/desliga pequena no estilo iOS. */
@Composable
private fun Switch(checked: Boolean, label: String, onChange: (Boolean) -> Unit) {
    val track by animateColorAsState(if (checked) Green else Color.White.copy(alpha = 0.18f), tween(200), label = "track")
    val knob by animateDpAsState(if (checked) 22.dp else 2.dp, spring(dampingRatio = 0.7f), label = "knob")
    Box(
        Modifier
            .size(width = 52.dp, height = 32.dp)
            .clip(CircleShape)
            .background(track)
            .clickable(role = Role.Switch) { onChange(!checked) }
            .semantics {
                contentDescription = label
                stateDescription = if (checked) "Ligado" else "Desligado"
            }
    ) {
        Box(Modifier.padding(start = knob, top = 2.dp).size(28.dp).background(Color.White, CircleShape))
    }
}

@Composable
private fun RepeatCard(checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(28.dp))
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            BasicText("Ligou 2 vezes, deixa passar", style = TextStyle(color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold))
            Spacer(Modifier.height(4.dp))
            BasicText(
                "Se o mesmo número insistir em até 3 minutos, a segunda ligação toca. Pode ser uma emergência.",
                style = TextStyle(color = TextSecondary, fontSize = 14.sp, lineHeight = 19.sp)
            )
        }
        Spacer(Modifier.width(16.dp))
        Switch(checked, "Deixar passar quem ligar 2 vezes", onChange)
    }
}

@Composable
private fun AllowedCard(allowed: List<String>, onAllow: (String) -> Boolean, onDisallow: (String) -> Unit) {
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(28.dp))
            .padding(20.dp)
    ) {
        BasicText("Números liberados", style = TextStyle(color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold))
        Spacer(Modifier.height(4.dp))
        BasicText(
            "Podem ligar mesmo sem estar na agenda: médico, farmácia, escola, banco.",
            style = TextStyle(color = TextSecondary, fontSize = 14.sp, lineHeight = 19.sp)
        )
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                if (input.isEmpty()) {
                    BasicText("(11) 98765-4321", style = TextStyle(color = TextSecondary.copy(alpha = 0.6f), fontSize = 16.sp))
                }
                BasicTextField(
                    value = input,
                    onValueChange = { v -> input = v.filter { it.isDigit() || it in " +()-" }.take(20); error = false },
                    singleLine = true,
                    textStyle = TextStyle(color = TextPrimary, fontSize = 16.sp),
                    cursorBrush = SolidColor(Green),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Número para liberar" },
                )
            }
            Spacer(Modifier.width(8.dp))
            LinkText("Adicionar") {
                if (onAllow(input)) input = "" else error = true
            }
        }
        if (error) {
            Spacer(Modifier.height(6.dp))
            BasicText("Digite o número com DDD (pelo menos 8 dígitos).", style = TextStyle(color = Color(0xFFFF6961), fontSize = 13.sp))
        }
        allowed.forEach { number ->
            Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(1.dp).background(Color.White.copy(alpha = 0.08f)))
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(Green, CircleShape))
                Spacer(Modifier.width(12.dp))
                BasicText(number, style = TextStyle(color = TextPrimary, fontSize = 16.sp), modifier = Modifier.weight(1f))
                LinkText("Remover") { onDisallow(number) }
            }
        }
    }
}
