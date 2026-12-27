package com.maek0s.saveideas

import com.maek0s.saveideas.application.Transcript
import com.maek0s.saveideas.domain.IdeaProject
import com.maek0s.saveideas.domain.mentionedProject
import com.maek0s.saveideas.domain.withDictation
import kotlin.test.Test
import kotlin.test.assertEquals

class DictatedTextTest {
    @Test
    fun addsWhatIsHeardToTheDetails() {
        assertEquals("Un modo oscuro. Que siga al sistema.", "".withDictation(" un modo oscuro.  Que siga al sistema. "))
        assertEquals("Uno\nDos", "Uno\n".withDictation("dos"))
        assertEquals("Uno\n", "Uno\n".withDictation("  "))
    }

    @Test
    fun recognizesTheProjectThatIsNamed() {
        val app = IdeaProject("1", "SaveIdeas")
        val web = IdeaProject("2", "Web de fútbol")
        val short = IdeaProject("3", "Web")
        val projects = listOf(app, web, short)

        assertEquals(app, mentionedProject("Para save ideas, un widget", projects))
        assertEquals(app, mentionedProject("En SaveIdeas: un widget", projects))
        assertEquals(web, mentionedProject("la web de futbol va lenta", projects))
        assertEquals(short, mentionedProject("cambiar la web", projects))
        assertEquals(null, mentionedProject("una webcam nueva", projects))
        assertEquals(null, mentionedProject("save otras ideas", projects))
        assertEquals(null, mentionedProject("", projects))
    }

    @Test
    fun joinsThePartsThatAreHeard() {
        val first = Transcript().hearing("quiero").hearing("quiero una")
        assertEquals("quiero una", first.text)

        val second = first.finish("Quiero una app.").hearing("que")
        assertEquals("Quiero una app. que", second.text)
        // An error in the middle of a part gives no final version of it.
        assertEquals("Quiero una app. que", second.finish().text)
        assertEquals("Quiero una app. que", second.finish("").finish().text)
    }
}
