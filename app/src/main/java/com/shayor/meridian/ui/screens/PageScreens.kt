package com.shayor.meridian.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shayor.meridian.Notice
import com.shayor.meridian.data.*
import com.shayor.meridian.ui.*
import com.shayor.meridian.ui.kit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun pageBottom(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 28.dp

private val BAR = 66.dp

/**
 * A page on the same sky as the rest of the app. The list runs under the bar and dissolves into the sky there, for which only
 * a strip has to be drawn again and never the list.
 */
@Composable
private fun SkyPage(bar: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit, gap: Dp = 12.dp, content: LazyListScope.() -> Unit) {
    val painter = rememberSkyPainter(LocalModel.current.sky)
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Backdrop(painter)
        LazyColumn(
            Modifier.widthIn(max = 640.dp).fillMaxSize().imePadding(), contentPadding = PaddingValues(14.dp, statusBar() + BAR + 8.dp, 14.dp, pageBottom()),
            verticalArrangement = Arrangement.spacedBy(gap), content = content,
        )
        SkyFade(painter, statusBar() + BAR + 14.dp)
        Row(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(top = statusBar()).height(BAR).padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { bar() }
    }
}

/** The way back on the left and the name in the middle. */
@Composable
private fun TitleBar(title: String) {
    val model = LocalModel.current
    IconButton(Line.Back, "Back") { model.navigator.back() }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Label(title, Modifier.weight(1f).semantics { heading() }, Type.Lead, align = TextAlign.Center)
        Spacer(Modifier.size(46.dp)) // as wide as the button, so the name is truly in the middle
    }
}

/** The stories the morning's notification could only name, each with its full headline and a summary. */
@Composable
fun BriefingScreen(ids: List<Long>) {
    val model = LocalModel.current
    val edition by model.repository.edition.collectAsStateWithLifecycle()
    var stories by remember { mutableStateOf<List<Story>?>(null) }
    LaunchedEffect(ids) { stories = ids.mapNotNull { model.repository.story(it) } }
    SkyPage({ TitleBar("Morning briefing") }, gap = 12.dp) {
        val shown = stories
        if (shown == null) items(4) { RowBones() }
        else if (shown.isEmpty()) item("empty") { Empty(Line.Today, "This briefing has passed", "Its stories are no longer on your phone. Today has the latest.") }
        else {
            item("intro") {
                Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                    val minutes = remember(shown) { (shown.sumOf { it.title.length + it.summary.length } / 900).coerceAtLeast(1) }
                    Label(if (shown.size == 1) "The story to know" else "${shown.size} stories to know", style = Type.Hero, align = TextAlign.Center)
                    Label("A $minutes minute read. Tap one for the whole story.", style = Type.Meta, color = Tone.Muted, align = TextAlign.Center, lines = 2)
                }
            }
            itemsIndexed(shown, { _, it -> it.id }) { i, story -> BriefingCard(i + 1, story, edition?.cluster(story.id)?.sources ?: listOf(story.source)) }
        }
    }
}

@Composable
private fun BriefingCard(number: Int, story: Story, sources: List<String>) {
    val model = LocalModel.current
    val place = rememberPlace()
    Column(Modifier.fillMaxWidth().then(place.modifier).pressable("read") { model.open(story, place.bounds) }.card()) {
        if (story.image != null) Picture(story.image, story.topic, Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp).fillMaxWidth().aspectRatio(2f).clip(Shapes.Photo), cut = Cut.Large)
        Row(Modifier.padding(start = 16.dp, end = 18.dp, top = 16.dp), Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(28.dp).background(Tone.Gold, Shapes.Tag), Alignment.Center) { Label("$number", style = Type.Label, color = Color(0xFF0B0B0D)) }
            Column(Modifier.weight(1f), Arrangement.spacedBy(7.dp)) {
                Label(story.title, style = Type.Lead, color = if (model.isRead(story)) Tone.Faint else Tone.Ink, lines = Int.MAX_VALUE)
                if (story.summary.isNotEmpty()) Label(story.summary, color = Tone.Muted, lines = Int.MAX_VALUE)
            }
        }
        Row(Modifier.padding(start = 56.dp, end = 10.dp, top = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Meta(story, sources, Modifier.weight(1f))
            SaveButton(story)
        }
    }
}

