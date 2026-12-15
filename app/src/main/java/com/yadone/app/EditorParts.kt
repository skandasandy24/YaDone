@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.yadone.app

import android.location.Location
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Pill with a leading icon, for categories. */
@Composable
fun IconPill(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.bouncyClick(onClick = onClick).clip(RoundedCornerShape(50))
            .background(if (selected) color else Ui.Tile).heightIn(min = 40.dp).padding(start = 10.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (selected) Color.White else Ui.Text, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, color = if (selected) Color.White else Ui.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MissionSection(r: Reminder, onChange: (Reminder) -> Unit) {
    // Tasks from older builds: MAIN without the gold diamond counts as a main mission.
    LaunchedEffect(Unit) { if (r.section == "MAIN" && !r.urgent) onChange(r.copy(urgent = true)) }
    val cats by CategoryStore.flow.collectAsState()
    var newCat by remember { mutableStateOf(false) }
    if (newCat) CategoryDialog(null) { saved -> newCat = false; if (saved != null) onChange(r.copy(catId = saved.id)) }
    Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
        Column {
            SectionLabel("Category")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                IconPill("None", Icons.Filled.Block, Ui.Muted, r.catId == null) { onChange(r.copy(catId = null)) }
                cats.forEach { cat -> IconPill(cat.label, cat.icon(), cat.color(), r.catId == cat.id) { onChange(r.copy(catId = cat.id)) } }
                IconPill("New category", Icons.Filled.Add, Ui.Pink, false) { newCat = true }
            }
        }
        TaskIconRow(r, onChange)
        // Main mission: gold diamond, can't be skipped.
        Column {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(if (r.urgent) Color(0x33F6C945) else Ui.Tile)
                    .border(1.5.dp, if (r.urgent) Ui.Gold else Color.Transparent, RoundedCornerShape(16.dp))
                    .toggleable(value = r.urgent, role = androidx.compose.ui.semantics.Role.Switch) { on ->
                        onChange(r.copy(urgent = on, section = if (on) "MAIN" else "OPTIONAL"))
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(14.dp).rotate(45f).background(if (r.urgent) Ui.Gold else Color(0x55F6C945)))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Main mission", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ui.Text)
                    Text(if (r.urgent) "Gold diamond, and it can't be skipped." else "Off: a regular task.",
                        fontSize = 13.sp, color = Ui.Muted)
                }
                Spacer(Modifier.width(8.dp))
                Switch(r.urgent, null, colors = SwitchDefaults.colors(checkedTrackColor = Ui.Gold, checkedThumbColor = Color.White))
            }
        }
    }
}

