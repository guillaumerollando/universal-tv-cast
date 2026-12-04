package com.rollandostudio.universaltvcast.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.rollandostudio.universaltvcast.data.Look
import com.rollandostudio.universaltvcast.data.Supporter
import com.rollandostudio.universaltvcast.core.R as CoreR

// Ambre sur fond nuit, sarcelle en touche secondaire.
private val Dark = darkColorScheme(
    primary = AppColors.amber,
    onPrimary = Color(0xFF3A2000),
    primaryContainer = Color(0xFF5B3A12),
    onPrimaryContainer = Color(0xFFFFDDBA),
    secondary = Color(0xFF7DD3C8),
    onSecondary = Color(0xFF00372F),
    secondaryContainer = Color(0xFF1E4A44),
    onSecondaryContainer = Color(0xFFB6F0E6),
    tertiary = Color(0xFFC9B6FF),
    tertiaryContainer = Color(0xFF3D3520),
    onTertiaryContainer = Color(0xFFFFE6A8),
    background = Color(0xFF0F1115),
    onBackground = Color(0xFFECE7E1),
    surface = Color(0xFF0F1115),
    onSurface = Color(0xFFECE7E1),
    surfaceVariant = Color(0xFF2A2E36),
    onSurfaceVariant = Color(0xFFBDB6AD),
    surfaceContainerLowest = Color(0xFF0B0D10),
    surfaceContainerLow = Color(0xFF15181D),
    surfaceContainer = Color(0xFF1A1D23),
    surfaceContainerHigh = Color(0xFF22262D),
    surfaceContainerHighest = Color(0xFF2B2F37),
    outline = Color(0xFF7A746C),
    outlineVariant = Color(0xFF3A3E46),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF5C1A16),
    onErrorContainer = Color(0xFFFFDAD6),
)


/**
 * Inter Display (titres, extra-gras, lettres resserrées : l'esprit des applis de streaming) et Inter (le reste).
 * Seules ces graisses sont chargées : Inter Display extra-gras, Inter normal et demi-gras. Une autre graisse demandée
 * retombe sur la plus proche (« Bold » = demi-gras) : on ne l'écrit donc pas, on prend un style nommé ([AppType]).
 */
val InterDisplay = FontFamily(Font(CoreR.font.inter_display_extrabold, FontWeight.ExtraBold))
val Inter = FontFamily(
    Font(CoreR.font.inter_regular, FontWeight.Normal),
    Font(CoreR.font.inter_semibold, FontWeight.SemiBold),
)

private val base = Typography()
private fun TextStyle.display() = copy(fontFamily = InterDisplay, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.02).em)
private fun TextStyle.ui(w: FontWeight) = copy(fontFamily = Inter, fontWeight = w)

private val Type = Typography(
    displayLarge = base.displayLarge.display(),
    displayMedium = base.displayMedium.display(),
    displaySmall = base.displaySmall.display(),
    headlineLarge = base.headlineLarge.display(),
    headlineMedium = base.headlineMedium.display(),
    headlineSmall = base.headlineSmall.display(),
    titleLarge = base.titleLarge.display().copy(letterSpacing = (-0.01).em),
    titleMedium = base.titleMedium.ui(FontWeight.SemiBold),
    titleSmall = base.titleSmall.ui(FontWeight.SemiBold),
    bodyLarge = base.bodyLarge.ui(FontWeight.Normal),
    bodyMedium = base.bodyMedium.ui(FontWeight.Normal),
    bodySmall = base.bodySmall.ui(FontWeight.Normal),
    labelLarge = base.labelLarge.ui(FontWeight.SemiBold),
    labelMedium = base.labelMedium.ui(FontWeight.SemiBold),
    labelSmall = base.labelSmall.ui(FontWeight.SemiBold),
)

@Composable
fun TvCastTheme(content: @Composable () -> Unit) {
    // Parti pris : thème sombre uniquement (usage le soir devant la télé). Couleur d'accent et noir OLED : pack soutien.
    val unlocked by Supporter.unlocked.collectAsState()
    val accent by Look.accent.collectAsState()
    val oled by Look.oled.collectAsState()
    val scheme = remember(unlocked, accent, oled) {
        scheme(if (unlocked) accent else Look.Accent.AMBER, unlocked && oled)
    }
    MaterialTheme(colorScheme = scheme, typography = Type, shapes = AppShapes, content = content)
}