@OptIn(FlowPreview::class, ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(initial: String) {
    val model = LocalModel.current
    val prefs by model.prefs.collectAsStateWithLifecycle()
    val edition by model.repository.edition.collectAsStateWithLifecycle()
    val field = rememberTextFieldState(initial)
    var results by remember { mutableStateOf<List<Story>?>(null) }
    LaunchedEffect(Unit) {
        snapshotFlow { field.text.toString().trim() }.debounce { if (it.isEmpty()) 0L else 160L }.collectLatest { query ->
            results = if (query.length < 2) null else withContext(Dispatchers.IO) { model.search(query) }
        }
    }
    val query = field.text.toString().trim()
    val covered = remember(edition) { edition?.clusters?.filter { it.sources.size > 1 }?.sortedByDescending { it.sources.size }?.take(12).orEmpty() }
    SkyPage({
        IconButton(Line.Back, "Back") { model.navigator.back() }
        Field(field, "Search all stories", Modifier.weight(1f), autoFocus = initial.isEmpty()) { if (query.length > 1) model.remember(query) }
    }, gap = 10.dp) {
        val found = results
        if (found == null) {
            if (prefs.searches.isNotEmpty()) item("recent") {
                TitledPanel("Recent", Modifier.padding(bottom = 10.dp)) {
                    FlowRow(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp), Arrangement.spacedBy(8.dp)) { prefs.searches.forEach { word -> Chip(word) { field.setTextAndPlaceCursorAtEnd(word) } } }
                }
            }
            if (covered.isNotEmpty()) item("covered") { Label("Most covered right now", Modifier.padding(start = 6.dp, top = 6.dp, bottom = 2.dp).semantics { heading() }, Type.Section) }
            items(covered, { it.key }, { "row" }) { StoryRow(it) }
        } else {
            item("follow") {
                val following = prefs.keywords.any { it.equals(query, true) }
                val follow = rememberNotificationPermission { model.follow(query); model.remember(query) }
                Row(Modifier.fillMaxWidth().card().padding(14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    IconTile(if (following) Line.Check else Line.Bell)
                    Label(if (following) "You follow “$query”" else "Get alerts about “$query”", Modifier.weight(1f), Type.Label, lines = 2)
                    if (!following) Button("Follow", onClick = follow)
                }
            }
            if (found.isEmpty()) item("none") { Empty(Line.Search, "No stories found", "Search looks through everything your sources published in the last days.") }
            else item("count") { Label(if (found.size == 1) "1 story" else "${found.size} stories", Modifier.padding(start = 6.dp, top = 4.dp), Type.Meta, Tone.Muted) }
            items(found, { it.id }, { "row" }) { StoryRow(it) }
        }
    }
}

@Composable
fun OutletScreen(id: String) {
    val model = LocalModel.current
    val prefs by model.prefs.collectAsStateWithLifecycle()
    val edition by model.repository.edition.collectAsStateWithLifecycle()
    val source = Catalog.find(id)
    val stories = remember(edition) { edition?.stories?.filter { it.source == id }.orEmpty() }
    SkyPage({ TitleBar("Source") }, gap = 10.dp) {
        if (source != null) item("source") { OutletHead(source, stories, prefs) }
        if (stories.isEmpty()) item("empty") { Empty(Line.Paper, "No stories right now", "Switch this source on, or refresh to load its latest.") }
        items(stories, { it.id }, { "row" }) { StoryRow(it) }
    }
}

/** The outlet inside a clock of its last 24 hours: the stronger an hour is drawn, the more it published then. */
@Composable
private fun OutletHead(source: Source, stories: List<Story>, prefs: Prefs) {
    val model = LocalModel.current
    val now = Clock.now
    val hours = remember(stories, now / HOUR) { IntArray(24).also { all -> stories.forEach { s -> ((now - s.time) / HOUR).toInt().let { if (it in 0..23) all[23 - it]++ } } } }
    val most = remember(hours) { hours.max().coerceAtLeast(1) }
    val turn = remember { Animatable(0f) }
    LaunchedEffect(Unit) { turn.animateTo(1f, tween(1100, 160, Motion.Out)) }
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(148.dp), Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val line = Stroke(5.dp.toPx(), cap = StrokeCap.Round)
                val inset = line.width / 2
                for (i in 0 until 24) {
                    val t = (turn.value * 24 - i).coerceIn(0f, 1f)
                    val color = if (hours[i] == 0) Tone.Track else Tone.Blue
                    drawArc(color, -90f + i * 15f + 4f, 7f, false, Offset(inset, inset), Size(size.width - 2 * inset, size.height - 2 * inset), alpha = if (hours[i] == 0) t else t * (0.35f + 0.65f * hours[i] / most), style = line)
                }
            }
            SourceMark(source.id, size = 78.dp)
        }
        Label(source.name, Modifier.padding(top = 16.dp).semantics { heading() }, Type.Hero, align = TextAlign.Center, lines = 2)
        Label(describe(source), Modifier.padding(top = 4.dp), Type.Meta, Tone.Muted)
        Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 18.dp)) {
            Figure("Stories", "${stories.size}")
            Figure("Last 24 hours", "${hours.sum()}")
            Figure("Latest", stories.maxOfOrNull { it.time }?.let { ago(it, now) } ?: "None")
        }
        val on = prefs.isOn(source)
        Box(Modifier.card()) {
            PanelRow(
                Line.Paper, "In your news", if (on) "Its stories appear everywhere in the app" else "Switched off",
                Modifier.pressable(role = Role.Switch) { model.change { it.copy(switched = it.switched + (source.id to !on)) } }.semantics { toggleableState = ToggleableState(on) }, divider = false,
            ) { Toggle(on) }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Figure(name: String, value: String) = Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) {
    Label(name, style = Type.Meta, color = Tone.Muted)
    Label(value, style = Type.Lead)
}

