package app.dzz.copilot.brain

import java.text.Normalizer

/**
 * Guesses what a fact is about, without a model, so a newer fact on the same subject can replace
 * the old one. Conservative on purpose: when unsure it returns "", and the fact is simply kept
 * alongside the others (the old behaviour). The learning model can also name the subject itself
 * (see [Learner]), which wins over this guess.
 */
object MemorySubjects {
    /** Verbs that tie a fact to a fixed slot of the user's life. */
    private val SLOTS = listOf(
        Regex("\\b(mora|moro|morando|reside|resido|endereco)\\b") to "moradia",
        Regex("\\b(trabalha|trabalho|emprego|empresa onde)\\b") to "trabalho",
        Regex("\\b(namora|namoro|namorada|namorado|casado|casada|esposa|marido)\\b") to "relacionamento",
        Regex("\\b(aniversario|nasceu|nasci)\\b") to "aniversario",
        Regex("\\b(telefone|celular|numero de contato)\\b") to "telefone",
        Regex("\\b(academia|treina|treino)\\b") to "academia",
    )

    /** "meu carro é…", "a minha cor favorita é…", "o usuário tem um carro…" → "carro", "cor favorita". */
    private val OWNED = Regex(
        "\\b(?:meu|minha|seu|sua|do usuario|da usuaria)\\s+([a-z]+(?:\\s+(?:favorit[oa]|preferid[oa]|principal|atual))?)\\s+(?:agora\\s+)?(?:e|sao|virou|passou a ser|chama|se chama|fica)\\b",
    )
    private val HAS = Regex("\\b(?:tem|tenho|possui|possuo|comprou|comprei)\\s+(?:um|uma)\\s+(?:novo\\s+|nova\\s+)?([a-z]{3,})\\b")

    /** Words too generic to be a subject on their own. */
    private val GENERIC = setOf("coisa", "ideia", "problema", "dia", "vez", "tempo", "jeito", "pouco", "monte")

    fun of(text: String): String {
        val t = normalize(text)
        SLOTS.firstOrNull { it.first.containsMatchIn(t) }?.let { return it.second }
        OWNED.find(t)?.groupValues?.get(1)?.trim()?.takeIf { it.split(' ').first() !in GENERIC }?.let { return it }
        HAS.find(t)?.groupValues?.get(1)?.takeIf { it !in GENERIC }?.let { return it }
        return ""
    }

    private fun normalize(raw: String): String =
        Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}
