package com.missionremind.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Round initials badge for a character. */
@Composable
fun GiverBadge(name: String, initials: String, color: Long, size: Int = 44) {
    // same look as task icons: a lighter rim of its own colour
    val rim = androidx.compose.ui.graphics.lerp(Color(color), Color.White, 0.45f)
    Box(Modifier.size(size.dp).background(Color(color), CircleShape).border((size * 0.06f).coerceAtLeast(2f).dp, rim, CircleShape),
        contentAlignment = Alignment.Center) {
        Text(initials, fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = (size * 0.46).sp, color = Color(0xFF15172A))
    }
}

@Composable
internal fun GameDialog(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(16.dp).widthIn(max = 460.dp).fillMaxWidth().background(Color(0xFF161A42))
        ) {
            Box(Modifier.fillMaxWidth().height(4.dp).background(Ui.Pink))
            Column(Modifier.padding(18.dp), content = content)
        }
    }
}

@Composable
internal fun DialogTitle(t: String) =
    Text(t.uppercase(), fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 30.sp, color = Color.White)

/** "WHO GAVE YOU THIS TASK?": yourself, one of your characters, or a new one. onPick(null) means "Me". */
@Composable
fun GiverPicker(current: Long?, onPick: (Giver?) -> Unit, onDismiss: () -> Unit) {
    val c = LocalContext.current
    val givers by GiverStore.flow.collectAsState()
    LaunchedEffect(Unit) { GiverStore.all(c) }
    var creating by remember { mutableStateOf(false) }
    GameDialog(onDismiss) {
        DialogTitle("Who gave you this task?")
        Spacer(Modifier.height(10.dp))
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
            PickRow("Me", "My own task", "ME", 0xFFFF4F9A, current == null || current == 0L) { onPick(null) }
            givers.forEach { g -> PickRow(g.name, "Gave you this task", g.initials, g.color, g.id == current) { onPick(g) } }
        }
        Spacer(Modifier.height(12.dp))
        BigButton("New character", { creating = true }, dark = false, icon = Icons.Filled.PersonAdd)
    }
    if (creating) GiverDialog(null, onDone = { g -> creating = false; if (g != null) onPick(g) })
}

@Composable
private fun PickRow(name: String, sub: String, initials: String, color: Long, sel: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().bouncyClick(RoundedCornerShape(3.dp), pressed = 0.97f, onClick = onClick)
            .background(if (sel) Color(0xFFEEF0FF) else Color.Transparent, RoundedCornerShape(3.dp))
            .padding(horizontal = 8.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GiverBadge(name, initials, color)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = if (sel) Color(0xFF15172A) else Color.White,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, fontSize = 13.sp, color = if (sel) Color(0xFF555A8A) else Ui.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x22FFFFFF)))
}

/** Create or edit a character: a name and a badge colour. */
@Composable
fun GiverDialog(initial: Giver?, onDone: (Giver?) -> Unit) {
    val c = LocalContext.current
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var color by remember { mutableLongStateOf(initial?.color ?: VICE_COLORS[(System.currentTimeMillis() % VICE_COLORS.size).toInt()].second) }

    GameDialog({ onDone(null) }) {
        DialogTitle(if (initial == null) "New character" else "Edit character")
        Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                GiverBadge(name, Giver(0, name.ifBlank { "?" }, color).initials, color, 52)
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f)) {
                    SheetField(name, { name = it.take(24) }, "Name, e.g. Big Mike",
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                }
            }
            Column {
                SectionLabel("Badge colour")
                ColorChoices(color) { color = it }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (initial != null) {
                    BigButton("Delete", { GiverStore.delete(c, initial.id); onDone(null) }, Modifier.weight(1f), dark = false)
                }
                BigButton("Save", {
                    if (name.isBlank()) return@BigButton
                    val g = Giver(initial?.id ?: System.currentTimeMillis(), name.trim(), color)
                    GiverStore.save(c, g)
                    onDone(g)
                }, Modifier.weight(1f))
            }
        }
    }
}

