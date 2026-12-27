package com.eldianel.listesnotes.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.text.SpannableStringBuilder
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.espresso.IdlingPolicies
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eldianel.listesnotes.App
import com.eldianel.listesnotes.MainActivity
import com.eldianel.listesnotes.Screen
import com.eldianel.listesnotes.data.*
import com.eldianel.listesnotes.data.TextStyleKind.*
import com.eldianel.listesnotes.security.SecretBox
import com.eldianel.listesnotes.settings.Settings
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

private const val PHONE = "fr-rFR-w393dp-h851dp-xhdpi"

class TestApp : App() {
    override fun createBox() = object : SecretBox {
        override fun encrypt(plain: String) = plain.reversed()
        override fun decrypt(cipherText: String) = cipherText.reversed()
    }
}

/**
 * Taille d'écran par défaut de Robolectric pour les parcours avec dialogue de saisie : à la taille
 * d'un téléphone, même un AlertDialog standard contenant un champ de texte ne se stabilise jamais.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(application = TestApp::class, qualifiers = "fr-rFR")
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    @Before fun reset() {
        IdlingPolicies.setMasterPolicyTimeout(15, TimeUnit.SECONDS)
        // La fabrique de ViewModel d'AndroidX garde la première Application d'un test à l'autre.
        rule.runOnUiThread {
            vm.store.notes.value.keys.forEach(vm.store::drop)
            vm.settings.update { Settings() }
        }
    }
    private val vm get() = rule.activity.vm
    private val notes get() = vm.store.notes.value.values.filter { !it.deleted }

    /** Capture facultative : -Dscreenshots.dir=… */
    private fun shot(name: String, dialog: Boolean = false) {
        val dir = System.getProperty("screenshots.dir") ?: return
        rule.waitForIdle()
        val node = if (dialog) rule.onNode(isDialog()) else rule.onAllNodes(isRoot())[0]
        val view = (node.fetchSemanticsNode().root as ViewRootForTest).view.rootView
        rule.runOnUiThread {
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File(dir).mkdirs()
            File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
    private fun tap(description: String) = rule.onNodeWithContentDescription(description).performClick()
    private fun tapText(text: String) = rule.onNodeWithText(text).performClick()
    private fun editText(v: View = rule.activity.window.decorView): MemoEditText? = when (v) {
        is MemoEditText -> v
        is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { editText(v.getChildAt(it)) }
        else -> null
    }

    @Test fun `list from creation to deletion of items`() {
        tap("Créer une note"); shot("menu"); tapText("Nouvelle liste")
        rule.onNodeWithContentDescription("Titre").performTextInput("Courses")
        for (t in listOf("Lait", "Pain", "Œufs")) {
            rule.onNode(hasSetTextAction() and hasText("Ajouter un élément")).performTextInput(t); tap("Ajouter")
        }
        fun texts() = notes.single().content!!.items.map { it.text }
        assertEquals(listOf("Lait", "Pain", "Œufs"), texts())
        tapText("Pain")
        assertEquals(listOf(false, true, false), notes.single().content!!.items.map { it.done })
        rule.onNodeWithText("Pain").assertIsDisplayed()
        rule.onNodeWithText("Lait").performTouchInput { longClick() }
        for (o in listOf("Éditer", "Supprimer", "Insérer en bas", "Copier le texte")) rule.onNodeWithText(o).assertExists()
        tapText("Insérer en bas")
        rule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextInput("Beurre"); tapText("Enregistrer")
        assertEquals(listOf("Lait", "Beurre", "Pain", "Œufs"), texts())
        rule.onNodeWithText("Beurre").performTouchInput { longClick() }; tapText("Éditer")
        rule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement("Beurre doux"); tapText("Enregistrer")
        rule.onNodeWithText("Lait").performTouchInput { longClick() }; tapText("Supprimer")
        assertEquals(listOf("Beurre doux", "Pain", "Œufs"), texts())
        // Glisser la première ligne tout en bas par sa poignée.
        rule.onAllNodesWithContentDescription("Déplacer")[0].performTouchInput {
            down(center); repeat(20) { moveBy(androidx.compose.ui.geometry.Offset(0f, 14f), 30) }; advanceEventTime(200); up()
        }
        rule.waitForIdle()
        assertEquals("Beurre doux", texts().last())
        shot("liste")
        tap("Couleur du bandeau"); shot("couleurs", dialog = true)
        rule.onAllNodesWithContentDescription("Couleur", substring = true).filter(hasAnyAncestor(isDialog())).assertCountEquals(21)
        tap("Couleur 3"); assertEquals(2, notes.single().color)
        tap("Retour"); rule.onNodeWithText("Courses").assertIsDisplayed()
        rule.waitUntil(5000) { File(rule.activity.filesDir, "notes/${notes.single().id}.json").let { it.exists() && "Beurre doux" in it.readText() } }
    }

    @Config(qualifiers = PHONE)
    @Test fun `memo formatting follows the selected words`() {
        tap("Créer une note"); tapText("Nouveau mémo")
        rule.waitForIdle()
        val field = editText()!!
        rule.runOnUiThread { field.setText("Un mot en gras, un autre en rouge."); field.setSelection(3, 6) }
        tap("Gras"); tap("Souligné")
        rule.runOnUiThread { field.setSelection(16, 24) }
        rule.waitForIdle(); tap("Barré"); tap("Couleur du texte"); tap("Couleur 1")
        shot("memo")
        val red = vm.settings.settings.value.palette[0]
        val expected = setOf(TextSpan(3, 6, BOLD), TextSpan(3, 6, UNDERLINE), TextSpan(16, 24, STRIKE), TextSpan(16, 24, COLOR, red))
        assertEquals(expected, notes.single().content!!.spans.toSet())
        // Du texte ajouté avant décale la mise en forme ; à la réouverture, elle est toujours là.
        rule.runOnUiThread { field.text.insert(0, "Ici. "); field.setSelection(0) }
        rule.waitForIdle(); tap("Retour"); tapText("Sans titre"); rule.waitForIdle()
        assertEquals(expected.map { it.copy(start = it.start + 5, end = it.end + 5) }.toSet(), readSpans(editText()!!.text).toSet())
    }

    @Test fun `keyboard replacing a word keeps its style`() {
        val t = SpannableStringBuilder("un mot ici")
        writeSpans(t, listOf(TextSpan(3, 6, BOLD)))
        t.replace(3, 6, "mots")
        assertEquals(listOf(TextSpan(3, 7, BOLD)), readSpans(t))
    }

    @Test fun `locked note asks for its code and hides its content`() {
        tap("Créer une note"); tapText("Nouveau mémo"); rule.waitForIdle()
        rule.onNodeWithContentDescription("Titre").performTextInput("Banque")
        rule.runOnUiThread { editText()!!.setText("IBAN FR76") }
        tap("Verrouiller")
        rule.onNodeWithText("Code").performTextInput("4821"); rule.onNodeWithText("Code, une deuxième fois").performTextInput("4821")
        shot("code", dialog = true)
        rule.onNode(hasText("Verrouiller") and hasClickAction()).performClick()
        rule.waitUntilAtLeastOneExists(hasText("Votre clé de sécurité"), 10_000)
        shot("cle", dialog = true); tapText("C'est noté")
        tap("Retour")
        rule.onNodeWithText("Contenu verrouillé").assertIsDisplayed(); rule.onNodeWithContentDescription("Verrouillé").assertExists()
        assertNull(notes.single().content)
        tapText("Banque")
        rule.onNodeWithText("Code").performTextInput("1111"); tapText("Ouvrir")
        rule.waitUntilAtLeastOneExists(hasText("Code incorrect."), 10_000)
        assertEquals(Screen.HOME, vm.screen)
        rule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement("4821"); tapText("Ouvrir")
        rule.waitUntil(10_000) { vm.screen == Screen.EDITOR }; rule.waitForIdle()
        assertEquals("IBAN FR76", editText()!!.text.toString())
        tap("Plus d'options"); tapText("Retirer le verrou"); tapText("Retirer")
        assertEquals("IBAN FR76", notes.single().content!!.text); assertFalse(notes.single().isLocked)
    }

    private fun samples() {
        val day = 1_798_000_000_000L
        fun list(title: String, color: Int, vararg items: String) = Note(type = NoteType.LIST, title = title, color = color, createdAt = day, modifiedAt = day,
            content = NoteContent(items = items.map { ListItem(text = it.removePrefix("x "), done = it.startsWith("x ")) }))
        fun memo(title: String, color: Int, text: String) = Note(type = NoteType.MEMO, title = title, color = color, createdAt = day, modifiedAt = day, content = NoteContent(text))
        listOf(
            list("Courses de la semaine", 6, "Lait demi-écrémé", "x Pain complet", "Œufs", "Tomates", "x Café", "Beurre", "Riz", "Savon", "Piles"),
            memo("Recette de la tarte aux pommes de Mamie", 2, "Étaler la pâte, puis éplucher six pommes et les couper en lamelles. Saupoudrer de sucre et de cannelle, enfourner 40 minutes à 180 °C.\nLaisser tiédir."),
            memo("Banque", 13, "x").copy(content = null, sealed = Sealed("", ""), lock = LockInfo("k", "s", "", 1, Sealed("", ""))),
            list("Bricolage", 0, "Fixer l'étagère", "Changer l'ampoule"),
            memo("Idées cadeaux", 16, "Livre de photos, écharpe, places de concert"),
        ).forEach(vm.store::put)
    }

    @Config(qualifiers = PHONE)
    @Test fun `home shows every view, sort, search and dark theme`() {
        rule.runOnUiThread { samples() }
        for (v in ViewMode.entries) { rule.runOnUiThread { vm.settings.update { it.copy(view = v) } }; shot("accueil_${v.name.lowercase()}") }
        rule.runOnUiThread { vm.settings.update { it.copy(dark = true, view = ViewMode.LARGE_GRID) } }; shot("accueil_sombre")
        rule.runOnUiThread { vm.settings.update { it.copy(view = ViewMode.SHORT) } }
        rule.onNodeWithText("Recette de la tarte aux pomm").assertExists()
        tap("Rechercher"); rule.onNode(hasSetTextAction()).performTextInput("cafe")
        rule.onNodeWithText("Courses de la semaine").assertExists(); rule.onNodeWithText("Bricolage").assertDoesNotExist()
    }

    @Config(qualifiers = PHONE)
    @Test fun `settings pages open and return`() {
        tap("Paramètres"); shot("parametres")
        tapText("Sombre"); assertEquals(true, vm.settings.settings.value.dark); tapText("Clair")
        tapText("Connecter mon NAS"); shot("nas"); tap("Retour")
        rule.onNodeWithText("Couleurs des listes et mémos").performScrollTo().performClick()
        tap("Couleur 1"); shot("couleur_edition", dialog = true); tapText("Annuler"); shot("palette"); tap("Retour")
        rule.onNodeWithText("Info sur l'appli").performScrollTo().performClick()
        rule.onNodeWithText("1.0.0").assertExists(); rule.onNodeWithText(GITHUB_URL).assertExists(); shot("info")
        tap("Retour"); tap("Retour"); rule.onNodeWithText("Listes & Notes").assertExists()
    }
}