private fun describe(source: Source) = when {
    source.group == Group.Mine -> source.feeds.first().url.substringAfter("://").substringBefore('/')
    source.feeds.isEmpty() -> "Live wire"
    source.did != null -> "Feeds and live wire"
    else -> "Feeds"
}

@Composable
private fun SourceRow(source: Source, prefs: Prefs) {
    val model = LocalModel.current
    val place = rememberPlace()
    val on = prefs.isOn(source)
    val switch = { model.change { it.copy(switched = it.switched + (source.id to !on)) } }
    Row(
        Modifier.fillMaxWidth().then(place.modifier).pressable("see its stories") { model.navigator.open(Page.Outlet(source.id), place.bounds) }.padding(start = 16.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        SourceMark(source.id, Modifier.graphicsLayer { alpha = if (on) 1f else 0.45f }, 40.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
            Label(source.name, style = Type.Label.copy(fontSize = Type.Body.fontSize), color = if (on) Tone.Ink else Tone.Muted)
            Label(describe(source), style = Type.Meta.copy(fontWeight = Type.Body.fontWeight), color = Tone.Muted)
        }
        if (source.group == Group.Mine) Box(Modifier.size(44.dp).pressable { model.change { p -> p.copy(custom = p.custom.filter { it.id != source.id }) } }.semantics { contentDescription = "Remove ${source.name}" }, Alignment.Center) { Glyph(Line.Close, size = 17.dp) { Tone.Muted } }
        Box(Modifier.heightIn(min = 44.dp).pressable(role = Role.Switch, onClick = switch).semantics { contentDescription = source.name; toggleableState = ToggleableState(on) }.padding(horizontal = 4.dp), Alignment.Center) { Toggle(on) }
    }
}

@Composable
fun SourcesScreen() {
    val model = LocalModel.current
    val prefs by model.prefs.collectAsStateWithLifecycle()
    val address = rememberTextFieldState()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var looking by remember { mutableStateOf(false) }
    val groups = remember(prefs.langs, prefs.custom) { (prefs.custom + Catalog.all.filter { it.lang in prefs.langs }).groupBy { it.group } }
    fun add() {
        if (looking || address.text.isBlank()) return
        looking = true
        focus.clearFocus()
        scope.launch {
            val found = model.repository.discover(address.text.toString())
            looking = false
            if (found == null) model.notice = Notice("No feed found at that address")
            else {
                model.change { p -> if (p.custom.any { it.id == found.id }) p else p.copy(custom = p.custom + found) }
                address.setTextAndPlaceCursorAtEnd("")
                model.notice = Notice("Added ${found.name}")
                model.repository.refresh()
            }
        }
    }
    SkyPage({ TitleBar("Sources") }, gap = 16.dp) {
        item("add") {
            TitledPanel("Add your own") {
                Row(Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Field(address, "Site or feed address", Modifier.weight(1f), Line.Globe, web = true, onDone = ::add)
                    if (address.text.isNotEmpty()) Button(if (looking) "Looking" else "Add", enabled = !looking, onClick = ::add)
                }
                Label("Any site with an RSS or Atom feed works, such as a blog or a local paper.", Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 10.dp), Type.Meta.copy(fontWeight = Type.Body.fontWeight), Tone.Muted, lines = 3)
            }
        }
        Group.entries.forEach { group ->
            val sources = groups[group] ?: return@forEach
            item(group.name, "group") { TitledPanel(group.label, note = "${sources.count { prefs.isOn(it) }} of ${sources.size}") { sources.forEach { SourceRow(it, prefs) } } }
        }
    }
}