/** Normal / Checklist / Location / Multi-location / Leave on time. */
@Composable
fun KindSection(r: Reminder, onChange: (Reminder) -> Unit) {
    fun pick(k: TaskKind) {
        if (k == r.kind) return
        onChange(when (k) {
            TaskKind.NORMAL, TaskKind.CHECKLIST -> r.copy(kind = k)
            TaskKind.PLACE, TaskKind.LEAVE -> r.copy(kind = k, trigger = Trigger.ARRIVE)
            // a place already chosen becomes the first stop
            TaskKind.MULTI -> r.copy(kind = k, trigger = Trigger.ARRIVE).let {
                if (it.stops.isEmpty() && it.hasPlace) it.withStops(listOf(Stop(it.placeName ?: "Place", it.lat!!, it.lng!!))) else it.withStops(it.stops)
            }
        })
    }
    Column {
        SectionLabel("Task type")
        TaskKind.entries.chunked(3).forEachIndexed { row, kinds ->
          if (row > 0) Spacer(Modifier.height(8.dp))
          Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            kinds.forEach { k ->
                val on = r.kind == k
                val shape = RoundedCornerShape(16.dp)
                Column(
                    Modifier.weight(1f).fillMaxHeight().bouncyClick(shape, pressed = 0.95f) { pick(k) }
                        .background(if (on) Ui.Purple else Ui.Tile, shape).padding(horizontal = 4.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                ) {
                    val fg = if (on) Color.White else Ui.Text
                    Icon(when (k) {
                        TaskKind.NORMAL -> Icons.Filled.TaskAlt
                        TaskKind.CHECKLIST -> Icons.Filled.Checklist
                        TaskKind.PLACE -> Icons.Filled.Place
                        TaskKind.LEAVE -> Icons.Filled.DirectionsRun
                        TaskKind.MULTI -> Icons.Filled.Route
                    }, null, tint = fg, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.height(6.dp))
                    Text(k.label, color = fg, fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
            }
          }
        }
        Text(r.kind.help, fontSize = 13.sp, color = Ui.Muted, modifier = Modifier.padding(top = 8.dp))
    }
}

/** The place(s) of a Location or Multi-location task. */
@Composable
fun PlaceSection(r: Reminder, onChange: (Reminder) -> Unit) {
    when (r.kind) {
        TaskKind.NORMAL, TaskKind.CHECKLIST -> {}
        TaskKind.PLACE -> OnePlaceSection(r, onChange)
        TaskKind.LEAVE -> LeaveSection(r, onChange)
        TaskKind.MULTI -> StopsSection(r, onChange)
    }
}

const val MAX_STOPS = 10
const val MAX_ITEMS = 30

/** Checklist items. The line being typed lives in the editor ([draft]), so Save doesn't lose it. */
@Composable
fun ChecklistSection(r: Reminder, draft: String, onDraft: (String) -> Unit, onChange: (Reminder) -> Unit) {
    fun add() {
        if (draft.isBlank()) return
        onChange(r.copy(items = r.items + CheckItem(draft.trim()))); onDraft("")
    }
    // each new item pushes the box down: keep it above the keyboard
    val box = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    var count by remember { mutableIntStateOf(r.items.size) }
    LaunchedEffect(r.items.size) { if (r.items.size > count) { kotlinx.coroutines.delay(60); box.bringIntoView() }; count = r.items.size }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("Checklist")
        r.items.forEachIndexed { i, item ->
            Row(Modifier.fillMaxWidth().background(Ui.Tile, RoundedCornerShape(12.dp)).padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(if (item.ticked) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank, if (item.ticked) "Ticked" else null,
                    tint = if (item.ticked) Ui.Green else Ui.Muted, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Text(item.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Ui.Text, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                IconButton(onClick = { onChange(r.copy(items = r.items.filterIndexed { k, _ -> k != i })) }) {
                    Icon(Icons.Filled.Close, "Remove ${item.text}", tint = Ui.Muted)
                }
            }
        }
        if (r.items.size < MAX_ITEMS) OutlinedTextField(
            draft, { onDraft(it.take(80)) }, Modifier.fillMaxWidth().bringIntoViewRequester(box), singleLine = true, shape = RoundedCornerShape(12.dp),
            placeholder = { Text(if (r.items.isEmpty()) "First item, like Milk" else "Add another item") },
            trailingIcon = { IconButton(onClick = ::add) { Icon(Icons.Filled.Add, "Add item", tint = Ui.Pink) } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, capitalization = KeyboardCapitalization.Sentences),
            keyboardActions = KeyboardActions(onNext = { add() }),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Ui.Pink, unfocusedBorderColor = Ui.Line,
                focusedContainerColor = Ui.Tile, unfocusedContainerColor = Ui.Tile, cursorColor = Ui.Pink),
        ) else Text("That's the most one list can have ($MAX_ITEMS items).", fontSize = 13.sp, color = Ui.Muted)
    }
}

/** Leave on time: the place, how you travel, time to get ready, and the estimate from where you are. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LeaveSection(r: Reminder, onChange: (Reminder) -> Unit) {
    val c = LocalContext.current
    val latest by rememberUpdatedState(r)
    val change by rememberUpdatedState(onChange)
    var working by remember { mutableStateOf(false) }
    var me by remember { mutableStateOf<Location?>(null) }
    LaunchedEffect(Unit) { Geo.current(c) { me = it } }
    LaunchedEffect(r.lat, r.lng, r.travel, me) {
        val l = me; val la = r.lat; val lo = r.lng
        if (l == null || la == null || lo == null) return@LaunchedEffect
        working = true
        val min = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Leave.minutes(l.latitude, l.longitude, la, lo, r.travel) }
        working = false
        change(latest.copy(travelMin = min))
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Where to")
        PlacePicker(r.placeName, r.lat, r.lng, hint = "Choose a place",
            onPick = { n, la, lo -> onChange(r.copy(placeName = n, lat = la, lng = lo)) },
            onClear = { onChange(r.copy(placeName = null, lat = null, lng = null, travelMin = 0)) }, canSave = false)
        Spacer(Modifier.height(8.dp))
        SectionLabel("How you'll go")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Travel.entries.forEach { t -> Pill(t.label, r.travel == t) { onChange(r.copy(travel = t)) } }
        }
        if (r.hasPlace) Text(when {
            working -> "Working out the trip..."
            r.travelMin > 0 -> "About ${r.travelMin} min ${r.travel.by} from here. No live traffic, so it adds a little extra."
            else -> "Needs your location to work out the trip."
        }, fontSize = 13.sp, color = Ui.Muted)
        Spacer(Modifier.height(8.dp))
        SectionLabel("Time to get ready")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0, 5, 10, 15, 30).forEach { m -> Pill(if (m == 0) "None" else "$m min", r.readyMin == m) { onChange(r.copy(readyMin = m)) } }
        }
        if (r.hasPlace) { Spacer(Modifier.height(8.dp)); RadiusPicker(r, onChange) }
    }
}

@Composable
private fun StopsSection(r: Reminder, onChange: (Reminder) -> Unit) {
    val c = LocalContext.current
    val saved by SavedPlaces.flow.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Places to visit")
        r.stops.forEachIndexed { i, s ->
            val known = saved.find { it.lat == s.lat && it.lng == s.lng }
            Row(
                Modifier.fillMaxWidth().background(Ui.Tile, RoundedCornerShape(16.dp)).padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${i + 1}", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Ui.Text, modifier = Modifier.width(24.dp))
                PlaceIcon(if (s.visited) Icons.Filled.Check else known?.iconVec() ?: Icons.Filled.Place,
                    if (s.visited) Ui.Green else known?.let { Color(it.color) } ?: Ui.Pink, 32)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Ui.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (s.visited) Text("Visited", fontSize = 13.sp, color = Ui.Muted)
                }
                if (i > 0) IconButton(onClick = {
                    onChange(r.withStops(r.stops.toMutableList().apply { add(i - 1, removeAt(i)) }))
                }) { Icon(Icons.Filled.KeyboardArrowUp, "Move ${s.name} up", tint = Ui.Text) }
                IconButton(onClick = { onChange(r.withStops(r.stops.filterIndexed { k, _ -> k != i })) }) {
                    Icon(Icons.Filled.Close, "Remove ${s.name}", tint = Ui.Muted)
                }
            }
        }
        if (r.stops.size < MAX_STOPS) PlacePicker(null, null, null,
            hint = when (r.stops.size) { 0 -> "Add the first place"; 1 -> "Add a second place"; else -> "Add another place" },
            onPick = { n, la, lo ->
                if (r.stops.any { Geo.distanceM(it.lat, it.lng, la, lo) < 20f })
                    android.widget.Toast.makeText(c, "$n is already on the list", android.widget.Toast.LENGTH_SHORT).show()
                else onChange(r.withStops(r.stops + Stop(n, la, lo)))
            })
        else Text("That's the most one task can have ($MAX_STOPS places).", fontSize = 13.sp, color = Ui.Muted)
        Text("The route follows this order, but you can visit them in any order.", fontSize = 13.sp, color = Ui.Muted)
        if (r.stops.isNotEmpty()) RadiusPicker(r, onChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnePlaceSection(r: Reminder, onChange: (Reminder) -> Unit) {
    var saving by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Place")
        PlacePicker(r.placeName, r.lat, r.lng, hint = "Choose a place",
            onPick = { n, la, lo -> onChange(r.copy(placeName = n, lat = la, lng = lo)) },
            onClear = { onChange(r.copy(placeName = null, lat = null, lng = null)) }, onSave = { saving = true })
        Text("Tip: on the map, long-press any spot to start a task or save a place there.", fontSize = 13.sp, color = Ui.Muted)

        AnimatedVisibility(r.hasPlace, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Spacer(Modifier.height(8.dp))
                SectionLabel("Mark as completed")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Trigger.entries.forEach { t -> Pill(t.label, r.trigger == t) { onChange(r.copy(trigger = t)) } }
                }
                AnimatedContent(r.trigger, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }, label = "help") { t ->
                    Text(t.help, fontSize = 13.sp, color = Ui.Muted)
                }
                if (r.trigger != Trigger.TIME) {
                    RadiusPicker(r, onChange)
                }
            }
        }
    }

    if (saving && r.hasPlace) PlaceDialog(null, r.lat!!, r.lng!!, r.placeName ?: "") { p ->
        saving = false
        if (p != null) onChange(r.copy(placeName = p.name))
    }
}

/** How close counts as being there: any radius from 50 m to 5 km. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RadiusPicker(r: Reminder, onChange: (Reminder) -> Unit) {
    val c = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Counts as there within")
        // any radius from 50 m to 5 km: slide, or tap a quick pick
        val idx = Geo.RADII.indexOfFirst { it >= r.radiusM }.let { if (it < 0) Geo.RADII.lastIndex else it }
        Text(Geo.radiusLabel(r.radiusM), fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 34.sp, color = Ui.Text)
        Slider(
            value = idx.toFloat(), onValueChange = { v -> onChange(r.copy(radiusM = Geo.RADII[v.toInt().coerceIn(0, Geo.RADII.lastIndex)])) },
            valueRange = 0f..Geo.RADII.lastIndex.toFloat(), steps = Geo.RADII.size - 2,
            colors = SliderDefaults.colors(thumbColor = Ui.Pink, activeTrackColor = Ui.Pink, inactiveTrackColor = Ui.Tile,
                activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(100, 200, 500, 1000).forEach { m -> Pill(Geo.radiusLabel(m), r.radiusM == m) { onChange(r.copy(radiusM = m)) } }
        }
        if (r.radiusM < 100) Text("Under 100 m the phone may notice you've arrived a little late, especially indoors.",
            fontSize = 13.sp, color = Ui.Muted)
        if (!Geo.hasBackground(c)) Text("This needs location set to \"Allow all the time\". You'll be asked when you save.",
            fontSize = 13.sp, color = Ui.GoldText)
    }
}

/** Drop-down to choose a place: your saved places, or search the map. */
@Composable
private fun PlacePicker(
    name: String?, lat: Double?, lng: Double?, hint: String,
    onPick: (String, Double, Double) -> Unit, onClear: () -> Unit = {}, onSave: () -> Unit = {}, canSave: Boolean = true,
) {
    val has = lat != null && lng != null
    val c = LocalContext.current
    val focus = LocalFocusManager.current
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Geo.Place>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var me by remember { mutableStateOf<Location?>(null) }
    val saved by SavedPlaces.flow.collectAsState()
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { SavedPlaces.all(c); Geo.current(c) { me = it } }
    val main = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val chosen = saved.find { it.lat == lat && it.lng == lng }

    // look the text up on the map as you type (after a short pause)
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 3) { results = emptyList(); searching = false; return@LaunchedEffect }
        kotlinx.coroutines.delay(450)
        searching = true
        Geo.search(c, q, me) { list -> main.post { if (query.trim() == q) { results = list.take(6); searching = false } } }
    }

    fun pick(n: String, la: Double, lo: Double) {
        focus.clearFocus()
        open = false
        query = ""; results = emptyList()
        onPick(n, la, lo)
    }

    // opening the list scrolls it into view once it has grown
    val bring = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    LaunchedEffect(open) { if (open) { kotlinx.coroutines.delay(260); bring.bringIntoView() } }
    val arrow by animateFloatAsState(if (open) 180f else 0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "arrow")
    val shape = RoundedCornerShape(16.dp)
    val shown = saved.filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // the drop-down's face: the chosen place, or "Choose a place"
        Row(
            Modifier.fillMaxWidth().clip(shape).background(Ui.Tile)
                .border(1.5.dp, if (open) Ui.Pink else Color.Transparent, shape)
                .bouncyClick(shape, pressed = 0.98f) { open = !open; if (!open) focus.clearFocus() }
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlaceIcon(chosen?.iconVec() ?: if (has) Icons.Filled.Place else Icons.Filled.AddLocationAlt,
                chosen?.color?.let { Color(it) } ?: if (has) Ui.Pink else Ui.Line)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name ?: hint, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    color = if (has) Ui.Text else Ui.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (has) me?.let { Text(Geo.distanceLabel(Geo.distanceM(it.latitude, it.longitude, lat!!, lng!!)) + " away", fontSize = 13.sp, color = Ui.Muted) }
            }
            if (has && chosen == null && canSave) IconButton(onClick = { onSave() }) { Icon(Icons.Filled.BookmarkAdd, "Save as one of your places", tint = Ui.Text) }
            if (has) IconButton(onClick = onClear) {
                Icon(Icons.Filled.Close, "Remove place", tint = Ui.Muted)
            }
            Icon(Icons.Filled.KeyboardArrowDown, if (open) "Close list" else "Open list", tint = Ui.Text,
                modifier = Modifier.padding(end = 6.dp).size(28.dp).rotate(arrow))
        }

        AnimatedVisibility(
            open,
            enter = expandVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow), expandFrom = Alignment.Top) +
                fadeIn(tween(220)),
            exit = shrinkVertically(spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium), shrinkTowards = Alignment.Top) +
                fadeOut(tween(140)),
        ) {
            Column(
                Modifier.fillMaxWidth().bringIntoViewRequester(bring).clip(shape).background(Ui.Ink).border(1.dp, Ui.Line, shape).padding(8.dp)
                    .animateContentSize(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow))
            ) {
                OutlinedTextField(
                    query, { query = it }, Modifier.fillMaxWidth(),
                    placeholder = { Text("Search places or the map", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    trailingIcon = {
                        if (searching) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Ui.Pink)
                        else if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Clear", tint = Ui.Muted) }
                    },
                    singleLine = true, shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, capitalization = KeyboardCapitalization.Words),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Ui.Pink, unfocusedBorderColor = Ui.Line,
                        focusedContainerColor = Ui.Tile, unfocusedContainerColor = Ui.Tile, cursorColor = Ui.Pink),
                )
                Spacer(Modifier.height(4.dp))
                DropRow(Icons.Filled.MyLocation, Ui.Pink, "My location", "Where you are now", null) {
                    Geo.current(c) { l -> if (l != null) Geo.nameOf(c, l.latitude, l.longitude) { n -> main.post { pick(n, l.latitude, l.longitude) } } }
                }
                if (shown.isNotEmpty()) DropHeader("Your places")
                shown.forEach { sp ->
                    DropRow(sp.iconVec(), Color(sp.color), sp.name, null,
                        me?.let { Geo.distanceLabel(Geo.distanceM(it.latitude, it.longitude, sp.lat, sp.lng)) },
                        selected = sp == chosen) { pick(sp.name, sp.lat, sp.lng) }
                }
                if (saved.isEmpty() && query.isBlank())
                    Text("Your saved places show here with their icons. Add them from the map (ADD PLACE or long-press).",
                        fontSize = 13.sp, color = Ui.Muted, modifier = Modifier.padding(8.dp))
                if (results.isNotEmpty()) DropHeader("On the map")
                results.forEach { p ->
                    DropRow(Icons.Filled.LocationOn, Ui.Line, p.name, p.address,
                        me?.let { Geo.distanceLabel(Geo.distanceM(it.latitude, it.longitude, p.lat, p.lng)) }) { pick(p.name, p.lat, p.lng) }
                }
                if (query.trim().length in 1..2) Text("Keep typing to search the map.", fontSize = 13.sp, color = Ui.Muted, modifier = Modifier.padding(8.dp))
                else if (query.trim().length >= 3 && !searching && results.isEmpty() && shown.isEmpty())
                    Text("Nothing found for \"${query.trim()}\".", fontSize = 13.sp, color = Ui.Muted, modifier = Modifier.padding(8.dp))
            }
        }
    }
}

