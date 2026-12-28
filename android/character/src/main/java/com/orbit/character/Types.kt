package com.orbit.character

/** What Puffy is doing because of a real event or the clock. [act] is its script's name. */
enum class Mood(val label: String, internal val act: String, val line: String) {
    HELLO("Hello", "hello", "You're back! You're back!"),
    IDLE("Hanging out", "idle", "Anyone want to play?"),
    WORK("Working", "work", "Tap tap tap. Very busy."),
    NEED("Needs you", "need", "Woof! Claude needs you!"),
    DONE("Celebrating", "done", "We did it! Zoomies!"),
    ERROR("Oh no", "error", "Uh-oh. I can't look."),
    WATER("Water break", "water", "Lap lap lap. Your turn!"),
    CRICKET("Match day", "cricket", "Bowl it! I'm ready!"),
    GAME("Gaming", "game", "Do not disturb. Boss level."),
    MUSIC("Music", "music", "This is my song!"),
    LOVE("Belly up", "love", "Best. Day. Ever."),
    NEWS("Paper delivery", "news", "Your morning paper!"),
    HOT("PC is busy", "hot", "Phew. Your PC is hot stuff."),
    SLEEP("Sleeping", "sleep", "Zzz... bone... zzz"),
}

/** Fur colours, as in the reference page. */
enum class Coat(val label: String, internal val a: Int, internal val b: Int, internal val ear: Int, internal val pale: Int,
    internal val collar: Int, internal val ink: Int = 0xFF2B1733.toInt(), internal val rim: Int = 0, internal val solid: Boolean = false) {
    APRICOT("Apricot", 0xFFFFCF94.toInt(), 0xFFEFA75F.toInt(), 0xFFDD8B47.toInt(), 0xFFFFF4E3.toInt(), 0xFF5B3DF5.toInt()),
    BLACK("Black", 0xFF575070.toInt(), 0xFF2B2639.toInt(), 0xFF262133.toInt(), 0xFFFFF7F2.toInt(), 0xFFFF5C93.toInt(),
        0xFFFFE3EC.toInt(), 0xFF7A7199.toInt(), true),
    CREAM("Cream", 0xFFFFF6E8.toInt(), 0xFFEBD3B4.toInt(), 0xFFDDBB92.toInt(), 0xFFFFFFFF.toInt(), 0xFFD63864.toInt()),
    COCOA("Cocoa", 0xFFB67E58.toInt(), 0xFF8A5638.toInt(), 0xFF6B3F27.toInt(), 0xFFF6DEC4.toInt(), 0xFF00A0B0.toInt()),
    SMOKY("Smoky", 0xFFA7A0C4.toInt(), 0xFF7A7199.toInt(), 0xFF5A5178.toInt(), 0xFFF1ECFB.toInt(), 0xFFE59A2B.toInt());

    val swatch get() = a
    val swatchRim get() = ear
    val eyes get() = if (solid) Eyes.SKY else Eyes.BROWN
}

enum class Eyes(val label: String, val light: Int, val mid: Int, internal val dark: Int) {
    BROWN("Brown", 0xFFA9653C.toInt(), 0xFF5F2F1A.toInt(), 0xFF26100B.toInt()),
    SKY("Sky blue", 0xFFA8F0FF.toInt(), 0xFF2E9BEA.toInt(), 0xFF0B2C66.toInt()),
    HONEY("Honey", 0xFFFFE79A.toInt(), 0xFFE8931F.toInt(), 0xFF54260A.toInt()),
    VIOLET("Violet", 0xFFEBD0FF.toInt(), 0xFF8F5CF5.toInt(), 0xFF2B1262.toInt()),
    MINT("Mint", 0xFFC4FFE0.toInt(), 0xFF1DB987.toInt(), 0xFF063D2D.toInt()),
}

/** How much of Puffy is shown: the face only, the whole puppy, or the play floor with its ball and treat. */
enum class PuffyView(val label: String, internal val wide: Float, internal val tall: Float) {
    FACE("Corner", 205f, 205f), CARD("Card", 370f, 370f), STAGE("Full", 420f, 430f),
    /** The face with room around it, for the app's icon. */
    ICON("Icon", 300f, 300f);

    internal val face get() = this == FACE || this == ICON
}

/** What Puffy says: one short line for what it is doing now. */
object PuffyLines {
    private val acts = mapOf(
        "fetch" to "Got it! Again!", "treat" to "Is that for me?!", "belly" to "Yes! Right there!", "pat" to "Mmm. More, please.",
        "boop" to "Ah... ah... ACHOO!", "earflick" to "Hehe! That tickles!", "tail" to "Hey! Who is that?!", "paw" to "High five!",
        "angry" to "Hey! Not funny!", "flip5" to "Whoa! ...High five!", "kiss" to "Okay, I forgive you!",
        "butterfly" to "A flutterby!", "howl" to "Awooooo!", "dig" to "I found something!", "sploot" to "Too comfy to move.",
        "twirl" to "Ta-da!", "peek" to "Where is Puffy?", "hiccup" to "Hic! Sorry. Hic!",
        "ball held" to "Throw it! Throw it!", "ball loose" to "I see it! I see it!", "treat held" to "Is that for me?!",
        "carry" to "Got it!", "give" to "Again! Again!", "eat" to "Nom nom nom!", "yum" to "Yummy! More?", "full" to "So... full...",
    )

    /** [doing] is a touch, a surprise or a step of the ball game, if one is playing; [task] is a task just finished. */
    fun say(mood: Mood, doing: String? = null, task: Boolean = false) =
        acts[doing] ?: if (task && mood == Mood.DONE) "You did it! Good human!" else mood.line
}
