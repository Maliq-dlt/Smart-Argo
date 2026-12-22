package id.smartagro.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.launch

internal fun badgeArt(badge: StreakBadge?) = when (badge) {
    StreakBadge.Bunga -> R.drawable.art_lencana_bunga
    StreakBadge.Daun -> R.drawable.art_lencana_daun
    else -> R.drawable.art_lencana_tunas
}

@Composable internal fun StreakCapsule(streak: StreakResult, anchor: MutableState<LayoutCoordinates?>) {
    val p = palette
    Row(Modifier.onGloballyPositioned { anchor.value = it }.background(p.soft, RoundedCornerShape(50))
        .padding(horizontal = 10.dp, vertical = 6.dp).clearAndSetSemantics { contentDescription = "${streak.current} hari merawat" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Image(painterResource(badgeArt(streak.badge)), null, Modifier.size(20.dp).graphicsLayer {
            alpha = if (streak.badge == null) .45f else 1f
        })
        RollingText(streak.current.toString(), T.footnote, p.onSoft)
        Text("hari merawat", style = T.footnote, color = p.onSoft)
    }
}

@Composable internal fun StreakCelebration(badge: StreakBadge, anchor: LayoutCoordinates?, onDismiss: () -> Unit) {
    val p = palette
    val still = LocalReducedMotion.current
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val dim = remember { Animatable(0f) }
    val scale = remember { Animatable(.96f) }
    val angle = remember { Animatable(0f) }
    val lift = remember { Animatable(0f) }
    val origin = remember { anchor?.takeIf { it.isAttached }?.boundsInWindow()?.takeUnless { it.isEmpty }?.center }
    var pivot by remember { mutableStateOf(TransformOrigin(.5f, 1f)) }
    var closing by remember { mutableStateOf(false) }
    var rewarded by rememberSaveable { mutableStateOf(false) }
    fun close() { if (!closing) { closing = true; UiSounds.play(context, UiSounds.Cue.Close) } }
    LaunchedEffect(closing, still) {
        if (closing) {
            launch { scale.animateTo(.98f, tween(150, easing = Motion.EaseOut)) }
            dim.animateTo(0f, tween(150, easing = Motion.EaseOut))
            onDismiss()
            return@LaunchedEffect
        }
        if (still) dim.animateTo(1f, Motion.fade(Motion.REDUCED_FADE))
        else {
            launch { dim.animateTo(1f, tween(300, easing = Motion.EaseOut)) }
            launch { scale.animateTo(1f, Motion.liquid()) }
            launch {
                lift.animateTo(8f, Motion.element())
                lift.animateTo(0f, Motion.screen())
            }
            angle.animateTo(360f, tween(700, easing = CubicBezierEasing(.45f, 0f, .2f, 1f)))
        }
        if (!rewarded) {
            rewarded = true
            UiSounds.play(context, UiSounds.Cue.Streak)
            haptics.success()
        }
    }
    Dialog(::close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(Modifier.matchParentSize().graphicsLayer { alpha = dim.value }.background(p.shadow.copy(alpha = .38f)))
            val shape = RoundedCornerShape(28.dp)
            Column(Modifier.systemBarsPadding().padding(24.dp).widthIn(max = 360.dp).fillMaxWidth()
                .graphicsLayer {
                    alpha = dim.value
                    if (!still) {
                        transformOrigin = if (closing) TransformOrigin.Center else pivot
                        scaleX = scale.value
                        scaleY = scaleX
                    }
                }.onGloballyPositioned {
                    if (origin != null && it.size.width > 0 && it.size.height > 0) {
                        val offset = origin - it.boundsInWindow().topLeft
                        pivot = TransformOrigin(offset.x / it.size.width, offset.y / it.size.height)
                    }
                }.clip(shape).floatingGlass(null, p, shape)
                .verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val art = painterResource(badgeArt(badge))
                    Box(Modifier.widthIn(max = 132.dp).weight(1f, fill = false).aspectRatio(1f)) {
                        // Keep a soft face behind the turning badge when it passes edge-on.
                        if (!still) Image(art, null, Modifier.matchParentSize().graphicsLayer {
                            alpha = 1f - kotlin.math.abs(kotlin.math.cos(Math.toRadians(angle.value.toDouble())).toFloat())
                        })
                        Image(art, null, Modifier.matchParentSize().graphicsLayer {
                            cameraDistance = 48f * density
                            rotationY = if (still) 0f else angle.value
                        })
                    }
                    Nagi(Modifier.width(80.dp).graphicsLayer { if (!still) translationY = -lift.value.dp.toPx() }, face = Face.Happy)
                }
                Text("${badge.days} hari merawat berturut-turut", Modifier.padding(top = 12.dp), style = T.title2,
                    color = p.ink, textAlign = TextAlign.Center)
                Text("Kebiasaan baikmu terus tumbuh.", Modifier.padding(top = 8.dp), style = T.body,
                    color = p.secondary, textAlign = TextAlign.Center)
                PrimaryButton("Lanjutkan", ::close, Modifier.padding(top = 24.dp).fillMaxWidth())
            }
        }
    }
}