@Composable
private fun PlaceIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, size: Int = 36) {
    Box(Modifier.size(size.dp).background(color, RoundedCornerShape(9.dp)).border(1.5.dp, Ui.RimW, RoundedCornerShape(9.dp)),
        contentAlignment = Alignment.Center) { Icon(icon, null, tint = Color.White, modifier = Modifier.size((size * 0.58f).dp)) }
}

@Composable
private fun DropHeader(t: String) =
    Text(t.uppercase(), fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Ui.Muted,
        modifier = Modifier.padding(start = 8.dp, top = 10.dp, bottom = 2.dp))

@Composable
private fun DropRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, title: String, sub: String?, dist: String?,
    selected: Boolean = false, onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (selected) Ui.Pink.copy(alpha = 0.16f) else Color.Transparent)
            .bouncyClick(RoundedCornerShape(12.dp), pressed = 0.97f, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PlaceIcon(icon, color, 32)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, color = Ui.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!sub.isNullOrBlank()) Text(sub, fontSize = 12.sp, color = Ui.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (dist != null) Text(dist, fontFamily = Cond, fontSize = 15.sp, color = Ui.Muted, modifier = Modifier.padding(start = 8.dp))
        if (selected) Icon(Icons.Filled.Check, null, tint = Ui.Pink, modifier = Modifier.padding(start = 6.dp).size(20.dp))
    }
}


