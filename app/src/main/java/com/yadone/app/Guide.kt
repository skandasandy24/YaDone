package com.yadone.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class GuideItem(val icon: ImageVector, val title: String, val body: String)
private data class GuideSection(val name: String, val items: List<GuideItem>)

private val GUIDE = listOf(
    GuideSection("THE MAP", listOf(
        GuideItem(Icons.Filled.Map, "Your area, live",
            "The home screen is a live map of where you are. Pinch to zoom, drag to move, twist with two fingers to rotate and drag up with two fingers to tilt."),
        GuideItem(Icons.Filled.Place, "Task pins",
            "The map only shows your active task: the one you picked from the Tasks screen. If it has a place, its pin and a pink route appear. A multi-location task also shows its other places as numbered circles, green once visited. Urgent tasks are gold."),
        GuideItem(Icons.Filled.Navigation, "You",
            "The white arrow is you. It turns with the direction you're heading."),
        GuideItem(Icons.Filled.Flag, "Counters (top right)",
            "DONE is tasks finished, LEFT is tasks still open, and LATE appears when a task's time has passed without it being done. For repeating tasks these count today only."),
    )),
    GuideSection("MAP BUTTONS", listOf(
        GuideItem(Icons.Filled.MyLocation, "Recenter", "Jumps the map back to you."),
        GuideItem(Icons.Filled.ViewInAr, "3D view", "Tilts the map so buildings stand up. Tap again for the flat view."),
        GuideItem(Icons.Filled.AddLocationAlt, "Add marker",
            "Tap it, then tap the map where the task is. A new task opens with that place already filled in. Long-pressing anywhere on the map does the same."),
        GuideItem(Icons.Filled.Storefront, "Spots (top left, under Tasks)", "Finds restaurants, cafés, fast food, petrol bunks, supermarkets, malls and clothing stores near you. Pick a kind, choose 3, 5, 10 or 15 km, and tap a place to set it as your waypoint. The gray icons on the map are the same places."),
        GuideItem(Icons.Filled.Close, "Waypoint", "The pink box at the top shows where you're heading and how far it is. Tap × on it to clear the waypoint."),
        GuideItem(Icons.AutoMirrored.Filled.MenuBook, "Tasks (top left)", "Opens the Tasks screen on the person you last picked (ME to start)."),
    )),
    GuideSection("THE TASKS SCREEN: LEFT BAR", listOf(
        GuideItem(Icons.Filled.Navigation, "Arrow", "Goes back to the map."),
        GuideItem(Icons.Filled.Person, "People",
            "ME is your own tasks. Below it are the characters who give you tasks, as initials badges in their colour. One is always picked: tap a character to see their tasks. Long-press a character to rename, recolour or delete them."),
        GuideItem(Icons.Filled.PersonAdd, "New character", "Adds a person who gives you tasks: a name and a colour. Their badge uses the first two letters of the name, or the first letters of the first two words."),
        GuideItem(Icons.Filled.Star, "Lit, dimmed and gold diamonds",
            "A gold diamond and a lavender bar mean that person has open tasks. A dimmed badge means they have none right now. The pink bar marks who you're looking at."),
        GuideItem(Icons.Filled.MusicNote, "Sound", "Turns the app's music and button sounds on or off. They play at your media volume. Task alerts ring either way."),
        GuideItem(Icons.Filled.Info, "i", "Opens this guide."),
        GuideItem(Icons.Filled.Settings, "App window (gear)",
            "Version and updates, your backups, buttons to add widgets, and two settings. Look: Auto (light look from 6 am, night look from 5 pm), or always Day or always Night. Silent mode: Ring anyway (alerts ring at alarm volume even on silent) or Stay quiet (on silent, alerts show without sound)."),
    )),
    GuideSection("THE TASK LIST", listOf(
        GuideItem(Icons.Filled.List, "Categories",
            "Each person's tasks are grouped by category (Gym, Bills, College...), in time order: earliest first, done ones at the bottom. Tap a category heading to fold it; tap its + to add a task there; long-press it to edit the category. Tasks without one sit under OTHER. Make categories in New task: the app picks a matching icon."),
        GuideItem(Icons.Filled.TouchApp, "Tap a task",
            "Opens its card. If it has a place, the map flies there and draws the route; otherwise the card opens over the list."),
        GuideItem(Icons.Filled.Edit, "Long-press a task", "Opens it to edit: change anything about the task, or delete it. This is the only place to edit a task."),
        GuideItem(Icons.Filled.TaskAlt, "Completed", "Finished and failed tasks. Replay puts a one-off task back; if its time is over, you pick a new one. Repeating tasks show up for the day you finished or skipped them and start fresh on their next day."),
        GuideItem(Icons.Filled.Bookmark, "Your places", "Your own map places (Office, Barber...). Jump to one, start a task there or edit it."),
    )),
    GuideSection("THE TASK CARD", listOf(
        GuideItem(Icons.Filled.Check, "Done", "Marks the task complete and plays the TASK COMPLETE banner. Checklists finish when you tick the last item. Place tasks have no Done: the card says how close you need to get, and they finish by themselves when you're there. Finishing a repeating task early means it won't ring that day. Tapped Done by mistake? Open the card again and tap Not done yet."),
        GuideItem(Icons.Filled.Snooze, "Snooze", "Alerts you again in 10 minutes."),
        GuideItem(Icons.Filled.Close, "Skip", "Gives up on the task. It shows as TASK FAILED. A repeating task is skipped for today only and comes back on its next day. Main missions can't be skipped."),
        GuideItem(Icons.Filled.Navigation, "Set destination", "Draws the route from you to the task on the map, with the distance left. From an alert it opens the app straight on the route."),
        GuideItem(Icons.Filled.AddLocationAlt, "Your places", "Long-press the map (or ADD MARKER) and pick Save a place here. Give it your own name (Office, Barber...); the icon is picked from the name and you choose the colour. Places show on the map as icons, with names when you zoom in. Tap one to route there, start a task there or edit it. LEGEND lists them all."),
    )),
    GuideSection("MAKING A TASK", listOf(
        GuideItem(Icons.Filled.TaskAlt, "Task type: Normal",
            "Rings at its time, no place needed. You set how long it takes and the app checks whether you finished."),
        GuideItem(Icons.Filled.Checklist, "Task type: Checklist",
            "A list of up to 30 small things, like shopping. Tick them on the task card or on the alert; ticking the last one completes the task."),
        GuideItem(Icons.Filled.DirectionsRun, "Task type: Leave on time",
            "Set when you must be there, the place, how you travel (walk, bike or car) and time to get ready. The phone rings when it's time to leave. It checks the trip from where you are again and again as the time gets closer. It can't see live traffic, so it adds some extra. Getting there completes the task."),
        GuideItem(Icons.Filled.Place, "Task type: Location",
            "One place to go to. It finishes by itself when you get there, unless you choose Just ring."),
        GuideItem(Icons.Filled.Route, "Task type: Multi-location",
            "One task with 2 to 10 places, like bank, then pharmacy, then market. Use the up arrow to change the order. The route leads to the next place, each one is ticked off when you arrive (any order works), and the last one completes the task."),
        GuideItem(Icons.Filled.Title, "Title and details",
            "The title is what shows in the list and on the alert. Details show under it on the task card."),
        GuideItem(Icons.Filled.Search, "Place",
            "For Location, Multi-location and Leave on time tasks. Tap to open the list: search your places (with their icons) or the map as you type, or use My location. Tap the bookmark to save a new spot as one of your places."),
        GuideItem(Icons.Filled.NotificationsActive, "Mark as completed",
            "Every task rings at its time. For a Location task you choose: Just ring (you say whether it got done), When I get there (done by itself when you're there, from the task's time on; being there earlier doesn't count), or Time or arrival (done at whichever comes first). Choose how close counts as there: anything from 50 m to 5 km."),
        GuideItem(Icons.Filled.Repeat, "Repeat", "Once, every day, Monday to Friday, or every week."),
        GuideItem(Icons.Filled.Category, "Category and main mission",
            "Category sets the icon and the heading the task sits under. Turn on Main mission for the important ones: they get a gold diamond, turn gold on the map and the alert, and can't be skipped. Lists stay in time order either way."),
        GuideItem(Icons.Filled.Person, "Given by",
            "When you make a task, the app asks who gave it to you: pick Me for your own tasks, one of your characters, or make a new character with a name and colour. Their initials badge shows on the task. Starting a task from inside a person's page fills them in for you."),
        GuideItem(Icons.Filled.MusicNote, "Alert sound",
            "Ten tones, from Wind Chimes to Eerie. Tap the play button to listen, tap a row to choose it. Test alert in 5 seconds shows the real alert."),
        GuideItem(Icons.Filled.Replay, "If I miss the alert", "Choose whether it alerts again, and after how long."),
    )),
    GuideSection("WHEN A TASK IS DUE", listOf(
        GuideItem(Icons.Filled.Fullscreen, "Full-screen alert",
            "The phone lights up with the task over the lock screen, with the alert tune playing. Tap SILENCE to stop the sound, then Time needed, Snooze or (side tasks only) Skip. There is no Done on an alert. If two tasks are due at the same minute, the second rings right after the first. If the phone was off at a task's time, it rings when you switch it on."),
        GuideItem(Icons.Filled.Timer, "Time needed",
            "Set how long the task will take you (seconds, minutes or hours) and tap Start. The app remembers your last time for each task. The card shows IN PROGRESS with the check-in time. Tasks that finish on arrival don't have this: getting there completes them."),
        GuideItem(Icons.Filled.HelpOutline, "Did you finish it?",
            "When the time is up, the phone rings again with the task's tone and asks. Yes, passed completes it; No, failed fails it. If you miss it, the question waits in your notifications with Yes and No buttons."),
        GuideItem(Icons.Filled.Notifications, "Notification",
            "If you're using the phone, it appears as a banner at the top with Silence, Time needed and Snooze buttons. Whether it makes a sound on silent is up to the Silent mode setting in the App window."),
        GuideItem(Icons.Filled.PinDrop, "Done on arrival",
            "Tasks set to When I get there or Time or arrival complete themselves when you come within the distance you chose for them, even with the app closed, and show MISSION COMPLETE. When I get there and Multi-location count only from the task's time: if you're already there when it rings, it completes then. This needs location set to Allow all the time."),
    )),
    GuideSection("HOME SCREEN WIDGETS", listOf(
        GuideItem(Icons.Filled.Widgets, "Adding one",
            "Long-press an empty spot on your home screen, choose Widgets, then YaDone. Or open the App window (gear) and tap the one you want. Hold a widget to resize it. They follow the app's day and night look."),
        GuideItem(Icons.Filled.Event, "Upcoming task",
            "The next task, when it rings and where. A Leave on time task shows when to leave. Tap it to open the task. If other tasks are late, the red number opens them."),
        GuideItem(Icons.Filled.Checklist, "Today's tasks",
            "Everything for today in time order, done ones at the bottom, plus older tasks that are still open. Tap a task to open it, tick checklist items right there, and tap + for a new task."),
        GuideItem(Icons.Filled.Person, "Characters",
            "You and your characters with how many tasks each has open. Tap one to open their tasks. The buttons add a character or a task."),
    )),
    GuideSection("SETUP", listOf(
        GuideItem(Icons.Filled.Settings, "If alerts don't arrive",
            "A gold notice at the top of the list means a setting is off. Tap it and allow: notifications, full-screen alerts, exact alarms, no battery limits, location and location all the time."),
    )),
)

