package com.shayor.meridian.ui.screens

import android.content.Context
import android.view.Surface
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.AndroidEmbeddedExternalSurface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import coil3.compose.AsyncImage
import com.shayor.meridian.data.Catalog
import com.shayor.meridian.data.Story
import com.shayor.meridian.ui.*
import com.shayor.meridian.ui.kit.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs

private val Black = Color(0xFF000000)

/** Covers of the latest videos, side by side. Only pictures: nothing plays until one is opened, so scrolling stays light. */
@Composable
fun VideoRow(stories: List<Story>, modifier: Modifier = Modifier) {
    Column(modifier) {
        Label("Videos", Modifier.padding(start = 20.dp, top = 10.dp, bottom = 12.dp).semantics { heading() }, Type.Section)
        LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), cacheWindow = Near) {
            items(stories, { it.id }, { "video" }) { VideoCard(it) }
        }
    }
}

@Composable
private fun VideoCard(story: Story) {
    val model = LocalModel.current
    val place = rememberPlace()
    Box(
        Modifier.size(156.dp, 252.dp).then(place.modifier).pressable("play") { model.open(story, place.bounds) }
            .semantics { contentDescription = "Video. " + describe(story) }.clip(Shapes.Card).clearAndSetSemantics { },
    ) {
        Picture(story.image, story.topic, Modifier.fillMaxSize(), Cut.Cover)
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val shade = Brush.verticalGradient(0.35f to Color.Transparent, 0.7f to Black.copy(alpha = 0.6f), 1f to Black.copy(alpha = 0.86f))
                onDrawBehind { drawRect(shade) }
            },
        )
        PlayBadge(Modifier.align(Alignment.TopEnd).padding(10.dp))
        Column(Modifier.align(Alignment.BottomStart).padding(12.dp), Arrangement.spacedBy(6.dp)) {
            Label(story.title, style = Type.Label.copy(fontWeight = Type.Head.fontWeight), color = Color.White, lines = 4)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Label(Catalog.find(story.source)?.name.orEmpty(), Modifier.weight(1f, fill = false), Type.Meta, Color(0xE6FFFFFF))
                Ago(story.time, color = Color(0xBFFFFFFF))
            }
        }
    }
}

/**
 * Plays all videos of a page with one player. They are lined up in it, so while one plays the next is already being
 * loaded, and a swipe finds it ready.
 */