/** The task's icon: automatic (from its category or place) or one you pick, in a colour you pick. */
@Composable
private fun TaskIconRow(r: Reminder, onChange: (Reminder) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val look = taskLook(r)
    Column {
        SectionLabel("Icon")
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Ui.Tile)
                .bouncyClick(RoundedCornerShape(16.dp)) { open = true }.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TaskIcon(look.first, look.second, 44)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(if (r.icon == null && r.iconColor == null) "Automatic" else "Your icon", fontSize = 17.sp,
                    fontWeight = FontWeight.Bold, color = Ui.Text)
                Text(if (r.icon == null && r.iconColor == null) "From its category or place. Tap to choose your own."
                     else "Shown on the task list and the map.", fontSize = 13.sp, color = Ui.Muted)
            }
            Text("CHANGE", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Ui.Pink)
        }
    }
    if (open) TaskIconDialog(r) { picked -> open = false; if (picked != null) onChange(picked) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskIconDialog(r: Reminder, onDone: (Reminder?) -> Unit) {
    val auto = taskLook(r.copy(icon = null, iconColor = null))
    var key by remember { mutableStateOf(r.icon) }
    var color by remember { mutableStateOf(r.iconColor) }
    val shownIcon = key?.let { CatIcons.byKey[it] } ?: auto.first
    val shownColor = color?.let { Color(it) } ?: auto.second
    GameDialog({ onDone(null) }) {
        DialogTitle("Task icon")
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TaskIcon(shownIcon, shownColor, 56)
            Spacer(Modifier.width(14.dp))
            Text(r.title.ifBlank { "This task" }, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ui.Text,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
        FlowRow(Modifier.heightIn(max = 230.dp).verticalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // first tile: automatic
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(if (key == null) Ui.SelBg else Ui.Tile)
                    .bouncyClick(RoundedCornerShape(10.dp)) { key = null },
                contentAlignment = Alignment.Center
            ) { Text("AUTO", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                color = if (key == null) Ui.OnSel else Ui.Text) }
            CatIcons.keys.forEach { k ->
                val on = k == key
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(if (on) Ui.SelBg else Ui.Tile)
                        .bouncyClick(RoundedCornerShape(10.dp)) { key = k },
                    contentAlignment = Alignment.Center
                ) { Icon(CatIcons.byKey[k]!!, k, tint = if (on) Ui.OnSel else Ui.Text, modifier = Modifier.size(24.dp)) }
            }
        }
        Spacer(Modifier.height(14.dp))
        SectionLabel("Colour")
        ColorChoices(color ?: shownColor.toArgbLong()) { color = it }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Automatic", { onDone(r.copy(icon = null, iconColor = null)) }, Modifier.weight(1f), dark = false)
            BigButton("Use this", { onDone(r.copy(icon = key, iconColor = color)) }, Modifier.weight(1f))
        }
    }
}

