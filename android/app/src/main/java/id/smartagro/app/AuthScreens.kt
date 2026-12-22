package id.smartagro.app

import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import java.time.LocalTime
import kotlin.math.min

/* Signed-out screens (A4a). The web's sign-in card, rebuilt as an iOS form: labelled fields in one grouped cell, a
 * segmented Masuk/Daftar switch that grows the form in place, and pushed steps for the emailed and authenticator codes. */

private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
private val SPARE_CODE = Regex("[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}")

/** What the open sign-in page asks of Nagi on the sheet: a face, and where his eyes point (-1 … 1) while something is typed. */
private class MascotCue {
    var face by mutableStateOf<Face?>(null)
    var look by mutableStateOf<Float?>(null)
}
private val LocalMascotCue = staticCompositionLocalOf<MascotCue?> { null }

/** The form field being filled, for what Nagi says about it. */
internal enum class SignupField { None, Name, Email, Password, Confirm }

/**
 * Nagi on the Masuk/Daftar form: his face, and on Daftar what he says, from one place so the two always agree. The
 * caping comes down for a password (lifted to peek while it is shown) before anything else; then a server error, a
 * password that is short or does not match yet (once its field is left), a form ready to send, and a note per field.
 */
internal fun signupGuide(field: SignupField, shown: Boolean, error: Boolean, short: Boolean, mismatch: Boolean, ready: Boolean): Pair<Face, String> = when {
    field == SignupField.Password || field == SignupField.Confirm -> when {
        shown -> Face.Peek to "Aku tidak melihat, kok. Sembunyikan lagi kalau sudah."
        field == SignupField.Confirm -> Face.Hidden to "Ketik sekali lagi, supaya tidak ada yang salah ketik."
        else -> Face.Hidden to "Aku tutup mata dulu. Pakai minimal 10 karakter, ya."
    }
    error -> Face.Worried to "Ada yang belum beres. Lihat pesan di bawah, ya."
    short -> Face.Worried to "Sandinya masih kurang panjang. Minimal 10 karakter."
    mismatch -> Face.Worried to "Konfirmasi belum sama dengan sandi. Coba cek lagi."
    ready -> Face.Happy to "Sudah lengkap! Tinggal tekan Buat akun."
    field == SignupField.Name -> Face.Focus to "Nama ini aku pakai untuk menyapa. Nama panggilan juga boleh."
    field == SignupField.Email -> Face.Focus to "Email dipakai untuk masuk, dan untuk memulihkan akun kalau lupa sandi."
    else -> Face.Neutral to "Halo, aku Nagi. Aku temani mengisi ini, satu per satu."
}
private val SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/**
 * Signing in (signature move 2, first half). Welcome stays put; email sign-in, sign-up, the signup code and the two
 * reset steps open in one sheet that rises over it while Welcome dims and its words fade. Nagi is one object over both,
 * always peeking over an edge: Welcome's button panel, then the rising sheet once its edge reaches him; he rides that
 * edge up, smaller, and keeps reacting to
 * the form (eyes follow the email as it is typed, the caping comes down over his eyes for the password and lifts to
 * peek when the password is shown, a worried face on an error, never a shake). Ritsu stays on Welcome. Dragging the sheet's top edge down carries it along;
 * let go low enough and the sheet closes. Everything moves on the critically damped screen spring.
 */
