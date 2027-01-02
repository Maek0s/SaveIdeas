package com.maek0s.saveideas

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.maek0s.saveideas.application.Proposal
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.ManualCheck
import com.maek0s.saveideas.domain.ProjectColor
import com.maek0s.saveideas.domain.ProjectIcon
import com.maek0s.saveideas.domain.ProjectStyle
import com.maek0s.saveideas.reminder.remindsOnTime
import com.maek0s.saveideas.widget.QuickCaptureActivity
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith

private const val WAIT = 10_000L

/** The real app on a device or emulator. It starts from an empty notebook and never sends anything. */
@RunWith(AndroidJUnit4::class)
class NotebookFlowsTest {
    /** Before the activity, so that no permission dialog covers it. */
    @get:Rule(order = 0)
    val notifications: TestRule =
        if (Build.VERSION.SDK_INT >= 33) GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
        else TestRule { base, _ -> base }

    @get:Rule(order = 1)
    val screen = createAndroidComposeRule<MainActivity>()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as SaveIdeasApplication
    private val notebook = app.notebook

    private fun ideas() = notebook.contents.value?.ideas.orEmpty()

    @Before
    fun emptyNotebook() = runBlocking {
        val contents = notebook.load()
        contents.ideas.forEach { notebook.delete(it.id) }
        contents.projects.forEach { notebook.deleteProject(it.id) }
        contents.categories.forEach { notebook.deleteCategory(it.id) }
    }

    @After
    fun forgetConnection() = runBlocking { app.development.settings.clear() }

