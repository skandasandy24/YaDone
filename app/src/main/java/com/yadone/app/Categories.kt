package com.yadone.app

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A category the user made: shown as an icon on the Tasks screen's left bar. */
data class Category(val id: String, val name: String, val iconKey: String, val color: Long) {
    val label: String get() = name
    fun icon(): ImageVector = CatIcons.byKey[iconKey] ?: Icons.Filled.Star
    fun color(): Color = Color(color)

    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("icon", iconKey).put("color", color)

    companion object {
        fun fromJson(o: JSONObject) = Category(o.getString("id"), o.optString("name", "Tasks"), o.optString("icon", "star"), o.optLong("color", 0xFFFF4F9A))
        /** Look used for tasks with no category. */
        val NONE = Category("", "Tasks", "story", 0xFFFF4F9A)
    }
}

/** Icons the app can give a category, and the words that pick each one. */
object CatIcons {
    private data class E(val key: String, val icon: ImageVector, val words: List<String>)

    private val ALL = listOf(
        E("story", Icons.AutoMirrored.Filled.MenuBook, listOf("task", "mission", "story", "main", "todo", "to do", "general", "book", "read", "reading", "novel")),
        E("money", Icons.Filled.Savings, listOf("bill", "bills", "money", "pay", "payment", "bank", "rent", "emi", "loan", "tax", "finance", "salary", "invest", "budget", "cash", "upi")),
        E("gym", Icons.Filled.FitnessCenter, listOf("gym", "fitness", "workout", "exercise", "weights", "training", "muscle")),
        E("run", Icons.AutoMirrored.Filled.DirectionsRun, listOf("run", "running", "jog", "walk", "cardio", "marathon", "steps")),
        E("sport", Icons.Filled.SportsCricket, listOf("cricket", "football", "sport", "sports", "match", "badminton", "tennis", "game day")),
        E("home", Icons.Filled.Home, listOf("home", "house", "chores", "clean", "cleaning", "room", "flat", "household")),
        E("food", Icons.Filled.Restaurant, listOf("food", "eat", "dinner", "lunch", "breakfast", "restaurant", "meal", "cook", "cooking", "recipe", "biryani")),
        E("coffee", Icons.Filled.LocalCafe, listOf("coffee", "cafe", "tea", "chai")),
        E("shop", Icons.Filled.ShoppingCart, listOf("shop", "shopping", "buy", "grocery", "groceries", "market", "mall", "order", "amazon", "store")),
        E("clothes", Icons.Filled.Checkroom, listOf("clothes", "outfit", "fashion", "dress", "shirt", "wardrobe", "tailor")),
        E("laundry", Icons.Filled.LocalLaundryService, listOf("laundry", "wash", "ironing", "dry clean")),
        E("car", Icons.Filled.DirectionsCar, listOf("car", "drive", "driving", "vehicle", "service", "petrol", "fuel", "garage")),
        E("bike", Icons.Filled.TwoWheeler, listOf("bike", "scooter", "motorcycle", "ride")),
        E("travel", Icons.Filled.Luggage, listOf("travel", "trip", "vacation", "holiday", "tour", "packing")),
        E("flight", Icons.Filled.Flight, listOf("flight", "airport", "fly", "plane")),
        E("train", Icons.Filled.Train, listOf("train", "railway", "metro", "station")),
        E("work", Icons.Filled.Work, listOf("work", "office", "job", "meeting", "client", "boss", "career", "business", "interview")),
        E("study", Icons.Filled.School, listOf("study", "college", "school", "exam", "class", "lecture", "homework", "assignment", "university", "course")),
        E("code", Icons.Filled.Laptop, listOf("code", "coding", "project", "laptop", "computer", "dev", "programming", "website", "app")),
        E("health", Icons.Filled.LocalHospital, listOf("health", "doctor", "hospital", "clinic", "checkup", "dentist")),
        E("medicine", Icons.Filled.Medication, listOf("medicine", "pill", "pills", "tablet", "meds", "pharmacy")),
        E("water", Icons.Filled.WaterDrop, listOf("water", "drink", "hydrate")),
        E("sleep", Icons.Filled.Bedtime, listOf("sleep", "bed", "night", "rest", "nap")),
        E("people", Icons.Filled.Person, listOf("people", "person", "friend", "friends", "social", "meet")),
        E("family", Icons.Filled.FamilyRestroom, listOf("family", "mom", "mum", "dad", "parents", "sister", "brother", "kids", "grandma", "grandpa")),
        E("love", Icons.Filled.Favorite, listOf("love", "date", "girlfriend", "boyfriend", "wife", "husband", "partner", "anniversary")),
        E("call", Icons.Filled.Call, listOf("call", "phone", "contact", "ring")),
        E("mail", Icons.Filled.Email, listOf("mail", "email", "letter", "post", "courier", "parcel", "package", "delivery")),
        E("party", Icons.Filled.Cake, listOf("birthday", "party", "celebration", "cake", "wedding", "festival")),
        E("gift", Icons.Filled.CardGiftcard, listOf("gift", "gifts", "present")),
        E("pet", Icons.Filled.Pets, listOf("pet", "pets", "dog", "cat", "puppy", "vet")),
        E("plant", Icons.Filled.LocalFlorist, listOf("plant", "plants", "garden", "gardening", "flowers")),
        E("music", Icons.Filled.MusicNote, listOf("music", "song", "guitar", "piano", "practice", "band", "sing")),
        E("game", Icons.Filled.SportsEsports, listOf("game", "gaming", "play", "playstation", "xbox", "console", "stream")),
        E("movie", Icons.Filled.Movie, listOf("movie", "movies", "film", "cinema", "show", "series", "netflix")),
        E("photo", Icons.Filled.PhotoCamera, listOf("photo", "photos", "camera", "shoot", "video", "edit", "editing", "youtube", "content")),
        E("pray", Icons.Filled.TempleHindu, listOf("temple", "pray", "prayer", "pooja", "puja", "god", "church", "mosque", "worship")),
        E("repair", Icons.Filled.Build, listOf("fix", "repair", "build", "tools", "plumber", "electrician", "maintenance")),
        E("docs", Icons.Filled.Description, listOf("document", "documents", "form", "forms", "paperwork", "passport", "license", "aadhaar", "pan")),
        E("heist", Icons.Filled.Diamond, listOf("heist", "score", "big job", "jewelry", "jewellery", "gold")),
        E("search", Icons.Filled.Search, listOf("errand", "errands", "find", "search", "look", "pickup", "pick up", "collect")),
        E("bank", Icons.Filled.AccountBalance, listOf("bank", "banking", "atm", "deposit", "withdraw", "account")),
        E("card", Icons.Filled.CreditCard, listOf("card", "credit", "credit card", "subscription", "subscriptions", "renewal")),
        E("receipt", Icons.Filled.ReceiptLong, listOf("receipt", "receipts", "invoice", "invoices", "expense", "expenses", "accounts")),
        E("stocks", Icons.Filled.TrendingUp, listOf("stocks", "stock", "trading", "shares", "crypto", "mutual fund", "sip", "portfolio")),
        E("bag", Icons.Filled.ShoppingBag, listOf("bag", "bags", "purchase", "purchases", "wishlist", "sale", "deals")),
        E("grocery", Icons.Filled.LocalGroceryStore, listOf("vegetables", "veggies", "fruits", "supermarket", "kirana", "milk")),
        E("kitchen", Icons.Filled.Kitchen, listOf("kitchen", "fridge", "dishes", "utensils", "meal prep")),
        E("pizza", Icons.Filled.LocalPizza, listOf("pizza", "takeout", "takeaway", "swiggy", "zomato")),
        E("fastfood", Icons.Filled.Fastfood, listOf("burger", "snack", "snacks", "fast food", "junk")),
        E("drinks", Icons.Filled.LocalBar, listOf("drinks", "bar", "pub", "beer", "club", "night out", "nightlife")),
        E("dessert", Icons.Filled.Icecream, listOf("dessert", "ice cream", "sweets", "sweet", "chocolate")),
        E("bakery", Icons.Filled.BakeryDining, listOf("bakery", "bread", "bake", "baking")),
        E("bath", Icons.Filled.Bathtub, listOf("bath", "bathroom", "shower", "toilet")),
        E("cleaning", Icons.Filled.CleaningServices, listOf("tidy", "dust", "sweep", "mop", "vacuum", "declutter")),
        E("trash", Icons.Filled.Delete, listOf("trash", "garbage", "bin", "dustbin", "waste")),
        E("recycle", Icons.Filled.Recycling, listOf("recycle", "recycling", "eco", "green")),
        E("furniture", Icons.Filled.Chair, listOf("furniture", "sofa", "chair", "decor", "interior")),
        E("rent", Icons.Filled.Apartment, listOf("apartment", "landlord", "society", "maintenance fee", "hostel", "pg")),
        E("moving", Icons.Filled.LocalShipping, listOf("moving", "shift", "shifting", "relocate", "truck", "shipping", "transport")),
        E("power", Icons.Filled.ElectricBolt, listOf("electricity", "current bill", "power", "power bill", "eb", "charge", "charging")),
        E("wifi", Icons.Filled.Wifi, listOf("wifi", "internet", "broadband", "router", "network")),
        E("mobile", Icons.Filled.PhoneAndroid, listOf("mobile", "recharge", "sim", "phone bill", "smartphone")),
        E("tv", Icons.Filled.Tv, listOf("tv", "television", "dth", "cable", "watch")),
        E("fuel", Icons.Filled.LocalGasStation, listOf("petrol", "diesel", "fuel", "gas", "bunk", "cng")),
        E("taxi", Icons.Filled.LocalTaxi, listOf("taxi", "cab", "uber", "ola", "auto", "rapido")),
        E("bus", Icons.Filled.DirectionsBus, listOf("bus", "commute", "transit", "shuttle")),
        E("cycle", Icons.Filled.DirectionsBike, listOf("cycle", "cycling", "bicycle")),
        E("motorsport", Icons.Filled.SportsMotorsports, listOf("racing", "race", "motorsport", "helmet", "track day")),
        E("hotel", Icons.Filled.Hotel, listOf("hotel", "stay", "booking", "airbnb", "check in", "resort")),
        E("beach", Icons.Filled.BeachAccess, listOf("beach", "sea", "sun", "summer", "goa")),
        E("boat", Icons.Filled.Sailing, listOf("boat", "sailing", "cruise", "ferry", "yacht")),
        E("hike", Icons.Filled.Hiking, listOf("hike", "hiking", "trek", "trekking", "climb", "mountain", "camping")),
        E("park", Icons.Filled.Park, listOf("park", "nature", "outdoor", "outdoors", "picnic", "tree", "trees")),
        E("farm", Icons.Filled.Agriculture, listOf("farm", "farming", "field", "tractor", "crops", "village")),
        E("map", Icons.Filled.Map, listOf("map", "route", "directions", "navigation", "explore", "visit", "places")),
        E("swim", Icons.Filled.Pool, listOf("swim", "swimming", "pool")),
        E("yoga", Icons.Filled.SelfImprovement, listOf("yoga", "meditate", "meditation", "mindfulness", "breathe", "calm")),
        E("selfcare", Icons.Filled.Spa, listOf("self care", "selfcare", "spa", "massage", "relax", "wellness")),
        E("salon", Icons.Filled.ContentCut, listOf("haircut", "hair", "salon", "barber", "trim", "shave", "beard")),
        E("skin", Icons.Filled.Face, listOf("skin", "skincare", "face", "makeup", "grooming", "beauty")),
        E("heart", Icons.Filled.MonitorHeart, listOf("bp", "blood pressure", "heart", "sugar", "diabetes", "vitals")),
        E("vaccine", Icons.Filled.Vaccines, listOf("vaccine", "injection", "shot", "dose", "insulin")),
        E("mind", Icons.Filled.Psychology, listOf("mind", "mental", "therapy", "therapist", "focus", "habit", "habits")),
        E("diet", Icons.Filled.Restaurant, listOf("diet", "nutrition", "protein", "calories", "fasting")),
        E("soccer", Icons.Filled.SportsSoccer, listOf("soccer", "futsal", "turf")),
        E("basketball", Icons.Filled.SportsBasketball, listOf("basketball", "hoops", "court")),
        E("tennis", Icons.Filled.SportsTennis, listOf("tennis", "squash", "pickleball", "table tennis")),
        E("trophy", Icons.Filled.EmojiEvents, listOf("trophy", "win", "challenge", "competition", "tournament", "achievement")),
        E("baby", Icons.Filled.ChildCare, listOf("baby", "child", "children", "daycare", "nanny", "kid")),
        E("elder", Icons.Filled.Elderly, listOf("elder", "elders", "grandparents", "old age")),
        E("team", Icons.Filled.Groups, listOf("team", "group", "squad", "crew", "club meeting", "community", "gang")),
        E("deal", Icons.Filled.Handshake, listOf("deal", "deals", "contract", "negotiate", "partnership", "sales")),
        E("marketing", Icons.Filled.Campaign, listOf("marketing", "promote", "promotion", "ads", "announcement", "social media", "instagram", "post")),
        E("shop2", Icons.Filled.Storefront, listOf("business", "startup", "store front", "customers", "shopkeeper")),
        E("stock", Icons.Filled.Inventory, listOf("inventory", "stock check", "supplies", "warehouse")),
        E("event", Icons.Filled.Event, listOf("event", "events", "appointment", "schedule", "calendar", "deadline", "due")),
        E("alarm", Icons.Filled.Alarm, listOf("alarm", "wake", "wake up", "morning", "routine")),
        E("celebrate", Icons.Filled.Celebration, listOf("celebrate", "festival", "diwali", "sankranti", "christmas", "eid", "holi", "new year")),
        E("checklist", Icons.Filled.Checklist, listOf("checklist", "list", "daily", "weekly", "plan", "planning", "chores list")),
        E("idea", Icons.Filled.Lightbulb, listOf("idea", "ideas", "brainstorm", "think", "creative")),
        E("security", Icons.Filled.Lock, listOf("password", "passwords", "security", "lock", "privacy", "backup")),
        E("key", Icons.Filled.Key, listOf("key", "keys", "locker", "spare key")),
        E("legal", Icons.Filled.Gavel, listOf("legal", "lawyer", "court", "case", "law", "notary", "police")),
        E("construction", Icons.Filled.Construction, listOf("construction", "renovation", "site", "contractor", "builder")),
        E("handyman", Icons.Filled.Handyman, listOf("handyman", "diy", "install", "assemble")),
        E("plumbing", Icons.Filled.Plumbing, listOf("plumbing", "leak", "pipe", "tap", "water tank")),
        E("art", Icons.Filled.Palette, listOf("art", "draw", "drawing", "paint", "painting", "sketch", "design")),
        E("brush", Icons.Filled.Brush, listOf("brush", "craft", "crafts", "colour", "color")),
        E("podcast", Icons.Filled.Mic, listOf("podcast", "record", "recording", "voice", "speech", "talk", "presentation")),
        E("listen", Icons.Filled.Headphones, listOf("listen", "audiobook", "headphones", "playlist", "spotify")),
        E("language", Icons.Filled.Translate, listOf("language", "languages", "english", "hindi", "telugu", "spanish", "french", "german", "japanese", "duolingo")),
        E("science", Icons.Filled.Science, listOf("science", "lab", "chemistry", "physics", "biology", "experiment", "research")),
        E("math", Icons.Filled.Calculate, listOf("math", "maths", "calculate", "accounts exam", "numbers")),
        E("books", Icons.Filled.AutoStories, listOf("books", "library", "library book", "notes", "revision", "journal", "diary")),
        E("news", Icons.Filled.Newspaper, listOf("news", "newspaper", "magazine", "article", "blog")),
        E("rocket", Icons.Filled.RocketLaunch, listOf("launch", "release", "ship", "rocket", "side project", "hustle")),
        E("charity", Icons.Filled.VolunteerActivism, listOf("charity", "donate", "donation", "volunteer", "help", "ngo")),
        E("mosque", Icons.Filled.Mosque, listOf("mosque", "namaz", "masjid")),
        E("church", Icons.Filled.Church, listOf("church", "mass", "sunday service")),
        E("toys", Icons.Filled.Toys, listOf("toys", "toy", "kids play")),
        E("flag", Icons.Filled.Flag, listOf("milestone", "target", "finish", "flag", "mission")),
        E("video", Icons.Filled.Videocam, listOf("video call", "zoom", "meet call", "webinar", "vlog", "film shoot")),
        E("smokefree", Icons.Filled.SmokeFree, listOf("quit", "quit smoking", "no smoking", "sober", "detox")),
        E("star", Icons.Filled.Star, listOf("important", "goal", "goals", "dream", "special", "priority")),
    )