@Composable
private fun SwitchRow(icon: String, title: String, note: String?, on: Boolean, divider: Boolean = true, onChange: (Boolean) -> Unit) =
    PanelRow(icon, title, note, Modifier.pressable(role = Role.Switch) { onChange(!on) }.semantics { toggleableState = ToggleableState(on) }, divider) { Toggle(on) }

@Composable
fun SettingsScreen(setTheme: (ThemeMode) -> Unit) {
    val model = LocalModel.current
    val prefs by model.prefs.collectAsStateWithLifecycle()
    val instant = rememberInstantSwitch()
    val breaking = rememberNotificationPermission { model.change { it.copy(breaking = true) } }
    val word = rememberTextFieldState()
    val mute = rememberTextFieldState()
    SkyPage({ TitleBar("Settings") }, gap = 18.dp) {
        item("theme") { Scenes(prefs.theme) { if (it != prefs.theme) setTheme(it) } }
        item("news") {
            TitledPanel("Your news") {
                val place = rememberPlace()
                PanelRow(Line.Topics, "Sources", "${prefs.sources.size} switched on", place.modifier.pressable { model.navigator.open(Page.Sources, place.bounds) }, divider = false) { Glyph(Line.Next, size = 18.dp) { Tone.Faint } }
                PanelRow(Line.Globe, "Languages", below = { Languages(prefs) })
                PanelRow(Line.Words, "Topics", "Shown under Topics, and counted for your briefing", below = { Topics(prefs) })
            }
        }
        item("alerts") {
            TitledPanel("Alerts") {
                SwitchRow(Line.Bell, "Breaking news", "Major events, each announced once", prefs.breaking, divider = false) { if (it) breaking() else model.change { p -> p.copy(breaking = false, instant = false) } }
                SwitchRow(Line.Flash, "Instant alerts", "Stays connected in the background, so alerts arrive in seconds instead of within ${prefs.refresh} minutes", prefs.instant, onChange = instant)
                SwitchRow(Line.Moon, "Quiet at night", "From 10 pm to 7 am alerts arrive without sound", prefs.quiet) { model.change { p -> p.copy(quiet = it) } }
                PanelRow(Line.Today, "Morning briefing", "The top stories in one notification", below = {
                    Choices(listOf(-1, 6, 7, 8, 9), prefs.briefing, { if (it < 0) "Off" else "$it am" }) { hour -> model.change { it.copy(briefing = hour) } }
                })
                val follow = rememberNotificationPermission { word.text.trim().toString().takeIf { it.length > 1 }?.let(model::follow); word.setTextAndPlaceCursorAtEnd("") }
                PanelRow(Line.Search, "Words you follow", "Get told when a story mentions a name, place or team", below = {
                    Words(prefs.keywords, word, "Add a word", Line.Plus, follow) { gone -> model.change { it.copy(keywords = it.keywords - gone) } }
                })
            }
        }
        item("reading") {
            TitledPanel("Reading") {
                SwitchRow(Line.Book, "Open stories in the app", "Without ads or clutter. Off opens the publisher’s page", prefs.reader, divider = false) { model.change { p -> p.copy(reader = it) } }
                SwitchRow(Line.Data, "Save mobile data", "Loads pictures only on Wi-Fi", prefs.saver) { model.change { p -> p.copy(saver = it) } }
                PanelRow(Line.Clock, "Check for news", "While the app is closed", below = {
                    Choices(listOf(15, 30, 60, 180), prefs.refresh, { if (it < 60) "$it min" else if (it == 60) "1 hour" else "${it / 60} hours" }) { minutes -> model.change { it.copy(refresh = minutes) } }
                })
                PanelRow(Line.Mute, "Muted words", "Stories that mention these are hidden", below = {
                    Words(prefs.muted, mute, "Mute a word", Line.Plus, {
                        mute.text.trim().toString().takeIf { it.length > 1 }?.let { w -> model.change { it.copy(muted = (it.muted + w).distinct()) } }
                        mute.setTextAndPlaceCursorAtEnd("")
                    }) { gone -> model.change { it.copy(muted = it.muted - gone) } }
                })
            }
        }
        item("about") {
            TitledPanel("About") {
                PanelRow(Line.Lock, "Private by design", "No account, no ads, no tracking. What you read, save and follow stays on this phone. Stories come straight from their publishers’ own feeds, and from verified newsroom accounts on Bluesky.", divider = false)
            }
        }
    }
}