    private fun waitFor(matcher: SemanticsMatcher) =
        screen.waitUntil(WAIT) { screen.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    private fun press(matcher: SemanticsMatcher) {
        waitFor(matcher)
        screen.onNode(matcher).performClick()
    }

    private val button = { label: String -> hasText(label) and hasClickAction() }
    private val titleField = hasContentDescription("Título (obligatorio)")

    private fun writeNewIdea(title: String) {
        press(button("Nueva idea"))
        waitFor(titleField)
        screen.onNode(titleField).performTextInput(title)
        press(button("Guardar"))
    }

    @Test
    fun aRepeatedTitleIsNumbered() {
        runBlocking { notebook.save(IdeaDraft("Luz", ""), null) }

        press(button("Nueva idea"))
        waitFor(titleField)
        screen.onNode(titleField).performTextInput("luz")
        waitFor(hasText("Ya existe: se guardará como «Luz 2#»."))
        press(button("Guardar"))

        screen.waitUntil(WAIT) { ideas().size == 2 }
        assertEquals(setOf("Luz 1#", "Luz 2#"), ideas().map { it.title }.toSet())
    }

    @Test
    fun aProjectGetsAnIconAndAColor() {
        runBlocking { notebook.save(IdeaDraft("Luz", "", projectId = notebook.createProject("Recetario").id), null) }

        press(hasContentDescription("Filtros"))
        press(hasContentDescription("Administrar proyectos"))
        press(hasContentDescription("Editar proyecto: Recetario"))
        // On a small screen the keyboard covers part of the form.
        for (option in listOf(hasContentDescription("Icono: Libro"), hasContentDescription("Color: Turquesa"), button("Guardar proyecto"))) {
            waitFor(option)
            screen.onNode(option).performScrollTo().performClick()
        }

        screen.waitUntil(WAIT) { notebook.contents.value?.projects?.single()?.style == ProjectStyle(ProjectIcon.Book, ProjectColor.Teal) }
    }

    @Test
    fun aWordOfTheTitleChoosesTheProject() {
        val project = runBlocking { notebook.createProject("Recetario") }

        writeNewIdea("Mejorar el recetario")

        screen.waitUntil(WAIT) { ideas().size == 1 }
        assertEquals(project.id, ideas().single().projectId)
    }

    @Test
    fun theProjectIsChosenOnLeavingTheTitle() {
        runBlocking { notebook.createProject("Recetario") }

        press(button("Nueva idea"))
        waitFor(titleField)
        screen.onNode(titleField).performTextInput("Mejorar el recetario")
        screen.onNode(hasContentDescription("Proyecto: ninguno")).assertExists()
        press(hasContentDescription("Detalles"))

        waitFor(hasContentDescription("Proyecto: Recetario"))
        assertEquals(0, ideas().size)
    }

    @Test
    fun aCompletedIdeaHasNoStarUntilItIsPendingAgain() {
        runBlocking { notebook.complete(notebook.save(IdeaDraft("Luz", ""), null).idea.id) }
        val star = hasContentDescription("Favorita: Luz")

        press(button("Completadas"))
        waitFor(button("Luz"))
        screen.onNode(star).assertDoesNotExist()
        press(button("Luz"))
        waitFor(button("Marcar como pendiente"))
        screen.onNode(button("Marcar como pendiente")).performScrollTo().performClick()

        waitFor(star)
    }

    @Test
    fun anIdeaThatBecomesReadyIsOfferedToSend() {
        runBlocking {
            app.development.settings.save("https://api.anthropic.com/v1/claude_code/routines/trig_test/fire", "test-key")
            notebook.save(IdeaDraft("Luz", "", unfinished = true), null)
        }

        press(button("Luz"))
        press(hasContentDescription("Estado: por terminar. Cambiar a preparada"))

        waitFor(button("Enviar a desarrollo"))
        press(button("Más tarde"))
        waitFor(titleField)
    }

    @Test
    fun anIdeaSavedFromTheWidgetIsOfferedToSend() {
        runBlocking {
            app.development.settings.save("https://api.anthropic.com/v1/claude_code/routines/trig_test/fire", "test-key")
        }

        screen.activity.startActivity(QuickCaptureActivity.intent(app, dictate = false))
        waitFor(titleField)
        screen.onNode(titleField).performTextInput("Luz")
        press(button("Guardar idea"))

        waitFor(button("Enviar a desarrollo"))
        press(button("Más tarde"))
        screen.waitUntil(WAIT) { ideas().size == 1 }
    }

    @Test
    fun theListCanBeDividedByProject() {
        runBlocking {
            notebook.save(IdeaDraft("Luz", "", projectId = notebook.createProject("Recetario").id), null)
            notebook.save(IdeaDraft("Agua", ""), null)
        }

        press(hasContentDescription("Agrupar por proyecto"))

        waitFor(hasText("Sin proyecto"))
        screen.onNode(hasText("Recetario")).assertExists()
    }

    @Test
    fun whatIsLeftToTryIsTickedInItsOwnScreen() {
        val checks = listOf(ManualCheck("Abrir la app"), ManualCheck("Girar la pantalla"))
        runBlocking {
            val id = notebook.save(IdeaDraft("Luz", ""), null).idea.id
            notebook.recordSubmission(id, "https://claude.ai/code/session_test")
            val merged = System.currentTimeMillis() + 1_000
            val url = "https://github.com/a/b/pull/1"
            notebook.followProposals(listOf(Proposal(id, url, open = false, mergedAt = merged, checks = checks)))
        }

        press(hasContentDescription("Ver el desarrollo de: Luz"))
        press(hasText("Abrir la app") and hasClickAction())

        screen.waitUntil(WAIT) { ideas().single().progress?.checks?.first()?.done == true }
        screen.onNode(isDialog()).assertDoesNotExist()
        press(hasContentDescription("Volver"))
        waitFor(button("Nueva idea"))
    }

    @Test
    fun saysThatRemindersMayBeLateUnlessTheyAreAllowedToBeExact() {
        val at = System.currentTimeMillis() + 3_600_000
        runBlocking { notebook.save(IdeaDraft("Luz", "", remindAt = at), null) }

        waitFor(button("Luz"))
        val notice = screen.onNode(button("Permitir alarmas"))
        if (app.remindsOnTime()) notice.assertDoesNotExist() else notice.assertExists()
    }

    @Test
    fun anAnswerOfClaudeIsNotified() {
        runBlocking {
            val id = notebook.save(IdeaDraft("Luz", ""), null).idea.id
            notebook.recordSubmission(id, "https://claude.ai/code/session_test")
            val merged = System.currentTimeMillis() + 1_000
            val url = "https://github.com/a/b/pull/1"
            notebook.followProposals(listOf(Proposal(id, url, open = false, mergedAt = merged, answer = "Sí")))
        }
        val manager = app.getSystemService(NotificationManager::class.java)

        screen.waitUntil(WAIT) {
            manager.activeNotifications.any {
                it.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() == "Claude ha respondido: Luz"
            }
        }
        manager.cancelAll()
    }
}
