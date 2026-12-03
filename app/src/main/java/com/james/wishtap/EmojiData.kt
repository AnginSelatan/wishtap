package com.james.wishtap

/**
 * EmojiData — emoji categories for the emoji panel.
 *
 * "Histori" comes from [Prefs.recentEmojis] (recently used, newest first)
 * and "Favorit" from [Prefs.favEmojis] (falling back to [FAV_DEFAULT]
 * when the user has not saved any favourites yet). All other categories
 * are fixed lists. Category tabs are meant to sit in a single row.
 */
object EmojiData {

    data class Cat(
        val id: String,
        val name: String,
        val icon: String,
        val emojis: List<String>
    )

    val FAV_DEFAULT: List<String> = listOf(
        "❤️", "😂", "🙏", "👍", "😀", "🔥", "✨", "🎉", "😍", "👏"
    )

    fun cats(): List<Cat> {
        val fav = Prefs.favEmojis().ifEmpty { FAV_DEFAULT }
        return listOf(
            Cat("histori", "Histori", "🕐", Prefs.recentEmojis()),
            Cat("favorit", "Favorit", "⭐", fav),
            Cat(
                "wajah", "Wajah", "😀",
                listOf("😀", "😂", "🙂", "😍", "😅", "🤔", "😎", "🥰", "😴", "🤯", "😭", "😱", "🥺", "😇", "🤣", "😜")
            ),
            Cat(
                "tangan", "Tangan", "👋",
                listOf("👍", "👏", "🙏", "👋", "✌️", "🤞", "💪", "👌", "🤙", "👈", "👉", "👆", "👇", "✊", "🤝", "🖐️")
            ),
            Cat(
                "hewan", "Hewan", "🐱",
                listOf("🐱", "🐶", "🐰", "🦊", "🐼", "🐨", "🦁", "🐯", "🐸", "🐵", "🐔", "🦄", "🐢", "🦋", "🐝", "🐠")
            ),
            Cat(
                "makanan", "Makanan", "🍜",
                listOf("🍜", "🍔", "🍕", "🍩", "☕", "🧋", "🍦", "🍓", "🍇", "🍎", "🥑", "🌮", "🍣", "🍰", "🍺", "🥤")
            ),
            Cat(
                "aktivitas", "Aktivitas", "⚽",
                listOf("⚽", "🏀", "🏈", "🎾", "🏊", "🚴", "🏃", "🎮", "🎵", "🎸", "🎨", "🎯", "🏆", "🎲", "🎤", "🎧")
            ),
            Cat(
                "tools", "Tools", "🔧",
                listOf("🔧", "🔨", "⚙️", "💡", "🔑", "📱", "💻", "⌚", "📷", "🔋", "🧰", "✂️", "📌", "📎", "🔒", "🛠️")
            ),
            Cat(
                "simbol", "Simbol", "❤️",
                listOf("❤️", "💔", "✨", "⭐", "🔥", "💯", "✅", "❌", "⚠️", "♻️", "🔔", "💤", "➡️", "⬆️", "⬇️", "✔️")
            ),
            Cat(
                "bendera", "Bendera", "🚩",
                listOf("🇮🇩", "🇺🇸", "🇬🇧", "🇯🇵", "🇰🇷", "🇸🇬", "🇲🇾", "🇸🇦", "🇫🇷", "🇩🇪", "🇧🇷", "🇦🇺", "🏳️", "🚩", "🏴", "🎌")
            )
        )
    }
}