/** The themes as three views of the same room: by day, by night, and half of each. */
@Composable
private fun Scenes(chosen: ThemeMode, onChoose: (ThemeMode) -> Unit) {
    Row(Modifier.fillMaxWidth().panel().padding(12.dp), Arrangement.spacedBy(10.dp)) {
        ThemeMode.entries.forEach { mode ->
            val on = animateFloatAsState(if (mode == chosen) 1f else 0f, Motion.soft(), label = "on")
            Column(
                Modifier.weight(1f).pressable(role = Role.RadioButton) { onChoose(mode) }.semantics(mergeDescendants = true) { selected = mode == chosen },
                Arrangement.spacedBy(9.dp), Alignment.CenterHorizontally,
            ) {
                Spacer(
                    Modifier.fillMaxWidth().height(96.dp).drawWithCache {
                        val edge = 2.dp.toPx()
                        val gap = 3.dp.toPx()
                        val round = 18.dp.toPx()
                        val inner = Size(size.width - 2 * (edge + gap), size.height - 2 * (edge + gap))
                        val frame = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(androidx.compose.ui.geometry.Rect(Offset(edge + gap, edge + gap), inner), CornerRadius(round - gap))) }
                        val half = Path().apply { moveTo(size.width * 0.62f, 0f); lineTo(size.width, 0f); lineTo(size.width, size.height); lineTo(size.width * 0.38f, size.height); close() }
                        onDrawBehind {
                            clipPath(frame) {
                                room(mode == ThemeMode.Dark)
                                if (mode == ThemeMode.Auto) clipPath(half) { room(true) }
                            }
                            val t = on.value.coerceIn(0f, 1f)
                            if (t > 0f) drawRoundRect(Tone.Ink, Offset(edge / 2, edge / 2), Size(size.width - edge, size.height - edge), CornerRadius(round), Stroke(edge), t)
                        }
                    },
                )
                Row(Modifier.padding(bottom = 4.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
                    if (mode == chosen) Glyph(Line.Check, size = 14.dp, weight = 2.4f)
                    TintedLabel(mode.label, style = Type.Label) { lerp(Tone.Muted, Tone.Ink, on.value.coerceIn(0f, 1f)) }
                }
            }
        }
    }
}

private fun DrawScope.room(dark: Boolean) {
    drawRect(Brush.verticalGradient(if (dark) listOf(Color(0xFF1C1C1F), Color(0xFF0B0B0D)) else listOf(Color(0xFFD5DEE8), Color(0xFFDFDDD5))))
    fun light(color: Color, x: Float, y: Float) = Offset(size.width * x, size.height * y).let { drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), it, size.width * 0.8f), size.width * 0.8f, it) }
    light(if (dark) Color(0x14FFFFFF) else Color(0xFF9DBFE6), 0f, 0.2f)
    light(if (dark) Color(0x0AFFFFFF) else Color(0xA6DCCDA8), 1f, 0.9f)
    // A panel with a headline, a line of text and a chip.
    val ink = if (dark) Color(0xFFF1F3F6) else Color(0xFF0B0B0D)
    val u = size.width / 100
    val round = CornerRadius(4 * u)
    drawRoundRect(Color.White.copy(alpha = if (dark) 0.14f else 0.6f), Offset(20 * u, size.height * 0.24f), Size(60 * u, size.height * 0.52f), CornerRadius(12 * u))
    drawRoundRect(ink, Offset(29 * u, size.height * 0.35f), Size(36 * u, 5 * u), round)
    drawRoundRect(ink, Offset(29 * u, size.height * 0.46f), Size(26 * u, 4 * u), round, alpha = 0.35f)
    drawRoundRect(if (dark) Color(0xFFCFC3AB) else Color(0xFFD9C49C), Offset(29 * u, size.height * 0.59f), Size(20 * u, 8 * u), round)
}

