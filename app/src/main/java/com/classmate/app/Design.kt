package com.classmate.app

import android.animation.ValueAnimator
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val lightColors = lightColorScheme(
    primary = Color(0xFF2459C3), onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE8FF), onPrimaryContainer = Color(0xFF102B62),
    secondary = Color(0xFF634C99), onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDE5FF), onSecondaryContainer = Color(0xFF302052),
    background = Color(0xFFF2F7FF), onBackground = Color(0xFF102242),
    surface = Color(0xFFF9FBFF), onSurface = Color(0xFF102242),
    surfaceVariant = Color(0xFFE5EDF8), onSurfaceVariant = Color(0xFF475770),
    surfaceContainer = Color(0xFFEEF3FC), surfaceContainerHigh = Color(0xFFE9EFFA),
    surfaceContainerHighest = Color(0xFFE3EBF8),
    outline = Color(0xFF65758F), outlineVariant = Color(0xFFC4D1E5),
    inverseSurface = Color(0xFF23334F), inverseOnSurface = Color(0xFFF2F6FF),
    inversePrimary = Color(0xFFB3CAFF),
    error = Color(0xFFAC2935), onError = Color.White
)

private val darkColors = darkColorScheme(
    primary = Color(0xFF91B4FF), onPrimary = Color(0xFF082550),
    primaryContainer = Color(0xFF284679), onPrimaryContainer = Color(0xFFDCE7FF),
    secondary = Color(0xFFC8B6FF), onSecondary = Color(0xFF27204D),
    secondaryContainer = Color(0xFF393152), onSecondaryContainer = Color(0xFFE7DCFF),
    background = Color(0xFF091328), onBackground = Color(0xFFEEF3FF),
    surface = Color(0xFF15223B), onSurface = Color(0xFFEEF3FF),
    surfaceVariant = Color(0xFF253450), onSurfaceVariant = Color(0xFFBCC9DF),
    surfaceContainer = Color(0xFF182640), surfaceContainerHigh = Color(0xFF1F2E48),
    surfaceContainerHighest = Color(0xFF283955),
    outline = Color(0xFF93A4C0), outlineVariant = Color(0xFF425471),
    inverseSurface = Color(0xFFE7EEFF), inverseOnSurface = Color(0xFF182740),
    inversePrimary = Color(0xFF2459C3),
    error = Color(0xFFFFB4AC), onError = Color(0xFF680016)
)

@Immutable
data class Tone(val fill: Color, val ink: Color)

@Immutable
data class GlassPalette(
    val base: Color, val edge: Color, val card: Color, val border: Color,
    val blueGlow: Color, val violetGlow: Color, val present: Tone, val absent: Tone
)

private val lightGlass = GlassPalette(
    Color(0xFFF9FCFF), Color(0xFFEAF2FF), Color.White.copy(alpha = .87f),
    Color(0xFF7895C4).copy(alpha = .28f),
    Color(0xFF80A9FF).copy(alpha = .28f), Color(0xFFBAA2F9).copy(alpha = .26f),
    Tone(Color(0xFFD8F5E9), Color(0xFF14583E)),
    Tone(Color(0xFFFFE2DF), Color(0xFF8C2935))
)

private val darkGlass = GlassPalette(
    Color(0xFF091328), Color(0xFF101D39), Color(0xFF192942).copy(alpha = .90f),
    Color(0xFFA5BCE9).copy(alpha = .25f),
    Color(0xFF446FD3).copy(alpha = .30f), Color(0xFF7958BA).copy(alpha = .24f),
    Tone(Color(0xFF163E34), Color(0xFFACF5D4)),
    Tone(Color(0xFF532C35), Color(0xFFFFBDB4))
)

val LocalGlass = staticCompositionLocalOf { lightGlass }
val LocalMotion = staticCompositionLocalOf { true }

@Composable
fun ClassMateTheme(dark: Boolean, motion: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) darkColors else lightColors,
        shapes = Shapes(
            small = RoundedCornerShape(10.dp),
            medium = RoundedCornerShape(14.dp),
            large = RoundedCornerShape(22.dp),
            extraLarge = RoundedCornerShape(28.dp)
        )
    ) {
        CompositionLocalProvider(
            LocalGlass provides if (dark) darkGlass else lightGlass,
            LocalMotion provides motion,
            content = content
        )
    }
}

@Composable
fun rememberSystemMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    fun enabled(): Boolean = ValueAnimator.areAnimatorsEnabled() &&
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f &&
        Settings.Global.getFloat(resolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f) > 0f

    var motion by remember(resolver) { mutableStateOf(enabled()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { motion = enabled() }
        }
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer
        )
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.TRANSITION_ANIMATION_SCALE), false, observer
        )
        motion = enabled()
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return motion
}