@OptIn(UnstableApi::class)
@Stable
private class Cinema(context: Context, private val stories: List<Story>, start: Int, sound: Boolean, thrifty: Boolean) : Player.Listener {
    private val attributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()
    private val source = HlsMediaSource.Factory(DefaultHttpDataSource.Factory())
    /** The phone's own decoder is best, but some have faults. After one, the software that comes with Android takes over. */
    private val renderers = DefaultRenderersFactory(context).setEnableDecoderFallback(true).setMediaCodecSelector { type, secure, tunneling ->
        val found = MediaCodecSelector.DEFAULT.getDecoderInfos(type, secure, tunneling)
        if (faulty) found.sortedByDescending { it.softwareOnly } else found
    }
    val player: ExoPlayer = ExoPlayer.Builder(context, renderers, source)
        // Starts early, and doesn't load much of what may never be watched.
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(8_000, 20_000, 700, 1_500).build())
        .setHandleAudioBecomingNoisy(true).build()

    /** Whose turn it is. */
    var page by mutableIntStateOf(start)
        private set
    /** The page whose moving picture is on the surface, or -1. Until then its cover is shown. */
    var onScreen by mutableIntStateOf(-1)
        private set
    /** Width by height of the picture. */
    var shape by mutableFloatStateOf(9 / 16f)
        private set
    var playing by mutableStateOf(false)
        private set
    var waiting by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    private var ended = false
    private var resume = false

    init {
        player.addListener(this)
        player.pauseAtEndOfMediaItems = true
        // On a counted connection with data saving on, the smallest picture will do.
        if (thrifty) player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setForceLowestBitrate(true).build()
        sound(sound)
        player.setMediaItems(stories.map { MediaItem.fromUri(it.video!!) }, start, 0)
        player.prepare()
    }

    fun sound(on: Boolean) {
        player.volume = if (on) 1f else 0f
        player.setAudioAttributes(attributes, on) // while silent, it leaves the reader's music alone
    }

    fun show(index: Int, play: Boolean) {
        if (index != page || onScreen < 0) {
            if (index != page) {
                onScreen = -1
                player.seekTo(index, 0)
            }
            page = index
        }
        ended = false
        if (failed) retry()
        player.playWhenReady = play
    }

    fun toggle() {
        when {
            failed -> { retry(); player.play() }
            ended -> { ended = false; player.seekTo(page, 0); player.play() }
            player.playWhenReady -> player.pause()
            else -> player.play()
        }
    }

    fun seek(part: Float) {
        val length = player.duration
        if (length > 0) player.seekTo(page, (length * part).toLong())
        ended = false
    }

    private fun retry() {
        failed = false
        player.prepare()
    }

    /** How much has been played, from 0 to 1. */
    fun progress(): Float = player.duration.let { if (it > 0) (player.currentPosition / it.toFloat()).coerceIn(0f, 1f) else 0f }

    fun leave() {
        resume = player.playWhenReady
        player.pause()
    }

    fun comeBack() {
        if (resume) player.play()
        resume = false
    }

    private fun look() {
        playing = player.isPlaying
        waiting = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING
    }

    override fun onEvents(player: Player, events: Player.Events) = look()
    override fun onRenderedFirstFrame() {
        if (player.currentMediaItemIndex == page) onScreen = page
    }

    override fun onVideoSizeChanged(size: VideoSize) {
        if (size.width == 0 || size.height == 0) return
        val now = size.width * size.pixelWidthHeightRatio / size.height
        if (abs(now - shape) > 0.02f) shape = now // the sharper version of the same video differs by a hair, and needs no new layout
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) ended = true
    }

    override fun onPlaybackStateChanged(state: Int) {
        if (state == Player.STATE_ENDED) {
            ended = true
            player.pause()
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        if (!faulty && error.errorCode in 4000..4999) { // decoding, as opposed to loading
            faulty = true
            player.prepare()
        } else failed = true
    }

    fun close() {
        player.removeListener(this)
        player.release()
    }

    private companion object {
        /** Known for as long as the app runs, so the fault is met only once. */
        var faulty = false
    }
}

/** Newsroom videos on the whole screen, one above the other. The page opens with a still cover; the player joins once it has come to rest. */
@Composable
fun VideoScreen(stories: List<Story>, start: Int, entry: Entry) {
    val model = LocalModel.current
    val context = LocalContext.current
    val saver = LocalSaver.current
    val pager = rememberPagerState(start) { stories.size }
    val free = remember { model.mayLoadPictures(saver) }
    var cinema by remember { mutableStateOf<Cinema?>(null) }

    LaunchedEffect(entry.settled) { if (entry.settled && cinema == null) cinema = Cinema(context, stories, pager.settledPage, model.sound, !free) }
    DisposableEffect(Unit) { onDispose { cinema?.close() } }
    LaunchedEffect(entry.closing) { if (entry.closing) cinema?.leave() }
    LaunchedEffect(cinema) {
        val it = cinema ?: return@LaunchedEffect
        snapshotFlow { pager.settledPage }.distinctUntilChanged().collect { page ->
            it.show(page, free && !entry.closing)
            model.read(stories[page])
        }
    }
    LaunchedEffect(cinema, model.sound) { cinema?.sound(model.sound) }
    LifecycleStartEffect(cinema) {
        cinema?.comeBack()
        onStopOrDispose { cinema?.leave() }
    }
    val view = LocalView.current
    val playing = cinema?.playing == true
    DisposableEffect(playing) {
        view.keepScreenOn = playing
        onDispose { view.keepScreenOn = false }
    }
    // The clock and the battery are white here, whatever the theme.
    DisposableEffect(entry.closing) {
        val bars = (context as? android.app.Activity)?.window?.let { WindowInsetsControllerCompat(it, view) }
        bars?.isAppearanceLightStatusBars = !Tone.dark && entry.closing
        onDispose { bars?.isAppearanceLightStatusBars = !Tone.dark }
    }

    Box(Modifier.fillMaxSize().background(Black)) {
        cinema?.let { Screen(it, pager) }
        VerticalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { stories[it].id }) { page ->
            VideoPage(stories[page], page, cinema) {
                when {
                    cinema?.playing == true && !model.sound -> model.sound = true
                    else -> cinema?.toggle()
                }
            }
        }
        Row(Modifier.padding(start = 14.dp, end = 14.dp, top = statusBar() + 8.dp).fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Round(Line.Back, "Back") { model.navigator.back() }
            Row(
                Modifier.pressable { model.sound = !model.sound }.semantics(mergeDescendants = true) { contentDescription = if (model.sound) "Mute" else "Turn sound on" }.height(46.dp).background(Veil, Shapes.Pill).padding(horizontal = 13.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
            ) {
                Glyph(if (model.sound) Line.Sound else Line.Silent, size = 20.dp) { Color.White }
                AnimatedVisibility(!model.sound) { Label("Tap for sound", Modifier.padding(end = 4.dp).clearAndSetSemantics { }, Type.Label, Color.White) }
            }
        }
    }
}