private val still: (Int) -> Modifier = { Modifier }

@Composable
private fun Topics(prefs: Prefs, each: (Int) -> Modifier = still) {
    val model = LocalModel.current
    Pills {
        Topic.pages.forEachIndexed { i, topic ->
            Choice(topic.label, topic in prefs.topics, each(i)) { model.change { it.copy(topics = if (topic in it.topics) it.topics - topic else it.topics + topic) } }
        }
    }
}

@Composable
private fun Languages(prefs: Prefs, each: (Int) -> Modifier = still) {
    val model = LocalModel.current
    Pills {
        Lang.entries.forEachIndexed { i, lang ->
            Choice(lang.label, lang in prefs.langs, each(i)) { model.change { p -> (if (lang in p.langs) p.langs - lang else p.langs + lang).let { if (it.isEmpty()) p else p.copy(langs = it) } } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Pills(content: @Composable () -> Unit) = FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { content() }

/** One of a few, side by side; as pills when the reader has made text large. */
@Composable
private fun <T> Choices(options: List<T>, chosen: T, label: (T) -> String, onChoose: (T) -> Unit) {
    if (LocalDensity.current.fontScale > 1.3f) Pills { options.forEach { Choice(label(it), it == chosen, role = Role.RadioButton) { onChoose(it) } } }
    else Segments(options.map(label), options.indexOf(chosen).coerceAtLeast(0), Modifier.fillMaxWidth(), Role.RadioButton) { onChoose(options[it]) }
}

@Composable
private fun Words(words: List<String>, field: androidx.compose.foundation.text.input.TextFieldState, hint: String, icon: String, add: () -> Unit, remove: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (words.isNotEmpty()) Pills { words.forEach { word -> Chip(word, icon = Line.Close, label = "remove") { remove(word) } } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(field, hint, Modifier.weight(1f), icon, onDone = add)
            if (field.text.isNotEmpty()) Button("Add", onClick = add)
        }
    }
}

/** Asks for the two things that shape the news: languages and topics. Everything else has a good default. */
@Composable
fun WelcomeScreen() {
    val model = LocalModel.current
    val prefs by model.prefs.collectAsStateWithLifecycle()
    val done = { model.change { it.copy(welcomed = true) } }
    val permission = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) model.change { it.copy(breaking = false) }
        done()
    }
    val arrive = rememberArrival()
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 30.dp)) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Mark(true, size = 76.dp)
                    Label("The world’s news,\nas the day turns", Modifier.padding(top = 20.dp).semantics { heading() }, Type.Title, align = TextAlign.Center, lines = 4)
                    Label("From trusted newsrooms. No account, no ads.", Modifier.padding(top = 8.dp), color = Tone.Muted, align = TextAlign.Center, lines = 3)
                }
                TitledPanel("Languages", Modifier.padding(top = 26.dp)) { Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 10.dp)) { Languages(prefs, arrive) } }
                TitledPanel("Topics", Modifier.padding(top = 18.dp, bottom = 16.dp), note = if (prefs.topics.isEmpty()) "none chosen" else "${prefs.topics.size} of ${Topic.pages.size}") {
                    Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 10.dp)) { Topics(prefs) { arrive(it + 2) } }
                }
            }
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp, top = 8.dp), Arrangement.spacedBy(9.dp)) {
                Button("Start with breaking news alerts", Modifier.fillMaxWidth(), Line.Bell) {
                    if (android.os.Build.VERSION.SDK_INT >= 33) permission.launch(android.Manifest.permission.POST_NOTIFICATIONS) else done()
                }
                Button("Start without alerts", Modifier.fillMaxWidth(), strong = false) { model.change { it.copy(breaking = false, briefing = -1) }; done() }
            }
        }
    }
}
