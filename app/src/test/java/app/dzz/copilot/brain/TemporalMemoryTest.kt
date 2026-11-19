package app.dzz.copilot.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TemporalMemoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private var clock = 1_000L
    private fun store(file: File = File(tmp.root, "memory.json")) = MemoryStore(file) { clock }

    @Test fun subjectsAreGuessedConservatively() {
        assertEquals("carro", MemorySubjects.of("Meu carro é um Golf prata"))
        assertEquals("carro", MemorySubjects.of("O usuário tem um carro elétrico"))
        assertEquals("moradia", MemorySubjects.of("Moro em Brasília, na Asa Norte"))
        assertEquals("trabalho", MemorySubjects.of("Trabalho no DER como analista"))
        assertEquals("cor favorita", MemorySubjects.of("Minha cor favorita é azul"))
        assertEquals("", MemorySubjects.of("Combinei de entregar a proposta na sexta"))
    }

    @Test fun aNewFactOnTheSameSubjectClosesTheOldOne() {
        val m = store()
        val golf = m.add("Meu carro é um Golf")!!
        clock = 5_000
        val tiguan = m.add("Meu carro agora é um Tiguan")!!
        assertEquals(listOf(tiguan.id), m.all().map { it.id })
        val past = m.history("carro")
        assertEquals(2, past.size)
        assertEquals(5_000L, past.first { it.id == golf.id }.until)
        assertNull(past.first { it.id == tiguan.id }.until)
        // Search answers with what is true now…
        assertEquals("Meu carro agora é um Tiguan", m.search("carro").first().text)
        // …and the prompt still tells what changed.
        val block = m.promptBlock("qual é o meu carro")
        assertTrue(block.contains("Tiguan"))
        assertTrue(block.contains("Já não vale mais"))
        assertTrue(block.contains("Golf"))
    }

    @Test fun factsWithoutSubjectNeverReplaceEachOther() {
        val m = store()
        m.add("Reunião com João na sexta")
        m.add("Reunião com Maria na terça")
        assertEquals(2, m.all().size)
    }

    @Test fun historySurvivesARestart() {
        val file = File(tmp.root, "persist.json")
        store(file).apply {
            add("Moro em Curitiba")
            clock = 9_000
            add("Moro em Brasília")
        }
        val reloaded = store(file)
        assertEquals("Moro em Brasília", reloaded.all().single().text)
        assertEquals(9_000L, reloaded.history("moradia").first { it.text.contains("Curitiba") }.until)
    }

    @Test fun learnerNamesTheSubjectAndItWins() {
        val items = Learner.parse("FATO [time]: O usuário torce para o Flamengo\nPREFERENCIA: Prefere respostas curtas")
        assertEquals("time", items[0].subject)
        assertEquals("", items[1].subject)
        val memory = Memory(tmp.newFolder("mind")) { clock }
        assertEquals(2, memory.learn(items))
        clock = 20_000
        assertEquals(1, memory.learn(listOf(Learner.Item(MemoryStore.KIND_FACT, "O usuário agora torce para o Vasco", "time"))))
        val current = memory.facts.all().filter { it.subject == "time" }
        assertEquals(1, current.size)
        assertNotNull(memory.facts.history("time").firstOrNull { it.text.contains("Flamengo") }?.until)
    }
}