private val Veil = Color(0x80141416)

@Composable
private fun Round(icon: String, description: String, onClick: () -> Unit) =
    Box(Modifier.size(46.dp).pressable(onClick = onClick).semantics { contentDescription = description }.background(Veil, Shapes.Pill), Alignment.Center) { Glyph(icon, size = 20.dp) { Color.White } }

/** The one surface. It lies under the pages and is moved along with the page it belongs to, instead of being made anew for each. */
@OptIn(UnstableApi::class)
@Composable
private fun Screen(cinema: Cinema, pager: PagerState) {
    Box(Modifier.fillMaxSize().graphicsLayer { translationY = (cinema.page - pager.currentPage - pager.currentPageOffsetFraction) * size.height }, Alignment.Center) {
        AndroidEmbeddedExternalSurface(Modifier.aspectRatio(cinema.shape)) {
            onSurface { surface: Surface, _, _ ->
                cinema.player.setVideoSurface(surface)
                surface.onDestroyed { cinema.player.clearVideoSurface(this) }
            }
        }
    }
}

@Composable
private fun VideoPage(story: Story, page: Int, cinema: Cinema?, onTap: () -> Unit) {
    val model = LocalModel.current
    val edition by model.repository.edition.collectAsStateWithLifecycle()
    val mine = cinema != null && cinema.page == page
    val moving = mine && cinema.onScreen == page
    Box(Modifier.fillMaxSize()) {
        // Goes the moment the first frame is there, which looks the same.
        AsyncImage(rememberPicture(story.image, Cut.Tall), null, Modifier.fillMaxSize().graphicsLayer { alpha = if (moving) 0f else 1f }, contentScale = ContentScale.Fit)
        Box(Modifier.fillMaxSize().pressableFlat(if (mine && cinema.playing) "pause" else "play", onTap))
        if (mine) State(cinema, Modifier.align(Alignment.Center))
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().drawWithCache {
                val shade = Brush.verticalGradient(0f to Color.Transparent, 0.4f to Black.copy(alpha = 0.55f), 1f to Black.copy(alpha = 0.85f))
                onDrawBehind { drawRect(shade) }
            }.padding(top = 70.dp).navigationBarsPadding().padding(bottom = 8.dp),
        ) {
            Row(Modifier.padding(horizontal = 18.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                SourceMark(story.source, size = 26.dp)
                Label(Catalog.find(story.source)?.name.orEmpty(), Modifier.weight(1f, fill = false), Type.Label, Color.White)
                Ago(story.time, color = Color(0xBFFFFFFF))
                if (story.breaking) BreakingTag()
            }
            Label(story.title, Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp), Type.Large, Color.White, lines = 4)
            Row(Modifier.padding(start = 8.dp, end = 14.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                SaveButton(story) { Color.White }
                Box(Modifier.size(44.dp).pressable { model.share(story) }.semantics { contentDescription = "Share" }, Alignment.Center) { Glyph(Line.Share, size = 20.dp) { Color.White } }
                Box(Modifier.size(44.dp).pressable { model.browse(story.url) }.semantics { contentDescription = "Open on Bluesky" }, Alignment.Center) { Glyph(Line.Open, size = 20.dp) { Color.White } }
                Box(Modifier.weight(1f))
                // The same event as a text, if an outlet has one.
                val article = remember(edition) { edition?.cluster(story.id)?.stories?.firstOrNull { it.video == null } }
                if (article != null) Box(Modifier.pressable("read") { model.open(article) }.height(40.dp).background(Color(0x33FFFFFF), Shapes.Pill).padding(horizontal = 16.dp), Alignment.Center) { Label("Read the story", style = Type.Label, color = Color.White) }
            }
            if (mine) Progress(cinema) else Box(Modifier.height(28.dp))
        }
    }
}