/** Couleurs de l'appli pour un accent (et un fond noir OLED) : l'ambre d'origine reste exactement le même. */
private fun scheme(a: Look.Accent, oled: Boolean): ColorScheme {
    val p = Color(a.argb)
    fun mix(c1: Color, c2: Color, t: Float) = Color(c1.red + (c2.red - c1.red) * t, c1.green + (c2.green - c1.green) * t, c1.blue + (c2.blue - c1.blue) * t, 1f)
    var s = if (a == Look.Accent.AMBER) Dark else Dark.copy(
        primary = p,
        onPrimary = mix(p, Color.Black, 0.78f),
        primaryContainer = mix(p, Color(0xFF0F1115), 0.62f),
        onPrimaryContainer = mix(p, Color.White, 0.65f),
    )
    if (oled) s = s.copy(
        background = Color.Black, surface = Color.Black,
        surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF0A0A0B), surfaceContainer = Color(0xFF111113),
        surfaceContainerHigh = Color(0xFF18181B), surfaceContainerHighest = Color(0xFF202024),
    )
    return s
}

/**
 * Les arrondis de toute l'appli, du plus petit au plus grand : une pastille, une vignette, une rangée de liste, une
 * carte, un panneau, une grande image d'en-tête. Aucun autre arrondi : un élément prend celui de sa famille.
 */
object Radius {
    /** Pastille posée sur une image (note, épisode), case à cocher de couleur. */
    val badge = 8.dp
    /** Vignette : affiche, chaîne, favori. */
    val tile = 12.dp
    /** Rangée d'une liste qu'on touche (fichier, épisode, source). */
    val row = 14.dp
    /** Carte, menu déroulant, message en bas d'écran. */
    val card = 16.dp
    /** Panneau d'information, carte d'option du lecteur. */
    val panel = 20.dp
    /** Grande image d'en-tête (lecture, accueil du nouveau venu), fenêtres. */
    val hero = 28.dp
    /** Pilule : boutons, filtres, recherche (bouts tout ronds). */
    val pill: Shape = RoundedCornerShape(percent = 50)
}

/** Les mêmes arrondis pour les composants Material (cartes, puces, fenêtres) : aucun réglage à refaire écran par écran. */
val AppShapes = Shapes(
    small = RoundedCornerShape(Radius.badge),
    medium = RoundedCornerShape(Radius.card),
    large = RoundedCornerShape(Radius.panel),
    extraLarge = RoundedCornerShape(Radius.hero),
)

/** Couleurs fixes, hors du thème (elles ne suivent pas l'accent choisi). */
object AppColors {
    /** L'ambre d'origine de l'appli (accent par défaut). */
    val amber = Color(0xFFFFB86B)
    /** Étoile d'une note. */
    val star = Color(0xFFFFC94D)
    /** « Direct » : la pastille et la barre d'une chaîne en direct, le même rouge partout. */
    val live = Color(0xFFE53935)
    /** Verre teinté de la barre d'onglets (vert nuit). */
    val tabGlass = Color(0xFF12241F)
    /** Coche posée sur une pastille de couleur claire. */
    val check = Color(0xFF1A1A1A)
    /** Fond sombre des vignettes de chaînes et de favoris (dégradés, logos clairs). */
    val tileDark = Color(0xFF1B1D22)
    val tileDarkTop = Color(0xFF2A2D35)
    val tileDarkSolid = Color(0xFF23262D)
    /** Fond clair d'un logo sombre (dégradé). */
    val tileLight = Color(0xFFF4F2EF)
    val tileLightEnd = Color(0xFFE4E1DC)
}

/**
 * Couleurs franches (pas pastel) des actions de l'accueil et des favoris personnalisés : une seule palette, pour que
 * les tuiles gardent du caractère une fois fondues dans le fond sombre.
 */
object Palette {
    const val RED = 0xFFE53950
    const val ORANGE = 0xFFF08A24
    const val YELLOW = 0xFFF2C230
    const val GREEN = 0xFF13A86F
    const val TEAL = 0xFF16A3B8
    const val BLUE = 0xFF2F7BF5
    const val VIOLET = 0xFF7C4DFF
    const val PINK = 0xFFE0457B
    const val SLATE = 0xFF4E7396
    val vivid: List<Long> = listOf(RED, ORANGE, YELLOW, GREEN, TEAL, BLUE, VIOLET, PINK, SLATE)
}

/**
 * Les styles de texte nommés de l'appli, pour qu'un même rôle ait le même texte partout : titre de rubrique, nom de
 * chaîne, nom sous une vignette, titre d'une carte.
 */
object AppType {
    /** Titre de rubrique (« Reprendre », « Ajoutés récemment », « Chaînes ») : le même sur tous les écrans. */
    val section: TextStyle @Composable get() = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp)
    /** Nom d'une chaîne écrit à la place de son logo. */
    val channelName: TextStyle @Composable get() = MaterialTheme.typography.titleSmall
    /** Nom posé dans une vignette (favori, action). */
    val tileLabel: TextStyle @Composable get() = MaterialTheme.typography.labelSmall
    /** Titre sous l'image d'une carte (« Reprendre », favoris). */
    val cardTitle: TextStyle @Composable get() = MaterialTheme.typography.titleSmall
}