/** Create or edit a category: the name picks the icon, which can be changed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoryDialog(initial: Category?, onDone: (Category?) -> Unit) {
    val c = LocalContext.current
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var iconKey by remember { mutableStateOf(initial?.iconKey ?: "star") }
    var autoIcon by remember { mutableStateOf(initial == null) }
    var color by remember { mutableLongStateOf(initial?.color ?: VICE_COLORS[(System.currentTimeMillis() % VICE_COLORS.size).toInt()].second) }
    LaunchedEffect(name) { if (autoIcon) iconKey = CatIcons.pick(name) }
    val preview = Category("", name, iconKey, color)

    GameDialog({ onDone(null) }) {
        DialogTitle(if (initial == null) "New category" else "Edit category")
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(54.dp).background(Brush2, RoundedCornerShape(3.dp)), contentAlignment = Alignment.Center) {
                Icon(preview.icon(), null, tint = Color(0xFF15172A), modifier = Modifier.size(32.dp))
            }
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f)) {
                SheetField(name, { name = it.take(20) }, "Name, e.g. Gym, College, Bills",
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
            }
        }
        Text(if (autoIcon) "The icon is picked from the name. Tap one below to choose it yourself." else "Your chosen icon.",
            fontSize = 13.sp, color = Ui.Muted, modifier = Modifier.padding(top = 8.dp, bottom = 6.dp))
        FlowRow(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CatIcons.keys.forEach { k ->
                Box(
                    Modifier.size(42.dp).bouncyClick(RoundedCornerShape(3.dp)) { iconKey = k; autoIcon = false }
                        .background(if (k == iconKey) Color.White else Ui.Tile, RoundedCornerShape(3.dp)),
                    contentAlignment = Alignment.Center
                ) { Icon(CatIcons.byKey[k]!!, k, tint = if (k == iconKey) Color(0xFF15172A) else Color.White, modifier = Modifier.size(24.dp)) }
            }
        }
        Spacer(Modifier.height(12.dp))
        SectionLabel("Icon colour")
        ColorChoices(color) { color = it }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (initial != null) BigButton("Delete", { CategoryStore.delete(c, initial.id); onDone(null) }, Modifier.weight(1f), dark = false)
            BigButton("Save", {
                if (name.isBlank()) return@BigButton
                val cat = Category(initial?.id ?: "c" + System.currentTimeMillis(), name.trim(), iconKey, color)
                CategoryStore.save(c, cat)
                onDone(cat)
            }, Modifier.weight(1f))
        }
    }
}

private val Brush2 = androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color.White, Color(0xFFC9CAD6)))

/** The Vice-City colour swatches, with the chosen colour's name underneath. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorChoices(color: Long, onPick: (Long) -> Unit) {
    Column {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            VICE_COLORS.forEach { (_, col) ->
                Box(
                    Modifier.size(34.dp).bouncyClick(CircleShape) { onPick(col) }
                        .border(3.dp, if (col == color) Color.White else Color.Transparent, CircleShape)
                        .padding(4.dp).background(Color(col), CircleShape)
                )
            }
        }
        Text(VICE_COLORS.find { it.second == color }?.first?.uppercase() ?: "", fontFamily = Cond, fontWeight = FontWeight.Bold,
            fontSize = 16.sp, color = Color(color), modifier = Modifier.padding(top = 6.dp))
    }
}


/** Long-press on the map (or ADD MARKER): start a task here, or save this spot as one of your places. */
@Composable
fun DropChoice(name: String, onTask: () -> Unit, onPlace: () -> Unit, onDismiss: () -> Unit) {
    GameDialog(onDismiss) {
        DialogTitle("This spot")
        Text(name.ifBlank { "Finding the address..." }, fontSize = 15.sp, color = Ui.Muted, maxLines = 2,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
        BigButton("New task here", onTask, Modifier.fillMaxWidth(), icon = Icons.Filled.AddTask)
        Spacer(Modifier.height(10.dp))
        BigButton("Save a place here", onPlace, Modifier.fillMaxWidth(), dark = false, icon = Icons.Filled.AddLocationAlt)
        Text("Places show on the map as icons with your own names: Office, Barber, Mom's house...",
            fontSize = 13.sp, color = Ui.Muted, modifier = Modifier.padding(top = 10.dp))
    }
}

/** Name, icon and colour for one of your places. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaceDialog(initial: SavedPlaces.P?, lat: Double, lng: Double, suggested: String, onDone: (SavedPlaces.P?) -> Unit) {
    val c = LocalContext.current
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var iconKey by remember { mutableStateOf(initial?.icon ?: "map") }
    var autoIcon by remember { mutableStateOf(initial == null) }
    var color by remember { mutableLongStateOf(initial?.color ?: VICE_COLORS[(System.currentTimeMillis() % VICE_COLORS.size).toInt()].second) }
    var taken by remember { mutableStateOf(false) }
    LaunchedEffect(name) { if (autoIcon) iconKey = if (name.isBlank()) "map" else CatIcons.pick(name).let { if (it == "star") "map" else it }; taken = false }

    GameDialog({ onDone(null) }) {
        DialogTitle(if (initial == null) "New place" else "Edit place")
        if (suggested.isNotBlank() && initial == null)
            Text(suggested, fontSize = 13.sp, color = Ui.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(54.dp).background(Color(color), RoundedCornerShape(10.dp)).border(2.dp, Color.White, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center) {
                Icon(CatIcons.byKey[iconKey] ?: Icons.Filled.Place, null, tint = Color.White, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f)) {
                SheetField(name, { name = it.take(24) }, "Name, e.g. Office, Barber, Gym",
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
            }
        }
        if (taken) Text("You already have a place with this name.", fontSize = 13.sp, color = Ui.Pink, modifier = Modifier.padding(top = 6.dp))
        Text(if (autoIcon) "The icon is picked from the name. Tap one below to choose it yourself." else "Your chosen icon.",
            fontSize = 13.sp, color = Ui.Muted, modifier = Modifier.padding(top = 8.dp, bottom = 6.dp))
        FlowRow(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CatIcons.keys.forEach { k ->
                Box(
                    Modifier.size(42.dp).bouncyClick(RoundedCornerShape(3.dp)) { iconKey = k; autoIcon = false }
                        .background(if (k == iconKey) Color.White else Ui.Tile, RoundedCornerShape(3.dp)),
                    contentAlignment = Alignment.Center
                ) { Icon(CatIcons.byKey[k]!!, k, tint = if (k == iconKey) Color(0xFF15172A) else Color.White, modifier = Modifier.size(24.dp)) }
            }
        }
        Spacer(Modifier.height(12.dp))
        SectionLabel("Colour")
        ColorChoices(color) { color = it }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (initial != null) BigButton("Delete", { SavedPlaces.remove(c, initial.name); onDone(null) }, Modifier.weight(1f), dark = false)
            BigButton("Save", {
                val n = name.trim()
                if (n.isBlank()) return@BigButton
                if (n != initial?.name && SavedPlaces.all(c).any { it.name.equals(n, true) }) { taken = true; return@BigButton }
                val p = SavedPlaces.P(n, lat, lng, iconKey, color)
                SavedPlaces.update(c, initial, p)
                onDone(p)
            }, Modifier.weight(1f))
        }
    }
}

/** Tapped one of your places on the map. */
@Composable
fun PlaceSheet(p: SavedPlaces.P, distance: String?, onRoute: () -> Unit, onTask: () -> Unit, onEdit: () -> Unit, onDismiss: () -> Unit) {
    GameDialog(onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).background(Color(p.color), RoundedCornerShape(10.dp)).border(2.dp, Color.White, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center) { Icon(p.iconVec(), null, tint = Color.White, modifier = Modifier.size(26.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                DialogTitle(p.name)
                if (distance != null) Text(distance + " away", fontSize = 14.sp, color = Ui.Muted)
            }
        }
        Spacer(Modifier.height(16.dp))
        BigButton("Route here", onRoute, Modifier.fillMaxWidth(), icon = Icons.Filled.Navigation)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("New task here", onTask, Modifier.weight(1f), dark = false)
            BigButton("Edit", onEdit, Modifier.weight(1f), dark = false)
        }
    }
}