/** What stands in the middle: a play button while paused, a turning ring while loading, or a word on what went wrong. */
@Composable
private fun State(cinema: Cinema, modifier: Modifier) {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(cinema.waiting) {
        slow = false
        if (cinema.waiting) {
            delay(350) // a short wait needs no sign
            slow = true
        }
    }
    AnimatedVisibility(cinema.failed, modifier, fadeIn(tween(160)), fadeOut(tween(160))) {
        Label("This video didn’t load. Tap to try again.", Modifier.background(Veil, Shapes.Pill).padding(horizontal = 18.dp, vertical = 13.dp), Type.Label, Color.White)
    }
    AnimatedVisibility(!cinema.failed && (slow || !cinema.playing && !cinema.waiting), modifier, fadeIn(tween(160)), fadeOut(tween(160))) {
        Box(Modifier.size(72.dp).background(Veil, Shapes.Pill), Alignment.Center) {
            if (slow) Turning() else Glyph(Line.Play, Modifier.padding(start = 2.dp), 30.dp) { Color.White }
        }
    }
}

@Composable
private fun Turning() {
    val turn = rememberInfiniteTransition(label = "turn").animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "turn")
    Canvas(Modifier.size(30.dp).graphicsLayer { rotationZ = turn.value }) { drawArc(Color.White, 0f, 260f, false, style = Stroke(2.4f.dp.toPx(), cap = StrokeCap.Round)) }
}

/** A thin line that follows the video and can be dragged. It asks the player only while something moves, and only draws. */
@Composable
private fun Progress(cinema: Cinema) {
    val at = remember(cinema.page) { mutableFloatStateOf(0f) }
    var held by remember { mutableStateOf(false) }
    val grip = remember { Animatable(0f) }
    LaunchedEffect(held) { grip.animateTo(if (held) 1f else 0f, Motion.settle()) }
    LaunchedEffect(cinema, cinema.page, cinema.playing, held) {
        while (cinema.playing && !held) withFrameNanos { at.floatValue = cinema.progress() }
    }
    Canvas(
        Modifier.fillMaxWidth().height(28.dp).padding(horizontal = 18.dp)
            .semantics {
                contentDescription = "Position"
                progressBarRangeInfo = ProgressBarRangeInfo(at.floatValue, 0f..1f)
                setProgress { at.floatValue = it.coerceIn(0f, 1f); cinema.seek(at.floatValue); true }
            }
            .pointerInput(cinema) {
                detectHorizontalDragGestures(
                    onDragStart = { held = true; at.floatValue = (it.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = { cinema.seek(at.floatValue); held = false },
                    onDragCancel = { held = false },
                ) { change, _ ->
                    change.consume()
                    at.floatValue = (change.position.x / size.width).coerceIn(0f, 1f)
                }
            },
    ) {
        val thick = (2.5f + 2.5f * grip.value).dp.toPx()
        drawLine(Color(0x4DFFFFFF), Offset(0f, center.y), Offset(size.width, center.y), thick, StrokeCap.Round)
        val x = size.width * at.floatValue
        drawLine(Color.White, Offset(0f, center.y), Offset(x, center.y), thick, StrokeCap.Round)
        if (grip.value > 0f) drawCircle(Color.White, 7.dp.toPx() * grip.value, Offset(x, center.y))
    }
}