private fun Color.toArgbLong(): Long = toArgb().toLong() and 0xFFFFFFFFL


/** Alert sound list: ▶ plays a tone (tap again to stop), tapping the row chooses it and plays it. */
@Composable
fun SoundPicker(selected: String, onPick: (String) -> Unit) {
    val c = LocalContext.current
    val playing by AlertSounds.playing.collectAsState()
    val chosen = AlertSounds.get(selected).key
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Ui.Tile)) {
        AlertSounds.ALL.forEachIndexed { i, t ->
            val on = t.key == chosen
            val isPlaying = playing == t.key
            val bg by animateColorAsState(if (on) Color(0x33FF4F9A) else Color.Transparent, tween(220), label = "soundBg")
            if (i > 0) Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(1.dp).background(Ui.hair(0x14)))
            Row(
                Modifier.fillMaxWidth().background(bg)
                    .clickable { onPick(t.key); AlertSounds.preview(c, t.key) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val btn by animateColorAsState(if (isPlaying) Ui.Pink else Ui.hair(0x26), tween(200), label = "playBtn")
                Box(
                    Modifier.size(42.dp).clip(CircleShape).background(btn).clickable { AlertSounds.toggle(c, t.key) },
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(isPlaying, transitionSpec = { (scaleIn(tween(160)) + fadeIn(tween(160))) togetherWith (scaleOut(tween(120)) + fadeOut(tween(120))) },
                        label = "playIcon") { p ->
                        Icon(if (p) Icons.Filled.Stop else Icons.Filled.PlayArrow, if (p) "Stop ${t.name}" else "Listen to ${t.name}",
                            tint = if (isPlaying) Color.White else Ui.Text, modifier = Modifier.size(24.dp))
                    }
                }
                Spacer(Modifier.width(12.dp))
                Text(t.name, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ui.Text, modifier = Modifier.weight(1f))
                AnimatedVisibility(isPlaying, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
                    PlayingBars(Modifier.padding(end = 10.dp))
                }
                Box(
                    Modifier.size(22.dp).clip(CircleShape).background(if (on) Ui.Pink else Color.Transparent)
                        .border(2.dp, if (on) Ui.Pink else Ui.hair(0x55), CircleShape),
                    contentAlignment = Alignment.Center
                ) { if (on) Icon(Icons.Filled.Check, "Chosen", tint = Color.White, modifier = Modifier.size(15.dp)) }
            }
        }
    }
}

/** Three little bars bouncing, shown while a tone plays. */
@Composable
private fun PlayingBars(modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "bars")
    Row(modifier.height(18.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        listOf(380, 290, 460).forEach { ms ->
            val h by inf.animateFloat(0.25f, 1f, infiniteRepeatable(tween(ms, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bar")
            Box(Modifier.width(3.dp).fillMaxHeight(h).clip(RoundedCornerShape(2.dp)).background(Ui.Pink))
        }
    }
}
