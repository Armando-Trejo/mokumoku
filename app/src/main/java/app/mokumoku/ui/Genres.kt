package app.mokumoku.ui

import androidx.appcompat.app.AppCompatDelegate
import java.util.Locale

/** Catalogues name genres in English; this shows them in the language of the app. */
fun genreLabel(name: String): String {
    val language = AppCompatDelegate.getApplicationLocales()[0]?.language ?: Locale.getDefault().language
    if (name.equals("long strip", ignoreCase = true)) return "Webtoon"
    return if (language == "es") SPANISH[name.lowercase()] ?: name else name
}

private val SPANISH = mapOf(
    "action" to "Acción",
    "adventure" to "Aventura",
    "aliens" to "Extraterrestres",
    "animals" to "Animales",
    "comedy" to "Comedia",
    "cooking" to "Cocina",
    "crime" to "Crimen",
    "crossdressing" to "Travestismo",
    "delinquents" to "Pandilleros",
    "demons" to "Demonios",
    "fantasy" to "Fantasía",
    "genderswap" to "Cambio de género",
    "ghosts" to "Fantasmas",
    "historical" to "Histórico",
    "horror" to "Terror",
    "magic" to "Magia",
    "magical girls" to "Chicas mágicas",
    "martial arts" to "Artes marciales",
    "medical" to "Medicina",
    "military" to "Militar",
    "monster girls" to "Chicas monstruo",
    "monsters" to "Monstruos",
    "music" to "Música",
    "mystery" to "Misterio",
    "office workers" to "Oficina",
    "philosophical" to "Filosófico",
    "police" to "Policías",
    "post-apocalyptic" to "Posapocalíptico",
    "psychological" to "Psicológico",
    "reincarnation" to "Reencarnación",
    "reverse harem" to "Harén inverso",
    "harem" to "Harén",
    "sci-fi" to "Ciencia ficción",
    "school life" to "Vida escolar",
    "slice of life" to "Vida cotidiana",
    "sports" to "Deportes",
    "superhero" to "Superhéroes",
    "supernatural" to "Sobrenatural",
    "survival" to "Supervivencia",
    "time travel" to "Viajes en el tiempo",
    "traditional games" to "Juegos tradicionales",
    "tragedy" to "Tragedia",
    "vampires" to "Vampiros",
    "video games" to "Videojuegos",
    "villainess" to "Villana",
    "virtual reality" to "Realidad virtual",
    "wuxia" to "Wuxia",
    "zombies" to "Zombis",
)
