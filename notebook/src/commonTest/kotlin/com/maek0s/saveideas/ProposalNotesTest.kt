package com.maek0s.saveideas

import com.maek0s.saveideas.application.ProposalNotes
import com.maek0s.saveideas.application.proposalNotes
import com.maek0s.saveideas.domain.ManualCheck
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProposalNotesTest {
    @Test
    fun readsBothParts() {
        val description = """
            Añade un filtro.

            ## Probar a mano
            Con el teclado del móvil:
            - [ ] Abrir `Ajustes` y **guardar**
            - [x] Compilar
            * Girar la pantalla
            - [ ] Girar la pantalla

            ### Necesita al propietario:
            - Falta el token.
            Está en la guía.

            ## Cambios
            - [ ] Esto no cuenta
        """.trimIndent()
        val expected = ProposalNotes(
            "Falta el token. Está en la guía.",
            listOf(ManualCheck("Abrir Ajustes y guardar"), ManualCheck("Compilar", true), ManualCheck("Girar la pantalla")),
        )
        assertEquals(expected, proposalNotes(description))
        assertEquals(expected, proposalNotes(description.replace("\n", "\r\n")))
    }

    @Test
    fun otherDescriptionsSayNothing() {
        for (text in listOf("", "Probar a mano\n- algo", "## Probar a mano mañana\n- algo", "- [ ] algo", "## Probar a mano")) {
            assertEquals(ProposalNotes(), proposalNotes(text), text)
        }
    }

    @Test
    fun aRuleOrAMarkEndsAPart() {
        assertEquals("Falta algo", proposalNotes("## Necesita al propietario\nFalta algo\n[idea:x]\nOtra cosa").attention)
        assertEquals("", proposalNotes("## Necesita al propietario\n\n---\n_Generated_").attention)
    }

    @Test
    fun limitsWhatItKeeps() {
        val notes = proposalNotes("## Probar a mano\n" + List(30) { "- $it ${"a".repeat(400)}" }.joinToString("\n"))
        assertEquals(20, notes.checks.size)
        assertTrue(notes.checks.all { it.text.length == 300 && it.text.endsWith("…") })
    }
}