@Composable internal fun AuthFlow(state: AppState, model: AgroViewModel, google: (() -> Unit)?) {
    val p = palette
    val saved = rememberSaveableStateHolder()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val still = LocalReducedMotion.current
    val open = state.auth != AuthStep.Welcome
    val cue = remember { MascotCue() }
    var cheer by remember { mutableIntStateOf(0) }
    var happy by remember { mutableStateOf(false) }
    LaunchedEffect(cheer) { if (cheer > 0) { happy = true; delay(1400); happy = false } }
    // 0: Welcome alone; 1: the sheet is up. The page that was open stays in the sheet while it goes down.
    val lift = remember { Animatable(if (open) 1f else 0f) }
    LaunchedEffect(open) { if (still) lift.snapTo(if (open) 1f else 0f) else lift.animateTo(if (open) 1f else 0f, Motion.screen()) }
    val sheetShown by remember { derivedStateOf { lift.value > .001f } }
    val last = remember { arrayOf(AuthStep.SignIn) }
    if (open) last[0] = if (state.auth == AuthStep.SignUp) AuthStep.SignIn else state.auth
    var origin by remember { mutableStateOf(Offset.Zero) }
    var welcomeSpot by remember { mutableStateOf<Rect?>(null) }
    val beat = rememberWelcomeBeat(running = !open && !still)
    // The launch mark lands on him (12b): peeking as the mark does, he lifts his caping a moment later.
    val mark = LocalMarkTarget.current
    var lifted by remember { mutableStateOf(mark?.flying != true) }
    LaunchedEffect(Unit) { if (!lifted && mark != null) { snapshotFlow { mark.flying }.first { !it }; delay(650); lifted = true } }
    val landing = !lifted
    BoxWithConstraints(Modifier.fillMaxSize().background(p.canvas).onGloballyPositioned { origin = it.positionInWindow() }) {
        val width = constraints.maxWidth.toFloat()
        val sheetTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 132.dp
        val topPx = with(density) { sheetTop.toPx() }
        val travel = constraints.maxHeight - topPx
        val small = with(density) { Size(116.dp.toPx(), (116f / NAGI_RATIO).dp.toPx()) }
        AuthWelcome(state, model, google, beat, fade = { lift.value }, onCheer = { cheer++ },
            onMascotSpot = { welcomeSpot = it.translate(-origin) },
            modifier = if (open) Modifier.clearAndSetSemantics { } else Modifier)
        // Welcome dims under the sheet (an iOS page sheet), so the sheet's edge reads although both share the canvas color.
        if (sheetShown) Box(Modifier.fillMaxSize().graphicsLayer { alpha = lift.value }.background(p.shadow))
        if (open || sheetShown) Column(Modifier.fillMaxSize().padding(top = sheetTop)
            .offset { IntOffset(0, ((1f - lift.value) * travel).roundToInt()) }
            .consumeWindowInsets(WindowInsets.statusBars)
            .shadow(18.dp, SheetShape, ambientColor = p.shadow, spotColor = p.shadow).clip(SheetShape).background(p.canvas)
            // The sheet takes every touch on it, even on its empty parts, so none reaches Welcome's buttons underneath.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }) {
            // The grabber: the sheet follows the finger down; a short or slow pull settles back up.
            Box(Modifier.fillMaxWidth().height(26.dp).draggable(rememberDraggableState { dy ->
                scope.launch { lift.snapTo((lift.value - dy / travel).coerceIn(0f, 1f)) }
            }, Orientation.Vertical, enabled = !state.busy, onDragStopped = { velocity ->
                if (lift.value < .78f || velocity > 1400f) model.authStep(AuthStep.Welcome) else lift.animateTo(1f, Motion.screen())
            }), contentAlignment = Alignment.Center) {
                Box(Modifier.size(36.dp, 5.dp).clip(CircleShape).background(p.tertiary.copy(alpha = .45f)))
            }
            CompositionLocalProvider(LocalMascotCue provides cue) {
                AnimatedContent(last[0], transitionSpec = { stack(targetState.ordinal > initialState.ordinal) }, label = "Langkah masuk") { step ->
                    saved.SaveableStateProvider(step.name) {
                        when (step) {
                            AuthStep.Welcome, AuthStep.SignIn, AuthStep.SignUp -> AuthForm(state, model, google)
                            AuthStep.SignupCode -> SignupCode(state, model)
                            AuthStep.ResetEmail -> ResetEmail(state, model)
                            AuthStep.ResetCode -> ResetCode(state, model)
                        }
                    }
                }
            }
        }
        // Where Nagi is, cut at NAGI_PEEK of his height by the edge in front of him: Welcome's button panel, then the rising
        // sheet's edge once it passes that line. He stays as he is until the sheet reaches him, then shrinks to the sheet's
        // size and moves to the middle while he rides it up.
        fun frame(): Rect {
            val home = welcomeSpot ?: Rect(Offset((width - small.width) / 2, topPx - small.height * NAGI_PEEK), small)
            val homeEdge = home.top + home.height * NAGI_PEEK
            val edge = topPx + (1f - lift.value) * travel
            val k = ((homeEdge - edge) / (homeEdge - topPx).coerceAtLeast(1f)).coerceIn(0f, 1f)
            val size = Size(home.width + (small.width - home.width) * k, home.height + (small.height - home.height) * k)
            val left = home.left + ((width - size.width) / 2 - home.left) * k
            return Rect(Offset(left, minOf(homeEdge, edge) - size.height * NAGI_PEEK), size)
        }
        Nagi(Modifier.offset { frame().topLeft.round() }.layout { measurable, _ ->
            val f = frame()
            val placeable = measurable.measure(Constraints.fixed(f.width.roundToInt(), f.height.roundToInt()))
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        }.nagiSeat("login").peeking(), interactive = true, look = if (open) cue.look else beat.noticed ?: beat.nagiLook,
            face = if (open) cue.face ?: Face.Neutral else if (landing) Face.Peek else if (happy) Face.Happy else beat.nagiFace)
    }
}

/**
 * Welcome (How We Feel pattern): the brand mark and a two-line serif title at the top, and the buttons on a raised panel
 * where the thumb rests. Nagi peeks over that panel's edge, cut a little under his eyes as on the app icon, and Ritsu
 * stands on the edge beside him. The launch mark lands on Nagi himself (the same cut); the rest rises in after it.
 * No decorative icons: the pair carries the picture, and the only logo on a button is Google's own "G".
 */
