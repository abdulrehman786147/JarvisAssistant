package com.jarvis.assistant.data

/**
 * Common Play Store apps and their package ids, used for direct Play Store
 * detail pages. Any app not listed still works through Play Store search.
 */
object PlayStoreCatalog {

    private val knownApps: List<Pair<String, String>> = listOf(
        "free fire max" to "com.dts.freefiremax",
        "free fire" to "com.dts.freefireth",
        "freefire" to "com.dts.freefireth",
        "ff max" to "com.dts.freefiremax",
        "pubg mobile" to "com.tencent.ig",
        "bgmi" to "com.pubg.imobile",
        "battlegrounds mobile india" to "com.pubg.imobile",
        "call of duty mobile" to "com.activision.callofduty.shooter",
        "cod mobile" to "com.activision.callofduty.shooter",
        "clash of clans" to "com.supercell.clashofclans",
        "clash royale" to "com.supercell.clashroyale",
        "candy crush" to "com.king.candycrushsaga",
        "subway surfers" to "com.kiloo.subwaysurf",
        "temple run 2" to "com.imangi.templerun2",
        "ludo king" to "com.ludo.king",
        "8 ball pool" to "com.miniclip.eightballpool",
        "pokemon go" to "com.nianticlabs.pokemongo",
        "among us" to "com.innersloth.spacemafia",
        "minecraft" to "com.mojang.minecraftpe",
        "roblox" to "com.roblox.client",
        "fortnite" to "com.epicgames.fortnite",
        "asphalt 9" to "com.gameloft.android.ANMP.GloftA9HM",
        "whatsapp business" to "com.whatsapp.w4b",
        "whatsapp" to "com.whatsapp",
        "instagram" to "com.instagram.android",
        "threads" to "com.instagram.barcelona",
        "youtube" to "com.google.android.youtube",
        "youtube music" to "com.google.android.apps.youtube.music",
        "facebook" to "com.facebook.katana",
        "facebook lite" to "com.facebook.lite",
        "messenger" to "com.facebook.orca",
        "chrome" to "com.android.chrome",
        "google maps" to "com.google.android.apps.maps",
        "gmail" to "com.google.android.gm",
        "google photos" to "com.google.android.apps.photos",
        "google drive" to "com.google.android.apps.docs",
        "google pay" to "com.google.android.apps.nbu.paisa.user",
        "gpay" to "com.google.android.apps.nbu.paisa.user",
        "google meet" to "com.google.android.apps.meetings",
        "telegram" to "org.telegram.messenger",
        "snapchat" to "com.snapchat.android",
        "spotify" to "com.spotify.music",
        "netflix" to "com.netflix.mediaclient",
        "prime video" to "com.amazon.avod.thirdpartyclient",
        "disney+ hotstar" to "in.startv.hotstar",
        "hotstar" to "in.startv.hotstar",
        "jiocinema" to "com.jio.media.ondemand",
        "jiosaavn" to "com.jio.media.jiobeats",
        "gaana" to "com.gaana",
        "mx player" to "com.mxtech.videoplayer.ad",
        "vlc" to "org.videolan.vlc",
        "tiktok" to "com.zhiliaoapp.musically",
        "capcut" to "com.lemon.lvoverseas",
        "canva" to "com.canva.editor",
        "picsart" to "com.picsart.studio",
        "pinterest" to "com.pinterest",
        "linkedin" to "com.linkedin.android",
        "twitter" to "com.twitter.android",
        "reddit" to "com.reddit.frontpage",
        "discord" to "com.discord",
        "twitch" to "tv.twitch.android.app",
        "zoom" to "us.zoom.videomeetings",
        "chatgpt" to "com.openai.chatgpt",
        "truecaller" to "com.truecaller",
        "sharechat" to "in.mohalla.sharechat",
        "imo" to "org.telegram.messenger.web",
        "paytm" to "net.one97.paytm",
        "phonepe" to "com.phonepe.app",
        "amazon" to "in.amazon.mShop.android.shopping",
        "flipkart" to "com.flipkart.android",
        "myntra" to "com.myntra.android",
        "meesho" to "com.meesho.supply",
        "nykaa" to "com.fsn.nds",
        "zomato" to "com.application.zomato",
        "swiggy" to "in.swiggy.android",
        "uber" to "com.ubercab",
        "ola" to "com.olacabs.customer",
        "rapido" to "com.rapido.passenger",
        "play store" to "com.android.vending",
        "google play store" to "com.android.vending"
    ).sortedByDescending { it.first.length }

    /** Direct package id for a known app name, or a package-like string itself. */
    fun packageFor(appName: String?): String? {
        val q = appName?.trim()?.lowercase().orEmpty()
        if (q.isBlank()) return null
        if (Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$").matches(q)) return q
        knownApps.firstOrNull { it.first == q }?.let { return it.second }
        // "free fire max" should win over "free fire"; list is longest-first.
        return knownApps.firstOrNull { q.contains(it.first) || it.first.contains(q) }?.second
    }

    /** Finds a known app name mentioned in free text (Roman Urdu/English). */
    fun extractKnownApp(text: String): String? {
        val lower = text.lowercase()
        for ((name, pkg) in knownApps) {
            // "Play Store" is where we install from, never the app to install.
            if (pkg == "com.android.vending") continue
            if (name.length >= 3 && Regex("(^|[^a-z0-9])${Regex.escape(name)}([^a-z0-9]|$)").containsMatchIn(lower)) {
                return canonicalName(name)
            }
        }
        return null
    }

    /** For display: "free fire" -> "Free Fire", preserving MAX etc. */
    fun canonicalName(name: String): String {
        val trimmed = name.trim()
        if (trimmed.equals("freefire", ignoreCase = true)) return "Free Fire"
        if (trimmed.equals("ff", ignoreCase = true)) return "Free Fire"
        return trimmed.split(" ")
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                when (part.lowercase()) {
                    "max" -> "MAX"
                    "ff" -> "FF"
                    "pubg" -> "PUBG"
                    "bgmi" -> "BGMI"
                    "cod" -> "COD"
                    "gpay" -> "GPay"
                    "ai" -> "AI"
                    else -> part.replaceFirstChar { it.uppercase() }
                }
            }
    }
}