/** Full-screen user guide, opened from the i button on the left bar. */
@Composable
fun UserGuide(onClose: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(if (DayNight.day) Ui.Sheet else Ui.Screen.copy(alpha = 0.97f))
            .clickable(remember { MutableInteractionSource() }, null) {}
    ) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 40.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("USER GUIDE", fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 44.sp, color = Ui.Text,
                        modifier = Modifier.weight(1f))
                    Box(Modifier.size(44.dp).bouncyClick(CircleShape, onClick = onClose).border(2.dp, Ui.Text, CircleShape),
                        contentAlignment = Alignment.Center) { Icon(Icons.Filled.Close, "Close", tint = Ui.Text) }
                }
                Box(Modifier.padding(top = 4.dp).width(120.dp).height(4.dp).background(Ui.Pink))
                Spacer(Modifier.height(8.dp))
                Text("Every task is a mission on your own map. Here's what everything does.", color = Ui.Muted, fontSize = 16.sp)
            }
            GUIDE.forEach { sec ->
                item(key = sec.name) {
                    Text(sec.name, fontFamily = Cond, fontWeight = FontWeight.Bold, fontSize = 26.sp, color = Ui.GoldText,
                        modifier = Modifier.padding(top = 26.dp, bottom = 4.dp))
                }
                items(sec.items, key = { sec.name + it.title }) { g ->
                    Column {
                        Row(Modifier.padding(vertical = 10.dp)) {
                            Box(Modifier.size(36.dp).background(Ui.Chip, RoundedCornerShape(3.dp)), contentAlignment = Alignment.Center) {
                                Icon(g.icon, null, tint = Ui.Text, modifier = Modifier.size(22.dp))
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(g.title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ui.Text)
                                Spacer(Modifier.height(2.dp))
                                Text(g.body, fontSize = 15.sp, lineHeight = 21.sp, color = Ui.Body)
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Ui.hair(0x22)))
                    }
                }
            }
            item {
                Spacer(Modifier.height(24.dp))
                BigButton("Got it", onClose)
            }
        }
    }
}