@Composable private fun AuthWelcome(state: AppState, model: AgroViewModel, google: (() -> Unit)?, beat: WelcomeBeat, fade: () -> Float, onCheer: () -> Unit,
                                     onMascotSpot: (Rect) -> Unit, modifier: Modifier = Modifier) {
    val p = palette
    val configured = model.config.valid
    val words = Modifier.graphicsLayer { alpha = 1f - fade() }
    BoxWithConstraints(modifier.fillMaxSize().background(p.canvas)) {
        val tall = maxHeight
        // WelcomeStack measures header and panel first, then gives WelcomeGarden the exact remaining height on frame 0
        // (and at least 32 dp of sky above Nagi on 200 % text). Keeping the sky inside WelcomeGarden's own layout box
        // eliminates both the 1-frame onSizeChanged jump and RenderNode offscreen-layer clipping of sun & clouds when
        // alpha transitions (sheet fade or launch curtain lift).
        WelcomeStack(
            minHeight = tall,
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            header = {
                Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 24.dp).padding(top = 28.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // The brand mark is a toy: a tap turns it and makes the mascot cheer, a drag pulls it and lets it glide home.
                        BrandMark(Modifier.width(40.dp).leafPlay(onCheer))
                        Text("Tane", Modifier.padding(start = 10.dp), style = T.headline, color = p.ink)
                    }
                    Text("Tanaman sehat,\ntanpa menebak", Modifier.padding(top = 28.dp).then(words).semantics { heading() },
                        style = T.largeTitle.balanced(), color = p.ink)
                    Text("Tane memberi tahu kapan pot perlu disiram.", Modifier.padding(top = 10.dp).then(words),
                        style = T.body, color = p.secondary)
                }
            },
            garden = {
                // AuthFlow draws Nagi over this spot, so the same Nagi can ride the sign-in sheet's edge. The spot is the part of
                // him above the panel; he is reported whole, the rest hidden behind the panel. They stand in a small living
                // garden; a soft light behind the pair lifts it off the hills in both appearances.
                val glow = if (p.dark) p.tint.copy(alpha = .14f) else p.raised   // dark: a faint green light, white would read grey
                Box(Modifier.fillMaxWidth().then(words)) {
                    WelcomeGarden(beat, { 0f }, Modifier.matchParentSize())
                    Row(Modifier.align(Alignment.BottomCenter).padding(top = 32.dp).drawBehind {
                        val center = Offset(size.width * .4f, size.height * .62f)
                        val radius = size.width * .66f
                        drawCircle(Brush.radialGradient(listOf(glow, glow.copy(alpha = 0f)), center, radius), radius, center)
                    }, verticalAlignment = Alignment.Bottom) {
                        Spacer(Modifier.width(212.dp).aspectRatio(NAGI_RATIO / NAGI_PEEK).onGloballyPositioned {
                            val seen = it.boundsInWindow()
                            onMascotSpot(Rect(seen.left, seen.top, seen.right, seen.top + seen.height / NAGI_PEEK))
                        })
                        Ritsu(Modifier.padding(start = 6.dp).width(58.dp), face = beat.ritsuFace, look = beat.ritsuLook,
                            interactive = true, onTap = { beat.asks.trySend(Unit) }, tapLabel = "Minta Ritsu menyiram tunas")
                        WaterSprout(beat, Modifier.padding(start = 2.dp).size(30.dp, 56.dp))
                    }
                }
            },
            panel = {
                // Settled on frame 0 behind the lifting AppLaunchLoading curtain, so the scene reveals with zero blink.
                Column(Modifier.fillMaxWidth().background(meadowForeground(p)).clip(SheetShape).background(p.raised).navigationBarsPadding()
                    .padding(horizontal = 24.dp).padding(top = 24.dp, bottom = 12.dp)) {
                    Column(Modifier.widthIn(max = 440.dp).fillMaxWidth().align(Alignment.CenterHorizontally).then(words)) {
                        if (!configured) Banner("Akun belum tersedia di versi ini. Anda tetap bisa mencoba tanpa akun.", Modifier.padding(bottom = 12.dp))
                        state.message?.let { Banner(it, Modifier.padding(bottom = 12.dp), state.messageIsError) }
                        if (google != null) {
                            BrandButton(if (state.busy) "Membuka Google…" else "Lanjut dengan Google", R.drawable.ic_google_g, google,
                                Modifier.fillMaxWidth(), enabled = configured && !state.busy, busy = state.busy)
                            TintedButton("Masuk dengan email", { model.authStep(AuthStep.SignIn) },
                                Modifier.padding(top = 10.dp).fillMaxWidth(), enabled = !state.busy)
                        } else {
                            PrimaryButton("Masuk dengan email", { model.authStep(AuthStep.SignIn) }, Modifier.fillMaxWidth(), enabled = !state.busy)
                            TintedButton("Buat akun", { model.authStep(AuthStep.SignUp) }, Modifier.padding(top = 10.dp).fillMaxWidth(),
                                enabled = !state.busy)
                        }
                        PlainButton("Coba tanpa akun", model::demo, Modifier.padding(top = 6.dp).align(Alignment.CenterHorizontally),
                            enabled = !state.busy)
                    }
                }
            },
        )
    }
}

@Composable private fun WelcomeStack(
    minHeight: Dp,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit,
    garden: @Composable () -> Unit,
    panel: @Composable () -> Unit,
) {
    Layout(content = { header(); garden(); panel() }, modifier = modifier) { measurables, constraints ->
        val w = constraints.maxWidth
        val loose = Constraints(minWidth = w, maxWidth = w, minHeight = 0, maxHeight = Constraints.Infinity)
        val headerP = measurables[0].measure(loose)
        val panelP = measurables[2].measure(loose)
        val minGardenH = (minHeight.roundToPx() - headerP.height - panelP.height).coerceAtLeast(0)
        val gardenP = measurables[1].measure(
            Constraints(minWidth = w, maxWidth = w, minHeight = minGardenH, maxHeight = Constraints.Infinity),
        )
        layout(w, headerP.height + gardenP.height + panelP.height) {
            headerP.placeRelative(0, 0)
            gardenP.placeRelative(0, headerP.height)
            panelP.placeRelative(0, headerP.height + gardenP.height)
        }
    }
}