/** Map view: add one of your places at an exact spot, even when you're not there. */
@Composable
fun AddPlaceDialog(near: android.location.Location?, onFound: (Geo.Place) -> Unit, onHere: () -> Unit, onPickOnMap: () -> Unit, onDismiss: () -> Unit) {
    val c = LocalContext.current
    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var choices by remember { mutableStateOf<List<Geo.Place>>(emptyList()) }

    fun find() {
        if (busy) return
        busy = true; error = null; choices = emptyList()
        PasteLocation.resolve(c, text, near) { r ->
            busy = false
            when (r) {
                is PasteLocation.Result.Found -> onFound(r.place)
                is PasteLocation.Result.Choices -> choices = r.places
                is PasteLocation.Result.Nothing -> error = r.why
            }
        }
    }

    GameDialog(onDismiss) {
        DialogTitle("Add a place")
        Text("Paste a Google Maps link (Share, then Copy link), coordinates like 16.5259, 80.7792, or an address.",
            fontSize = 13.sp, color = Ui.Muted, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
        SheetField(text, { text = it; error = null }, "Link, coordinates or address")
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Paste", {
                clip.getText()?.text?.let { text = it.trim(); error = null; find() }
            }, Modifier.weight(1f), dark = false, icon = Icons.Filled.ContentPaste)
            BigButton(if (busy) "Finding..." else "Find", { find() }, Modifier.weight(1f), icon = Icons.Filled.Search)
        }
        error?.let { Text(it, fontSize = 13.sp, color = Ui.Pink, modifier = Modifier.padding(top = 8.dp)) }
        if (choices.isNotEmpty()) {
            Text("Which one?", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
            choices.forEach { p ->
                Column(Modifier.fillMaxWidth().bouncyClick(RoundedCornerShape(3.dp), pressed = 0.97f) { onFound(p) }.padding(vertical = 8.dp)) {
                    Text(p.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (p.address.isNotBlank()) Text(p.address, fontSize = 12.sp, color = Ui.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Where I am", onHere, Modifier.weight(1f), dark = false, icon = Icons.Filled.MyLocation)
            BigButton("Pick on map", onPickOnMap, Modifier.weight(1f), dark = false, icon = Icons.Filled.TouchApp)
        }
    }
}


/** First launch: "Want a quick look at how YaDone works?" Yes opens the user guide, No goes straight to the app. */
@Composable
fun WelcomeGuideDialog(onYes: () -> Unit, onNo: () -> Unit, onRestore: () -> Unit = {}) {
    GameDialog(onNo) {
        DialogTitle("Welcome to YaDone")
        Spacer(Modifier.height(8.dp))
        Text("Want a quick look at how it works? The user guide shows how to add tasks, pin them to places and " +
            "what happens when an alert rings.", fontSize = 15.sp, color = Ui.Text)
        Spacer(Modifier.height(6.dp))
        Text("You can open it any time from the ⓘ button on the left.", fontSize = 13.sp, color = Ui.Muted)
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("No", onNo, Modifier.weight(1f), dark = false)
            BigButton("Yes", onYes, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        Text("Used YaDone before?  I HAVE A BACKUP", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Ui.Pink,
            modifier = Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(50)).bouncyClick(onClick = onRestore)
                .padding(horizontal = 12.dp, vertical = 8.dp))
    }
}