@Composable
fun GlassBackdrop(content: @Composable () -> Unit) {
    val glass = LocalGlass.current
    val motion = LocalMotion.current
    val settle = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(motion) {
        if (motion) settle.animateTo(1f, tween(900)) else settle.snapTo(1f)
    }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(glass.base, glass.edge)))) {
        // Blur only the decorative layer. Text, icons, and card edges remain sharp.
        val frost = if (Build.VERSION.SDK_INT >= 31) {
            Modifier.blur(30.dp, BlurredEdgeTreatment.Unbounded)
        } else Modifier

        Canvas(
            Modifier.matchParentSize()
                .graphicsLayer { translationY = if (motion) (1f - settle.value) * 14.dp.toPx() else 0f }
                .then(frost)
        ) {
            val extent = size.minDimension
            if (extent <= 0) return@Canvas
            val upper = Offset(size.width * .12f, size.height * .18f)
            val lower = Offset(size.width * .89f, size.height * .79f)
            drawCircle(
                Brush.radialGradient(listOf(glass.blueGlow, Color.Transparent), upper, extent * .72f),
                radius = extent * .72f, center = upper
            )
            drawCircle(
                Brush.radialGradient(listOf(glass.violetGlow, Color.Transparent), lower, extent * .82f),
                radius = extent * .82f, center = lower
            )
        }

        content()
    }
}

@Composable
fun GlassCard(content: @Composable ColumnScope.() -> Unit) {
    val glass = LocalGlass.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = glass.card,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, glass.border),
        shadowElevation = 2.dp
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

@Composable
fun EnterCard(content: @Composable () -> Unit) {
    if (!LocalMotion.current) {
        content()
        return
    }
    val state = remember { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(
        visibleState = state,
        enter = fadeIn(tween(190)) + slideInVertically(tween(220)) { it / 12 },
        exit = ExitTransition.None
    ) { content() }
}

@Composable
fun Page(content: LazyListScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
fun Heading(text: String) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

@Composable
fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun Notice(title: String, detail: String) {
    GlassCard { Heading(title); Muted(detail) }
}

@Composable
fun LoadPanel(load: Load<*>, retry: () -> Unit) {
    when (load) {
        Load.Loading -> GlassCard {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (LocalMotion.current) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Muted("Loading…")
            }
        }
        Load.Failed -> GlassCard {
            Heading("Could not load data")
            Muted("Try again. Your saved data has not been reset.")
            OutlinedButton(onClick = retry) { Text("Retry") }
        }
        is Load.Ready -> Unit
    }
}

@Composable
fun ClassSelector(
    choices: List<ClassSummary>,
    selected: Long,
    onSelect: (Long) -> Unit,
    enabled: Boolean = true,
    allowAll: Boolean = false
) {
    var open by remember { mutableStateOf(false) }
    val label = choices.firstOrNull { it.room.id == selected }?.room?.label
        ?: if (allowAll) "All classes" else "Choose a class"

    Box {
        OutlinedButton(onClick = { open = true }, enabled = enabled && choices.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()) {
            Text(label, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Outlined.ExpandMore, contentDescription = null)
        }
        DropdownMenu(
            expanded = open, onDismissRequest = { open = false },
            modifier = Modifier.heightIn(max = 360.dp)
        ) {
            if (allowAll) DropdownMenuItem(
                text = { Text("All classes") },
                onClick = { open = false; onSelect(0L) }
            )
            choices.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(choice.room.label) },
                    onClick = { open = false; onSelect(choice.room.id) }
                )
            }
        }
    }
}

data class Field(val label: String, val initial: String = "")

@Composable
fun FormDialog(
    title: String,
    fields: List<Field>,
    busy: Boolean,
    onClose: () -> Unit,
    onSave: (List<String>, (String?) -> Unit) -> Unit,
    extra: (@Composable () -> Unit)? = null
) {
    val values = remember { mutableStateListOf<String>().apply { addAll(fields.map { it.initial }) } }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                extra?.invoke()
                fields.forEachIndexed { index, field ->
                    OutlinedTextField(
                        value = values[index],
                        onValueChange = { values[index] = it; error = null },
                        label = { Text(field.label) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy,
                        singleLine = true
                    )
                }
                error?.let { message ->
                    Text(message, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                error = null
                onSave(values.toList()) { message ->
                    if (message == null) onClose() else error = message
                }
            }) { Text(if (busy) "Saving…" else "Save") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Cancel") } }
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    detail: String,
    action: String,
    onClose: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = { Text(detail) },
        confirmButton = {
            TextButton(onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) { Text(action) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } }
    )
}