@Composable private fun AuthForm(state: AppState, model: AgroViewModel, google: (() -> Unit)?) {
    val p = palette
    val signUp = state.auth == AuthStep.SignUp
    val focus = LocalFocusManager.current
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable(state.authEmail) { mutableStateOf(state.authEmail) }
    // Passwords stay in memory only: never in saved state, logs or preferences.
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var nameFocused by remember { mutableStateOf(false) }
    var emailFocused by remember { mutableStateOf(false) }
    var passwordFocused by remember { mutableStateOf(false) }
    var confirmFocused by remember { mutableStateOf(false) }
    val configured = model.config.valid
    val turnstileKey = BuildConfig.TURNSTILE_SITE_KEY.trim()
    var captchaToken by remember { mutableStateOf<String?>(null) }
    var captchaReset by remember { mutableIntStateOf(0) }
    val captchaReady = turnstileKey.isEmpty() || !captchaToken.isNullOrBlank()
    val ready = configured && !state.busy && captchaReady && EMAIL.matches(email.trim()) &&
        if (signUp) name.isNotBlank() && password.length >= 10 && confirm == password else password.isNotEmpty()
    var peeking by remember { mutableStateOf(false) }
    val field = when {
        passwordFocused -> SignupField.Password; confirmFocused -> SignupField.Confirm
        nameFocused -> SignupField.Name; emailFocused -> SignupField.Email
        else -> SignupField.None
    }
    // A mismatch counts once the confirmation is as long as the password, so Nagi does not frown at every letter typed.
    val (face, line) = signupGuide(field, peeking, error = state.messageIsError && state.message != null,
        short = signUp && password.isNotEmpty() && password.length < 10,
        mismatch = signUp && confirm.length >= password.length && confirm.isNotEmpty() && confirm != password, ready = ready)
    LocalMascotCue.current?.let { cue ->
        SideEffect {
            cue.face = face
            cue.look = when { emailFocused -> min(1f, email.length / 32f) * 2f - 1f; nameFocused -> min(1f, name.length / 20f) * 2f - 1f; else -> null }
        }
        DisposableEffect(cue) { onDispose { cue.face = null; cue.look = null } }
    }
    val haptics = rememberHaptics()
    val submit = {
        if (!ready && !state.busy && configured && captchaReady) haptics.reject()
        if (ready) {
            focus.clearFocus()
            val token = captchaToken
            if (signUp) model.signup(name, email, password, token) else model.login(email, password, token)
            password = ""
            confirm = ""
            if (turnstileKey.isNotEmpty()) {
                captchaToken = null
                captchaReset++
            }
        }
    }
    Column(Modifier.fillMaxSize().background(p.canvas)) {
        NavBar("", 0f, titleAlpha = 0f, back = "Awal", onBack = { if (!state.busy) model.authStep(AuthStep.Welcome, email) })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 480.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                // On Daftar the heading becomes Nagi speaking from the sheet's edge above it: his note changes with the field
                // being filled. The words cross-fade; the bubble's height eases with them.
                AnimatedContent(signUp, transitionSpec = { (fadeIn(tween(220, 60)) togetherWith fadeOut(tween(140))).using(SizeTransform(clip = false)) },
                    label = "Kepala formulir") { speaking ->
                    if (speaking) SpeechBubble(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                        Text("Buat akun Tane", Modifier.semantics { heading() }, style = T.title1.balanced(), color = p.ink)
                        AnimatedContent(line, transitionSpec = { fadeIn(tween(200, 40)) togetherWith fadeOut(tween(120)) }, label = "Kata Nagi") { said ->
                            // One polite live region on the sheet: TalkBack reads Nagi's note when it changes.
                            Text(said, Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = T.subhead, color = p.secondary)
                        }
                    } else Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, bottom = 4.dp)) {
                        Text("Masuk ke Tane", Modifier.semantics { heading() }, style = T.title1.balanced(), color = p.ink)
                        Text("Satu akun untuk pot, data sensor, dan Sinar Anda.", Modifier.padding(top = 6.dp),
                            style = T.subhead, color = p.secondary)
                    }
                }
                Segmented(listOf("Masuk", "Daftar"), if (signUp) 1 else 0, { model.authStep(if (it == 1) AuthStep.SignUp else AuthStep.SignIn, email) },
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 14.dp))
                Group {
                    Reveal(signUp) {
                        FieldRow("Nama", name, { if (it.length <= 40) name = it }, placeholder = "Nama panggilan", type = ContentType.PersonFullName,
                            capitalize = true, onFocus = { nameFocused = it }, enabled = !state.busy)
                    }
                    FieldRow("Email", email, { if (it.length <= 320) email = it }, placeholder = "nama@email.com", keyboard = KeyboardType.Email,
                        type = ContentType.Username + ContentType.EmailAddress, onFocus = { emailFocused = it }, enabled = !state.busy)
                    FieldRow("Kata sandi", password, { password = it.take(256) }, placeholder = if (signUp) "Minimal 10 karakter" else "Wajib diisi",
                        secure = true, type = if (signUp) ContentType.NewPassword else ContentType.Password, ime = if (signUp) ImeAction.Next else ImeAction.Done,
                        onIme = if (signUp) null else submit, onFocus = { passwordFocused = it }, onShown = { peeking = it }, enabled = !state.busy)
                    Reveal(signUp) {
                        FieldRow("Konfirmasi", confirm, { confirm = it.take(256) }, placeholder = "Ketik ulang sandi", secure = true,
                            type = ContentType.NewPassword, ime = ImeAction.Done, onIme = submit, onFocus = { confirmFocused = it }, onShown = { peeking = it },
                            enabled = !state.busy)
                    }
                }
                Reveal(signUp) { PasswordHint(password, confirm) }
                if (!configured) Banner("Layanan akun belum tersedia pada versi aplikasi ini. Anda tetap bisa mencoba mode latihan.",
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp))
                Message(state)
                if (turnstileKey.isNotEmpty()) {
                    TurnstileChallenge(turnstileKey, if (signUp) "signup" else "signin", captchaReset, { captchaToken = it },
                        Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
                }
                // Loading in place: the words change, the button keeps its size, no spinner.
                PrimaryButton(when { signUp && state.busy -> "Membuat akun…"; signUp -> "Buat akun"; state.busy -> "Masuk…"; else -> "Masuk" }, submit,
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp).fillMaxWidth(), enabled = ready || state.busy, busy = state.busy,
                    indicator = false)
                Reveal(!signUp) {
                    PlainButton("Lupa kata sandi?", { model.authStep(AuthStep.ResetEmail, email) }, Modifier.padding(top = 4.dp), enabled = !state.busy)
                }
                if (google != null) {
                    OrDivider()
                    BrandButton("Lanjut dengan Google", R.drawable.ic_google_g, google, Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                        enabled = configured && !state.busy)
                }
                PlainButton("Coba tanpa akun", model::demo, Modifier.padding(top = 8.dp), enabled = !state.busy)
                Text("Akun yang sama dengan website Tane.", Modifier.padding(horizontal = 32.dp), style = T.footnote.balanced(), color = p.secondary,
                    textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable private fun SignupCode(state: AppState, model: AgroViewModel) {
    var code by remember { mutableStateOf("") }
    val turnstileKey = BuildConfig.TURNSTILE_SITE_KEY.trim()
    var captchaToken by remember { mutableStateOf<String?>(null) }
    var captchaReset by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.message, state.messageIsError) { if (state.messageIsError) code = "" }
    // Nagi reads along as the digits come in, frets at a refused code, and is glad when all six are there.
    LocalMascotCue.current?.let { cue ->
        val face = when {
            state.messageIsError && state.message != null -> Face.Worried
            state.busy -> Face.Focus
            code.length == 6 -> Face.Happy
            code.isNotEmpty() -> Face.Focus
            else -> Face.Neutral
        }
        SideEffect { cue.face = face; cue.look = if (code.isEmpty()) null else code.length / 6f * 2f - 1f }
        DisposableEffect(cue) { onDispose { cue.face = null; cue.look = null } }
    }
    StepPage("Daftar", model::back, PhosphorPaths.EnvelopeSimple, "Cek email Anda", sentTo("Aku kirim kode 6 angka ke ", state.authEmail, "."), state.busy,
        spoken = true) {
        CodeBoxes(code, { code = it; if (it.length == 6 && !state.busy) model.verifySignup(it) }, enabled = !state.busy)
        Message(state)
        PrimaryButton(if (state.busy) "Memeriksa…" else "Verifikasi", { model.verifySignup(code) }, Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp).fillMaxWidth(),
            enabled = code.length == 6 || state.busy, busy = state.busy)
        if (turnstileKey.isNotEmpty()) {
            TurnstileChallenge(turnstileKey, "signup", captchaReset, { captchaToken = it }, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
        }
        Resend(!state.busy && (turnstileKey.isEmpty() || !captchaToken.isNullOrBlank())) {
            val token = captchaToken
            model.resendSignup(token)
            if (turnstileKey.isNotEmpty()) { captchaToken = null; captchaReset++ }
        }
        Text("Tidak ada? Periksa folder Spam atau Promosi.", Modifier.padding(horizontal = 32.dp), style = T.footnote.balanced(), color = palette.secondary,
            textAlign = TextAlign.Center)
    }
}