    val byKey: Map<String, ImageVector> = ALL.associate { it.key to it.icon }
    val keys: List<String> = ALL.map { it.key }

    /** Picks the icon whose words best match the category name (whole words first, then partial). */
    fun pick(name: String): String {
        val n = name.lowercase().trim()
        if (n.isBlank()) return "star"
        val words = n.split(Regex("[^a-z0-9']+")).filter { it.isNotBlank() }
        ALL.firstOrNull { e -> e.words.any { w -> if (w.contains(' ')) n.contains(w) else w in words } }?.let { return it.key }
        ALL.firstOrNull { e -> e.words.any { w -> words.any { it.length >= 3 && (it.startsWith(w) || w.startsWith(it)) } } }?.let { return it.key }
        return "star"
    }
}

object CategoryStore {
    val flow = MutableStateFlow<List<Category>>(emptyList())
    private var loaded = false
    private fun file(c: Context) = File(c.filesDir, "categories.json")

    @Synchronized
    fun all(c: Context): List<Category> {
        if (!loaded) {
            flow.value = runCatching {
                val a = JSONArray(file(c).readText())
                (0 until a.length()).map { Category.fromJson(a.getJSONObject(it)) }
            }.getOrDefault(emptyList())
            loaded = true
        }
        return flow.value
    }

    /** Look-up from the loaded list (call [all] once at start-up). */
    fun find(id: String?): Category = flow.value.find { it.id == id } ?: Category.NONE

    @Synchronized
    fun save(c: Context, cat: Category) = write(c, all(c).filter { it.id != cat.id } .let { old ->
        val i = all(c).indexOfFirst { it.id == cat.id }
        if (i >= 0) all(c).map { if (it.id == cat.id) cat else it } else old + cat
    })

    @Synchronized
    fun delete(c: Context, id: String) {
        write(c, all(c).filter { it.id != id })
        ReminderStore.all(c).filter { it.catId == id }.forEach { ReminderStore.save(c, it.copy(catId = null)) }
    }

    private fun write(c: Context, list: List<Category>) {
        val a = JSONArray()
        list.forEach { a.put(it.toJson()) }
        file(c).writeText(a.toString())
        flow.value = list
        Widgets.refresh(c)
    }
}