@Composable private fun ResetEmail(state: AppState, model: AgroViewModel) {
    var email by rememberSaveable(state.authEmail) { mutableStateOf(state.authEmail) }
    val turnstileKey = BuildConfig.TURNSTILE_SITE_KEY.trim()
    var captchaToken by remember { mutableStateOf<String?>(null) }
    var captchaReset by remember { mutableIntStateOf(0) }
    var invalidEmail by remember { mutableStateOf(false) }
    val validEmail = EMAIL.matches(email.trim())
    val ok = model.config.valid && !state.busy && (turnstileKey.isEmpty() || !captchaToken.isNullOrBlank()) && validEmail
    val haptics = rememberHaptics()
    val send = {
        invalidEmail = !validEmail
        if (invalidEmail) haptics.reject()
        if (ok) {
            val token = captchaToken
            model.requestReset(email, token)
            if (turnstileKey.isNotEmpty()) { captchaToken = null; captchaReset++ }
        }
    }
    StepPage("Masuk", model::back, PhosphorPaths.Key, "Atur ulang kata sandi", AnnotatedString("Kami kirim kode 6 angka ke email akun Anda."), state.busy) {
        Group {
            FieldRow("Email", email, { if (it.length <= 320) { email = it; invalidEmail = false } }, placeholder = "nama@email.com", keyboard = KeyboardType.Email,
                type = ContentType.Username + ContentType.EmailAddress, ime = ImeAction.Send, onIme = send, enabled = !state.busy,
                onFocus = { if (!it && email.isNotBlank()) invalidEmail = !validEmail },
                error = if (invalidEmail) "Periksa kembali alamat email." else null)
        }
        Message(state)
        if (turnstileKey.isNotEmpty()) {
            TurnstileChallenge(turnstileKey, "reset", captchaReset, { captchaToken = it }, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
        }
        PrimaryButton(if (state.busy) "Mengirim…" else "Kirim kode", send,
            Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp).fillMaxWidth(), enabled = ok || state.busy, busy = state.busy)
        if (state.resetCodeRequested) {
            PlainButton("Saya sudah punya kode", { model.authStep(AuthStep.ResetCode) }, enabled = !state.busy)
        }
        WebsiteResetFallback(!state.busy)
    }
}

@Composable private fun ResetCode(state: AppState, model: AgroViewModel) {
    val focus = LocalFocusManager.current
    // Kept after an error: once the code is accepted, a retry only rewrites the password (see AgroViewModel.finishReset).
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val turnstileKey = BuildConfig.TURNSTILE_SITE_KEY.trim()
    var captchaToken by remember { mutableStateOf<String?>(null) }
    var captchaReset by remember { mutableIntStateOf(0) }
    val ready = !state.busy && code.length == 6 && password.length >= 10 && confirm == password
    val haptics = rememberHaptics()
    val save = {
        if (!ready && !state.busy) haptics.reject()
        if (ready) {
            focus.clearFocus()
            model.finishReset(code, password)
            password = ""
            confirm = ""
        }
    }
    StepPage("Email", model::back, PhosphorPaths.LockSimple, "Buat kata sandi baru",
        sentTo("Masukkan kode yang dikirim ke ", state.authEmail, ", lalu kata sandi baru."), state.busy) {
        CodeBoxes(code, { code = it; if (it.length == 6) focus.moveFocus(FocusDirection.Down) }, enabled = !state.busy)
        Group(Modifier.padding(top = 20.dp)) {
            FieldRow("Sandi baru", password, { password = it.take(256) }, placeholder = "Minimal 10 karakter", secure = true,
                type = ContentType.NewPassword, enabled = !state.busy)
            FieldRow("Konfirmasi", confirm, { confirm = it.take(256) }, placeholder = "Ketik ulang sandi", secure = true,
                type = ContentType.NewPassword, ime = ImeAction.Done, onIme = save, enabled = !state.busy)
        }
        PasswordHint(password, confirm)
        Message(state)
        PrimaryButton(if (state.busy) "Menyimpan…" else "Simpan kata sandi", save, Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp).fillMaxWidth(),
            enabled = ready || state.busy, busy = state.busy)
        if (turnstileKey.isNotEmpty()) {
            TurnstileChallenge(turnstileKey, "reset", captchaReset, { captchaToken = it }, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
        }
        Resend(!state.busy && (turnstileKey.isEmpty() || !captchaToken.isNullOrBlank())) {
            val token = captchaToken
            model.requestReset(state.authEmail, token)
            if (turnstileKey.isNotEmpty()) { captchaToken = null; captchaReset++ }
        }
        WebsiteResetFallback(!state.busy)
    }
}

/** The authenticator step after a password or Google sign-in, with the web's recovery-code way out (APP-01). */
@Composable internal fun MfaPage(state: AppState, model: AgroViewModel) {
    var spare by rememberSaveable { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var recovery by remember { mutableStateOf("") }
    LaunchedEffect(state.message, state.messageIsError) { if (state.messageIsError) code = "" }
    val ready = !state.busy && if (spare) SPARE_CODE.matches(recovery) else code.length == 6
    val haptics = rememberHaptics()
    val submit = {
        if (!ready && !state.busy) haptics.reject()
        if (ready) { if (spare) model.recoverMfa(recovery) else model.verify(code) }
    }
    StepPage("Masuk", model::back, PhosphorPaths.ShieldCheck, "Verifikasi dua langkah", null, state.busy) {
        // Both ways cross-fade together, so the page never passes through an empty frame.
        AnimatedContent(spare, transitionSpec = { (fadeIn(tween(220)) togetherWith fadeOut(tween(220))).using(SizeTransform(clip = false)) },
            label = "Cara verifikasi") { useSpare ->
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (useSpare) "Masukkan salah satu kode pemulihan. Kode hanya berlaku sekali." else "Masukkan kode 6 angka dari aplikasi autentikator Anda.",
                    Modifier.padding(start = 32.dp, end = 32.dp, bottom = 24.dp), style = T.subhead.balanced(), color = palette.secondary, textAlign = TextAlign.Center)
                if (useSpare) Group {
                    FieldRow("Kode", recovery, { recovery = it.uppercase().filter { c -> c.isLetterOrDigit() || c == '-' }.take(14) },
                        placeholder = "XXXX-XXXX-XXXX", keyboard = KeyboardType.Ascii, capitalize = true, ime = ImeAction.Done, onIme = submit, enabled = !state.busy)
                } else CodeBoxes(code, { code = it; if (it.length == 6 && !state.busy) model.verify(it) }, label = "Kode autentikator", enabled = !state.busy)
            }
        }
        Message(state)
        PrimaryButton(if (state.busy) "Memeriksa…" else "Verifikasi", submit, Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp).fillMaxWidth(),
            enabled = ready || state.busy, busy = state.busy)
        PlainButton(if (spare) "Pakai kode autentikator" else "Autentikator hilang? Pakai kode pemulihan", { haptics.tick(); spare = !spare }, Modifier.padding(top = 4.dp),
            enabled = !state.busy)
    }
}

// ---------------------------------------------------------------- Parts

/** A pushed step: back to [back], a symbol in a soft circle, a Fraunces title and a line of explanation. */
@Composable private fun StepPage(back: String, onBack: () -> Unit, glyph: String, title: String, text: AnnotatedString?, busy: Boolean,
                                 spoken: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val p = palette
    Column(Modifier.fillMaxSize().background(p.canvas)) {
        // The way back stays visible while a request runs; it just waits (no button that blinks away and back).
        NavBar("", 0f, titleAlpha = 0f, back = back, onBack = { if (!busy) onBack() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 480.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                // On the sign-in sheet Nagi already stands at the top; a symbol under him would say the same thing twice.
                val onSheet = LocalMascotCue.current != null
                if (!onSheet) Box(Modifier.padding(top = 8.dp).size(64.dp).clip(CircleShape).background(p.soft),
                    contentAlignment = Alignment.Center) {
                    Icon(icon(glyph), null, Modifier.size(30.dp), tint = p.onSoft)
                }
                // A spoken step is Nagi talking from the sheet's edge, in his speech bubble.
                if (spoken && onSheet) SpeechBubble(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp).fillMaxWidth()) {
                    Text(title, Modifier.semantics { heading() }, style = T.title1.balanced(), color = p.ink)
                    if (text != null) Text(text, Modifier.padding(top = 6.dp), style = T.subhead, color = p.secondary)
                } else {
                    Text(title, Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp).semantics { heading() }, style = T.title1.balanced(), color = p.ink,
                        textAlign = TextAlign.Center)
                    if (text != null) Text(text, Modifier.padding(start = 32.dp, end = 32.dp, top = 8.dp, bottom = 24.dp), style = T.subhead.balanced(),
                        color = p.secondary, textAlign = TextAlign.Center)
                    else Spacer(Modifier.height(8.dp))
                }
                content()
            }
        }
    }
}

/** Balanced lines for centered text, so a paragraph never ends on one stray word. */
private fun TextStyle.balanced() = copy(lineBreak = LineBreak.Heading)

private fun sentTo(before: String, email: String, after: String) =
    buildAnnotatedString { append(before); withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(email) }; append(after) }

/** Grows or folds part of the form in place on a critically damped spring, without a blank frame. */
@Composable private fun Reveal(visible: Boolean, content: @Composable () -> Unit) =
    AnimatedVisibility(visible, enter = expandVertically(Springs.smooth()) + fadeIn(tween(220)),
        exit = shrinkVertically(Springs.smooth()) + fadeOut(tween(160))) { content() }

/** The current message, folded in and out; the text stays while it folds away. */
@Composable private fun Message(state: AppState) {
    val last = remember { arrayOfNulls<Pair<String, Boolean>>(1) }
    state.message?.let { last[0] = it to state.messageIsError }
    Reveal(state.message != null) {
        last[0]?.let { (text, error) -> Banner(text, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp), error) }
    }
}

@Composable private fun OrDivider() {
    val p = palette
    Row(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(1.dp).background(p.separator))
        Text("atau", Modifier.padding(horizontal = 12.dp), style = T.footnote, color = p.secondary)
        Box(Modifier.weight(1f).height(1.dp).background(p.separator))
    }
}

/**
 * A row of an iOS form: the label and the field are one text field (the label sits in its decoration), so TalkBack
 * reads them together and a tap anywhere on the row types there. Labels move above the field for large text.
 */
@Composable internal fun FieldRow(label: String, value: String, onValue: (String) -> Unit, placeholder: String = "", secure: Boolean = false,
                                 keyboard: KeyboardType = KeyboardType.Text, ime: ImeAction = ImeAction.Next, onIme: (() -> Unit)? = null,
                                 type: ContentType? = null, capitalize: Boolean = false, enabled: Boolean = true, singleLine: Boolean = true, onFocus: (Boolean) -> Unit = {},
                                 onShown: (Boolean) -> Unit = {}, error: String? = null) {
    val p = palette
    val focus = LocalFocusManager.current
    var shown by remember { mutableStateOf(false) }
    val stacked = LocalDensity.current.fontScale > 1.15f
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(value, onValue, Modifier.weight(1f).onFocusChanged { onFocus(it.isFocused) }.semantics { if (type != null) contentType = type },
                enabled = enabled, singleLine = singleLine, textStyle = T.body.copy(color = if (enabled) p.ink else p.secondary), cursorBrush = SolidColor(p.tint),
                visualTransformation = if (secure && !shown) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(capitalization = if (capitalize) KeyboardCapitalization.Characters.takeIf { keyboard == KeyboardType.Ascii }
                    ?: KeyboardCapitalization.Words else KeyboardCapitalization.None, autoCorrectEnabled = false,
                    keyboardType = if (secure) KeyboardType.Password else keyboard, imeAction = ime),
                keyboardActions = KeyboardActions(onAny = { if (onIme != null) onIme() else focus.moveFocus(FocusDirection.Down) }),
                decorationBox = { inner ->
                    val field = @Composable {
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (value.isEmpty()) Text(placeholder, style = T.body, color = p.tertiary, maxLines = 2)
                            inner()
                        }
                    }
                    val edge = Modifier.fillMaxWidth().padding(start = 16.dp, end = if (secure || enabled) 0.dp else 16.dp)
                    if (stacked) Column(edge.padding(vertical = 10.dp)) {
                        Text(label, style = T.subhead, color = p.secondary)
                        Box(Modifier.padding(top = 4.dp)) { field() }
                    } else Row(edge.padding(vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.width(108.dp), style = T.body, color = p.ink)
                        Box(Modifier.weight(1f)) { field() }
                    }
                })
            if (secure) Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { shown = !shown; onShown(shown) }
                .semantics { contentDescription = if (shown) "Sembunyikan kata sandi" else "Tampilkan kata sandi" }, contentAlignment = Alignment.Center) {
                Icon(icon(if (shown) PhosphorPaths.EyeSlash else PhosphorPaths.Eye), null, Modifier.size(20.dp), tint = p.secondary)
            } else if (enabled) ClearDroplet(value.isNotEmpty()) { onValue("") }
        }
        FieldError(error)
    }
}

@Composable private fun FieldError(error: String?) {
    val still = LocalReducedMotion.current
    val context = LocalContext.current
    val p = palette
    var message by remember { mutableStateOf<String?>(null) }
    val show = remember { Animatable(0f) }
    LaunchedEffect(error) {
        if (!error.isNullOrBlank()) {
            message = error
            UiSounds.play(context, UiSounds.Cue.Open)
            show.animateTo(1f, if (still) Motion.fade(Motion.REDUCED_FADE) else tween(220, easing = Motion.EaseOut))
            delay(2000)
        }
        if (message != null) {
            show.animateTo(0f, Motion.fade(150))
            message = null
        }
    }
    message?.let {
        Text(it, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            .graphicsLayer {
                alpha = show.value
                translationY = if (still || show.targetValue == 0f) 0f else (1f - show.value) * 8.dp.toPx()
            }.background(p.warn.copy(alpha = .1f), RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 6.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }, style = T.footnote, color = p.warn)
    }
}

/**
 * Six boxes over one hidden field. The box waiting for the next digit has a steady tinted edge instead of a blinking
 * caret; the keyboard opens on arrival, and Android's one-time-code autofill can fill it.
 */
@Composable private fun CodeBoxes(value: String, onValue: (String) -> Unit, label: String = "Kode verifikasi", enabled: Boolean = true) {
    val p = palette
    val requester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val scale = LocalDensity.current.fontScale
    LaunchedEffect(Unit) { runCatching { requester.requestFocus() } }
    BasicTextField(value, { next -> onValue(next.filter(Char::isDigit).take(6)) },
        Modifier.padding(horizontal = 16.dp).widthIn(max = 360.dp).fillMaxWidth().focusRequester(requester).onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = label; contentType = ContentType.SmsOtpCode },
        enabled = enabled, singleLine = true, textStyle = TextStyle(color = Color.Transparent), cursorBrush = SolidColor(Color.Transparent),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        decorationBox = { inner ->
            Box {
                Box(Modifier.size(1.dp)) { inner() }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(6) { i ->
                        val waiting = focused && i == min(value.length, 5)
                        val edge by animateColorAsState(if (waiting) p.tint else Color.Transparent, Springs.smooth(), label = "Kotak kode")
                        Box(Modifier.weight(1f).heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).background(p.cell)
                            .border(1.5.dp, edge, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                            // Digits grow with the system size only to 1.3x so six still fit a 320 dp screen.
                            Text(value.getOrNull(i)?.toString().orEmpty(), style = T.title2.copy(fontSize = (22 * min(scale, 1.3f) / scale).sp), color = p.ink)
                        }
                    }
                }
            }
        })
}

/** Red boxes fill as the password grows and all turn green at ten characters, as on the web; then the match is checked. */
@Composable private fun PasswordHint(password: String, confirm: String) {
    val p = palette
    val long = password.length >= 10
    val mismatch = confirm.isNotEmpty() && confirm != password
    Column(Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(10) { i ->
                val color by animateColorAsState(when { i >= password.length -> p.fill; long -> p.tint; else -> p.warn }, Springs.smooth(), label = "Kotak sandi")
                Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(color))
            }
        }
        Text(when {
            password.isEmpty() -> "Minimal 10 karakter."
            !long -> "Tambah ${10 - password.length} karakter lagi."
            mismatch -> "Konfirmasi kata sandi belum sama."
            confirm.isEmpty() -> "Panjang kata sandi sudah cukup."
            else -> "Kata sandi siap."
        }, Modifier.padding(top = 6.dp), style = T.footnote, color = if ((password.isNotEmpty() && !long) || mismatch) p.warn else p.secondary)
    }
}

/** Resend after a 60 s wait (GoTrue's own email interval), counted in steps of the coroutine clock, not wall time. */
@Composable private fun Resend(enabled: Boolean, onResend: () -> Unit) {
    var left by rememberSaveable { mutableIntStateOf(60) }
    LaunchedEffect(left) { if (left > 0) { delay(1_000); left-- } }
    PlainButton(if (left > 0) "Kirim ulang dalam $left detik" else "Kirim ulang kode", { onResend(); left = 60 }, Modifier.padding(top = 4.dp),
        enabled = enabled && left == 0)
}

/** Fallback when the live cloud email template still sends only a confirmation link without a 6-digit token. */
@Composable private fun WebsiteResetFallback(enabled: Boolean) {
    val uri = LocalUriHandler.current
    PlainButton("Atur ulang lewat website", { uri.openUri(WEB + "#masuk") }, Modifier.padding(top = 2.dp), enabled = enabled)
}

@Composable
internal fun ReverifyButton(label: String, mfa: Boolean, busy: Boolean, password: String, code: String, verify: (String?) -> Unit) {
    val siteKey = BuildConfig.TURNSTILE_SITE_KEY.trim()
    val needsCaptcha = !mfa && siteKey.isNotEmpty()
    var token by remember(mfa) { mutableStateOf<String?>(null) }
    var reset by remember { mutableIntStateOf(0) }
    if (needsCaptcha) TurnstileChallenge(siteKey, "signin", reset, { token = it }, Modifier.padding(horizontal = 16.dp))
    PrimaryButton(if (busy) "Memeriksa…" else label, {
        verify(if (needsCaptcha) token else null)
        if (needsCaptcha) { token = null; reset++ }
    }, Modifier.padding(16.dp).fillMaxWidth(),
        enabled = !busy && (if (mfa) code.length == 6 else password.isNotEmpty()) && (!needsCaptcha || token != null),
        busy = busy)
}

/** Keep the target in place so clearing the field never moves the cursor or the text. */
@Composable internal fun ClearDroplet(visible: Boolean, onClear: () -> Unit) {
    val p = palette
    val context = LocalContext.current
    val still = LocalReducedMotion.current
    val out = remember { Animatable(0f) }
    LaunchedEffect(visible, still) {
        if (visible) {
            UiSounds.play(context, UiSounds.Cue.Open)
            out.animateTo(1f, if (still) Motion.fade(Motion.REDUCED_FADE) else tween(220, easing = Motion.EaseOut))
        } else out.animateTo(0f, Motion.fade(150))
    }
    Box(Modifier.size(48.dp).then(if (visible) Modifier.clip(CircleShape).clickable(role = Role.Button) {
        UiSounds.play(context, UiSounds.Cue.Close); onClear()
    }.semantics { contentDescription = "Hapus teks" } else Modifier), contentAlignment = Alignment.Center) {
        Box(Modifier.size(22.dp).graphicsLayer {
            alpha = out.value
            transformOrigin = TransformOrigin(1f, .5f)
            scaleX = if (still) 1f else .6f + .4f * out.value
            scaleY = scaleX
        }.clip(CircleShape).background(p.secondary), contentAlignment = Alignment.Center) {
            Icon(icon(PhosphorPaths.XBold), null, Modifier.size(11.dp), tint = p.raised)
        }
    }
}
